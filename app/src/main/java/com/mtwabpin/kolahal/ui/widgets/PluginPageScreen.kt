// LAST_UPDATED: [2026-12-12 Sat 00:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.FadeText
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.ui.forms.FormHost
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSize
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
 * - The top bar has Back, the page's title and, under it, the plugin's title, which the plugin can't
 *   set, before the page's subtitle ([PluginOwner.subtitle]). While the first run loads, the title is
 *   the plugin's.
 * - The cards, top to bottom at the page's width, each as tall as its size makes it on the widgets
 *   page, in the Plain look. A list with more rows than its size holds is as tall as they need, and
 *   shows every one ([pageListDp]): the page scrolls. A tap on one with an action, or on a row or a
 *   button inside it, runs the plugin again ([TerminalViewModel.pluginPageTap]).
 * - The buttons in one row at the bottom, within reach of a thumb: the same tonal button each, of
 *   one width. One with a form opens its sheet over the page ([FormHost]).
 * - While the first run loads, a loading indicator in the middle; while a run the page started is
 *   on, a wavy line under the top bar.
 * - The loading indicator cross-fades into the cards. A run that changes the page in place
 *   cross-fades each card, the title and the buttons that changed; a card that comes or goes fades,
 *   and the others slide to their places. What didn't change stays still.
 * - Back leaves the page, and a run it waits for doesn't open it again ([TerminalViewModel.leavePluginPage]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PluginPageScreen(vm: TerminalViewModel) {
    val state = vm.pluginPage.value
    val page = state?.page
    val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
    val plugin = state?.let { PluginOwner.title(it.script, scripts) }.orEmpty()
    // Busy on the first page: Back is the page's, so the run it waits for doesn't open it again.
    BackHandler(enabled = !LocalFirstPage.current || state?.busy == true) { vm.leavePluginPage(state) }
    val onTap: (WidgetTap) -> Unit = { t -> if (state != null) vm.pluginPageTap(state, t) }
    GuiTheme {
        val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { FadeText(page?.title ?: plugin) },
                    subtitle = page?.let { p -> { FadeText(PluginOwner.subtitle(plugin, p.title, p.subtitle)) } },
                    navigationIcon = { BackButton { vm.leavePluginPage(state) } },
                )
            },
            bottomBar = { page?.buttons?.takeIf { it.isNotEmpty() }?.let { PageButtons(it, onTap) } },
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                Crossfade(page != null, animationSpec = fade, label = "loaded") { loaded ->
                    Box(Modifier.fillMaxSize()) {
                        // The indicator stays while it fades out over the cards coming in.
                        if (!loaded) {
                            if (state?.busy == true || page != null) LoadingIndicator(
                                Modifier
                                    .align(Alignment.Center)
                                    .testTag(PAGE_LOADING_TAG)
                            )
                        } else if (state != null && page != null) PageCards(state, page.cards, padding, onTap)
                    }
                }
                AnimatedVisibility(
                    page != null && state?.busy == true,
                    enter = fadeIn(fade),
                    exit = fadeOut(fade),
                ) {
                    LinearWavyProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = padding.calculateTopPadding())
                    )
                }
            }
        }
        FormHost(vm)
    }
}

/** The page's [cards], top to bottom, between the bars' [padding]. */
@Composable
private fun PageCards(state: PluginPageState, cards: List<PageCard>, padding: PaddingValues, onTap: (WidgetTap) -> Unit) {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val clock24 = rememberClock24()
    val zone = remember { ZoneId.systemDefault() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageDp = (maxWidth - SIDE * 2).value.toInt()
        // Pictures are fetched as on the widgets page, from the hosts the plugin may reach. A list
        // draws every row ([LocalAllRows]).
        CompositionLocalProvider(
            LocalWidgetsShown provides true,
            LocalPictureScript provides state.script,
            LocalAllRows provides true,
        ) {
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
                // A card's place is its key: a run that changes the page cross-fades the card in each place
                // whose content changed, and takes its new height over the same time.
                animatedItemsIndexed(cards, key = { i, _ -> i }) { i, shownCard ->
                    AnimatedContent(
                        shownCard,
                        transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
                        label = "card",
                    ) { card ->
                        val spec = card.spec
                        val title = spec.base.title ?: state.page?.title.orEmpty()
                        val now = remember(spec) { System.currentTimeMillis() / 1000 }
                        val description = remember(spec, title, clock24) { WidgetWords.description(title, spec, now, zone, clock24) }
                        val tap = spec.base.tap
                        val sizeDp = WidgetSizes.heightDp(card.size, pageDp)
                        val heightDp = if (spec is WidgetSpec.Rows) {
                            pageListDp(spec, sizeDp, pageDp, WidgetSizes.heightDp(WidgetSize.S4X2, pageDp))
                        } else sizeDp
                        WidgetCard(
                            title = title,
                            height = heightDp.dp,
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
}

/**
 * The page's [buttons] in one row at the bottom: one tonal button each, of one width, with its icon
 * when it has one. A label too long for its share ends in "…".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageButtons(buttons: List<WidgetSpec.Button>, onTap: (WidgetTap) -> Unit) {
    val size = ButtonDefaults.MediumContainerHeight
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        // New buttons from a run cross-fade with the ones before.
        AnimatedContent(buttons, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "buttons") { shown ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                shown.forEachIndexed { i, b ->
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
}

/**
 * Whose page or form it is, in words the plugin can't set: a page's top bar and a form's sheet name
 * the plugin, so a page titled "Settings" doesn't pass for one of Kolahal's. Pure.
 */
internal object PluginOwner {
    /** The plugin [name]'s title, as the Plugins tab shows it: its `@title`, else its name. [scripts] as the view model reads them. */
    fun title(name: String, scripts: Map<String, WidgetScript>?): String =
        scripts?.get(name)?.title?.takeIf { it.isNotBlank() } ?: name

    /**
     * The line under a page's [title]: the [plugin]'s title, a middle dot and the page's [subtitle]
     * ("Habit streak · December 2026"). The plugin's title alone when there is no subtitle, or the
     * subtitle is the plugin's title; the subtitle alone when the page's title already is the
     * plugin's.
     */
    fun subtitle(plugin: String, title: String, subtitle: String?): String = when {
        subtitle.isNullOrBlank() || same(subtitle, plugin) -> plugin
        same(title, plugin) -> subtitle
        else -> "$plugin · $subtitle"
    }

    /**
     * The line under a form's [title] when a page or a widget opened it: the [plugin]'s title. Null
     * when the form's title already is the plugin's.
     */
    fun formLine(plugin: String, title: String): String? = plugin.takeUnless { same(title, plugin) }

    /** Two names that read the same: with other spaces around them, or other capitals. */
    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)
}

/** The room at the page's sides, and between two cards: the widgets page's. */
private val SIDE = 16.dp
private val GAP = WidgetLayout.GAP_DP.dp
