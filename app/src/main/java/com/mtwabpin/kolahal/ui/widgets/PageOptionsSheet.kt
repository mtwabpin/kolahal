// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a page's options call the shader behind its cards. */
internal const val BACKGROUND = "Background"

/**
 * The options of the page at [index] of [pages], from the button with its name under the frame of
 * Arrange widgets: a bottom sheet that leaves the frame's top in view, with no shade over it.
 * - Name: plain short text; [WidgetPages.nameError] says why one can't be. An empty name gives the page
 *   its number again. Done, the keyboard's Done and closing the sheet keep a name that can be one
 *   ([onRename]).
 * - Background: None, then each shader that can be one ([PageBackgrounds.choices]), as small rounded
 *   previews in a row that scrolls sideways. A tap sets it at once ([onBackground]), so the frame shows
 *   it behind the cards; the one the page has has a ring in the accent. One choice for a screen reader.
 * - Home opens here: a switch, on when home opens on this page ([startsHere], widgets.start).
 *   [onStartHere] sets it to this page, or to the log. It needs the app selector ([canStart]): without
 *   it the switch is off and says so.
 * - Remove page, while there is another page ([onRemove]). A page with widgets ([count] of them) asks
 *   first: they move to page 1, or to page 2 when page 1 goes, as page 2 then becomes page 1.
 * Done and Remove page slide the sheet down first; the question comes in its place once it has gone.
 */
@Composable
internal fun PageOptionsSheet(
    pages: List<WidgetPage>,
    index: Int,
    count: Int,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onBackground: (String?) -> Unit,
    onRemove: () -> Unit,
    startsHere: Boolean = false,
    canStart: Boolean = true,
    onStartHere: (Boolean) -> Unit = {},
) {
    val title = WidgetPages.title(pages, index)
    val stored = pages.getOrNull(index)?.name.orEmpty()
    var name by rememberSaveable(index) { mutableStateOf(stored) }
    var confirm by rememberSaveable(index) { mutableStateOf(false) }
    val error = WidgetPages.nameError(pages, index, name)
    // The name, when it changed and can be one.
    val latest by rememberUpdatedState({ if (error == null && WidgetPages.clean(name) != stored) onRename(name) })
    val close = {
        latest()
        onDismiss()
    }
    if (confirm) {
        // Where its widgets go: page 1, or page 2 for page 1's, which then is page 1.
        val first = WidgetPages.title(pages, if (index == 0) 1 else 0)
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
    GuiSheet(
        onDismiss = close,
        scroll = true,
        scrimColor = Color.Transparent,
        foot = { sheet ->
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = error == null,
                onClick = { sheet.close() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(PAGE_OPTIONS_DONE_TAG),
            ) { Text("Done") }
        },
    ) { sheet ->
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            keyboardActions = KeyboardActions(onDone = {
                latest()
                defaultKeyboardAction(ImeAction.Done)
            }),
            modifier = Modifier.noAutofill()
                .fillMaxWidth()
                .padding(top = 16.dp)
                .testTag("page-name"),
        )
        Text(
            BACKGROUND,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 16.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        BackgroundStrip(rememberPageBackground(pages.getOrNull(index)), onBackground)
        StartSwitch(startsHere && canStart, canStart, onStartHere)
        if (pages.size > 1) {
            Box(Modifier.padding(top = 8.dp)) {
                ErrorTextButton(onClick = { sheet.slideDown { if (count > 0) confirm = true else onRemove() } }) {
                    IconLabel(R.drawable.ic_delete, "Remove page")
                }
            }
        }
    }
}

/**
 * The page options' "Home opens here" row: a switch, [on] or off, the whole row a 48 dp target. Without
 * the app selector ([enabled] false) it is off and says what it needs.
 */
@Composable
private fun StartSwitch(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp)
            .testTag(PAGE_START_TAG),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Home opens here", style = MaterialTheme.typography.bodyLarge)
            Text(
                if (enabled) "Home and Back return to this page" else "Needs the app selector: Settings → App selector",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/** The tag of the page options' "Home opens here" switch. */
internal const val PAGE_START_TAG = "page-start"

/** The tag of the page options' Done. */
internal const val PAGE_OPTIONS_DONE_TAG = "page-options-done"

/**
 * The choice of a page's background, in a row that scrolls sideways: None, then each shader that can
 * be one, by its title ([PageBackgrounds.choices]), each a small rounded preview with its title under
 * it. [chosen] is the one the page has (null: None), with a ring in the accent. A tap picks one at once
 * ([onPick]). The shaders are read off the main thread, again when a file changes or one is turned off or on
 * again; until then the row has None only. A shader's preview is drawn still, only while it is in view. One turned
 * off after a crash ([ShaderSafety.keptFromPages]) isn't drawn: its preview says "Turned off".
 */
@Composable
private fun BackgroundStrip(chosen: String?, onPick: (String?) -> Unit) {
    val context = LocalContext.current.applicationContext
    val safety = remember(context) { ShaderSafety.get(context) }
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by safety.version.collectAsStateWithLifecycle()
    val choices by produceState(emptyList<PageBackgrounds.Choice>(), files, trips) {
        value = withContext(Dispatchers.IO) {
            val sources = Shaders.entries().mapNotNull { e -> Shaders.source(context, e.name)?.let { e.name to it } }
            PageBackgrounds.choices(sources) { name, code -> safety.keptFromPages(ShaderSafety.id(name, code)) }
        }
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .testTag("background-choices"),
    ) {
        item(key = "") { BackgroundChoice("None", null, chosen == null, "background-none") { onPick(null) } }
        items(choices, key = { it.name }) { c ->
            BackgroundChoice(c.title, c.name, c.name == chosen, "background-choice ${c.name}", c.off) { onPick(c.name) }
        }
    }
}

/**
 * One choice of [BackgroundStrip]: a small rounded preview of the shader [shader] over the theme's
 * color (only the color for None, [shader] null), and [label] under it. [selected]: a ring in the accent.
 * [off]: the shader was turned off after a crash; the preview is the color with "Turned off" on it. The preview is
 * drawn without the pages' crash guard, as the Shaders screen's are ([rememberPageShader]'s `marked`).
 */
@Composable
private fun BackgroundChoice(
    label: String, shader: String?, selected: Boolean, tag: String, off: Boolean = false, onClick: () -> Unit,
) {
    // Small corners, so they crop little of the shader: a page is nearly square at its corners.
    val shape = RoundedCornerShape(4.dp)
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
    ) {
        val look = rememberPageShader(shader, moves = false, marked = false)
        Box(
            Modifier
                .border(3.dp, ring, RoundedCornerShape(9.dp))
                .padding(5.dp)
                .size(width = 62.dp, height = 88.dp)
                .clip(shape)
                .background(Term.bg)
                .then(look?.look ?: Modifier)
                // The page the shader draws over, inside its layer and marked, as [PageGround] has it: without it
                // the layer is empty and a scene, which draws only over the bare page, shows nothing.
                .then(if (look != null) Modifier.page(marked = true) else Modifier)
        ) {
            if (off) Text(
                "Turned off",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 4.dp),
        )
    }
}
