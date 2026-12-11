// LAST_UPDATED: [2026-12-11 Fri 18:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.ui.forms.FormHost
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.time.ZoneId

/** The test tag of a plugin page's card [index], from 0. */
internal fun pageCardTag(index: Int) = "plugin-page-card-$index"

/** The test tag of a plugin page's button [index], from 0. */
internal fun pageButtonTag(index: Int) = "plugin-page-button-$index"

/** The test tag of the loading indicator of a plugin page whose first run is on. */
internal const val PAGE_LOADING_TAG = "plugin-page-loading"

/**
 * A plugin's page ([Screen.PLUGIN_PAGE][com.mtwabpin.kolahal.terminal.Screen.PLUGIN_PAGE]), in the
 * pages' window: what `page.show` gave ([com.mtwabpin.kolahal.widgets.PluginPage]).
 * - The top bar has Back, the page's title and its subtitle.
 * - The cards, top to bottom at the page's width, each as tall as its size makes it on the widgets
 *   page, in the Plain look. A tap on one with an action, or on a row or a button inside it, runs the
 *   plugin again ([TerminalViewModel.pluginPageTap]).
 * - The buttons in one row at the bottom, within reach of a thumb: the same tonal button each, of
 *   one width. One with a form opens its sheet over the page ([FormHost]).
 * - While the first run loads, a loading indicator in the middle; while a run the page started is
 *   on, a wavy line under the top bar.
 * - Back leaves the page, and a run it waits for doesn't open it again ([TerminalViewModel.leavePluginPage]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PluginPageScreen(vm: TerminalViewModel) {
    val state = vm.pluginPage.value
    val page = state?.page
    // Busy on the first page: Back is the page's, so the run it waits for doesn't open it again.
    BackHandler(enabled = !LocalFirstPage.current || state?.busy == true) { vm.leavePluginPage(state) }
    val onTap: (WidgetTap) -> Unit = { t -> if (state != null) vm.pluginPageTap(state, t) }
    GuiTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { Text(page?.title ?: state?.script.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = page?.subtitle?.let { s -> { Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    navigationIcon = { BackButton { vm.leavePluginPage(state) } },
                )
            },
            bottomBar = { page?.buttons?.takeIf { it.isNotEmpty() }?.let { PageButtons(it, onTap) } },
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                if (page == null) {
                    if (state?.busy == true) LoadingIndicator(
                        Modifier
                            .align(Alignment.Center)
                            .testTag(PAGE_LOADING_TAG)
                    )
                } else PageCards(state, page.cards, padding, onTap)
                if (page != null && state?.busy == true) LinearWavyProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = padding.calculateTopPadding())
                )
            }
        }
        FormHost(vm)
    }
}

/** The page's [cards], top to bottom, between the bars' [padding]. */
@Composable
private fun PageCards(state: PluginPageState, cards: List<PageCard>, padding: PaddingValues, onTap: (WidgetTap) -> Unit) {
    val context = LocalContext.current
    val clock24 = remember { Config.get(context)[Keys.CLOCK_24H] }
    val zone = remember { ZoneId.systemDefault() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageDp = (maxWidth - SIDE * 2).value.toInt()
        // Pictures are fetched as on the widgets page, from the hosts the plugin may reach.
        CompositionLocalProvider(LocalWidgetsShown provides true, LocalPictureScript provides state.script) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = SIDE,
                    end = SIDE,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(GAP),
            ) {
                itemsIndexed(cards) { i, card ->
                    val spec = card.spec
                    val title = spec.base.title ?: state.page?.title.orEmpty()
                    val now = remember(spec) { System.currentTimeMillis() / 1000 }
                    val description = remember(spec, title) { WidgetWords.description(title, spec, now, zone, clock24) }
                    val tap = spec.base.tap
                    WidgetCard(
                        title = title,
                        height = WidgetSizes.heightDp(card.size, pageDp).dp,
                        spec = spec,
                        note = null,
                        description = description,
                        modifier = Modifier.testTag(pageCardTag(i)),
                        onClick = tap?.let { t -> { onTap(t) } },
                        onClickLabel = tap?.label,
                        onTap = onTap,
                    )
                }
            }
        }
    }
}

/**
 * The page's [buttons] in one row at the bottom: one tonal button each, of one width, with its icon
 * when it has one. A label too long for its share ends in "…".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageButtons(buttons: List<WidgetSpec.Button>, onTap: (WidgetTap) -> Unit) {
    val size = ButtonDefaults.MediumContainerHeight
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            buttons.forEachIndexed { i, b ->
                FilledTonalButton(
                    onClick = { onTap(b.tap) },
                    shapes = ButtonDefaults.shapesFor(size),
                    contentPadding = ButtonDefaults.contentPaddingFor(size, hasStartIcon = b.icon != null),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = size)
                        .testTag(pageButtonTag(i)),
                ) {
                    b.icon?.let { icon ->
                        WidgetIconText(icon, ButtonDefaults.textStyleFor(size), size = ButtonDefaults.iconSizeFor(size))
                        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
                    }
                    Text(b.label, style = ButtonDefaults.textStyleFor(size), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The room at the page's sides, and between two cards: the widgets page's. */
private val SIDE = 16.dp
private val GAP = WidgetLayout.GAP_DP.dp
