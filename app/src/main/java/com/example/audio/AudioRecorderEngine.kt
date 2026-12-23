package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max

class AudioRecorderEngine(private val sampleRate: Int) {

    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private val recordedBuffer = ArrayList<Float>(sampleRate * 30)

    private val _inputLevel = MutableStateFlow(0f)
    val inputLevel: StateFlow<Float> = _inputLevel.asStateFlow()

    private val _liveWaveform = MutableStateFlow<List<Float>>(emptyList())
    val liveWaveform: StateFlow<List<Float>> = _liveWaveform.asStateFlow()

    private val _tunerReading = MutableStateFlow(TunerReading())
    val tunerReading: StateFlow<TunerReading> = _tunerReading.asStateFlow()

    @Volatile
    var inputGain: Float = 1.0f

    @Volatile
    var monitorEnabled: Boolean = false

    @Volatile
    var onMonitorChunk: ((FloatArray, Int) -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun startRecording(inputSource: Int = MediaRecorder.AudioSource.MIC): Boolean {
        if (recording.get()) return false
        val minBufBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val recorder = try {
            AudioRecord(
                inputSource,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes * 2
            )
        } catch (_: Throwable) {
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        synchronized(recordedBuffer) { recordedBuffer.clear() }
        _liveWaveform.value = emptyList()
        recording.set(true)

        workerThread = thread(start = true, name = "PulseRack-Recorder", priority = Thread.MAX_PRIORITY) {
            val shortBuf = ShortArray(minBufBytes / 2)
            val floatChunk = FloatArray(shortBuf.size)
            val waveAccum = ArrayList<Float>(128)
            var peakAccum = 0f
            var sampleCounter = 0
            try {
                recorder.startRecording()
                while (recording.get()) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        var blockPeak = 0f
                        for (i in 0 until read) {
                            val s = ((shortBuf[i] / 32768f) * inputGain).coerceIn(-1f, 1f)
                            floatChunk[i] = s
                            val a = abs(s)
                            if (a > blockPeak) blockPeak = a
                            if (a > peakAccum) peakAccum = a
                            sampleCounter++
                            if (sampleCounter >= sampleRate / 24) {
                                waveAccum.add(peakAccum)
                                if (waveAccum.size > 96) waveAccum.removeAt(0)
                                _liveWaveform.value = waveAccum.toList()
                                peakAccum = 0f
                                sampleCounter = 0
                            }
                        }
                        if (read >= 512) {
                            val tunerWin = floatChunk.copyOfRange(0, minOf(read, 2048))
                            _tunerReading.value = AudioIntelligence.detectLiveTuner(tunerWin, sampleRate)
                        }
                        _inputLevel.value = blockPeak
                        synchronized(recordedBuffer) {
                            for (i in 0 until read) recordedBuffer.add(floatChunk[i])
                        }
                        if (monitorEnabled) {
                            onMonitorChunk?.invoke(floatChunk, read)
                        }
                    }
                }
            } finally {
                try {
                    recorder.stop()
                } catch (_: Throwable) {}
                recorder.release()
                _inputLevel.value = 0f
                _tunerReading.value = TunerReading()
            }
        }
        return true
    }

    fun analyzeBufferForTuner(pcm: FloatArray) {
        _tunerReading.value = AudioIntelligence.detectLiveTuner(pcm, sampleRate)
    }

    fun stopRecordingAndSave(outputFile: File, noiseReduction: Float = 0f): DecodedAudio? {
        if (!recording.getAndSet(false)) return null
        try {
            workerThread?.join(1200)
        } catch (_: InterruptedException) {}
        workerThread = null

        val raw = synchronized(recordedBuffer) {
            FloatArray(recordedBuffer.size) { recordedBuffer[it] }
        }
        if (raw.isEmpty()) return null

        val cleaned = if (noiseReduction > 0.01f) {
            AudioCodecUtil.applyNoiseReduction(raw, noiseReduction)
        } else raw

        AudioCodecUtil.writeMonoWav(outputFile, cleaned, sampleRate)
        return DecodedAudio(
            samplesMono = cleaned,
            sampleRate = sampleRate,
            durationSec = cleaned.size.toFloat() / sampleRate,
            waveformPeaks = AudioCodecUtil.extractPeaks(cleaned, 96)
        )
    }

    fun isRecording(): Boolean = recording.get()
}
