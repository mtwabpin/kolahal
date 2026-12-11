// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.AliasEditing
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.commands.Aliases
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/** The code font, for names and expansions. */
private val Mono = TextStyle(fontFamily = FontFamily.Monospace)

/**
 * `gui alias`: your aliases, A–Z, to add and edit, by the rules of the `alias` command.
 * - Each row: the name and what it stands for, in the code font (quoted when it starts or ends with a
 *   space), and the Eager switch. A tap on the row edits it, and its box has Remove, with Undo.
 * - Add alias, at the bottom, opens the same box as Edit ([AliasDialog]).
 */
@Composable
internal fun AliasesScreen(vm: TerminalViewModel) {
    // On the pages' window's first page, Back is Android's: it closes the window (LocalFirstPage).
    BackHandler(enabled = !LocalFirstPage.current) { vm.closeScreen() }
    val editing = vm.aliasEditing
    val version by vm.appPrefsVersion.collectAsStateWithLifecycle()
    val rows = remember(version) { editing.rows() }
    // The alias being edited, by name; "" for a new one; null while the box is closed.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val undo = undoMessage(rememberCoroutineScope(), snackbar)
    GuiTheme {
        GuiListPage(
            title = { Text("Aliases") },
            subtitle = null,
            onBack = vm::closeScreen,
            snackbar = snackbar,
            floatingActionButton = {
                SmallExtendedFloatingActionButton(
                    onClick = { open = "" },
                    icon = { Icon(painterResource(R.drawable.ic_add), "Add alias") },
                    text = { Text("Add alias") },
                    modifier = Modifier.testTag("alias-add"),
                )
            },
        ) {
            if (rows.isEmpty()) animatedItem(key = "empty") {
                EmptyNote(
                    "An alias is a short name for a command you type often. With m for open maps, " +
                            "typing m and a space at the start of the line gives open maps.",
                )
            }
            animatedItemsIndexed(rows, key = { _, r -> r.name }) { i, row ->
                AliasRow(
                    row, i, rows.size,
                    onEdit = { open = row.name },
                    onEager = { editing.setEager(row, it) },
                )
            }
            animatedItem(key = "about") {
                PageHint(
                    "The switch makes an alias eager: it becomes what it stands for as soon as its name is typed at the start of the " +
                            "line, so nothing else starting with that name can be typed. Tap an alias to edit or remove it. Terminal: alias · " +
                            "alias <name> = <command> [--eager] · unalias <name>",
                )
            }
        }
        open?.let { name ->
            AliasDialog(
                editing,
                rows.firstOrNull { it.name == name },
                onDismiss = { open = null },
                onRemove = rows.firstOrNull { it.name == name }?.let { row ->
                    {
                        editing.remove(row)
                        open = null
                        undo("Removed ${row.name}") { editing.restore(row) }
                    }
                },
                onSave = { define ->
                    editing.save(define, name.ifEmpty { null })
                    open = null
                },
            )
        }
    }
}

/** One alias: the name over what it stands for, the Eager switch and Remove. A tap edits it. */
@Composable
private fun AliasRow(
    row: AliasEditing.Row,
    index: Int,
    count: Int,
    onEdit: () -> Unit,
    onEager: (Boolean) -> Unit,
) {
    SegmentedListItem(
        onClick = onEdit,
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = {
            // An eager alias's closing RET shows as the Enter key, as keyboards draw it: it presses Enter.
            val (text, enter) = if (row.eager) Aliases.typed(row.expansion) else row.expansion to false
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Aliases.quotedIfSpaced(text),
                    style = MaterialTheme.typography.bodyMedium.merge(Mono),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (enter) Icon(
                    painterResource(R.drawable.ic_keyboard_return),
                    contentDescription = "then Enter",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp)
                        .testTag("alias-enter-${row.name}"),
                )
            }
        },
        // The switch alone, as a setting's row has it; Remove is in the box a tap opens.
        trailingContent = {
            Switch(
                checked = row.eager,
                onCheckedChange = onEager,
                modifier = Modifier
                    .semantics { contentDescription = "Eager" }
                    .testTag("alias-eager-${row.name}"),
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("alias-${row.name}"),
    ) { Text(row.name, style = MaterialTheme.typography.bodyLarge.merge(Mono)) }
}

/**
 * Add alias, or Edit alias for [row]: the name, the expansion and the Eager switch. Save is
 * there once the alias would be accepted by `alias` ([AliasEditing.check]); otherwise the field
 * says why. The expansion is kept exactly as typed, spaces too.
 */
@Composable
private fun AliasDialog(
    editing: AliasEditing,
    row: AliasEditing.Row?,
    onDismiss: () -> Unit,
    onSave: (Aliases.Request.Define) -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(row?.name.orEmpty()) }
    var expansion by rememberSaveable { mutableStateOf(row?.expansion.orEmpty()) }
    var eager by rememberSaveable { mutableStateOf(row?.eager ?: false) }
    val request = remember(name, expansion, eager) { editing.check(name, expansion, eager, row?.name) }
    val define = request as? Aliases.Request.Define
    // Nothing typed yet isn't a mistake; a name taken by another alias is said, not refused, as `alias` does.
    val problem = editing.problem(request).takeIf { name.isNotBlank() && (expansion.isNotEmpty() || request !is Aliases.Request.Usage) }
    val replaces = define != null && define.name != row?.name && editing.exists(define.name)
    // A loop or a misspelt --eager is the expansion's mistake: it shows under that field.
    val inExpansion = request is Aliases.Request.Loop || request is Aliases.Request.UnknownOption

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_shortcut), null) },
        title = { DialogBars(); Text(if (row == null) "Add alias" else "Edit alias") },
        text = {
            Column {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("m", style = Mono) },
                    textStyle = MaterialTheme.typography.bodyLarge.merge(Mono),
                    singleLine = true,
                    isError = problem != null && !inExpansion,
                    supportingText = {
                        Text(
                            when {
                                problem != null && !inExpansion -> problem
                                replaces -> "Replaces your alias ${define?.name}"
                                else -> "Typed at the start of the line"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.noAutofill()
                        .fillMaxWidth()
                        .testTag("alias-name"),
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = expansion,
                    onValueChange = { expansion = it },
                    label = { Text("Expansion") },
                    placeholder = { Text("open maps", style = Mono) },
                    textStyle = MaterialTheme.typography.bodyLarge.merge(Mono),
                    singleLine = true,
                    isError = problem != null && inExpansion,
                    supportingText = {
                        Text(
                            when {
                                problem != null && inExpansion -> problem
                                eager -> "A trailing space stays. End with RET to press Enter as well"
                                else -> "A trailing space stays"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.noAutofill()
                        .fillMaxWidth()
                        .testTag("alias-expansion"),
                )
                Spacer(Modifier.height(8.dp))
                // A box like the fields', its text 16 dp in as theirs is; a tap anywhere on it switches.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(TextFieldDefaults.roundedShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .toggleable(value = eager, role = Role.Switch, onValueChange = { eager = it })
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("alias-dialog-eager"),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Eager", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Expands as soon as the name is typed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = eager, onCheckedChange = null)
                }
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = define != null,
                onClick = { define?.let(onSave) },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                // Editing one: Remove, in red, beside Cancel. Undo brings it back.
                if (onRemove != null) TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("alias-remove"),
                ) { Text("Remove") }
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onDismiss,
                ) { Text("Cancel") }
            }
        },
    )
}
