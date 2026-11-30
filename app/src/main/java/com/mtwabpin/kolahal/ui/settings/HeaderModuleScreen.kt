/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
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
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.HeaderMonitor
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/** The words of a header module's page that tests read. This logic does not depend on Compose. */
internal object HeaderModuleWords {
    const val PREVIEW = "As on the header"
    const val NOTHING = "Nothing to show now"
    const val RESET = "Reset to defaults"
    const val RESET_LINE = "Every option on this page goes back to its default."
    const val TAP = "A tap runs"
    const val COMMAND = "A command"
    const val COMMAND_HINT = "for example: settings"
    const val NO_HEAT_WARNING = "Android's heat warning needs Android 10 or newer."

    /** The tap's first choice: what the module opens itself. "Default: clock". */
    fun tapDefault(module: String): String = "Default: " + HEADER_TAP_DEFAULTS.getValue(module)

    /** What the snackbar says after Reset, with Undo: as Settings says it of a setting. */
    fun resetDone(title: String): String = "Reset “$title”"

    /** A row's title on the page: the setting's title without the module's name ("Memory: warning color" is "Warning color"). */
    fun rowTitle(key: ConfigKey<*>): String = when (key) {
        Keys.HEADER_MEMORY_LABEL, Keys.HEADER_STORAGE_LABEL -> "In the TTY style, label"
        else -> (SettingTitles[key.key] ?: key.key).substringAfter(": ").replaceFirstChar(Char::uppercase)
    }

    /**
     * What a choice says on its button: its label ([ChoiceLabels]), and the temperature's 40 degrees in the
     * unit chosen ([fahrenheit]): "Over 104°F".
     */
    fun choiceLabel(key: ConfigKey.Choice, value: String, fahrenheit: Boolean): String =
        if (key == Keys.HEADER_TEMPERATURE_WARN && value == "40") {
            if (fahrenheit) "Over ${HeaderFigures.fahrenheitOf(HeaderFigures.HOT)}°F" else "Over ${HeaderFigures.HOT}°C"
        } else ChoiceLabels.of(key, value)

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
 * - A tap runs: the module's own (Default: what it opens) or A command. The command's field shows only
 *   once A command is chosen; the command runs as if typed at the prompt.
 * - Reset to defaults, while an option is changed. The snackbar offers Undo, which puts them back.
 */
@Composable
internal fun HeaderModuleScreen(vm: TerminalViewModel) {
    val module = remember { vm.headerModule.value }
    BackHandler { vm.closeScreen() }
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
    // Chosen A command, before one is typed: the field shows, and the tap stays its own until then.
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
                ModulePreview(module, inputs)
                // Each page opens at its top.
                val scroll = remember { ScrollState(0) }
                Column(
                    Modifier
                        .weight(1f)
                        .imePadding()
                        .testTag("module-settings-list")
                        .verticalScroll(scroll)
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = padding.calculateBottomPadding() + 16.dp)
                ) {
                    rows.forEachIndexed { i, key ->
                        Box(Modifier.padding(bottom = ListItemDefaults.SegmentedGap)) {
                            OptionRow(vm, module, key, version, i, rows.size, commandPicked) { commandPicked = it }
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
                supportingContent = { Text("Show seconds") },
                trailingContent = { Switch(checked = on, onCheckedChange = null) },
                modifier = Modifier.testTag("option ${key.key}"),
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
                            lines = 3,
                        ) { vm.setConfig(key, it) }
                        // Before Android 10 there is no heat warning to follow.
                        if (key == Keys.HEADER_TEMPERATURE_WARN && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) Text(
                            HeaderModuleWords.NO_HEAT_WARNING,
                            modifier = Modifier.padding(top = 8.dp),
                        )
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
 * once A command is chosen ([commandPicked]), or while one is set. Default takes the command away.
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
                    label = { if (it == DEFAULT) HeaderModuleWords.tapDefault(module) else HeaderModuleWords.COMMAND },
                    lines = 3,
                ) { picked ->
                    if (picked == DEFAULT) {
                        onCommandPicked(false)
                        vm.resetConfig(key)
                    } else if (!command) {
                        onCommandPicked(true)
                        focusField = true
                    }
                }
                if (command) {
                    Spacer(Modifier.height(10.dp))
                    OptionField(vm, key, version, HeaderModuleWords.COMMAND_HINT, Modifier.focusRequester(focus))
                    if (focusField) LaunchedEffect(Unit) {
                        focusField = false
                        runCatching { focus.requestFocus() }
                    }
                }
            }
        },
        modifier = Modifier.testTag("option ${key.key}"),
    ) { Text(HeaderModuleWords.TAP) }
}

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
        modifier = modifier
            .fillMaxWidth()
            .testTag("field ${key.key}"),
    )
}

/**
 * Reset to defaults: every option of [module], while one is changed. Then [undo] shows "Reset “[title]”"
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
