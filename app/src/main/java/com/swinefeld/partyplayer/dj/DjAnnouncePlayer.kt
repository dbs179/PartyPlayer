package com.swinefeld.partyplayer.dj

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Plays a local MP3 or falls back to Android TextToSpeech. */
class DjAnnouncePlayer(private val appContext: Context) {

    @Volatile private var mediaPlayer: MediaPlayer? = null
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun resetCancel() {
        cancelled = false
    }

    suspend fun playFile(file: File) {
        if (cancelled) return
        suspendCancellableCoroutine { cont ->
            try {
                val player = MediaPlayer()
                mediaPlayer = player
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener {
                    try {
                        player.release()
                    } catch (_: Exception) {
                    }
                    if (mediaPlayer === player) mediaPlayer = null
                    if (cont.isActive) cont.resume(Unit)
                }
                player.setOnErrorListener { _, what, extra ->
                    try {
                        player.release()
                    } catch (_: Exception) {
                    }
                    if (mediaPlayer === player) mediaPlayer = null
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException("MediaPlayer error $what/$extra"),
                        )
                    }
                    true
                }
                cont.invokeOnCancellation { cancel() }
                player.prepare()
                if (cancelled) {
                    player.release()
                    mediaPlayer = null
                    if (cont.isActive) cont.resume(Unit)
                    return@suspendCancellableCoroutine
                }
                player.start()
            } catch (e: Exception) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        }
    }

    suspend fun speakAndroid(text: String) {
        if (cancelled || text.isBlank()) return
        suspendCancellableCoroutine { cont ->
            val utteranceId = UUID.randomUUID().toString()
            lateinit var engine: TextToSpeech
            engine = TextToSpeech(appContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    if (cont.isActive) {
                        cont.resumeWithException(IllegalStateException("Android TTS unavailable."))
                    }
                    return@TextToSpeech
                }
                tts = engine
                engine.language = Locale.US
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Android TTS error."))
                        }
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException("Android TTS error $errorCode."),
                            )
                        }
                    }
                })
                cont.invokeOnCancellation { cancel() }
                if (cancelled) {
                    if (cont.isActive) cont.resume(Unit)
                    return@TextToSpeech
                }
                val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (result != TextToSpeech.SUCCESS && cont.isActive) {
                    cont.resumeWithException(IllegalStateException("Android TTS speak failed."))
                }
            }
        }
    }

    fun release() {
        cancel()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "tts shutdown: ${e.message}")
        }
        tts = null
    }

    companion object {
        private const val TAG = "DjAnnouncePlayer"
    }
}
