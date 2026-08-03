package com.swinefeld.partyplayer.queue

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Prevents overlapping Random / Never-Ending / skip top-ups from stacking
 * two sets into the queue (e.g. Add 5 + Never-Ending both seeing an empty queue).
 */
object RefillGate {
    private val busy = AtomicBoolean(false)
    private val cooldownUntilMs = AtomicLong(0L)

    /** Try to begin a refill. False = another refill is in flight or cooling down. */
    fun tryBegin(cooldownMs: Long = DEFAULT_COOLDOWN_MS): Boolean {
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
