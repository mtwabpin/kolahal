// LAST_UPDATED: [2026-12-25 Fri 02:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.ActionIcon
import com.mtwabpin.kolahal.terminal.ActionPlace
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.terminal.LogAction
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetTap

/**
 * What a card's menus need ([CardMenu]): [open] shows a menu in the long-press sheet, [arrange]
 * opens Arrange widgets with the card chosen, and [run] does an entry as a tap on the card does
 * (one with a form opens its sheet). A plugin's page has no Arrange widgets: its [arrange] is null.
 * The card gives them to its content ([LocalCardMenus]); where the card takes no touches (the
 * Widgets screen) there are none.
 */
@Immutable
internal class CardMenus(
    val open: (CardMenu) -> Unit,
    val arrange: (() -> Unit)?,
    val run: (WidgetTap) -> Unit,
)

/** The card's menus ([CardMenus]), for a row or an event with a menu of its own. Null where the card takes no touches. */
internal val LocalCardMenus = compositionLocalOf<CardMenus?> { null }

/**
 * The card's own tap, for a part of it that takes the press for its menu but has no tap of its own
 * (a row with a menu and no tap): a tap there is a tap on the card. Null where the card has none.
 */
internal val LocalCardTap = compositionLocalOf<(() -> Unit)?> { null }

/** A menu's words and what it does. Pure, so the unit tests check it. */
internal object WidgetMenus {
    /** The last action of every menu: what a long-press on the card does without one. */
    const val ARRANGE = "Arrange widgets"

    /** What a screen reader hears a long-press on a part with a menu do. */
    const val OPEN_LABEL = "open menu"

    /** What a screen reader hears a long-press without a menu do, as it always did. */
    const val ARRANGE_LABEL = "arrange widgets"

    /** The group the entries are chips in, in the long-press sheet: no heading, as the title names what was pressed. */
    private val GROUP = ActionPlace.Group("menu", "")

    /**
     * [entry]'s words in a menu: its label (else its arguments), with "…" after it when its form
     * asks for values first ("Rename…"), as menus say it. A confirmation (a form with no fields)
     * and an entry without a form keep their label as it is.
     */
    fun words(entry: WidgetTap): String {
        val label = entry.label?.takeIf { it.isNotBlank() } ?: entry.args ?: entry.url.orEmpty()
        val asks = entry.form?.fields?.isNotEmpty() == true
        return if (asks && !label.endsWith("…") && !label.endsWith("...")) "$label…" else label
    }

    /**
     * The long-press sheet's actions for [menu]: its entries as chips, those with `danger` red and
     * last ([com.mtwabpin.kolahal.terminal.MenuLayout]), then [ARRANGE] on a line of its own. A tap on an entry
     * gives it to [run]; Arrange widgets calls [arrange]. Without [arrange] (a plugin's page) the
     * entries are all.
     */
    fun actions(menu: CardMenu, run: (WidgetTap) -> Unit, arrange: (() -> Unit)?): List<LogAction> =
        menu.entries.map { entry ->
            LogAction(words(entry), destructive = entry.danger, place = GROUP) { run(entry) }
        } + listOfNotNull(arrange?.let { LogAction(ARRANGE, icon = ActionIcon.Drawable(R.drawable.ic_widgets), run = it) })

    /**
     * What a screen reader offers on a part with [menu], in the sheet's order: each entry's words
     * with the entry, then [ARRANGE] with null where the sheet has it ([arrange]).
     */
    fun spoken(menu: CardMenu, arrange: Boolean = true): List<Pair<String, WidgetTap?>> {
        val (danger, rest) = menu.entries.partition { it.danger }
        return (rest + danger).map { words(it) to it } + listOfNotNull((ARRANGE to null).takeIf { arrange })
    }
}

/**
 * A custom action for a screen reader for each entry of [menu], and Arrange widgets where [menus]
 * has it ([WidgetMenus.spoken]).
 */
internal fun Modifier.menuActions(menu: CardMenu, menus: CardMenus): Modifier = semantics {
    customActions = WidgetMenus.spoken(menu, arrange = menus.arrange != null).map { (words, entry) ->
        CustomAccessibilityAction(words) {
            if (entry != null) menus.run(entry) else menus.arrange?.invoke()
            true
        }
    }
}

/**
 * The press of a part of a card that has its own [tap], a [menu], or both: a row or an event. It
 * takes the press before the card does.
 * - A tap is its [tap], else the card's ([LocalCardTap]).
 * - A long-press opens its menu ([CardMenus.open]). Without one, it hands the long-press on to the
 *   card ([LocalCardLongPress]): Arrange widgets, or the card's own menu.
 * - A screen reader has the menu's entries and Arrange widgets as actions ([menuActions]).
 * Nothing for a part with neither, or where nothing takes taps ([onTap] null).
 */
@Composable
internal fun Modifier.partPress(
    tap: WidgetTap?,
    menu: CardMenu?,
    onTap: ((WidgetTap) -> Unit)?,
    role: Role = Role.Button,
): Modifier {
    val cardLongPress = LocalCardLongPress.current
    val menus = LocalCardMenus.current
    val cardTap = LocalCardTap.current
    val shown = menu?.takeIf { it.entries.isNotEmpty() && menus != null }
    if (onTap == null || (tap == null && shown == null)) return this
    val longPress: (() -> Unit)? = if (shown != null && menus != null) {
        { menus.open(shown) }
    } else cardLongPress
    return this
        .combinedClickable(
            onClickLabel = tap?.label,
            role = role,
            onLongClickLabel = when {
                shown != null -> WidgetMenus.OPEN_LABEL
                longPress != null -> WidgetMenus.ARRANGE_LABEL
                else -> null
            },
            onLongClick = longPress,
            onClick = { if (tap != null) onTap(tap) else cardTap?.invoke() },
        )
        .then(if (shown != null && menus != null) Modifier.menuActions(shown, menus) else Modifier)
}

/**
 * The press of a part of a card that does something of its own, not one action of the script: a
 * choice's option, a counter's + ([onClick]). A long-press is the card's ([LocalCardLongPress]). With a
 * null [onClick] it takes no press, and the card does.
 */
@Composable
internal fun Modifier.partTap(
    label: String? = null,
    role: Role = Role.Button,
    source: MutableInteractionSource? = null,
    onClick: (() -> Unit)?,
): Modifier {
    val longPress = LocalCardLongPress.current
    if (onClick == null) return this
    return combinedClickable(
        interactionSource = source,
        indication = LocalIndication.current,
        onClickLabel = label,
        role = role,
        onLongClick = longPress,
        onClick = onClick,
    )
}

/**
 * The card's button ([com.mtwabpin.kolahal.widgets.WidgetBase.button]) and what a tap on it does: the
 * card's [onTap], which runs its action as any tap does. Null [onTap] where the card takes no taps
 * (the Widgets screen): the button is drawn and does nothing.
 */
@Immutable
internal class CardButtonSlot(val button: WidgetButton, val onTap: ((WidgetTap) -> Unit)?)

/**
 * The menu of the card with [base], named [title]: its button's action first, so it is reached also where no button is drawn,
 * then its own entries ([WidgetBase.menu]). Null without either. Pure.
 */
internal fun cardMenu(title: String, base: WidgetBase): CardMenu? {
    val button = base.button?.tap?.takeIf { t -> base.menu.none { it.args == t.args } }
    return (listOfNotNull(button) + base.menu).takeIf { it.isNotEmpty() }?.let { CardMenu(title, null, it) }
}

/** The card's button, for the content's name line ([NameLine]). Null on a card without one. */
internal val LocalCardButton = compositionLocalOf<CardButtonSlot?> { null }

/** The side of the card's button ([CardButton]). */
private val CARD_BUTTON = 40.dp

/** The test tag of the card's button. */
internal const val CARD_BUTTON_TAG = "card-button"

/**
 * The card's button: a round tonal icon button, 40 dp, that takes touches over 48 dp. Its icon is
 * drawn as the card draws icons ([WidgetIconText]); a screen reader hears its action's label. Where
 * the card takes no taps it is the same circle, without the button. A run that a tap on it started
 * shows in its icon's place, as a button's of a `buttons` card does ([tapWorking]).
 */
@Composable
internal fun CardButton(slot: CardButtonSlot, modifier: Modifier = Modifier) {
    val tap = slot.button.tap
    val onTap = slot.onTap
    val colors = IconButtonDefaults.filledTonalIconButtonColors()
    val working = tapWorking(tap)
    val icon = @Composable {
        SignInPlace(working, colors.contentColor) {
            WidgetIconText(slot.button.icon, MaterialTheme.typography.titleMedium, colors.contentColor, size = 24.dp)
        }
    }
    if (onTap == null) Box(
        modifier
            .size(CARD_BUTTON)
            .clip(CircleShape)
            .background(colors.containerColor),
        contentAlignment = Alignment.Center,
    ) { icon() }
    // Its label shows above it on a long-press, as the app's other icon buttons' do.
    // It takes 40 dp in the line, as where the card takes no taps: Material's 48 dp minimum would make
    // the name line 8 dp taller on the widgets page than on Arrange widgets, and a list under it would
    // lose a row. Its touches still reach 48 dp (Compose's minimum touch target).
    else CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Labeled(tap.label.orEmpty(), modifier) {
            FilledTonalIconButton(
                onClick = { onTap(tap) },
                shapes = IconButtonDefaults.shapes(),
                colors = colors,
                modifier = Modifier
                    .size(CARD_BUTTON)
                    .semantics {
                        contentDescription = tap.label.orEmpty()
                        saysWorking(working)
                    }
                    .testTag(CARD_BUTTON_TAG),
            ) { icon() }
        }
    }
}

/**
 * The card's name over a large list or text ([CardName]), with the card's [badge] ([BadgedLine],
 * in [role]) and, at the line's end, the card's button ([CardButton]) when it has one. With the
 * button the badge follows the name, and the line is as tall as the button. In the Todos card
 * ([DoneMark.DOT]) the line's end has Undo for a few seconds after a tick ([LocalListUndo]), in the
 * name's line height, so the rows under it stay where they are. With [more] rows left out of a
 * list under it, "+3 more" is at the line's end, before the button ([NamedRows]); a tap there opens
 * the whole list ([opensList]). The button has 8 dp before it, so no words touch it.
 */
@Composable
internal fun NameLine(badge: String?, role: Color, modifier: Modifier = Modifier, more: Int = 0) {
    val button = LocalCardButton.current
    val undoes = LocalDoneMark.current == DoneMark.DOT
    if (button == null && !undoes && more <= 0) {
        if (badge != null) BadgedLine(badge, role, modifier) { CardName() } else CardName(modifier)
        return
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (badge != null) BadgedLine(badge, role, end = false) { CardName() } else CardName()
        }
        if (undoes) FadingUndo(
            LocalListUndo.current,
            role,
            MaterialTheme.typography.labelMediumEmphasized,
            Modifier.padding(start = 12.dp)
        )
        if (more > 0) MoreAfterName(
            more,
            LocalUntitled.current,
            MaterialTheme.typography.labelMedium,
            lookColors().muted,
            after = if (button != null) CARD_BUTTON + 8.dp else 0.dp,
        )
        if (button != null) CardButton(button, Modifier.padding(start = 8.dp))
    }
}
