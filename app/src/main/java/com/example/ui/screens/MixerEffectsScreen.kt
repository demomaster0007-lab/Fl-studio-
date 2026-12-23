package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.MeterReading
import com.example.audio.linToDb
import com.example.model.AutomationTarget
import com.example.model.BusRoute
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.MixerChannel
import com.example.ui.components.RotaryKnob
import com.example.ui.components.SpectrumAndScopePanel
import com.example.ui.components.StudioChipButton
import com.example.ui.components.VerticalFaderWithMeter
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
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.MixerPreset
import kotlin.math.max

@Composable
fun MixerEffectsScreen(
    state: DawUiState,
    channelMeters: Map<String, MeterReading>,
    masterMeter: MeterReading,
    spectrum: FloatArray,
    oscilloscope: FloatArray,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val proj = state.project
    val allChannels = buildList {
        proj.tracks.forEachIndexed { idx, t ->
            val ch = proj.mixerChannels[t.mixerChannelId] ?: MixerChannel(t.mixerChannelId, t.name)
            add(Triple(ch, TrackPalette[idx % TrackPalette.size], channelMeters[t.id] ?: MeterReading()))
        }
        add(Triple(proj.busAChannel, StudioEmerald, MeterReading()))
        add(Triple(proj.busBChannel, StudioViolet, MeterReading()))
        add(Triple(proj.sendAChannel, StudioCyan, MeterReading()))
        add(Triple(proj.sendBChannel, StudioCyan, MeterReading()))
        add(Triple(proj.masterChannel, StudioAmber, masterMeter))
    }

    val selectedCh = viewModel.getMixerChannel(state.selectedMixerChannelId)
    var addFxMenu by remember { mutableStateOf(false) }
    var presetMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SpectrumAndScopePanel(
            spectrum = spectrum,
            oscilloscope = oscilloscope,
            modifier = Modifier.fillMaxWidth().height(86.dp)
        )

        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(allChannels, key = { it.first.id }) { (ch, accent, meter) ->
                    MixerChannelStrip(
                        channel = ch,
                        accent = accent,
                        meter = meter,
                        selected = ch.id == state.selectedMixerChannelId,
                        isTrackChannel = proj.tracks.any { it.mixerChannelId == ch.id },
                        onSelect = { viewModel.selectMixerChannel(ch.id) },
                        onVolume = { viewModel.setChannelVolume(ch.id, it) },
                        onPan = { viewModel.setChannelPan(ch.id, it) },
                        onWidth = { viewModel.setChannelWidth(ch.id, it) },
                        onSendA = { viewModel.setChannelSends(ch.id, sendA = it) },
                        onSendB = { viewModel.setChannelSends(ch.id, sendB = it) },
                        onTogglePreFader = { viewModel.setChannelPreFader(ch.id, !ch.preFaderSend) },
                        onMute = { viewModel.toggleChannelMute(ch.id) },
                        onSolo = { viewModel.toggleChannelSolo(ch.id) },
                        onCycleRoute = {
                            val routes = BusRoute.entries
                            val next = routes[(routes.indexOf(ch.route) + 1) % routes.size]
                            viewModel.setChannelRoute(ch.id, next)
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FX RACK: ${selectedCh.name}",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("${selectedCh.effects.size} inserts (22 DSP FX available)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box {
                            StudioChipButton("Preset", false, { presetMenu = true }, activeColor = StudioCyan, testTag = "mixer_preset_btn")
                            DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false }) {
                                MixerPreset.entries.forEach { preset ->
                                    DropdownMenuItem(text = { Text(preset.title) }, onClick = {
                                        viewModel.applyMixerPreset(selectedCh.id, preset); presetMenu = false
                                    })
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { addFxMenu = true }, modifier = Modifier.testTag("mixer_add_fx")) {
                                Icon(Icons.Default.Add, contentDescription = "Add DSP Effect", tint = StudioEmerald)
                            }
                            DropdownMenu(expanded = addFxMenu, onDismissRequest = { addFxMenu = false }) {
                                EffectType.entries.forEach { fx ->
                                    DropdownMenuItem(text = { Text("${fx.displayName} (${fx.category})") }, onClick = {
                                        viewModel.addEffectToChannel(selectedCh.id, fx); addFxMenu = false
                                    })
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (selectedCh.effects.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = TextMuted)
                            Spacer(Modifier.height(4.dp))
                            Text("Tap + to insert EQ, Multiband, Convolution, Tape Sim...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(selectedCh.effects, key = { it.id }) { slot ->
                            EffectSlotCard(
                                slot = slot,
                                availableTracks = proj.tracks.map { it.id to it.name },
                                onToggle = { viewModel.toggleEffectEnabled(selectedCh.id, slot.id) },
                                onPopOut = { viewModel.openFloatingPluginWindow(selectedCh.id, slot.id) },
                                onRemove = { viewModel.removeEffectFromChannel(selectedCh.id, slot.id) },
                                onMix = { viewModel.updateEffectSlot(selectedCh.id, slot.id, mix = it) },
                                onParam = { k, v -> viewModel.updateEffectSlot(selectedCh.id, slot.id, paramKey = k, paramVal = v) },
                                onSidechain = { src -> viewModel.updateEffectSlot(selectedCh.id, slot.id, sidechainId = src) },
                                onToggleAb = { viewModel.toggleEffectAbSlot(selectedCh.id, slot.id) },
                                onCopyToB = { viewModel.copyEffectSlotAToB(selectedCh.id, slot.id) },
                                onLinkAuto = { viewModel.linkTrackParamToAutomation(selectedCh.id, AutomationTarget.FX_MIX) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MixerChannelStrip(
    channel: MixerChannel,
    accent: Color,
    meter: MeterReading,
    selected: Boolean,
    isTrackChannel: Boolean,
    onSelect: () -> Unit,
    onVolume: (Float) -> Unit,
    onPan: (Float) -> Unit,
    onWidth: (Float) -> Unit,
    onSendA: (Float) -> Unit,
    onSendB: (Float) -> Unit,
    onTogglePreFader: () -> Unit,
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onCycleRoute: () -> Unit
) {
    val rmsAvg = max(0.0005f, (meter.rmsLeft + meter.rmsRight) * 0.5f)
    val rmsDb = linToDb(rmsAvg).coerceIn(-60f, 3f)

    Column(
        modifier = Modifier
            .width(108.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else StudioBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onSelect)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(channel.name, style = MaterialTheme.typography.titleSmall, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (isTrackChannel) {
            Text(
                text = "→ ${channel.route.label}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = TextMuted,
                modifier = Modifier.clickable(onClick = onCycleRoute)
            )
        }
        Text(String.format("RMS %.0fdB", rmsDb), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = StudioCyan)
        Spacer(Modifier.height(2.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RotaryKnob("PAN", (channel.pan + 1f) * 0.5f, if (channel.pan < -0.05f) "L${(-channel.pan * 100).toInt()}" else if (channel.pan > 0.05f) "R${(channel.pan * 100).toInt()}" else "C", {
                onPan(it * 2f - 1f)
            }, accentColor = StudioCyan, bipolar = true, size = 32.dp)
            RotaryKnob("WID", channel.stereoWidth / 2f, "${(channel.stereoWidth * 100).toInt()}%", {
                onWidth(it * 2f)
            }, accentColor = StudioViolet, size = 32.dp)
        }

        if (isTrackChannel) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RotaryKnob("REV", channel.sendA, "${(channel.sendA * 100).toInt()}", onSendA, accentColor = StudioCyan, size = 30.dp)
                RotaryKnob("DLY", channel.sendB, "${(channel.sendB * 100).toInt()}", onSendB, accentColor = StudioEmerald, size = 30.dp)
            }
            StudioChipButton(if (channel.preFaderSend) "PRE" else "POST", channel.preFaderSend, onTogglePreFader, activeColor = StudioViolet)
        }

        VerticalFaderWithMeter(
            value = channel.volume,
            meter = meter,
            onValueChange = onVolume,
            accentColor = accent,
            modifier = Modifier.weight(1f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioChipButton("M", channel.muted, onMute, activeColor = StudioCrimson)
            if (isTrackChannel) {
                StudioChipButton("S", channel.solo, onSolo, activeColor = StudioCyan)
            }
        }
    }
}

@Composable
private fun EffectSlotCard(
    slot: EffectSlot,
    availableTracks: List<Pair<String, String>>,
    onToggle: () -> Unit,
    onPopOut: () -> Unit,
    onRemove: () -> Unit,
    onMix: (Float) -> Unit,
    onParam: (String, Float) -> Unit,
    onSidechain: (String) -> Unit,
    onToggleAb: () -> Unit,
    onCopyToB: () -> Unit,
    onLinkAuto: () -> Unit
) {
    var scMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioCard)
            .border(1.dp, if (slot.enabled) StudioAmber.copy(alpha = 0.6f) else StudioBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(slot.type.displayName, style = MaterialTheme.typography.titleSmall, color = if (slot.enabled) TextPrimary else TextMuted, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                StudioChipButton(if (slot.usingSlotB) "B" else "A", slot.usingSlotB, onToggleAb, activeColor = StudioCyan)
                StudioChipButton("→B", false, onCopyToB, activeColor = StudioAmber)
                StudioChipButton("+Auto", false, onLinkAuto, activeColor = StudioViolet)
                StudioChipButton(if (slot.enabled) "ON" else "BYP", slot.enabled, onToggle, activeColor = StudioEmerald)
                IconButton(onClick = onPopOut) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open Floating Plugin Window", tint = StudioCyan)
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove Effect", tint = StudioCrimson)
                }
            }
        }

        EffectParamsFlow(slot = slot, onMix = onMix, onParam = onParam)

        if (slot.type == EffectType.COMPRESSOR || slot.type == EffectType.MULTIBAND_COMPRESSOR) {
            Box {
                val srcName = availableTracks.find { it.first == slot.sidechainSourceTrackId }?.second ?: "None"
                StudioChipButton("Sidechain: $srcName", slot.sidechainSourceTrackId != null, { scMenuOpen = true }, activeColor = StudioViolet)
                DropdownMenu(expanded = scMenuOpen, onDismissRequest = { scMenuOpen = false }) {
                    availableTracks.forEach { (id, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { onSidechain(id); scMenuOpen = false })
                    }
                }
            }
        }
    }
}
