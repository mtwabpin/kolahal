// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View

/**
 * Every Kolahal activity's window is marked not important for autofill, all it holds included, so a
 * password manager is never offered what is in it. This is one of two parts: every text field also
 * takes [com.mtwabpin.kolahal.ui.noAutofill], which keeps Compose from starting an autofill session at
 * all, in any window (an activity's, a sheet's, a dialog's). This part covers the rest: should a
 * session start anyway, what Android sends the service holds no field.
 *
 * The keyboard's own suggestions and clipboard are not autofill and stay. A password manager that reads
 * the screen through an accessibility service instead is out of the app's reach.
 */
object AutofillOff : Application.ActivityLifecycleCallbacks {
    private var installed = false

    /** Call once, in the process that shows activities, before any shows ([LauncherApp]). Main thread. */
    fun install(app: Application) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(this)
    }

    // On start, not on create: the content is set by then, and asking for the window's decor view
    // before it would make it early. Nothing can be focused or typed before a start.
    override fun onActivityStarted(activity: Activity) {
        activity.window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
