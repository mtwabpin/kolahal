// LAST_UPDATED: [2026-12-24 Thu 16:32]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.HEADER_TAP_DEFAULTS
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.terminal.HeaderFigures
import com.mtwabpin.kolahal.terminal.MonitorFigures
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.HeaderMonitor
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.saysSwitch
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/** The words of a header module's page that tests read. This logic does not depend on Compose. */
internal object HeaderModuleWords {
    const val PREVIEW = "As on the header"
    const val NOTHING = "Nothing to show now"
    const val RESET = "Reset to default"
    const val RESET_LINE = "Every option on this page goes back to its default."
    const val TAP = "A tap runs"
    const val TAP_DEFAULT = "Default"
    const val COMMAND = "Command"
    const val COMMAND_LINE = "A tap runs the command below"
    const val COMMAND_HINT = "for example: settings"
    const val NO_HEAT_WARNING = "Android's heat warning needs Android 10 or newer"

    /** What a figure not read yet shows in a line under a group. */
    private const val DASH = "–"

    /** The buttons' short labels, one line each, by option and value. A value not here shows as it is saved. */
    private val SHORT: Map<ConfigKey.Choice, Map<String, String>> = mapOf(
        Keys.HEADER_MEMORY_SHOWS to mapOf("percent" to "Percent", "used" to "Used/total", "free" to "Free"),
        Keys.HEADER_MEMORY_WARN to mapOf("90" to "90%", "80" to "80%", "never" to "Never"),
        Keys.HEADER_MEMORY_ERROR to mapOf("low" to "Android", "95" to "95%", "never" to "Never"),
        Keys.HEADER_STORAGE_SHOWS to mapOf("free" to "Free", "used" to "Used"),
        Keys.HEADER_STORAGE_WARN to mapOf("10" to "10%", "20" to "20%", "never" to "Never"),
        Keys.HEADER_STORAGE_ERROR to mapOf("5" to "5%", "never" to "Never"),
        Keys.HEADER_SPEED_SHOWS to mapOf("both" to "Both", "down" to "Down", "up" to "Up"),
        Keys.HEADER_SPEED_OFFLINE to mapOf("dashes" to "Dashes", "hide" to "Hide"),
        Keys.HEADER_TEMPERATURE_UNIT to mapOf("c" to "°C", "f" to "°F"),
        Keys.HEADER_TEMPERATURE_WARN to mapOf("android" to "Android", "never" to "Never"),
        Keys.HEADER_TIME_HOURS to mapOf("clock" to "Clock", "12" to "12", "24" to "24"),
    )

    /** What a module's own tap does, said in full, where "A tap runs <command>" isn't how one says it. */
    private val TAP_LINES: Map<String, String> = mapOf(
        "time" to "A tap opens the clock",
        "date" to "A tap opens the clock",
        "battery" to "A tap opens battery usage",
        "alarm" to "A tap opens alarms",
        "network" to "A tap opens network settings",
        "settings" to "A tap opens Settings",
        "storage" to "A tap opens storage settings",
        "speed" to "A tap opens data usage",
        "temperature" to "A tap opens battery usage",
    )

    /** The line under the tap's group: what the module's own tap does ("A tap opens the clock"), or that the command below runs. */
    fun tapLine(module: String, command: Boolean): String =
        if (command) COMMAND_LINE else TAP_LINES[module] ?: ("A tap runs " + HEADER_TAP_DEFAULTS.getValue(module))

    /** What the snackbar says after Reset, with Undo: as Settings says it of a setting. */
    fun resetDone(title: String): String = "Reset “$title”"

    /** A row's title on the page: the setting's title without the module's name ("Memory: warning color" is "Warning color"). */
    fun rowTitle(key: ConfigKey<*>): String = when (key) {
        Keys.HEADER_MEMORY_LABEL, Keys.HEADER_STORAGE_LABEL -> "In the TTY style, label"
        else -> (SettingTitles[key.key] ?: key.key).substringAfter(": ").replaceFirstChar(Char::uppercase)
    }

    /** The line under an on/off option's row, with no full stop: its own words, else the first line of its help. */
    fun switchLine(key: ConfigKey.Bool): String = when (key) {
        Keys.HEADER_TIME_SECONDS -> "Show seconds"
        else -> key.help.lineSequence().first().removeSuffix(".")
    }

    /** Whether [key] is a label that only the TTY style shows, so its field is on the page only in that style. */
    fun ttyOnly(key: ConfigKey<*>): Boolean = key == Keys.HEADER_MEMORY_LABEL || key == Keys.HEADER_STORAGE_LABEL

    /**
     * What a choice says on its button, short and on one line: "Percent", "90%", "Never". The temperature's
     * 40 degrees is in the unit chosen ([fahrenheit]): "104°".
     */
    fun choiceLabel(key: ConfigKey.Choice, value: String, fahrenheit: Boolean): String =
        if (key == Keys.HEADER_TEMPERATURE_WARN && value == "40") degrees(fahrenheit)
        else SHORT[key]?.get(value) ?: value

    private fun degrees(fahrenheit: Boolean): String =
        (if (fahrenheit) HeaderFigures.fahrenheitOf(HeaderFigures.HOT) else HeaderFigures.HOT).toString() + "°"

    /**
     * The dim line under [key]'s group: the current choice [value] in full. Memory and storage say it with
     * their figures ([figures]; a dash while not read yet). [fahrenheit]: the temperature's unit; [clock24]:
     * what the clock setting says now; [heatWarning]: Android has a heat warning (Android 10 and newer).
     */
    fun choiceLine(
        key: ConfigKey.Choice,
        value: String,
        figures: MonitorFigures,
        fahrenheit: Boolean,
        clock24: Boolean,
        heatWarning: Boolean,
    ): String {
        val m = figures.memory
        val s = figures.storage
        return when (key) {
            Keys.HEADER_MEMORY_SHOWS -> when (value) {
                "used" -> "Shows " + (m?.let { HeaderFigures.gigabytes((it.total - it.available).coerceAtLeast(0)) + "G" } ?: DASH) +
                    " used of " + (m?.let { HeaderFigures.gigabytes(it.total) + "G" } ?: DASH)
                "free" -> "Shows ${m?.let { HeaderFigures.size(it.available) } ?: DASH} free"
                else -> "Shows ${m?.let { HeaderFigures.usedPercent(it) } ?: DASH}% of memory in use"
            }
            Keys.HEADER_MEMORY_WARN -> if (value == "never") "No warning color" else "Warning color over $value% in use"
            Keys.HEADER_MEMORY_ERROR -> when (value) {
                "never" -> "No error color"
                "low" -> "Error color when Android says memory is low"
                else -> "Error color over $value% in use"
            }
            Keys.HEADER_STORAGE_SHOWS ->
                if (value == "used") "Shows ${s?.let { HeaderFigures.size((it.total - it.free).coerceAtLeast(0)) } ?: DASH} used"
                else "Shows ${s?.let { HeaderFigures.size(it.free) } ?: DASH} free"
            Keys.HEADER_STORAGE_WARN -> if (value == "never") "No warning color" else "Warning color under $value% free"
            Keys.HEADER_STORAGE_ERROR -> if (value == "never") "No error color" else "Error color under $value% free"
            Keys.HEADER_SPEED_SHOWS -> when (value) {
                "down" -> "Shows download only"
                "up" -> "Shows upload only"
                else -> "Shows download and upload"
            }
            Keys.HEADER_SPEED_OFFLINE -> if (value == "hide") "Takes no room while offline" else "Shows dashes while offline"
            Keys.HEADER_TEMPERATURE_UNIT -> if (value == "f") "Degrees Fahrenheit" else "Degrees Celsius"
            Keys.HEADER_TEMPERATURE_WARN -> when (value) {
                "never" -> "No warning color"
                "40" -> "Warning color over " + degrees(fahrenheit)
                else -> if (heatWarning) "Warning color from Android's heat warning" else NO_HEAT_WARNING
            }
            Keys.HEADER_TIME_HOURS -> when (value) {
                "12" -> "12-hour"
                "24" -> "24-hour"
                else -> "Follows the clock setting (${if (clock24) "24" else "12"}-hour now)"
            }
            else -> ChoiceLabels.of(key, value)
        }
    }

    /**
     * The rows of [module]'s page, in order: its choices and switches, then what a tap runs, then its
     * label in the tty style, if it has one.
     */
    fun rows(module: String): List<ConfigKey<*>> {
        val own = Keys.HEADER_MODULE_KEYS[module].orEmpty()
        val labels = own.filter { it == Keys.HEADER_MEMORY_LABEL || it == Keys.HEADER_STORAGE_LABEL }
        return own - labels.toSet() + listOfNotNull(Keys.HEADER_TAPS[module]) + labels
    }

    /** What Reset puts back: each of [module]'s options that isn't its default, by its saved text. Undo sets them again. */
    fun changed(config: Config, module: String): Map<ConfigKey<*>, String> =
        Keys.headerModuleKeys(module).filter { !config.isDefault(it) }.associateWith { config.display(it) }
}

/**
 * The page of one header module ([TerminalViewModel.headerModule]), opened by a tap on its row in Arrange
 * the header. Back returns there. As a widget's settings page has it:
 * - At the top, the module live, as the header draws it in the home style in use ([RowPartPreview]). It
 *   changes at once as a choice is made, and stays there while the rest scrolls.
 * - The module's options ([HeaderModuleWords.rows]), each one tap: a connected button group for a
 *   choice, a switch for on and off, and a text field only for a command and the tty style's label.
 * - Each button group is one row of short, one-line labels; a dim line under it says the current choice
 *   in full ([HeaderModuleWords.choiceLine]).
 * - A tap runs: the module's own (Default) or Command. The command's field shows only once Command is
 *   chosen; the command runs as if typed at the prompt.
 * - The TTY style's label fields show only while home is in the TTY style.
 * - Reset to default, while an option is changed. The snackbar offers Undo, which puts them back.
 */
@Composable
internal fun HeaderModuleScreen(vm: TerminalViewModel) {
    val module = remember { vm.headerModule.value }
    PageBack { vm.closeScreen() }
    if (module == null || module !in Keys.HEADER_PARTS) {
        LaunchedEffect(Unit) { vm.closeScreen() }
        return
    }
    val config = vm.config
    val version by config.version.collectAsStateWithLifecycle()
    val title = SettingTitles.MODULE_NAMES.getValue(module)
    val snackbar = remember { SnackbarHostState() }
    val undo = undoMessage(rememberCoroutineScope(), snackbar)
    // A monitor module reads its figure while the page is started, so the preview shows it live.
    HeaderMonitor.Hold(remember(module) { HeaderFigures.kinds(listOf(module)) })
    val inputs = rememberRowPreviewInputs(vm)
    // A command is chosen or was set on this visit: its field shows, also while it is empty. The tap stays the
    // module's own until a command is typed.
    var commandPicked by remember { mutableStateOf(false) }
    val rows = remember(module) { HeaderModuleWords.rows(module) }

    GuiTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { BackButton(vm::closeScreen) },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .navigationBarScrim()
            ) {
                val sides = pageSides()
                Box(Modifier.padding(sides.beyond)) { ModulePreview(module, inputs) }
                // Each page opens at its top.
                val scroll = remember { ScrollState(0) }
                Column(
                    Modifier
                        .weight(1f)
                        .imePadding()
                        .testTag("module-settings-list")
                        .verticalScroll(scroll)
                        .padding(sides.padding(top = LIST_TOP, bottom = padding.calculateBottomPadding() + 16.dp))
                ) {
                    // The TTY style's labels show only while home is in that style.
                    val shown = rows.filter { inputs.tty || !HeaderModuleWords.ttyOnly(it) }
                    shown.forEachIndexed { i, key ->
                        Box(Modifier.padding(bottom = ListItemDefaults.SegmentedGap)) {
                            OptionRow(vm, module, key, version, inputs, i, shown.size, commandPicked) { commandPicked = it }
                        }
                    }
                    ResetRow(vm, module, title, version, undo) { commandPicked = false }
                }
            }
        }
    }
}

/** The module live on a stage in the terminal's colors, with a line under it; or that it has nothing to show now. */
@Composable
private fun ModulePreview(module: String, inputs: RowPreviewInputs) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .background(Term.bg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .testTag("module-preview"),
            contentAlignment = Alignment.Center,
        ) {
            // A monitor module shows dashes until its first figure; nothing only while it hides (the speed offline).
            val shown = remember(module, inputs) { RowPreview.parts(module, inputs, MonitorFigures.NONE).isNotEmpty() }
            if (shown) RowPartPreview(module, inputs, Modifier.padding(12.dp))
            else Text(HeaderModuleWords.NOTHING, style = Term.small.copy(color = Term.dim), modifier = Modifier.padding(12.dp))
        }
        Text(
            HeaderModuleWords.PREVIEW,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** One option's row: [key]'s title, and its choices, switch or field; for the tap, [TapRow]. */
@Composable
private fun OptionRow(
    vm: TerminalViewModel,
    module: String,
    key: ConfigKey<*>,
    version: Int,
    inputs: RowPreviewInputs,
    index: Int,
    count: Int,
    commandPicked: Boolean,
    onCommandPicked: (Boolean) -> Unit,
) {
    val config = vm.config
    val shapes = segShapes(index, count)
    val title = HeaderModuleWords.rowTitle(key)
    when {
        key == Keys.HEADER_TAPS[module] -> TapRow(vm, module, key as ConfigKey.Text, version, index, count, commandPicked, onCommandPicked)

        key is ConfigKey.Bool -> {
            val on = remember(version) { config[key] }
            SegmentedListItem(
                checked = on,
                onCheckedChange = { vm.setConfig(key, if (it) "on" else "off") },
                colors = segColors(),
                shapes = shapes,
                supportingContent = { Text(HeaderModuleWords.switchLine(key)) },
                trailingContent = { Switch(checked = on, onCheckedChange = null) },
                modifier = Modifier.saysSwitch().testTag("option ${key.key}"),
            ) { Text(title) }
        }

        key is ConfigKey.Choice -> {
            val value = remember(version) { config[key] }
            val fahrenheit = remember(version) { config[Keys.HEADER_TEMPERATURE_UNIT] == "f" }
            SegmentedListItem(
                colors = segColors(),
                shapes = shapes,
                supportingContent = {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        ConnectedChoices(
                            key.choices,
                            value,
                            tagPrefix = "${key.key} ",
                            label = { HeaderModuleWords.choiceLabel(key, it, fahrenheit) },
                        ) { vm.setConfig(key, it) }
                        // Read here, so the line follows memory's and storage's figures each time they change.
                        val figures = HeaderMonitor.figures(HeaderFigures.kinds(listOf(module)))
                        // Before Android 10 there is no heat warning to follow.
                        val heatWarning = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ChoiceLine(HeaderModuleWords.choiceLine(key, value, figures, fahrenheit, inputs.clock24, heatWarning), key)
                    }
                },
                modifier = Modifier.testTag("option ${key.key}"),
            ) { Text(title) }
        }

        key is ConfigKey.Text -> SegmentedListItem(
            colors = segColors(),
            shapes = shapes,
            supportingContent = {
                Column {
                    Spacer(Modifier.height(8.dp))
                    OptionField(vm, key, version, placeholder = key.default)
                }
            },
            modifier = Modifier.testTag("option ${key.key}"),
        ) { Text(title) }
    }
}

/**
 * A tap runs: Default (what the module opens itself) or A command, one tap each. The command's field shows
 * once A command is chosen ([commandPicked]), or while one is set, and stays when its text is emptied to
 * type another. Default takes the command away.
 */
@Composable
private fun TapRow(
    vm: TerminalViewModel,
    module: String,
    key: ConfigKey.Text,
    version: Int,
    index: Int,
    count: Int,
    commandPicked: Boolean,
    onCommandPicked: (Boolean) -> Unit,
) {
    val config = vm.config
    val set = remember(version) { config[key].isNotEmpty() }
    // A command that is set counts as chosen, so the field stays while its text is empty.
    LaunchedEffect(set) { if (set) onCommandPicked(true) }
    val command = commandPicked || set
    val focus = remember { FocusRequester() }
    // Chosen just now: the field takes the keyboard, ready for the command.
    var focusField by remember { mutableStateOf(false) }
    SegmentedListItem(
        colors = segColors(),
        shapes = segShapes(index, count),
        supportingContent = {
            Column {
                Spacer(Modifier.height(10.dp))
                ConnectedChoices(
                    listOf(DEFAULT, COMMAND),
                    if (command) COMMAND else DEFAULT,
                    tagPrefix = "tap ",
                    label = { if (it == DEFAULT) HeaderModuleWords.TAP_DEFAULT else HeaderModuleWords.COMMAND },
                ) { picked ->
                    if (picked == DEFAULT) {
                        onCommandPicked(false)
                        vm.resetConfig(key)
                    } else if (!command) {
                        onCommandPicked(true)
                        focusField = true
                    }
                }
                ChoiceLine(HeaderModuleWords.tapLine(module, command), key)
                // The command's field opens under the choice, and closes when the default is chosen again.
                AnimatedVisibility(
                    command,
                    enter = openIn(Alignment.Bottom, quick = false),
                    exit = closeOut(Alignment.Bottom, quick = false),
                ) {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        OptionField(vm, key, version, HeaderModuleWords.COMMAND_HINT, Modifier.focusRequester(focus))
                        if (focusField) LaunchedEffect(Unit) {
                            focusField = false
                            runCatching { focus.requestFocus() }
                        }
                    }
                }
            }
        },
        modifier = Modifier.testTag("option ${key.key}"),
    ) { Text(HeaderModuleWords.TAP) }
}

/** The dim line under [key]'s button group, saying the current choice in full. */
@Composable
private fun ChoiceLine(text: String, key: ConfigKey<*>) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier
        .padding(top = 8.dp)
        .testTag("line ${key.key}"),
)

private const val DEFAULT = "default"
private const val COMMAND = "command"

/**
 * The field of a text option ([key]: a command, a label). What is typed applies as it is typed, while it
 * is a valid value; one that isn't is marked red and not applied. Done closes the keyboard.
 */
@Composable
private fun OptionField(vm: TerminalViewModel, key: ConfigKey<String>, version: Int, placeholder: String, modifier: Modifier = Modifier) {
    val config = vm.config
    val value = remember(version) { config[key] }
    var text by remember(key) { mutableStateOf(value) }
    // Set from elsewhere (Reset, Undo, config set): the field shows it, unless it already says the same.
    LaunchedEffect(value) { if (key.parse(text) != value) text = value }
    val valid = key.parse(text) != null
    val focusManager = LocalFocusManager.current
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = text,
        onValueChange = {
            text = it
            if (key.parse(it) != null) vm.setConfig(key, it)
        },
        singleLine = true,
        isError = !valid,
        placeholder = { Text(placeholder, fontFamily = FontFamily.Monospace) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            capitalization = KeyboardCapitalization.None,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier.noAutofill()
            .fillMaxWidth()
            .testTag("field ${key.key}"),
    )
}

/**
 * Reset to default: every option of [module], while one is changed. Then [undo] shows "Reset “[title]”"
 * with Undo, which sets them as they were. [onReset]: the page forgets that A command was chosen.
 */
@Composable
private fun ResetRow(vm: TerminalViewModel, module: String, title: String, version: Int, undo: UndoMessage, onReset: () -> Unit) {
    val config = vm.config
    val changed = remember(version) { HeaderModuleWords.changed(config, module) }
    Spacer(Modifier.height(24.dp))
    OutlinedButton(
        shapes = ButtonDefaults.shapes(),
        onClick = {
            val before = HeaderModuleWords.changed(config, module)
            Keys.headerModuleKeys(module).forEach(vm::resetConfig)
            onReset()
            undo(HeaderModuleWords.resetDone(title)) { before.forEach { (key, raw) -> vm.setConfig(key, raw) } }
        },
        enabled = changed.isNotEmpty(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("module-reset"),
    ) { Text(HeaderModuleWords.RESET) }
    Text(
        HeaderModuleWords.RESET_LINE,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}
