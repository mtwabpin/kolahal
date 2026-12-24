// LAST_UPDATED: [2026-12-24 Thu 16:32]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.totp.TotpListStyle
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.saysSwitch
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/** The words of each list style on the settings page. */
internal fun styleLabel(style: TotpListStyle): String = when (style) {
    TotpListStyle.ROWS -> "Rows"
    TotpListStyle.CARDS -> "Cards"
}

/** The steps of an export, before the window asks for the unlock. */
private enum class ExportStep { CHOOSE, ENCRYPTED, PLAIN }

/**
 * The 2FA screen's own settings, a page of its window behind the same unlock. It is in none of
 * Kolahal's settings, `set`, Settings search, scripts or backups: it changes only the 2FA store's
 * settings ([com.mtwabpin.kolahal.totp.TotpSettings]) and its accounts.
 * - Style: Rows or Cards, one tap; under it, Hide codes until tapped, a switch.
 * - Import from Aegis, and Export (encrypted or plain, both in Aegis's format).
 * - Start over, after asking.
 * - The beta note at the foot.
 * Back returns to the list ([onBack]).
 */
@Composable
internal fun TotpSettingsPage(
    style: TotpListStyle,
    hideCodes: Boolean,
    actions: TotpActions,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    var export by remember { mutableStateOf<ExportStep?>(null) }
    var startOver by remember { mutableStateOf(false) }
    CommandScreen(
        title = { Text("2FA settings") },
        onBack = onBack,
        snackbar = snackbar,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(start = 16.dp, end = 16.dp, top = LIST_TOP, bottom = 24.dp)
                .testTag("totp-settings"),
        ) {
            GroupHeader("Style", first = true)
            ConnectedChoices(
                choices = TotpListStyle.entries.map { it.key },
                selected = style.key,
                tagPrefix = "totp-style-",
                label = { styleLabel(TotpListStyle.of(it)) },
            ) { actions.setStyle(TotpListStyle.of(it)) }
            Spacer(Modifier.height(8.dp))
            // As Settings draws a switch: the list row, with its own space at the sides.
            SegmentedListItem(
                colors = segColors(),
                checked = hideCodes,
                onCheckedChange = actions::setHideCodes,
                shapes = segShapes(0, 1),
                supportingContent = { Text("A tap shows the code until it changes, and copies it") },
                trailingContent = { Switch(checked = hideCodes, onCheckedChange = null) },
                modifier = Modifier.saysSwitch().testTag("totp-hide"),
            ) { Text("Hide codes until tapped") }

            GroupHeader("Import and export")
            ActionGroup(
                listOf(
                    Action(R.drawable.ic_download, "Import from Aegis", "Add the accounts in an Aegis export file") {
                        actions.importAegis()
                    },
                    Action(R.drawable.ic_upload, "Export", "Save every account to a file in Aegis's format") {
                        export = ExportStep.CHOOSE
                    },
                ),
            )

            GroupHeader("Start over")
            ActionGroup(
                listOf(
                    Action(R.drawable.ic_delete, "Start over", "Delete every 2FA account on this phone") { startOver = true },
                ),
            )

            PageHint(
                "2FA codes are in beta. Keep each site's recovery codes and an export somewhere safe: " +
                    "the codes here are in no backup, and are lost with Kolahal's data or the phone's screen lock.",
                top = 24.dp,
            )
        }
    }
    when (export) {
        // A choice slides the sheet down, then its dialog takes the sheet's place.
        ExportStep.CHOOSE -> GuiSheet(onDismiss = { export = null }, scroll = true) { sheet ->
            SectionTitle("Export")
            ActionGroup(
                listOf(
                    Action(R.drawable.ic_lock, "Encrypted (Aegis format)", "Only the password you choose opens it") {
                        sheet.slideDown { export = ExportStep.ENCRYPTED }
                    },
                    Action(R.drawable.ic_lock_open, "Plain (Aegis format)", "Anyone with the file can read it") {
                        sheet.slideDown { export = ExportStep.PLAIN }
                    },
                ),
            )
        }
        ExportStep.ENCRYPTED -> ExportPasswordDialog(onDismiss = { export = null }) { password ->
            export = null
            actions.export(password)
        }
        ExportStep.PLAIN -> PlainExportDialog(onDismiss = { export = null }) {
            export = null
            actions.export(null)
        }
        null -> Unit
    }
    if (startOver) StartOverDialog(onDismiss = { startOver = false }) {
        startOver = false
        actions.startOver()
    }
}
