// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.material3.Text
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A sheet and a dialog are windows of their own, outside their activity's exclusion from autofill
 * ([com.mtwabpin.kolahal.AutofillOff]): their text fields hold nothing to fill all the same ([noAutofill]),
 * so focusing one starts no autofill session.
 */
@RunWith(AndroidJUnit4::class)
class NoAutofillSheetTest {
    @get:Rule
    val compose = createComposeRule()

    /** The text fields showing, [count] of them: none has anything to fill, nor a hint of what. */
    private fun assertFieldsHoldNothingToFill(count: Int) {
        compose.waitForIdle()
        val fields = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(count, fields.size)
        fields.forEach {
            assertEquals(ContentDataType.None, it.config.getOrNull(SemanticsProperties.ContentDataType))
            assertNull(it.config.getOrNull(SemanticsProperties.ContentType))
        }
    }

    @Test
    fun aSheetsSearchFieldIsKeptFromAutofill() {
        compose.setContent {
            KolahalTheme {
                GuiSheet(onDismiss = {}) {
                    Text("Llsheet")
                    SearchField(query = "", onQuery = {}, placeholder = "Search")
                }
            }
        }
        compose.onNodeWithText("Llsheet").assertIsDisplayed()
        assertFieldsHoldNothingToFill(1)
    }

    @Test
    fun aDialogsFieldIsKeptFromAutofill() {
        compose.setContent {
            KolahalTheme {
                TypeValueDialog(
                    title = "Llvalue",
                    value = "12",
                    range = "0 to 100",
                    decimals = false,
                    read = { it.toIntOrNull() },
                    onDismiss = {},
                    onApply = {},
                )
            }
        }
        compose.onNodeWithText("Llvalue").assertIsDisplayed()
        assertFieldsHoldNothingToFill(1)
    }
}
