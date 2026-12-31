// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.home.TtyParts
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.cutoutSafePadding
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.tty.TtyServiceSheet

/** The page's tag, and its buttons': tests find them by these. */
internal const val SERVICE_NOTICE_TAG = "service-notice"
internal const val SERVICE_CANCEL_TAG = "service-notice-cancel"
internal const val SERVICE_AGREE_TAG = "service-notice-agree"

/** Each line's icon, by what it is about. */
private fun icon(kind: ServiceNotice.Kind) = when (kind) {
    ServiceNotice.Kind.AI -> R.drawable.ic_star
    ServiceNotice.Kind.PEOPLE -> R.drawable.ic_forum
    ServiceNotice.Kind.NOT_MADE_BY -> R.drawable.ic_info
    ServiceNotice.Kind.SHOWS -> R.drawable.ic_help
    ServiceNotice.Kind.SENT -> R.drawable.ic_upload
}

/**
 * About this service, in the GUI style: a full page before a script's access ([ServiceNotice]).
 * Back at the top, the title and what the script uses, a line for each thing to know with its
 * icon, the service's terms as a box that opens them, and Cancel and I understand at the bottom,
 * within reach of a thumb. Back, and the system's Back, are [onCancel]. A screen reader reads it
 * top to bottom, the title as a heading.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ServiceNoticePage(notice: ServiceNotice, onCancel: () -> Unit, onAgree: () -> Unit) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        BackHandler(onBack = onCancel)
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        Surface(
            Modifier
                .fillMaxSize()
                .testTag(SERVICE_NOTICE_TAG),
            color = colors.surface,
        ) {
            Column(
                Modifier
                    .cutoutSafePadding()
                    .navigationBarsPadding()
            ) {
                Box(Modifier.padding(start = 4.dp, top = 4.dp)) { BackButton(onCancel) }
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Surface(
                        Modifier.size(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.secondaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_public), null, tint = colors.onSecondaryContainer)
                        }
                    }
                    Column {
                        Text(
                            ServiceNotice.TITLE,
                            style = type.headlineMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(notice.subtitle, style = type.bodyLarge, color = colors.onSurfaceVariant)
                    }
                    ServiceNoticeText(notice)
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(SERVICE_CANCEL_TAG),
                    ) { Text(ServiceNotice.CANCEL) }
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onAgree,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(SERVICE_AGREE_TAG),
                    ) { Text(ServiceNotice.AGREE) }
                }
            }
        }
    }
}

/**
 * What About this service says under its title: a line for each thing to know with its icon, and the service's terms as a
 * box that opens them. The page has it, and so has the sheet before an install ([InstallSheet]).
 */
@Composable
internal fun ServiceNoticeText(notice: ServiceNotice) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        notice.lines.forEach { line ->
            // One row is read as one: the icon says nothing the text doesn't.
            Row(
                Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    Modifier.size(32.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.surfaceContainerHigh,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(icon(line.kind)), null, Modifier.size(18.dp), tint = colors.primary)
                    }
                }
                Text(line.text, style = type.bodyLarge, modifier = Modifier.weight(1f))
            }
        }
        notice.terms?.let { terms ->
            val uri = LocalUriHandler.current
            val quiet = rowWords().grey
            Surface(
                onClick = { runCatching { uri.openUri(terms) } },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerHigh,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(notice.termsLabel, style = type.titleSmall)
                        Text(notice.termsShown.orEmpty(), style = type.bodySmall, color = quiet)
                    }
                    Icon(painterResource(R.drawable.ic_open_in_new), null, tint = quiet)
                }
            }
        }
    }
}

/**
 * Shows About this service when something asks for it ([ServiceAsks]), over whatever screen is
 * open. Over home ([overHome]) with the long-press menu on the grid (`tty.menu`), it is the grid's
 * box ([TtyServiceSheet]), as the `script secret` box is; otherwise the GUI's page.
 */
@Composable
internal fun ServiceNoticeHost(vm: TerminalViewModel, overHome: Boolean) {
    val ask by ServiceAsks.ask.collectAsStateWithLifecycle()
    val shown = ask ?: return
    val configVersion by vm.config.version.collectAsStateWithLifecycle()
    val onGrid = overHome && remember(configVersion) { TtyParts.of { vm.config[it] }.menu }
    // A page of its own for each, so the next one starts at its top.
    key(shown) {
        if (onGrid) TtyServiceSheet(
            shown.notice,
            onCancel = { ServiceAsks.answer(shown, false) },
            onAgree = { ServiceAsks.answer(shown, true) },
        ) else GuiTheme {
            ServiceNoticePage(
                shown.notice,
                onCancel = { ServiceAsks.answer(shown, false) },
                onAgree = { ServiceAsks.answer(shown, true) },
            )
        }
    }
}
