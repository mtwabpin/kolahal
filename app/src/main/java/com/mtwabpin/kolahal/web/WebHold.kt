// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import androidx.annotation.VisibleForTesting

/**
 * Home's hold on the `:web` process ([WebCardService]), one for all its web cards. The [level] says how firm it is:
 * - [Level.FRONT] while a card is on the screen, and for a few seconds after: the process is as important as home.
 * - [Level.AWAY] while pages are only kept for their return: the process counts as one in the background. Android ends it
 *   when it needs the memory, and the pages load again as they come back. Android may freeze it too, but nothing here counts
 *   on that, as it can leave a process that home is bound to running. The service sees to it that a page away does little
 *   ([WebCardService]).
 * - [Level.NONE]: home has let go, and the process ends.
 *
 * Going from one to the other binds anew before it lets the old binding go, or the process would end in between.
 *
 * A page away is sent nothing ([serviceFor]), as a frozen process can't take it. It comes to the front first.
 *
 * A page that is away is closed after [LONGEST_MS], or when more than [MOST] are ([WebKept]).
 *
 * Main thread only.
 */
internal object WebHold {
    /** The page of one card of home's. */
    interface Card {
        /** The process is there: a page that waits for it can open. */
        fun connected()

        /** Close the page: it was away too long, or too many are. */
        fun close()

        /** The process ended, and the page with it. [again]: for a query of another page's, so this one may load again at once. */
        fun stopped(again: Boolean = false)

        /** The process is about to be ended for a query of this page's ([watch]). */
        fun tooLong()
    }

    enum class Level { NONE, AWAY, FRONT }

    /** How many pages stay open while they are away, and for how long. */
    const val MOST = 3
    const val LONGEST_MS = 30 * 60_000L

    /** How long the process stays after a page that was well closed: longer than the way from one page to the next. */
    private const val LINGER_MS = 3_000L

    /** How long the process waits for the first web card of a plugin whose run just started. */
    private const val WARM_MS = 8_000L

    /** [LONGEST_MS]. Tests make it shorter. */
    @VisibleForTesting
    var longestMs = LONGEST_MS

    /** This phone can't show web cards: Android 10 and older, or an old WebView. The cards have their `alt`. */
    var absent = Build.VERSION.SDK_INT < 30

    var level = Level.NONE
        private set

    private val main = Handler(Looper.getMainLooper())
    private val inFront = LinkedHashSet<Card>()
    private val kept = WebKept<Card>()

    /** The process stays though no card needs it. */
    private var lingers = false
    private val letUp = Runnable {
        lingers = false
        settle()
    }
    private val expire = Runnable {
        kept.due(now(), longestMs).forEach { it.close() }
        next()
    }

    /** What ends the process for each query that goes on in it, by the query's number. */
    private val watches = HashMap<Int, Runnable>()

    /** Whether a query goes on in the process. */
    @get:VisibleForTesting
    val busy: Boolean get() = watches.isNotEmpty()

    /** The cards whose query the process is being ended for. */
    private val blamed = HashSet<Card>()

    private var tie: Tie? = null
    private var service: Messenger? = null

    /** Whether the process is there. */
    val ready: Boolean get() = service != null

    /** The process, for the page of [card]. Null while the card is away. */
    fun serviceFor(card: Card): Messenger? = service?.takeIf { card in inFront }

    /** Whether [card] has a page, in front or away. */
    fun has(card: Card): Boolean = card in inFront || card in kept.pages

    /** Whether the page of [card] has been away too long to be shown again. */
    fun old(card: Card): Boolean = card in kept.due(now(), longestMs)

    /** [card] is on the screen, or its page needs to be told something. False when Android refuses the process. */
    fun front(context: Context, card: Card): Boolean {
        kept.back(card)
        inFront += card
        next()
        return settle(context.applicationContext)
    }

    /** [card] has been off the screen for a while. Its page stays. */
    fun away(card: Card) {
        if (!inFront.remove(card)) return
        kept.away(card, now())
        kept.over(MOST).forEach { it.close() }
        next()
        settle()
    }

    /**
     * [card] has no page any more. After one that was [well] the process stays a moment for the next page, which then needn't
     * start it and load WebView again. After any other it ends at once, unless other cards have pages.
     */
    fun leave(card: Card, well: Boolean) {
        val away = kept.back(card)
        if (!inFront.remove(card) && !away) return
        if (well) stay(LINGER_MS) else endStay()
        next()
        settle()
    }

    /**
     * A web card may come soon: its plugin's run just started. The process starts and loads WebView meanwhile
     * ([WebProtocol.WARM]), and ends again when none comes.
     */
    fun warm(context: Context) {
        if (absent || inFront.isNotEmpty()) return
        stay(WARM_MS)
        if (!settle(context.applicationContext)) endStay()
    }

    /**
     * The page of [card] has the query [number] going on in the process. If it still does [at] that time
     * ([SystemClock.uptimeMillis]), when it should long have stopped, nothing but the end of the process stops it. Then that page
     * says so, and the others load again. It holds also once the page is gone, as the query goes on without it.
     */
    fun watch(context: Context, card: Card, number: Int, at: Long) {
        val late = Runnable {
            watches -= number
            blamed += card
            card.tooLong()
            kill(context)
        }
        watches[number] = late
        main.postAtTime(late, at)
    }

    /** The query [number] is over. */
    fun ended(number: Int) {
        watches.remove(number)?.let(main::removeCallbacks)
    }

    /** Ends the process, which may be too busy to do so itself. [lost] follows once Android says that it is gone. */
    fun kill(context: Context) {
        context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
            .firstOrNull { it.processName.endsWith(":web") }?.let { Process.killProcess(it.pid) }
    }

    /** The process ended, or can't be reached: every page is gone, and home lets go, or Android would start it again for nothing. */
    fun lost() {
        val all = inFront + kept.pages
        val by = blamed.toSet()
        inFront.clear()
        kept.pages.forEach { kept.back(it) }
        endStay()
        next()
        letGo()
        all.forEach { it.stopped(again = by.isNotEmpty() && it !in by) }
    }

    private fun stay(ms: Long) {
        lingers = true
        main.removeCallbacks(letUp)
        main.postDelayed(letUp, ms)
    }

    private fun endStay() {
        lingers = false
        main.removeCallbacks(letUp)
    }

    /** Waits for the next page that is away too long. */
    private fun next() {
        main.removeCallbacks(expire)
        kept.next(now(), longestMs)?.let { main.postDelayed(expire, it) }
    }

    /** Brings the hold to the [level] the cards need. False when Android refuses it. */
    private fun settle(context: Context? = tie?.context): Boolean {
        val wanted = when {
            inFront.isNotEmpty() || lingers -> Level.FRONT
            kept.pages.isNotEmpty() -> Level.AWAY
            else -> Level.NONE
        }
        if (wanted == level) return true
        if (wanted == Level.NONE) {
            letGo()
            return true
        }
        val new = Tie(context ?: return false)
        if (!new.bind(wanted)) {
            // Better no page than a process that stays important for one nobody looks at.
            if (wanted == Level.AWAY) lost()
            return false
        }
        val old = tie
        tie = new
        level = wanted
        old?.unbind()
        return true
    }

    private fun letGo() {
        // The queries in it end with it.
        watches.values.forEach(main::removeCallbacks)
        watches.clear()
        blamed.clear()
        tie?.unbind()
        tie = null
        service = null
        level = Level.NONE
    }

    private fun arrived(binder: IBinder) {
        val here = Messenger(binder)
        // Another process than the pages were in.
        if (service != null && service != here) return lost()
        service = here
        if (level == Level.FRONT && inFront.isEmpty()) WebProtocol.send(here, WebProtocol.WARM)
        inFront.toList().forEach { it.connected() }
    }

    /**
     * The time the phone sleeps counts too. The handler's delays leave it out, so [expire] can come late, and a page that
     * comes back is checked ([old]).
     */
    private fun now() = SystemClock.elapsedRealtime()

    /** One binding. Android keeps the flags a connection was bound with, so another [Level] needs another one. */
    private class Tie(val context: Context) : ServiceConnection {
        fun bind(level: Level): Boolean {
            val flags = Context.BIND_AUTO_CREATE or if (level == Level.AWAY) Context.BIND_WAIVE_PRIORITY else 0
            val bound = runCatching { context.bindService(Intent(context, WebCardService::class.java), this, flags) }.getOrDefault(false)
            if (!bound) unbind()
            return bound
        }

        fun unbind() {
            runCatching { context.unbindService(this) }
        }

        // One that was let go of may still say something.
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (tie === this && binder != null) arrived(binder)
        }

        override fun onServiceDisconnected(name: ComponentName?) = ended()
        override fun onBindingDied(name: ComponentName?) = ended()

        private fun ended() {
            if (tie === this) lost()
        }
    }
}
