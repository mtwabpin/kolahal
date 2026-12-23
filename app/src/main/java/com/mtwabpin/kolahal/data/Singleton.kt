// LAST_UPDATED: [2026-12-23 Wed 13:37]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig

/**
 * The one [T] in the process, made from the application context the first time it is requested.
 * Use `companion object : Singleton<Foo>(::Foo)`, then `Foo.get(context)` anywhere. Only the
 * application context is kept, so an activity passed in is not held.
 *
 * [mainOnly]: [T] caches a prefs file that only the main process writes. The :script process would
 * read it once and never see a change, and its own writes would be lost. In the debug and fast builds, asking
 * for it there throws, so a test finds the mistake. Settings that :script needs go through
 * [SharedSettings] or a [KvStore].
 */
open class Singleton<T : Any>(
    private val create: (Context) -> T,
    private val mainOnly: Boolean = false
) {
    @Volatile
    private var instance: T? = null

    fun get(context: Context): T = instance ?: synchronized(this) {
        instance ?: run {
            if (mainOnly && BuildConfig.DEV_BUILD && !inMainProcess) {
                error("${this::class.java.name} is for the main process only: another process can't see its file change")
            }
            create(context.applicationContext).also { instance = it }
        }
    }

    companion object {
        /** True in the process of home; false in `:script`, where scripts run, `:wallpaper`, the live wallpaper's, and `:web`, the web cards'. */
        val inMainProcess: Boolean by lazy {
            runCatching {
                android.app.Application.getProcessName()?.contains(':') != true
            }.getOrDefault(true)
        }

        /** True in the `:web` process, where the code of plugins' web cards runs ([com.mtwabpin.kolahal.web.WebCardService]). */
        val inWebProcess: Boolean by lazy {
            runCatching {
                android.app.Application.getProcessName()?.endsWith(":web") == true
            }.getOrDefault(false)
        }

        /** True in the :script process, where scripts run; false in the main one. */
        val inScriptProcess: Boolean by lazy {
            runCatching {
                android.app.Application.getProcessName()?.endsWith(":script") == true
            }.getOrDefault(false)
        }
    }
}
