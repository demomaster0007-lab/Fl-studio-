package com.example.audio

import com.example.model.MusicalScale
import com.example.model.PianoNote
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class TunerReading(
    val hz: Float = 0f,
    val noteName: String = "--",
    val centsOffset: Float = 0f,
    val confidence: Float = 0f
)

data class LocalAudioIntelReport(
    val estimatedBpm: Float,
    val detectedKeyName: String,
    val detectedScale: MusicalScale,
    val rootMidiPitchClass: Int,
    val peakDb: Float,
    val hasClipping: Boolean,
    val noiseFloorDb: Float,
    val transcribedNotes: List<PianoNote>
)

/**
 * Deterministic on-device audio DSP analysis: YIN-style pitch tuner,
 * onset-envelope BPM estimator, chromagram key detector, chord identifier,
 * and onset-to-MIDI note transcription fallback.
 */
object AudioIntelligence {

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun detectLiveTuner(samples: FloatArray, sampleRate: Int): TunerReading {
        if (samples.size < 512) return TunerReading()
        var rms = 0f
        for (s in samples) rms += s * s
        rms = sqrt(rms / samples.size)
        if (rms < 0.008f) return TunerReading()

        val n = min(samples.size, 2048)
        val minLag = max(16, sampleRate / 1100) // ~1100 Hz max
        val maxLag = min(n / 2 - 1, sampleRate / 55) // ~55 Hz min
        if (maxLag <= minLag) return TunerReading()

        // Difference function (YIN core) for robust fundamental tracking without octave jumps
        val diff = FloatArray(maxLag + 1)
        for (tau in minLag..maxLag) {
            var sum = 0f
            for (j in 0 until (n - maxLag)) {
                val d = samples[j] - samples[j + tau]
                sum += d * d
            }
            diff[tau] = sum
        }

        // Cumulative mean normalized difference
        val cmndf = FloatArray(maxLag + 1) { 1f }
        var runningSum = 0f
        for (tau in minLag..maxLag) {
            runningSum += diff[tau]
            cmndf[tau] = if (runningSum > 1e-9f) diff[tau] * (tau - minLag + 1) / runningSum else 1f
        }

        var bestTau = minLag
        var bestVal = 1f
        for (tau in minLag until maxLag) {
            if (cmndf[tau] < bestVal) {
                bestVal = cmndf[tau]
                bestTau = tau
            }
            if (cmndf[tau] < 0.14f && cmndf[tau] <= cmndf[tau + 1]) {
                bestTau = tau
                bestVal = cmndf[tau]
                break
            }
        }
        if (bestVal > 0.45f) return TunerReading()

        // Parabolic interpolation around bestTau
        val betterTau = if (bestTau in (minLag + 1) until maxLag) {
            val s0 = cmndf[bestTau - 1]
            val s1 = cmndf[bestTau]
            val s2 = cmndf[bestTau + 1]
            val denom = 2f * (2f * s1 - s2 - s0)
            if (abs(denom) > 1e-6f) bestTau + (s2 - s0) / denom else bestTau.toFloat()
        } else bestTau.toFloat()

        val hz = (sampleRate / betterTau).coerceIn(40f, 1800f)
        val midiExact = 69f + 12f * log2(hz / 440f)
        val midiRounded = midiExact.roundToInt()
        val cents = (midiExact - midiRounded) * 100f
        val pc = ((midiRounded % 12) + 12) % 12
        val oct = (midiRounded / 12) - 1

        return TunerReading(
            hz = hz,
            noteName = "${NOTE_NAMES[pc]}$oct",
            centsOffset = cents.coerceIn(-50f, 50f),
            confidence = (1f - bestVal).coerceIn(0f, 1f)
        )
    }

    fun detectChordName(midiPitches: Collection<Int>): String {
        val pcs = midiPitches.map { ((it % 12) + 12) % 12 }.distinct().sorted()
        if (pcs.isEmpty()) return "--"
        if (pcs.size == 1) return NOTE_NAMES[pcs.first()]
        if (pcs.size == 2) {
            val iv = (pcs[1] - pcs[0] + 12) % 12
            return when (iv) {
                7 -> "${NOTE_NAMES[pcs[0]]}5"
                4 -> "${NOTE_NAMES[pcs[0]]} (Maj3)"
                3 -> "${NOTE_NAMES[pcs[0]]} (Min3)"
                else -> "${NOTE_NAMES[pcs[0]]}+${NOTE_NAMES[pcs[1]]}"
            }
        }

        val templates = listOf(
            "" to setOf(0, 4, 7),
            "m" to setOf(0, 3, 7),
            "maj7" to setOf(0, 4, 7, 11),
            "m7" to setOf(0, 3, 7, 10),
            "7" to setOf(0, 4, 7, 10),
            "dim" to setOf(0, 3, 6),
            "aug" to setOf(0, 4, 8),
            "sus4" to setOf(0, 5, 7),
            "sus2" to setOf(0, 2, 7),
            "add9" to setOf(0, 2, 4, 7)
        )

        var bestName = "${NOTE_NAMES[pcs.first()]} Cluster"
        var bestScore = -1
        for (root in pcs) {
            val norm = pcs.map { (it - root + 12) % 12 }.toSet()
            for ((suffix, tmpl) in templates) {
                val overlap = norm.intersect(tmpl).size
                val extra = (norm - tmpl).size
                val score = overlap * 3 - extra * 2 - if (tmpl.size > norm.size) 1 else 0
                if (overlap >= 3 && score > bestScore) {
                    bestScore = score
                    bestName = "${NOTE_NAMES[root]}$suffix"
                }
            }
        }
        return bestName
    }

    fun analyzeLocalAudio(samples: FloatArray, sampleRate: Int): LocalAudioIntelReport {
        if (samples.size < 1024) {
            return LocalAudioIntelReport(
                estimatedBpm = 120f,
                detectedKeyName = "C Minor",
                detectedScale = MusicalScale.NATURAL_MINOR,
                rootMidiPitchClass = 0,
                peakDb = -60f,
                hasClipping = false,
                noiseFloorDb = -60f,
                transcribedNotes = emptyList()
            )
        }

        val basic = AudioCodecUtil.analyzeAudioRegion(samples, sampleRate)
        var peakCount = 0
        for (s in samples) if (abs(s) >= 0.985f) peakCount++
        val hasClipping = peakCount > max(8, samples.size / 1000)

        // Noise floor from quietest 10% of 25ms frames
        val winSize = max(256, sampleRate / 40)
        val frameRms = ArrayList<Float>()
        var idx = 0
        while (idx + winSize <= samples.size) {
            var sq = 0f
            for (k in idx until idx + winSize) sq += samples[k] * samples[k]
            frameRms.add(sqrt(sq / winSize))
            idx += winSize
        }
        val sortedRms = frameRms.sorted()
        val floorLin = sortedRms.getOrElse((sortedRms.size * 0.1f).toInt()) { 0.001f }
        val noiseFloorDb = linToDb(max(1e-5f, floorLin))

        val bpm = estimateBpmFromOnsets(samples, sampleRate)
        val (keyName, scale, rootPc) = estimateKeyFromChromagram(samples, sampleRate)
        val midiNotes = transcribeMonoPitchToMidi(samples, sampleRate, bpm)

        return LocalAudioIntelReport(
            estimatedBpm = bpm,
            detectedKeyName = keyName,
            detectedScale = scale,
            rootMidiPitchClass = rootPc,
            peakDb = basic.peakDb,
            hasClipping = hasClipping,
            noiseFloorDb = noiseFloorDb,
            transcribedNotes = midiNotes
        )
    }

    fun estimateBpmFromOnsets(samples: FloatArray, sampleRate: Int): Float {
        val hop = max(256, sampleRate / 80) // ~12.5 ms envelope hop
        val envLen = samples.size / hop
        if (envLen < 16) return 120f
        val env = FloatArray(envLen) { f ->
            var sum = 0f
            val base = f * hop
            for (i in 0 until hop) sum += abs(samples[base + i])
            sum / hop
        }
        val onset = FloatArray(envLen) { f ->
            if (f == 0) 0f else max(0f, env[f] - env[f - 1])
        }
        val envRate = sampleRate.toFloat() / hop
        val minLag = max(4, (envRate * 60f / 185f).toInt())
        val maxLag = min(envLen / 2, (envRate * 60f / 65f).toInt())
        if (maxLag <= minLag) return 120f

        var bestLag = minLag
        var bestScore = -1f
        for (lag in minLag..maxLag) {
            var corr = 0f
            for (i in 0 until (envLen - lag)) {
                corr += onset[i] * onset[i + lag]
            }
            if (corr > bestScore) {
                bestScore = corr
                bestLag = lag
            }
        }
        return ((60f * envRate) / bestLag).roundToInt().toFloat().coerceIn(60f, 185f)
    }

    fun estimateKeyFromChromagram(samples: FloatArray, sampleRate: Int): Triple<String, MusicalScale, Int> {
        val chroma = FloatArray(12)
        val segLen = min(samples.size, sampleRate * 8)
        val step = max(512, segLen / 20)
        var pos = 0
        while (pos + 2048 <= segLen) {
            val chunk = samples.copyOfRange(pos, pos + 2048)
            val tuner = detectLiveTuner(chunk, sampleRate)
            if (tuner.hz > 40f && tuner.confidence > 0.4f) {
                val midi = (69f + 12f * log2(tuner.hz / 440f)).roundToInt()
                val pc = ((midi % 12) + 12) % 12
                chroma[pc] += tuner.confidence
            }
            pos += step
        }
        if (chroma.sum() < 0.01f) return Triple("C Minor", MusicalScale.NATURAL_MINOR, 0)

        var bestRoot = 0
        var bestScale = MusicalScale.NATURAL_MINOR
        var bestScore = -1f
        for (root in 0..11) {
            for (sc in listOf(MusicalScale.MAJOR, MusicalScale.NATURAL_MINOR)) {
                var scScore = 0f
                for (pc in 0..11) {
                    val rel = (pc - root + 12) % 12
                    if (rel in sc.intervals) scScore += chroma[pc] else scScore -= chroma[pc] * 0.6f
                }
                if (scScore > bestScore) {
                    bestScore = scScore
                    bestRoot = root
                    bestScale = sc
                }
            }
        }
        val label = "${NOTE_NAMES[bestRoot]} ${if (bestScale == MusicalScale.MAJOR) "Major" else "Minor"}"
        return Triple(label, bestScale, bestRoot)
    }

    fun transcribeMonoPitchToMidi(samples: FloatArray, sampleRate: Int, bpm: Float): List<PianoNote> {
        val stepSec = (60f / bpm.coerceIn(50f, 200f)) * 0.25f // 16th-note grid
        val winSamples = max(512, (stepSec * sampleRate).toInt())
        val maxSteps = min(64, samples.size / winSamples)
        if (maxSteps <= 0) return emptyList()

        val notes = ArrayList<PianoNote>()
        var lastPitch = -1
        var curStartBeat = 0f
        var curDurBeats = 0f
        var curVel = 0.8f

        for (step in 0 until maxSteps) {
            val start = step * winSamples
            val chunk = samples.copyOfRange(start, min(samples.size, start + min(winSamples, 2048)))
            val reading = detectLiveTuner(chunk, sampleRate)
            var peak = 0f
            for (s in chunk) peak = max(peak, abs(s))

            if (reading.hz > 50f && reading.confidence > 0.52f && peak > 0.04f) {
                val pitch = (69f + 12f * log2(reading.hz / 440f)).roundToInt().coerceIn(24, 96)
                val beat = step * 0.25f
                if (pitch == lastPitch) {
                    curDurBeats += 0.25f
                } else {
                    if (lastPitch != -1 && curDurBeats >= 0.25f) {
                        notes.add(PianoNote(pitch = lastPitch, startBeat = curStartBeat, durationBeats = curDurBeats, velocity = curVel))
                    }
                    lastPitch = pitch
                    curStartBeat = beat
                    curDurBeats = 0.25f
                    curVel = (0.4f + peak * 0.6f).coerceIn(0.35f, 1f)
                }
            } else if (lastPitch != -1) {
                notes.add(PianoNote(pitch = lastPitch, startBeat = curStartBeat, durationBeats = curDurBeats, velocity = curVel))
                lastPitch = -1
                curDurBeats = 0f
            }
        }
        if (lastPitch != -1 && curDurBeats >= 0.25f) {
            notes.add(PianoNote(pitch = lastPitch, startBeat = curStartBeat, durationBeats = curDurBeats, velocity = curVel))
        }
        return notes
    }
}
