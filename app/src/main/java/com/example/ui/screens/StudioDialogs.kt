package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.ExportConfig
import com.example.audio.ExportFormat
import com.example.audio.ExportScope
import com.example.model.ProjectTemplateType
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

@Composable
fun ProjectManagerDialog(
    state: DawUiState,
    viewModel: DawViewModel,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf("PROJECTS") } // PROJECTS, TEMPLATES
    var renameInput by remember(state.project.name) { mutableStateOf(state.project.name) }

    val exportProjLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? -> if (uri != null) viewModel.exportProjectBundle(uri) }

    val importProjLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importProjectBundle(uri)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioChipButton("Saved Projects", tab == "PROJECTS", { tab = "PROJECTS" })
                StudioChipButton("Templates", tab == "TEMPLATES", { tab = "TEMPLATES" }, activeColor = StudioCyan)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tab == "PROJECTS") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = renameInput,
                            onValueChange = { renameInput = it },
                            label = { Text("Active Project Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        StudioChipButton("Rename", true, { viewModel.renameCurrentProject(renameInput) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioChipButton("Save", true, { viewModel.saveCurrentProject() }, activeColor = StudioEmerald)
                        StudioChipButton("Export .zip", false, { exportProjLauncher.launch("${state.project.name}.pulserack.zip") }, activeColor = StudioCyan)
                        StudioChipButton("Import .zip", false, { importProjLauncher.launch(arrayOf("application/zip", "*/*")) })
                    }
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.savedProjects, key = { it.id }) { proj ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioCard)
                                    .border(1.dp, if (proj.id == state.project.id) StudioAmber else StudioBorder, RoundedCornerShape(8.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        viewModel.openProject(proj.id)
                                        onDismiss()
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(proj.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text("${proj.bpm.toInt()} BPM • ${proj.trackCount} tracks", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                IconButton(onClick = { viewModel.duplicateProject(proj.id) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Project", tint = StudioCyan)
                                }
                                if (proj.id != state.project.id) {
                                    IconButton(onClick = { viewModel.deleteProject(proj.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete Project", tint = StudioCrimson)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ProjectTemplateType.entries) { tmpl ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioCard)
                                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        viewModel.createProjectFromTemplate(tmpl)
                                        onDismiss()
                                    }
                                    .padding(10.dp)
                            ) {
                                Text(tmpl.title, style = MaterialTheme.typography.titleSmall, color = StudioAmber)
                                Text(tmpl.subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            StudioChipButton("Close", false, onDismiss)
        }
    )
}

@Composable
fun ExportAudioDialog(
    state: DawUiState,
    viewModel: DawViewModel,
    onDismiss: () -> Unit
) {
    var format by remember { mutableStateOf(ExportFormat.WAV) }
    var scope by remember { mutableStateOf(ExportScope.FULL_SONG) }
    var sampleRate by remember { mutableStateOf(44100) }
    var bitDepth by remember { mutableStateOf(16) }
    var stereo by remember { mutableStateOf(true) }

    val exportAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(format.mime)
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportAudio(
                ExportConfig(
                    format = format,
                    scope = scope,
                    sampleRate = sampleRate,
                    bitDepth = bitDepth,
                    stereo = stereo,
                    selectedTrackId = state.selectedTrackId
                ),
                uri
            )
        }
    }

    AlertDialog(
        onDismissRequest = { if (state.exportProgress == null) onDismiss() },
        containerColor = StudioPanel,
        title = { Text("Export Studio Master", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("FORMAT", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportFormat.entries.forEach { f ->
                        StudioChipButton(f.label, format == f, { format = f }, activeColor = StudioAmber, testTag = "export_fmt_${f.ext}")
                    }
                }
                Text("Note: Native Android MediaCodec encodes lossless WAV (16/24/32-bit) and studio AAC/M4A directly on device.", style = MaterialTheme.typography.labelSmall, color = TextMuted)

                Text("SCOPE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ExportScope.entries.forEach { sc ->
                        StudioChipButton(sc.label, scope == sc, { scope = sc }, activeColor = StudioCyan)
                    }
                }

                Text("QUALITY", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(44100, 48000).forEach { sr ->
                        StudioChipButton("${sr / 1000f}kHz", sampleRate == sr, { sampleRate = sr })
                    }
                    StudioChipButton(if (stereo) "Stereo" else "Mono", true, { stereo = !stereo }, activeColor = StudioEmerald)
                }

                if (format == ExportFormat.WAV) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(16, 24, 32).forEach { bd ->
                            StudioChipButton("${bd}-bit", bitDepth == bd, { bitDepth = bd }, activeColor = StudioCyan)
                        }
                    }
                }

                state.exportProgress?.let { prog ->
                    Spacer(Modifier.height(4.dp))
                    Text("Rendering audio... ${(prog * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = StudioEmerald)
                    LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth(), color = StudioEmerald)
                }
            }
        },
        confirmButton = {
            StudioChipButton(
                label = "Render & Save",
                selected = true,
                onClick = {
                    if (state.exportProgress == null) {
                        exportAudioLauncher.launch("${state.project.name}.${format.ext}")
                    }
                },
                activeColor = StudioEmerald,
                testTag = "export_confirm_btn"
            )
        },
        dismissButton = {
            StudioChipButton("Close", false, { if (state.exportProgress == null) onDismiss() })
        }
    )
}

@Composable
fun TempoSignatureDialog(
    state: DawUiState,
    viewModel: DawViewModel,
    onDismiss: () -> Unit
) {
    var bpm by remember(state.project.bpm) { mutableStateOf(state.project.bpm) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Tempo & Time Signature", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${bpm.toInt()} BPM", style = MaterialTheme.typography.displaySmall, color = StudioAmber)
                Slider(
                    value = bpm,
                    onValueChange = { bpm = it; viewModel.setBpm(it) },
                    valueRange = 50f..220f,
                    colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChipButton("Tap Tempo", false, { viewModel.tapTempo(); bpm = state.project.bpm }, activeColor = StudioCyan)
                }
                Text("TIME SIGNATURE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4 to 4, 3 to 4, 6 to 8, 5 to 4, 7 to 8).forEach { (n, d) ->
                        StudioChipButton(
                            label = "$n/$d",
                            selected = state.project.timeSigNumerator == n && state.project.timeSigDenominator == d,
                            onClick = { viewModel.setTimeSignature(n, d) },
                            activeColor = StudioCyan
                        )
                    }
                }
            }
        },
        confirmButton = {
            StudioChipButton("Done", true, onDismiss)
        }
    )
}
