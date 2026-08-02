package com.swinefeld.partyplayer.dj

import com.swinefeld.partyplayer.data.SampleBatch
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import kotlin.math.abs

/**
 * Lean set-boundary script builder (Intro + description + Outro).
 * Subset of PartyQueue `dj-voice.js` / `dj-phrase-bank.js` template path.
 */
object DjScriptBuilder {

    private var variant = 0

    fun buildSetScript(
        batch: SampleBatch,
        event: String = "session_refill",
    ): String {
        val n = batch.uris.size.coerceAtLeast(1)
        val howMany = spokenCount(n)
        val firstArtist = batch.tracks.firstOrNull()?.artist
            ?.split(",")?.firstOrNull()?.trim().orEmpty()
        val laneLabel = GenreFlow.labelFor(batch.lane).takeIf { it != "—" } ?: "mixed"
        val moodLabel = moodLabel(batch.mood)
        val salt = abs(++variant + n + firstArtist.length) % 97

        val intro = pick(
            if (event == "session_start") INTROS_START else INTROS_REFILL,
            salt + 19,
        ).replace("{Count}", howMany)
        val middle = pick(DESCRIPTIONS, salt + 29)
            .replace("{Count}", howMany.capitalizeWord())
            .replace("{count}", howMany)
            .replace("{lane}", laneLabel)
            .replace("{mood}", moodLabel)
            .replace("{artist}", if (firstArtist.isNotBlank()) firstArtist else "a strong opener")
        val discover = if (batch.discoveryCount > 0) {
            pick(DISCOVERY, salt + 1)
        } else ""
        val outro = pick(OUTROS, salt + 23)

        return listOf(intro, middle, discover, outro)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { cleanSpoken(it) }
    }

    fun previewScript(lane: String?, mood: String, count: Int = 7): String {
        return buildSetScript(
            SampleBatch(
                uris = List(count) { "spotify:track:preview$it" },
                lane = lane,
                mood = mood,
                tracks = listOf(
                    com.swinefeld.partyplayer.data.SampleTrack(
                        uri = "spotify:track:preview0",
                        id = "preview0",
                        name = "Preview",
                        artist = "Your next artist",
                    ),
                ),
                discoveryCount = 1,
            ),
            event = "session_refill",
        )
    }

    private fun cleanSpoken(text: String, maxWords: Int = 80): String {
        var t = text.trim().trim('"', '\'', '`')
        t = t.replace(Regex("^Announcement:\\s*", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("\\s+"), " ").trim()
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > maxWords) t = words.take(maxWords).joinToString(" ")
        return t
    }

    private fun spokenCount(n: Int): String = when (n) {
        1 -> "one"
        2 -> "two"
        3 -> "three"
        4 -> "four"
        5 -> "five"
        6 -> "six"
        7 -> "seven"
        8 -> "eight"
        9 -> "nine"
        10 -> "ten"
        else -> n.toString()
    }

    private fun moodLabel(mood: String): String = when (mood) {
        "party" -> "party energy"
        "chill" -> "chill vibes"
        "country" -> "country feel"
        "heavy" -> "heavy heat"
        "rap" -> "hip-hop heat"
        "kids" -> "family-friendly energy"
        else -> "mixed energy"
    }

    private fun <T> pick(list: List<T>, salt: Int): T {
        if (list.isEmpty()) error("empty phrase bank")
        return list[abs(salt) % list.size]
    }

    private fun String.capitalizeWord(): String =
        if (isEmpty()) this else replaceFirstChar { it.uppercaseChar() }

    private val INTROS_START = listOf(
        "The booth is awake. Let the first record speak.",
        "Welcome back. The soundtrack starts here.",
        "First selection is ready. We begin on purpose.",
        "A fresh session, a clean slate, and one fine opening note.",
        "Tonight's soundtrack is officially in motion.",
        "Lights up, volume up, here we go.",
        "Consider this the official start of the good part.",
        "From this moment on, the room has a soundtrack.",
    )

    private val INTROS_REFILL = listOf(
        "The next run is ready, with {Count} songs in line.",
        "The queue found its second wind. Back to the music.",
        "Fresh selections are loaded. The handoff starts now.",
        "A new batch has landed, right on cue.",
        "Queue restored. Momentum may resume.",
        "Round two — the queue came back with reinforcements.",
        "Reloaded and ready — the next run starts now.",
        "Fresh batch, hot from the booth.",
        "The booth just restocked the shelves with fresh tracks.",
        "Another handful of songs just joined the party.",
    )

    private val DESCRIPTIONS = listOf(
        "{Count} fresh tracks — a {lane} run through {mood}, starting with {artist}.",
        "I lined up {count} tracks — a {lane} stretch of {mood}, starting with {artist}.",
        "{Count} songs on deck with a {lane} feel, leaning {mood}, starting with {artist}.",
        "This stretch is a {lane} ride through {mood}, starting with {artist}.",
        "Expect a {lane} feel, leaning {mood}, starting with {artist}.",
    )

    private val DISCOVERY = listOf(
        "I slipped in a discovery outside the usual playlists.",
        "One of these came from outside the library — keep your ears open.",
        "There's a fresh find mixed into this set.",
    )

    private val OUTROS = listOf(
        "Enjoy.",
        "Here we go.",
        "Let's ride.",
        "Turn it up.",
        "Back to the music.",
        "The floor is yours.",
        "Don't go anywhere.",
        "Press play and stay with it.",
    )
}
