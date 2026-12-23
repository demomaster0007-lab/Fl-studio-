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

data class DecodedStereoAudio(
    val left: FloatArray,
    val right: FloatArray?,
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

    fun loadWavFileStereo(file: File, targetSampleRate: Int): DecodedStereoAudio? {
        if (!file.exists()) return null
        val bytes = FileInputStream(file).use { it.readBytes() }
        return parseWavBytesStereo(bytes, targetSampleRate)
    }

    suspend fun decodeUriToStereoFloat(
        context: Context,
        uri: Uri,
        targetSampleRate: Int
    ): DecodedStereoAudio = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val header = ByteArray(12)
            if (stream.read(header) == 12 &&
                String(header, 0, 4) == "RIFF" &&
                String(header, 8, 4) == "WAVE"
            ) {
                val allBytes = header + stream.readBytes()
                val wav = parseWavBytesStereo(allBytes, targetSampleRate)
                if (wav != null) return@withContext wav
            }
        }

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
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = (rawBytes.size / 2) / max(1, channels)
        val leftSrc = FloatArray(frameCount)
        val rightSrc = if (channels >= 2) FloatArray(frameCount) else null
        for (i in 0 until frameCount) {
            val s0 = bb.short / 32768f
            leftSrc[i] = s0
            if (channels >= 2 && rightSrc != null) {
                rightSrc[i] = bb.short / 32768f
                for (c in 2 until channels) { bb.short }
            }
        }

        val leftResampled = resampleLinear(leftSrc, srcSampleRate, targetSampleRate)
        val rightResampled = rightSrc?.let { resampleLinear(it, srcSampleRate, targetSampleRate) }
        val monoForPeaks = if (rightResampled != null && rightResampled.size == leftResampled.size) {
            FloatArray(leftResampled.size) { idx -> 0.5f * (leftResampled[idx] + rightResampled[idx]) }
        } else leftResampled
        DecodedStereoAudio(
            left = leftResampled,
            right = rightResampled,
            sampleRate = targetSampleRate,
            durationSec = leftResampled.size.toFloat() / targetSampleRate,
            waveformPeaks = extractPeaks(monoForPeaks, 96)
        )
    }

    fun parseWavBytes(bytes: ByteArray, targetSampleRate: Int): DecodedAudio? {
        val stereo = parseWavBytesStereo(bytes, targetSampleRate) ?: return null
        val mono = if (stereo.right != null && stereo.right.size == stereo.left.size) {
            FloatArray(stereo.left.size) { i -> 0.5f * (stereo.left[i] + stereo.right[i]) }
        } else stereo.left
        return DecodedAudio(
            samplesMono = mono,
            sampleRate = stereo.sampleRate,
            durationSec = stereo.durationSec,
            waveformPeaks = stereo.waveformPeaks
        )
    }

    fun parseWavBytesStereo(bytes: ByteArray, targetSampleRate: Int): DecodedStereoAudio? {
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
        val left = FloatArray(totalFrames)
        val right = if (channels >= 2) FloatArray(totalFrames) else null
        var cursor = dataOffset

        for (i in 0 until totalFrames) {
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
                if (c == 0) left[i] = sample
                else if (c == 1 && right != null) right[i] = sample
                cursor += bytesPerSample
            }
        }

        val leftRes = resampleLinear(left, srcSr, targetSampleRate)
        val rightRes = right?.let { resampleLinear(it, srcSr, targetSampleRate) }
        val monoForPeaks = if (rightRes != null && rightRes.size == leftRes.size) {
            FloatArray(leftRes.size) { i -> 0.5f * (leftRes[i] + rightRes[i]) }
        } else leftRes
        return DecodedStereoAudio(
            left = leftRes,
            right = rightRes,
            sampleRate = targetSampleRate,
            durationSec = leftRes.size.toFloat() / targetSampleRate,
            waveformPeaks = extractPeaks(monoForPeaks, 96)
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

    data class AudioAnalysisResult(
        val peakDb: Float,
        val rmsDb: Float,
        val estimatedPitchHz: Float,
        val dcOffset: Float,
        val durationSec: Float
    )

    fun analyzeAudioRegion(samples: FloatArray, sampleRate: Int, startSec: Float = 0f, endSec: Float = -1f): AudioAnalysisResult {
        if (samples.isEmpty()) return AudioAnalysisResult(-60f, -60f, 0f, 0f, 0f)
        val sIdx = (startSec * sampleRate).toInt().coerceIn(0, samples.lastIndex)
        val eIdx = if (endSec <= startSec) samples.size else (endSec * sampleRate).toInt().coerceIn(sIdx + 1, samples.size)
        var peak = 0f
        var sumSq = 0.0
        var sum = 0.0
        val count = max(1, eIdx - sIdx)
        for (i in sIdx until eIdx) {
            val v = samples[i]
            val a = abs(v)
            if (a > peak) peak = a
            sumSq += (v * v).toDouble()
            sum += v.toDouble()
        }
        val rms = kotlin.math.sqrt(sumSq / count).toFloat()
        val dc = (sum / count).toFloat()
        val pitchHz = estimateFundamentalHz(samples, sIdx, min(eIdx, sIdx + min(4096, count)), sampleRate)
        return AudioAnalysisResult(
            peakDb = linToDb(max(1e-6f, peak)),
            rmsDb = linToDb(max(1e-6f, rms)),
            estimatedPitchHz = pitchHz,
            dcOffset = dc,
            durationSec = count.toFloat() / sampleRate
        )
    }

    private fun estimateFundamentalHz(samples: FloatArray, start: Int, end: Int, sr: Int): Float {
        val len = end - start
        if (len < 256) return 0f
        val minLag = max(20, sr / 900)
        val maxLag = min(len / 2 - 1, sr / 60)
        if (maxLag <= minLag) return 0f
        var bestLag = 0
        var bestCorr = 0f
        for (lag in minLag..maxLag step 2) {
            var corr = 0f
            for (i in start until (end - lag) step 2) {
                corr += samples[i] * samples[i + lag]
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        return if (bestLag > 0) sr.toFloat() / bestLag else 0f
    }

    fun normalizePcm(samples: FloatArray, startIdx: Int = 0, endIdx: Int = samples.size, targetPeak: Float = 0.96f): FloatArray {
        if (samples.isEmpty()) return samples
        val out = samples.copyOf()
        val s = startIdx.coerceIn(0, out.lastIndex)
        val e = endIdx.coerceIn(s + 1, out.size)
        var peak = 0f
        for (i in s until e) peak = max(peak, abs(out[i]))
        if (peak < 1e-5f) return out
        val gain = targetPeak / peak
        for (i in s until e) out[i] = (out[i] * gain).coerceIn(-1f, 1f)
        return out
    }

    fun reversePcm(samples: FloatArray, startIdx: Int = 0, endIdx: Int = samples.size): FloatArray {
        if (samples.isEmpty()) return samples
        val out = samples.copyOf()
        var l = startIdx.coerceIn(0, out.lastIndex)
        var r = (endIdx - 1).coerceIn(l, out.lastIndex)
        while (l < r) {
            val tmp = out[l]
            out[l] = out[r]
            out[r] = tmp
            l++
            r--
        }
        return out
    }

    fun fadePcm(samples: FloatArray, startIdx: Int, endIdx: Int, fadeIn: Boolean): FloatArray {
        if (samples.isEmpty()) return samples
        val out = samples.copyOf()
        val s = startIdx.coerceIn(0, out.lastIndex)
        val e = endIdx.coerceIn(s + 1, out.size)
        val len = (e - s).coerceAtLeast(1)
        for (i in s until e) {
            val t = (i - s).toFloat() / len
            val g = if (fadeIn) t else (1f - t)
            out[i] *= g
        }
        return out
    }

    fun cutRegionPcm(samples: FloatArray, startIdx: Int, endIdx: Int): FloatArray {
        if (samples.isEmpty()) return samples
        val s = startIdx.coerceIn(0, samples.size)
        val e = endIdx.coerceIn(s, samples.size)
        if (s == 0 && e == samples.size) return FloatArray(256)
        val out = FloatArray(max(256, samples.size - (e - s)))
        var pos = 0
        for (i in 0 until s) out[pos++] = samples[i]
        for (i in e until samples.size) if (pos < out.size) out[pos++] = samples[i]
        return out
    }

    fun trimToRegionPcm(samples: FloatArray, startIdx: Int, endIdx: Int): FloatArray {
        if (samples.isEmpty()) return samples
        val s = startIdx.coerceIn(0, samples.lastIndex)
        val e = endIdx.coerceIn(s + 1, samples.size)
        return samples.copyOfRange(s, e)
    }

    fun detectSilenceMarkers(samples: FloatArray, sampleRate: Int, thresholdDb: Float = -38f): List<com.example.model.AudioMarker> {
        if (samples.isEmpty()) return emptyList()
        val threshLin = dbToLin(thresholdDb)
        val win = max(256, sampleRate / 40) // 25ms windows
        val markers = ArrayList<com.example.model.AudioMarker>()
        var inSound = false
        var count = 1
        var i = 0
        while (i + win <= samples.size) {
            var peak = 0f
            for (k in i until i + win) peak = max(peak, abs(samples[k]))
            if (!inSound && peak >= threshLin) {
                inSound = true
                markers.add(com.example.model.AudioMarker(label = "Hit ${count++}", timeSec = i.toFloat() / sampleRate))
            } else if (inSound && peak < threshLin * 0.45f) {
                inSound = false
            }
            i += win
        }
        return markers
    }

    fun timeStretchAndPitchPcm(
        samples: FloatArray,
        pitchSemitones: Float,
        timeStretchRatio: Float
    ): FloatArray {
        if (samples.isEmpty()) return samples
        if (abs(pitchSemitones) < 0.05f && abs(timeStretchRatio - 1f) < 0.01f) return samples
        val pitchScale = Math.pow(2.0, pitchSemitones / 12.0)
        val effectiveRate = pitchScale / timeStretchRatio.coerceIn(0.4f, 2.5f)
        val outLen = max(256, (samples.size * timeStretchRatio.coerceIn(0.4f, 2.5f)).toInt())
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val pos = i * effectiveRate
            val idx = pos.toInt().coerceIn(0, samples.lastIndex)
            val next = min(idx + 1, samples.lastIndex)
            val frac = (pos - idx).toFloat()
            out[i] = samples[idx] * (1f - frac) + samples[next] * frac
        }
        return out
    }
}

