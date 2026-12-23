package com.example.audio

import com.example.model.DrumKitType
import com.example.model.DrumVoiceType
import com.example.model.InstrumentType
import com.example.model.LfoTarget
import com.example.model.ModDestination
import com.example.model.ModSource
import com.example.model.SynthConfig
import com.example.model.SynthEngineMode
import com.example.model.SynthFilterType
import com.example.model.SynthWaveform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

private const val TWO_PI = (2.0 * PI).toFloat()

class PolySynthPool(private val sampleRate: Float, private val maxVoices: Int = 48) {

    data class Voice(
        var active: Boolean = false,
        var trackId: String = "",
        var midiNote: Int = 60,
        var currentMidiFloat: Float = 60f,
        var targetMidiFloat: Float = 60f,
        var velocity: Float = 0.8f,
        var releaseRate: Float = 0.5f,
        var modWheel: Float = 0f,
        var instrument: InstrumentType = InstrumentType.GRAND_PIANO,
        var synthConfig: SynthConfig = SynthConfig(),
        var drumVoice: DrumVoiceType? = null,
        var drumKit: DrumKitType = DrumKitType.TRAP_808,
        var pitchOffsetSemitones: Float = 0f,
        var pan: Float = 0f,
        var ageSamples: Long = 0L,
        var released: Boolean = false,
        var releaseStartLevel: Float = 0f,
        var releaseSamples: Long = 0L,
        var envLevel: Float = 0f,
        // Oscillator phases (up to 7 unison)
        val phases: FloatArray = FloatArray(7),
        val osc2Phases: FloatArray = FloatArray(7),
        var osc3Phase: Float = 0f,
        var lfoPhase: Float = 0f,
        // SVF filter states
        var lpState: Float = 0f,
        var bpState: Float = 0f,
        var lpState2: Float = 0f,
        var bpState2: Float = 0f,
        // Karplus-Strong buffer for guitars
        var ksBuffer: FloatArray? = null,
        var ksIndex: Int = 0,
        var ksPrev: Float = 0f,
        // Custom PCM sample playback & granular state
        var sampleData: FloatArray? = null,
        var samplePos: Double = 0.0,
        var sampleStep: Double = 1.0,
        var grainPos: Float = 0f,
        var grainPhase: Float = 0f,
        // Drum synthesis state
        var drumPhase: Float = 0f,
        var drumPhase2: Float = 0f,
        var noiseState: Float = 0f,
        var sustainHold: Boolean = false
    )

    private val voices = Array(maxVoices) { Voice() }
    private val sampleCache = HashMap<String, FloatArray>()
    private val lastTrackNoteMap = HashMap<String, Float>()
    private val rng = Random(42)

    fun registerSample(key: String, pcm: FloatArray) {
        synchronized(sampleCache) {
            sampleCache[key] = pcm
        }
    }

    fun getSample(key: String): FloatArray? = synchronized(sampleCache) { sampleCache[key] }

    fun noteOn(
        trackId: String,
        midiNote: Int,
        velocity: Float,
        instrument: InstrumentType,
        synthConfig: SynthConfig,
        pitchOffsetSemitones: Float = 0f,
        pan: Float = 0f,
        releaseRate: Float = 0.5f,
        modWheel: Float = 0f,
        customSampleKey: String? = null
    ) {
        val v = allocateVoice()
        resetVoice(v)
        v.active = true
        v.trackId = trackId
        v.midiNote = midiNote.coerceIn(12, 120)
        v.targetMidiFloat = v.midiNote.toFloat()
        val prevNote = lastTrackNoteMap[trackId]
        v.currentMidiFloat = if (synthConfig.portamentoEnabled && synthConfig.glideSec > 0.005f && prevNote != null) {
            prevNote
        } else {
            v.targetMidiFloat
        }
        lastTrackNoteMap[trackId] = v.targetMidiFloat

        v.velocity = velocity.coerceIn(0.05f, 1.0f)
        v.releaseRate = releaseRate.coerceIn(0.05f, 1.0f)
        v.modWheel = modWheel.coerceIn(0f, 1f)
        v.instrument = instrument
        v.synthConfig = synthConfig
        v.drumVoice = null
        v.pitchOffsetSemitones = pitchOffsetSemitones
        v.pan = pan.coerceIn(-1f, 1f)

        val customPcm = customSampleKey?.let { getSample(it) }
        if (customPcm != null && customPcm.isNotEmpty()) {
            v.sampleData = customPcm
            val ratio = 2.0.pow((midiNote - 60 + pitchOffsetSemitones) / 12.0)
            v.sampleStep = ratio
            v.samplePos = 0.0
        } else if (instrument == InstrumentType.ACOUSTIC_GUITAR || instrument == InstrumentType.ELECTRIC_GUITAR) {
            val freq = midiToFreq(midiNote + pitchOffsetSemitones)
            val len = max(16, (sampleRate / freq).toInt())
            val buf = FloatArray(len)
            for (i in 0 until len) {
                buf[i] = (rng.nextFloat() * 2f - 1f) * (if (instrument == InstrumentType.ELECTRIC_GUITAR) 0.9f else 0.75f)
            }
            v.ksBuffer = buf
            v.ksIndex = 0
            v.ksPrev = 0f
        } else if (instrument == InstrumentType.DRUMS) {
            v.drumVoice = mapMidiToDrumVoice(midiNote)
            v.drumKit = DrumKitType.TRAP_808
        }
    }

    fun triggerDrum(
        trackId: String,
        drumVoice: DrumVoiceType,
        kit: DrumKitType,
        velocity: Float,
        pitchSemitones: Float = 0f,
        pan: Float = 0f,
        customSamplePath: String? = null
    ) {
        val v = allocateVoice()
        resetVoice(v)
        v.active = true
        v.trackId = trackId
        v.midiNote = drumVoice.midiNote
        v.velocity = velocity.coerceIn(0.05f, 1f)
        v.instrument = InstrumentType.DRUMS
        v.drumVoice = drumVoice
        v.drumKit = kit
        v.pitchOffsetSemitones = pitchSemitones
        v.pan = pan.coerceIn(-1f, 1f)
        if (customSamplePath != null) {
            val pcm = getSample(customSamplePath)
            if (pcm != null && pcm.isNotEmpty()) {
                v.sampleData = pcm
                v.sampleStep = 2.0.pow(pitchSemitones / 12.0)
                v.samplePos = 0.0
            }
        }
    }

    fun noteOff(trackId: String, midiNote: Int, sustainPedal: Boolean = false) {
        for (v in voices) {
            if (v.active && v.trackId == trackId && v.midiNote == midiNote && !v.released) {
                if (sustainPedal) {
                    v.sustainHold = true
                } else {
                    v.released = true
                    v.releaseStartLevel = v.envLevel
                    v.releaseSamples = 0L
                }
            }
        }
    }

    fun releaseSustain(trackId: String) {
        for (v in voices) {
            if (v.active && v.trackId == trackId && v.sustainHold && !v.released) {
                v.sustainHold = false
                v.released = true
                v.releaseStartLevel = v.envLevel
                v.releaseSamples = 0L
            }
        }
    }

    fun allNotesOff(trackId: String? = null) {
        for (v in voices) {
            if (v.active && (trackId == null || v.trackId == trackId)) {
                v.released = true
                v.sustainHold = false
                v.releaseStartLevel = v.envLevel
                v.releaseSamples = 0L
            }
        }
    }

    fun killAll() {
        for (v in voices) v.active = false
    }

    private fun allocateVoice(): Voice {
        for (v in voices) if (!v.active) return v
        var candidate = voices[0]
        for (v in voices) {
            if (v.released && !candidate.released) candidate = v
            else if (v.released == candidate.released && v.ageSamples > candidate.ageSamples) candidate = v
        }
        return candidate
    }

    private fun resetVoice(v: Voice) {
        v.active = false
        v.released = false
        v.sustainHold = false
        v.ageSamples = 0L
        v.releaseSamples = 0L
        v.envLevel = 0f
        v.releaseStartLevel = 0f
        v.lfoPhase = 0f
        v.osc3Phase = 0f
        v.lpState = 0f
        v.bpState = 0f
        v.lpState2 = 0f
        v.bpState2 = 0f
        v.ksBuffer = null
        v.ksIndex = 0
        v.ksPrev = 0f
        v.sampleData = null
        v.samplePos = 0.0
        v.grainPos = 0f
        v.grainPhase = 0f
        v.drumPhase = 0f
        v.drumPhase2 = 0f
        v.noiseState = 0f
        for (i in 0 until 7) {
            v.phases[i] = rng.nextFloat() * 0.15f
            v.osc2Phases[i] = rng.nextFloat() * 0.15f
        }
    }

    fun renderTrack(
        trackId: String,
        outLeft: FloatArray,
        outRight: FloatArray,
        frames: Int,
        trackPitchModSemitones: Float = 0f,
        trackCutoffModHz: Float? = null
    ) {
        for (v in voices) {
            if (!v.active || v.trackId != trackId) continue
            renderVoice(v, outLeft, outRight, frames, trackPitchModSemitones, trackCutoffModHz)
        }
    }

    private fun renderVoice(
        v: Voice,
        outLeft: FloatArray,
        outRight: FloatArray,
        frames: Int,
        trackPitchMod: Float,
        trackCutoffModHz: Float?
    ) {
        val pcm = v.sampleData
        if (pcm != null && !(v.instrument == InstrumentType.SYNTHESIZER && v.synthConfig.engineMode == SynthEngineMode.GRANULAR)) {
            val panAngle = (v.pan + 1f) * 0.25f * PI.toFloat()
            val gainL = cos(panAngle) * v.velocity * 0.55f
            val gainR = sin(panAngle) * v.velocity * 0.55f
            val len = pcm.size
            for (i in 0 until frames) {
                val idx = v.samplePos.toInt()
                if (idx >= len - 1) {
                    v.active = false
                    break
                }
                val frac = (v.samplePos - idx).toFloat()
                val s = pcm[idx] * (1f - frac) + pcm[idx + 1] * frac
                val env = if (v.released) {
                    val rel = max(0f, 1f - v.releaseSamples / (0.06f * sampleRate * (0.4f + v.releaseRate)))
                    v.releaseSamples++
                    if (rel <= 0.001f) { v.active = false; break }
                    rel
                } else 1f
                outLeft[i] += s * gainL * env
                outRight[i] += s * gainR * env
                v.samplePos += v.sampleStep
                v.ageSamples++
            }
            return
        }

        val drum = v.drumVoice
        if (drum != null) {
            val panAngle = (v.pan + 1f) * 0.25f * PI.toFloat()
            val gainL = cos(panAngle) * v.velocity * 0.68f
            val gainR = sin(panAngle) * v.velocity * 0.68f
            renderDrumVoice(v, drum, outLeft, outRight, frames, gainL, gainR)
            return
        }

        val glideAlpha = if (v.synthConfig.portamentoEnabled && v.synthConfig.glideSec > 0.005f) {
            1f - exp(-1f / (v.synthConfig.glideSec * sampleRate))
        } else 1f

        for (i in 0 until frames) {
            if (glideAlpha < 1f) {
                v.currentMidiFloat += (v.targetMidiFloat - v.currentMidiFloat) * glideAlpha
            } else {
                v.currentMidiFloat = v.targetMidiFloat
            }
            val baseNote = v.currentMidiFloat + v.pitchOffsetSemitones + trackPitchMod
            val baseFreq = midiToFreq(baseNote)

            val tSec = v.ageSamples / sampleRate
            val env = computeEnvelope(v, tSec)
            if (!v.active) break

            var dynPan = v.pan
            val sampleMono = when (v.instrument) {
                InstrumentType.GRAND_PIANO -> renderGrandPiano(v, baseFreq, tSec)
                InstrumentType.ELECTRIC_PIANO -> renderElectricPiano(v, baseFreq, tSec)
                InstrumentType.ACOUSTIC_PIANO -> renderAcousticPiano(v, baseFreq, tSec)
                InstrumentType.SYNTH_PIANO -> renderSynthPiano(v, baseFreq, tSec)
                InstrumentType.BASS -> renderBass(v, baseFreq, tSec)
                InstrumentType.ELECTRIC_BASS -> renderElectricBass(v, baseFreq, tSec)
                InstrumentType.SYNTH_BASS -> renderSynthBass(v, baseFreq, tSec)
                InstrumentType.ACOUSTIC_GUITAR, InstrumentType.ELECTRIC_GUITAR ->
                    renderKarplusGuitar(v, v.instrument == InstrumentType.ELECTRIC_GUITAR)
                InstrumentType.STRINGS -> renderStrings(v, baseFreq, tSec)
                InstrumentType.VIOLIN -> renderBowedString(v, baseFreq, tSec, bright = true)
                InstrumentType.CELLO -> renderBowedString(v, baseFreq, tSec, bright = false)
                InstrumentType.FLUTE -> renderFlute(v, baseFreq, tSec)
                InstrumentType.ORGAN -> renderOrgan(v, baseFreq)
                InstrumentType.SYNTHESIZER -> {
                    val (sig, modPan) = renderAdvancedSynth(v, baseFreq, env, trackCutoffModHz)
                    dynPan = (v.pan + modPan).coerceIn(-1f, 1f)
                    sig
                }
                InstrumentType.PADS -> renderPads(v, baseFreq, tSec, trackCutoffModHz)
                InstrumentType.CHOIR -> renderChoir(v, baseFreq, tSec)
                InstrumentType.BRASS -> renderBrass(v, baseFreq, tSec, trackCutoffModHz)
                InstrumentType.PERCUSSION -> renderPercussion(v, baseFreq, tSec)
                InstrumentType.SOUND_EFFECTS -> renderSfx(v, baseFreq, tSec)
                InstrumentType.DRUMS -> 0f
            }

            val finalSample = if (v.instrument == InstrumentType.SYNTHESIZER &&
                v.synthConfig.layerInstrument != null &&
                v.synthConfig.layerInstrument != InstrumentType.SYNTHESIZER
            ) {
                val layer = when (v.synthConfig.layerInstrument) {
                    InstrumentType.PADS -> renderPads(v, baseFreq, tSec, trackCutoffModHz)
                    InstrumentType.STRINGS -> renderStrings(v, baseFreq, tSec)
                    else -> renderElectricPiano(v, baseFreq, tSec)
                }
                sampleMono * (1f - v.synthConfig.layerMix * 0.5f) + layer * v.synthConfig.layerMix
            } else {
                sampleMono
            }

            val panAngle = (dynPan + 1f) * 0.25f * PI.toFloat()
            val gainL = cos(panAngle) * v.velocity * 0.36f
            val gainR = sin(panAngle) * v.velocity * 0.36f
            outLeft[i] += finalSample * env * gainL
            outRight[i] += finalSample * env * gainR
            v.ageSamples++
        }
    }

    private fun computeEnvelope(v: Voice, tSec: Float): Float {
        val relScale = 0.4f + v.releaseRate * 1.2f
        val (atk, dec, sus, rel) = when (v.instrument) {
            InstrumentType.GRAND_PIANO, InstrumentType.ACOUSTIC_PIANO ->
                floatArrayOf(0.004f, 1.4f, 0.12f, 0.32f * relScale)
            InstrumentType.ELECTRIC_PIANO ->
                floatArrayOf(0.005f, 1.2f, 0.22f, 0.35f * relScale)
            InstrumentType.SYNTH_PIANO ->
                floatArrayOf(0.008f, 0.8f, 0.35f, 0.28f * relScale)
            InstrumentType.BASS, InstrumentType.ELECTRIC_BASS ->
                floatArrayOf(0.006f, 0.55f, 0.30f, 0.16f * relScale)
            InstrumentType.SYNTH_BASS ->
                floatArrayOf(0.005f, 0.35f, 0.55f, 0.14f * relScale)
            InstrumentType.ACOUSTIC_GUITAR, InstrumentType.ELECTRIC_GUITAR ->
                floatArrayOf(0.002f, 1.6f, 0.08f, 0.22f * relScale)
            InstrumentType.STRINGS, InstrumentType.PADS, InstrumentType.CHOIR ->
                floatArrayOf(0.22f, 0.6f, 0.85f, 0.55f * relScale)
            InstrumentType.VIOLIN, InstrumentType.CELLO ->
                floatArrayOf(0.09f, 0.35f, 0.82f, 0.28f * relScale)
            InstrumentType.FLUTE ->
                floatArrayOf(0.06f, 0.25f, 0.78f, 0.20f * relScale)
            InstrumentType.ORGAN ->
                floatArrayOf(0.008f, 0.1f, 0.95f, 0.08f * relScale)
            InstrumentType.BRASS ->
                floatArrayOf(0.055f, 0.25f, 0.80f, 0.20f * relScale)
            InstrumentType.SYNTHESIZER ->
                floatArrayOf(
                    v.synthConfig.attackSec.coerceAtLeast(0.002f),
                    v.synthConfig.decaySec.coerceAtLeast(0.01f),
                    v.synthConfig.sustainLevel.coerceIn(0f, 1f),
                    (v.synthConfig.releaseSec * relScale).coerceAtLeast(0.01f)
                )
            InstrumentType.PERCUSSION, InstrumentType.SOUND_EFFECTS ->
                floatArrayOf(0.003f, 0.5f, 0.0f, 0.15f)
            InstrumentType.DRUMS ->
                floatArrayOf(0.001f, 0.4f, 0.0f, 0.05f)
        }

        if (v.released) {
            val relSec = v.releaseSamples / sampleRate
            v.releaseSamples++
            val level = v.releaseStartLevel * exp(-4.5f * (relSec / rel))
            if (level < 0.0015f) {
                v.active = false
                return 0f
            }
            v.envLevel = level
            return level
        }

        val level = if (tSec < atk) {
            tSec / atk
        } else {
            val d = tSec - atk
            sus + (1f - sus) * exp(-3.5f * (d / dec))
        }
        v.envLevel = level
        if (sus <= 0.01f && tSec > atk + dec * 2.5f) {
            v.active = false
        }
        return level
    }

    private fun advancePhase(phase: Float, freq: Float): Float {
        var p = phase + freq / sampleRate
        if (p >= 1f) p -= p.toInt().toFloat()
        return p
    }

    private fun renderGrandPiano(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 2.001f).also { v.phases[1] = it }
        val p3 = advancePhase(v.phases[2], freq * 3.004f).also { v.phases[2] = it }
        val p4 = advancePhase(v.phases[3], freq * 4.010f).also { v.phases[3] = it }
        val bright = exp(-tSec * (2.5f + freq * 0.003f)) * v.velocity
        val hammer = if (tSec < 0.014f) (rng.nextFloat() * 2f - 1f) * (1f - tSec / 0.014f) * 0.25f else 0f
        return sin(TWO_PI * p1) * 0.62f +
            sin(TWO_PI * p2) * (0.28f * (0.4f + bright)) +
            sin(TWO_PI * p3) * (0.16f * bright) +
            sin(TWO_PI * p4) * (0.10f * bright * bright) + hammer
    }

    private fun renderAcousticPiano(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 2.002f).also { v.phases[1] = it }
        val p3 = advancePhase(v.phases[2], freq * 3.006f).also { v.phases[2] = it }
        val dec = exp(-tSec * 3.8f)
        val hammer = if (tSec < 0.01f) (rng.nextFloat() * 2f - 1f) * 0.3f else 0f
        return (sin(TWO_PI * p1) * 0.55f + sin(TWO_PI * p2) * 0.32f * dec + sin(TWO_PI * p3) * 0.2f * dec) + hammer
    }

    private fun renderElectricPiano(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val pMod = advancePhase(v.phases[1], freq * 7f).also { v.phases[1] = it }
        val trem = advancePhase(v.lfoPhase, 4.2f).also { v.lfoPhase = it }
        val tineEnv = exp(-tSec * 9f) * v.velocity * 1.4f
        val body = sin(TWO_PI * p1 + tineEnv * sin(TWO_PI * pMod))
        val sub = sin(TWO_PI * p1) * 0.35f
        return (body * 0.65f + sub) * (0.88f + 0.12f * sin(TWO_PI * trem))
    }

    private fun renderSynthPiano(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq * 0.996f).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 1.004f).also { v.phases[1] = it }
        val saw = ((2f * p1 - 1f) + (2f * p2 - 1f)) * 0.45f
        val cutoff = 500f + 4200f * exp(-tSec * 4.5f) * v.velocity
        return runSvf(v, saw, cutoff, 0.25f, SynthFilterType.LOWPASS)
    }

    private fun renderBass(v: Voice, freq: Float, tSec: Float): Float {
        val pitchPunch = 1f + 0.65f * exp(-tSec * 45f)
        val p1 = advancePhase(v.phases[0], freq * pitchPunch).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 2f).also { v.phases[1] = it }
        val tri = 1f - 4f * abs(p2 - 0.5f)
        return tanh((sin(TWO_PI * p1) * 0.85f + tri * 0.28f) * 1.3f)
    }

    private fun renderElectricBass(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val saw = 2f * p1 - 1f
        val sub = sin(TWO_PI * p1)
        val pluck = 350f + 2200f * exp(-tSec * 7.5f) * v.velocity
        return tanh(runSvf(v, saw * 0.65f + sub * 0.55f, pluck, 0.35f, SynthFilterType.LOWPASS) * 1.35f)
    }

    private fun renderSynthBass(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 0.5f).also { v.phases[1] = it }
        val saw = 2f * p1 - 1f
        val sq = if (p2 < 0.5f) 0.7f else -0.7f
        val cutoff = 180f + 2800f * exp(-tSec * 6.5f) * v.velocity
        return tanh(runSvf(v, saw * 0.6f + sq * 0.45f, cutoff, 0.55f, SynthFilterType.LOWPASS) * 1.25f)
    }

    private fun renderKarplusGuitar(v: Voice, electric: Boolean): Float {
        val buf = v.ksBuffer ?: return 0f
        val len = buf.size
        val idx = v.ksIndex
        val nextIdx = (idx + 1) % len
        val damp = if (electric) 0.996f else 0.992f
        val filtered = 0.5f * (buf[idx] + buf[nextIdx]) * damp
        val sample = buf[idx]
        buf[idx] = filtered
        v.ksIndex = nextIdx
        return if (electric) tanh(sample * 2.1f) * 0.85f else sample * 1.15f
    }

    private fun renderStrings(v: Voice, freq: Float, tSec: Float): Float {
        val vibPhase = advancePhase(v.lfoPhase, 5.2f).also { v.lfoPhase = it }
        val vib = 1f + sin(TWO_PI * vibPhase) * 0.0045f * min(1f, tSec * 2f)
        var sum = 0f
        val detunes = floatArrayOf(0.993f, 0.998f, 1.0f, 1.003f, 1.007f)
        for (k in 0 until 5) {
            val p = advancePhase(v.phases[k], freq * detunes[k] * vib).also { v.phases[k] = it }
            sum += (2f * p - 1f)
        }
        return runSvf(v, sum * 0.22f, 2600f, 0.18f, SynthFilterType.LOWPASS)
    }

    private fun renderBowedString(v: Voice, freq: Float, tSec: Float, bright: Boolean): Float {
        val vibPhase = advancePhase(v.lfoPhase, 5.6f).also { v.lfoPhase = it }
        val vib = 1f + sin(TWO_PI * vibPhase) * 0.006f * min(1f, tSec * 2.5f)
        val p1 = advancePhase(v.phases[0], freq * vib).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 1.003f * vib).also { v.phases[1] = it }
        val raw = (2f * p1 - 1f) * 0.55f + (2f * p2 - 1f) * 0.45f
        return runSvf(v, raw, if (bright) 3400f else 1350f, 0.35f, SynthFilterType.LOWPASS)
    }

    private fun renderFlute(v: Voice, freq: Float, tSec: Float): Float {
        val vibPhase = advancePhase(v.lfoPhase, 5.0f).also { v.lfoPhase = it }
        val vib = 1f + sin(TWO_PI * vibPhase) * 0.004f * min(1f, tSec * 3f)
        val p1 = advancePhase(v.phases[0], freq * vib).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 2f * vib).also { v.phases[1] = it }
        val breath = (rng.nextFloat() * 2f - 1f) * (if (tSec < 0.08f) 0.22f else 0.045f)
        val pure = sin(TWO_PI * p1) * 0.78f + sin(TWO_PI * p2) * 0.14f
        return pure + runSvf(v, breath, freq * 1.5f, 0.3f, SynthFilterType.BANDPASS)
    }

    private fun renderOrgan(v: Voice, freq: Float): Float {
        val ratios = floatArrayOf(0.5f, 1.5f, 1f, 2f, 3f, 4f, 6f)
        val amps = floatArrayOf(0.35f, 0.22f, 0.45f, 0.3f, 0.16f, 0.12f, 0.08f)
        var sum = 0f
        for (k in ratios.indices) {
            val p = advancePhase(v.phases[k], freq * ratios[k]).also { v.phases[k] = it }
            sum += sin(TWO_PI * p) * amps[k]
        }
        return tanh(sum * 0.9f)
    }

    private fun renderAdvancedSynth(
        v: Voice,
        freq: Float,
        env: Float,
        trackCutoffModHz: Float?
    ): Pair<Float, Float> {
        val cfg = v.synthConfig
        val lfoPhase = advancePhase(v.lfoPhase, cfg.lfoRateHz.coerceIn(0.1f, 30f)).also { v.lfoPhase = it }
        val lfoVal = sin(TWO_PI * lfoPhase)

        // Evaluate Modulation Matrix
        var matCutoff = 0f
        var matPitch = 0f
        var matFm = 0f
        var matWt = 0f
        var matPan = 0f
        for (slot in cfg.modMatrix) {
            if (abs(slot.amount) < 0.01f) continue
            val srcVal = when (slot.source) {
                ModSource.LFO -> lfoVal
                ModSource.AMP_ENV -> env
                ModSource.VELOCITY -> v.velocity
            }
            when (slot.destination) {
                ModDestination.CUTOFF -> matCutoff += srcVal * slot.amount
                ModDestination.PITCH -> matPitch += srcVal * slot.amount
                ModDestination.FM_INDEX -> matFm += srcVal * slot.amount
                ModDestination.WT_POS -> matWt += srcVal * slot.amount
                ModDestination.PAN -> matPan += srcVal * slot.amount
            }
        }

        val lfoPitchMod = if (cfg.lfoTarget == LfoTarget.PITCH) lfoVal * (cfg.lfoDepth + v.modWheel * 0.4f) * 2f else 0f
        val pitchModFactor = 2f.pow((lfoPitchMod + matPitch * 4f) / 12f)

        val mixSum = when (cfg.engineMode) {
            SynthEngineMode.SUBTRACTIVE -> {
                val unisonCount = cfg.unisonVoices.coerceIn(1, 7)
                val osc2Factor = 2f.pow(cfg.osc2Octave.toFloat())
                var acc = 0f
                for (u in 0 until unisonCount) {
                    val spread = if (unisonCount == 1) 0f else (u.toFloat() / (unisonCount - 1) - 0.5f) * 2f
                    val detuneFactor = 2f.pow((spread * cfg.detuneCents) / 1200f)
                    val p1 = advancePhase(v.phases[u], freq * detuneFactor * pitchModFactor).also { v.phases[u] = it }
                    val p2 = advancePhase(v.osc2Phases[u], freq * osc2Factor * detuneFactor * pitchModFactor).also { v.osc2Phases[u] = it }
                    acc += evalWaveform(cfg.osc1Waveform, p1) * (1f - cfg.osc2Mix * 0.5f) + evalWaveform(cfg.osc2Waveform, p2) * cfg.osc2Mix
                }
                acc / unisonCount
            }

            SynthEngineMode.THREE_X_OSC -> {
                val p1 = advancePhase(v.phases[0], freq * pitchModFactor).also { v.phases[0] = it }
                val p2 = advancePhase(v.osc2Phases[0], freq * 2f.pow(cfg.osc2Octave.toFloat()) * pitchModFactor).also { v.osc2Phases[0] = it }
                val p3 = advancePhase(v.osc3Phase, freq * 2f.pow(cfg.osc3Semitones / 12f) * pitchModFactor).also { v.osc3Phase = it }
                val s1 = evalWaveform(cfg.osc1Waveform, p1)
                val s2 = evalWaveform(cfg.osc2Waveform, p2)
                val s3 = evalWaveform(cfg.osc3Waveform, p3)
                (s1 + s2 * cfg.osc2Mix + s3 * cfg.osc3Mix) / (1f + cfg.osc2Mix + cfg.osc3Mix)
            }

            SynthEngineMode.WAVETABLE -> {
                val wtPos = (cfg.wavetablePos + matWt + if (cfg.lfoTarget == LfoTarget.WAVETABLE_POS) lfoVal * cfg.lfoDepth * 0.5f else 0f).coerceIn(0f, 1f)
                val p = advancePhase(v.phases[0], freq * pitchModFactor).also { v.phases[0] = it }
                val sine = sin(TWO_PI * p)
                val tri = 1f - 4f * abs(p - 0.5f)
                val saw = 2f * p - 1f
                val pulse = if (p < (0.5f - wtPos * 0.35f)) 0.85f else -0.85f
                when {
                    wtPos < 0.33f -> sine * (1f - wtPos * 3f) + tri * (wtPos * 3f)
                    wtPos < 0.66f -> tri * (1f - (wtPos - 0.33f) * 3f) + saw * ((wtPos - 0.33f) * 3f)
                    else -> saw * (1f - (wtPos - 0.66f) * 3f) + pulse * ((wtPos - 0.66f) * 3f)
                }
            }

            SynthEngineMode.FM_SYNTH -> {
                val pCar = advancePhase(v.phases[0], freq * pitchModFactor).also { v.phases[0] = it }
                val pMod = advancePhase(v.osc2Phases[0], freq * cfg.fmRatio.coerceIn(0.25f, 12f) * pitchModFactor).also { v.osc2Phases[0] = it }
                val idx = (cfg.fmIndex + matFm * 3f).coerceIn(0f, 8f) * (0.3f + env * 0.7f)
                sin(TWO_PI * pCar + idx * sin(TWO_PI * pMod))
            }

            SynthEngineMode.ADDITIVE -> {
                val tilt = cfg.additiveTilt.coerceIn(0f, 1f)
                var sum = 0f
                for (h in 1..6) {
                    val p = advancePhase(v.phases[h], freq * h * pitchModFactor).also { v.phases[h] = it }
                    val weight = (1f / h.toFloat().pow(1.4f - tilt * 0.9f))
                    sum += sin(TWO_PI * p) * weight
                }
                sum * 0.55f
            }

            SynthEngineMode.GRANULAR -> {
                val pcm = v.sampleData
                if (pcm != null && pcm.isNotEmpty()) {
                    val grainSamples = ((cfg.grainSizeMs / 1000f) * sampleRate).coerceIn(128f, 8192f)
                    v.grainPhase += 1f / grainSamples
                    if (v.grainPhase >= 1f) {
                        v.grainPhase = 0f
                        v.grainPos = (v.grainPos + (1f - cfg.grainScatter) * 0.08f + rng.nextFloat() * cfg.grainScatter * 0.35f) % 1f
                    }
                    val idx = ((v.grainPos * pcm.size).toInt() + (v.grainPhase * grainSamples).toInt()) % pcm.size
                    val window = 0.5f * (1f - cos(TWO_PI * v.grainPhase))
                    pcm[idx.coerceIn(0, pcm.lastIndex)] * window * 1.4f
                } else {
                    val p = advancePhase(v.phases[0], freq * pitchModFactor).also { v.phases[0] = it }
                    val grainEnv = 0.5f * (1f - cos(TWO_PI * ((v.ageSamples % 1024) / 1024f)))
                    (2f * p - 1f) * grainEnv
                }
            }
        }

        var cutoff = trackCutoffModHz ?: cfg.cutoffHz
        cutoff += cfg.filterEnvAmount * env * 6000f
        cutoff *= (1f + matCutoff * 0.8f + if (cfg.lfoTarget == LfoTarget.FILTER_CUTOFF) lfoVal * cfg.lfoDepth * 0.75f else 0f)
        val filtered = runSvf(v, mixSum, cutoff.coerceIn(60f, 18000f), cfg.resonance, cfg.filterType)
        val ampMod = if (cfg.lfoTarget == LfoTarget.AMP) (1f - cfg.lfoDepth * 0.5f * (0.5f - 0.5f * lfoVal)) else 1f
        return (filtered * ampMod) to matPan
    }

    private fun renderPads(v: Voice, freq: Float, tSec: Float, trackCutoffModHz: Float?): Float {
        val lfo = advancePhase(v.lfoPhase, 0.35f).also { v.lfoPhase = it }
        var sum = 0f
        val detunes = floatArrayOf(0.990f, 0.996f, 1.0f, 1.004f, 1.010f)
        for (k in 0 until 5) {
            val p = advancePhase(v.phases[k], freq * detunes[k]).also { v.phases[k] = it }
            sum += (2f * p - 1f) * 0.6f + sin(TWO_PI * p) * 0.4f
        }
        val baseCutoff = trackCutoffModHz ?: (900f + 1200f * (0.5f + 0.5f * sin(TWO_PI * lfo)))
        return runSvf(v, sum * 0.22f, baseCutoff, 0.25f, SynthFilterType.LOWPASS)
    }

    private fun renderChoir(v: Voice, freq: Float, tSec: Float): Float {
        val vib = advancePhase(v.lfoPhase, 4.8f).also { v.lfoPhase = it }
        val f = freq * (1f + sin(TWO_PI * vib) * 0.004f * min(1f, tSec * 2f))
        val p1 = advancePhase(v.phases[0], f).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], f * 1.005f).also { v.phases[1] = it }
        val raw = ((2f * p1 - 1f) + (2f * p2 - 1f)) * 0.5f
        val f1 = runSvf(v, raw, 730f, 0.68f, SynthFilterType.BANDPASS)
        val f2 = runSvf2(v, raw, 1120f, 0.65f)
        return (f1 * 0.7f + f2 * 0.45f) * 1.6f
    }

    private fun renderBrass(v: Voice, freq: Float, tSec: Float, trackCutoffModHz: Float?): Float {
        val p1 = advancePhase(v.phases[0], freq).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 1.003f).also { v.phases[1] = it }
        val saw = ((2f * p1 - 1f) + (2f * p2 - 1f)) * 0.5f
        val swell = min(1f, tSec / 0.14f)
        val cutoff = trackCutoffModHz ?: (450f + 3600f * swell * v.velocity)
        return tanh(runSvf(v, saw, cutoff, 0.3f, SynthFilterType.LOWPASS) * 1.3f)
    }

    private fun renderPercussion(v: Voice, freq: Float, tSec: Float): Float {
        val p1 = advancePhase(v.phases[0], freq * (1f + 0.4f * exp(-tSec * 40f))).also { v.phases[0] = it }
        val p2 = advancePhase(v.phases[1], freq * 1.52f).also { v.phases[1] = it }
        val tone = sin(TWO_PI * p1) * 0.6f + sin(TWO_PI * p2) * 0.35f
        val click = if (tSec < 0.015f) (rng.nextFloat() * 2f - 1f) * 0.3f else 0f
        return (tone + click) * exp(-tSec * 9f)
    }

    private fun renderSfx(v: Voice, freq: Float, tSec: Float): Float {
        val sweepFreq = freq * (0.5f + tSec * 2.4f)
        val p1 = advancePhase(v.phases[0], sweepFreq).also { v.phases[0] = it }
        val lfo = advancePhase(v.lfoPhase, 12f).also { v.lfoPhase = it }
        val mod = sin(TWO_PI * lfo)
        val sig = (2f * p1 - 1f) * 0.5f + (rng.nextFloat() * 2f - 1f) * 0.25f
        return runSvf(v, sig, (600f + 3200f * (0.5f + 0.5f * mod)), 0.72f, SynthFilterType.BANDPASS)
    }

    private fun renderDrumVoice(
        v: Voice,
        drum: DrumVoiceType,
        outL: FloatArray,
        outR: FloatArray,
        frames: Int,
        gainL: Float,
        gainR: Float
    ) {
        val pitchScale = 2f.pow(v.pitchOffsetSemitones / 12f)
        val kitTone = when (v.drumKit) {
            DrumKitType.TRAP_808 -> 1.0f
            DrumKitType.STUDIO_ACOUSTIC -> 1.15f
            DrumKitType.ELECTRO_909 -> 1.08f
            DrumKitType.LOFI_BOOM -> 0.88f
        }
        for (i in 0 until frames) {
            val t = v.ageSamples / sampleRate
            var s = 0f
            when (drum) {
                DrumVoiceType.KICK -> {
                    if (t > 0.38f) { v.active = false; break }
                    val f = (46f + 135f * exp(-t * 34f)) * pitchScale * kitTone
                    v.drumPhase = advancePhase(v.drumPhase, f)
                    val click = if (t < 0.012f) (1f - t / 0.012f) * 0.45f else 0f
                    s = tanh((sin(TWO_PI * v.drumPhase) + click) * 1.45f) * exp(-t * 7.5f)
                }
                DrumVoiceType.SUB_808 -> {
                    if (t > 0.85f) { v.active = false; break }
                    val f = (38f + 90f * exp(-t * 40f)) * pitchScale
                    v.drumPhase = advancePhase(v.drumPhase, f)
                    s = tanh(sin(TWO_PI * v.drumPhase) * 1.55f) * exp(-t * 2.9f)
                }
                DrumVoiceType.SNARE -> {
                    if (t > 0.24f) { v.active = false; break }
                    val f = (175f + 85f * exp(-t * 45f)) * pitchScale * kitTone
                    v.drumPhase = advancePhase(v.drumPhase, f)
                    val body = sin(TWO_PI * v.drumPhase) * exp(-t * 18f) * 0.65f
                    val noise = (rng.nextFloat() * 2f - 1f) * exp(-t * 14f) * 0.75f
                    s = tanh((body + noise) * 1.3f)
                }
                DrumVoiceType.CLAP -> {
                    if (t > 0.25f) { v.active = false; break }
                    val burst = when {
                        t < 0.012f -> 1f
                        t < 0.024f -> 0.25f
                        t < 0.036f -> 0.95f
                        else -> exp(-(t - 0.036f) * 16f)
                    }
                    val n = rng.nextFloat() * 2f - 1f
                    s = runSvf(v, n, 1450f * pitchScale, 0.45f, SynthFilterType.BANDPASS) * burst * 1.5f
                }
                DrumVoiceType.CLOSED_HAT -> {
                    if (t > 0.085f) { v.active = false; break }
                    val n = rng.nextFloat() * 2f - 1f
                    s = runSvf(v, n, 6500f * pitchScale, 0.3f, SynthFilterType.HIGHPASS) * exp(-t * 42f) * 0.85f
                }
                DrumVoiceType.OPEN_HAT -> {
                    if (t > 0.42f) { v.active = false; break }
                    val n = rng.nextFloat() * 2f - 1f
                    s = runSvf(v, n, 5800f * pitchScale, 0.35f, SynthFilterType.HIGHPASS) * exp(-t * 7.5f) * 0.85f
                }
                DrumVoiceType.PERC -> {
                    if (t > 0.14f) { v.active = false; break }
                    val f1 = 420f * pitchScale * kitTone
                    v.drumPhase = advancePhase(v.drumPhase, f1)
                    v.drumPhase2 = advancePhase(v.drumPhase2, f1 * 1.48f)
                    s = (sin(TWO_PI * v.drumPhase) + sin(TWO_PI * v.drumPhase2) * 0.6f) * exp(-t * 24f) * 0.7f
                }
                DrumVoiceType.CRASH -> {
                    if (t > 0.95f) { v.active = false; break }
                    val n = rng.nextFloat() * 2f - 1f
                    s = runSvf(v, n, 3800f * pitchScale, 0.25f, SynthFilterType.HIGHPASS) * exp(-t * 3.2f) * 0.85f
                }
            }
            if (v.drumKit == DrumKitType.LOFI_BOOM) s = tanh(s * 1.35f) * 0.88f
            outL[i] += s * gainL
            outR[i] += s * gainR
            v.ageSamples++
        }
    }

    private fun evalWaveform(wf: SynthWaveform, p: Float): Float = when (wf) {
        SynthWaveform.SINE -> sin(TWO_PI * p)
        SynthWaveform.TRIANGLE -> 1f - 4f * abs(p - 0.5f)
        SynthWaveform.SAW -> 2f * p - 1f
        SynthWaveform.SQUARE -> if (p < 0.5f) 0.85f else -0.85f
        SynthWaveform.SUPERSAW -> {
            val pB = (p * 1.013f) % 1f
            val pC = (p * 0.987f) % 1f
            ((2f * p - 1f) + (2f * pB - 1f) + (2f * pC - 1f)) * 0.36f
        }
        SynthWaveform.NOISE -> rng.nextFloat() * 2f - 1f
    }

    private fun runSvf(v: Voice, input: Float, cutoffHz: Float, resonance: Float, type: SynthFilterType): Float {
        val f = min(0.85f, 2f * sin(PI.toFloat() * cutoffHz.coerceIn(40f, sampleRate * 0.42f) / sampleRate))
        val q = (1f - resonance.coerceIn(0f, 0.92f)).coerceAtLeast(0.08f)
        val hp = input - v.lpState - q * v.bpState
        v.bpState += f * hp
        v.lpState += f * v.bpState
        return when (type) {
            SynthFilterType.LOWPASS -> v.lpState
            SynthFilterType.HIGHPASS -> hp
            SynthFilterType.BANDPASS -> v.bpState
        }
    }

    private fun runSvf2(v: Voice, input: Float, cutoffHz: Float, resonance: Float): Float {
        val f = min(0.85f, 2f * sin(PI.toFloat() * cutoffHz.coerceIn(40f, sampleRate * 0.42f) / sampleRate))
        val q = (1f - resonance.coerceIn(0f, 0.92f)).coerceAtLeast(0.08f)
        val hp = input - v.lpState2 - q * v.bpState2
        v.bpState2 += f * hp
        v.lpState2 += f * v.bpState2
        return v.bpState2
    }

    companion object {
        fun midiToFreq(midi: Float): Float = 440f * 2f.pow((midi - 69f) / 12f)

        fun mapMidiToDrumVoice(midiNote: Int): DrumVoiceType = when (midiNote % 12) {
            0 -> DrumVoiceType.KICK
            1 -> DrumVoiceType.PERC
            2 -> DrumVoiceType.SNARE
            3 -> DrumVoiceType.CLAP
            4 -> DrumVoiceType.SNARE
            5 -> DrumVoiceType.SUB_808
            6 -> DrumVoiceType.CLOSED_HAT
            7 -> DrumVoiceType.PERC
            8 -> DrumVoiceType.CLOSED_HAT
            9 -> DrumVoiceType.CRASH
            10 -> DrumVoiceType.OPEN_HAT
            else -> DrumVoiceType.KICK
        }
    }
}
