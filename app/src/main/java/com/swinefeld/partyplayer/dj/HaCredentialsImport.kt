package com.swinefeld.partyplayer.dj

import android.content.Context
import android.util.Log
import com.swinefeld.partyplayer.queue.QueueSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * One-shot import of Home Assistant / DJ TTS settings from
 * `files/ha-import.json` (pushed via adb). Deletes the file after apply.
 */
object HaCredentialsImport {

    private const val TAG = "HaImport"
    private const val FILE_NAME = "ha-import.json"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun maybeImport(context: Context, settings: QueueSettings) {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return
        try {
            val raw = file.readText()
            val data = json.decodeFromString(HaImportDto.serializer(), raw)
            val url = data.url?.trim()?.trimEnd('/').orEmpty()
            val token = data.token?.trim().orEmpty()
            if (url.isNotBlank()) settings.setHaUrl(url)
            if (token.isNotBlank()) settings.setHaToken(token)
            data.provider?.trim()?.takeIf { it.isNotBlank() }?.let { settings.setDjTtsProvider(it) }
            data.voice?.trim()?.takeIf { it.isNotBlank() }?.let { settings.setDjTtsVoice(it) }
            if (data.enableDj == true) settings.setDjAnnounceEnabled(true)
            Log.i(TAG, "Imported HA settings (url set=${url.isNotBlank()}, token set=${token.isNotBlank()})")
        } catch (e: Exception) {
            Log.w(TAG, "HA import failed: ${e.message}")
        } finally {
            runCatching { file.delete() }
        }
    }

    @Serializable
    private data class HaImportDto(
        val url: String? = null,
        val token: String? = null,
        val provider: String? = null,
        val voice: String? = null,
        val enableDj: Boolean? = null,
    )
}
