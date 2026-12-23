package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.ui.input.key.KeyEvent
import com.example.audio.TunerReading
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.ShortcutAction
import com.example.viewmodel.StudioWorkspace
import com.example.viewmodel.WorkspaceLayoutMode
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun DawWorkspaceScreen(viewModel: DawViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playheadBeat by viewModel.playheadBeat.collectAsStateWithLifecycle()
    val activeStep by viewModel.activeStep.collectAsStateWithLifecycle()
    val channelMeters by viewModel.channelMeters.collectAsStateWithLifecycle()
    val masterMeter by viewModel.masterMeter.collectAsStateWithLifecycle()
    val masteringMetrics by viewModel.masteringMetrics.collectAsStateWithLifecycle()
    val spectrum by viewModel.spectrumBars.collectAsStateWithLifecycle()
    val oscilloscope by viewModel.oscilloscope.collectAsStateWithLifecycle()
    val cpuLoad by viewModel.cpuLoadPercent.collectAsStateWithLifecycle()
    val memoryMb by viewModel.memoryMb.collectAsStateWithLifecycle()
    val inputLevel by viewModel.inputLevel.collectAsStateWithLifecycle()
    val liveRecWaveform by viewModel.liveRecWaveform.collectAsStateWithLifecycle()
    val midiDevices by viewModel.midiDevices.collectAsStateWithLifecycle()
    val midiLogs by viewModel.midiLogs.collectAsStateWithLifecycle()
    val effectiveBpm by viewModel.effectiveBpm.collectAsStateWithLifecycle()
    val tunerReading by viewModel.tunerReading.collectAsStateWithLifecycle()

    var projectDialogOpen by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var tempoDialogOpen by remember { mutableStateOf(false) }
    var pluginDialogOpen by remember { mutableStateOf(false) }
    var settingsDialogOpen by remember { mutableStateOf(false) }
    var layoutMenuOpen by remember { mutableStateOf(false) }
    var bufferMenuOpen by remember { mutableStateOf(false) }
    var secondPaneMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2800)
            viewModel.clearStatusBanner()
        }
    }

    val selectedTrack = state.project.tracks.find { it.id == state.selectedTrackId }
        ?: state.project.tracks.firstOrNull()

    val keyPitchMap = mapOf(
        Key.Z to 0, Key.S to 1, Key.X to 2, Key.D to 3, Key.C to 4, Key.V to 5,
        Key.G to 6, Key.B to 7, Key.H to 8, Key.N to 9, Key.J to 10, Key.M to 11,
        Key.Q to 12, Key.W to 14, Key.E to 16, Key.R to 17, Key.T to 19, Key.Y to 21, Key.U to 23
    )

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.onPreviewKeyEvent { ev ->
            val sc = state.shortcutConfig
            when {
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.PLAY_PAUSE)) -> { viewModel.togglePlayPause(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.TOGGLE_RECORD)) -> { viewModel.toggleRecordArmed(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.UNDO)) -> { viewModel.undo(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.REDO)) -> { viewModel.redo(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.TOGGLE_BROWSER)) -> { viewModel.toggleBrowser(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.TOGGLE_PIANO)) -> { viewModel.togglePianoDrawer(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.TOGGLE_FULLSCREEN)) -> { viewModel.toggleFullscreenMode(); true }
                ev.type == KeyEventType.KeyDown && matchesShortcut(ev, sc.keyFor(ShortcutAction.SAVE_PROJECT)) -> { viewModel.saveCurrentProject(); true }
                ev.type == KeyEventType.KeyDown && ev.key == Key.L -> { viewModel.toggleLoop(); true }
                ev.type == KeyEventType.KeyDown && !ev.isCtrlPressed && keyPitchMap.containsKey(ev.key) -> {
                    val pitch = (state.pianoOctave + 1) * 12 + keyPitchMap[ev.key]!!
                    viewModel.liveNoteOn(pitch, state.lastVelocity); true
                }
                ev.type == KeyEventType.KeyUp && keyPitchMap.containsKey(ev.key) -> {
                    val pitch = (state.pianoOctave + 1) * 12 + keyPitchMap[ev.key]!!
                    viewModel.liveNoteOff(pitch); true
                }
                else -> false
            }
        }
    ) { _ ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 720.dp
            val navWorkspaces = remember(state.visibleToolbarWorkspaces, state.activeWorkspace) {
                StudioWorkspace.entries.filter { it in state.visibleToolbarWorkspaces || it == state.activeWorkspace }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Top FL-Style Main Toolbar & Transport
                if (!state.fullscreenMode) Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPanel)
                        .statusBarsPadding()
                        .border(0.5.dp, StudioBorder)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(onClick = { projectDialogOpen = true }, modifier = Modifier.testTag("top_project_btn")) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Projects, Templates & Versions", tint = StudioAmber)
                        }
                        IconButton(onClick = { viewModel.toggleBrowser() }, modifier = Modifier.testTag("top_browser_btn")) {
                            Icon(Icons.Default.LibraryMusic, contentDescription = "Toggle FL Browser", tint = if (state.browserOpen) StudioCyan else TextMuted)
                        }
                        Column(modifier = Modifier.weight(1f).clickable { projectDialogOpen = true }) {
                            Text(state.project.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${if (state.project.songMode) "Song" else "Pattern"} • ${selectedTrack?.instrument?.displayName ?: "Studio"}",
                                style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1
                            )
                        }
                        IconButton(onClick = { viewModel.saveCurrentProject() }, modifier = Modifier.testTag("top_save_btn")) {
                            Icon(Icons.Default.Save, contentDescription = "Save & Version Backup", tint = StudioEmerald)
                        }
                        IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo, modifier = Modifier.testTag("top_undo_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (state.canUndo) TextPrimary else TextMuted)
                        }
                        IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo, modifier = Modifier.testTag("top_redo_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (state.canRedo) TextPrimary else TextMuted)
                        }
                        IconButton(onClick = { pluginDialogOpen = true }, modifier = Modifier.testTag("top_plugin_mgr_btn")) {
                            Icon(Icons.Default.Extension, contentDescription = "Plugin Manager", tint = StudioCyan)
                        }
                        Box {
                            StudioChipButton(
                                label = state.workspaceLayoutMode.label,
                                selected = state.workspaceLayoutMode != WorkspaceLayoutMode.TABS_DOCKED,
                                onClick = { layoutMenuOpen = true },
                                activeColor = StudioCyan,
                                testTag = "top_layout_btn"
                            )
                            DropdownMenu(expanded = layoutMenuOpen, onDismissRequest = { layoutMenuOpen = false }) {
                                WorkspaceLayoutMode.entries.forEach { lm ->
                                    DropdownMenuItem(text = { Text("Layout: ${lm.label}") }, onClick = {
                                        viewModel.setWorkspaceLayoutMode(lm); layoutMenuOpen = false
                                    })
                                }
                                listOf("Production", "Piano & Synth", "Mixing & Master", "Audio Editing").forEach { preset ->
                                    DropdownMenuItem(text = { Text("Preset: $preset") }, onClick = {
                                        viewModel.applyWorkspacePreset(preset); layoutMenuOpen = false
                                    })
                                }
                            }
                        }
                        IconButton(onClick = { viewModel.togglePianoDrawer() }, modifier = Modifier.testTag("top_piano_drawer_btn")) {
                            Icon(Icons.Default.Piano, contentDescription = "Live Piano Keyboard", tint = if (state.pianoDrawerOpen) StudioAmber else TextPrimary)
                        }
                        IconButton(onClick = { exportDialogOpen = true }, modifier = Modifier.testTag("top_export_btn")) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export Audio", tint = StudioCyan)
                        }
                        IconButton(onClick = { settingsDialogOpen = true }, modifier = Modifier.testTag("top_settings_btn")) {
                            Icon(Icons.Default.Settings, contentDescription = "Workspace & Shortcut Settings", tint = TextPrimary)
                        }
                        IconButton(onClick = { viewModel.toggleFullscreenMode() }, modifier = Modifier.testTag("top_fullscreen_btn")) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Toggle Fullscreen", tint = StudioAmber)
                        }
                    }

                    // Transport + CPU / RAM / Buffer Readout
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = { viewModel.togglePlayPause() }, modifier = Modifier.testTag("transport_play_btn")) {
                            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (state.isPlaying) "Pause" else "Play", tint = if (state.isPlaying) StudioEmerald else StudioAmber)
                        }
                        IconButton(onClick = { viewModel.stopTransport() }, modifier = Modifier.testTag("transport_stop_btn")) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = TextPrimary)
                        }
                        IconButton(onClick = { viewModel.toggleRecordArmed() }, modifier = Modifier.testTag("transport_rec_btn")) {
                            Icon(Icons.Default.FiberManualRecord, contentDescription = "Arm MIDI/Automation/Audio", tint = if (state.isRecordingArmed || state.isRecordingAudio) StudioCrimson else TextMuted)
                        }
                        IconButton(onClick = { viewModel.toggleLoop() }, modifier = Modifier.testTag("transport_loop_btn")) {
                            Icon(Icons.Default.Loop, contentDescription = "Loop", tint = if (state.project.loopEnabled) StudioCyan else TextMuted)
                        }
                        IconButton(onClick = { viewModel.toggleMetronome() }, modifier = Modifier.testTag("transport_metro_btn")) {
                            Icon(Icons.Default.Timer, contentDescription = "Metronome", tint = if (state.project.metronomeEnabled) StudioAmber else TextMuted)
                        }

                        val bar = (playheadBeat / state.project.timeSigNumerator).toInt() + 1
                        val beatInBar = (playheadBeat.toInt() % state.project.timeSigNumerator) + 1
                        val tick = ((playheadBeat - playheadBeat.toInt()) * 96).toInt()
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(StudioObsidian).border(1.dp, StudioBorder, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(String.format("%03d:%02d:%02d", bar, beatInBar, tick), style = MaterialTheme.typography.labelLarge, color = StudioEmerald)
                        }

                        val bpmLabel = if (abs(effectiveBpm - state.project.bpm) > 0.4f) {
                            "${effectiveBpm.toInt()}* BPM"
                        } else {
                            "${state.project.bpm.toInt()} BPM"
                        }
                        StudioChipButton("$bpmLabel ${state.project.timeSigNumerator}/${state.project.timeSigDenominator}", false, { tempoDialogOpen = true }, activeColor = StudioAmber, testTag = "transport_bpm_btn")
                        StudioChipButton("TAP", false, { viewModel.tapTempo() }, activeColor = StudioCyan, testTag = "transport_tap_btn")

                        Box {
                            StudioChipButton("CPU ${cpuLoad.toInt()}% • ${memoryMb.toInt()}MB • ${state.audioBufferSize}f", false, { bufferMenuOpen = true }, activeColor = StudioEmerald, testTag = "transport_cpu_btn")
                            DropdownMenu(expanded = bufferMenuOpen, onDismissRequest = { bufferMenuOpen = false }) {
                                listOf(256, 512, 1024).forEach { sz ->
                                    DropdownMenuItem(text = { Text("Audio Buffer: $sz frames") }, onClick = {
                                        viewModel.setAudioBufferSize(sz); bufferMenuOpen = false
                                    })
                                }
                            }
                        }

                        StereoPeakMeter(meter = masterMeter, modifier = Modifier.width(14.dp).height(32.dp))
                    }
                }

                // Main Content Row: NavigationRail + Left FL Browser + Active Workspace / Split / Desktop Floating Area
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isWide && !state.fullscreenMode) {
                        NavigationRail(
                            containerColor = StudioPanel,
                            modifier = Modifier.border(0.5.dp, StudioBorder).navigationBarsPadding()
                        ) {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                                navWorkspaces.forEach { ws ->
                                    NavigationRailItem(
                                        selected = state.activeWorkspace == ws,
                                        onClick = { viewModel.setWorkspace(ws) },
                                        icon = { Icon(workspaceIcon(ws), contentDescription = ws.title) },
                                        label = { Text(ws.shortLabel) },
                                        colors = NavigationRailItemDefaults.colors(selectedIconColor = StudioAmber, selectedTextColor = StudioAmber, indicatorColor = StudioCard)
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = state.browserOpen, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                        DesktopBrowserPanel(state = state, viewModel = viewModel)
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            val renderWs: @Composable (StudioWorkspace) -> Unit = { ws ->
                                WorkspaceContent(
                                    workspace = ws, state = state, playheadBeat = playheadBeat, activeStep = activeStep,
                                    channelMeters = channelMeters, masterMeter = masterMeter, masteringMetrics = masteringMetrics,
                                    spectrum = spectrum, oscilloscope = oscilloscope, inputLevel = inputLevel,
                                    liveRecWaveform = liveRecWaveform, tunerReading = tunerReading,
                                    midiDevices = midiDevices, midiLogs = midiLogs, viewModel = viewModel
                                )
                            }

                            when (state.workspaceLayoutMode) {
                                WorkspaceLayoutMode.TABS_DOCKED -> renderWs(state.activeWorkspace)
                                WorkspaceLayoutMode.DESKTOP_FLOATING -> DesktopFloatingArea(state = state, viewModel = viewModel, windowContent = renderWs)
                                WorkspaceLayoutMode.SPLIT_DUAL -> {
                                    SplitWorkspacePane(
                                        isWide = isWide,
                                        splitRatio = state.splitRatio,
                                        activeWorkspace = state.activeWorkspace,
                                        secondaryWorkspace = state.secondaryWorkspace,
                                        secondPaneMenu = secondPaneMenu,
                                        onOpenSecondMenu = { secondPaneMenu = it },
                                        onSelectSecondary = { viewModel.setSecondaryWorkspace(it) },
                                        onUpdateRatio = { viewModel.updateSplitRatio(it) },
                                        renderWs = renderWs
                                    )
                                }
                            }

                            if (state.fullscreenMode) {
                                StudioChipButton(
                                    label = "Exit Fullscreen",
                                    selected = true,
                                    onClick = { viewModel.toggleFullscreenMode() },
                                    activeColor = StudioAmber,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                                    testTag = "exit_fullscreen_btn"
                                )
                            }

                            state.statusBanner?.let { msg ->
                                Snackbar(modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp), containerColor = StudioCard, contentColor = StudioAmber) {
                                    Text(msg, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.pianoDrawerOpen, enter = expandVertically(), exit = shrinkVertically()) {
                            LivePerformancePianoDrawer(
                                octave = state.pianoOctave, sustainPedal = state.sustainPedal,
                                scale = state.pianoScale, scaleRoot = state.scaleRootMidi,
                                instrumentLabel = selectedTrack?.instrument?.displayName ?: "Grand Piano",
                                activeNotes = state.activeLiveNotes,
                                lastVelocity = state.lastVelocity,
                                onOctaveShift = { viewModel.shiftPianoOctave(it) },
                                onToggleSustain = { viewModel.toggleSustainPedal() },
                                onNoteOn = { pitch, vel -> viewModel.liveNoteOn(pitch, vel) },
                                onNoteOff = { viewModel.liveNoteOff(it) }
                            )
                        }
                    }
                }

                if (!isWide && !state.fullscreenMode) {
                    NavigationBar(
                        containerColor = StudioPanel,
                        modifier = Modifier.border(0.5.dp, StudioBorder).navigationBarsPadding().horizontalScroll(rememberScrollState())
                    ) {
                        navWorkspaces.forEach { ws ->
                            NavigationBarItem(
                                selected = state.activeWorkspace == ws,
                                onClick = { viewModel.setWorkspace(ws) },
                                icon = { Icon(workspaceIcon(ws), contentDescription = ws.title) },
                                label = { Text(ws.shortLabel, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = StudioAmber, selectedTextColor = StudioAmber, unselectedIconColor = TextMuted, unselectedTextColor = TextMuted, indicatorColor = StudioCard)
                            )
                        }
                    }
                }
            }
        }
    }

    if (projectDialogOpen) ProjectManagerDialog(state, viewModel) { projectDialogOpen = false }
    if (exportDialogOpen) ExportAudioDialog(state, viewModel) { exportDialogOpen = false }
    if (tempoDialogOpen) TempoSignatureDialog(state, viewModel) { tempoDialogOpen = false }
    if (pluginDialogOpen) PluginManagerDialog(state, viewModel) { pluginDialogOpen = false }
    if (settingsDialogOpen) StudioSettingsDialog(state, viewModel) { settingsDialogOpen = false }
    if (state.floatingPluginWindow != null) FloatingPluginWindowDialog(state, viewModel)

    state.recoveryPromptProject?.let { rec ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissRecoveryPrompt() },
            containerColor = StudioPanel,
            title = { Text("Recover Previous Session?", color = StudioAmber) },
            text = { Text("Unsaved studio snapshot '${rec.name}' (${rec.bpm.toInt()} BPM) was found. Restore it?", color = TextPrimary) },
            confirmButton = { StudioChipButton("Restore", true, { viewModel.recoverPreviousSession() }, activeColor = StudioEmerald) },
            dismissButton = { StudioChipButton("Discard", false, { viewModel.dismissRecoveryPrompt() }) }
        )
    }
}

@Composable
private fun SplitWorkspacePane(
    isWide: Boolean,
    splitRatio: Float,
    activeWorkspace: StudioWorkspace,
    secondaryWorkspace: StudioWorkspace,
    secondPaneMenu: Boolean,
    onOpenSecondMenu: (Boolean) -> Unit,
    onSelectSecondary: (StudioWorkspace) -> Unit,
    onUpdateRatio: (Float) -> Unit,
    renderWs: @Composable (StudioWorkspace) -> Unit
) {
    if (isWide) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(splitRatio).fillMaxHeight()) { renderWs(activeWorkspace) }
            Box(
                modifier = Modifier.width(12.dp).fillMaxHeight().background(StudioPanel).pointerInput(Unit) {
                    detectDragGestures { change, drag -> change.consume(); onUpdateRatio(drag.x / 1000f) }
                },
                contentAlignment = Alignment.Center
            ) { Box(modifier = Modifier.width(3.dp).height(48.dp).background(StudioAmber, RoundedCornerShape(2.dp))) }
            Column(modifier = Modifier.weight(1f - splitRatio).fillMaxHeight()) {
                Row(modifier = Modifier.fillMaxWidth().background(StudioPanel).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Box {
                        StudioChipButton("Pane 2: ${secondaryWorkspace.title}", true, { onOpenSecondMenu(true) }, activeColor = StudioCyan)
                        DropdownMenu(expanded = secondPaneMenu, onDismissRequest = { onOpenSecondMenu(false) }) {
                            StudioWorkspace.entries.forEach { ws ->
                                DropdownMenuItem(text = { Text(ws.title) }, onClick = { onSelectSecondary(ws); onOpenSecondMenu(false) })
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) { renderWs(secondaryWorkspace) }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(splitRatio).fillMaxWidth()) { renderWs(activeWorkspace) }
            Box(
                modifier = Modifier.fillMaxWidth().height(14.dp).background(StudioPanel).pointerInput(Unit) {
                    detectDragGestures { change, drag -> change.consume(); onUpdateRatio(drag.y / 800f) }
                },
                contentAlignment = Alignment.Center
            ) { Box(modifier = Modifier.width(48.dp).height(3.dp).background(StudioAmber, RoundedCornerShape(2.dp))) }
            Column(modifier = Modifier.weight(1f - splitRatio).fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().background(StudioPanel).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Box {
                        StudioChipButton("Pane 2: ${secondaryWorkspace.title}", true, { onOpenSecondMenu(true) }, activeColor = StudioCyan)
                        DropdownMenu(expanded = secondPaneMenu, onDismissRequest = { onOpenSecondMenu(false) }) {
                            StudioWorkspace.entries.forEach { ws ->
                                DropdownMenuItem(text = { Text(ws.title) }, onClick = { onSelectSecondary(ws); onOpenSecondMenu(false) })
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) { renderWs(secondaryWorkspace) }
            }
        }
    }
}

@Composable
private fun WorkspaceContent(
    workspace: StudioWorkspace,
    state: DawUiState,
    playheadBeat: Float,
    activeStep: Int,
    channelMeters: Map<String, com.example.audio.MeterReading>,
    masterMeter: com.example.audio.MeterReading,
    masteringMetrics: com.example.audio.MasteringMetrics,
    spectrum: FloatArray,
    oscilloscope: FloatArray,
    inputLevel: Float,
    liveRecWaveform: List<Float>,
    tunerReading: TunerReading,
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
        StudioWorkspace.AUDIO_EDITOR -> AudioEditorScreen(state, viewModel)
        StudioWorkspace.MASTERING -> MasteringScreen(state, masteringMetrics, masterMeter, spectrum, oscilloscope, viewModel)
        StudioWorkspace.VOCAL_MIDI -> StudioMidiScreen(state, inputLevel, liveRecWaveform, tunerReading, midiDevices, midiLogs, viewModel)
        StudioWorkspace.AI_STUDIO -> AiAssistantScreen(state, viewModel)
    }
}

private fun workspaceIcon(ws: StudioWorkspace) = when (ws) {
    StudioWorkspace.PLAYLIST -> Icons.Default.QueueMusic
    StudioWorkspace.SEQUENCER -> Icons.Default.GridView
    StudioWorkspace.PIANO_ROLL -> Icons.Default.Piano
    StudioWorkspace.RACK_SYNTH -> Icons.Default.GraphicEq
    StudioWorkspace.MIXER -> Icons.Default.Tune
    StudioWorkspace.AUDIO_EDITOR -> Icons.Default.Waves
    StudioWorkspace.MASTERING -> Icons.Default.Speed
    StudioWorkspace.VOCAL_MIDI -> Icons.Default.Mic
    StudioWorkspace.AI_STUDIO -> Icons.Default.AutoAwesome
}

private fun matchesShortcut(ev: KeyEvent, binding: String): Boolean = when (binding) {
    "Space" -> !ev.isCtrlPressed && ev.key == Key.Spacebar
    "Enter" -> !ev.isCtrlPressed && ev.key == Key.Enter
    "R" -> !ev.isCtrlPressed && ev.key == Key.R
    "B" -> !ev.isCtrlPressed && ev.key == Key.B
    "K" -> !ev.isCtrlPressed && ev.key == Key.K
    "L" -> !ev.isCtrlPressed && ev.key == Key.L
    "F11" -> ev.key == Key.F11
    "Ctrl+Z" -> ev.isCtrlPressed && ev.key == Key.Z
    "Ctrl+Y" -> ev.isCtrlPressed && ev.key == Key.Y
    "Ctrl+S" -> ev.isCtrlPressed && ev.key == Key.S
    else -> false
}
