// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.wallpaper.WallpaperService
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.readOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The shader that Kolahal's live wallpaper draws: apart from the one over home (`screen.shader`). Setting one
 * opens Android's own preview the first time, as Android asks people before a live wallpaper is set; when
 * Kolahal's is the wallpaper already, it changes at once.
 */
object WallpaperChoice {
    /** The one drawn while none was chosen, or the chosen one isn't installed: someone picked Kolahal in Android's own list. */
    const val DEFAULT = "pond"

    /** The shader the live wallpaper draws while [chosen] is chosen: it, or [DEFAULT]; null when neither is installed, and the theme's color shows. */
    fun drawn(chosen: String? = name.value, exists: (String) -> Boolean = Shaders::exists): String? =
        chosen?.takeIf(exists) ?: DEFAULT.takeIf(exists)

    private const val KEY = "shader"

    private val _name = MutableStateFlow<String?>(null)

    /** The shader that was chosen, or null. */
    val name: StateFlow<String?> = _name.asStateFlow()

    private const val AGAIN = "again"

    private val _again = MutableStateFlow(0)

    /** How often a shader was [set] that the wallpaper had given up: it is tried anew when this grows. */
    val again: StateFlow<Int> = _again.asStateFlow()

    private val _turnedOff = MutableStateFlow(false)

    /** The wallpaper gave its shader up after several crashes ([WallpaperGuard]) and shows the theme's color, as [look] found last. */
    val turnedOff: StateFlow<Boolean> = _turnedOff.asStateFlow()

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Shaders.MIN_SDK

    fun load(context: Context) {
        val prefs = Stores.WALLPAPER_SHADER.open(context)
        _again.value = prefs.readOrNull { getInt(AGAIN, 0) } ?: 0
        _name.value = prefs.readOrNull { getString(KEY, null) }
    }

    /** The user chose [name]. One that the wallpaper gave up is tried anew, also when it is the one it has. */
    @Synchronized
    fun set(context: Context, name: String?) {
        // Before the wallpaper hears of it, or Android's preview starts it.
        val anew = WallpaperGuard.of(context).startOver()
        if (anew) _again.value++
        _turnedOff.value = false
        _name.value = name
        Stores.WALLPAPER_SHADER.open(context).edit {
            if (name == null) remove(KEY) else putString(KEY, name)
            if (anew) putInt(AGAIN, _again.value)
        }
    }

    /** Reads whether the wallpaper gave its shader up ([turnedOff]); the log says so the first time. Reads a file: not on the main thread. */
    @Synchronized
    fun look(context: Context) {
        val guard = WallpaperGuard.of(context)
        val off = guard.gaveUp()
        if (off && guard.tell()) drawn()?.let { Shaders.reportWallpaper(context, it) }
        _turnedOff.value = off
    }

    /** Kolahal's live wallpaper, the only one it has: found in the manifest, as the service is the screen's. */
    private fun component(context: Context): ComponentName? =
        context.packageManager.queryIntentServices(Intent(WallpaperService.SERVICE_INTERFACE).setPackage(context.packageName), 0)
            .firstOrNull()?.serviceInfo?.let { ComponentName(it.packageName, it.name) }

    /**
     * Whether Kolahal's live wallpaper is the phone's: the home screen's, or from Android 14 the lock screen's
     * alone. Asks Android: not on the main thread.
     */
    fun isWallpaper(context: Context): Boolean = supported && runCatching {
        val manager = WallpaperManager.getInstance(context)
        val own = component(context) ?: return@runCatching false
        val lock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK) else null
        manager.wallpaperInfo?.component == own || lock?.component == own
    }.getOrDefault(false)

    /**
     * Where Kolahal's live wallpaper shows. [home]: it is the home screen's. [lockOwn]: the lock screen has a
     * wallpaper of its own, apart from the home screen's. [lock]: that one is Kolahal's, which Android says from
     * Android 14.
     */
    data class Shown(val home: Boolean, val lockOwn: Boolean, val lock: Boolean) {
        /** The screens it is on; null when it is on neither. A lock screen without a wallpaper of its own shows home's. */
        val where: Where?
            get() = when {
                home && (!lockOwn || lock) -> Where.BOTH
                home -> Where.HOME
                lock -> Where.LOCK
                else -> null
            }
    }

    /** The screens Kolahal's live wallpaper is on, and what the Shaders tab says of its shader there. */
    enum class Where(val label: String) {
        BOTH("Your wallpaper"), HOME("Your home screen wallpaper"), LOCK("Your lock screen wallpaper")
    }

    /** [Shown], as Android says it now. Asks Android: not on the main thread. */
    fun shown(context: Context): Shown = runCatching {
        val manager = WallpaperManager.getInstance(context)
        val own = if (supported) component(context) else null
        // Below 0 when the lock screen shows the home screen's wallpaper.
        val lockOwn = manager.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0
        val lock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK) else null
        Shown(
            home = own != null && manager.wallpaperInfo?.component == own,
            lockOwn = lockOwn,
            lock = own != null && lockOwn && lock?.component == own,
        )
    }.getOrDefault(Shown(home = false, lockOwn = false, lock = false))

    /** Android's preview of it, where people set it. */
    fun preview(context: Context): Intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Whether a shader with [meta] can be a wallpaper on a phone that has shaders: not a one-off, and not on text. */
    fun suits(meta: ShaderMeta): Boolean = meta.once == null && !meta.text

    /**
     * The share of the phone's wallpaper that shows behind home's page ([setting], `log.wallpaper`, in
     * percent) while the shader with [meta] is on over home (null: none). A shader that can be a
     * wallpaper ([suits]) brings its own ground, so none of the phone's shows: 0. One that works on
     * text or plays once keeps [setting]. The setting itself is left as it is, so the wallpaper shows
     * again when the shader is off.
     */
    fun homeShare(setting: Int, meta: ShaderMeta?): Int = if (meta != null && suits(meta)) 0 else setting

    /** Why shader [name] with [meta] is no wallpaper, or null when it can be one. */
    fun problem(name: String, meta: ShaderMeta): String? = when {
        !supported -> Shaders.NEEDS
        meta.once != null -> "$name is a one-off: it plays once"
        meta.text -> "$name works on text, and a wallpaper has none"
        else -> null
    }
}
