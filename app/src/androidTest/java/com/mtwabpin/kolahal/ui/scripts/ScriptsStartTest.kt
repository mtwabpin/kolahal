package com.mtwabpin.kolahal.ui.scripts

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the Scripts tab shows with no scripts ([ScriptsStart]): New script large, then the other ways under "Or start from". */
@RunWith(AndroidJUnit4::class)
class ScriptsStartTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /**
     * New script is one button, above "Or start from" and its rows; a tap on each reaches its own
     * action.
     */
    @Test
    fun newScriptIsOneButtonAboveTheOtherWays() {
        val tapped = mutableListOf<String>()
        val others = listOf("From the library", "Get more scripts", "Import a file").map { title ->
            Action(R.drawable.ic_code, title, "about $title") { tapped += title }
        }
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Box(Modifier.width(360.dp)) {
                        ScriptsStart(onNew = { tapped += "New script" }, others = others)
                    }
                }
            }
        }
        compose.onNodeWithTag("new-script")
            .assert(hasText("New script") and hasText("Lua or JavaScript, from a template"))
            .assert(hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val top = { text: String -> compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top }
        val order = listOf("New script", "Or start from", "From the library", "Get more scripts", "Import a file")
        assertEquals(order, order.sortedBy(top))

        compose.onNodeWithTag("new-script").performClick()
        others.forEach { compose.onNodeWithText(it.title).performClick() }
        compose.waitForIdle()
        assertEquals(listOf("New script") + others.map { it.title }, tapped)
    }
}
