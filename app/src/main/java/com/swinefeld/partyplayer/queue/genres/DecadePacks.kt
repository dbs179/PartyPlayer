package com.swinefeld.partyplayer.queue.genres

import com.swinefeld.partyplayer.queue.PlaylistPool
import com.swinefeld.partyplayer.queue.PoolTrack

/**
 * Era packs for Random / Never-Ending.
 * Port of PartyQueue `src/moods.js` MOOD_PACKS.
 */
data class DecadePack(
    val id: String,
    val label: String,
    val years: IntRange,
    val lastfmTags: List<String>,
)

object DecadePacks {
    val ALL: List<DecadePack> = listOf(
        DecadePack("60s", "60's", 1960..1969, listOf("60s", "1960s")),
        DecadePack("70s", "70's", 1970..1979, listOf("70s", "1970s")),
        DecadePack("80s", "80's", 1980..1989, listOf("80s", "1980s")),
        DecadePack("90s", "90's", 1990..1999, listOf("90s", "1990s")),
        DecadePack("2000s", "2000's", 2000..2009, listOf("2000s", "00s")),
        DecadePack("2010s", "2010's", 2010..2019, listOf("2010s", "10s")),
        DecadePack("2020s", "2020's", 2020..2029, listOf("2020s")),
    )

    val ALL_IDS: Set<String> = ALL.map { it.id }.toSet()

    fun pack(id: String?): DecadePack? {
        val key = id?.trim()?.lowercase().orEmpty()
        return ALL.firstOrNull { it.id == key }
    }

    fun labelFor(id: String?): String? = pack(id)?.label

    fun parseYear(releaseDate: String?): Int? {
        val raw = releaseDate?.trim().orEmpty()
        if (raw.length < 4) return null
        return raw.take(4).toIntOrNull()?.takeIf { it in 1900..2100 }
    }

    fun trackFits(track: PoolTrack, pack: DecadePack?): Boolean {
        if (pack == null) return true
        val y = track.year ?: return false
        return y in pack.years
    }

    fun yearFits(year: Int?, pack: DecadePack?): Boolean {
        if (pack == null) return true
        val y = year ?: return true
        return y in pack.years
    }

    fun filterPools(
        pools: List<PlaylistPool>,
        decadeId: String?,
        filterExplicit: Boolean,
    ): List<PlaylistPool> {
        val pack = pack(decadeId)
        if (pack == null && !filterExplicit) return pools
        return pools.mapNotNull { pl ->
            val tracks = pl.tracks.filter { t ->
                if (filterExplicit && t.explicit) return@filter false
                trackFits(t, pack)
            }
            if (tracks.isEmpty()) null else pl.copy(tracks = tracks)
        }
    }

    fun searchYearQuery(pack: DecadePack): String =
        "year:${pack.years.first}-${pack.years.last}"
}
