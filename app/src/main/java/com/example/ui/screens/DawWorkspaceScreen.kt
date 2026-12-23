package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.LivePerformancePianoDrawer
import com.example.ui.components.StereoPeakMeter
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.StudioWorkspace
import kotlinx.coroutines.delay

@Composable
fun DawWorkspaceScreen(viewModel: DawViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playheadBeat by viewModel.playheadBeat.collectAsStateWithLifecycle()
    val activeStep by viewModel.activeStep.collectAsStateWithLifecycle()
    val channelMeters by viewModel.channelMeters.collectAsStateWithLifecycle()
    val masterMeter by viewModel.masterMeter.collectAsStateWithLifecycle()
    val spectrum by viewModel.spectrumBars.collectAsStateWithLifecycle()
    val oscilloscope by viewModel.oscilloscope.collectAsStateWithLifecycle()
    val inputLevel by viewModel.inputLevel.collectAsStateWithLifecycle()
    val liveRecWaveform by viewModel.liveRecWaveform.collectAsStateWithLifecycle()
    val midiDevices by viewModel.midiDevices.collectAsStateWithLifecycle()
    val midiLogs by viewModel.midiLogs.collectAsStateWithLifecycle()

    var projectDialogOpen by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var tempoDialogOpen by remember { mutableStateOf(false) }
    var secondPaneMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2800)
            viewModel.clearStatusBanner()
        }
    }

    val selectedTrack = state.project.tracks.find { it.id == state.selectedTrackId }
        ?: state.project.tracks.firstOrNull()

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 720.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // Top Studio Transport & Toolbar (respects status bar / notch)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPanel)
                        .statusBarsPadding()
                        .border(0.5.dp, StudioBorder)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Row 1: Project, History, Multi-Window, Piano Drawer, Export
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { projectDialogOpen = true }, modifier = Modifier.testTag("top_project_btn")) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Projects & Templates", tint = StudioAmber)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { projectDialogOpen = true }
                        ) {
                            Text(
                                text = state.project.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.project.songMode) "Song Mode • ${state.project.tracks.size} Tracks" else "Pattern Mode • ${selectedTrack?.instrument?.displayName ?: "Studio"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1
                            )
                        }

                        IconButton(onClick = { viewModel.saveCurrentProject() }, modifier = Modifier.testTag("top_save_btn")) {
                            Icon(Icons.Default.Save, contentDescription = "Save Project", tint = StudioEmerald)
                        }
                        IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo, modifier = Modifier.testTag("top_undo_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (state.canUndo) TextPrimary else TextMuted)
                        }
                        IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo, modifier = Modifier.testTag("top_redo_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (state.canRedo) TextPrimary else TextMuted)
                        }
                        IconButton(onClick = { viewModel.toggleSplitScreen() }, modifier = Modifier.testTag("top_split_btn")) {
                            Icon(Icons.Default.Splitscreen, contentDescription = "Split Multi-Window", tint = if (state.splitScreenEnabled) StudioCyan else TextMuted)
                        }
                        IconButton(onClick = { viewModel.togglePianoDrawer() }, modifier = Modifier.testTag("top_piano_drawer_btn")) {
                            Icon(Icons.Default.Piano, contentDescription = "Live Piano Keyboard", tint = if (state.pianoDrawerOpen) StudioAmber else TextPrimary)
                        }
                        IconButton(onClick = { exportDialogOpen = true }, modifier = Modifier.testTag("top_export_btn")) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export Audio", tint = StudioCyan)
                        }
                    }

                    // Row 2: Transport Controls, Timecode, BPM, Loop, Metronome, Master Meter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { viewModel.togglePlayPause() },
                            modifier = Modifier.testTag("transport_play_btn")
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = if (state.isPlaying) StudioEmerald else StudioAmber
                            )
                        }
                        IconButton(
                            onClick = { viewModel.stopTransport() },
                            modifier = Modifier.testTag("transport_stop_btn")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = TextPrimary)
                        }
                        IconButton(
                            onClick = { viewModel.toggleRecordArmed() },
                            modifier = Modifier.testTag("transport_rec_btn")
                        ) {
                            Icon(
                                Icons.Default.FiberManualRecord,
                                contentDescription = "Arm MIDI/Audio Record",
                                tint = if (state.isRecordingArmed || state.isRecordingAudio) StudioCrimson else TextMuted
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleLoop() },
                            modifier = Modifier.testTag("transport_loop_btn")
                        ) {
                            Icon(Icons.Default.Loop, contentDescription = "Loop", tint = if (state.project.loopEnabled) StudioCyan else TextMuted)
                        }
                        IconButton(
                            onClick = { viewModel.toggleMetronome() },
                            modifier = Modifier.testTag("transport_metro_btn")
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = "Metronome", tint = if (state.project.metronomeEnabled) StudioAmber else TextMuted)
                        }

                        // Timecode Readout (Bar:Beat:Tick)
                        val bar = (playheadBeat / state.project.timeSigNumerator).toInt() + 1
                        val beatInBar = (playheadBeat.toInt() % state.project.timeSigNumerator) + 1
                        val tick = ((playheadBeat - playheadBeat.toInt()) * 96).toInt()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioObsidian)
                                .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = String.format("%03d:%02d:%02d", bar, beatInBar, tick),
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioEmerald
                            )
                        }

                        // BPM & Time Signature Badge
                        StudioChipButton(
                            label = "${state.project.bpm.toInt()} BPM ${state.project.timeSigNumerator}/${state.project.timeSigDenominator}",
                            selected = false,
                            onClick = { tempoDialogOpen = true },
                            activeColor = StudioAmber,
                            testTag = "transport_bpm_btn"
                        )
                        StudioChipButton(
                            label = "TAP",
                            selected = false,
                            onClick = { viewModel.tapTempo() },
                            activeColor = StudioCyan,
                            testTag = "transport_tap_btn"
                        )

                        // Mini Master Peak Meter
                        StereoPeakMeter(
                            meter = masterMeter,
                            modifier = Modifier
                                .width(14.dp)
                                .height(32.dp)
                        )
                    }
                }

                // Main Content Area: NavigationRail (wide) + Workspace / Split Resizable Panes
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isWide) {
                        NavigationRail(
                            containerColor = StudioPanel,
                            modifier = Modifier
                                .border(0.5.dp, StudioBorder)
                                .navigationBarsPadding()
                        ) {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                StudioWorkspace.entries.forEach { ws ->
                                    NavigationRailItem(
                                        selected = state.activeWorkspace == ws,
                                        onClick = { viewModel.setWorkspace(ws) },
                                        icon = { Icon(workspaceIcon(ws), contentDescription = ws.title) },
                                        label = { Text(ws.shortLabel) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = StudioAmber,
                                            selectedTextColor = StudioAmber,
                                            indicatorColor = StudioCard
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (!state.splitScreenEnabled) {
                                WorkspaceContent(
                                    workspace = state.activeWorkspace,
                                    state = state,
                                    playheadBeat = playheadBeat,
                                    activeStep = activeStep,
                                    channelMeters = channelMeters,
                                    masterMeter = masterMeter,
                                    spectrum = spectrum,
                                    oscilloscope = oscilloscope,
                                    inputLevel = inputLevel,
                                    liveRecWaveform = liveRecWaveform,
                                    midiDevices = midiDevices,
                                    midiLogs = midiLogs,
                                    viewModel = viewModel
                                )
                            } else {
                                // Resizable Multi-Window Split Pane!
                                if (isWide) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        Box(modifier = Modifier.weight(state.splitRatio).fillMaxHeight()) {
                                            WorkspaceContent(
                                                workspace = state.activeWorkspace,
                                                state = state,
                                                playheadBeat = playheadBeat,
                                                activeStep = activeStep,
                                                channelMeters = channelMeters,
                                                masterMeter = masterMeter,
                                                spectrum = spectrum,
                                                oscilloscope = oscilloscope,
                                                inputLevel = inputLevel,
                                                liveRecWaveform = liveRecWaveform,
                                                midiDevices = midiDevices,
                                                midiLogs = midiLogs,
                                                viewModel = viewModel
                                            )
                                        }
                                        // Draggable vertical divider
                                        Box(
                                            modifier = Modifier
                                                .width(12.dp)
                                                .fillMaxHeight()
                                                .background(StudioPanel)
                                                .pointerInput(Unit) {
                                                    detectDragGestures { change, drag ->
                                                        change.consume()
                                                        viewModel.updateSplitRatio(drag.x / 1000f)
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(modifier = Modifier.width(3.dp).height(48.dp).background(StudioAmber, RoundedCornerShape(2.dp)))
                                        }
                                        Column(modifier = Modifier.weight(1f - state.splitRatio).fillMaxHeight()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().background(StudioPanel).padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box {
                                                    StudioChipButton("Pane 2: ${state.secondaryWorkspace.title}", true, { secondPaneMenu = true }, activeColor = StudioCyan)
                                                    DropdownMenu(expanded = secondPaneMenu, onDismissRequest = { secondPaneMenu = false }) {
                                                        StudioWorkspace.entries.forEach { ws ->
                                                            DropdownMenuItem(text = { Text(ws.title) }, onClick = {
                                                                viewModel.setSecondaryWorkspace(ws); secondPaneMenu = false
                                                            })
                                                        }
                                                    }
                                                }
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                WorkspaceContent(
                                                    workspace = state.secondaryWorkspace,
                                                    state = state,
                                                    playheadBeat = playheadBeat,
                                                    activeStep = activeStep,
                                                    channelMeters = channelMeters,
                                                    masterMeter = masterMeter,
                                                    spectrum = spectrum,
                                                    oscilloscope = oscilloscope,
                                                    inputLevel = inputLevel,
                                                    liveRecWaveform = liveRecWaveform,
                                                    midiDevices = midiDevices,
                                                    midiLogs = midiLogs,
                                                    viewModel = viewModel
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Box(modifier = Modifier.weight(state.splitRatio).fillMaxWidth()) {
                                            WorkspaceContent(
                                                workspace = state.activeWorkspace,
                                                state = state,
                                                playheadBeat = playheadBeat,
                                                activeStep = activeStep,
                                                channelMeters = channelMeters,
                                                masterMeter = masterMeter,
                                                spectrum = spectrum,
                                                oscilloscope = oscilloscope,
                                                inputLevel = inputLevel,
                                                liveRecWaveform = liveRecWaveform,
                                                midiDevices = midiDevices,
                                                midiLogs = midiLogs,
                                                viewModel = viewModel
                                            )
                                        }
                                        // Draggable horizontal divider
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(14.dp)
                                                .background(StudioPanel)
                                                .pointerInput(Unit) {
                                                    detectDragGestures { change, drag ->
                                                        change.consume()
                                                        viewModel.updateSplitRatio(drag.y / 800f)
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(modifier = Modifier.width(48.dp).height(3.dp).background(StudioAmber, RoundedCornerShape(2.dp)))
                                        }
                                        Column(modifier = Modifier.weight(1f - state.splitRatio).fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().background(StudioPanel).padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box {
                                                    StudioChipButton("Pane 2: ${state.secondaryWorkspace.title}", true, { secondPaneMenu = true }, activeColor = StudioCyan)
                                                    DropdownMenu(expanded = secondPaneMenu, onDismissRequest = { secondPaneMenu = false }) {
                                                        StudioWorkspace.entries.forEach { ws ->
                                                            DropdownMenuItem(text = { Text(ws.title) }, onClick = {
                                                                viewModel.setSecondaryWorkspace(ws); secondPaneMenu = false
                                                            })
                                                        }
                                                    }
                                                }
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                WorkspaceContent(
                                                    workspace = state.secondaryWorkspace,
                                                    state = state,
                                                    playheadBeat = playheadBeat,
                                                    activeStep = activeStep,
                                                    channelMeters = channelMeters,
                                                    masterMeter = masterMeter,
                                                    spectrum = spectrum,
                                                    oscilloscope = oscilloscope,
                                                    inputLevel = inputLevel,
                                                    liveRecWaveform = liveRecWaveform,
                                                    midiDevices = midiDevices,
                                                    midiLogs = midiLogs,
                                                    viewModel = viewModel
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            state.statusBanner?.let { msg ->
                                Snackbar(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(12.dp),
                                    containerColor = StudioCard,
                                    contentColor = StudioAmber
                                ) {
                                    Text(msg, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        // Collapsible Live Playable Multi-Touch Piano Drawer
                        AnimatedVisibility(
                            visible = state.pianoDrawerOpen,
                            enter = expandVertically(),
                            exit = shrinkVertically()
                        ) {
                            LivePerformancePianoDrawer(
                                octave = state.pianoOctave,
                                sustainPedal = state.sustainPedal,
                                scale = state.pianoScale,
                                scaleRoot = state.scaleRootMidi,
                                instrumentLabel = selectedTrack?.instrument?.displayName ?: "Grand Piano",
                                onOctaveShift = { viewModel.shiftPianoOctave(it) },
                                onToggleSustain = { viewModel.toggleSustainPedal() },
                                onNoteOn = { viewModel.liveNoteOn(it) },
                                onNoteOff = { viewModel.liveNoteOff(it) }
                            )
                        }
                    }
                }

                // Bottom Navigation Dock on Phone/Compact screens (respects system navigation bar insets)
                if (!isWide) {
                    NavigationBar(
                        containerColor = StudioPanel,
                        modifier = Modifier
                            .border(0.5.dp, StudioBorder)
                            .navigationBarsPadding()
                    ) {
                        StudioWorkspace.entries.forEach { ws ->
                            NavigationBarItem(
                                selected = state.activeWorkspace == ws,
                                onClick = { viewModel.setWorkspace(ws) },
                                icon = { Icon(workspaceIcon(ws), contentDescription = ws.title) },
                                label = { Text(ws.shortLabel, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = StudioAmber,
                                    selectedTextColor = StudioAmber,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = StudioCard
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (projectDialogOpen) {
        ProjectManagerDialog(state, viewModel) { projectDialogOpen = false }
    }
    if (exportDialogOpen) {
        ExportAudioDialog(state, viewModel) { exportDialogOpen = false }
    }
    if (tempoDialogOpen) {
        TempoSignatureDialog(state, viewModel) { tempoDialogOpen = false }
    }

    // Auto-Save Session Recovery Dialog
    state.recoveryPromptProject?.let { rec ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissRecoveryPrompt() },
            containerColor = StudioPanel,
            title = { Text("Recover Previous Session?", color = StudioAmber) },
            text = { Text("Unsaved studio snapshot '${rec.name}' (${rec.bpm.toInt()} BPM) was found. Restore it?", color = TextPrimary) },
            confirmButton = {
                StudioChipButton("Restore", true, { viewModel.recoverPreviousSession() }, activeColor = StudioEmerald)
            },
            dismissButton = {
                StudioChipButton("Discard", false, { viewModel.dismissRecoveryPrompt() })
            }
        )
    }
}

@Composable
private fun WorkspaceContent(
    workspace: StudioWorkspace,
    state: com.example.viewmodel.DawUiState,
    playheadBeat: Float,
    activeStep: Int,
    channelMeters: Map<String, com.example.audio.MeterReading>,
    masterMeter: com.example.audio.MeterReading,
    spectrum: FloatArray,
    oscilloscope: FloatArray,
    inputLevel: Float,
    liveRecWaveform: List<Float>,
    midiDevices: List<com.example.midi.MidiDeviceDescriptor>,
    midiLogs: List<com.example.midi.MidiEventLog>,
    viewModel: DawViewModel
) {
    when (workspace) {
        StudioWorkspace.PLAYLIST -> PlaylistScreen(state, playheadBeat, viewModel)
        StudioWorkspace.SEQUENCER -> StepSequencerScreen(state, activeStep, viewModel)
        StudioWorkspace.PIANO_ROLL -> PianoRollScreen(state, playheadBeat, viewModel)
        StudioWorkspace.RACK_SYNTH -> RackSynthScreen(state, viewModel)
        StudioWorkspace.MIXER -> MixerEffectsScreen(state, channelMeters, masterMeter, spectrum, oscilloscope, viewModel)
        StudioWorkspace.VOCAL_MIDI -> StudioMidiScreen(state, inputLevel, liveRecWaveform, midiDevices, midiLogs, viewModel)
    }
}

private fun workspaceIcon(ws: StudioWorkspace) = when (ws) {
    StudioWorkspace.PLAYLIST -> Icons.Default.QueueMusic
    StudioWorkspace.SEQUENCER -> Icons.Default.GridView
    StudioWorkspace.PIANO_ROLL -> Icons.Default.Piano
    StudioWorkspace.RACK_SYNTH -> Icons.Default.GraphicEq
    StudioWorkspace.MIXER -> Icons.Default.Tune
    StudioWorkspace.VOCAL_MIDI -> Icons.Default.Mic
}
