package com.swinefeld.partyplayer.queue.genres

/**
 * Canonical genre buckets + Last.fm tag → bucket mapping.
 * Port of PartyQueue `src/genres.js` (MAPPING_VERSION = 2).
 */
data class GenreBucket(val id: String, val label: String)

object GenreBuckets {
    const val MAPPING_VERSION = 2
    const val TOP_TAGS = 6
    const val MIN_TAG_COUNT = 10

    val ALL: List<GenreBucket> = listOf(
        GenreBucket("rock", "Rock"),
        GenreBucket("metal", "Metal"),
        GenreBucket("country", "Country"),
        GenreBucket("hiphop", "Hip-Hop/Rap"),
        GenreBucket("electronic", "Electronic"),
        GenreBucket("pop", "Pop"),
        GenreBucket("folk", "Folk"),
        GenreBucket("punk", "Punk"),
        GenreBucket("soul", "Soul/R&B/Funk"),
        GenreBucket("jazz", "Jazz"),
        GenreBucket("blues", "Blues"),
        GenreBucket("classical", "Classical"),
        GenreBucket("soundtrack", "Soundtrack/Score"),
        GenreBucket("oldies", "Oldies"),
        GenreBucket("kids", "Kids"),
        GenreBucket("other", "Other"),
    )

    val ALL_IDS: Set<String> = ALL.map { it.id }.toSet()

    /** One-tap mood mixes. `null` value = every bucket (All). */
    val MOOD_PRESETS: LinkedHashMap<String, Set<String>?> = linkedMapOf(
        "all" to null,
        "party" to setOf(
            "rock", "metal", "country", "hiphop", "electronic",
            "pop", "punk", "soul", "folk",
        ),
        "chill" to setOf(
            "folk", "soul", "jazz", "blues", "pop", "electronic", "oldies", "other",
        ),
        "country" to setOf("country", "folk"),
        "heavy" to setOf("rock", "metal"),
        "rap" to setOf("hiphop"),
        "kids" to setOf("kids", "soundtrack"),
    )

    val MOOD_LABELS: Map<String, String> = mapOf(
        "all" to "All",
        "party" to "Party",
        "chill" to "Chill",
        "country" to "Country",
        "heavy" to "Heavy",
        "rap" to "Rap",
        "kids" to "Kids",
    )

    fun normName(name: String?): String = (name ?: "").trim().lowercase()

    fun primaryArtist(artist: String?): String {
        val raw = (artist ?: "").trim()
        if (raw.isEmpty()) return ""
        return raw.split(",").first().trim().lowercase()
    }

    fun tagToBuckets(tag: String): List<String> {
        val t = " ${tag.lowercase()} "
        val out = ArrayList<String>()
        fun has(re: Regex) = re.containsMatchIn(t)

        if (has(Regex("metal|metalcore|deathcore|djent|grindcore|thrash|groove metal"))) out.add("metal")
        if (has(Regex("punk|emo|hardcore|screamo|pop punk"))) out.add("punk")
        if (has(Regex("country|outlaw|red dirt|americana|honky|nashville"))) out.add("country")
        if (has(Regex("hip.?hop|\\brap\\b|trap|hyphy|drill|grime|crunk|gangsta"))) out.add("hiphop")
        if (has(Regex("edm|dubstep|electro|house|techno|trance|\\bdnb\\b|drum and bass|electronic|\\bdance\\b|synthwave"))) {
            out.add("electronic")
        }
        if (has(Regex("folk|singer-songwriter|acoustic|indie folk|bluegrass"))) out.add("folk")
        if (has(Regex("rock|grunge|alternative|post-grunge|hard rock|classic rock|indie rock|punk rock"))) {
            out.add("rock")
        }
        if (has(Regex("\\bpop\\b|synthpop|electropop|dance pop|power pop"))) out.add("pop")
        if (has(Regex("soul|funk|disco|motown|rhythm and blues|\\brnb\\b|r&b|neo-soul|new jack swing"))) {
            out.add("soul")
        }
        if (has(Regex("jazz|swing|big band|bebop|ragtime|dixieland"))) out.add("jazz")
        if (has(Regex("blues|delta blues|chicago blues"))) out.add("blues")
        if (has(Regex("classical|orchestral|orchestra|opera|symphony|baroque|romantic era|chamber music|choral"))) {
            out.add("classical")
        }
        if (has(Regex("soundtrack|film score|\\bscore\\b|\\bost\\b|film music|movie|composer|musical|cinematic"))) {
            out.add("soundtrack")
        }
        if (has(Regex("oldies|doo.?wop|\\b50s\\b|1950s|\\b60s\\b|rock and roll|rock 'n' roll|rockabilly"))) {
            out.add("oldies")
        }
        if (has(Regex("\\bkids\\b|children|childrens|nursery|disney|cartoon|\\bbaby\\b|lullab|toddler"))) {
            out.add("kids")
        }

        return out.filter { it in ALL_IDS }
    }

    fun tagsToBuckets(tags: List<LastFmTag>): List<String> {
        val buckets = LinkedHashSet<String>()
        for (tag in tags) {
            if (tag.count != null && tag.count < MIN_TAG_COUNT) continue
            buckets.addAll(tagToBuckets(tag.name))
        }
        return buckets.toList()
    }

    /** Active mood name, or "custom" when selection doesn't match a preset. */
    fun moodForSelection(selected: Set<String>?): String {
        if (selected == null || selected.containsAll(ALL_IDS) && selected.size == ALL_IDS.size) {
            return "all"
        }
        for ((name, ids) in MOOD_PRESETS) {
            if (name == "all") continue
            if (ids != null && selected == ids) return name
        }
        return "custom"
    }
}

data class LastFmTag(val name: String, val count: Int?)
