package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Home keeps room for Android's bars as `screen.hide-bars` says, not as they show at the moment
 * ([BarRoom]): on a fresh start the bars show for a moment before the window hides them, and home
 * mustn't move for that (29 November 2026).
 */
class BarRoomTest {
    /** A bar the setting hides takes no room, whether it shows at the moment or not. */
    @Test
    fun aHiddenBarTakesNoRoom() {
        assertEquals(0, BarRoom.bar(hidden = true, compose = 136, window = 136))
        assertEquals(0, BarRoom.bar(hidden = true, compose = 0, window = 136))
        assertEquals(0, BarRoom.bar(hidden = true, compose = 0, window = 0))
    }

    /** A bar the setting shows keeps its size, shown or not at the moment. */
    @Test
    fun aShownBarKeepsItsSize() {
        assertEquals(136, BarRoom.bar(hidden = false, compose = 136, window = 136))
        // Compose has heard newer insets than the window's last ones read: Compose's.
        assertEquals(63, BarRoom.bar(hidden = false, compose = 63, window = 0))
    }

    /** Compose's first composition sees no insets: the window's own stand in until Compose has them. */
    @Test
    fun theFirstCompositionTakesTheWindowsInsets() {
        assertEquals(136, BarRoom.bar(hidden = false, compose = 0, window = 136))
        assertEquals(129, BarRoom.known(compose = 0, window = 129))
        assertEquals(129, BarRoom.known(compose = 129, window = 129))
        // A window with no cutout: none.
        assertEquals(0, BarRoom.known(compose = 0, window = 0))
    }

    /** Home's files read the bars' room from the setting ([homeStatusBar] and the others), never the bars at the moment, and the window's insets in the first frame. */
    @Test
    fun homeNeverFollowsTheBarsAtTheMoment() {
        val ui = sourceFile("src/main/java/com/mtwabpin/kolahal/ui")
        val home = listOf(
            "home/GuiHome.kt", "home/TerminalHeader.kt",
            "tty/TtyHome.kt", "tty/TtyHeader.kt", "tty/TtyScreenHost.kt",
            "widgets/WidgetsStrip.kt", "widgets/HostedWidgets.kt",
            "assistant/AssistantPage.kt",
        )
        // The bars at the moment, and Compose's own insets, which are 0 in the first frame.
        val live = Regex("""WindowInsets\.(statusBars|navigationBars|systemBars|displayCutout)\w*|\.(statusBars|navigationBars|systemBars|displayCutout)Padding\(\)|cutoutSafePadding\(\)""")
        val found = home.flatMap { name ->
            val text = ui.resolve(name).readText()
            live.findAll(text).map { m -> "$name:${text.substring(0, m.range.first).count { it == '\n' } + 1} ${m.value}" }.toList()
        }
        assertEquals("Use homeStatusBar, homeStatusBarSpace, homeNavigationBar, homeSystemBars or homeCutout", emptyList<String>(), found)
    }
}
