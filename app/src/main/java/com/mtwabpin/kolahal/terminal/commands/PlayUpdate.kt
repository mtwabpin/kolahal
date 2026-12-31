// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.mtwabpin.kolahal.data.LogContext

/**
 * `update` in a build that doesn't update itself ([com.mtwabpin.kolahal.BuildConfig.SELF_UPDATE] is false):
 * it opens Kolahal's page on Google Play, where Play shows Update if one is due. Nothing is sent
 * anywhere. The package is Kolahal's own, not this build's: a debug build has no page.
 */
internal class PlayUpdate(context: Context) : CommandGroup(context) {
    companion object {
        private const val PACKAGE = "com.mtwabpin.kolahal"

        /** The Play Store app's page. */
        const val MARKET_URL = "market://details?id=$PACKAGE"

        /** The same page on the web, for a phone without the Play Store app. */
        const val WEB_URL = "https://play.google.com/store/apps/details?id=$PACKAGE"
    }

    fun run(args: List<String>) {
        when {
            args.isEmpty() -> open()
            args == listOf("install") -> info("Updates come from Google Play\n'update' opens its page", LogContext.of(LogContext.COPY to "update"))
            else -> usage("update")
        }
    }

    private fun open() {
        val opened = listOf(MARKET_URL, WEB_URL).any { url ->
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
        if (opened) info("Opened Kolahal on Google Play\nPlay shows Update if one is due")
        else error("Couldn't open Google Play\nNo app can show its page")
    }
}
