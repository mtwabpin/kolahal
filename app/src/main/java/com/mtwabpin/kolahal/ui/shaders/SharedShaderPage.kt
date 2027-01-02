// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.editor.Syntax
import com.mtwabpin.kolahal.ui.resultOf
import com.mtwabpin.kolahal.ui.scripts.DownloadFailed
import com.mtwabpin.kolahal.ui.scripts.Fact
import com.mtwabpin.kolahal.ui.scripts.ReadOnlyCode
import com.mtwabpin.kolahal.ui.scripts.SharedButtons
import com.mtwabpin.kolahal.ui.scripts.SharedCode
import com.mtwabpin.kolahal.ui.scripts.SharedPageFrame
import com.mtwabpin.kolahal.ui.scripts.SharedState
import com.mtwabpin.kolahal.ui.scripts.addedSource
import com.mtwabpin.kolahal.ui.scripts.needsDownload

/**
 * One shared shader's page of the sheet of Get more: what it is, its code, and Install or Update. Installing doesn't turn
 * it on. Once it is installed, it offers Use, or Turn off while it is in use, and Uninstall ([onUninstall]). [place] is
 * where it is in the list ("3 of 40").
 */
@Composable
internal fun SharedShaderPage(
    actions: ShaderActions,
    e: SharedShader,
    state: SharedState?,
    place: String?,
    onUninstall: () -> Unit,
) {
    val files by Shaders.version.collectAsStateWithLifecycle()
    val settings by actions.settings.collectAsStateWithLifecycle()
    val problems by actions.problems.collectAsStateWithLifecycle()
    val getting by actions.getting.collectAsStateWithLifecycle()
    val on = remember(settings, files) { actions.inUse() } == e.name
    val problem = problems[e.name]
    var confirmReplace by remember(e.key) { mutableStateOf(false) }
    // Download the file and check it against the list, so the user can read it before installing.
    var tries by remember(e.key) { mutableIntStateOf(0) }
    val code by produceState<Result<String>?>(null, e.sha256, tries) {
        value = null
        value = resultOf { actions.sharedCode(e) }
    }
    // The file says more than an older list does.
    val meta = remember(code) { code?.getOrNull()?.let(ShaderMeta::parse) }
    val once = e.once || meta?.once != null
    val suits = meta?.suits ?: e.suits

    SharedPageFrame(
        e, e.title,
        file = listOfNotNull(
            "${e.name}.${ShaderCatalog.EXT}",
            e.version.ifBlank { null }?.let { "v$it" },
            e.author.ifBlank { null }?.let { "by $it" }).joinToString(" · "),
        about = e.desc,
        place = place,
        actions = {
            SharedButtons(
                state?.state,
                e.version,
                e.requires,
                taken = "${state?.taken ?: "The name ${e.name} is taken"}.",
                ready = code?.isSuccess == true,
                onInstall = { actions.install(e) },
                onUpdate = { actions.install(e) },
                onReplace = { confirmReplace = true },
                onUninstall = onUninstall,
                busy = e.key in getting,
                installed = {
                    if (on) OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.off() }) { Text("Turn off") }
                    else if (once) Text("A one-off: 'shader play ${e.name}' plays it", style = MaterialTheme.typography.bodyMedium)
                    else Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.use(e.name) },
                        enabled = Shaders.supported
                    ) { Text("Use") }
                },
            )
        },
    ) {
        if (needsDownload(state?.state)) code?.exceptionOrNull()?.let { failed -> DownloadFailed(failed) { tries++ } }
        val error = problem?.let { "Can't be used: $it" } ?: Shaders.NEEDS.takeIf { !Shaders.supported }
        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Fact("Moves", if (e.animated) "yes" else "no")
        if (ShaderPage.usesTilt(e, code?.getOrNull())) Fact(ShaderPage.USES_TILT, "yes")
        ShaderPage.worksWellOver(suits)?.let { Fact("Works well over", it) }
        meta?.ownParams?.takeIf { it.isNotEmpty() }?.let { params -> Fact("Adjustable", params.joinToString(", ") { it.title }) }
        if (e.license.isNotBlank()) Fact("License", e.license)
        if (e.tags.isNotEmpty()) Fact("Tags", e.tags.joinToString(", "))
        addedSource(e)?.let { Fact("From", "$it, a source you added") }

        Spacer(Modifier.height(16.dp))
        SharedCode(code) { ReadOnlyCode(it, Syntax.AGSL) }
    }

    if (confirmReplace) {
        ConfirmDialog(
            "Replace ${e.name}.${ShaderCatalog.EXT}?",
            "Your copy differs from the shared one. Its code is replaced and your changes are lost.",
            "Replace",
            onDismiss = { confirmReplace = false },
        ) { confirmReplace = false; actions.install(e, replace = true) }
    }
}
