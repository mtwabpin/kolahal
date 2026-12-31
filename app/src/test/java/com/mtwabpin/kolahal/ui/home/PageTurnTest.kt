// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.sourceFile
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How home's pages turn (`home.page-turn`): where [PageTurnMath] puts them, and that every place knows every turn. */
class PageTurnTest {
    private val width = 1080f
    private val dp = 3f
    private val turns = PageTurn.entries - PageTurn.SLIDE

    /** The places of a turn that are looked at, its ends left out. */
    private val places = (1..99).map { it / 100f }

    private fun look(turn: PageTurn, offset: Float, rtl: Boolean = false) = PageTurnMath.look(turn, offset, width, dp, rtl)

    /** The page [offset] from its settled place as [turn] draws it, or as the pager placed it. */
    private fun drawn(turn: PageTurn, offset: Float) =
        look(turn, offset) ?: PageLook(left = offset * width, from = 0f, to = width)

    // ---- the ends ----

    @Test
    fun aSettledPageIsDrawnAsItIs() {
        for (turn in PageTurn.entries) for (rtl in listOf(false, true)) for (offset in listOf(0f, -1f, 1f, 2f, -3f)) {
            assertNull("${turn.id} at $offset", look(turn, offset, rtl))
        }
    }

    @Test
    fun slideNeverChangesAnything() {
        for (f in places) for (offset in listOf(-f, f)) assertNull(look(PageTurn.SLIDE, offset))
    }

    /** Every other turn changes at least one of its two pages, on all of the way. */
    @Test
    fun everyOtherTurnDoesSomething() {
        for (turn in turns) for (f in places) {
            assertTrue("${turn.id} at $f", look(turn, -f) != null || look(turn, 1f - f) != null)
        }
    }

    /** Nothing jumps as a turn starts or ends: the settled page is as good as untouched just beside its place. */
    @Test
    fun aTurnStartsAndEndsSmoothly() {
        val near = 0.001f
        for (turn in turns) for (offset in listOf(-near, near)) {
            val look = drawn(turn, offset)
            val name = "${turn.id} at $offset: $look"
            assertEquals(name, 0f, look.onScreen(0f, width), 6f)
            assertEquals(name, width, look.onScreen(width, width), 6f)
            assertEquals(name, 1f, look.scaleY, 0.01f)
            assertEquals(name, 1f, look.alpha, 0.01f)
            assertEquals(name, 0f, look.shade, 0.01f)
            assertEquals(name, 0f, look.edge, 0.01f)
            assertEquals(name, 0f, look.corner, 0.6f)
            assertEquals(name, 0f, look.from, 2f)
            assertEquals(name, width, look.to, 2f)
        }
    }

    // ---- the two pages ----

    /**
     * Home's pages are see-through, so a place on the screen shows one page: where one covers the other, the other is
     * left out. Fade shows both in the same place, and the turns with a shader leave out by the pixel.
     */
    @Test
    fun noPlaceShowsBothPages() {
        for (turn in turns.filter { it != PageTurn.FADE && !it.shaded }) for (f in places) {
            val (leaving, comes) = drawn(turn, -f).shown(width) to drawn(turn, 1f - f).shown(width)
            if (leaving.first == leaving.second || comes.first == comes.second) continue
            assertTrue("${turn.id} at $f: $leaving and $comes", leaving.second <= comes.first + 1f)
        }
    }

    /** Nor while pages step back less than all the way, as in a quick swipe. */
    @Test
    fun noPlaceShowsBothPagesHoweverFarTheyStepBack() {
        for (turn in turns.filter { it.stepsBack }) for (tenth in 0..10) for (f in places) {
            fun shown(offset: Float) = (PageTurnMath.look(turn, offset, width, dp, back = tenth / 10f)
                ?: PageLook(left = offset * width, from = 0f, to = width)).shown(width)
            val (leaving, comes) = shown(-f) to shown(1f - f)
            if (leaving.first == leaving.second || comes.first == comes.second) continue
            assertTrue("${turn.id} at $f, $tenth: $leaving and $comes", leaving.second <= comes.first + 1f)
        }
    }

    /** The turns that make pages smaller are those that take their time for it, and without a step back pages keep their size. */
    @Test
    fun whatStepsBackIsWhatGetsSmaller() {
        for (turn in turns.filter { !it.shaded }) {
            val least = places.minOf { f -> minOf(drawn(turn, -f).scaleY, drawn(turn, 1f - f).scaleY) }
            assertEquals("${turn.id}: $least", turn.stepsBack, least < 0.99f)
            if (turn.stepsBack) for (f in places) for (offset in listOf(-f, 1f - f)) {
                val look = PageTurnMath.look(turn, offset, width, dp, back = 0f) ?: continue
                assertEquals("${turn.id} at $offset", 1f, look.scaleY, 0f)
            }
        }
    }

    /** Cover, Reveal and Book leave nothing out either: the two pages fill the screen. */
    @Test
    fun coverRevealAndBookFillTheScreen() {
        for (turn in listOf(PageTurn.COVER, PageTurn.REVEAL, PageTurn.BOOK)) for (f in places) {
            val leaving = drawn(turn, -f).shown(width)
            val comes = drawn(turn, 1f - f).shown(width)
            assertEquals("${turn.id} at $f", 0f, leaving.first, 0.5f)
            // Early in Book, the page that turns is larger than the screen, and hides the other.
            val end = if (comes.first == comes.second) leaving.second else comes.second
            assertEquals("${turn.id} at $f", width, end, 0.5f)
            if (comes.first != comes.second) assertEquals("${turn.id} at $f", leaving.second, comes.first, 1f)
        }
    }

    /** One page's text is as good as gone before the other's can be read. */
    @Test
    fun fadeNeverShowsTwoTextsAtOnce() {
        for (f in places) {
            val both = minOf(drawn(PageTurn.FADE, -f).alpha, drawn(PageTurn.FADE, 1f - f).alpha)
            assertTrue("at $f: $both", both < 0.25f)
        }
    }

    /** A card that turns over shows one side at a time, and there is always something to see of it. */
    @Test
    fun flipShowsOneSide() {
        for (f in places) {
            val sides = listOf(drawn(PageTurn.FLIP, -f), drawn(PageTurn.FLIP, 1f - f)).filter { !it.hidden }
            val (left, right) = sides.single().shown(width)
            assertTrue("at $f", right - left > width / 10)
        }
    }

    /** No page comes so near to the eye, or goes behind it, that it is drawn torn. */
    @Test
    fun noPageReachesTheEye() {
        for (turn in turns) for (f in places) for (offset in listOf(-f, 1f - f)) {
            val look = drawn(turn, offset)
            if (look.angle == 0f) continue
            assertTrue("${turn.id} at $offset", look.camera > 2 * width)
            assertTrue("${turn.id} at $offset", abs(look.angle) <= 90f)
        }
    }

    // ---- right to left, and several pages ----

    /** In a right-to-left layout a turn is the same in a mirror. */
    @Test
    fun rightToLeftIsMirrored() {
        for (turn in turns) for (f in places) for (offset in listOf(-f, 1f - f)) {
            val ltr = look(turn, offset)
            val rtl = look(turn, offset, rtl = true)
            assertEquals(ltr == null, rtl == null)
            if (ltr == null || rtl == null) continue
            val name = "${turn.id} at $offset"
            for (x in listOf(0f, 300f, width)) {
                assertEquals(name, width - ltr.onScreen(x, width), rtl.onScreen(width - x, width), 0.5f)
            }
            assertEquals(name, width - ltr.from, rtl.to, 0.01f)
            assertEquals(name, width - ltr.to, rtl.from, 0.01f)
            assertEquals(name, ltr.copy(left = 0f, pivot = 0f, angle = 0f, from = 0f, to = 0f), rtl.copy(left = 0f, pivot = 0f, angle = 0f, from = 0f, to = 0f))
        }
    }

    /** A turn over several pages goes page by page, from the page home was settled on, in both directions. */
    @Test
    fun severalPagesTurnOneByOne() {
        assertEquals(TurnStep(1, 2, 0.25f), PageTurnMath.step(1, 1.25f))
        assertEquals(TurnStep(3, 4, 0.5f), PageTurnMath.step(1, 3.5f))
        assertEquals(TurnStep(5, 4, 0.25f), PageTurnMath.step(5, 4.75f))
        assertEquals(TurnStep(2, 1, 0.5f), PageTurnMath.step(5, 1.5f))
        assertTrue(PageTurnMath.step(1, 3.5f).forward)
        assertFalse(PageTurnMath.step(5, 1.5f).forward)
        // Counted from page 0, as Page curl does, the page at the left is always the one that leaves.
        assertEquals(TurnStep(1, 2, 0.5f), PageTurnMath.step(0, 1.5f))
    }

    /** Only the two pages of a step are changed; the pages beside them are out of sight, where the pager has them. */
    @Test
    fun pagesBesideTheTurnStayAway() {
        for (turn in turns) for (f in places) {
            assertNull(look(turn, -1f - f))
            assertNull(look(turn, 2f - f))
        }
    }

    // ---- the setting ----

    @Test
    fun everyTurnIsAValue() {
        assertEquals("home.page-turn", Keys.HOME_PAGE_TURN.key)
        assertEquals("slide", Keys.HOME_PAGE_TURN.default)
        assertEquals(PageTurn.entries.map { it.id }, Keys.HOME_PAGE_TURN.choices)
        assertEquals(Keys.HOME_PAGE_TURN.choices.toSet(), Keys.HOME_PAGE_TURN.notes.keys)
        for (turn in PageTurn.entries) assertEquals(turn, PageTurn.of(turn.id))
        assertEquals(PageTurn.SLIDE, PageTurn.of("something"))
        assertEquals(HomeStyles.SHADER_TURNS, PageTurn.entries.filter { it.shaded }.map { it.id }.toSet())
    }

    @Test
    fun everyShaderTurnHasAProgram() {
        for (turn in PageTurn.entries) {
            if (turn.shaded) assertNotNull(turn.id, TurnShaders.source(turn)) else assertNull(turn.id, TurnShaders.source(turn))
        }
    }

    /** Only `config` changes it, and it has a title and a line in the reference and the guide, with every value. */
    @Test
    fun everyPlaceKnowsEveryTurn() {
        assertTrue(Keys.HOME_PAGE_TURN in Keys.ALL)
        assertTrue(Keys.HOME_PAGE_TURN in Keys.CONFIG_ONLY)
        assertEquals("Page turn", SettingTitles[Keys.HOME_PAGE_TURN.key])
        val docs = sourceFile("src").absoluteFile.parentFile.parentFile.resolve("site/src/content/docs")
        val row = docs.resolve("reference/config.md").readLines().first { it.startsWith("| `home.page-turn` |") }
        val guide = docs.resolve("guides/widgets.mdx").readLines()
        for (turn in PageTurn.entries) {
            assertTrue("config.md: ${turn.id}", "`${turn.id}`" in row)
            assertTrue("widgets.mdx: ${turn.id}", guide.any { it.startsWith("| `${turn.id}` |") })
        }
    }

    /** `characters` is the terminal's, and the turns with a shader need one. Typed in full, each is taken everywhere. */
    @Test
    fun aTurnIsOfferedWhereItBelongs() {
        val key = Keys.HOME_PAGE_TURN
        assertEquals(key.choices, HomeStyles.offered(key, tty = true, shaders = true))
        assertEquals(key.choices - "characters", HomeStyles.offered(key, tty = false, shaders = true))
        for (tty in listOf(false, true)) {
            assertEquals(key.choices - HomeStyles.SHADER_TURNS, HomeStyles.offered(key, tty, shaders = false))
        }
        for (value in key.choices) assertEquals(value, key.parse(value))
        assertEquals(Keys.WIDGET_CORNERS.choices, HomeStyles.offered(Keys.WIDGET_CORNERS, tty = false, shaders = false))
    }
}
