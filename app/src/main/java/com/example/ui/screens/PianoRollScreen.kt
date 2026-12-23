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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioIntelligence
import com.example.model.ArpMode
import com.example.model.ChordType
import com.example.model.MusicalScale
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
import com.example.viewmodel.DawEditHelpers
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.PianoPropertyLane
import com.example.viewmodel.SnapGrid
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

@Composable
fun PianoRollScreen(
    state: DawUiState,
    playheadBeat: Float,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val track = state.project.tracks.find { it.id == state.selectedTrackId }
        ?: state.project.tracks.firstOrNull()
        ?: return
    val pattern = state.project.patterns.find { it.id == state.project.activePatternId }
        ?: state.project.patterns.firstOrNull()
        ?: return
    val notes = pattern.notesByTrackId[track.id].orEmpty()
    val ghostNotes = if (state.ghostNotesEnabled) {
        pattern.notesByTrackId.filterKeys { it != track.id }.values.flatten()
    } else emptyList()

    var toolMode by remember { mutableStateOf("DRAW") } // DRAW, SELECT, LENGTH
    var snapMenuOpen by remember { mutableStateOf(false) }
    var scaleMenuOpen by remember { mutableStateOf(false) }
    var chordMenuOpen by remember { mutableStateOf(false) }
    var arpMenuOpen by remember { mutableStateOf(false) }
    var midiToolsMenuOpen by remember { mutableStateOf(false) }
    var trackMenuOpen by remember { mutableStateOf(false) }
    var hZoom by remember { mutableStateOf(1f) }
    var vZoom by remember { mutableStateOf(1f) }

    val midiImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importMidiUri(uri)
    }
    val midiExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        if (uri != null) viewModel.exportMidiUri(uri)
    }

    val minPitch = 24 // C1 (multi-octave FL range)
    val maxPitch = 96 // C7
    val pitchCount = maxPitch - minPitch + 1
    val rowHeightDp = (20f * vZoom).dp
    val beatWidthDp = (74f * hZoom).dp
    val totalBeats = max(16f, pattern.lengthBeats)

    val vScroll = rememberScrollState(initial = 520)
    val hScroll = rememberScrollState()
    val density = LocalDensity.current
    val rowHeightPx = with(density) { rowHeightDp.toPx() }
    val beatWidthPx = with(density) { beatWidthDp.toPx() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
        // Piano Roll Toolbar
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
            Box {
                StudioChipButton(track.name, true, { trackMenuOpen = true }, testTag = "pr_track_select")
                DropdownMenu(expanded = trackMenuOpen, onDismissRequest = { trackMenuOpen = false }) {
                    state.project.tracks.forEach { t ->
                        DropdownMenuItem(text = { Text("${t.name} (${t.instrument.displayName})") }, onClick = {
                            viewModel.selectTrack(t.id); trackMenuOpen = false
                        })
                    }
                }
            }

            listOf("DRAW" to "Draw", "SELECT" to "Select", "LENGTH" to "Length+").forEach { (id, lbl) ->
                StudioChipButton(lbl, toolMode == id, { toolMode = id }, activeColor = StudioCyan, testTag = "pr_tool_$id")
            }

            // Custom Note Color Groups (0..3)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                for (cg in 0..3) {
                    val c = TrackPalette[cg]
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(c)
                            .border(if (state.activeNoteColorGroup == cg) 2.dp else 0.dp, TextPrimary, RoundedCornerShape(4.dp))
                            .clickable {
                                viewModel.setActiveNoteColorGroup(cg)
                                if (state.selectedNoteIds.isNotEmpty()) viewModel.updateSelectedNotesProperty(track.id, colorGroup = cg)
                            }
                    )
                }
            }

            StudioChipButton("Ghost", state.ghostNotesEnabled, { viewModel.toggleGhostNotes() }, activeColor = StudioViolet, testTag = "pr_ghost_btn")

            Box {
                StudioChipButton("Snap: ${state.snapGrid.label}", false, { snapMenuOpen = true }, testTag = "pr_snap")
                DropdownMenu(expanded = snapMenuOpen, onDismissRequest = { snapMenuOpen = false }) {
                    SnapGrid.entries.forEach { g ->
                        DropdownMenuItem(text = { Text(g.label) }, onClick = { viewModel.setSnapGrid(g); snapMenuOpen = false })
                    }
                }
            }

            Box {
                StudioChipButton("Scale: ${state.pianoScale.displayName}", false, { scaleMenuOpen = true }, testTag = "pr_scale")
                DropdownMenu(expanded = scaleMenuOpen, onDismissRequest = { scaleMenuOpen = false }) {
                    MusicalScale.entries.forEach { sc ->
                        DropdownMenuItem(text = { Text(sc.displayName) }, onClick = { viewModel.setScale(sc); scaleMenuOpen = false })
                    }
                }
            }

            Box {
                StudioChipButton("Tools", false, { midiToolsMenuOpen = true }, activeColor = StudioEmerald, testTag = "pr_midi_tools")
                DropdownMenu(expanded = midiToolsMenuOpen, onDismissRequest = { midiToolsMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Quantize to Grid") }, onClick = { viewModel.quantizeTrackNotes(track.id); midiToolsMenuOpen = false })
                    DropdownMenuItem(text = { Text("Humanize Timing & Vel") }, onClick = { viewModel.humanizeTrackNotes(track.id); midiToolsMenuOpen = false })
                    DropdownMenuItem(text = { Text("Strum Chords") }, onClick = { viewModel.strumTrackNotes(track.id); midiToolsMenuOpen = false })
                    DropdownMenuItem(text = { Text("Randomize Within Scale") }, onClick = { viewModel.randomizeTrackNotes(track.id); midiToolsMenuOpen = false })
                    DropdownMenuItem(text = { Text("Chop / Repeat 4x") }, onClick = { viewModel.chopSelectedOrLastNote(track.id, 4); midiToolsMenuOpen = false })
                }
            }

            Box {
                StudioChipButton("Chords", false, { chordMenuOpen = true }, activeColor = StudioViolet, testTag = "pr_chords")
                DropdownMenu(expanded = chordMenuOpen, onDismissRequest = { chordMenuOpen = false }) {
                    ChordType.entries.forEach { ct ->
                        DropdownMenuItem(text = { Text("Insert ${ct.displayName} Chord") }, onClick = {
                            viewModel.insertChord(track.id, 60 + state.scaleRootMidi, ct, playheadBeat.toInt().toFloat()); chordMenuOpen = false
                        })
                    }
                    DropdownMenuItem(text = { Text("4-Bar Chord Progression") }, onClick = {
                        viewModel.insertChordProgression(track.id); chordMenuOpen = false
                    })
                }
            }

            Box {
                StudioChipButton("Arp", false, { arpMenuOpen = true }, activeColor = StudioAmber, testTag = "pr_arp")
                DropdownMenu(expanded = arpMenuOpen, onDismissRequest = { arpMenuOpen = false }) {
                    ArpMode.entries.forEach { mode ->
                        DropdownMenuItem(text = { Text("Arpeggiate (${mode.displayName})") }, onClick = {
                            viewModel.applyArpeggiator(track.id, mode); arpMenuOpen = false
                        })
                    }
                }
            }

            val detectedChord = remember(notes, state.selectedNoteIds, playheadBeat) {
                val selectedPitches = notes.filter { it.id in state.selectedNoteIds }.map { it.pitch }
                val activePitches = if (selectedPitches.size >= 2) selectedPitches else {
                    notes.filter { playheadBeat >= it.startBeat && playheadBeat <= it.startBeat + it.durationBeats }.map { it.pitch }
                }
                AudioIntelligence.detectChordName(activePitches)
            }
            if (detectedChord != "--") {
                Text("Chord: $detectedChord", style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
            }
            StudioChipButton("Gen Melody", false, { viewModel.generateRandomMelodyForTrack(track.id) }, activeColor = StudioEmerald, testTag = "pr_gen_melody")

            StudioChipButton("Zoom-", false, { hZoom = (hZoom - 0.25f).coerceAtLeast(0.5f) })
            StudioChipButton("Zoom+", false, { hZoom = (hZoom + 0.25f).coerceAtMost(2.5f) })
            StudioChipButton("V+", false, { vZoom = if (vZoom > 1.2f) 1f else 1.4f })

            IconButton(onClick = { viewModel.duplicateSelectedNotes(track.id) }, modifier = Modifier.testTag("pr_dup_notes")) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Notes", tint = StudioCyan)
            }
            IconButton(onClick = { viewModel.deleteSelectedOrLastNotes(track.id) }, modifier = Modifier.testTag("pr_del_notes")) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Notes", tint = StudioCrimson)
            }
            IconButton(onClick = { midiImportLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*")) }, modifier = Modifier.testTag("pr_import_midi")) {
                Icon(Icons.Default.FileUpload, contentDescription = "Import MIDI", tint = StudioEmerald)
            }
            IconButton(onClick = { midiExportLauncher.launch("${track.name}.mid") }, modifier = Modifier.testTag("pr_export_midi")) {
                Icon(Icons.Default.FileDownload, contentDescription = "Export MIDI", tint = StudioAmber)
            }
        }

        Spacer(Modifier.height(6.dp))

        // Main Piano Roll Grid + Left Vertical Keys
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
        ) {
            Column(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .verticalScroll(vScroll)
            ) {
                for (p in maxPitch downTo minPitch) {
                    val isBlack = (p % 12) in setOf(1, 3, 6, 8, 10)
                    val inScale = ((p - state.scaleRootMidi) % 12 + 12) % 12 in state.pianoScale.intervals
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeightDp)
                            .background(
                                when {
                                    isBlack -> StudioObsidian
                                    inScale -> TextPrimary
                                    else -> TextMuted
                                }
                            )
                            .border(0.5.dp, StudioBorder)
                            .clickable { viewModel.liveNoteOn(p, 0.85f) },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = DawEditHelpers.noteName(p),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (isBlack) TextPrimary else StudioObsidian,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            val gridHeightDp = rowHeightDp * pitchCount
            val gridWidthDp = beatWidthDp * totalBeats

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(vScroll)
                    .horizontalScroll(hScroll)
            ) {
                Canvas(
                    modifier = Modifier
                        .width(gridWidthDp)
                        .height(gridHeightDp)
                        .pointerInput(notes, toolMode, state.snapGrid, track.id, hZoom, vZoom) {
                            detectTapGestures { offset ->
                                val clickedRow = (offset.y / rowHeightPx).toInt().coerceIn(0, pitchCount - 1)
                                val pitch = maxPitch - clickedRow
                                val rawBeat = (offset.x / beatWidthPx).coerceAtLeast(0f)
                                val existing = notes.find { n ->
                                    n.pitch == pitch && rawBeat >= n.startBeat && rawBeat <= n.startBeat + n.durationBeats
                                }
                                if (existing != null) {
                                    when (toolMode) {
                                        "SELECT" -> viewModel.toggleSelectNote(existing.id)
                                        "LENGTH" -> viewModel.updateNotesForTrack(track.id) { list ->
                                            list.map { if (it.id == existing.id) it.copy(durationBeats = it.durationBeats + state.snapGrid.beats) else it }
                                        }
                                        else -> viewModel.updateNotesForTrack(track.id) { list -> list.filterNot { it.id == existing.id } }
                                    }
                                } else {
                                    val grid = state.snapGrid.beats
                                    val snappedBeat = floor(rawBeat / grid) * grid
                                    viewModel.addNoteToActivePattern(track.id, pitch, snappedBeat, grid.coerceAtLeast(0.25f))
                                    viewModel.liveNoteOn(pitch, 0.85f)
                                }
                            }
                        }
                ) {
                    for (r in 0 until pitchCount) {
                        val p = maxPitch - r
                        val inScale = ((p - state.scaleRootMidi) % 12 + 12) % 12 in state.pianoScale.intervals
                        val isBlack = (p % 12) in setOf(1, 3, 6, 8, 10)
                        val rowBg = when {
                            isBlack -> StudioObsidian
                            inScale -> StudioCard
                            else -> StudioPanel
                        }
                        drawRect(rowBg, Offset(0f, r * rowHeightPx), Size(size.width, rowHeightPx))
                        drawLine(StudioBorder.copy(alpha = 0.35f), Offset(0f, r * rowHeightPx), Offset(size.width, r * rowHeightPx), 0.7.dp.toPx())
                    }

                    val snap = state.snapGrid.beats
                    var b = 0f
                    while (b <= totalBeats) {
                        val x = b * beatWidthPx
                        val isBar = (b % 4f) < 0.01f
                        val isBeat = (b % 1f) < 0.01f
                        drawLine(
                            color = when {
                                isBar -> StudioAmber.copy(alpha = 0.5f)
                                isBeat -> StudioBorder
                                else -> StudioBorder.copy(alpha = 0.25f)
                            },
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = if (isBar) 1.5.dp.toPx() else 0.8.dp.toPx()
                        )
                        b += snap
                    }

                    // Ghost notes from other tracks in active pattern
                    for (gn in ghostNotes) {
                        if (gn.pitch !in minPitch..maxPitch) continue
                        val row = maxPitch - gn.pitch
                        drawRoundRect(
                            color = TextMuted.copy(alpha = 0.18f),
                            topLeft = Offset(gn.startBeat * beatWidthPx, row * rowHeightPx + 3.dp.toPx()),
                            size = Size((gn.durationBeats * beatWidthPx).coerceAtLeast(8f), rowHeightPx - 6.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }

                    // Active Track Notes
                    for (note in notes) {
                        if (note.pitch !in minPitch..maxPitch) continue
                        val row = maxPitch - note.pitch
                        val x = note.startBeat * beatWidthPx
                        val w = (note.durationBeats * beatWidthPx).coerceAtLeast(12f)
                        val y = row * rowHeightPx + 2.dp.toPx()
                        val h = rowHeightPx - 4.dp.toPx()
                        val selected = note.id in state.selectedNoteIds
                        val groupColor = TrackPalette[note.colorGroup % 4]
                        val noteColor = if (selected) StudioCyan else groupColor.copy(alpha = 0.45f + note.velocity * 0.55f)

                        drawRoundRect(noteColor, Offset(x, y), Size(w, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                        drawRoundRect(
                            color = if (selected) TextPrimary else StudioObsidian,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx())
                        )
                    }

                    val px = playheadBeat * beatWidthPx
                    drawLine(StudioEmerald, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Multi-Property Note Lane (Vel / Pan / Pitch / Release / Mod Wheel)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioCard)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.width(86.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("LANE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    PianoPropertyLane.entries.forEach { lane ->
                        StudioChipButton(
                            label = lane.label,
                            selected = state.activePianoPropertyLane == lane,
                            onClick = { viewModel.setActivePianoPropertyLane(lane) },
                            activeColor = StudioCyan
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
            ) {
                Canvas(
                    modifier = Modifier
                        .width(beatWidthDp * totalBeats)
                        .fillMaxHeight()
                        .pointerInput(notes, track.id, state.activePianoPropertyLane, hZoom) {
                            detectTapGestures { offset ->
                                val beat = offset.x / beatWidthPx
                                val norm = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                val target = notes.minByOrNull { abs(it.startBeat - beat) }
                                if (target != null && abs(target.startBeat - beat) < 0.75f) {
                                    viewModel.updateNotesForTrack(track.id) { list ->
                                        list.map {
                                            if (it.id != target.id) it else when (state.activePianoPropertyLane) {
                                                PianoPropertyLane.VELOCITY -> it.copy(velocity = norm.coerceAtLeast(0.1f))
                                                PianoPropertyLane.PAN -> it.copy(pan = norm * 2f - 1f)
                                                PianoPropertyLane.PITCH_MOD -> it.copy(pitchModSemitones = (norm - 0.5f) * 24f)
                                                PianoPropertyLane.RELEASE_RATE -> it.copy(releaseRate = norm.coerceAtLeast(0.05f))
                                                PianoPropertyLane.MOD_WHEEL -> it.copy(modWheel = norm)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    for (note in notes) {
                        val x = note.startBeat * beatWidthPx
                        val normVal = when (state.activePianoPropertyLane) {
                            PianoPropertyLane.VELOCITY -> note.velocity
                            PianoPropertyLane.PAN -> (note.pan + 1f) * 0.5f
                            PianoPropertyLane.PITCH_MOD -> (note.pitchModSemitones + 12f) / 24f
                            PianoPropertyLane.RELEASE_RATE -> note.releaseRate
                            PianoPropertyLane.MOD_WHEEL -> note.modWheel
                        }.coerceIn(0.05f, 1f)
                        val barH = size.height * normVal
                        drawRoundRect(
                            color = if (note.id in state.selectedNoteIds) StudioCyan else TrackPalette[note.colorGroup % 4],
                            topLeft = Offset(x, size.height - barH),
                            size = Size(10.dp.toPx(), barH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}
