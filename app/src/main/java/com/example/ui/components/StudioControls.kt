package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioIntelligence
import com.example.audio.MeterReading
import com.example.model.MusicalScale
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DawEditHelpers
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StudioChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = StudioAmber,
    testTag: String? = null
) {
    val bg = if (selected) activeColor.copy(alpha = 0.22f) else StudioCard
    val border = if (selected) activeColor else StudioBorder
    val txtColor = if (selected) activeColor else TextSecondary

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = txtColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun RotaryKnob(
    label: String,
    value: Float, // 0..1 normalized
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = StudioAmber,
    bipolar: Boolean = false,
    size: Dp = 48.dp
) {
    var current by remember(value) { mutableStateOf(value.coerceIn(0f, 1f)) }

    Column(
        modifier = modifier.semantics { contentDescription = "$label $valueText" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(size)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val delta = (-dragAmount.y + dragAmount.x * 0.5f) / 160f
                        current = (current + delta).coerceIn(0f, 1f)
                        onValueChange(current)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = this.size.minDimension * 0.38f
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val startAngle = 135f
                val totalSweep = 270f

                // Track arc
                drawArc(
                    color = StudioBorder,
                    startAngle = startAngle,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )

                // Active arc
                if (bipolar) {
                    val midAngle = 270f
                    val sweep = (current - 0.5f) * totalSweep
                    drawArc(
                        color = accentColor,
                        startAngle = midAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                } else {
                    drawArc(
                        color = accentColor,
                        startAngle = startAngle,
                        sweepAngle = current * totalSweep,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Inner knob body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioCardElevated, StudioObsidian),
                        center = center,
                        radius = r * 0.78f
                    ),
                    radius = r * 0.76f,
                    center = center
                )
                drawCircle(
                    color = StudioBorder,
                    radius = r * 0.76f,
                    center = center,
                    style = Stroke(1.dp.toPx())
                )

                // Indicator line
                val angleRad = ((startAngle + current * totalSweep) * PI / 180.0).toFloat()
                val p1 = Offset(center.x + cos(angleRad) * (r * 0.28f), center.y + sin(angleRad) * (r * 0.28f))
                val p2 = Offset(center.x + cos(angleRad) * (r * 0.68f), center.y + sin(angleRad) * (r * 0.68f))
                drawLine(
                    color = accentColor,
                    start = p1,
                    end = p2,
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextMuted,
            maxLines = 1
        )
    }
}

@Composable
fun StereoPeakMeter(
    meter: MeterReading,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val barW = (w - 2.dp.toPx()) / 2f
        val segments = 14
        val segH = (h - (segments - 1) * 1.5.dp.toPx()) / segments

        fun drawChannel(x: Float, level: Float) {
            for (s in 0 until segments) {
                val frac = (s + 1).toFloat() / segments
                val y = h - (s + 1) * segH - s * 1.5.dp.toPx()
                val lit = level >= frac * 0.92f
                val activeColor = when {
                    frac > 0.85f -> StudioCrimson
                    frac > 0.68f -> StudioAmber
                    else -> StudioEmerald
                }
                drawRoundRect(
                    color = if (lit) activeColor else StudioObsidian,
                    topLeft = Offset(x, y),
                    size = Size(barW, segH),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }
        }
        drawChannel(0f, meter.leftPeak)
        drawChannel(barW + 2.dp.toPx(), meter.rightPeak)
    }
}

@Composable
fun VerticalFaderWithMeter(
    value: Float, // 0..1.25
    meter: MeterReading,
    onValueChange: (Float) -> Unit,
    accentColor: Color = StudioAmber,
    modifier: Modifier = Modifier
) {
    val norm = (value / 1.25f).coerceIn(0f, 1f)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(48.dp)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val delta = -dragAmount.y / h
                        val next = ((norm + delta).coerceIn(0f, 1f)) * 1.25f
                        onValueChange(next)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val pad = 10.dp.toPx()
                val trackH = size.height - pad * 2

                // Tick marks
                for (t in 0..8) {
                    val ty = pad + (t / 8f) * trackH
                    drawLine(
                        color = StudioBorder,
                        start = Offset(cx - 12.dp.toPx(), ty),
                        end = Offset(cx - 5.dp.toPx(), ty),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = StudioBorder,
                        start = Offset(cx + 5.dp.toPx(), ty),
                        end = Offset(cx + 12.dp.toPx(), ty),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Fader rail
                drawRoundRect(
                    color = StudioObsidian,
                    topLeft = Offset(cx - 3.dp.toPx(), pad),
                    size = Size(6.dp.toPx(), trackH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )

                val thumbY = pad + (1f - norm) * trackH
                // Fill below thumb
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.45f),
                    topLeft = Offset(cx - 2.dp.toPx(), thumbY),
                    size = Size(4.dp.toPx(), (pad + trackH - thumbY).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )

                // Hardware fader cap
                val capW = 28.dp.toPx()
                val capH = 16.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(StudioCardElevated, StudioPanel)),
                    topLeft = Offset(cx - capW / 2f, thumbY - capH / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(cx - capW / 2f, thumbY - capH / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = Stroke(1.2.dp.toPx())
                )
                drawLine(
                    color = TextPrimary,
                    start = Offset(cx - capW * 0.35f, thumbY),
                    end = Offset(cx + capW * 0.35f, thumbY),
                    strokeWidth = 1.5.dp.toPx()
                )
            }
        }
        StereoPeakMeter(
            meter = meter,
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight()
                .padding(vertical = 8.dp)
        )
    }
}

@Composable
fun SpectrumAndScopePanel(
    spectrum: FloatArray,
    oscilloscope: FloatArray,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioObsidian)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Spectrum Analyzer
        Column(modifier = Modifier.weight(1.4f).fillMaxHeight()) {
            Text("SPECTRUM (FFT)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Spacer(Modifier.height(4.dp))
            Canvas(modifier = Modifier.fillMaxSize()) {
                val n = spectrum.size.coerceAtLeast(1)
                val gap = 2.dp.toPx()
                val bw = (size.width - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val v = spectrum[i].coerceIn(0f, 1f)
                    val bh = (size.height * v).coerceAtLeast(2.dp.toPx())
                    val color = when {
                        v > 0.85f -> StudioCrimson
                        v > 0.6f -> StudioAmber
                        else -> StudioCyan
                    }
                    drawRoundRect(
                        color = color.copy(alpha = 0.88f),
                        topLeft = Offset(i * (bw + gap), size.height - bh),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                }
            }
        }

        // Oscilloscope
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Text("OSCILLOSCOPE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Spacer(Modifier.height(4.dp))
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                drawLine(StudioBorder, Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())
                if (oscilloscope.size > 1) {
                    val path = Path()
                    val stepX = size.width / (oscilloscope.size - 1)
                    for (i in oscilloscope.indices) {
                        val x = i * stepX
                        val y = midY - oscilloscope[i].coerceIn(-1f, 1f) * (size.height * 0.44f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = StudioEmerald, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
}

@Composable
fun LivePerformancePianoDrawer(
    octave: Int,
    sustainPedal: Boolean,
    scale: MusicalScale,
    scaleRoot: Int,
    instrumentLabel: String,
    activeNotes: Set<Int> = emptySet(),
    lastVelocity: Float = 0.85f,
    onOctaveShift: (Int) -> Unit,
    onToggleSustain: () -> Unit,
    onNoteOn: (Int, Float) -> Unit,
    onNoteOff: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var chordMode by remember { mutableStateOf(false) }
    val activeKeys = remember { mutableStateMapOf<Int, Boolean>() }
    val baseMidi = (octave + 1) * 12
    val whiteOffsets = listOf(0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23, 24)
    val blackOffsets = listOf(1 to 0.7f, 3 to 1.7f, 6 to 3.7f, 8 to 4.7f, 10 to 5.7f, 13 to 7.7f, 15 to 8.7f, 18 to 10.7f, 20 to 11.7f, 22 to 12.7f)
    val detectedChord = remember(activeNotes) {
        AudioIntelligence.detectChordName(activeNotes)
    }

    fun triggerDown(midi: Int, velocity: Float) {
        if (activeKeys[midi] == true) return
        activeKeys[midi] = true
        if (chordMode) {
            listOf(0, 4, 7).forEach { onNoteOn((midi + it).coerceIn(21, 108), velocity) }
        } else {
            onNoteOn(midi, velocity)
        }
    }

    fun triggerUp(midi: Int) {
        if (activeKeys[midi] != true) return
        activeKeys.remove(midi)
        if (chordMode) {
            listOf(0, 4, 7).forEach { onNoteOff((midi + it).coerceIn(21, 108)) }
        } else {
            onNoteOff(midi)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioPanel)
            .border(1.dp, StudioBorder)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "$instrumentLabel • C$octave–C${octave + 2}",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Vel: ${(lastVelocity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
                if (detectedChord != "--") {
                    Text(
                        text = "Chord: $detectedChord",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioEmerald
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioChipButton("OCT -", false, { onOctaveShift(-1) }, testTag = "piano_oct_down")
                StudioChipButton("OCT +", false, { onOctaveShift(1) }, testTag = "piano_oct_up")
                StudioChipButton("SUS", sustainPedal, onToggleSustain, activeColor = StudioCyan, testTag = "piano_sustain")
                StudioChipButton("CHORD", chordMode, { chordMode = !chordMode }, activeColor = StudioEmerald, testTag = "piano_chord_mode")
            }
        }
        Spacer(Modifier.height(6.dp))
        // Multi-touch playable keyboard surface with Y-axis velocity sensitivity
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(StudioObsidian)
                .pointerInput(baseMidi, chordMode) {
                    awaitPointerEventScope {
                        val pointerToNote = HashMap<Long, Int>()
                        while (true) {
                            val event = awaitPointerEvent()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val whiteW = w / whiteOffsets.size
                            val blackH = h * 0.60f

                            for (change in event.changes) {
                                change.consume()
                                val pid = change.id.value
                                val pos = change.position
                                val isUp = !change.pressed || event.type == PointerEventType.Release
                                if (isUp || pos.x !in 0f..w || pos.y !in 0f..h) {
                                    pointerToNote.remove(pid)?.let { triggerUp(it) }
                                } else {
                                    var hitMidi: Int? = null
                                    if (pos.y <= blackH) {
                                        for ((off, slot) in blackOffsets) {
                                            val bx = slot * whiteW
                                            val bw = whiteW * 0.62f
                                            if (pos.x in bx..(bx + bw)) {
                                                hitMidi = baseMidi + off
                                                break
                                            }
                                        }
                                    }
                                    if (hitMidi == null) {
                                        val idx = (pos.x / whiteW).toInt().coerceIn(0, whiteOffsets.lastIndex)
                                        hitMidi = baseMidi + whiteOffsets[idx]
                                    }
                                    val prev = pointerToNote[pid]
                                    if (prev != hitMidi) {
                                        if (prev != null) triggerUp(prev)
                                        pointerToNote[pid] = hitMidi
                                        val touchVel = (0.25f + (pos.y / h).coerceIn(0f, 1f) * 0.75f).coerceIn(0.25f, 1f)
                                        triggerDown(hitMidi, touchVel)
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val whiteW = size.width / whiteOffsets.size
                val blackH = size.height * 0.60f
                val blackW = whiteW * 0.62f

                whiteOffsets.forEachIndexed { idx, off ->
                    val midi = baseMidi + off
                    val active = activeKeys[midi] == true
                    val inScale = ((midi - scaleRoot) % 12 + 12) % 12 in scale.intervals
                    val x = idx * whiteW
                    drawRoundRect(
                        color = when {
                            active -> StudioAmber
                            inScale -> Color(0xFFE9EDF5)
                            else -> Color(0xFFBAC2D1)
                        },
                        topLeft = Offset(x + 1.dp.toPx(), 1.dp.toPx()),
                        size = Size(whiteW - 2.dp.toPx(), size.height - 2.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }

                blackOffsets.forEach { (off, slot) ->
                    val midi = baseMidi + off
                    val active = activeKeys[midi] == true
                    val bx = slot * whiteW
                    drawRoundRect(
                        color = if (active) StudioCyan else Color(0xFF151922),
                        topLeft = Offset(bx, 0f),
                        size = Size(blackW, blackH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    drawRoundRect(
                        color = StudioBorder,
                        topLeft = Offset(bx, 0f),
                        size = Size(blackW, blackH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(1.dp.toPx())
                    )
                }
            }
            // Note label overlay on C keys
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                whiteOffsets.forEach { off ->
                    val midi = baseMidi + off
                    Box(modifier = Modifier.weight(1f).padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
                        if (off % 12 == 0) {
                            Text(
                                text = DawEditHelpers.noteName(midi),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = StudioObsidian
                            )
                        }
                    }
                }
            }
        }
    }
}
