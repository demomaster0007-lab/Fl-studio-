package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.StudioWorkspace

@Composable
fun DesktopFloatingArea(
    state: DawUiState,
    viewModel: DawViewModel,
    windowContent: @Composable (StudioWorkspace) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    Column(modifier = modifier.fillMaxSize().background(StudioObsidian)) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val containerW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val containerH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

            val visibleWindows = state.floatingWindows
                .filterNot { it.minimized }
                .sortedBy { it.zOrder }

            visibleWindows.forEachIndexed { orderIdx, win ->
                val isTop = orderIdx == visibleWindows.lastIndex
                val winMod = if (win.maximized) {
                    Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                } else {
                    Modifier
                        .offset {
                            IntOffset(
                                (win.xFraction * containerW).toInt(),
                                (win.yFraction * containerH).toInt()
                            )
                        }
                        .width(maxWidth * win.widthFraction)
                        .height(maxHeight * win.heightFraction)
                }

                Box(
                    modifier = winMod
                        .zIndex(win.zOrder.toFloat())
                        .shadow(10.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioPanel)
                        .border(
                            width = if (isTop) 1.5.dp else 1.dp,
                            color = if (isTop) StudioAmber else StudioBorder,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.focusFloatingWindow(win.workspace) }
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Draggable Title Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .background(if (isTop) StudioCardElevated else StudioPanel)
                                .border(0.5.dp, StudioBorder)
                                .pointerInput(win.workspace, containerW, containerH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        viewModel.focusFloatingWindow(win.workspace)
                                        viewModel.moveFloatingWindow(
                                            win.workspace,
                                            drag.x / containerW,
                                            drag.y / containerH
                                        )
                                    }
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.OpenWith, contentDescription = null, tint = if (isTop) StudioAmber else TextMuted, modifier = Modifier.size(14.dp))
                                Text(
                                    text = win.workspace.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isTop) StudioAmber else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { viewModel.toggleMinimizeFloatingWindow(win.workspace) }) {
                                    Icon(Icons.Default.Minimize, contentDescription = "Minimize ${win.workspace.title}", tint = TextMuted)
                                }
                                IconButton(onClick = { viewModel.toggleMaximizeFloatingWindow(win.workspace) }) {
                                    Icon(Icons.Default.CropSquare, contentDescription = "Maximize ${win.workspace.title}", tint = StudioCyan)
                                }
                                IconButton(onClick = { viewModel.closeFloatingWindow(win.workspace) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close ${win.workspace.title}", tint = StudioCrimson)
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            windowContent(win.workspace)
                        }
                    }

                    // Bottom-Right Drag Resize Grip
                    if (!win.maximized) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(24.dp)
                                .pointerInput(win.workspace, containerW, containerH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        viewModel.resizeFloatingWindow(
                                            win.workspace,
                                            drag.x / containerW,
                                            drag.y / containerH
                                        )
                                    }
                                },
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(10.dp)
                                    .background(StudioAmber.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }

        // Desktop Window Taskbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioPanel)
                .border(0.5.dp, StudioBorder)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("WINDOWS:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            StudioWorkspace.entries.forEach { ws ->
                val win = state.floatingWindows.find { it.workspace == ws }
                val isOpen = win != null && !win.minimized
                StudioChipButton(
                    label = if (win?.minimized == true) "${ws.shortLabel} (Min)" else ws.shortLabel,
                    selected = isOpen,
                    onClick = { viewModel.openFloatingWindow(ws) },
                    activeColor = if (win?.minimized == true) StudioCyan else StudioAmber,
                    testTag = "desktop_win_task_${ws.name}"
                )
            }
            Spacer(Modifier.width(8.dp))
        }
    }
}
