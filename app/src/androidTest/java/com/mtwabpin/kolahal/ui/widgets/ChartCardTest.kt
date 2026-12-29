// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

/** What a chart's 2×2 card, 196 by 196 dp, writes in a look. */
@RunWith(AndroidJUnit4::class)
class ChartCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(spec: WidgetSpec, look: WidgetLook) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetLook provides look) {
                    Box(Modifier.width(196.dp)) {
                        WidgetCard(title = spec.base.title.orEmpty(), height = 196.dp, spec = spec, note = null, description = "")
                    }
                }
            }
        }
    }

    /** A habit's week that ended before this one began: its own days are on the leaves, and none of it is "this week". */
    @Test
    fun aFlowerShowsTheWeekOfItsLastDay() {
        val today = LocalDate.now()
        val first = DotCalendar.firstDay(Locale.getDefault())
        val last = today.minusDays(DotCalendar.column(today.dayOfWeek, first) + 1L)
        show(
            WidgetSpec.Chart(WidgetBase(title = "Run"), listOf(1f, 0f, 1f, 1f, 0f, 1f, 1f), style = "dots", last = last.toString()),
            WidgetLook.SHAPE,
        )
        compose.onNodeWithText("5", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("of 7", useUnmergedTree = true).assertIsDisplayed()
    }
}
