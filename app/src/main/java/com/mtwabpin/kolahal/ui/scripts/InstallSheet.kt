// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.script.InstallConsent
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.InstallAsks
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.theme.GuiTheme

/** The sheet's tag, and its buttons': tests find them by these. */
internal const val INSTALL_SHEET_TAG = "install-sheet"
internal const val INSTALL_CANCEL_TAG = "install-sheet-cancel"
internal const val INSTALL_AGREE_TAG = "install-sheet-agree"

/** Up to this font size the sheet's two buttons are side by side. Above it, one over the other, as "Allow and install" would wrap. */
private const val SIDE_BY_SIDE_UP_TO = 1f

/** Shows the question before a shared plugin is installed when something asks it ([InstallAsks]), in both styles. */
@Composable
internal fun InstallAskHost() {
    val ask by InstallAsks.ask.collectAsStateWithLifecycle()
    val shown = ask ?: return
    key(shown) {
        GuiTheme {
            InstallSheet(
                shown.consent,
                onCancel = { InstallAsks.answer(shown, agreed = false) },
                onAgree = { InstallAsks.answer(shown, agreed = true) },
            )
        }
    }
}

/**
 * What [consent] asks, before the plugin is installed: the source when a person added it, each thing it uses in the words of
 * its access switch, the internet together with private data ([PrivateOnlineWarning]), and About this service whole, as its
 * own page has it ([ServiceNoticeText]). Its buttons stay at the bottom while the text scrolls. Back, a drag down and Cancel
 * are [onCancel].
 */
@Composable
private fun InstallSheet(consent: InstallConsent, onCancel: () -> Unit, onAgree: () -> Unit) {
    val e = consent.entry
    val type = MaterialTheme.typography
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    GuiSheet(
        onCancel,
        scroll = true,
        foot = { sheet ->
            InstallButtons(consent.confirm, onCancel = { sheet.close() }, onAgree = { sheet.slideDown(onAgree) })
        },
    ) {
        Column(Modifier.testTag(INSTALL_SHEET_TAG), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                SheetTitle("Install ${e.title}?")
                Text(
                    sharedFacts(e),
                    style = type.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = quiet,
                )
            }
            consent.source?.let {
                Text("From $it, a source you added. Kolahal doesn't check plugins from it.", style = type.bodyMedium)
            }
            ConsentDetails(consent)
        }
    }
}

/** The buttons at the bottom of a sheet that asks before an install: Cancel, and [confirm]. */
@Composable
internal fun InstallButtons(confirm: String, enabled: Boolean = true, onCancel: () -> Unit, onAgree: () -> Unit) {
    val cancel: @Composable (Modifier) -> Unit = { m ->
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = onCancel,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = m
                .heightIn(min = 48.dp)
                .testTag(INSTALL_CANCEL_TAG),
        ) { Text("Cancel", textAlign = TextAlign.Center) }
    }
    val agree: @Composable (Modifier) -> Unit = { m ->
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = onAgree,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = m
                .heightIn(min = 48.dp)
                .testTag(INSTALL_AGREE_TAG),
        ) { Text(confirm, textAlign = TextAlign.Center) }
    }
    if (LocalDensity.current.fontScale <= SIDE_BY_SIDE_UP_TO) Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cancel(Modifier.weight(1f))
        agree(Modifier.weight(1f))
    } else Column {
        agree(Modifier.fillMaxWidth())
        cancel(Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

/**
 * What the plugin of [consent] may do, on the sheet before it is installed, alone or with its starter set ([SetSheet]): each
 * thing it uses, its keys, the internet together with private data, and About this service.
 */
@Composable
internal fun ConsentDetails(consent: InstallConsent) {
    val type = MaterialTheme.typography
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (consent.uses.isEmpty()) Text("It uses nothing private.", style = type.bodyMedium)
        else {
            Text("It requests:", style = type.titleSmall, modifier = Modifier.semantics { heading() })
            for (item in consent.uses) Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(ScriptAccess.label(item), style = type.bodyLarge)
                Text(accessHelp(item, ScriptAccess.internetHelp(consent.code)), style = type.bodyMedium, color = quiet)
            }
        }
        if (ScriptMeta.shares(consent.code).isNotEmpty()) Text(ScriptAccess.SHARE_HELP, style = type.bodyMedium)
        keysWords(consent.code)?.let { Text("Keys: $it", style = type.bodyMedium) }
        PrivateOnlineWarning(ScriptAccess.privateWithInternet(consent.uses))
        consent.notice?.let { notice ->
            Column(Modifier.padding(top = 4.dp)) {
                Text(ServiceNotice.TITLE, style = type.titleMedium, modifier = Modifier.semantics { heading() })
                Text(notice.subtitle, style = type.bodyMedium, color = quiet)
            }
            ServiceNoticeText(notice)
        }
    }
}

/** The words under the access [item]: [internet] for the internet, with the sites it goes to; for its files, that it needs a folder. */
internal fun accessHelp(item: String, internet: String?): String = when (item) {
    PluginFolders.USES -> FOLDER_NEEDED
    ScriptAccess.INTERNET -> internet ?: ScriptAccess.help(item)
    else -> ScriptAccess.help(item)
}

/** The keys a plugin with [code] needs, each with where it is sent. Null for none. */
internal fun keysWords(code: String): String? = ScriptMeta.secrets(code).takeIf { it.isNotEmpty() }
    ?.joinToString(", ") { "${it.name} (you set it; sent only to ${it.hosts.joinToString()})" }
