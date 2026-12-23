package com.example.viewmodel

import android.app.Application
import android.media.MediaRecorder
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAudioIntelResult
import com.example.ai.AiNoteSpec
import com.example.ai.DawAiService
import com.example.audio.AudioCodecUtil
import com.example.audio.AudioEngine
import com.example.audio.AudioExporter
import com.example.audio.AudioIntelligence
import com.example.audio.AudioRecorderEngine
import com.example.audio.ExportConfig
import com.example.audio.LocalAudioIntelReport
import com.example.audio.MasteringMetrics
import com.example.audio.MeterReading
import com.example.audio.RemoteStemClient
import com.example.audio.SeparatedStemResult
import com.example.audio.StemSeparationMode
import com.example.audio.StemSeparationReport
import com.example.audio.StemSeparator
import com.example.audio.TunerReading
import com.example.data.ProjectRepository
import com.example.midi.MidiDeviceDescriptor
import com.example.midi.MidiEventLog
import com.example.midi.MidiFileCodec
import com.example.midi.MidiSystemManager
import com.example.model.ArpMode
import com.example.model.ArrangementSection
import com.example.model.AudioClip
import com.example.model.AudioMarker
import com.example.model.AutomationLane
import com.example.model.AutomationPoint
import com.example.model.AutomationTarget
import com.example.model.BusRoute
import com.example.model.ChordType
import com.example.model.DawProject
import com.example.model.DrumKitType
import com.example.model.DrumStep
import com.example.model.DrumVoiceType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.InstrumentType
import com.example.model.MidiMapping
import com.example.model.MixerChannel
import com.example.model.MusicalScale
import com.example.model.Pattern
import com.example.model.PianoNote
import com.example.model.PlaylistClip
import com.example.model.ProjectSummary
import com.example.model.ProjectTemplateType
import com.example.model.ProjectVersionSnapshot
import com.example.model.SampleLibraryItem
import com.example.model.SongMarker
import com.example.model.StudioTrack
import com.example.model.SynthConfig
import com.example.model.TrackType
import com.example.model.defaultDrumLanes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EdisonEditorState(
    val trackId: String? = null,
    val clipId: String? = null,
    val title: String = "No Clip Loaded",
    val filePath: String? = null,
    val builtInKey: String? = null,
    val samplesMono: FloatArray = FloatArray(0),
    val peaks: List<Float> = emptyList(),
    val selStartNorm: Float = 0f,
    val selEndNorm: Float = 1f,
    val zoom: Float = 1f,
    val markers: List<AudioMarker> = emptyList(),
    val analysis: AudioCodecUtil.AudioAnalysisResult? = null
)

data class DawUiState(
    val project: DawProject = DawProject(),
    val selectedTrackId: String = "",
    val selectedMixerChannelId: String = "master",
    val activeWorkspace: StudioWorkspace = StudioWorkspace.SEQUENCER,
    val secondaryWorkspace: StudioWorkspace = StudioWorkspace.MIXER,
    val workspaceLayoutMode: WorkspaceLayoutMode = WorkspaceLayoutMode.TABS_DOCKED,
    val splitScreenEnabled: Boolean = false,
    val splitRatio: Float = 0.52f,
    val browserOpen: Boolean = false,
    val browserSearch: String = "",
    val browserCategory: String = "All",
    val browserFavoritesOnly: Boolean = false,
    val floatingWindows: List<FloatingWindowState> = listOf(
        FloatingWindowState(StudioWorkspace.PLAYLIST, 0.02f, 0.02f, 0.56f, 0.48f, zOrder = 1),
        FloatingWindowState(StudioWorkspace.SEQUENCER, 0.42f, 0.06f, 0.54f, 0.50f, zOrder = 2),
        FloatingWindowState(StudioWorkspace.MIXER, 0.06f, 0.48f, 0.88f, 0.48f, zOrder = 3)
    ),
    val floatingPluginWindow: Pair<String, String>? = null, // channelId, slotId
    val pianoDrawerOpen: Boolean = false,
    val pianoOctave: Int = 4,
    val sustainPedal: Boolean = false,
    val isPlaying: Boolean = false,
    val isRecordingArmed: Boolean = false,
    val isRecordingAudio: Boolean = false,
    val recordInputSource: Int = MediaRecorder.AudioSource.MIC,
    val recordInputGain: Float = 1.0f,
    val monitorAudioInput: Boolean = false,
    val vocalNoiseReduction: Float = 0.25f,
    val audioBufferSize: Int = 512,
    val snapGrid: SnapGrid = SnapGrid.SIXTEENTH,
    val pianoScale: MusicalScale = MusicalScale.NATURAL_MINOR,
    val scaleRootMidi: Int = 0,
    val ghostNotesEnabled: Boolean = true,
    val activeNoteColorGroup: Int = 0,
    val activePianoPropertyLane: PianoPropertyLane = PianoPropertyLane.VELOCITY,
    val timelineZoom: Float = 1.0f,
    val selectedNoteIds: Set<String> = emptySet(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val savedProjects: List<ProjectSummary> = emptyList(),
    val projectVersions: List<ProjectVersionSnapshot> = emptyList(),
    val customSynthPresets: List<SynthConfig> = emptyList(),
    val builtInSynthPresets: List<SynthConfig> = emptyList(),
    val sampleLibrary: List<SampleLibraryItem> = emptyList(),
    val edisonState: EdisonEditorState = EdisonEditorState(),
    val midiLearnTarget: Triple<String, String, String>? = null,
    val exportProgress: Float? = null,
    val statusBanner: String? = null,
    val recoveryPromptProject: DawProject? = null,
    val themeAccent: StudioThemeAccent = StudioThemeAccent.AMBER,
    val fullscreenMode: Boolean = false,
    val visibleToolbarWorkspaces: Set<StudioWorkspace> = StudioWorkspace.entries.toSet(),
    val shortcutConfig: DawShortcutConfig = DawShortcutConfig(),
    val browserSortMode: BrowserSortMode = BrowserSortMode.NAME,
    val recentSampleIds: List<String> = emptyList(),
    val activeLiveNotes: Set<Int> = emptySet(),
    val lastVelocity: Float = 0.85f,
    val referenceTrackName: String? = null,
    val isAuditioningReference: Boolean = false,
    val clipLauncherActivePatternByTrack: Map<String, String> = emptyMap(),
    val aiChatMessages: List<AiChatMessage> = emptyList(),
    val aiBusy: Boolean = false,
    val aiStreamingText: String = "",
    val aiError: String? = null,
    val stemMode: StemSeparationMode = StemSeparationMode.FOUR_STEM,
    val stemRemoteUrl: String = "",
    val useRemoteDemucs: Boolean = false,
    val stemProgress: Float? = null,
    val stemProgressLabel: String = "",
    val stemReport: StemSeparationReport? = null,
    val stemError: String? = null,
    val audioIntelBusy: Boolean = false,
    val audioIntelAiResult: AiAudioIntelResult? = null,
    val audioIntelLocalReport: LocalAudioIntelReport? = null,
    val audioIntelError: String? = null
)

class DawViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ProjectRepository(application)
    val audioEngine = AudioEngine(application)
    val recorderEngine = AudioRecorderEngine(audioEngine.sampleRate)
    val midiManager = MidiSystemManager(application)

    private val _uiState = MutableStateFlow(DawUiState())
    val uiState: StateFlow<DawUiState> = _uiState.asStateFlow()

    val playheadBeat: StateFlow<Float> = audioEngine.playheadBeat
    val activeStep: StateFlow<Int> = audioEngine.activeStep
    val effectiveBpm: StateFlow<Float> = audioEngine.effectiveBpm
    val channelMeters: StateFlow<Map<String, MeterReading>> = audioEngine.channelMeters
    val masterMeter: StateFlow<MeterReading> = audioEngine.masterMeter
    val masteringMetrics: StateFlow<MasteringMetrics> = audioEngine.masteringMetrics
    val spectrumBars: StateFlow<FloatArray> = audioEngine.spectrumBars
    val oscilloscope: StateFlow<FloatArray> = audioEngine.oscilloscope
    val cpuLoadPercent: StateFlow<Float> = audioEngine.cpuLoadPercent
    val memoryMb: StateFlow<Float> = audioEngine.memoryMb
    val inputLevel: StateFlow<Float> = recorderEngine.inputLevel
    val liveRecWaveform: StateFlow<List<Float>> = recorderEngine.liveWaveform
    val tunerReading: StateFlow<TunerReading> = recorderEngine.tunerReading
    val midiDevices: StateFlow<List<MidiDeviceDescriptor>> = midiManager.devices
    val midiLogs: StateFlow<List<MidiEventLog>> = midiManager.eventLogs

    private val undoStack = ArrayDeque<DawProject>()
    private val redoStack = ArrayDeque<DawProject>()
    private val tapTimestamps = ArrayList<Long>()
    private val activeMidiRecStarts = HashMap<Int, Pair<Float, Float>>()
    private var stemJob: Job? = null

    init {
        audioEngine.startEngine()
        midiManager.start()
        setupMidiCallbacks()
        setupRecorderMonitor()
        preloadBuiltInSamples()

        val initialProject = repo.createFromTemplate(ProjectTemplateType.TRAP_808, "Midnight 808 Studio")
        applyProject(initialProject, recordHistory = false)

        viewModelScope.launch {
            repo.saveProject(initialProject)
            val list = repo.listProjects()
            val recovery = repo.loadRecoverySnapshot()
            val versions = repo.listProjectVersions(initialProject.id)
            _uiState.update {
                it.copy(
                    savedProjects = list,
                    projectVersions = versions,
                    builtInSynthPresets = repo.getBuiltInSynthPresets(),
                    customSynthPresets = repo.loadCustomSynthPresets(),
                    sampleLibrary = repo.getBuiltInSampleLibrary() + repo.loadCustomSamples(),
                    recoveryPromptProject = if (recovery != null && recovery.id != initialProject.id) recovery else null
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                delay(25_000)
                repo.saveRecoverySnapshot(_uiState.value.project)
            }
        }
    }

    private fun preloadBuiltInSamples() {
        viewModelScope.launch(Dispatchers.Default) {
            repo.getBuiltInSampleLibrary().forEach { item ->
                item.builtInKey?.let { key ->
                    val pcm = repo.generateBuiltInSamplePcm(key, audioEngine.sampleRate)
                    audioEngine.registerAudioClipPcm(key, pcm)
                }
            }
        }
    }

    private fun setupRecorderMonitor() {
        recorderEngine.onMonitorChunk = { chunk, count ->
            if (audioEngine.monitorQueue.size < 8) {
                audioEngine.monitorQueue.add(chunk.copyOf(count))
            }
        }
    }

    private fun setupMidiCallbacks() {
        midiManager.onNoteOn = { _, pitch, vel ->
            val st = _uiState.value
            val track = selectedTrack()
            if (track != null) {
                audioEngine.triggerLiveNoteOn(track, pitch, vel)
                if (st.isRecordingArmed && st.isPlaying) {
                    activeMidiRecStarts[pitch] = playheadBeat.value to vel
                }
            }
        }
        midiManager.onNoteOff = { _, pitch ->
            val st = _uiState.value
            val track = selectedTrack()
            if (track != null) {
                audioEngine.triggerLiveNoteOff(track.id, pitch, st.sustainPedal)
                val startInfo = activeMidiRecStarts.remove(pitch)
                if (startInfo != null && st.isRecordingArmed) {
                    val dur = max(0.125f, playheadBeat.value - startInfo.first)
                    addNoteToActivePattern(track.id, pitch, startInfo.first, dur, startInfo.second)
                }
            }
        }
        midiManager.onControlChange = { ch, cc, valueNorm ->
            val learn = _uiState.value.midiLearnTarget
            if (learn != null) {
                val mapping = MidiMapping(
                    ccNumber = cc,
                    channel = ch,
                    trackId = learn.first,
                    paramType = learn.second,
                    targetLabel = "${learn.third} (CC #$cc)"
                )
                mutateProject { p ->
                    p.copy(midiMappings = p.midiMappings.filterNot { it.ccNumber == cc } + mapping)
                }
                _uiState.update { it.copy(midiLearnTarget = null, statusBanner = "Mapped CC #$cc to ${learn.third}") }
            } else {
                applyMidiCcMappings(cc, valueNorm)
            }
        }
    }

    private fun applyMidiCcMappings(cc: Int, valueNorm: Float) {
        val mappings = _uiState.value.project.midiMappings.filter { it.ccNumber == cc }
        if (mappings.isEmpty()) return
        mutateProject(recordHistory = false) { p ->
            var proj = p
            for (m in mappings) {
                when (m.paramType) {
                    "VOLUME" -> {
                        val ch = proj.mixerChannels[m.trackId] ?: continue
                        proj = proj.copy(mixerChannels = proj.mixerChannels + (m.trackId to ch.copy(volume = valueNorm * 1.2f)))
                    }
                    "PAN" -> {
                        val ch = proj.mixerChannels[m.trackId] ?: continue
                        proj = proj.copy(mixerChannels = proj.mixerChannels + (m.trackId to ch.copy(pan = valueNorm * 2f - 1f)))
                    }
                    "SEND_A" -> {
                        val ch = proj.mixerChannels[m.trackId] ?: continue
                        proj = proj.copy(mixerChannels = proj.mixerChannels + (m.trackId to ch.copy(sendA = valueNorm)))
                    }
                    "CUTOFF" -> {
                        val tracks = proj.tracks.map { t ->
                            if (t.id == m.trackId) t.copy(synthConfig = t.synthConfig.copy(cutoffHz = 80f + valueNorm * 14000f))
                            else t
                        }
                        proj = proj.copy(tracks = tracks)
                    }
                }
            }
            proj
        }
    }

    override fun onCleared() {
        super.onCleared()
        midiManager.stop()
        audioEngine.stopEngine()
    }

    fun selectedTrack(): StudioTrack? {
        val st = _uiState.value
        return st.project.tracks.find { it.id == st.selectedTrackId } ?: st.project.tracks.firstOrNull()
    }

    fun activePattern(): Pattern? {
        val p = _uiState.value.project
        return p.patterns.find { it.id == p.activePatternId } ?: p.patterns.firstOrNull()
    }

    private fun applyProject(project: DawProject, recordHistory: Boolean) {
        if (recordHistory) {
            undoStack.addLast(_uiState.value.project)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        audioEngine.updateProject(project)
        _uiState.update { st ->
            val trackExists = project.tracks.any { it.id == st.selectedTrackId }
            val nextTrackId = if (trackExists) st.selectedTrackId else project.tracks.firstOrNull()?.id.orEmpty()
            st.copy(
                project = project,
                selectedTrackId = nextTrackId,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    private fun mutateProject(recordHistory: Boolean = true, transform: (DawProject) -> DawProject) {
        val updated = transform(_uiState.value.project)
        applyProject(updated, recordHistory)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeLast()
        redoStack.addLast(_uiState.value.project)
        audioEngine.updateProject(prev)
        _uiState.update {
            it.copy(project = prev, canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
        }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(_uiState.value.project)
        audioEngine.updateProject(next)
        _uiState.update {
            it.copy(project = next, canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
        }
    }

    fun clearStatusBanner() = _uiState.update { it.copy(statusBanner = null) }
    fun showStatus(msg: String) = _uiState.update { it.copy(statusBanner = msg) }

    // --- Workspace, Desktop Floating Windows & Browser ---
    fun setWorkspace(ws: StudioWorkspace) {
        if (_uiState.value.workspaceLayoutMode == WorkspaceLayoutMode.DESKTOP_FLOATING) {
            openFloatingWindow(ws)
        }
        _uiState.update { it.copy(activeWorkspace = ws) }
    }

    fun setSecondaryWorkspace(ws: StudioWorkspace) {
        _uiState.update { it.copy(secondaryWorkspace = ws) }
    }

    fun setWorkspaceLayoutMode(mode: WorkspaceLayoutMode) {
        _uiState.update {
            it.copy(
                workspaceLayoutMode = mode,
                splitScreenEnabled = mode == WorkspaceLayoutMode.SPLIT_DUAL
            )
        }
    }

    fun toggleSplitScreen() {
        _uiState.update {
            val next = !it.splitScreenEnabled
            it.copy(
                splitScreenEnabled = next,
                workspaceLayoutMode = if (next) WorkspaceLayoutMode.SPLIT_DUAL else WorkspaceLayoutMode.TABS_DOCKED
            )
        }
    }

    fun updateSplitRatio(delta: Float) {
        _uiState.update { it.copy(splitRatio = (it.splitRatio + delta).coerceIn(0.28f, 0.72f)) }
    }

    fun toggleBrowser() {
        _uiState.update { it.copy(browserOpen = !it.browserOpen) }
    }

    fun setBrowserFilter(search: String? = null, category: String? = null, favoritesOnly: Boolean? = null) {
        _uiState.update {
            it.copy(
                browserSearch = search ?: it.browserSearch,
                browserCategory = category ?: it.browserCategory,
                browserFavoritesOnly = favoritesOnly ?: it.browserFavoritesOnly
            )
        }
    }

    fun toggleFavoriteSample(sampleId: String) {
        repo.toggleFavoriteSampleId(sampleId)
        _uiState.update { it.copy(sampleLibrary = repo.getBuiltInSampleLibrary() + repo.loadCustomSamples()) }
    }

    fun openFloatingWindow(ws: StudioWorkspace) {
        _uiState.update { st ->
            val maxZ = (st.floatingWindows.maxOfOrNull { it.zOrder } ?: 0) + 1
            val existing = st.floatingWindows.find { it.workspace == ws }
            val next = if (existing != null) {
                st.floatingWindows.map { if (it.workspace == ws) it.copy(minimized = false, zOrder = maxZ) else it }
            } else {
                val offset = (st.floatingWindows.size % 4) * 0.04f
                st.floatingWindows + FloatingWindowState(
                    workspace = ws,
                    xFraction = 0.05f + offset,
                    yFraction = 0.05f + offset,
                    widthFraction = 0.58f,
                    heightFraction = 0.62f,
                    zOrder = maxZ
                )
            }
            st.copy(floatingWindows = next, activeWorkspace = ws)
        }
    }

    fun closeFloatingWindow(ws: StudioWorkspace) {
        _uiState.update { st ->
            st.copy(floatingWindows = st.floatingWindows.filterNot { it.workspace == ws })
        }
    }

    fun focusFloatingWindow(ws: StudioWorkspace) {
        _uiState.update { st ->
            val maxZ = (st.floatingWindows.maxOfOrNull { it.zOrder } ?: 0) + 1
            st.copy(
                activeWorkspace = ws,
                floatingWindows = st.floatingWindows.map {
                    if (it.workspace == ws) it.copy(zOrder = maxZ) else it
                }
            )
        }
    }

    fun toggleMinimizeFloatingWindow(ws: StudioWorkspace) {
        _uiState.update { st ->
            st.copy(floatingWindows = st.floatingWindows.map {
                if (it.workspace == ws) it.copy(minimized = !it.minimized, maximized = false) else it
            })
        }
    }

    fun toggleMaximizeFloatingWindow(ws: StudioWorkspace) {
        _uiState.update { st ->
            val maxZ = (st.floatingWindows.maxOfOrNull { it.zOrder } ?: 0) + 1
            st.copy(floatingWindows = st.floatingWindows.map {
                if (it.workspace == ws) it.copy(maximized = !it.maximized, minimized = false, zOrder = maxZ) else it
            })
        }
    }

    fun moveFloatingWindow(ws: StudioWorkspace, dxFrac: Float, dyFrac: Float) {
        _uiState.update { st ->
            st.copy(floatingWindows = st.floatingWindows.map {
                if (it.workspace != ws) it else it.copy(
                    xFraction = (it.xFraction + dxFrac).coerceIn(0f, 1f - it.widthFraction * 0.5f),
                    yFraction = (it.yFraction + dyFrac).coerceIn(0f, 0.85f)
                )
            })
        }
    }

    fun resizeFloatingWindow(ws: StudioWorkspace, dwFrac: Float, dhFrac: Float) {
        _uiState.update { st ->
            st.copy(floatingWindows = st.floatingWindows.map {
                if (it.workspace != ws) it else it.copy(
                    widthFraction = (it.widthFraction + dwFrac).coerceIn(0.30f, 0.98f),
                    heightFraction = (it.heightFraction + dhFrac).coerceIn(0.28f, 0.96f)
                )
            })
        }
    }

    fun applyWorkspacePreset(presetName: String) {
        val windows = when (presetName) {
            "Production" -> listOf(
                FloatingWindowState(StudioWorkspace.PLAYLIST, 0.01f, 0.02f, 0.55f, 0.50f, zOrder = 1),
                FloatingWindowState(StudioWorkspace.SEQUENCER, 0.57f, 0.02f, 0.42f, 0.50f, zOrder = 2),
                FloatingWindowState(StudioWorkspace.MIXER, 0.01f, 0.54f, 0.98f, 0.44f, zOrder = 3)
            )
            "Piano & Synth" -> listOf(
                FloatingWindowState(StudioWorkspace.PIANO_ROLL, 0.01f, 0.02f, 0.62f, 0.94f, zOrder = 1),
                FloatingWindowState(StudioWorkspace.RACK_SYNTH, 0.64f, 0.02f, 0.35f, 0.94f, zOrder = 2)
            )
            "Mixing & Master" -> listOf(
                FloatingWindowState(StudioWorkspace.MIXER, 0.01f, 0.02f, 0.62f, 0.94f, zOrder = 1),
                FloatingWindowState(StudioWorkspace.MASTERING, 0.64f, 0.02f, 0.35f, 0.94f, zOrder = 2)
            )
            else -> listOf(
                FloatingWindowState(StudioWorkspace.AUDIO_EDITOR, 0.02f, 0.02f, 0.54f, 0.94f, zOrder = 1),
                FloatingWindowState(StudioWorkspace.PLAYLIST, 0.57f, 0.02f, 0.42f, 0.94f, zOrder = 2)
            )
        }
        _uiState.update {
            it.copy(workspaceLayoutMode = WorkspaceLayoutMode.DESKTOP_FLOATING, floatingWindows = windows)
        }
        showStatus("Loaded '$presetName' desktop workspace")
    }

    fun openFloatingPluginWindow(channelId: String, slotId: String) {
        _uiState.update { it.copy(floatingPluginWindow = channelId to slotId) }
    }

    fun closeFloatingPluginWindow() {
        _uiState.update { it.copy(floatingPluginWindow = null) }
    }

    fun togglePianoDrawer() = _uiState.update { it.copy(pianoDrawerOpen = !it.pianoDrawerOpen) }
    fun shiftPianoOctave(delta: Int) = _uiState.update { it.copy(pianoOctave = (it.pianoOctave + delta).coerceIn(1, 6)) }

    fun toggleSustainPedal() {
        val next = !_uiState.value.sustainPedal
        _uiState.update { it.copy(sustainPedal = next) }
        if (!next) selectedTrack()?.let { audioEngine.releaseSustain(it.id) }
    }

    fun selectTrack(trackId: String) = _uiState.update { it.copy(selectedTrackId = trackId, selectedMixerChannelId = trackId) }
    fun selectMixerChannel(channelId: String) = _uiState.update { it.copy(selectedMixerChannelId = channelId) }

    fun setAudioBufferSize(size: Int) {
        audioEngine.setBufferSize(size)
        _uiState.update { it.copy(audioBufferSize = audioEngine.blockSize, statusBanner = "Audio buffer set to ${audioEngine.blockSize} frames") }
    }

    // --- Transport ---
    fun togglePlayPause() {
        if (_uiState.value.isPlaying) {
            audioEngine.pause()
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            audioEngine.play()
            _uiState.update { it.copy(isPlaying = true) }
        }
    }

    fun stopTransport() {
        if (_uiState.value.isRecordingAudio) stopVocalRecording()
        audioEngine.stop()
        _uiState.update { it.copy(isPlaying = false) }
    }

    fun seekToBeat(beat: Float) = audioEngine.seekToBeat(beat)
    fun toggleRecordArmed() = _uiState.update { it.copy(isRecordingArmed = !it.isRecordingArmed) }
    fun toggleLoop() = mutateProject(recordHistory = false) { it.copy(loopEnabled = !it.loopEnabled) }
    fun setLoopRegion(startBeat: Float, endBeat: Float) = mutateProject { it.copy(loopStartBeat = startBeat.coerceAtLeast(0f), loopEndBeat = max(startBeat + 1f, endBeat)) }
    fun toggleMetronome() = mutateProject(recordHistory = false) { it.copy(metronomeEnabled = !it.metronomeEnabled) }
    fun toggleSongMode() = mutateProject(recordHistory = false) { it.copy(songMode = !it.songMode) }
    fun setBpm(bpm: Float) = mutateProject(recordHistory = false) { it.copy(bpm = bpm.coerceIn(40f, 240f)) }

    fun tapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimestamps.isNotEmpty() && now - tapTimestamps.last() > 2200) tapTimestamps.clear()
        tapTimestamps.add(now)
        if (tapTimestamps.size > 6) tapTimestamps.removeAt(0)
        if (tapTimestamps.size >= 2) {
            val intervals = (1 until tapTimestamps.size).map { tapTimestamps[it] - tapTimestamps[it - 1] }
            val avgMs = intervals.average()
            if (avgMs > 200.0) setBpm(((60_000.0 / avgMs).toFloat().coerceIn(40f, 240f) * 10f).roundToInt() / 10f)
        }
    }

    fun setTimeSignature(num: Int, den: Int) = mutateProject { it.copy(timeSigNumerator = num.coerceIn(2, 12), timeSigDenominator = den) }

    // --- Live Piano / Pad Performance ---
    fun liveNoteOn(midiPitch: Int, velocity: Float = 0.88f) {
        val track = selectedTrack() ?: return
        val vel = velocity.coerceIn(0.1f, 1f)
        audioEngine.triggerLiveNoteOn(track, midiPitch, vel)
        midiManager.sendMidiNoteOut(0, midiPitch, (vel * 127).toInt(), true)
        _uiState.update { it.copy(activeLiveNotes = it.activeLiveNotes + midiPitch, lastVelocity = vel) }
        if (_uiState.value.isRecordingArmed && _uiState.value.isPlaying) {
            activeMidiRecStarts[midiPitch] = playheadBeat.value to vel
        }
    }

    fun liveNoteOff(midiPitch: Int) {
        val track = selectedTrack() ?: return
        audioEngine.triggerLiveNoteOff(track.id, midiPitch, _uiState.value.sustainPedal)
        midiManager.sendMidiNoteOut(0, midiPitch, 0, false)
        _uiState.update { it.copy(activeLiveNotes = it.activeLiveNotes - midiPitch) }
        val startInfo = activeMidiRecStarts.remove(midiPitch)
        if (startInfo != null && _uiState.value.isRecordingArmed) {
            val dur = max(0.125f, playheadBeat.value - startInfo.first)
            addNoteToActivePattern(track.id, midiPitch, startInfo.first, dur, startInfo.second)
        }
    }

    // --- Step Sequencer / Channel Rack ---
    fun selectPattern(patternId: String) = mutateProject(recordHistory = false) { it.copy(activePatternId = patternId) }

    fun setPatternStepCount(stepCount: Int) {
        val pat = activePattern() ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else {
                    val resized = p.drumLanes.map { lane ->
                        lane.copy(steps = List(stepCount) { i -> lane.steps.getOrElse(i) { DrumStep() } })
                    }
                    p.copy(stepCount = stepCount, drumLanes = resized)
                }
            })
        }
    }

    fun toggleDrumStep(laneId: String, stepIndex: Int) {
        val pat = activePattern() ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else p.copy(
                    drumLanes = p.drumLanes.map { lane ->
                        if (lane.id != laneId) lane else {
                            val steps = lane.steps.toMutableList()
                            if (stepIndex in steps.indices) {
                                val cur = steps[stepIndex]
                                steps[stepIndex] = cur.copy(active = !cur.active)
                                if (!cur.active) {
                                    proj.tracks.find { it.type == TrackType.DRUMS }?.let { drumTrack ->
                                        audioEngine.triggerLiveDrum(
                                            drumTrack.id, lane.voiceType, p.kitType,
                                            cur.velocity * lane.volume, lane.pitchSemitones, lane.pan, lane.customSamplePath
                                        )
                                    }
                                }
                            }
                            lane.copy(steps = steps)
                        }
                    }
                )
            })
        }
    }

    fun setPatternSwing(swing: Float) {
        val pat = activePattern() ?: return
        mutateProject(recordHistory = false) { proj ->
            proj.copy(patterns = proj.patterns.map { if (it.id == pat.id) it.copy(swing = swing.coerceIn(0f, 0.75f)) else it })
        }
    }

    fun setPatternKit(kit: DrumKitType) {
        val pat = activePattern() ?: return
        mutateProject { proj -> proj.copy(patterns = proj.patterns.map { if (it.id == pat.id) it.copy(kitType = kit) else it }) }
    }

    fun updateDrumLane(laneId: String, volume: Float? = null, muted: Boolean? = null, solo: Boolean? = null, pitch: Float? = null) {
        val pat = activePattern() ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else p.copy(
                    drumLanes = p.drumLanes.map { l ->
                        if (l.id != laneId) l else l.copy(
                            volume = volume ?: l.volume,
                            muted = muted ?: l.muted,
                            solo = solo ?: l.solo,
                            pitchSemitones = pitch ?: l.pitchSemitones
                        )
                    }
                )
            })
        }
    }

    fun assignSampleToDrumLane(laneId: String, sample: SampleLibraryItem) {
        val pat = activePattern() ?: return
        val key = sample.filePath ?: sample.builtInKey ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else p.copy(
                    drumLanes = p.drumLanes.map { l -> if (l.id != laneId) l else l.copy(customSamplePath = key, customName = sample.name) }
                )
            })
        }
        showStatus("Loaded ${sample.name} into drum lane")
    }

    fun createNewPattern() {
        val nextNum = _uiState.value.project.patterns.size + 1
        val newPat = Pattern(name = "Pattern $nextNum", stepCount = 16, drumLanes = defaultDrumLanes(16))
        mutateProject { it.copy(patterns = it.patterns + newPat, activePatternId = newPat.id) }
    }

    fun duplicateActivePattern() {
        val pat = activePattern() ?: return
        val copy = pat.copy(id = UUID.randomUUID().toString(), name = "${pat.name} Copy")
        mutateProject { it.copy(patterns = it.patterns + copy, activePatternId = copy.id) }
    }

    fun fillDrumBeatPreset(presetName: String) {
        val pat = activePattern() ?: return
        val steps = pat.stepCount
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else p.copy(
                    drumLanes = p.drumLanes.map { l ->
                        val next = List(steps) { i ->
                            val on = when (presetName) {
                                "Four on Floor" -> when (l.voiceType) {
                                    DrumVoiceType.KICK -> i % 4 == 0
                                    DrumVoiceType.CLAP -> i % 8 == 4
                                    DrumVoiceType.CLOSED_HAT -> i % 4 == 2
                                    DrumVoiceType.OPEN_HAT -> i % 16 == 14
                                    else -> false
                                }
                                "Trap Bounce" -> when (l.voiceType) {
                                    DrumVoiceType.KICK -> i == 0 || i == 6 || i == 10
                                    DrumVoiceType.SUB_808 -> i == 0 || i == 10
                                    DrumVoiceType.SNARE -> i == 4 || i == 12
                                    DrumVoiceType.CLOSED_HAT -> i % 2 == 0 || i == 13 || i == 14 || i == 15
                                    else -> false
                                }
                                else -> false
                            }
                            DrumStep(active = on, velocity = if (i % 4 == 0) 0.92f else 0.72f)
                        }
                        l.copy(steps = next)
                    }
                )
            })
        }
    }

    fun chainActivePatternToPlaylist() {
        val pat = activePattern() ?: return
        val drumTrack = _uiState.value.project.tracks.firstOrNull() ?: return
        val lastEnd = drumTrack.playlistClips.maxOfOrNull { it.startBeat + it.durationBeats } ?: 0f
        addPlaylistClip(drumTrack.id, pat.id, lastEnd, pat.lengthBeats)
        showStatus("Chained ${pat.name} at beat ${lastEnd.toInt()}")
    }

    // --- Piano Roll & Advanced MIDI Tools ---
    fun setSnapGrid(grid: SnapGrid) { _uiState.update { it.copy(snapGrid = grid) } }
    fun setScale(scale: MusicalScale, rootMidi: Int? = null) = _uiState.update { it.copy(pianoScale = scale, scaleRootMidi = rootMidi ?: it.scaleRootMidi) }
    fun toggleGhostNotes() = _uiState.update { it.copy(ghostNotesEnabled = !it.ghostNotesEnabled) }
    fun setActiveNoteColorGroup(group: Int) = _uiState.update { it.copy(activeNoteColorGroup = group.coerceIn(0, 3)) }
    fun setActivePianoPropertyLane(lane: PianoPropertyLane) = _uiState.update { it.copy(activePianoPropertyLane = lane) }

    fun addNoteToActivePattern(
        trackId: String,
        pitch: Int,
        startBeat: Float,
        durationBeats: Float,
        velocity: Float = 0.85f
    ) {
        val pat = activePattern() ?: return
        val note = PianoNote(
            pitch = pitch.coerceIn(21, 108),
            startBeat = startBeat.coerceAtLeast(0f),
            durationBeats = durationBeats.coerceAtLeast(0.125f),
            velocity = velocity.coerceIn(0.05f, 1f),
            colorGroup = _uiState.value.activeNoteColorGroup
        )
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else {
                    val existing = p.notesByTrackId[trackId].orEmpty()
                    p.copy(notesByTrackId = p.notesByTrackId + (trackId to (existing + note)))
                }
            })
        }
    }

    fun updateNotesForTrack(trackId: String, transform: (List<PianoNote>) -> List<PianoNote>) {
        val pat = activePattern() ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else {
                    val existing = p.notesByTrackId[trackId].orEmpty()
                    p.copy(notesByTrackId = p.notesByTrackId + (trackId to transform(existing)))
                }
            })
        }
    }

    fun updateSelectedNotesProperty(
        trackId: String,
        velocity: Float? = null,
        pan: Float? = null,
        pitchMod: Float? = null,
        releaseRate: Float? = null,
        modWheel: Float? = null,
        colorGroup: Int? = null
    ) {
        val selected = _uiState.value.selectedNoteIds
        updateNotesForTrack(trackId) { list ->
            list.map { n ->
                if (selected.isNotEmpty() && n.id !in selected) n else n.copy(
                    velocity = velocity?.coerceIn(0.05f, 1f) ?: n.velocity,
                    pan = pan?.coerceIn(-1f, 1f) ?: n.pan,
                    pitchModSemitones = pitchMod?.coerceIn(-12f, 12f) ?: n.pitchModSemitones,
                    releaseRate = releaseRate?.coerceIn(0.05f, 1f) ?: n.releaseRate,
                    modWheel = modWheel?.coerceIn(0f, 1f) ?: n.modWheel,
                    colorGroup = colorGroup?.coerceIn(0, 3) ?: n.colorGroup
                )
            }
        }
    }

    fun toggleSelectNote(noteId: String) {
        _uiState.update { st ->
            val next = if (noteId in st.selectedNoteIds) st.selectedNoteIds - noteId else st.selectedNoteIds + noteId
            st.copy(selectedNoteIds = next)
        }
    }

    fun clearNoteSelection() = _uiState.update { it.copy(selectedNoteIds = emptySet()) }

    fun deleteSelectedOrLastNotes(trackId: String) {
        val selected = _uiState.value.selectedNoteIds
        updateNotesForTrack(trackId) { list -> if (selected.isNotEmpty()) list.filterNot { it.id in selected } else list.dropLast(1) }
        clearNoteSelection()
    }

    fun duplicateSelectedNotes(trackId: String) {
        val pat = activePattern() ?: return
        val selected = _uiState.value.selectedNoteIds
        val list = pat.notesByTrackId[trackId].orEmpty()
        val targets = if (selected.isNotEmpty()) list.filter { it.id in selected } else list
        if (targets.isEmpty()) return
        val shift = (targets.maxOf { it.startBeat + it.durationBeats } - targets.minOf { it.startBeat }).coerceAtLeast(1f)
        val copies = targets.map { it.copy(id = UUID.randomUUID().toString(), startBeat = it.startBeat + shift) }
        updateNotesForTrack(trackId) { it + copies }
    }

    fun quantizeTrackNotes(trackId: String) {
        val grid = _uiState.value.snapGrid.beats
        updateNotesForTrack(trackId) { DawEditHelpers.quantizeNotes(it, grid) }
        showStatus("Quantized notes to ${_uiState.value.snapGrid.label}")
    }

    fun humanizeTrackNotes(trackId: String) {
        updateNotesForTrack(trackId) { DawEditHelpers.humanizeNotes(it) }
        showStatus("Humanized timing and velocity")
    }

    fun strumTrackNotes(trackId: String) {
        updateNotesForTrack(trackId) { DawEditHelpers.strumNotes(it) }
        showStatus("Applied chord strum offset")
    }

    fun randomizeTrackNotes(trackId: String) {
        val st = _uiState.value
        updateNotesForTrack(trackId) { DawEditHelpers.randomizeNotes(it, st.pianoScale, st.scaleRootMidi) }
        showStatus("Randomized notes within ${st.pianoScale.displayName}")
    }

    fun chopSelectedOrLastNote(trackId: String, subdivisions: Int = 4) {
        val selected = _uiState.value.selectedNoteIds
        updateNotesForTrack(trackId) { list ->
            if (list.isEmpty()) list else {
                val targets = if (selected.isNotEmpty()) list.filter { it.id in selected } else listOf(list.last())
                val remaining = list.filterNot { it in targets }
                remaining + targets.flatMap { DawEditHelpers.chopNoteRepeat(it, subdivisions) }
            }
        }
        showStatus("Chopped note into $subdivisions repeats")
    }

    fun insertChord(trackId: String, rootMidi: Int, chordType: ChordType, beat: Float) {
        val chord = DawEditHelpers.generateChordNotes(rootMidi, chordType, beat, 1f)
        updateNotesForTrack(trackId) { it + chord }
    }

    fun insertChordProgression(trackId: String) {
        val st = _uiState.value
        val root = 48 + st.scaleRootMidi
        val prog = DawEditHelpers.generateProgressionNotes(root, st.pianoScale, 4)
        updateNotesForTrack(trackId) { it + prog }
        showStatus("Generated 4-bar ${st.pianoScale.displayName} chord progression")
    }

    fun applyArpeggiator(trackId: String, mode: ArpMode) {
        val pat = activePattern() ?: return
        val current = pat.notesByTrackId[trackId].orEmpty()
        val source = if (_uiState.value.selectedNoteIds.isNotEmpty()) current.filter { it.id in _uiState.value.selectedNoteIds } else current
        val arp = DawEditHelpers.generateArpeggioFromNotes(source, mode, _uiState.value.snapGrid.beats, 2, pat.lengthBeats)
        if (arp.isNotEmpty()) {
            updateNotesForTrack(trackId) { arp }
            showStatus("Applied ${mode.displayName} arpeggiator")
        }
    }

    fun importMidiUri(uri: Uri) {
        val trackId = selectedTrack()?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val notes = getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                MidiFileCodec.importMidi(it)
            }.orEmpty()
            if (notes.isNotEmpty()) {
                updateNotesForTrack(trackId) { it + notes }
                showStatus("Imported ${notes.size} MIDI notes")
            } else {
                showStatus("No MIDI notes found in file")
            }
        }
    }

    fun exportMidiUri(uri: Uri) {
        val trackId = selectedTrack()?.id ?: return
        val notes = activePattern()?.notesByTrackId?.get(trackId).orEmpty()
        val bpm = _uiState.value.project.bpm
        viewModelScope.launch(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                MidiFileCodec.exportMidi(notes, bpm, it)
            }
            showStatus("Exported ${notes.size} notes to MIDI (.mid)")
        }
    }

    // --- Tracks, Layer Channels, Arrangements & Playlist ---
    fun addTrack(type: TrackType, instrument: InstrumentType = InstrumentType.SYNTHESIZER) {
        val newId = UUID.randomUUID().toString()
        val idx = _uiState.value.project.tracks.size
        val trackName = when (type) {
            TrackType.DRUMS -> "Drum Kit ${idx + 1}"
            TrackType.AUDIO -> "Audio Track ${idx + 1}"
            TrackType.SAMPLER -> "Sampler ${idx + 1}"
            TrackType.LAYER -> "Layer ${idx + 1}"
            TrackType.INSTRUMENT -> instrument.displayName
        }
        val childIds = if (type == TrackType.LAYER) {
            _uiState.value.project.tracks.filter { it.type == TrackType.INSTRUMENT }.take(2).map { it.id }
        } else emptyList()

        val track = StudioTrack(
            id = newId,
            name = trackName,
            type = type,
            colorIndex = idx % 8,
            instrument = instrument,
            layerChildTrackIds = childIds
        )
        val mixer = MixerChannel(id = newId, name = trackName, insertNumber = idx + 1)
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks + track, mixerChannels = proj.mixerChannels + (newId to mixer))
        }
        selectTrack(newId)
    }

    fun toggleLayerChild(layerTrackId: String, childTrackId: String) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != layerTrackId) t else {
                    val next = if (childTrackId in t.layerChildTrackIds) t.layerChildTrackIds - childTrackId else t.layerChildTrackIds + childTrackId
                    t.copy(layerChildTrackIds = next)
                }
            })
        }
    }

    fun assignTrackMixerInsert(trackId: String, mixerChannelId: String) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t -> if (t.id == trackId) t.copy(mixerChannelId = mixerChannelId) else t })
        }
    }

    fun loadSampleAsNewSamplerTrack(sample: SampleLibraryItem) {
        val key = sample.filePath ?: sample.builtInKey ?: return
        val newId = UUID.randomUUID().toString()
        val idx = _uiState.value.project.tracks.size
        val track = StudioTrack(
            id = newId,
            name = sample.name,
            type = TrackType.SAMPLER,
            colorIndex = idx % 8,
            groupName = sample.category,
            customSamplePath = key
        )
        val mixer = MixerChannel(id = newId, name = sample.name, insertNumber = idx + 1)
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks + track, mixerChannels = proj.mixerChannels + (newId to mixer))
        }
        selectTrack(newId)
        audioEngine.triggerSamplePreview(key)
        showStatus("Added Sampler channel '${sample.name}'")
    }

    fun duplicateTrack(trackId: String) {
        val src = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val newId = UUID.randomUUID().toString()
        val copy = src.copy(
            id = newId,
            name = "${src.name} Copy",
            mixerChannelId = newId,
            playlistClips = src.playlistClips.map { it.copy(id = UUID.randomUUID().toString()) }
        )
        val srcMixer = _uiState.value.project.mixerChannels[src.mixerChannelId] ?: MixerChannel(newId, copy.name)
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks + copy, mixerChannels = proj.mixerChannels + (newId to srcMixer.copy(id = newId, name = copy.name)))
        }
    }

    fun renameTrack(trackId: String, name: String, groupName: String? = null, colorIndex: Int? = null) {
        mutateProject { proj ->
            val tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(
                    name = name.ifBlank { t.name },
                    groupName = groupName ?: t.groupName,
                    colorIndex = colorIndex ?: t.colorIndex
                )
            }
            val ch = proj.mixerChannels[trackId]
            val mixer = if (ch != null) proj.mixerChannels + (trackId to ch.copy(name = name.ifBlank { ch.name })) else proj.mixerChannels
            proj.copy(tracks = tracks, mixerChannels = mixer)
        }
    }

    fun deleteTrack(trackId: String) {
        if (_uiState.value.project.tracks.size <= 1) return
        mutateProject { proj ->
            proj.copy(
                tracks = proj.tracks.filterNot { it.id == trackId },
                mixerChannels = proj.mixerChannels - trackId,
                automationLanes = proj.automationLanes.filterNot { it.targetTrackId == trackId }
            )
        }
    }

    fun selectArrangement(arrangementId: String) {
        mutateProject { proj ->
            val target = proj.arrangements.find { it.id == arrangementId } ?: return@mutateProject proj
            val updatedTracks = proj.tracks.map { t ->
                t.copy(
                    playlistClips = target.clipsByTrackId[t.id] ?: t.playlistClips,
                    audioClips = target.audioClipsByTrackId[t.id] ?: t.audioClips
                )
            }
            proj.copy(activeArrangementId = arrangementId, tracks = updatedTracks, markers = target.markers.ifEmpty { proj.markers })
        }
    }

    fun createNewArrangement() {
        mutateProject { proj ->
            val savedCurrent = proj.arrangements.map { arr ->
                if (arr.id != proj.activeArrangementId) arr else arr.copy(
                    clipsByTrackId = proj.tracks.associate { it.id to it.playlistClips },
                    audioClipsByTrackId = proj.tracks.associate { it.id to it.audioClips },
                    markers = proj.markers
                )
            }
            val newId = UUID.randomUUID().toString()
            val newArr = ArrangementSection(id = newId, name = "Arrangement ${proj.arrangements.size + 1}")
            proj.copy(
                activeArrangementId = newId,
                arrangements = savedCurrent + newArr,
                tracks = proj.tracks.map { it.copy(playlistClips = emptyList()) }
            )
        }
        showStatus("Created new Playlist Arrangement")
    }

    private fun syncActiveArrangement(proj: DawProject): DawProject {
        return proj.copy(
            arrangements = proj.arrangements.map { arr ->
                if (arr.id != proj.activeArrangementId) arr else arr.copy(
                    clipsByTrackId = proj.tracks.associate { it.id to it.playlistClips },
                    audioClipsByTrackId = proj.tracks.associate { it.id to it.audioClips },
                    markers = proj.markers
                )
            }
        )
    }

    fun addPlaylistClip(trackId: String, patternId: String, startBeat: Float, durationBeats: Float) {
        val clip = PlaylistClip(patternId = patternId, startBeat = startBeat.coerceAtLeast(0f), durationBeats = durationBeats.coerceAtLeast(1f))
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(playlistClips = t.playlistClips + clip)
            }))
        }
    }

    fun removePlaylistClip(trackId: String, clipId: String) {
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(playlistClips = t.playlistClips.filterNot { it.id == clipId })
            }))
        }
    }

    fun movePlaylistClip(trackId: String, clipId: String, deltaBeats: Float) {
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(
                    playlistClips = t.playlistClips.map { c ->
                        if (c.id != clipId) c else c.copy(startBeat = (c.startBeat + deltaBeats).coerceAtLeast(0f))
                    }
                )
            }))
        }
    }

    fun resizePlaylistClip(trackId: String, clipId: String, deltaBeats: Float) {
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(
                    playlistClips = t.playlistClips.map { c ->
                        if (c.id != clipId) c else c.copy(durationBeats = (c.durationBeats + deltaBeats).coerceIn(1f, 64f))
                    }
                )
            }))
        }
    }

    fun splitPlaylistClip(trackId: String, clipId: String) {
        mutateProject { proj ->
            val track = proj.tracks.find { it.id == trackId } ?: return@mutateProject proj
            val clip = track.playlistClips.find { it.id == clipId } ?: return@mutateProject proj
            if (clip.durationBeats < 2f) return@mutateProject proj
            val half = clip.durationBeats * 0.5f
            val c1 = clip.copy(durationBeats = half)
            val c2 = clip.copy(id = UUID.randomUUID().toString(), startBeat = clip.startBeat + half, durationBeats = clip.durationBeats - half)
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(playlistClips = t.playlistClips.filterNot { it.id == clipId } + c1 + c2)
            }))
        }
    }

    fun setTimelineZoom(zoom: Float) = _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.5f, 3.0f)) }

    fun addMarker(name: String, beat: Float) {
        val marker = SongMarker(name = name, beat = beat.coerceAtLeast(0f), colorIndex = _uiState.value.project.markers.size % 8)
        mutateProject { syncActiveArrangement(it.copy(markers = (it.markers + marker).sortedBy { m -> m.beat })) }
    }

    fun removeMarker(markerId: String) {
        mutateProject { syncActiveArrangement(it.copy(markers = it.markers.filterNot { m -> m.id == markerId })) }
    }

    // --- Edison Audio Editor & Audio Clip Editing ---
    fun openClipInAudioEditor(trackId: String, clipId: String) {
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val clip = track.audioClips.find { it.id == clipId } ?: return
        audioEngine.ensureAudioClipLoaded(clip.filePath)
        val pcm = audioEngine.getCachedAudioPcm(clip.filePath) ?: return
        val analysis = AudioCodecUtil.analyzeAudioRegion(pcm, audioEngine.sampleRate)
        _uiState.update {
            it.copy(
                activeWorkspace = StudioWorkspace.AUDIO_EDITOR,
                edisonState = EdisonEditorState(
                    trackId = trackId,
                    clipId = clipId,
                    title = clip.name,
                    filePath = clip.filePath,
                    samplesMono = pcm,
                    peaks = AudioCodecUtil.extractPeaks(pcm, 128),
                    selStartNorm = 0f,
                    selEndNorm = 1f,
                    markers = clip.markers,
                    analysis = analysis
                )
            )
        }
        if (_uiState.value.workspaceLayoutMode == WorkspaceLayoutMode.DESKTOP_FLOATING) {
            openFloatingWindow(StudioWorkspace.AUDIO_EDITOR)
        }
    }

    fun openSampleInAudioEditor(sample: SampleLibraryItem) {
        val key = sample.filePath ?: sample.builtInKey ?: return
        audioEngine.ensureAudioClipLoaded(key)
        val pcm = audioEngine.getCachedAudioPcm(key) ?: return
        val analysis = AudioCodecUtil.analyzeAudioRegion(pcm, audioEngine.sampleRate)
        _uiState.update {
            it.copy(
                activeWorkspace = StudioWorkspace.AUDIO_EDITOR,
                edisonState = EdisonEditorState(
                    title = sample.name,
                    filePath = sample.filePath,
                    builtInKey = sample.builtInKey,
                    samplesMono = pcm,
                    peaks = AudioCodecUtil.extractPeaks(pcm, 128),
                    selStartNorm = 0f,
                    selEndNorm = 1f,
                    analysis = analysis
                )
            )
        }
        if (_uiState.value.workspaceLayoutMode == WorkspaceLayoutMode.DESKTOP_FLOATING) {
            openFloatingWindow(StudioWorkspace.AUDIO_EDITOR)
        }
    }

    fun setAudioEditorSelection(startNorm: Float, endNorm: Float) {
        val st = _uiState.value.edisonState
        val s = startNorm.coerceIn(0f, 0.98f)
        val e = endNorm.coerceIn(s + 0.02f, 1f)
        val sr = audioEngine.sampleRate
        val dur = if (st.samplesMono.isEmpty()) 0f else st.samplesMono.size.toFloat() / sr
        val analysis = AudioCodecUtil.analyzeAudioRegion(st.samplesMono, sr, s * dur, e * dur)
        _uiState.update { it.copy(edisonState = st.copy(selStartNorm = s, selEndNorm = e, analysis = analysis)) }
    }

    fun setAudioEditorZoom(zoom: Float) {
        _uiState.update { it.copy(edisonState = it.edisonState.copy(zoom = zoom.coerceIn(1f, 8f))) }
    }

    private fun commitEdisonPcm(newPcm: FloatArray, newMarkers: List<AudioMarker>? = null, actionLabel: String) {
        val ed = _uiState.value.edisonState
        if (newPcm.isEmpty()) return
        val sr = audioEngine.sampleRate
        val projId = _uiState.value.project.id
        val destFile = ed.filePath?.let { File(it) }
            ?: File(repo.getAudioStorageDir(projId), "edison_${System.currentTimeMillis()}.wav")
        AudioCodecUtil.writeMonoWav(destFile, newPcm, sr)
        audioEngine.registerAudioClipPcm(destFile.absolutePath, newPcm)
        val newDurSec = newPcm.size.toFloat() / sr
        val peaks = AudioCodecUtil.extractPeaks(newPcm, 128)
        val analysis = AudioCodecUtil.analyzeAudioRegion(newPcm, sr)

        if (ed.trackId != null && ed.clipId != null) {
            updateAudioClip(ed.trackId, ed.clipId) { c ->
                c.copy(
                    filePath = destFile.absolutePath,
                    sourceDurationSec = newDurSec,
                    trimStartSec = 0f,
                    trimEndSec = newDurSec,
                    durationBeats = max(1f, newDurSec * (_uiState.value.project.bpm / 60f)),
                    waveformPeaks = peaks,
                    markers = newMarkers ?: c.markers
                )
            }
        }
        _uiState.update {
            it.copy(
                edisonState = ed.copy(
                    filePath = destFile.absolutePath,
                    samplesMono = newPcm,
                    peaks = peaks,
                    markers = newMarkers ?: ed.markers,
                    analysis = analysis
                ),
                statusBanner = "Edison: $actionLabel"
            )
        }
    }

    fun edisonNormalize() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val s = (ed.selStartNorm * ed.samplesMono.size).toInt()
        val e = (ed.selEndNorm * ed.samplesMono.size).toInt()
        commitEdisonPcm(AudioCodecUtil.normalizePcm(ed.samplesMono, s, e), actionLabel = "Normalized selection")
    }

    fun edisonReverse() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val s = (ed.selStartNorm * ed.samplesMono.size).toInt()
        val e = (ed.selEndNorm * ed.samplesMono.size).toInt()
        commitEdisonPcm(AudioCodecUtil.reversePcm(ed.samplesMono, s, e), actionLabel = "Reversed selection")
    }

    fun edisonFade(fadeIn: Boolean) {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val s = (ed.selStartNorm * ed.samplesMono.size).toInt()
        val e = (ed.selEndNorm * ed.samplesMono.size).toInt()
        commitEdisonPcm(AudioCodecUtil.fadePcm(ed.samplesMono, s, e, fadeIn), actionLabel = if (fadeIn) "Applied Fade In" else "Applied Fade Out")
    }

    fun edisonCutSelection() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val s = (ed.selStartNorm * ed.samplesMono.size).toInt()
        val e = (ed.selEndNorm * ed.samplesMono.size).toInt()
        commitEdisonPcm(AudioCodecUtil.cutRegionPcm(ed.samplesMono, s, e), actionLabel = "Cut selected region")
        setAudioEditorSelection(0f, 1f)
    }

    fun edisonTrimToSelection() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val s = (ed.selStartNorm * ed.samplesMono.size).toInt()
        val e = (ed.selEndNorm * ed.samplesMono.size).toInt()
        commitEdisonPcm(AudioCodecUtil.trimToRegionPcm(ed.samplesMono, s, e), actionLabel = "Trimmed to selection")
        setAudioEditorSelection(0f, 1f)
    }

    fun edisonDenoise() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        commitEdisonPcm(AudioCodecUtil.applyNoiseReduction(ed.samplesMono, 0.6f), actionLabel = "Cleaned noise floor")
    }

    fun edisonDetectSilence() {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val markers = AudioCodecUtil.detectSilenceMarkers(ed.samplesMono, audioEngine.sampleRate)
        _uiState.update {
            it.copy(
                edisonState = ed.copy(markers = markers),
                statusBanner = "Detected ${markers.size} transient slice markers"
            )
        }
    }

    fun edisonApplyPitchStretch(semitones: Float, stretchRatio: Float) {
        val ed = _uiState.value.edisonState
        if (ed.samplesMono.isEmpty()) return
        val out = AudioCodecUtil.timeStretchAndPitchPcm(ed.samplesMono, semitones, stretchRatio)
        commitEdisonPcm(out, actionLabel = "Applied pitch ${semitones.toInt()}st & stretch ${String.format("%.2fx", stretchRatio)}")
    }

    fun edisonAudition() {
        val ed = _uiState.value.edisonState
        val key = ed.filePath ?: ed.builtInKey ?: return
        audioEngine.triggerSamplePreview(key)
    }

    fun importAudioFileToTrack(uri: Uri, targetTrackId: String? = null, asSampleLibrary: Boolean = false) {
        viewModelScope.launch {
            val decoded = runCatching {
                AudioCodecUtil.decodeUriToMonoFloat(getApplication(), uri, audioEngine.sampleRate)
            }.getOrNull()
            if (decoded == null) {
                showStatus("Unsupported or unreadable audio file")
                return@launch
            }
            val fileName = "import_${System.currentTimeMillis()}.wav"
            val destFile = File(repo.getAudioStorageDir(_uiState.value.project.id), fileName)
            AudioCodecUtil.writeMonoWav(destFile, decoded.samplesMono, audioEngine.sampleRate)
            audioEngine.registerAudioClipPcm(destFile.absolutePath, decoded.samplesMono)

            if (asSampleLibrary) {
                val detectedBpm = AudioIntelligence.estimateBpmFromOnsets(decoded.samplesMono, audioEngine.sampleRate)
                val (keyLabel, _, _) = AudioIntelligence.estimateKeyFromChromagram(decoded.samplesMono, audioEngine.sampleRate)
                val item = SampleLibraryItem(
                    id = UUID.randomUUID().toString(),
                    name = "User Sample (${String.format("%.1fs", decoded.durationSec)})",
                    category = "Imported",
                    bpm = detectedBpm,
                    keySignature = keyLabel,
                    filePath = destFile.absolutePath,
                    tags = listOf("user", "imported", keyLabel)
                )
                repo.saveCustomSample(item)
                _uiState.update {
                    it.copy(
                        sampleLibrary = repo.getBuiltInSampleLibrary() + repo.loadCustomSamples(),
                        recentSampleIds = (listOf(item.id) + it.recentSampleIds).distinct().take(12)
                    )
                }
                showStatus("Imported sample ($keyLabel, ${detectedBpm.toInt()} BPM)")
            } else {
                val track = _uiState.value.project.tracks.find { it.id == targetTrackId }
                    ?: _uiState.value.project.tracks.find { it.type == TrackType.AUDIO }
                    ?: selectedTrack()
                    ?: return@launch
                val bpm = _uiState.value.project.bpm
                val beats = max(1f, decoded.durationSec * (bpm / 60f))
                val clip = AudioClip(
                    name = "Audio ${track.audioClips.size + 1}",
                    filePath = destFile.absolutePath,
                    startBeat = playheadBeat.value,
                    durationBeats = beats,
                    trimStartSec = 0f,
                    trimEndSec = decoded.durationSec,
                    sourceDurationSec = decoded.durationSec,
                    waveformPeaks = decoded.waveformPeaks
                )
                mutateProject { proj ->
                    syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                        if (t.id != track.id) t else t.copy(type = TrackType.AUDIO, audioClips = t.audioClips + clip)
                    }))
                }
                showStatus("Imported audio clip (${String.format("%.1fs", decoded.durationSec)})")
            }
        }
    }

    fun updateAudioClip(trackId: String, clipId: String, transform: (AudioClip) -> AudioClip) {
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.map { c ->
                    if (c.id != clipId) c else transform(c)
                })
            }))
        }
    }

    fun splitAudioClipAtPlayhead(trackId: String, clipId: String) {
        val beat = playheadBeat.value
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val clip = track.audioClips.find { it.id == clipId } ?: return
        val splitPoint = if (beat > clip.startBeat + 0.25f && beat < clip.startBeat + clip.durationBeats - 0.25f) beat else clip.startBeat + clip.durationBeats * 0.5f
        val firstDur = splitPoint - clip.startBeat
        val secondDur = clip.durationBeats - firstDur
        val splitTrimSec = clip.trimStartSec + firstDur * (60f / _uiState.value.project.bpm)

        val c1 = clip.copy(durationBeats = firstDur, trimEndSec = splitTrimSec)
        val c2 = clip.copy(id = UUID.randomUUID().toString(), name = "${clip.name} B", startBeat = splitPoint, durationBeats = secondDur, trimStartSec = splitTrimSec)
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.filterNot { it.id == clipId } + c1 + c2)
            }))
        }
    }

    fun duplicateAudioClip(trackId: String, clipId: String) {
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val clip = track.audioClips.find { it.id == clipId } ?: return
        val copy = clip.copy(id = UUID.randomUUID().toString(), name = "${clip.name} Copy", startBeat = clip.startBeat + clip.durationBeats)
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips + copy)
            }))
        }
    }

    fun mergeTrackAudioClips(trackId: String) {
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        if (track.audioClips.size < 2) return
        val sorted = track.audioClips.sortedBy { it.startBeat }
        val first = sorted.first()
        val lastEnd = sorted.maxOf { it.startBeat + it.durationBeats }
        val merged = first.copy(name = "${first.name} Merged", durationBeats = lastEnd - first.startBeat, loopEnabled = false)
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = listOf(merged))
            }))
        }
        showStatus("Merged ${sorted.size} audio clips")
    }

    fun deleteAudioClip(trackId: String, clipId: String) {
        mutateProject { proj ->
            syncActiveArrangement(proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.filterNot { it.id == clipId })
            }))
        }
    }

    // --- Automation & Automation Recording ---
    fun addAutomationLane(trackId: String, target: AutomationTarget) {
        val lane = AutomationLane(targetTrackId = trackId, target = target)
        mutateProject { it.copy(automationLanes = it.automationLanes + lane) }
    }

    fun toggleAutomationLane(laneId: String) {
        mutateProject { proj ->
            proj.copy(automationLanes = proj.automationLanes.map { if (it.id == laneId) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun deleteAutomationLane(laneId: String) = mutateProject { proj -> proj.copy(automationLanes = proj.automationLanes.filterNot { it.id == laneId }) }

    fun upsertAutomationPoint(laneId: String, beat: Float, value: Float, curveTension: Float = 0f) {
        mutateProject(recordHistory = false) { proj ->
            proj.copy(automationLanes = proj.automationLanes.map { lane ->
                if (lane.id != laneId) lane else {
                    val clean = lane.points.filterNot { abs(it.beat - beat) < 0.25f }
                    val pt = AutomationPoint(beat = beat.coerceAtLeast(0f), value = value.coerceIn(0f, 1f), curveTension = curveTension)
                    lane.copy(points = (clean + pt).sortedBy { it.beat })
                }
            })
        }
    }

    private fun recordAutomationIfArmed(trackId: String, target: AutomationTarget, normValue: Float) {
        val st = _uiState.value
        if (!st.isPlaying || !st.isRecordingArmed) return
        val existingLane = st.project.automationLanes.find { it.targetTrackId == trackId && it.target == target }
        if (existingLane != null) {
            upsertAutomationPoint(existingLane.id, playheadBeat.value, normValue)
        } else {
            val newLane = AutomationLane(
                targetTrackId = trackId,
                target = target,
                points = listOf(AutomationPoint(beat = playheadBeat.value, value = normValue.coerceIn(0f, 1f)))
            )
            mutateProject(recordHistory = false) { it.copy(automationLanes = it.automationLanes + newLane) }
        }
    }

    // --- Instruments & Advanced Synth ---
    fun setTrackInstrument(trackId: String, instrument: InstrumentType) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(
                    instrument = instrument,
                    type = if (instrument == InstrumentType.DRUMS) TrackType.DRUMS else TrackType.INSTRUMENT,
                    customSamplePath = null
                )
            })
        }
    }

    fun assignSampleToTrack(trackId: String, sample: SampleLibraryItem) {
        val key = sample.filePath ?: sample.builtInKey ?: return
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(customSamplePath = key, name = sample.name)
            })
        }
        audioEngine.triggerSamplePreview(key)
    }

    fun updateTrackSynthConfig(trackId: String, config: SynthConfig) {
        val old = _uiState.value.project.tracks.find { it.id == trackId }?.synthConfig
        if (old != null && abs(old.cutoffHz - config.cutoffHz) > 20f) {
            val normCut = ((config.cutoffHz - 80f) / 14000f).coerceIn(0f, 1f)
            recordAutomationIfArmed(trackId, AutomationTarget.FILTER_CUTOFF, normCut)
        }
        mutateProject(recordHistory = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(synthConfig = config, instrument = InstrumentType.SYNTHESIZER)
            })
        }
    }

    fun saveCustomSynthPreset(config: SynthConfig) {
        repo.saveCustomSynthPreset(config)
        _uiState.update { it.copy(customSynthPresets = repo.loadCustomSynthPresets()) }
        showStatus("Saved synth preset '${config.presetName}'")
    }

    // --- Mixer, Mastering & DSP Effects ---
    private fun updateChannel(channelId: String, transform: (MixerChannel) -> MixerChannel) {
        mutateProject(recordHistory = false) { proj ->
            when (channelId) {
                "master" -> proj.copy(masterChannel = transform(proj.masterChannel))
                "send_a" -> proj.copy(sendAChannel = transform(proj.sendAChannel))
                "send_b" -> proj.copy(sendBChannel = transform(proj.sendBChannel))
                "bus_a" -> proj.copy(busAChannel = transform(proj.busAChannel))
                "bus_b" -> proj.copy(busBChannel = transform(proj.busBChannel))
                else -> {
                    val cur = proj.mixerChannels[channelId] ?: MixerChannel(id = channelId, name = "Channel")
                    proj.copy(mixerChannels = proj.mixerChannels + (channelId to transform(cur)))
                }
            }
        }
    }

    fun getMixerChannel(channelId: String): MixerChannel {
        val p = _uiState.value.project
        return when (channelId) {
            "master" -> p.masterChannel
            "send_a" -> p.sendAChannel
            "send_b" -> p.sendBChannel
            "bus_a" -> p.busAChannel
            "bus_b" -> p.busBChannel
            else -> p.mixerChannels[channelId] ?: MixerChannel(id = channelId, name = "Track")
        }
    }

    fun setChannelVolume(channelId: String, vol: Float) {
        val v = vol.coerceIn(0f, 1.25f)
        updateChannel(channelId) { it.copy(volume = v) }
        recordAutomationIfArmed(channelId, AutomationTarget.VOLUME, (v / 1.25f))
    }

    fun setChannelPan(channelId: String, pan: Float) {
        val p = pan.coerceIn(-1f, 1f)
        updateChannel(channelId) { it.copy(pan = p) }
        recordAutomationIfArmed(channelId, AutomationTarget.PAN, (p + 1f) * 0.5f)
    }

    fun setChannelWidth(channelId: String, width: Float) = updateChannel(channelId) { it.copy(stereoWidth = width.coerceIn(0f, 2f)) }
    fun setChannelPreFader(channelId: String, pre: Boolean) = updateChannel(channelId) { it.copy(preFaderSend = pre) }
    fun setChannelSends(channelId: String, sendA: Float? = null, sendB: Float? = null) = updateChannel(channelId) { it.copy(sendA = sendA ?: it.sendA, sendB = sendB ?: it.sendB) }
    fun setChannelRoute(channelId: String, route: BusRoute) = updateChannel(channelId) { it.copy(route = route) }
    fun toggleChannelMute(channelId: String) = updateChannel(channelId) { it.copy(muted = !it.muted) }
    fun toggleChannelSolo(channelId: String) = updateChannel(channelId) { it.copy(solo = !it.solo) }
    fun setTargetLufs(lufs: Float) = mutateProject { it.copy(targetLufs = lufs.coerceIn(-24f, -6f)) }

    fun addEffectToChannel(channelId: String, type: EffectType) = updateChannel(channelId) { it.copy(effects = it.effects + EffectSlot(type = type)) }
    fun removeEffectFromChannel(channelId: String, slotId: String) = updateChannel(channelId) { it.copy(effects = it.effects.filterNot { e -> e.id == slotId }) }
    fun toggleEffectEnabled(channelId: String, slotId: String) = updateChannel(channelId) { ch ->
        ch.copy(effects = ch.effects.map { e -> if (e.id == slotId) e.copy(enabled = !e.enabled) else e })
    }

    fun updateEffectSlot(channelId: String, slotId: String, mix: Float? = null, sidechainId: String? = null, paramKey: String? = null, paramVal: Float? = null) {
        updateChannel(channelId) { ch ->
            ch.copy(effects = ch.effects.map { e ->
                if (e.id != slotId) e else e.copy(
                    mix = mix ?: e.mix,
                    sidechainSourceTrackId = sidechainId ?: e.sidechainSourceTrackId,
                    params = if (paramKey != null && paramVal != null) e.params + (paramKey to paramVal) else e.params
                )
            })
        }
    }

    fun applyMixerPreset(channelId: String, preset: MixerPreset) {
        updateChannel(channelId) { it.copy(effects = DawEditHelpers.effectsForMixerPreset(preset)) }
        showStatus("Applied ${preset.title} preset")
    }

    // --- Recording & Vocal Studio ---
    fun setRecordingConfig(source: Int? = null, gain: Float? = null, monitor: Boolean? = null, noiseRed: Float? = null) {
        _uiState.update {
            val g = gain ?: it.recordInputGain
            val m = monitor ?: it.monitorAudioInput
            recorderEngine.inputGain = g
            recorderEngine.monitorEnabled = m
            it.copy(
                recordInputSource = source ?: it.recordInputSource,
                recordInputGain = g,
                monitorAudioInput = m,
                vocalNoiseReduction = noiseRed ?: it.vocalNoiseReduction
            )
        }
    }

    fun startVocalRecording(): Boolean {
        val ok = recorderEngine.startRecording(_uiState.value.recordInputSource)
        if (ok) {
            _uiState.update { it.copy(isRecordingAudio = true) }
            if (!_uiState.value.isPlaying) togglePlayPause()
        } else {
            showStatus("Microphone initialization failed — check permissions")
        }
        return ok
    }

    fun stopVocalRecording() {
        if (!_uiState.value.isRecordingAudio) return
        val proj = _uiState.value.project
        val fileName = "vocal_take_${System.currentTimeMillis()}.wav"
        val outFile = File(repo.getAudioStorageDir(proj.id), fileName)
        val decoded = recorderEngine.stopRecordingAndSave(outFile, _uiState.value.vocalNoiseReduction)
        _uiState.update { it.copy(isRecordingAudio = false) }
        if (decoded != null) {
            audioEngine.registerAudioClipPcm(outFile.absolutePath, decoded.samplesMono)
            val targetTrack = proj.tracks.find { it.id == _uiState.value.selectedTrackId && it.type == TrackType.AUDIO }
                ?: proj.tracks.find { it.type == TrackType.AUDIO }
                ?: proj.tracks.first()
            val clipBeats = max(1f, decoded.durationSec * (proj.bpm / 60f))
            val clip = AudioClip(
                name = "Vocal Take ${targetTrack.audioClips.size + 1}",
                filePath = outFile.absolutePath,
                startBeat = max(0f, playheadBeat.value - clipBeats),
                durationBeats = clipBeats,
                trimStartSec = 0f,
                trimEndSec = decoded.durationSec,
                sourceDurationSec = decoded.durationSec,
                noiseReduction = _uiState.value.vocalNoiseReduction,
                waveformPeaks = decoded.waveformPeaks
            )
            mutateProject { p ->
                syncActiveArrangement(p.copy(tracks = p.tracks.map { t ->
                    if (t.id != targetTrack.id) t else t.copy(type = TrackType.AUDIO, audioClips = t.audioClips + clip)
                }))
            }
            showStatus("Saved ${clip.name} (${String.format("%.1fs", decoded.durationSec)})")
        }
    }

    fun exportAudioClipWav(clip: AudioClip, destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(clip.filePath)
            if (file.exists()) {
                getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
                showStatus("Exported ${clip.name} WAV")
            }
        }
    }

    // --- MIDI Learn ---
    fun startMidiLearn(trackId: String, paramType: String, label: String) =
        _uiState.update { it.copy(midiLearnTarget = Triple(trackId, paramType, label), statusBanner = "Move a hardware MIDI knob for $label...") }
    fun cancelMidiLearn() = _uiState.update { it.copy(midiLearnTarget = null) }
    fun removeMidiMapping(mappingId: String) = mutateProject { it.copy(midiMappings = it.midiMappings.filterNot { m -> m.id == mappingId }) }

    // --- Project Management, Backups & Export ---
    fun createProjectFromTemplate(template: ProjectTemplateType, name: String? = null) {
        audioEngine.stop()
        val proj = repo.createFromTemplate(template, name)
        applyProject(proj, recordHistory = false)
        viewModelScope.launch {
            repo.saveProject(proj)
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    savedProjects = repo.listProjects(),
                    projectVersions = repo.listProjectVersions(proj.id),
                    statusBanner = "Created ${proj.name}"
                )
            }
        }
    }

    fun saveCurrentProject() {
        viewModelScope.launch {
            val proj = _uiState.value.project
            repo.saveProject(proj)
            repo.saveProjectVersion(proj, "Manual Save")
            _uiState.update {
                it.copy(
                    savedProjects = repo.listProjects(),
                    projectVersions = repo.listProjectVersions(proj.id),
                    statusBanner = "Project saved + version backup created"
                )
            }
        }
    }

    fun saveVersionBackup(label: String) {
        viewModelScope.launch {
            val proj = _uiState.value.project
            repo.saveProjectVersion(proj, label)
            _uiState.update {
                it.copy(projectVersions = repo.listProjectVersions(proj.id), statusBanner = "Saved version backup '$label'")
            }
        }
    }

    fun restoreVersionBackup(versionId: String) {
        viewModelScope.launch {
            val curId = _uiState.value.project.id
            val restored = repo.restoreProjectVersion(curId, versionId) ?: return@launch
            audioEngine.stop()
            applyProject(restored, recordHistory = true)
            _uiState.update { it.copy(isPlaying = false, statusBanner = "Restored project version backup") }
        }
    }

    fun openProject(id: String) {
        viewModelScope.launch {
            val loaded = repo.loadProject(id) ?: return@launch
            audioEngine.stop()
            applyProject(loaded, recordHistory = false)
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    projectVersions = repo.listProjectVersions(loaded.id),
                    statusBanner = "Opened ${loaded.name}"
                )
            }
        }
    }

    fun renameCurrentProject(newName: String) {
        if (newName.isBlank()) return
        mutateProject { it.copy(name = newName.trim()) }
        saveCurrentProject()
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            repo.duplicateProject(id)
            _uiState.update { it.copy(savedProjects = repo.listProjects(), statusBanner = "Duplicated project") }
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            repo.deleteProject(id)
            _uiState.update { it.copy(savedProjects = repo.listProjects()) }
        }
    }

    fun recoverPreviousSession() {
        val rec = _uiState.value.recoveryPromptProject ?: return
        applyProject(rec, recordHistory = false)
        _uiState.update { it.copy(recoveryPromptProject = null, statusBanner = "Recovered ${rec.name}") }
    }

    fun dismissRecoveryPrompt() = _uiState.update { it.copy(recoveryPromptProject = null) }

    fun exportProjectBundle(uri: Uri) {
        viewModelScope.launch {
            val res = repo.exportProjectBundle(_uiState.value.project, uri)
            showStatus(res.getOrElse { it.message ?: "Export failed" })
        }
    }

    fun importProjectBundle(uri: Uri) {
        viewModelScope.launch {
            val res = repo.importProjectBundle(uri)
            res.onSuccess { proj ->
                audioEngine.stop()
                applyProject(proj, recordHistory = false)
                _uiState.update { it.copy(isPlaying = false, savedProjects = repo.listProjects(), statusBanner = "Imported ${proj.name}") }
            }.onFailure { err ->
                showStatus(err.message ?: "Project import failed")
            }
        }
    }

    fun exportAudio(config: ExportConfig, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(exportProgress = 0.02f) }
            val res = AudioExporter.exportProjectAudio(
                context = getApplication(),
                project = _uiState.value.project,
                config = config,
                outputUri = uri,
                onProgress = { p -> _uiState.update { it.copy(exportProgress = p) } }
            )
            _uiState.update { it.copy(exportProgress = null, statusBanner = res.getOrElse { e -> "Export failed: ${e.message}" }) }
        }
    }

    // --- Workspace Theme, Toolbar, Shortcuts, Fullscreen & Browser Sorting ---
    fun setThemeAccent(accent: StudioThemeAccent) = _uiState.update { it.copy(themeAccent = accent) }
    fun toggleFullscreenMode() = _uiState.update { it.copy(fullscreenMode = !it.fullscreenMode) }
    fun toggleToolbarWorkspaceVisibility(ws: StudioWorkspace) {
        _uiState.update { st ->
            val next = if (ws in st.visibleToolbarWorkspaces && st.visibleToolbarWorkspaces.size > 2) {
                st.visibleToolbarWorkspaces - ws
            } else st.visibleToolbarWorkspaces + ws
            st.copy(visibleToolbarWorkspaces = next)
        }
    }
    fun updateShortcutBinding(action: ShortcutAction, keyLabel: String) {
        _uiState.update { st ->
            st.copy(shortcutConfig = DawShortcutConfig(st.shortcutConfig.bindings + (action to keyLabel)))
        }
    }
    fun setBrowserSortMode(mode: BrowserSortMode) = _uiState.update { it.copy(browserSortMode = mode) }
    fun markSampleUsed(sampleId: String) = _uiState.update { st ->
        st.copy(recentSampleIds = (listOf(sampleId) + st.recentSampleIds).distinct().take(16))
    }

    // --- Creative Generators, Clip Launcher, Punch-In, LFO Automation & Effect A/B ---
    fun generateEuclideanDrumBeat(hits: Int = 5) {
        val pat = activePattern() ?: return
        val steps = pat.stepCount
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else p.copy(
                    drumLanes = p.drumLanes.mapIndexed { idx, l ->
                        val laneHits = when (l.voiceType) {
                            DrumVoiceType.KICK -> hits.coerceIn(2, steps / 2)
                            DrumVoiceType.SNARE, DrumVoiceType.CLAP -> 2
                            DrumVoiceType.CLOSED_HAT -> (hits * 2).coerceIn(4, steps)
                            else -> 3
                        }
                        val pattern = DawEditHelpers.generateEuclideanSteps(laneHits, steps, rotation = idx)
                        l.copy(steps = pattern.mapIndexed { si, on -> DrumStep(active = on, velocity = if (si % 4 == 0) 0.92f else 0.72f) })
                    }
                )
            })
        }
        showStatus("Generated Euclidean drum groove")
    }

    fun generateRandomMelodyForTrack(trackId: String) {
        val st = _uiState.value
        val notes = DawEditHelpers.generateRandomMelody(60 + st.scaleRootMidi, st.pianoScale, bars = 2)
        updateNotesForTrack(trackId) { notes }
        showStatus("Generated ${notes.size}-note ${st.pianoScale.displayName} melody")
    }

    fun generateAutomationLfo(laneId: String, cyclesPerBar: Float = 1f, depth: Float = 0.45f, shape: String = "Sine") {
        val pts = DawEditHelpers.generateAutomationLfoPoints(totalBeats = 16f, cyclesPerBar = cyclesPerBar, depth = depth, shape = shape)
        mutateProject { proj ->
            proj.copy(automationLanes = proj.automationLanes.map { if (it.id == laneId) it.copy(points = pts) else it })
        }
        showStatus("Generated $shape LFO automation curve")
    }

    fun linkTrackParamToAutomation(trackId: String, target: AutomationTarget) {
        val existing = _uiState.value.project.automationLanes.find { it.targetTrackId == trackId && it.target == target }
        if (existing == null) {
            addAutomationLane(trackId, target)
            showStatus("Linked ${target.label} to automation lane")
        } else {
            showStatus("${target.label} automation lane ready")
        }
    }

    fun triggerLiveTrackPattern(trackId: String, patternId: String) {
        val pat = _uiState.value.project.patterns.find { it.id == patternId } ?: return
        mutateProject(recordHistory = false) { proj ->
            val newClip = PlaylistClip(patternId = pat.id, startBeat = 0f, durationBeats = pat.lengthBeats)
            proj.copy(
                songMode = true,
                activePatternId = pat.id,
                tracks = proj.tracks.map { t ->
                    if (t.id != trackId) t else t.copy(playlistClips = listOf(newClip))
                }
            )
        }
        _uiState.update { st ->
            st.copy(clipLauncherActivePatternByTrack = st.clipLauncherActivePatternByTrack + (trackId to patternId))
        }
        if (!_uiState.value.isPlaying) togglePlayPause()
    }

    fun triggerLiveScene(patternIndex: Int) {
        val pat = _uiState.value.project.patterns.getOrNull(patternIndex) ?: return
        mutateProject(recordHistory = false) { proj ->
            proj.copy(
                songMode = true,
                activePatternId = pat.id,
                tracks = proj.tracks.map { t ->
                    t.copy(playlistClips = listOf(PlaylistClip(patternId = pat.id, startBeat = 0f, durationBeats = pat.lengthBeats)))
                }
            )
        }
        _uiState.update { st ->
            st.copy(clipLauncherActivePatternByTrack = st.project.tracks.associate { it.id to pat.id })
        }
        if (!_uiState.value.isPlaying) togglePlayPause()
        showStatus("Launched Scene ${patternIndex + 1} (${pat.name})")
    }

    fun setPunchInConfig(enabled: Boolean? = null, startBeat: Float? = null, endBeat: Float? = null) {
        mutateProject(recordHistory = false) { p ->
            val s = (startBeat ?: p.punchInBeat).coerceAtLeast(0f)
            val e = (endBeat ?: p.punchOutBeat).coerceAtLeast(s + 1f)
            p.copy(punchInEnabled = enabled ?: p.punchInEnabled, punchInBeat = s, punchOutBeat = e)
        }
    }

    fun toggleEffectAbSlot(channelId: String, slotId: String) {
        updateChannel(channelId) { ch ->
            ch.copy(effects = ch.effects.map { e ->
                if (e.id != slotId) e else {
                    val slotB = e.abSlotBParams ?: e.params
                    e.copy(
                        params = slotB,
                        abSlotBParams = e.params,
                        usingSlotB = !e.usingSlotB
                    )
                }
            })
        }
    }

    fun copyEffectSlotAToB(channelId: String, slotId: String) {
        updateChannel(channelId) { ch ->
            ch.copy(effects = ch.effects.map { e ->
                if (e.id != slotId) e else e.copy(abSlotBParams = e.params.toMap())
            })
        }
        showStatus("Stored current FX state in compare slot")
    }

    fun loadReferenceTrackUri(uri: Uri, nameHint: String = "Reference Mix") {
        viewModelScope.launch {
            val decoded = runCatching { AudioCodecUtil.decodeUriToMonoFloat(getApplication(), uri, audioEngine.sampleRate) }.getOrNull()
            if (decoded == null || decoded.samplesMono.isEmpty()) {
                showStatus("Could not decode reference track")
                return@launch
            }
            audioEngine.loadReferenceTrack(decoded.samplesMono)
            _uiState.update { it.copy(referenceTrackName = nameHint, statusBanner = "Loaded reference track '$nameHint'") }
        }
    }

    fun toggleReferenceAudition() {
        val next = !_uiState.value.isAuditioningReference
        audioEngine.setReferenceAudition(next)
        _uiState.update { it.copy(isAuditioningReference = next) }
    }

    fun saveProjectAsCopy(newName: String) {
        val cleanName = newName.trim().ifBlank { "${_uiState.value.project.name} Copy" }
        val copy = _uiState.value.project.copy(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            updatedAtMillis = System.currentTimeMillis()
        )
        applyProject(copy, recordHistory = false)
        viewModelScope.launch {
            repo.saveProject(copy)
            repo.saveProjectVersion(copy, "Save As Copy")
            _uiState.update {
                it.copy(
                    savedProjects = repo.listProjects(),
                    projectVersions = repo.listProjectVersions(copy.id),
                    statusBanner = "Saved new copy '$cleanName'"
                )
            }
        }
    }

    // --- AI Producer Assistant (Firebase AI Logic) ---
    fun sendAiProducerPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || _uiState.value.aiBusy) return
        val userMsg = AiChatMessage(isUser = true, text = trimmed)
        _uiState.update {
            it.copy(
                aiChatMessages = it.aiChatMessages + userMsg,
                aiBusy = true,
                aiStreamingText = "",
                aiError = null
            )
        }
        viewModelScope.launch {
            val st = _uiState.value
            val ctxJson = DawAiProducerDelegate.buildProjectContextJson(
                st.project, st.selectedTrackId, st.pianoScale, st.scaleRootMidi
            )
            val result = DawAiService.askMusicProducer(trimmed, ctxJson) { partial ->
                _uiState.update { it.copy(aiStreamingText = partial) }
            }
            result.onSuccess { resp ->
                var badges = emptyList<String>()
                if (resp.actions.isNotEmpty()) {
                    val exec = DawAiProducerDelegate.executeActions(
                        _uiState.value.project, _uiState.value.selectedTrackId, resp.actions
                    )
                    applyProject(exec.project, recordHistory = true)
                    if (exec.updatedScale != null || exec.updatedRootMidi != null) {
                        setScale(exec.updatedScale ?: _uiState.value.pianoScale, exec.updatedRootMidi)
                    }
                    badges = exec.badges
                }
                val aiMsg = AiChatMessage(isUser = false, text = resp.reply, executedBadges = badges)
                _uiState.update {
                    it.copy(
                        aiChatMessages = it.aiChatMessages + aiMsg,
                        aiBusy = false,
                        aiStreamingText = "",
                        statusBanner = if (badges.isNotEmpty()) "AI executed ${badges.size} DAW actions" else it.statusBanner
                    )
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "AI Producer request failed."
                _uiState.update {
                    it.copy(
                        aiChatMessages = it.aiChatMessages + AiChatMessage(isUser = false, text = msg, isError = true),
                        aiBusy = false,
                        aiStreamingText = "",
                        aiError = msg
                    )
                }
            }
        }
    }

    // --- Stem Separation & Audio Intelligence ---
    fun setStemMode(mode: StemSeparationMode) = _uiState.update { it.copy(stemMode = mode) }
    fun setStemRemoteConfig(useRemote: Boolean, url: String) =
        _uiState.update { it.copy(useRemoteDemucs = useRemote, stemRemoteUrl = url) }

    fun separateStemsFromUri(uri: Uri, nameHint: String = "audio") {
        stemJob?.cancel()
        stemJob = viewModelScope.launch {
            _uiState.update { it.copy(stemProgress = 0.03f, stemProgressLabel = "Decoding stereo audio...", stemError = null) }
            try {
                val decoded = AudioCodecUtil.decodeUriToStereoFloat(getApplication(), uri, audioEngine.sampleRate)
                runStemSeparation(decoded.left, decoded.right, decoded.sampleRate, nameHint)
            } catch (e: CancellationException) {
                _uiState.update { it.copy(stemProgress = null, stemProgressLabel = "Cancelled") }
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(stemProgress = null, stemError = e.localizedMessage ?: "Stem separation failed") }
            }
        }
    }

    fun separateStemsFromClip(clip: AudioClip) {
        stemJob?.cancel()
        stemJob = viewModelScope.launch {
            _uiState.update { it.copy(stemProgress = 0.05f, stemProgressLabel = "Loading clip WAV...", stemError = null) }
            try {
                val f = File(clip.filePath)
                val stereo = AudioCodecUtil.loadWavFileStereo(f, audioEngine.sampleRate)
                val left = stereo?.left ?: audioEngine.getCachedAudioPcm(clip.filePath)
                    ?: error("Audio clip buffer not found")
                runStemSeparation(left, stereo?.right, audioEngine.sampleRate, clip.name)
            } catch (e: CancellationException) {
                _uiState.update { it.copy(stemProgress = null, stemProgressLabel = "Cancelled") }
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(stemProgress = null, stemError = e.localizedMessage ?: "Stem separation failed") }
            }
        }
    }

    private suspend fun runStemSeparation(left: FloatArray, right: FloatArray?, sr: Int, baseName: String) {
        val st = _uiState.value
        val outDir = File(repo.getAudioStorageDir(st.project.id), "stems")
        val report = if (st.useRemoteDemucs && st.stemRemoteUrl.isNotBlank()) {
            val tmpWav = File(outDir, "upload_${System.currentTimeMillis()}.wav")
            AudioCodecUtil.writeMonoWav(tmpWav, left, sr)
            RemoteStemClient.separateViaExternalDemucsServer(st.stemRemoteUrl, tmpWav, st.stemMode, sr, outDir) { p, lbl ->
                _uiState.update { it.copy(stemProgress = p, stemProgressLabel = lbl) }
            }
        } else {
            StemSeparator.separatePcm(left, right, sr, st.stemMode, outDir, baseName.replace(" ", "_")) { p, lbl ->
                _uiState.update { it.copy(stemProgress = p, stemProgressLabel = lbl) }
            }
        }
        report.stems.forEach { stem ->
            stem.outputFile?.let { f -> audioEngine.registerAudioClipPcm(f.absolutePath, stem.samplesMono) }
        }
        _uiState.update {
            it.copy(stemProgress = null, stemProgressLabel = "", stemReport = report, statusBanner = "Separated ${report.stems.size} stems")
        }
    }

    fun cancelStemSeparation() {
        stemJob?.cancel()
        stemJob = null
        _uiState.update { it.copy(stemProgress = null, stemProgressLabel = "", statusBanner = "Stem separation cancelled") }
    }

    fun importAllStemsAsTracks() {
        val report = _uiState.value.stemReport ?: return
        val proj = _uiState.value.project
        val sr = report.sampleRate.coerceAtLeast(22050)
        val bpm = proj.bpm
        val newTracks = ArrayList<StudioTrack>()
        val newMixers = HashMap(proj.mixerChannels)
        report.stems.forEachIndexed { idx, stem ->
            val file = stem.outputFile ?: File(repo.getAudioStorageDir(proj.id), "stem_${idx}_${System.currentTimeMillis()}.wav").also {
                AudioCodecUtil.writeMonoWav(it, stem.samplesMono, sr)
            }
            audioEngine.registerAudioClipPcm(file.absolutePath, stem.samplesMono)
            val durSec = stem.samplesMono.size.toFloat() / sr
            val trId = UUID.randomUUID().toString()
            val clip = AudioClip(
                name = stem.stemName,
                filePath = file.absolutePath,
                startBeat = 0f,
                durationBeats = max(1f, durSec * (bpm / 60f)),
                trimStartSec = 0f,
                trimEndSec = durSec,
                sourceDurationSec = durSec,
                waveformPeaks = stem.peaks
            )
            newTracks.add(
                StudioTrack(
                    id = trId,
                    name = "Stem: ${stem.stemName}",
                    type = TrackType.AUDIO,
                    colorIndex = (proj.tracks.size + idx) % 8,
                    groupName = "Stems",
                    audioClips = listOf(clip)
                )
            )
            newMixers[trId] = MixerChannel(
                id = trId,
                name = stem.stemName,
                insertNumber = proj.tracks.size + idx + 1,
                groupTag = "Stems"
            )
        }
        mutateProject { p ->
            syncActiveArrangement(p.copy(tracks = p.tracks + newTracks, mixerChannels = newMixers, songMode = true))
        }
        showStatus("Imported ${newTracks.size} stem tracks to Playlist & Mixer")
    }

    fun exportStemWav(stem: SeparatedStemResult, destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = stem.outputFile
            if (file != null && file.exists()) {
                getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
                showStatus("Exported ${stem.stemName} WAV")
            }
        }
    }

    fun analyzeAudioIntelFromUri(uri: Uri, nameHint: String = "Imported Audio") {
        viewModelScope.launch {
            _uiState.update { it.copy(audioIntelBusy = true, audioIntelError = null) }
            try {
                val decoded = AudioCodecUtil.decodeUriToMonoFloat(getApplication(), uri, audioEngine.sampleRate)
                runAudioIntelPipeline(decoded.samplesMono, decoded.sampleRate, nameHint)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(audioIntelBusy = false, audioIntelError = e.localizedMessage ?: "Analysis failed") }
            }
        }
    }

    fun analyzeAudioIntelFromClip(clip: AudioClip) {
        viewModelScope.launch {
            _uiState.update { it.copy(audioIntelBusy = true, audioIntelError = null) }
            audioEngine.ensureAudioClipLoaded(clip.filePath)
            val pcm = audioEngine.getCachedAudioPcm(clip.filePath)
            if (pcm == null) {
                _uiState.update { it.copy(audioIntelBusy = false, audioIntelError = "Clip PCM unavailable") }
                return@launch
            }
            runAudioIntelPipeline(pcm, audioEngine.sampleRate, clip.name)
        }
    }

    private suspend fun runAudioIntelPipeline(pcm: FloatArray, sr: Int, fileName: String) {
        val local = AudioIntelligence.analyzeLocalAudio(pcm, sr)
        _uiState.update { it.copy(audioIntelLocalReport = local) }

        // Trim snippet to <= 30s @ 22050Hz mono WAV so inline payload stays well under 2MB for Gemini
        val maxSamples = min(pcm.size, sr * 30)
        val clipped = if (pcm.size > maxSamples) pcm.copyOfRange(0, maxSamples) else pcm
        val resampled = AudioCodecUtil.resampleLinear(clipped, sr, 22050)
        val tmpWav = File.createTempFile("intel_", ".wav", getApplication<Application>().cacheDir)
        try {
            AudioCodecUtil.writeMonoWav(tmpWav, resampled, 22050)
            val bytes = tmpWav.readBytes()
            val aiRes = DawAiService.analyzeAudioMultimodal(bytes, fileName, resampled.size / 22050f)
            aiRes.onSuccess { res ->
                _uiState.update { it.copy(audioIntelBusy = false, audioIntelAiResult = res) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        audioIntelBusy = false,
                        audioIntelError = "Gemini AI insight unavailable (${err.localizedMessage}); showing local DSP report."
                    )
                }
            }
        } finally {
            tmpWav.delete()
        }
    }

    fun importAiTranscribedMidi(notes: List<AiNoteSpec>, label: String = "Transcribed Audio") {
        if (notes.isEmpty()) return
        val converted = notes.map {
            PianoNote(
                pitch = it.pitch.coerceIn(21, 108),
                startBeat = it.startBeat.coerceAtLeast(0f),
                durationBeats = it.durationBeats.coerceIn(0.125f, 16f),
                velocity = it.velocity.coerceIn(0.1f, 1f)
            )
        }
        val target = _uiState.value.project.tracks.find { it.id == _uiState.value.selectedTrackId && it.type == TrackType.INSTRUMENT }
            ?: _uiState.value.project.tracks.find { it.type == TrackType.INSTRUMENT }
        if (target != null) {
            updateNotesForTrack(target.id) { converted }
            setWorkspace(StudioWorkspace.PIANO_ROLL)
            showStatus("Imported ${converted.size} transcribed MIDI notes into ${target.name}")
        }
    }
}
