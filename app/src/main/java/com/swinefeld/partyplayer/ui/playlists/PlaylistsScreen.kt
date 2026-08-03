package com.swinefeld.partyplayer.ui.playlists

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import com.swinefeld.partyplayer.ui.AddProgress
import com.swinefeld.partyplayer.ui.PlaylistUi

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistsScreen(
    playlists: List<PlaylistUi>,
    selectedIds: Set<String>,
    loading: Boolean,
    addProgress: AddProgress,
    enabledGenres: Set<String>?,
    genreCounts: Map<String, Int>,
    eligiblePool: Int,
    discoverEnabled: Boolean,
    similarCount: Int,
    lastFmConfigured: Boolean,
    lastFmApiKey: String,
    lastFmTesting: Boolean,
    songMemory: Int,
    artistWindow: Int,
    artistCap: Int,
    strictFill: Boolean,
    genreLane: String?,
    djAnnounceEnabled: Boolean,
    haUrl: String,
    haTokenSet: Boolean,
    djTtsProvider: String,
    djTtsVoice: String,
    djOfflineAndroidTts: Boolean,
    haTesting: Boolean,
    djPreviewing: Boolean,
    settingsMessage: String?,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDefaults: () -> Unit,
    onRefresh: () -> Unit,
    onAdd: (Int) -> Unit,
    onMood: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onDiscoverEnabled: (Boolean) -> Unit,
    onSimilarCount: (Int) -> Unit,
    onSongMemory: (Int) -> Unit,
    onArtistWindow: (Int) -> Unit,
    onArtistCap: (Int) -> Unit,
    onStrictFill: (Boolean) -> Unit,
    onSaveLastFmKey: (String) -> Unit,
    onClearLastFmKey: () -> Unit,
    onTestLastFm: () -> Unit,
    onDjAnnounceEnabled: (Boolean) -> Unit,
    onHaUrl: (String) -> Unit,
    onHaToken: (String) -> Unit,
    onClearHaToken: () -> Unit,
    onDjTtsProvider: (String) -> Unit,
    onDjTtsVoice: (String) -> Unit,
    onDjOfflineAndroidTts: (Boolean) -> Unit,
    onTestHa: () -> Unit,
    onPreviewDj: () -> Unit,
    onClearSettingsMessage: () -> Unit,
) {
    var showSettings by remember { mutableStateOf(false) }
    var mixExpanded by rememberSaveable { mutableStateOf(false) }
    var playlistsExpanded by rememberSaveable { mutableStateOf(true) }
    val activeGenres = enabledGenres ?: GenreBuckets.ALL_IDS
    val mood = GenreBuckets.moodForSelection(enabledGenres)
    val moodLabel = GenreBuckets.MOOD_LABELS[mood] ?: "Custom"

    Column(modifier = Modifier.fillMaxSize()) {
        // One scroll surface so Music Mix + Playlists can both grow without clipping.
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            item(key = "music-mix-bar") {
                MusicMixBar(
                    expanded = mixExpanded,
                    moodLabel = moodLabel,
                    laneLabel = GenreFlow.labelFor(genreLane),
                    discoverEnabled = discoverEnabled && lastFmConfigured,
                    lastFmConfigured = lastFmConfigured,
                    eligiblePool = eligiblePool,
                    djAnnounceEnabled = djAnnounceEnabled,
                    onToggleExpanded = { mixExpanded = !mixExpanded },
                    onOpenSettings = {
                        onClearSettingsMessage()
                        showSettings = true
                    },
                )
            }
            if (mixExpanded) {
                item(key = "music-mix-controls") {
                    MusicMixControls(
                        mood = mood,
                        activeGenres = activeGenres,
                        genreCounts = genreCounts,
                        eligiblePool = eligiblePool,
                        discoverEnabled = discoverEnabled,
                        similarCount = similarCount,
                        lastFmConfigured = lastFmConfigured,
                        songMemory = songMemory,
                        artistWindow = artistWindow,
                        artistCap = artistCap,
                        strictFill = strictFill,
                        onMood = onMood,
                        onToggleGenre = onToggleGenre,
                        onDiscoverEnabled = onDiscoverEnabled,
                        onSimilarCount = onSimilarCount,
                        onSongMemory = onSongMemory,
                        onArtistWindow = onArtistWindow,
                        onArtistCap = onArtistCap,
                        onStrictFill = onStrictFill,
                    )
                }
            }
            item(key = "divider-mix") { HorizontalDivider() }
            item(key = "playlists-bar") {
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
                        item(key = "playlists-loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    playlists.isEmpty() -> {
                        item(key = "playlists-empty") {
                            Text(
                                "No playlists found. Tap Refresh to retry.",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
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

    if (showSettings) {
        PartySettingsDialog(
            lastFmKey = lastFmApiKey,
            lastFmTesting = lastFmTesting,
            djAnnounceEnabled = djAnnounceEnabled,
            haUrl = haUrl,
            haTokenSet = haTokenSet,
            djTtsProvider = djTtsProvider,
            djTtsVoice = djTtsVoice,
            djOfflineAndroidTts = djOfflineAndroidTts,
            haTesting = haTesting,
            djPreviewing = djPreviewing,
            settingsMessage = settingsMessage,
            onDismiss = {
                onClearSettingsMessage()
                showSettings = false
            },
            onSaveLastFm = onSaveLastFmKey,
            onClearLastFm = onClearLastFmKey,
            onTestLastFm = onTestLastFm,
            onDjAnnounceEnabled = onDjAnnounceEnabled,
            onHaUrl = onHaUrl,
            onHaToken = onHaToken,
            onClearHaToken = onClearHaToken,
            onDjTtsProvider = onDjTtsProvider,
            onDjTtsVoice = onDjTtsVoice,
            onDjOfflineAndroidTts = onDjOfflineAndroidTts,
            onTestHa = onTestHa,
            onPreviewDj = onPreviewDj,
        )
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
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Playlists", style = MaterialTheme.typography.titleMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDefaults) { Text("Default") }
                TextButton(onClick = onSelectAll) { Text("All") }
                TextButton(onClick = onClear) { Text("None") }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun MusicMixBar(
    expanded: Boolean,
    moodLabel: String,
    laneLabel: String,
    discoverEnabled: Boolean,
    lastFmConfigured: Boolean,
    eligiblePool: Int,
    djAnnounceEnabled: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary = buildString {
        append(moodLabel)
        if (laneLabel != "—") append(" · Lane $laneLabel")
        if (discoverEnabled) append(" · Discover on")
        if (djAnnounceEnabled) append(" · DJ on")
        if (eligiblePool > 0) append(" · ~$eligiblePool tracks")
        if (!lastFmConfigured) append(" · add Last.fm key")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpanded)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Music Mix", style = MaterialTheme.typography.titleMedium)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings")
        }
        IconButton(onClick = onToggleExpanded) {
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse Music Mix" else "Expand Music Mix",
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicMixControls(
    mood: String,
    activeGenres: Set<String>,
    genreCounts: Map<String, Int>,
    eligiblePool: Int,
    discoverEnabled: Boolean,
    similarCount: Int,
    lastFmConfigured: Boolean,
    songMemory: Int,
    artistWindow: Int,
    artistCap: Int,
    strictFill: Boolean,
    onMood: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onDiscoverEnabled: (Boolean) -> Unit,
    onSimilarCount: (Int) -> Unit,
    onSongMemory: (Int) -> Unit,
    onArtistWindow: (Int) -> Unit,
    onArtistCap: (Int) -> Unit,
    onStrictFill: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!lastFmConfigured) {
            Text(
                "Add a Last.fm API key (gear) to use Genres & Discover.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text("Mood", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((id, label) in GenreBuckets.MOOD_LABELS) {
                FilterChip(
                    selected = mood == id,
                    onClick = { onMood(id) },
                    enabled = lastFmConfigured,
                    label = { Text(label) },
                )
            }
            if (mood == "custom") {
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text("Custom") },
                    enabled = false,
                )
            }
        }

        Text("Genres", style = MaterialTheme.typography.labelMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (bucket in GenreBuckets.ALL) {
                val count = genreCounts[bucket.id]
                val label = if (count != null && count > 0) {
                    "${bucket.label} ($count)"
                } else {
                    bucket.label
                }
                FilterChip(
                    selected = bucket.id in activeGenres,
                    onClick = { onToggleGenre(bucket.id) },
                    enabled = lastFmConfigured,
                    label = { Text(label) },
                )
            }
        }

        Text(
            if (eligiblePool > 0) "~$eligiblePool tracks match" else "Pool size updates after playlists load",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Discover", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (lastFmConfigured) "~$similarCount Songs Like per batch"
                    else "Needs Last.fm key",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = discoverEnabled && lastFmConfigured,
                onCheckedChange = onDiscoverEnabled,
                enabled = lastFmConfigured,
            )
        }

        if (lastFmConfigured && discoverEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(1, 2, 3, 5).forEach { n ->
                    FilterChip(
                        selected = similarCount == n,
                        onClick = { onSimilarCount(n) },
                        label = { Text("$n / batch") },
                    )
                }
            }
        }

        HorizontalDivider()
        Text("Smarter selection", style = MaterialTheme.typography.titleSmall)
        Text(
            "Same rules as PartyQueue: avoid recent songs/artists, relax only if needed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Song memory", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(100, 250, 500, 1000).forEach { n ->
                FilterChip(
                    selected = songMemory == n,
                    onClick = { onSongMemory(n) },
                    label = { Text("$n") },
                )
            }
        }

        Text("Artist window / cap", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(15, 30, 50).forEach { n ->
                FilterChip(
                    selected = artistWindow == n,
                    onClick = { onArtistWindow(n) },
                    label = { Text("win $n") },
                )
            }
            listOf(1, 2, 3).forEach { n ->
                FilterChip(
                    selected = artistCap == n,
                    onClick = { onArtistCap(n) },
                    label = { Text("cap $n") },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Strict fill", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Never replay song memory just to fill a batch",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = strictFill, onCheckedChange = onStrictFill)
        }
    }
}

@Composable
private fun PartySettingsDialog(
    lastFmKey: String,
    lastFmTesting: Boolean,
    djAnnounceEnabled: Boolean,
    haUrl: String,
    haTokenSet: Boolean,
    djTtsProvider: String,
    djTtsVoice: String,
    djOfflineAndroidTts: Boolean,
    haTesting: Boolean,
    djPreviewing: Boolean,
    settingsMessage: String?,
    onDismiss: () -> Unit,
    onSaveLastFm: (String) -> Unit,
    onClearLastFm: () -> Unit,
    onTestLastFm: () -> Unit,
    onDjAnnounceEnabled: (Boolean) -> Unit,
    onHaUrl: (String) -> Unit,
    onHaToken: (String) -> Unit,
    onClearHaToken: () -> Unit,
    onDjTtsProvider: (String) -> Unit,
    onDjTtsVoice: (String) -> Unit,
    onDjOfflineAndroidTts: (Boolean) -> Unit,
    onTestHa: () -> Unit,
    onPreviewDj: () -> Unit,
) {
    var lastFmDraft by remember { mutableStateOf("") }
    var haUrlDraft by remember { mutableStateOf(haUrl) }
    var haTokenDraft by remember { mutableStateOf("") }
    var voiceDraft by remember { mutableStateOf(djTtsVoice) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!settingsMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            settingsMessage,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                Text("Last.fm", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Genres, lanes, and Discover. Free key at last.fm/api/account/create",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = lastFmDraft,
                    onValueChange = { lastFmDraft = it },
                    label = {
                        Text(if (lastFmKey.isNotBlank()) "Replace API key" else "API key")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            if (lastFmDraft.isNotBlank()) onSaveLastFm(lastFmDraft.trim())
                            onTestLastFm()
                        },
                        enabled = !lastFmTesting && (lastFmDraft.isNotBlank() || lastFmKey.isNotBlank()),
                    ) { Text(if (lastFmTesting) "Testing…" else "Test Last.fm") }
                    TextButton(onClick = onClearLastFm, enabled = lastFmKey.isNotBlank()) {
                        Text("Clear")
                    }
                }

                HorizontalDivider()
                Text("DJ announcements", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Between sets: pause Spotify, speak, resume. Online uses Home Assistant TTS. Offline (flights) uses on-device Android TTS when enabled — no network needed for the voice. Queue top-ups still need Spotify online / downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Enable DJ announce", modifier = Modifier.weight(1f))
                    Switch(checked = djAnnounceEnabled, onCheckedChange = onDjAnnounceEnabled)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Offline Android TTS")
                        Text(
                            "Speak with the phone voice when HA is unreachable",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = djOfflineAndroidTts,
                        onCheckedChange = onDjOfflineAndroidTts,
                        enabled = djAnnounceEnabled,
                    )
                }
                OutlinedTextField(
                    value = haUrlDraft,
                    onValueChange = { haUrlDraft = it },
                    label = { Text("Home Assistant URL") },
                    placeholder = { Text("https://xxxx.ui.nabu.casa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = haTokenDraft,
                    onValueChange = { haTokenDraft = it },
                    label = {
                        Text(if (haTokenSet) "Replace long-lived token" else "Long-lived token")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("TTS provider", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = djTtsProvider == "elevenlabs_ha",
                        onClick = { onDjTtsProvider("elevenlabs_ha") },
                        label = { Text("ElevenLabs") },
                    )
                    FilterChip(
                        selected = djTtsProvider == "openai_ha",
                        onClick = { onDjTtsProvider("openai_ha") },
                        label = { Text("OpenAI") },
                    )
                }
                OutlinedTextField(
                    value = voiceDraft,
                    onValueChange = { voiceDraft = it },
                    label = { Text("Voice id") },
                    supportingText = { Text("e.g. onyx (OpenAI) or your ElevenLabs voice id") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onHaUrl(haUrlDraft.trim())
                            if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                            onTestHa()
                        },
                        enabled = !haTesting && haUrlDraft.isNotBlank() &&
                            (haTokenDraft.isNotBlank() || haTokenSet),
                    ) { Text(if (haTesting) "Testing…" else "Test HA") }
                    TextButton(onClick = onClearHaToken, enabled = haTokenSet) { Text("Clear token") }
                    TextButton(
                        onClick = {
                            onHaUrl(haUrlDraft.trim())
                            if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                            onDjTtsVoice(voiceDraft.trim())
                            onPreviewDj()
                        },
                        enabled = !djPreviewing,
                    ) { Text(if (djPreviewing) "Playing…" else "Preview") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (lastFmDraft.isNotBlank()) onSaveLastFm(lastFmDraft.trim())
                    onHaUrl(haUrlDraft.trim())
                    if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                    onDjTtsVoice(voiceDraft.trim())
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PlaylistRow(
    playlist: PlaylistUi,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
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
            Text(
                playlist.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
                Text(
                    "Adding ${addProgress.added}/${addProgress.total}...",
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = {
                        if (addProgress.total > 0) addProgress.added.toFloat() / addProgress.total else 0f
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(2, 5, 7, 10).forEach { count ->
                    val isPrimary = count == 5
                    if (isPrimary) {
                        Button(
                            onClick = { onAdd(count) },
                            enabled = !addProgress.running,
                            modifier = Modifier.weight(1f),
                        ) { Text("+$count") }
                    } else {
                        OutlinedButton(
                            onClick = { onAdd(count) },
                            enabled = !addProgress.running,
                            modifier = Modifier.weight(1f),
                        ) { Text("+$count") }
                    }
                }
            }
        }
    }
}
