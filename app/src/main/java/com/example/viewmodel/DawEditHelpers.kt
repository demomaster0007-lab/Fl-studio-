package com.example.viewmodel

import com.example.model.ArpMode
import com.example.model.ChordType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.MusicalScale
import com.example.model.PianoNote
import kotlin.math.roundToInt
import kotlin.random.Random

enum class StudioWorkspace(val title: String, val shortLabel: String) {
    PLAYLIST("Playlist", "Playlist"),
    SEQUENCER("Step Seq", "Beats"),
    PIANO_ROLL("Piano Roll", "Piano"),
    RACK_SYNTH("Instruments", "Rack"),
    MIXER("Mixer & FX", "Mixer"),
    VOCAL_MIDI("Studio & MIDI", "Rec/MIDI")
}

enum class SnapGrid(val label: String, val beats: Float) {
    BAR("1 Bar", 4f),
    HALF("1/2", 2f),
    BEAT("1/4", 1f),
    EIGHTH("1/8", 0.5f),
    SIXTEENTH("1/16", 0.25f),
    THIRTY_SECOND("1/32", 0.125f),
    TRIPLET("1/8T", 1f / 3f)
}

enum class MixerPreset(val title: String) {
    CLEAN_BALANCE("Clean Balance"),
    PUNCHY_MASTER("Punchy Club Master"),
    VOCAL_PRESENCE("Vocal Presence"),
    WARM_ANALOG("Warm Analog")
}

object DawEditHelpers {

    fun quantizeNotes(notes: List<PianoNote>, gridBeats: Float): List<PianoNote> {
        if (gridBeats <= 0f) return notes
        return notes.map { n ->
            val qStart = (n.startBeat / gridBeats).roundToInt() * gridBeats
            val qDur = ((n.durationBeats / gridBeats).roundToInt().coerceAtLeast(1)) * gridBeats
            n.copy(startBeat = qStart.coerceAtLeast(0f), durationBeats = qDur)
        }
    }

    fun generateChordNotes(
        rootMidi: Int,
        chordType: ChordType,
        startBeat: Float,
        durationBeats: Float
    ): List<PianoNote> = chordType.intervals.map { interval ->
        PianoNote(
            pitch = (rootMidi + interval).coerceIn(21, 108),
            startBeat = startBeat,
            durationBeats = durationBeats,
            velocity = 0.82f
        )
    }

    fun generateProgressionNotes(
        rootMidi: Int,
        scale: MusicalScale,
        bars: Int = 4
    ): List<PianoNote> {
        val degrees = when (scale) {
            MusicalScale.NATURAL_MINOR, MusicalScale.HARMONIC_MINOR, MusicalScale.DORIAN ->
                listOf(0, 8, 3, 7) // i - VI - iv - v
            else ->
                listOf(0, 7, 9, 5) // I - V - vi - IV
        }
        val notes = ArrayList<PianoNote>()
        for (bar in 0 until bars) {
            val deg = degrees[bar % degrees.size]
            val isMinor = (scale != MusicalScale.MAJOR && (deg == 0 || deg == 3 || deg == 7)) ||
                (scale == MusicalScale.MAJOR && (deg == 9 || deg == 2 || deg == 4))
            val intervals = if (isMinor) listOf(0, 3, 7) else listOf(0, 4, 7)
            for (iv in intervals) {
                notes.add(
                    PianoNote(
                        pitch = (rootMidi + deg + iv).coerceIn(21, 108),
                        startBeat = bar * 2f,
                        durationBeats = 1.85f,
                        velocity = 0.78f
                    )
                )
            }
        }
        return notes
    }

    fun generateArpeggioFromNotes(
        sourceNotes: List<PianoNote>,
        mode: ArpMode,
        stepBeats: Float = 0.25f,
        octaves: Int = 2,
        totalBeats: Float = 4f
    ): List<PianoNote> {
        val basePitches = sourceNotes.map { it.pitch }.distinct().sorted()
        if (basePitches.isEmpty()) return emptyList()

        val expanded = ArrayList<Int>()
        for (oct in 0 until octaves.coerceIn(1, 3)) {
            for (p in basePitches) {
                val cand = p + oct * 12
                if (cand in 21..108) expanded.add(cand)
            }
        }
        if (expanded.isEmpty()) return emptyList()

        val sequence = when (mode) {
            ArpMode.UP -> expanded
            ArpMode.DOWN -> expanded.reversed()
            ArpMode.UP_DOWN -> if (expanded.size > 1) expanded + expanded.dropLast(1).drop(1).reversed() else expanded
            ArpMode.RANDOM -> expanded
        }

        val out = ArrayList<PianoNote>()
        var beat = 0f
        var idx = 0
        val rng = Random(System.currentTimeMillis())
        while (beat < totalBeats - 0.01f) {
            val pitch = if (mode == ArpMode.RANDOM) sequence[rng.nextInt(sequence.size)] else sequence[idx % sequence.size]
            out.add(
                PianoNote(
                    pitch = pitch,
                    startBeat = beat,
                    durationBeats = (stepBeats * 0.85f).coerceAtLeast(0.1f),
                    velocity = if (idx % 4 == 0) 0.9f else 0.72f
                )
            )
            beat += stepBeats
            idx++
        }
        return out
    }

    fun effectsForMixerPreset(preset: MixerPreset): List<EffectSlot> = when (preset) {
        MixerPreset.CLEAN_BALANCE -> listOf(
            EffectSlot(type = EffectType.PARAMETRIC_EQ, enabled = true),
            EffectSlot(type = EffectType.LIMITER, enabled = true)
        )
        MixerPreset.PUNCHY_MASTER -> listOf(
            EffectSlot(
                type = EffectType.PARAMETRIC_EQ,
                enabled = true,
                params = mapOf(
                    "lowGain" to 2.5f, "lowFreq" to 85f,
                    "mid1Gain" to -1.2f, "mid1Freq" to 420f, "mid1Q" to 1.2f,
                    "mid2Gain" to 1.8f, "mid2Freq" to 3200f, "mid2Q" to 1.1f,
                    "highGain" to 2.2f, "highFreq" to 10500f
                )
            ),
            EffectSlot(
                type = EffectType.COMPRESSOR,
                enabled = true,
                params = mapOf("thresholdDb" to -14f, "ratio" to 3.2f, "attackMs" to 12f, "releaseMs" to 90f, "makeupDb" to 2.5f, "sidechainAmount" to 0f)
            ),
            EffectSlot(type = EffectType.STEREO_ENHANCER, enabled = true),
            EffectSlot(type = EffectType.LIMITER, enabled = true, params = mapOf("ceilingDb" to -0.2f, "driveDb" to 3.5f))
        )
        MixerPreset.VOCAL_PRESENCE -> listOf(
            EffectSlot(type = EffectType.NOISE_GATE, enabled = true),
            EffectSlot(type = EffectType.PITCH_CORRECTION, enabled = true),
            EffectSlot(
                type = EffectType.PARAMETRIC_EQ,
                enabled = true,
                params = mapOf(
                    "lowGain" to -4f, "lowFreq" to 110f,
                    "mid1Gain" to -1.5f, "mid1Freq" to 320f, "mid1Q" to 1.4f,
                    "mid2Gain" to 3.5f, "mid2Freq" to 3500f, "mid2Q" to 1.1f,
                    "highGain" to 2.5f, "highFreq" to 10000f
                )
            ),
            EffectSlot(type = EffectType.COMPRESSOR, enabled = true),
            EffectSlot(type = EffectType.REVERB, enabled = true, mix = 0.25f)
        )
        MixerPreset.WARM_ANALOG -> listOf(
            EffectSlot(type = EffectType.DISTORTION, enabled = true, mix = 0.3f, params = mapOf("drive" to 0.25f, "tone" to 0.55f, "mode" to 0f)),
            EffectSlot(type = EffectType.CHORUS, enabled = true, mix = 0.22f),
            EffectSlot(type = EffectType.LIMITER, enabled = true)
        )
    }

    fun noteName(midi: Int): String {
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val octave = (midi / 12) - 1
        return "${names[((midi % 12) + 12) % 12]}$octave"
    }
}
