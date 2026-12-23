package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import com.example.audio.SeparatedStemResult
import com.example.audio.StemSeparationMode
import com.example.model.AudioClip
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
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

@Composable
fun AiAssistantScreen(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    var subTab by remember { mutableStateOf("PRODUCER") } // PRODUCER, STEMS

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Sub-tab Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = StudioAmber)
            Text("AI STUDIO & INTELLIGENCE", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            StudioChipButton(
                label = "AI Producer",
                selected = subTab == "PRODUCER",
                onClick = { subTab = "PRODUCER" },
                activeColor = StudioAmber,
                testTag = "ai_tab_producer"
            )
            StudioChipButton(
                label = "Stems & Audio Intel",
                selected = subTab == "STEMS",
                onClick = { subTab = "STEMS" },
                activeColor = StudioCyan,
                testTag = "ai_tab_stems"
            )
        }

        if (subTab == "PRODUCER") {
            AiProducerTab(state = state, viewModel = viewModel, modifier = Modifier.weight(1f))
        } else {
            StemsAndIntelTab(state = state, viewModel = viewModel, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProducerTab(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    var promptInput by remember { mutableStateOf("") }
    val quickPrompts = listOf(
        "140 BPM dark trap beat + 808",
        "Generate minor chord progression & bass",
        "Punchy club master FX",
        "Arrange 8-bar song"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioPanel)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("AI MUSIC PRODUCER", style = MaterialTheme.typography.titleSmall, color = StudioAmber)
                Text(
                    "Powered by Gemini via Firebase AI Logic. Inspects project context & applies real DAW edits.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            IconButton(
                onClick = { viewModel.undo() },
                enabled = state.canUndo,
                modifier = Modifier.testTag("ai_undo_btn")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo Last AI Action",
                    tint = if (state.canUndo) StudioCyan else TextMuted
                )
            }
        }

        // Quick Prompt Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickPrompts.forEach { qp ->
                StudioChipButton(
                    label = qp,
                    selected = false,
                    onClick = { viewModel.sendAiProducerPrompt(qp) },
                    activeColor = StudioViolet
                )
            }
        }

        // Chat Messages
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioObsidian)
                .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.aiChatMessages.isEmpty() && !state.aiBusy) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = StudioCyan)
                        Text(
                            "Describe a beat, chord progression, melody, FX chain, or song structure.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }

            items(state.aiChatMessages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                msg.isError -> StudioCrimson.copy(alpha = 0.14f)
                                msg.isUser -> StudioCardElevated
                                else -> StudioCard
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                msg.isError -> StudioCrimson
                                msg.isUser -> StudioAmber.copy(alpha = 0.5f)
                                else -> StudioBorder
                            },
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (msg.isUser) "YOU" else if (msg.isError) "AI ERROR" else "AI PRODUCER",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = when {
                            msg.isError -> StudioCrimson
                            msg.isUser -> StudioAmber
                            else -> StudioCyan
                        }
                    )
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    if (msg.executedBadges.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            msg.executedBadges.forEach { badge ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(StudioEmerald.copy(alpha = 0.18f))
                                        .border(1.dp, StudioEmerald, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "✓ $badge",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = StudioEmerald
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.aiBusy) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioCard)
                            .border(1.dp, StudioCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = StudioCyan, strokeWidth = 2.dp)
                        Text(
                            text = state.aiStreamingText.ifBlank { "Thinking & composing DAW edits..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioCyan
                        )
                    }
                }
            }
        }

        if (state.aiError != null) {
            Text(
                text = state.aiError,
                style = MaterialTheme.typography.labelSmall,
                color = StudioCrimson
            )
        }

        // Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                placeholder = { Text("Ask AI Producer (e.g. '128 BPM house groove')...") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_prompt_input")
            )
            IconButton(
                onClick = {
                    val text = promptInput.trim()
                    if (text.isNotEmpty() && !state.aiBusy) {
                        viewModel.sendAiProducerPrompt(text)
                        promptInput = ""
                    }
                },
                enabled = !state.aiBusy && promptInput.isNotBlank(),
                modifier = Modifier.testTag("ai_send_btn")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send AI Prompt",
                    tint = if (!state.aiBusy && promptInput.isNotBlank()) StudioAmber else TextMuted
                )
            }
        }
    }
}

@Composable
private fun StemsAndIntelTab(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val projectClips: List<AudioClip> = remember(state.project.tracks) {
        state.project.tracks.flatMap { it.audioClips }
    }
    var pendingExportStem by remember { mutableStateOf<SeparatedStemResult?>(null) }

    val stemFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.separateStemsFromUri(uri, "imported_stem")
    }
    val stemExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
        val stem = pendingExportStem
        if (uri != null && stem != null) viewModel.exportStemWav(stem, uri)
        pendingExportStem = null
    }
    val intelFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.analyzeAudioIntelFromUri(uri, "Imported Audio")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Card 1: Stem Separation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = StudioCyan)
                Text("STEM SEPARATION", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
            }
            Text(
                text = "Offline mode runs real STFT + HPSS + Wiener soft-mask + Stereo Mid/Side spectral separation (no bundled neural Demucs weights in APK). Optional external Demucs server supported below.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )

            // Separation Mode Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StemSeparationMode.entries.forEach { mode ->
                    StudioChipButton(
                        label = mode.label,
                        selected = state.stemMode == mode,
                        onClick = { viewModel.setStemMode(mode) },
                        activeColor = StudioCyan,
                        testTag = "stem_mode_${mode.name}"
                    )
                }
            }

            // Optional Remote Demucs Server
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Use External Demucs REST Server", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                Switch(
                    checked = state.useRemoteDemucs,
                    onCheckedChange = { viewModel.setStemRemoteConfig(it, state.stemRemoteUrl) }
                )
            }
            if (state.useRemoteDemucs) {
                OutlinedTextField(
                    value = state.stemRemoteUrl,
                    onValueChange = { viewModel.setStemRemoteConfig(true, it) },
                    label = { Text("Demucs Endpoint URL (e.g. http://192.168.1.10:8000/separate)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Source Audio Selection
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioChipButton(
                    label = "Pick Audio File",
                    selected = true,
                    onClick = { stemFilePicker.launch(arrayOf("audio/*")) },
                    activeColor = StudioAmber,
                    testTag = "stem_pick_file_btn"
                )
                projectClips.forEach { clip ->
                    StudioChipButton(
                        label = "Clip: ${clip.name}",
                        selected = false,
                        onClick = { viewModel.separateStemsFromClip(clip) },
                        activeColor = StudioEmerald
                    )
                }
            }

            // Progress + Cancel
            state.stemProgress?.let { prog ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = state.stemProgressLabel.ifBlank { "Separating..." },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioAmber,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.cancelStemSeparation() }, modifier = Modifier.testTag("stem_cancel_btn")) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel Separation", tint = StudioCrimson)
                        }
                    }
                    LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth(), color = StudioCyan)
                }
            }

            state.stemError?.let { err ->
                Text(err, style = MaterialTheme.typography.labelSmall, color = StudioCrimson)
            }

            state.stemReport?.let { report ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioObsidian)
                        .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${report.engineUsed} • ${String.format("%.1fs", report.durationSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioEmerald,
                            modifier = Modifier.weight(1f)
                        )
                        StudioChipButton(
                            label = "Import All Stems to Playlist",
                            selected = true,
                            onClick = { viewModel.importAllStemsAsTracks() },
                            activeColor = StudioEmerald,
                            testTag = "stem_import_all_btn"
                        )
                    }

                    report.stems.forEach { stem ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioCard)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                IconButton(
                                    onClick = {
                                        stem.outputFile?.let { viewModel.audioEngine.triggerSamplePreview(it.absolutePath) }
                                    }
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Audition ${stem.stemName}", tint = StudioCyan)
                                }
                                Text(stem.stemName, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                            IconButton(
                                onClick = {
                                    pendingExportStem = stem
                                    stemExportLauncher.launch("${stem.stemName.replace("/", "_")}.wav")
                                }
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = "Export ${stem.stemName} WAV", tint = StudioAmber)
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Audio Intelligence & Audio-to-MIDI
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = StudioViolet)
                Text("AUDIO INTELLIGENCE & AUDIO-TO-MIDI", style = MaterialTheme.typography.titleSmall, color = StudioViolet)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioChipButton(
                    label = "Analyze Audio File",
                    selected = true,
                    onClick = { intelFilePicker.launch(arrayOf("audio/*")) },
                    activeColor = StudioViolet,
                    testTag = "intel_pick_file_btn"
                )
                projectClips.forEach { clip ->
                    StudioChipButton(
                        label = "Analyze: ${clip.name}",
                        selected = false,
                        onClick = { viewModel.analyzeAudioIntelFromClip(clip) },
                        activeColor = StudioCyan
                    )
                }
            }

            if (state.audioIntelBusy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(color = StudioViolet, strokeWidth = 2.dp)
                    Text("Running DSP analysis & Gemini multimodal inspection...", style = MaterialTheme.typography.labelSmall, color = StudioViolet)
                }
            }

            state.audioIntelError?.let { err ->
                Text(err, style = MaterialTheme.typography.labelSmall, color = StudioAmber)
            }

            state.audioIntelLocalReport?.let { rep ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("LOCAL DSP DIAGNOSTICS", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
                    Text(
                        text = "Est. BPM: ${rep.estimatedBpm.toInt()} • Key: ${rep.detectedKeyName} ${rep.detectedScale.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Peak: ${String.format("%.1f", rep.peakDb)} dBFS • Noise Floor: ${String.format("%.1f", rep.noiseFloorDb)} dBFS • Clipping: ${if (rep.hasClipping) "YES" else "Clean"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (rep.hasClipping) StudioCrimson else StudioEmerald
                    )
                }
            }

            state.audioIntelAiResult?.let { ai ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioViolet, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("GEMINI MULTIMODAL INTELLIGENCE", style = MaterialTheme.typography.labelSmall, color = StudioViolet)
                    Text(ai.summary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Text(
                        text = "BPM: ${ai.estimatedBpm.toInt()} • Key: ${ai.musicalKey} ${ai.scaleName} • Chords: ${ai.chordProgression}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioAmber
                    )
                    if (ai.detectedInstruments.isNotEmpty()) {
                        Text(
                            text = "Instruments: ${ai.detectedInstruments.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
                        )
                    }
                    Text(ai.diagnostics, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    if (ai.midiNotes.isNotEmpty()) {
                        StudioChipButton(
                            label = "Import ${ai.midiNotes.size} Transcribed MIDI Notes to Piano Roll",
                            selected = true,
                            onClick = { viewModel.importAiTranscribedMidi(ai.midiNotes) },
                            activeColor = StudioEmerald,
                            testTag = "intel_import_midi_btn"
                        )
                    }
                }
            }
        }
    }
}
