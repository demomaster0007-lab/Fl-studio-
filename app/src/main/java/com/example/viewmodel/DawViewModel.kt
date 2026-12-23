package com.example.viewmodel

import android.app.Application
import android.media.MediaRecorder
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioCodecUtil
import com.example.audio.AudioEngine
import com.example.audio.AudioExporter
import com.example.audio.AudioRecorderEngine
import com.example.audio.ExportConfig
import com.example.audio.MeterReading
import com.example.data.ProjectRepository
import com.example.midi.MidiDeviceDescriptor
import com.example.midi.MidiEventLog
import com.example.midi.MidiFileCodec
import com.example.midi.MidiSystemManager
import com.example.model.ArpMode
import com.example.model.AudioClip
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
import com.example.model.SampleLibraryItem
import com.example.model.SongMarker
import com.example.model.StudioTrack
import com.example.model.SynthConfig
import com.example.model.TrackType
import com.example.model.defaultDrumLanes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DawUiState(
    val project: DawProject = DawProject(),
    val selectedTrackId: String = "",
    val selectedMixerChannelId: String = "master",
    val activeWorkspace: StudioWorkspace = StudioWorkspace.SEQUENCER,
    val secondaryWorkspace: StudioWorkspace = StudioWorkspace.MIXER,
    val splitScreenEnabled: Boolean = false,
    val splitRatio: Float = 0.52f,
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
    val snapGrid: SnapGrid = SnapGrid.SIXTEENTH,
    val pianoScale: MusicalScale = MusicalScale.NATURAL_MINOR,
    val scaleRootMidi: Int = 0, // 0=C .. 11=B
    val timelineZoom: Float = 1.0f,
    val selectedNoteIds: Set<String> = emptySet(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val savedProjects: List<ProjectSummary> = emptyList(),
    val customSynthPresets: List<SynthConfig> = emptyList(),
    val builtInSynthPresets: List<SynthConfig> = emptyList(),
    val sampleLibrary: List<SampleLibraryItem> = emptyList(),
    val midiLearnTarget: Triple<String, String, String>? = null, // trackId, paramType, label
    val exportProgress: Float? = null,
    val statusBanner: String? = null,
    val recoveryPromptProject: DawProject? = null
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
    val channelMeters: StateFlow<Map<String, MeterReading>> = audioEngine.channelMeters
    val masterMeter: StateFlow<MeterReading> = audioEngine.masterMeter
    val spectrumBars: StateFlow<FloatArray> = audioEngine.spectrumBars
    val oscilloscope: StateFlow<FloatArray> = audioEngine.oscilloscope
    val inputLevel: StateFlow<Float> = recorderEngine.inputLevel
    val liveRecWaveform: StateFlow<List<Float>> = recorderEngine.liveWaveform
    val midiDevices: StateFlow<List<MidiDeviceDescriptor>> = midiManager.devices
    val midiLogs: StateFlow<List<MidiEventLog>> = midiManager.eventLogs

    private val undoStack = ArrayDeque<DawProject>()
    private val redoStack = ArrayDeque<DawProject>()
    private val tapTimestamps = ArrayList<Long>()
    private val activeMidiRecStarts = HashMap<Int, Pair<Float, Float>>() // pitch -> (startBeat, vel)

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
            _uiState.update {
                it.copy(
                    savedProjects = list,
                    builtInSynthPresets = repo.getBuiltInSynthPresets(),
                    customSynthPresets = repo.loadCustomSynthPresets(),
                    sampleLibrary = repo.getBuiltInSampleLibrary() + repo.loadCustomSamples(),
                    recoveryPromptProject = if (recovery != null && recovery.id != initialProject.id) recovery else null
                )
            }
        }

        // Auto-save recovery snapshot every 25 seconds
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

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun showStatus(msg: String) {
        _uiState.update { it.copy(statusBanner = msg) }
    }

    // --- Workspace & Layout ---
    fun setWorkspace(ws: StudioWorkspace) {
        _uiState.update { it.copy(activeWorkspace = ws) }
    }

    fun setSecondaryWorkspace(ws: StudioWorkspace) {
        _uiState.update { it.copy(secondaryWorkspace = ws) }
    }

    fun toggleSplitScreen() {
        _uiState.update { it.copy(splitScreenEnabled = !it.splitScreenEnabled) }
    }

    fun updateSplitRatio(delta: Float) {
        _uiState.update { it.copy(splitRatio = (it.splitRatio + delta).coerceIn(0.28f, 0.72f)) }
    }

    fun togglePianoDrawer() {
        _uiState.update { it.copy(pianoDrawerOpen = !it.pianoDrawerOpen) }
    }

    fun shiftPianoOctave(delta: Int) {
        _uiState.update { it.copy(pianoOctave = (it.pianoOctave + delta).coerceIn(1, 6)) }
    }

    fun toggleSustainPedal() {
        val next = !_uiState.value.sustainPedal
        _uiState.update { it.copy(sustainPedal = next) }
        if (!next) {
            selectedTrack()?.let { audioEngine.releaseSustain(it.id) }
        }
    }

    fun selectTrack(trackId: String) {
        _uiState.update { it.copy(selectedTrackId = trackId, selectedMixerChannelId = trackId) }
    }

    fun selectMixerChannel(channelId: String) {
        _uiState.update { it.copy(selectedMixerChannelId = channelId) }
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
        if (_uiState.value.isRecordingAudio) {
            stopVocalRecording()
        }
        audioEngine.stop()
        _uiState.update { it.copy(isPlaying = false) }
    }

    fun seekToBeat(beat: Float) {
        audioEngine.seekToBeat(beat)
    }

    fun toggleRecordArmed() {
        _uiState.update { it.copy(isRecordingArmed = !it.isRecordingArmed) }
    }

    fun toggleLoop() {
        mutateProject(recordHistory = false) { it.copy(loopEnabled = !it.loopEnabled) }
    }

    fun setLoopRegion(startBeat: Float, endBeat: Float) {
        mutateProject { it.copy(loopStartBeat = startBeat.coerceAtLeast(0f), loopEndBeat = max(startBeat + 1f, endBeat)) }
    }

    fun toggleMetronome() {
        mutateProject(recordHistory = false) { it.copy(metronomeEnabled = !it.metronomeEnabled) }
    }

    fun toggleSongMode() {
        mutateProject(recordHistory = false) { it.copy(songMode = !it.songMode) }
    }

    fun setBpm(bpm: Float) {
        mutateProject(recordHistory = false) { it.copy(bpm = bpm.coerceIn(40f, 240f)) }
    }

    fun tapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimestamps.isNotEmpty() && now - tapTimestamps.last() > 2200) {
            tapTimestamps.clear()
        }
        tapTimestamps.add(now)
        if (tapTimestamps.size > 6) tapTimestamps.removeAt(0)
        if (tapTimestamps.size >= 2) {
            val intervals = (1 until tapTimestamps.size).map { tapTimestamps[it] - tapTimestamps[it - 1] }
            val avgMs = intervals.average()
            if (avgMs > 200.0) {
                val bpm = (60_000.0 / avgMs).toFloat().coerceIn(40f, 240f)
                setBpm((bpm * 10f).roundToInt() / 10f)
            }
        }
    }

    fun setTimeSignature(num: Int, den: Int) {
        mutateProject { it.copy(timeSigNumerator = num.coerceIn(2, 12), timeSigDenominator = den) }
    }

    // --- Live Piano / Pad Performance ---
    fun liveNoteOn(midiPitch: Int, velocity: Float = 0.88f) {
        val track = selectedTrack() ?: return
        audioEngine.triggerLiveNoteOn(track, midiPitch, velocity)
        midiManager.sendMidiNoteOut(0, midiPitch, (velocity * 127).toInt(), true)
        if (_uiState.value.isRecordingArmed && _uiState.value.isPlaying) {
            activeMidiRecStarts[midiPitch] = playheadBeat.value to velocity
        }
    }

    fun liveNoteOff(midiPitch: Int) {
        val track = selectedTrack() ?: return
        audioEngine.triggerLiveNoteOff(track.id, midiPitch, _uiState.value.sustainPedal)
        midiManager.sendMidiNoteOut(0, midiPitch, 0, false)
        val startInfo = activeMidiRecStarts.remove(midiPitch)
        if (startInfo != null && _uiState.value.isRecordingArmed) {
            val dur = max(0.125f, playheadBeat.value - startInfo.first)
            addNoteToActivePattern(track.id, midiPitch, startInfo.first, dur, startInfo.second)
        }
    }

    // --- Step Sequencer ---
    fun selectPattern(patternId: String) {
        mutateProject(recordHistory = false) { it.copy(activePatternId = patternId) }
    }

    fun setPatternStepCount(stepCount: Int) {
        val pat = activePattern() ?: return
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { p ->
                if (p.id != pat.id) p else {
                    val resized = p.drumLanes.map { lane ->
                        val nextSteps = List(stepCount) { i -> lane.steps.getOrElse(i) { DrumStep() } }
                        lane.copy(steps = nextSteps)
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
                                    val drumTrack = proj.tracks.find { it.type == TrackType.DRUMS }
                                    if (drumTrack != null) {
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
        mutateProject { proj ->
            proj.copy(patterns = proj.patterns.map { if (it.id == pat.id) it.copy(kitType = kit) else it })
        }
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
                    drumLanes = p.drumLanes.map { l ->
                        if (l.id != laneId) l else l.copy(customSamplePath = key, customName = sample.name)
                    }
                )
            })
        }
        showStatus("Loaded ${sample.name} into drum lane")
    }

    fun createNewPattern() {
        val nextNum = _uiState.value.project.patterns.size + 1
        val newPat = Pattern(
            name = "Pattern $nextNum",
            stepCount = 16,
            drumLanes = defaultDrumLanes(16)
        )
        mutateProject { it.copy(patterns = it.patterns + newPat, activePatternId = newPat.id) }
    }

    fun duplicateActivePattern() {
        val pat = activePattern() ?: return
        val copy = pat.copy(
            id = UUID.randomUUID().toString(),
            name = "${pat.name} Copy"
        )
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

    // --- Piano Roll ---
    fun setSnapGrid(grid: SnapGrid) { _uiState.update { it.copy(snapGrid = grid) } }
    fun setScale(scale: MusicalScale, rootMidi: Int? = null) {
        _uiState.update { it.copy(pianoScale = scale, scaleRootMidi = rootMidi ?: it.scaleRootMidi) }
    }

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
            velocity = velocity.coerceIn(0.05f, 1f)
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

    fun toggleSelectNote(noteId: String) {
        _uiState.update { st ->
            val next = if (noteId in st.selectedNoteIds) st.selectedNoteIds - noteId else st.selectedNoteIds + noteId
            st.copy(selectedNoteIds = next)
        }
    }

    fun clearNoteSelection() {
        _uiState.update { it.copy(selectedNoteIds = emptySet()) }
    }

    fun deleteSelectedOrLastNotes(trackId: String) {
        val selected = _uiState.value.selectedNoteIds
        updateNotesForTrack(trackId) { list ->
            if (selected.isNotEmpty()) list.filterNot { it.id in selected } else list.dropLast(1)
        }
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
        val source = if (_uiState.value.selectedNoteIds.isNotEmpty()) {
            current.filter { it.id in _uiState.value.selectedNoteIds }
        } else current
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

    // --- Tracks, Playlist, Audio Clips ---
    fun addTrack(type: TrackType, instrument: InstrumentType = InstrumentType.SYNTHESIZER) {
        val newId = UUID.randomUUID().toString()
        val idx = _uiState.value.project.tracks.size
        val trackName = when (type) {
            TrackType.DRUMS -> "Drum Kit ${idx + 1}"
            TrackType.AUDIO -> "Audio Track ${idx + 1}"
            TrackType.INSTRUMENT -> instrument.displayName
        }
        val track = StudioTrack(
            id = newId,
            name = trackName,
            type = type,
            colorIndex = idx % 8,
            instrument = instrument
        )
        val mixer = MixerChannel(id = newId, name = trackName)
        mutateProject { proj ->
            proj.copy(
                tracks = proj.tracks + track,
                mixerChannels = proj.mixerChannels + (newId to mixer)
            )
        }
        selectTrack(newId)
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
            proj.copy(
                tracks = proj.tracks + copy,
                mixerChannels = proj.mixerChannels + (newId to srcMixer.copy(id = newId, name = copy.name))
            )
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

    fun addPlaylistClip(trackId: String, patternId: String, startBeat: Float, durationBeats: Float) {
        val clip = PlaylistClip(patternId = patternId, startBeat = startBeat.coerceAtLeast(0f), durationBeats = durationBeats.coerceAtLeast(1f))
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(playlistClips = t.playlistClips + clip)
            })
        }
    }

    fun removePlaylistClip(trackId: String, clipId: String) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(playlistClips = t.playlistClips.filterNot { it.id == clipId })
            })
        }
    }

    fun movePlaylistClip(trackId: String, clipId: String, deltaBeats: Float) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(
                    playlistClips = t.playlistClips.map { c ->
                        if (c.id != clipId) c else c.copy(startBeat = (c.startBeat + deltaBeats).coerceAtLeast(0f))
                    }
                )
            })
        }
    }

    fun setTimelineZoom(zoom: Float) {
        _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.5f, 3.0f)) }
    }

    fun addMarker(name: String, beat: Float) {
        val marker = SongMarker(name = name, beat = beat.coerceAtLeast(0f), colorIndex = _uiState.value.project.markers.size % 8)
        mutateProject { it.copy(markers = (it.markers + marker).sortedBy { m -> m.beat }) }
    }

    fun removeMarker(markerId: String) {
        mutateProject { it.copy(markers = it.markers.filterNot { m -> m.id == markerId }) }
    }

    // --- Audio Clips Editing ---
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
                val item = SampleLibraryItem(
                    id = UUID.randomUUID().toString(),
                    name = "User Sample (${String.format("%.1fs", decoded.durationSec)})",
                    category = "Imported",
                    filePath = destFile.absolutePath
                )
                repo.saveCustomSample(item)
                _uiState.update { it.copy(sampleLibrary = repo.getBuiltInSampleLibrary() + repo.loadCustomSamples()) }
                showStatus("Imported sample to Sound Library")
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
                    proj.copy(tracks = proj.tracks.map { t ->
                        if (t.id != track.id) t else t.copy(type = TrackType.AUDIO, audioClips = t.audioClips + clip)
                    })
                }
                showStatus("Imported audio clip (${String.format("%.1fs", decoded.durationSec)})")
            }
        }
    }

    fun updateAudioClip(trackId: String, clipId: String, transform: (AudioClip) -> AudioClip) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.map { c ->
                    if (c.id != clipId) c else transform(c)
                })
            })
        }
    }

    fun splitAudioClipAtPlayhead(trackId: String, clipId: String) {
        val beat = playheadBeat.value
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val clip = track.audioClips.find { it.id == clipId } ?: return
        val splitPoint = if (beat > clip.startBeat + 0.25f && beat < clip.startBeat + clip.durationBeats - 0.25f) {
            beat
        } else {
            clip.startBeat + clip.durationBeats * 0.5f
        }
        val firstDur = splitPoint - clip.startBeat
        val secondDur = clip.durationBeats - firstDur
        val secPerBeat = 60f / _uiState.value.project.bpm
        val splitTrimSec = clip.trimStartSec + firstDur * secPerBeat

        val c1 = clip.copy(durationBeats = firstDur, trimEndSec = splitTrimSec)
        val c2 = clip.copy(
            id = UUID.randomUUID().toString(),
            name = "${clip.name} B",
            startBeat = splitPoint,
            durationBeats = secondDur,
            trimStartSec = splitTrimSec
        )
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.filterNot { it.id == clipId } + c1 + c2)
            })
        }
    }

    fun duplicateAudioClip(trackId: String, clipId: String) {
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        val clip = track.audioClips.find { it.id == clipId } ?: return
        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            name = "${clip.name} Copy",
            startBeat = clip.startBeat + clip.durationBeats
        )
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips + copy)
            })
        }
    }

    fun mergeTrackAudioClips(trackId: String) {
        val track = _uiState.value.project.tracks.find { it.id == trackId } ?: return
        if (track.audioClips.size < 2) return
        val sorted = track.audioClips.sortedBy { it.startBeat }
        val first = sorted.first()
        val lastEnd = sorted.maxOf { it.startBeat + it.durationBeats }
        val merged = first.copy(
            name = "${first.name} Merged",
            durationBeats = lastEnd - first.startBeat,
            loopEnabled = false
        )
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = listOf(merged))
            })
        }
        showStatus("Merged ${sorted.size} audio clips")
    }

    fun deleteAudioClip(trackId: String, clipId: String) {
        mutateProject { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id != trackId) t else t.copy(audioClips = t.audioClips.filterNot { it.id == clipId })
            })
        }
    }

    // --- Automation ---
    fun addAutomationLane(trackId: String, target: AutomationTarget) {
        val lane = AutomationLane(targetTrackId = trackId, target = target)
        mutateProject { it.copy(automationLanes = it.automationLanes + lane) }
    }

    fun toggleAutomationLane(laneId: String) {
        mutateProject { proj ->
            proj.copy(automationLanes = proj.automationLanes.map {
                if (it.id == laneId) it.copy(enabled = !it.enabled) else it
            })
        }
    }

    fun deleteAutomationLane(laneId: String) {
        mutateProject { proj -> proj.copy(automationLanes = proj.automationLanes.filterNot { it.id == laneId }) }
    }

    fun upsertAutomationPoint(laneId: String, beat: Float, value: Float, curveTension: Float = 0f) {
        mutateProject { proj ->
            proj.copy(automationLanes = proj.automationLanes.map { lane ->
                if (lane.id != laneId) lane else {
                    val clean = lane.points.filterNot { kotlin.math.abs(it.beat - beat) < 0.25f }
                    val pt = AutomationPoint(beat = beat.coerceAtLeast(0f), value = value.coerceIn(0f, 1f), curveTension = curveTension)
                    lane.copy(points = (clean + pt).sortedBy { it.beat })
                }
            })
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

    // --- Mixer & DSP Effects ---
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

    fun setChannelVolume(channelId: String, vol: Float) = updateChannel(channelId) { it.copy(volume = vol.coerceIn(0f, 1.25f)) }
    fun setChannelPan(channelId: String, pan: Float) = updateChannel(channelId) { it.copy(pan = pan.coerceIn(-1f, 1f)) }
    fun setChannelWidth(channelId: String, width: Float) = updateChannel(channelId) { it.copy(stereoWidth = width.coerceIn(0f, 2f)) }
    fun setChannelSends(channelId: String, sendA: Float? = null, sendB: Float? = null) =
        updateChannel(channelId) { it.copy(sendA = sendA ?: it.sendA, sendB = sendB ?: it.sendB) }
    fun setChannelRoute(channelId: String, route: BusRoute) = updateChannel(channelId) { it.copy(route = route) }
    fun toggleChannelMute(channelId: String) = updateChannel(channelId) { it.copy(muted = !it.muted) }
    fun toggleChannelSolo(channelId: String) = updateChannel(channelId) { it.copy(solo = !it.solo) }

    fun addEffectToChannel(channelId: String, type: EffectType) {
        updateChannel(channelId) { it.copy(effects = it.effects + EffectSlot(type = type)) }
    }

    fun removeEffectFromChannel(channelId: String, slotId: String) {
        updateChannel(channelId) { it.copy(effects = it.effects.filterNot { e -> e.id == slotId }) }
    }

    fun toggleEffectEnabled(channelId: String, slotId: String) {
        updateChannel(channelId) { ch ->
            ch.copy(effects = ch.effects.map { e -> if (e.id == slotId) e.copy(enabled = !e.enabled) else e })
        }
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
                p.copy(tracks = p.tracks.map { t ->
                    if (t.id != targetTrack.id) t else t.copy(type = TrackType.AUDIO, audioClips = t.audioClips + clip)
                })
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
    fun startMidiLearn(trackId: String, paramType: String, label: String) {
        _uiState.update { it.copy(midiLearnTarget = Triple(trackId, paramType, label), statusBanner = "Move a hardware MIDI knob for $label...") }
    }

    fun cancelMidiLearn() {
        _uiState.update { it.copy(midiLearnTarget = null) }
    }

    fun removeMidiMapping(mappingId: String) {
        mutateProject { it.copy(midiMappings = it.midiMappings.filterNot { m -> m.id == mappingId }) }
    }

    // --- Project Management & Export ---
    fun createProjectFromTemplate(template: ProjectTemplateType, name: String? = null) {
        audioEngine.stop()
        val proj = repo.createFromTemplate(template, name)
        applyProject(proj, recordHistory = false)
        viewModelScope.launch {
            repo.saveProject(proj)
            _uiState.update { it.copy(isPlaying = false, savedProjects = repo.listProjects(), statusBanner = "Created ${proj.name}") }
        }
    }

    fun saveCurrentProject() {
        viewModelScope.launch {
            repo.saveProject(_uiState.value.project)
            _uiState.update { it.copy(savedProjects = repo.listProjects(), statusBanner = "Project saved") }
        }
    }

    fun openProject(id: String) {
        viewModelScope.launch {
            val loaded = repo.loadProject(id) ?: return@launch
            audioEngine.stop()
            applyProject(loaded, recordHistory = false)
            _uiState.update { it.copy(isPlaying = false, statusBanner = "Opened ${loaded.name}") }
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

    fun dismissRecoveryPrompt() {
        _uiState.update { it.copy(recoveryPromptProject = null) }
    }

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
}
