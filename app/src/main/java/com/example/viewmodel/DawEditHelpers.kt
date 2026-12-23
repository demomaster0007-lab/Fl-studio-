package com.example.viewmodel

import com.example.model.ArpMode
import com.example.model.ChordType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.MusicalScale
import com.example.model.PianoNote
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

import androidx.compose.ui.graphics.Color
import com.example.model.AutomationPoint
import kotlin.math.PI
import kotlin.math.sin

enum class StudioWorkspace(val title: String, val shortLabel: String) {
    PLAYLIST("Playlist", "Playlist"),
    SEQUENCER("Channel Rack", "Rack"),
    PIANO_ROLL("Piano Roll", "Piano"),
    RACK_SYNTH("Synth / Inst", "Synth"),
    MIXER("Mixer & FX", "Mixer"),
    AUDIO_EDITOR("Edison Editor", "Edison"),
    MASTERING("Mastering", "Master"),
    VOCAL_MIDI("Studio & MIDI", "Rec/MIDI"),
    AI_STUDIO("AI Studio & Stems", "AI Studio")
}

enum class StudioThemeAccent(val title: String, val color: Color) {
    AMBER("Amber Studio", Color(0xFFFF8C2B)),
    CYAN("Cyber Cyan", Color(0xFF00E5FF)),
    EMERALD("Emerald Rack", Color(0xFF22E58A)),
    VIOLET("Neon Violet", Color(0xFFA77BFF)),
    CRIMSON("Crimson Analog", Color(0xFFFF3B5C))
}

enum class BrowserSortMode(val label: String) {
    NAME("Name"),
    BPM("BPM"),
    KEY("Key"),
    RECENT("Recent")
}

enum class MasteringPresetTarget(val label: String, val targetLufs: Float) {
    SPOTIFY_14("Spotify (-14 LUFS)", -14f),
    APPLE_16("Apple (-16 LUFS)", -16f),
    YOUTUBE_14("YouTube (-14 LUFS)", -14f),
    CLUB_9("Club Master (-9 LUFS)", -9f)
}

enum class ShortcutAction(val label: String, val defaultKey: String) {
    PLAY_PAUSE("Play / Pause", "Space"),
    TOGGLE_RECORD("Arm Record", "R"),
    UNDO("Undo", "Ctrl+Z"),
    REDO("Redo", "Ctrl+Y"),
    TOGGLE_BROWSER("Toggle Browser", "B"),
    TOGGLE_PIANO("Live Keyboard", "K"),
    TOGGLE_FULLSCREEN("Fullscreen", "F11"),
    SAVE_PROJECT("Save Project", "Ctrl+S")
}

data class DawShortcutConfig(
    val bindings: Map<ShortcutAction, String> = ShortcutAction.entries.associateWith { it.defaultKey }
) {
    fun keyFor(action: ShortcutAction): String = bindings[action] ?: action.defaultKey
}

enum class WorkspaceLayoutMode(val label: String) {
    TABS_DOCKED("Tabbed"),
    SPLIT_DUAL("Split View"),
    DESKTOP_FLOATING("Desktop Win")
}

enum class PianoPropertyLane(val label: String) {
    VELOCITY("Vel"),
    PAN("Pan"),
    PITCH_MOD("Pitch"),
    RELEASE_RATE("Rel"),
    MOD_WHEEL("Mod")
}

data class FloatingWindowState(
    val workspace: StudioWorkspace,
    val xFraction: Float = 0.04f,
    val yFraction: Float = 0.04f,
    val widthFraction: Float = 0.56f,
    val heightFraction: Float = 0.68f,
    val minimized: Boolean = false,
    val maximized: Boolean = false,
    val zOrder: Int = 0
)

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

    fun humanizeNotes(notes: List<PianoNote>, amount: Float = 0.5f): List<PianoNote> {
        val rng = Random(System.currentTimeMillis())
        return notes.map { n ->
            val timeShift = (rng.nextFloat() * 2f - 1f) * 0.045f * amount
            val velShift = (rng.nextFloat() * 2f - 1f) * 0.18f * amount
            n.copy(
                startBeat = max(0f, n.startBeat + timeShift),
                velocity = (n.velocity + velShift).coerceIn(0.2f, 1f)
            )
        }
    }

    fun strumNotes(notes: List<PianoNote>, stepOffsetBeats: Float = 0.045f): List<PianoNote> {
        val sorted = notes.sortedWith(compareBy({ it.startBeat }, { it.pitch }))
        var lastStart = -999f
        var chordIdx = 0
        return sorted.map { n ->
            if (kotlin.math.abs(n.startBeat - lastStart) < 0.02f) {
                chordIdx++
            } else {
                chordIdx = 0
                lastStart = n.startBeat
            }
            val delay = chordIdx * stepOffsetBeats
            n.copy(
                startBeat = n.startBeat + delay,
                durationBeats = max(0.125f, n.durationBeats - delay * 0.5f)
            )
        }
    }

    fun randomizeNotes(notes: List<PianoNote>, scale: MusicalScale, rootMidi: Int): List<PianoNote> {
        val rng = Random(System.currentTimeMillis())
        return notes.map { n ->
            val vel = (0.45f + rng.nextFloat() * 0.52f).coerceIn(0.1f, 1f)
            val pan = (rng.nextFloat() * 2f - 1f) * 0.45f
            val candPitch = (n.pitch + rng.nextInt(-2, 3)).coerceIn(24, 108)
            val pc = ((candPitch - rootMidi) % 12 + 12) % 12
            val finalPitch = if (pc in scale.intervals) candPitch else n.pitch
            n.copy(pitch = finalPitch, velocity = vel, pan = pan)
        }
    }

    fun chopNoteRepeat(note: PianoNote, subdivisions: Int = 4): List<PianoNote> {
        val sub = subdivisions.coerceIn(2, 8)
        val segDur = note.durationBeats / sub
        return List(sub) { idx ->
            note.copy(
                id = UUID.randomUUID().toString(),
                startBeat = note.startBeat + idx * segDur,
                durationBeats = max(0.0625f, segDur * 0.9f),
                velocity = (note.velocity * (0.75f + 0.25f * (idx.toFloat() / sub))).coerceIn(0.1f, 1f)
            )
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
                listOf(0, 8, 3, 7)
            else ->
                listOf(0, 7, 9, 5)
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
            EffectSlot(type = EffectType.MULTIBAND_COMPRESSOR, enabled = true),
            EffectSlot(type = EffectType.STEREO_ENHANCER, enabled = true),
            EffectSlot(type = EffectType.LIMITER, enabled = true, params = mapOf("ceilingDb" to -0.2f, "driveDb" to 3.5f))
        )
        MixerPreset.VOCAL_PRESENCE -> listOf(
            EffectSlot(type = EffectType.NOISE_GATE, enabled = true),
            EffectSlot(type = EffectType.DE_ESSER, enabled = true),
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
            EffectSlot(type = EffectType.TAPE_SIMULATION, enabled = true, mix = 0.7f),
            EffectSlot(type = EffectType.ANALOG_SIMULATION, enabled = true, mix = 0.6f),
            EffectSlot(type = EffectType.CHORUS, enabled = true, mix = 0.22f),
            EffectSlot(type = EffectType.LIMITER, enabled = true)
        )
    }

    fun generateRandomMelody(
        rootMidi: Int,
        scale: MusicalScale,
        bars: Int = 2,
        stepBeats: Float = 0.5f,
        seed: Long = System.currentTimeMillis()
    ): List<PianoNote> {
        val rng = Random(seed)
        val scaleNotes = ArrayList<Int>()
        for (oct in 0..1) {
            for (iv in scale.intervals.sorted()) {
                val p = (rootMidi + oct * 12 + iv).coerceIn(36, 96)
                scaleNotes.add(p)
            }
        }
        if (scaleNotes.isEmpty()) return emptyList()
        val totalBeats = bars.coerceIn(1, 8) * 4f
        val notes = ArrayList<PianoNote>()
        var beat = 0f
        var curIdx = scaleNotes.size / 2
        while (beat < totalBeats - 0.01f) {
            val rest = rng.nextFloat() < 0.22f
            val stepShift = rng.nextInt(-2, 3)
            curIdx = (curIdx + stepShift).coerceIn(0, scaleNotes.lastIndex)
            val dur = if (rng.nextFloat() < 0.3f) stepBeats * 2f else stepBeats * 0.9f
            if (!rest) {
                notes.add(
                    PianoNote(
                        pitch = scaleNotes[curIdx],
                        startBeat = beat,
                        durationBeats = min(dur, totalBeats - beat).coerceAtLeast(0.125f),
                        velocity = (0.62f + rng.nextFloat() * 0.34f).coerceIn(0.2f, 1f)
                    )
                )
            }
            beat += stepBeats
        }
        return notes
    }

    fun generateEuclideanSteps(hits: Int, totalSteps: Int, rotation: Int = 0): List<Boolean> {
        val n = totalSteps.coerceIn(4, 64)
        val k = hits.coerceIn(0, n)
        if (k == 0) return List(n) { false }
        if (k == n) return List(n) { true }
        val base = List(n) { i -> ((i * k) % n) < k }
        val rot = ((rotation % n) + n) % n
        return List(n) { i -> base[(i - rot + n) % n] }
    }

    fun generateAutomationLfoPoints(
        totalBeats: Float = 16f,
        cyclesPerBar: Float = 1f,
        depth: Float = 0.35f,
        center: Float = 0.55f,
        shape: String = "Sine"
    ): List<AutomationPoint> {
        val pts = ArrayList<AutomationPoint>()
        val step = 0.5f
        val freqPerBeat = cyclesPerBar / 4f
        var beat = 0f
        while (beat <= totalBeats + 0.001f) {
            val phase = (beat * freqPerBeat) % 1f
            val wave = when (shape) {
                "Triangle" -> 1f - 4f * kotlin.math.abs(phase - 0.5f)
                "Saw" -> 2f * phase - 1f
                "Square" -> if (phase < 0.5f) 1f else -1f
                else -> sin(2.0 * PI * phase).toFloat()
            }
            val valNorm = (center + wave * depth * 0.5f).coerceIn(0f, 1f)
            pts.add(AutomationPoint(beat = beat, value = valNorm))
            beat += step
        }
        return pts
    }

    fun noteName(midi: Int): String {
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val octave = (midi / 12) - 1
        return "${names[((midi % 12) + 12) % 12]}$octave"
    }
}
