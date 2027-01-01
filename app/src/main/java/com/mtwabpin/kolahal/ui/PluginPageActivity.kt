// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.PluginPageStack
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.widgets.PluginOwner
import com.mtwabpin.kolahal.ui.widgets.PluginPageScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A plugin's page (`page.show`, [PluginPageScreen]) in a window of its own: one for each plugin, as the
 * script editor has one for each script.
 *
 * Why a window for each. The page was one of the pages' window ([PagesActivity]), which shows one at a time
 * behind one card in Recents: opening a second plugin's page took the first one's place. Now each plugin's is a
 * task of its own (the manifest's `documentLaunchMode`), with a card in Recents named after the plugin, so
 * Recents, the quick switch and split screen go between two plugins' pages, home and the other windows.
 * - Its address is the plugin's name ([address]). Opening the plugin's page again brings its window to the
 *   front, on the new page ([onNewIntent]).
 * - It shares home's view model ([SharedTerminal]), which holds the page ([com.mtwabpin.kolahal.terminal.PluginWindows])
 *   and runs the plugin ([com.mtwabpin.kolahal.terminal.PluginPageRuns]).
 * - Back goes through the plugin's pages, one over another; on the first it closes the window and its card. The
 *   first page's Back is Android's, with its own animation, unless a run is on ([LocalFirstPage]).
 * - Renaming the plugin closes it: the page has another address then.
 * - Going home leaves it as it is. Built again in a new process (from Recents, after Android stopped Kolahal), it
 *   shows the page it had; without one (it was loading, or the phone restarted) it runs the plugin again.
 */
class PluginPageActivity : WindowActivity() {
    private val vm: TerminalViewModel by lazy { SharedTerminal.of(this) }

    /** The plugin whose page this is, by its name. */
    private val script: String by lazy { scriptOf(intent) }

    private val asks = WindowAsks(this, { Navigation.Window.Plugin(script) }) { vm }

    /** The number this window opened with ([com.mtwabpin.kolahal.terminal.PluginWindows.opened]): a later one is the next window's. */
    private var opening = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // As the pages' window: Android's starting window goes the moment the page is drawn.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { it.remove() }
        alive += 1
        vm.onPluginPageCreated(script, savedInstanceState?.let(::restored))
        opening = vm.pluginWindows.opened(script)
        asks.start()
        followNavigation()
        lifecycleScope.launch {
            vm.widgetScripts.map { PluginOwner.window(script, it) }.distinctUntilChanged().collect(::nameWindow)
        }
        // Renamed, the plugin's page has another address, and nothing in this window finds the plugin any more.
        lifecycleScope.launch { vm.scriptList.collect { if (renamed(it)) close() } }
        setWindowContent { Page() }
    }

    /** Whether the plugin that showed this window's page has another name now. [list] can be a moment old, so the plugin is asked too. */
    private suspend fun renamed(list: List<Script>): Boolean {
        val id = vm.pluginPage(script).value?.let { it.id ?: it.under.lastOrNull()?.id } ?: return false
        if (list.none { it.id == id && it.name != script }) return false
        val name = withContext(Dispatchers.IO) { ScriptRepository.get(this@PluginPageActivity).byId(id)?.name }
        return name != null && name != script
    }

    /** The plugin's page was opened again: the window shows it already. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opening = vm.pluginWindows.opened(script)
    }

    /** The page, and the questions over it while this window is in front. */
    @Composable
    private fun Page() {
        Box(Modifier.fillMaxSize().background(Term.bg)) {
            CompositionLocalProvider(LocalFirstPage provides true) { PluginPageScreen(vm, script, onClose = ::close) }
        }
        val front by vm.front.collectAsStateWithLifecycle()
        if (front == Navigation.Window.Plugin(script)) WindowQuestions(vm, overHome = false)
    }

    /**
     * Home and the pages' window carry out what navigation asks of them ([Navigation.windowAsk]). When Android built
     * this window alone, from its card, neither is there: this one brings up the one asked for.
     */
    private fun followNavigation() {
        lifecycleScope.launch {
            vm.windowAsk.collect { ask ->
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@collect
                when (ask) {
                    Navigation.WindowAsk.SHOW_PAGES -> if (vm.takeWindowAsk(ask)) PagesActivity.open(this@PluginPageActivity, fresh = true)
                    Navigation.WindowAsk.SHOW_HOME -> if (PagesActivity.alive == 0 && vm.takeWindowAsk(ask)) {
                        startActivity(Intent(this@PluginPageActivity, MainActivity::class.java))
                    }

                    // The pages' window's own, or home's when that is closed.
                    Navigation.WindowAsk.CLOSE_PAGES, null -> Unit
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onPluginPageStarted(script, this, true)
    }

    override fun onStop() {
        super.onStop()
        vm.onPluginPageStarted(script, this, false)
    }

    override fun onFront() = vm.onPluginPageInFront(script)

    /**
     * The page as it shows: its plugin, the run's words, the page, the widget whose options its taps have, when it
     * was shown, for its age, and the plugin's pages under it. One still loading gives way to the page under it, or
     * isn't kept.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val page = PluginPageStack.kept(vm.pluginPage(script).value) ?: return
        val top = PluginPageStack.savedTop(page) ?: return
        outState.putStringArray(KEY_PAGE, top)
        outState.putLong(KEY_SHOWN_AT, page.shownAt)
        outState.putStringArrayList(KEY_UNDER, PluginPageStack.saved(page))
    }

    /** The page that [onSaveInstanceState] kept. Its plugin's pages under it come back with it, for its widget too. */
    private fun restored(state: Bundle): PluginPageState? =
        PluginPageStack.restoredTop(state.getStringArray(KEY_PAGE), state.getLong(KEY_SHOWN_AT, 0))
            ?.takeIf { it.script == script }
            ?.let { PluginPageStack.restored(it, state.getStringArrayList(KEY_UNDER)) }

    override fun onDestroy() {
        alive -= 1
        if (isFinishing) vm.onPluginPageClosed(script, opening)
        SharedTerminal.release(this)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_FRESH = "com.mtwabpin.kolahal.extra.FRESH"
        private const val KEY_PAGE = "plugin.page"
        private const val KEY_SHOWN_AT = "plugin.page-at"
        private const val KEY_UNDER = "plugin.pages-under"

        /** How many of these windows exist now. Main thread. */
        @Volatile
        var alive = 0
            private set

        /** The address of the plugin [script]'s window: one window for each. */
        fun address(script: String): Uri = Uri.Builder().scheme("kolahal").authority("page").appendPath(script).build()

        private fun scriptOf(intent: Intent?): String = intent?.data?.lastPathSegment.orEmpty()

        /**
         * Opens the window of the plugin [script]'s page, or brings it to the front, on the page the view model has for
         * it now. That isn't the page the window drew last, so the intent carries a mark ([PagesActivity.open] says why).
         */
        fun open(context: Context, script: String) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, address(script), context, PluginPageActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or if (context is Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_FRESH, true),
            )
        }
    }
}
