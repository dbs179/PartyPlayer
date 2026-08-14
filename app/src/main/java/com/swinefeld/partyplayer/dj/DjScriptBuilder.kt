package com.swinefeld.partyplayer.dj

import com.swinefeld.partyplayer.data.SampleBatch
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import kotlin.math.abs

/**
 * Set-boundary script builder (Intro + description + Outro).
 * Subset of PartyQueue `dj-voice.js` / `dj-phrase-bank.js` template path.
 */
object DjScriptBuilder {

    private var variant = 0

    fun buildSetScript(
        batch: SampleBatch,
        event: String = "session_refill",
        settings: QueueSettings? = null,
        memory: DjPhraseMemory? = null,
    ): String {
        val maxWords = settings?.djAnnounceMaxWords?.value ?: 55
        val djName = settings?.djName?.value?.takeIf { it.isNotBlank() } ?: "Party DJ"
        val catchphrase = settings?.djCatchphrase?.value.orEmpty()
        val banPhrases = parseBanList(settings?.djBanList?.value.orEmpty())
        val pronunciations = parsePronunciations(settings?.djPronunciations?.value.orEmpty())
        var best = ""
        repeat(12) { attempt ->
            var script = compose(batch, event, djName, catchphrase, maxWords, variant + attempt)
            script = applyPronunciations(script, pronunciations)
            if (containsBanned(script, banPhrases)) return@repeat
            if (memory == null || !memory.isRecent(script)) {
                best = script
                variant += attempt + 1
                memory?.remember(script)
                return script
            }
            best = script
        }
        // Last resort: strip banned substrings so we always have something to say.
        best = stripBanned(applyPronunciations(best.ifBlank {
            compose(batch, event, djName, catchphrase, maxWords, variant)
        }, pronunciations), banPhrases)
        variant += 12
        memory?.remember(best)
        return best
    }

    fun previewScript(
        lane: String?,
        mood: String,
        decade: String? = null,
        count: Int = 7,
        settings: QueueSettings? = null,
    ): String {
        return buildSetScript(
            SampleBatch(
                uris = List(count) { "spotify:track:preview$it" },
                lane = lane,
                mood = mood,
                decade = decade,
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
            settings = settings,
        )
    }

    private fun compose(
        batch: SampleBatch,
        event: String,
        djName: String,
        catchphrase: String,
        maxWords: Int,
        saltBase: Int,
    ): String {
        val n = batch.uris.size.coerceAtLeast(1)
        val howMany = spokenCount(n)
        val firstArtist = batch.tracks.firstOrNull()?.artist
            ?.split(",")?.firstOrNull()?.trim().orEmpty()
        val laneLabel = GenreFlow.labelFor(batch.lane).takeIf { it != "—" } ?: "mixed"
        val moodLabel = moodLabel(batch.mood)
        val decadeLabel = DecadePacks.labelFor(batch.decade) ?: "the catalog"
        val salt = abs(saltBase + n + firstArtist.length) % 97
        val nameIntro = event == "session_start" || salt % 4 == 0

        val intro = pick(
            if (event == "session_start") INTROS_START else INTROS_REFILL,
            salt + 19,
        ).replace("{Count}", howMany)
            .replace("{Name}", djName)
        val named = if (nameIntro) {
            pick(NAME_INTROS, salt + 3).replace("{Name}", djName) + " " + intro
        } else intro
        val middle = when {
            !batch.showcaseArtist.isNullOrBlank() -> pick(SHOWCASE, salt + 29)
                .replace("{Count}", howMany.capitalizeWord())
                .replace("{count}", howMany)
                .replace("{artist}", batch.showcaseArtist!!)
                .replace("{decade}", decadeLabel)
                .replace("{mood}", moodLabel)
            batch.rotated -> pick(ROTATION, salt + 29)
                .replace("{Count}", howMany.capitalizeWord())
                .replace("{count}", howMany)
                .replace("{lane}", laneLabel)
                .replace("{mood}", moodLabel)
                .replace("{decade}", decadeLabel)
                .replace("{artist}", if (firstArtist.isNotBlank()) firstArtist else "a strong opener")
            else -> pick(DESCRIPTIONS, salt + 29)
                .replace("{Count}", howMany.capitalizeWord())
                .replace("{count}", howMany)
                .replace("{lane}", laneLabel)
                .replace("{mood}", moodLabel)
                .replace("{decade}", decadeLabel)
                .replace("{artist}", if (firstArtist.isNotBlank()) firstArtist else "a strong opener")
        }
        val discover = if (batch.discoveryCount > 0) pick(DISCOVERY, salt + 1) else ""
        val catch = if (catchphrase.isNotBlank() && salt % 3 == 0) catchphrase else ""
        val outro = pick(OUTROS, salt + 23)

        return listOf(named, middle, discover, catch, outro)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { cleanSpoken(it, maxWords) }
    }

    fun parseBanList(raw: String): List<String> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .distinct()
            .toList()

    fun parsePronunciations(raw: String): List<Pair<String, String>> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && "=" in it }
            .mapNotNull { line ->
                val parts = line.split("=", limit = 2)
                if (parts.size != 2) return@mapNotNull null
                val written = parts[0].trim()
                val spoken = parts[1].trim()
                if (written.isEmpty() || spoken.isEmpty()) null else written to spoken
            }
            .sortedByDescending { it.first.length }
            .toList()

    fun applyPronunciations(script: String, map: List<Pair<String, String>>): String {
        var out = script
        for ((written, spoken) in map) {
            out = out.replace(written, spoken, ignoreCase = true)
        }
        return out
    }

    fun containsBanned(script: String, bans: List<String>): Boolean {
        if (bans.isEmpty()) return false
        val lower = script.lowercase()
        return bans.any { it.lowercase() in lower }
    }

    fun stripBanned(script: String, bans: List<String>): String {
        var out = script
        for (ban in bans.sortedByDescending { it.length }) {
            out = out.replace(ban, "", ignoreCase = true)
        }
        return out.replace(Regex("\\s+"), " ").trim()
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

    private val NAME_INTROS = listOf(
        "{Name} here.",
        "This is {Name}.",
        "{Name} in the booth.",
        "{Name} on the mic.",
        "{Name} checking in.",
        "From the booth, {Name}.",
    )

    private val INTROS_START = listOf(
        "The booth is awake. Let the first record speak.",
        "Welcome back. The soundtrack starts here.",
        "First selection is ready. We begin on purpose.",
        "A fresh session, a clean slate, and one fine opening note.",
        "Tonight's soundtrack is officially in motion.",
        "Lights up, volume up, here we go.",
        "Consider this the official start of the good part.",
        "From this moment on, the room has a soundtrack.",
        "Headphones on. The first set is locked.",
        "We are live. The opening track is waiting.",
        "The queue has a pulse. Time to press play.",
        "Sound check complete. The night may now introduce itself.",
        "No warm-up speech required. The music has arrived.",
        "Fresh queue, open ears, first track.",
        "The speakers have the floor. We are underway.",
        "A good evening begins with a confident first song.",
        "The silence had a good run. Now for the soundtrack.",
        "Warm speakers, cold drinks, first song. Let's go.",
        "Chapter one of tonight's soundtrack starts right now.",
        "The booth took one deep breath. Now, music.",
        "Every great night starts with one good song. Here is ours.",
        "The night just clocked in, and it brought records.",
        "Stand by for quality noise.",
        "Fresh sound, incoming.",
        "All signs point to the next track.",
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
        "New set incoming. Stay with it.",
        "The next stretch is stacked and ready.",
        "The pause is over. This queue has somewhere to go.",
        "More music is lined up, and the path ahead looks lively.",
        "The booth has fresh instructions. Play continues.",
        "New songs, same signal. We continue.",
        "The next stretch begins with a clean cue.",
        "Fresh fuel for the soundtrack. Onward.",
        "Just topped off the tank. Plenty of road left tonight.",
        "New arrivals in the queue, all cleared for takeoff.",
        "The music never left — it just brought friends.",
        "Back with a fresh armful of records.",
        "That refill came with extra momentum.",
        "The next stretch of songs just checked in.",
        "The queue just gained a new horizon.",
        "Refill confirmed. Let the speakers pick up the story.",
    )

    private val DESCRIPTIONS = listOf(
        "{Count} fresh tracks — a {lane} run through {mood} from {decade}, starting with {artist}.",
        "I lined up {count} tracks — a {lane} stretch of {mood} in {decade}, starting with {artist}.",
        "{Count} songs on deck with a {lane} feel, leaning {mood}, {decade} in the mix, starting with {artist}.",
        "This stretch is a {lane} ride through {mood} and {decade}, starting with {artist}.",
        "Expect a {lane} feel, leaning {mood}, pulled from {decade}, starting with {artist}.",
        "A {decade} {lane} set with {mood}, opening on {artist}.",
        "{Count} songs: {lane}, {mood}, {decade}, led by {artist}.",
        "Coming up: {count} with a {lane} spine, {mood} around the edges, {decade} in the room, led by {artist}.",
        "Next is a {lane} pocket of {mood} from {decade}, and {artist} opens the door.",
        "I stacked {count} for a {decade} {lane} run — {mood} first, {artist} on the lead.",
        "The next {count} lean {lane} and {mood}, drawn from {decade}, starting with {artist}.",
        "Think {lane}, feel {mood}, taste {decade} — {artist} starts it.",
        "{Count} in the chute: {mood} energy, {lane} focus, {decade} flavor, {artist} first.",
        "A clean {lane} handoff into {mood} and {decade}, with {artist} up front.",
        "Hold for {artist}, then {count} more of {lane} {mood} from {decade}.",
    )

    private val ROTATION = listOf(
        "The mix just shifted — now it's {mood} and {decade}, a {lane} run starting with {artist}.",
        "New lane change: {decade} {mood}, {lane} up front, starting with {artist}.",
        "We rotated the board. Next up is {mood} from {decade}, {lane} energy, starting with {artist}.",
        "Fresh heading: {decade} with {mood}, a {lane} stretch starting with {artist}.",
        "Dial turn — {mood} and {decade} take the wheel, {lane} in the pocket, {artist} first.",
        "New heading locked: {decade}, {mood}, {lane}, opening on {artist}.",
        "The board flipped to {mood} and {decade}. {artist} leads a {lane} stretch.",
        "Rotation hit — expect {lane} {mood} from {decade}, starting with {artist}.",
    )

    private val SHOWCASE = listOf(
        "Artist spotlight: {count} songs from {artist}.",
        "All {artist} for the next {count} — lean in.",
        "A {artist} run from {decade}, {count} deep.",
        "Showcase time — {Count} tracks, all {artist}.",
        "We're staying with {artist} for this set.",
        "{Count} in a row from {artist}. Enjoy the stretch.",
        "Mini radio for {artist} — {count} songs, no detours.",
        "The booth locked onto {artist} for the next {count}.",
        "One artist, full focus: {artist}, {count} deep.",
        "Spotlight on {artist}. {Count} from the catalog, starting now.",
    )

    private val DISCOVERY = listOf(
        "I slipped in a discovery outside the usual playlists.",
        "One of these came from outside the library — keep your ears open.",
        "There's a fresh find mixed into this set.",
        "A song you may not have in the playlists is riding along.",
        "Watch for a Songs Like pick tucked into this run.",
        "One track wandered in from outside the pool.",
        "A little discovery is woven into the next stretch.",
        "Keep an ear out — something new is in the mix.",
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
        "Let it run.",
        "Stay in it.",
        "Let it roll from here.",
        "The next track has the wheel.",
        "Stay with the rhythm.",
        "Now let the speakers lead.",
        "Onward, one beat at a time.",
        "The groove takes it from here.",
        "The dial is set. Let it play.",
        "Pass the moment to the melody.",
        "The queue knows the way.",
        "Cue the next stretch of sound.",
        "Forward now.",
        "Ears open.",
        "Ride the next one.",
        "Music from here.",
    )
}
