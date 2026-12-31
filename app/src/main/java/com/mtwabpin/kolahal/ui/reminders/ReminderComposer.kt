// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderChoice.Repeats
import com.mtwabpin.kolahal.productivity.ReminderChoice.RepeatChip
import com.mtwabpin.kolahal.productivity.ReminderChoice.Time
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.ui.COMPOSER_TEXT_START
import com.mtwabpin.kolahal.ui.ComposerAdd
import com.mtwabpin.kolahal.ui.ComposerBar
import com.mtwabpin.kolahal.ui.composerTextPadding
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.inComposer
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.wordsOn
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** A moment, to the minute it was read in: [ms], and the wall clock in [zone] ([local]). */
@Immutable
internal data class Moment(val ms: Long, val zone: ZoneId) {
    val local: LocalDateTime get() = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

    companion object {
        /** This very moment, in [zone]. Add and Save read the time again as they set it. */
        fun now(zone: ZoneId): Moment = Moment(System.currentTimeMillis(), zone)
    }
}

/** This moment, new each minute and with each change of time zone: what the chips and the summary go by. */
@Composable
internal fun rememberMoment(): Moment {
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    return remember(minute, zone) { Moment.now(zone) }
}

/**
 * A reminder being written: its words ([field]) and what the chips chose ([time], [repeats]). A
 * time typed among the words ([ReminderChoice.typed]) goes before the chips' [time]; its repeat
 * goes before theirs when it has one (`every mon 19:00 bins`). A chip tapped takes the typed time
 * out of the words first ([lift]), so the words, the chips and the summary always say one thing.
 *
 * [original]: the words of the reminder it starts from (Edit, Remind again); null in the composer. A
 * time among those is the reminder's text, not a time typed ([ReminderChoice.typed]).
 * [edited]: the reminder Edit changes. While its time and repeat are as they were, Save leaves them
 * alone ([ReminderChoice.edited]).
 */
@Stable
internal class ReminderDraft(
    val field: TextFieldState,
    time: Time? = null,
    repeats: Repeats = Repeats.Once,
    val original: String? = null,
    private val edited: Reminder? = null,
) {
    var time by mutableStateOf(time)
    var repeats by mutableStateOf(repeats)

    /** What the draft says at [at]. */
    fun look(at: Moment): DraftLook {
        val line = field.text.toString()
        val typed = ReminderChoice.typed(line, at.local, at.ms, at.zone, original)
        val time = typed?.time ?: time
        val repeats = if (typed?.due?.rule != null) typed.repeats else repeats
        val due = time?.let {
            if (edited != null) ReminderChoice.edited(edited, it, repeats, at.local, at.ms, at.zone)
            else ReminderChoice.due(it, repeats, at.local, at.ms, at.zone)
        }
        return DraftLook(line, typed, time, repeats, due, typed?.rest ?: line.trim())
    }

    /**
     * A time typed in the words becomes the chips' choice, and its words leave the text: what a chip
     * does first, before it changes the choice.
     */
    fun lift(at: Moment) {
        val line = field.text.toString()
        val typed = ReminderChoice.typed(line, at.local, at.ms, at.zone, original) ?: return
        time = typed.time
        if (typed.due.rule != null) repeats = typed.repeats
        val rest = ReminderChoice.without(line, typed.start, typed.end)
        field.edit {
            replace(0, length, rest)
            selection = TextRange(rest.length)
        }
    }

    /** Empty again, for the next one. */
    fun clear() {
        field.clearText()
        time = null
        repeats = Repeats.Once
    }

    /** The draft as it was before [clear]: its words, [line], and what the chips chose. Nothing changes when the next one has words already. */
    fun putBack(line: String, time: Time?, repeats: Repeats) {
        if (field.text.isNotEmpty()) return
        field.setTextAndPlaceCursorAtEnd(line)
        this.time = time
        this.repeats = repeats
    }

    /** What Add or Save was refused on: its message shows until one of them changes. */
    fun key(): Any = Triple(field.text.toString(), time, repeats)
}

/**
 * What a [ReminderDraft] says at a moment: the words as they are ([line]), a time typed in them
 * ([typed]), the time and repeat in force, what they set ([due], null without a time or when it
 * has passed), and the reminder's [text], without the time's words.
 */
@Immutable
internal data class DraftLook(
    val line: String,
    val typed: ReminderChoice.Typed?,
    val time: Time?,
    val repeats: Repeats,
    val due: ReminderPhrase.When?,
    val text: String,
) {
    /** The day of its time at [at], or today without one: the day Every week and More… go by. */
    fun day(at: Moment): LocalDate = (time?.let { ReminderChoice.local(it, at.local) } ?: at.local).toLocalDate()
}

/** [draft] at [at], read again when its words, its chips or the minute change. */
@Composable
internal fun rememberLook(draft: ReminderDraft, at: Moment): DraftLook {
    val line = draft.field.text.toString()
    return remember(line, draft.time, draft.repeats, at) { draft.look(at) }
}

/** The words of a time typed in a reminder's field, as the field highlights them. For tests and screen readers. */
internal val TimeWords = SemanticsPropertyKey<String>("TimeWords")
internal var SemanticsPropertyReceiver.timeWords by TimeWords

/** The words of a time in a [ComposerBar], and the tint of the accent behind them. */
internal fun timeColors(colors: ColorScheme): Pair<Color, Color> {
    val tint = colors.primary.copy(alpha = 0.18f)
    return wordsOn(colors, tint.compositeOver(colors.surfaceContainerHigh)).accent to tint
}

/**
 * The time's words in a reminder's field, as `remind` reads them, in the accent color on a tint of
 * it, readable on that ([timeColors]): `call mom` **`in 20 min`**. Only how they look; the field keeps its words as typed.
 * A time of the reminder's own words ([original]) isn't one of them ([ReminderDraft]).
 */
@Composable
internal fun rememberTimeHighlight(at: Moment, original: String?): OutputTransformation {
    val colors = MaterialTheme.colorScheme
    return remember(at, colors, original) {
        val (words, tint) = timeColors(colors)
        val style = SpanStyle(color = words, background = tint)
        OutputTransformation {
            ReminderChoice.typed(asCharSequence().toString(), at.local, at.ms, at.zone, original)
                ?.let { addStyle(style, it.start, it.end) }
        }
    }
}

/**
 * What will be set, in the accent color ("In 20 min (16:52) · once"), else why nothing will. One
 * line, or up to three with large text. With [error], that instead, in the error color, read out by a screen reader as it comes.
 */
@Composable
internal fun SummaryLine(
    look: DraftLook,
    at: Moment,
    clock24: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (text, color) = when {
        error != null -> error to colors.error
        look.time == null -> "No time set" to colors.onSurfaceVariant
        look.due == null -> PASSED to colors.error
        else -> ReminderChoice.summary(look.time, look.due, at.ms, at.zone, clock24) to colors.primary
    }
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        maxLines = if (largeText()) 3 else 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .then(if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            .testTag(tag),
    )
}

/**
 * A chip of the When or Repeat row: filled in the accent color when chosen. [check] adds a check mark to a chosen one,
 * for a row where several can be chosen.
 */
@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    trailingIcon: Int? = null,
    check: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        shapes = FilterChipDefaults.shapes(),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary,
            selectedLeadingIconColor = colors.onPrimary,
            selectedTrailingIconColor = colors.onPrimary,
        ),
        leadingIcon = if (check && selected && trailingIcon == null) {
            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
        trailingIcon = if (trailingIcon != null) {
            { Icon(painterResource(trailingIcon), null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
        modifier = Modifier.testTag(tag),
    )
}

/** A row of chips that scrolls sideways, after its [icon]. */
@Composable
private fun ChipRow(icon: Int, sides: PaddingValues, tag: String, chips: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(sides)
            .testTag(tag),
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        chips()
    }
}

/**
 * The When row: a time of the draft's own first, when no chip is it ("In 20 min ×", a tap takes it
 * away), then In 15 min, In 1 h, This evening (while it is ahead), Tomorrow, and Pick… when
 * [onPick] is given. A tap on the chosen one takes it back. Tags start with [tag]: `<tag>-when-in15`.
 */
@Composable
internal fun WhenChips(
    look: DraftLook,
    at: Moment,
    clock24: Boolean,
    tag: String,
    sides: PaddingValues,
    onTime: (Time?) -> Unit,
    onPick: (() -> Unit)?,
) {
    val now = at.local
    ChipRow(R.drawable.ic_schedule, sides, "$tag-when") {
        val own = look.time?.takeIf { ReminderChoice.chipOf(it, now) == null }
        if (own != null) ChoiceChip(
            ReminderChoice.label(own, at.ms, at.zone, clock24),
            selected = true,
            tag = "$tag-when-own",
            onClick = { onTime(null) },
            trailingIcon = R.drawable.ic_close,
        )
        for (chip in ReminderChoice.chips(now)) {
            val time = ReminderChoice.time(chip, now) ?: continue
            val on = look.time == time
            ChoiceChip(ReminderChoice.label(chip, clock24), on, "$tag-when-${chip.tag}", onClick = { onTime(if (on) null else time) })
        }
        if (onPick != null) ChoiceChip("Pick…", false, "$tag-when-pick", onClick = onPick)
    }
}

/**
 * The Repeat row: Once, Every day, Weekdays, Every week, and More… when [onMore] is given. A rule
 * none of them is shows on More…, chosen ("Every Mon and Thu"), for a time on [day]. A tap on the
 * chosen one goes back to Once. Tags start with [tag]: `<tag>-repeat-day`.
 */
@Composable
internal fun RepeatChips(
    repeats: Repeats,
    day: LocalDate,
    tag: String,
    sides: PaddingValues,
    onRepeats: (Repeats) -> Unit,
    onMore: (() -> Unit)?,
) {
    ChipRow(R.drawable.ic_repeat, sides, "$tag-repeat") {
        for (chip in RepeatChip.entries) {
            val on = repeats == chip.repeats
            ChoiceChip(chip.label, on, "$tag-repeat-${chip.tag}", onClick = { onRepeats(if (on) Repeats.Once else chip.repeats) })
        }
        val other = repeats.takeIf { ReminderChoice.repeatChipOf(it) == null }
        val otherLabel = other?.let { ReminderChoice.rule(it, day) }
            ?.let { runCatching { Repeat.label(it) }.getOrNull() }
            ?.replaceFirstChar { it.uppercase() }
        if (onMore != null) ChoiceChip(otherLabel ?: "More…", otherLabel != null, "$tag-repeat-more", onClick = onMore)
        else if (otherLabel != null) ChoiceChip(otherLabel, true, "$tag-repeat-more", onClick = { onRepeats(Repeats.Once) })
    }
}

/** What Add says when it has no time. */
internal const val NO_TIME = "Pick a time above, or type one such as in 20 min"

/** What Add or Save says for a time that has passed. */
internal const val PASSED = "That time has passed"

/** What Add or Save says for a time with no words to remind of. */
internal const val NO_TEXT = "Reminder text missing"

/** The examples under the empty field. */
internal const val EXAMPLES = "Try: in 20 min tea · fri 8am gym · every mon 19:00 bins"

/**
 * The Reminders window's composer, docked at the bottom like a chat box on the page's color: what
 * will be set ([SummaryLine]), the When and Repeat chips, the bar Todo has too ([ComposerBar]: the
 * "Remind me to…" text and a round Add at its right end), and one line under it. Touch alone makes
 * a reminder: the words, a chip, Add. Typing the time among the words does the same
 * ([ReminderDraft]): its words are highlighted, the summary says what it read, and its chip is chosen.
 * - Add (or Enter) sets it as `remind` would ([onAdd]) and empties the composer for the next one,
 *   the keyboard staying up. One that can't be stored comes back ([ReminderDraft.putBack]). Add is
 *   dimmed until the words and the chips make a reminder it can set, and on once there are words, so
 *   a tap says why it can't yet.
 * - The line under the field shows examples while it is empty; when Add can't set it (no time, a
 *   time that has passed, no words), why, until something changes. Always one line: the composer
 *   never changes height.
 * - Pick… and More… open their sheets ([DraftSheets]).
 * - [focus], when given, is on its words: the window asks for it to type a new one ([FocusWhenAsked]).
 */
@Composable
internal fun ReminderComposer(
    draft: ReminderDraft,
    at: Moment,
    clock24: Boolean,
    onAdd: (read: ReminderPhrase.Good, lost: () -> Unit) -> Unit,
    focus: FocusRequester? = null,
) {
    val look = rememberLook(draft, at)
    var sheet by remember { mutableStateOf<DraftSheet?>(null) }
    // What Add was refused on, and why: it shows until the words or the chips change.
    var problem by remember { mutableStateOf<Pair<Any, String>?>(null) }
    val error = problem?.takeIf { it.first == draft.key() }?.second

    fun add() {
        val now = draft.look(Moment.now(at.zone))
        val why = when {
            now.line.isBlank() -> return
            now.time == null -> NO_TIME
            now.text.isBlank() -> NO_TEXT
            now.due == null -> PASSED
            else -> {
                val time = draft.time
                val repeats = draft.repeats
                onAdd(ReminderPhrase.Good(now.due, now.text)) { draft.putBack(now.line, time, repeats) }
                draft.clear()
                null
            }
        }
        problem = why?.let { draft.key() to it }
    }

    val sides = PaddingValues(horizontal = 16.dp)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarScrim(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .padding(top = 8.dp, bottom = 4.dp)
                .testTag("reminder-composer"),
        ) {
            SummaryLine(look, at, clock24, "reminder-add-summary", Modifier.padding(sides))
            WhenChips(look, at, clock24, "reminder-add", sides, onTime = {
                draft.lift(at)
                draft.time = it
            }, onPick = { sheet = DraftSheet.PICK })
            RepeatChips(look.repeats, look.day(at), "reminder-add", sides, onRepeats = {
                draft.lift(at)
                draft.repeats = it
            }, onMore = { sheet = DraftSheet.MORE })
            ComposerBar(
                "reminder-add-bar",
                Modifier
                    .padding(sides)
                    .padding(top = 4.dp),
                error = error != null,
            ) {
                ReminderField(
                    draft,
                    look,
                    at,
                    "Remind me to…",
                    "reminder-add",
                    onDone = ::add,
                    isError = error != null,
                    inComposer = true,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
                )
                // On while there are words, so a tap can say why it can't set them; dimmed until it can.
                ComposerAdd(
                    "Add reminder",
                    onClick = ::add,
                    tag = "reminder-add-button",
                    enabled = look.line.isNotBlank(),
                    ready = look.due != null && look.text.isNotBlank(),
                )
            }
            val colors = MaterialTheme.colorScheme
            Text(
                error ?: if (look.line.isEmpty()) EXAMPLES else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) colors.error else colors.onSurfaceVariant,
                maxLines = if (largeText()) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(sides)
                    .padding(horizontal = COMPOSER_TEXT_START)
                    .then(if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
                    .testTag("reminder-add-said"),
            )
        }
    }
    DraftSheets(sheet, draft, at, clock24, tag = "reminder-add", onClose = { sheet = null })
}

/**
 * A reminder's words, one line: the time's words among them highlighted ([rememberTimeHighlight])
 * and named for a screen reader ([TimeWords]). Enter or the keyboard's Done calls [onDone]. Without
 * [placeholder] it has the label Text. [inComposer]: it is the text of a [ComposerBar], with no box
 * of its own.
 */
@Composable
internal fun ReminderField(
    draft: ReminderDraft,
    look: DraftLook,
    at: Moment,
    placeholder: String?,
    tag: String,
    onDone: () -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
    inComposer: Boolean = false,
) {
    val words = look.typed?.words(look.line)
    TextField(
        state = draft.field,
        placeholder = if (placeholder != null) {
            { Text(placeholder) }
        } else null,
        label = if (placeholder == null) {
            { Text("Text") }
        } else null,
        lineLimits = TextFieldLineLimits.SingleLine,
        outputTransformation = rememberTimeHighlight(at, draft.original),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() },
        isError = isError,
        shape = TextFieldDefaults.roundedShape,
        colors = if (inComposer) fieldColors().inComposer() else fieldColors(),
        contentPadding = when {
            inComposer -> composerTextPadding(chip = false)
            placeholder == null -> TextFieldDefaults.contentPaddingWithLabel()
            else -> TextFieldDefaults.contentPaddingWithoutLabel()
        },
        modifier = modifier
            .noAutofill()
            // Enter on a keyboard that sends keys rather than Done.
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onDone()
                    true
                } else false
            }
            .then(if (placeholder != null) Modifier.fieldName(placeholder, filled = draft.field.text.isNotEmpty()) else Modifier)
            .semantics { if (words != null) timeWords = words }
            .testTag(tag),
    )
}

/** A draft of its own for the add composer: its words and what the chips chose are kept as the window is made again. */
@Composable
internal fun rememberAddDraft(): ReminderDraft {
    val field = rememberTextFieldState()
    val saver = remember(field) {
        listSaver<ReminderDraft, String>(
            save = { ReminderChoice.saved(it.time, it.repeats) },
            restore = { kept -> ReminderChoice.restored(kept).let { (time, repeats) -> ReminderDraft(field, time, repeats) } },
        )
    }
    return rememberSaveable(field, saver = saver) { ReminderDraft(field) }
}
