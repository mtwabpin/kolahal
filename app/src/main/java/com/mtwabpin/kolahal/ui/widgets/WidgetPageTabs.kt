// LAST_UPDATED: [2026-12-09 Wed 15:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.tty.rememberShaderMeta
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The options of the page at [index] of [pages], from the button with its name in Arrange widgets: its name, its background
 * and its removal.
 * - The name is plain short text; [WidgetPages.nameError] says why one can't be. An empty name gives
 *   the page its number again. Save calls [onRename].
 * - Background: None, or a shader behind the page's cards ([com.mtwabpin.kolahal.widgets.WidgetPage.shader]),
 *   named by its title. None takes it away in one tap; the shader's button opens the list of shaders
 *   ([BackgroundDialog]), where a tap chooses. Either calls [onBackground] at once, as a choice in Settings
 *   does: Save and Cancel are the name's.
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
    onBackground: (String?) -> Unit = {},
) {
    val title = WidgetPages.title(pages, index)
    var name by rememberSaveable(index) { mutableStateOf(pages.getOrNull(index)?.name.orEmpty()) }
    var confirm by rememberSaveable(index) { mutableStateOf(false) }
    var choosing by rememberSaveable(index) { mutableStateOf(false) }
    // A shader whose file is gone shows as None, as the page draws nothing for it.
    val background = rememberPageBackground(pages.getOrNull(index))
    val backgroundTitle = rememberShaderMeta(background)?.title ?: background
    if (choosing) {
        BackgroundDialog(background, onDismiss = { choosing = false }) {
            choosing = false
            onBackground(it)
        }
        return
    }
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
                Text(
                    BACKGROUND,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                ConnectedChoices(
                    listOf(BACKGROUND_NONE, BACKGROUND_SHADER),
                    if (background == null) BACKGROUND_NONE else BACKGROUND_SHADER,
                    tagPrefix = "page-background ",
                    label = { if (it == BACKGROUND_NONE) "None" else backgroundTitle ?: "Shader…" },
                ) { picked -> if (picked == BACKGROUND_NONE) onBackground(null) else choosing = true }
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

/** What a page's options call the shader behind its cards ([PageDialog]). */
internal const val BACKGROUND = "Background"

/** The choices of Background in a page's options, as their test tags end: none, or a shader. */
private const val BACKGROUND_NONE = "none"
private const val BACKGROUND_SHADER = "shader"

/**
 * The choice of a page's background ([PageBackgrounds.choices]): None first, then each shader that can be
 * one, by its title. [chosen] is the one the page has, or null. A tap chooses at once and closes, as a
 * card's Scene does. The list is one choice for a screen reader ([selectableGroup]). The shaders are read
 * off the main thread, again when a file changes; until then the list has None only.
 */
@Composable
private fun BackgroundDialog(chosen: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current.applicationContext
    val files by Shaders.version.collectAsStateWithLifecycle()
    val choices by produceState(emptyList<PageBackgrounds.Choice>(), files) {
        value = withContext(Dispatchers.IO) {
            PageBackgrounds.choices(Shaders.entries().mapNotNull { e -> Shaders.source(context, e.name)?.let { e.name to it } })
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(BACKGROUND) },
        text = {
            LazyColumn(
                Modifier
                    .selectableGroup()
                    .testTag("background-choices")
            ) {
                item(key = "") { BackgroundRow("None", chosen == null, "background-none") { onPick(null) } }
                items(choices, key = { it.name }) { c ->
                    BackgroundRow(c.title, c.name == chosen, "background-choice ${c.name}") { onPick(c.name) }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** One row of [BackgroundDialog]: a radio button and [label], [selected] or not, tagged [tag]. */
@Composable
private fun BackgroundRow(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

