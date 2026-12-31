// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.animation.ValueAnimator
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.terminal.Notice
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.scripts.lineHeightDp
import com.mtwabpin.kolahal.ui.theme.OnGround
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.FittedLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/**
 * [produceState] for a read that runs on [Dispatchers.IO] and may fail, such as a database query.
 * - [read] runs again whenever one of [keys] changes.
 * - A failure is logged through [Quietly] as "[what] failed: …", at most once a day, and the value
 *   stays as it was: [initial], or the last read that worked.
 * - [catches]: which failures are the read's own. For a read of the database alone it is [Quietly.isPhones], so that a fault
 *   in our own SQL still stops Kolahal.
 * - The value is set on the main thread, where composition reads it. Where the effect resumes off it (a
 *   test's effects run unconfined, so the code goes on on the IO thread), a write there while a frame is
 *   composed could be missed, and the value never shown.
 */
@Composable
fun <T> produceIo(
    initial: T,
    vararg keys: Any?,
    what: String,
    catches: (Exception) -> Boolean = { true },
    read: suspend () -> T,
): State<T> {
    val context = LocalContext.current.applicationContext
    return produceState(initial, *keys) {
        val result = withContext(Dispatchers.IO) {
            try {
                Result.success(read())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!catches(e)) throw e
                Quietly.report(context, what, e)
                Result.failure(e)
            }
        }
        withContext(Dispatchers.Main.immediate) { result.onSuccess { value = it } }
    }
}

/**
 * Auto size for a control's words: words that don't fit shrink from [style]'s size down to [smallest] as drawn at the
 * usual font size, at every font size, then end in "…". With [smallest] at its default, the style's own size, words
 * shrink only at a large font size, and never below what the usual font size draws. The Settings tabs (down to 10 sp),
 * the connected choices and the Feeds window's picker shrink their words with it.
 */
@Composable
internal fun shrinkToFit(style: TextStyle = LocalTextStyle.current, smallest: TextUnit = style.fontSize): TextAutoSize =
    TextAutoSize.StepBased(
        minFontSize = (smallest.value / LocalDensity.current.fontScale).sp,
        maxFontSize = style.fontSize,
        stepSize = 1.sp,
    )

/**
 * How tall a line of [style] is drawn. Its line height alone doesn't say it: with large text Android scales small sizes
 * more than bigger ones, and a line keeps its proportion to its letters.
 */
@Composable
internal fun lineRoom(style: TextStyle): Dp =
    with(LocalDensity.current) { style.fontSize.toDp() } * (style.lineHeight.value / style.fontSize.value)

/**
 * A tab page's title, on one line beside its actions. At a large font size a full bar (Plugins has four buttons)
 * leaves less than the word needs on a narrow phone: the word shrinks ([shrinkToFit]).
 */
@Composable
internal fun TabTitle(text: String) =
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = shrinkToFit(smallest = 14.sp))

/**
 * Single-select connected button group (Material 3 Expressive). [label] gives the words shown for a choice; the test tag keeps the choice itself.
 * A choice's words are on one line. At a large font size, words that don't fit shrink ([shrinkToFit]). With [fits], one
 * for each choice, they are as those say instead, centered on up to two lines, and the buttons are as tall as the tallest.
 * [contentPadding]: the room inside each button around its words. [description]: what a screen reader reads for a
 * choice, in place of its words (null: its words).
 */
@Composable
internal fun ConnectedChoices(
    choices: List<String>,
    selected: String,
    tagPrefix: String = "choice ",
    label: (String) -> String = { it },
    fits: List<FittedLabel>? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = ToggleButtonDefaults.contentPaddingFor(ToggleButtonDefaults.size),
    description: ((String) -> String)? = null,
    onPick: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        modifier = modifier
            .fillMaxWidth()
            .then(if (fits != null) Modifier.height(IntrinsicSize.Min) else Modifier),
    ) {
        choices.forEachIndexed { i, choice ->
            val fit = fits?.get(i)
            ToggleButton(
                checked = choice == selected,
                onCheckedChange = { onPick(choice) },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = contentPadding,
                modifier = Modifier
                    .weight(1f)
                    .then(if (fit != null) Modifier.fillMaxHeight() else Modifier)
                    .saysChoice()
                    .testTag(tagPrefix + choice)
                    .then(if (description != null) Modifier.semantics { contentDescription = description(choice) } else Modifier),
            ) {
                Text(
                    label(choice),
                    style = fit?.style ?: LocalTextStyle.current,
                    maxLines = fit?.lines ?: 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    autoSize = if (fit == null) shrinkToFit() else null,
                )
            }
        }
    }
}

/**
 * For what stands before or after a list row's title: an icon, a checkbox, a value. It is on the title's line, centered,
 * however tall the row and large the text. Material puts it at the top of a row of three lines or more, so an icon stood
 * over the middle of a large title, and a small value over that of any.
 */
@Composable
internal fun Modifier.onFirstLine(): Modifier {
    val line = MaterialTheme.typography.bodyLarge.lineHeightDp()
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        val height = maxOf(placeable.height, line.roundToPx())
        layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2) }
    }
}

data class Action(
    val icon: Int,
    val title: String,
    val subtitle: String,
    val chevron: Boolean = false,
    val onClick: () -> Unit
)

/** A segmented group of clickable rows. [leading], when given, takes the place of each row's icon: a picture, by the row's index. */
@Composable
fun ActionGroup(actions: List<Action>, leading: (@Composable (Int) -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        actions.forEachIndexed { i, a ->
            SegmentedListItem(
                colors = segColors(),
                onClick = a.onClick,
                shapes = segShapes(i, actions.size),
                leadingContent = {
                    if (leading != null) leading(i)
                    else Icon(
                        painterResource(a.icon),
                        null,
                        Modifier.onFirstLine(),
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                supportingContent = { Text(a.subtitle) },
                trailingContent = if (a.chevron) {
                    {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            null,
                            Modifier.onFirstLine(),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else null,
            ) { Text(a.title) }
        }
    }
}

/**
 * The title over a group of rows on a page, 24 dp under what is before it. A screen reader can move from one to the
 * next as headings. [first]: nothing is before it on the page, whose list has [LIST_TOP] of that already.
 */
@Composable
fun GroupHeader(title: String, first: Boolean = false) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = if (first) 24.dp - LIST_TOP else 24.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/**
 * A list row's title with its [value] at the end of the same line, both on one baseline. For a row whose slider or bar
 * is as wide as the row: beside a trailing value it ended where that began, so each row's had another length.
 */
@Composable
internal fun TitleAndValue(title: @Composable () -> Unit, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).alignByBaseline()) { title() }
        Box(Modifier.alignByBaseline()) { value() }
    }
}

/**
 * Chips or buttons that wrap to more rows, 8 dp apart. Nothing between the rows: each takes touches over 48 dp, and what
 * shows of it is smaller, 32 dp of a chip and 40 of a button, so the rows already look 8 dp apart or more.
 */
@Composable
internal fun WrapRow(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) = FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
    content = content,
)

/** The gap under a row of a group, on a page whose list has none of its own between its items: Settings and what looks like it. */
internal fun Modifier.rowGap(): Modifier = padding(bottom = ListItemDefaults.SegmentedGap)

/** The title of a sheet, or of a page's part as large as one: a heading for a screen reader, which can jump to it. */
@Composable
internal fun SheetTitle(title: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * Whether text is so large that a row's words need its whole width: its buttons then go under them. Up to this size they
 * are beside the words.
 */
@Composable
internal fun largeText(): Boolean = LocalDensity.current.fontScale > 1.3f

/** This width for a card of a set width with a name in it: up to half wider as the text grows, so the name still fits. */
@Composable
internal fun Dp.withText(): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

/**
 * What stands between a dialog's title and its buttons, one under the other, [gap] apart. Material's dialog keeps the
 * buttons and cuts off what doesn't fit over them: with large text, over the keyboard, or on a phone on its side. This
 * scrolls instead, and goes to the field one types in.
 */
@Composable
internal fun DialogBody(gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(gap),
    content = content,
)

/** Two buttons in one place of a dialog, as Clear beside Cancel: 8 dp apart, as the dialog's own two are. */
@Composable
internal fun DialogButtons(content: @Composable RowScope.() -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** A part of a sheet after others: 16 dp over its title ([SectionTitle]), and 4 under it. */
@Composable
internal fun SheetSection(title: String) {
    Spacer(Modifier.height(16.dp))
    SectionTitle(title)
    Spacer(Modifier.height(4.dp))
}

/** The title over a group of rows on a sheet, a heading for a screen reader. A page uses [GroupHeader]. */
@Composable
internal fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * A label over chips or a row, on a page or a sheet, as a text field has its own inside it. It starts where they do.
 * A [heading] for a screen reader, unless what is under it says the label itself, as a form's fields do. It is 8 dp over
 * what follows; [chips] have that room already, the touch area over what shows of them.
 */
@Composable
internal fun FieldLabel(label: String, modifier: Modifier = Modifier, heading: Boolean = true, chips: Boolean = false) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(bottom = if (chips) 0.dp else 8.dp)
            .then(if (heading) Modifier.semantics { heading() } else Modifier),
    )
}

/**
 * The head of a folded group at the end of a list: [title] ("Done · 3", "Past · 5") and a chevron
 * that turns as a tap opens or folds it ([open], [onToggle]). It is the first row of its group,
 * tagged [tag]. A screen reader hears Expanded or Collapsed. Off ([enabled] false) while the group
 * shows anyway, as Todo's Done does while searching.
 */
@Composable
internal fun FoldHeader(
    title: String,
    open: Boolean,
    shapes: ListItemShapes,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    SegmentedListItem(
        onClick = onToggle,
        shapes = shapes,
        enabled = enabled,
        colors = segColors(),
        trailingContent = {
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(if (open) 180f else 0f),
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .testTag(tag),
    ) { Text(title, color = rowWords().grey) }
}

@Composable
fun BackButton(onClick: () -> Unit) {
    LabeledIconButton(R.drawable.ic_arrow_back, "Back", onClick = onClick)
}

/**
 * A Material screen page with a top bar and a list. The top bar has [title], Back (calls [onBack])
 * and, on a tab page, [actions]; on a page of its own, [barActions].
 * - A page of its own has a large top bar, with [subtitle], that collapses as the list scrolls. Its
 *   [actions] go in a bar at the bottom, within reach of a thumb ([PageBar]); [floatingActionButton]
 *   then sits at the end of their row, so the bar is one short row. A page without actions has no bar.
 * - A tab page ([tabs]: Settings, Scripts, Shaders, Feeds) has one line at the top, Back, the title
 *   and the [actions], and the navigation bar ([FeatureTabs]) at the bottom. [search] is behind a
 *   button that floats at the bottom end: a standard one alone, or a small one over the page's
 *   floating button ([SearchButton]). The button puts the search field in the navigation bar's
 *   place, focused, with the keyboard up ([OpenSearch]); the navigation bar and the floating buttons
 *   are hidden while it is open. Its ✕, or Back once the keyboard is down, empties it and closes it.
 *   A page with a [search] is laid out as a tab page, with or without [tabs].
 * - [barActions]: on a page of its own, controls in the top bar beside the title, for what changes
 *   the whole list (a filter). Not on a tab page, whose top bar has [actions].
 * - [bottomBar]: other controls at the bottom, under the actions. A page with no tabs, search,
 *   actions or bottom bar has nothing at its bottom: its floating button and snackbar sit above the
 *   navigation bar.
 * - The list keeps the page's side margins, adds [top] and [bottom] padding beyond the bars, and
 *   spaces its rows with [verticalArrangement]. It also leaves room at its end for the floating
 *   buttons and for the navigation bar, also on a page with nothing else at the bottom, so the last
 *   row scrolls clear of them.
 * - Without [imePadding], the page stays full screen height while a keyboard shows. With it, the
 *   bottom bar sits on the keyboard.
 * - [fade] (1 to 0) fades the page background, its bars and navigation bar scrim. Settings uses it
 *   while home shows through.
 * - [pinned] stays between the top bar and the list. The list scrolls under it.
 * - [state] and [listModifier] go to the list. A page uses them to follow its rows, for example
 *   while the user drags one.
 * - [reach] (with [state]): a drag down at the top, once the top bar is open, brings the list down
 *   until its first row is at the middle of the list's area, for one hand ([ListReach]). A drag up
 *   takes that room away before the top bar collapses. Each list starts at rest: a page opened, or
 *   the page come back to. While the search is open the list doesn't come down. Settings uses it.
 * - With [tabs], in the pages' window ([LocalTabPages]): the page follows a sideways swipe that none of its
 *   parts takes, to the tab beside it ([tabDrags]), and its list doesn't scroll meanwhile. Not while the
 *   search is open, where the tabs are hidden.
 * - The rows are [PAGE_WIDTH] wide at most, in the middle of a wider window ([pageSides]); with [wide], as
 *   wide as the window: a table of many columns.
 */
// [listModifier] goes to the list, not the page, so it isn't named `modifier`.
@Suppress("ModifierParameter")
@Composable
internal fun GuiListPage(
    title: @Composable () -> Unit,
    subtitle: (@Composable () -> Unit)?,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    barActions: (@Composable RowScope.() -> Unit)? = null,
    search: PageSearch? = null,
    tabs: (@Composable () -> Unit)? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    imePadding: Boolean = true,
    fade: (() -> Float)? = null,
    top: Dp = LIST_TOP,
    bottom: Dp = 32.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    pinned: (@Composable () -> Unit)? = null,
    state: LazyListState? = null,
    listModifier: Modifier = Modifier,
    reach: Boolean = false,
    wide: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    // A tab page; a page with a search (the Shaders tab in a test, without the tabs) is laid out as one.
    val tabPage = tabs != null || search != null
    // Only actions in the bar: the floating button joins their row, at its end.
    val fabInBar = !tabPage && actions != null && floatingActionButton != null
    // A tab page's search: open, and whether the field takes the focus as it shows (after the button).
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    val searching = searchOpen && search != null
    val keyboard = LocalSoftwareKeyboardController.current
    val closeSearch: () -> Unit = {
        search?.onQuery?.invoke("")
        searchOpen = false
        keyboard?.hide()
    }
    // With the keyboard up, Back hides it first (the keyboard takes it); then Back closes the search.
    BackHandler(enabled = searching) { closeSearch() }
    // The list's room to come down for one hand ([reach]). A new one, at rest, for each list's state:
    // a page opened, or the page come back to. The page going out keeps its own while it moves out.
    val density = LocalDensity.current
    val comesDown = if (reach && state != null) remember(state, density, top) { ListReach(state, density, top) } else null
    SideEffect { comesDown?.enabled = !searching }
    // A swipe to the tab beside, only where the tabs show. Whether they do is read when a finger goes down,
    // so the gesture isn't started again on each composition.
    val tabPages = LocalTabPages.current
    val tabsShow = rememberUpdatedState(tabs != null && !searching)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipes = if (tabs != null && tabPages != null) remember(tabPages, tabsShow, rtl) { Modifier.tabDrags(tabPages, rtl) { tabsShow.value } } else Modifier
    // A large bar that collapses as the list scrolls, or on a tab page a medium one kept collapsed, at a small bar's height.
    val large = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fold = with(LocalDensity.current) {
        (TopAppBarDefaults.MediumFlexibleAppBarWithoutSubtitleExpandedHeight - TopAppBarDefaults.MediumAppBarCollapsedHeight).toPx()
    }
    val small = TopAppBarDefaults.pinnedScrollBehavior(
        rememberTopAppBarState(initialHeightOffsetLimit = -fold, initialHeightOffset = -fold)
    )
    val scroll = if (tabPage) small else large
    val surface = MaterialTheme.colorScheme.surface
    val faded = if (fade != null) Modifier.graphicsLayer { alpha = fade() } else Modifier
    // How tall the floating buttons are, for the room the list leaves under its last row. Kept with
    // the page's saved state, so a page come back to ([PageStack]) has its room from the first frame:
    // without it a list at its end would be pushed back by that much.
    var fabHeight by rememberSaveable { mutableIntStateOf(0) }
    val fabRoom = with(LocalDensity.current) {
        if (!searching && !fabInBar && fabHeight > 0) fabHeight.toDp() + FAB_SPACING else 0.dp
    }
    // Something at the bottom: the tabs or the open search, the actions, or the caller's bar.
    val hasBar = tabPage || actions != null || bottomBar != null
    Scaffold(
        modifier = (if (imePadding) Modifier.imePadding() else Modifier)
            .then(if (fade != null) Modifier.drawBehind { drawRect(surface.copy(alpha = fade())) } else Modifier)
            // The reach is the top bar's parent. A drag down reaches the parent after the child, so the
            // bar opens before the list comes down; a drag up reaches it before the child, so the list
            // goes back up before the bar collapses.
            .then(if (comesDown != null) Modifier.nestedScroll(comesDown) else Modifier)
            .nestedScroll(scroll.nestedScrollConnection)
            .then(swipes),
        // When fading, the page draws its own background. A transparent container has no content color, so set it here.
        containerColor = if (fade != null) Color.Transparent else surface,
        contentColor = if (fade != null) MaterialTheme.colorScheme.onSurface else contentColorFor(
            surface
        ),
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        topBar = {
            if (tabPage) MediumFlexibleTopAppBar(
                title = title,
                navigationIcon = { BackButton(onBack) },
                actions = actions ?: {},
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = surface),
                modifier = faded,
            ) else LargeFlexibleTopAppBar(
                title = title,
                subtitle = subtitle,
                actions = barActions ?: {},
                navigationIcon = { BackButton(onBack) },
                scrollBehavior = scroll,
                modifier = faded,
            )
        },
        // A page with nothing at the bottom emits nothing there. An empty column would be a bar 0 dp
        // tall, and the scaffold would then put the floating button, the snackbar and the content's
        // end on the window's edge, under the navigation bar, instead of above it.
        bottomBar = {
            if (hasBar) Column(faded) {
                if (tabPage) AnimatedContent(
                    targetState = searching,
                    transitionSpec = { fadeIn(tween(SEARCH_SWAP_MS)) togetherWith fadeOut(tween(SEARCH_SWAP_MS)) },
                    label = "search",
                ) { open ->
                    val shown = search
                    if (open && shown != null) OpenSearch(shown, focusSearch, onClose = closeSearch)
                    else tabs?.invoke()
                } else if (actions != null) PageBar(
                    actions = actions,
                    end = if (fabInBar) floatingActionButton else null,
                )
                bottomBar?.invoke()
            }
        },
        floatingActionButton = {
            if (!tabPage) {
                if (!fabInBar) Box(Modifier.onSizeChanged { fabHeight = it.height }) { floatingActionButton?.invoke() }
            } else AnimatedVisibility(
                visible = !searching,
                enter = fadeIn(tween(SEARCH_SWAP_MS)),
                exit = fadeOut(tween(SEARCH_SWAP_MS)),
            ) {
                Column(
                    Modifier.onSizeChanged { fabHeight = it.height },
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (search != null) SearchButton(
                        search.label,
                        small = floatingActionButton != null,
                        onClick = {
                            focusSearch = true
                            searchOpen = true
                        },
                        modifier = faded,
                    )
                    floatingActionButton?.invoke()
                }
            }
        },
    ) { padding ->
        // With a pinned item, the bar padding goes above that item instead of inside the list.
        val frame = if (pinned != null) 0.dp else padding.calculateTopPadding()
        // Clear of the bars at the bottom (or the navigation bar, on a page without one) and the floating buttons over them.
        val listBottom = padding.calculateBottomPadding() + fabRoom + bottom
        // Clear of the camera and of navigation buttons at a side, as the bars are.
        val sides = pageSides(most = if (wide) Dp.Infinity else PAGE_WIDTH)
        val listPadding = if (comesDown != null) {
            remember(comesDown, frame, listBottom, sides) { comesDown.padding(sides.start, sides.end, bottom = listBottom, frame = frame) }
        } else sides.padding(top = frame + top, bottom = listBottom)
        Column(Modifier.fillMaxSize()) {
            // With a pinned item, the bar padding goes above that item instead of inside the list.
            if (pinned != null) Box(Modifier.padding(top = padding.calculateTopPadding()).padding(sides.beyond)) { pinned() }
            LazyColumn(
                state = state ?: rememberLazyListState(),
                contentPadding = listPadding,
                verticalArrangement = verticalArrangement,
                // A finger that swipes to another tab doesn't scroll the list on the way.
                userScrollEnabled = tabPages?.held != true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // A list brought down follows its height: a shorter window doesn't leave it below.
                    .onSizeChanged { comesDown?.fit() }
                    .navigationBarScrim(fade ?: { 1f })
                    .then(listModifier),
                content = content,
            )
        }
    }
}

/** How far a floating button sits above the bar under it, as Material's scaffold places it. */
private val FAB_SPACING = 16.dp

/** How long the navigation bar and the open search take to swap, fading. */
private const val SEARCH_SWAP_MS = 150

/**
 * Shows [TerminalViewModel.notice] as a snackbar. Each new notice shows once: one shown to the end is
 * marked [Notice.done], so a screen built again from the same view model (a rotation, a theme change)
 * doesn't show it, or offer its Undo, again. One cut short by the rebuild shows again, in full.
 * A notice with Undo stays 10 seconds, longer than others, because it is about changes to scripts.
 */
@Composable
internal fun rememberNoticeSnackbar(vm: TerminalViewModel): SnackbarHostState =
    rememberNoticeSnackbar(vm.notice)

/** The same, for a page that has only the [notices], or notices of its own (a plugin's page). */
@Composable
internal fun rememberNoticeSnackbar(notices: StateFlow<Notice?>): SnackbarHostState {
    val notice by notices.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        val n = notice?.takeUnless { it.done } ?: return@LaunchedEffect
        val undo = n.undo
        // A rebuild cancels showSnackbar, which throws: the notice isn't marked and shows again.
        val result = if (undo == null) snackbar.showSnackbar(n.text)
        else snackbar.showSnackbar(n.text, actionLabel = "Undo", duration = SnackbarDuration.Long)
        if (n.markDone() && result == SnackbarResult.ActionPerformed) undo?.invoke()
    }
    return snackbar
}

/** A modal sheet state that is either fully open or closed. It has no half-open stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberExpandedSheetState(): SheetState =
    rememberBottomSheetState(
        SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

/**
 * A bottom sheet over a GUI page. It is fully open or closed ([rememberExpandedSheetState]), in
 * the sheets' color, and its content is a column with 24 dp at each side. Its grey and red words
 * read on that color ([OnGround]). It hides the bars that home hides ([DialogBars]).
 * - [scroll]: the column scrolls. For a sheet that can be taller than the screen.
 * - [scrimColor]: what dims the page behind it. Transparent leaves the page as it is.
 * - [foot]: the sheet's main actions, pinned at its bottom edge, near the thumb, with 24 dp at each
 *   side ([SHEET_FOOT_TAG]). The content above it takes the rest of the room and scrolls there
 *   (with [scroll]), so the foot stays in view; on a short sheet it sits right under the content.
 *   It comes last for keys, D-pad and a screen reader too.
 * - [closer]: the content and the foot get it. A button that closes the sheet calls its
 *   [SheetCloser.close], so the sheet slides down as with Back before the button's action runs. A
 *   caller that closes it from outside them makes its own ([rememberSheetCloser], with [onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GuiSheet(
    onDismiss: () -> Unit,
    scroll: Boolean = false,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    /** The space at the sides: 0 for content that goes from edge to edge. */
    sides: Dp = 24.dp,
    closer: SheetCloser = rememberSheetCloser(onDismiss),
    foot: (@Composable ColumnScope.(SheetCloser) -> Unit)? = null,
    content: @Composable ColumnScope.(SheetCloser) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = closer::dismissRequest,
        sheetState = closer.state,
        scrimColor = scrimColor,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { Box(closer.top) { BottomSheetDefaults.DragHandle() } },
    ) {
        OnGround(MaterialTheme.colorScheme.surfaceContainerLow) {
            DialogBars()
            if (foot == null) Column(
                (if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .navigationBarsPadding()
                    .padding(start = sides, end = sides, bottom = 16.dp),
            ) { content(closer) } else {
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(start = sides, end = sides),
                ) { content(closer) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp)
                        .testTag(SHEET_FOOT_TAG),
                ) { foot(closer) }
            }
        }
    }
}

/**
 * Closes a modal sheet from one of its own buttons the way Back and a drag do: [close] slides the
 * sheet down, then calls its dismiss and the action once the sheet is out of sight, without waiting
 * for its motion to settle. So what the action opens, a page or a dialog, comes after the sheet has
 * gone instead of over it. The first close wins: the sheet takes no other tap while it slides down.
 * With Android's animations off, it acts at once.
 * - [state]: the sheet's state, for its `ModalBottomSheet`.
 * - [top]: goes on the sheet's topmost part (its drag handle), to tell when it is out of sight.
 * - [dismissRequest]: the sheet's `onDismissRequest`. Back or a drag while it slides down adds nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
internal class SheetCloser(
    val state: SheetState,
    private val scope: CoroutineScope,
    private val onDismiss: State<() -> Unit>,
) {
    private var leaving = false
    private var outOfSight by mutableStateOf(false)

    val top: Modifier = Modifier.onGloballyPositioned {
        outOfSight = it.positionInRoot().y >= it.findRootCoordinates().size.height
    }

    fun dismissRequest() {
        if (!leaving) onDismiss.value()
    }

    /** Slides the sheet down, then calls its dismiss and [then]. */
    fun close(then: () -> Unit = {}) = slideDown {
        onDismiss.value()
        then()
    }

    /**
     * Slides the sheet down, then runs [then] alone, without the sheet's dismiss: for an action that
     * takes the sheet away itself, or puts a dialog in its place. [then] must take it away.
     */
    fun slideDown(then: () -> Unit) {
        if (leaving) return
        leaving = true
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scope.launch { state.hide() }
            then()
            return
        }
        scope.launch {
            // Out of sight, or settled where the window still shows its edge: whichever comes first.
            val hiding = launch { state.hide() }
            val watching = launch { snapshotFlow { outOfSight }.first { it } }
            select {
                hiding.onJoin {}
                watching.onJoin {}
            }
            watching.cancel()
            then()
        }
    }
}

/**
 * Takes the focus from a sheet's text field, and so puts its keyboard down, for a picker dialog
 * opened from the sheet: call it as the dialog opens, inside the sheet's content (its window has
 * its own focus). The dialog hides the keyboard; without this it comes back a moment after OK and
 * covers the rows under the chip, under a finger already on its way to them (Remind me).
 */
@Composable
internal fun rememberKeyboardDown(): () -> Unit {
    val focus = LocalFocusManager.current
    return remember(focus) { { focus.clearFocus() } }
}

/** A [SheetCloser] for a sheet that [onDismiss] takes away, fully open or closed ([rememberExpandedSheetState]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberSheetCloser(onDismiss: () -> Unit): SheetCloser =
    rememberSheetCloser(onDismiss, rememberExpandedSheetState())

/** A [SheetCloser] for a sheet that [onDismiss] takes away, with its own [state]. */
@ExperimentalMaterial3Api
@Composable
internal fun rememberSheetCloser(onDismiss: () -> Unit, state: SheetState): SheetCloser {
    val scope = rememberCoroutineScope()
    val dismiss = rememberUpdatedState(onDismiss)
    return remember(state) { SheetCloser(state, scope, dismiss) }
}

/** The test tag of a [GuiSheet]'s pinned foot. */
internal const val SHEET_FOOT_TAG = "sheet-foot"

/**
 * The app's dialog with a title and buttons: Material's, with grey and red words that read on its color, [containerColor]
 * ([OnGround]). Its text goes in a [DialogBody], and its title calls [DialogBars], which hides the bars that home hides.
 */
@Composable
internal fun GuiDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
    properties: DialogProperties = DialogProperties(),
) = OnGround(containerColor) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        containerColor = containerColor,
        properties = properties,
    )
}

/**
 * Asks for confirmation before an action that cannot be undone.
 * - [confirm] uses the error color and runs [onConfirm].
 * - [dismiss] (Cancel unless given), Back and a tap outside run [onDismiss].
 * - [icon], if given, shows above the [title].
 * - It hides the bars that home hides ([DialogBars]).
 */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    icon: Int? = null,
    dismiss: String = "Cancel",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    GuiDialog(
        onDismissRequest = onDismiss,
        icon = if (icon != null) {
            { Icon(painterResource(icon), null) }
        } else null,
        title = { DialogBars(); Text(title) },
        text = { DialogBody { Text(text) } },
        confirmButton = { ErrorTextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                Text(
                    dismiss
                )
            }
        },
    )
}

/** A text button in the error color, for an action that removes or replaces something. */
@Composable
internal fun ErrorTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        content = content,
    )
}

/** [wordsAtStart] for a text button that ends a line: its words end where the text above and under them does. [size]: its height. */
@Composable
internal fun Modifier.wordsAtEnd(size: Dp = ButtonDefaults.MinHeight): Modifier =
    offset(x = ButtonDefaults.contentPaddingFor(size).calculateEndPadding(LocalLayoutDirection.current))

/**
 * For a text button that begins a line of a sheet, a dialog or a card, or a row of them: its words, or its icon,
 * start where the text above and under them does. The button's own padding hangs out before that, so its press
 * keeps its full shape. On a page a text button needs none of it: at the page's margin, its words are where the
 * rows' are.
 */
@Composable
internal fun Modifier.wordsAtStart(): Modifier =
    offset(x = -ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight).calculateStartPadding(LocalLayoutDirection.current))

/** The button at the bottom of a page that adds to its list, in reach of the thumb. */
@Composable
internal fun AddButton(add: String, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    SmallExtendedFloatingActionButton(
        onClick = onAdd,
        icon = { Icon(painterResource(R.drawable.ic_add), add) },
        text = { Text(add) },
        modifier = modifier,
    )
}

/** The line a part of a page shows when it has nothing to list: centered, with [top] and [bottom] space from the rows around it. A whole page uses [EmptyPage]. */
@Composable
internal fun EmptyNote(
    text: String,
    modifier: Modifier = Modifier,
    top: Dp = 32.dp,
    bottom: Dp = top
) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = top, bottom = bottom),
    )
}

/**
 * The line a page's search or filters show when they keep nothing ([noMatchText]). It starts where the rows' text
 * starts, under the search field. With [onShowAll], a Show all button under it clears them. A page with
 * nothing to list uses [EmptyPage]. A dialog's rows have no padding of their own: [sides] is 0 there.
 */
@Composable
internal fun NoMatchNote(text: String, sides: Dp = 16.dp, onShowAll: (() -> Unit)? = null) {
    Column {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = sides, vertical = 16.dp)
                .announced()
        )
        // The button's own padding puts its label where the line above starts.
        if (onShowAll != null) TextButton(
            shapes = ButtonDefaults.shapes(),
            onClick = onShowAll,
        ) { Text("Show all") }
    }
}

/**
 * What a list says when its search for [query], or its filters ([filtered]: some are on), keep no [thing]
 * ("setting"): No setting matches “dark”, No shader matches the filters, or both.
 */
internal fun noMatchText(thing: String, query: String, filtered: Boolean = false): String {
    val why = listOfNotNull(
        query.trim().takeIf { it.isNotEmpty() }?.let { "“$it”" },
        "the filters".takeIf { filtered },
    )
    return ("No $thing matches " + why.joinToString(" and ")).trimEnd()
}

/** What a page is, in a line or two under its title and over its rows. The words start where the rows' do. */
@Composable
internal fun PageIntro(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

/** Small text under a page's rows. It explains how they work and names the terminal commands that do the same. */
@Composable
internal fun PageHint(text: String, modifier: Modifier = Modifier, top: Dp = 16.dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, top = top, end = 16.dp),
    )
}

/** A button's icon and label, with Material's icon size and spacing. Use it inside a button. */
@Composable
internal fun IconLabel(icon: Int, text: String) {
    Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(text)
}

/** "5 minutes ago"; [short] gives "5 min. ago" for one-line rows. */
internal fun relative(time: Long, short: Boolean = false): String =
    if (System.currentTimeMillis() - time < DateUtils.MINUTE_IN_MILLIS) "just now" else relativeSpan(
        time,
        short
    )

private fun relativeSpan(time: Long, short: Boolean = false): String =
    DateUtils.getRelativeTimeSpanString(
        time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        // The same flags as the three-argument form, plus the short form when [short] is true.
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or
                (if (short) DateUtils.FORMAT_ABBREV_RELATIVE else 0),
    ).toString()

/**
 * On a list item with a switch at its end (`SegmentedListItem` with `checked`): a screen reader hears "on, switch",
 * as in Android's settings. Without it Material's list item is heard as a checkbox.
 */
internal fun Modifier.saysSwitch(): Modifier = semantics { role = Role.Switch }

/**
 * On a toggle button or a chip that is one choice of a few: a screen reader hears "radio button". Without it Material's
 * are heard as checkboxes, as if several could be on.
 */
internal fun Modifier.saysChoice(): Modifier = semantics { role = Role.RadioButton }

/** On a card that is one choice of a few, whose border alone shows the one picked ([on]): heard as a radio button, selected or not. */
internal fun Modifier.saysChoice(on: Boolean): Modifier = semantics {
    role = Role.RadioButton
    selected = on
}

/** On a slider: a screen reader hears its [name] and its [value] as the row shows it, not the raw number. */
internal fun Modifier.saysValue(name: String, value: String): Modifier = semantics {
    contentDescription = name
    stateDescription = value
}

/** A result or a problem that comes by itself: a screen reader says it as it shows, without looking for it. */
internal fun Modifier.announced(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }

/**
 * On a text field that shows no label: a screen reader says [name] with what is typed. A contentDescription would be read in
 * place of the text, letter by letter too. [filled]: for a field whose placeholder says the same while it is empty.
 */
internal fun Modifier.fieldName(name: String, filled: Boolean = true): Modifier = semantics { if (filled) hintText = name }

/**
 * On a name or a value beside a slider that says both ([saysValue]): a screen reader passes it by, so each is heard once.
 * It stays in the tree tests read.
 */
internal fun Modifier.saidBySlider(): Modifier = semantics { hideFromAccessibility() }

/**
 * A full-width row (56 dp or more). A tap anywhere on it toggles the switch, and a screen reader
 * hears it as a switch, on or off. [color] is the background it sits on.
 */
@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = rowShapes(),
        colors = rowColors(color),
        contentPadding = ROW_PADDING,
        supportingContent = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .saysSwitch(),
    ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
}

/**
 * A [SwitchRow] with its own [supporting] content under the title, such as a list of lines, in the
 * subtitle's style. The whole row is still the one tap, and the switch keeps its place at the end.
 */
@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    supporting: @Composable () -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = rowShapes(),
        colors = rowColors(MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = ROW_PADDING,
        supportingContent = {
            ProvideTextStyle(
                MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                supporting
            )
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .saysSwitch(),
    ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
}

/**
 * On or off, without a box of its own: a row as wide as the page or sheet it is on, 56 dp or more, its
 * [label] and a switch. [detail] is small text under the label. A tap anywhere on the row toggles it, and
 * a screen reader hears it as a switch. It takes no tap while [enabled] is false. [modifier] goes on the row.
 */
@Composable
internal fun PlainSwitchRow(
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.large)
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (detail != null) Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * A full-width row like [SwitchRow], with a value at its end instead of a switch. A tap opens what
 * changes the value. [name] is in the code font, a name from a script, unless [code] is false: then it
 * is words, as a [SwitchRow]'s title.
 * - [detail] shows under the name, unless it is blank.
 * - [value] is in [valueColor]. With [valueMaxWidth], it stays on one line of at most that width,
 *   and a longer one is cut with "…".
 */
@Composable
internal fun ValueRow(
    name: String,
    detail: String,
    value: String,
    valueColor: Color,
    valueMaxWidth: Dp? = null,
    code: Boolean = true,
    onClick: () -> Unit
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = rowShapes(),
        colors = rowColors(MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = ROW_PADDING,
        supportingContent = if (detail.isNotBlank()) {
            {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else null,
        trailingContent = {
            Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                color = valueColor,
                // Without a width limit, these are the defaults of Text: as many lines as it needs.
                maxLines = if (valueMaxWidth != null) 1 else Int.MAX_VALUE,
                overflow = if (valueMaxWidth != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier.onFirstLine().then(if (valueMaxWidth != null) Modifier.widthIn(max = valueMaxWidth) else Modifier),
            )
        },
        // A row without a detail is one line: 48 dp, the touch size, not a list's 56 dp.
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Text(
            name,
            style = if (code) MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge
        )
    }
}

/**
 * The space inside [SwitchRow], [ValueRow] and [IntervalSelector]: none at the sides, so their words
 * line up with the titles and buttons of the sheet or dialog they are on.
 */
private val ROW_PADDING = PaddingValues(vertical = 8.dp)

/** The rows' shape: the large corners, in every state. */
@Composable
private fun rowShapes() = ListItemDefaults.shapes(
    shape = MaterialTheme.shapes.large,
    selectedShape = MaterialTheme.shapes.large,
    pressedShape = MaterialTheme.shapes.large,
)

/**
 * The rows' colors: [color] behind them, on or off. A list's switch row turns another color while it
 * is on; these rows look like the sheet they are on.
 */
@Composable
private fun rowColors(color: Color) = ListItemDefaults.segmentedColors(
    containerColor = color,
    selectedContainerColor = color,
    selectedContentColor = MaterialTheme.colorScheme.onSurface,
    selectedTrailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * Material's Expressive text field colors, but with the container color of the tonal buttons
 * beside it. The default container (`surfaceContainer`) is barely visible on a sheet in these themes.
 */
@Composable
internal fun fieldColors() = TextFieldDefaults.tonalColors().copy(
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
)

/**
 * A page's search field: one line, with the search icon in front and [placeholder] while it is empty.
 * - [clear]: the name of the × button. It shows while there is text, and empties the field. Null: no button.
 * - [onClear]: what × does instead. It then shows even while the field is empty: an open search's ×
 *   closes it ([OpenSearch]).
 * - [keyboardOptions]: for example, a Search key on the keyboard.
 * - [keyboardActions]: what that key does, for example open the first match.
 */
@Composable
internal fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    clear: String? = null,
    onClear: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        // The × fades in with the first letter and out when the field is emptied.
        trailingIcon = popInSlot(clear != null && (query.isNotEmpty() || onClear != null)) {
            LabeledIconButton(R.drawable.ic_close, clear.orEmpty(), onClick = onClear ?: { onQuery("") })
        },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier.noAutofill().fieldName(placeholder, filled = query.isNotEmpty()),
    )
}

/**
 * A filter chip with the number of rows it keeps after its name: "Widget 18".
 * - [on]: the chip is chosen. It is then filled. It has no check mark: the fill already shows it.
 * - A chip that keeps no row (0) is grayed while it is off. A tap on it still works.
 */
@Composable
internal fun CountChip(
    label: String,
    count: Int,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val muted = count == 0 && !on
    val chosen = rememberWordsOn(colors.secondaryContainer)
    FilterChip(
        selected = on,
        onClick = onClick,
        shapes = FilterChipDefaults.shapes(),
        label = {
            Text(buildAnnotatedString {
                append(label)
                append(" ")
                withStyle(SpanStyle(color = if (on) chosen.grey else colors.onSurfaceVariant)) {
                    append(
                        "$count"
                    )
                }
            })
        },
        colors = FilterChipDefaults.filterChipColors(labelColor = colors.onSurfaceVariant),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = on,
            borderColor = if (muted) colors.outlineVariant else colors.outline
        ),
        modifier = modifier,
    )
}

/**
 * Picks how often something runs. It is a row like [SwitchRow]. Its button shows the interval and
 * opens a menu of presets. An interval set from the terminal (not a preset) shows as it is.
 * [container] is the row's color: the sheet's own by default, so the row doesn't show as a box. A
 * dialog, whose color differs, passes [Color.Transparent].
 */
@Composable
internal fun IntervalSelector(
    label: String,
    selected: Int,
    onPick: (Int) -> Unit,
    choices: List<Pair<Int, String>>,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    var open by remember { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { open = !open },
        shapes = rowShapes(),
        colors = rowColors(container),
        contentPadding = ROW_PADDING,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        trailingContent = {
            Box {
                FilledTonalToggleButton(checked = open, onCheckedChange = { open = it }) {
                    Text(
                        choices.firstOrNull { it.first == selected }?.second
                            ?: CommandParsing.formatInterval(selected)
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Icon(
                        painterResource(R.drawable.ic_expand_more),
                        null,
                        Modifier
                            .size(ButtonDefaults.IconSize)
                            .turned(open)
                    )
                }
                MenuPopup(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        // Use the theme's accent, like switches and tabs. Material's default is tertiaryContainer, which is the work profile's color here.
                        val colors = MenuDefaults.selectableItemColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                        )
                        choices.forEachIndexed { i, (minutes, name) ->
                            SelectableDropdownMenuItem(
                                selected = minutes == selected,
                                onClick = {
                                    open = false
                                    if (minutes != selected) onPick(minutes)
                                },
                                text = { Text(name) },
                                shapes = MenuDefaults.itemShape(i, choices.size),
                                colors = colors,
                                modifier = Modifier.inViewAtOpen(minutes == selected),
                            )
                        }
                    }
                }
            }
        },
    ) { Text(label, style = MaterialTheme.typography.bodyLarge) }
}

/**
 * Puts [text] on the clipboard, under [label]. Android 13 and later show their own "copied" confirmation; before them
 * a toast says Copied, unless [confirm] is false, where the page says something else at once. False when Android refused
 * it, as it does a text near 1 MB: a toast says so, and the clipboard keeps what it had.
 */
internal fun copyText(context: android.content.Context, label: String, text: String, confirm: Boolean = true): Boolean {
    val copied = runCatching {
        context.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText(label, text)) ?: error("no clipboard")
    }.isSuccess
    val says = when {
        !copied -> if (text.length > LARGE_CLIP) "Too large to copy" else "Couldn't copy"
        confirm && android.os.Build.VERSION.SDK_INT < 33 -> "Copied"
        else -> null
    }
    if (says != null) android.widget.Toast.makeText(context, says, android.widget.Toast.LENGTH_SHORT).show()
    return copied
}

/** From this many characters on, a text the clipboard refused was too large for it. */
private const val LARGE_CLIP = 100_000
