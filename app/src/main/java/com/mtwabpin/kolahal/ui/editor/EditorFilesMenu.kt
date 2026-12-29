// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogBody
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.GuiTheme

/**
 * The button at the end of the symbol bar for a plugin's [files]. With the main file alone it adds a file. Otherwise it opens a
 * menu: the files, the open one in the theme's accent and unsaved ones with a `*`, then Add file, Rename and Delete for
 * the module that is open, and Restore for each file that was deleted here. The first three are for modules only, so they
 * aren't there while a web file is open. Once the plugin itself is deleted ([gone]) it only
 * opens the files, to read and copy their text.
 */
@Composable
internal fun EditorFilesButton(
    files: EditorFiles,
    gone: Boolean,
    onOpen: (String?) -> Unit,
    onAdd: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRestore: (DeletedFile) -> Unit,
) {
    val restorable = files.restorable
    if (gone && files.names.isEmpty()) return
    if (files.names.isEmpty() && restorable.isEmpty()) return EditorIconButton(R.drawable.ic_note_add, "Add file", onClick = onAdd)
    var menu by remember { mutableStateOf(false) }
    Box {
        EditorIconButton(R.drawable.ic_file_copy, "Files") { menu = true }
        // The editor's own scheme sets only a few roles, so the menu has the GUI theme's, as the dialogs do.
        GuiTheme {
            MenuPopup(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.testTag("editor-files")) {
                val all = listOf(null) + files.names
                val forModules = if (files.openWeb != null) emptyList<FileAction>() else listOfNotNull(
                    if (files.modules.size >= PluginPack.MAX_MODULES) null else FileAction(R.drawable.ic_add, "Add file", onAdd),
                    files.open?.let { FileAction(R.drawable.ic_edit, "Rename ${files.label(it)}") { onRename(it) } },
                    files.open?.let { FileAction(R.drawable.ic_delete, "Delete ${files.label(it)}") { onDelete(it) } },
                )
                val actions = if (gone) emptyList() else forModules + restorable.map { FileAction(R.drawable.ic_undo, "Restore ${files.label(it.name)}") { onRestore(it) } }
                val groups = if (actions.isEmpty()) 1 else 2
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups)) {
                    all.forEachIndexed { i, file ->
                        SelectableDropdownMenuItem(
                            selected = file == files.open,
                            onClick = {
                                menu = false
                                onOpen(file)
                            },
                            text = {
                                Text(files.label(file) + if (files[file]?.dirty == true) " *" else "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            shapes = MenuDefaults.itemShape(i, all.size),
                            colors = MenuDefaults.selectableItemColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.inViewAtOpen(file == files.open).testTag("file ${files.label(file)}"),
                        )
                    }
                }
                if (actions.isNotEmpty()) {
                    Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, groups)) {
                        actions.forEachIndexed { i, action ->
                            DropdownMenuItem(
                                text = { Text(action.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(action.icon), null) },
                                shape = MenuDefaults.itemShape(i, actions.size).shape,
                                onClick = {
                                    menu = false
                                    action.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private class FileAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * Asks for a file's name, without its ending [ext], which the field shows after it. It starts as [name]. Under it is [hint], or why
 * the name can't be: [taken] says so of one that is in use. [confirm] is the button's word, and [onDone] gets the name.
 */
@Composable
internal fun FileNameDialog(
    title: String,
    confirm: String,
    ext: String,
    hint: String,
    taken: (String) -> String?,
    onDismiss: () -> Unit,
    name: String = "",
    onDone: (String) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val text = value.text
    val why = when {
        text.isEmpty() || text == name -> null
        !PluginPack.isModuleName(text) -> "$FILE_NAME_RULE, at most 40"
        else -> taken(text)
    }
    val ready = text.isNotEmpty() && text != name && why == null
    fun done() {
        if (ready) onDone(text)
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    GuiTheme {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { DialogBars(); Text(title) },
            text = {
                DialogBody {
                    TextField(
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors(),
                        value = value,
                        // A capital from the keyboard is the small letter: names have no others.
                        onValueChange = { value = it.copy(text = it.text.lowercase()) },
                        label = { Text("Name") },
                        suffix = { Text(".$ext") },
                        supportingText = { Text(why ?: hint) },
                        isError = why != null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            capitalization = KeyboardCapitalization.None,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { done() }),
                        modifier = Modifier.noAutofill().focusRequester(focus).testTag("file-name"),
                    )
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = ::done, enabled = ready) { Text(confirm) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            },
        )
    }
}

/** What a file's name can have, under the field for a new one. */
internal const val FILE_NAME_RULE = "Small letters, digits and -"
