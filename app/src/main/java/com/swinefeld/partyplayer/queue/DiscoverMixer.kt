package com.swinefeld.partyplayer.queue

import com.swinefeld.partyplayer.queue.genres.GenreBuckets

data class DiscoveryPlan(
    val playlistWant: Int,
    val similarWant: Int,
    val totalTarget: Int,
)

data class MixItem(
    val uri: String,
    val artist: String = "",
    val discovered: Boolean = false,
)

/**
 * Discovery batch planning + interleave. Port of PartyQueue `sampler.js`
 * `discoveryPlan` / `mixPlaylistAndDiscovery`.
 */
object DiscoverMixer {

    /**
     * Carve Discover slots out of [count] (never grow the batch).
     * Matches PartyQueue `sampler.discoveryPlan`: keep at least half from playlists.
     */
    fun discoveryPlan(count: Int, similarCount: Int): DiscoveryPlan {
        val totalTarget = count.coerceAtLeast(0)
        val discCap = similarCount.coerceIn(0, 50)
        if (discCap == 0 || totalTarget < 2) {
            return DiscoveryPlan(totalTarget, 0, totalTarget)
        }
        val similarWant = minOf(discCap, totalTarget / 2)
        return DiscoveryPlan(totalTarget - similarWant, similarWant, totalTarget)
    }

    /**
     * Mix discovery into playlist picks. Always leads with a playlist track when
     * any exist. Avoids adjacent discoveries when possible; soft-avoids same artist.
     */
    fun mixPlaylistAndDiscovery(
        playlistItems: List<MixItem>,
        discoveryItems: List<MixItem>,
    ): List<MixItem> {
        val base = playlistItems.toList()
        val extra = discoveryItems.toList()
        if (extra.isEmpty()) return base
        if (base.isEmpty()) return extra

        val gapCount = base.size
        val gaps = Array(gapCount) { ArrayList<MixItem>() }

        var i = 0
        while (i < extra.size && i < gapCount) {
            gaps[i].add(extra[i])
            i++
        }
        while (i < extra.size) {
            gaps[i % gapCount].add(extra[i])
            i++
        }

        val out = ArrayList<MixItem>(base.size + extra.size)
        for (g in base.indices) {
            out.add(base[g])
            out.addAll(gaps[g])
        }
        val mixed = avoidAdjacentSameArtist(out)
        if (mixed.firstOrNull()?.discovered == true) {
            val swapAt = mixed.indexOfFirst { !it.discovered }.takeIf { it > 0 } ?: -1
            if (swapAt > 0) {
                val tmp = mixed[0]
                mixed[0] = mixed[swapAt]
                mixed[swapAt] = tmp
            }
        }
        return mixed
    }

    private fun avoidAdjacentSameArtist(items: List<MixItem>): MutableList<MixItem> {
        val out = items.toMutableList()
        for (i in 0 until out.lastIndex) {
            val a = GenreBuckets.primaryArtist(out[i].artist)
            val b = GenreBuckets.primaryArtist(out[i + 1].artist)
            if (a.isEmpty() || a != b) continue
            val swapAt = (i + 2 until out.size).firstOrNull { j ->
                val cand = GenreBuckets.primaryArtist(out[j].artist)
                cand != a &&
                    (j + 1 >= out.size || GenreBuckets.primaryArtist(out[j + 1].artist) != a) &&
                    (j == 0 || GenreBuckets.primaryArtist(out[j - 1].artist) != cand)
            } ?: continue
            val tmp = out[i + 1]
            out[i + 1] = out[swapAt]
            out[swapAt] = tmp
        }
        return out
    }
}
