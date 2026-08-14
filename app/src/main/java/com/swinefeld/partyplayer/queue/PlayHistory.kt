package com.swinefeld.partyplayer.queue

import android.content.Context
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class HistoryEntry(
    val id: String,
    val artist: String = "",
    val name: String = "",
    val skipped: Boolean = false,
)

/**
 * Rolling memory of recently chosen / skipped songs + skip-artist cooldowns.
 * Port of PartyQueue `play-history.js` (songMemory window + artistWindow seed).
 */
class PlayHistory(context: Context) {

    private val prefs = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    fun recent(limit: Int = DEFAULT_SONG_MEMORY): Set<String> = synchronized(lock) {
        val list = load()
        if (limit <= 0) return list.map { it.id }.toHashSet()
        list.takeLast(limit).map { it.id }.toHashSet()
    }

    fun recentEntries(n: Int = 3): List<HistoryEntry> = synchronized(lock) {
        load().takeLast(n.coerceAtLeast(0))
    }

    /** Newest-first window for the Memory browser (read-only UI). */
    fun recentEntriesNewestFirst(limit: Int = 100): List<HistoryEntry> = synchronized(lock) {
        val n = limit.coerceAtLeast(0)
        if (n == 0) return emptyList()
        load().asReversed().take(n)
    }

    /** Plays per primary artist within the last [window] history entries. */
    fun artistCountsInWindow(window: Int): Map<String, Int> = synchronized(lock) {
        val list = load()
        val slice = if (window > 0) list.takeLast(window) else list
        val counts = HashMap<String, Int>()
        for (e in slice) {
            val artist = GenreBuckets.primaryArtist(e.artist)
            if (artist.isEmpty()) continue
            counts[artist] = (counts[artist] ?: 0) + 1
        }
        counts
    }

    fun record(entries: List<HistoryEntry>) {
        if (entries.isEmpty()) return
        synchronized(lock) {
            val list = ArrayList(load())
            for (e in entries) {
                if (e.id.isBlank()) continue
                list.removeAll { it.id == e.id }
                list.add(e.copy(id = e.id, artist = e.artist, name = e.name, skipped = e.skipped))
            }
            while (list.size > HISTORY_CAP) list.removeAt(0)
            save(list)
        }
    }

    fun recordIds(ids: List<String>, artistById: Map<String, String> = emptyMap()) {
        record(ids.map { HistoryEntry(id = it, artist = artistById[it] ?: "") })
    }

    /** Record a skip and put that artist on cooldown for [artistCooldown] auto-picks. */
    fun recordSkip(entry: HistoryEntry, artistCooldown: Int = DEFAULT_SKIP_ARTIST_COOLDOWN) {
        if (entry.id.isBlank()) return
        record(listOf(entry.copy(skipped = true)))
        val artist = GenreBuckets.primaryArtist(entry.artist)
        if (artist.isEmpty() || artistCooldown <= 0) return
        synchronized(lock) {
            val cool = loadCooldowns().toMutableMap()
            cool[artist] = maxOf(cool[artist] ?: 0, artistCooldown)
            saveCooldowns(cool)
        }
    }

    fun blockedArtists(): Set<String> = synchronized(lock) {
        loadCooldowns().keys.toSet()
    }

    /** After the DJ adds [n] songs, tick down skip cooldowns. */
    fun tickArtistCooldowns(n: Int = 1) {
        val steps = n.coerceAtLeast(0)
        if (steps <= 0) return
        synchronized(lock) {
            val cool = loadCooldowns().toMutableMap()
            var changed = false
            val keys = cool.keys.toList()
            for (artist in keys) {
                val next = (cool[artist] ?: 0) - steps
                if (next <= 0) {
                    cool.remove(artist)
                    changed = true
                } else if (next != cool[artist]) {
                    cool[artist] = next
                    changed = true
                }
            }
            if (changed) saveCooldowns(cool)
        }
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(KEY_ENTRIES).remove(KEY_LEGACY).remove(KEY_COOLDOWNS).apply()
    }

    private fun load(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null)
        if (raw != null) {
            return try {
                json.decodeFromString<List<HistoryEntry>>(raw)
                    .filter { it.id.isNotBlank() }
            } catch (_: Exception) {
                emptyList()
            }
        }
        // Migrate legacy comma-separated IDs.
        val legacy = prefs.getString(KEY_LEGACY, "").orEmpty()
            .split(",")
            .filter { it.isNotBlank() }
            .map { HistoryEntry(id = it) }
        if (legacy.isNotEmpty()) {
            save(legacy)
            prefs.edit().remove(KEY_LEGACY).apply()
        }
        return legacy
    }

    private fun save(list: List<HistoryEntry>) {
        prefs.edit().putString(KEY_ENTRIES, json.encodeToString(list)).apply()
    }

    private fun loadCooldowns(): Map<String, Int> {
        val raw = prefs.getString(KEY_COOLDOWNS, null) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, Int>>(raw)
                .filter { it.key.isNotBlank() && it.value > 0 }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveCooldowns(map: Map<String, Int>) {
        prefs.edit().putString(KEY_COOLDOWNS, json.encodeToString(map)).apply()
    }

    companion object {
        private const val KEY_ENTRIES = "history_entries_json"
        private const val KEY_LEGACY = "recent_track_ids"
        private const val KEY_COOLDOWNS = "skip_cooldowns_json"
        private const val HISTORY_CAP = 1500
        const val DEFAULT_SONG_MEMORY = 500
        const val DEFAULT_SKIP_ARTIST_COOLDOWN = 8
    }
}
