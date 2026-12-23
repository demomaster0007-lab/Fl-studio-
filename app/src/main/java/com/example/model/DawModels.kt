package com.example.model

import com.squareup.moshi.JsonClass
import java.util.UUID

enum class InstrumentCategory {
    PIANO, BASS, GUITAR, STRINGS_WINDS, SYNTH_KEYS, DRUMS_FX
}

enum class InstrumentType(
    val displayName: String,
    val category: InstrumentCategory,
    val defaultOctave: Int = 4
) {
    GRAND_PIANO("Grand Piano", InstrumentCategory.PIANO, 4),
    ELECTRIC_PIANO("Electric Piano", InstrumentCategory.PIANO, 4),
    ACOUSTIC_PIANO("Acoustic Piano", InstrumentCategory.PIANO, 4),
    SYNTH_PIANO("Synth Piano", InstrumentCategory.PIANO, 4),
    BASS("Bass", InstrumentCategory.BASS, 2),
    ELECTRIC_BASS("Electric Bass", InstrumentCategory.BASS, 2),
    SYNTH_BASS("Synth Bass", InstrumentCategory.BASS, 2),
    ACOUSTIC_GUITAR("Acoustic Guitar", InstrumentCategory.GUITAR, 3),
    ELECTRIC_GUITAR("Electric Guitar", InstrumentCategory.GUITAR, 3),
    STRINGS("Strings", InstrumentCategory.STRINGS_WINDS, 4),
    VIOLIN("Violin", InstrumentCategory.STRINGS_WINDS, 4),
    CELLO("Cello", InstrumentCategory.STRINGS_WINDS, 3),
    FLUTE("Flute", InstrumentCategory.STRINGS_WINDS, 5),
    ORGAN("Organ", InstrumentCategory.SYNTH_KEYS, 4),
    SYNTHESIZER("Synthesizer", InstrumentCategory.SYNTH_KEYS, 4),
    PADS("Pads", InstrumentCategory.SYNTH_KEYS, 4),
    CHOIR("Choir", InstrumentCategory.STRINGS_WINDS, 4),
    BRASS("Brass", InstrumentCategory.STRINGS_WINDS, 4),
    DRUMS("Drums", InstrumentCategory.DRUMS_FX, 3),
    PERCUSSION("Percussion", InstrumentCategory.DRUMS_FX, 3),
    SOUND_EFFECTS("Sound Effects", InstrumentCategory.DRUMS_FX, 4)
}

enum class SynthWaveform(val label: String) {
    SINE("Sine"),
    TRIANGLE("Triangle"),
    SAW("Saw"),
    SQUARE("Square"),
    SUPERSAW("SuperSaw"),
    NOISE("Noise")
}

enum class SynthFilterType(val label: String) {
    LOWPASS("LP 24dB"),
    HIGHPASS("HP 12dB"),
    BANDPASS("BP 12dB")
}

enum class LfoTarget(val label: String) {
    FILTER_CUTOFF("Cutoff"),
    PITCH("Pitch"),
    AMP("Amp")
}

@JsonClass(generateAdapter = true)
data class SynthConfig(
    val presetName: String = "Init Studio Lead",
    val osc1Waveform: SynthWaveform = SynthWaveform.SAW,
    val osc2Waveform: SynthWaveform = SynthWaveform.SQUARE,
    val osc2Mix: Float = 0.35f,
    val osc2Octave: Int = 0,
    val unisonVoices: Int = 3,
    val detuneCents: Float = 14f,
    val attackSec: Float = 0.015f,
    val decaySec: Float = 0.35f,
    val sustainLevel: Float = 0.7f,
    val releaseSec: Float = 0.25f,
    val filterType: SynthFilterType = SynthFilterType.LOWPASS,
    val cutoffHz: Float = 4200f,
    val resonance: Float = 0.25f,
    val filterEnvAmount: Float = 0.35f,
    val lfoRateHz: Float = 2.5f,
    val lfoDepth: Float = 0.0f,
    val lfoTarget: LfoTarget = LfoTarget.FILTER_CUTOFF,
    val glideSec: Float = 0.0f,
    val layerInstrument: InstrumentType? = null,
    val layerMix: Float = 0.35f
)

enum class DrumKitType(val displayName: String) {
    TRAP_808("808 Trap Kit"),
    STUDIO_ACOUSTIC("Studio Acoustic"),
    ELECTRO_909("Electro 909"),
    LOFI_BOOM("Lo-Fi Boom")
}

enum class DrumVoiceType(val displayName: String, val midiNote: Int) {
    KICK("Kick", 36),
    SUB_808("808 Sub", 35),
    SNARE("Snare", 38),
    CLAP("Clap", 39),
    CLOSED_HAT("Closed Hat", 42),
    OPEN_HAT("Open Hat", 46),
    PERC("Rim / Perc", 37),
    CRASH("Crash / FX", 49)
}

@JsonClass(generateAdapter = true)
data class DrumStep(
    val active: Boolean = false,
    val velocity: Float = 0.85f,
    val pitchOffset: Int = 0
)

@JsonClass(generateAdapter = true)
data class DrumLane(
    val id: String = UUID.randomUUID().toString(),
    val voiceType: DrumVoiceType,
    val customName: String = voiceType.displayName,
    val customSamplePath: String? = null,
    val volume: Float = 0.85f,
    val pan: Float = 0f,
    val pitchSemitones: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val steps: List<DrumStep> = List(16) { DrumStep() }
)

@JsonClass(generateAdapter = true)
data class PianoNote(
    val id: String = UUID.randomUUID().toString(),
    val pitch: Int, // MIDI 21..108
    val startBeat: Float,
    val durationBeats: Float,
    val velocity: Float = 0.85f
)

@JsonClass(generateAdapter = true)
data class Pattern(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Pattern 1",
    val stepCount: Int = 16, // 16, 32, 64
    val swing: Float = 0f, // 0..0.75
    val kitType: DrumKitType = DrumKitType.TRAP_808,
    val drumLanes: List<DrumLane> = defaultDrumLanes(16),
    val notesByTrackId: Map<String, List<PianoNote>> = emptyMap()
) {
    val lengthBeats: Float get() = stepCount / 4f
}

fun defaultDrumLanes(stepCount: Int = 16): List<DrumLane> = listOf(
    DrumLane(voiceType = DrumVoiceType.KICK, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.SUB_808, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.SNARE, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.CLAP, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.CLOSED_HAT, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.OPEN_HAT, steps = List(stepCount) { DrumStep() }),
    DrumLane(voiceType = DrumVoiceType.PERC, steps = List(stepCount) { DrumStep() })
)

@JsonClass(generateAdapter = true)
data class AudioClip(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val filePath: String,
    val startBeat: Float = 0f,
    val durationBeats: Float = 4f,
    val trimStartSec: Float = 0f,
    val trimEndSec: Float = 4f,
    val sourceDurationSec: Float = 4f,
    val gain: Float = 1.0f,
    val fadeInBeats: Float = 0.05f,
    val fadeOutBeats: Float = 0.05f,
    val loopEnabled: Boolean = false,
    val pitchSemitones: Float = 0f,
    val timeStretchRatio: Float = 1.0f, // 0.5..2.0
    val noiseReduction: Float = 0f,
    val waveformPeaks: List<Float> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaylistClip(
    val id: String = UUID.randomUUID().toString(),
    val patternId: String,
    val startBeat: Float,
    val durationBeats: Float
)

enum class AutomationTarget(val label: String, val unit: String) {
    VOLUME("Volume", "%"),
    PAN("Pan", "L/R"),
    PITCH("Pitch", "st"),
    FILTER_CUTOFF("Filter Cutoff", "Hz"),
    FX_MIX("FX Wet Mix", "%")
}

@JsonClass(generateAdapter = true)
data class AutomationPoint(
    val id: String = UUID.randomUUID().toString(),
    val beat: Float,
    val value: Float, // normalized 0..1
    val curveTension: Float = 0f // -1..1
)

@JsonClass(generateAdapter = true)
data class AutomationLane(
    val id: String = UUID.randomUUID().toString(),
    val targetTrackId: String,
    val target: AutomationTarget,
    val enabled: Boolean = true,
    val points: List<AutomationPoint> = listOf(
        AutomationPoint(beat = 0f, value = 0.8f),
        AutomationPoint(beat = 8f, value = 0.8f)
    )
)

enum class EffectType(val displayName: String, val category: String) {
    PARAMETRIC_EQ("Parametric EQ", "EQ"),
    GRAPHIC_EQ("8-Band Graphic EQ", "EQ"),
    COMPRESSOR("Compressor / Sidechain", "Dynamics"),
    LIMITER("Mastering Limiter", "Dynamics"),
    REVERB("Studio Reverb", "Space"),
    DELAY("Stereo Echo / Delay", "Space"),
    CHORUS("Analog Chorus", "Modulation"),
    FLANGER("Jet Flanger", "Modulation"),
    PHASER("4-Stage Phaser", "Modulation"),
    DISTORTION("Tube Saturation / Dist", "Drive"),
    FILTER("Resonant Filter", "Filter"),
    STEREO_ENHANCER("Stereo Enhancer", "Imaging"),
    NOISE_GATE("Vocal Noise Gate", "Dynamics"),
    AUTO_PAN("Auto-Pan", "Modulation"),
    PITCH_CORRECTION("Pitch Correction", "Vocal")
}

@JsonClass(generateAdapter = true)
data class EffectSlot(
    val id: String = UUID.randomUUID().toString(),
    val type: EffectType,
    val enabled: Boolean = true,
    val mix: Float = 1.0f, // 0..1
    val params: Map<String, Float> = defaultParamsForEffect(type),
    val sidechainSourceTrackId: String? = null
)

fun defaultParamsForEffect(type: EffectType): Map<String, Float> = when (type) {
    EffectType.PARAMETRIC_EQ -> mapOf(
        "lowGain" to 0f, "lowFreq" to 110f,
        "mid1Gain" to 0f, "mid1Freq" to 650f, "mid1Q" to 1.2f,
        "mid2Gain" to 0f, "mid2Freq" to 2800f, "mid2Q" to 1.2f,
        "highGain" to 0f, "highFreq" to 9000f
    )
    EffectType.GRAPHIC_EQ -> mapOf(
        "b0" to 0f, "b1" to 0f, "b2" to 0f, "b3" to 0f,
        "b4" to 0f, "b5" to 0f, "b6" to 0f, "b7" to 0f
    )
    EffectType.COMPRESSOR -> mapOf(
        "thresholdDb" to -16f, "ratio" to 4f, "attackMs" to 10f,
        "releaseMs" to 120f, "makeupDb" to 2f, "sidechainAmount" to 0f
    )
    EffectType.LIMITER -> mapOf("ceilingDb" to -0.3f, "driveDb" to 2f)
    EffectType.REVERB -> mapOf("roomSize" to 0.55f, "damping" to 0.45f, "preDelayMs" to 18f)
    EffectType.DELAY -> mapOf("timeMs" to 375f, "feedback" to 0.4f, "highCutHz" to 5500f, "pingPong" to 1f)
    EffectType.CHORUS -> mapOf("rateHz" to 1.2f, "depth" to 0.5f)
    EffectType.FLANGER -> mapOf("rateHz" to 0.45f, "depth" to 0.6f, "feedback" to 0.45f)
    EffectType.PHASER -> mapOf("rateHz" to 0.6f, "depth" to 0.7f, "feedback" to 0.4f)
    EffectType.DISTORTION -> mapOf("drive" to 0.35f, "tone" to 0.65f, "mode" to 0f)
    EffectType.FILTER -> mapOf("cutoffHz" to 3500f, "resonance" to 0.3f, "mode" to 0f)
    EffectType.STEREO_ENHANCER -> mapOf("width" to 1.35f, "haasMs" to 4f)
    EffectType.NOISE_GATE -> mapOf("thresholdDb" to -42f, "attackMs" to 4f, "releaseMs" to 90f)
    EffectType.AUTO_PAN -> mapOf("rateHz" to 1.5f, "depth" to 0.7f)
    EffectType.PITCH_CORRECTION -> mapOf("retuneSpeed" to 0.75f, "rootNote" to 0f, "scale" to 0f)
}

enum class BusRoute(val label: String) {
    MASTER("Master"),
    BUS_A("Drum Bus"),
    BUS_B("Vocal Bus")
}

@JsonClass(generateAdapter = true)
data class MixerChannel(
    val id: String,
    val name: String,
    val volume: Float = 0.82f, // 0..1.25 (1.0 = +0dB? Let's map 0.8 = 0dB, 1.0 = +3dB)
    val pan: Float = 0f, // -1..1
    val stereoWidth: Float = 1.0f, // 0..2
    val muted: Boolean = false,
    val solo: Boolean = false,
    val sendA: Float = 0f, // Reverb Send
    val sendB: Float = 0f, // Delay Send
    val route: BusRoute = BusRoute.MASTER,
    val effects: List<EffectSlot> = emptyList()
)

enum class TrackType(val label: String) {
    DRUMS("Drum Rack"),
    INSTRUMENT("Instrument"),
    AUDIO("Audio / Vocal")
}

@JsonClass(generateAdapter = true)
data class StudioTrack(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: TrackType,
    val colorIndex: Int = 0,
    val groupName: String = "Main",
    val instrument: InstrumentType = InstrumentType.GRAND_PIANO,
    val synthConfig: SynthConfig = SynthConfig(),
    val armedForRecording: Boolean = false,
    val mixerChannelId: String = id,
    val playlistClips: List<PlaylistClip> = emptyList(),
    val audioClips: List<AudioClip> = emptyList(),
    val customSamplePath: String? = null
)

@JsonClass(generateAdapter = true)
data class SongMarker(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val beat: Float,
    val colorIndex: Int = 0
)

enum class MusicalScale(val displayName: String, val intervals: Set<Int>) {
    CHROMATIC("Chromatic", setOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)),
    MAJOR("Major", setOf(0, 2, 4, 5, 7, 9, 11)),
    NATURAL_MINOR("Natural Minor", setOf(0, 2, 3, 5, 7, 8, 10)),
    HARMONIC_MINOR("Harmonic Minor", setOf(0, 2, 3, 5, 7, 8, 11)),
    PENTATONIC_MINOR("Minor Pentatonic", setOf(0, 3, 5, 7, 10)),
    PENTATONIC_MAJOR("Major Pentatonic", setOf(0, 2, 4, 7, 9)),
    DORIAN("Dorian", setOf(0, 2, 3, 5, 7, 9, 10)),
    BLUES("Blues", setOf(0, 3, 5, 6, 7, 10))
}

enum class ChordType(val displayName: String, val intervals: List<Int>) {
    MAJOR("Major", listOf(0, 4, 7)),
    MINOR("Minor", listOf(0, 3, 7)),
    MAJ7("Maj7", listOf(0, 4, 7, 11)),
    MIN7("Min7", listOf(0, 3, 7, 10)),
    DOM7("Dom7", listOf(0, 4, 7, 10)),
    SUS4("Sus4", listOf(0, 5, 7)),
    DIM("Dim", listOf(0, 3, 6))
}

enum class ArpMode(val displayName: String) {
    UP("Up"),
    DOWN("Down"),
    UP_DOWN("Up-Down"),
    RANDOM("Random")
}

@JsonClass(generateAdapter = true)
data class MidiMapping(
    val id: String = UUID.randomUUID().toString(),
    val ccNumber: Int,
    val channel: Int = -1, // -1 any
    val targetLabel: String,
    val trackId: String,
    val paramType: String // "VOLUME", "PAN", "CUTOFF", "RESONANCE", "SEND_A"
)

@JsonClass(generateAdapter = true)
data class DawProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled Studio Session",
    val bpm: Float = 124f,
    val timeSigNumerator: Int = 4,
    val timeSigDenominator: Int = 4,
    val loopEnabled: Boolean = true,
    val loopStartBeat: Float = 0f,
    val loopEndBeat: Float = 16f,
    val metronomeEnabled: Boolean = false,
    val songMode: Boolean = false, // false = Pattern mode, true = Playlist Song mode
    val activePatternId: String = "",
    val tracks: List<StudioTrack> = emptyList(),
    val patterns: List<Pattern> = emptyList(),
    val automationLanes: List<AutomationLane> = emptyList(),
    val markers: List<SongMarker> = emptyList(),
    val mixerChannels: Map<String, MixerChannel> = emptyMap(),
    val masterChannel: MixerChannel = MixerChannel(
        id = "master",
        name = "Master",
        volume = 0.85f,
        effects = listOf(
            EffectSlot(type = EffectType.PARAMETRIC_EQ, enabled = true),
            EffectSlot(type = EffectType.LIMITER, enabled = true)
        )
    ),
    val sendAChannel: MixerChannel = MixerChannel(
        id = "send_a",
        name = "Send A (Reverb)",
        volume = 0.80f,
        effects = listOf(EffectSlot(type = EffectType.REVERB, enabled = true, mix = 1.0f))
    ),
    val sendBChannel: MixerChannel = MixerChannel(
        id = "send_b",
        name = "Send B (Delay)",
        volume = 0.78f,
        effects = listOf(EffectSlot(type = EffectType.DELAY, enabled = true, mix = 1.0f))
    ),
    val busAChannel: MixerChannel = MixerChannel(id = "bus_a", name = "Drum Bus", volume = 0.85f),
    val busBChannel: MixerChannel = MixerChannel(id = "bus_b", name = "Vocal Bus", volume = 0.85f),
    val midiMappings: List<MidiMapping> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class SampleLibraryItem(
    val id: String,
    val name: String,
    val category: String,
    val bpm: Float? = null,
    val filePath: String? = null, // null = built-in synthesized PCM sample
    val builtInKey: String? = null
)

@JsonClass(generateAdapter = true)
data class ProjectSummary(
    val id: String,
    val name: String,
    val bpm: Float,
    val trackCount: Int,
    val updatedAtMillis: Long
)

enum class ProjectTemplateType(val title: String, val subtitle: String, val bpm: Float) {
    TRAP_808("808 Trap Beat", "140 BPM • 808 Kit, Synth Lead, Grand Piano", 140f),
    HOUSE_CLUB("Club House", "124 BPM • 909 Kit, Synth Bass, Pads, Brass", 124f),
    LOFI_CHILL("Lo-Fi Chill", "86 BPM • Boom Kit, Electric Piano, Guitar", 86f),
    SYNTHWAVE("Retro Synthwave", "112 BPM • 909 Kit, SuperSaw Synth, Bass", 112f),
    VOCAL_ACOUSTIC("Vocal & Acoustic", "96 BPM • Acoustic Guitar, Piano, Vocal Rec", 96f),
    EMPTY_STUDIO("Empty Studio", "120 BPM • Blank Multi-Track Workspace", 120f)
}
