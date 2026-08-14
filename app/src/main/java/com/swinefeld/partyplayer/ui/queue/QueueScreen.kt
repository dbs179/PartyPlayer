package com.swinefeld.partyplayer.ui.queue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swinefeld.partyplayer.data.QueueResponse
import com.swinefeld.partyplayer.data.TrackDto
import com.swinefeld.partyplayer.queue.OriginInfo
import com.swinefeld.partyplayer.queue.Sampler
import com.swinefeld.partyplayer.queue.genres.DecadePacks

@Composable
fun QueueScreen(
    queue: QueueResponse?,
    loading: Boolean,
    neverEnding: Boolean,
    clearing: Boolean,
    originOf: (String?) -> OriginInfo?,
    onRefresh: () -> Unit,
    onToggleNeverEnding: (Boolean) -> Unit,
    onClearQueue: () -> Unit,
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val upcomingCount = queue?.queue.orEmpty().size

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear queue?") },
            text = {
                Text(
                    "Spotify has no clear-queue API, so this skips through every " +
                        "queued song to empty it - you'll hear playback jump, and it " +
                        "ends on whatever follows the queue. Turn off Never-Ending first " +
                        "or it'll just refill.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearQueue()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Never-Ending", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (neverEnding) "On — Listen tab is the main switch" else "Off — Start Listening on Listen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = neverEnding, onCheckedChange = onToggleNeverEnding)
            }
        }
        HorizontalDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Up next", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (clearing) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else {
                IconButton(onClick = { showClearConfirm = true }, enabled = upcomingCount > 0) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear queue")
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh queue")
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            val upcoming = queue?.queue.orEmpty()
            when {
                loading && upcoming.isEmpty() -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                upcoming.isEmpty() -> {
                    Text(
                        "Queue is empty. Start Listening on the Listen tab.",
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        queue?.currentlyPlaying?.let { current ->
                            item { TrackRow(track = current, label = "Now", info = originOf(Sampler.trackId(current.uri))) }
                            item { HorizontalDivider() }
                        }
                        itemsIndexed(upcoming) { index, track ->
                            TrackRow(
                                track = track,
                                label = "${index + 1}",
                                info = originOf(Sampler.trackId(track.uri)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(track: TrackDto, label: String, info: OriginInfo?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            if (track.albumArtUrl != null) {
                AsyncImage(
                    model = track.albumArtUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Filled.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.padding(10.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(track.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                track.artistName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (info != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = false, onClick = {}, enabled = false, label = { Text(info.label) })
                    val era = DecadePacks.labelFor(info.decadeId) ?: info.year?.toString()
                    if (!era.isNullOrBlank()) {
                        FilterChip(selected = false, onClick = {}, enabled = false, label = { Text(era) })
                    }
                }
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
