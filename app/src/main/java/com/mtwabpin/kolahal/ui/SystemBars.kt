/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui

import android.view.View
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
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
 * What `screen.hide-bars` hides, for laying out home ([BarRoom]). MainActivity provides it from the
 * setting; elsewhere (the text editor, tests) none is hidden.
 */
val LocalBarsSetting = compositionLocalOf { HiddenBars.NONE }

/**
 * How much room home keeps for Android's bars: as `screen.hide-bars` says, not as the bars show at
 * the moment. Pure, so it can be unit tested; sizes in pixels.
 * - A bar the setting hides takes no room, from the first frame. When it shows for a while (a swipe
 *   from its edge, a dialog or another app that brings it back, the first moments of a fresh start
 *   before the window hides it), it draws over home, and nothing moves.
 * - A bar the setting shows keeps its size, whether it shows at that moment or not.
 * - The camera cutout keeps its room either way.
 * Until 0.5.24 home followed the bars as they showed and hid. On a fresh start its pages dropped to
 * make room for the status bar, then went back up when the bar hid (29 November 2026).
 */
object BarRoom {
    /**
     * One side of a bar's room: none where the setting hides the bar ([hidden]), else its size whether
     * it shows or not ([compose], Compose's inset ignoring visibility), or the window's own ([window])
     * while Compose has none yet ([known]).
     */
    fun bar(hidden: Boolean, compose: Int, window: Int): Int =
        if (hidden) 0 else known(compose, window)

    /**
     * Compose's inset ([compose]), or the window's ([window]) while Compose has none. Compose hears
     * the window's insets only after the first composition, and until then has 0 for them all: without
     * the window's own, the first frame would be placed without the bars and the camera, and move in
     * the next one.
     */
    fun known(compose: Int, window: Int): Int = if (compose > 0) compose else window
}

/**
 * [compose]'s insets, side by side as [BarRoom.bar] says: none where [hidden], else Compose's, or the
 * window's own of [type] (ignoring visibility when [ignoringVisibility]) while Compose has none yet.
 * Reading Compose's insets keeps the reader up to date: they change when the window's do.
 */
private class HomeInsets(
    private val compose: WindowInsets,
    private val view: View,
    private val type: Int,
    private val ignoringVisibility: Boolean,
    private val hidden: Boolean,
) : WindowInsets {
    private fun window(): Insets? = ViewCompat.getRootWindowInsets(view)?.let {
        if (ignoringVisibility) it.getInsetsIgnoringVisibility(type) else it.getInsets(type)
    }

    override fun getLeft(density: Density, layoutDirection: LayoutDirection) =
        BarRoom.bar(hidden, compose.getLeft(density, layoutDirection), window()?.left ?: 0)

    override fun getTop(density: Density) =
        BarRoom.bar(hidden, compose.getTop(density), window()?.top ?: 0)

    override fun getRight(density: Density, layoutDirection: LayoutDirection) =
        BarRoom.bar(hidden, compose.getRight(density, layoutDirection), window()?.right ?: 0)

    override fun getBottom(density: Density) =
        BarRoom.bar(hidden, compose.getBottom(density), window()?.bottom ?: 0)

    override fun equals(other: Any?) = other is HomeInsets && other.compose == compose && other.view == view &&
            other.type == type && other.ignoringVisibility == ignoringVisibility && other.hidden == hidden

    override fun hashCode() = ((compose.hashCode() * 31 + view.hashCode()) * 31 + type) * 4 +
            (if (ignoringVisibility) 2 else 0) + (if (hidden) 1 else 0)

    override fun toString() = "HomeInsets($compose, hidden=$hidden)"
}

@Composable
private fun homeInsets(compose: WindowInsets, type: Int, ignoringVisibility: Boolean, hidden: Boolean): WindowInsets {
    val view = LocalView.current
    return remember(compose, view, type, ignoringVisibility, hidden) {
        HomeInsets(compose, view, type, ignoringVisibility, hidden)
    }
}

/**
 * The status bar's room on home ([BarRoom]): none where `screen.hide-bars` hides it, else the bar's
 * size, shown or not. It doesn't hold the camera cutout's room: union it with [homeCutout].
 */
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.homeStatusBar: WindowInsets
    @Composable @NonRestartableComposable
    get() = homeInsets(statusBarsIgnoringVisibility, WindowInsetsCompat.Type.statusBars(), true, LocalBarsSetting.current.status)

/**
 * The status bar's size, shown or hidden, whatever `screen.hide-bars` says: for `header.below-bar`,
 * which keeps it empty even while the bar is hidden. Right from the first frame ([BarRoom.known]).
 */
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.homeStatusBarSpace: WindowInsets
    @Composable @NonRestartableComposable
    get() = homeInsets(statusBarsIgnoringVisibility, WindowInsetsCompat.Type.statusBars(), true, false)

/** The navigation bar's room on home ([BarRoom]): none where `screen.hide-bars both` hides it, else the bar's size, shown or not. */
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.homeNavigationBar: WindowInsets
    @Composable @NonRestartableComposable
    get() = homeInsets(navigationBarsIgnoringVisibility, WindowInsetsCompat.Type.navigationBars(), true, LocalBarsSetting.current.navigation)

/** The camera cutout's room on home, right from the first frame ([BarRoom.known]), in place of `WindowInsets.displayCutout`. */
val WindowInsets.Companion.homeCutout: WindowInsets
    @Composable @NonRestartableComposable
    get() = homeInsets(displayCutout, WindowInsetsCompat.Type.displayCutout(), false, false)

/** Both bars' room on home ([homeStatusBar], [homeNavigationBar]), and a window's caption bar, in place of `WindowInsets.systemBars`. */
val WindowInsets.Companion.homeSystemBars: WindowInsets
    @Composable @NonRestartableComposable
    get() = homeStatusBar.union(homeNavigationBar).union(captionBar)

/** Home's room at the top, in pixels: the status bar's ([homeStatusBar]) and the camera cutout's ([homeCutout]). */
@Immutable
data class TopRoom(val bar: Int, val cutout: Int)

/** Home's room at the top ([TopRoom]), for what is placed while composing (the header beside the camera, the widgets pages' strip). */
@Composable
fun rememberTopRoom(): TopRoom {
    val density = LocalDensity.current
    return TopRoom(WindowInsets.homeStatusBar.getTop(density), WindowInsets.homeCutout.getTop(density))
}
