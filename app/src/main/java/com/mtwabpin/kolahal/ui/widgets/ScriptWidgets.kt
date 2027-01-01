// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.WidgetAge
import com.mtwabpin.kolahal.terminal.WidgetCardActions
import com.mtwabpin.kolahal.terminal.WidgetFeed
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.MAX_LAYOUT_PX
import com.mtwabpin.kolahal.ui.home.networkIcon
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.AgendaDays
import com.mtwabpin.kolahal.widgets.CardCorners
import com.mtwabpin.kolahal.widgets.CardScenes
import com.mtwabpin.kolahal.widgets.DrawnCard
import com.mtwabpin.kolahal.widgets.MediaArt
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetColors
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetSpecs
import com.mtwabpin.kolahal.widgets.WidgetState
import com.mtwabpin.kolahal.widgets.WidgetStates
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * True while the widgets page is the page in view: home's pager has settled on it. Home keeps the
 * page composed beside the log, so "composed" does not mean "seen". A card is filled (its first run,
 * a run for old content) and its picture fetched only while this is true.
 */
val LocalWidgetsShown = compositionLocalOf { false }

/**
 * The name of the script whose widget this is, for its pictures: they come only from the hosts its
 * `@connects` lists ([com.mtwabpin.kolahal.ui.home.LogImages.load]). Null for a built-in widget.
 */
val LocalPictureScript = compositionLocalOf<String?> { null }

/**
 * True while some of this card is on screen. The widgets page scrolls, so a card below the fold is
 * on the page that is in view, but nobody sees it. The page sets it for each card; elsewhere a card
 * counts as on screen.
 */
val LocalCardOnScreen = compositionLocalOf { true }

/**
 * True while this card can be seen: the widgets page is in view ([LocalWidgetsShown]) and the card
 * is on screen ([LocalCardOnScreen]). Things that move (the loading shape, a wave, the seconds of a
 * countdown, a clock or a song) and a card's runs (its first, one for old content, `refresh`) go on
 * only while this is true.
 */
@Composable
internal fun cardSeen(): Boolean = LocalWidgetsShown.current && LocalCardOnScreen.current

/**
 * The long-press of the card around a kind's content, or null when the card takes none. A part of
 * the content with a tap of its own (a list's row) takes the press before the card does, so it
 * hands a long-press on to this.
 */
internal val LocalCardLongPress = compositionLocalOf<(() -> Unit)?> { null }

/**
 * True for a card on a plugin's page ([PluginPageScreen]), false on the widgets page. Everything a
 * card draws differently on a page asks here, so the widgets page stays as it is:
 * - a list is no card there but a heading over a group of rows ([pageList]);
 * - a text is a paragraph of every line, a stat shows every value, its label under the value, and an
 *   agenda every event ([pageTextDp], [pageStatDp], [pageAgendaDp]); a text and an agenda
 *   lay out large at any height ([growsOnPage]);
 * - a chart names its points along the bottom, calls out its highest (a line its lowest too), and a
 *   finger on it picks a point ([ChartBody]); dots write each day under its dot where there is room,
 *   and a finger picks one ([DotsBody]);
 * - each switch is a row over the whole card ([PageTogglesCard]);
 * - a card's name is its own title, and a card without one has no name ([WidgetCard]).
 * A picture that shows whole is as tall as its shape through [LocalPagePictures], and a table
 * is as tall as its rows ([pageTableDp]).
 */
internal val LocalOnPage = compositionLocalOf { false }

/**
 * Which of a plugin's pages a card is on. A card of the same kind in the same place stays the same one as the page
 * turns, so what you set on it alone (how far a table is scrolled) starts afresh with another key. The args of the
 * run that showed the page don't tell: a switch's run changes the page and shows it with the switch's args.
 * - [turn]: moves with previous, next and views ([com.mtwabpin.kolahal.terminal.PluginPageState.turn]).
 * - [title]: another one is another page too, as after a tap on a row that shows its page in this one's place.
 */
internal data class PageKey(val turn: Int, val title: String?, val opening: Int = 0)

/** The [PageKey] of the page a card is on; the same one everywhere else. */
internal val LocalPageKey = compositionLocalOf { PageKey(0, null) }

/**
 * Whether a card of [spec] on a plugin's page is as tall as its content: a table, a text, an agenda or switches.
 * [WidgetCard] lays such a card out as a large one at any height, the layout its height was counted
 * for. A stat is not one: it keeps its wide layout while every value fits in it ([pageStatDp]).
 * There is no else: a new kind has to say it here, and one that grows needs its height in [PluginPageScreen] too.
 */
internal fun growsOnPage(spec: WidgetSpec?): Boolean = when (spec) {
    is WidgetSpec.Table, is WidgetSpec.Text, is WidgetSpec.Agenda, is WidgetSpec.Toggles -> true
    null, is WidgetSpec.Stat, is WidgetSpec.Rows, is WidgetSpec.Progress, is WidgetSpec.Chart, is WidgetSpec.Countdown,
    is WidgetSpec.Buttons, is WidgetSpec.Clock, is WidgetSpec.Image, is WidgetSpec.Versus, is WidgetSpec.Sky,
    is WidgetSpec.Tiles, is WidgetSpec.Columns, is WidgetSpec.Code, is WidgetSpec.Terminal, is WidgetSpec.Choice,
    is WidgetSpec.Counter, is WidgetSpec.Share, is WidgetSpec.Trip, is WidgetSpec.Deck, is WidgetSpec.Shader,
    is WidgetSpec.Web, is WidgetSpec.Contents, is WidgetSpec.Media -> false
}

/** The least height [WidgetSizes.box] lays out as large, in dp: a card that [growsOnPage] is laid out at this height or more. */
internal const val LARGE_LAYOUT_DP = 150

/**
 * The card's title, given to its content. No card has a title line, so the content shows the title
 * small where it doesn't say what it is itself ([CardName]): a list, a text, a countdown, a number
 * with no label. A ring card writes it beside the ring. Null in a small Plain or Tonal box, and on a
 * plugin's page for a card without a title of its own ([LocalOnPage]).
 */
internal val LocalUntitled = compositionLocalOf<String?> { null }

/**
 * When the card's content was set, in milliseconds since 1970, or 0 when not known. A chart of dots
 * takes its last day from it, so yesterday's days stay under their own weekdays until the next run
 * brings today's.
 */
internal val LocalContentSetAt = compositionLocalOf { 0L }

/** What a card shows when it has no content to draw. */
internal enum class CardNote {
    /** The stored state is not read yet. The card stays empty for a moment. */
    WAITING,

    /** Nothing is stored yet, and a run is on its way. */
    LOADING,

    /** The script showed nothing, or cleared its widget. */
    NOTHING,

    /**
     * Nothing is stored, and no run ended within [LOADING_MS]: the first run hasn't come. Not
     * [NOTHING], which says the script cleared its widget.
     */
    NOT_LOADED,

    /** As [NOT_LOADED], while the phone is offline and the script goes online: its run waits for a network. */
    NO_NETWORK,

    /** The last run failed and nothing is stored. The card shows the error's first line. */
    FAILED,

    /** The stored content can't be read, or nothing can fill this widget. */
    UNAVAILABLE,

    /** No script has the card's name any more: it was deleted. The card stays until you remove it. */
    REMOVED,

    /** The card's script is switched off. */
    OFF,

    /** The script has to be set up before it runs ([com.mtwabpin.kolahal.script.PluginSetups]). */
    NOT_SET_UP,

    /** The script is on, and its widget is switched off ([com.mtwabpin.kolahal.script.PluginParts]). */
    WIDGET_OFF,

    /** The script's code has no `@widget` line any more, so `widget.show` stores nothing. */
    NO_WIDGET,
}

/**
 * The note of a card whose script can't fill it, or null for a script that can.
 * - [read] is false while the view model has not read the scripts yet. Nothing is known then, and
 *   the card says nothing about its script.
 * - A null [script] means that no script has the name.
 * - A script without its `@widget` line can't fill a widget.
 * - A script whose widget you switched off ([com.mtwabpin.kolahal.script.PluginParts]) leaves its cards placed, saying so.
 * - A script that was never set up runs nothing before that.
 * Such a card asks for no runs: they would do nothing. A tap on it leads to where it is put right ([noteTap]).
 */
internal fun scriptNote(read: Boolean, script: WidgetScript?): CardNote? = when {
    !read -> null
    script == null -> CardNote.REMOVED
    !script.enabled -> CardNote.OFF
    script.widget == null -> CardNote.NO_WIDGET
    !script.widgetOn -> CardNote.WIDGET_OFF
    script.notSetUp -> CardNote.NOT_SET_UP
    else -> null
}

/**
 * The note of a script's card, or null when it shows [state]'s content.
 * - [missing] ([scriptNote]) comes first; with no [state] read yet the card waits a moment.
 * - Nothing stored and no run ended ([fresh]): the loading shape, until [gaveUp] after
 *   [LOADING_MS]. Then "Not loaded yet", or "Waiting for network" when [offline] (the script goes
 *   online and the phone has no network): its run waits for one. "Nothing to show" is only for a
 *   script that showed nothing or cleared its widget.
 */
internal fun contentNote(
    missing: CardNote?,
    state: WidgetState?,
    failure: String?,
    fresh: Boolean,
    gaveUp: Boolean,
    offline: Boolean,
): CardNote? = when {
    missing != null -> missing
    state == null -> CardNote.WAITING
    state.spec != null -> null
    // Something is stored, and it can't be read.
    state.hasContent -> CardNote.UNAVAILABLE
    failure != null -> CardNote.FAILED
    fresh && !gaveUp -> CardNote.LOADING
    fresh && offline -> CardNote.NO_NETWORK
    fresh -> CardNote.NOT_LOADED
    else -> CardNote.NOTHING
}

/**
 * Whether the phone has no network a run that goes online could use: none, or one without internet
 * ("wifi?", [DeviceStatus]). WorkManager holds such a run until there is one.
 */
@Composable
private fun offlineNow(context: Context): Boolean {
    val status = remember(context) { DeviceStatus.get(context).status }
    val network = status.collectAsStateWithLifecycle().value.network
    return network == "offline" || network.endsWith("?")
}

/**
 * The corners widgets.corners gives the card being drawn, where it takes them ([CardCorners.takenIn]);
 * null for the cards' own. [WidgetCard] provides it, for a surface inside that fills the card
 * ([CardCorners.inner]) and for Split's tiles ([SplitCorners]).
 */
internal val LocalCardCorners = staticCompositionLocalOf<CardCorners?> { null }

/**
 * Where a card tells whether it is one Material shape ([cardPolygon]): Arrange widgets draws the
 * outline of a card that is one with its own corners, not the ones widgets.corners gives.
 */
internal val LocalOneShape = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

/**
 * The corners of every card, from `widgets.corners` ([CardCorners]): null for the cards' own. A card is
 * drawn again only when the setting changes, not at every change of another setting.
 */
@Composable
internal fun rememberCardCorners(): CardCorners? {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { Config.get(context) }
    val read = { CardCorners.named(config[Keys.WIDGET_CORNERS]) }
    val changes = remember(config) { config.version.map { read() }.distinctUntilChanged() }
    return changes.collectAsStateWithLifecycle(remember(config) { read() }).value
}

/**
 * The card of a script widget, [height] tall and as wide as it is given. Call it inside [GuiTheme].
 * - It has its own opaque surface, so its text reads over any wallpaper.
 * - It draws [spec] for the box it gets ([WidgetSizes.box]), with no title line ([CardLayout]):
 *   the content names the card small where it needs to. On a plugin's page ([LocalOnPage]) a card
 *   as tall as its content ([growsOnPage]) draws the large layout at any height.
 * - With a [note], it shows that and not the content. [failure] is the text of [CardNote.FAILED].
 * - [footer] is the content's age, or "Failed 10:42": a large card's last line. With Last updated on
 *   ([WidgetWords.Footer.asked]) a wide card has it too where there is room ([UpdatedLine]).
 *   A small card has none. The script's footer ([WidgetBase.footer]) goes on the same line, before
 *   it ([UpdatedLine.footer]).
 * - [description] is the whole card for a screen reader, in one item. Rows with their own tap are
 *   items of their own inside it.
 * - [onClick] is a tap on the card and [onLongClick] a long-press. With a long-press and no tap, a
 *   tap that misses the card's own items does nothing. [onTap] gets the own action of a
 *   row, a button, a switch or an event. With all three null the card takes no touches (the Widgets screen).
 * - [menus] opens menus ([CardMenus]): with it, a long-press on a card whose spec has a menu
 *   ([WidgetBase.menu]) opens that, and so does one on a row or an event with its own. The card's
 *   button ([WidgetBase.button]) goes to the content's name line ([NameLine]), and taps through [onTap].
 * - [stamp] is a number that changes when the content was filled again, also with the same
 *   description: a script's card gives the time of its last run. A switch that waits for its script
 *   watches it ([KindBody]).
 * - [body] draws the content in place of [spec]'s kind, on a Plain card: one of Kolahal's own cards
 *   in a look of its own ([OwnBody]). [spec] is still what it says, and a [note] comes first.
 * - A color chosen for the placed card ([LocalChosenColor]) takes the place of [spec]'s own
 *   ([WidgetColors.drawn]); a [body] reads it from [LocalCardColor]. The parts it hides
 *   ([LocalHiddenParts]) are left out: the name is given to no body, the icon leaves [spec].
 * - A picture whose card is hidden there ([WidgetParts.CARD]) is drawn alone ([AlonePicture]): no card, no caption, no
 *   foot line, no scene. A [note], and a failed run the card has room to name, bring the card back.
 */
@Composable
internal fun WidgetCard(
    title: String,
    height: Dp,
    spec: WidgetSpec?,
    note: CardNote?,
    description: String,
    modifier: Modifier = Modifier,
    failure: String? = null,
    footer: WidgetWords.Footer? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onTap: ((WidgetTap) -> Unit)? = null,
    menus: CardMenus? = null,
    stamp: Long = 0,
    body: (@Composable (box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) -> Unit)? = null,
) {
    // A page's card as tall as its text may be taller than Compose lays out, at a large font: its end is then cut.
    val tallest = with(LocalDensity.current) { MAX_LAYOUT_PX.toDp() }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(min(height, tallest))
    ) {
        val widthDp = maxWidth.value.toInt()
        // On a plugin's page a card as tall as its content ([growsOnPage]) is laid out as a large one,
        // also where its content needs less than a large box's height.
        val onPage = LocalOnPage.current
        val heightDp = maxHeight.value.toInt().let { if (onPage && growsOnPage(spec)) maxOf(it, LARGE_LAYOUT_DP) else it }
        val box = WidgetSizes.box(widthDp, heightDp)
        // The card's menu ([WidgetBase.menu]): a long-press opens it, with Arrange widgets last, where
        // a card without one arranges the widgets at once. On a plugin's page, which has no long-press of
        // its own, a card with a menu opens it all the same. A card with a note shows no content, and no menu.
        // The card's button ([WidgetBase.button]) leads the menu too, so a size or a look that draws no
        // name line, where the button sits, still reaches its action.
        val cardMenu = remember(spec, note, title, menus) {
            spec?.takeIf { note == null && menus != null }?.let { cardMenu(title, it.base) }
        }
        val held: (() -> Unit)? = remember(cardMenu, menus, onLongClick) {
            if (cardMenu != null && menus != null) {
                { menus.open(cardMenu) }
            } else onLongClick
        }
        val heldLabel = if (cardMenu != null) WidgetMenus.OPEN_LABEL else WidgetMenus.ARRANGE_LABEL
        // Switches on a page say themselves: with nothing more to say, their card is no item ([pageTogglesWords]).
        val quiet = onPage && spec is WidgetSpec.Toggles && description.isEmpty()
        // The tap and the description are on one node, so a screen reader finds one item.
        val press = if (onClick != null) {
            Modifier.combinedClickable(
                onClickLabel = onClickLabel,
                onLongClickLabel = if (held != null) heldLabel else null,
                onLongClick = held,
                onClick = onClick,
            )
        } else if (held != null) {
            // No tap of its own (Todos, Shortcuts with buttons): a tap that misses a row or a button
            // does nothing, and the long-press still arranges the widgets, or opens the card's menu.
            Modifier.heldOnly(heldLabel, held)
        } else if (quiet) {
            Modifier
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
        // The card's color: the one chosen for it on its settings page, else its own ([WidgetColors.drawn]).
        // The parts hidden there ([WidgetParts]): the icon leaves the description, the name the body.
        val chosenColor = LocalChosenColor.current
        val hidden = LocalHiddenParts.current
        val battery = LocalBattery.current != null
        val shown = remember(spec, chosenColor, battery, hidden) {
            spec?.let {
                WidgetParts.applied(
                    WidgetColors.recolored(it, WidgetColors.drawn(it.base.color, chosenColor, battery)),
                    hidden
                )
            }
        }
        // On a plugin's page the card's name is its own title or none: the page's title is in its top
        // bar already. [title] still names the card's menu, whose sheet needs a name: on a page it is
        // the card's own title, else the page's ([PageCards]).
        val named = (if (onPage) spec?.base?.title else title)?.takeUnless { WidgetParts.NAME in hidden }
        // A built-in card's look of its own ([body]) is drawn on a Plain card.
        val look = if (body != null) WidgetLook.PLAIN else drawnLook(LocalWidgetLook.current, shown, note) {
            footer?.failed == true && UpdatedLine.saysFailed(shown, widthDp, heightDp, footer.asked)
        }
        // The Shape look draws no badge, as Poster and a 1×1 don't: the shapes are the card. A versus
        // card keeps its own ([cardBadge]).
        val drawn = if (look == WidgetLook.SHAPE && shown?.base?.badge != null) {
            WidgetSpecs.withBase(shown, shown.base.copy(badge = null))
        } else shown
        val colors = lookColors(look, roleColor(shown?.base))
        // In the Shape look, the card's shape at this size: the one chosen for it, else the one its
        // script names, else its own ([cardShapeOf]). The settings page and the toolbar show the same.
        val chosenShape = LocalChosenShape.current
        val shape = remember(look, shown, chosenShape, battery, widthDp, heightDp) {
            cardShapeOf(look, shown, chosenShape, battery, widthDp, heightDp)
        }
        // The Shape look in a square box: the card is one Material shape, and the body sits in it.
        val polygon = if (shape != null && squareBox(widthDp, heightDp)) cardPolygon(shown, shape) else null
        // With its card hidden a picture is the whole widget ([AlonePicture]). A failed run the card has room to
        // name has that to say first, as in [drawnLook].
        val alone = WidgetParts.CARD in hidden && shown is WidgetSpec.Image && note == null && look != WidgetLook.SHAPE &&
            !(footer?.failed == true && UpdatedLine.saysFailed(shown, widthDp, heightDp, footer.asked))
        // Split's tiles and Shape's shape are the card: the frame itself draws nothing there.
        val bare = look == WidgetLook.SPLIT || polygon != null || alone
        val side = min(maxWidth, maxHeight)
        // The corners widgets.corners gives every card ([CardCorners]), else its own. A card that is one shape keeps it.
        val corners = rememberCardCorners()?.takeIf { CardCorners.takenIn(look, oneShape = polygon != null) }
        LocalOneShape.current?.let { tell -> SideEffect { tell(polygon != null) } }
        val small = box == WidgetSizes.Box.SMALL
        // Where the content's age goes: under the body, in it (a versus card), or nowhere ([UpdatedLine]).
        val footPlace = UpdatedLine.place(shown, look, widthDp, heightDp, footer?.asked == true)
        // The script's footer, where the card's frame writes it on the foot line ([UpdatedLine.footer]).
        // A versus card writes it in its body, and a card with a note has none.
        val scriptFooter = shown?.base?.footer?.takeIf {
            note == null && UpdatedLine.footer(shown, look, widthDp, heightDp) == UpdatedLine.Place.CARD
        }
        // The scene chosen on its settings page, else a stat's own ([CardScenes.shown]).
        val chosenScene = LocalChosenScene.current
        val scene = CardScenes.shown(chosenScene, (shown as? WidgetSpec.Stat)?.scene)
        // On Now playing the cover wins while there is one: album art and a scene are one choice ([CardScenes.overArt]).
        val art = shown is WidgetSpec.Media && MediaArt.ground(LocalAlbumArt.current, shown.cover != null, look, box)
        // The card's color moves to a new look's, as a note gives way to content in Bold or Tonal.
        val ground by animateColorAsState(colors.card, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "card")
        // Split's tiles take the corners too, and so does what is cut to them: the cover under Now playing's tiles.
        CompositionLocalProvider(LocalCardCorners provides corners) {
            Surface(
                color = if (bare) Color.Transparent else ground,
                contentColor = colors.content,
                shape = if (bare) RectangleShape else RoundedCornerShape(CardCorners.dp(corners, small).dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("widget-card"),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(press)
                        .then(if (cardMenu != null && menus != null) Modifier.menuActions(cardMenu, menus) else Modifier)
                        // A note giving way to content, or content to a note, fades in: loading, then the
                        // numbers. Not new content in the same state: its kinds move their own values.
                        // Not from the moment before the stored state is read, which would fade every
                        // card each time a page shows.
                        .fadesInOnChange(note) { it != CardNote.WAITING }
                        .semantics {
                            if (!quiet) contentDescription = description
                        }) {
                    // A scene is the card's ground, under its body ([CardScene]).
                    if (scene != null && shown != null && note == null && polygon == null && !alone && CardScenes.overArt(art)) {
                        CardScene(
                            scene, look, WidgetJson.kindOf(shown), colors.card,
                            plugin = LocalPictureScript.current.takeIf { chosenScene == null },
                        )
                    }
                    // With album art as Background, the track's cover is the Now playing card's ground ([MediaArtGround]).
                    if (shown is WidgetSpec.Media && note == null && polygon == null) MediaArtGround(shown, look, box, colors.card)
                    // The bodies inside draw in the look the card has, which may be plainer than the one chosen.
                    // The card's button, for the name line of the content that has one ([NameLine]).
                    val button = shown?.base?.button?.takeIf { note == null }
                    val buttonSlot = remember(button, onTap) { button?.let { CardButtonSlot(it, onTap) } }
                    CompositionLocalProvider(
                        LocalCardLongPress provides held,
                        LocalCardMenus provides menus,
                        LocalCardTap provides onClick,
                        LocalCardButton provides buttonSlot,
                        LocalWidgetLook provides look,
                        LocalCardShape provides shape,
                        LocalCardColor provides shown?.base?.color,
                        LocalCardFooter provides footer?.takeIf { footPlace == UpdatedLine.Place.BODY && note == null }
                    ) {
                        if (body != null && note == null && shown != null) {
                            body(box, onTap)
                        } else if (polygon != null && shown != null) {
                            ShapedCard(named, drawn!!, polygon, side, box, onTap, stamp)
                        } else if (alone && shown is WidgetSpec.Image) {
                            ImageBody(shown, box, alone = AlonePicture(corners, small, colors.card))
                        } else {
                            // Bold, Split and Shape have no line for the content's age: they leave it out, and TalkBack still says it.
                            CardLayout(
                                named,
                                drawn,
                                note,
                                failure,
                                footer.takeUnless { look.untitled() },
                                footPlace == UpdatedLine.Place.CARD,
                                scriptFooter,
                                box,
                                onTap,
                                stamp,
                                look,
                                colors
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fades this in again when [key] changes, over what is under it, in the theme's effects motion: what
 * it draws reads as one change. The first key shows at once, and so does a change from a key that
 * [fadesFrom] refuses, and every change with Android's animations off.
 */
@Composable
internal fun Modifier.fadesInOnChange(key: Any?, fadesFrom: (Any?) -> Boolean = { true }): Modifier {
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // The key shown last, kept across changes.
    val seen = remember { arrayOf<Any?>(key) }
    val fade = remember(key) {
        val fades = seen[0] != key && fadesFrom(seen[0]) && ValueAnimator.areAnimatorsEnabled()
        seen[0] = key
        Animatable(if (fades) 0f else 1f) to fades
    }
    val alpha = fade.first
    // Only a fade has something to run: a key that shows at once starts at 1, so it starts no
    // coroutine and waits for no frame.
    if (fade.second) LaunchedEffect(alpha) { alpha.animateTo(1f, spec) }
    return graphicsLayer { this.alpha = alpha.value }
}

/**
 * The look [chosen] for a card, as it can be drawn. A look shows only on content: a card with a
 * [note] (loading, failed, off) or a failed run it has room to name ([saysFailed]: "Failed 10:42")
 * has that to say first, and draws as Plain, or Tonal when that is the choice. A card too small for
 * that line keeps its look: a change of look alone says nothing. Old content keeps it too: a card whose
 * content counts as old after a minute (Quick toggles) would change its look on most visits, until
 * its run fills it again. A look the kind doesn't offer draws Plain.
 */
private fun drawnLook(
    chosen: WidgetLook,
    spec: WidgetSpec?,
    note: CardNote?,
    saysFailed: () -> Boolean
): WidgetLook = when {
    chosen == WidgetLook.PLAIN || chosen == WidgetLook.TONAL -> chosen
    note != null || spec == null || saysFailed() -> WidgetLook.PLAIN
    // A look this kind doesn't offer draws Plain ([WidgetLook.offeredFor]).
    else -> chosen.drawnFor(WidgetJson.kindOf(spec))
}

/**
 * A card that is one Material shape ([cardPolygon]), [side] across, centered in its box. The shape
 * is filled with the role's container; a single progress has an empty clover, which its body fills
 * up to the level. The body draws a few short lines in it ([LocalCardShaped]), with the title from
 * [LocalUntitled]. The shape clips the body, so a fill keeps to it.
 * - A new shape morphs from the one before and settles ([rememberSettle]): the battery's, which
 *   changes with its level ([batteryPolygon]), another kind's, or one chosen for the card ([LocalCardShape]).
 * - A countdown and a habit's week draw their own shape, which changes with what they show
 *   ([carriesShape]). The frame then draws none and cuts nothing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapedCard(
    title: String?,
    spec: WidgetSpec,
    polygon: RoundedPolygon,
    side: Dp,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    stamp: Long
) {
    val fill =
        if (spec is WidgetSpec.Progress) MaterialTheme.colorScheme.surfaceContainerHighest else lookColors(
            WidgetLook.SHAPE,
            roleColor(spec.base)
        ).shapeFill
    val own = carriesShape(spec)
    val settle = rememberSettle(batteryPolygon(spec) ?: polygon)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // A little smaller than the box: the shape's points stay clear of the next card.
        Box(
            Modifier
                .size(side - 8.dp)
                .then(if (own) Modifier else Modifier.settledShape(settle, fill))
        ) {
            CompositionLocalProvider(LocalCardShaped provides true, LocalUntitled provides title) {
                KindBody(spec, box, onTap, stamp)
            }
        }
    }
}

/** A large or wide card's room at each side of its content, in dp ([CardLayout]). */
internal const val CARD_SIDE_DP = 16

/** A large card's room over and under its content, in dp each ([CardLayout]). */
internal const val CARD_EDGE_DP = 14

/** A wide card's room over and under its content, in dp each ([CardLayout]). */
internal const val CARD_WIDE_EDGE_DP = 12

/**
 * The content and the footer, placed for [box]. No card has a title line: the content names the
 * card small where it needs to ([LocalUntitled]), as the looks without one have always done.
 * - Large: the content, and under it the foot line ([FootLine]): the script's note, its [script]
 *   footer, and the age of the content, or "Failed 10:42".
 * - Wide: the content alone, or with Last updated on and room for it ([footed], [UpdatedLine]) the
 *   age under it, in the room the card's edges had. The [script] footer takes that line too, also
 *   alone. There is no room for the script's note.
 * - Small: the content alone. A screen reader still hears the note, the footer and the age.
 * - A cropped picture, large or wide, covers the whole card ([BleedImageCard]), and so do a shader's scene, at any size ([ShaderCardBody]), and a
 *   web card's page ([WebCardBody]).
 */
@Composable
private fun CardLayout(
    title: String?,
    spec: WidgetSpec?,
    note: CardNote?,
    failure: String?,
    footer: WidgetWords.Footer?,
    footed: Boolean,
    script: String?,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    stamp: Long,
    look: WidgetLook,
    colors: LookColors,
) {
    // A cropped picture covers the card. With a note (loading, failed) the card has its usual frame. Shape cuts it to a shape.
    if (spec is WidgetSpec.Image && spec.fit != "fit" && note == null && box != WidgetSizes.Box.SMALL && look != WidgetLook.SHAPE) {
        BleedImageCard(title, spec, footer, box, script)
        return
    }
    // So does a shader's scene, at every size.
    if (spec is WidgetSpec.Shader && note == null) {
        ShaderCardBody(title, spec, footer, box, script, colors)
        return
    }
    // And a plugin's own page.
    if (spec is WidgetSpec.Web && note == null && LocalWebArea.current != null) {
        WebCardBody(colors)
        return
    }
    if (spec is WidgetSpec.Toggles && note == null && LocalOnPage.current) {
        PageTogglesCard(title, spec, box, onTap, stamp, colors, script)
        return
    }
    if (look.untitled()) {
        UntitledLayout(title, spec, note, failure, box, onTap, stamp, look)
        return
    }
    when (box) {
        WidgetSizes.Box.LARGE -> Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = CARD_SIDE_DP.dp, vertical = CARD_EDGE_DP.dp)
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalUntitled provides title) {
                    CardBody(
                        spec,
                        note,
                        failure,
                        box,
                        onTap,
                        stamp
                    )
                }
            }
            FootLine(spec?.base?.takeIf { note == null }, footer.takeIf { footed }, colors.muted, script)
        }

        // Last updated: the age under the content, which keeps its height but for the card's own
        // edges: 10 dp over it and 8 dp under the line, where it has 12 dp. The script's footer
        // takes the line as well, with the age or alone.
        WidgetSizes.Box.WIDE -> if (note == null && (footer != null && footed || script != null)) Column(
            Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalUntitled provides title) {
                    CardBody(
                        spec,
                        note,
                        failure,
                        box,
                        onTap,
                        stamp
                    )
                }
            }
            if (script != null) {
                FooterRow(null, script, footer.takeIf { footed }, colors.muted, Modifier.fillMaxWidth())
            } else if (footer != null) FooterLine(footer, color = colors.muted)
        } else Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = CARD_SIDE_DP.dp, vertical = CARD_WIDE_EDGE_DP.dp)
        ) {
            CompositionLocalProvider(LocalUntitled provides title) {
                CardBody(
                    spec,
                    note,
                    failure,
                    box,
                    onTap,
                    stamp
                )
            }
        }
        // No room for a foot line: the content alone. A screen reader still hears the note and the age.
        WidgetSizes.Box.SMALL -> Box(
            Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            CardBody(
                spec,
                note,
                failure,
                box,
                onTap,
                stamp
            )
        }
    }
}

/**
 * Switches on a plugin's page: their rows reach the card's edges ([PageToggles]), so a tap anywhere on one
 * switches it. The name line is over them and the foot line under them, where the card has them.
 * [pageTogglesDp] counts its height.
 */
@Composable
private fun PageTogglesCard(
    title: String?,
    spec: WidgetSpec.Toggles,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    stamp: Long,
    colors: LookColors,
    script: String?,
) {
    CompositionLocalProvider(LocalUntitled provides title) {
        Column(Modifier.fillMaxSize()) {
            if (nameShown() || spec.base.badge != null) {
                NameLine(spec.base.badge, roleColor(spec.base), Modifier.padding(start = CARD_SIDE_DP.dp, end = CARD_SIDE_DP.dp, top = CARD_EDGE_DP.dp))
            }
            KindBody(spec, box, onTap, stamp)
            if (spec.base.note != null || script != null) Box(Modifier.padding(start = CARD_SIDE_DP.dp, end = CARD_SIDE_DP.dp, bottom = CARD_EDGE_DP.dp)) {
                FootLine(spec.base, null, colors.muted, script)
            }
        }
    }
}

/**
 * A large card's last line: the script's note ([WidgetBase.note], "Done today", in the card's
 * color), then the content's age or "Failed 10:42" ([FooterLine]) in [muted]. Nothing without either.
 * With the [script] footer ([WidgetBase.footer]) the line is a [FooterRow]: the note, the footer,
 * and the age at the line's end. In a narrow card ([NarrowCard]) the note takes a second line.
 */
@Composable
private fun FootLine(base: WidgetBase?, footer: WidgetWords.Footer?, muted: Color, script: String? = null) {
    val note = base?.note
    if (script != null) {
        val lead = note?.let { FootLead(AnnotatedString(it), MaterialTheme.typography.labelMedium, roleColor(base)) }
        FooterRow(
            lead,
            script,
            footer,
            muted,
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        )
        return
    }
    if (note == null && footer == null) return
    if (LocalOnPage.current) return NoteAndAge(base, note, footer, muted, 1)
    BoxWithConstraints { NoteAndAge(base, note, footer, muted, if (NarrowCard.isNarrow(maxWidth, maxHeight)) 2 else 1) }
}

/** The script's [note] on up to [lines] lines, and the age at the line's end ([FootLine]). */
@Composable
private fun NoteAndAge(base: WidgetBase?, note: String?, footer: WidgetWords.Footer?, muted: Color, lines: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.labelMedium,
                color = roleColor(base),
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (footer != null) FooterLine(
            footer,
            Modifier.padding(start = if (note != null) 8.dp else 0.dp),
            muted
        )
    }
}

/**
 * A Bold, Split or Shape card outside a square box. As no card has a title line, the body has the
 * title ([LocalUntitled]) and places it as small text where it needs to, and draws "+3 more" itself.
 * - Split: no room around the body. Its tiles reach the card's edges.
 * - Shape in a 1-row box: 8 dp around, so the main value's shape is nearly as tall as the card.
 * - The others: the room of a large Plain card.
 */
@Composable
private fun UntitledLayout(
    title: String?,
    spec: WidgetSpec?,
    note: CardNote?,
    failure: String?,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    stamp: Long,
    look: WidgetLook,
) {
    val room = when {
        look == WidgetLook.SPLIT -> PaddingValues(0.dp)
        // Poster's value reaches the card's edges, which crop it ([PosterCard]).
        look == WidgetLook.POSTER -> PaddingValues(0.dp)
        box == WidgetSizes.Box.SMALL -> PaddingValues(8.dp)
        look == WidgetLook.SHAPE && box == WidgetSizes.Box.WIDE -> PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp
        )

        box == WidgetSizes.Box.WIDE -> PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        else -> PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    }
    Box(Modifier.fillMaxSize()) {
        // Bold's progress: the card fills from the bottom up to the level, in the role's container.
        // A gauge fills in its value's zone, and stages to how far along the path they are.
        if (look == WidgetLook.BOLD && spec is WidgetSpec.Progress && spec.items.isEmpty()) {
            val level = ProgressStyles.level(spec)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(level)
                    .background(roleContainer(progressTint(spec)))
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .padding(room)
        ) {
            CompositionLocalProvider(LocalUntitled provides title) {
                CardBody(
                    spec,
                    note,
                    failure,
                    box,
                    onTap,
                    stamp
                )
            }
        }
    }
}

/**
 * A picture that covers the whole card ([WidgetSpec.Image] with `fit = "crop"`, large or wide).
 * The card's own corners clip it. A chip over its lower start holds what the title line holds on
 * other cards: the caption (large only) over the title, and the footer. So "Failed 10:42" still
 * shows. Without the picture the body says its `alt` text, and the chip stays.
 * A large card's chip has the [script] footer ([WidgetBase.footer]) between the title and the age,
 * cut first ([FooterRow]); a wide card's chip has no room for it. With none of these there is no chip.
 * In a tall, narrow card the caption and the title take more lines, and the age is under them.
 */
@Composable
private fun BleedImageCard(
    title: String?,
    spec: WidgetSpec.Image,
    footer: WidgetWords.Footer?,
    box: WidgetSizes.Box,
    script: String? = null,
) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val caption = spec.caption.takeIf { box == WidgetSizes.Box.LARGE }
    val chipFooter = script?.takeIf { box == WidgetSizes.Box.LARGE }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = NarrowCard.isNarrow(maxWidth, maxHeight)
        ImageBody(spec, box, bleed = true)
        if (caption != null || title != null || chipFooter != null || footer != null) Column(
            Modifier
                .testTag(PICTURE_CHIP_TAG)
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            caption?.let {
                if (narrow) NarrowText(cardText(it), type.labelLargeEmphasized, scheme.onSurface, if (narrowLong(this@BoxWithConstraints.maxHeight)) 3 else 2)
                else Text(
                    cardText(it),
                    style = type.labelLargeEmphasized,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (chipFooter != null) {
                val lead = title?.let { FootLead(AnnotatedString(it), type.labelSmall, scheme.onSurfaceVariant) }
                FooterRow(lead, chipFooter, footer, scheme.onSurfaceVariant, end = false)
            } else if (narrow) {
                if (title != null) NarrowText(AnnotatedString(title), type.labelSmall, scheme.onSurfaceVariant, 2)
                if (footer != null) FooterLine(footer)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                if (title != null) Text(
                    title,
                    style = type.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (footer != null) FooterLine(footer, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/**
 * The card's small line: the age of its content, or "Failed 10:42". A failure is in the error
 * color, and its words say it too. An age is in the card's quiet text [color]. [style] is the
 * small label's, or one a body gives it where room is short.
 */
@Composable
internal fun FooterLine(
    footer: WidgetWords.Footer,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    style: TextStyle = MaterialTheme.typography.labelSmall
) {
    Text(
        footer.text,
        style = style,
        color = if (footer.failed) MaterialTheme.colorScheme.error else color,
        maxLines = 1,
        modifier = modifier.testTag(FOOTER_TAG),
    )
}

/** The tag of the chip over a picture that covers its card ([BleedImageCard]), for tests. */
internal const val PICTURE_CHIP_TAG = "widget-picture-chip"

/** The tag of a card's small line ([FooterLine]), for tests. */
internal const val FOOTER_TAG = "widget-footer"

/** The tag of the script's footer on a card's foot line ([FooterRow]), for tests. */
internal const val SCRIPT_FOOTER_TAG = "widget-script-footer"

/** What comes first on a foot line with the script's footer ([FooterRow]): its [text], in [style] and [color]. */
internal data class FootLead(val text: AnnotatedString, val style: TextStyle, val color: Color)

/** The parts of a [FooterRow], for its layout. */
private enum class FootPart { LEAD, FOOTER, AGE }

/**
 * A foot line with the script's [footer] ([WidgetBase.footer]): [lead] first (the note, a versus
 * card's last line, a picture's title), then the footer, quiet in [muted], then the content's
 * [age] or "Failed 10:42" ([FooterLine]). One line, never two.
 * - The age is never cut, so the script's words can't pass for Kolahal's. On a short line it takes
 *   its short form, "3 min ago" ([FootRoom.plan]).
 * - The footer is cut with "…" first, and goes where too little of it would be left; then the lead
 *   is cut.
 * - With [end] the line is as wide as it may be, and the age is at its end. Else the parts sit one
 *   after the other.
 * [style] is the type of the footer and the age.
 */
@Composable
internal fun FooterRow(
    lead: FootLead?,
    footer: String,
    age: WidgetWords.Footer?,
    muted: Color,
    modifier: Modifier = Modifier,
    end: Boolean = true,
    style: TextStyle = MaterialTheme.typography.labelSmall,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val line = maxWidth
        val short = age?.let(FootRoom::shortAge)
        val plan = remember(lead, footer, age, short, style, line, density, measurer) {
            FootRoom.plan(
                line.value,
                lead?.let { dpOf(measurer, density, it.text, it.style) } ?: 0f,
                dpOf(measurer, density, AnnotatedString(footer), style),
                age?.let { dpOf(measurer, density, AnnotatedString(it.text), style) } ?: 0f,
                short?.let { dpOf(measurer, density, AnnotatedString(it), style) },
            )
        }
        val shownAge = if (plan.short && short != null) age?.copy(text = short) else age
        Layout(
            content = {
                lead?.let {
                    Text(
                        it.text,
                        Modifier.layoutId(FootPart.LEAD),
                        color = it.color,
                        style = it.style,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (plan.footer) Text(
                    footer,
                    Modifier
                        .layoutId(FootPart.FOOTER)
                        .testTag(SCRIPT_FOOTER_TAG),
                    color = muted,
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                shownAge?.let { FooterLine(it, Modifier.layoutId(FootPart.AGE), muted, style) }
            }
        ) { parts, constraints ->
            val gap = FootRoom.GAP_DP.dp.roundToPx()
            val bounded = constraints.hasBoundedWidth
            fun upTo(width: Int) =
                Constraints(maxWidth = if (bounded) width.coerceAtLeast(0) else Constraints.Infinity, maxHeight = constraints.maxHeight)
            fun part(id: FootPart) = parts.firstOrNull { it.layoutId == id }
            // The age first, whole; then the lead in what is left, then the footer in the rest.
            val agePlaced = part(FootPart.AGE)?.measure(upTo(Constraints.Infinity))
            var rest = constraints.maxWidth - (agePlaced?.let { it.width + gap } ?: 0)
            val leadPlaced = part(FootPart.LEAD)?.measure(upTo(rest))
            leadPlaced?.let { rest -= it.width + gap }
            val footerPlaced = part(FootPart.FOOTER)?.measure(upTo(rest))
            val shown = listOfNotNull(leadPlaced, footerPlaced, agePlaced)
            val used = shown.sumOf { it.width } + gap * (shown.size - 1).coerceAtLeast(0)
            val width = (if (end && bounded) constraints.maxWidth else used)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val height = (shown.maxOfOrNull { it.height } ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                var x = 0
                leadPlaced?.let {
                    it.placeRelative(0, (height - it.height) / 2)
                    x = it.width + gap
                }
                footerPlaced?.let {
                    it.placeRelative(x, (height - it.height) / 2)
                    x += it.width + gap
                }
                agePlaced?.let { it.placeRelative(if (end) width - it.width else x, (height - it.height) / 2) }
            }
        }
    }
}

/** How wide [text] is in [style] on one line, in dp. */
private fun dpOf(measurer: TextMeasurer, density: Density, text: AnnotatedString, style: TextStyle): Float =
    with(density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp().value }

/**
 * The line about the content ([WidgetWords.Footer]) for a body that places it itself
 * ([UpdatedLine.Place.BODY]): a versus card writes it with its last line. Null for any other.
 * [WidgetCard] provides it.
 */
internal val LocalCardFooter = staticCompositionLocalOf<WidgetWords.Footer?> { null }

/** The content, or what the card says without any. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CardBody(
    spec: WidgetSpec?,
    note: CardNote?,
    failure: String?,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    stamp: Long
) {
    val small = box == WidgetSizes.Box.SMALL
    when (note) {
        CardNote.LOADING -> Named(small) {
            // The shape changes form for as long as it is drawn. So it is drawn only while the card can be seen.
            // The card's description says "loading", so the shape itself is no item for a screen reader.
            if (cardSeen()) LoadingIndicator(
                Modifier
                    .size(if (box == WidgetSizes.Box.LARGE) 48.dp else 36.dp)
                    .clearAndSetSemantics {})
        }

        CardNote.FAILED -> NoteLine(failure ?: WidgetWords.NOTHING, small)
        CardNote.NOTHING -> NoteLine(WidgetWords.NOTHING, small)
        CardNote.NOT_LOADED -> NoteLine(WidgetWords.NOT_LOADED, small)
        CardNote.NO_NETWORK -> NoteLine(WidgetWords.NO_NETWORK, small)
        CardNote.UNAVAILABLE -> NoteLine(WidgetWords.UNAVAILABLE, small)
        CardNote.REMOVED -> NoteLine(WidgetWords.REMOVED, small)
        CardNote.OFF -> NoteLine(WidgetWords.OFF, small)
        CardNote.WIDGET_OFF -> NoteLine(WidgetWords.WIDGET_OFF, small)
        CardNote.NOT_SET_UP -> NoteLine(WidgetWords.NOT_SET_UP, small)
        CardNote.NO_WIDGET -> NoteLine(WidgetWords.NO_WIDGET, small)
        null -> if (spec != null) KindBody(spec, box, onTap, stamp)

        else -> {}
    }
}

/** What a card says in place of its content ([QuietLine]), under its name ([Named]). */
@Composable
private fun NoteLine(text: String, small: Boolean) {
    Named(small) { QuietLine(text, small) }
}

/**
 * [content], in the middle of the card, under the card's name ([CardName]) where there is room: no
 * title line says which card is loading or failed. A small card has the content alone.
 */
@Composable
private fun Named(small: Boolean, content: @Composable () -> Unit) = SplitWhole {
    if (small || LocalUntitled.current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    } else {
        Column(Modifier.fillMaxSize()) {
            CardName()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) { content() }
        }
    }
}

/** A tap on a card whose description has no action: the view model reads it as "refresh". */
private val NO_TAP = WidgetTap()

/**
 * A tap on a card whose script can't fill it ([note], from [scriptNote]). A refresh would do nothing there.
 * - The script is gone: nothing fills the card again. As for a widget that is unavailable, a tap
 *   opens the screen where the widget is removed.
 * - The script or its widget is off, or it has no `@widget` line: a tap opens the Scripts screen,
 *   where it is switched on or edited.
 * - The script isn't set up yet: a tap opens its page, which does that. [key] is the widget's.
 */
private fun noteTap(note: CardNote, key: String, actions: WidgetCardActions): () -> Unit = when (note) {
    CardNote.REMOVED -> {
        { actions.longPress() }
    }

    CardNote.NOT_SET_UP -> {
        { WidgetRef.parse(key)?.let { actions.setUp(it.script) } }
    }

    else -> {
        { actions.openScripts() }
    }
}

/** What a screen reader says [noteTap] does. */
private fun noteTapLabel(note: CardNote): String = when (note) {
    CardNote.REMOVED -> "arrange widgets"
    CardNote.NOT_SET_UP -> "set it up"
    else -> "open plugins"
}

/**
 * How long a card with nothing stored shows the loading shape. After that it says "Not loaded yet",
 * or "Waiting for network" ([contentNote]): no spinner turns for ever.
 */
private const val LOADING_MS = 20_000L

/** How often a card in view looks whether its content has grown old. */
private const val LOOK_AGAIN_MS = 60_000L

/** The shortest `refresh` of a description, in seconds, as for a status line. */
private const val MIN_REFRESH_S = 10

/**
 * Draws placed widget [w], which Kolahal draws itself ([PlacedWidget.source]), [height] tall.
 * - A script's widget draws what the script stored with `widget.show` ([WidgetStates]). The main
 *   process never waits for a script: the card comes from stored state, and a run fills it later.
 * - The built-in Battery and network widget draws the device's status, live ([DeviceStatus]).
 * - Every other built-in widget this version knows draws Kolahal's own data, live ([OwnWidget]):
 *   todos, reminders, notes. It reads them from [feed] ([WidgetFeed.own]).
 * - Any other source says "widget unavailable": a built-in widget that this version does not have,
 *   from a newer Kolahal's backup.
 * - [actions] takes taps, the long-press and refresh requests. With null the card takes no touches
 *   and asks for no runs: this is the Widgets screen.
 * - [feed] is what the view model knows of the scripts. A card reads its script from there, and
 *   never from the database.
 * - [battery], when given, is the status the Battery and network card shows in place of the
 *   device's: the sample in Add widget ([BuiltinSamples]).
 * It brings its own [GuiTheme], because the widgets page is drawn in the terminal's styles.
 */
@Composable
internal fun SourceWidget(
    w: PlacedWidget,
    height: Dp,
    actions: WidgetCardActions?,
    feed: WidgetFeed,
    battery: Status? = null,
) {
    // Which widget of which script: a script can have several on the page ([WidgetRef]).
    val ref = WidgetSource.scriptRef(w.source)
    val builtin = WidgetSource.builtinId(w.source)
    // Every card inside draws in the widget's own look ([LocalWidgetLook]). A built-in card draws
    // one it doesn't offer as Plain, as its Look row shows: Shape stored on Todos is Plain there.
    val look = if (builtin != null) w.look.drawnFor(WidgetSource.builtinKind(builtin), builtin) else w.look
    GuiTheme {
        CompositionLocalProvider(
            LocalWidgetLook provides look,
            LocalChosenShape provides w.shape,
            LocalChosenColor provides w.color,
            LocalHiddenParts provides w.hidden,
            LocalShownParts provides w.shown,
            LocalAlbumArt provides w.art,
            LocalChosenScene provides w.scene,
            LocalPictureScript provides ref?.script
        ) {
            if (ref != null) {
                ScriptWidget(ref, height, actions, feed)
            } else if (builtin == WidgetSource.BATTERY) {
                BatteryWidget(height, actions, battery)
            } else if (builtin != null && OwnCards.draws(builtin)) {
                OwnWidget(builtin, height, actions, feed.own, AgendaDays.of(w), todoTag = w.tag)
            } else {
                val what = w.source?.let(WidgetSource::label).orEmpty()
                // Nothing to tap here, so a tap opens the screen where the widget can be removed.
                val arrange: (() -> Unit)? =
                    remember(actions) { actions?.let { a -> { a.longPress() } } }
                WidgetCard(
                    title = what,
                    height = height,
                    spec = null,
                    note = CardNote.UNAVAILABLE,
                    description = "$what: ${WidgetWords.UNAVAILABLE}",
                    onClick = arrange,
                    onClickLabel = "arrange widgets",
                    onLongClick = arrange,
                )
            }
        }
    }
}

/**
 * What a card knows of its script, from the view model's [WidgetFeed].
 * - [read] is false until the view model has read the scripts.
 * - With [read], a null [script] means that no script has the name.
 */
private data class Known(val read: Boolean, val script: WidgetScript?)

/**
 * [name]'s script as [feed] has it. The feed changes when any script's title, switch or `@widget`
 * line changes. A card is drawn again only when what it knows of its own script changes.
 */
@Composable
private fun knownScript(feed: WidgetFeed, name: String): Known {
    val changes = remember(feed, name) {
        feed.scripts.map { all -> Known(all != null, all?.get(name)) }.distinctUntilChanged()
    }
    val known by changes.collectAsStateWithLifecycle(
        initialValue = remember(
            feed,
            name
        ) { feed.scripts.value.let { Known(it != null, it?.get(name)) } })
    return known
}

/**
 * The card of one widget of a script: [ref] says which script, and which of its widgets.
 * - It draws what the script stored for this widget with `widget.show`, and reads that again only
 *   when it changes. Everything it keeps and asks for is by the widget's key ([WidgetRef.key]), so
 *   two widgets of one script each have their own content, runs and taps.
 * - What a run shows before it ends ([com.mtwabpin.kolahal.widgets.WidgetState.step]) is only drawn.
 *   It starts no run, and the content's age and `refresh` go by what the last run left.
 * - While it can be seen ([cardSeen]), it asks for a quiet run when its content is old, or as often
 *   as its `refresh` says.
 * - A card whose script is gone, off or without its `@widget` line says so ([scriptNote]). It asks
 *   for no runs. A tap on it opens the Scripts screen, or the Widgets screen when the script is gone.
 * - After a run that a switch stopped ([com.mtwabpin.kolahal.widgets.WidgetState.switchOff]), a
 *   tap that would run the script opens the Scripts screen.
 * - A description without a title has the script's title. A further widget's then has its id too:
 *   "Weather 2".
 */
@Composable
private fun ScriptWidget(
    ref: WidgetRef,
    height: Dp,
    actions: WidgetCardActions?,
    feed: WidgetFeed
) {
    val key = ref.key
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // It starts with the state read last time (WidgetStates.lastRead): a card drawn again shows in its
    // look at once, not as a loading card that then changes.
    var state by remember(key) { mutableStateOf(WidgetStates.lastRead(key)) }
    // The state is read once, and again when this widget's own number moves ([WidgetStates.versionOf]):
    // another widget's change reads nothing here. Only while home is on screen, and off the main thread.
    LaunchedEffect(key, lifecycle) {
        var seen: Int? = null
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            WidgetStates.versionOf(key).collectLatest { version ->
                // Home came back and the number did not move: the state in use is still right.
                if (version == seen) return@collectLatest
                val read = withContext(Dispatchers.IO) { WidgetStates.read(context, key) }
                seen = version
                // An equal state keeps the one in use, so the card is not drawn again.
                if (read != state) state = read
            }
        }
    }
    // The script's @title, for a description without a title of its own. The view model has read it.
    val known = knownScript(feed, ref.script)
    // The script is gone or off, or its code has lost the `@widget` line: the card says so, and asks
    // for no runs. Without the line a run stores nothing, so the card would ask again at every view.
    val missing = scriptNote(known.read, known.script)
    // A run is asked for only once the scripts are read and the script can run.
    val runnable = known.read && missing == null
    val shown = LocalWidgetsShown.current
    // The card can be seen: the page is in view and the card is on screen ([cardSeen]).
    val visible = cardSeen()
    if (actions != null && shown && runnable) {
        // The card came into view (the page did, home came back with the page in view, or the page
        // was scrolled to it): run the script once if it never filled the widget, or if its content
        // is old or came from code that an update replaced. A card below the fold waits until it is
        // scrolled into view. A script that is switched on again starts this again, so its card is
        // filled at once.
        if (visible) LaunchedEffect(key, actions, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var asked = -1L
                snapshotFlow { state }.collectLatest { s ->
                    if (s == null) return@collectLatest
                    // One request for each state. A run that fails or shows nothing moves the state's
                    // time, and that state is then not old (WidgetAge.due).
                    val last = WidgetAge.last(s.setAt, s.triedAt)
                    while (last != asked) {
                        if (WidgetAge.due(
                                s.setAt,
                                s.triedAt,
                                s.spec?.base?.staleAfter,
                                System.currentTimeMillis(),
                                outdated = s.outdated,
                            )
                        ) {
                            asked = last
                            actions.refresh(key)
                        } else {
                            // Content can grow old while the card shows.
                            delay(LOOK_AGAIN_MS)
                        }
                    }
                }
            }
        }
        // `refresh` in the description: run again that often, only while the card can be seen. A card
        // that comes back into view after that time runs at once.
        val every = state?.spec?.base?.refresh
        val lastRun =
            rememberUpdatedState(state?.let { WidgetAge.last(it.setAt, it.triedAt) } ?: 0L)
        if (every != null && visible) LaunchedEffect(key, actions, lifecycle, every) {
            val period = every.coerceAtLeast(MIN_REFRESH_S) * 1000L
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    // A card with no run yet is being filled: its first run is on its way. A clock set back
                    // counts as no time passed, so the card waits one period, not the jump as well.
                    val since = lastRun.value.let {
                        if (it == 0L) 0L else (System.currentTimeMillis() - it).coerceIn(
                            0L,
                            period
                        )
                    }
                    if (since < period) delay(period - since)
                    actions.refresh(key)
                    // A run takes a while to end, and a request can be dropped: wait a period in any case.
                    delay(period)
                }
            }
        }
    }

    // What is stored counts only while the script can fill the card. Kolahal forgets it when a script goes or is switched.
    // From here on it is what the card draws: a run that goes on may show something of its own over the
    // stored content (WidgetState.step). What asks for runs, above, and the stamp see the stored state only.
    val s = remember(state) { state?.drawn }.takeIf { missing == null }
    val spec = s?.spec
    // Nothing stored and no run ended yet: the widget was just placed, and its first run is on its way.
    val fresh = s != null && !s.hasContent && s.setAt == 0L && s.triedAt == 0L
    var gaveUp by remember(key) { mutableStateOf(false) }
    // The wait starts when the card can be seen, as its first run does.
    LaunchedEffect(key, fresh, visible) {
        if (!fresh) {
            // The next first run gets its own wait: a script that was off and is on again.
            gaveUp = false
        } else if (visible && !gaveUp) {
            delay(LOADING_MS)
            gaveUp = true
        }
    }
    // The failed run's own words, for a card with nothing else to show. Without "tap to edit": a tap
    // here refreshes, or opens Scripts.
    val failure = remember(s?.error) { WidgetWords.cardError(s?.error) }
    // A switch that is off for the script stopped the last run, so a run asked for by a tap would
    // stop the same way. A tap that would run the script opens the Scripts screen, where the switch
    // is. A tap never turns the switch on itself. A link of the card's own still opens.
    val toScripts = s?.switchOff == true && spec?.base?.tap?.url == null
    // The phone's network, read only once the first run is late: the card then says why it waits.
    val offline = if (fresh && gaveUp && known.script?.online == true) offlineNow(context) else false
    val note = contentNote(missing, s, failure, fresh, gaveUp, offline)
    val title = spec?.base?.title ?: ref.titled(known.script?.title ?: ref.script)
    // The minute's tick, from the header's clock: content grows old, and a countdown's words change.
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val clock24 = rememberClock24()
    // Last updated, on the card's settings page: when the content was set shows always, not only once it is old.
    val always = WidgetParts.UPDATED in LocalShownParts.current
    val footer = remember(s, minute, zone, clock24, always) {
        s?.let {
            WidgetWords.footer(
                it.hasContent,
                WidgetAge.saysAge(
                    it.setAt,
                    it.spec?.base?.staleAfter,
                    it.spec is WidgetSpec.Toggles,
                    minute.time
                ),
                it.setAt,
                it.triedAt,
                it.error != null,
                minute.time,
                zone,
                clock24,
                always
            )
        }
    }
    // Only the words of a kind that tells the time change with it: a countdown, a clock, an agenda.
    val now = if (WidgetWords.timed(spec)) minute.time / 1000 else 0L
    // A clock and an agenda say a time of day. A screen reader hears it in the form the card writes it.
    val lastIsToday = rememberLastIsToday(spec, s?.setAt ?: 0L)
    val description = remember(title, spec, note, failure, footer, now, zone, clock24, lastIsToday) {
        val content = when {
            spec != null -> WidgetWords.description(title, spec, now, zone, clock24, lastIsToday = lastIsToday)
            note == CardNote.LOADING -> "$title: loading"
            note == CardNote.FAILED -> "$title: $failure"
            note == CardNote.NOTHING -> "$title: ${WidgetWords.NOTHING}"
            note == CardNote.NOT_LOADED -> "$title: ${WidgetWords.NOT_LOADED}"
            note == CardNote.NO_NETWORK -> "$title: ${WidgetWords.NO_NETWORK}"
            note == CardNote.UNAVAILABLE -> "$title: ${WidgetWords.UNAVAILABLE}"
            note == CardNote.REMOVED -> "$title: ${WidgetWords.REMOVED}"
            note == CardNote.OFF -> "$title: ${WidgetWords.OFF}"
            note == CardNote.WIDGET_OFF -> "$title: ${WidgetWords.WIDGET_OFF}"
            note == CardNote.NOT_SET_UP -> "$title: ${WidgetWords.NOT_SET_UP}"
            note == CardNote.NO_WIDGET -> "$title: ${WidgetWords.NO_WIDGET}"
            else -> title
        }
        if (footer == null) content else "$content. ${footer.said}"
    }
    val tap = spec?.cardTap
    val onClick: (() -> Unit)? = remember(actions, key, tap, missing, toScripts) {
        actions?.let { a ->
            when {
                missing != null -> noteTap(missing, key, a)
                toScripts -> {
                    { a.openScripts() }
                }

                else -> {
                    { a.tap(key, tap ?: NO_TAP) }
                }
            }
        }
    }
    val onLongClick: (() -> Unit)? = remember(actions) { actions?.let { a -> { a.longPress() } } }
    val onTap: ((WidgetTap) -> Unit)? =
        remember(actions, key) { actions?.let { a -> { t: WidgetTap -> a.tap(key, t) } } }
    // A menu of the card, a row or an event opens in the page's long-press sheet; its entries are taps.
    val menus: CardMenus? = remember(actions, key) {
        actions?.let { a -> CardMenus(open = { m -> a.menu(key, m) }, arrange = { a.longPress() }, run = { t -> a.tap(key, t) }) }
    }
    // The runs its buttons' taps started, so that each button shows its own.
    val stepping = state?.step != null
    val runs = remember(actions, key, stepping) { actions?.going?.let { CardRuns(key, it, stepping) } }
    // The time of the last run that ended, whether it showed something or failed, and while a tap's run goes on
    // the one before it. A switch that waits for its script stops waiting when this moves. What a run shows on
    // the way doesn't move it.
    val ended = state?.takeIf { missing == null }?.let { WidgetAge.last(it.setAt, it.triedAt) } ?: 0L
    val stamp = remember(key) { HeldStamp() }.at(ended, going = runs?.anyGoing() == true)
    CompositionLocalProvider(LocalContentSetAt provides (s?.setAt ?: 0L), LocalCardRuns provides runs) {
        WidgetCard(
            title = title,
            height = height,
            spec = spec,
            note = note,
            description = description,
            modifier = Modifier.testTag("widget:$key"),
            failure = failure,
            footer = footer,
            onClick = onClick,
            // With no action of its own, a tap on the card refreshes it.
            onClickLabel = when {
                missing != null -> noteTapLabel(missing)
                toScripts -> "open plugins"
                tap == null -> "refresh"
                else -> tap.label
            },
            onLongClick = onLongClick,
            onTap = onTap,
            menus = menus,
            stamp = stamp,
        )
    }
}

/** The Battery and network card's pure parts: what it draws and says for the device's [Status]. */
internal object BatteryCards {
    /** At this level and under it, the ring is in the "bad" color, as the header's battery is. */
    const val LOW = 15

    /**
     * The network in words. [network] is [Status.network]: a kind (`wifi`, `cell`, `eth`, `vpn`,
     * `net`), with `?` after it while Android has not found the internet through it, or `offline`.
     * With [short], such a network is "No internet" alone, to fit beside the ring. [vpn] is said after
     * the connection; [short] has no room for it, and the card shows a key.
     */
    fun network(network: String, short: Boolean = false, vpn: Boolean = false): String {
        val kind = network.trim().lowercase()
        val word = when (kind.removeSuffix("?")) {
            "wifi" -> "Wi-Fi"
            "cell" -> "Mobile data"
            "eth" -> "Ethernet"
            "vpn" -> "VPN"
            "offline", "" -> "Offline"
            else -> "Online"
        }
        val named = if (vpn && !short && word != "VPN" && word != "Offline") "$word, VPN" else word
        return when {
            !kind.endsWith("?") || word == "Offline" -> named
            short -> "No internet"
            else -> "$named, no internet"
        }
    }

    /** The level, 0 to 100. Null when the phone does not say. */
    private fun level(status: Status): Int? = status.batteryPct?.coerceIn(0, 100)

    /**
     * The card's title says whether the phone is on power, because a line beside the ring has no room
     * for that and the network: "Charging", "Charged" at 100%, or "Battery".
     */
    fun title(status: Status): String = when {
        !status.charging -> "Battery"
        (level(status) ?: 0) >= 100 -> "Charged"
        else -> "Charging"
    }

    /**
     * The card: the level as a ring with the percent, and the network as its label, with its icon.
     * - The ring stands still, also while charging. A wave would say "working".
     * - The color says what a 1×1 card has no words for: good while on power, bad when low.
     */
    fun spec(status: Status): WidgetSpec.Progress {
        val level = level(status)
        val color = when {
            level == null -> StyledText.ColorRole.MUTED
            status.charging -> StyledText.ColorRole.GOOD
            level <= LOW -> StyledText.ColorRole.BAD
            else -> null
        }
        return WidgetSpec.Progress(
            base = WidgetBase(title = title(status), color = color),
            value = (level ?: 0).toFloat(),
            max = 100f,
            text = level?.let { "$it%" } ?: "–",
            label = network(status.network, short = true),
            // The network's icon before its name, as the header has it. A network with no internet keeps its icon.
            // With a VPN on, the key takes that place.
            labelIcon = if (status.vpn && status.network != "offline") R.drawable.ic_key
            else networkIcon(status.network.trim().lowercase().removeSuffix("?")),
            // A ring in every box. Without this a wide box draws a bar.
            style = "ring",
        )
    }

    /** The whole card for a screen reader: "Battery: 82%, charging, Wi-Fi". */
    fun said(status: Status): String {
        val level = level(status)
        val power = when {
            !status.charging -> null
            (level ?: 0) >= 100 -> "charged"
            else -> "charging"
        }
        return "Battery: " + listOfNotNull(level?.let { "$it%" } ?: "level unknown",
            power,
            network(status.network, vpn = status.vpn)).joinToString(", ")
    }
}

/**
 * The built-in Battery and network card. Kolahal fills it from [DeviceStatus], the flow the header
 * reads, so it is right when you look and needs no script and no run. A tap opens Android's battery
 * screen, as the header's battery does. With a [sample] it shows that and reads nothing.
 */
@Composable
private fun BatteryWidget(height: Dp, actions: WidgetCardActions?, sample: Status? = null) {
    val status = sample ?: run {
        val context = LocalContext.current.applicationContext
        val device = remember(context) { DeviceStatus.get(context) }
        device.status.collectAsStateWithLifecycle().value
    }
    // The next alarm is in the status too. The card does not show it, so it is no reason to draw again.
    val shown = remember(
        status.batteryPct,
        status.charging,
        status.network,
        status.vpn,
    ) { status.copy(nextAlarm = null) }
    val spec = remember(shown) { BatteryCards.spec(shown) }
    val description = remember(shown) { BatteryCards.said(shown) }
    val onClick: (() -> Unit)? = remember(actions) { actions?.let { a -> { a.openBattery() } } }
    val onLongClick: (() -> Unit)? = remember(actions) { actions?.let { a -> { a.longPress() } } }
    // The Shape look gives the battery a shape by its level (batteryPolygon).
    CompositionLocalProvider(LocalBattery provides shown) {
        WidgetCard(
            title = BatteryCards.title(shown),
            height = height,
            spec = spec,
            note = null,
            description = description,
            modifier = Modifier.testTag("widget:${WidgetSource.builtin(WidgetSource.BATTERY)}"),
            onClick = onClick,
            onClickLabel = "battery settings",
            onLongClick = onLongClick,
        )
    }
}

/**
 * A card on the widgets page, which says whether some of it is on screen ([LocalCardOnScreen]).
 * The page scrolls: a card below the fold neither moves nor refreshes ([cardSeen]).
 * [card] is its name in a crash report, should home stop while it is composed, measured or drawn ([DrawnCard]).
 */
@Composable
internal fun OnScreenCard(card: String? = null, content: @Composable () -> Unit) {
    var onScreen by remember { mutableStateOf(false) }
    val named = remember(card) {
        if (card == null) Modifier else Modifier
            .layout { measurable, constraints ->
                val placeable = DrawnCard.during(card) { measurable.measure(constraints) }
                layout(placeable.width, placeable.height) { DrawnCard.during(card) { placeable.place(0, 0) } }
            }
            .drawWithContent { DrawnCard.during(card) { drawContent() } }
    }
    Box(Modifier.onVisibilityChanged(minFractionVisible = 0f) { onScreen = it }.then(named)) {
        // Not a try: when the content throws, the name stays for the report.
        val outer = DrawnCard.now
        if (card != null) DrawnCard.now = card
        CompositionLocalProvider(LocalCardOnScreen provides onScreen, content = content)
        if (card != null) DrawnCard.now = outer
    }
}
