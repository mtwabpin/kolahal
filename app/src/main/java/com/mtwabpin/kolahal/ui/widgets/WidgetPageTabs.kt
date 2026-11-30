/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import kotlinx.coroutines.delay

/**
 * The pages of Arrange widgets, under its title, as one connected button group: a button for each
 * widgets page ([pages]) with its name and how many widgets it has ([counts]), the one being
 * arranged ([current], from 0) checked, then Add page ([onAdd]) while there are fewer than
 * [WidgetPages.MAX]. A tap arranges that page ([onPick]); a long-press, or a screen reader's action,
 * opens the page's name and its removal ([onLongPress]).
 * - Each page is a tab to a screen reader, "Selected" on the one being arranged, read as its name
 *   and "3 widgets". Add page is a button.
 * - Where the buttons have room, the checked page has a check mark and Add page its word; where they
 *   don't (more pages, a narrow screen, a large font), each is left out and Add page is its + alone.
 * - At a large font size, a label that doesn't fit shrinks to fit its button, then ends in "…".
 */
@Composable
internal fun PageTabs(
    pages: List<WidgetPage>,
    counts: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
    onAdd: () -> Unit,
    onLongPress: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val more = pages.size < WidgetPages.MAX
    // The buttons are one connected group: the first and the last have the round outer ends.
    val last = if (more) pages.size else pages.lastIndex
    // The toggle button's colors: the page being arranged in the accent, the others in a container.
    val colors = ToggleButtonDefaults.colors()
    val labels = pages.indices.map { "${WidgetPages.title(pages, it)} · ${counts.getOrElse(it) { 0 }}" }
    val gap = ButtonGroupDefaults.ConnectedSpaceBetween
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Each button's share of the width, and what a label with a mark in front needs at full size.
        val members = pages.size + if (more) 1 else 0
        val slot = (maxWidth - gap * (members - 1)) / members
        val mark = (PAGE_ICON_DP + PAGE_ICON_GAP_DP + 2 * PAGE_PAD_DP).dp
        fun needs(text: String) = with(density) {
            measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp()
        } + mark
        val roomy = remember(labels, style, density, slot) {
            slot >= needs(labels.maxByOrNull { it.length }.orEmpty()) && (!more || slot >= needs(ADD_PAGE))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .weight(pages.size.toFloat())
                    .selectableGroup(),
            ) {
                pages.indices.forEach { i ->
                    val count = counts.getOrElse(i) { 0 }
                    PageTab(
                        WidgetPages.title(pages, i),
                        labels[i],
                        spoken = "${WidgetPages.title(pages, i)}, ${if (count == 1) "1 widget" else "$count widgets"}",
                        on = i == current,
                        mark = roomy,
                        shapes = when (i) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            last -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        colors = colors,
                        onClick = { onPick(i) },
                        onLongPress = { onLongPress(i) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (more) {
                val shapes = if (pages.isEmpty()) ButtonGroupDefaults.connectedLeadingButtonShapes()
                else ButtonGroupDefaults.connectedTrailingButtonShapes()
                // A plain button: it adds a page, where a toggle button would be read as a checkbox.
                // Outlined, as it is not a page.
                OutlinedButton(
                    onClick = onAdd,
                    shapes = ButtonShapes(shape = shapes.shape, pressedShape = shapes.pressedShape),
                    contentPadding = PaddingValues(horizontal = PAGE_PAD_DP.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("page-add"),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_add),
                        if (roomy) null else ADD_PAGE,
                        modifier = Modifier.size(PAGE_ICON_DP.dp),
                    )
                    if (roomy) {
                        Spacer(Modifier.width(PAGE_ICON_GAP_DP.dp))
                        Text(ADD_PAGE, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The words of the button that adds a page. */
private const val ADD_PAGE = "Add page"

/** The size of a page button's icon, the check mark or +, in dp. */
private const val PAGE_ICON_DP = 18

/** The room between a page button's icon and its words, in dp. */
private const val PAGE_ICON_GAP_DP = 6

/** The room at each side of a page button's content, in dp. */
private const val PAGE_PAD_DP = 8

/**
 * One page's button, [label] on it ("Page 1 · 3"), [spoken] to a screen reader, tagged by the page's
 * [title]. Checked ([on]) it has the toggle button's checked shape and colors, and with [mark] a
 * check mark. A tap picks it ([onClick]). Held past the long-press time, it calls [onLongPress],
 * and the release that ends the hold picks nothing.
 */
@Composable
private fun PageTab(
    title: String,
    label: String,
    spoken: String,
    on: Boolean,
    mark: Boolean,
    shapes: ToggleButtonShapes,
    colors: ToggleButtonColors,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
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
    // checked", where a page here is a tab, "Selected". The chosen page has the toggle button's
    // checked shape and colors.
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
        contentPadding = PaddingValues(horizontal = if (mark) PAGE_PAD_DP.dp else 4.dp),
        interactionSource = interaction,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.Tab
                selected = on
                onLongClick(label = "Rename or remove") { held(); true }
            }
            .testTag("page-tab $title"),
    ) {
        if (on && mark) {
            Icon(painterResource(R.drawable.ic_check), null, modifier = Modifier.size(PAGE_ICON_DP.dp))
            Spacer(Modifier.width(PAGE_ICON_GAP_DP.dp))
        }
        Text(
            label,
            style = style,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 1.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        )
    }
}

/**
 * The name of the page at [index] of [pages], and its removal: from a long-press on its button.
 * - The name is plain short text; [WidgetPages.nameError] says why one can't be. An empty name gives
 *   the page its number again. Save calls [onRename].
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
) {
    val title = WidgetPages.title(pages, index)
    var name by rememberSaveable(index) { mutableStateOf(pages.getOrNull(index)?.name.orEmpty()) }
    var confirm by rememberSaveable(index) { mutableStateOf(false) }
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
