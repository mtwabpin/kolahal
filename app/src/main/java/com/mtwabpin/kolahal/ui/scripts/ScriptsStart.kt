package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.GroupHeader

/**
 * What the Scripts tab shows while there are no scripts: New script as one large button ([onNew]),
 * then the other ways to start ([others]) as a group of rows under "Or start from". The page hides
 * its Add script button meanwhile, as New script here is the same step.
 */
@Composable
internal fun ScriptsStart(onNew: () -> Unit, others: List<Action>) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        NewScriptButton(onNew)
        GroupHeader("Or start from")
        ActionGroup(others)
    }
}

/** New script, large: the accent's container, a cookie-shaped mark with +, the title and what it makes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewScriptButton(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
            .testTag("new-script"),
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(28.dp), tint = colors.onPrimary)
            }
            Column {
                Text("New script", style = MaterialTheme.typography.titleLargeEmphasized)
                Text("Lua or JavaScript, from a template", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
