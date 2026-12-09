// LAST_UPDATED: [2026-12-10 Thu 01:08]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.widgets.WidgetPage

/**
 * What a swipe on a log line does (`log.swipe-left`, `log.swipe-right`), in the GUI log, the TTY log and a
 * search's results. Pure, so the rules are tested on the JVM (LineSwipesTest).
 * - The line shows the action's icon and word behind it while it moves ([label]), a delete in the error color.
 * - A delete or a run acts past a third of the width; the others, which are easy to take back, past
 *   [SHORT_SWIPE_DP] ([limit]). A delete slides the line out; the others let it spring back.
 * - An action that does nothing on a line (run on a line without a command) draws nothing there and does nothing,
 *   and the line doesn't take the drag: home's pager turns the page ([LineSwipes.takes]).
 * - none: the line doesn't move that way, and the drag goes to what is under the line (home's pager turns the page).
 */
enum class LineSwipe(val id: String, private val glyph: String, private val word: String) {
    COPY("copy", "⧉", "Copy"),
    DELETE("delete", "✕", "Delete"),
    STAR("star", "★", "Star"),
    FRESH("fresh", "▴", "Fresh"),
    RUN("run", "▸", "Run"),
    NONE("none", "", "");

    /** Drawn in the error color, as Delete line is in the menu. */
    val destructive: Boolean get() = this == DELETE

    /**
     * Needs the long swipe, a third of the line's width: a delete, and a run, which runs a command
     * again. Neither is taken back by swiping again. The others need only [SHORT_SWIPE_DP].
     */
    val long: Boolean get() = this == DELETE || this == RUN

    /**
     * How far a line [width] pixels wide must move before a swipe does this, in pixels, with [density]
     * pixels to a dp. The short one is never more than the long one, on a narrow line.
     */
    fun limit(width: Float, density: Float): Float =
        if (long) width / 3f else minOf(SHORT_SWIPE_DP * density, width / 3f)

    /**
     * Whether it does something on [entry]: run needs the line's command (as the menu's Run again), none never
     * does. Fresh also needs a line shown above it, which only the log knows (TerminalViewModel.swipeDoes).
     */
    fun doesOn(entry: LogEntry): Boolean = when (this) {
        NONE -> false
        RUN -> commandOf(entry) != null
        else -> true
    }

    /** "⧉ Copy" for a line moving [right], "Copy ⧉" moving left: the icon on the outer edge, where the line moved from. */
    fun label(entry: LogEntry, right: Boolean): String {
        val (icon, text) = if (this == STAR && entry.starred) "☆" to "Unstar" else glyph to word
        return if (right) "$icon $text" else "$text $icon"
    }

    /** What a screen reader offers for it on [entry]: the menu's words for the same thing. */
    fun spoken(entry: LogEntry): String = when (this) {
        COPY -> "Copy"
        DELETE -> "Delete"
        STAR -> if (entry.starred) "Unstar line" else "Star line"
        FRESH -> FRESH_FROM_HERE
        RUN -> "Run again"
        NONE -> ""
    }

    companion object {
        /** The values of `log.swipe-left` and `log.swipe-right`, in the order Settings shows them. */
        val IDS: List<String> = entries.map { it.id }

        /** The menu's action, and what a screen reader calls the swipe. */
        const val FRESH_FROM_HERE = "Fresh from here"

        fun of(id: String): LineSwipe = entries.firstOrNull { it.id == id } ?: NONE

        /** The command a line runs again: the menu's Run again has the same condition. Null when it has none. */
        fun commandOf(entry: LogEntry): String? =
            entry.ctx.command ?: entry.text.takeIf { entry.kind == LogKind.COMMAND }
    }
}

/**
 * How far a row moves, in dp, before a swipe that is easy to take back acts: a log line's copy, star
 * and fresh ([LineSwipe.limit]), and a feed item's read and saved.
 */
const val SHORT_SWIPE_DP = 32f

/**
 * What a swipe each way does on a log line: [left] and [right] as the finger moves, on the screen.
 * - Set as `log.swipe-left` and `log.swipe-right`, each is what it says.
 * - While both are their defaults (left deletes, right copies), the two follow the page order as they always
 *   have: with the log first and pages beside it ([HomeOrder.pagesRight]), they trade, so the swipe that turns
 *   the page from anywhere else copies the line, never deletes it. In a right-to-left layout the pages, and so
 *   the defaults, are the other way round.
 */
data class LineSwipes(val left: LineSwipe, val right: LineSwipe) {
    /** What a drag by [dx] does: right for a positive one, left for a negative one, none for 0. */
    fun toward(dx: Float): LineSwipe = when {
        dx > 0f -> right
        dx < 0f -> left
        else -> LineSwipe.NONE
    }

    /** How far a line moves for a drag that took it [x]: no further than 0 toward a side that is none. */
    fun reach(x: Float): Float = if (toward(x) == LineSwipe.NONE) 0f else x

    /**
     * Whether a line takes a drag that went [dx] past the touch slop: only when that side's action does something
     * on it ([does], the log's swipeDoes). Otherwise the drag is left to what is under the line, and home's pager
     * turns the page: run on a line without a command, fresh on the first line shown.
     */
    fun takes(dx: Float, does: (LineSwipe) -> Boolean): Boolean = toward(dx).let { it != LineSwipe.NONE && does(it) }

    /** [reach] on a line where [does] says which actions do something: no further than 0 toward a side that does nothing there. */
    fun reach(x: Float, does: (LineSwipe) -> Boolean): Float = if (takes(x, does)) x else 0f

    /**
     * Whether letting go of a line [width] pixels wide, moved [x], acts: past its action's [LineSwipe.limit], with
     * [density] pixels to a dp, on a side that does something there ([does]).
     */
    fun acts(x: Float, width: Float, density: Float, does: (LineSwipe) -> Boolean): Boolean =
        takes(x, does) && kotlin.math.abs(x) > toward(x).limit(width, density)

    /** Whether a line takes a sideways drag at all. With both none, it leaves every drag to what is under it. */
    val any: Boolean get() = left != LineSwipe.NONE || right != LineSwipe.NONE

    /** The actions set, each once, in the order a screen reader offers them. */
    val both: List<LineSwipe> get() = LineSwipe.entries.filter { it != LineSwipe.NONE && (it == left || it == right) }

    companion object {
        /** Right copies, left deletes: what nobody changed. */
        val DEFAULT = LineSwipes(LineSwipe.DELETE, LineSwipe.COPY)

        /**
         * What [config] sets, in a layout that is right-to-left when [rtl] is. The sides the defaults take follow
         * the order home shows ([HomeOrder.of]), with the widgets [pages] there are (WidgetHost.pages).
         */
        fun of(config: Config, rtl: Boolean, pages: List<WidgetPage>): LineSwipes =
            of(config[Keys.LOG_SWIPE_LEFT], config[Keys.LOG_SWIPE_RIGHT], HomeOrder.pagesRight(config, pages), rtl)

        /**
         * The swipes [left] and [right] set. With both the defaults, the sides trade when the pages are on the
         * right of the log ([pagesRight], the log first), or on its left in a right-to-left layout.
         */
        fun of(left: String, right: String, pagesRight: Boolean, rtl: Boolean): LineSwipes {
            val l = LineSwipe.of(left)
            val r = LineSwipe.of(right)
            val defaults = left == Keys.LOG_SWIPE_LEFT.default && right == Keys.LOG_SWIPE_RIGHT.default
            return if (defaults && pagesRight != rtl) LineSwipes(r, l) else LineSwipes(l, r)
        }
    }
}
