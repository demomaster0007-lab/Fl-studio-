package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.example.model.DawProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    WAV("WAV Lossless", "wav", "audio/wav"),
    FLAC("FLAC Lossless", "flac", "audio/flac"),
    M4A_AAC("AAC / M4A Studio", "m4a", "audio/mp4")
}

enum class ExportScope(val label: String) {
    FULL_SONG("Full Song / Pattern"),
    LOOP_REGION("Selected Loop Region"),
    SINGLE_TRACK("Selected Track Stem")
}

data class ExportConfig(
    val format: ExportFormat = ExportFormat.WAV,
    val scope: ExportScope = ExportScope.FULL_SONG,
    val sampleRate: Int = 44100, // 44100, 48000, 88200, 96000
    val bitDepth: Int = 16, // 16, 24, 32 (float) for WAV
    val stereo: Boolean = true,
    val normalizeToTargetLufs: Boolean = false,
    val selectedTrackId: String? = null
)

object AudioExporter {

    fun isFlacEncoderSupported(): Boolean {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return list.codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals("audio/flac", ignoreCase = true) }
        }
    }

    suspend fun exportProjectAudio(
        context: Context,
        project: DawProject,
        config: ExportConfig,
        outputUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val offlineEngine = AudioEngine(context)
            project.tracks.forEach { t ->
                t.customSamplePath?.let { offlineEngine.ensureAudioClipLoaded(it) }
                t.audioClips.forEach { offlineEngine.ensureAudioClipLoaded(it.filePath) }
            }
            project.patterns.forEach { p ->
                p.drumLanes.forEach { l -> l.customSamplePath?.let { offlineEngine.ensureAudioClipLoaded(it) } }
            }

            val startBeat: Float
            val endBeat: Float
            when (config.scope) {
                ExportScope.LOOP_REGION -> {
                    startBeat = project.loopStartBeat
                    endBeat = max(project.loopStartBeat + 4f, project.loopEndBeat)
                }
                ExportScope.FULL_SONG, ExportScope.SINGLE_TRACK -> {
                    startBeat = 0f
                    endBeat = computeSongEndBeat(project)
                }
            }

            val totalBeats = (endBeat - startBeat).coerceAtLeast(4f)
            val totalSeconds = totalBeats * (60.0 / project.bpm.coerceIn(30f, 300f))
            val renderSr = offlineEngine.sampleRate
            val totalFrames = (totalSeconds * renderSr).toInt().coerceAtLeast(renderSr)
            val block = 512

            val exportProject = project.copy(
                loopEnabled = false,
                metronomeEnabled = false
            )
            offlineEngine.updateProject(exportProject)
            offlineEngine.seekToBeat(startBeat)
            offlineEngine.play()

            val renderedL = FloatArray(totalFrames)
            val renderedR = FloatArray(totalFrames)
            val tmpL = FloatArray(block)
            val tmpR = FloatArray(block)
            val soloId = if (config.scope == ExportScope.SINGLE_TRACK) config.selectedTrackId else null

            var offset = 0
            while (offset < totalFrames) {
                val n = min(block, totalFrames - offset)
                offlineEngine.renderMixBlock(
                    proj = exportProject,
                    frames = n,
                    outL = tmpL,
                    outR = tmpR,
                    soloTrackIdFilter = soloId,
                    realTimeMode = false
                )
                System.arraycopy(tmpL, 0, renderedL, offset, n)
                System.arraycopy(tmpR, 0, renderedR, offset, n)
                offset += n
                onProgress((offset.toFloat() / totalFrames) * 0.72f)
            }

            if (config.normalizeToTargetLufs) {
                applyLoudnessNormalize(renderedL, renderedR, project.targetLufs)
            }

            val finalL = if (config.sampleRate != renderSr) {
                AudioCodecUtil.resampleLinear(renderedL, renderSr, config.sampleRate)
            } else renderedL
            val finalR = if (config.sampleRate != renderSr) {
                AudioCodecUtil.resampleLinear(renderedR, renderSr, config.sampleRate)
            } else renderedR

            when (config.format) {
                ExportFormat.WAV -> {
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        writeWavStream(out, finalL, finalR, config.sampleRate, config.bitDepth, config.stereo)
                    } ?: error("Cannot open destination URI for WAV export")
                    onProgress(1f)
                    "Exported ${config.bitDepth}-bit WAV (${config.sampleRate} Hz)"
                }
                ExportFormat.FLAC -> {
                    if (!isFlacEncoderSupported()) {
                        error("This Android device does not expose a native FLAC MediaCodec encoder. Use WAV 24-bit Lossless instead.")
                    }
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        encodeFlacStream(out, finalL, finalR, config.sampleRate, config.stereo) { p ->
                            onProgress(0.72f + p * 0.28f)
                        }
                    } ?: error("Cannot open destination URI for FLAC export")
                    onProgress(1f)
                    "Exported FLAC Lossless (${config.sampleRate} Hz)"
                }
                ExportFormat.M4A_AAC -> {
                    val tempFile = File(context.cacheDir, "export_${System.currentTimeMillis()}.m4a")
                    encodeAacM4a(tempFile, finalL, finalR, config.sampleRate, config.stereo) { p ->
                        onProgress(0.72f + p * 0.28f)
                    }
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        tempFile.inputStream().use { it.copyTo(out) }
                    } ?: error("Cannot open destination URI for M4A export")
                    tempFile.delete()
                    onProgress(1f)
                    "Exported Studio AAC/M4A (${config.sampleRate} Hz)"
                }
            }
        }
    }

    private fun applyLoudnessNormalize(left: FloatArray, right: FloatArray, targetLufs: Float) {
        var sq = 0.0
        var peak = 0f
        for (i in left.indices) {
            val l = left[i]; val r = right[i]
            sq += (l * l + r * r) * 0.5
            peak = max(peak, max(abs(l), abs(r)))
        }
        val rms = sqrt(sq / max(1, left.size)).toFloat()
        if (rms < 1e-5f || peak < 1e-5f) return
        val currentLufs = linToDb(rms) - 0.691f
        val neededGainDb = (targetLufs - currentLufs).coerceIn(-12f, 18f)
        val gainLin = min(10f.pow(neededGainDb / 20f), 0.98f / peak)
        for (i in left.indices) {
            left[i] = (left[i] * gainLin).coerceIn(-0.99f, 0.99f)
            right[i] = (right[i] * gainLin).coerceIn(-0.99f, 0.99f)
        }
    }

    private fun computeSongEndBeat(project: DawProject): Float {
        if (!project.songMode) {
            return project.patterns.find { it.id == project.activePatternId }?.lengthBeats ?: 16f
        }
        var maxBeat = 16f
        for (t in project.tracks) {
            for (c in t.playlistClips) maxBeat = max(maxBeat, c.startBeat + c.durationBeats)
            for (a in t.audioClips) maxBeat = max(maxBeat, a.startBeat + a.durationBeats)
        }
        return maxBeat
    }

    private fun writeWavStream(
        out: java.io.OutputStream,
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        bitDepth: Int,
        stereo: Boolean
    ) {
        val channels = if (stereo) 2 else 1
        val bytesPerSample = when (bitDepth) {
            32 -> 4
            24 -> 3
            else -> 2
        }
        val audioFormat = if (bitDepth == 32) 3 else 1
        val frameCount = left.size
        val dataSize = frameCount * channels * bytesPerSample

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(audioFormat.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(sampleRate * channels * bytesPerSample)
        header.putShort((channels * bytesPerSample).toShort())
        header.putShort(bitDepth.toShort())
        header.put("data".toByteArray())
        header.putInt(dataSize)
        out.write(header.array())

        val chunkFrames = 4096
        val buf = ByteArray(chunkFrames * channels * bytesPerSample)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)

        var idx = 0
        while (idx < frameCount) {
            val n = min(chunkFrames, frameCount - idx)
            bb.clear()
            for (i in 0 until n) {
                val sL = left[idx + i].coerceIn(-1f, 1f)
                val sR = right[idx + i].coerceIn(-1f, 1f)
                if (stereo) {
                    writeSample(bb, sL, bitDepth)
                    writeSample(bb, sR, bitDepth)
                } else {
                    writeSample(bb, 0.5f * (sL + sR), bitDepth)
                }
            }
            out.write(buf, 0, n * channels * bytesPerSample)
            idx += n
        }
        out.flush()
    }

    private fun writeSample(bb: ByteBuffer, sample: Float, bitDepth: Int) {
        when (bitDepth) {
            32 -> bb.putFloat(sample)
            24 -> {
                val v = (sample * 8388607f).toInt().coerceIn(-8388608, 8388607)
                bb.put((v and 0xFF).toByte())
                bb.put(((v shr 8) and 0xFF).toByte())
                bb.put(((v shr 16) and 0xFF).toByte())
            }
            else -> bb.putShort((sample * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
    }

    private fun encodeFlacStream(
        out: java.io.OutputStream,
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        stereo: Boolean,
        onProgress: (Float) -> Unit
    ) {
        val channels = if (stereo) 2 else 1
        val format = MediaFormat.createAudioFormat("audio/flac", sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType("audio/flac")
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val totalSamples = left.size
        var cursor = 0
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (cursor >= totalSamples) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxFrames = inBuf.remaining() / (2 * channels)
                            val n = min(maxFrames, totalSamples - cursor)
                            inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until n) {
                                val sL = left[cursor + i].coerceIn(-1f, 1f)
                                val sR = right[cursor + i].coerceIn(-1f, 1f)
                                if (stereo) {
                                    inBuf.putShort((sL * 32767f).toInt().toShort())
                                    inBuf.putShort((sR * 32767f).toInt().toShort())
                                } else {
                                    inBuf.putShort((0.5f * (sL + sR) * 32767f).toInt().toShort())
                                }
                            }
                            val ptsUs = (cursor.toLong() * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, n * 2 * channels, ptsUs, 0)
                            cursor += n
                            onProgress(cursor.toFloat() / totalSamples)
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
                        out.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
            out.flush()
        } finally {
            codec.stop()
            codec.release()
        }
    }

    private fun encodeAacM4a(
        outFile: File,
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        stereo: Boolean,
        onProgress: (Float) -> Unit
    ) {
        val channels = if (stereo) 2 else 1
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, if (stereo) 256_000 else 160_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerTrack = -1
        var muxerStarted = false

        val totalSamples = left.size
        var cursor = 0
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (cursor >= totalSamples) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxFrames = inBuf.remaining() / (2 * channels)
                            val n = min(maxFrames, totalSamples - cursor)
                            inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until n) {
                                val sL = left[cursor + i].coerceIn(-1f, 1f)
                                val sR = right[cursor + i].coerceIn(-1f, 1f)
                                if (stereo) {
                                    inBuf.putShort((sL * 32767f).toInt().toShort())
                                    inBuf.putShort((sR * 32767f).toInt().toShort())
                                } else {
                                    inBuf.putShort((0.5f * (sL + sR) * 32767f).toInt().toShort())
                                }
                            }
                            val ptsUs = (cursor.toLong() * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, n * 2 * channels, ptsUs, 0)
                            cursor += n
                            onProgress(cursor.toFloat() / totalSamples)
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxerTrack = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(muxerTrack, outBuf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            if (muxerStarted) muxer.stop()
            muxer.release()
        }
    }
}
