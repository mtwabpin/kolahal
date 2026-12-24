// LAST_UPDATED: [2026-12-24 Thu 16:23]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.InstallConsent
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.SetPlan
import com.mtwabpin.kolahal.script.StarterSet
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.shaders.SmallShaderPreview
import com.mtwabpin.kolahal.ui.withText
import com.mtwabpin.kolahal.ui.wordsAtStart

/** The tags of the row of sets, and of a set's sheet: tests find them by these. */
internal const val SET_SHELF_TAG = "starter-sets"
internal const val SET_SHEET_TAG = "starter-set-sheet"

/** The name of the sets, over their row and where the tour and the empty tabs lead to them. */
internal const val STARTER_SETS = "Starter sets"

/** The width of a set's picture: a phone's screen, small, of which three and a bit fit beside each other on a phone. */
private val PICTURE = 104.dp

/** "Shader and 3 plugins": what is in [set]. */
internal fun setCount(set: StarterSet): String = "Shader and ${ScriptSources.scriptCount(set.plugins.size)}"

/**
 * What a set's sheet says under a plugin or shader of it that doesn't come, as [state] says it stands on this phone. Null for one that
 * does. [requires] is its entry's.
 */
internal fun staysLabel(state: SharedState?, requires: String?): String? = when (state?.state) {
    ScriptCatalog.State.NOT_INSTALLED, null -> null
    ScriptCatalog.State.INSTALLED, ScriptCatalog.State.UPDATE_AVAILABLE, ScriptCatalog.State.MODIFIED -> "Installed already"
    ScriptCatalog.State.NAME_TAKEN ->
        if (state.takenBy != null) "Installed already, from ${state.takenBy}"
        else "Not installed: ${state.taken?.replaceFirstChar(Char::lowercase) ?: "its name is taken"}"

    ScriptCatalog.State.NEEDS_NEWER -> "Not installed: needs Kolahal $requires"
}

/**
 * What a set's sheet says under its shader: whether it comes, and whether it is on over home then. [stays] says why it doesn't come
 * ([staysLabel]); [inUse] is the shader set over home, or [ShaderCatalog.OFF]; [draws]: this phone can draw shaders.
 */
internal fun shaderLabel(plan: SetPlan, stays: String?, inUse: String, draws: Boolean): String = when {
    !draws -> "Not installed: ${Shaders.NEEDS.replaceFirstChar(Char::lowercase)}"
    plan.use -> listOfNotNull(stays, "Turned on over home").joinToString(". ")
    stays != null -> stays
    else -> "Not turned on, as $inUse is in use"
}

/** The starter sets, side by side, each a picture, its title and what is in it. A tap opens its sheet ([onOpen]). */
@Composable
internal fun SetShelf(vm: TerminalViewModel, sets: List<StarterSet>, onOpen: (StarterSet) -> Unit) {
    val width = PICTURE.withText()
    Column(Modifier.padding(bottom = 8.dp)) {
        GroupHeader(STARTER_SETS)
        LazyRow(
            Modifier.fillMaxWidth().testTag(SET_SHELF_TAG),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(sets, key = { it.key }) { set ->
                Surface(
                    onClick = { onOpen(set) },
                    modifier = Modifier.semantics { role = Role.Button },
                    shape = MaterialTheme.shapes.small,
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Column(Modifier.width(width)) {
                        SetPicture(vm, set, width)
                        Text(
                            set.title,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                        )
                        Text(
                            setCount(set),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Home with [set] on it, small: its own shader in the theme that is on, over the lines its list gives. The shader's file is
 * downloaded for it, and is here already when the set is installed. Until then, and where it can't be drawn, the lines are alone.
 */
@Composable
private fun SetPicture(vm: TerminalViewModel, set: StarterSet, width: Dp = PICTURE) {
    val code by produceState<String?>(null, set.shader.sha256) {
        if (Shaders.supported) value = runCatching { vm.shaderActions.sharedCode(set.shader) }.getOrNull()
    }
    SmallShaderPreview(
        set.shader.name,
        code,
        // The theme's page is the ground of Get more too, so an outline shows where the picture ends.
        Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
        width = width,
        lines = set.lines,
    )
}

/**
 * The sheet of [set]: what comes with it and what stays as it is ([plan]), with what each plugin may do under its name in the
 * words of the sheet before a single install ([ConsentDetails]). Its buttons stay at the bottom while the rest scrolls, and it
 * can be installed once everything is downloaded, so the sheet has said it all by then. [busy]: a part of it is being installed.
 */
@Composable
internal fun SetSheet(vm: TerminalViewModel, set: StarterSet, plan: SetPlan, states: Map<String, SharedState>, busy: Boolean, onDismiss: () -> Unit) {
    val type = MaterialTheme.typography
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val settings by vm.shaderActions.settings.collectAsStateWithLifecycle()
    val inUse = remember(settings) { vm.shaderActions.inUse() }
    var tries by remember { mutableIntStateOf(0) }
    val files by produceState<Result<Map<String, String>>?>(null, plan.items, tries) {
        value = null
        value = runCatching { vm.setActions.download(plan) }
    }
    val code = files?.getOrNull().orEmpty()
    val consents = remember(plan.plugins, code) {
        plan.plugins.mapNotNull { e -> code[e.name]?.let { e.name to InstallConsent.of(e, it) } }.toMap()
    }
    val asks = plan.plugins.any { e ->
        if (e.name in consents) consents[e.name].let { it != null && (it.uses.isNotEmpty() || it.notice != null) } else e.uses.isNotEmpty()
    }
    GuiSheet(
        onDismiss,
        scroll = true,
        foot = { sheet ->
            InstallButtons(
                if (asks) "Allow and install" else "Install",
                enabled = files?.isSuccess == true && consents.size == plan.plugins.size && !busy,
                onCancel = { sheet.close() },
                onAgree = { sheet.close { vm.setActions.install(set, plan) } },
            )
        },
    ) {
        Column(Modifier.testTag(SET_SHEET_TAG), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val words = @Composable { modifier: Modifier ->
                Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetTitle(set.title)
                    if (set.desc.isNotEmpty()) Text(set.desc, style = type.bodyMedium, color = quiet)
                }
            }
            // Large text needs the sheet's whole width: the words go under the picture.
            if (largeText()) {
                SetPicture(vm, set)
                words(Modifier)
            } else Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                SetPicture(vm, set)
                words(Modifier.weight(1f))
            }
            if (set.source != ScriptCatalog.SOURCE) Text(
                "From ${set.source}, a source you added. Kolahal doesn't check plugins from it.",
                style = type.bodyMedium,
            )
            files?.exceptionOrNull()?.let { failed ->
                Column {
                    Text(downloadFailed(failed), style = type.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.announced())
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { tries++ }, modifier = Modifier.wordsAtStart()) { Text("Try again") }
                }
            }
            SectionTitle("Shader")
            val shader = set.shader
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(shader.title, style = type.titleMedium)
                if (shader.desc.isNotEmpty()) Text(shader.desc, style = type.bodyMedium, color = quiet)
                Text(
                    shaderLabel(plan, staysLabel(states[shader.key], shader.requires), inUse, Shaders.supported),
                    style = type.bodyMedium,
                )
            }
            SectionTitle("Plugins")
            for (e in set.plugins) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A heading, as each plugin has its own "It requests:" under it.
                Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                    Text(e.title, style = type.titleMedium)
                    if (e.desc.isNotEmpty()) Text(e.desc, style = type.bodyMedium, color = quiet)
                    staysLabel(states[e.key], e.requires)?.let { Text(it, style = type.bodyMedium) }
                }
                if (e in plan.plugins) {
                    val consent = consents[e.name]
                    if (consent != null) ConsentDetails(consent)
                    else if (e.name in consents) Text("It uses nothing private.", style = type.bodyMedium)
                    else if (files == null) ListLoading()
                }
            }
            if (code.values.any { ScriptMeta.widget(it) != null }) Text(
                "Once they are installed, add their widgets in Arrange widgets.",
                style = type.bodyMedium,
                color = quiet,
            )
        }
    }
}

/**
 * Under the note of an empty Plugins or Shaders tab: a row that opens Get more, with the starter sets at its top ([onOpen]). It shows
 * when nothing is installed yet ([com.mtwabpin.kolahal.terminal.SetActions.leadsToSets]).
 */
@Composable
internal fun StarterSetsRow(onOpen: () -> Unit) = ActionGroup(
    listOf(Action(R.drawable.ic_download, STARTER_SETS, "A shader and a few plugins that go together, installed in one tap", chevron = true, onClick = onOpen))
)
