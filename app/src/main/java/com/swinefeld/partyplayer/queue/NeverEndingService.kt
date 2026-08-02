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
 * Keeps the Spotify queue topped up with random songs from the selected
 * playlists while the Never-Ending Queue toggle is on. Mirrors PartyQueue's
 * server-side autofill, but as an Android foreground service.
 */
class NeverEndingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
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
            try {
                if (!settings.neverEndingEnabled.value) {
                    stopSelf()
                    break
                }
                val ids = settings.selectedPlaylistIds.value
                if (ids.isNotEmpty()) {
                    // Queue add needs Spotify Web API — skip quietly when offline
                    // (e.g. airplane mode with undownloaded / unreachable catalog).
                    if (!ServiceLocator.networkGate.hasValidatedInternet()) {
                        delay(POLL_MS)
                        continue
                    }
                    val upcoming = runCatching { repo.upcomingQueue().queue.size }.getOrNull()
                    if (upcoming != null && upcoming < settings.threshold) {
                        val want = (settings.target - upcoming).coerceAtLeast(0)
                        val batch = repo.sampleFresh(ids, want)
                        if (batch.uris.isNotEmpty()) {
                            val added = runCatching { repo.addToQueue(batch.uris) }.getOrDefault(0)
                            if (added > 0) {
                                ServiceLocator.djAnnounce.scheduleAfterRefill(batch)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Transient (no active device, network); retry next cycle.
            }
            delay(POLL_MS)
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
            .setContentText("Keeping your queue full of random songs")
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
        private const val CHANNEL_ID = "never_ending_queue"
        private const val NOTIF_ID = 42
        private const val POLL_MS = 20_000L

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
