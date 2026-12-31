// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogBody
import com.mtwabpin.kolahal.ui.DialogButtons
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.WrapRow
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.saysChoice
import com.mtwabpin.kolahal.ui.wordsAtStart
import com.mtwabpin.kolahal.ui.widgets.IconPicks
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import com.mtwabpin.kolahal.widgets.WidgetIcons

/** A dialog about a copy from Get plugins: the question before Update or Reset, or Compare. */
internal enum class CopyDialog { CONFIRM, COMPARE }

/**
 * Update or Reset: [s] gets the version of where it came from ([copy]).
 * - An edited copy would lose its edits, so nothing changes yet and [ask] runs. The caller then
 *   shows the question ([CopyDialog.CONFIRM] in [CopyDialogs]).
 * - An unedited copy has nothing to lose. It changes at once, and the notice offers Undo.
 */
internal fun restoreCopy(vm: TerminalViewModel, s: Script, copy: ScriptCopy, ask: () -> Unit) {
    if (copy.edited) ask() else vm.scriptActions.restore(listOfNotNull(copy.restore(s)))
}

/**
 * The dialogs of [s]'s [copy], for every page that offers Update, Reset or Compare: a script's
 * card and its sheet.
 * - The page keeps which one shows ([showing]) and for which script. [onShow] changes it; null closes.
 * - [CopyDialog.CONFIRM] asks before the edits are lost ([RestoreDialog]). Its Update or Reset does it.
 * - [CopyDialog.COMPARE] shows the copy next to the shared version ([CompareDialog]). Its
 *   Update or Reset closes it, then asks first if the copy is edited ([restoreCopy]).
 * - Nothing shows for a copy that is up to date. One that isn't in the list kept can only be compared, with what was installed.
 */
@Composable
internal fun CopyDialogs(
    vm: TerminalViewModel,
    s: Script,
    copy: ScriptCopy?,
    showing: CopyDialog?,
    onShow: (CopyDialog?) -> Unit,
    onExport: () -> Unit,
) {
    if (copy == null || !copy.differs) return
    when (showing) {
        CopyDialog.CONFIRM -> if (copy.canRestore) RestoreDialog(
            vm,
            s,
            copy,
            onExport = onExport,
            onDismiss = { onShow(null) }) {
            onShow(null)
            vm.scriptActions.restore(listOfNotNull(copy.restore(s)))
        }

        CopyDialog.COMPARE -> CompareDialog(vm, s, copy, onDismiss = { onShow(null) }) {
            onShow(null)
            restoreCopy(vm, s, copy) { onShow(CopyDialog.CONFIRM) }
        }

        null -> Unit
    }
}

/**
 * Asks before an edited copy gets its source's version, because the edits are lost: Reset (nothing
 * newer) or Update (a new version). What stays is said under it.
 * - Compare first and Export your copy first open over it; the dialog stays.
 * - Cancel, Back and a tap outside keep the copy.
 */
@Composable
private fun RestoreDialog(
    vm: TerminalViewModel,
    s: Script,
    copy: ScriptCopy,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val update = copy.state == CopyState.NEW_VERSION
    var comparing by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_refresh), null) },
        title = { DialogBars(); Text("${if (update) "Update" else "Reset"} ${s.name}.${s.lang.ext}?") },
        text = {
            DialogBody(4.dp) {
                Text(
                    if (update) "Your edits will be lost. It gets the new shared version."
                    else "Your edits will be lost. It gets the shared version back.",
                )
                Text(
                    "Its options, access and pinning are kept, and so are timers you changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { comparing = true },
                    modifier = Modifier.wordsAtStart(),
                ) { IconLabel(R.drawable.ic_visibility, "Compare first") }
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onExport,
                    modifier = Modifier.wordsAtStart(),
                ) { IconLabel(R.drawable.ic_download, "Export your copy first") }
            }
        },
        confirmButton = { ErrorTextButton(onClick = onConfirm) { Text(if (update) "Update" else "Reset") } },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
    // Compare's own Update or Reset answers this dialog too.
    if (comparing) CompareDialog(
        vm,
        s,
        copy,
        onDismiss = { comparing = false }) { comparing = false; onConfirm() }
}

/**
 * Update all, from the banner: one row to tick per copy that differs. A new version starts ticked;
 * an edited copy with nothing newer doesn't, so its edits stay unless the user ticks it. A ticked
 * edited copy says its edits will be lost. Update N brings the ticked ones the shared
 * version.
 */
@Composable
internal fun UpdateAllDialog(
    copies: List<Pair<Script, ScriptCopy>>,
    onDismiss: () -> Unit,
    onUpdate: (List<Pair<Script, ScriptCopy>>) -> Unit
) {
    // The user's ticks, by script. The list is rebuilt when a script runs, so a row not touched yet uses the default.
    val ticked = remember { mutableStateMapOf<Long, Boolean>() }
    fun isOn(s: Script, c: ScriptCopy) = ticked[s.id] ?: (c.state == CopyState.NEW_VERSION)
    val picked = copies.filter { (s, c) -> isOn(s, c) }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_refresh), null) },
        title = { DialogBars(); Text("Update plugins") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Ticked plugins get the shared version. Options, access and timers you changed are kept.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                for ((s, c) in copies) {
                    val on = isOn(s, c)
                    ListItem(
                        checked = on,
                        onCheckedChange = { ticked[s.id] = it },
                        leadingContent = { Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.onFirstLine()) },
                        supportingContent = {
                            Text(
                                buildAnnotatedString {
                                    append(
                                        if (c.state == CopyState.EDITED) "Edited, nothing newer" else "New version",
                                    )
                                    if (on && c.edited) withStyle(SpanStyle(color = colors.error)) {
                                        append(
                                            " · your edits will be lost"
                                        )
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        },
                        colors = dialogRowColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update:${s.name}"),
                    ) {
                        Text(
                            "${s.name}.${s.lang.ext}",
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = picked.isNotEmpty(),
                onClick = { onUpdate(picked) }) { Text("Update ${picked.size}") }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
}

/**
 * Asks before a script may use what it declares. It shows when the user:
 * - switches on a script that declares access nobody allowed yet, or
 * - installs a shared script.
 * Each item ([items], [ScriptAccess] names) has a switch, and all start on. The user can switch off
 * what they don't want before [confirm]. The script's Access switches can change them later.
 * - [hosts]: the words under the internet's switch, with the hosts it goes to ([ScriptAccess.internetHelp]).
 * - [has]: what the script has on already, outside these switches (items allowed before). With the switches that are on, it decides the line about the internet together with
 *   private data ([PrivateOnlineWarning]), which goes as soon as a switch takes one side away.
 * - [takesShares]: it has a `@share` line. A line says so, with no switch: you choose at each share.
 */
@Composable
internal fun AccessDialog(
    title: String,
    items: List<String>,
    confirm: String,
    hosts: String? = null,
    has: Collection<String> = emptyList(),
    takesShares: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Map<String, Boolean>) -> Unit
) {
    val choices = remember(items) {
        mutableStateMapOf<String, Boolean>().apply {
            items.forEach {
                // Files start off: they need a folder, and turning them on asks for one.
                put(it, it != PluginFolders.USES)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(title) },
        text = {
            // It scrolls when the items and the line are taller than the dialog, at a large font size.
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("It requests:", style = MaterialTheme.typography.bodyMedium)
                items.forEach { item ->
                    SwitchRow(
                        ScriptAccess.label(item),
                        accessHelp(item, hosts),
                        choices[item] == true,
                        color = Color.Transparent
                    ) { choices[item] = it }
                }
                if (takesShares) Text(ScriptAccess.SHARE_HELP, style = MaterialTheme.typography.bodyMedium)
                PrivateOnlineWarning(
                    ScriptAccess.privateWithInternet(has + choices.filterValues { it }.keys),
                    Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onConfirm(choices.toMap()) }) { Text(confirm) }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
}

/**
 * Sets one of a script's secrets.
 * - The box is masked; the eye button shows the text. The keyboard does not learn from it.
 * - The box is never filled with the stored value.
 * - Clear deletes the stored secret.
 * - While the value is too short to save, a line under the box says so ([SecretStore.tooShort]).
 * - The dialog is secure, as the 2FA window: no screenshot, and the window's picture in Recents
 *   doesn't show a value the eye made readable.
 */
@Composable
internal fun SecretDialog(
    script: String,
    secret: ScriptMeta.Secret,
    isSet: Boolean,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    var value by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = SecretStore.tooShort(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { DialogBars(); Text("${secret.name} for $script") },
        text = {
            DialogBody(8.dp) {
                if (secret.desc.isNotBlank()) Text(
                    secret.desc,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Sent only to ${secret.hosts.joinToString()}. Kept encrypted on this phone: never in the plugin, its backups or the log.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    placeholder = { Text(if (isSet) "Set · type a new one to replace it" else "Paste the value") },
                    supportingText = if (tooShort != null) {
                        { Text(tooShort, Modifier.announced()) }
                    } else null,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    ),
                    trailingIcon = {
                        LabeledIconButton(
                            R.drawable.ic_visibility,
                            if (visible) "Hide it" else "Show it",
                            onClick = { visible = !visible },
                            tint = if (visible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier.noAutofill()
                        .fieldName("Value", filled = value.isNotEmpty())
                        .fillMaxWidth()
                        .testTag("secret-value"),
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onSave(value.trim()) },
                enabled = value.trim().length >= SecretStore.MIN_LENGTH
            ) { Text("Save") }
        },
        dismissButton = {
            DialogButtons {
                if (isSet) TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { onSave(null) }) { Text("Clear") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/**
 * Changes one of a script's options: the user picks one of its choices, or edits the value in a box. An
 * option that is a number, a day, a time or an app ([ScriptMeta.Option.field]) has a form's field
 * ([OptionFieldDialog]); [apps] are the ones it offers. Reset restores the value it falls back to.
 * - [script] names what the option is for in the title: the script, or a widget ("Weather 2").
 * - [fallback] is the value Reset gives, and [fallbackName] what it is called: the declared default
 *   for the script itself. A further widget falls back to the script's own value, which may not be
 *   the default, so its page passes that ([com.mtwabpin.kolahal.ui.widgets.WidgetOptionWords.SCRIPTS_VALUE]).
 * - [unused] is what was set and isn't used ([com.mtwabpin.kolahal.script.ScriptOptions.unused]), if anything.
 */
@Composable
internal fun OptionDialog(
    script: String,
    option: ScriptMeta.Option,
    current: String,
    changed: Boolean,
    onDismiss: () -> Unit,
    fallback: String = option.default,
    fallbackName: String = "Default",
    apps: List<AppEntry> = emptyList(),
    unused: String? = null,
    onSave: (String?) -> Unit
) {
    val title = "${option.name} for $script"
    val fallbackLine = "$fallbackName: " + fallback.ifEmpty { "empty" }
    if (option.field != null) {
        OptionFieldDialog(
            title, option.field, option.desc, current, unused,
            reset = changed || unused != null,
            fallback = fallback,
            fallbackLine = fallbackLine,
            apps = apps,
            clock24 = rememberClock24(),
            onDismiss = onDismiss,
            onSave = onSave,
        )
        return
    }
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(current.length))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(title) },
        text = {
            DialogBody(8.dp) {
                if (option.desc.isNotBlank()) Text(
                    option.desc,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (option.choices.isNotEmpty()) {
                    WrapRow {
                        option.choices.forEach { c ->
                            FilterChip(
                                selected = value.text == c,
                                onClick = { value = TextFieldValue(c) },
                                label = { Text(c) },
                                shapes = FilterChipDefaults.shapes(),
                                colors = FilterChipDefaults.filterChipColors(),
                                modifier = Modifier.saysChoice(),
                            )
                        }
                    }
                } else {
                    TextField(
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors(),
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        placeholder = { if (fallback.isNotEmpty()) Text(fallback) },
                        modifier = Modifier.noAutofill()
                            .fieldName("Value")
                            .fillMaxWidth()
                            .testTag("option-value"),
                    )
                    // An icon's option offers the icon names as you type.
                    if (WidgetIcons.isIconOption(option.name)) IconPicks(value.text) {
                        value = TextFieldValue(it, TextRange(it.length))
                    }
                }
                Text(
                    fallbackLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onSave(value.text.trim()) }) { Text("Save") }
        },
        dismissButton = {
            DialogButtons {
                if (changed) TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { onSave(null) }) { Text("Reset") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Renames [s]. Opened from its sheet. */
@Composable
internal fun RenameDialog(
    s: Script,
    existing: Set<String>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(s.id) { mutableStateOf(TextFieldValue(s.name, TextRange(s.name.length))) }
    // The same names as `plugin mv`: those of the screens are built-in only in the tty style.
    val context = androidx.compose.ui.platform.LocalContext.current
    val builtIns = remember { ScriptNames.builtIn(context) }
    val clean = name.text.trim().lowercase()
    // The same checks and words as `plugin mv`, shown while the user types.
    val problem =
        if (clean.isEmpty() || clean == s.name) null else ScriptNames.invalid(clean, builtIns) { it in existing }
    val valid = clean.isNotEmpty() && clean != s.name && problem == null
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_edit), null) },
        title = { DialogBars(); Text("Rename ${s.name}.${s.lang.ext}") },
        text = {
            DialogBody {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    suffix = { Text(".${s.lang.ext}") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = {
                        Text(
                            problem
                                ?: "Its keys, timers and status line are kept. A copy from Get plugins becomes yours and no longer gets updates."
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onRename(clean) }),
                    modifier = Modifier.noAutofill().fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = valid,
                onClick = { onRename(clean) }) { Text("Rename") }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
}

/**
 * The question before [s] goes: Delete on its sheet, or Uninstall in Get more for one [installed] from there, which has it
 * again. The message after it offers Undo ([com.mtwabpin.kolahal.terminal.ScriptActions.deleteScript]).
 */
@Composable
internal fun DeleteDialog(s: Script, installed: Boolean = false, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val word = if (installed) "Uninstall" else "Delete"
    ConfirmDialog(
        "$word ${s.name}.${s.lang.ext}?",
        "Its timers, stored data and status line are removed too. " +
                if (installed) "You can install it again from Get plugins." else "Export it first to keep a copy.",
        word,
        icon = R.drawable.ic_delete,
        onDismiss = onDismiss,
        onConfirm = onDelete,
    )
}

/**
 * New plugin: its name, its language, and the template it starts from, with a line about the one picked ([PluginTemplates]).
 * [onCreate] gets the template's word, or null for the basic one.
 */
@Composable
internal fun NewScriptDialog(
    existing: Set<String>,
    onDismiss: () -> Unit,
    onCreate: (String, ScriptLang, String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf(ScriptLang.LUA) }
    var template by remember { mutableStateOf<String?>(null) }
    // The same names as `plugin new`: those of the screens are built-in only in the tty style.
    val context = androidx.compose.ui.platform.LocalContext.current
    val builtIns = remember { ScriptNames.builtIn(context) }
    // Only the TTY style has the full screen that one of them draws.
    val templates = remember {
        PluginTemplates.KINDS.filterKeys { it != PluginTemplates.SCREEN || HomeStyles.ttyNow(Config.get(context)) }
    }
    val about by produceIo(emptyMap<String, String>(), what = "Reading the templates") {
        PluginTemplates(context).kinds().associate { it.id to it.description }
    }
    val clean = name.trim().lowercase()
    // The same checks and words as `plugin new`, shown while the user types.
    val problem = if (clean.isEmpty()) null else ScriptNames.invalid(clean, builtIns) { it in existing }
    val valid = clean.isNotEmpty() && problem == null
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_extension), null) },
        title = { DialogBars(); Text("New plugin") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("hn, weather, feeds…") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = { Text(problem ?: "Lowercase letters, digits, - and _") },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None
                    ),
                    modifier = Modifier.noAutofill().fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                ConnectedChoices(
                    listOf("Lua", "JavaScript"),
                    if (lang == ScriptLang.LUA) "Lua" else "JavaScript"
                ) {
                    lang = if (it == "Lua") ScriptLang.LUA else ScriptLang.JS
                }
                Text(
                    "Template",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                WrapRow {
                    (listOf<Pair<String?, String>>(null to "Basic") + templates.toList()).forEach { (id, label) ->
                        FilterChip(
                            selected = template == id,
                            onClick = { template = id },
                            label = { Text(label) },
                            shapes = FilterChipDefaults.shapes(),
                            colors = FilterChipDefaults.filterChipColors(),
                            modifier = Modifier.saysChoice(),
                        )
                    }
                }
                Text(
                    template.let { if (it == null) BASIC_TEMPLATE else about[it].orEmpty() },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = valid,
                onClick = { onCreate(name, lang, template) }) { Text("Create") }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
}

/** What a new plugin has without a template ([com.mtwabpin.kolahal.script.ScriptTemplates]). */
private const val BASIC_TEMPLATE = "Shows the latest items of a feed in the log"

/**
 * The colors of a row to tick in a dialog: on the dialog's own color, ticked or not, as the box
 * shows which. The row's text keeps its colors when ticked.
 */
@Composable
private fun dialogRowColors() = ListItemDefaults.colors(
    containerColor = Color.Transparent,
    selectedContainerColor = Color.Transparent,
    selectedContentColor = MaterialTheme.colorScheme.onSurface,
    selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)
