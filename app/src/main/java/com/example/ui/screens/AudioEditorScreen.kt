package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import kotlin.math.max

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioEditorScreen(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val ed = state.edisonState
    var pitchSemitones by remember(ed.filePath, ed.builtInKey) { mutableStateOf(0f) }
    var stretchRatio by remember(ed.filePath, ed.builtInKey) { mutableStateOf(1f) }
    val hasSamples = ed.samplesMono.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Edison Header & Zoom
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = StudioCyan)
            Text("EDISON AUDIO EDITOR: ${ed.title}", style = MaterialTheme.typography.titleSmall, color = StudioAmber)
            StudioChipButton(
                label = "Audition",
                selected = hasSamples,
                onClick = { viewModel.edisonAudition() },
                activeColor = StudioEmerald,
                testTag = "edison_audition_btn"
            )
            listOf(1f, 2f, 4f, 8f).forEach { z ->
                StudioChipButton(
                    label = "${z.toInt()}x",
                    selected = ed.zoom == z,
                    onClick = { viewModel.setAudioEditorZoom(z) },
                    activeColor = StudioCyan,
                    testTag = "edison_zoom_${z.toInt()}"
                )
            }
            if (!hasSamples) {
                Text("Open any sample from Browser or audio clip from Playlist", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }

        // Waveform Display with Selection Overlay & Transient Markers
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .horizontalScroll(rememberScrollState())
                .padding(8.dp)
        ) {
            val canvasWidth = (640f * ed.zoom).dp
            Canvas(
                modifier = Modifier
                    .width(canvasWidth)
                    .fillMaxHeight()
                    .background(StudioObsidian)
            ) {
                val midY = size.height / 2f
                drawLine(StudioBorder, Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())

                // Selection highlight band
                val selX0 = ed.selStartNorm * size.width
                val selX1 = ed.selEndNorm * size.width
                drawRect(
                    color = StudioCyan.copy(alpha = 0.16f),
                    topLeft = Offset(selX0, 0f),
                    size = Size((selX1 - selX0).coerceAtLeast(2f), size.height)
                )

                // Waveform peaks
                val peaks = ed.peaks
                if (peaks.isNotEmpty()) {
                    val stepX = size.width / max(1, peaks.size)
                    peaks.forEachIndexed { i, pk ->
                        val h = (pk * size.height * 0.88f).coerceAtLeast(2f)
                        val x = i * stepX
                        val inSel = (i.toFloat() / peaks.size) in ed.selStartNorm..ed.selEndNorm
                        drawLine(
                            color = if (inSel) StudioAmber else StudioCyan.copy(alpha = 0.72f),
                            start = Offset(x, midY - h / 2f),
                            end = Offset(x, midY + h / 2f),
                            strokeWidth = max(2f, stepX * 0.72f)
                        )
                    }
                }

                // Transient / Silence markers
                val totalSec = ed.analysis?.durationSec?.coerceAtLeast(0.01f)
                    ?: (if (ed.samplesMono.isNotEmpty()) ed.samplesMono.size.toFloat() / viewModel.audioEngine.sampleRate else 1f)
                ed.markers.forEach { mk ->
                    val frac = (mk.timeSec / totalSec).coerceIn(0f, 1f)
                    val mx = frac * size.width
                    drawLine(StudioGold, Offset(mx, 0f), Offset(mx, size.height), 1.5.dp.toPx())
                }

                // Selection borders
                drawLine(StudioEmerald, Offset(selX0, 0f), Offset(selX0, size.height), 2.dp.toPx())
                drawLine(StudioCrimson, Offset(selX1, 0f), Offset(selX1, size.height), 2.dp.toPx())
            }
        }

        // Selection Range & Live Audio Region Analysis
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioCard)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1.3f)) {
                Text(
                    "SELECTION: ${(ed.selStartNorm * 100).toInt()}% – ${(ed.selEndNorm * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
                RangeSlider(
                    value = ed.selStartNorm..ed.selEndNorm,
                    onValueChange = { range -> viewModel.setAudioEditorSelection(range.start, range.endInclusive) },
                    valueRange = 0f..1f,
                    enabled = hasSamples,
                    colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioCyan)
                )
            }
            val an = ed.analysis
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                AnalysisReadout("PEAK", an?.let { String.format("%.1f dB", it.peakDb) } ?: "--")
                AnalysisReadout("RMS", an?.let { String.format("%.1f dB", it.rmsDb) } ?: "--")
                AnalysisReadout("PITCH", an?.let { if (it.estimatedPitchHz > 1f) "${it.estimatedPitchHz.toInt()} Hz" else "N/A" } ?: "--")
                AnalysisReadout("DUR", an?.let { String.format("%.2fs", it.durationSec) } ?: "--")
                AnalysisReadout("MARKERS", "${ed.markers.size}")
            }
        }

        // Destructive PCM DSP Tools
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("EDISON WAVEFORM PROCESSING", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioChipButton("Normalize", false, { viewModel.edisonNormalize() }, activeColor = StudioAmber, testTag = "edison_norm_btn")
                StudioChipButton("Reverse", false, { viewModel.edisonReverse() }, activeColor = StudioCyan, testTag = "edison_rev_btn")
                StudioChipButton("Fade In", false, { viewModel.edisonFade(true) }, activeColor = StudioEmerald, testTag = "edison_fadein_btn")
                StudioChipButton("Fade Out", false, { viewModel.edisonFade(false) }, activeColor = StudioEmerald, testTag = "edison_fadeout_btn")
                StudioChipButton("Cut Sel", false, { viewModel.edisonCutSelection() }, activeColor = StudioCrimson, testTag = "edison_cut_btn")
                StudioChipButton("Trim Sel", false, { viewModel.edisonTrimToSelection() }, activeColor = StudioViolet, testTag = "edison_trim_btn")
                StudioChipButton("Denoise", false, { viewModel.edisonDenoise() }, activeColor = StudioCyan, testTag = "edison_denoise_btn")
                StudioChipButton("Detect Hits", false, { viewModel.edisonDetectSilence() }, activeColor = StudioGold, testTag = "edison_detect_btn")
            }

            // Pitch Shift & Time Stretch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pitch Shift: ${pitchSemitones.toInt()} st", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Slider(
                        value = pitchSemitones,
                        onValueChange = { pitchSemitones = it },
                        valueRange = -12f..12f,
                        colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Time Stretch: ${String.format("%.2fx", stretchRatio)}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Slider(
                        value = stretchRatio,
                        onValueChange = { stretchRatio = it },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(thumbColor = StudioViolet, activeTrackColor = StudioViolet)
                    )
                }
                StudioChipButton(
                    label = "Apply Pitch/Stretch",
                    selected = hasSamples,
                    onClick = { viewModel.edisonApplyPitchStretch(pitchSemitones, stretchRatio) },
                    activeColor = StudioAmber,
                    testTag = "edison_apply_stretch_btn"
                )
            }
        }
    }
}

@Composable
private fun AnalysisReadout(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextMuted)
    }
}
