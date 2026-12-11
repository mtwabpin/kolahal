// LAST_UPDATED: [2026-12-11 Fri 16:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/** The group of the settings whose key has no prefix (no dot). */
private const val OTHER = "Other"

/**
 * The settings [keys] grouped by their key's prefix (`log`, `header`, ...), groups and keys sorted A–Z.
 * A key without a prefix is in [OTHER], last.
 */
internal fun configGroups(keys: List<ConfigKey<*>>): List<Pair<String, List<ConfigKey<*>>>> {
    val (plain, dotted) = keys.partition { '.' !in it.key }
    val groups = dotted.groupBy { it.key.substringBefore('.') }.toSortedMap().map { (prefix, each) -> prefix to each.sortedBy { it.key } }
    return if (plain.isEmpty()) groups else groups + (OTHER to plain.sortedBy { it.key })
}

/**
 * The settings of [keys] the page lists: with [changedOnly], only those in [changed]; with a [query],
 * only those Settings search finds ([matches]: the title, the key, the description). A blank query
 * finds every one.
 */
internal fun configShown(keys: List<ConfigKey<*>>, changed: Set<ConfigKey<*>>, query: String, changedOnly: Boolean): List<ConfigKey<*>> {
    val q = query.trim()
    return keys.filter { (!changedOnly || it in changed) && (q.isEmpty() || matches(it, q)) }
}

/** The top bar's subtitle: how many settings aren't at their default ([changed]), and whether only they show. */
internal fun changedSubtitle(changed: Int, changedOnly: Boolean): String = when {
    changed == 0 -> "None changed"
    changedOnly -> "Showing $changed changed"
    else -> "$changed changed"
}

/**
 * `gui config`, with home drawn underneath while the user drags a look slider, as in Settings
 * ([SettingsOverHome]). Home takes no touches.
 */
@Composable
internal fun ConfigOverHome(vm: TerminalViewModel) {
    Box(Modifier.fillMaxSize()) {
        HomeUnder(vm)
        ConfigScreen(vm)
    }
}

/**
 * `gui config`: every setting `config` lists, each with its controls ([SettingItem]), grouped by its
 * key's prefix. Also the settings that Settings leaves out ([Keys.CONFIG_ONLY]) or hides until
 * another setting or an access allows them.
 * - The top bar: Show changed only, which keeps only the settings that aren't at their default, and
 *   their count in the subtitle ([changedSubtitle]).
 * - The bar at the bottom: a search on the title, the key and the description.
 * - A setting that needs an access says which under its row ([NEEDS_ACCESS]).
 * - While home shows through (a look slider dragged), everything but that row fades out.
 */
@Composable
internal fun ConfigScreen(vm: TerminalViewModel) {
    // On the pages' window's first page, Back is Android's: it closes the window (LocalFirstPage).
    BackHandler(enabled = !LocalFirstPage.current) { vm.closeScreen() }
    val config = vm.config
    val version = config.version.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var changedOnly by rememberSaveable { mutableStateOf(false) }
    // As `config list`: a setting that does nothing in the home style isn't listed, nor lab.on while Lab is off.
    val v = version.value
    val all = remember(v) {
        val tty = HomeStyles.ttyNow(config)
        val lab = Lab.on(config)
        Keys.ALL.filter { HomeStyles.applies(it, tty) && Lab.shows(it, lab) }
    }
    val changed = remember(v, all) { all.filterNot(config::isDefault).toSet() }
    val q = query.trim()
    val groups = remember(all, changed, q, changedOnly) {
        configGroups(configShown(all, changed, q, changedOnly))
    }
    val snackbar = remember { SnackbarHostState() }
    val undo = undoMessage(rememberCoroutineScope(), snackbar)
    // While home shows through, everything but the slider being dragged fades out, as in Settings.
    val peek by vm.peek.collectAsStateWithLifecycle()
    // Read only at draw time, so each fade frame only redraws.
    val shown = animateFloatAsState(if (peek == null) 1f else 0f, tween(PEEK_FADE_MS), label = "peek")
    GuiTheme {
        GuiListPage(
            title = { Text("Config") },
            subtitle = { Text(changedSubtitle(changed.size, changedOnly)) },
            onBack = vm::closeScreen,
            snackbar = snackbar,
            barActions = {
                val label = if (changedOnly) "Show all" else "Show changed only"
                Labeled(label) {
                    IconToggleButton(
                        checked = changedOnly,
                        onCheckedChange = { changedOnly = it },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        modifier = Modifier.testTag("config-changed"),
                    ) { Icon(painterResource(R.drawable.ic_filter_list), contentDescription = label) }
                }
            },
            fade = { shown.value },
            bottomBar = {
                // With three-button navigation the page's color is behind the buttons, as under the Feeds chips.
                Surface(color = BottomAppBarDefaults.containerColor, modifier = Modifier.navigationBarScrim()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        SearchField(
                            query,
                            { query = it },
                            "Search settings",
                            Modifier
                                .weight(1f)
                                .testTag("config-search"),
                            clear = "Clear search",
                        )
                    }
                }
            },
        ) {
            if (groups.isEmpty()) item(key = "none") {
                PeekFade(peek, Modifier.animateItem()) { NoMatchNote(if (changedOnly && q.isEmpty()) "No settings changed" else "No settings match") }
            }
            groups.forEach { (name, keys) ->
                item(key = "h:$name") { PeekFade(peek, Modifier.animateItem()) { GroupHeader(name) } }
                keys.forEachIndexed { index, key ->
                    item(key = key.key) {
                        PeekFade(peek, Modifier.animateItem(), keep = peek?.key == key.key) {
                            Column {
                                SettingItem(vm, key, version, index, keys.size, undo)
                                val needs = NEEDS_ACCESS[key].orEmpty().mapNotNull { word -> Accesses.ALL.firstOrNull { it.word == word }?.title }
                                if (needs.isNotEmpty()) Text(
                                    "Needs " + needs.joinToString(" and ") { it.replaceFirstChar(Char::lowercase) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
