package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AudioClip
import com.example.model.AutomationTarget
import com.example.model.InstrumentType
import com.example.model.StudioTrack
import com.example.model.TrackType
import com.example.ui.components.RotaryKnob
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioViolet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackPalette
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.StudioWorkspace
import kotlin.math.floor
import kotlin.math.max

@Composable
fun PlaylistScreen(
    state: DawUiState,
    playheadBeat: Float,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val project = state.project
    val hScroll = rememberScrollState()
    val density = LocalDensity.current

    var addTrackMenu by remember { mutableStateOf(false) }
    var addAutoMenu by remember { mutableStateOf(false) }
    var arrMenu by remember { mutableStateOf(false) }
    var markerDialogOpen by remember { mutableStateOf(false) }
    var markerName by remember { mutableStateOf("Section") }
    var renameTrackTarget by remember { mutableStateOf<StudioTrack?>(null) }
    var renameText by remember { mutableStateOf("") }
    var selectedAudioClip by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedPatternClip by remember { mutableStateOf<Pair<String, String>?>(null) }
    var launcherMode by remember { mutableStateOf(false) }

    val audioImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importAudioFileToTrack(uri)
    }

    val totalBeats = 32f
    val beatWidthDp = (44f * state.timelineZoom).dp
    val beatWidthPx = with(density) { beatWidthDp.toPx() }
    val timelineWidthDp = beatWidthDp * totalBeats
    val activeArrName = project.arrangements.find { it.id == project.activeArrangementId }?.name ?: "Main Arrangement"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
        // Playlist Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioChipButton(
                label = if (project.songMode) "MODE: SONG" else "MODE: PATTERN",
                selected = project.songMode,
                onClick = { viewModel.toggleSongMode() },
                activeColor = StudioEmerald,
                testTag = "playlist_song_mode"
            )

            Box {
                StudioChipButton(activeArrName, true, { arrMenu = true }, activeColor = StudioCyan, testTag = "playlist_arr_menu")
                DropdownMenu(expanded = arrMenu, onDismissRequest = { arrMenu = false }) {
                    project.arrangements.forEach { arr ->
                        DropdownMenuItem(text = { Text(arr.name) }, onClick = {
                            viewModel.selectArrangement(arr.id); arrMenu = false
                        })
                    }
                    DropdownMenuItem(text = { Text("+ New Arrangement") }, onClick = {
                        viewModel.createNewArrangement(); arrMenu = false
                    })
                }
            }

            Box {
                StudioChipButton("+ Track", true, { addTrackMenu = true }, activeColor = StudioAmber, testTag = "playlist_add_track")
                DropdownMenu(expanded = addTrackMenu, onDismissRequest = { addTrackMenu = false }) {
                    DropdownMenuItem(text = { Text("Instrument Track") }, onClick = {
                        viewModel.addTrack(TrackType.INSTRUMENT, InstrumentType.SYNTHESIZER); addTrackMenu = false
                    })
                    DropdownMenuItem(text = { Text("Sampler Track") }, onClick = {
                        viewModel.addTrack(TrackType.SAMPLER); addTrackMenu = false
                    })
                    DropdownMenuItem(text = { Text("Layer Track") }, onClick = {
                        viewModel.addTrack(TrackType.LAYER); addTrackMenu = false
                    })
                    DropdownMenuItem(text = { Text("Drum Rack Track") }, onClick = {
                        viewModel.addTrack(TrackType.DRUMS, InstrumentType.DRUMS); addTrackMenu = false
                    })
                    DropdownMenuItem(text = { Text("Audio / Vocal Track") }, onClick = {
                        viewModel.addTrack(TrackType.AUDIO); addTrackMenu = false
                    })
                }
            }

            IconButton(onClick = { audioImportLauncher.launch(arrayOf("audio/*")) }, modifier = Modifier.testTag("playlist_import_audio")) {
                Icon(Icons.Default.AudioFile, contentDescription = "Import Audio Clip", tint = StudioCyan)
            }

            Box {
                StudioChipButton("+ Automation", false, { addAutoMenu = true }, activeColor = StudioViolet, testTag = "playlist_add_auto")
                DropdownMenu(expanded = addAutoMenu, onDismissRequest = { addAutoMenu = false }) {
                    val targetId = state.selectedTrackId.ifEmpty { project.tracks.firstOrNull()?.id.orEmpty() }
                    AutomationTarget.entries.forEach { target ->
                        DropdownMenuItem(text = { Text("Automate ${target.label}") }, onClick = {
                            if (targetId.isNotEmpty()) viewModel.addAutomationLane(targetId, target)
                            addAutoMenu = false
                        })
                    }
                }
            }

            IconButton(onClick = { markerDialogOpen = true }, modifier = Modifier.testTag("playlist_add_marker")) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = "Add Song Marker", tint = StudioAmber)
            }

            StudioChipButton("Zoom -", false, { viewModel.setTimelineZoom(state.timelineZoom - 0.25f) })
            StudioChipButton("Zoom +", false, { viewModel.setTimelineZoom(state.timelineZoom + 0.25f) })
            StudioChipButton(
                label = if (launcherMode) "Timeline" else "Clip Launcher",
                selected = launcherMode,
                onClick = { launcherMode = !launcherMode },
                activeColor = StudioAmber,
                testTag = "playlist_launcher_toggle"
            )
        }

        Spacer(Modifier.height(6.dp))

        if (launcherMode) {
            ClipLauncherMatrix(state = state, viewModel = viewModel, modifier = Modifier.weight(1f))
        } else {

        // Markers + Beat Ruler
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(StudioCard)
                .border(1.dp, StudioBorder, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
        ) {
            Box(modifier = Modifier.width(148.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("TRACKS (${project.tracks.size})", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
                    .pointerInput(Unit) {
                        detectTapGestures { off -> viewModel.seekToBeat((off.x / beatWidthPx).coerceAtLeast(0f)) }
                    }
            ) {
                Canvas(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                    for (b in 0 until totalBeats.toInt()) {
                        val x = b * beatWidthPx
                        val isBar = b % 4 == 0
                        drawLine(
                            color = if (isBar) StudioAmber else StudioBorder,
                            start = Offset(x, if (isBar) 0f else size.height * 0.55f),
                            end = Offset(x, size.height),
                            strokeWidth = if (isBar) 1.5.dp.toPx() else 1.dp.toPx()
                        )
                    }
                    val px = playheadBeat * beatWidthPx
                    drawLine(StudioEmerald, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
                }
                project.markers.forEach { m ->
                    val mx = beatWidthDp * m.beat
                    Box(
                        modifier = Modifier
                            .offset(x = mx, y = 2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(TrackPalette[m.colorIndex % TrackPalette.size].copy(alpha = 0.25f))
                            .border(1.dp, TrackPalette[m.colorIndex % TrackPalette.size], RoundedCornerShape(4.dp))
                            .clickable { viewModel.seekToBeat(m.beat) }
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(m.name, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextPrimary)
                    }
                }
            }
        }

        // Tracks & Automation Lanes
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(StudioPanel)
                .border(1.dp, StudioBorder),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(project.tracks, key = { it.id }) { track ->
                val accent = TrackPalette[track.colorIndex % TrackPalette.size]
                val mixer = project.mixerChannels[track.mixerChannelId]
                val selected = track.id == state.selectedTrackId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .background(if (selected) StudioCardElevated else StudioCard)
                        .border(0.5.dp, StudioBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .width(148.dp)
                            .fillMaxHeight()
                            .clickable { viewModel.selectTrack(track.id) }
                            .padding(6.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.width(4.dp).height(26.dp).background(accent, RoundedCornerShape(2.dp)))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${track.groupName} • ${track.type.label}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextMuted, maxLines = 1)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioChipButton("M", mixer?.muted == true, { viewModel.toggleChannelMute(track.mixerChannelId) }, activeColor = StudioCrimson)
                            StudioChipButton("S", mixer?.solo == true, { viewModel.toggleChannelSolo(track.mixerChannelId) }, activeColor = StudioCyan)
                            IconButton(onClick = { renameTrackTarget = track; renameText = track.name }) {
                                Icon(Icons.Default.Edit, contentDescription = "Rename Track", tint = TextMuted)
                            }
                            IconButton(onClick = { viewModel.duplicateTrack(track.id) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Track", tint = StudioCyan)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(hScroll)
                            .pointerInput(track.id, project.activePatternId, state.snapGrid) {
                                detectTapGestures { off ->
                                    val beat = floor(off.x / beatWidthPx).coerceAtLeast(0f)
                                    val activePat = project.patterns.find { it.id == project.activePatternId }
                                    if (activePat != null && track.type != TrackType.AUDIO) {
                                        viewModel.addPlaylistClip(track.id, activePat.id, beat, activePat.lengthBeats)
                                    }
                                }
                            }
                    ) {
                        Box(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                for (b in 0 until totalBeats.toInt()) {
                                    val x = b * beatWidthPx
                                    drawLine(
                                        color = if (b % 4 == 0) StudioBorder else StudioBorder.copy(alpha = 0.25f),
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                                val px = playheadBeat * beatWidthPx
                                drawLine(StudioEmerald, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
                            }

                            track.playlistClips.forEach { clip ->
                                val patName = project.patterns.find { it.id == clip.patternId }?.name ?: "Pattern"
                                val isPatSel = selectedPatternClip?.second == clip.id
                                Box(
                                    modifier = Modifier
                                        .offset(x = beatWidthDp * clip.startBeat, y = 6.dp)
                                        .width((beatWidthDp * clip.durationBeats).coerceAtLeast(36.dp))
                                        .height(64.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = 0.28f))
                                        .border(if (isPatSel) 2.dp else 1.dp, if (isPatSel) StudioCyan else accent, RoundedCornerShape(6.dp))
                                        .clickable {
                                            selectedPatternClip = track.id to clip.id
                                            selectedAudioClip = null
                                        }
                                        .padding(6.dp)
                                ) {
                                    Column {
                                        Text(patName, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 1)
                                        Text("${clip.durationBeats.toInt()}b @ ${clip.startBeat.toInt()}b", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextMuted)
                                    }
                                }
                            }

                            track.audioClips.forEach { aClip ->
                                val isClipSel = selectedAudioClip?.second == aClip.id
                                Box(
                                    modifier = Modifier
                                        .offset(x = beatWidthDp * aClip.startBeat, y = 6.dp)
                                        .width((beatWidthDp * aClip.durationBeats).coerceAtLeast(56.dp))
                                        .height(64.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(StudioCyan.copy(alpha = 0.22f))
                                        .border(if (isClipSel) 2.dp else 1.dp, if (isClipSel) StudioAmber else StudioCyan, RoundedCornerShape(6.dp))
                                        .clickable {
                                            selectedAudioClip = track.id to aClip.id
                                            selectedPatternClip = null
                                        }
                                        .padding(4.dp)
                                ) {
                                    AudioWaveformBox(aClip, Modifier.fillMaxSize())
                                    Text("${aClip.name} (${aClip.pitchSemitones.toInt()}st)", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextPrimary, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            items(project.automationLanes, key = { it.id }) { lane ->
                val targetName = project.tracks.find { it.id == lane.targetTrackId }?.name ?: "Track"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .background(StudioObsidian)
                        .border(0.5.dp, StudioViolet.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.width(148.dp).fillMaxHeight().padding(6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Text("$targetName: ${lane.target.label}", style = MaterialTheme.typography.labelSmall, color = StudioViolet, maxLines = 1)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioChipButton(if (lane.enabled) "ON" else "OFF", lane.enabled, { viewModel.toggleAutomationLane(lane.id) }, activeColor = StudioViolet)
                            StudioChipButton("LFO", false, { viewModel.generateAutomationLfo(lane.id) }, activeColor = StudioCyan, testTag = "auto_lfo_${lane.id}")
                            IconButton(onClick = { viewModel.deleteAutomationLane(lane.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Automation", tint = StudioCrimson)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(hScroll)
                            .pointerInput(lane.id) {
                                detectTapGestures { off ->
                                    viewModel.upsertAutomationPoint(lane.id, (off.x / beatWidthPx).coerceAtLeast(0f), (1f - off.y / size.height).coerceIn(0f, 1f))
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                            val pts = lane.points.sortedBy { it.beat }
                            if (pts.size >= 2) {
                                val path = Path()
                                pts.forEachIndexed { idx, p ->
                                    val x = p.beat * beatWidthPx; val y = (1f - p.value) * size.height
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                drawPath(path, StudioViolet, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                            }
                            pts.forEach { p ->
                                drawCircle(StudioAmber, 5.dp.toPx(), Offset(p.beat * beatWidthPx, (1f - p.value) * size.height))
                            }
                        }
                    }
                }
            }
        }
        } // end else timeline mode

        // Pattern Clip Inspector Bar
        selectedPatternClip?.let { (tId, cId) ->
            val clip = project.tracks.find { it.id == tId }?.playlistClips?.find { it.id == cId }
            if (clip != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioPanel)
                        .border(1.dp, StudioAmber, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("PATTERN CLIP (${clip.durationBeats.toInt()}b)", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
                    StudioChipButton("Move -1b", false, { viewModel.movePlaylistClip(tId, cId, -1f) })
                    StudioChipButton("Move +1b", false, { viewModel.movePlaylistClip(tId, cId, 1f) })
                    StudioChipButton("Len -1b", false, { viewModel.resizePlaylistClip(tId, cId, -1f) }, activeColor = StudioCyan)
                    StudioChipButton("Len +1b", false, { viewModel.resizePlaylistClip(tId, cId, 1f) }, activeColor = StudioCyan)
                    StudioChipButton("Split", false, { viewModel.splitPlaylistClip(tId, cId) }, activeColor = StudioEmerald)
                    IconButton(onClick = { viewModel.removePlaylistClip(tId, cId); selectedPatternClip = null }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Pattern Clip", tint = StudioCrimson)
                    }
                }
            }
        }

        // Audio Clip Inspector Bar + Open in Edison
        val activeClip = selectedAudioClip?.let { (tId, cId) ->
            project.tracks.find { it.id == tId }?.audioClips?.find { it.id == cId }?.let { tId to it }
        }
        if (activeClip != null) {
            val (tId, clip) = activeClip
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioCyan, RoundedCornerShape(8.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("CLIP: ${clip.name}", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                StudioChipButton("Open in Edison", true, { viewModel.openClipInAudioEditor(tId, clip.id) }, activeColor = StudioAmber, testTag = "playlist_open_edison")
                StudioChipButton("AI Stems", false, {
                    viewModel.separateStemsFromClip(clip)
                    viewModel.setWorkspace(StudioWorkspace.AI_STUDIO)
                }, activeColor = StudioViolet, testTag = "playlist_ai_stems")
                IconButton(onClick = { viewModel.splitAudioClipAtPlayhead(tId, clip.id) }) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Split Clip", tint = StudioAmber)
                }
                IconButton(onClick = { viewModel.duplicateAudioClip(tId, clip.id) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Clip", tint = StudioCyan)
                }
                IconButton(onClick = { viewModel.mergeTrackAudioClips(tId) }) {
                    Icon(Icons.Default.MergeType, contentDescription = "Merge Track Clips", tint = StudioEmerald)
                }
                StudioChipButton("Loop", clip.loopEnabled, { viewModel.updateAudioClip(tId, clip.id) { it.copy(loopEnabled = !it.loopEnabled) } }, activeColor = StudioEmerald)
                RotaryKnob("GAIN", (clip.gain / 2f).coerceIn(0f, 1f), "${(clip.gain * 100).toInt()}%", { v -> viewModel.updateAudioClip(tId, clip.id) { it.copy(gain = v * 2f) } }, size = 40.dp)
                RotaryKnob("PITCH", (clip.pitchSemitones + 12f) / 24f, "${clip.pitchSemitones.toInt()}st", { v -> viewModel.updateAudioClip(tId, clip.id) { it.copy(pitchSemitones = (v - 0.5f) * 24f) } }, accentColor = StudioCyan, bipolar = true, size = 40.dp)
                RotaryKnob("STRETCH", (clip.timeStretchRatio - 0.5f) / 1.5f, String.format("%.2fx", clip.timeStretchRatio), { v -> viewModel.updateAudioClip(tId, clip.id) { it.copy(timeStretchRatio = 0.5f + v * 1.5f) } }, accentColor = StudioViolet, size = 40.dp)
                RotaryKnob("XFADE", (clip.crossfadeBeats / 2f).coerceIn(0f, 1f), String.format("%.1fb", clip.crossfadeBeats), { v -> viewModel.updateAudioClip(tId, clip.id) { it.copy(crossfadeBeats = v * 2f) } }, accentColor = StudioEmerald, size = 40.dp)
                IconButton(onClick = { viewModel.deleteAudioClip(tId, clip.id); selectedAudioClip = null }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = StudioCrimson)
                }
            }
        }
    }

    if (markerDialogOpen) {
        AlertDialog(
            onDismissRequest = { markerDialogOpen = false },
            containerColor = StudioPanel,
            title = { Text("Add Song Section Marker", color = TextPrimary) },
            text = { OutlinedTextField(value = markerName, onValueChange = { markerName = it }, label = { Text("Section Name") }) },
            confirmButton = {
                StudioChipButton("Add", true, { viewModel.addMarker(markerName.ifBlank { "Marker" }, playheadBeat); markerDialogOpen = false })
            },
            dismissButton = { StudioChipButton("Cancel", false, { markerDialogOpen = false }) }
        )
    }

    if (renameTrackTarget != null) {
        val t = renameTrackTarget!!
        AlertDialog(
            onDismissRequest = { renameTrackTarget = null },
            containerColor = StudioPanel,
            title = { Text("Track Settings", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Track Name") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TrackPalette.forEachIndexed { idx, col ->
                            Box(modifier = Modifier.minimumInteractiveComponentSize().size(28.dp).clip(RoundedCornerShape(6.dp)).background(col).clickable { viewModel.renameTrack(t.id, renameText, colorIndex = idx) })
                        }
                    }
                    if (project.tracks.size > 1) {
                        StudioChipButton("Delete Track", false, { viewModel.deleteTrack(t.id); renameTrackTarget = null }, activeColor = StudioCrimson)
                    }
                }
            },
            confirmButton = { StudioChipButton("Apply", true, { viewModel.renameTrack(t.id, renameText); renameTrackTarget = null }) }
        )
    }
}

@Composable
private fun ClipLauncherMatrix(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val proj = state.project
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioPanel)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("LIVE CLIP LAUNCHER & SCENE MATRIX", style = MaterialTheme.typography.titleSmall, color = StudioAmber)
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(proj.patterns.indices.toList()) { patIdx ->
                val pat = proj.patterns[patIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioChipButton(
                        label = "Scene ${patIdx + 1}: ${pat.name}",
                        selected = proj.activePatternId == pat.id,
                        onClick = { viewModel.triggerLiveScene(patIdx) },
                        activeColor = StudioEmerald,
                        testTag = "launcher_scene_$patIdx"
                    )
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        proj.tracks.forEach { tr ->
                            val isActive = state.clipLauncherActivePatternByTrack[tr.id] == pat.id
                            StudioChipButton(
                                label = "▶ ${tr.name}",
                                selected = isActive,
                                onClick = { viewModel.triggerLiveTrackPattern(tr.id, pat.id) },
                                activeColor = TrackPalette[tr.colorIndex % TrackPalette.size]
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioWaveformBox(clip: AudioClip, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val peaks = clip.waveformPeaks
        if (peaks.isEmpty()) return@Canvas
        val midY = size.height / 2f
        val stepX = size.width / max(1, peaks.size)
        peaks.forEachIndexed { idx, pk ->
            val h = (pk * size.height * 0.8f).coerceAtLeast(2f)
            val x = idx * stepX
            drawLine(StudioCyan.copy(alpha = 0.85f), Offset(x, midY - h / 2f), Offset(x, midY + h / 2f), max(1.5f, stepX * 0.7f))
        }
    }
}
