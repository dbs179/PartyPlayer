package com.swinefeld.partyplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.GraphicEq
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
import com.swinefeld.partyplayer.ui.login.LoginScreen
import com.swinefeld.partyplayer.ui.mix.MixScreen
import com.swinefeld.partyplayer.ui.nowplaying.NowPlayingScreen
import com.swinefeld.partyplayer.ui.queue.QueueScreen
import com.swinefeld.partyplayer.ui.settings.SettingsScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    Listen("Listen", Icons.Filled.PlayArrow),
    Mix("Mix", Icons.Filled.GraphicEq),
    Queue("Queue", Icons.AutoMirrored.Filled.QueueMusic),
}

@Composable
fun PartyPlayerRoot(vm: MainViewModel, onLogin: () -> Unit) {
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(Tab.Listen) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (loggedIn && !showSettings) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = {
                                selectedTab = tab
                                when (tab) {
                                    Tab.Queue -> {
                                        vm.refreshQueue()
                                        vm.refreshMemory()
                                    }
                                    Tab.Mix -> if (vm.playlists.value.isEmpty()) vm.loadPlaylists()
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
        } else if (showSettings) {
            SettingsPane(vm = vm, onBack = { showSettings = false }, modifier = Modifier.padding(padding))
        } else {
            MainContent(
                vm = vm,
                tab = selectedTab,
                onOpenSettings = {
                    vm.clearSettingsMessage()
                    showSettings = true
                },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

@Composable
private fun SettingsPane(vm: MainViewModel, onBack: () -> Unit, modifier: Modifier) {
    val lastFmKey by vm.lastFmApiKey.collectAsStateWithLifecycle()
    val lastFmTesting by vm.lastFmTesting.collectAsStateWithLifecycle()
    val songMemory by vm.songMemory.collectAsStateWithLifecycle()
    val artistWindow by vm.artistWindow.collectAsStateWithLifecycle()
    val artistCap by vm.artistCap.collectAsStateWithLifecycle()
    val strictFill by vm.strictFill.collectAsStateWithLifecycle()
    val djAnnounceEnabled by vm.djAnnounceEnabled.collectAsStateWithLifecycle()
    val haUrl by vm.haUrl.collectAsStateWithLifecycle()
    val haToken by vm.haToken.collectAsStateWithLifecycle()
    val djTtsProvider by vm.djTtsProvider.collectAsStateWithLifecycle()
    val djTtsVoice by vm.djTtsVoice.collectAsStateWithLifecycle()
    val djOfflineAndroidTts by vm.djOfflineAndroidTts.collectAsStateWithLifecycle()
    val djName by vm.djName.collectAsStateWithLifecycle()
    val djCatchphrase by vm.djCatchphrase.collectAsStateWithLifecycle()
    val djAnnounceMaxWords by vm.djAnnounceMaxWords.collectAsStateWithLifecycle()
    val djBanList by vm.djBanList.collectAsStateWithLifecycle()
    val djPronunciations by vm.djPronunciations.collectAsStateWithLifecycle()
    val haTesting by vm.haTesting.collectAsStateWithLifecycle()
    val djPreviewing by vm.djPreviewing.collectAsStateWithLifecycle()
    val settingsMessage by vm.settingsMessage.collectAsStateWithLifecycle()
    val moodEvery by vm.randomMoodEvery.collectAsStateWithLifecycle()
    val decadeEvery by vm.randomDecadeEvery.collectAsStateWithLifecycle()
    val moodPool by vm.randomMoodPool.collectAsStateWithLifecycle()
    val decadePool by vm.randomDecadePool.collectAsStateWithLifecycle()
    val sameArtistEnabled by vm.sameArtistBatchEnabled.collectAsStateWithLifecycle()
    val sameArtistEvery by vm.sameArtistBatchEveryN.collectAsStateWithLifecycle()
    Box(modifier) {
        SettingsScreen(
            lastFmKey = lastFmKey,
            lastFmTesting = lastFmTesting,
            songMemory = songMemory,
            artistWindow = artistWindow,
            artistCap = artistCap,
            strictFill = strictFill,
            djAnnounceEnabled = djAnnounceEnabled,
            haUrl = haUrl,
            haTokenSet = haToken.isNotBlank(),
            djTtsProvider = djTtsProvider,
            djTtsVoice = djTtsVoice,
            djOfflineAndroidTts = djOfflineAndroidTts,
            djName = djName,
            djCatchphrase = djCatchphrase,
            djAnnounceMaxWords = djAnnounceMaxWords,
            djBanList = djBanList,
            djPronunciations = djPronunciations,
            haTesting = haTesting,
            djPreviewing = djPreviewing,
            randomMoodEvery = moodEvery,
            randomDecadeEvery = decadeEvery,
            randomMoodPool = moodPool,
            randomDecadePool = decadePool,
            sameArtistBatchEnabled = sameArtistEnabled,
            sameArtistEveryN = sameArtistEvery,
            settingsMessage = settingsMessage,
            onBack = onBack,
            onSaveLastFm = vm::setLastFmApiKey,
            onClearLastFm = vm::clearLastFmApiKey,
            onTestLastFm = vm::testLastFmKey,
            onSongMemory = vm::setSongMemory,
            onArtistWindow = vm::setArtistWindow,
            onArtistCap = vm::setArtistCap,
            onStrictFill = vm::setStrictFill,
            onDjAnnounceEnabled = vm::setDjAnnounceEnabled,
            onHaUrl = vm::setHaUrl,
            onHaToken = vm::setHaToken,
            onClearHaToken = vm::clearHaToken,
            onDjTtsProvider = vm::setDjTtsProvider,
            onDjTtsVoice = vm::setDjTtsVoice,
            onDjOfflineAndroidTts = vm::setDjOfflineAndroidTts,
            onDjName = vm::setDjName,
            onDjCatchphrase = vm::setDjCatchphrase,
            onDjAnnounceMaxWords = vm::setDjAnnounceMaxWords,
            onDjBanList = vm::setDjBanList,
            onDjPronunciations = vm::setDjPronunciations,
            onRandomMoodEvery = vm::setRandomMoodEvery,
            onRandomDecadeEvery = vm::setRandomDecadeEvery,
            onRandomMoodPool = vm::setRandomMoodPool,
            onRandomDecadePool = vm::setRandomDecadePool,
            onSameArtistBatchEnabled = vm::setSameArtistBatchEnabled,
            onSameArtistEveryN = vm::setSameArtistBatchEveryN,
            onTestHa = vm::testHaConnection,
            onPreviewDj = vm::previewDjAnnounce,
            onLogout = {
                vm.logout()
                onBack()
            },
        )
    }
}

@Composable
private fun MainContent(
    vm: MainViewModel,
    tab: Tab,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.connectRemote(context)
        vm.loadPlaylists()
        vm.refreshQueue()
    }

    Box(modifier = modifier) {
        when (tab) {
            Tab.Listen -> {
                val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
                val albumArt by vm.albumArt.collectAsStateWithLifecycle()
                val connected by vm.remoteConnected.collectAsStateWithLifecycle()
                val genreLabel by vm.nowPlayingGenre.collectAsStateWithLifecycle()
                val fromLabel by vm.nowPlayingFrom.collectAsStateWithLifecycle()
                val announcing by vm.djAnnouncing.collectAsStateWithLifecycle()
                val neverEnding by vm.neverEnding.collectAsStateWithLifecycle()
                val mixLine by vm.mixLine.collectAsStateWithLifecycle()
                val decadeLabel by vm.nowPlayingDecade.collectAsStateWithLifecycle()
                val yearLabel by vm.nowPlayingYear.collectAsStateWithLifecycle()
                val canSave by vm.canSaveFind.collectAsStateWithLifecycle()
                val starting by vm.addProgress.collectAsStateWithLifecycle()
                val lyricsExpanded by vm.lyricsExpanded.collectAsStateWithLifecycle()
                val lyricsLoading by vm.lyricsLoading.collectAsStateWithLifecycle()
                val lyricsText by vm.lyricsText.collectAsStateWithLifecycle()
                val lyricsMessage by vm.lyricsMessage.collectAsStateWithLifecycle()
                NowPlayingScreen(
                    nowPlaying = nowPlaying,
                    albumArt = albumArt,
                    connected = connected,
                    mixLine = mixLine,
                    neverEnding = neverEnding,
                    genreLabel = genreLabel,
                    fromLabel = fromLabel,
                    decadeLabel = decadeLabel,
                    yearLabel = yearLabel,
                    canSaveFind = canSave,
                    announcing = announcing,
                    starting = starting.running,
                    lyricsExpanded = lyricsExpanded,
                    lyricsLoading = lyricsLoading,
                    lyricsText = lyricsText,
                    lyricsMessage = lyricsMessage,
                    onToggleLyrics = vm::setLyricsExpanded,
                    onConnect = { vm.connectRemote(context) },
                    onPlayPause = vm::playPause,
                    onNext = vm::next,
                    onPrevious = vm::previous,
                    onToggleNeverEnding = vm::setNeverEnding,
                    onStartListening = vm::startListening,
                    onSaveFind = vm::saveCurrentFind,
                )
            }
            Tab.Mix -> {
                val playlists by vm.playlists.collectAsStateWithLifecycle()
                val selectedIds by vm.selectedIds.collectAsStateWithLifecycle()
                val loading by vm.playlistsLoading.collectAsStateWithLifecycle()
                val addProgress by vm.addProgress.collectAsStateWithLifecycle()
                val enabledGenres by vm.enabledGenres.collectAsStateWithLifecycle()
                val genreCounts by vm.genreCounts.collectAsStateWithLifecycle()
                val eligiblePool by vm.eligiblePool.collectAsStateWithLifecycle()
                val decade by vm.decade.collectAsStateWithLifecycle()
                val discoverEnabled by vm.discoverEnabled.collectAsStateWithLifecycle()
                val similarCount by vm.similarCount.collectAsStateWithLifecycle()
                val lastFmKey by vm.lastFmApiKey.collectAsStateWithLifecycle()
                val randomMood by vm.randomMoodEnabled.collectAsStateWithLifecycle()
                val randomDecade by vm.randomDecadeEnabled.collectAsStateWithLifecycle()
                val filterExplicit by vm.filterExplicit.collectAsStateWithLifecycle()
                val kidsLock by vm.kidsLock.collectAsStateWithLifecycle()
                val sameArtist by vm.sameArtistBatchEnabled.collectAsStateWithLifecycle()
                val sameArtistEvery by vm.sameArtistBatchEveryN.collectAsStateWithLifecycle()
                MixScreen(
                    playlists = playlists,
                    selectedIds = selectedIds,
                    loading = loading,
                    addProgress = addProgress,
                    enabledGenres = enabledGenres,
                    genreCounts = genreCounts,
                    eligiblePool = eligiblePool,
                    decade = decade,
                    discoverEnabled = discoverEnabled,
                    similarCount = similarCount,
                    lastFmConfigured = lastFmKey.isNotBlank(),
                    randomMoodEnabled = randomMood,
                    randomDecadeEnabled = randomDecade,
                    sameArtistBatchEnabled = sameArtist,
                    sameArtistEveryN = sameArtistEvery,
                    filterExplicit = filterExplicit,
                    kidsLock = kidsLock,
                    onToggle = vm::toggleSelected,
                    onSelectAll = vm::selectAll,
                    onClear = vm::clearSelection,
                    onDefaults = vm::applyDefaultSelection,
                    onRefresh = { vm.loadPlaylists(force = true) },
                    onAdd = vm::addRandom,
                    onMood = vm::applyMood,
                    onToggleGenre = vm::toggleGenre,
                    onToggleDecade = vm::toggleDecade,
                    onDiscoverEnabled = vm::setDiscoverEnabled,
                    onSimilarCount = vm::setSimilarCount,
                    onRandomMood = vm::setRandomMoodEnabled,
                    onRandomDecade = vm::setRandomDecadeEnabled,
                    onSameArtistBatchEnabled = vm::setSameArtistBatchEnabled,
                    onSameArtistEveryN = vm::setSameArtistBatchEveryN,
                    onFilterExplicit = vm::setFilterExplicit,
                    onKidsLock = vm::setKidsLock,
                    onOpenSettings = onOpenSettings,
                )
            }
            Tab.Queue -> {
                val queue by vm.queue.collectAsStateWithLifecycle()
                val queueLoading by vm.queueLoading.collectAsStateWithLifecycle()
                val neverEnding by vm.neverEnding.collectAsStateWithLifecycle()
                val clearing by vm.clearingQueue.collectAsStateWithLifecycle()
                val memory by vm.memoryEntries.collectAsStateWithLifecycle()
                QueueScreen(
                    queue = queue,
                    loading = queueLoading,
                    neverEnding = neverEnding,
                    clearing = clearing,
                    memoryEntries = memory,
                    originOf = vm::originInfo,
                    onRefresh = vm::refreshQueue,
                    onRefreshMemory = vm::refreshMemory,
                    onToggleNeverEnding = vm::setNeverEnding,
                    onClearQueue = vm::clearQueue,
                )
            }
        }
    }
}
