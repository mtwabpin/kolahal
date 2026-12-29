// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.bottomBarRoom
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.home.BatteryGlyph
import com.mtwabpin.kolahal.ui.lineRoom
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rowGap
import com.mtwabpin.kolahal.ui.saidBySlider
import com.mtwabpin.kolahal.ui.saysValue
import com.mtwabpin.kolahal.ui.touchArea
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Palette
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What Save and apply says when the theme can't be saved. */
private const val NOT_SAVED = "Couldn't save the theme"

/** For each color role: its name in the builder, and what it colors. */
private val ROLE_TEXT = mapOf(
    "background" to ("Background" to "Behind everything"),
    "surface" to ("Surface" to "Chips, the key bar and raised panels"),
    "text" to ("Text" to "Commands and their output"),
    "muted" to ("Muted text" to "Times and hints"),
    "accent" to ("Accent" to "The prompt, $ and highlights; Settings use it too"),
    "link" to ("Links" to "Links and feed items"),
    "info" to ("Info" to "Messages from Kolahal"),
    "script" to ("Plugin output" to "Lines your plugins write"),
    "error" to ("Errors" to "Errors and failed commands"),
    "good" to ("Good" to "Plugin success states: fmt.color(\"good\", …)"),
    "warn" to ("Warning" to "Plugin warnings: fmt.color(\"warn\", …)"),
    "personal" to ("Personal apps" to "Your own apps"),
    "work" to ("Work apps" to "Apps in a work profile, marked [W]"),
    "private" to ("Private space" to "Apps in the private space, marked [S]"),
)

/**
 * Settings → Look & feel → Your themes. Creates a new theme, or edits an existing one
 * ([TerminalViewModel.themeBuilderName]). A small home screen at the top shows each color change
 * at once. Saving also applies the theme. Back, when a color or the name changed, asks
 * "Discard changes?" (Discard, Keep editing) before leaving. Left any other way, the changes are there
 * the next time the same theme is opened ([TerminalViewModel.unsavedThemes]).
 */
@Composable
fun ThemeBuilderScreen(vm: TerminalViewModel) {
    val context = LocalContext.current
    val editing = remember { vm.themeBuilderName.value }
    // Where the colors and the name start, to ask before Back throws changes away: both versions (dark and light)
    // of the theme being edited, or of the theme in use. An older custom theme may have no light version. Its light
    // version then starts as a copy of the dark one.
    val startColors = remember {
        val start = editing?.let(CustomThemes::colors) ?: Palettes.themeColors(vm.config[Keys.THEME])
        if (CustomThemes.light(start) != null) start.toMap()
        else start + CustomThemes.ROLES.associate { CustomThemes.LIGHT + it to start.getValue(it) }
    }
    val startName = remember { editing ?: newName() }
    // Changes to this theme that were not saved when its page was left behind.
    val unsaved = remember { vm.unsavedThemes[editing] }
    val draft = remember {
        mutableStateMapOf<String, Int>().apply { putAll(startColors + unsaved?.colors.orEmpty()) }
    }
    // Which version (dark or light) the colors below change. The preview shows this version.
    var light by remember { mutableStateOf(false) }
    // Each tap on Start from or on Dark / Light changes every color at once: the preview cross-fades and the
    // swatches change over the theme's motion. A color moved in its sheet shows at once.
    var jumps by remember { mutableIntStateOf(0) }
    fun keyOf(role: String) = if (light) CustomThemes.LIGHT + role else role
    // Use remember, not saved state, like the draft. Saved state outlives a visit, and a name left
    // from a visit to another theme would rename the one being edited.
    var name by remember { mutableStateOf(unsaved?.name ?: startName) }
    // Kept as they change: home may open another page in this one's place, and Android may end the process.
    LaunchedEffect(Unit) {
        snapshotFlow { Navigation.UnsavedTheme(name, draft.toMap()) }.collect { now ->
            if (ThemeDraft.changed(startColors, now.colors, startName, now.name)) vm.unsavedThemes[editing] = now
            else vm.unsavedThemes.remove(editing)
        }
    }
    // Saved, discarded or deleted: nothing of it is left to keep.
    val close: () -> Unit = {
        vm.unsavedThemes.remove(editing)
        vm.closeScreen()
    }
    var picking by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    // Back and the bar's back arrow leave at once when nothing changed; otherwise they ask first.
    val leave: () -> Unit = {
        if (ThemeDraft.changed(startColors, draft, startName, name)) confirmDiscard =
            true else vm.closeScreen()
    }
    val nameError = when {
        !CustomThemes.NAME.matches(name) -> "Lowercase letters, digits and hyphens, up to 24"
        name in Keys.BUILT_IN_THEMES -> "A built-in theme has this name"
        name != editing && CustomThemes.colors(name) != null -> "You already have a theme with this name"
        else -> null
    }
    PageBack(own = ThemeDraft.changed(startColors, draft, startName, name)) { leave() }
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            editing?.let { vm.exportTheme(it, uri) }
        }
    val snackbar = rememberNoticeSnackbar(vm)
    val scope = rememberCoroutineScope()

    GuiTheme {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { Text(if (editing == null) "New theme" else "Edit theme") },
                    navigationIcon = { BackButton(leave) },
                )
            },
            // At the bottom, within reach: Export and Delete (a saved theme), then Save and apply.
            bottomBar = {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .bottomBarRoom(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editing != null) {
                        // Exports the saved theme. Unsaved changes are not in the file.
                        LabeledIconButton(
                            R.drawable.ic_download,
                            "Export theme",
                            onClick = { launchPicker(context) { export.launch("$editing.json") } })
                        LabeledIconButton(
                            R.drawable.ic_delete,
                            "Delete theme",
                            onClick = { confirmDelete = true })
                    }
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            // When it can't be saved, the page says so and stays open, with the changes.
                            Saving.orSay(NOT_SAVED, { why ->
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    snackbar.showSnackbar(why)
                                }
                            }) { CustomThemes.save(context, name, draft.toMap()) } ?: return@Button
                            // If the theme was renamed, delete the old file and use the new name.
                            if (editing != null && editing != name) CustomThemes.delete(
                                context,
                                editing
                            )
                            vm.setConfig(Keys.THEME, name)
                            close()
                        },
                        enabled = nameError == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Save and apply") }
                }
            },
        ) { padding ->
            val preview = @Composable {
                DraftPreview(
                    draft,
                    light,
                    jumps,
                    Modifier
                        .padding(vertical = 8.dp)
                        .fillMaxWidth()
                )
            }
            // Every theme has a dark and a light version. The phone's dark mode setting picks which one shows.
            val version = @Composable {
                ConnectedChoices(
                    listOf("Dark", "Light"),
                    if (light) "Light" else "Dark",
                    tagPrefix = "version "
                ) {
                    if (light != (it == "Light")) jumps++
                    light = it == "Light"
                }
            }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // The preview stays over the list while that leaves the list enough room. On a phone turned sideways, with
                // the largest text or over the keyboard it doesn't: then it scrolls with the list.
                val fixed = maxHeight - previewRoom() >= LIST_ROOM
                Column(Modifier.fillMaxSize()) {
                    if (fixed) {
                        Box(Modifier.padding(horizontal = 16.dp)) { preview() }
                        Box(Modifier.padding(horizontal = 16.dp)) { version() }
                    }
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                    ) {
                        if (!fixed) {
                            item(key = "preview") { preview() }
                            item(key = "version") { version() }
                        }
                        item(key = "name") {
                            TextField(
                                shape = TextFieldDefaults.roundedShape,
                                colors = fieldColors(),
                                value = name,
                                onValueChange = { name = it.lowercase().replace(' ', '-') },
                                label = { Text("Name") },
                                singleLine = true,
                                isError = nameError != null,
                                supportingText = { Text(nameError ?: "Command: theme $name") },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.noAutofill()
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .testTag("theme-name"),
                            )
                        }
                        item(key = "start") {
                            GroupHeader("Start from")
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (Keys.BUILT_IN_THEMES + CustomThemes.names.filter { it != editing }).forEach { other ->
                                    val p = Palettes.named(other, dark = !light)
                                    // Copies both versions, because a theme's dark and light colors belong together.
                                    FilledTonalButton(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = {
                                            jumps++
                                            draft.putAll(Palettes.themeColors(other))
                                        },
                                    ) {
                                        Box(
                                            Modifier
                                                .size(16.dp)
                                                .background(p.prompt, CircleShape)
                                                .border(3.dp, p.bg, CircleShape)
                                        )
                                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(ChoiceLabels.theme(other))
                                    }
                                }
                            }
                        }
                        item(key = "h:colors") { GroupHeader("Colors") }
                        items(CustomThemes.ROLES, key = { it }) { role ->
                            val (title, help) = ROLE_TEXT.getValue(role)
                            val color = draft.getValue(keyOf(role))
                            val index = CustomThemes.ROLES.indexOf(role)
                            Box(Modifier.rowGap()) {
                                SegmentedListItem(
                                    onClick = { picking = role },
                                    colors = segColors(),
                                    shapes = segShapes(index, CustomThemes.ROLES.size),
                                    leadingContent = { Swatch(Color(color), 36.dp, follow = picking == null) },
                                    supportingContent = { Text(help) },
                                    trailingContent = {
                                        Text(
                                            CustomThemes.hex(color),
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.onFirstLine(),
                                        )
                                    },
                                    modifier = Modifier.testTag("role $role"),
                                ) { Text(title) }
                            }
                        }
                        item(key = "end") { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }

        picking?.let { role ->
            val key = keyOf(role)
            // Swatches make colors easy to match. First the same role in every built-in theme (the
            // version being edited first), then the draft's other colors.
            val swatches = remember(key) {
                (Keys.BUILT_IN_THEMES.map {
                    Palettes.colorsOf(Palettes.named(it, dark = !light)).getValue(role)
                } +
                        Keys.BUILT_IN_THEMES.map {
                            Palettes.colorsOf(
                                Palettes.named(
                                    it,
                                    dark = light
                                )
                            ).getValue(role)
                        } + draft.values).distinct()
            }
            androidx.compose.runtime.key(key) {
                ColorSheet(
                    role,
                    draft.getValue(key),
                    swatches,
                    onChange = { draft[key] = it },
                    onDismiss = { picking = null })
            }
        }

        if (confirmDiscard) {
            ConfirmDialog(
                "Discard changes?",
                "The theme's changes are not saved.",
                "Discard",
                dismiss = "Keep editing",
                onDismiss = { confirmDiscard = false },
            ) {
                confirmDiscard = false
                close()
            }
        }

        if (confirmDelete && editing != null) {
            ConfirmDialog(
                "Delete $editing?",
                "If it is in use, Kolahal switches to the default theme, ${ChoiceLabels.theme(Keys.THEME.default)}.",
                "Delete",
                icon = R.drawable.ic_delete,
                onDismiss = { confirmDelete = false },
            ) {
                val inUse = vm.config[Keys.THEME] == editing
                CustomThemes.delete(context, editing)
                if (inUse) vm.resetConfig(Keys.THEME)
                close()
            }
        }
    }
}

/** The least room the list of colors needs under the preview: the name's field and two rows. */
private val LIST_ROOM = 160.dp

/** About how tall the preview is with the Dark and Light buttons: ten lines of its text, its gaps and the buttons. */
@Composable
private fun previewRoom(): Dp = lineRoom(PREVIEW_LINE) * 10 + 142.dp

/** A line of the preview, but for its font. */
private val PREVIEW_LINE = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)

/**
 * A [ThemePreview] of the dark or [light] version of [draft]. It reads the draft in its own scope,
 * so each step of a color slider redraws only the preview, not the whole page.
 */
@Composable
private fun DraftPreview(draft: Map<String, Int>, light: Boolean, jumps: Int, modifier: Modifier) {
    // A new [jumps] cross-fades from the colors before to the new ones. In between, each change shows at once.
    Crossfade(jumps, modifier, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "preview") { shown ->
        val now = Palettes.fromColors(if (light) CustomThemes.light(draft) ?: draft else draft)
        // The preview going out keeps the colors it had.
        val kept = remember { arrayOf(now) }
        if (shown == jumps) kept[0] = now
        ThemePreview(kept[0], Modifier.fillMaxWidth())
    }
}

/** Returns "my-theme", or "my-theme-2", "my-theme-3" and so on if the name is taken. */
private fun newName(): String =
    generateSequence(1) { it + 1 }.map { if (it == 1) "my-theme" else "my-theme-$it" }
        .first { CustomThemes.colors(it) == null }

/** A round swatch of [color]. With [follow], a new color comes over the theme's effects motion. */
@Composable
private fun Swatch(color: Color, size: androidx.compose.ui.unit.Dp, follow: Boolean = false) {
    val shown by animateColorAsState(
        color,
        if (follow) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(),
        label = "swatch",
    )
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(shown)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape),
    )
}

/**
 * A small home screen in the colors of [p]. It shows:
 * - the header line
 * - a command and its output
 * - every kind of log line
 * - chips
 * - the prompt
 */
@Composable
fun ThemePreview(p: Palette, modifier: Modifier = Modifier) {
    val mono = Term.fontFamily
    val line = PREVIEW_LINE.copy(fontFamily = mono)
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(p.bg)
            .border(1.dp, p.surface, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("theme-preview"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The header line: the time and date, then the battery at the end.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("9:41", style = line.copy(color = p.fg, fontWeight = FontWeight.Bold))
            Spacer(Modifier.width(8.dp))
            Text("Thu 22 Oct", style = line.copy(color = p.dim))
            Spacer(Modifier.weight(1f))
            BatteryGlyph(82, charging = false, color = p.fg, height = 12.dp)
            Spacer(Modifier.width(3.dp))
            Text("82%", style = line.copy(color = p.fg, fontWeight = FontWeight.Bold))
        }
        Row {
            Box(
                Modifier
                    .width(2.dp)
                    .height(34.dp)
                    .background(p.prompt)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Row {
                    Text("$ ", style = line.copy(color = p.prompt, fontWeight = FontWeight.Bold))
                    Text(
                        "= 5 km in mi",
                        style = line.copy(color = p.fg, fontWeight = FontWeight.Bold)
                    )
                }
                Text("5 km = 3.1069 mi", style = line.copy(color = p.fg))
            }
        }
        Text(
            "Show HN: a touch optimized terminal style launcher · Hacker News",
            style = line.copy(color = p.link),
            maxLines = 1
        )
        Text("weather · Tokyo 27°C", style = line.copy(color = p.script))
        Text("3 feeds refreshed", style = line.copy(color = p.info))
        Text("Command not found: fo", style = line.copy(color = p.error))
        Text("'help' lists the commands", style = line.copy(color = p.dim))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "Maps" to p.personal,
                "W Gmail" to p.work,
                "S Bank" to p.private
            ).forEach { (label, color) ->
                Text(
                    label,
                    style = line.copy(color = color),
                    modifier = Modifier
                        .background(p.surface, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$ ",
                style = line.copy(color = p.prompt, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            )
            Text("ma", style = line.copy(color = p.fg, fontSize = 14.sp))
            Box(
                Modifier
                    .width(2.dp)
                    .height(16.dp)
                    .background(p.prompt)
            )
        }
    }
}

/**
 * Picks [color] for [role] with hue, saturation and lightness sliders, a hex code, or a swatch.
 * Each change is sent at once ([onChange]). The sheet does not dim the screen, so the preview above shows the change.
 */
@Composable
private fun ColorSheet(
    role: String,
    color: Int,
    swatches: List<Int>,
    onChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val start = remember(role) { FloatArray(3).also { ColorUtils.colorToHSL(color, it) } }
    var h by remember(role) { mutableFloatStateOf(start[0]) }
    var s by remember(role) { mutableFloatStateOf(start[1]) }
    var l by remember(role) { mutableFloatStateOf(start[2]) }
    var hex by remember(role) { mutableStateOf(CustomThemes.hex(color)) }
    fun fromSliders() {
        val c = ColorUtils.HSLToColor(floatArrayOf(h, s, l))
        hex = CustomThemes.hex(c)
        onChange(c)
    }

    fun take(c: Int, typed: Boolean = false) {
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(c, it) }
        h = hsl[0]; s = hsl[1]; l = hsl[2]
        if (!typed) hex = CustomThemes.hex(c)
        onChange(c)
    }
    val (title, help) = ROLE_TEXT.getValue(role)

    GuiSheet(onDismiss, scroll = true, scrimColor = Color.Transparent) { sheet ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Swatch(Color(color), 40.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                SheetTitle(title)
                Text(
                    help,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GradientSlider(
            "Hue",
            h,
            "${h.roundToInt()}°",
            0f..360f,
            Brush.horizontalGradient((0..6).map { Color.hsl(it * 60f, 1f, 0.5f) })
        ) { h = it; fromSliders() }
        GradientSlider(
            "Saturation",
            s,
            "${(s * 100).roundToInt()}%",
            0f..1f,
            Brush.horizontalGradient(listOf(Color.hsl(h, 0f, l), Color.hsl(h, 1f, l)))
        ) { s = it; fromSliders() }
        GradientSlider(
            "Lightness",
            l,
            "${(l * 100).roundToInt()}%",
            0f..1f,
            Brush.horizontalGradient(listOf(Color.Black, Color.hsl(h, s, 0.5f), Color.White))
        ) { l = it; fromSliders() }
        TextField(
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors(),
            value = hex,
            onValueChange = { typed ->
                hex = typed; CustomThemes.parseHex(typed)?.let { take(it, typed = true) }
            },
            label = { Text("Hex") },
            singleLine = true,
            isError = CustomThemes.parseHex(hex) == null,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.noAutofill()
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Each swatch shows 32 dp but takes touches on 48 dp ([touchArea]); a screen reader reads its hex.
            swatches.forEach { c ->
                Box(
                    Modifier
                        .touchArea(32.dp)
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Use this color", role = Role.Button) { take(c) }
                        .semantics { contentDescription = CustomThemes.hex(c) },
                    contentAlignment = Alignment.Center,
                ) { Swatch(Color(c), 32.dp) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = { sheet.close() },
            modifier = Modifier.align(Alignment.End)
        ) { Text("Done") }
    }
}

/** A labeled slider drawn over [brush], so the track shows the effect of moving it. A screen reader hears [words] as its value. */
@Composable
private fun GradientSlider(
    label: String,
    value: Float,
    words: String,
    range: ClosedFloatingPointRange<Float>,
    brush: Brush,
    onChange: (Float) -> Unit
) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.saidBySlider(),
    )
    val state = remember(label) { SliderState(value, 0, range) }
    state.value = value
    Slider(
        state = state,
        onValueChange = onChange,
        modifier = Modifier.saysValue(label, words),
        track = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(brush)
            )
        },
    )
}

/** What the theme builder needs to know about its draft, kept apart for tests. */
internal object ThemeDraft {
    /** Whether the [colors] or the [name] differ from where they started ([startColors], [startName]). */
    fun changed(
        startColors: Map<String, Int>,
        colors: Map<String, Int>,
        startName: String,
        name: String
    ): Boolean =
        name != startName || colors.toMap() != startColors
}
