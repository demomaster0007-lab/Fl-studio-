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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
        // Real-time FFT Spectrum Analyzer + Oscilloscope
        SpectrumAndScopePanel(
            spectrum = spectrum,
            oscilloscope = oscilloscope,
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
        )

        // Mixer Strips + Insert FX Rack
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Console Channel Strips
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

            // Insert Effects Rack for Selected Channel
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
                        Text(
                            text = "${selectedCh.effects.size} active inserts",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box {
                            StudioChipButton("Preset", false, { presetMenu = true }, activeColor = StudioCyan, testTag = "mixer_preset_btn")
                            DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false }) {
                                MixerPreset.entries.forEach { preset ->
                                    DropdownMenuItem(text = { Text(preset.title) }, onClick = {
                                        viewModel.applyMixerPreset(selectedCh.id, preset)
                                        presetMenu = false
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
                                    DropdownMenuItem(
                                        text = { Text("${fx.displayName} (${fx.category})") },
                                        onClick = {
                                            viewModel.addEffectToChannel(selectedCh.id, fx)
                                            addFxMenu = false
                                        }
                                    )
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
                            Text("Tap + to insert EQ, Comp, Reverb, Pitch...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(selectedCh.effects, key = { it.id }) { slot ->
                            EffectSlotCard(
                                slot = slot,
                                availableTracks = proj.tracks.map { it.id to it.name },
                                onToggle = { viewModel.toggleEffectEnabled(selectedCh.id, slot.id) },
                                onRemove = { viewModel.removeEffectFromChannel(selectedCh.id, slot.id) },
                                onMix = { viewModel.updateEffectSlot(selectedCh.id, slot.id, mix = it) },
                                onParam = { k, v -> viewModel.updateEffectSlot(selectedCh.id, slot.id, paramKey = k, paramVal = v) },
                                onSidechain = { src -> viewModel.updateEffectSlot(selectedCh.id, slot.id, sidechainId = src) }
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
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onCycleRoute: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else StudioBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onSelect)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = channel.name,
            style = MaterialTheme.typography.titleSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (isTrackChannel) {
            Text(
                text = "→ ${channel.route.label}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = TextMuted,
                modifier = Modifier.clickable(onClick = onCycleRoute)
            )
        }
        Spacer(Modifier.height(4.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RotaryKnob("PAN", (channel.pan + 1f) * 0.5f, if (channel.pan < -0.05f) "L${(-channel.pan * 100).toInt()}" else if (channel.pan > 0.05f) "R${(channel.pan * 100).toInt()}" else "C", {
                onPan(it * 2f - 1f)
            }, accentColor = StudioCyan, bipolar = true, size = 34.dp)
            RotaryKnob("WID", channel.stereoWidth / 2f, "${(channel.stereoWidth * 100).toInt()}%", {
                onWidth(it * 2f)
            }, accentColor = StudioViolet, size = 34.dp)
        }

        if (isTrackChannel) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RotaryKnob("REV", channel.sendA, "${(channel.sendA * 100).toInt()}", onSendA, accentColor = StudioCyan, size = 32.dp)
                RotaryKnob("DLY", channel.sendB, "${(channel.sendB * 100).toInt()}", onSendB, accentColor = StudioEmerald, size = 32.dp)
            }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectSlotCard(
    slot: EffectSlot,
    availableTracks: List<Pair<String, String>>,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onMix: (Float) -> Unit,
    onParam: (String, Float) -> Unit,
    onSidechain: (String) -> Unit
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
            Text(slot.type.displayName, style = MaterialTheme.typography.titleSmall, color = if (slot.enabled) TextPrimary else TextMuted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioChipButton(if (slot.enabled) "ON" else "BYP", slot.enabled, onToggle, activeColor = StudioEmerald)
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove Effect", tint = StudioCrimson)
                }
            }
        }

        // Real adjustable DSP parameters per effect type
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RotaryKnob("MIX", slot.mix, "${(slot.mix * 100).toInt()}%", onMix, accentColor = StudioCyan, size = 40.dp)

            when (slot.type) {
                EffectType.PARAMETRIC_EQ -> {
                    val lg = slot.params["lowGain"] ?: 0f
                    val m1 = slot.params["mid1Gain"] ?: 0f
                    val m2 = slot.params["mid2Gain"] ?: 0f
                    val hg = slot.params["highGain"] ?: 0f
                    RotaryKnob("LOW", (lg + 12f) / 24f, "${lg.toInt()}dB", { onParam("lowGain", (it - 0.5f) * 24f) }, bipolar = true, size = 40.dp)
                    RotaryKnob("MID1", (m1 + 12f) / 24f, "${m1.toInt()}dB", { onParam("mid1Gain", (it - 0.5f) * 24f) }, bipolar = true, size = 40.dp)
                    RotaryKnob("MID2", (m2 + 12f) / 24f, "${m2.toInt()}dB", { onParam("mid2Gain", (it - 0.5f) * 24f) }, bipolar = true, size = 40.dp)
                    RotaryKnob("HIGH", (hg + 12f) / 24f, "${hg.toInt()}dB", { onParam("highGain", (it - 0.5f) * 24f) }, bipolar = true, size = 40.dp)
                }
                EffectType.GRAPHIC_EQ -> {
                    val labels = listOf("60", "150", "400", "1k", "2.4k", "6k", "12k", "16k")
                    for (b in 0 until 8) {
                        val g = slot.params["b$b"] ?: 0f
                        RotaryKnob(labels[b], (g + 12f) / 24f, "${g.toInt()}dB", { onParam("b$b", (it - 0.5f) * 24f) }, bipolar = true, size = 36.dp)
                    }
                }
                EffectType.COMPRESSOR -> {
                    val th = slot.params["thresholdDb"] ?: -16f
                    val rat = slot.params["ratio"] ?: 4f
                    val mk = slot.params["makeupDb"] ?: 2f
                    val sc = slot.params["sidechainAmount"] ?: 0f
                    RotaryKnob("THRESH", (th + 48f) / 48f, "${th.toInt()}dB", { onParam("thresholdDb", -48f + it * 48f) }, size = 40.dp)
                    RotaryKnob("RATIO", (rat - 1f) / 15f, String.format("%.1f:1", rat), { onParam("ratio", 1f + it * 15f) }, size = 40.dp)
                    RotaryKnob("MAKEUP", mk / 18f, "+${mk.toInt()}dB", { onParam("makeupDb", it * 18f) }, size = 40.dp)
                    RotaryKnob("SC DUCK", sc, "${(sc * 100).toInt()}%", { onParam("sidechainAmount", it) }, accentColor = StudioViolet, size = 40.dp)
                }
                EffectType.LIMITER -> {
                    val ceil = slot.params["ceilingDb"] ?: -0.3f
                    val drv = slot.params["driveDb"] ?: 2f
                    RotaryKnob("CEIL", (ceil + 12f) / 12f, String.format("%.1fdB", ceil), { onParam("ceilingDb", -12f + it * 12f) }, size = 40.dp)
                    RotaryKnob("DRIVE", drv / 18f, "+${drv.toInt()}dB", { onParam("driveDb", it * 18f) }, size = 40.dp)
                }
                EffectType.REVERB -> {
                    val rm = slot.params["roomSize"] ?: 0.55f
                    val dmp = slot.params["damping"] ?: 0.45f
                    val pre = slot.params["preDelayMs"] ?: 18f
                    RotaryKnob("SIZE", rm, "${(rm * 100).toInt()}%", { onParam("roomSize", it) }, size = 40.dp)
                    RotaryKnob("DAMP", dmp, "${(dmp * 100).toInt()}%", { onParam("damping", it) }, size = 40.dp)
                    RotaryKnob("PREDLY", pre / 100f, "${pre.toInt()}ms", { onParam("preDelayMs", it * 100f) }, size = 40.dp)
                }
                EffectType.DELAY -> {
                    val tm = slot.params["timeMs"] ?: 375f
                    val fb = slot.params["feedback"] ?: 0.4f
                    val hc = slot.params["highCutHz"] ?: 5500f
                    RotaryKnob("TIME", tm / 1200f, "${tm.toInt()}ms", { onParam("timeMs", 30f + it * 1170f) }, size = 40.dp)
                    RotaryKnob("FDBK", fb / 0.9f, "${(fb * 100).toInt()}%", { onParam("feedback", it * 0.9f) }, size = 40.dp)
                    RotaryKnob("HICUT", hc / 14000f, "${hc.toInt()}Hz", { onParam("highCutHz", 500f + it * 13500f) }, size = 40.dp)
                }
                EffectType.CHORUS, EffectType.FLANGER, EffectType.PHASER -> {
                    val rt = slot.params["rateHz"] ?: 0.8f
                    val dp = slot.params["depth"] ?: 0.5f
                    RotaryKnob("RATE", rt / 6f, String.format("%.1fHz", rt), { onParam("rateHz", 0.1f + it * 5.9f) }, size = 40.dp)
                    RotaryKnob("DEPTH", dp, "${(dp * 100).toInt()}%", { onParam("depth", it) }, size = 40.dp)
                }
                EffectType.DISTORTION -> {
                    val dr = slot.params["drive"] ?: 0.35f
                    val tn = slot.params["tone"] ?: 0.65f
                    RotaryKnob("DRIVE", dr, "${(dr * 100).toInt()}%", { onParam("drive", it) }, accentColor = StudioCrimson, size = 40.dp)
                    RotaryKnob("TONE", tn, "${(tn * 100).toInt()}%", { onParam("tone", it) }, size = 40.dp)
                }
                EffectType.FILTER -> {
                    val cut = slot.params["cutoffHz"] ?: 3500f
                    val res = slot.params["resonance"] ?: 0.3f
                    RotaryKnob("CUT", cut / 14000f, "${cut.toInt()}Hz", { onParam("cutoffHz", 80f + it * 13920f) }, accentColor = StudioViolet, size = 40.dp)
                    RotaryKnob("RESO", res, "${(res * 100).toInt()}%", { onParam("resonance", it * 0.9f) }, accentColor = StudioViolet, size = 40.dp)
                }
                EffectType.STEREO_ENHANCER -> {
                    val w = slot.params["width"] ?: 1.35f
                    val hs = slot.params["haasMs"] ?: 4f
                    RotaryKnob("WIDTH", w / 2f, "${(w * 100).toInt()}%", { onParam("width", it * 2f) }, size = 40.dp)
                    RotaryKnob("HAAS", hs / 20f, "${hs.toInt()}ms", { onParam("haasMs", it * 20f) }, size = 40.dp)
                }
                EffectType.NOISE_GATE -> {
                    val th = slot.params["thresholdDb"] ?: -42f
                    val rel = slot.params["releaseMs"] ?: 90f
                    RotaryKnob("THRESH", (th + 80f) / 74f, "${th.toInt()}dB", { onParam("thresholdDb", -80f + it * 74f) }, size = 40.dp)
                    RotaryKnob("REL", rel / 400f, "${rel.toInt()}ms", { onParam("releaseMs", 10f + it * 390f) }, size = 40.dp)
                }
                EffectType.AUTO_PAN -> {
                    val rt = slot.params["rateHz"] ?: 1.5f
                    val dp = slot.params["depth"] ?: 0.7f
                    RotaryKnob("RATE", rt / 10f, String.format("%.1fHz", rt), { onParam("rateHz", 0.1f + it * 9.9f) }, size = 40.dp)
                    RotaryKnob("DEPTH", dp, "${(dp * 100).toInt()}%", { onParam("depth", it) }, size = 40.dp)
                }
                EffectType.PITCH_CORRECTION -> {
                    val sp = slot.params["retuneSpeed"] ?: 0.75f
                    val sc = (slot.params["scale"] ?: 0f).toInt()
                    RotaryKnob("RETUNE", sp, "${(sp * 100).toInt()}%", { onParam("retuneSpeed", it) }, accentColor = StudioEmerald, size = 40.dp)
                    StudioChipButton(if (sc == 1) "Minor" else "Major", true, {
                        onParam("scale", if (sc == 1) 0f else 1f)
                    }, activeColor = StudioEmerald)
                }
            }
        }

        if (slot.type == EffectType.COMPRESSOR) {
            Box {
                val srcName = availableTracks.find { it.first == slot.sidechainSourceTrackId }?.second ?: "None"
                StudioChipButton("Sidechain Source: $srcName", slot.sidechainSourceTrackId != null, { scMenuOpen = true }, activeColor = StudioViolet)
                DropdownMenu(expanded = scMenuOpen, onDismissRequest = { scMenuOpen = false }) {
                    availableTracks.forEach { (id, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            onSidechain(id); scMenuOpen = false
                        })
                    }
                }
            }
        }
    }
}
