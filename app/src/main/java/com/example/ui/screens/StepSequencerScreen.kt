package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DrumKitType
import com.example.model.DrumLane
import com.example.model.InstrumentType
import com.example.model.SampleLibraryItem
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
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackPalette
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.StudioWorkspace

@Composable
fun StepSequencerScreen(
    state: DawUiState,
    activeStep: Int,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val pattern = state.project.patterns.find { it.id == state.project.activePatternId }
        ?: state.project.patterns.firstOrNull()
        ?: return

    var rackMode by remember { mutableStateOf("STEPS") } // STEPS, CHANNELS
    var kitMenuOpen by remember { mutableStateOf(false) }
    var fillMenuOpen by remember { mutableStateOf(false) }
    var patternMenuOpen by remember { mutableStateOf(false) }
    var addChanMenuOpen by remember { mutableStateOf(false) }
    var samplePickerLaneId by remember { mutableStateOf<String?>(null) }
    var editChannelTrack by remember { mutableStateOf<StudioTrack?>(null) }
    var editName by remember { mutableStateOf("") }
    var editGroup by remember { mutableStateOf("") }

    val horizontalScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
        // Channel Rack & Step Sequencer Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioChipButton("Drum Steps", rackMode == "STEPS", { rackMode = "STEPS" }, activeColor = StudioAmber, testTag = "rack_mode_steps")
            StudioChipButton("All Channels (${state.project.tracks.size})", rackMode == "CHANNELS", { rackMode = "CHANNELS" }, activeColor = StudioViolet, testTag = "rack_mode_channels")

            Box {
                StudioChipButton(pattern.name, true, { patternMenuOpen = true }, testTag = "seq_pattern_dropdown")
                DropdownMenu(expanded = patternMenuOpen, onDismissRequest = { patternMenuOpen = false }) {
                    state.project.patterns.forEach { p ->
                        DropdownMenuItem(text = { Text(p.name) }, onClick = {
                            viewModel.selectPattern(p.id); patternMenuOpen = false
                        })
                    }
                }
            }

            IconButton(onClick = { viewModel.createNewPattern() }, modifier = Modifier.testTag("seq_new_pattern")) {
                Icon(Icons.Default.Add, contentDescription = "New Pattern", tint = StudioAmber)
            }
            IconButton(onClick = { viewModel.duplicateActivePattern() }, modifier = Modifier.testTag("seq_duplicate_pattern")) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Pattern", tint = StudioCyan)
            }
            IconButton(onClick = { viewModel.chainActivePatternToPlaylist() }, modifier = Modifier.testTag("seq_chain_pattern")) {
                Icon(Icons.Default.PlaylistAdd, contentDescription = "Chain Pattern to Playlist", tint = StudioEmerald)
            }

            Box {
                StudioChipButton("+ Channel", false, { addChanMenuOpen = true }, activeColor = StudioEmerald, testTag = "rack_add_channel")
                DropdownMenu(expanded = addChanMenuOpen, onDismissRequest = { addChanMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Instrument Channel") }, onClick = {
                        viewModel.addTrack(TrackType.INSTRUMENT, InstrumentType.SYNTHESIZER); addChanMenuOpen = false
                    })
                    DropdownMenuItem(text = { Text("Sampler Channel") }, onClick = {
                        viewModel.addTrack(TrackType.SAMPLER); addChanMenuOpen = false
                    })
                    DropdownMenuItem(text = { Text("Layer Channel (Stack)") }, onClick = {
                        viewModel.addTrack(TrackType.LAYER); addChanMenuOpen = false
                    })
                    DropdownMenuItem(text = { Text("Drum Rack") }, onClick = {
                        viewModel.addTrack(TrackType.DRUMS, InstrumentType.DRUMS); addChanMenuOpen = false
                    })
                }
            }

            if (rackMode == "STEPS") {
                listOf(16, 32, 64).forEach { count ->
                    StudioChipButton("${count}ST", pattern.stepCount == count, { viewModel.setPatternStepCount(count) }, activeColor = StudioCyan, testTag = "seq_steps_$count")
                }

                Box {
                    StudioChipButton(pattern.kitType.displayName, false, { kitMenuOpen = true }, testTag = "seq_kit_dropdown")
                    DropdownMenu(expanded = kitMenuOpen, onDismissRequest = { kitMenuOpen = false }) {
                        DrumKitType.entries.forEach { kit ->
                            DropdownMenuItem(text = { Text(kit.displayName) }, onClick = {
                                viewModel.setPatternKit(kit); kitMenuOpen = false
                            })
                        }
                    }
                }

                Box {
                    StudioChipButton("Beat Fill", false, { fillMenuOpen = true }, testTag = "seq_fill_preset")
                    DropdownMenu(expanded = fillMenuOpen, onDismissRequest = { fillMenuOpen = false }) {
                        listOf("Four on Floor", "Trap Bounce", "Clear All").forEach { preset ->
                            DropdownMenuItem(text = { Text(preset) }, onClick = {
                                viewModel.fillDrumBeatPreset(preset); fillMenuOpen = false
                            })
                        }
                    }
                }
                StudioChipButton("Euclidean", false, { viewModel.generateEuclideanDrumBeat() }, activeColor = StudioEmerald, testTag = "seq_euclidean_btn")

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(145.dp)) {
                    Text("SWG ${(pattern.swing * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Slider(
                        value = pattern.swing,
                        onValueChange = { viewModel.setPatternSwing(it) },
                        valueRange = 0f..0.75f,
                        colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (rackMode == "STEPS") {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(pattern.drumLanes, key = { it.id }) { lane ->
                    val laneIdx = pattern.drumLanes.indexOf(lane)
                    val accent = TrackPalette[laneIdx % TrackPalette.size]
                    DrumLaneRow(
                        lane = lane,
                        stepCount = pattern.stepCount,
                        activeStep = activeStep,
                        accent = accent,
                        horizontalScroll = horizontalScroll,
                        onTriggerPreview = {
                            val drumTrack = state.project.tracks.firstOrNull() ?: return@DrumLaneRow
                            viewModel.audioEngine.triggerLiveDrum(
                                drumTrack.id, lane.voiceType, pattern.kitType,
                                lane.volume, lane.pitchSemitones, lane.pan, lane.customSamplePath
                            )
                        },
                        onToggleStep = { stepIdx -> viewModel.toggleDrumStep(lane.id, stepIdx) },
                        onToggleMute = { viewModel.updateDrumLane(lane.id, muted = !lane.muted) },
                        onToggleSolo = { viewModel.updateDrumLane(lane.id, solo = !lane.solo) },
                        onVolumeChange = { viewModel.updateDrumLane(lane.id, volume = it) },
                        onPitchChange = { viewModel.updateDrumLane(lane.id, pitch = it) },
                        onPickSample = { samplePickerLaneId = lane.id }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(state.project.tracks, key = { it.id }) { track ->
                    ChannelRackTrackRow(
                        track = track,
                        allTracks = state.project.tracks,
                        state = state,
                        viewModel = viewModel,
                        onEdit = {
                            editChannelTrack = track
                            editName = track.name
                            editGroup = track.groupName
                        }
                    )
                }
            }
        }
    }

    if (samplePickerLaneId != null) {
        SampleAssignDialog(
            samples = state.sampleLibrary,
            onSelect = { sample ->
                viewModel.assignSampleToDrumLane(samplePickerLaneId!!, sample)
                samplePickerLaneId = null
            },
            onDismiss = { samplePickerLaneId = null }
        )
    }

    if (editChannelTrack != null) {
        val t = editChannelTrack!!
        AlertDialog(
            onDismissRequest = { editChannelTrack = null },
            containerColor = StudioPanel,
            title = { Text("Channel Settings", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Channel Name") })
                    OutlinedTextField(value = editGroup, onValueChange = { editGroup = it }, label = { Text("Group Tag") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TrackPalette.forEachIndexed { idx, col ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(col)
                                    .clickable { viewModel.renameTrack(t.id, editName, editGroup, idx) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                StudioChipButton("Save", true, {
                    viewModel.renameTrack(t.id, editName, editGroup)
                    editChannelTrack = null
                })
            },
            dismissButton = { StudioChipButton("Cancel", false, { editChannelTrack = null }) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChannelRackTrackRow(
    track: StudioTrack,
    allTracks: List<StudioTrack>,
    state: DawUiState,
    viewModel: DawViewModel,
    onEdit: () -> Unit
) {
    val accent = TrackPalette[track.colorIndex % TrackPalette.size]
    val mixer = viewModel.getMixerChannel(track.mixerChannelId)
    val selected = state.selectedTrackId == track.id
    var insertMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(1.dp, if (selected) accent else StudioBorder, RoundedCornerShape(8.dp))
            .clickable { viewModel.selectTrack(track.id) }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.width(4.dp).height(36.dp).background(accent, RoundedCornerShape(2.dp)))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.type.label} • Group: ${track.groupName}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            StudioChipButton("M", mixer.muted, { viewModel.toggleChannelMute(track.mixerChannelId) }, activeColor = StudioCrimson)
            StudioChipButton("S", mixer.solo, { viewModel.toggleChannelSolo(track.mixerChannelId) }, activeColor = StudioCyan)
            RotaryKnob("VOL", mixer.volume / 1.25f, "${(mixer.volume * 100).toInt()}%", {
                viewModel.setChannelVolume(track.mixerChannelId, it * 1.25f)
            }, accentColor = accent, size = 36.dp)
            RotaryKnob("PAN", (mixer.pan + 1f) * 0.5f, if (mixer.pan < -0.05f) "L" else if (mixer.pan > 0.05f) "R" else "C", {
                viewModel.setChannelPan(track.mixerChannelId, it * 2f - 1f)
            }, accentColor = StudioCyan, bipolar = true, size = 36.dp)

            Box {
                val insLabel = if (track.mixerChannelId == "master") "Mst" else "Ins ${mixer.insertNumber}"
                StudioChipButton(insLabel, false, { insertMenu = true }, activeColor = StudioEmerald)
                DropdownMenu(expanded = insertMenu, onDismissRequest = { insertMenu = false }) {
                    DropdownMenuItem(text = { Text("Master") }, onClick = {
                        viewModel.assignTrackMixerInsert(track.id, "master"); insertMenu = false
                    })
                    state.project.mixerChannels.values.sortedBy { it.insertNumber }.forEach { ch ->
                        DropdownMenuItem(text = { Text("Insert ${ch.insertNumber}: ${ch.name}") }, onClick = {
                            viewModel.assignTrackMixerInsert(track.id, ch.id); insertMenu = false
                        })
                    }
                }
            }

            StudioChipButton("Piano", false, {
                viewModel.selectTrack(track.id)
                viewModel.setWorkspace(StudioWorkspace.PIANO_ROLL)
            }, activeColor = StudioAmber)
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Edit Channel", tint = TextMuted)
            }
        }

        if (track.type == TrackType.LAYER) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Layer Children:", style = MaterialTheme.typography.labelSmall, color = StudioViolet, modifier = Modifier.align(Alignment.CenterVertically))
                allTracks.filter { it.id != track.id && it.type != TrackType.LAYER }.forEach { child ->
                    StudioChipButton(
                        label = child.name,
                        selected = child.id in track.layerChildTrackIds,
                        onClick = { viewModel.toggleLayerChild(track.id, child.id) },
                        activeColor = StudioViolet
                    )
                }
            }
        }
    }
}

@Composable
private fun DrumLaneRow(
    lane: DrumLane,
    stepCount: Int,
    activeStep: Int,
    accent: Color,
    horizontalScroll: androidx.compose.foundation.ScrollState,
    onTriggerPreview: () -> Unit,
    onToggleStep: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onPickSample: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioCard)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.width(210.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.width(4.dp).height(48.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onTriggerPreview)
                    .padding(horizontal = 4.dp)
            ) {
                Text(lane.customName, style = MaterialTheme.typography.titleSmall, color = if (lane.muted) TextMuted else TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (lane.customSamplePath != null) "Custom Sample" else "Tap to audition",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextMuted,
                    maxLines = 1,
                    modifier = Modifier.clickable(onClick = onPickSample)
                )
            }
            StudioChipButton("M", lane.muted, onToggleMute, activeColor = StudioCrimson)
            StudioChipButton("S", lane.solo, onToggleSolo, activeColor = StudioCyan)
            RotaryKnob("VOL", lane.volume, "${(lane.volume * 100).toInt()}%", onVolumeChange, accentColor = accent, size = 38.dp)
            RotaryKnob("PT", (lane.pitchSemitones + 12f) / 24f, "${lane.pitchSemitones.toInt()}st", { onPitchChange((it - 0.5f) * 24f) }, accentColor = StudioCyan, bipolar = true, size = 38.dp)
        }

        Spacer(Modifier.width(8.dp))

        Row(
            modifier = Modifier.weight(1f).horizontalScroll(horizontalScroll),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (i in 0 until stepCount) {
                val active = lane.steps.getOrNull(i)?.active == true
                val isCurrent = i == activeStep
                val beatGroup = (i / 4) % 2 == 0
                val padColor = when {
                    active && isCurrent -> StudioAmber
                    active -> accent
                    isCurrent -> StudioCyan.copy(alpha = 0.35f)
                    beatGroup -> StudioCardElevated
                    else -> StudioObsidian
                }
                if (i > 0 && i % 4 == 0) Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = 34.dp, height = 46.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(padColor)
                        .border(if (isCurrent) 2.dp else 1.dp, if (isCurrent) StudioAmber else StudioBorder, RoundedCornerShape(5.dp))
                        .clickable { onToggleStep(i) },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "${i + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal),
                        color = if (active) StudioObsidian else TextMuted,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SampleAssignDialog(
    samples: List<SampleLibraryItem>,
    onSelect: (SampleLibraryItem) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Assign Sample to Drum Lane", color = TextPrimary) },
        text = {
            LazyColumn(modifier = Modifier.height(280.dp)) {
                items(samples) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onSelect(item) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(item.name, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(item.category, color = StudioAmber, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = { StudioChipButton("Close", false, onDismiss) }
    )
}
