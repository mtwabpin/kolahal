// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.SwitchRow

/** The folder a plugin has for its files ([PluginFolders]). [name] is null when it can't be opened any more. */
internal data class PluginFolder(val name: String?)

/** The folders of the plugins with these [ids], by id. A plugin that has none isn't in it. It asks Android, so off the main thread. */
internal fun readFolders(context: Context, ids: List<Long>): Map<Long, PluginFolder> =
    ids.filter { PluginFolders.of(context, it) != null }
        .associateWith { PluginFolder(PluginFolders.name(context, it)) }

/**
 * Whether the switch of [item] shows on for the plugin [id]: it is allowed, and for its files it has a
 * folder too. Allowed without one (after a restore), it can't save anything, so the switch is off and
 * turning it on asks for the folder. [folders] is null until they are read.
 */
internal fun accessOn(item: String, grants: ScriptAccess.Grants, id: Long, folders: Map<Long, PluginFolder>?): Boolean =
    grants.allows(item) && (item != PluginFolders.USES || folders == null || id in folders)

internal const val FOLDER_LOST = PluginFolders.LOST
internal const val PICK_FOLDER = "Pick a folder"
internal const val CHANGE_FOLDER = "Change folder"

/** Under the folder's name: what turning the switch off does to the files. */
internal const val FILES_STAY = "Turning this off keeps the files in it"

/** The line of its files in the question before a plugin is switched on ([AccessDialog]), where the switch starts off. */
internal const val FOLDER_NEEDED = "Needs a folder you pick; it saves, reads and deletes files there"

/** The test tag of the button under the switch. */
internal const val FOLDER_BUTTON_TAG = "plugin-folder"

/**
 * The switch of a plugin's folder on its sheet.
 * - Off: what the access is for, as every switch says. Turning it on without a folder opens Android's
 *   folder picker ([com.mtwabpin.kolahal.terminal.ScriptActions.setScriptAccess]).
 * - On: the folder's name, and Change folder on a row of its own.
 * - On, with a folder that can't be opened any more: it says so in the error color, and the button is Pick a folder.
 */
@Composable
internal fun PluginFolderRow(on: Boolean, folder: PluginFolder?, onChange: (Boolean) -> Unit, onPick: () -> Unit) {
    val label = ScriptAccess.label(PluginFolders.USES)
    if (!on || folder == null) {
        SwitchRow(label, ScriptAccess.help(PluginFolders.USES), on) { onChange(it) }
        return
    }
    SwitchRow(label, on, onChange) {
        Column {
            if (folder.name == null) Text(FOLDER_LOST, color = MaterialTheme.colorScheme.error)
            else {
                Text(folder.name)
                Text(FILES_STAY)
            }
        }
    }
    OutlinedButton(
        onClick = onPick,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(FOLDER_BUTTON_TAG),
    ) { IconLabel(R.drawable.ic_folder, if (folder.name == null) PICK_FOLDER else CHANGE_FOLDER) }
}
