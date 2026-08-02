package com.swinefeld.partyplayer.dj

import android.content.Context
import android.util.Log
import com.swinefeld.partyplayer.data.SampleBatch
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.remote.SpotifyRemote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

data class PendingAnnounce(
    val generation: Int,
    val triggerUri: String,
    val script: String,
    val batch: SampleBatch,
)

/**
 * Schedules between-set DJ announcements: when playback hits the first track
 * of a new Random/Never-Ending batch, pause Spotify, speak, resume.
 */
class DjAnnounceController(
    context: Context,
    private val settings: QueueSettings,
    private val remote: SpotifyRemote,
    private val ha: HomeAssistantClient,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val player = DjAnnouncePlayer(appContext)
    private val mutex = Mutex()
    private val generation = AtomicInteger(0)

    private val _pending = MutableStateFlow<PendingAnnounce?>(null)
    val pending: StateFlow<PendingAnnounce?> = _pending.asStateFlow()

    private val _announcing = MutableStateFlow(false)
    val announcing: StateFlow<Boolean> = _announcing.asStateFlow()

    private var watchJob: Job? = null

    fun start() {
        if (watchJob != null) return
        watchJob = scope.launch {
            remote.nowPlaying
                .map { it?.uri }
                .distinctUntilChanged()
                .collectLatest { uri ->
                    val pending = _pending.value ?: return@collectLatest
                    if (uri.isNullOrBlank()) return@collectLatest
                    if (uri != pending.triggerUri) return@collectLatest
                    runAnnounce(pending)
                }
        }
    }

    /** Schedule announce to fire when [batch]'s first URI becomes now-playing. */
    fun scheduleAfterRefill(batch: SampleBatch) {
        if (!settings.djAnnounceEnabled.value) return
        if (batch.uris.isEmpty()) return
        val trigger = batch.uris.first()
        // Already on this track (e.g. just started playback) — announce would
        // interrupt immediately; skip and wait for a true set boundary later.
        if (remote.nowPlaying.value?.uri == trigger) return
        val gen = generation.incrementAndGet()
        val script = DjScriptBuilder.buildSetScript(batch, event = "session_refill")
        _pending.value = PendingAnnounce(gen, trigger, script, batch)
        start()
    }

    /** Play an announce now (session open / preview path), without touching Spotify. */
    suspend fun announceNow(batch: SampleBatch, sessionStart: Boolean = true) {
        if (!settings.djAnnounceEnabled.value) return
        mutex.withLock {
            player.resetCancel()
            _announcing.value = true
            try {
                val event = if (sessionStart) "session_start" else "session_refill"
                playScript(DjScriptBuilder.buildSetScript(batch, event))
            } finally {
                _announcing.value = false
            }
        }
    }

    fun cancelPending() {
        generation.incrementAndGet()
        _pending.value = null
        player.cancel()
        _announcing.value = false
    }

    fun cancelForSkip() {
        // Skip during an announce aborts the handoff; leave pending for later boundary.
        if (_announcing.value) {
            player.cancel()
            _announcing.value = false
        }
    }

    suspend fun preview(): Result<String> = mutex.withLock {
        val script = DjScriptBuilder.previewScript(
            lane = settings.genreLane,
            mood = com.swinefeld.partyplayer.queue.genres.GenreBuckets
                .moodForSelection(settings.enabledGenres.value),
        )
        try {
            player.resetCancel()
            _announcing.value = true
            playScript(script)
            Result.success("Preview played.")
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _announcing.value = false
        }
    }

    private suspend fun runAnnounce(pending: PendingAnnounce) {
        if (!settings.djAnnounceEnabled.value) {
            _pending.value = null
            return
        }
        if (!mutex.tryLock()) return
        try {
            if (_pending.value?.generation != pending.generation) return
            _pending.value = null
            player.resetCancel()
            _announcing.value = true
            remote.pause()
            playScript(pending.script)
            if (pending.generation == generation.get()) {
                remote.resume()
            }
        } catch (e: Exception) {
            Log.w(TAG, "announce failed: ${e.message}")
            try {
                remote.resume()
            } catch (_: Exception) {
            }
        } finally {
            _announcing.value = false
            mutex.unlock()
        }
    }

    private suspend fun playScript(script: String) {
        var played = false
        if (ha.isConfigured()) {
            try {
                val file = ha.synthesizeTts(
                    message = script,
                    provider = settings.djTtsProvider.value,
                    voice = settings.djTtsVoice.value.ifBlank { "onyx" },
                )
                player.playFile(file)
                played = true
            } catch (e: Exception) {
                Log.w(TAG, "HA TTS failed, falling back to Android TTS: ${e.message}")
            }
        }
        if (!played) {
            player.speakAndroid(script)
        }
    }

    companion object {
        private const val TAG = "DjAnnounce"
    }
}
