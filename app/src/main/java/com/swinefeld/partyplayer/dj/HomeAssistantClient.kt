package com.swinefeld.partyplayer.dj

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Home Assistant REST client for DJ TTS (same API PartyQueue uses).
 * Works on cellular when [urlProvider] returns a remote URL (Nabu Casa / tunnel).
 */
class HomeAssistantClient(
    context: Context,
    private val urlProvider: () -> String,
    private val tokenProvider: () -> String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val cacheDir = File(context.cacheDir, "dj-tts").also { it.mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun isConfigured(): Boolean =
        urlProvider().isNotBlank() && tokenProvider().isNotBlank()

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val url = urlProvider().trimEnd('/')
        val token = tokenProvider()
        if (url.isBlank() || token.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Set a Home Assistant URL and long-lived token first."),
            )
        }
        try {
            val request = Request.Builder()
                .url("$url/api/")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    401, 403 -> Result.failure(
                        IllegalStateException("Home Assistant rejected the token (unauthorized)."),
                    )
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        val message = runCatching {
                            json.parseToJsonElement(body).jsonObject["message"]
                                ?.jsonPrimitive?.contentOrNull
                        }.getOrNull() ?: "Connected"
                        Result.success(message)
                    }
                    else -> Result.failure(
                        IllegalStateException("Home Assistant returned HTTP ${response.code}."),
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Could not reach Home Assistant."))
        }
    }

    /**
     * Synthesize [message] via HA TTS and download the MP3 into app cache.
     * Returns the local file path.
     */
    suspend fun synthesizeTts(
        message: String,
        provider: String,
        voice: String,
    ): File = withContext(Dispatchers.IO) {
        val text = message.trim()
        if (text.isEmpty()) throw IllegalStateException("Empty announce message.")
        val url = urlProvider().trimEnd('/')
        val token = tokenProvider()
        if (url.isBlank() || token.isBlank()) {
            throw IllegalStateException("Home Assistant is not configured.")
        }

        val engine = engineForProvider(provider)
        val bodyJson = buildString {
            append('{')
            append("\"engine_id\":\"").append(escape(engine)).append("\",")
            append("\"message\":\"").append(escape(text)).append("\",")
            append("\"cache\":true,")
            append("\"options\":{\"voice\":\"").append(escape(voice)).append("\"}")
            append('}')
        }
        val request = Request.Builder()
            .url("$url/api/tts_get_url")
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON))
            .build()

        val mediaUrl = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HA TTS failed (HTTP ${response.code}).")
            }
            val raw = response.body?.string().orEmpty()
            val obj = json.parseToJsonElement(raw) as? JsonObject
            obj?.get("url")?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Home Assistant did not return a TTS URL.")
        }

        val audioReq = Request.Builder()
            .url(mediaUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(audioReq).execute().use { audio ->
            val bytes = audio.body?.bytes() ?: ByteArray(0)
            if (!audio.isSuccessful || bytes.size < 1000) {
                val label = if (provider == "openai_ha") "OpenAI" else "ElevenLabs"
                throw IllegalStateException(
                    "$label TTS audio empty (${audio.code}, ${bytes.size} bytes). Check HA setup / quota.",
                )
            }
            val file = File(cacheDir, "announce-${System.currentTimeMillis()}.mp3")
            file.writeBytes(bytes)
            pruneCache()
            file
        }
    }

    private fun pruneCache() {
        try {
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            files.drop(8).forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "prune failed: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "HomeAssistant"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun engineForProvider(provider: String): String = when (provider) {
            "openai_ha" -> "tts.openai_tts_2"
            else -> "tts.elevenlabs_text_to_speech"
        }

        /** Generous client for Settings → Test. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()

        /** Tight client for live set-boundary announces (fail fast → Android TTS). */
        fun announceClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()

        private fun escape(s: String): String = buildString {
            for (c in s) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(c)
                }
            }
        }
    }
}
