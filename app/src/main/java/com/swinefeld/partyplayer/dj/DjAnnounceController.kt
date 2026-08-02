package com.swinefeld.partyplayer.dj

import android.content.Context
import android.util.Log
import com.swinefeld.partyplayer.data.NetworkGate
import com.swinefeld.partyplayer.data.SampleBatch
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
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
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class PendingAnnounce(
    val generation: Int,
    val triggerUri: String,
    val script: String,
    val batch: SampleBatch,
)

private sealed class VoiceReady {
    data class HaClip(val file: File) : VoiceReady()
    data class AndroidTts(val script: String) : VoiceReady()
}

/**
 * Between-set DJ announcements.
 *
 * Online + HA: synthesize clip first, then pause Spotify and play it.
 * Offline / HA down: optional on-device Android TTS (no network needed).
 * If neither path is available: skip — never leave Spotify paused.
 */
class DjAnnounceController(
    context: Context,
    private val settings: QueueSettings,
    private val remote: SpotifyRemote,
    private val ha: HomeAssistantClient,
    private val network: NetworkGate,
    private val announceHa: HomeAssistantClient,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val player = DjAnnouncePlayer(appContext)
    private val mutex = Mutex()
    private val generation = AtomicInteger(0)
    private val haCooldownUntilMs = AtomicLong(0L)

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
        if (!canAnnounceSomehow()) return
        val trigger = batch.uris.first()
        // Already on this track — don't interrupt immediately.
        if (remote.nowPlaying.value?.uri == trigger) return
        val gen = generation.incrementAndGet()
        val script = DjScriptBuilder.buildSetScript(batch, event = "session_refill")
        _pending.value = PendingAnnounce(gen, trigger, script, batch)
        start()
    }

    /** Play an announce now (session open), without relying on a queue boundary. */
    suspend fun announceNow(batch: SampleBatch, sessionStart: Boolean = true) {
        if (!settings.djAnnounceEnabled.value) return
        if (!canAnnounceSomehow()) return
        mutex.withLock {
            val event = if (sessionStart) "session_start" else "session_refill"
            val script = DjScriptBuilder.buildSetScript(batch, event)
            val voice = prepareVoice(script) ?: return@withLock
            player.resetCancel()
            _announcing.value = true
            try {
                deliver(voice)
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
        if (_announcing.value) {
            player.cancel()
            _announcing.value = false
        }
    }

    suspend fun preview(): Result<String> = mutex.withLock {
        val script = DjScriptBuilder.previewScript(
            lane = settings.genreLane,
            mood = GenreBuckets.moodForSelection(settings.enabledGenres.value),
        )
        try {
            val voice = prepareVoice(script, forceAndroidOk = true)
                ?: return@withLock Result.failure(
                    IllegalStateException("No voice available (check HA or Android TTS)."),
                )
            player.resetCancel()
            _announcing.value = true
            deliver(voice)
            val via = when (voice) {
                is VoiceReady.HaClip -> "Home Assistant"
                is VoiceReady.AndroidTts -> "Android TTS"
            }
            Result.success("Preview played via $via.")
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
            // Prepare voice BEFORE pausing so a slow/failed HA call never stalls music.
            val voice = prepareVoice(pending.script)
            if (voice == null) {
                _pending.value = null
                Log.i(TAG, "Skipping announce — no HA clip and offline Android TTS disabled/unavailable")
                return
            }
            if (_pending.value?.generation != pending.generation) return
            _pending.value = null
            player.resetCancel()
            _announcing.value = true
            remote.pause()
            try {
                deliver(voice)
            } finally {
                if (pending.generation == generation.get()) {
                    runCatching { remote.resume() }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "announce failed: ${e.message}")
            runCatching { remote.resume() }
        } finally {
            _announcing.value = false
            mutex.unlock()
        }
    }

    /**
     * Resolve a playable voice without pausing Spotify.
     * HA only when validated internet and not in cooldown; else Android TTS if allowed.
     */
    private suspend fun prepareVoice(
        script: String,
        forceAndroidOk: Boolean = false,
    ): VoiceReady? {
        val online = network.hasValidatedInternet()
        val haReady = online &&
            announceHa.isConfigured() &&
            System.currentTimeMillis() >= haCooldownUntilMs.get()

        if (haReady) {
            try {
                val file = withContext(Dispatchers.IO) {
                    announceHa.synthesizeTts(
                        message = script,
                        provider = settings.djTtsProvider.value,
                        voice = settings.djTtsVoice.value.ifBlank { "onyx" },
                    )
                }
                return VoiceReady.HaClip(file)
            } catch (e: Exception) {
                Log.w(TAG, "HA TTS unavailable: ${e.message}")
                haCooldownUntilMs.set(System.currentTimeMillis() + HA_COOLDOWN_MS)
            }
        }

        val allowAndroid = forceAndroidOk || settings.djOfflineAndroidTts.value
        if (allowAndroid) {
            return VoiceReady.AndroidTts(script)
        }
        return null
    }

    private suspend fun deliver(voice: VoiceReady) {
        when (voice) {
            is VoiceReady.HaClip -> player.playFile(voice.file)
            is VoiceReady.AndroidTts -> player.speakAndroid(voice.script)
        }
    }

    /** True if HA path or offline Android TTS could produce audio. */
    private fun canAnnounceSomehow(): Boolean {
        if (network.hasValidatedInternet() && ha.isConfigured()) return true
        if (settings.djOfflineAndroidTts.value) return true
        return false
    }

    companion object {
        private const val TAG = "DjAnnounce"
        private const val HA_COOLDOWN_MS = 5 * 60_000L
    }
}
