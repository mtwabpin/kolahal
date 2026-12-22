// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The cards of one figure in a card one cell wide and four rows tall, 88 by 376 dp: a stat, a
 * progress, a chart and a text have their important words in every look, inside the card.
 */
@RunWith(AndroidJUnit4::class)
class NarrowFiguresCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.BOLD, WidgetLook.SPLIT, WidgetLook.SHAPE)

    private val weather = WidgetSpec.Stat(
        WidgetBase(title = "Tokyo"),
        "18°",
        label = "Cloudy",
        more = listOf(WidgetSpec.Small("62%", "Humidity"), WidgetSpec.Small("9 km/h", "Wind")),
    )

    private var card by mutableStateOf<Pair<WidgetSpec, WidgetLook>>(weather to WidgetLook.PLAIN)

    @Before
    fun setUp() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    val (spec, look) = card
                    CompositionLocalProvider(LocalWidgetLook provides look) {
                        Box(Modifier.width(88.dp)) {
                            WidgetCard(title = spec.base.title.orEmpty(), height = 376.dp, spec = spec, note = null, description = "")
                        }
                    }
                }
            }
        }
    }

    /** Each of [words] is drawn in [spec]'s card in each of [looks], with a size, and inside the card. */
    private fun has(spec: WidgetSpec, vararg words: String, looks: List<WidgetLook> = this.looks) {
        for (look in looks) {
            card = spec to look
            compose.waitForIdle()
            val right = with(compose.density) { 88.dp.toPx() } + 1f
            val bottom = with(compose.density) { 376.dp.toPx() } + 1f
            for (word in words) {
                val drawn = compose.onAllNodes(hasText(word), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
                assertTrue("$look: $word", drawn.any { it.width > 0f && it.height > 0f })
                assertTrue("$look: $word at $drawn", drawn.all { it.left >= 0f && it.right <= right && it.bottom <= bottom })
            }
        }
    }

    @Test
    fun aStatHasItsLabelAndItsSmallerValues() = has(weather, "18°", "Cloudy", "62%", "Humidity", "Wind")

    @Test
    fun aUnitThatIsAWordIsUnderTheValue() =
        has(WidgetSpec.Stat(WidgetBase(title = "Site"), "1,284", unit = "visits", label = "Today"), "1,284", "visits", "Today")

    @Test
    fun aRingHasItsLabel() =
        has(WidgetSpec.Progress(WidgetBase(title = "Book"), value = 68f, max = 100f, label = "of the pages"), "of the pages")

    @Test
    fun severalBarsHaveTheirLabels() {
        val disk = WidgetSpec.Progress(
            WidgetBase(title = "Disk"),
            value = 0f,
            max = 1f,
            items = listOf("Photos", "Apps", "Music", "Other").mapIndexed { i, it -> WidgetSpec.Bar(it, i + 1f, 5f, null, null) },
        )
        has(disk, "Photos", "Apps", "Music", "Other")
        has(disk.copy(style = "rings"), "Photos", "Apps", "Music", "Other")
    }

    @Test
    fun aGaugeHasItsValueItsUnitAndItsWord() = has(
        WidgetSpec.Progress(WidgetBase(title = "Air"), value = 118f, max = 300f, label = "Fair", style = "gauge", unit = "US AQI"),
        "118", "US AQI", "Fair",
    )

    @Test
    fun stagesHaveTheirNamesAndDetails() = has(
        WidgetSpec.Progress(
            WidgetBase(title = "Parcel"),
            value = 0.4f,
            max = 1f,
            stages = listOf("Ordered", "Shipped", "Nearby", "Delivered"),
            stage = 3,
            details = listOf("Mon", "Tue", "Today"),
        ),
        "Nearby", "Ordered", "Delivered", "Tue",
    )

    @Test
    fun aChartHasItsLabelAndItsLastDay() = has(
        WidgetSpec.Chart(
            WidgetBase(title = "Walks"),
            listOf(3f, 5f, 4f, 6f, 8f),
            style = "bars",
            value = "26",
            label = "Kilometers this week",
            labels = listOf("Thu", "Today"),
        ),
        "26", "Kilometers this week", "Today",
    )

    @Test
    fun aTextHasItsCaption() =
        has(WidgetSpec.Text(WidgetBase(title = "Word"), "Petrichor", "Rain on dry earth"), "Rain on dry earth", looks = listOf(WidgetLook.PLAIN, WidgetLook.SPLIT))
}
