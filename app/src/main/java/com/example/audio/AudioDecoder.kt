package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class DecodedAudio(
    val samplesMono: FloatArray,
    val sampleRate: Int,
    val durationSec: Float,
    val waveformPeaks: List<Float>
)

object AudioCodecUtil {

    suspend fun decodeUriToMonoFloat(
        context: Context,
        uri: Uri,
        targetSampleRate: Int
    ): DecodedAudio = withContext(Dispatchers.IO) {
        // First try fast WAV header parse if applicable
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val header = ByteArray(12)
            if (stream.read(header) == 12 &&
                String(header, 0, 4) == "RIFF" &&
                String(header, 8, 4) == "WAVE"
            ) {
                val allBytes = header + stream.readBytes()
                val wav = parseWavBytes(allBytes, targetSampleRate)
                if (wav != null) return@withContext wav
            }
        }

        // General MediaExtractor + MediaCodec decode for MP3, M4A, AAC, OGG, FLAC, WAV
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        require(trackIndex >= 0 && format != null) { "No audio track found in selected file" }
        extractor.selectTrack(trackIndex)

        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else targetSampleRate
        var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else 1

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmStream = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)!!
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)
                        pcmStream.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }

        val rawBytes = pcmStream.toByteArray()
        val shortCount = rawBytes.size / 2
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = shortCount / max(1, channels)
        val monoSrc = FloatArray(frameCount)
        for (i in 0 until frameCount) {
            var sum = 0f
            for (c in 0 until channels) {
                sum += bb.short / 32768f
            }
            monoSrc[i] = sum / channels
        }

        val resampled = resampleLinear(monoSrc, srcSampleRate, targetSampleRate)
        val durSec = resampled.size.toFloat() / targetSampleRate
        DecodedAudio(
            samplesMono = resampled,
            sampleRate = targetSampleRate,
            durationSec = durSec,
            waveformPeaks = extractPeaks(resampled, 96)
        )
    }

    fun loadWavFileMono(file: File, targetSampleRate: Int): DecodedAudio? {
        if (!file.exists()) return null
        val bytes = FileInputStream(file).use { it.readBytes() }
        return parseWavBytes(bytes, targetSampleRate)
    }

    fun parseWavBytes(bytes: ByteArray, targetSampleRate: Int): DecodedAudio? {
        if (bytes.size < 44) return null
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 1
        var srcSr = targetSampleRate
        var bitsPerSample = 16
        var audioFormat = 1
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = bb.getInt(pos + 4)
            val next = pos + 8 + size + (size and 1)
            when (id) {
                "fmt " -> {
                    audioFormat = bb.getShort(pos + 8).toInt() and 0xFFFF
                    channels = bb.getShort(pos + 10).toInt() and 0xFFFF
                    srcSr = bb.getInt(pos + 12)
                    bitsPerSample = bb.getShort(pos + 22).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = pos + 8
                    dataSize = min(size, bytes.size - dataOffset)
                }
            }
            if (next <= pos) break
            pos = next
        }
        if (dataOffset < 0 || dataSize <= 0) return null

        val bytesPerSample = max(1, bitsPerSample / 8)
        val totalFrames = dataSize / (bytesPerSample * max(1, channels))
        val mono = FloatArray(totalFrames)
        var cursor = dataOffset

        for (i in 0 until totalFrames) {
            var sum = 0f
            for (c in 0 until channels) {
                val sample = when {
                    audioFormat == 3 && bitsPerSample == 32 -> bb.getFloat(cursor)
                    bitsPerSample == 16 -> bb.getShort(cursor) / 32768f
                    bitsPerSample == 24 -> {
                        val b0 = bytes[cursor].toInt() and 0xFF
                        val b1 = bytes[cursor + 1].toInt() and 0xFF
                        val b2 = bytes[cursor + 2].toInt()
                        val v = (b2 shl 16) or (b1 shl 8) or b0
                        v / 8388608f
                    }
                    bitsPerSample == 32 -> bb.getInt(cursor) / 2147483648f
                    else -> ((bytes[cursor].toInt() and 0xFF) - 128) / 128f
                }
                sum += sample
                cursor += bytesPerSample
            }
            mono[i] = sum / channels
        }

        val resampled = resampleLinear(mono, srcSr, targetSampleRate)
        return DecodedAudio(
            samplesMono = resampled,
            sampleRate = targetSampleRate,
            durationSec = resampled.size.toFloat() / targetSampleRate,
            waveformPeaks = extractPeaks(resampled, 96)
        )
    }

    fun writeMonoWav(file: File, samples: FloatArray, sampleRate: Int) {
        file.parentFile?.mkdirs()
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // Mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(dataSize)

        FileOutputStream(file).use { out ->
            out.write(header.array())
            val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                val pcm = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                buf.putShort(pcm)
            }
            out.write(buf.array())
        }
    }

    fun applyNoiseReduction(samples: FloatArray, amount: Float): FloatArray {
        if (amount <= 0.01f || samples.isEmpty()) return samples
        // Estimate noise floor from quietest 15% of blocks
        val blockSize = 256
        val blocks = samples.size / blockSize
        if (blocks < 4) return samples
        val rmsList = FloatArray(blocks) { b ->
            var sum = 0f
            val start = b * blockSize
            for (i in start until start + blockSize) {
                sum += abs(samples[i])
            }
            sum / blockSize
        }
        val sorted = rmsList.sortedArray()
        val floor = sorted[(blocks * 0.15f).toInt().coerceIn(0, blocks - 1)]
        val threshold = floor * (1.2f + amount * 3.5f)
        val out = FloatArray(samples.size)
        var gain = 1f
        for (i in samples.indices) {
            val env = abs(samples[i])
            val target = if (env < threshold) (1f - amount * 0.92f) else 1f
            gain = gain * 0.985f + target * 0.015f
            out[i] = samples[i] * gain
        }
        return out
    }

    fun resampleLinear(src: FloatArray, srcSr: Int, dstSr: Int): FloatArray {
        if (srcSr == dstSr || src.isEmpty()) return src
        val ratio = srcSr.toDouble() / dstSr.toDouble()
        val dstLen = max(1, (src.size / ratio).toInt())
        val out = FloatArray(dstLen)
        for (i in 0 until dstLen) {
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, src.size - 1)
            val next = min(idx + 1, src.size - 1)
            val frac = (pos - idx).toFloat()
            out[i] = src[idx] * (1f - frac) + src[next] * frac
        }
        return out
    }

    fun extractPeaks(samples: FloatArray, buckets: Int): List<Float> {
        if (samples.isEmpty() || buckets <= 0) return List(buckets) { 0f }
        val step = max(1, samples.size / buckets)
        val peaks = ArrayList<Float>(buckets)
        for (b in 0 until buckets) {
            val start = b * step
            val end = min(samples.size, start + step)
            var peak = 0f
            for (i in start until end) {
                val a = abs(samples[i])
                if (a > peak) peak = a
            }
            peaks.add(peak.coerceIn(0f, 1f))
        }
        return peaks
    }
}
