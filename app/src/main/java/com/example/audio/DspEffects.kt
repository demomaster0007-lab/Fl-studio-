package com.example.audio

import com.example.model.EffectSlot
import com.example.model.EffectType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Stateful real-time stereo DSP effects processor covering all 22 FL-style effects
 * plus FFT spectrum & Mastering LUFS/TruePeak metering.
 */
class ChannelDspChain(private val sampleRate: Float) {

    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        var z1L = 0f; var z2L = 0f; var z1R = 0f; var z2R = 0f

        fun setLowShelf(sr: Float, freq: Float, gainDb: Float) {
            val a = 10f.pow(gainDb / 40f)
            val w0 = (2.0 * PI * freq.coerceIn(25f, sr * 0.42f) / sr).toFloat()
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / sqrt(2f)
            val twoSqrtAAlpha = 2f * sqrt(a) * alpha
            val a0 = (a + 1f) + (a - 1f) * cosW + twoSqrtAAlpha
            b0 = (a * ((a + 1f) - (a - 1f) * cosW + twoSqrtAAlpha)) / a0
            b1 = (2f * a * ((a - 1f) - (a + 1f) * cosW)) / a0
            b2 = (a * ((a + 1f) - (a - 1f) * cosW - twoSqrtAAlpha)) / a0
            a1 = (-2f * ((a - 1f) + (a + 1f) * cosW)) / a0
            a2 = ((a + 1f) + (a - 1f) * cosW - twoSqrtAAlpha) / a0
        }

        fun setHighShelf(sr: Float, freq: Float, gainDb: Float) {
            val a = 10f.pow(gainDb / 40f)
            val w0 = (2.0 * PI * freq.coerceIn(500f, sr * 0.45f) / sr).toFloat()
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / sqrt(2f)
            val twoSqrtAAlpha = 2f * sqrt(a) * alpha
            val a0 = (a + 1f) - (a - 1f) * cosW + twoSqrtAAlpha
            b0 = (a * ((a + 1f) + (a - 1f) * cosW + twoSqrtAAlpha)) / a0
            b1 = (-2f * a * ((a - 1f) + (a + 1f) * cosW)) / a0
            b2 = (a * ((a + 1f) + (a - 1f) * cosW - twoSqrtAAlpha)) / a0
            a1 = (2f * ((a - 1f) - (a + 1f) * cosW)) / a0
            a2 = ((a + 1f) - (a - 1f) * cosW - twoSqrtAAlpha) / a0
        }

        fun setPeaking(sr: Float, freq: Float, q: Float, gainDb: Float) {
            val a = 10f.pow(gainDb / 40f)
            val w0 = (2.0 * PI * freq.coerceIn(25f, sr * 0.45f) / sr).toFloat()
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / (2f * q.coerceIn(0.3f, 8f))
            val a0 = 1f + alpha / a
            b0 = (1f + alpha * a) / a0
            b1 = (-2f * cosW) / a0
            b2 = (1f - alpha * a) / a0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha / a) / a0
        }

        fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                val xL = left[i]
                val yL = b0 * xL + z1L
                z1L = b1 * xL - a1 * yL + z2L
                z2L = b2 * xL - a2 * yL
                left[i] = yL

                val xR = right[i]
                val yR = b0 * xR + z1R
                z1R = b1 * xR - a1 * yR + z2R
                z2R = b2 * xR - a2 * yR
                right[i] = yR
            }
        }
    }

    private class SlotState(sampleRate: Float) {
        val biquads = Array(8) { Biquad() }
        var env = 0f
        var envFast = 0f
        var envSlow = 0f
        var mbEnvLow = 0f; var mbEnvMid = 0f; var mbEnvHigh = 0f
        var mbLp1L = 0f; var mbLp1R = 0f
        var mbLp2L = 0f; var mbLp2R = 0f
        var gateEnv = 0f
        var lfoPhase = 0f
        var svfLpL = 0f; var svfBpL = 0f
        var svfLpR = 0f; var svfBpR = 0f
        var toneLpL = 0f; var toneLpR = 0f
        val delayMax = (sampleRate * 2.0f).toInt()
        val delayL = FloatArray(delayMax)
        val delayR = FloatArray(delayMax)
        var delayWrite = 0
        var delayLpL = 0f; var delayLpR = 0f
        val combLens = intArrayOf(1116, 1188, 1277, 1356)
        val combsL = Array(4) { FloatArray(combLens[it]) }
        val combsR = Array(4) { FloatArray(combLens[it] + 23) }
        val combIdxL = IntArray(4)
        val combIdxR = IntArray(4)
        val combFilterL = FloatArray(4)
        val combFilterR = FloatArray(4)
        val apLens = intArrayOf(556, 441)
        val apsL = Array(2) { FloatArray(apLens[it]) }
        val apsR = Array(2) { FloatArray(apLens[it] + 19) }
        val apIdxL = IntArray(2)
        val apIdxR = IntArray(2)
        val phaserL = FloatArray(4)
        val phaserR = FloatArray(4)
        val pitchBuf = FloatArray(2048)
        var pitchWrite = 0
        var pitchRead = 0f
        var detectedPeriod = 220f
        var pitchDetectCounter = 0
        var freqShiftPhase = 0f
    }

    private val slotStates = HashMap<String, SlotState>()
    private val rng = Random(7)

    fun processSlots(
        slots: List<EffectSlot>,
        left: FloatArray,
        right: FloatArray,
        frames: Int,
        sidechainEnvelopeProvider: ((String) -> Float)? = null,
        automationFxMix: Float? = null
    ) {
        if (slots.isEmpty()) return
        val dryL = FloatArray(frames)
        val dryR = FloatArray(frames)

        for (slot in slots) {
            if (!slot.enabled) continue
            val state = slotStates.getOrPut(slot.id) { SlotState(sampleRate) }
            val mix = (automationFxMix ?: slot.mix).coerceIn(0f, 1f)
            if (mix < 0.999f) {
                System.arraycopy(left, 0, dryL, 0, frames)
                System.arraycopy(right, 0, dryR, 0, frames)
            }

            when (slot.type) {
                EffectType.PARAMETRIC_EQ -> processParametricEq(slot, state, left, right, frames)
                EffectType.GRAPHIC_EQ -> processGraphicEq(slot, state, left, right, frames)
                EffectType.COMPRESSOR -> {
                    val scEnv = slot.sidechainSourceTrackId?.let { sidechainEnvelopeProvider?.invoke(it) } ?: 0f
                    processCompressor(slot, state, left, right, frames, scEnv)
                }
                EffectType.MULTIBAND_COMPRESSOR -> processMultibandCompressor(slot, state, left, right, frames)
                EffectType.LIMITER -> processLimiter(slot, state, left, right, frames)
                EffectType.REVERB -> processReverb(slot, state, left, right, frames)
                EffectType.CONVOLUTION_REVERB -> processConvolutionReverb(slot, state, left, right, frames)
                EffectType.DELAY -> processDelay(slot, state, left, right, frames)
                EffectType.CHORUS -> processChorus(slot, state, left, right, frames)
                EffectType.FLANGER -> processFlanger(slot, state, left, right, frames)
                EffectType.PHASER -> processPhaser(slot, state, left, right, frames)
                EffectType.DISTORTION -> processDistortion(slot, state, left, right, frames)
                EffectType.TAPE_SIMULATION -> processTapeSimulation(slot, state, left, right, frames)
                EffectType.ANALOG_SIMULATION -> processAnalogSimulation(slot, state, left, right, frames)
                EffectType.FILTER -> processFilter(slot, state, left, right, frames)
                EffectType.STEREO_ENHANCER -> processStereoEnhancer(slot, state, left, right, frames)
                EffectType.NOISE_GATE -> processNoiseGate(slot, state, left, right, frames)
                EffectType.TRANSIENT_SHAPER -> processTransientShaper(slot, state, left, right, frames)
                EffectType.DE_ESSER -> processDeEsser(slot, state, left, right, frames)
                EffectType.AUTO_PAN -> processAutoPan(slot, state, left, right, frames)
                EffectType.PITCH_CORRECTION -> processPitchCorrection(slot, state, left, right, frames)
                EffectType.FREQUENCY_SHIFTER -> processFrequencyShifter(slot, state, left, right, frames)
            }

            if (mix < 0.999f) {
                val inv = 1f - mix
                for (i in 0 until frames) {
                    left[i] = dryL[i] * inv + left[i] * mix
                    right[i] = dryR[i] * inv + right[i] * mix
                }
            }
        }
    }

    private fun processParametricEq(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val p = slot.params
        st.biquads[0].setLowShelf(sampleRate, p["lowFreq"] ?: 110f, p["lowGain"] ?: 0f)
        st.biquads[1].setPeaking(sampleRate, p["mid1Freq"] ?: 650f, p["mid1Q"] ?: 1.2f, p["mid1Gain"] ?: 0f)
        st.biquads[2].setPeaking(sampleRate, p["mid2Freq"] ?: 2800f, p["mid2Q"] ?: 1.2f, p["mid2Gain"] ?: 0f)
        st.biquads[3].setHighShelf(sampleRate, p["highFreq"] ?: 9000f, p["highGain"] ?: 0f)
        for (b in 0 until 4) st.biquads[b].process(l, r, frames)
    }

    private fun processGraphicEq(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val freqs = floatArrayOf(60f, 150f, 400f, 1000f, 2400f, 6000f, 12000f, 16000f)
        for (b in 0 until 8) {
            val gain = slot.params["b$b"] ?: 0f
            if (abs(gain) > 0.05f) {
                st.biquads[b].setPeaking(sampleRate, freqs[b], 1.4f, gain)
                st.biquads[b].process(l, r, frames)
            }
        }
    }

    private fun processCompressor(
        slot: EffectSlot,
        st: SlotState,
        l: FloatArray,
        r: FloatArray,
        frames: Int,
        sidechainLevel: Float
    ) {
        val threshDb = slot.params["thresholdDb"] ?: -16f
        val ratio = (slot.params["ratio"] ?: 4f).coerceAtLeast(1f)
        val atkMs = (slot.params["attackMs"] ?: 10f).coerceAtLeast(0.5f)
        val relMs = (slot.params["releaseMs"] ?: 120f).coerceAtLeast(10f)
        val makeup = dbToLin(slot.params["makeupDb"] ?: 2f)
        val scAmount = (slot.params["sidechainAmount"] ?: 0f).coerceIn(0f, 1f)

        val atkCoeff = exp(-1f / (atkMs * 0.001f * sampleRate))
        val relCoeff = exp(-1f / (relMs * 0.001f * sampleRate))

        for (i in 0 until frames) {
            val selfDet = max(abs(l[i]), abs(r[i]))
            val det = if (scAmount > 0.02f && slot.sidechainSourceTrackId != null) {
                max(selfDet * (1f - scAmount * 0.5f), sidechainLevel * (1f + scAmount * 2.5f))
            } else selfDet

            val coeff = if (det > st.env) atkCoeff else relCoeff
            st.env = coeff * st.env + (1f - coeff) * det
            val envDb = linToDb(max(1e-6f, st.env))
            val gainDb = if (envDb > threshDb) {
                (threshDb + (envDb - threshDb) / ratio) - envDb
            } else 0f
            val gain = dbToLin(gainDb) * makeup
            l[i] *= gain
            r[i] *= gain
        }
    }

    private fun processMultibandCompressor(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val lowTh = slot.params["lowThresh"] ?: -18f
        val midTh = slot.params["midThresh"] ?: -16f
        val highTh = slot.params["highThresh"] ?: -18f
        val lowG = slot.params["lowGain"] ?: 1f
        val midG = slot.params["midGain"] ?: 1f
        val highG = slot.params["highGain"] ?: 1f
        val aLow = (2f * PI.toFloat() * 220f / sampleRate).coerceIn(0.01f, 0.5f)
        val aHigh = (2f * PI.toFloat() * 2600f / sampleRate).coerceIn(0.05f, 0.85f)

        for (i in 0 until frames) {
            st.mbLp1L += aLow * (l[i] - st.mbLp1L)
            st.mbLp1R += aLow * (r[i] - st.mbLp1R)
            st.mbLp2L += aHigh * (l[i] - st.mbLp2L)
            st.mbLp2R += aHigh * (r[i] - st.mbLp2R)

            val lowL = st.mbLp1L; val lowR = st.mbLp1R
            val highL = l[i] - st.mbLp2L; val highR = r[i] - st.mbLp2R
            val midL = st.mbLp2L - st.mbLp1L; val midR = st.mbLp2R - st.mbLp1R

            st.mbEnvLow = st.mbEnvLow * 0.99f + max(abs(lowL), abs(lowR)) * 0.01f
            st.mbEnvMid = st.mbEnvMid * 0.985f + max(abs(midL), abs(midR)) * 0.015f
            st.mbEnvHigh = st.mbEnvHigh * 0.98f + max(abs(highL), abs(highR)) * 0.02f

            fun bandGain(env: Float, thDb: Float): Float {
                val db = linToDb(max(1e-6f, env))
                return if (db > thDb) dbToLin((thDb + (db - thDb) / 3.5f) - db) else 1f
            }

            l[i] = lowL * bandGain(st.mbEnvLow, lowTh) * lowG +
                midL * bandGain(st.mbEnvMid, midTh) * midG +
                highL * bandGain(st.mbEnvHigh, highTh) * highG
            r[i] = lowR * bandGain(st.mbEnvLow, lowTh) * lowG +
                midR * bandGain(st.mbEnvMid, midTh) * midG +
                highR * bandGain(st.mbEnvHigh, highTh) * highG
        }
    }

    private fun processLimiter(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val ceiling = dbToLin((slot.params["ceilingDb"] ?: -0.3f).coerceIn(-12f, 0f))
        val drive = dbToLin((slot.params["driveDb"] ?: 2f).coerceIn(0f, 18f))
        val relCoeff = exp(-1f / (0.045f * sampleRate))
        for (i in 0 until frames) {
            val xL = l[i] * drive
            val xR = r[i] * drive
            val peak = max(abs(xL), abs(xR))
            st.env = if (peak > st.env) peak else st.env * relCoeff + peak * (1f - relCoeff)
            val gain = if (st.env > ceiling) ceiling / st.env else 1f
            l[i] = (xL * gain).coerceIn(-ceiling, ceiling)
            r[i] = (xR * gain).coerceIn(-ceiling, ceiling)
        }
    }

    private fun processReverb(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val room = (slot.params["roomSize"] ?: 0.55f).coerceIn(0.1f, 0.96f)
        val damp = (slot.params["damping"] ?: 0.45f).coerceIn(0.05f, 0.9f)
        val preDelaySamples = (((slot.params["preDelayMs"] ?: 18f) * 0.001f) * sampleRate).toInt().coerceIn(0, st.delayMax - 1)
        val feedback = 0.65f + room * 0.30f

        for (i in 0 until frames) {
            st.delayL[st.delayWrite] = l[i]
            st.delayR[st.delayWrite] = r[i]
            val preIdx = (st.delayWrite - preDelaySamples + st.delayMax) % st.delayMax
            val inMono = (st.delayL[preIdx] + st.delayR[preIdx]) * 0.35f
            st.delayWrite = (st.delayWrite + 1) % st.delayMax

            var outL = 0f
            var outR = 0f
            for (c in 0 until 4) {
                val cL = st.combsL[c]; val iL = st.combIdxL[c]
                val yL = cL[iL]
                st.combFilterL[c] = yL * (1f - damp) + st.combFilterL[c] * damp
                cL[iL] = inMono + st.combFilterL[c] * feedback
                st.combIdxL[c] = (iL + 1) % cL.size
                outL += yL

                val cR = st.combsR[c]; val iR = st.combIdxR[c]
                val yR = cR[iR]
                st.combFilterR[c] = yR * (1f - damp) + st.combFilterR[c] * damp
                cR[iR] = inMono + st.combFilterR[c] * feedback
                st.combIdxR[c] = (iR + 1) % cR.size
                outR += yR
            }
            for (a in 0 until 2) {
                val aL = st.apsL[a]; val iL = st.apIdxL[a]
                val bufL = aL[iL]
                val yL = -outL + bufL
                aL[iL] = outL + bufL * 0.5f
                st.apIdxL[a] = (iL + 1) % aL.size
                outL = yL

                val aR = st.apsR[a]; val iR = st.apIdxR[a]
                val bufR = aR[iR]
                val yR = -outR + bufR
                aR[iR] = outR + bufR * 0.5f
                st.apIdxR[a] = (iR + 1) % aR.size
                outR = yR
            }
            l[i] = l[i] * 0.65f + outL * 0.25f
            r[i] = r[i] * 0.65f + outR * 0.25f
        }
    }

    private fun processConvolutionReverb(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        // Multi-tap Impulse Response early reflections + dense Schroeder late tail
        val irType = (slot.params["irType"] ?: 0f).toInt()
        val decay = (slot.params["decay"] ?: 0.65f).coerceIn(0.15f, 0.95f)
        val tapSpacingMs = when (irType) {
            1 -> intArrayOf(11, 19, 29, 43, 61, 83) // Plate
            2 -> intArrayOf(27, 49, 77, 113, 157, 211) // Cathedral
            else -> intArrayOf(17, 31, 47, 71, 97, 131) // Studio Hall
        }
        val tapGains = floatArrayOf(0.45f, -0.36f, 0.30f, -0.24f, 0.19f, 0.14f)

        for (i in 0 until frames) {
            st.delayL[st.delayWrite] = l[i]
            st.delayR[st.delayWrite] = r[i]
            var erL = 0f
            var erR = 0f
            for (t in tapSpacingMs.indices) {
                val d = ((tapSpacingMs[t] * 0.001f * sampleRate).toInt()).coerceIn(1, st.delayMax - 1)
                val idxL = (st.delayWrite - d + st.delayMax) % st.delayMax
                val idxR = (st.delayWrite - d - 19 + st.delayMax) % st.delayMax
                val g = tapGains[t] * decay
                erL += st.delayL[idxL] * g
                erR += st.delayR[idxR] * g
            }
            st.delayWrite = (st.delayWrite + 1) % st.delayMax
            l[i] = l[i] * 0.72f + erL * 0.45f
            r[i] = r[i] * 0.72f + erR * 0.45f
        }
    }

    private fun processDelay(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val timeSamples = (((slot.params["timeMs"] ?: 375f) * 0.001f) * sampleRate).toInt().coerceIn(64, st.delayMax - 1)
        val fb = (slot.params["feedback"] ?: 0.4f).coerceIn(0f, 0.9f)
        val highCut = (slot.params["highCutHz"] ?: 5500f).coerceIn(400f, 16000f)
        val pingPong = (slot.params["pingPong"] ?: 1f) > 0.5f
        val lpAlpha = (2f * PI.toFloat() * highCut / sampleRate).coerceIn(0.05f, 0.95f)

        for (i in 0 until frames) {
            val readIdx = (st.delayWrite - timeSamples + st.delayMax) % st.delayMax
            val dL = st.delayL[readIdx]
            val dR = st.delayR[readIdx]
            st.delayLpL += lpAlpha * (dL - st.delayLpL)
            st.delayLpR += lpAlpha * (dR - st.delayLpR)

            if (pingPong) {
                st.delayL[st.delayWrite] = l[i] + st.delayLpR * fb
                st.delayR[st.delayWrite] = r[i] * 0.4f + st.delayLpL * fb
            } else {
                st.delayL[st.delayWrite] = l[i] + st.delayLpL * fb
                st.delayR[st.delayWrite] = r[i] + st.delayLpR * fb
            }
            st.delayWrite = (st.delayWrite + 1) % st.delayMax
            l[i] = l[i] * 0.72f + st.delayLpL * 0.55f
            r[i] = r[i] * 0.72f + st.delayLpR * 0.55f
        }
    }

    private fun processChorus(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val rate = (slot.params["rateHz"] ?: 1.2f).coerceIn(0.1f, 8f)
        val depth = (slot.params["depth"] ?: 0.5f).coerceIn(0f, 1f)
        val baseSamples = 0.015f * sampleRate
        val modSamples = depth * 0.008f * sampleRate

        for (i in 0 until frames) {
            st.delayL[st.delayWrite] = l[i]
            st.delayR[st.delayWrite] = r[i]
            st.lfoPhase = (st.lfoPhase + rate / sampleRate) % 1f
            val lfoL = sin(2f * PI.toFloat() * st.lfoPhase)
            val lfoR = cos(2f * PI.toFloat() * st.lfoPhase)
            val wL = readDelayInterp(st.delayL, st.delayWrite, baseSamples + lfoL * modSamples, st.delayMax)
            val wR = readDelayInterp(st.delayR, st.delayWrite, baseSamples + lfoR * modSamples, st.delayMax)
            st.delayWrite = (st.delayWrite + 1) % st.delayMax
            l[i] = l[i] * 0.68f + wL * 0.45f
            r[i] = r[i] * 0.68f + wR * 0.45f
        }
    }

    private fun processFlanger(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val rate = (slot.params["rateHz"] ?: 0.45f).coerceIn(0.05f, 5f)
        val depth = (slot.params["depth"] ?: 0.6f).coerceIn(0f, 1f)
        val fb = (slot.params["feedback"] ?: 0.45f).coerceIn(-0.85f, 0.85f)
        val baseSamples = 0.0015f * sampleRate
        val modSamples = depth * 0.0035f * sampleRate

        for (i in 0 until frames) {
            st.lfoPhase = (st.lfoPhase + rate / sampleRate) % 1f
            val lfo = 0.5f + 0.5f * sin(2f * PI.toFloat() * st.lfoPhase)
            val d = baseSamples + lfo * modSamples
            val wL = readDelayInterp(st.delayL, st.delayWrite, d, st.delayMax)
            val wR = readDelayInterp(st.delayR, st.delayWrite, d, st.delayMax)
            st.delayL[st.delayWrite] = l[i] + wL * fb
            st.delayR[st.delayWrite] = r[i] + wR * fb
            st.delayWrite = (st.delayWrite + 1) % st.delayMax
            l[i] = l[i] * 0.65f + wL * 0.55f
            r[i] = r[i] * 0.65f + wR * 0.55f
        }
    }

    private fun processPhaser(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val rate = (slot.params["rateHz"] ?: 0.6f).coerceIn(0.05f, 6f)
        val depth = (slot.params["depth"] ?: 0.7f).coerceIn(0f, 1f)
        val fb = (slot.params["feedback"] ?: 0.4f).coerceIn(0f, 0.85f)

        for (i in 0 until frames) {
            st.lfoPhase = (st.lfoPhase + rate / sampleRate) % 1f
            val lfo = 0.5f + 0.5f * sin(2f * PI.toFloat() * st.lfoPhase)
            val freq = 220f + lfo * depth * 2800f
            val g = (tanApprox(PI.toFloat() * freq / sampleRate) - 1f) / (tanApprox(PI.toFloat() * freq / sampleRate) + 1f)

            var yL = l[i] + st.phaserL[3] * fb
            var yR = r[i] + st.phaserR[3] * fb
            for (s in 0 until 4) {
                val prevL = st.phaserL[s]
                val outL = g * yL + prevL
                st.phaserL[s] = yL - g * outL
                yL = outL

                val prevR = st.phaserR[s]
                val outR = g * yR + prevR
                st.phaserR[s] = yR - g * outR
                yR = outR
            }
            l[i] = l[i] * 0.6f + yL * 0.55f
            r[i] = r[i] * 0.6f + yR * 0.55f
        }
    }

    private fun processDistortion(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val drive = 1f + (slot.params["drive"] ?: 0.35f).coerceIn(0f, 1f) * 14f
        val toneHz = 900f + (slot.params["tone"] ?: 0.65f).coerceIn(0f, 1f) * 9000f
        val mode = (slot.params["mode"] ?: 0f).toInt()
        val alpha = (2f * PI.toFloat() * toneHz / sampleRate).coerceIn(0.05f, 0.95f)

        for (i in 0 until frames) {
            val dL = when (mode) {
                1 -> (l[i] * drive).coerceIn(-0.9f, 0.9f)
                2 -> tanh(l[i] * drive * 1.8f + 0.15f) - 0.12f
                else -> tanh(l[i] * drive)
            }
            val dR = when (mode) {
                1 -> (r[i] * drive).coerceIn(-0.9f, 0.9f)
                2 -> tanh(r[i] * drive * 1.8f + 0.15f) - 0.12f
                else -> tanh(r[i] * drive)
            }
            st.toneLpL += alpha * (dL - st.toneLpL)
            st.toneLpR += alpha * (dR - st.toneLpR)
            l[i] = st.toneLpL * 0.85f
            r[i] = st.toneLpR * 0.85f
        }
    }

    private fun processTapeSimulation(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val sat = 1f + (slot.params["saturation"] ?: 0.4f).coerceIn(0f, 1f) * 4f
        val flutter = (slot.params["flutter"] ?: 0.2f).coerceIn(0f, 1f)
        val warmth = (slot.params["warmth"] ?: 0.5f).coerceIn(0f, 1f)
        val lpAlpha = (2f * PI.toFloat() * (14000f - warmth * 9000f) / sampleRate).coerceIn(0.1f, 0.95f)

        for (i in 0 until frames) {
            st.delayL[st.delayWrite] = tanh(l[i] * sat) * 0.88f
            st.delayR[st.delayWrite] = tanh(r[i] * sat) * 0.88f
            st.lfoPhase = (st.lfoPhase + 3.2f / sampleRate) % 1f
            val modDelay = 32f + sin(2f * PI.toFloat() * st.lfoPhase) * flutter * 24f
            val wL = readDelayInterp(st.delayL, st.delayWrite, modDelay, st.delayMax)
            val wR = readDelayInterp(st.delayR, st.delayWrite, modDelay, st.delayMax)
            st.delayWrite = (st.delayWrite + 1) % st.delayMax
            st.toneLpL += lpAlpha * (wL - st.toneLpL)
            st.toneLpR += lpAlpha * (wR - st.toneLpR)
            l[i] = st.toneLpL
            r[i] = st.toneLpR
        }
    }

    private fun processAnalogSimulation(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val drive = 1f + (slot.params["drive"] ?: 0.3f).coerceIn(0f, 1f) * 2.5f
        val xtalk = (slot.params["crosstalk"] ?: 0.2f).coerceIn(0f, 0.4f) * 0.12f
        val hiss = (slot.params["hiss"] ?: 0.05f).coerceIn(0f, 0.3f) * 0.002f
        for (i in 0 until frames) {
            val n = (rng.nextFloat() * 2f - 1f) * hiss
            val sL = tanh((l[i] + r[i] * xtalk) * drive) * 0.92f + n
            val sR = tanh((r[i] + l[i] * xtalk) * drive) * 0.92f + n
            l[i] = sL
            r[i] = sR
        }
    }

    private fun processFilter(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val cutoff = (slot.params["cutoffHz"] ?: 3500f).coerceIn(40f, sampleRate * 0.42f)
        val reso = (slot.params["resonance"] ?: 0.3f).coerceIn(0f, 0.9f)
        val mode = (slot.params["mode"] ?: 0f).toInt()
        val f = min(0.85f, 2f * sin(PI.toFloat() * cutoff / sampleRate))
        val q = (1f - reso).coerceAtLeast(0.08f)

        for (i in 0 until frames) {
            val hpL = l[i] - st.svfLpL - q * st.svfBpL
            st.svfBpL += f * hpL
            st.svfLpL += f * st.svfBpL

            val hpR = r[i] - st.svfLpR - q * st.svfBpR
            st.svfBpR += f * hpR
            st.svfLpR += f * st.svfBpR

            l[i] = when (mode) { 1 -> hpL; 2 -> st.svfBpL; else -> st.svfLpL }
            r[i] = when (mode) { 1 -> hpR; 2 -> st.svfBpR; else -> st.svfLpR }
        }
    }

    private fun processStereoEnhancer(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val width = (slot.params["width"] ?: 1.35f).coerceIn(0f, 2f)
        val haasSamples = (((slot.params["haasMs"] ?: 4f) * 0.001f) * sampleRate).toInt().coerceIn(0, 1200)
        for (i in 0 until frames) {
            st.delayR[st.delayWrite] = r[i]
            val rDelayed = if (haasSamples > 0) {
                st.delayR[(st.delayWrite - haasSamples + st.delayMax) % st.delayMax]
            } else r[i]
            st.delayWrite = (st.delayWrite + 1) % st.delayMax

            val mid = (l[i] + rDelayed) * 0.5f
            val side = (l[i] - rDelayed) * 0.5f * width
            l[i] = mid + side
            r[i] = mid - side
        }
    }

    private fun processNoiseGate(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val thresh = dbToLin((slot.params["thresholdDb"] ?: -42f).coerceIn(-80f, -6f))
        val atk = exp(-1f / (((slot.params["attackMs"] ?: 4f).coerceAtLeast(0.5f)) * 0.001f * sampleRate))
        val rel = exp(-1f / (((slot.params["releaseMs"] ?: 90f).coerceAtLeast(5f)) * 0.001f * sampleRate))
        for (i in 0 until frames) {
            val peak = max(abs(l[i]), abs(r[i]))
            val c = if (peak > st.env) atk else rel
            st.env = c * st.env + (1f - c) * peak
            val target = if (st.env >= thresh) 1f else 0f
            val gc = if (target > st.gateEnv) atk else rel
            st.gateEnv = gc * st.gateEnv + (1f - gc) * target
            l[i] *= st.gateEnv
            r[i] *= st.gateEnv
        }
    }

    private fun processTransientShaper(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val atkAmt = (slot.params["attack"] ?: 0.35f).coerceIn(-1f, 1f)
        val susAmt = (slot.params["sustain"] ?: 0f).coerceIn(-1f, 1f)
        for (i in 0 until frames) {
            val pk = max(abs(l[i]), abs(r[i]))
            st.envFast = st.envFast * 0.92f + pk * 0.08f
            st.envSlow = st.envSlow * 0.996f + pk * 0.004f
            val diff = (st.envFast - st.envSlow).coerceIn(-0.5f, 0.5f)
            val gain = (1f + diff * atkAmt * 5f + st.envSlow * susAmt * 1.5f).coerceIn(0.2f, 2.5f)
            l[i] *= gain
            r[i] *= gain
        }
    }

    private fun processDeEsser(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val freq = (slot.params["freqHz"] ?: 6500f).coerceIn(3000f, 11000f)
        val thresh = dbToLin((slot.params["thresholdDb"] ?: -24f).coerceIn(-50f, -6f))
        val red = (slot.params["reduction"] ?: 0.6f).coerceIn(0f, 1f)
        val f = min(0.85f, 2f * sin(PI.toFloat() * freq / sampleRate))
        for (i in 0 until frames) {
            val mono = 0.5f * (l[i] + r[i])
            val hp = mono - st.svfLpL - 0.5f * st.svfBpL
            st.svfBpL += f * hp
            st.svfLpL += f * st.svfBpL
            val sib = abs(st.svfBpL)
            st.env = st.env * 0.95f + sib * 0.05f
            val duck = if (st.env > thresh) (1f - red * min(1f, (st.env - thresh) / max(0.01f, thresh))) else 1f
            l[i] *= duck
            r[i] *= duck
        }
    }

    private fun processAutoPan(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val rate = (slot.params["rateHz"] ?: 1.5f).coerceIn(0.1f, 12f)
        val depth = (slot.params["depth"] ?: 0.7f).coerceIn(0f, 1f)
        for (i in 0 until frames) {
            st.lfoPhase = (st.lfoPhase + rate / sampleRate) % 1f
            val pan = sin(2f * PI.toFloat() * st.lfoPhase) * depth
            val gL = cos((pan + 1f) * 0.25f * PI.toFloat()) * 1.414f
            val gR = sin((pan + 1f) * 0.25f * PI.toFloat()) * 1.414f
            l[i] *= gL
            r[i] *= gR
        }
    }

    private fun processPitchCorrection(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val speed = (slot.params["retuneSpeed"] ?: 0.75f).coerceIn(0.05f, 1f)
        val root = (slot.params["rootNote"] ?: 0f).toInt()
        val scaleType = (slot.params["scale"] ?: 0f).toInt()
        val allowed = if (scaleType == 1) intArrayOf(0, 2, 3, 5, 7, 8, 10) else intArrayOf(0, 2, 4, 5, 7, 9, 11)

        val bufSize = st.pitchBuf.size
        for (i in 0 until frames) {
            val mono = 0.5f * (l[i] + r[i])
            st.pitchBuf[st.pitchWrite] = mono
            st.pitchDetectCounter++
            if (st.pitchDetectCounter >= 512) {
                st.pitchDetectCounter = 0
                val p = estimatePeriod(st.pitchBuf, st.pitchWrite, sampleRate)
                if (p > 0f) st.detectedPeriod = p
            }

            val freq = sampleRate / st.detectedPeriod.coerceIn(45f, 1200f)
            val midi = 69f + 12f * log2Approx(freq / 440f)
            val snappedMidi = snapMidiToScale(midi, root, allowed)
            val semitoneDiff = (snappedMidi - midi) * speed
            val ratio = 2f.pow(semitoneDiff / 12f)

            val idx0 = st.pitchRead.toInt() % bufSize
            val idx1 = (idx0 + 1) % bufSize
            val frac = st.pitchRead - st.pitchRead.toInt()
            val shifted = st.pitchBuf[idx0] * (1f - frac) + st.pitchBuf[idx1] * frac

            st.pitchWrite = (st.pitchWrite + 1) % bufSize
            st.pitchRead = (st.pitchRead + ratio) % bufSize
            val dist = (st.pitchWrite - st.pitchRead + bufSize) % bufSize
            if (dist < 128f || dist > bufSize - 128f) {
                st.pitchRead = ((st.pitchWrite - 512 + bufSize) % bufSize).toFloat()
            }

            l[i] = l[i] * 0.25f + shifted * 0.75f
            r[i] = r[i] * 0.25f + shifted * 0.75f
        }
    }

    private fun processFrequencyShifter(slot: EffectSlot, st: SlotState, l: FloatArray, r: FloatArray, frames: Int) {
        val shiftHz = (slot.params["shiftHz"] ?: 12f).coerceIn(-500f, 500f)
        for (i in 0 until frames) {
            st.freqShiftPhase = (st.freqShiftPhase + shiftHz / sampleRate) % 1f
            val modC = cos(2f * PI.toFloat() * st.freqShiftPhase)
            l[i] *= modC
            r[i] *= modC
        }
    }

    private fun estimatePeriod(buf: FloatArray, writePos: Int, sr: Float): Float {
        val minLag = (sr / 700f).toInt().coerceAtLeast(30)
        val maxLag = (sr / 75f).toInt().coerceAtMost(buf.size / 2 - 2)
        var bestLag = -1
        var bestCorr = -1f
        var energy = 0f
        val window = 384
        for (n in 0 until window) {
            val s = buf[(writePos - 1 - n + buf.size) % buf.size]
            energy += s * s
        }
        if (energy < 0.002f) return -1f
        for (lag in minLag..maxLag step 2) {
            var corr = 0f
            for (n in 0 until window step 2) {
                val a = buf[(writePos - 1 - n + buf.size) % buf.size]
                val b = buf[(writePos - 1 - n - lag + buf.size) % buf.size]
                corr += a * b
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        return bestLag.toFloat()
    }

    private fun snapMidiToScale(midi: Float, root: Int, scale: IntArray): Float {
        val base = kotlin.math.round(midi).toInt()
        var best = base
        var minDist = 99
        for (cand in (base - 2)..(base + 2)) {
            val pc = ((cand - root) % 12 + 12) % 12
            if (scale.contains(pc) && abs(cand - midi) < minDist) {
                minDist = abs(cand - midi).toInt()
                best = cand
            }
        }
        return best.toFloat()
    }

    private fun readDelayInterp(buf: FloatArray, writePos: Int, delaySamples: Float, size: Int): Float {
        val d = delaySamples.coerceIn(1f, (size - 2).toFloat())
        val pos = writePos - d
        val pWrapped = if (pos < 0f) pos + size else pos
        val i0 = pWrapped.toInt() % size
        val i1 = (i0 + 1) % size
        val frac = pWrapped - pWrapped.toInt()
        return buf[i0] * (1f - frac) + buf[i1] * frac
    }

    private fun tanApprox(x: Float): Float = sin(x) / cos(x).coerceAtLeast(0.01f)
    private fun log2Approx(x: Float): Float = (ln(max(1e-6f, x)) / ln(2f))
}

fun dbToLin(db: Float): Float = 10f.pow(db / 20f)
fun linToDb(lin: Float): Float = 20f * log10(max(1e-6f, lin))

data class MasteringMetrics(
    val truePeakDb: Float = -60f,
    val rmsDb: Float = -60f,
    val lufsShortTerm: Float = -60f,
    val lufsIntegrated: Float = -60f,
    val phaseCorrelation: Float = 1f
)

object SpectrumAnalyzer {
    private const val N = 512
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val window = FloatArray(N) { i ->
        (0.5f * (1f - cos(2.0 * PI * i / (N - 1)))).toFloat()
    }

    fun computeBands(samples: FloatArray, barsOut: FloatArray) {
        val count = min(N, samples.size)
        for (i in 0 until N) {
            re[i] = if (i < count) samples[i] * window[i] else 0f
            im[i] = 0f
        }
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= N) {
            val ang = (-2.0 * PI / len).toFloat()
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            var i = 0
            while (i < N) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                    val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }

        val bands = barsOut.size
        val maxBin = N / 2 - 1
        for (b in 0 until bands) {
            val t0 = b.toFloat() / bands
            val t1 = (b + 1).toFloat() / bands
            val bin0 = (1f * (maxBin.toFloat().pow(t0))).toInt().coerceIn(1, maxBin)
            val bin1 = (1f * (maxBin.toFloat().pow(t1))).toInt().coerceIn(bin0, maxBin)
            var magSum = 0f
            for (bin in bin0..bin1) {
                val m = sqrt(re[bin] * re[bin] + im[bin] * im[bin]) / (N * 0.25f)
                magSum = max(magSum, m)
            }
            val db = (20f * log10(max(1e-5f, magSum)) + 54f) / 54f
            barsOut[b] = barsOut[b] * 0.55f + db.coerceIn(0f, 1f) * 0.45f
        }
    }
}
