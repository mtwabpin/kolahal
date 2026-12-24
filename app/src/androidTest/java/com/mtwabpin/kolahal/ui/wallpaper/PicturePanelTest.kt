// LAST_UPDATED: [2026-12-24 Thu 16:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.rememberStepAside
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What is over a picture ([PictureOver]) or beside it ([PictureBeside]), which nothing around it gives a text color. */
@RunWith(AndroidJUnit4::class)
class PicturePanelTest {
    @get:Rule
    val compose = createComposeRule()

    /** Words without a color of their own are in the theme's, not black on a dark panel. */
    @Test
    fun wordsHaveTheThemesColor() {
        val seen = HashMap<String, Color>()
        var wanted = Color.Unspecified
        compose.setContent {
            KolahalTheme {
                wanted = MaterialTheme.colorScheme.onSurface
                val part: (String) -> @Composable (Modifier) -> Unit = { name -> { seen[name] = LocalContentColor.current } }
                val aside = rememberStepAside(MaterialTheme.colorScheme.surfaceContainer)
                for (place in listOf(PicturePlace.FOOT, PicturePlace.END)) PictureOver(
                    place, 400.dp, 800.dp, shown = true, aside, part("$place top"), part("$place panel"), part("$place message"),
                )
                val beside = PicturePlace.BESIDE
                PictureBeside(beside, 0.5f, picture = {}, part("$beside top"), part("$beside panel"), part("$beside message")) { part("$beside buttons")(Modifier) }
            }
        }
        compose.runOnIdle {
            assertEquals(10, seen.size)
            seen.forEach { (name, color) -> assertEquals(name, wanted, color) }
        }
    }
}
