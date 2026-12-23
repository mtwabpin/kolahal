// LAST_UPDATED: [2026-12-23 Wed 18:42]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The shared rows with a switch: each is one tap, and a screen reader hears it as a switch. */
@RunWith(AndroidJUnit4::class)
class SwitchRowsTest {
    @get:Rule
    val compose = createComposeRule()
    private var on by mutableStateOf(false)

    private fun row(title: String) = compose.onNode(isToggleable() and hasText(title))

    @Test
    fun everyRowIsHeardAsASwitchAndATapTogglesIt() {
        compose.setContent {
            KolahalTheme {
                Column {
                    SwitchRow("With a line", "Its line", on) { on = it }
                    SwitchRow("With content", on, { on = it }) { Text("Its content") }
                    PlainSwitchRow("Plain", on) { on = it }
                }
            }
        }
        for (title in listOf("With a line", "With content", "Plain")) {
            row(title).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            row(title).assertIsOff().performClick()
            row(title).assertIsOn().performClick()
        }
    }

    /** A plain row says why it is off under its label, and takes no tap. */
    @Test
    fun aPlainRowThatIsOffLimitsTakesNoTap() {
        compose.setContent {
            KolahalTheme { PlainSwitchRow("Plain", on, detail = "Needs something first", enabled = false) { on = it } }
        }
        row("Plain").assert(hasText("Needs something first")).assertIsNotEnabled().performClick()
        row("Plain").assertIsOff()
    }
}
