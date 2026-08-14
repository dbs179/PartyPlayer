package com.swinefeld.partyplayer.dj

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Remembers recent spoken DJ scripts so the same line is not reused immediately. */
class DjPhraseMemory(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    fun recent(): List<String> = synchronized(lock) {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<String>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun remember(script: String) {
        val cleaned = script.trim()
        if (cleaned.isBlank()) return
        synchronized(lock) {
            val next = (listOf(cleaned) + recent().filter { it != cleaned }).take(MAX)
            prefs.edit().putString(KEY, json.encodeToString(next)).apply()
        }
    }

    fun isRecent(script: String): Boolean {
        val cleaned = script.trim()
        return cleaned.isNotBlank() && cleaned in recent()
    }

    companion object {
        private const val PREFS = "dj_phrase_memory"
        private const val KEY = "recent_scripts"
        private const val MAX = 12
    }
}
