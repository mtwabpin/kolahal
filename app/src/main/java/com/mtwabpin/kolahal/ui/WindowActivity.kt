// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.ActivityManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import com.mtwabpin.kolahal.ui.theme.darkTheme
import kotlinx.coroutines.launch

/**
 * A window of Kolahal's own beside home, as a separate app's would be: the text editor
 * ([TextEditorActivity]), the script and shader editors ([com.mtwabpin.kolahal.ui.editor.ScriptEditorActivity],
 * [com.mtwabpin.kolahal.ui.editor.ShaderEditorActivity]), the screens [GuiWindows] opens, the
 * pages' window ([PagesActivity]: Settings and the other pages), and a plugin's page ([PluginPageActivity]).
 *
 * Why windows of their own. Home ([com.mtwabpin.kolahal.MainActivity]) is one task that is cleared
 * when you press Home and is kept out of Recents, so a page inside it is lost when you leave, and only
 * one page shows at a time. Each of these windows is a task of its own instead (the manifest gives it
 * its own `taskAffinity`), with its own card in Recents. Going home closes none of them; Recents, the
 * quick switch and split screen go between them and home.
 *
 * What this class does for each, so that it looks as home does:
 * - The app's theme and font ([applyTermSettings]), when the window shows and at each settings change
 *   while it shows. A window can be Kolahal's first in a new process (back from Recents after Android
 *   closed it), so it applies them itself. While it is hidden it leaves them alone: home may be
 *   showing a theme in Settings before it is kept.
 * - The phone's dark mode and the wallpaper's colors (Material You), which Android reports as a
 *   configuration change. `uiMode` and `assetsPaths` are in the manifest's `configChanges`, as for
 *   home, so the window isn't built again for them, nor for a rotation or a resize.
 * - The window's background in the theme's color, and the bars' icons dark on a light theme.
 * - The bars that `screen.hide-bars` hides, as home hides them ([hiddenBars]), and in its sheets and
 *   dialogs too ([DialogBars]).
 * - Edge to edge: the content draws under the bars and keeps clear of them and of the keyboard itself.
 *
 * A subclass shows its screen with [setWindowContent], and closes with [close].
 */
abstract class WindowActivity : ComponentActivity(), HidesBars {
    protected val config: Config by lazy { Config.get(this) }

    /** What `screen.hide-bars` hides, as on home. */
    override val hiddenBars: HiddenBars get() = HiddenBars.of(config[Keys.SCREEN_HIDE_BARS])

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        shownConfig = Configuration(resources.configuration)
        applyPhoneColors()
        // A StateFlow gives its value at once, so this applies the theme at each start too.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { config.version.collect { applyTheme() } }
        }
    }

    /** Shows [content] in the app's theme. */
    protected fun setWindowContent(content: @Composable () -> Unit) {
        setContent { KolahalTheme(content) }
    }

    /** Closes the window, and its card in Recents with it. */
    protected fun close() = finishAndRemoveTask()

    /**
     * Names the window's card in Recents [label], in place of the activity's label: an editor's window
     * is named after its file, a plugin's page after the plugin.
     */
    protected fun nameWindow(label: String) {
        @Suppress("DEPRECATION") // The builder is from Android 13.
        setTaskDescription(
            if (Build.VERSION.SDK_INT >= 33) ActivityManager.TaskDescription.Builder().setLabel(label).build()
            else ActivityManager.TaskDescription(label),
        )
    }

    /** The configuration the window last had, so [onConfigurationChanged] can tell what changed. */
    private var shownConfig: Configuration? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyPhoneColors()
        window.barIconsAgain(shownConfig, newConfig, dark = { lightTop ?: lightPage() }, foot = { lightFoot ?: lightPage() })
        shownConfig = Configuration(newConfig)
    }

    /** When the window last came to the front, on the clock that key events use. */
    private var shownAt = 0L

    override fun onResume() {
        super.onResume()
        shownAt = SystemClock.uptimeMillis()
        // Beside another window, both resume, in any order: Android then says which one is in front.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !isInMultiWindowMode) onFront()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) onFront()
    }

    /** The window is in front: it came up, or it was touched beside another one (split screen). It may be told twice. */
    protected open fun onFront() = Unit

    override fun onUserInteraction() {
        super.onUserInteraction()
        UserInput.came()
    }

    /** Leaves out an Enter that was meant for home's prompt ([isLateEnter]). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        isLateEnter(event.keyCode, event.downTime, shownAt) || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Dialogs and other apps can bring the bars back, so they are hidden again, as on home.
        if (hasFocus) applyBars()
    }

    /** The Material You theme takes its colors from the wallpaper, which Android reports as a configuration change. */
    private fun applyPhoneColors() {
        MaterialYouPalettes.refresh(this)
        applyTheme()
    }

    /** The app's theme and font, as home applies them, on this window: its background and its bars. */
    protected fun applyTheme() {
        applyTermSettings(this, config, darkTheme(config, resources.configuration))
        // Set the background only when its color changes: dragging a slider in Settings previews (and
        // calls this) on almost every frame, as on home.
        val color = windowBackground()
        if (color != background) {
            background = color
            window.setBackgroundDrawable(color.toDrawable())
        }
        applyBars()
    }

    /** The background color last set on the window ([applyTheme]). */
    private var background: Int? = null

    /** The window's background color: the theme's. The pages' window clears it while home shows through. */
    protected open fun windowBackground(): Int = Term.bg.toArgb()

    /** Whether a picture that a page draws under the status bar and the navigation bar is light there. Null: the page is plain. */
    private var lightTop: Boolean? = null
    private var lightFoot: Boolean? = null

    /** For a page with a picture under the bars: their icons are dark where it is light. Null for both when the page goes. */
    fun pictureUnderBars(lightTop: Boolean?, lightFoot: Boolean?) {
        this.lightTop = lightTop
        this.lightFoot = lightFoot
        window.barIcons(dark = lightTop ?: lightPage(), foot = lightFoot ?: lightPage())
    }

    /** The bars' icons, dark on a light theme or picture, and the bars that [hiddenBars] hides. */
    private fun applyBars() {
        window.barIcons(dark = lightTop ?: lightPage(), foot = lightFoot ?: lightPage())
        window.hideBars(hiddenBars)
    }

    private fun lightPage(): Boolean = Term.bg.luminance() > 0.5f
}

/** How long after a window opened an Enter still belongs to what was typed on home. */
internal const val LATE_ENTER_MS = 600L

/**
 * Whether an Enter that went down at [downAt] was meant for home's prompt, not for the window that came to the front at
 * [shownAt]. Home opens a page as the last letter of its command is typed. With a real keyboard, the Enter that ends the
 * line then goes to the page, whose Back arrow has the focus: it closed the page at once.
 */
internal fun isLateEnter(keyCode: Int, downAt: Long, shownAt: Long): Boolean =
    (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) && downAt < shownAt + LATE_ENTER_MS
