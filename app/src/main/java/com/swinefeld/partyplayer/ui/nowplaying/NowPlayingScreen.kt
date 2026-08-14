package com.swinefeld.partyplayer.ui.nowplaying

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swinefeld.partyplayer.remote.NowPlaying
import kotlinx.coroutines.delay
import kotlin.math.min

@Composable
fun NowPlayingScreen(
    nowPlaying: NowPlaying?,
    albumArt: ImageBitmap?,
    connected: Boolean,
    mixLine: String,
    neverEnding: Boolean,
    genreLabel: String? = null,
    fromLabel: String? = null,
    decadeLabel: String? = null,
    yearLabel: String? = null,
    canSaveFind: Boolean = false,
    announcing: Boolean = false,
    starting: Boolean = false,
    lyricsExpanded: Boolean = false,
    lyricsLoading: Boolean = false,
    lyricsText: String? = null,
    lyricsMessage: String? = null,
    onToggleLyrics: (Boolean) -> Unit = {},
    onConnect: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleNeverEnding: (Boolean) -> Unit,
    onStartListening: () -> Unit,
    onSaveFind: () -> Unit,
) {
    val idle = nowPlaying == null || !nowPlaying.hasTrack
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = mixLine.ifBlank { "All" },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Never-Ending",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            Switch(checked = neverEnding, onCheckedChange = onToggleNeverEnding)
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .size(280.dp)
                .clip(RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                if (albumArt != null) {
                    Image(
                        bitmap = albumArt,
                        contentDescription = "Album art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = nowPlaying?.title?.takeIf { it.isNotBlank() } ?: "Nothing playing",
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = nowPlaying?.artist.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        if (announcing) {
            Text(
                text = "DJ announcement…",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!genreLabel.isNullOrBlank()) {
                    FilterChip(selected = false, onClick = {}, label = { Text(genreLabel) }, enabled = false)
                }
                if (!fromLabel.isNullOrBlank()) {
                    FilterChip(selected = false, onClick = {}, label = { Text(fromLabel) }, enabled = false)
                }
                val era = decadeLabel ?: yearLabel
                if (!era.isNullOrBlank()) {
                    FilterChip(selected = false, onClick = {}, label = { Text(era) }, enabled = false)
                }
                if (canSaveFind) {
                    IconButton(onClick = onSaveFind) {
                        Icon(Icons.Filled.FavoriteBorder, contentDescription = "Save to Liked Songs")
                    }
                }
            }
        }

        if (!idle && (nowPlaying?.durationMs ?: 0L) > 0L) {
            Spacer(Modifier.height(12.dp))
            TrackProgress(nowPlaying = nowPlaying!!)
        }

        if (!idle) {
            Spacer(Modifier.height(8.dp))
            LyricsSection(
                expanded = lyricsExpanded,
                loading = lyricsLoading,
                text = lyricsText,
                message = lyricsMessage,
                onToggle = onToggleLyrics,
            )
        }

        Spacer(Modifier.height(16.dp))

        if (!connected) {
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                Text("Connect to Spotify")
            }
        } else {
            if (idle || !neverEnding) {
                Button(
                    onClick = onStartListening,
                    enabled = !starting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (starting) "Starting…" else "Start Listening")
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
                }
                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(
                        if (nowPlaying?.isPaused == false) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        modifier = Modifier.size(40.dp),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TrackProgress(nowPlaying: NowPlaying) {
    val duration = nowPlaying.durationMs.coerceAtLeast(0L)
    val remotePos = nowPlaying.positionMs.coerceIn(0L, duration)
    var displayPos by remember(nowPlaying.uri, remotePos, nowPlaying.isPaused) {
        mutableLongStateOf(remotePos)
    }

    LaunchedEffect(nowPlaying.uri, remotePos, nowPlaying.isPaused, duration) {
        displayPos = remotePos
        if (nowPlaying.isPaused || duration <= 0L) return@LaunchedEffect
        while (true) {
            delay(500)
            displayPos = min(duration, displayPos + 500)
        }
    }

    val fraction = if (duration > 0L) (displayPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatMs(displayPos),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                formatMs(duration),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

@Composable
private fun LyricsSection(
    expanded: Boolean,
    loading: Boolean,
    text: String?,
    message: String?,
    onToggle: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!expanded) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Lyrics", style = MaterialTheme.typography.titleSmall)
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse lyrics" else "Expand lyrics",
            )
        }
        if (expanded) {
            when {
                loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                !text.isNullOrBlank() -> {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    )
                }
                else -> {
                    Text(
                        text = message ?: "No lyrics found",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
        }
    }
}
