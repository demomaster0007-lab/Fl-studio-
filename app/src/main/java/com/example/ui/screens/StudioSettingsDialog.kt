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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel
import com.example.viewmodel.ShortcutAction
import com.example.viewmodel.StudioThemeAccent
import com.example.viewmodel.StudioWorkspace

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioSettingsDialog(
    state: DawUiState,
    viewModel: DawViewModel,
    onDismiss: () -> Unit
) {
    val keyChoices = listOf("Space", "Enter", "R", "B", "K", "L", "F11", "Ctrl+Z", "Ctrl+Y", "Ctrl+S")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Studio Workspace & Shortcuts", style = MaterialTheme.typography.titleMedium, color = StudioAmber) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Theme Accent Picker
                Text("STUDIO THEME ACCENT", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioThemeAccent.entries.forEach { accent ->
                        val selected = state.themeAccent == accent
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) accent.color.copy(alpha = 0.2f) else StudioCard)
                                .border(1.dp, if (selected) accent.color else StudioBorder, RoundedCornerShape(8.dp))
                                .clickable { viewModel.setThemeAccent(accent) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(accent.color))
                            Text(accent.title, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                    }
                }

                // Customizable Toolbar Workspaces
                Text("VISIBLE WORKSPACE TABS (MIN 2)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioWorkspace.entries.forEach { ws ->
                        StudioChipButton(
                            label = ws.shortLabel,
                            selected = ws in state.visibleToolbarWorkspaces,
                            onClick = { viewModel.toggleToolbarWorkspaceVisibility(ws) },
                            activeColor = StudioCyan,
                            testTag = "settings_ws_${ws.name}"
                        )
                    }
                }

                // Audio Buffer Size
                Text("AUDIO ENGINE BUFFER", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(256, 512, 1024).forEach { sz ->
                        StudioChipButton(
                            label = "$sz frames",
                            selected = state.audioBufferSize == sz,
                            onClick = { viewModel.setAudioBufferSize(sz) },
                            activeColor = StudioEmerald
                        )
                    }
                }

                // Customizable Keyboard Shortcuts
                Text("KEYBOARD SHORTCUTS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShortcutAction.entries.forEach { action ->
                        var menuOpen by remember { mutableStateOf(false) }
                        val currentKey = state.shortcutConfig.keyFor(action)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioCard)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(action.label, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            Box {
                                StudioChipButton(
                                    label = currentKey,
                                    selected = true,
                                    onClick = { menuOpen = true },
                                    activeColor = StudioAmber
                                )
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    keyChoices.forEach { k ->
                                        DropdownMenuItem(
                                            text = { Text(k) },
                                            onClick = {
                                                viewModel.updateShortcutBinding(action, k)
                                                menuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Honest Capability Boundary Summary
                Text(
                    text = "Engine Info: Gemini AI Producer & Multimodal Analysis run via Firebase AI Logic (App Check). Offline stem separation uses STFT+HPSS+Wiener+M/S DSP; external Demucs servers are supported optionally. Export supports WAV (16/24/32f), AAC/M4A & native FLAC where MediaCodec allows.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            StudioChipButton("Done", true, onDismiss, activeColor = StudioEmerald, testTag = "settings_done_btn")
        }
    )
}
