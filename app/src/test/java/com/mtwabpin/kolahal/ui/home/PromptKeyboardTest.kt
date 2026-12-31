// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the prompt asks of the on-screen keyboard ([promptKeyboard]). */
class PromptKeyboardTest {
    @Test
    fun aPasswordsFieldOnlyWithoutSuggestionsAndScreenReader() {
        assertEquals(KeyboardType.Password, promptKeyboard(suggestions = false, screenReader = false).keyboardType)
        assertEquals(KeyboardType.Text, promptKeyboard(suggestions = false, screenReader = true).keyboardType)
        assertEquals(KeyboardType.Text, promptKeyboard(suggestions = true, screenReader = false).keyboardType)
        assertEquals(KeyboardType.Text, promptKeyboard(suggestions = true, screenReader = true).keyboardType)
    }

    /** A screen reader turns no corrections on, and Enter runs the line either way. */
    @Test
    fun correctionsFollowTheSettingAlone() {
        for (reader in listOf(false, true)) {
            assertEquals(false, promptKeyboard(suggestions = false, screenReader = reader).autoCorrectEnabled)
            assertEquals(true, promptKeyboard(suggestions = true, screenReader = reader).autoCorrectEnabled)
            assertEquals(ImeAction.Go, promptKeyboard(suggestions = false, screenReader = reader).imeAction)
        }
    }
}
