// LAST_UPDATED: [2026-12-28 Mon 18:29]
// REVIEWED: no
package com.mtwabpin.kolahal.night

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** How a page is shown: the window's size in dp, the font size, dark or light, and right to left. */
internal data class Look(val width: Int, val height: Int, val font: Float, val dark: Boolean, val rtl: Boolean) {
    override fun toString() = "$width x $height dp, font size $font, ${if (dark) "dark" else "light"}${if (rtl) ", right to left" else ""}"

    companion object {
        /** Every hard condition at least once, in few enough looks that each page gets them all. */
        val HARD = listOf(
            Look(360, 640, 2f, dark = true, rtl = false),
            Look(360, 640, 0.85f, dark = false, rtl = false),
            Look(640, 360, 1f, dark = true, rtl = false),
            Look(640, 360, 2f, dark = false, rtl = false),
            Look(360, 640, 1f, dark = false, rtl = true),
            Look(360, 640, 2f, dark = true, rtl = true),
        )

        /** Every combination, with `--arg looks=all`. */
        private val ALL = listOf(360 to 640, 640 to 360).flatMap { (w, h) ->
            listOf(0.85f, 1f, 2f).flatMap { font -> listOf(true, false).flatMap { dark -> listOf(false, true).map { Look(w, h, font, dark, it) } } }
        }

        fun asked(): List<Look> = if (argument("looks") == "all") ALL else HARD
    }
}

/**
 * Shows [content] in [look] on a screen of its own, and [check]s it there. Each call has its own activity and composition,
 * so one that throws ends only its own check. The test's clock stands still but for [settle]. [check] gets the density
 * inside the look, which isn't the phone's.
 */
internal fun onScreen(look: Look, content: @Composable () -> Unit, check: (compose: ComposeContentTestRule, density: Density) -> Unit) {
    val compose = createAndroidComposeRule<ComponentActivity>()
    val body = object : Statement() {
        override fun evaluate() {
            compose.mainClock.autoAdvance = false
            val before = Term.palette
            var inside = Density(1f)
            compose.runOnUiThread { Term.palette = Palettes.named(Keys.THEME.default, dark = look.dark) }
            try {
                val size = DpSize(look.width.dp, look.height.dp)
                compose.setContent {
                    DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(size) then DeviceConfigurationOverride.FontScale(look.font)) {
                        inside = LocalDensity.current
                        CompositionLocalProvider(LocalLayoutDirection provides if (look.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            KolahalTheme {
                                Box(Modifier.size(size).clipToBounds().consumeWindowInsets(WindowInsets.safeDrawing)) { content() }
                            }
                        }
                    }
                }
                compose.settle(1_200)
                check(compose, inside)
            } finally {
                compose.runOnUiThread { Term.palette = before }
            }
        }
    }
    (compose as TestRule).apply(body, Description.createTestDescription("night", look.toString())).evaluate()
}

/** A text of so few letters should fit where it is. A longer one may be shortened. */
private const val SHORT = 30

/**
 * Whether a line of [t] is wider than its text's place, or the lines are higher than it. Not `hasVisualOverflow`: a layout
 * read through semantics is made for all the width the text could have had, so that is true of every short text.
 */
private fun overflows(t: TextLayoutResult): Boolean =
    (0 until t.lineCount).any { t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 1 } ||
        t.getLineBottom(t.lineCount - 1) > t.size.height + 1

/** The short texts on the screen that don't fit their place, each as it was meant to read. Texts drawn on a canvas aren't seen. */
internal fun cutTexts(compose: ComposeContentTestRule): List<String> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes(false).filter { it.layoutInfo.isPlaced }.mapNotNull { node ->
            val results = ArrayList<TextLayoutResult>()
            compose.runOnUiThread { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results) }
            val drawn = results.firstOrNull()?.takeIf { it.lineCount > 0 } ?: return@mapNotNull null
            val text = drawn.layoutInput.text.text
            text.takeIf { it.isNotBlank() && it.length <= SHORT && (overflows(drawn) || drawn.isLineEllipsized(drawn.lineCount - 1)) }
        }

/** Moves the test's clock on by [ms], with a little real time for what is read off the main thread. */
internal fun ComposeContentTestRule.settle(ms: Long) {
    repeat((ms / 100).toInt().coerceAtLeast(1)) {
        mainClock.advanceTimeBy(100)
        Thread.sleep(20)
    }
    waitForIdle()
}

/**
 * Opens pages in hard conditions and scrolls each to its end. At every step on the way:
 * - no touch target is under 48 dp, and no two things to tap overlap, themselves or in the area that takes their touches;
 * - no button's words are cut off or broken inside a word.
 *
 * Left out, as they are meant: what the edge of the page or of a list cuts, something over a list that scrolls under it (a
 * floating button, the bar at the bottom), and a thing inside another.
 */
internal class PageChecks(private val findings: Findings, private val net: CrashNet) {
    fun check(page: String, look: Look, content: @Composable () -> Unit) {
        val done = "$page ($look)"
        findings.watch(done) {
            onScreen(look, content) { compose, density ->
                inspect(compose, density, done)
                scroll(compose, density, done)
            }
        }
        net.into(findings, done)
    }

    private fun scroll(compose: ComposeContentTestRule, density: Density, done: String) {
        var stuck = 0
        repeat(STEPS) {
            val list = scroller(compose) ?: return
            val at = place(compose, list)
            if (at.first >= at.second) return
            compose.runOnUiThread {
                list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, list.boundsInRoot.height * 0.7f)
            }
            compose.settle(600)
            inspect(compose, density, done)
            val now = scroller(compose)?.let { place(compose, it) } ?: return
            if (now.first == at.first && now.first < now.second) {
                if (++stuck == 3) {
                    findings.add(done, "it doesn't scroll to its end: it stays at ${now.first} of ${now.second}")
                    return
                }
            } else stuck = 0
        }
    }

    /** The largest thing that scrolls up and down. */
    private fun scroller(compose: ComposeContentTestRule): SemanticsNode? =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes(false)
            .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
            .maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }

    /** How far [list] is scrolled, and how far it goes. */
    private fun place(compose: ComposeContentTestRule, list: SemanticsNode): Pair<Float, Float> = compose.runOnUiThread {
        val range = list.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        if (range == null) 0f to 0f else range.value() to range.maxValue()
    }

    private fun inspect(compose: ComposeContentTestRule, density: Density, done: String) {
        targets(compose, density, done)
        words(compose, done)
    }

    private fun targets(compose: ComposeContentTestRule, density: Density, done: String) {
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes(false).filter(::whole)
        for (n in nodes) {
            val area = n.touchBoundsInRoot
            val w = area.width / density.density
            val h = area.height / density.density
            if (w < 47.5f || h < 47.5f) findings.add(done, "'${name(n)}' takes touches over ${w.toInt()} x ${h.toInt()} dp only")
        }
        val slack = 2 * density.density
        val on = nodes.filter { SemanticsProperties.Disabled !in it.config }
        for (i in on.indices) for (j in i + 1 until on.size) {
            val a = on[i]
            val b = on[j]
            val related = b.id in above(a).map { it.id } || a.id in above(b).map { it.id }
            if (related || root(a) != root(b) || list(a) != list(b)) continue
            if (meet(a.boundsInRoot, b.boundsInRoot, slack)) findings.add(done, "'${name(a)}' and '${name(b)}' overlap")
            else if (meet(a.touchBoundsInRoot, b.touchBoundsInRoot, slack)) findings.add(done, "the touch areas of '${name(a)}' and '${name(b)}' overlap")
        }
    }

    private fun words(compose: ComposeContentTestRule, done: String) {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes(false).filter(::whole)
        for (t in texts) {
            (sequenceOf(t) + above(t)).firstOrNull { it.config.getOrNull(SemanticsProperties.Role) in BUTTONS } ?: continue
            val results = ArrayList<TextLayoutResult>()
            compose.runOnUiThread { t.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results) }
            val drawn = results.firstOrNull() ?: continue
            val text = drawn.layoutInput.text.text
            if (text.isBlank() || drawn.lineCount == 0) continue
            for (line in 0 until drawn.lineCount - 1) {
                val end = drawn.getLineEnd(line)
                if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                    findings.add(done, "the button '$text' breaks inside a word: '${text.take(end).takeLast(12)}|${text.drop(end).take(12)}'")
                }
            }
            // A row of a list is a button for a screen reader too, and may shorten what it quotes: only short words count.
            val cut = overflows(drawn) || drawn.isLineEllipsized(drawn.lineCount - 1)
            if (cut && text.length <= SHORT) findings.add(done, "the button '$text' is cut off")
        }
    }

    /**
     * Whether all of [n] shows: nothing cuts it. A list also has rows it isn't showing, prepared ahead or kept for later,
     * which still say where they last were.
     */
    private fun whole(n: SemanticsNode): Boolean {
        if (!n.layoutInfo.isPlaced) return false
        val shown = n.boundsInRoot
        return shown.width > 0 && shown.height > 0 && shown.width >= n.size.width - 1 && shown.height >= n.size.height - 1
    }

    private fun above(n: SemanticsNode): Sequence<SemanticsNode> = generateSequence(n.parent) { it.parent }
    private fun root(n: SemanticsNode): Int = (above(n).lastOrNull() ?: n).id

    /** What [n] scrolls with, or null. */
    private fun list(n: SemanticsNode): Int? = above(n).firstOrNull {
        SemanticsProperties.VerticalScrollAxisRange in it.config || SemanticsProperties.HorizontalScrollAxisRange in it.config
    }?.id

    private fun meet(a: Rect, b: Rect, slack: Float): Boolean = a.intersect(b).let { it.width > slack && it.height > slack }

    private fun name(n: SemanticsNode): String {
        val said = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            .ifBlank { n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty() }
            .ifBlank { n.config.getOrNull(SemanticsProperties.TestTag)?.let { "tag $it" }.orEmpty() }
        return said.replace("\n", " ").take(60).ifBlank { "something without a name" }
    }

    private companion object {
        val BUTTONS = setOf(Role.Button, Role.Tab)

        /** The longest page, `gui config`, takes about this many at font size 2 on its side. */
        const val STEPS = 150
    }
}
