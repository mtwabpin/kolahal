// LAST_UPDATED: [2026-12-24 Thu 20:23]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.wallpaper.PictureParams
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The rows of a shader's parameters on a panel over a picture ([ShaderParamRows]), as wide as on a small phone. */
@RunWith(AndroidJUnit4::class)
class ShaderParamRowsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    private val params = ShaderMeta.parse(
        "// @name Rows\n" +
            "// @param day 0.0..2.0 = 0.0 Today against a usual day @follow screen.usual\n" +
            "// @param charge 0.0..1.0 = 0.0 Level @follow battery\n",
    ).ownParams

    /** The rows on the panel of a window 360 dp wide, which is 8 dp from its sides, with the text [font] times as large. */
    private fun show(font: Float = 1f) {
        val phone = ShaderValues.Phone(0.5f, false, LocalTime.NOON)
        val target = PictureParams(app, "zz-rows", phone) { LocalTime.NOON }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                KolahalTheme { Box(Modifier.requiredWidth(344.dp)) { ShaderParamRows("zz-rows", params, target, plain = true) } }
            }
        }
    }

    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun words(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The laid out words of the Follow button of [param]. */
    private fun button(param: String): TextLayoutResult {
        val node = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag("follow $param")), useUnmergedTree = true,
        ).fetchSemanticsNode()
        val results = ArrayList<TextLayoutResult>()
        compose.runOnUiThread { node.config[SemanticsActions.GetTextLayoutResult].action!!(results) }
        return results.single()
    }

    /** Whether every letter of [text] shows, in lines no wider than the room they have. */
    private fun assertWhole(what: String, text: TextLayoutResult) {
        val last = text.lineCount - 1
        assertEquals("$what: letters that show", text.layoutInput.text.length, text.getLineEnd(last, visibleEnd = true))
        for (line in 0..last) {
            val wide = text.getLineRight(line) - text.getLineLeft(line)
            assertTrue("$what: line $line is $wide wide in ${text.size.width}", wide <= text.size.width + 1f)
        }
    }

    /** A long button is whole, under its parameter's name, which has its line with the value; a short one is beside its name. */
    @Test
    fun aLongButtonIsUnderTheName() {
        show()
        val name = words("Today against a usual day")
        val chip = bounds("follow day")
        assertTrue("the button $chip isn't under the name $name", chip.top >= name.bottom - 1f)
        assertEquals("the button starts where the name does", name.left, chip.left, 1f)
        assertTrue("the bar isn't under the button", bounds("value day").top >= chip.bottom - 1f)
        assertWhole("the long button", button("day"))
        assertEquals("the short button's line", words("Level").center.y, bounds("follow charge").center.y, 2f)
        assertWhole("the short button", button("charge"))
    }

    /** With large text the words are whole too. */
    @Test
    fun theButtonsAreWholeWithLargeText() {
        show(font = 1.5f)
        assertWhole("the long button", button("day"))
        assertWhole("the short button", button("charge"))
    }
}
