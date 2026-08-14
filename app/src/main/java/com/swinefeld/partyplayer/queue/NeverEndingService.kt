package com.swinefeld.partyplayer.queue

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.swinefeld.partyplayer.MainActivity
import com.swinefeld.partyplayer.R
import com.swinefeld.partyplayer.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Never-Ending Queue: when Spotify is on the last song (0 upcoming), add one
 * set of [QueueSettings.setSize] tracks (default 5) and arm a DJ announce for
 * the start of that set.
 */
class NeverEndingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ServiceLocator.settings.migrateNeverEndingSetDefaults()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification())
        if (job == null) {
            job = scope.launch { topUpLoop() }
        }
        return START_STICKY
    }

    private suspend fun topUpLoop() {
        val settings = ServiceLocator.settings
        val repo = ServiceLocator.repository
        while (scope.isActive) {
            var nextDelay = POLL_MS
            try {
                if (!settings.neverEndingEnabled.value) {
                    stopSelf()
                    break
                }
                val ids = settings.selectedPlaylistIds.value
                if (ids.isNotEmpty()) {
                    if (!ServiceLocator.networkGate.hasValidatedInternet()) {
                        delay(POLL_MS)
                        continue
                    }
                    val upcoming = runCatching { repo.upcomingQueue().queue.size }.getOrNull()
                    if (upcoming != null) {
                        // Poll faster once we're down to the last song.
                        if (upcoming < settings.threshold + 1) nextDelay = POLL_FAST_MS
                        if (upcoming < settings.threshold) {
                            if (!RefillGate.tryBegin()) {
                                Log.d(TAG, "Skip top-up — refill already in flight/cooldown")
                            } else {
                                try {
                                    // Re-check after acquiring the gate; a manual Add may have won the race.
                                    val stillLow = runCatching { repo.upcomingQueue().queue.size }
                                        .getOrNull()
                                    if (stillLow == null || stillLow >= settings.threshold) {
                                        Log.d(TAG, "Skip top-up — queue already refilled ($stillLow)")
                                    } else {
                                        val want = settings.setSize.coerceAtLeast(1)
                                        val rotated = RotationEngine.rotateIfDue(settings) { genres, decadeId ->
                                            val pools = runCatching { repo.poolFor(ids) }.getOrDefault(emptyList())
                                            ServiceLocator.genreCache.eligiblePoolSize(
                                                pools,
                                                genres,
                                                decadeId,
                                                settings.filterExplicit.value,
                                            )
                                        }
                                        val batch = repo.sampleFresh(ids, want, rotated = rotated.changed)
                                        if (batch.uris.isNotEmpty()) {
                                            // Arm DJ before enqueue so the boundary can't be missed.
                                            ServiceLocator.djAnnounce.scheduleAfterRefill(batch)
                                            val added = runCatching { repo.addToQueue(batch.uris) }
                                                .getOrDefault(0)
                                            if (added <= 0) {
                                                ServiceLocator.djAnnounce.cancelPending()
                                                Log.w(TAG, "Set add failed; cleared pending DJ announce")
                                            } else {
                                                Log.i(
                                                    TAG,
                                                    "Added set of $added (DJ armed for ${batch.uris.first()})",
                                                )
                                            }
                                        }
                                    }
                                } finally {
                                    RefillGate.end()
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Transient (no active device, network); retry next cycle.
            }
            delay(nextDelay)
        }
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Never-Ending Queue")
            .setContentText("Adding sets of ${ServiceLocator.settings.setSize} when the queue runs out")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Never-Ending Queue",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Background queue top-ups" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "NeverEnding"
        private const val CHANNEL_ID = "never_ending_queue"
        private const val NOTIF_ID = 42
        private const val POLL_MS = 15_000L
        private const val POLL_FAST_MS = 5_000L

        fun start(context: Context) {
            val intent = Intent(context, NeverEndingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NeverEndingService::class.java))
        }
    }
}
