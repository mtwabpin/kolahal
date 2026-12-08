// LAST_UPDATED: [2026-12-09 Wed 02:00]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.tty.rememberShaderMeta
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The tabs of Arrange widgets, under its title: one for each widgets page ([pages]), the one being
 * arranged ([current], from 0) selected, then + that adds a page ([onAdd]) while there are fewer than
 * [WidgetPages.MAX]. A tap arranges that page ([onPick]); a long-press, or a screen reader's action,
 * opens the page's options: its name, its background and its removal ([onLongPress]).
 * - Built as the Settings tabs are ([com.mtwabpin.kolahal.ui.FeatureTabs]): each tab is a tab to a
 *   screen reader, "Selected" on the one being arranged, and + is a button.
 * - While each tab gets at least [MIN_TAB_DP] of the width ([pageTabsScroll]), the tabs share it
 *   evenly. At a large font size, a name that doesn't fit shrinks to fit its tab, then ends in "…".
 * - Past that, the tabs are in a row that scrolls sideways, each as wide as its name at the usual
 *   size and at least [MIN_TAB_DP]. + stays at the end, outside the row. The row brings the tab
 *   being arranged into view when it shows and when that page changes.
 */
@Composable
internal fun PageTabs(
    pages: List<WidgetPage>,
    current: Int,
    onPick: (Int) -> Unit,
    onAdd: () -> Unit,
    onLongPress: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val more = pages.size < WidgetPages.MAX
    // The buttons are one connected group: the first and the last have the round outer ends.
    val last = if (more) pages.size else pages.lastIndex
    // The toggle button's colors: the tab being arranged in the accent, the others in a container.
    val colors = ToggleButtonDefaults.colors()
    val gap = ButtonGroupDefaults.ConnectedSpaceBetween
    // A tab keeps its click and its long-press between recompositions, so they call the newest of
    // the caller's. The newest by identity: two references to one function are equal, yet each
    // holds the caller's values of its time, such as the page being arranged.
    val pick = remember { mutableStateOf(onPick, referentialEqualityPolicy()) }.apply { value = onPick }
    val longPress = remember { mutableStateOf(onLongPress, referentialEqualityPolicy()) }.apply { value = onLongPress }

    // The tab of the page at [i]. [shrink]: its name shrinks to fit the width it is given.
    @Composable
    fun TabAt(i: Int, shrink: Boolean, tabModifier: Modifier) = PageTab(
        WidgetPages.title(pages, i),
        on = i == current,
        shapes = when (i) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            last -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        },
        colors = colors,
        onClick = { pick.value(i) },
        onLongPress = { longPress.value(i) },
        // Page 1 can't be removed.
        action = if (i == 0) "Rename or set background" else "Rename, set background or remove",
        shrink = shrink,
        modifier = tabModifier,
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(gap),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.weight(1f)) {
            if (!pageTabsScroll(maxWidth.value, pages.size, gap.value)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    pages.indices.forEach { i -> TabAt(i, shrink = true, tabModifier = Modifier.weight(1f)) }
                }
            } else {
                val scroll = rememberScrollState()
                // Each tab's start and end in the row, in px from the row's start, by its page's location.
                val spans = remember { mutableStateMapOf<String, IntRange>() }
                val shown = pages.getOrNull(current)?.location
                LaunchedEffect(shown) {
                    if (shown == null) return@LaunchedEffect
                    // Once the tab is laid out: a page just added has no place before that.
                    val span = snapshotFlow { spans[shown]?.takeIf { scroll.viewportSize > 0 } }.filterNotNull().first()
                    val to = tabScrollTarget(span, scroll.value, scroll.viewportSize)
                    if (to == scroll.value) return@LaunchedEffect
                    if (ValueAnimator.areAnimatorsEnabled()) scroll.animateScrollTo(to) else scroll.scrollTo(to)
                }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier
                        .horizontalScroll(scroll)
                        .selectableGroup(),
                ) {
                    pages.forEachIndexed { i, page ->
                        TabAt(
                            i,
                            shrink = false,
                            tabModifier = Modifier
                                .widthIn(min = MIN_TAB_DP.dp)
                                .onPlaced {
                                    val x = it.positionInParent().x.toInt()
                                    val width = it.size.width
                                    val row = it.parentLayoutCoordinates?.size?.width ?: 0
                                    // From the start edge, as the scroll counts: the right in a right-to-left layout.
                                    val start = if (rtl) row - x - width else x
                                    spans[page.location] = start until start + width
                                },
                        )
                    }
                }
            }
        }
        if (more) {
            val shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
            // A plain button: it adds a page, where a toggle button would be read as a checkbox.
            Button(
                onClick = onAdd,
                shapes = ButtonShapes(shape = shapes.shape, pressedShape = shapes.pressedShape),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.containerColor,
                    contentColor = colors.contentColor,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .testTag("page-add"),
            ) { Icon(painterResource(R.drawable.ic_add), "Add a page") }
        }
    }
}

/** The least width of a page tab, in dp: a touch target. */
internal const val MIN_TAB_DP = 48f

/**
 * Whether the page tabs scroll sideways: [count] tabs, [gapDp] apart, sharing [widthDp] (the row
 * without +) evenly would each be less than [MIN_TAB_DP] wide.
 */
internal fun pageTabsScroll(widthDp: Float, count: Int, gapDp: Float): Boolean =
    count > 0 && (widthDp - gapDp * (count - 1)) / count < MIN_TAB_DP

/**
 * Where the page tabs' row scrolls to, so the tab at [span] (px from the row's start) shows whole in a
 * view [viewport] px wide that is scrolled to [scroll]. It moves as little as that takes; a tab in view
 * keeps [scroll].
 */
internal fun tabScrollTarget(span: IntRange, scroll: Int, viewport: Int): Int = when {
    span.first < scroll -> span.first
    span.last + 1 > scroll + viewport -> span.last + 1 - viewport
    else -> scroll
}

/**
 * One page's tab, called [label]. A tap picks it ([onClick]). Held past the long-press time, it
 * calls [onLongPress], and the release that ends the hold picks nothing. A screen reader names that
 * action [action]. [shrink]: a name that doesn't fit the width given shrinks, down to 10 sp, then ends in
 * "…"; else the tab is as wide as the name at its usual size.
 */
@Composable
private fun PageTab(
    label: String,
    on: Boolean,
    shapes: ToggleButtonShapes,
    colors: ToggleButtonColors,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    action: String,
    shrink: Boolean,
    modifier: Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val timeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val held by rememberUpdatedState(onLongPress)
    var longPressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        longPressed = false
        delay(timeout)
        longPressed = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        held()
    }
    val style = MaterialTheme.typography.labelLarge
    // A button, not a toggle button: a toggle button tells a screen reader "Checked" or "Not
    // checked", where a tab is "Selected". The selected tab has the toggle button's checked shape.
    Button(
        onClick = {
            if (!longPressed) onClick()
            longPressed = false
        },
        shapes = ButtonShapes(
            shape = if (on) shapes.checkedShape else shapes.shape,
            pressedShape = shapes.pressedShape,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (on) colors.checkedContainerColor else colors.containerColor,
            contentColor = if (on) colors.checkedContentColor else colors.contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 4.dp),
        interactionSource = interaction,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.Tab
                selected = on
                onLongClick(label = action) { held(); true }
            }
            .testTag("page-tab $label"),
    ) {
        Text(
            label,
            style = style,
            autoSize = if (shrink) TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 1.sp) else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The options of the page at [index] of [pages], from a long-press on its tab: its name, its background
 * and its removal.
 * - The name is plain short text; [WidgetPages.nameError] says why one can't be. An empty name gives
 *   the page its number again. Save calls [onRename].
 * - Background: None, or a shader behind the page's cards ([com.mtwabpin.kolahal.widgets.WidgetPage.shader]),
 *   named by its title. None takes it away in one tap; the shader's button opens the list of shaders
 *   ([BackgroundDialog]), where a tap chooses. Either calls [onBackground] at once, as a choice in Settings
 *   does: Save and Cancel are the name's.
 * - Remove page, for any page but page 1, calls [onRemove]. A page with widgets ([count] of them)
 *   asks first: they move to page 1.
 */
@Composable
internal fun PageDialog(
    pages: List<WidgetPage>,
    index: Int,
    count: Int,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onRemove: () -> Unit,
    onBackground: (String?) -> Unit = {},
) {
    val title = WidgetPages.title(pages, index)
    var name by rememberSaveable(index) { mutableStateOf(pages.getOrNull(index)?.name.orEmpty()) }
    var confirm by rememberSaveable(index) { mutableStateOf(false) }
    var choosing by rememberSaveable(index) { mutableStateOf(false) }
    // A shader whose file is gone shows as None, as the page draws nothing for it.
    val background = rememberPageBackground(pages.getOrNull(index))
    val backgroundTitle = rememberShaderMeta(background)?.title ?: background
    if (choosing) {
        BackgroundDialog(background, onDismiss = { choosing = false }) {
            choosing = false
            onBackground(it)
        }
        return
    }
    if (confirm) {
        val first = WidgetPages.title(pages, 0)
        ConfirmDialog(
            "Remove $title?",
            if (count == 1) "Its widget moves to $first." else "Its $count widgets move to $first.",
            "Remove",
            icon = R.drawable.ic_delete,
            onDismiss = { confirm = false },
        ) {
            confirm = false
            onRemove()
        }
        return
    }
    val error = WidgetPages.nameError(pages, index, name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = name,
                    // One line, without the `|` the stored list uses.
                    onValueChange = {
                        name = it.replace(Regex("[|\\r\\n]"), "").takeWhole(WidgetPages.MAX_NAME)
                    },
                    label = { Text("Name") },
                    placeholder = { Text("Page ${index + 1}") },
                    supportingText = {
                        Text(error ?: "Up to ${WidgetPages.MAX_NAME} characters. Empty: Page ${index + 1}")
                    },
                    isError = error != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("page-name"),
                )
                Text(
                    BACKGROUND,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                ConnectedChoices(
                    listOf(BACKGROUND_NONE, BACKGROUND_SHADER),
                    if (background == null) BACKGROUND_NONE else BACKGROUND_SHADER,
                    tagPrefix = "page-background ",
                    label = { if (it == BACKGROUND_NONE) "None" else backgroundTitle ?: "Shader…" },
                ) { picked -> if (picked == BACKGROUND_NONE) onBackground(null) else choosing = true }
                if (index > 0) {
                    ErrorTextButton(onClick = { if (count > 0) confirm = true else onRemove() }) {
                        IconLabel(R.drawable.ic_delete, "Remove page")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = error == null,
                onClick = { onRename(name) },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** What a page's options call the shader behind its cards ([PageDialog]). */
internal const val BACKGROUND = "Background"

/** The choices of Background in a page's options, as their test tags end: none, or a shader. */
private const val BACKGROUND_NONE = "none"
private const val BACKGROUND_SHADER = "shader"

/**
 * The choice of a page's background ([PageBackgrounds.choices]): None first, then each shader that can be
 * one, by its title. [chosen] is the one the page has, or null. A tap chooses at once and closes, as a
 * card's Scene does. The list is one choice for a screen reader ([selectableGroup]). The shaders are read
 * off the main thread, again when a file changes; until then the list has None only.
 */
@Composable
private fun BackgroundDialog(chosen: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current.applicationContext
    val files by Shaders.version.collectAsStateWithLifecycle()
    val choices by produceState(emptyList<PageBackgrounds.Choice>(), files) {
        value = withContext(Dispatchers.IO) {
            PageBackgrounds.choices(Shaders.entries().mapNotNull { e -> Shaders.source(context, e.name)?.let { e.name to it } })
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(BACKGROUND) },
        text = {
            LazyColumn(
                Modifier
                    .selectableGroup()
                    .testTag("background-choices")
            ) {
                item(key = "") { BackgroundRow("None", chosen == null, "background-none") { onPick(null) } }
                items(choices, key = { it.name }) { c ->
                    BackgroundRow(c.title, c.name == chosen, "background-choice ${c.name}") { onPick(c.name) }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** One row of [BackgroundDialog]: a radio button and [label], [selected] or not, tagged [tag]. */
@Composable
private fun BackgroundRow(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * What Arrange widgets shows for a page other than page 1 that has no widgets ([title] is its name):
 * that it is empty, Add a widget ([onAdd]) and Remove page ([onRemove]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EmptyPage(title: String, onAdd: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 32.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(112.dp)
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Nothing on $title yet",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            "Add a widget, or drag one here from another page.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 24.dp),
        ) {
            Button(shapes = ButtonDefaults.shapes(), onClick = onAdd) { Text("Add a widget") }
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = onRemove) { Text("Remove page") }
        }
    }
}
