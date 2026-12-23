package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.MasteringMetrics
import com.example.audio.MeterReading
import com.example.model.EffectType
import com.example.ui.components.RotaryKnob
import com.example.ui.components.SpectrumAndScopePanel
import com.example.ui.components.StereoPeakMeter
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioViolet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.MasteringPresetTarget
import com.example.viewmodel.MixerPreset

@Composable
fun MasteringScreen(
    state: DawUiState,
    metrics: MasteringMetrics,
    masterMeter: MeterReading,
    spectrum: FloatArray,
    oscilloscope: FloatArray,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val master = state.project.masterChannel
    val limiter = master.effects.find { it.type == EffectType.LIMITER }
    val eq = master.effects.find { it.type == EffectType.PARAMETRIC_EQ }
    val mbComp = master.effects.find { it.type == EffectType.MULTIBAND_COMPRESSOR }
    val refPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.loadReferenceTrackUri(uri, "Reference Track")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mastering Header + LUFS Targets
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = StudioGold)
                    Text("MASTERING SUITE", style = MaterialTheme.typography.titleSmall, color = StudioAmber)
                }
                StudioChipButton(
                    label = "Punchy Master Chain",
                    selected = false,
                    onClick = { viewModel.applyMixerPreset("master", MixerPreset.PUNCHY_MASTER) },
                    activeColor = StudioEmerald,
                    testTag = "master_preset_btn"
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Target:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                MasteringPresetTarget.entries.forEach { preset ->
                    StudioChipButton(
                        label = preset.label,
                        selected = kotlin.math.abs(state.project.targetLufs - preset.targetLufs) < 0.5f,
                        onClick = { viewModel.setTargetLufs(preset.targetLufs) },
                        activeColor = StudioCyan,
                        testTag = "master_lufs_${preset.name}"
                    )
                }
            }
            // Reference Track Mix Comparison
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioChipButton(
                    label = "Load Reference Track",
                    selected = false,
                    onClick = { refPickerLauncher.launch(arrayOf("audio/*")) },
                    activeColor = StudioViolet,
                    testTag = "master_load_ref_btn"
                )
                if (state.referenceTrackName != null) {
                    StudioChipButton(
                        label = if (state.isAuditioningReference) "AUDITION: REF (${state.referenceTrackName})" else "Audition: MY MIX",
                        selected = state.isAuditioningReference,
                        onClick = { viewModel.toggleReferenceAudition() },
                        activeColor = if (state.isAuditioningReference) StudioAmber else StudioEmerald,
                        testTag = "master_ref_toggle_btn"
                    )
                }
            }
        }

        if (metrics.truePeakDb > -0.1f) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioCrimson.copy(alpha = 0.2f))
                    .border(1.dp, StudioCrimson, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = "True Peak Clipping Alert", tint = StudioCrimson)
                Text(
                    text = "CLIPPING ALERT: True Peak ${String.format("%.1f", metrics.truePeakDb)} dBFS exceeds -0.1 dBFS ceiling!",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioCrimson
                )
            }
        }

        // Loudness & Phase Metering Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LoudnessCard("INTEGRATED", String.format("%.1f LUFS", metrics.lufsIntegrated), StudioAmber, Modifier.weight(1f))
            LoudnessCard("SHORT-TERM", String.format("%.1f LUFS", metrics.lufsShortTerm), StudioCyan, Modifier.weight(1f))
            LoudnessCard(
                "TRUE PEAK",
                String.format("%.1f dBFS", metrics.truePeakDb),
                if (metrics.truePeakDb > -0.2f) StudioCrimson else StudioEmerald,
                Modifier.weight(1f)
            )
            LoudnessCard("RMS LEVEL", String.format("%.1f dBFS", metrics.rmsDb), StudioViolet, Modifier.weight(1f))

            // Phase Correlation Bar (-1 .. +1)
            Column(
                modifier = Modifier
                    .weight(1.3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("PHASE CORR", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(String.format("%+.2f", metrics.phaseCorrelation), style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(StudioObsidian)
                ) {
                    val mid = size.width / 2f
                    drawLine(StudioBorder, Offset(mid, 0f), Offset(mid, size.height), 1.5.dp.toPx())
                    val norm = ((metrics.phaseCorrelation + 1f) * 0.5f).coerceIn(0f, 1f)
                    val x = norm * size.width
                    val barColor = if (metrics.phaseCorrelation >= 0f) StudioEmerald else StudioCrimson
                    drawRect(
                        color = barColor,
                        topLeft = Offset(minOf(mid, x), 2.dp.toPx()),
                        size = Size(kotlin.math.abs(x - mid).coerceAtLeast(3.dp.toPx()), size.height - 4.dp.toPx())
                    )
                }
            }
        }

        // Spectrum & Scope + Stereo Output Meter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SpectrumAndScopePanel(
                spectrum = spectrum,
                oscilloscope = oscilloscope,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("OUT", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Spacer(Modifier.height(4.dp))
                StereoPeakMeter(meter = masterMeter, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
            }
        }

        // Master Chain Inline Controls (EQ, Multiband Comp, Mastering Limiter)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Master Parametric EQ
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("MASTER TONAL EQ", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                if (eq == null) {
                    StudioChipButton("+ Insert Master EQ", false, {
                        viewModel.addEffectToChannel("master", EffectType.PARAMETRIC_EQ)
                    }, activeColor = StudioCyan)
                } else {
                    val lg = eq.params["lowGain"] ?: 0f
                    val mg = eq.params["mid2Gain"] ?: 0f
                    val hg = eq.params["highGain"] ?: 0f
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob("LOW", (lg + 12f) / 24f, "${lg.toInt()}dB", {
                            viewModel.updateEffectSlot("master", eq.id, paramKey = "lowGain", paramVal = (it - 0.5f) * 24f)
                        }, accentColor = StudioCyan, bipolar = true, size = 44.dp)
                        RotaryKnob("PRES", (mg + 12f) / 24f, "${mg.toInt()}dB", {
                            viewModel.updateEffectSlot("master", eq.id, paramKey = "mid2Gain", paramVal = (it - 0.5f) * 24f)
                        }, accentColor = StudioCyan, bipolar = true, size = 44.dp)
                        RotaryKnob("AIR", (hg + 12f) / 24f, "${hg.toInt()}dB", {
                            viewModel.updateEffectSlot("master", eq.id, paramKey = "highGain", paramVal = (it - 0.5f) * 24f)
                        }, accentColor = StudioCyan, bipolar = true, size = 44.dp)
                    }
                }
            }

            // Master Multiband Compression
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("MULTIBAND DYNAMICS", style = MaterialTheme.typography.labelMedium, color = StudioViolet)
                if (mbComp == null) {
                    StudioChipButton("+ Insert Multiband", false, {
                        viewModel.addEffectToChannel("master", EffectType.MULTIBAND_COMPRESSOR)
                    }, activeColor = StudioViolet)
                } else {
                    val lg = mbComp.params["lowGain"] ?: 1f
                    val mg = mbComp.params["midGain"] ?: 1f
                    val hg = mbComp.params["highGain"] ?: 1f
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob("LO GR", lg / 2f, String.format("%.1fx", lg), {
                            viewModel.updateEffectSlot("master", mbComp.id, paramKey = "lowGain", paramVal = it * 2f)
                        }, accentColor = StudioViolet, size = 44.dp)
                        RotaryKnob("MID GR", mg / 2f, String.format("%.1fx", mg), {
                            viewModel.updateEffectSlot("master", mbComp.id, paramKey = "midGain", paramVal = it * 2f)
                        }, accentColor = StudioViolet, size = 44.dp)
                        RotaryKnob("HI GR", hg / 2f, String.format("%.1fx", hg), {
                            viewModel.updateEffectSlot("master", mbComp.id, paramKey = "highGain", paramVal = it * 2f)
                        }, accentColor = StudioViolet, size = 44.dp)
                    }
                }
            }

            // Master Bus Output & Limiter
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("MASTERING LIMITER", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
                if (limiter == null) {
                    StudioChipButton("+ Insert Limiter", false, {
                        viewModel.addEffectToChannel("master", EffectType.LIMITER)
                    }, activeColor = StudioAmber)
                } else {
                    val ceil = limiter.params["ceilingDb"] ?: -0.3f
                    val drv = limiter.params["driveDb"] ?: 2f
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RotaryKnob("CEIL", (ceil + 12f) / 12f, String.format("%.1fdB", ceil), {
                            viewModel.updateEffectSlot("master", limiter.id, paramKey = "ceilingDb", paramVal = -12f + it * 12f)
                        }, accentColor = StudioAmber, size = 44.dp)
                        RotaryKnob("DRIVE", drv / 18f, "+${drv.toInt()}dB", {
                            viewModel.updateEffectSlot("master", limiter.id, paramKey = "driveDb", paramVal = it * 18f)
                        }, accentColor = StudioAmber, size = 44.dp)
                        RotaryKnob("OUT", master.volume / 1.25f, "${(master.volume * 100).toInt()}%", {
                            viewModel.setChannelVolume("master", it * 1.25f)
                        }, accentColor = StudioEmerald, size = 44.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LoudnessCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioCard)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextMuted)
        Text(value, style = MaterialTheme.typography.titleSmall, color = accent)
    }
}
