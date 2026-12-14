// LAST_UPDATED: [2026-12-14 Mon 14:31]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * Home's coming and going, as the log sees it:
 * - whether the log's page is read now ([reading]);
 * - which script lines arrived while you were away ([seenUpTo], [unreadUntil]);
 * - `log.fresh`'s clean screen after some time away, and `log.fresh-on-lock`'s after a lock.
 *
 * The view model holds one as `session`, and calls it from MainActivity's onStart, onStop, onPause
 * and onResume, and when it sees the phone locked ([onLocked]). It reaches the log through [Host].
 * [io] is where the log is read, and [clock] tells the time.
 *
 * A clean screen is applied before home can be seen again: at the lock, while the keyguard hides home,
 * or else at onStart, before the window shows. Android may draw and show home's window between onStart and
 * onResume (as a gesture or an animation brings home in): a clean screen applied there is seen taking the lines
 * away.
 */
class HomeSession(
    private val host: Host,
    private val io: CoroutineContext = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** What the session needs from the view model. */
    interface Host {
        /** The newest line on the log's page, or null when none is loaded ([LogPager.newest]). */
        val newest: Long?

        /** The newest line seen, kept across restarts ([com.mtwabpin.kolahal.data.LogRepository.seenUpTo]). */
        var storedSeenUpTo: Long

        /** `log.fresh`: the minutes away after which home starts clean. 0 is off. */
        val freshMinutes: Long

        /** `log.fresh-on-lock`: home also starts clean after the phone was locked ([onLocked]). */
        val freshOnLock: Boolean

        /**
         * Takes the lines up to [seen] off the screen at once, before [hideScreen] hides them in the
         * log ([LogPager.dropUpTo]). It is called on the main thread, from [onLocked], [onStarted] or [onResume].
         */
        fun dropScreen(seen: Long)

        /** Hides the lines up to [seen] from the screen. It is called on [io]. */
        fun hideScreen(seen: Long)

        /** The marks (seen up to, unread until) the rows were last built with, or null before the first build ([LogPager.rowsMarks]). */
        val rowsMarks: Pair<Long, Long>?

        /** The newest line's id in the log. It is called on [io]. */
        fun maxId(): Long
        fun requestReload()
    }

    /**
     * True while home is shown: from [onResume] (once a clean screen is applied) to MainActivity's onStop.
     * The log page is read again, and a `/` search runs, only during this time.
     */
    val reading = MutableStateFlow(true)

    /** True when coming back after a stop. Then the single read of the page on return doesn't wait. */
    @Volatile
    var back = false

    /** True from MainActivity's onStart to its onStop. */
    @Volatile
    private var activityStarted = true

    /** Script lines in (seenUpTo, unreadUntil] arrived while the user was away. Later ones were seen live. */
    @Volatile
    var seenUpTo = Long.MAX_VALUE
        private set

    /** The newest line when home was shown again. See [seenUpTo]. */
    @Volatile
    var unreadUntil = Long.MAX_VALUE
        private set

    @Volatile
    private var pausedAt = 0L

    /** The phone was seen locked since home was paused ([onLocked]). */
    @Volatile
    private var lockedWhileAway = false

    /** Which time away this is (one per pause), and the one whose clean screen is applied: one time away gets one. */
    private var aways = 0
    private var freshFor = 0

    /** A clean screen's write to the log ([Host.hideScreen]). The page is read again only after it. */
    private var hiding: Job? = null

    /**
     * MainActivity's onStart (true) and onStop (false). While stopped, the log page isn't read. On return,
     * [onResume] starts it again. A clean screen that is due is applied here, before the window shows.
     */
    fun onStarted(on: Boolean, scope: CoroutineScope) {
        activityStarted = on
        if (!on) reading.value = false else freshen(scope)
    }

    fun onPause() {
        // Use the newest line, not the last shown line. After `fresh` nothing shows, and under `log only`
        // the last shown line can be old. The lines before the newest were seen anyway.
        host.newest?.let { host.storedSeenUpTo = it }
        pausedAt = clock()
        aways++
        lockedWhileAway = false
    }

    /**
     * The phone is locked, or was until a moment ago (log.fresh-on-lock): the keyguard is up, or the user
     * just unlocked it. It counts for the time away it is seen in: one seen while home is shown (an unlock
     * told just after the resume it brought) is forgotten at the next pause. While home is hidden
     * (stopped: the keyguard is over it), the clean screen is applied at once, so the unlock shows it clean.
     */
    fun onLocked(scope: CoroutineScope) {
        lockedWhileAway = true
        if (!activityStarted) freshen(scope)
    }

    /**
     * Home is shown again. After some time away (log.fresh), or after a lock since home was paused
     * (log.fresh-on-lock), only lines you had already seen are hidden: script lines that arrived
     * meanwhile stay. Nothing is deleted. A home that was stopped had that done before, at the lock or
     * at onStart ([freshen]); one that was only paused has it done here.
     * Then the page is read, once, after the hide is written. A home that wasn't stopped reads it only
     * if its rows don't have the new marks yet: the first read of the process may already have them.
     */
    fun onResume(scope: CoroutineScope) {
        seenUpTo = host.storedSeenUpTo
        freshen(scope)
        val hide = hiding
        scope.launch {
            hide?.join()
            withContext(io) {
                unreadUntil = runCatching { host.maxId() }.getOrDefault(unreadUntil)
            }
            // On return after a stop, the page is read here, once, after the clean screen is applied.
            when {
                reading.value -> if (host.rowsMarks != (seenUpTo to unreadUntil)) host.requestReload()
                activityStarted -> {
                    back = true; reading.value = true
                }
            }
        }
    }

    /**
     * Applies a clean screen if this time away has earned one and hasn't had it yet. The lines leave the
     * screen before this returns, so no frame after it shows them; the hide is written in [scope].
     */
    private fun freshen(scope: CoroutineScope) {
        if (pausedAt == 0L || freshFor == aways) return
        val seen = host.storedSeenUpTo
        if (seen == Long.MAX_VALUE) return
        val freshMin = host.freshMinutes
        val timeUp = freshMin > 0 && clock() - pausedAt >= freshMin * 60_000L
        val locked = host.freshOnLock && lockedWhileAway
        if (!timeUp && !locked) return
        freshFor = aways
        seenUpTo = seen
        host.dropScreen(seen)
        hiding = scope.launch { withContext(io) { runCatching { host.hideScreen(seen) } } }
    }

    companion object {
        /**
         * Whether home hides its content as it goes away (MainActivity's onPause and onStop): with
         * log.fresh-on-lock on and the screen going off ([interactive] false). The lock isn't known yet,
         * but the frames drawn as the keyguard comes in, and the picture of home the phone keeps for the
         * unlock (taken before home hears of the lock), would show the old lines, which then fade into the
         * clean window. Any other time home goes away (an app opened), it stays as it is.
         */
        fun hidesAsScreenGoesOff(freshOnLock: Boolean, interactive: Boolean): Boolean = freshOnLock && !interactive
    }
}
