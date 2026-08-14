package com.swinefeld.partyplayer.queue

import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreBuckets

data class RotationChange(
    val moodChanged: Boolean = false,
    val decadeChanged: Boolean = false,
) {
    val changed: Boolean get() = moodChanged || decadeChanged
}

/**
 * Random Mood / Random Decade between Never-Ending sets.
 * Port of PartyQueue `autofill.rotateSelectionIfDue`.
 */
object RotationEngine {

    @Volatile private var setsSinceMood = 0
    @Volatile private var setsSinceDecade = 0

    @Volatile var lastChange: RotationChange = RotationChange()
        private set

    fun consumeLastChange(): RotationChange {
        val last = lastChange
        lastChange = RotationChange()
        return last
    }

    /**
     * Maybe rotate mood / decade before the next Never-Ending set.
     * [poolSize] is unique tracks for a candidate mix; used for a one-time re-roll.
     */
    suspend fun rotateIfDue(
        settings: QueueSettings,
        poolSize: suspend (genres: Set<String>?, decadeId: String?) -> Int,
    ): RotationChange {
        if (settings.kidsLock.value) {
            lastChange = RotationChange()
            return lastChange
        }
        val moodOn = settings.randomMoodEnabled.value
        val decadeOn = settings.randomDecadeEnabled.value
        if (!moodOn) setsSinceMood = 0
        if (!decadeOn) setsSinceDecade = 0
        if (!moodOn && !decadeOn) {
            lastChange = RotationChange()
            return lastChange
        }

        val moodPool = settings.randomMoodPool.filter { it in GenreBuckets.MOOD_PRESETS && it != "all" }
        val decadePool = settings.randomDecadePool.filter { it in DecadePacks.ALL_IDS }

        fun pick(pool: List<String>, current: String?): String? {
            val options = pool.filter { it != current }
            if (options.isEmpty()) return null
            return options.random()
        }

        val currentMood = GenreBuckets.moodForSelection(settings.enabledGenres.value)
        val currentDecade = settings.decade.value

        var nextMood: String? = null
        var nextDecade: String? = null
        if (moodOn && moodPool.size >= 2 && setsSinceMood + 1 >= settings.randomMoodEverySets) {
            nextMood = pick(moodPool, currentMood.takeIf { it != "custom" && it != "all" })
        }
        if (decadeOn && decadePool.size >= 2 && setsSinceDecade + 1 >= settings.randomDecadeEverySets) {
            nextDecade = pick(decadePool, currentDecade)
        }

        if (nextMood == null && nextDecade == null) {
            if (moodOn) setsSinceMood += 1
            if (decadeOn) setsSinceDecade += 1
            lastChange = RotationChange()
            return lastChange
        }

        try {
            val candGenres = if (nextMood != null) GenreBuckets.MOOD_PRESETS[nextMood] else settings.enabledGenres.value
            val candDecade = nextDecade ?: currentDecade
            val size = poolSize(candGenres, candDecade)
            if (size < settings.setSize) {
                if (nextMood != null) nextMood = pick(moodPool, currentMood.takeIf { it != "custom" && it != "all" })
                if (nextDecade != null) nextDecade = pick(decadePool, currentDecade)
            }
        } catch (_: Exception) {
            /* pool probe is best-effort */
        }

        if (nextMood != null) {
            settings.applyMoodPreset(nextMood)
            setsSinceMood = 0
        } else if (moodOn) {
            setsSinceMood += 1
        }
        if (nextDecade != null) {
            settings.setDecade(nextDecade)
            setsSinceDecade = 0
        } else if (decadeOn) {
            setsSinceDecade += 1
        }

        lastChange = RotationChange(
            moodChanged = nextMood != null,
            decadeChanged = nextDecade != null,
        )
        return lastChange
    }

    fun resetCounters() {
        setsSinceMood = 0
        setsSinceDecade = 0
        lastChange = RotationChange()
    }
}
