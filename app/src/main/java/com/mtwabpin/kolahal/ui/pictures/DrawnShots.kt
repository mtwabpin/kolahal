// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.terminal.LineModel
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.terminal.buildRows
import com.mtwabpin.kolahal.terminal.gapAbove
import com.mtwabpin.kolahal.terminal.lineTimeFormat
import com.mtwabpin.kolahal.ui.home.LocalScriptIcons
import com.mtwabpin.kolahal.ui.home.LogLine
import com.mtwabpin.kolahal.ui.home.rememberLineIndents
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.widgets.LocalContentSetAt
import com.mtwabpin.kolahal.ui.widgets.LocalPictureScript
import com.mtwabpin.kolahal.ui.widgets.LocalWidgetLook
import com.mtwabpin.kolahal.ui.widgets.LocalWidgetsShown
import com.mtwabpin.kolahal.ui.widgets.PluginPageStill
import com.mtwabpin.kolahal.ui.widgets.WidgetCard
import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.time.ZoneId
import java.util.Locale

/** The room around a widget in its picture, in the color of the page it is on. */
private const val AROUND_DP = 4

/**
 * One [shot] of [plan] as its picture has it, and nothing beside it. [context] has the pictures' own screen ([pictureConfiguration]), and [onPlaced] is told where the
 * picture is in the window, in pixels. A page takes the whole window.
 */
@Composable
internal fun DrawnShot(plan: PicturePlan, shot: PicturePlan.Shot, context: Context, onPlaced: (IntRect) -> Unit) {
    CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides context.resources.configuration,
        LocalDensity provides Density(PicturePlan.DENSITY.toFloat(), 1f),
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalPictureScript provides plan.plugin,
    ) {
        KolahalTheme {
            Box(Modifier.fillMaxSize().background(Term.bg)) {
                val placed = Modifier.onGloballyPositioned { at -> onPlaced(IntRect(at.positionInRoot().round(), at.size)) }
                when (shot) {
                    is PicturePlan.Shot.Page -> Box(placed.fillMaxSize()) {
                        val state = remember(shot) { PluginPageState(plan.plugin, shot.args, shot.page, shownAt = System.currentTimeMillis()) }
                        PluginPageStill(state, plan.title)
                    }

                    is PicturePlan.Shot.Widget -> DrawnWidget(shot, placed)
                    is PicturePlan.Shot.Command -> DrawnLines(plan, shot, placed)
                }
            }
        }
    }
}

/** A widget at its size on the pictures' screen, as a widgets page draws it. */
@Composable
private fun DrawnWidget(shot: PicturePlan.Shot.Widget, modifier: Modifier) = GuiTheme {
    val pageDp = PicturePlan.WIDTH_DP - 2 * WidgetLayout.GAP_DP
    CompositionLocalProvider(
        LocalWidgetsShown provides true,
        LocalWidgetLook provides WidgetLook.PLAIN,
        LocalContentSetAt provides shot.setAt,
    ) {
        Box(modifier.background(Term.bg).padding(AROUND_DP.dp)) {
            Box(Modifier.width(WidgetLayout.widthDp(pageDp, shot.size.span).dp)) {
                WidgetCard(
                    title = shot.title,
                    height = WidgetSizes.heightDp(shot.size, pageDp).dp,
                    spec = shot.spec,
                    note = null,
                    description = remember(shot) {
                        WidgetWords.description(shot.title, shot.spec, System.currentTimeMillis() / 1000, ZoneId.systemDefault(), clock24 = true)
                    },
                )
            }
        }
    }
}

/** A typed line and what it printed, as the log draws them, across the pictures' screen. What is under [PicturePlan.LINES_DP] is cut off. */
@Composable
private fun DrawnLines(plan: PicturePlan, shot: PicturePlan.Shot.Command, modifier: Modifier) {
    val context = LocalContext.current
    val config = remember { Config.get(context) }
    val rows = remember(shot) { buildRows(shot.lines).filterIsInstance<LogRow.Entry>() }
    val times = remember { lineTimeFormat(config[Keys.CLOCK_24H]) }
    val indents = rememberLineIndents()
    CompositionLocalProvider(LocalScriptIcons provides (plan.icon?.let { mapOf(plan.plugin to it) } ?: emptyMap())) {
        Box(modifier.fillMaxWidth().heightIn(max = PicturePlan.LINES_DP.dp).clipToBounds().background(Term.bg)) {
            Column(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).padding(12.dp)) {
                rows.forEachIndexed { i, row ->
                    LogLine(
                        row = row,
                        timeMode = TimeMode.OFF,
                        timeFormat = times,
                        dim = false,
                        topGap = if (i > 0 && gapAbove(row) == LineModel.Gap.GROUP) config[Keys.LOG_SPACING].dp else 0.dp,
                        itemGap = if (gapAbove(row) == LineModel.Gap.ITEM) config[Keys.LOG_ITEM_SPACING].dp else 0.dp,
                        indents = indents,
                        highlighted = false,
                        apps = { emptyList() },
                        onTap = {},
                        onLongPress = {},
                        onAppTap = {},
                        onAppLongPress = {},
                    )
                }
            }
        }
    }
}

/** The screen every picture is drawn for, whatever the phone's is: 412 x 915 dp at density 2, English, dark, at font size 1. */
internal fun pictureConfiguration(base: Configuration) = Configuration(base).apply {
    densityDpi = PicturePlan.DENSITY * 160
    fontScale = 1f
    screenWidthDp = PicturePlan.WIDTH_DP
    screenHeightDp = PicturePlan.HEIGHT_DP
    smallestScreenWidthDp = PicturePlan.WIDTH_DP
    orientation = Configuration.ORIENTATION_PORTRAIT
    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
    setLocale(Locale.US)
    setLayoutDirection(Locale.US)
}

/**
 * What has to be drawn before a shot is a picture: how many of its parts come only some time after they are placed. A stat's scene
 * ([grounds]) may never come: its card is plain where the shader isn't installed.
 */
internal class Awaited(val scenes: Int, val grounds: Int, val pictures: Int, val web: Int) {
    companion object {
        /** For [shot]. [placed]: the cards of a page that are on its first screen, by their place; those under it aren't made at all. */
        fun of(shot: PicturePlan.Shot, placed: (card: Int) -> Boolean): Awaited {
            val specs = when (shot) {
                is PicturePlan.Shot.Page -> shot.page.cards.filterIndexed { i, _ -> placed(i) }.map { it.spec }
                is PicturePlan.Shot.Widget -> listOf(shot.spec)
                is PicturePlan.Shot.Command -> emptyList()
            }
            val shaders = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            return Awaited(
                scenes = if (shaders) specs.count { it is WidgetSpec.Shader } else 0,
                grounds = if (shaders) specs.count { it is WidgetSpec.Stat && it.scene != null } else 0,
                pictures = specs.count { it is WidgetSpec.Image },
                // An older Android shows the words in its place.
                web = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) specs.count { it is WidgetSpec.Web } else 0,
            )
        }
    }
}
