// LAST_UPDATED: [2026-12-09 Wed 02:39]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

/**
 * When the 2FA screen shows codes, as a value that each event turns into the next one. Times are
 * `SystemClock.elapsedRealtime()`, which keeps counting while the phone sleeps and doesn't move when
 * the clock is set.
 * - It is locked when the screen opens, and [unlock] opens it after the screen lock was confirmed.
 * - It locks again after more than [AWAY_MS] away (stopped): the screen locks it then ([locksIn],
 *   [at]), and checks again when it comes back ([start]). It locks at once when the phone's screen
 *   turns off.
 *
 * When it turns locked, the screen wipes the vault key ([TotpVault.lock]) and hides the codes.
 */
class TotpLock private constructor(
    /** Whether the codes may show. */
    val unlocked: Boolean,
    /** When the screen was stopped while unlocked, or null while it shows. */
    private val stoppedAt: Long?,
) {
    /** Locked, as when the screen opens. */
    constructor() : this(false, null)

    val locked get() = !unlocked

    /** The screen lock was confirmed: the codes show. */
    fun unlock() = TotpLock(true, null)

    /**
     * The accounts opened at [now], after the screen lock was confirmed. Opening takes a moment, and
     * the user may leave or the phone's screen may turn off meanwhile:
     * - [started] (the window is in front, Activity.onStart has run and onStop hasn't): unlocked.
     * - Not [started]: unlocked and stopped at [now], so the minute away counts from then.
     * - Not [screenOn]: locked at once, as [screenOff].
     */
    fun opened(now: Long, started: Boolean, screenOn: Boolean) = when {
        !screenOn -> TotpLock()
        !started -> unlock().stop(now)
        else -> unlock()
    }

    /** The screen went away (Activity.onStop) at [now]. A second stop keeps the first one's time. */
    fun stop(now: Long) = if (unlocked && stoppedAt == null) TotpLock(true, now) else this

    /** The screen shows again (Activity.onStart) at [now]: locked when it was away for more than [AWAY_MS]. */
    fun start(now: Long) = when {
        stoppedAt == null -> this
        now - stoppedAt > AWAY_MS -> TotpLock()
        else -> TotpLock(true, null)
    }

    /**
     * How long from [now] until the time away runs out and [at] locks, in milliseconds; 0 when it
     * has. Null when no time runs: it is locked, or it shows.
     */
    fun locksIn(now: Long): Long? {
        val stopped = stoppedAt ?: return null
        return if (unlocked) (stopped + AWAY_MS + 1 - now).coerceAtLeast(0) else null
    }

    /** At [now], while away: locked when it was away for more than [AWAY_MS], else as it is. */
    fun at(now: Long) = if (stoppedAt != null && now - stoppedAt > AWAY_MS) TotpLock() else this

    /** The phone's screen turned off: locked at once. */
    fun screenOff() = TotpLock()

    override fun equals(other: Any?) = other is TotpLock && unlocked == other.unlocked && stoppedAt == other.stoppedAt

    override fun hashCode() = 31 * unlocked.hashCode() + (stoppedAt?.hashCode() ?: 0)

    override fun toString() = if (unlocked) "TotpLock(unlocked, stoppedAt=$stoppedAt)" else "TotpLock(locked)"

    companion object {
        /** How long the screen may be away and still show codes when it comes back: the one limit, for [start] and [locksIn]. */
        const val AWAY_MS = 60_000L
    }
}
