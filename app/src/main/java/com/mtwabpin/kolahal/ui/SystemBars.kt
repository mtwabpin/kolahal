// LAST_UPDATED: [2026-12-24 Thu 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.res.Configuration
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Which of Android's bars a window hides, as `screen.hide-bars` says. */
enum class HiddenBars(val status: Boolean, val navigation: Boolean) {
    NONE(false, false),
    STATUS(true, false),
    BOTH(true, true);

    companion object {
        /** The setting's value: none, status or both. Any other value hides none. */
        fun of(choice: String): HiddenBars = when (choice) {
            "status" -> STATUS
            "both" -> BOTH
            else -> NONE
        }
    }
}

/**
 * Hides the bars that [bars] hides on this window, and shows the others. A swipe from an edge shows a
 * hidden bar for a moment, then it hides again.
 */
fun Window.hideBars(bars: HiddenBars) {
    val controller = WindowCompat.getInsetsController(this, decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    val status = WindowInsetsCompat.Type.statusBars()
    val nav = WindowInsetsCompat.Type.navigationBars()
    if (bars.status) controller.hide(status) else controller.show(status)
    if (bars.navigation) controller.hide(nav) else controller.show(nav)
}

/** The icons of Android's bars over this window: dark ones for a light page, or light ones. [foot]: the navigation bar's, where they differ. */
fun Window.barIcons(dark: Boolean, foot: Boolean = dark) {
    val controller = WindowCompat.getInsetsController(this, decorView)
    controller.isAppearanceLightStatusBars = dark
    controller.isAppearanceLightNavigationBars = foot
}

/**
 * Asks for dark icons once more, after a configuration change from [before] to [now] that brought new system colors
 * (a new wallpaper's). Android then makes its status bar anew and forgets what the window in front asked for: the icons
 * are white on a light page until another window comes. An activity that starts again asks again, but Kolahal's stay.
 * The same request twice isn't sent, so it is taken back for a moment first. [foot]: as [barIcons] has it.
 */
fun Window.barIconsAgain(before: Configuration?, now: Configuration, dark: () -> Boolean, foot: () -> Boolean = dark) {
    if (before == null || before.diff(now) and CONFIG_ASSETS_PATHS == 0) return
    decorView.postDelayed({
        if (!dark()) return@postDelayed
        barIcons(false, foot())
        decorView.postDelayed({ barIcons(dark(), foot()) }, ICONS_BACK_MS)
    }, ICONS_AGAIN_MS)
}

/** ActivityInfo.CONFIG_ASSETS_PATHS (hidden): new resource overlays, as a new wallpaper's colors bring. */
const val CONFIG_ASSETS_PATHS = Int.MIN_VALUE // 0x80000000

/** How long Android takes to make its status bar anew, and how long the request is taken back for. */
private const val ICONS_AGAIN_MS = 1_000L
private const val ICONS_BACK_MS = 50L

/** An activity whose sheets and dialogs hide the bars it hides ([DialogBars]). */
interface HidesBars {
    /** What the activity's window hides now. */
    val hiddenBars: HiddenBars
}

/**
 * What [DialogBars] hides, in place of the activity's [HidesBars]. Null (the default) asks the
 * activity. Tests provide it.
 */
val LocalHiddenBars = staticCompositionLocalOf<(() -> HiddenBars)?> { null }

/**
 * Call in the content of a sheet or a dialog: its window hides the bars that its activity hides
 * ([HidesBars], `screen.hide-bars`).
 * - A sheet or a dialog is a window of its own, and Android shows the bars that the window in front
 *   asks for. Without this, the status bar shows while a sheet is open over home.
 * - With no bar hidden, or in an activity that hides none (the text editor), it leaves the window as
 *   Material made it.
 * - Outside a dialog's window it does nothing.
 */
@Composable
fun DialogBars() {
    val provided = LocalHiddenBars.current
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val bars = provided?.invoke() ?: (activity as? HidesBars)?.hiddenBars ?: HiddenBars.NONE
        if (window != null && bars != HiddenBars.NONE) window.hideBars(bars)
        onDispose { }
    }
}

/**
 * The status bar's insets as this window keeps them: none while the activity hides the status bar
 * ([HidesBars], `screen.hide-bars status` or `both`), else [WindowInsets.statusBars].
 * - Coming back from another app, Android shows the status bar for a moment before the window hides it
 *   again. A page laid out by [WindowInsets.statusBars] moves down under the bar, then back up; one laid
 *   out by this stays where it will be.
 * - A bar shown by a swipe from the top edge goes over the page, as Android draws such a bar.
 * - [LocalHiddenBars] stands in for the activity in tests, as for [DialogBars].
 */
@Composable
fun keptStatusBars(): WindowInsets = if (activityBars().status) NO_INSETS else WindowInsets.statusBars

/** The bars that this window's activity hides ([HidesBars]), or what a test says ([LocalHiddenBars]). */
@Composable
internal fun activityBars(): HiddenBars =
    LocalHiddenBars.current?.invoke() ?: (LocalActivity.current as? HidesBars)?.hiddenBars ?: HiddenBars.NONE

/** No inset on any side. */
private val NO_INSETS = WindowInsets(0, 0, 0, 0)
