// REVIEWED: no
package com.mtwabpin.kolahal.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleLimits
import com.mtwabpin.kolahal.terminal.RuleCommands
import com.mtwabpin.kolahal.terminal.RuleDraft
import com.mtwabpin.kolahal.terminal.RuleWords
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.FieldLabel
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.OpenIn
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.TimePickDialog
import com.mtwabpin.kolahal.ui.WrapRow
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.forms.AppPicker
import com.mtwabpin.kolahal.ui.home.AppIcon
import com.mtwabpin.kolahal.ui.home.NotificationAccessDialog
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.popInSlot
import com.mtwabpin.kolahal.ui.rememberKeyboardDown
import com.mtwabpin.kolahal.ui.rememberMissing
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.reminders.ChoiceChip
import com.mtwabpin.kolahal.ui.reminders.SHEET_BUTTON
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The rule sheet over home, for Next time… of a log line, while [sheet] has a rule. In the terminal style too, as [com.mtwabpin.kolahal.ui.home.LaterPickSheet]. */
@Composable
fun RuleSheetOverHome(sheet: MutableState<RuleDraft?>, onSave: (Rule) -> Unit) {
    val draft = sheet.value ?: return
    GuiTheme {
        RuleSheet(
            draft,
            // Not once it is closed: a keyboard may still hand over a word then.
            onChange = { if (sheet.value != null) sheet.value = it },
            onDismiss = { sheet.value = null },
            onSave = onSave,
        )
    }
}

/**
 * The sheet that makes a rule or changes one ([draft]): Next time…, Add rule and Edit.
 * - **When**: what it waits for, one of [RuleKind]; for a notification the app too, any or one; and the words to look for,
 *   where the event has a text.
 * - **Do**: the command line, and chips that write one ([RuleCommands]). A chip adds to what is there with `&&`.
 * - **At**: any time, after a time, or between two.
 * - Under them the whole rule as one would type it.
 * - The button works once there is a command. One that a rule can't run ([refused]) is said under the field until it changes.
 *
 * It holds nothing of the rule itself: each change goes to [onChange], and who opened the sheet keeps it.
 */
@Composable
internal fun RuleSheet(
    draft: RuleDraft,
    onChange: (RuleDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: (Rule) -> Unit,
    refused: (String) -> String? = rememberLimits(),
) {
    val context = LocalContext.current
    val listed by remember(context) { AppRepository.get(context).apps }.collectAsStateWithLifecycle()
    // A rule for a private space's app would show its name while the space is locked.
    val apps = remember(listed) { listed.filter { it.profile.kind != ProfileKind.PRIVATE } }
    val clock24 = rememberClock24()
    val closer = rememberSheetCloser(onDismiss)
    val keyboardDown = rememberKeyboardDown()
    // The command the button was refused on, and why: it shows until the command changes.
    var problem by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun save() {
        val rule = draft.rule
        if (rule.run.isEmpty()) return
        val why = refused(rule.run)
        problem = why?.let { draft.run to it }
        if (why == null) {
            keyboardDown()
            closer.close { onSave(rule) }
        }
    }

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = draft.run.isNotBlank(),
                onClick = ::save,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SHEET_BUTTON)
                    .testTag("rule-save"),
            ) { Text(if (draft.id == null) "Add rule" else "Save") }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SheetTitle(if (draft.id != null) "Edit rule" else if (draft.next) "Next time" else "Add rule")
            WhenPart(draft, apps, onChange)
            DoPart(draft, apps, problem?.takeIf { it.first == draft.run }?.second, onChange)
            AtPart(draft, clock24, onChange)
            Text(
                draft.typed,
                style = mono(MaterialTheme.typography.bodySmall),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("rule-typed"),
            )
        }
    }
}

/** What a rule can't run, with your aliases as they are at the tap. Once the commands, plugins and apps are read, a first word that is none of them too. */
@Composable
private fun rememberLimits(): (String) -> String? {
    val context = LocalContext.current
    var names by remember(context) { mutableStateOf<RuleLimits.Names?>(null) }
    LaunchedEffect(context) { names = withContext(Dispatchers.IO) { RuleLimits.names(context) } }
    return remember(context) { { line -> RuleLimits.refused(line, AppPrefs.get(context).aliases(), names) } }
}

/** [style] in the log's font, for commands. */
@Composable
internal fun mono(style: TextStyle): TextStyle = style.copy(fontFamily = Term.fontFamily)

@Composable
private fun WhenPart(draft: RuleDraft, apps: List<AppEntry>, onChange: (RuleDraft) -> Unit) {
    val keyboardDown = rememberKeyboardDown()
    var events by remember { mutableStateOf(false) }
    var picksApp by remember { mutableStateOf(false) }
    Column {
        FieldLabel("When")
        Box {
            PickRow(draft.kind.title, open = events, tag = "rule-event") {
                keyboardDown()
                events = true
            }
            EventMenu(events, draft.kind, onDismiss = { events = false }) { onChange(draft.copy(kind = it)) }
        }
        OpenIn(draft.kind.hasApp) {
            val app = draft.app
            PickRow(
                app?.name ?: ANY_APP,
                open = picksApp,
                tag = "rule-app",
                modifier = Modifier.padding(top = 8.dp),
                icon = app?.let { a -> apps.firstOrNull { it.pkg == a.pkg } },
            ) {
                keyboardDown()
                picksApp = true
            }
        }
        OpenIn(draft.kind.hasText) {
            TextField(
                value = draft.words,
                onValueChange = { onChange(draft.copy(words = it.replace('\n', ' ').takeWhole(RuleDraft.MAX_WORDS))) },
                label = { Text("With the words") },
                singleLine = true,
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                trailingIcon = popInSlot(draft.words.isNotEmpty()) {
                    LabeledIconButton(R.drawable.ic_close, "Clear the words", onClick = { onChange(draft.copy(words = "")) })
                },
                modifier = Modifier
                    .noAutofill()
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .testTag("rule-words"),
            )
        }
        if (draft.kind == RuleKind.NOTIFICATION) NotificationAccess()
    }
    if (picksApp) AppPicker(
        apps,
        clearable = draft.app != null,
        onDismiss = { picksApp = false },
        title = "Notifications from",
        clear = ANY_APP,
    ) { picked ->
        picksApp = false
        onChange(draft.copy(app = picked?.let { RuleApp(it.pkg, it.label) }))
    }
}

/** What a rule for notifications needs, while Kolahal can't read them: a line and a button, as elsewhere ([AccessNeeded]). */
@Composable
private fun NotificationAccess() {
    val context = LocalContext.current
    val missing = rememberMissing(NOTIFICATIONS)
    var asks by remember { mutableStateOf(false) }
    OpenIn(Accesses.READ_NOTIFICATIONS in missing) {
        AccessNeeded(Accesses.READ_NOTIFICATIONS, { asks = true }, Modifier.padding(top = 8.dp))
    }
    if (asks) NotificationAccessDialog(
        onAllow = {
            asks = false
            runCatching { context.startActivity(NotificationActions.settingsIntent(context)) }
        },
        onDismiss = { asks = false },
    )
}

@Composable
private fun DoPart(draft: RuleDraft, apps: List<AppEntry>, problem: String?, onChange: (RuleDraft) -> Unit) {
    val context = LocalContext.current
    val off = remember(context) { CommandsOff.off(Config.get(context)) }
    val keyboardDown = rememberKeyboardDown()
    var picksApp by remember { mutableStateOf(false) }
    // The cursor. After a chip it is at the end, where typing goes on.
    var typed by remember { mutableStateOf(TextFieldValue(draft.run, TextRange(draft.run.length))) }
    val field = if (typed.text == draft.run) typed else TextFieldValue(draft.run, TextRange(draft.run.length))
    fun add(command: String) = onChange(draft.copy(run = RuleCommands.with(draft.run, command)))

    Column {
        FieldLabel("Do")
        TextField(
            value = field,
            onValueChange = {
                val line = it.text.replace('\n', ' ').takeWhole(RuleDraft.MAX_RUN)
                typed = if (line == it.text) it else it.copy(text = line)
                if (line != draft.run) onChange(draft.copy(run = line))
            },
            textStyle = mono(MaterialTheme.typography.bodyLarge),
            prefix = { Text("$ ", style = mono(MaterialTheme.typography.bodyLarge), color = MaterialTheme.colorScheme.primary) },
            maxLines = 5,
            isError = problem != null,
            supportingText = if (problem == null) null else {
                { Text(problem, Modifier.announced().testTag("rule-problem")) }
            },
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
            modifier = Modifier
                .noAutofill()
                .fillMaxWidth()
                .semantics { contentDescription = "Command" }
                .testTag("rule-run"),
        )
        WrapRow {
            @Composable
            fun chip(label: String, command: String, line: () -> String) {
                if (!CommandsOff.isOff(command, off)) CommandChip(label, "rule-chip-$command") { add(line()) }
            }
            if (draft.kind == RuleKind.NOTIFICATION) {
                apps.firstOrNull { it.pkg == draft.app?.pkg }?.let { app ->
                    chip("Open ${app.label}", "open") { RuleCommands.open(app, apps) }
                }
                chip("Ring normal", "ring") { RuleCommands.RING_NORMAL }
                chip("Speak it", "tts") { RuleCommands.speak(draft) }
                chip("Remind me", "remind") { RuleCommands.remind(draft) }
            } else {
                if (!CommandsOff.isOff("open", off)) CommandChip("Open app…", "rule-chip-open") {
                    keyboardDown()
                    picksApp = true
                }
                chip("Do Not Disturb on", "dnd") { RuleCommands.DND_ON }
                chip("Torch on", "torch") { RuleCommands.TORCH_ON }
            }
        }
    }
    if (picksApp) AppPicker(apps, clearable = false, onDismiss = { picksApp = false }, title = "Open app") { picked ->
        picksApp = false
        if (picked != null) add(RuleCommands.open(picked, apps))
    }
}

/** Which time is being picked: the one of After…, or Between…'s first or second. */
private enum class Picks { AFTER, FROM, TO }

@Composable
private fun AtPart(draft: RuleDraft, clock24: Boolean, onChange: (RuleDraft) -> Unit) {
    val keyboardDown = rememberKeyboardDown()
    val hours = draft.hours
    val to = hours?.to
    var picks by remember { mutableStateOf<Picks?>(null) }
    var from by remember { mutableStateOf<LocalTime?>(null) }
    var same by remember { mutableStateOf(false) }
    fun clock(time: LocalTime) = RuleWords.clock(time, clock24)
    fun pick(which: Picks) {
        keyboardDown()
        same = false
        picks = which
    }

    Column {
        FieldLabel("At", chips = true)
        WrapRow {
            ChoiceChip("Any time", hours == null, "rule-any-time", check = false, onClick = {
                same = false
                onChange(draft.copy(hours = null))
            })
            val after = hours?.takeIf { it.to == null }
            ChoiceChip(if (after != null) "After ${clock(after.from)}" else "After…", after != null, "rule-after", check = false, onClick = { pick(Picks.AFTER) })
            ChoiceChip(
                if (hours != null && to != null) "Between ${clock(hours.from)} and ${clock(to)}" else "Between…",
                to != null,
                "rule-between",
                check = false,
                onClick = { pick(Picks.FROM) },
            )
        }
        OpenIn(hours != null && to == null) {
            Text("Until midnight", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OpenIn(same) {
            Text(
                "The two times are the same",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.announced(),
            )
        }
    }
    val close = { picks = null }
    when (picks) {
        null -> Unit
        Picks.AFTER -> TimePickDialog("After", hours?.from, clock24, close, { time ->
            close()
            if (time != null) onChange(draft.copy(hours = Hours(time)))
        }, fallback = EVENING, confirmTag = "rule-time-ok")

        Picks.FROM -> TimePickDialog("From", hours?.from, clock24, close, { time ->
            from = time
            picks = Picks.TO
        }, fallback = EVENING, confirm = "Next", confirmTag = "rule-time-next")

        Picks.TO -> TimePickDialog("To", to, clock24, close, { time ->
            close()
            val start = from
            same = time != null && time == start
            if (time != null && start != null && time != start) onChange(draft.copy(hours = Hours(start, time)))
        }, fallback = MORNING, confirmTag = "rule-time-ok")
    }
}

/** A filled row, as tall as a field, that says what is picked and opens what it is picked from. */
@Composable
private fun PickRow(
    text: String,
    open: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    icon: AppEntry? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = TextFieldDefaults.roundedShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics { role = Role.DropdownList }
            .testTag(tag),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (icon != null) {
                AppIcon(icon, 32.dp)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.turned(open), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Every event a rule can wait for, by its title. The one in use is filled. */
@Composable
private fun EventMenu(open: Boolean, now: RuleKind, onDismiss: () -> Unit, onPick: (RuleKind) -> Unit) {
    MenuPopup(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            // The theme's accent, as in the app's other menus.
            val colors = MenuDefaults.selectableItemColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.onPrimary,
            )
            RuleKind.entries.forEachIndexed { i, kind ->
                SelectableDropdownMenuItem(
                    selected = kind == now,
                    onClick = {
                        onDismiss()
                        if (kind != now) onPick(kind)
                    },
                    text = { Text(kind.title) },
                    shapes = MenuDefaults.itemShape(i, RuleKind.entries.size),
                    colors = colors,
                    modifier = Modifier
                        .inViewAtOpen(kind == now)
                        .testTag("rule-event-${kind.name}"),
                )
            }
        }
    }
}

/** A chip that writes a command. It is a button: nothing stays chosen. */
@Composable
private fun CommandChip(label: String, tag: String, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shapes = FilterChipDefaults.shapes(),
        modifier = Modifier
            .semantics { role = Role.Button }
            .testTag(tag),
    )
}

private const val ANY_APP = "Any app"
private val NOTIFICATIONS = setOf(Accesses.READ_NOTIFICATIONS)

/** Where After… and Between… open: the usual hours of a night. */
private val EVENING = LocalTime.of(22, 0)
private val MORNING = LocalTime.of(6, 0)
