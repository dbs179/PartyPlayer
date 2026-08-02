package com.swinefeld.partyplayer.queue.genres

/**
 * Genre-lane flow for Random / Never-Ending sets.
 * Port of PartyQueue `src/genre-flow.js`.
 */
data class FlowState(
    val lane: String,
    val previousLane: String? = null,
    var bridgeLeft: Int = 0,
    var lastBuckets: Set<String>? = null,
)

object GenreFlow {

    val BUCKET_NEIGHBORS: Map<String, List<String>> = mapOf(
        "rock" to listOf("metal", "punk", "pop", "folk", "blues", "oldies", "soul"),
        "metal" to listOf("rock", "punk"),
        "punk" to listOf("rock", "metal"),
        "country" to listOf("folk", "oldies", "blues", "pop"),
        "hiphop" to listOf("electronic", "pop", "soul"),
        "electronic" to listOf("pop", "hiphop", "soundtrack"),
        "pop" to listOf("rock", "country", "hiphop", "electronic", "soul", "oldies", "folk"),
        "folk" to listOf("country", "rock", "pop", "oldies", "blues"),
        "soul" to listOf("hiphop", "pop", "jazz", "blues", "oldies"),
        "jazz" to listOf("soul", "blues", "classical", "oldies"),
        "blues" to listOf("rock", "country", "folk", "soul", "jazz", "oldies"),
        "classical" to listOf("jazz", "soundtrack"),
        "soundtrack" to listOf("electronic", "classical", "pop", "kids"),
        "oldies" to listOf("rock", "country", "pop", "folk", "soul", "blues"),
        "kids" to listOf("soundtrack", "pop"),
        "other" to emptyList(),
    )

    private const val LANE_HISTORY_WINDOW = 3
    const val DEFAULT_MIN_PER_LANE = 3

    private val PREFERENCE = listOf(
        "metal", "punk", "hiphop", "country", "electronic", "jazz", "blues",
        "folk", "soul", "rock", "pop", "oldies", "classical", "soundtrack", "kids", "other",
    )

    fun compatibleWith(bucket: String): Set<String> {
        val id = bucket.ifBlank { return GenreBuckets.ALL_IDS }
        if (id == "other") return GenreBuckets.ALL_IDS
        val neighbors = BUCKET_NEIGHBORS[id].orEmpty()
        return setOf(id) + neighbors + "other"
    }

    fun bucketsCompatible(a: Collection<String>, b: Collection<String>): Boolean {
        val left = a.map { it }.filter { it.isNotBlank() }.distinct()
        val right = b.map { it }.filter { it.isNotBlank() }.distinct()
        if (left.isEmpty() || right.isEmpty()) return true
        for (x in left) {
            val ok = compatibleWith(x)
            for (y in right) if (y in ok) return true
        }
        return false
    }

    /** Soft lane membership: artist touches the lane or a neighbor of it. */
    fun fitsLane(artistBuckets: Collection<String>, lane: String?): Boolean {
        if (lane.isNullOrBlank()) return true
        val buckets = artistBuckets.filter { it.isNotBlank() }
        if (buckets.isEmpty()) return true
        return bucketsCompatible(buckets, listOf(lane))
    }

    /**
     * Hard exact-lane membership for Random / Never-Ending / Discover.
     * Artist must carry the lane bucket itself. Neighbors, empty, and other-only
     * do not count when a lane is set.
     */
    fun fitsExactLane(artistBuckets: Collection<String>, lane: String?): Boolean {
        if (lane.isNullOrBlank()) return true
        val buckets = artistBuckets.filter { it.isNotBlank() && it != "other" }
        if (buckets.isEmpty()) return false
        return lane in buckets
    }

    fun fitsNeighbor(artistBuckets: Collection<String>, previousBuckets: Collection<String>?): Boolean {
        if (previousBuckets.isNullOrEmpty()) return true
        return bucketsCompatible(artistBuckets, previousBuckets)
    }

    fun bridgeFitsBoth(artistBuckets: Collection<String>, previousLane: String?, setLane: String?): Boolean {
        if (previousLane.isNullOrBlank() || setLane.isNullOrBlank()) {
            return fitsLane(artistBuckets, setLane ?: previousLane)
        }
        val buckets = artistBuckets.filter { it.isNotBlank() }
        if (buckets.isEmpty()) return true
        return bucketsCompatible(buckets, listOf(previousLane)) &&
            bucketsCompatible(buckets, listOf(setLane))
    }

    fun fitsBridge(artistBuckets: Collection<String>, previousLane: String?, setLane: String?): Boolean {
        if (previousLane.isNullOrBlank()) return fitsLane(artistBuckets, setLane)
        val buckets = artistBuckets.filter { it.isNotBlank() }
        if (buckets.isEmpty()) return true
        return bucketsCompatible(buckets, listOf(previousLane))
    }

    fun isBridging(flowState: FlowState): Boolean {
        val previous = flowState.previousLane
        return flowState.bridgeLeft > 0 &&
            !previous.isNullOrBlank() &&
            previous != flowState.lane
    }

    /** Eligibility for a pick inside an active set (bridge soft, then exact). */
    fun fitsSetPick(artistBuckets: Collection<String>, flowState: FlowState): Boolean {
        return if (isBridging(flowState)) {
            fitsBridge(artistBuckets, flowState.previousLane, flowState.lane)
        } else {
            fitsExactLane(artistBuckets, flowState.lane)
        }
    }

    fun bridgeSlotCount(want: Int): Int {
        val n = want.coerceAtLeast(0)
        if (n <= 1) return 0
        if (n <= 3) return 1
        return 2
    }

    fun dominantBucket(artistBuckets: Collection<String>, enabled: Set<String>? = null): String {
        val buckets = artistBuckets.filter { it.isNotBlank() }.distinct()
        if (buckets.isEmpty()) return "other"
        val ranked = if (enabled != null) {
            buckets.filter { it in enabled }
        } else {
            buckets.filter { it != "other" }
        }
        val pool = ranked.ifEmpty { buckets }
        for (id in PREFERENCE) if (id in pool) return id
        return pool.first()
    }

    fun pickSetLane(
        enabled: Set<String>?,
        previousLane: String?,
        recentLanes: List<String>,
        salt: Int = 0,
        poolCounts: Map<String, Int>? = null,
        minPerLane: Int = DEFAULT_MIN_PER_LANE,
    ): String {
        var pool = (enabled?.takeIf { it.isNotEmpty() }?.toList()
            ?: GenreBuckets.ALL.filter { it.id != "other" }.map { it.id }).distinct()
        if ("kids" in pool && pool.size <= 3) {
            pool = pool.filter { it == "kids" || it == "soundtrack" }
        }
        // Only rotate into lanes the current pool can actually serve.
        if (!poolCounts.isNullOrEmpty()) {
            val viable = pool.filter { (poolCounts[it] ?: 0) >= minPerLane }
            if (viable.isNotEmpty()) pool = viable
        }
        if (pool.isEmpty()) return "rock"
        if (pool.size == 1) return pool[0]

        val recent = linkedSetOf<String>().apply {
            previousLane?.let { add(it) }
            addAll(recentLanes.filter { it.isNotBlank() })
        }
        val fresh = pool.filter { it !in recent }
        val candidates = fresh.ifEmpty { pool.filter { it != previousLane } }
        val list = candidates.ifEmpty { pool }
        val idx = kotlin.math.abs(salt) % list.size
        return list[idx]
    }

    fun genreFlowScore(artistBuckets: Collection<String>, flowState: FlowState?): Int {
        if (flowState == null || flowState.lane.isBlank()) return 0
        val lane = flowState.lane
        val previousLane = flowState.previousLane
        val lastBuckets = flowState.lastBuckets
        val bridging = isBridging(flowState)

        if (bridging) {
            var score = 0
            if (bridgeFitsBoth(artistBuckets, previousLane, lane)) score += 40
            else if (fitsBridge(artistBuckets, previousLane, lane)) score += 25
            else return 0
            if (!lastBuckets.isNullOrEmpty() && fitsNeighbor(artistBuckets, lastBuckets)) {
                score += 20
            }
            return score
        }

        if (!fitsExactLane(artistBuckets, lane)) return 0
        var score = 60
        if (!lastBuckets.isNullOrEmpty() && fitsNeighbor(artistBuckets, lastBuckets)) {
            score += 20
        }
        return score
    }

    fun labelFor(lane: String?): String {
        if (lane.isNullOrBlank()) return "—"
        return GenreBuckets.ALL.firstOrNull { it.id == lane }?.label ?: lane
    }
}
