// LAST_UPDATED: [2026-12-22 Tue 16:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * What one run sets as its widget's content, with `widget.show` and `widget.clear` ([HostApi] keeps
 * one for the run). It decides when the card hears of it, and what is kept when the run ends.
 * - The card hears of a content that has stood for [STANDS_MS] while the run goes on, and of one
 *   every [EVERY_MS] at most ([tell]). A timer ([later]) says when, because the plugin's own thread
 *   may be asleep or wait for the web just then. A run that ends sooner tells nothing here: its end does.
 * - Nothing is stored before the run ends ([end]). What the card shows until then lies over what is
 *   stored ([com.mtwabpin.kolahal.widgets.WidgetStates.step]), so a run that fails leaves the card as it was.
 *
 * There is no Android here: a JVM test passes its own [tell], [later] and clock. Any thread may call it.
 */
internal class RunWidget(
    /** Shows a content on the card. False when it didn't: the widget isn't placed. */
    private val tell: (Content) -> Boolean,
    /** Runs an action once, after so many milliseconds, on a thread of its own. */
    private val later: (ms: Long, action: () -> Unit) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** A content and when the plugin set it. [json] is the description, or null for `widget.clear`. */
    data class Content(val json: String?, val at: Long)

    private var last: Content? = null

    /** The content the card was told of last, and when. */
    private var told: Content? = null
    private var toldAt = 0L

    /** The timer is set. */
    private var planned = false

    /** The run went on after [last]: it stood long enough to be told, or the plugin waited for something ([goesOn]). */
    private var wentOn = false
    private var over = false

    /** Whether the card was told of anything, so that it must hear of the run's end. */
    val shown: Boolean
        @Synchronized get() = told != null

    /** The plugin set its widget's content. */
    @Synchronized
    fun set(json: String?) {
        if (over) return
        last = Content(json, now())
        wentOn = false
        if (planned) return
        planned = true
        later((toldAt + EVERY_MS - now()).coerceIn(STANDS_MS, EVERY_MS), ::stood)
    }

    /** The timer's end: the card hears of the content as it is by then, unless it shows that already. */
    @Synchronized
    private fun stood() {
        planned = false
        val content = last
        if (over || content == null) return
        wentOn = true
        val before = told
        if (before != null && before.json == content.json) return
        if (tell(content)) {
            told = content
            toldAt = now()
        }
    }

    /** The plugin does something that waits: a `sleep`, a request. */
    @Synchronized
    fun goesOn() {
        wentOn = true
    }

    /**
     * The run ended. Returns the content to store, or null to leave what is stored.
     * - A run that worked keeps its last content.
     * - A run that [failed] keeps it only when the plugin set it right before its error, as one does
     *   that reports the state as it is and then what went wrong. A content after which the run went
     *   on was a step on the way ("Connecting…"), and the end it led to never came.
     * - A run that Android [stopped] keeps nothing.
     */
    @Synchronized
    fun end(failed: Boolean, stopped: Boolean): Content? {
        over = true
        return last?.takeUnless { stopped || (failed && wentOn) }
    }

    companion object {
        /** How long a content stands before the card hears of it. Most runs end sooner after their one call. */
        const val STANDS_MS = 150L

        /** The least time from one telling to the next. */
        const val EVERY_MS = 300L
    }
}
