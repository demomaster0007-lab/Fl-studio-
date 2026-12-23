package com.example.midi

import com.example.model.PianoNote
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Standard MIDI File (.mid Type 0/1) parser and writer for Piano Roll import/export.
 */
object MidiFileCodec {

    fun importMidi(input: InputStream): List<PianoNote> {
        val bytes = input.readBytes()
        if (bytes.size < 14) return emptyList()
        var pos = 0
        if (String(bytes, 0, 4) != "MThd") return emptyList()
        val headerLen = readInt32(bytes, 4)
        val numTracks = readInt16(bytes, 10)
        val division = readInt16(bytes, 12)
        val ppqn = if ((division and 0x8000) == 0 && division > 0) division else 480
        pos = 8 + headerLen

        val notes = ArrayList<PianoNote>()
        for (t in 0 until numTracks) {
            if (pos + 8 > bytes.size) break
            val chunkId = String(bytes, pos, 4)
            val chunkLen = readInt32(bytes, pos + 4)
            pos += 8
            val chunkEnd = (pos + chunkLen).coerceAtMost(bytes.size)
            if (chunkId != "MTrk") {
                pos = chunkEnd
                continue
            }

            var tick = 0L
            var runningStatus = 0
            val activeNotes = HashMap<Int, Pair<Long, Float>>() // pitch -> (startTick, vel)
            var p = pos
            while (p < chunkEnd) {
                val (delta, nextP) = readVarLen(bytes, p, chunkEnd)
                p = nextP
                tick += delta
                if (p >= chunkEnd) break

                var status = bytes[p].toInt() and 0xFF
                if (status < 0x80) {
                    status = runningStatus
                } else {
                    p++
                    if (status < 0xF0) runningStatus = status
                }

                val cmd = status and 0xF0
                when {
                    cmd == 0x90 -> { // Note On
                        if (p + 1 >= chunkEnd) break
                        val pitch = (bytes[p].toInt() and 0x7F).coerceIn(21, 108)
                        val vel = (bytes[p + 1].toInt() and 0x7F) / 127f
                        p += 2
                        if (vel > 0f) {
                            activeNotes[pitch] = tick to vel
                        } else {
                            val start = activeNotes.remove(pitch)
                            if (start != null) {
                                val dur = max(0.125f, (tick - start.first).toFloat() / ppqn)
                                notes.add(PianoNote(pitch = pitch, startBeat = start.first.toFloat() / ppqn, durationBeats = dur, velocity = start.second))
                            }
                        }
                    }
                    cmd == 0x80 -> { // Note Off
                        if (p + 1 >= chunkEnd) break
                        val pitch = (bytes[p].toInt() and 0x7F).coerceIn(21, 108)
                        p += 2
                        val start = activeNotes.remove(pitch)
                        if (start != null) {
                            val dur = max(0.125f, (tick - start.first).toFloat() / ppqn)
                            notes.add(PianoNote(pitch = pitch, startBeat = start.first.toFloat() / ppqn, durationBeats = dur, velocity = start.second))
                        }
                    }
                    cmd == 0xC0 || cmd == 0xD0 -> p += 1
                    cmd == 0xA0 || cmd == 0xB0 || cmd == 0xE0 -> p += 2
                    status == 0xFF -> { // Meta
                        if (p >= chunkEnd) break
                        p++ // meta type
                        val (len, np) = readVarLen(bytes, p, chunkEnd)
                        p = (np + len.toInt()).coerceAtMost(chunkEnd)
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        val (len, np) = readVarLen(bytes, p, chunkEnd)
                        p = (np + len.toInt()).coerceAtMost(chunkEnd)
                    }
                    else -> p++
                }
            }
            pos = chunkEnd
        }
        return notes.sortedBy { it.startBeat }
    }

    fun exportMidi(notes: List<PianoNote>, bpm: Float, out: OutputStream) {
        val ppqn = 480
        data class MidiEvt(val tick: Long, val bytes: ByteArray)

        val events = ArrayList<MidiEvt>()
        // Tempo meta event (FF 51 03 tt tt tt)
        val usPerBeat = (60_000_000.0 / bpm.coerceIn(30f, 300f)).roundToInt()
        events.add(
            MidiEvt(
                0L,
                byteArrayOf(
                    0xFF.toByte(), 0x51, 0x03,
                    ((usPerBeat shr 16) and 0xFF).toByte(),
                    ((usPerBeat shr 8) and 0xFF).toByte(),
                    (usPerBeat and 0xFF).toByte()
                )
            )
        )

        for (n in notes) {
            val startTick = (n.startBeat * ppqn).roundToInt().coerceAtLeast(0).toLong()
            val endTick = ((n.startBeat + n.durationBeats) * ppqn).roundToInt().coerceAtLeast(startTick.toInt() + 1).toLong()
            val pitch = n.pitch.coerceIn(0, 127).toByte()
            val vel = (n.velocity * 127f).roundToInt().coerceIn(1, 127).toByte()
            events.add(MidiEvt(startTick, byteArrayOf(0x90.toByte(), pitch, vel)))
            events.add(MidiEvt(endTick, byteArrayOf(0x80.toByte(), pitch, 0x00)))
        }
        events.sortBy { it.tick }

        val trackStream = ByteArrayOutputStream()
        var lastTick = 0L
        for (e in events) {
            val delta = (e.tick - lastTick).coerceAtLeast(0L)
            lastTick = e.tick
            writeVarLen(trackStream, delta)
            trackStream.write(e.bytes)
        }
        // End of track
        writeVarLen(trackStream, 0L)
        trackStream.write(byteArrayOf(0xFF.toByte(), 0x2F, 0x00))
        val trackBytes = trackStream.toByteArray()

        // Header chunk MThd (Type 0)
        out.write("MThd".toByteArray())
        writeInt32(out, 6)
        writeInt16(out, 0)
        writeInt16(out, 1)
        writeInt16(out, ppqn)
        // Track chunk MTrk
        out.write("MTrk".toByteArray())
        writeInt32(out, trackBytes.size)
        out.write(trackBytes)
        out.flush()
    }

    private fun readInt32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun readInt16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun readVarLen(b: ByteArray, start: Int, limit: Int): Pair<Long, Int> {
        var value = 0L
        var p = start
        while (p < limit) {
            val c = b[p++].toInt() and 0xFF
            value = (value shl 7) or (c and 0x7F).toLong()
            if ((c and 0x80) == 0) break
        }
        return value to p
    }

    private fun writeInt32(out: OutputStream, v: Int) {
        out.write((v shr 24) and 0xFF)
        out.write((v shr 16) and 0xFF)
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeInt16(out: OutputStream, v: Int) {
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeVarLen(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = IntArray(4)
        var count = 0
        buf[count++] = (v and 0x7F).toInt()
        v = v ushr 7
        while (v > 0 && count < 4) {
            buf[count++] = ((v and 0x7F) or 0x80).toInt()
            v = v ushr 7
        }
        for (i in count - 1 downTo 0) {
            out.write(buf[i])
        }
    }
}
