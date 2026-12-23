package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.InstrumentCategory
import com.example.model.InstrumentType
import com.example.model.LfoTarget
import com.example.model.SynthFilterType
import com.example.model.SynthWaveform
import com.example.ui.components.RotaryKnob
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioViolet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RackSynthScreen(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val track = state.project.tracks.find { it.id == state.selectedTrackId }
        ?: state.project.tracks.firstOrNull()
        ?: return

    var subTab by remember { mutableStateOf("INSTRUMENTS") } // INSTRUMENTS, SYNTH, SAMPLES
    var savePresetOpen by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf(track.synthConfig.presetName) }

    val importSampleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importAudioFileToTrack(uri, asSampleLibrary = true) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
        // Sub-navigation Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioChipButton("21 Instruments", subTab == "INSTRUMENTS", { subTab = "INSTRUMENTS" }, testTag = "rack_tab_inst")
            StudioChipButton("Advanced Synth", subTab == "SYNTH", { subTab = "SYNTH" }, activeColor = StudioCyan, testTag = "rack_tab_synth")
            StudioChipButton("Sound Library", subTab == "SAMPLES", { subTab = "SAMPLES" }, activeColor = StudioEmerald, testTag = "rack_tab_samples")
            Spacer(Modifier.weight(1f))
            Text(
                text = "Active: ${track.name}",
                style = MaterialTheme.typography.labelMedium,
                color = StudioAmber
            )
        }

        Spacer(Modifier.height(8.dp))

        when (subTab) {
            "INSTRUMENTS" -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(InstrumentCategory.entries) { cat ->
                        val itemsInCat = InstrumentType.entries.filter { it.category == cat }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(StudioPanel)
                                .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = cat.name.replace("_", " & "),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsInCat.forEach { inst ->
                                    val selected = track.instrument == inst && track.customSamplePath == null
                                    StudioChipButton(
                                        label = inst.displayName,
                                        selected = selected,
                                        onClick = {
                                            viewModel.setTrackInstrument(track.id, inst)
                                            viewModel.liveNoteOn(60, 0.85f)
                                        },
                                        activeColor = StudioAmber,
                                        testTag = "inst_${inst.name}"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            "SYNTH" -> {
                val cfg = track.synthConfig
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Preset Browser
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("SYNTH PRESETS", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            IconButton(onClick = { savePresetOpen = true }, modifier = Modifier.testTag("synth_save_preset")) {
                                Icon(Icons.Default.Save, contentDescription = "Save Synth Preset", tint = StudioAmber)
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (state.customSynthPresets + state.builtInSynthPresets).forEach { preset ->
                                StudioChipButton(
                                    label = preset.presetName,
                                    selected = cfg.presetName == preset.presetName,
                                    onClick = {
                                        viewModel.updateTrackSynthConfig(track.id, preset)
                                        viewModel.liveNoteOn(60, 0.85f)
                                    },
                                    activeColor = StudioCyan
                                )
                            }
                        }
                    }

                    // Oscillators + Unison
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("OSCILLATORS & UNISON", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("OSC 1:", style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                            SynthWaveform.entries.forEach { wf ->
                                StudioChipButton(wf.label, cfg.osc1Waveform == wf, {
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc1Waveform = wf))
                                })
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("OSC 2:", style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                            SynthWaveform.entries.forEach { wf ->
                                StudioChipButton(wf.label, cfg.osc2Waveform == wf, {
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc2Waveform = wf))
                                }, activeColor = StudioCyan)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            RotaryKnob("OSC2 MIX", cfg.osc2Mix, "${(cfg.osc2Mix * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc2Mix = it))
                            })
                            RotaryKnob("UNISON", (cfg.unisonVoices - 1) / 6f, "${cfg.unisonVoices}v", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(unisonVoices = 1 + (it * 6f).toInt()))
                            }, accentColor = StudioCyan)
                            RotaryKnob("DETUNE", cfg.detuneCents / 50f, "${cfg.detuneCents.toInt()}ct", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(detuneCents = it * 50f))
                            }, accentColor = StudioCyan)
                            RotaryKnob("LAYER", cfg.layerMix, "${(cfg.layerMix * 100).toInt()}%", {
                                val nextLayer = cfg.layerInstrument ?: InstrumentType.PADS
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(layerInstrument = nextLayer, layerMix = it))
                            }, accentColor = StudioViolet)
                        }
                    }

                    // ADSR Envelope + Live ADSR Curve
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("AMP ADSR ENVELOPE", style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioObsidian)
                        ) {
                            val atkX = (cfg.attackSec / 1.5f).coerceIn(0.02f, 0.35f) * size.width
                            val decX = atkX + (cfg.decaySec / 2.0f).coerceIn(0.05f, 0.35f) * size.width
                            val susY = (1f - cfg.sustainLevel) * size.height * 0.85f + 4.dp.toPx()
                            val relX = (decX + (cfg.releaseSec / 2.0f).coerceIn(0.05f, 0.30f) * size.width).coerceAtMost(size.width)
                            val path = Path().apply {
                                moveTo(0f, size.height)
                                lineTo(atkX, 6.dp.toPx())
                                lineTo(decX, susY)
                                lineTo(decX + (relX - decX) * 0.35f, susY)
                                lineTo(relX, size.height)
                            }
                            drawPath(path, color = StudioEmerald, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            RotaryKnob("ATK", (cfg.attackSec / 1.5f).coerceIn(0f, 1f), "${(cfg.attackSec * 1000).toInt()}ms", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(attackSec = 0.002f + it * 1.5f))
                            }, accentColor = StudioEmerald)
                            RotaryKnob("DEC", (cfg.decaySec / 2f).coerceIn(0f, 1f), "${(cfg.decaySec * 1000).toInt()}ms", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(decaySec = 0.02f + it * 2f))
                            }, accentColor = StudioEmerald)
                            RotaryKnob("SUS", cfg.sustainLevel, "${(cfg.sustainLevel * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(sustainLevel = it))
                            }, accentColor = StudioEmerald)
                            RotaryKnob("REL", (cfg.releaseSec / 2f).coerceIn(0f, 1f), "${(cfg.releaseSec * 1000).toInt()}ms", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(releaseSec = 0.02f + it * 2f))
                            }, accentColor = StudioEmerald)
                        }
                    }

                    // Filter & LFO Modulation
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("FILTER & LFO MODULATION", style = MaterialTheme.typography.labelMedium, color = StudioViolet)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SynthFilterType.entries.forEach { ft ->
                                StudioChipButton(ft.label, cfg.filterType == ft, {
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(filterType = ft))
                                }, activeColor = StudioViolet)
                            }
                            LfoTarget.entries.forEach { lt ->
                                StudioChipButton("LFO:${lt.label}", cfg.lfoTarget == lt, {
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(lfoTarget = lt))
                                }, activeColor = StudioAmber)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            RotaryKnob("CUTOFF", ((cfg.cutoffHz - 80f) / 14000f).coerceIn(0f, 1f), "${cfg.cutoffHz.toInt()}Hz", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(cutoffHz = 80f + it * 14000f))
                            }, accentColor = StudioViolet)
                            RotaryKnob("RESO", cfg.resonance, "${(cfg.resonance * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(resonance = it * 0.9f))
                            }, accentColor = StudioViolet)
                            RotaryKnob("ENV AMT", cfg.filterEnvAmount, "${(cfg.filterEnvAmount * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(filterEnvAmount = it))
                            }, accentColor = StudioViolet)
                            RotaryKnob("LFO HZ", (cfg.lfoRateHz / 15f).coerceIn(0f, 1f), String.format("%.1fHz", cfg.lfoRateHz), {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(lfoRateHz = 0.1f + it * 14.9f))
                            }, accentColor = StudioAmber)
                            RotaryKnob("LFO AMT", cfg.lfoDepth, "${(cfg.lfoDepth * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(lfoDepth = it))
                            }, accentColor = StudioAmber)
                        }
                    }
                }
            }

            "SAMPLES" -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("BUILTIN & USER SAMPLES (WAV/MP3/M4A)", style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
                        StudioChipButton(
                            label = "+ Import WAV/MP3",
                            selected = true,
                            onClick = { importSampleLauncher.launch(arrayOf("audio/*")) },
                            activeColor = StudioEmerald,
                            testTag = "sample_import_btn"
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.sampleLibrary, key = { it.id }) { sample ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioCard)
                                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    val key = sample.filePath ?: sample.builtInKey ?: return@IconButton
                                    viewModel.audioEngine.triggerSamplePreview(key)
                                }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Preview Sample", tint = StudioCyan)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sample.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text(
                                        text = sample.category + (sample.bpm?.let { " • ${it.toInt()} BPM" } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                                StudioChipButton(
                                    label = "Load Track",
                                    selected = false,
                                    onClick = { viewModel.assignSampleToTrack(track.id, sample) },
                                    activeColor = StudioAmber
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (savePresetOpen) {
        AlertDialog(
            onDismissRequest = { savePresetOpen = false },
            containerColor = StudioPanel,
            title = { Text("Save Custom Synth Preset", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("Preset Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                StudioChipButton("Save", true, {
                    val named = track.synthConfig.copy(presetName = presetNameInput.ifBlank { "Custom Synth" })
                    viewModel.updateTrackSynthConfig(track.id, named)
                    viewModel.saveCustomSynthPreset(named)
                    savePresetOpen = false
                })
            },
            dismissButton = {
                StudioChipButton("Cancel", false, { savePresetOpen = false })
            }
        )
    }
}
