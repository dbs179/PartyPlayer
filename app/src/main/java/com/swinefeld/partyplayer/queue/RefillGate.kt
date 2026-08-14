package com.swinefeld.partyplayer.queue

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Prevents overlapping Random / Never-Ending / skip top-ups from stacking
 * two sets into the queue (e.g. Add 5 + Never-Ending both seeing an empty queue).
 *
 * Also supports a clear-queue pause so Never-Ending cannot refill while
 * [MainViewModel.clearQueue] is draining the Spotify queue by skipping.
 */
object RefillGate {
    private val busy = AtomicBoolean(false)
    private val cooldownUntilMs = AtomicLong(0L)
    private val clearPause = AtomicInteger(0)

    /** Hold while clearing the queue — blocks new refills until [endClearPause]. */
    fun beginClearPause() {
        clearPause.incrementAndGet()
    }

    fun endClearPause() {
        clearPause.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    fun isClearPaused(): Boolean = clearPause.get() > 0

    /** True while a Random / Never-Ending / top-up add is in flight. */
    fun isBusy(): Boolean = busy.get()

    /** Try to begin a refill. False = clear pause, another refill in flight, or cooling down. */
    fun tryBegin(cooldownMs: Long = DEFAULT_COOLDOWN_MS): Boolean {
        if (isClearPaused()) return false
        val now = System.currentTimeMillis()
        if (now < cooldownUntilMs.get()) return false
        if (!busy.compareAndSet(false, true)) return false
        cooldownUntilMs.set(now + cooldownMs)
        return true
    }

    fun end() {
        busy.set(false)
    }

    const val DEFAULT_COOLDOWN_MS = 20_000L
}
