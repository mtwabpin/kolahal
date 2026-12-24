// LAST_UPDATED: [2026-12-24 Thu 16:56]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.PageIntro
import com.mtwabpin.kolahal.ui.RowEndIconButton
import com.mtwabpin.kolahal.ui.rowGap
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

// Settings → Lab → Folder access ([com.mtwabpin.kolahal.data.Lab.Feature.FOLDERS]). What it lists is in [FolderAccess].

/** The page id (in [com.mtwabpin.kolahal.terminal.TerminalViewModel.settingsCategory]) of Folder access. */
internal const val FOLDERS_PAGE = "lab-folders"

/**
 * The folders and then the files that Kolahal may open again ([grants], null while they are read), each with what
 * uses it and a button that asks, then takes the access away ([onRemove]).
 */
internal fun LazyListScope.folderAccessPage(grants: List<FolderAccess.Grant>?, onRemove: (FolderAccess.Grant) -> Unit) {
    if (grants == null) return
    if (grants.isEmpty()) {
        item(key = "folders:none") {
            EmptyPage(EmptyPicture.FOLDERS, "No folders or files", "The ones you let Kolahal open are listed here")
        }
        return
    }
    item(key = "folders:about") {
        PageIntro("You picked these, and Android lets Kolahal open them again without asking.")
    }
    group("Folders", grants.filter { it.folder }, onRemove)
    group("Files", grants.filter { !it.folder }, onRemove)
}

private fun LazyListScope.group(title: String, grants: List<FolderAccess.Grant>, onRemove: (FolderAccess.Grant) -> Unit) {
    if (grants.isEmpty()) return
    item(key = "h:folders:$title") { GroupHeader(title) }
    grants.forEachIndexed { i, grant ->
        item(key = "folders:${grant.uri}") { GrantRow(grant, i, grants.size) { onRemove(grant) } }
    }
}

@Composable
private fun GrantRow(grant: FolderAccess.Grant, index: Int, count: Int, onRemove: () -> Unit) {
    SegmentedListItem(
        modifier = Modifier.rowGap(),
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = {
            Column {
                FolderAccess.usedBy(grant.uses).forEach { Text(it) }
                if (grant.readOnly) Text("Read only")
                if (!grant.opens) Text("Can't be opened", color = MaterialTheme.colorScheme.error)
            }
        },
        trailingContent = { RowEndIconButton(R.drawable.ic_close, "Remove access to ${grant.name}", onClick = onRemove) },
    ) { Text(grant.name) }
}

/** Asks before the access to [grant] is taken away, with what that changes. */
@Composable
internal fun RemoveAccessDialog(grant: FolderAccess.Grant, onDismiss: () -> Unit, onConfirm: () -> Unit) = ConfirmDialog(
    title = "Remove access to ${grant.name}?",
    text = FolderAccess.consequences(grant),
    confirm = "Remove access",
    onDismiss = onDismiss,
    onConfirm = onConfirm,
)
