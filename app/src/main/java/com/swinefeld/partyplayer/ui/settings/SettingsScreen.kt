package com.swinefeld.partyplayer.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreBuckets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    lastFmKey: String,
    lastFmTesting: Boolean,
    songMemory: Int,
    artistWindow: Int,
    artistCap: Int,
    strictFill: Boolean,
    djAnnounceEnabled: Boolean,
    haUrl: String,
    haTokenSet: Boolean,
    djTtsProvider: String,
    djTtsVoice: String,
    djOfflineAndroidTts: Boolean,
    djName: String,
    djCatchphrase: String,
    djAnnounceMaxWords: Int,
    djBanList: String,
    djPronunciations: String,
    haTesting: Boolean,
    djPreviewing: Boolean,
    randomMoodEvery: Int,
    randomDecadeEvery: Int,
    randomMoodPool: List<String>,
    randomDecadePool: List<String>,
    sameArtistBatchEnabled: Boolean,
    sameArtistEveryN: Int,
    settingsMessage: String?,
    onBack: () -> Unit,
    onSaveLastFm: (String) -> Unit,
    onClearLastFm: () -> Unit,
    onTestLastFm: () -> Unit,
    onSongMemory: (Int) -> Unit,
    onArtistWindow: (Int) -> Unit,
    onArtistCap: (Int) -> Unit,
    onStrictFill: (Boolean) -> Unit,
    onDjAnnounceEnabled: (Boolean) -> Unit,
    onHaUrl: (String) -> Unit,
    onHaToken: (String) -> Unit,
    onClearHaToken: () -> Unit,
    onDjTtsProvider: (String) -> Unit,
    onDjTtsVoice: (String) -> Unit,
    onDjOfflineAndroidTts: (Boolean) -> Unit,
    onDjName: (String) -> Unit,
    onDjCatchphrase: (String) -> Unit,
    onDjAnnounceMaxWords: (Int) -> Unit,
    onDjBanList: (String) -> Unit,
    onDjPronunciations: (String) -> Unit,
    onRandomMoodEvery: (Int) -> Unit,
    onRandomDecadeEvery: (Int) -> Unit,
    onRandomMoodPool: (List<String>) -> Unit,
    onRandomDecadePool: (List<String>) -> Unit,
    onSameArtistBatchEnabled: (Boolean) -> Unit,
    onSameArtistEveryN: (Int) -> Unit,
    onTestHa: () -> Unit,
    onPreviewDj: () -> Unit,
    onLogout: () -> Unit,
) {
    var lastFmDraft by remember { mutableStateOf("") }
    var haUrlDraft by remember { mutableStateOf(haUrl) }
    var haTokenDraft by remember { mutableStateOf("") }
    var voiceDraft by remember { mutableStateOf(djTtsVoice) }
    var nameDraft by remember { mutableStateOf(djName) }
    var catchDraft by remember { mutableStateOf(djCatchphrase) }
    var banDraft by remember { mutableStateOf(djBanList) }
    var pronounceDraft by remember { mutableStateOf(djPronunciations) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (lastFmDraft.isNotBlank()) onSaveLastFm(lastFmDraft.trim())
                        onHaUrl(haUrlDraft.trim())
                        if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                        onDjTtsVoice(voiceDraft.trim())
                        onDjName(nameDraft)
                        onDjCatchphrase(catchDraft)
                        onDjBanList(banDraft)
                        onDjPronunciations(pronounceDraft)
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!settingsMessage.isNullOrBlank()) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                    Text(settingsMessage, modifier = Modifier.padding(12.dp))
                }
            }

            Text("Last.fm", style = MaterialTheme.typography.titleMedium)
            Text(
                "Genres, lanes, Discover, and era hits. Free key at last.fm/api/account/create",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = lastFmDraft,
                onValueChange = { lastFmDraft = it },
                label = { Text(if (lastFmKey.isNotBlank()) "Replace API key" else "API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row {
                TextButton(
                    onClick = {
                        if (lastFmDraft.isNotBlank()) onSaveLastFm(lastFmDraft.trim())
                        onTestLastFm()
                    },
                    enabled = !lastFmTesting && (lastFmDraft.isNotBlank() || lastFmKey.isNotBlank()),
                ) { Text(if (lastFmTesting) "Testing…" else "Test Last.fm") }
                TextButton(onClick = onClearLastFm, enabled = lastFmKey.isNotBlank()) { Text("Clear") }
            }

            HorizontalDivider()
            Text("Smarter selection", style = MaterialTheme.typography.titleMedium)
            Text("Song memory", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(100, 250, 500, 1000).forEach { n ->
                    FilterChip(selected = songMemory == n, onClick = { onSongMemory(n) }, label = { Text("$n") })
                }
            }
            Text("Artist window / cap", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(15, 30, 50).forEach { n ->
                    FilterChip(selected = artistWindow == n, onClick = { onArtistWindow(n) }, label = { Text("win $n") })
                }
                listOf(1, 2, 3).forEach { n ->
                    FilterChip(selected = artistCap == n, onClick = { onArtistCap(n) }, label = { Text("cap $n") })
                }
            }
            ToggleRow("Strict fill", "Never replay song memory just to fill a batch", strictFill, onStrictFill)

            HorizontalDivider()
            Text("Same-artist showcase", style = MaterialTheme.typography.titleMedium)
            ToggleRow(
                "Same-artist sets",
                "Every N Random/Never-Ending sets, spotlight one artist from the pool",
                sameArtistBatchEnabled,
                onSameArtistBatchEnabled,
            )
            Text("Every N sets", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(4, 6, 8, 12).forEach { n ->
                    FilterChip(
                        selected = sameArtistEveryN == n,
                        onClick = { onSameArtistEveryN(n) },
                        label = { Text("$n") },
                    )
                }
            }

            HorizontalDivider()
            Text("Rotation", style = MaterialTheme.typography.titleMedium)
            Text("Mood every N sets", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(1, 2, 3, 5).forEach { n ->
                    FilterChip(selected = randomMoodEvery == n, onClick = { onRandomMoodEvery(n) }, label = { Text("$n") })
                }
            }
            Text("Mood pool", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                GenreBuckets.MOOD_LABELS.filterKeys { it != "all" && it != "kids" }.forEach { (id, label) ->
                    FilterChip(
                        selected = id in randomMoodPool,
                        onClick = {
                            val next = randomMoodPool.toMutableSet()
                            if (!next.add(id)) next.remove(id)
                            onRandomMoodPool(next.toList())
                        },
                        label = { Text(label) },
                    )
                }
            }
            Text("Decade every N sets", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(1, 2, 3, 5).forEach { n ->
                    FilterChip(selected = randomDecadeEvery == n, onClick = { onRandomDecadeEvery(n) }, label = { Text("$n") })
                }
            }
            Text("Decade pool", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                DecadePacks.ALL.forEach { pack ->
                    FilterChip(
                        selected = pack.id in randomDecadePool,
                        onClick = {
                            val next = randomDecadePool.toMutableSet()
                            if (!next.add(pack.id)) next.remove(pack.id)
                            onRandomDecadePool(next.toList())
                        },
                        label = { Text(pack.label) },
                    )
                }
            }

            HorizontalDivider()
            Text("DJ announcements", style = MaterialTheme.typography.titleMedium)
            Text(
                "Between sets: pause Spotify, speak, resume. Online uses Home Assistant TTS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ToggleRow("Enable DJ announce", "Speak between Never-Ending sets", djAnnounceEnabled, onDjAnnounceEnabled)
            ToggleRow(
                "Offline Android TTS",
                "Speak with the phone voice when HA is unreachable",
                djOfflineAndroidTts,
            ) { onDjOfflineAndroidTts(it) }
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                label = { Text("DJ name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = catchDraft,
                onValueChange = { catchDraft = it },
                label = { Text("Catchphrase (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Max words", style = MaterialTheme.typography.labelMedium)
            ChipRow {
                listOf(40, 55, 80).forEach { n ->
                    FilterChip(selected = djAnnounceMaxWords == n, onClick = { onDjAnnounceMaxWords(n) }, label = { Text("$n") })
                }
            }
            OutlinedTextField(
                value = banDraft,
                onValueChange = { banDraft = it },
                label = { Text("Ban list (one phrase per line)") },
                supportingText = { Text("Scripts containing these phrases are re-rolled") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pronounceDraft,
                onValueChange = { pronounceDraft = it },
                label = { Text("Pronunciations") },
                supportingText = { Text("Written = Spoken, one per line") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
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
                label = { Text(if (haTokenSet) "Replace long-lived token" else "Long-lived token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("TTS provider", style = MaterialTheme.typography.labelMedium)
            ChipRow {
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
            Row {
                TextButton(
                    onClick = {
                        onHaUrl(haUrlDraft.trim())
                        if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                        onTestHa()
                    },
                    enabled = !haTesting && haUrlDraft.isNotBlank() && (haTokenDraft.isNotBlank() || haTokenSet),
                ) { Text(if (haTesting) "Testing…" else "Test HA") }
                TextButton(onClick = onClearHaToken, enabled = haTokenSet) { Text("Clear token") }
                TextButton(
                    onClick = {
                        onHaUrl(haUrlDraft.trim())
                        if (haTokenDraft.isNotBlank()) onHaToken(haTokenDraft.trim())
                        onDjTtsVoice(voiceDraft.trim())
                        onDjName(nameDraft)
                        onDjCatchphrase(catchDraft)
                        onPreviewDj()
                    },
                    enabled = !djPreviewing,
                ) { Text(if (djPreviewing) "Playing…" else "Preview") }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Spotify", style = MaterialTheme.typography.titleMedium)
            Text(
                "Log out of Party Player (not the Spotify app), then Connect again so " +
                    "Party Player can edit your X - Party Player playlist.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onLogout) { Text("Log out of Spotify") }
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun ToggleRow(title: String, hint: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
