package com.swinefeld.partyplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import com.swinefeld.partyplayer.ui.login.LoginScreen
import com.swinefeld.partyplayer.ui.nowplaying.NowPlayingScreen
import com.swinefeld.partyplayer.ui.playlists.PlaylistsScreen
import com.swinefeld.partyplayer.ui.queue.QueueScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    NowPlaying("Now Playing", Icons.Filled.PlayArrow),
    Playlists("Playlists", Icons.Filled.LibraryMusic),
    Queue("Queue", Icons.AutoMirrored.Filled.QueueMusic),
}

@Composable
fun PartyPlayerRoot(vm: MainViewModel, onLogin: () -> Unit) {
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(Tab.NowPlaying) }

    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (loggedIn) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = {
                                selectedTab = tab
                                when (tab) {
                                    Tab.Queue -> vm.refreshQueue()
                                    Tab.Playlists -> if (vm.playlists.value.isEmpty()) vm.loadPlaylists()
                                    else -> {}
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (!loggedIn) {
            LoginScreen(onConnect = onLogin)
        } else {
            MainContent(
                vm = vm,
                tab = selectedTab,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

@Composable
private fun MainContent(vm: MainViewModel, tab: Tab, modifier: Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.connectRemote(context)
        vm.loadPlaylists()
        vm.refreshQueue()
    }

    Box(modifier = modifier) {
        when (tab) {
            Tab.NowPlaying -> {
                val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
                val albumArt by vm.albumArt.collectAsStateWithLifecycle()
                val connected by vm.remoteConnected.collectAsStateWithLifecycle()
                val genreLabel by vm.nowPlayingGenre.collectAsStateWithLifecycle()
                val fromLabel by vm.nowPlayingFrom.collectAsStateWithLifecycle()
                val announcing by vm.djAnnouncing.collectAsStateWithLifecycle()
                NowPlayingScreen(
                    nowPlaying = nowPlaying,
                    albumArt = albumArt,
                    connected = connected,
                    genreLabel = genreLabel,
                    fromLabel = fromLabel,
                    announcing = announcing,
                    onConnect = { vm.connectRemote(context) },
                    onPlayPause = vm::playPause,
                    onNext = vm::next,
                    onPrevious = vm::previous,
                    onToggleShuffle = vm::toggleShuffle,
                )
            }
            Tab.Playlists -> {
                val playlists by vm.playlists.collectAsStateWithLifecycle()
                val selectedIds by vm.selectedIds.collectAsStateWithLifecycle()
                val loading by vm.playlistsLoading.collectAsStateWithLifecycle()
                val addProgress by vm.addProgress.collectAsStateWithLifecycle()
                val enabledGenres by vm.enabledGenres.collectAsStateWithLifecycle()
                val genreCounts by vm.genreCounts.collectAsStateWithLifecycle()
                val eligiblePool by vm.eligiblePool.collectAsStateWithLifecycle()
                val discoverEnabled by vm.discoverEnabled.collectAsStateWithLifecycle()
                val similarCount by vm.similarCount.collectAsStateWithLifecycle()
                val lastFmKey by vm.lastFmApiKey.collectAsStateWithLifecycle()
                val lastFmTesting by vm.lastFmTesting.collectAsStateWithLifecycle()
                val songMemory by vm.songMemory.collectAsStateWithLifecycle()
                val artistWindow by vm.artistWindow.collectAsStateWithLifecycle()
                val artistCap by vm.artistCap.collectAsStateWithLifecycle()
                val strictFill by vm.strictFill.collectAsStateWithLifecycle()
                val genreLane by vm.genreLane.collectAsStateWithLifecycle()
                val djAnnounceEnabled by vm.djAnnounceEnabled.collectAsStateWithLifecycle()
                val haUrl by vm.haUrl.collectAsStateWithLifecycle()
                val haToken by vm.haToken.collectAsStateWithLifecycle()
                val djTtsProvider by vm.djTtsProvider.collectAsStateWithLifecycle()
                val djTtsVoice by vm.djTtsVoice.collectAsStateWithLifecycle()
                val djOfflineAndroidTts by vm.djOfflineAndroidTts.collectAsStateWithLifecycle()
                val haTesting by vm.haTesting.collectAsStateWithLifecycle()
                val djPreviewing by vm.djPreviewing.collectAsStateWithLifecycle()
                val settingsMessage by vm.settingsMessage.collectAsStateWithLifecycle()
                PlaylistsScreen(
                    playlists = playlists,
                    selectedIds = selectedIds,
                    loading = loading,
                    addProgress = addProgress,
                    enabledGenres = enabledGenres,
                    genreCounts = genreCounts,
                    eligiblePool = eligiblePool,
                    discoverEnabled = discoverEnabled,
                    similarCount = similarCount,
                    lastFmConfigured = lastFmKey.isNotBlank(),
                    lastFmApiKey = lastFmKey,
                    lastFmTesting = lastFmTesting,
                    songMemory = songMemory,
                    artistWindow = artistWindow,
                    artistCap = artistCap,
                    strictFill = strictFill,
                    genreLane = genreLane,
                    djAnnounceEnabled = djAnnounceEnabled,
                    haUrl = haUrl,
                    haTokenSet = haToken.isNotBlank(),
                    djTtsProvider = djTtsProvider,
                    djTtsVoice = djTtsVoice,
                    djOfflineAndroidTts = djOfflineAndroidTts,
                    haTesting = haTesting,
                    djPreviewing = djPreviewing,
                    settingsMessage = settingsMessage,
                    onToggle = vm::toggleSelected,
                    onSelectAll = vm::selectAll,
                    onClear = vm::clearSelection,
                    onDefaults = vm::applyDefaultSelection,
                    onRefresh = { vm.loadPlaylists(force = true) },
                    onAdd = vm::addRandom,
                    onMood = vm::applyMood,
                    onToggleGenre = vm::toggleGenre,
                    onDiscoverEnabled = vm::setDiscoverEnabled,
                    onSimilarCount = vm::setSimilarCount,
                    onSongMemory = vm::setSongMemory,
                    onArtistWindow = vm::setArtistWindow,
                    onArtistCap = vm::setArtistCap,
                    onStrictFill = vm::setStrictFill,
                    onSaveLastFmKey = vm::setLastFmApiKey,
                    onClearLastFmKey = vm::clearLastFmApiKey,
                    onTestLastFm = vm::testLastFmKey,
                    onDjAnnounceEnabled = vm::setDjAnnounceEnabled,
                    onHaUrl = vm::setHaUrl,
                    onHaToken = vm::setHaToken,
                    onClearHaToken = vm::clearHaToken,
                    onDjTtsProvider = vm::setDjTtsProvider,
                    onDjTtsVoice = vm::setDjTtsVoice,
                    onDjOfflineAndroidTts = vm::setDjOfflineAndroidTts,
                    onTestHa = vm::testHaConnection,
                    onPreviewDj = vm::previewDjAnnounce,
                    onClearSettingsMessage = vm::clearSettingsMessage,
                )
            }
            Tab.Queue -> {
                val queue by vm.queue.collectAsStateWithLifecycle()
                val queueLoading by vm.queueLoading.collectAsStateWithLifecycle()
                val neverEnding by vm.neverEnding.collectAsStateWithLifecycle()
                val clearing by vm.clearingQueue.collectAsStateWithLifecycle()
                QueueScreen(
                    queue = queue,
                    loading = queueLoading,
                    neverEnding = neverEnding,
                    clearing = clearing,
                    onRefresh = vm::refreshQueue,
                    onToggleNeverEnding = vm::setNeverEnding,
                    onClearQueue = vm::clearQueue,
                )
            }
        }
    }
}
