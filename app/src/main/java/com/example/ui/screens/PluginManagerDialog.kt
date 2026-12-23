package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.InstrumentType
import com.example.model.SynthEngineMode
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
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

@Composable
fun PluginManagerDialog(
    state: DawUiState,
    viewModel: DawViewModel,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf("EFFECTS") } // EFFECTS, SYNTHS, INSTRUMENTS
    var search by remember { mutableStateOf("") }
    val q = search.trim().lowercase()
    val targetChannelId = state.selectedMixerChannelId.ifEmpty { "master" }
    val targetTrackId = state.selectedTrackId.ifEmpty { state.project.tracks.firstOrNull()?.id.orEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Plugin Manager", style = MaterialTheme.typography.titleMedium, color = StudioAmber)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChipButton("22 DSP FX", tab == "EFFECTS", { tab = "EFFECTS" }, activeColor = StudioCyan)
                    StudioChipButton("6 Synth Engines", tab == "SYNTHS", { tab = "SYNTHS" }, activeColor = StudioAmber)
                    StudioChipButton("21 Instruments", tab == "INSTRUMENTS", { tab = "INSTRUMENTS" }, activeColor = StudioEmerald)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filter built-in plugins...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plugin_mgr_search")
                )
                Text(
                    text = "Native Android DSP plugins run zero-latency in-app. Desktop Windows .vst3 / macOS .au binaries are not ABI-compatible with Android.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (tab) {
                        "EFFECTS" -> {
                            val list = EffectType.entries.filter {
                                q.isEmpty() || it.displayName.lowercase().contains(q) || it.category.lowercase().contains(q)
                            }
                            items(list, key = { it.name }) { fx ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(StudioCard)
                                        .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(fx.displayName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                        Text(fx.category, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                    StudioChipButton(
                                        label = "+ Insert",
                                        selected = false,
                                        onClick = {
                                            viewModel.addEffectToChannel(targetChannelId, fx)
                                            viewModel.showStatus("Loaded ${fx.displayName} on $targetChannelId")
                                        },
                                        activeColor = StudioCyan
                                    )
                                }
                            }
                        }
                        "SYNTHS" -> {
                            val list = SynthEngineMode.entries.filter { q.isEmpty() || it.label.lowercase().contains(q) }
                            items(list, key = { it.name }) { engine ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(StudioCard)
                                        .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${engine.label} Engine", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                        Text("Polyphonic DSP Synthesizer", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                    StudioChipButton(
                                        label = "Load Track",
                                        selected = false,
                                        onClick = {
                                            val tr = state.project.tracks.find { it.id == targetTrackId }
                                            if (tr != null) {
                                                viewModel.updateTrackSynthConfig(tr.id, tr.synthConfig.copy(engineMode = engine))
                                                viewModel.showStatus("Loaded ${engine.label} on ${tr.name}")
                                            }
                                        },
                                        activeColor = StudioAmber
                                    )
                                }
                            }
                        }
                        else -> {
                            val list = InstrumentType.entries.filter {
                                q.isEmpty() || it.displayName.lowercase().contains(q) || it.category.name.lowercase().contains(q)
                            }
                            items(list, key = { it.name }) { inst ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(StudioCard)
                                        .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(inst.displayName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                        Text(inst.category.name, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                    StudioChipButton(
                                        label = "Load Track",
                                        selected = false,
                                        onClick = {
                                            if (targetTrackId.isNotEmpty()) {
                                                viewModel.setTrackInstrument(targetTrackId, inst)
                                                viewModel.showStatus("Assigned ${inst.displayName}")
                                            }
                                        },
                                        activeColor = StudioEmerald
                                    )
                                }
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
fun FloatingPluginWindowDialog(
    state: DawUiState,
    viewModel: DawViewModel
) {
    val pair = state.floatingPluginWindow ?: return
    val (channelId, slotId) = pair
    val channel = viewModel.getMixerChannel(channelId)
    val slot = channel.effects.find { it.id == slotId } ?: run {
        viewModel.closeFloatingPluginWindow()
        return
    }

    AlertDialog(
        onDismissRequest = { viewModel.closeFloatingPluginWindow() },
        containerColor = StudioPanel,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.type.displayName, style = MaterialTheme.typography.titleMedium, color = StudioAmber)
                    Text("${channel.name} • ${slot.type.category}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioChipButton(
                        label = if (slot.usingSlotB) "Slot B" else "Slot A",
                        selected = slot.usingSlotB,
                        onClick = { viewModel.toggleEffectAbSlot(channelId, slotId) },
                        activeColor = StudioCyan
                    )
                    StudioChipButton(
                        label = "Copy→B",
                        selected = false,
                        onClick = { viewModel.copyEffectSlotAToB(channelId, slotId) },
                        activeColor = StudioAmber
                    )
                    StudioChipButton(
                        label = if (slot.enabled) "ACTIVE" else "BYPASS",
                        selected = slot.enabled,
                        onClick = { viewModel.toggleEffectEnabled(channelId, slotId) },
                        activeColor = StudioEmerald
                    )
                }
            }
        },
        text = {
            EffectParamsFlow(
                slot = slot,
                onMix = { viewModel.updateEffectSlot(channelId, slotId, mix = it) },
                onParam = { k, v -> viewModel.updateEffectSlot(channelId, slotId, paramKey = k, paramVal = v) }
            )
        },
        confirmButton = {
            StudioChipButton("Close Window", true, { viewModel.closeFloatingPluginWindow() }, activeColor = StudioCyan)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectParamsFlow(
    slot: EffectSlot,
    onMix: (Float) -> Unit,
    onParam: (String, Float) -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioObsidian)
            .padding(8.dp),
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
            EffectType.MULTIBAND_COMPRESSOR -> {
                val l = slot.params["lowGain"] ?: 1f
                val m = slot.params["midGain"] ?: 1f
                val h = slot.params["highGain"] ?: 1f
                val lt = slot.params["lowThresh"] ?: -18f
                RotaryKnob("LO GAIN", l / 2f, String.format("%.1fx", l), { onParam("lowGain", it * 2f) }, size = 40.dp)
                RotaryKnob("MID GAIN", m / 2f, String.format("%.1fx", m), { onParam("midGain", it * 2f) }, size = 40.dp)
                RotaryKnob("HI GAIN", h / 2f, String.format("%.1fx", h), { onParam("highGain", it * 2f) }, size = 40.dp)
                RotaryKnob("LO THR", (lt + 48f) / 48f, "${lt.toInt()}dB", { onParam("lowThresh", -48f + it * 48f) }, accentColor = StudioViolet, size = 40.dp)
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
            EffectType.CONVOLUTION_REVERB -> {
                val dec = slot.params["decay"] ?: 0.65f
                val tn = slot.params["tone"] ?: 0.6f
                val ir = (slot.params["irType"] ?: 0f).toInt()
                val irNames = listOf("Hall", "Plate", "Cathedral")
                RotaryKnob("DECAY", dec, "${(dec * 100).toInt()}%", { onParam("decay", it) }, size = 40.dp)
                RotaryKnob("TONE", tn, "${(tn * 100).toInt()}%", { onParam("tone", it) }, size = 40.dp)
                StudioChipButton("IR: ${irNames[ir.coerceIn(0, 2)]}", true, { onParam("irType", ((ir + 1) % 3).toFloat()) }, activeColor = StudioCyan)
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
                RotaryKnob("DRIVE", dr, "${(dr * 100).toInt()}%", { onParam("drive", it) }, size = 40.dp)
                RotaryKnob("TONE", tn, "${(tn * 100).toInt()}%", { onParam("tone", it) }, size = 40.dp)
            }
            EffectType.TAPE_SIMULATION -> {
                val sat = slot.params["saturation"] ?: 0.4f
                val flt = slot.params["flutter"] ?: 0.2f
                val wrm = slot.params["warmth"] ?: 0.5f
                RotaryKnob("SAT", sat, "${(sat * 100).toInt()}%", { onParam("saturation", it) }, size = 40.dp)
                RotaryKnob("FLUTTER", flt, "${(flt * 100).toInt()}%", { onParam("flutter", it) }, size = 40.dp)
                RotaryKnob("WARMTH", wrm, "${(wrm * 100).toInt()}%", { onParam("warmth", it) }, size = 40.dp)
            }
            EffectType.ANALOG_SIMULATION -> {
                val drv = slot.params["drive"] ?: 0.3f
                val crs = slot.params["crosstalk"] ?: 0.2f
                val his = slot.params["hiss"] ?: 0.05f
                RotaryKnob("DRIVE", drv, "${(drv * 100).toInt()}%", { onParam("drive", it) }, size = 40.dp)
                RotaryKnob("XTALK", crs, "${(crs * 100).toInt()}%", { onParam("crosstalk", it) }, size = 40.dp)
                RotaryKnob("NOISE", his / 0.3f, "${(his * 100).toInt()}%", { onParam("hiss", it * 0.3f) }, size = 40.dp)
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
            EffectType.TRANSIENT_SHAPER -> {
                val atk = slot.params["attack"] ?: 0.35f
                val sus = slot.params["sustain"] ?: 0f
                RotaryKnob("ATTACK", (atk + 1f) * 0.5f, "${(atk * 100).toInt()}%", { onParam("attack", it * 2f - 1f) }, bipolar = true, size = 40.dp)
                RotaryKnob("SUSTAIN", (sus + 1f) * 0.5f, "${(sus * 100).toInt()}%", { onParam("sustain", it * 2f - 1f) }, bipolar = true, size = 40.dp)
            }
            EffectType.DE_ESSER -> {
                val fr = slot.params["freqHz"] ?: 6500f
                val th = slot.params["thresholdDb"] ?: -24f
                val rd = slot.params["reduction"] ?: 0.6f
                RotaryKnob("FREQ", (fr - 3000f) / 9000f, "${fr.toInt()}Hz", { onParam("freqHz", 3000f + it * 9000f) }, size = 40.dp)
                RotaryKnob("THRESH", (th + 48f) / 48f, "${th.toInt()}dB", { onParam("thresholdDb", -48f + it * 48f) }, size = 40.dp)
                RotaryKnob("REDUCT", rd, "${(rd * 100).toInt()}%", { onParam("reduction", it) }, size = 40.dp)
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
                StudioChipButton(if (sc == 1) "Minor" else "Major", true, { onParam("scale", if (sc == 1) 0f else 1f) }, activeColor = StudioEmerald)
            }
            EffectType.FREQUENCY_SHIFTER -> {
                val sh = slot.params["shiftHz"] ?: 12f
                RotaryKnob("SHIFT", (sh + 200f) / 400f, "${sh.toInt()}Hz", { onParam("shiftHz", -200f + it * 400f) }, bipolar = true, size = 40.dp)
            }
        }
    }
}
