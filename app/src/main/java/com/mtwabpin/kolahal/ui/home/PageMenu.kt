// LAST_UPDATED: [2026-12-21 Mon 13:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The long-press sheet of a page beside the log (a widgets page, the Apps page), from [rememberPageMenu].
 * - [showApp] opens the menu an app has everywhere. Its shortcuts come from the system, so it is built
 *   off the main thread and shows when it is ready.
 * - [show] opens another menu at once (a card's, a row's).
 * - A Home press closes the sheet, and an app's menu still being built doesn't open.
 * [PageMenuSheet] draws it.
 */
@Stable
internal class PageMenu(internal val vm: TerminalViewModel, private val scope: CoroutineScope) {
    /** The menu on screen, or null. */
    var menu by mutableStateOf<ActionMenu?>(null)
        private set

    fun show(shown: ActionMenu) {
        menu = shown
    }

    fun showApp(app: AppEntry) {
        // The scope runs on the main thread: the menu is set there once the actions are built.
        scope.launch {
            val actions = withContext(Dispatchers.IO) { vm.appActions(app) }
            menu = ActionMenu(app.label, actions, null)
        }
    }

    fun dismiss() {
        menu = null
    }

    /** Closes the sheet, and stops a menu still being built. */
    fun close() {
        scope.coroutineContext.cancelChildren()
        menu = null
    }
}

/** A page's long-press sheet ([PageMenu]); it closes on a Home press. */
@Composable
internal fun rememberPageMenu(vm: TerminalViewModel): PageMenu {
    val scope = rememberCoroutineScope()
    val pageMenu = remember(vm, scope) { PageMenu(vm, scope) }
    LaunchedEffect(pageMenu) {
        vm.sheetCloses.drop(1).collect { pageMenu.close() }
    }
    return pageMenu
}

/** The sheet of [pageMenu], while it has a menu. It counts as a sheet over home ([SheetShown]). */
@Composable
internal fun PageMenuSheet(pageMenu: PageMenu) {
    pageMenu.menu?.let {
        SheetShown(pageMenu.vm)
        ActionSheet(it, onDismiss = pageMenu::dismiss)
    }
}
