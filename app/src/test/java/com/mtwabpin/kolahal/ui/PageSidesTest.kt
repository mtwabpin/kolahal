// LAST_UPDATED: [2026-12-23 Wed 23:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * On a phone held sideways the camera and the three navigation buttons are at a side of the window. A page's
 * rows and its bar at the bottom keep clear of them: [pageSides], [clearOfSides] and Material's bar insets.
 */
class PageSidesTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal/ui")

    private fun sources() = root.walkTopDown().filter { it.extension == "kt" }

    /**
     * A page that takes the top and the bottom of the room its bars leave takes the sides too. NoteBody.kt gets its
     * room from the note's page, and ListReach.kt from the list it is for.
     */
    @Test
    fun everyPageKeepsClearOfTheSides() {
        val given = setOf("NoteBody.kt", "ListReach.kt")
        val without = sources().filter { it.name !in given }.filter { f ->
            val text = f.readText()
            "calculateBottomPadding()" in text && "pageSides(" !in text && "clearOfSides(" !in text
        }.map { it.name }.toList()
        assertEquals("pages whose rows run under a camera at the side: use pageSides or clearOfSides", emptyList<String>(), without)
    }

    /**
     * A bar at the bottom of a page pads itself with `BottomAppBarDefaults.windowInsets`: the navigation bar's
     * padding alone leaves the camera out. These are sheets, home's own layers and full screens, which keep clear of it
     * another way.
     */
    @Test
    fun bottomBarsKeepClearOfTheCamera() {
        val others = setOf(
            "ActionSheet.kt", "GuiComponents.kt", "ScriptsTop.kt", "ScriptsScreen.kt", "ShadersScreen.kt",
            "CodeEditor.kt", "TextEditorScreen.kt", "ServiceNoticePage.kt", "ShaderPreview.kt",
            "HostedWidgets.kt", "WidgetsToolbar.kt",
        )
        val found = sources().filter { ".navigationBarsPadding()" in it.readText() }.map { it.name }.toSet()
        assertEquals("use windowInsetsPadding(BottomAppBarDefaults.windowInsets)", emptySet<String>(), found - others)
    }

    /** Rows are as wide as a large phone at most, in the middle of a wider window. */
    @Test
    fun aWideWindowHasRoomAtBothSides() {
        assertEquals(0.dp, spareSide(411.dp, PAGE_WIDTH))
        assertEquals(0.dp, spareSide(600.dp, PAGE_WIDTH))
        assertEquals(125.dp, spareSide(850.dp, PAGE_WIDTH))
        // A table of many columns takes it all.
        assertEquals(0.dp, spareSide(1280.dp, Dp.Infinity))
    }

    /** A handle is found where it is drawn, also where the rows start further in. */
    @Test
    fun aHandleIsWhereTheRowEnds() {
        // The usual margin: within 64 of the edge.
        assertTrue(handleAt(fromEdge = 0f, beyond = 0f, reach = 64f))
        assertTrue(handleAt(fromEdge = 64f, beyond = 0f, reach = 64f))
        assertFalse(handleAt(fromEdge = 65f, beyond = 0f, reach = 64f))
        // The rows end 100 further in: the empty side is no handle.
        assertFalse(handleAt(fromEdge = 60f, beyond = 100f, reach = 64f))
        assertTrue(handleAt(fromEdge = 140f, beyond = 100f, reach = 64f))
        assertFalse(handleAt(fromEdge = 170f, beyond = 100f, reach = 64f))
    }
}
