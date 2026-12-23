package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.viewmodel.BrowserSortMode
import com.example.ui.components.StudioChipButton
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.DawUiState
import com.example.viewmodel.DawViewModel

@Composable
fun DesktopBrowserPanel(
    state: DawUiState,
    viewModel: DawViewModel,
    modifier: Modifier = Modifier
) {
    val categories = listOf(
        "All", "808 & Bass", "Kicks", "Snares", "Hi-Hats",
        "Percussion", "Piano", "Audio Loops", "Imported"
    )
    val q = state.browserSearch.trim().lowercase()
    val filteredRaw = state.sampleLibrary.filter { item ->
        val matchesCat = state.browserCategory == "All" || item.category.equals(state.browserCategory, ignoreCase = true)
        val matchesFav = !state.browserFavoritesOnly || item.isFavorite
        val matchesSearch = q.isEmpty() ||
            item.name.lowercase().contains(q) ||
            item.category.lowercase().contains(q) ||
            item.tags.any { it.lowercase().contains(q) } ||
            (item.keySignature?.lowercase()?.contains(q) == true)
        matchesCat && matchesFav && matchesSearch
    }
    val filtered = when (state.browserSortMode) {
        BrowserSortMode.NAME -> filteredRaw.sortedBy { it.name.lowercase() }
        BrowserSortMode.BPM -> filteredRaw.sortedBy { it.bpm ?: 999f }
        BrowserSortMode.KEY -> filteredRaw.sortedBy { it.keySignature ?: "ZZZ" }
        BrowserSortMode.RECENT -> filteredRaw.sortedBy { item ->
            val idx = state.recentSampleIds.indexOf(item.id)
            if (idx == -1) Int.MAX_VALUE else idx
        }
    }

    val activeTrackId = state.selectedTrackId.ifEmpty { state.project.tracks.firstOrNull()?.id.orEmpty() }

    Column(
        modifier = modifier
            .width(248.dp)
            .fillMaxHeight()
            .background(StudioPanel)
            .border(0.5.dp, StudioBorder)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("FL BROWSER", style = MaterialTheme.typography.titleSmall, color = StudioAmber)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioChipButton(
                    label = "Fav",
                    selected = state.browserFavoritesOnly,
                    onClick = { viewModel.setBrowserFilter(favoritesOnly = !state.browserFavoritesOnly) },
                    activeColor = StudioGold,
                    testTag = "browser_fav_filter"
                )
                IconButton(onClick = { viewModel.toggleBrowser() }, modifier = Modifier.testTag("browser_close_btn")) {
                    Icon(Icons.Default.Close, contentDescription = "Close Browser", tint = TextMuted)
                }
            }
        }

        OutlinedTextField(
            value = state.browserSearch,
            onValueChange = { viewModel.setBrowserFilter(search = it) },
            placeholder = { Text("Search samples & tags...", style = MaterialTheme.typography.labelSmall) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("browser_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            categories.forEach { cat ->
                StudioChipButton(
                    label = cat,
                    selected = state.browserCategory == cat,
                    onClick = { viewModel.setBrowserFilter(category = cat) },
                    activeColor = StudioCyan
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sort:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            BrowserSortMode.entries.forEach { sm ->
                StudioChipButton(
                    label = sm.label,
                    selected = state.browserSortMode == sm,
                    onClick = { viewModel.setBrowserSortMode(sm) },
                    activeColor = StudioAmber
                )
            }
        }

        Text(
            text = "${filtered.size} items",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioObsidian)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.id }) { sample ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                        .clickable {
                            val key = sample.filePath ?: sample.builtInKey
                            if (key != null) {
                                viewModel.audioEngine.triggerSamplePreview(key)
                                viewModel.markSampleUsed(sample.id)
                            }
                        }
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val key = sample.filePath ?: sample.builtInKey ?: return@IconButton
                                viewModel.audioEngine.triggerSamplePreview(key)
                                viewModel.markSampleUsed(sample.id)
                            },
                            modifier = Modifier.testTag("browser_audition_${sample.id}")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Audition ${sample.name}", tint = StudioCyan)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sample.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(sample.category)
                                    sample.bpm?.let { append(" • ${it.toInt()} BPM") }
                                    sample.keySignature?.let { append(" • $it") }
                                    if (sample.tags.isNotEmpty()) append(" • #${sample.tags.take(2).joinToString(" #")}")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleFavoriteSample(sample.id) },
                            modifier = Modifier.testTag("browser_star_${sample.id}")
                        ) {
                            Icon(
                                imageVector = if (sample.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = "Toggle Favorite ${sample.name}",
                                tint = if (sample.isFavorite) StudioGold else TextMuted
                            )
                        }
                    }

                    // Mini waveform strip
                    Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                        val bars = 18
                        val stepX = size.width / bars
                        val mid = size.height / 2f
                        val hash = sample.id.hashCode()
                        for (b in 0 until bars) {
                            val amp = (0.25f + (((hash xor (b * 31)) and 0xFF) / 255f) * 0.7f) * (size.height * 0.45f)
                            val x = b * stepX + stepX * 0.5f
                            drawLine(StudioCyan.copy(alpha = 0.55f), Offset(x, mid - amp), Offset(x, mid + amp), 2.dp.toPx())
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioChipButton(
                            label = "Load",
                            selected = false,
                            onClick = {
                                if (activeTrackId.isNotEmpty()) {
                                    viewModel.assignSampleToTrack(activeTrackId, sample)
                                    viewModel.markSampleUsed(sample.id)
                                }
                            },
                            activeColor = StudioAmber
                        )
                        StudioChipButton(
                            label = "+Sampler",
                            selected = false,
                            onClick = {
                                viewModel.loadSampleAsNewSamplerTrack(sample)
                                viewModel.markSampleUsed(sample.id)
                            },
                            activeColor = StudioEmerald
                        )
                        IconButton(
                            onClick = {
                                viewModel.openSampleInAudioEditor(sample)
                                viewModel.markSampleUsed(sample.id)
                            },
                            modifier = Modifier.testTag("browser_edison_${sample.id}")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit in Edison", tint = StudioCyan)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}
