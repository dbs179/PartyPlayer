package com.swinefeld.partyplayer.dj

import android.content.Context
import android.util.Log
import com.swinefeld.partyplayer.ServiceLocator
import com.swinefeld.partyplayer.data.NetworkGate
import com.swinefeld.partyplayer.data.SampleBatch
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import com.swinefeld.partyplayer.remote.SpotifyRemote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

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
 * Online + HA: synthesize clip first (pre-warm while the previous song plays),
 * then pause Spotify and play the clip as soon as the set lead becomes current.
 * Offline / HA down: optional on-device Android TTS.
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
    private var prewarmJob: Job? = null
    private val prewarmed = AtomicReference<Pair<Int, VoiceReady>?>(null)
    /** Generation for which we already paused/advanced at the set boundary. */
    private val boundaryHandledGen = AtomicInteger(-1)

    fun start() {
        if (watchJob != null) return
        watchJob = scope.launch {
            // Use collect (not collectLatest) so player-state ticks can't cancel
            // an in-flight announce mid-sentence.
            remote.nowPlaying.collect { np ->
                val pending = _pending.value ?: return@collect
                if (np == null) return@collect

                if (np.uri == pending.triggerUri) {
                    launch { runAnnounce(pending) }
                    return@collect
                }

                // Freeze just before Spotify auto-advances into the set lead so
                // the new song can't audibly start under TTS.
                val remaining = np.durationMs - np.positionMs
                if (!np.isPaused &&
                    np.durationMs > 0L &&
                    remaining in 1L..IMMINENT_PAUSE_MS &&
                    boundaryHandledGen.get() != pending.generation
                ) {
                    boundaryHandledGen.set(pending.generation)
                    Log.i(TAG, "Pausing before set boundary (${remaining}ms left)")
                    remote.pause()
                    remote.next()
                }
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
        val script = DjScriptBuilder.buildSetScript(
            batch,
            event = "session_refill",
            settings = settings,
            memory = ServiceLocator.djPhraseMemory,
        )
        _pending.value = PendingAnnounce(gen, trigger, script, batch)
        start()
        startPrewarm(gen, script)
    }

    /**
     * Session-start announce that overlaps TTS prep with [whilePreparing] (play + queue).
     * Speaks only after queue work finishes, pausing briefly then resuming — songs are
     * already on the device before HA/Android TTS finishes synthesizing.
     */
    suspend fun announceSessionStartOverlapped(
        batch: SampleBatch,
        whilePreparing: suspend () -> Unit,
    ) {
        if (!settings.djAnnounceEnabled.value || !canAnnounceSomehow() || batch.uris.isEmpty()) {
            whilePreparing()
            return
        }
        val script = DjScriptBuilder.buildSetScript(
            batch,
            event = "session_start",
            settings = settings,
            memory = ServiceLocator.djPhraseMemory,
        )
        val prepJob = scope.async(Dispatchers.IO) {
            runCatching { prepareVoice(script) }.getOrNull()
        }
        try {
            whilePreparing()
        } finally {
            val voice = runCatching { prepJob.await() }.getOrNull()
            if (voice != null) {
                mutex.withLock {
                    player.resetCancel()
                    _announcing.value = true
                    try {
                        remote.pause()
                        deliver(voice)
                    } catch (e: Exception) {
                        Log.w(TAG, "session-start announce failed: ${e.message}")
                    } finally {
                        _announcing.value = false
                        runCatching { remote.resume() }
                    }
                }
            }
        }
    }

    /** Play an announce now (session open), without relying on a queue boundary. */
    suspend fun announceNow(batch: SampleBatch, sessionStart: Boolean = true) {
        if (!settings.djAnnounceEnabled.value) return
        if (!canAnnounceSomehow()) return
        mutex.withLock {
            val event = if (sessionStart) "session_start" else "session_refill"
            val script = DjScriptBuilder.buildSetScript(
                batch,
                event,
                settings = settings,
                memory = ServiceLocator.djPhraseMemory,
            )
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
        prewarmJob?.cancel()
        prewarmJob = null
        prewarmed.set(null)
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
            decade = settings.decade.value,
            settings = settings,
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

    private fun startPrewarm(gen: Int, script: String) {
        prewarmJob?.cancel()
        prewarmed.set(null)
        prewarmJob = scope.launch(Dispatchers.IO) {
            val voice = runCatching { prepareVoice(script) }.getOrNull() ?: return@launch
            if (_pending.value?.generation == gen) {
                prewarmed.set(gen to voice)
                Log.i(TAG, "Pre-warmed DJ voice for generation $gen")
            }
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

            // Pause immediately so the set lead doesn't play under TTS work.
            remote.pause()
            player.resetCancel()
            _announcing.value = true

            // Prefer the clip prepared while the previous song was ending.
            prewarmJob?.join()
            var voice = prewarmed.getAndSet(null)
                ?.takeIf { it.first == pending.generation }
                ?.second
            if (voice == null) {
                voice = prepareVoice(pending.script)
            }
            if (voice == null) {
                Log.i(TAG, "Skipping announce — no HA clip and offline Android TTS disabled/unavailable")
                runCatching { remote.resume() }
                return
            }
            if (pending.generation != generation.get()) {
                runCatching { remote.resume() }
                return
            }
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
        /** Pause + advance into the set lead before this much of the prior track remains. */
        private const val IMMINENT_PAUSE_MS = 2_500L
    }
}
