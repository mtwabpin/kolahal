// LAST_UPDATED: [2026-12-23 Wed 01:17]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The cards of a moment in a tall, narrow card, 88 by 376 dp: a counter, a countdown, a deck, a match, a
 * choice, a clock, a sky, a trip, a song and a code. The important words are on each, whole and inside the card.
 */
@RunWith(AndroidJUnit4::class)
class TallMomentsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Shown(val spec: WidgetSpec, val look: WidgetLook, val width: Dp)

    private var shown by mutableStateOf<Shown?>(null)
    private var composed = false

    private fun show(spec: WidgetSpec, look: WidgetLook = WidgetLook.PLAIN, width: Dp = 88.dp) {
        shown = Shown(spec, look, width)
        if (!composed) compose.setContent {
            KolahalTheme {
                GuiTheme {
                    shown?.let { card ->
                        CompositionLocalProvider(LocalWidgetLook provides card.look) {
                            Box(Modifier.width(card.width)) {
                                WidgetCard(
                                    title = card.spec.base.title ?: "card",
                                    height = 376.dp,
                                    spec = card.spec,
                                    note = null,
                                    description = "card",
                                    onTap = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        composed = true
        compose.waitForIdle()
    }

    private fun texts(): List<SemanticsNode> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.words() = config[SemanticsProperties.Text].joinToString("") { it.text }

    /** Each of [words] is a text of the card, drawn whole. */
    private fun says(name: String, vararg words: String) {
        val all = texts()
        for (word in words) {
            val node = all.firstOrNull { it.words() == word }
            assertTrue("$name: $word in ${all.map { it.words() }}", node != null)
            whole(name, node!!)
        }
    }

    /** The text [node] is drawn, and not cut. */
    private fun whole(name: String, node: SemanticsNode) {
        val word = node.words()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        layouts.firstOrNull()?.let { laid ->
            assertTrue("$name: $word is cut", (0 until laid.lineCount).none(laid::isLineEllipsized))
        }
        assertTrue("$name: $word has no room", node.size.width > 0 && node.size.height > 0)
    }

    /** The button a screen reader calls [said] is 48 dp tall or more. */
    private fun button(said: String) {
        val node = compose.onNode(hasContentDescription(said) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = false)
            .fetchSemanticsNode()
        with(compose.density) {
            assertTrue("$said is ${node.size}", node.size.height >= 47.5.dp.toPx() && node.size.width >= 47.5.dp.toPx())
        }
    }

    private val now = System.currentTimeMillis() / 1000

    private val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.BOLD, WidgetLook.SPLIT, WidgetLook.SHAPE)

    @Test
    fun aCounterHasItsNumberAndBothButtons() {
        show(WidgetSpec.Counter(WidgetBase(title = "Water", tap = WidgetTap(args = "set")), value = 5.0, goal = 8.0, unit = "glasses"))
        says("counter", "5", "of 8 glasses")
        button(MORE)
        button(LESS)
    }

    @Test
    fun aDeckHasItsTitleOverItsButton() {
        val milk = WidgetSpec.DeckCard("Buy milk", text = "Due today", button = WidgetButton("check", WidgetTap(args = "done", label = "Mark as done")))
        show(WidgetSpec.Deck(WidgetBase(title = "Your day"), listOf(milk, WidgetSpec.DeckCard("Gym"))))
        says("deck", "Buy milk", "Due today", "1 of 2")
        button("Mark as done")
    }

    /** The number, its unit and what it is for, in every look, with a bar and without one. */
    @Test
    fun aCountdownHasItsNumberAndItsUnit() {
        val trip = WidgetSpec.Countdown(WidgetBase(title = "Goa trip"), to = now + 36 * 86_400L + 600, style = "days")
        for (look in looks) for (from in listOf(null, now - 10 * 86_400L)) {
            show(trip.copy(from = from), look)
            says("$look, from $from", "36", "days", "Goa trip")
        }
        show(trip.copy(to = now - 12 * 86_400L - 60, up = true))
        says("counting up", "12", "days")
    }

    /** A time that is too long for Shape's sun is under it, whole. */
    @Test
    fun aClockCountdownKeepsItsTime() {
        val wait = WidgetSpec.Countdown(WidgetBase(title = "Match", icon = "bell"), to = now + 12_283, style = "clock")
        val time = Regex("""\d+:\d\d:\d\d""")
        for (look in looks) {
            show(wait, look)
            val all = texts()
            val node = all.firstOrNull { time.matches(it.words()) }
            assertTrue("$look: ${all.map { it.words() }}", node != null)
            whole("$look", node!!)
        }
    }

    @Test
    fun aMatchHasTheNamesAndTheScores() {
        val match = WidgetSpec.Versus(
            WidgetBase(title = "Cup final"),
            listOf(
                WidgetSpec.Side("Harbour", score = "237/4", text = "18.2 ov"),
                WidgetSpec.Side("Valley", score = "201/6", text = "20 ov"),
            ),
            turn = 1, line = "Need 15 off 10", badge = "LIVE",
        )
        for (look in looks - WidgetLook.SHAPE) {
            show(match, look)
            says("$look", "Harbour", "237/4", "18.2 ov", "Valley", "201/6", "20 ov", "Need 15 off 10")
        }
        // Two cells across: the scorers, and the whole caption.
        val scorers = match.copy(
            sides = listOf(WidgetSpec.Side("North", score = "2", lines = listOf("Moss 23'")), WidgetSpec.Side("South", score = "1", lines = listOf("Reed 54'"))),
            line = "Second half, and extra time after it",
        )
        show(scorers, width = 184.dp)
        says("tall", "Moss 23'", "Reed 54'", "Second half, and extra time after it")
    }

    @Test
    fun aChoiceIsOneColumn() {
        val names = listOf("Off", "Eco", "Home", "Away")
        show(WidgetSpec.Choice(WidgetBase(title = "Heating"), names.map { WidgetSpec.Option(it, WidgetTap(args = it)) }, 3))
        says("choice", *names.toTypedArray())
        val left = names.map { compose.onNode(hasContentDescription(it)).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(1, left.toSet().size)
        names.forEach(::button)
        // A value takes the icon's place.
        show(WidgetSpec.Choice(WidgetBase(title = "Heating"), names.map { WidgetSpec.Option(it, WidgetTap(args = it), icon = "bell", value = "2$it") }, 3))
        says("with values", *names.toTypedArray(), *names.map { "2$it" }.toTypedArray())
    }

    /** Every place is there, in every look, and at two cells across too. */
    @Test
    fun aClockHasAllItsPlaces() {
        val zones = listOf("Tokyo" to "Asia/Tokyo", "London" to "Europe/London", "Lima" to "America/Lima")
        val clock = WidgetSpec.Clock(WidgetBase(title = "World"), zones.map { (label, zone) -> WidgetSpec.Zone(zone, label) })
        for (look in looks) for (width in listOf(88.dp, 184.dp)) {
            show(clock, look, width)
            says("$look at $width", "Tokyo", "London", "Lima")
        }
    }

    /**
     * The names stay whole while a place is on another day, which adds the day's name. At every moment one of these
     * two is: their clocks are 25 hours apart.
     */
    @Test
    fun aPlaceOnAnotherDayKeepsItsName() {
        val zones = listOf("Tokyo" to "Asia/Tokyo", "London" to "Pacific/Midway", "Madrid" to "Pacific/Kiritimati")
        val clock = WidgetSpec.Clock(WidgetBase(title = "World"), zones.map { (label, zone) -> WidgetSpec.Zone(zone, label) })
        for (look in looks) for (width in listOf(88.dp, 184.dp)) {
            show(clock, look, width)
            says("$look at $width", "Tokyo", "London", "Madrid")
        }
    }

    @Test
    fun aSkyNamesItsRiseAndItsSet() {
        val sky = WidgetSpec.Sky(WidgetBase(title = "Lisbon"), rises = now - 4 * 3600, sets = now + 4 * 3600)
        for (look in looks) {
            show(sky, look)
            says("$look", "Lisbon", "Sunrise", "Sunset")
        }
    }

    @Test
    fun aTripHasBothStopsAndItsFacts() {
        val trip = WidgetSpec.Trip(
            WidgetBase(title = "To Stockholm", icon = "plane"),
            from = WidgetSpec.Stop(name = "Lisbon", code = "LIS", at = now - 3600),
            to = WidgetSpec.Stop(name = "Stockholm", code = "ARN", at = now + 3 * 3600 - 5),
        )
        show(trip)
        says("trip", "LIS", "ARN", "3h left")
        val line = compose.onNode(hasTestTag(TRIP_LINE_TAG), useUnmergedTree = true).fetchSemanticsNode().size
        assertTrue("$line", line.height > line.width)
    }

    /** The song, and all three buttons. */
    @Test
    fun aSongHasItsThreeButtons() {
        val song = WidgetSpec.Media(
            WidgetBase(title = "Now playing"), title = "Night Drive", artist = "Ada", app = "Player",
            playing = true, position = 65_000, positionAt = System.currentTimeMillis(), speed = 1f, duration = 300_000,
        )
        for (look in looks - WidgetLook.BOLD) {
            show(song, look)
            says("$look", "Night Drive")
            listOf("Previous", "Pause", "Next").forEach(::button)
        }
    }

    /** A barcode runs down the card, with its number under it. */
    @Test
    fun aBarcodeHasItsNumber() {
        show(WidgetSpec.Code(WidgetBase(title = "Loyalty"), value = "4006381333931", format = "ean13"))
        says("code", "4006381333931")
        show(WidgetSpec.Code(WidgetBase(title = "Guest"), value = "https://example.org", label = "Scan to join"))
        says("QR code", "Scan to join")
    }
}
