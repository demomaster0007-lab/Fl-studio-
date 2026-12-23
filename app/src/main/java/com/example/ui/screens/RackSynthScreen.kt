package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.InstrumentCategory
import com.example.model.InstrumentType
import com.example.model.LfoTarget
import com.example.model.ModDestination
import com.example.model.ModSource
import com.example.model.SynthEngineMode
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

    val importSampleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importAudioFileToTrack(uri, asSampleLibrary = true)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
    ) {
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
            StudioChipButton("6 Synth Engines", subTab == "SYNTH", { subTab = "SYNTH" }, activeColor = StudioCyan, testTag = "rack_tab_synth")
            StudioChipButton("Sound Library", subTab == "SAMPLES", { subTab = "SAMPLES" }, activeColor = StudioEmerald, testTag = "rack_tab_samples")
            Spacer(Modifier.weight(1f))
            Text("Active: ${track.name}", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
        }

        Spacer(Modifier.height(8.dp))

        when (subTab) {
            "INSTRUMENTS" -> {
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Text(cat.name.replace("_", " & "), style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    // Engine Mode & Preset Browser
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("SYNTH ENGINE & PRESETS", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            IconButton(onClick = { savePresetOpen = true }, modifier = Modifier.testTag("synth_save_preset")) {
                                Icon(Icons.Default.Save, contentDescription = "Save Synth Preset", tint = StudioAmber)
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SynthEngineMode.entries.forEach { mode ->
                                StudioChipButton(
                                    label = mode.label,
                                    selected = cfg.engineMode == mode,
                                    onClick = { viewModel.updateTrackSynthConfig(track.id, cfg.copy(engineMode = mode)) },
                                    activeColor = StudioAmber,
                                    testTag = "synth_engine_${mode.name}"
                                )
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

                    // Oscillators, Engine Params & Portamento
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("OSCILLATORS • ${cfg.engineMode.label.uppercase()}", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RotaryKnob("OSC2 MIX", cfg.osc2Mix, "${(cfg.osc2Mix * 100).toInt()}%", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc2Mix = it))
                            })
                            RotaryKnob("UNISON", (cfg.unisonVoices - 1) / 6f, "${cfg.unisonVoices}v", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(unisonVoices = 1 + (it * 6f).toInt()))
                            }, accentColor = StudioCyan)
                            RotaryKnob("DETUNE", cfg.detuneCents / 50f, "${cfg.detuneCents.toInt()}ct", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(detuneCents = it * 50f))
                            }, accentColor = StudioCyan)
                            StudioChipButton("Portamento", cfg.portamentoEnabled, {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(portamentoEnabled = !cfg.portamentoEnabled))
                            }, activeColor = StudioEmerald)
                            RotaryKnob("GLIDE", (cfg.glideSec / 0.5f).coerceIn(0f, 1f), "${(cfg.glideSec * 1000).toInt()}ms", {
                                viewModel.updateTrackSynthConfig(track.id, cfg.copy(glideSec = it * 0.5f))
                            }, accentColor = StudioEmerald)

                            when (cfg.engineMode) {
                                SynthEngineMode.THREE_X_OSC -> {
                                    RotaryKnob("OSC3 MIX", cfg.osc3Mix, "${(cfg.osc3Mix * 100).toInt()}%", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc3Mix = it))
                                    }, accentColor = StudioAmber)
                                    RotaryKnob("OSC3 ST", (cfg.osc3Semitones + 24) / 48f, "${cfg.osc3Semitones}st", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(osc3Semitones = ((it * 48f) - 24).toInt()))
                                    }, bipolar = true, accentColor = StudioAmber)
                                }
                                SynthEngineMode.WAVETABLE -> {
                                    RotaryKnob("WT POS", cfg.wavetablePos, "${(cfg.wavetablePos * 100).toInt()}%", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(wavetablePos = it))
                                    }, accentColor = StudioViolet)
                                }
                                SynthEngineMode.FM_SYNTH -> {
                                    RotaryKnob("FM RATIO", (cfg.fmRatio - 0.5f) / 7.5f, String.format("%.1fx", cfg.fmRatio), {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(fmRatio = 0.5f + it * 7.5f))
                                    }, accentColor = StudioViolet)
                                    RotaryKnob("FM IDX", (cfg.fmIndex / 8f).coerceIn(0f, 1f), String.format("%.1f", cfg.fmIndex), {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(fmIndex = it * 8f))
                                    }, accentColor = StudioAmber)
                                }
                                SynthEngineMode.ADDITIVE -> {
                                    RotaryKnob("TILT", cfg.additiveTilt, "${(cfg.additiveTilt * 100).toInt()}%", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(additiveTilt = it))
                                    }, accentColor = StudioCyan)
                                }
                                SynthEngineMode.GRANULAR -> {
                                    RotaryKnob("GRAIN MS", ((cfg.grainSizeMs - 10f) / 140f).coerceIn(0f, 1f), "${cfg.grainSizeMs.toInt()}ms", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(grainSizeMs = 10f + it * 140f))
                                    }, accentColor = StudioEmerald)
                                    RotaryKnob("SCATTER", cfg.grainScatter, "${(cfg.grainScatter * 100).toInt()}%", {
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(grainScatter = it))
                                    }, accentColor = StudioViolet)
                                }
                                SynthEngineMode.SUBTRACTIVE -> {
                                    RotaryKnob("LAYER", cfg.layerMix, "${(cfg.layerMix * 100).toInt()}%", {
                                        val nextLayer = cfg.layerInstrument ?: InstrumentType.PADS
                                        viewModel.updateTrackSynthConfig(track.id, cfg.copy(layerInstrument = nextLayer, layerMix = it))
                                    }, accentColor = StudioViolet)
                                }
                            }
                        }
                    }

                    // ADSR Envelope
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
                            modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(6.dp)).background(StudioObsidian)
                        ) {
                            val atkX = (cfg.attackSec / 1.5f).coerceIn(0.02f, 0.35f) * size.width
                            val decX = atkX + (cfg.decaySec / 2.0f).coerceIn(0.05f, 0.35f) * size.width
                            val susY = (1f - cfg.sustainLevel) * size.height * 0.85f + 4.dp.toPx()
                            val relX = (decX + (cfg.releaseSec / 2.0f).coerceIn(0.05f, 0.30f) * size.width).coerceAtMost(size.width)
                            val path = Path().apply {
                                moveTo(0f, size.height); lineTo(atkX, 6.dp.toPx()); lineTo(decX, susY)
                                lineTo(decX + (relX - decX) * 0.35f, susY); lineTo(relX, size.height)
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

                    // Filter, LFO & 3-Slot Modulation Matrix
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("FILTER, LFO & MOD MATRIX", style = MaterialTheme.typography.labelMedium, color = StudioViolet)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        cfg.modMatrix.forEachIndexed { idx, slot ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("MOD ${idx + 1}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                StudioChipButton(slot.source.label, true, {
                                    val nextSrc = ModSource.entries[(ModSource.entries.indexOf(slot.source) + 1) % ModSource.entries.size]
                                    val updated = cfg.modMatrix.toMutableList().apply { set(idx, slot.copy(source = nextSrc)) }
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(modMatrix = updated))
                                }, activeColor = StudioCyan)
                                Text("→", color = TextMuted)
                                StudioChipButton(slot.destination.label, true, {
                                    val nextDst = ModDestination.entries[(ModDestination.entries.indexOf(slot.destination) + 1) % ModDestination.entries.size]
                                    val updated = cfg.modMatrix.toMutableList().apply { set(idx, slot.copy(destination = nextDst)) }
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(modMatrix = updated))
                                }, activeColor = StudioViolet)
                                RotaryKnob("AMT", (slot.amount + 1f) * 0.5f, "${(slot.amount * 100).toInt()}%", { v ->
                                    val updated = cfg.modMatrix.toMutableList().apply { set(idx, slot.copy(amount = v * 2f - 1f)) }
                                    viewModel.updateTrackSynthConfig(track.id, cfg.copy(modMatrix = updated))
                                }, bipolar = true, accentColor = StudioAmber, size = 34.dp)
                            }
                        }
                    }
                }
            }

            "SAMPLES" -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("BUILTIN & USER SAMPLES", style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
                        StudioChipButton("+ Import WAV/MP3", true, { importSampleLauncher.launch(arrayOf("audio/*")) }, activeColor = StudioEmerald, testTag = "sample_import_btn")
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    Text(sample.category + (sample.bpm?.let { " • ${it.toInt()} BPM" } ?: ""), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                IconButton(onClick = { viewModel.openSampleInAudioEditor(sample) }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit in Edison", tint = StudioAmber)
                                }
                                StudioChipButton("Load", false, { viewModel.assignSampleToTrack(track.id, sample) }, activeColor = StudioAmber)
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
            text = { OutlinedTextField(value = presetNameInput, onValueChange = { presetNameInput = it }, label = { Text("Preset Name") }, singleLine = true) },
            confirmButton = {
                StudioChipButton("Save", true, {
                    val named = track.synthConfig.copy(presetName = presetNameInput.ifBlank { "Custom Synth" })
                    viewModel.updateTrackSynthConfig(track.id, named)
                    viewModel.saveCustomSynthPreset(named)
                    savePresetOpen = false
                })
            },
            dismissButton = { StudioChipButton("Cancel", false, { savePresetOpen = false }) }
        )
    }
}
