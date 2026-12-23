package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import com.example.model.AutomationLane
import com.example.model.AutomationTarget
import com.example.model.BusRoute
import com.example.model.DawProject
import com.example.model.DrumKitType
import com.example.model.DrumVoiceType
import com.example.model.InstrumentType
import com.example.model.MixerChannel
import com.example.model.Pattern
import com.example.model.StudioTrack
import com.example.model.TrackType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class MeterReading(
    val leftPeak: Float = 0f,
    val rightPeak: Float = 0f,
    val rmsLeft: Float = 0f,
    val rmsRight: Float = 0f
)

class AudioEngine(private val context: Context) {

    val sampleRate: Int
    @Volatile
    var blockSize: Int = 512
        private set

    private val audioManager: AudioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    init {
        val sr = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        sampleRate = if (sr != null && sr in 22050..96000) sr else 44100
    }

    val synthPool = PolySynthPool(sampleRate.toFloat(), maxVoices = 48)
    private val dspChains = ConcurrentHashMap<String, ChannelDspChain>()
    private val audioClipCache = ConcurrentHashMap<String, FloatArray>()

    @Volatile
    private var projectSnapshot: DawProject = DawProject()

    @Volatile
    private var isRunning = false

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var currentBeat: Double = 0.0
        private set

    @Volatile
    var activeStepIndex: Int = -1
        private set

    @Volatile
    var monitorQueue = ConcurrentLinkedQueue<FloatArray>()

    private var renderThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val _playheadBeat = MutableStateFlow(0f)
    val playheadBeat: StateFlow<Float> = _playheadBeat.asStateFlow()

    private val _activeStep = MutableStateFlow(-1)
    val activeStep: StateFlow<Int> = _activeStep.asStateFlow()

    private val _channelMeters = MutableStateFlow<Map<String, MeterReading>>(emptyMap())
    val channelMeters: StateFlow<Map<String, MeterReading>> = _channelMeters.asStateFlow()

    private val _masterMeter = MutableStateFlow(MeterReading())
    val masterMeter: StateFlow<MeterReading> = _masterMeter.asStateFlow()

    private val _masteringMetrics = MutableStateFlow(MasteringMetrics())
    val masteringMetrics: StateFlow<MasteringMetrics> = _masteringMetrics.asStateFlow()

    private val _spectrumBars = MutableStateFlow(FloatArray(48))
    val spectrumBars: StateFlow<FloatArray> = _spectrumBars.asStateFlow()

    private val _oscilloscope = MutableStateFlow(FloatArray(128))
    val oscilloscope: StateFlow<FloatArray> = _oscilloscope.asStateFlow()

    private val _cpuLoadPercent = MutableStateFlow(0f)
    val cpuLoadPercent: StateFlow<Float> = _cpuLoadPercent.asStateFlow()

    private val _memoryMb = MutableStateFlow(0f)
    val memoryMb: StateFlow<Float> = _memoryMb.asStateFlow()

    private val _effectiveBpm = MutableStateFlow(124f)
    val effectiveBpm: StateFlow<Float> = _effectiveBpm.asStateFlow()

    @Volatile
    private var referencePcm: FloatArray? = null
    @Volatile
    var isAuditioningReference: Boolean = false
        private set
    private var referenceCursor: Int = 0

    private val pendingEvents = ConcurrentLinkedQueue<() -> Unit>()

    private data class ScheduledNoteOff(val trackId: String, val pitch: Int, val endBeat: Double)
    private val activeScheduledNotes = ArrayList<ScheduledNoteOff>(96)
    private var lastSequencerBeat = -1.0
    private var lastStepTriggered = -1
    private var lastMetroBeat = -1
    private var metroEnv = 0f
    private var metroPhase = 0f
    private var metroHigh = false

    private val fftAccum = FloatArray(512)
    private var fftPos = 0
    private val spectrumWork = FloatArray(48)
    private var meterUiCounter = 0
    private var integratedLufsAccum = 0.0
    private var integratedLufsCount = 0L

    // Per-block scratch buffers (max supported blockSize = 2048)
    private val maxBlock = 2048
    private val trackL = FloatArray(maxBlock)
    private val trackR = FloatArray(maxBlock)
    private val busAL = FloatArray(maxBlock)
    private val busAR = FloatArray(maxBlock)
    private val busBL = FloatArray(maxBlock)
    private val busBR = FloatArray(maxBlock)
    private val sendAL = FloatArray(maxBlock)
    private val sendAR = FloatArray(maxBlock)
    private val sendBL = FloatArray(maxBlock)
    private val sendBR = FloatArray(maxBlock)
    private val masterL = FloatArray(maxBlock)
    private val masterR = FloatArray(maxBlock)
    private val trackEnvelopes = HashMap<String, Float>()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause()
        }
    }

    fun setBufferSize(newBlockSize: Int) {
        val clamped = when (newBlockSize) {
            256, 512, 1024 -> newBlockSize
            else -> 512
        }
        if (clamped == blockSize) return
        val wasRunning = isRunning
        val wasPlaying = isPlaying
        if (wasRunning) stopEngine()
        blockSize = clamped
        if (wasRunning) {
            startEngine()
            if (wasPlaying) play()
        }
    }

    fun updateProject(project: DawProject) {
        projectSnapshot = project
    }

    fun registerAudioClipPcm(filePath: String, pcm: FloatArray) {
        audioClipCache[filePath] = pcm
        synthPool.registerSample(filePath, pcm)
    }

    fun getCachedAudioPcm(filePath: String): FloatArray? = audioClipCache[filePath] ?: synthPool.getSample(filePath)

    fun ensureAudioClipLoaded(filePath: String) {
        if (audioClipCache.containsKey(filePath)) return
        val f = File(filePath)
        if (f.exists()) {
            val decoded = AudioCodecUtil.loadWavFileMono(f, sampleRate)
            if (decoded != null) {
                audioClipCache[filePath] = decoded.samplesMono
                synthPool.registerSample(filePath, decoded.samplesMono)
            }
        }
    }

    fun loadReferenceTrack(pcm: FloatArray) {
        referencePcm = pcm
        referenceCursor = 0
    }

    fun setReferenceAudition(enabled: Boolean) {
        isAuditioningReference = enabled
        if (enabled) referenceCursor = 0
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusChangeListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }

    fun startEngine() {
        if (isRunning) return
        requestAudioFocus()
        isRunning = true

        val curBlock = blockSize.coerceIn(256, 1024)
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(curBlock * 8)

        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        audioTrack = track
        track.play()

        renderThread = thread(start = true, name = "PulseRack-AudioDSP") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Throwable) {}

            val interleaved = FloatArray(curBlock * 2)
            val blockBudgetNs = (curBlock.toDouble() / sampleRate) * 1_000_000_000.0
            while (isRunning) {
                val t0 = System.nanoTime()
                while (true) {
                    val ev = pendingEvents.poll() ?: break
                    ev()
                }

                renderMixBlock(
                    proj = projectSnapshot,
                    frames = curBlock,
                    outL = masterL,
                    outR = masterR,
                    soloTrackIdFilter = null,
                    realTimeMode = true
                )

                val mon = monitorQueue.poll()
                if (mon != null) {
                    val count = min(curBlock, mon.size)
                    for (i in 0 until count) {
                        masterL[i] = (masterL[i] + mon[i] * 0.8f).coerceIn(-1f, 1f)
                        masterR[i] = (masterR[i] + mon[i] * 0.8f).coerceIn(-1f, 1f)
                    }
                }

                for (i in 0 until curBlock) {
                    interleaved[i * 2] = masterL[i].coerceIn(-1f, 1f)
                    interleaved[i * 2 + 1] = masterR[i].coerceIn(-1f, 1f)
                }

                val dspElapsed = System.nanoTime() - t0
                val cpuPct = ((dspElapsed / blockBudgetNs) * 100.0).toFloat().coerceIn(0f, 100f)
                if (meterUiCounter % 4 == 0) {
                    _cpuLoadPercent.value = _cpuLoadPercent.value * 0.7f + cpuPct * 0.3f
                    val rt = Runtime.getRuntime()
                    _memoryMb.value = ((rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f))
                }

                try {
                    track.write(interleaved, 0, interleaved.size, AudioTrack.WRITE_BLOCKING)
                } catch (_: Throwable) {
                    break
                }
            }
        }
    }

    fun stopEngine() {
        isRunning = false
        isPlaying = false
        synthPool.killAll()
        try {
            renderThread?.join(1000)
        } catch (_: InterruptedException) {}
        renderThread = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (_: Throwable) {}
        audioTrack = null
        abandonAudioFocus()
    }

    fun play() {
        pendingEvents.add {
            lastSequencerBeat = currentBeat - 0.0001
            lastStepTriggered = -1
            lastMetroBeat = -1
            integratedLufsAccum = 0.0
            integratedLufsCount = 0L
            isPlaying = true
        }
    }

    fun pause() {
        pendingEvents.add {
            isPlaying = false
            flushScheduledNotes()
        }
    }

    fun stop() {
        pendingEvents.add {
            isPlaying = false
            currentBeat = if (projectSnapshot.loopEnabled) projectSnapshot.loopStartBeat.toDouble() else 0.0
            lastSequencerBeat = -1.0
            lastStepTriggered = -1
            lastMetroBeat = -1
            activeStepIndex = -1
            flushScheduledNotes()
            _playheadBeat.value = currentBeat.toFloat()
            _activeStep.value = -1
        }
    }

    fun seekToBeat(beat: Float) {
        pendingEvents.add {
            currentBeat = beat.coerceAtLeast(0f).toDouble()
            lastSequencerBeat = currentBeat - 0.0001
            lastStepTriggered = -1
            flushScheduledNotes()
            _playheadBeat.value = currentBeat.toFloat()
        }
    }

    fun triggerLiveNoteOn(
        track: StudioTrack,
        midiNote: Int,
        velocity: Float = 0.85f
    ) {
        pendingEvents.add {
            if (track.type == TrackType.LAYER && track.layerChildTrackIds.isNotEmpty()) {
                for (cid in track.layerChildTrackIds) {
                    val child = projectSnapshot.tracks.find { it.id == cid } ?: continue
                    child.customSamplePath?.let { ensureAudioClipLoaded(it) }
                    synthPool.noteOn(
                        trackId = child.id,
                        midiNote = midiNote,
                        velocity = velocity,
                        instrument = child.instrument,
                        synthConfig = child.synthConfig,
                        customSampleKey = child.customSamplePath
                    )
                }
            } else {
                track.customSamplePath?.let { ensureAudioClipLoaded(it) }
                synthPool.noteOn(
                    trackId = track.id,
                    midiNote = midiNote,
                    velocity = velocity,
                    instrument = track.instrument,
                    synthConfig = track.synthConfig,
                    customSampleKey = track.customSamplePath
                )
            }
        }
    }

    fun triggerLiveNoteOff(trackId: String, midiNote: Int, sustainPedal: Boolean = false) {
        pendingEvents.add {
            val tr = projectSnapshot.tracks.find { it.id == trackId }
            if (tr?.type == TrackType.LAYER && tr.layerChildTrackIds.isNotEmpty()) {
                tr.layerChildTrackIds.forEach { cid -> synthPool.noteOff(cid, midiNote, sustainPedal) }
            } else {
                synthPool.noteOff(trackId, midiNote, sustainPedal)
            }
        }
    }

    fun releaseSustain(trackId: String) {
        pendingEvents.add {
            synthPool.releaseSustain(trackId)
        }
    }

    fun triggerLiveDrum(
        trackId: String,
        drumVoice: DrumVoiceType,
        kit: DrumKitType,
        velocity: Float = 0.9f,
        pitchSemitones: Float = 0f,
        pan: Float = 0f,
        customSamplePath: String? = null
    ) {
        pendingEvents.add {
            if (customSamplePath != null) ensureAudioClipLoaded(customSamplePath)
            synthPool.triggerDrum(trackId, drumVoice, kit, velocity, pitchSemitones, pan, customSamplePath)
        }
    }

    fun triggerSamplePreview(key: String) {
        pendingEvents.add {
            ensureAudioClipLoaded(key)
            val pcm = synthPool.getSample(key)
            if (pcm != null) {
                synthPool.noteOn(
                    trackId = "__preview__",
                    midiNote = 60,
                    velocity = 0.9f,
                    instrument = InstrumentType.SYNTHESIZER,
                    synthConfig = com.example.model.SynthConfig(),
                    customSampleKey = key
                )
            }
        }
    }

    private fun flushScheduledNotes() {
        for (n in activeScheduledNotes) {
            synthPool.noteOff(n.trackId, n.pitch)
        }
        activeScheduledNotes.clear()
    }

    internal fun renderMixBlock(
        proj: DawProject,
        frames: Int,
        outL: FloatArray,
        outR: FloatArray,
        soloTrackIdFilter: String?,
        realTimeMode: Boolean
    ) {
        outL.fill(0f, 0, frames)
        outR.fill(0f, 0, frames)
        busAL.fill(0f, 0, frames)
        busAR.fill(0f, 0, frames)
        busBL.fill(0f, 0, frames)
        busBR.fill(0f, 0, frames)
        sendAL.fill(0f, 0, frames)
        sendAR.fill(0f, 0, frames)
        sendBL.fill(0f, 0, frames)
        sendBR.fill(0f, 0, frames)

        val blockStartBeat = currentBeat
        val autoTempoNorm = evalAutomation(proj.automationLanes, "master", AutomationTarget.TEMPO, blockStartBeat.toFloat())
            ?: proj.automationLanes.firstOrNull { it.enabled && it.target == AutomationTarget.TEMPO }?.let {
                evalAutomation(listOf(it), it.targetTrackId, AutomationTarget.TEMPO, blockStartBeat.toFloat())
            }
        val activeBpm = (autoTempoNorm?.let { 60f + it * 140f } ?: proj.bpm).coerceIn(30f, 300f)
        if (realTimeMode && meterUiCounter % 2 == 0) {
            _effectiveBpm.value = activeBpm
        }
        val beatsPerSample = (activeBpm / 60.0) / sampleRate
        val blockEndBeat = currentBeat + beatsPerSample * frames

        if (realTimeMode && isAuditioningReference) {
            val ref = referencePcm
            if (ref != null && ref.isNotEmpty()) {
                for (i in 0 until frames) {
                    val s = ref[referenceCursor % ref.size] * 0.85f
                    outL[i] = s
                    outR[i] = s
                    referenceCursor = (referenceCursor + 1) % ref.size
                }
                updateRealtimeVisuals(outL, outR, frames, null)
                return
            }
        }

        if (isPlaying) {
            scheduleEventsForBlock(proj, blockStartBeat, blockEndBeat)
        }

        val anySolo = proj.mixerChannels.values.any { it.solo }
        val metersMap = if (realTimeMode && meterUiCounter % 2 == 0) HashMap<String, MeterReading>() else null

        val orderedTracks = proj.tracks.sortedBy { if (it.type == TrackType.DRUMS) 0 else 1 }

        for (track in orderedTracks) {
            if (soloTrackIdFilter != null && track.id != soloTrackIdFilter) continue

            val mixer = proj.mixerChannels[track.mixerChannelId]
                ?: MixerChannel(id = track.mixerChannelId, name = track.name)

            val trackAudible = !mixer.muted && (!anySolo || mixer.solo)

            trackL.fill(0f, 0, frames)
            trackR.fill(0f, 0, frames)

            val autoVol = evalAutomation(proj.automationLanes, track.id, AutomationTarget.VOLUME, blockStartBeat.toFloat())
            val autoPan = evalAutomation(proj.automationLanes, track.id, AutomationTarget.PAN, blockStartBeat.toFloat())
            val autoPitch = evalAutomation(proj.automationLanes, track.id, AutomationTarget.PITCH, blockStartBeat.toFloat())
            val autoCutoff = evalAutomation(proj.automationLanes, track.id, AutomationTarget.FILTER_CUTOFF, blockStartBeat.toFloat())
            val autoFxMix = evalAutomation(proj.automationLanes, track.id, AutomationTarget.FX_MIX, blockStartBeat.toFloat())

            val pitchMod = autoPitch?.let { (it - 0.5f) * 24f } ?: 0f
            val cutoffHz = autoCutoff?.let { 80f * (220f.pow(it)) }

            if (track.type == TrackType.DRUMS || track.type == TrackType.INSTRUMENT || track.type == TrackType.SAMPLER || track.id == "__preview__") {
                synthPool.renderTrack(track.id, trackL, trackR, frames, pitchMod, cutoffHz)
            }

            val activeAudioClips = resolveAudioClips(proj, track)
            if (isPlaying && track.type == TrackType.AUDIO && activeAudioClips.isNotEmpty()) {
                renderAudioClips(activeAudioClips, blockStartBeat, beatsPerSample, frames, trackL, trackR, pitchMod, activeBpm)
            }

            var rawPeak = 0f
            for (i in 0 until frames) {
                val p = max(abs(trackL[i]), abs(trackR[i]))
                if (p > rawPeak) rawPeak = p
            }
            trackEnvelopes[track.id] = (trackEnvelopes[track.id] ?: 0f) * 0.4f + rawPeak * 0.6f

            // Pre-fader send option
            if (trackAudible && mixer.preFaderSend) {
                if (mixer.sendA > 0.01f) {
                    for (i in 0 until frames) {
                        sendAL[i] += trackL[i] * mixer.sendA
                        sendAR[i] += trackR[i] * mixer.sendA
                    }
                }
                if (mixer.sendB > 0.01f) {
                    for (i in 0 until frames) {
                        sendBL[i] += trackL[i] * mixer.sendB
                        sendBR[i] += trackR[i] * mixer.sendB
                    }
                }
            }

            if (mixer.effects.isNotEmpty()) {
                val chain = dspChains.getOrPut(mixer.id) { ChannelDspChain(sampleRate.toFloat()) }
                chain.processSlots(
                    slots = mixer.effects,
                    left = trackL,
                    right = trackR,
                    frames = frames,
                    sidechainEnvelopeProvider = { srcId -> trackEnvelopes[srcId] ?: 0f },
                    automationFxMix = autoFxMix
                )
            }

            val volNorm = autoVol ?: (mixer.volume / 0.85f)
            val volGain = (volNorm * volNorm).coerceIn(0f, 1.8f)
            val panVal = autoPan?.let { it * 2f - 1f } ?: mixer.pan
            val panAngle = (panVal.coerceIn(-1f, 1f) + 1f) * 0.25f * PI.toFloat()
            val gL = cos(panAngle) * 1.414f * volGain
            val gR = sin(panAngle) * 1.414f * volGain
            val width = mixer.stereoWidth.coerceIn(0f, 2f)

            var peakL = 0f; var peakR = 0f
            var sumSqL = 0f; var sumSqR = 0f
            for (i in 0 until frames) {
                val mid = (trackL[i] + trackR[i]) * 0.5f
                val side = (trackL[i] - trackR[i]) * 0.5f * width
                val sL = (mid + side) * gL
                val sR = (mid - side) * gR
                trackL[i] = sL
                trackR[i] = sR
                val aL = abs(sL); val aR = abs(sR)
                if (aL > peakL) peakL = aL
                if (aR > peakR) peakR = aR
                sumSqL += sL * sL
                sumSqR += sR * sR
            }

            if (metersMap != null) {
                val rmsL = sqrt(sumSqL / frames)
                val rmsR = sqrt(sumSqR / frames)
                metersMap[track.id] = MeterReading(
                    leftPeak = if (trackAudible) min(1f, peakL) else 0f,
                    rightPeak = if (trackAudible) min(1f, peakR) else 0f,
                    rmsLeft = if (trackAudible) min(1f, rmsL) else 0f,
                    rmsRight = if (trackAudible) min(1f, rmsR) else 0f
                )
            }

            if (!trackAudible) continue

            val destL: FloatArray
            val destR: FloatArray
            when (mixer.route) {
                BusRoute.BUS_A -> { destL = busAL; destR = busAR }
                BusRoute.BUS_B -> { destL = busBL; destR = busBR }
                BusRoute.MASTER -> { destL = outL; destR = outR }
            }
            for (i in 0 until frames) {
                destL[i] += trackL[i]
                destR[i] += trackR[i]
                if (!mixer.preFaderSend) {
                    if (mixer.sendA > 0.01f) {
                        sendAL[i] += trackL[i] * mixer.sendA
                        sendAR[i] += trackR[i] * mixer.sendA
                    }
                    if (mixer.sendB > 0.01f) {
                        sendBL[i] += trackL[i] * mixer.sendB
                        sendBR[i] += trackR[i] * mixer.sendB
                    }
                }
            }
        }

        if (soloTrackIdFilter == null) {
            trackL.fill(0f, 0, frames)
            trackR.fill(0f, 0, frames)
            synthPool.renderTrack("__preview__", trackL, trackR, frames)
            for (i in 0 until frames) {
                outL[i] += trackL[i]
                outR[i] += trackR[i]
            }
        }

        processSubBus(proj.busAChannel, busAL, busAR, outL, outR, frames)
        processSubBus(proj.busBChannel, busBL, busBR, outL, outR, frames)
        processSubBus(proj.sendAChannel, sendAL, sendAR, outL, outR, frames)
        processSubBus(proj.sendBChannel, sendBL, sendBR, outL, outR, frames)

        if (realTimeMode && isPlaying && proj.metronomeEnabled) {
            renderMetronome(frames, outL, outR)
        }

        val masterCh = proj.masterChannel
        if (!masterCh.muted) {
            if (masterCh.effects.isNotEmpty()) {
                val mChain = dspChains.getOrPut("master") { ChannelDspChain(sampleRate.toFloat()) }
                mChain.processSlots(masterCh.effects, outL, outR, frames)
            }
            val mVol = (masterCh.volume / 0.85f).let { it * it }.coerceIn(0f, 1.8f)
            for (i in 0 until frames) {
                outL[i] = (outL[i] * mVol).coerceIn(-1f, 1f)
                outR[i] = (outR[i] * mVol).coerceIn(-1f, 1f)
            }
        } else {
            outL.fill(0f, 0, frames)
            outR.fill(0f, 0, frames)
        }

        if (isPlaying) {
            var nextBeat = blockEndBeat
            if (proj.loopEnabled && proj.loopEndBeat > proj.loopStartBeat) {
                if (nextBeat >= proj.loopEndBeat) {
                    flushScheduledNotes()
                    nextBeat = proj.loopStartBeat + (nextBeat - proj.loopEndBeat)
                    lastSequencerBeat = nextBeat - 0.0001
                }
            } else if (!proj.songMode) {
                val patLen = proj.patterns.find { it.id == proj.activePatternId }?.lengthBeats ?: 4f
                if (nextBeat >= patLen) {
                    flushScheduledNotes()
                    nextBeat %= patLen
                    lastSequencerBeat = nextBeat - 0.0001
                }
            }
            currentBeat = nextBeat
        }

        if (realTimeMode) {
            updateRealtimeVisuals(outL, outR, frames, metersMap)
        }
    }

    private fun resolvePlaylistClips(proj: DawProject, track: StudioTrack) =
        proj.arrangements.find { it.id == proj.activeArrangementId }?.clipsByTrackId?.get(track.id)
            ?: track.playlistClips

    private fun resolveAudioClips(proj: DawProject, track: StudioTrack) =
        proj.arrangements.find { it.id == proj.activeArrangementId }?.audioClipsByTrackId?.get(track.id)
            ?: track.audioClips

    private fun processSubBus(
        ch: MixerChannel,
        bL: FloatArray,
        bR: FloatArray,
        masterL: FloatArray,
        masterR: FloatArray,
        frames: Int
    ) {
        if (ch.muted) return
        if (ch.effects.isNotEmpty()) {
            val chain = dspChains.getOrPut(ch.id) { ChannelDspChain(sampleRate.toFloat()) }
            chain.processSlots(ch.effects, bL, bR, frames)
        }
        val g = (ch.volume / 0.85f).let { it * it }.coerceIn(0f, 1.6f)
        for (i in 0 until frames) {
            masterL[i] += bL[i] * g
            masterR[i] += bR[i] * g
        }
    }

    private fun scheduleEventsForBlock(proj: DawProject, startBeat: Double, endBeat: Double) {
        val iter = activeScheduledNotes.iterator()
        while (iter.hasNext()) {
            val n = iter.next()
            if (n.endBeat <= endBeat) {
                synthPool.noteOff(n.trackId, n.pitch)
                iter.remove()
            }
        }

        if (proj.metronomeEnabled) {
            val curBeatInt = kotlin.math.floor(startBeat).toInt()
            if (curBeatInt != lastMetroBeat) {
                lastMetroBeat = curBeatInt
                metroEnv = 0.7f
                metroHigh = (curBeatInt % max(1, proj.timeSigNumerator)) == 0
                metroPhase = 0f
            }
        }

        if (!proj.songMode) {
            val pat = proj.patterns.find { it.id == proj.activePatternId } ?: return
            triggerPatternEvents(proj, pat, 0.0, startBeat, endBeat)
        } else {
            for (track in proj.tracks) {
                val clips = resolvePlaylistClips(proj, track)
                for (clip in clips) {
                    val clipEnd = clip.startBeat + clip.durationBeats
                    if (endBeat >= clip.startBeat && startBeat < clipEnd) {
                        val pat = proj.patterns.find { it.id == clip.patternId } ?: continue
                        val patLen = pat.lengthBeats.toDouble().coerceAtLeast(1.0)
                        val relStart = startBeat - clip.startBeat
                        val loopIdx = kotlin.math.floor(relStart / patLen).toInt().coerceAtLeast(0)
                        val patOffset = clip.startBeat + loopIdx * patLen
                        triggerPatternEventsForTrack(proj, track, pat, patOffset, startBeat, endBeat)
                    }
                }
            }
        }
        lastSequencerBeat = endBeat
    }

    private fun triggerNoteWithLayerSupport(
        proj: DawProject,
        track: StudioTrack,
        note: com.example.model.PianoNote,
        nStart: Double
    ) {
        if (track.type == TrackType.LAYER && track.layerChildTrackIds.isNotEmpty()) {
            for (cid in track.layerChildTrackIds) {
                val child = proj.tracks.find { it.id == cid } ?: continue
                child.customSamplePath?.let { ensureAudioClipLoaded(it) }
                synthPool.noteOn(
                    trackId = child.id,
                    midiNote = note.pitch,
                    velocity = note.velocity,
                    instrument = child.instrument,
                    synthConfig = child.synthConfig,
                    pitchOffsetSemitones = note.pitchModSemitones,
                    pan = note.pan,
                    releaseRate = note.releaseRate,
                    modWheel = note.modWheel,
                    customSampleKey = child.customSamplePath
                )
                activeScheduledNotes.add(
                    ScheduledNoteOff(child.id, note.pitch, nStart + note.durationBeats.coerceAtLeast(0.05f))
                )
            }
        } else {
            track.customSamplePath?.let { ensureAudioClipLoaded(it) }
            synthPool.noteOn(
                trackId = track.id,
                midiNote = note.pitch,
                velocity = note.velocity,
                instrument = track.instrument,
                synthConfig = track.synthConfig,
                pitchOffsetSemitones = note.pitchModSemitones,
                pan = note.pan,
                releaseRate = note.releaseRate,
                modWheel = note.modWheel,
                customSampleKey = track.customSamplePath
            )
            activeScheduledNotes.add(
                ScheduledNoteOff(track.id, note.pitch, nStart + note.durationBeats.coerceAtLeast(0.05f))
            )
        }
    }

    private fun triggerPatternEvents(
        proj: DawProject,
        pat: Pattern,
        offsetBeat: Double,
        startBeat: Double,
        endBeat: Double
    ) {
        val drumTrack = proj.tracks.find { it.type == TrackType.DRUMS }
        if (drumTrack != null) {
            triggerDrumSteps(drumTrack, pat, offsetBeat, startBeat, endBeat)
        }
        for (track in proj.tracks) {
            val notes = pat.notesByTrackId[track.id] ?: continue
            for (note in notes) {
                val nStart = offsetBeat + note.startBeat
                if (nStart >= startBeat && nStart < endBeat && nStart > lastSequencerBeat) {
                    triggerNoteWithLayerSupport(proj, track, note, nStart)
                }
            }
        }
    }

    private fun triggerPatternEventsForTrack(
        proj: DawProject,
        track: StudioTrack,
        pat: Pattern,
        offsetBeat: Double,
        startBeat: Double,
        endBeat: Double
    ) {
        if (track.type == TrackType.DRUMS) {
            triggerDrumSteps(track, pat, offsetBeat, startBeat, endBeat)
        }
        val notes = pat.notesByTrackId[track.id] ?: return
        for (note in notes) {
            val nStart = offsetBeat + note.startBeat
            if (nStart >= startBeat && nStart < endBeat && nStart > lastSequencerBeat) {
                triggerNoteWithLayerSupport(proj, track, note, nStart)
            }
        }
    }

    private fun triggerDrumSteps(
        drumTrack: StudioTrack,
        pat: Pattern,
        offsetBeat: Double,
        startBeat: Double,
        endBeat: Double
    ) {
        val stepBeats = 0.25
        val swingAmount = pat.swing.coerceIn(0f, 0.75f)
        val anyLaneSolo = pat.drumLanes.any { it.solo }

        for (stepIdx in 0 until pat.stepCount) {
            val swingOffset = if (stepIdx % 2 == 1) stepBeats * swingAmount * 0.5 else 0.0
            val sBeat = offsetBeat + stepIdx * stepBeats + swingOffset
            if (sBeat >= startBeat && sBeat < endBeat && sBeat > lastSequencerBeat) {
                activeStepIndex = stepIdx
                for (lane in pat.drumLanes) {
                    if (lane.muted || (anyLaneSolo && !lane.solo)) continue
                    val step = lane.steps.getOrNull(stepIdx) ?: continue
                    if (step.active) {
                        lane.customSamplePath?.let { ensureAudioClipLoaded(it) }
                        synthPool.triggerDrum(
                            trackId = drumTrack.id,
                            drumVoice = lane.voiceType,
                            kit = pat.kitType,
                            velocity = (step.velocity * lane.volume).coerceIn(0.05f, 1f),
                            pitchSemitones = lane.pitchSemitones + step.pitchOffset,
                            pan = lane.pan,
                            customSamplePath = lane.customSamplePath
                        )
                    }
                }
            }
        }
    }

    private fun renderAudioClips(
        clips: List<com.example.model.AudioClip>,
        blockStartBeat: Double,
        beatsPerSample: Double,
        frames: Int,
        outL: FloatArray,
        outR: FloatArray,
        trackPitchMod: Float,
        activeBpm: Float = projectSnapshot.bpm
    ) {
        val bpm = activeBpm.coerceIn(30f, 300f)
        val secPerBeat = 60.0 / bpm

        for (clipIdx in clips.indices) {
            val clip = clips[clipIdx]
            val clipEndBeat = clip.startBeat + clip.durationBeats
            if (blockStartBeat + beatsPerSample * frames < clip.startBeat || blockStartBeat >= clipEndBeat) continue
            ensureAudioClipLoaded(clip.filePath)
            val pcm = audioClipCache[clip.filePath] ?: continue
            if (pcm.isEmpty()) continue

            val pitchFactor = 2.0.pow(((clip.pitchSemitones + trackPitchMod) / 12.0))
            val stretchFactor = clip.timeStretchRatio.coerceIn(0.5f, 2.0f).toDouble()
            val speed = pitchFactor / stretchFactor
            val trimStartSamples = (clip.trimStartSec * sampleRate).toDouble()
            val trimEndSamples = (clip.trimEndSec * sampleRate).toDouble().coerceAtMost(pcm.size.toDouble() - 1)
            val regionLenSamples = (trimEndSamples - trimStartSamples).coerceAtLeast(1.0)

            for (i in 0 until frames) {
                val beat = blockStartBeat + i * beatsPerSample
                if (beat < clip.startBeat || beat >= clipEndBeat) continue
                val relBeat = beat - clip.startBeat
                val relSec = relBeat * secPerBeat
                var offsetSamples = relSec * sampleRate * speed
                if (clip.loopEnabled) {
                    offsetSamples %= regionLenSamples
                } else if (trimStartSamples + offsetSamples >= trimEndSamples) {
                    continue
                }
                val srcSamplePos = if (clip.reversed) {
                    trimEndSamples - offsetSamples
                } else {
                    trimStartSamples + offsetSamples
                }

                val idx0 = srcSamplePos.toInt().coerceIn(0, pcm.size - 1)
                val idx1 = min(idx0 + 1, pcm.size - 1)
                val frac = (srcSamplePos - idx0).toFloat()
                var s = pcm[idx0] * (1f - frac) + pcm[idx1] * frac

                var fade = 1f
                if (clip.fadeInBeats > 0.001f && relBeat < clip.fadeInBeats) {
                    fade *= (relBeat / clip.fadeInBeats).toFloat()
                }
                val remBeats = clipEndBeat - beat
                if (clip.fadeOutBeats > 0.001f && remBeats < clip.fadeOutBeats) {
                    fade *= (remBeats / clip.fadeOutBeats).toFloat()
                }

                // Equal-power cosine crossfade when overlapping another clip on same track
                if (clip.crossfadeBeats > 0.01f) {
                    for (otherIdx in clips.indices) {
                        if (otherIdx == clipIdx) continue
                        val other = clips[otherIdx]
                        val otherEnd = other.startBeat + other.durationBeats
                        if (beat >= other.startBeat && beat < otherEnd) {
                            if (clip.startBeat >= other.startBeat && relBeat < clip.crossfadeBeats) {
                                val t = (relBeat / clip.crossfadeBeats).toFloat().coerceIn(0f, 1f)
                                fade *= sin(t * PI.toFloat() * 0.5f)
                            } else if (clipEndBeat <= otherEnd && remBeats < clip.crossfadeBeats) {
                                val t = (remBeats / clip.crossfadeBeats).toFloat().coerceIn(0f, 1f)
                                fade *= sin(t * PI.toFloat() * 0.5f)
                            }
                        }
                    }
                }

                s *= clip.gain * fade.coerceIn(0f, 1f)
                outL[i] += s
                outR[i] += s
            }
        }
    }

    private fun evalAutomation(
        lanes: List<AutomationLane>,
        trackId: String,
        target: AutomationTarget,
        beat: Float
    ): Float? {
        val lane = lanes.find { it.enabled && it.targetTrackId == trackId && it.target == target } ?: return null
        val pts = lane.points.sortedBy { it.beat }
        if (pts.isEmpty()) return null
        if (beat <= pts.first().beat) return pts.first().value
        if (beat >= pts.last().beat) return pts.last().value
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            if (beat >= a.beat && beat <= b.beat) {
                val span = (b.beat - a.beat).coerceAtLeast(0.0001f)
                val t = ((beat - a.beat) / span).coerceIn(0f, 1f)
                val curved = if (abs(a.curveTension) > 0.05f) {
                    t.pow(1f + a.curveTension * 1.5f)
                } else t
                return a.value + (b.value - a.value) * curved
            }
        }
        return pts.last().value
    }

    private fun renderMetronome(frames: Int, outL: FloatArray, outR: FloatArray) {
        if (metroEnv < 0.002f) return
        val freq = if (metroHigh) 1560f else 1040f
        for (i in 0 until frames) {
            if (metroEnv < 0.002f) break
            metroPhase = (metroPhase + freq / sampleRate) % 1f
            val click = sin(2f * PI.toFloat() * metroPhase) * metroEnv * 0.45f
            outL[i] += click
            outR[i] += click
            metroEnv *= 0.9965f
        }
    }

    private fun updateRealtimeVisuals(
        outL: FloatArray,
        outR: FloatArray,
        frames: Int,
        metersMap: HashMap<String, MeterReading>?
    ) {
        for (i in 0 until frames) {
            fftAccum[fftPos] = 0.5f * (outL[i] + outR[i])
            fftPos = (fftPos + 1) % fftAccum.size
        }

        meterUiCounter++
        if (meterUiCounter % 2 == 0) {
            _playheadBeat.value = currentBeat.toFloat()
            _activeStep.value = if (isPlaying) activeStepIndex else -1
            if (metersMap != null) _channelMeters.value = metersMap

            var pL = 0f; var pR = 0f
            var sqL = 0.0; var sqR = 0.0
            var dot = 0.0
            for (i in 0 until frames) {
                val l = outL[i]; val r = outR[i]
                if (abs(l) > pL) pL = abs(l)
                if (abs(r) > pR) pR = abs(r)
                sqL += l * l
                sqR += r * r
                dot += l * r
            }
            val rmsL = sqrt(sqL / frames).toFloat()
            val rmsR = sqrt(sqR / frames).toFloat()
            val rmsMono = sqrt((sqL + sqR) / (2.0 * frames)).toFloat()
            _masterMeter.value = MeterReading(min(1f, pL), min(1f, pR), min(1f, rmsL), min(1f, rmsR))

            val truePeakDb = linToDb(max(1e-6f, max(pL, pR)))
            val rmsDb = linToDb(max(1e-6f, rmsMono))
            val lufsShort = (rmsDb - 0.691f).coerceIn(-60f, 0f)
            if (rmsMono > 1e-4f) {
                integratedLufsAccum += (sqL + sqR) / (2.0 * frames)
                integratedLufsCount++
            }
            val lufsInt = if (integratedLufsCount > 0) {
                (linToDb(sqrt(integratedLufsAccum / integratedLufsCount).toFloat()) - 0.691f).coerceIn(-60f, 0f)
            } else -60f
            val denom = sqrt(sqL * sqR)
            val corr = if (denom > 1e-9) (dot / denom).toFloat().coerceIn(-1f, 1f) else 1f
            _masteringMetrics.value = MasteringMetrics(
                truePeakDb = truePeakDb,
                rmsDb = rmsDb,
                lufsShortTerm = lufsShort,
                lufsIntegrated = lufsInt,
                phaseCorrelation = corr
            )

            SpectrumAnalyzer.computeBands(fftAccum, spectrumWork)
            _spectrumBars.value = spectrumWork.copyOf()

            val scope = FloatArray(128)
            val step = max(1, frames / 128)
            for (k in 0 until 128) {
                val idx = (k * step).coerceAtMost(frames - 1)
                scope[k] = 0.5f * (outL[idx] + outR[idx])
            }
            _oscilloscope.value = scope
        }
    }
}
