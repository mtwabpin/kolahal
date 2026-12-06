// LAST_UPDATED: [2026-12-04 Fri 14:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.assistant.Service
import com.mtwabpin.kolahal.assistant.Services
import com.mtwabpin.kolahal.ui.ConnectedChoices

/** What a screen reader says the picker's button does; the service and model in use follow it. */
internal const val PICKER_LABEL = "Choose the service and model"

/** The picker's button: room for its words, then the chevron. */
private val BUTTON_PADDING = PaddingValues(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)

/** Between the title and the picker's button, at the least. */
private val TITLE_GAP = 8.dp

/** Around a menu item, outside its own padding (Material's, not public). */
private val ITEM_OUTSIDE = 4.dp

/**
 * How the picker fits the title row: whether its card has a column for each service ([grid]), and
 * whether its button names the service too ([full]) or the model only. [room]: the most the button may
 * take, so the title is never crowded.
 */
private class PickerFit(val grid: Boolean, val full: Boolean, val room: Dp)

/**
 * The page's title row: "Assistant", then [buttons], which calls `picker` where the button that names
 * the service and model in use goes, "Claude · Sonnet". [icons]: how many icon buttons [buttons] puts
 * beside it, to know the room left.
 *
 * The button opens one card the row's width with a column for each service, its models under it, the
 * one in use filled: any model in two taps. A model of another service switches both. A service with
 * no key is listed too: the page asks for its key once it is chosen. A model typed in Settings is one
 * more row of its service, cut with "…" if long. When the columns won't fit (more than three services,
 * or a model's name wider than its column at this font size), the button opens a short menu instead:
 * the services as a connected row at its top, then only one service's models.
 */
@Composable
internal fun TitleRow(
    service: Service,
    model: String,
    icons: Int,
    onPick: (Service, String) -> Unit,
    buttons: @Composable RowScope.(picker: @Composable () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val pick = { s: Service, id: String ->
        open = false
        onPick(s, id)
    }
    // The card's anchor: under the whole row, as wide.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val fit = pickerFit(service, model, width, icons)
        val label = if (fit.full) choiceLabel(service, model) else service.modelName(model)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Assistant", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            buttons {
                Box {
                    PickerButton(label, choiceLabel(service, model), open, Modifier.widthIn(max = fit.room)) { open = !open }
                    if (!fit.grid) ServiceMenu(open, service, model, width, { open = false }, pick)
                }
            }
        }
        if (fit.grid) ServiceGrid(open, service, model, width, { open = false }, pick)
    }
}

/**
 * Measures, with the real styles at this font size: the title and the button's words in a row
 * [width] wide beside [icons] icon buttons, and each service's name and models in a column of the
 * card.
 */
@Composable
private fun pickerFit(service: Service, model: String, width: Dp, icons: Int): PickerFit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val iconSize = LocalMinimumInteractiveComponentSize.current.takeIf { it.value > 0 } ?: 48.dp
    val itemPadding = MenuDefaults.DropdownMenuSelectableItemContentPadding
    val labelPadding = MenuDefaults.DropdownMenuGroupLabelHorizontalPadding
    return remember(service, model, width, icons, density, typography, iconSize, itemPadding) {
        fun widthOf(text: String, style: TextStyle): Dp =
            with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() }

        fun across(p: PaddingValues) = p.calculateLeftPadding(LayoutDirection.Ltr) + p.calculateRightPadding(LayoutDirection.Ltr)

        val words = typography.labelLarge
        val button = across(BUTTON_PADDING) + ButtonDefaults.IconSpacing + ButtonDefaults.IconSize
        val room = (width - widthOf("Assistant", typography.titleLarge) - TITLE_GAP - iconSize * icons).coerceAtLeast(0.dp)
        val full = widthOf(choiceLabel(service, model), words) + button <= room

        val all = Services.ALL
        val column = width / all.size
        val grid = all.size <= 3 && all.all { s ->
            widthOf(s.name, words) <= column - across(labelPadding) &&
                    s.models.all { widthOf(it.name, words) <= column - ITEM_OUTSIDE * 2 - across(itemPadding) }
        }
        PickerFit(grid, full, room)
    }
}

/** The text button that names what is in use ([label]), [named] for a screen reader. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // motionScheme
@Composable
private fun PickerButton(label: String, named: String, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec())
    TextButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        contentPadding = BUTTON_PADDING,
        modifier = modifier
            .testTag("assistant-picker")
            .semantics {
                contentDescription = PICKER_LABEL
                stateDescription = named
            },
    ) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(ButtonDefaults.IconSize).rotate(turn))
    }
}

/** A service's model ids: its list, and the one in use when it was typed in Settings. */
private fun idsOf(s: Service, service: Service, model: String): List<String> =
    s.models.map { it.id }.let { if (s === service && model !in it) it + model else it }

/** A model of [s], filled in the theme's accent when it is the one in use, as in IntervalSelector. */
@Composable
private fun ModelItem(s: Service, id: String, i: Int, count: Int, service: Service, model: String, onPick: (Service, String) -> Unit) {
    SelectableDropdownMenuItem(
        selected = s === service && id == model,
        onClick = { onPick(s, id) },
        text = { Text(s.modelName(id), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shapes = MenuDefaults.itemShape(i, count),
        colors = MenuDefaults.selectableItemColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier.testTag("model ${s.id} $id"),
    )
}

/** The card: a column for each service, [width] wide, under the title row. */
@Composable
private fun ServiceGrid(
    open: Boolean,
    service: Service,
    model: String,
    width: Dp,
    onDismiss: () -> Unit,
    onPick: (Service, String) -> Unit,
) {
    DropdownMenuPopup(expanded = open, onDismissRequest = onDismiss, modifier = Modifier.width(width)) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1), modifier = Modifier.testTag("assistant-models")) {
            Row(Modifier.fillMaxWidth()) {
                for (s in Services.ALL) Column(Modifier.weight(1f)) {
                    MenuDefaults.DropdownMenuGroupLabel { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    val ids = idsOf(s, service, model)
                    ids.forEachIndexed { i, id -> ModelItem(s, id, i, ids.size, service, model, onPick) }
                }
            }
        }
    }
}

/**
 * The short menu, when the card's columns won't fit: the services as a connected row, then the models
 * of the one shown. It opens on the service in use; a service tap only changes the list.
 */
@Composable
private fun ServiceMenu(
    open: Boolean,
    service: Service,
    model: String,
    width: Dp,
    onDismiss: () -> Unit,
    onPick: (Service, String) -> Unit,
) {
    var shown by remember(open, service) { mutableStateOf(service) }
    DropdownMenuPopup(expanded = open, onDismissRequest = onDismiss, modifier = Modifier.widthIn(max = width)) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2), modifier = Modifier.testTag("assistant-services")) {
            Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                ConnectedChoices(Services.ALL.map { it.id }, shown.id, tagPrefix = "service ", label = { Services.byId(it).name }) {
                    shown = Services.byId(it)
                }
            }
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2)) {
            val ids = idsOf(shown, service, model)
            ids.forEachIndexed { i, id -> ModelItem(shown, id, i, ids.size, service, model, onPick) }
        }
    }
}
