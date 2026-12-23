// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every kind of card with the oddest content a plugin can give it ([OddCards], and every card of
 * the stored form's test): drawing one never throws, and each one settles. Home draws these cards,
 * so one that throws would take home down with it.
 *
 * - Plain comes first, with all the content; then the other looks a kind has, with [OddCards] alone.
 * - An odd card is drawn in four sizes, from one cell to four by four, at the usual font size and at
 *   twice that, right to left, and on a plugin's page too. The others get half of these each.
 * - Many cards are drawn at once, one over the other, in one screen: [BATCH] at a time.
 * - A failure names the card: its kind, look, size, font, direction and content.
 *
 * Nothing runs and nothing is fetched: the cards are drawn as on a page that isn't in view.
 */
@RunWith(AndroidJUnit4::class)
class OddCardsTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = System.currentTimeMillis() / 1000
    private val zone: ZoneId = ZoneId.systemDefault()

    /** A card's size, in dp: the smallest and the largest, and the lowest and the narrowest. */
    private enum class Size(val widthDp: Int, val heightDp: Int) {
        ONE_BY_ONE(88, 88),
        ONE_BY_FOUR(88, 376),
        FOUR_BY_ONE(376, 88),
        FOUR_BY_FOUR(376, 376),
    }

    /** One card to draw, and what became of it. */
    private class Card(
        val kind: WidgetKind,
        val content: String,
        val spec: WidgetSpec,
        val look: WidgetLook,
        val size: Size,
        /** At twice the font size and right to left. */
        val turned: Boolean,
        val page: Boolean = false,
        /** Drawn in place of the kind's own body. */
        val body: OwnBody? = null,
    ) {
        var description = ""
        var draws = 0
        var failure: Throwable? = null

        fun failed(e: Throwable) {
            if (failure == null) failure = e
        }

        override fun toString() = "${kind.id}, ${look.label}, ${size.widthDp} by ${size.heightDp} dp" +
            (if (turned) ", font size 2, right to left" else ", font size 1, left to right") +
            (if (page) ", on a plugin's page" else "") + ", $content"
    }

    private var shown by mutableStateOf<List<Card>>(emptyList())

    /** How often any state changed: something that moves changes one at every frame. */
    private val changes = AtomicInteger()

    @Test
    fun everyOddCardIsDrawnAndSettles() {
        val odd = WidgetKind.entries.associateWith { OddCards.of(it, now) }
        val plain = odd.flatMap { (kind, contents) ->
            contents.flatMap { (name, spec) ->
                Size.entries.flatMap { size ->
                    listOf(false, true).map { Card(kind, name, spec, WidgetLook.PLAIN, size, turned = it, page = kind.pageOnly) }
                } + listOf(false, true).map { Card(kind, name, spec, WidgetLook.PLAIN, Size.FOUR_BY_FOUR, turned = it, page = true) }
            }
        }
        val stored = storedCards().flatMapIndexed { i, (name, spec) ->
            val kind = WidgetJson.kindOf(spec)
            // The smallest and the largest, or the narrowest and the lowest.
            Size.entries.filter { (it.ordinal in 1..2) == (i % 2 == 1) }.mapIndexed { j, size ->
                Card(kind, name, spec, WidgetLook.PLAIN, size, turned = j == 1, page = kind.pageOnly)
            }
        }
        val otherLooks = odd.flatMap { (kind, contents) ->
            (WidgetLook.offeredFor(kind) - WidgetLook.ownOnly.toSet() - WidgetLook.PLAIN).flatMapIndexed { l, look ->
                contents.flatMapIndexed { i, (name, spec) ->
                    Size.entries.mapIndexed { j, size -> Card(kind, name, spec, look, size, turned = (l + i + j) % 2 == 1, page = kind.pageOnly) }
                }
            }
        }
        watching { (plain + stored + otherLooks).chunked(BATCH).forEach(::draw) }
    }

    /** The test itself: a card that throws and one that never settles each fail it, by name. */
    @Test
    fun aCardThatThrowsOrNeverSettlesIsNamed() {
        fun card(content: String, body: OwnBody) =
            Card(WidgetKind.TEXT, content, WidgetSpec.Text(WidgetBase(), "x"), WidgetLook.PLAIN, Size.FOUR_BY_FOUR, turned = false, body = body)

        val well = card("a card that is well") { _, _ -> }
        val moving = card("a card that moves") { _, _ ->
            var x by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(Unit) { while (true) withFrameNanos { x += 1f } }
            Canvas(Modifier.fillMaxSize()) { drawCircle(Color.Red, radius = 10f + x % 10f) }
        }
        val throwing = card("a card that throws") { _, _ -> Canvas(Modifier.fillMaxSize()) { error("odd") } }
        watching {
            draw(listOf(well))
            assertEquals("the card that moves isn't named", moving.toString(), namedIn { draw(listOf(well, moving)) })
            assertEquals("the card that throws isn't named", throwing.toString(), namedIn { draw(listOf(well, throwing)) })
        }
    }

    /** The card that the failure of [check] names. */
    private fun namedIn(check: () -> Unit): String? {
        val message = try {
            check()
            null
        } catch (e: AssertionError) {
            e.message
        }
        return message?.substringAfter(NAMED)?.substringBefore('\n')
    }

    /** The stored form's cards (`stored-form/read.txt`, the test asset WidgetStoredFormGoldenTest reads), by name, each once. */
    private fun storedCards(): List<Pair<String, WidgetSpec>> {
        val lines = InstrumentationRegistry.getInstrumentation().context.assets.open("stored-form/read.txt")
            .bufferedReader().use { it.readLines() }
        val cards = lines.filterNot { it.startsWith("#") }.map { it.split('\t') }.filter { it.size == 3 }
            .mapNotNull { (name, json) -> (WidgetJson.decode(json) ?: WidgetJson.decode(json, page = true))?.let { "stored as $name" to it } }
            .distinctBy { (_, spec) -> spec }
        assertTrue("only ${cards.size} stored cards were read", cards.size > 100)
        return cards
    }

    /** Runs [check] with an empty screen up, its clock moved by [draw] alone. */
    private fun watching(check: () -> Unit) {
        val observer = Snapshot.registerApplyObserver { _, _ -> changes.incrementAndGet() }
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent { KolahalTheme { GuiTheme { Shown() } } }
            check()
        } finally {
            observer.dispose()
        }
    }

    /** The cards of [shown], one over the other. */
    @Composable
    private fun Shown() {
        val density = LocalDensity.current.density
        Box(Modifier.fillMaxSize()) {
            for (card in shown) key(card) {
                CompositionLocalProvider(
                    LocalWidgetLook provides card.look,
                    LocalOnPage provides card.page,
                    LocalDensity provides Density(density, if (card.turned) 2f else 1f),
                    LocalLayoutDirection provides if (card.turned) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Box(Modifier.watched(card).width(card.size.widthDp.dp)) {
                        WidgetCard(
                            title = card.spec.base.title ?: "Card",
                            height = card.size.heightDp.dp,
                            spec = card.spec,
                            note = null,
                            description = card.description,
                            footer = WidgetWords.Footer("5 min ago", "Updated 5 minutes ago", failed = false),
                            onTap = {},
                            body = card.body,
                        )
                    }
                }
            }
        }
    }

    /**
     * Keeps what drawing [card] throws, and counts its draws. A card's content is composed while the
     * card is measured, so this catches that too. Uncaught, it would end the whole test process
     * without a word on which card it was.
     */
    private fun Modifier.watched(card: Card): Modifier = this
        // A layer of its own: a card is drawn again only when something in it changed.
        .graphicsLayer { }
        .layout { measurable, constraints ->
            val placeable = try {
                measurable.measure(constraints)
            } catch (e: Throwable) {
                card.failed(e)
                null
            }
            layout(placeable?.width ?: 0, placeable?.height ?: 0) {
                try {
                    placeable?.place(0, 0)
                } catch (e: Throwable) {
                    card.failed(e)
                }
            }
        }
        .drawWithContent {
            card.draws++
            try {
                drawContent()
            } catch (e: Throwable) {
                card.failed(e)
            }
        }

    /** Draws [cards] together, and fails with the name of each one that throws, isn't drawn or never settles. */
    private fun draw(cards: List<Card>) {
        for (card in cards) {
            card.description = try {
                WidgetWords.description(card.spec.base.title, card.spec, now, zone, clock24 = true)
            } catch (e: Exception) {
                throw AssertionError("a card's words throw$NAMED$card\n${e.stackTraceToString()}", e)
            }
        }
        val settled = show(cards)
        val undrawn = cards.filter { it.draws == 0 }
        if (undrawn.isNotEmpty()) fail("${undrawn.size} cards were never drawn$NAMED${undrawn.joinToString("\n")}")
        if (settled) return
        // One of them moves: each alone says which.
        val moving = cards.filterNot { show(listOf(it)) }
        if (moving.isNotEmpty()) fail("${moving.size} cards never settle$NAMED${moving.joinToString("\n")}")
    }

    /** Shows [cards] and waits until they are still. False when they never are. Fails with the name of each one that throws. */
    private fun show(cards: List<Card>): Boolean {
        val settled = try {
            compose.runOnUiThread {
                shown = cards
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeBy(300)
            drawnFrame()
            settles()
        } catch (e: Throwable) {
            failWithThrown(cards)
            throw AssertionError("drawing one of these cards failed$NAMED${cards.joinToString("\n")}", e)
        }
        failWithThrown(cards)
        return settled
    }

    private fun failWithThrown(cards: List<Card>) {
        val thrown = cards.filter { it.failure != null }
        if (thrown.isEmpty()) return
        val said = thrown.joinToString("\n") { "$it\n${it.failure?.stackTraceToString()?.lines()?.take(12)?.joinToString("\n")}" }
        throw AssertionError("${thrown.size} cards throw as they are drawn$NAMED$said", thrown.first().failure)
    }

    /** Whether nothing changes for [STILL_FRAMES] frames in a row, within [MOST_FRAMES]. A clock that ticks once a second is still between two ticks. */
    private fun settles(): Boolean {
        var still = 0
        repeat(MOST_FRAMES) {
            val before = changes.get()
            compose.mainClock.advanceTimeByFrame()
            drawnFrame()
            still = if (changes.get() == before) still + 1 else 0
            if (still == STILL_FRAMES) return true
        }
        return false
    }

    /** Waits until the screen has drawn a frame: the test's clock moves the cards, and the screen draws them at its own frames. */
    private fun drawnFrame() {
        compose.waitForIdle()
        val drawn = CountDownLatch(1)
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            view.invalidate()
            // Posted from inside the frame, so it runs once the frame has been drawn.
            Choreographer.getInstance().postFrameCallback { view.post { drawn.countDown() } }
        }
        assertTrue("the screen draws no frame", drawn.await(10, TimeUnit.SECONDS))
    }

    private companion object {
        /** How many cards are drawn at once. */
        const val BATCH = 32

        const val STILL_FRAMES = 3

        /** Two seconds and a half of the test's clock. */
        const val MOST_FRAMES = 150

        /** What stands before the names of the cards in a failure. */
        const val NAMED = ":\n"
    }
}
