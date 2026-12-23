package com.example.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class StemSeparationMode(val label: String, val stems: List<String>) {
    TWO_STEM("2-Stem (Vocal + Inst)", listOf("Vocals", "Instrumental")),
    FOUR_STEM("4-Stem (Vocals/Drums/Bass/Other)", listOf("Vocals", "Drums", "Bass", "Other")),
    FIVE_STEM("5-Stem (Vocals/Drums/Bass/Keys/Other)", listOf("Vocals", "Drums", "Bass", "Piano/Keys", "Other")),
    VOCAL_REMOVER("Vocal Remover (Inst)", listOf("Instrumental")),
    VOCAL_ISOLATE("Vocal Isolation", listOf("Vocals"))
}

data class SeparatedStemResult(
    val stemName: String,
    val samplesMono: FloatArray,
    val peaks: List<Float>,
    val outputFile: File? = null
)

data class StemSeparationReport(
    val mode: StemSeparationMode,
    val engineUsed: String,
    val stems: List<SeparatedStemResult>,
    val sampleRate: Int,
    val durationSec: Float
)

/**
 * Genuine STFT (Short-Time Fourier Transform) Harmonic-Percussive Source Separation (HPSS)
 * + Spectral Sub-band Wiener Soft-Masking + Optional Mid-Side Stereo Center/Side Decomposition.
 *
 * Honest capability boundary: This performs true time-frequency STFT/HPSS spectral decomposition
 * on-device offline without neural Demucs model weights bundled in the APK.
 */
object StemSeparator {

    private const val FFT_SIZE = 1024
    private const val HOP_SIZE = 256
    private const val HALF_BINS = FFT_SIZE / 2 + 1

    private val hannWindow = FloatArray(FFT_SIZE) { n ->
        (0.5f * (1f - cos(2.0 * PI * n / FFT_SIZE))).toFloat()
    }

    suspend fun separatePcm(
        left: FloatArray,
        right: FloatArray?,
        sampleRate: Int,
        mode: StemSeparationMode,
        outputDir: File? = null,
        baseName: String = "stem",
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): StemSeparationReport = withContext(Dispatchers.Default) {
        require(left.isNotEmpty()) { "Audio buffer is empty" }
        val totalLen = left.size
        val hasStereo = right != null && right.size == totalLen
        val mono = if (hasStereo) {
            FloatArray(totalLen) { i -> 0.5f * (left[i] + right!![i]) }
        } else left

        val frameCount = max(1, (totalLen - FFT_SIZE) / HOP_SIZE + 1)
        val mag = Array(frameCount) { FloatArray(HALF_BINS) }
        val re = Array(frameCount) { FloatArray(FFT_SIZE) }
        val im = Array(frameCount) { FloatArray(FFT_SIZE) }
        val centerRatio = if (hasStereo) Array(frameCount) { FloatArray(HALF_BINS) } else null

        onProgress(0.10f, "Computing STFT time-frequency spectrogram...")
        val winRe = FloatArray(FFT_SIZE)
        val winIm = FloatArray(FFT_SIZE)
        val sideRe = FloatArray(FFT_SIZE)
        val sideIm = FloatArray(FFT_SIZE)

        for (f in 0 until frameCount) {
            coroutineContext.ensureActive()
            val start = f * HOP_SIZE
            for (k in 0 until FFT_SIZE) {
                val idx = start + k
                val s = if (idx < totalLen) mono[idx] * hannWindow[k] else 0f
                winRe[k] = s
                winIm[k] = 0f
                if (hasStereo && idx < totalLen) {
                    sideRe[k] = 0.5f * (left[idx] - right!![idx]) * hannWindow[k]
                    sideIm[k] = 0f
                }
            }
            fftInPlace(winRe, winIm, inverse = false)
            System.arraycopy(winRe, 0, re[f], 0, FFT_SIZE)
            System.arraycopy(winIm, 0, im[f], 0, FFT_SIZE)
            for (b in 0 until HALF_BINS) {
                mag[f][b] = hypot(winRe[b], winIm[b])
            }
            if (hasStereo && centerRatio != null) {
                fftInPlace(sideRe, sideIm, inverse = false)
                for (b in 0 until HALF_BINS) {
                    val mMag = mag[f][b]
                    val sMag = hypot(sideRe[b], sideIm[b])
                    centerRatio[f][b] = (mMag / (mMag + sMag + 1e-6f)).coerceIn(0f, 1f)
                }
            }
            if (f % 48 == 0) {
                onProgress(0.10f + 0.25f * (f.toFloat() / frameCount), "STFT frame $f / $frameCount...")
            }
        }

        // HPSS via median filtering along time (harmonic) and frequency (percussive)
        onProgress(0.38f, "Running Harmonic-Percussive median separation (HPSS)...")
        val harmonic = Array(frameCount) { FloatArray(HALF_BINS) }
        val percussive = Array(frameCount) { FloatArray(HALF_BINS) }
        val tRadius = 6
        val fRadius = 5
        val tBuf = FloatArray(tRadius * 2 + 1)
        val fBuf = FloatArray(fRadius * 2 + 1)

        for (f in 0 until frameCount) {
            coroutineContext.ensureActive()
            for (b in 0 until HALF_BINS) {
                var tc = 0
                for (dt in -tRadius..tRadius) {
                    val fi = (f + dt).coerceIn(0, frameCount - 1)
                    tBuf[tc++] = mag[fi][b]
                }
                tBuf.sort(0, tc)
                harmonic[f][b] = tBuf[tc / 2]

                var fc = 0
                for (df in -fRadius..fRadius) {
                    val bi = (b + df).coerceIn(0, HALF_BINS - 1)
                    fBuf[fc++] = mag[f][bi]
                }
                fBuf.sort(0, fc)
                percussive[f][b] = fBuf[fc / 2]
            }
            if (f % 48 == 0) {
                onProgress(0.38f + 0.25f * (f.toFloat() / frameCount), "HPSS spectral masking...")
            }
        }

        val freqPerBin = sampleRate.toFloat() / FFT_SIZE
        val stemMasks = HashMap<String, Array<FloatArray>>()
        mode.stems.forEach { name -> stemMasks[name] = Array(frameCount) { FloatArray(HALF_BINS) } }

        onProgress(0.66f, "Synthesizing soft Wiener spectral masks...")
        for (f in 0 until frameCount) {
            coroutineContext.ensureActive()
            for (b in 0 until HALF_BINS) {
                val freq = b * freqPerBin
                val h = harmonic[f][b]
                val p = percussive[f][b]
                val h2 = h * h
                val p2 = p * p
                val denom = h2 + p2 + 1e-10f
                val hMask = h2 / denom
                val pMask = p2 / denom

                // Spectral weight curves by musical frequency band + center pan focus
                val bassBand = gaussianBand(freq, centerHz = 85f, widthHz = 110f) + if (freq < 180f) 0.55f else 0f
                val vocalPresence = (gaussianBand(freq, 1200f, 1100f) * 0.85f + gaussianBand(freq, 3200f, 1500f) * 0.65f)
                    .coerceIn(0f, 1f)
                val ctr = centerRatio?.get(f)?.get(b) ?: 0.7f
                val centerWeight = ((ctr - 0.35f) / 0.65f).coerceIn(0.15f, 1f)

                val bassW = (hMask * 0.75f + pMask * 0.25f) * bassBand.coerceIn(0f, 1f)
                val drumW = pMask * (if (freq < 220f) 0.65f else 0.92f) + (if (freq < 110f && p > h * 0.9f) 0.45f else 0f)
                val vocalW = hMask * vocalPresence * centerWeight
                val keysW = hMask * gaussianBand(freq, 620f, 520f) * (1f - bassBand.coerceIn(0f, 0.8f))

                when (mode) {
                    StemSeparationMode.TWO_STEM -> {
                        val v = vocalW.coerceIn(0f, 1f)
                        stemMasks["Vocals"]!![f][b] = v
                        stemMasks["Instrumental"]!![f][b] = (1f - v).coerceIn(0f, 1f)
                    }
                    StemSeparationMode.VOCAL_REMOVER -> {
                        stemMasks["Instrumental"]!![f][b] = (1f - vocalW).coerceIn(0.04f, 1f)
                    }
                    StemSeparationMode.VOCAL_ISOLATE -> {
                        stemMasks["Vocals"]!![f][b] = vocalW.coerceIn(0f, 1f)
                    }
                    StemSeparationMode.FOUR_STEM -> {
                        val vRaw = vocalW.coerceAtLeast(0.001f)
                        val dRaw = drumW.coerceAtLeast(0.001f)
                        val bRaw = bassW.coerceAtLeast(0.001f)
                        val oRaw = (1f - max(vRaw, max(dRaw, bRaw))).coerceAtLeast(0.08f)
                        val sum = vRaw + dRaw + bRaw + oRaw
                        stemMasks["Vocals"]!![f][b] = vRaw / sum
                        stemMasks["Drums"]!![f][b] = dRaw / sum
                        stemMasks["Bass"]!![f][b] = bRaw / sum
                        stemMasks["Other"]!![f][b] = oRaw / sum
                    }
                    StemSeparationMode.FIVE_STEM -> {
                        val vRaw = vocalW.coerceAtLeast(0.001f)
                        val dRaw = drumW.coerceAtLeast(0.001f)
                        val bRaw = bassW.coerceAtLeast(0.001f)
                        val kRaw = keysW.coerceAtLeast(0.001f)
                        val oRaw = 0.2f
                        val sum = vRaw + dRaw + bRaw + kRaw + oRaw
                        stemMasks["Vocals"]!![f][b] = vRaw / sum
                        stemMasks["Drums"]!![f][b] = dRaw / sum
                        stemMasks["Bass"]!![f][b] = bRaw / sum
                        stemMasks["Piano/Keys"]!![f][b] = kRaw / sum
                        stemMasks["Other"]!![f][b] = oRaw / sum
                    }
                }
            }
        }

        val results = ArrayList<SeparatedStemResult>()
        val stemEntries = stemMasks.entries.toList()
        stemEntries.forEachIndexed { idx, (stemName, mask) ->
            coroutineContext.ensureActive()
            onProgress(0.72f + 0.26f * ((idx + 1f) / stemEntries.size), "Reconstructing $stemName waveform via ISTFT...")
            val pcm = reconstructMaskedIstft(re, im, mask, frameCount, totalLen)
            val peaks = AudioCodecUtil.extractPeaks(pcm, 96)
            val outFile = outputDir?.let { dir ->
                dir.mkdirs()
                val safeStem = stemName.lowercase().replace("/", "_").replace(" ", "_")
                val f = File(dir, "${baseName}_${safeStem}_${System.currentTimeMillis()}.wav")
                AudioCodecUtil.writeMonoWav(f, pcm, sampleRate)
                f
            }
            results.add(SeparatedStemResult(stemName, pcm, peaks, outFile))
        }

        onProgress(1.0f, "Stem separation complete")
        StemSeparationReport(
            mode = mode,
            engineUsed = if (hasStereo) "On-Device STFT + HPSS + Stereo M/S Spectral" else "On-Device STFT + HPSS Spectral",
            stems = results,
            sampleRate = sampleRate,
            durationSec = totalLen.toFloat() / sampleRate
        )
    }

    private fun reconstructMaskedIstft(
        re: Array<FloatArray>,
        im: Array<FloatArray>,
        mask: Array<FloatArray>,
        frameCount: Int,
        totalLen: Int
    ): FloatArray {
        val out = FloatArray(totalLen)
        val norm = FloatArray(totalLen)
        val fRe = FloatArray(FFT_SIZE)
        val fIm = FloatArray(FFT_SIZE)

        for (f in 0 until frameCount) {
            fRe.fill(0f)
            fIm.fill(0f)
            for (b in 0 until HALF_BINS) {
                val m = mask[f][b]
                val r = re[f][b] * m
                val imv = im[f][b] * m
                fRe[b] = r
                fIm[b] = imv
                if (b in 1 until FFT_SIZE / 2) {
                    fRe[FFT_SIZE - b] = r
                    fIm[FFT_SIZE - b] = -imv
                }
            }
            fftInPlace(fRe, fIm, inverse = true)
            val start = f * HOP_SIZE
            for (k in 0 until FFT_SIZE) {
                val idx = start + k
                if (idx < totalLen) {
                    val w = hannWindow[k]
                    out[idx] += fRe[k] * w
                    norm[idx] += w * w
                }
            }
        }
        for (i in 0 until totalLen) {
            val d = norm[i]
            if (d > 1e-4f) {
                out[i] = (out[i] / d).coerceIn(-1f, 1f)
            }
        }
        return out
    }

    private fun gaussianBand(freqHz: Float, centerHz: Float, widthHz: Float): Float {
        val diff = (freqHz - centerHz) / max(1f, widthHz)
        return kotlin.math.exp(-0.5f * diff * diff)
    }

    private fun fftInPlace(real: FloatArray, imag: FloatArray, inverse: Boolean) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        val sign = if (inverse) 1.0 else -1.0
        while (len <= n) {
            val ang = sign * 2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) {
            val invN = 1f / n
            for (i in 0 until n) {
                real[i] *= invN
                imag[i] *= invN
            }
        }
    }
}
