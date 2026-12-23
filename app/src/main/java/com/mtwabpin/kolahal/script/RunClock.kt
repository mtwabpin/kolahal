// LAST_UPDATED: [2026-12-23 Wed 19:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * The clock that a run's limits are counted on, in milliseconds. It only goes forward, at one pace, and
 * stands still while the phone sleeps.
 * - The time of day jumps: the network corrects it, or you set it. A limit counted on that would end a run
 *   at once, or never.
 * - A run that the phone's sleep interrupts has done nothing meanwhile, so that time isn't its own.
 *
 * It says nothing about the time of day. What a plugin or a person reads, and what is stored, uses
 * [System.currentTimeMillis].
 */
internal object RunClock {
    fun now(): Long = System.nanoTime() / 1_000_000
}
