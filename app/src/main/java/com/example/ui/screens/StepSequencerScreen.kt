package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DrumKitType
import com.example.model.DrumLane
import com.example.model.SampleLibraryItem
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackPalette
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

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

    var kitMenuOpen by remember { mutableStateOf(false) }
    var fillMenuOpen by remember { mutableStateOf(false) }
    var patternMenuOpen by remember { mutableStateOf(false) }
    var samplePickerLaneId by remember { mutableStateOf<String?>(null) }

    val horizontalScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
        // Sequencer Toolbar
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
            // Pattern Selector
            Box {
                StudioChipButton(
                    label = pattern.name,
                    selected = true,
                    onClick = { patternMenuOpen = true },
                    testTag = "seq_pattern_dropdown"
                )
                DropdownMenu(expanded = patternMenuOpen, onDismissRequest = { patternMenuOpen = false }) {
                    state.project.patterns.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.name) },
                            onClick = {
                                viewModel.selectPattern(p.id)
                                patternMenuOpen = false
                            }
                        )
                    }
                }
            }

            IconButton(
                onClick = { viewModel.createNewPattern() },
                modifier = Modifier.testTag("seq_new_pattern")
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Pattern", tint = StudioAmber)
            }
            IconButton(
                onClick = { viewModel.duplicateActivePattern() },
                modifier = Modifier.testTag("seq_duplicate_pattern")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Pattern", tint = StudioCyan)
            }
            IconButton(
                onClick = { viewModel.chainActivePatternToPlaylist() },
                modifier = Modifier.testTag("seq_chain_pattern")
            ) {
                Icon(Icons.Default.PlaylistAdd, contentDescription = "Chain Pattern to Playlist", tint = StudioEmerald)
            }

            // Step Count 16 / 32 / 64
            listOf(16, 32, 64).forEach { count ->
                StudioChipButton(
                    label = "${count}ST",
                    selected = pattern.stepCount == count,
                    onClick = { viewModel.setPatternStepCount(count) },
                    activeColor = StudioCyan,
                    testTag = "seq_steps_$count"
                )
            }

            // Drum Kit Dropdown
            Box {
                StudioChipButton(
                    label = pattern.kitType.displayName,
                    selected = false,
                    onClick = { kitMenuOpen = true },
                    testTag = "seq_kit_dropdown"
                )
                DropdownMenu(expanded = kitMenuOpen, onDismissRequest = { kitMenuOpen = false }) {
                    DrumKitType.entries.forEach { kit ->
                        DropdownMenuItem(
                            text = { Text(kit.displayName) },
                            onClick = {
                                viewModel.setPatternKit(kit)
                                kitMenuOpen = false
                            }
                        )
                    }
                }
            }

            // Beat Fill Presets
            Box {
                StudioChipButton(
                    label = "Beat Fill",
                    selected = false,
                    onClick = { fillMenuOpen = true },
                    testTag = "seq_fill_preset"
                )
                DropdownMenu(expanded = fillMenuOpen, onDismissRequest = { fillMenuOpen = false }) {
                    listOf("Four on Floor", "Trap Bounce", "Clear All").forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset) },
                            onClick = {
                                viewModel.fillDrumBeatPreset(preset)
                                fillMenuOpen = false
                            }
                        )
                    }
                }
            }

            // Swing Control
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(150.dp)
            ) {
                Text(
                    "SWG ${(pattern.swing * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Slider(
                    value = pattern.swing,
                    onValueChange = { viewModel.setPatternSwing(it) },
                    valueRange = 0f..0.75f,
                    colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Step Sequencer Grid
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
    }

    // Custom sample assignment menu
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
}

@Composable
private fun DrumLaneRow(
    lane: DrumLane,
    stepCount: Int,
    activeStep: Int,
    accent: androidx.compose.ui.graphics.Color,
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
        // Channel Strip Header
        Row(
            modifier = Modifier.width(210.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onTriggerPreview)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = lane.customName,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (lane.muted) TextMuted else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            RotaryKnob(
                label = "VOL",
                value = lane.volume,
                valueText = "${(lane.volume * 100).toInt()}%",
                onValueChange = onVolumeChange,
                accentColor = accent,
                size = 38.dp
            )
            RotaryKnob(
                label = "PT",
                value = (lane.pitchSemitones + 12f) / 24f,
                valueText = "${lane.pitchSemitones.toInt()}st",
                onValueChange = { onPitchChange((it - 0.5f) * 24f) },
                accentColor = StudioCyan,
                bipolar = true,
                size = 38.dp
            )
        }

        Spacer(Modifier.width(8.dp))

        // Step Pads (grouped in 4s)
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(horizontalScroll),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (i in 0 until stepCount) {
                val active = lane.steps.getOrNull(i)?.active == true
                val isCurrent = i == activeStep
                val beatGroup = (i / 4) % 2 == 0
                val baseBg = if (beatGroup) StudioCardElevated else StudioObsidian
                val padColor = when {
                    active && isCurrent -> StudioAmber
                    active -> accent
                    isCurrent -> StudioCyan.copy(alpha = 0.35f)
                    else -> baseBg
                }
                if (i > 0 && i % 4 == 0) {
                    Spacer(Modifier.width(4.dp))
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = 34.dp, height = 46.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(padColor)
                        .border(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = if (isCurrent) StudioAmber else StudioBorder,
                            shape = RoundedCornerShape(5.dp)
                        )
                        .clickable { onToggleStep(i) },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "${i + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                        ),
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
    androidx.compose.material3.AlertDialog(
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
        confirmButton = {
            StudioChipButton("Close", false, onDismiss)
        }
    )
}
