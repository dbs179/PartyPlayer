package com.swinefeld.partyplayer.ui.mix

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import com.swinefeld.partyplayer.ui.AddProgress
import com.swinefeld.partyplayer.ui.PlaylistUi

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MixScreen(
    playlists: List<PlaylistUi>,
    selectedIds: Set<String>,
    loading: Boolean,
    addProgress: AddProgress,
    enabledGenres: Set<String>?,
    genreCounts: Map<String, Int>,
    eligiblePool: Int,
    decade: String?,
    discoverEnabled: Boolean,
    similarCount: Int,
    lastFmConfigured: Boolean,
    randomMoodEnabled: Boolean,
    randomDecadeEnabled: Boolean,
    sameArtistBatchEnabled: Boolean,
    sameArtistEveryN: Int,
    filterExplicit: Boolean,
    kidsLock: Boolean,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDefaults: () -> Unit,
    onRefresh: () -> Unit,
    onAdd: (Int) -> Unit,
    onMood: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleDecade: (String) -> Unit,
    onDiscoverEnabled: (Boolean) -> Unit,
    onSimilarCount: (Int) -> Unit,
    onRandomMood: (Boolean) -> Unit,
    onRandomDecade: (Boolean) -> Unit,
    onSameArtistBatchEnabled: (Boolean) -> Unit,
    onSameArtistEveryN: (Int) -> Unit,
    onFilterExplicit: (Boolean) -> Unit,
    onKidsLock: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var playlistsExpanded by rememberSaveable { mutableStateOf(true) }
    val activeGenres = enabledGenres ?: GenreBuckets.ALL_IDS
    val mood = GenreBuckets.moodForSelection(enabledGenres)

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            item(key = "mix-head") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mix", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (eligiblePool > 0) "~$eligiblePool tracks match" else "Pool updates after playlists load",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            }
            item(key = "mood") {
                LabelRow("Mood")
                ChipRow {
                    for ((id, label) in GenreBuckets.MOOD_LABELS) {
                        FilterChip(
                            selected = mood == id,
                            onClick = { onMood(id) },
                            enabled = lastFmConfigured && !kidsLock,
                            label = { Text(label) },
                        )
                    }
                    if (mood == "custom") {
                        FilterChip(selected = true, onClick = {}, enabled = false, label = { Text("Custom") })
                    }
                }
            }
            item(key = "decade") {
                LabelRow("Decade")
                ChipRow {
                    for (pack in DecadePacks.ALL) {
                        FilterChip(
                            selected = decade == pack.id,
                            onClick = { onToggleDecade(pack.id) },
                            enabled = !kidsLock,
                            label = { Text(pack.label) },
                        )
                    }
                }
            }
            item(key = "genres") {
                LabelRow("Genres")
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (bucket in GenreBuckets.ALL) {
                        val count = genreCounts[bucket.id]
                        val label = if (count != null && count > 0) "${bucket.label} ($count)" else bucket.label
                        FilterChip(
                            selected = bucket.id in activeGenres,
                            onClick = { onToggleGenre(bucket.id) },
                            enabled = lastFmConfigured && !kidsLock,
                            label = { Text(label) },
                        )
                    }
                }
            }
            item(key = "toggles") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ToggleRow(
                        title = "Discover",
                        hint = if (lastFmConfigured) "~$similarCount Songs Like per batch" else "Needs Last.fm key",
                        checked = discoverEnabled && lastFmConfigured,
                        enabled = lastFmConfigured,
                        onChecked = onDiscoverEnabled,
                    )
                    if (lastFmConfigured && discoverEnabled) {
                        ChipRow(pad = false) {
                            listOf(1, 2, 3, 5).forEach { n ->
                                FilterChip(
                                    selected = similarCount == n,
                                    onClick = { onSimilarCount(n) },
                                    label = { Text("$n / batch") },
                                )
                            }
                        }
                    }
                    ToggleRow(
                        title = "Random Mood",
                        hint = "Rotate mood between Never-Ending sets",
                        checked = randomMoodEnabled,
                        enabled = !kidsLock,
                        onChecked = onRandomMood,
                    )
                    ToggleRow(
                        title = "Random Decade",
                        hint = "Rotate decade between Never-Ending sets",
                        checked = randomDecadeEnabled,
                        enabled = !kidsLock,
                        onChecked = onRandomDecade,
                    )
                    ToggleRow(
                        title = "Same-artist sets",
                        hint = "Every $sameArtistEveryN Never-Ending/Random sets, spotlight one artist",
                        checked = sameArtistBatchEnabled,
                        enabled = !kidsLock,
                        onChecked = onSameArtistBatchEnabled,
                    )
                    if (sameArtistBatchEnabled && !kidsLock) {
                        ChipRow(pad = false) {
                            listOf(4, 6, 8, 12).forEach { n ->
                                FilterChip(
                                    selected = sameArtistEveryN == n,
                                    onClick = { onSameArtistEveryN(n) },
                                    label = { Text("every $n") },
                                )
                            }
                        }
                    }
                    ToggleRow(
                        title = "Filter explicit",
                        hint = "Hide explicit tracks from Random and Discover",
                        checked = filterExplicit,
                        enabled = !kidsLock,
                        onChecked = onFilterExplicit,
                    )
                    ToggleRow(
                        title = "Kids lock",
                        hint = "Kids mood, no explicit, no rotation",
                        checked = kidsLock,
                        enabled = true,
                        onChecked = onKidsLock,
                    )
                }
            }
            item(key = "playlists-bar") {
                HorizontalDivider()
                PlaylistsBar(
                    expanded = playlistsExpanded,
                    selectedCount = selectedIds.size,
                    totalCount = playlists.size,
                    loading = loading,
                    onToggleExpanded = { playlistsExpanded = !playlistsExpanded },
                    onDefaults = onDefaults,
                    onSelectAll = onSelectAll,
                    onClear = onClear,
                    onRefresh = onRefresh,
                )
            }
            if (playlistsExpanded) {
                when {
                    loading && playlists.isEmpty() -> {
                        item(key = "pl-load") {
                            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    playlists.isEmpty() -> {
                        item(key = "pl-empty") {
                            Text(
                                "No playlists found. Tap Refresh to retry.",
                                modifier = Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    else -> {
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                selected = playlist.id in selectedIds,
                                onToggle = { onToggle(playlist.id) },
                            )
                        }
                    }
                }
            }
        }
        AddBar(addProgress = addProgress, onAdd = onAdd)
    }
}

@Composable
private fun LabelRow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
    )
}

@Composable
private fun ChipRow(pad: Boolean = true, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (pad) Modifier.padding(horizontal = 16.dp) else Modifier)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun ToggleRow(
    title: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled)
    }
}

@Composable
private fun PlaylistsBar(
    expanded: Boolean,
    selectedCount: Int,
    totalCount: Int,
    loading: Boolean,
    onToggleExpanded: () -> Unit,
    onDefaults: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onRefresh: () -> Unit,
) {
    val summary = when {
        loading && totalCount == 0 -> "Loading…"
        totalCount == 0 -> "No playlists"
        else -> "$selectedCount of $totalCount selected"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Playlists", style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh playlists")
            }
            IconButton(onClick = onToggleExpanded) {
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse Playlists" else "Expand Playlists",
                )
            }
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDefaults) { Text("Default") }
                TextButton(onClick = onSelectAll) { Text("All") }
                TextButton(onClick = onClear) { Text("None") }
            }
        }
    }
}

@Composable
private fun PlaylistRow(playlist: PlaylistUi, selected: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            if (playlist.imageUrl != null) {
                AsyncImage(
                    model = playlist.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Filled.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.padding(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${playlist.trackCount} tracks" + if (playlist.owner.isNotBlank()) " - ${playlist.owner}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Checkbox(checked = selected, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun AddBar(addProgress: AddProgress, onAdd: (Int) -> Unit) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            if (addProgress.running) {
                Text("Adding ${addProgress.added}/${addProgress.total}...", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (addProgress.total > 0) addProgress.added.toFloat() / addProgress.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 5, 7, 10).forEach { count ->
                    if (count == 5) {
                        Button(onClick = { onAdd(count) }, enabled = !addProgress.running, modifier = Modifier.weight(1f)) {
                            Text("+$count")
                        }
                    } else {
                        OutlinedButton(onClick = { onAdd(count) }, enabled = !addProgress.running, modifier = Modifier.weight(1f)) {
                            Text("+$count")
                        }
                    }
                }
            }
        }
    }
}
