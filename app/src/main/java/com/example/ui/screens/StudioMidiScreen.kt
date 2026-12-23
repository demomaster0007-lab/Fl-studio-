package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.TunerReading
import com.example.midi.MidiDeviceDescriptor
import com.example.midi.MidiEventLog
import com.example.model.AudioClip
import com.example.model.TrackType
import com.example.ui.components.RotaryKnob
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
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
import com.example.viewmodel.MixerPreset
import kotlin.math.abs
import kotlin.math.max

@Composable
fun StudioMidiScreen(
    state: DawUiState,
    inputLevel: Float,
    liveRecWaveform: List<Float>,
    tunerReading: TunerReading,
    midiDevices: List<MidiDeviceDescriptor>,
    midiLogs: List<MidiEventLog>,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingExportClip by remember { mutableStateOf<AudioClip?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) viewModel.startVocalRecording()
        else viewModel.showStatus("Microphone permission is required to record vocals")
    }

    val exportTakeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/wav")
    ) { uri ->
        val clip = pendingExportClip
        if (uri != null && clip != null) viewModel.exportAudioClipWav(clip, uri)
        pendingExportClip = null
    }

    val vocalTakes = state.project.tracks
        .filter { it.type == TrackType.AUDIO }
        .flatMap { it.audioClips }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Section 1: Vocal & Audio Recording Studio
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = StudioCrimson)
                    Text("VOCAL & AUDIO STUDIO", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                }
                StudioChipButton(
                    label = if (state.isRecordingAudio) "STOP REC" else "RECORD VOCAL",
                    selected = state.isRecordingAudio,
                    onClick = {
                        if (state.isRecordingAudio) {
                            viewModel.stopVocalRecording()
                        } else if (hasMicPermission) {
                            viewModel.startVocalRecording()
                        } else {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    activeColor = StudioCrimson,
                    testTag = "vocal_record_btn"
                )
            }

            // Input Source, Monitor, Vocal FX Chain
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioChipButton("Mic", state.recordInputSource == MediaRecorder.AudioSource.MIC, {
                    viewModel.setRecordingConfig(source = MediaRecorder.AudioSource.MIC)
                })
                StudioChipButton("Voice Rec", state.recordInputSource == MediaRecorder.AudioSource.VOICE_RECOGNITION, {
                    viewModel.setRecordingConfig(source = MediaRecorder.AudioSource.VOICE_RECOGNITION)
                })
                StudioChipButton("Monitor", state.monitorAudioInput, {
                    viewModel.setRecordingConfig(monitor = !state.monitorAudioInput)
                }, activeColor = StudioCyan)
                StudioChipButton("Apply Vocal FX", false, {
                    val vTrack = state.project.tracks.find { it.type == TrackType.AUDIO } ?: state.project.tracks.firstOrNull()
                    if (vTrack != null) viewModel.applyMixerPreset(vTrack.mixerChannelId, MixerPreset.VOCAL_PRESENCE)
                }, activeColor = StudioEmerald)
                StudioChipButton(
                    label = if (state.project.punchInEnabled) "Punch-In ON" else "Punch-In",
                    selected = state.project.punchInEnabled,
                    onClick = { viewModel.setPunchInConfig(enabled = !state.project.punchInEnabled) },
                    activeColor = StudioAmber,
                    testTag = "vocal_punch_toggle"
                )
                if (state.project.punchInEnabled) {
                    StudioChipButton("In:${state.project.punchInBeat.toInt()}b+", false, {
                        viewModel.setPunchInConfig(startBeat = (state.project.punchInBeat + 1f) % 32f)
                    })
                    StudioChipButton("Out:${state.project.punchOutBeat.toInt()}b+", false, {
                        viewModel.setPunchInConfig(endBeat = state.project.punchOutBeat + 2f)
                    })
                }
            }

            // Live Pitch Tuner Readout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioCard)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("TUNER", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
                Text(
                    text = if (tunerReading.hz > 10f) "${tunerReading.noteName} (${tunerReading.hz.toInt()} Hz)" else "--",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (abs(tunerReading.centsOffset) < 10f && tunerReading.hz > 10f) StudioEmerald else StudioAmber
                )
                val centsNorm = ((tunerReading.centsOffset + 50f) / 100f).coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(StudioObsidian)
                ) {
                    val mid = size.width / 2f
                    drawLine(StudioBorder, Offset(mid, 0f), Offset(mid, size.height), 1.5.dp.toPx())
                    if (tunerReading.hz > 10f) {
                        val cx = centsNorm * size.width
                        val col = if (abs(tunerReading.centsOffset) < 10f) StudioEmerald else StudioAmber
                        drawCircle(col, radius = 4.dp.toPx(), center = Offset(cx, size.height / 2f))
                    }
                }
                Text(
                    text = if (tunerReading.hz > 10f) String.format("%+.0fc", tunerReading.centsOffset) else "0c",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RotaryKnob("IN GAIN", state.recordInputGain / 2f, "${(state.recordInputGain * 100).toInt()}%", {
                    viewModel.setRecordingConfig(gain = it * 2f)
                }, accentColor = StudioCrimson, size = 42.dp)
                RotaryKnob("DENOISE", state.vocalNoiseReduction, "${(state.vocalNoiseReduction * 100).toInt()}%", {
                    viewModel.setRecordingConfig(noiseRed = it)
                }, accentColor = StudioEmerald, size = 42.dp)

                // Live Input Meter + Recording Waveform
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(StudioObsidian)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(inputLevel.coerceIn(0f, 1f))
                                .height(10.dp)
                                .background(if (inputLevel > 0.85f) StudioCrimson else StudioEmerald)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioObsidian)
                    ) {
                        val mid = size.height / 2f
                        drawLine(StudioBorder, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
                        if (liveRecWaveform.isNotEmpty()) {
                            val step = size.width / max(1, liveRecWaveform.size)
                            liveRecWaveform.forEachIndexed { idx, pk ->
                                val h = (pk * size.height * 0.85f).coerceAtLeast(2f)
                                drawLine(
                                    color = StudioCrimson,
                                    start = Offset(idx * step, mid - h / 2f),
                                    end = Offset(idx * step, mid + h / 2f),
                                    strokeWidth = max(2f, step * 0.7f)
                                )
                            }
                        }
                    }
                }
            }

            if (vocalTakes.isNotEmpty()) {
                Text("RECORDED TAKES & AUDIO CLIPS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                vocalTakes.takeLast(4).forEach { clip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioCard)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${clip.name} (${String.format("%.1fs", clip.sourceDurationSec)})", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        IconButton(onClick = {
                            pendingExportClip = clip
                            exportTakeLauncher.launch("${clip.name}.wav")
                        }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export Vocal WAV", tint = StudioAmber)
                        }
                    }
                }
            }
        }

        // Section 2: Hardware MIDI (USB + Bluetooth) & CC Mapper
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Usb, contentDescription = null, tint = StudioCyan)
                    Text("USB & BLUETOOTH MIDI CONTROLLER HUB", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                }
                IconButton(onClick = { viewModel.midiManager.refreshDevices() }, modifier = Modifier.testTag("midi_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Scan MIDI Devices", tint = StudioCyan)
                }
            }

            // MIDI Learn Quick Buttons for Selected Track
            val selTrack = viewModel.selectedTrack()
            if (selTrack != null) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("MIDI CC LEARN:", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                    listOf("VOLUME" to "Vol", "PAN" to "Pan", "CUTOFF" to "Cutoff", "SEND_A" to "Reverb").forEach { (param, lbl) ->
                        val activeLearn = state.midiLearnTarget?.second == param
                        StudioChipButton(
                            label = if (activeLearn) "Move Knob..." else "Learn $lbl",
                            selected = activeLearn,
                            onClick = {
                                if (activeLearn) viewModel.cancelMidiLearn()
                                else viewModel.startMidiLearn(selTrack.id, param, "${selTrack.name} $lbl")
                            },
                            activeColor = StudioViolet
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (midiDevices.isEmpty()) {
                    item {
                        Text(
                            text = "Plug in a USB MIDI keyboard or pair a Bluetooth LE MIDI controller, then tap Refresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                } else {
                    items(midiDevices, key = { it.id }) { dev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioCard)
                                .border(1.dp, if (dev.connected) StudioEmerald else StudioBorder, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (dev.isBluetooth) Icons.Default.Bluetooth else Icons.Default.Usb,
                                    contentDescription = null,
                                    tint = StudioCyan
                                )
                                Column {
                                    Text(dev.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text(dev.manufacturer, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                            }
                            StudioChipButton(
                                label = if (dev.connected) "Connected" else "Connect",
                                selected = dev.connected,
                                onClick = {
                                    if (dev.connected) viewModel.midiManager.closeDevice(dev.id)
                                    else viewModel.midiManager.connectDeviceById(dev.id)
                                },
                                activeColor = StudioEmerald
                            )
                        }
                    }
                }

                if (state.project.midiMappings.isNotEmpty()) {
                    item {
                        Text("ACTIVE CC MAPPINGS", style = MaterialTheme.typography.labelSmall, color = StudioViolet)
                    }
                    items(state.project.midiMappings, key = { it.id }) { map ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioCard)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(map.targetLabel, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            IconButton(onClick = { viewModel.removeMidiMapping(map.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove Mapping", tint = StudioCrimson)
                            }
                        }
                    }
                }

                if (midiLogs.isNotEmpty()) {
                    item {
                        Text("LIVE MIDI MONITOR", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    items(midiLogs.take(5)) { log ->
                        Text(log.summary, style = MaterialTheme.typography.labelSmall, color = StudioCyan)
                    }
                }
            }
        }
    }
}
