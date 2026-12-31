// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.content.Context
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** The way on when Android refuses the switch. The website's Install page has the same steps, under "If Android says Restricted setting". */
internal const val RESTRICTED_SETTING =
    "If Android says Restricted setting there: in Android's settings, open Apps → Kolahal, then ⋮ → Allow restricted settings."

private const val GOOGLE_PLAY = "com.android.vending"

/**
 * Whether Android may refuse to turn on an access for Kolahal. From Android 13 on, it holds some of them back in an app that a
 * browser or a file manager installed, until the user allows them on the app's page. An app can't ask whether it is held back, so
 * this is true for every [installer] but Google Play (null: unknown, or a computer).
 */
internal fun mayBeRestricted(sdk: Int, installer: String?): Boolean = sdk >= 33 && installer != GOOGLE_PLAY

/** The last line of a dialog that sends the user to a switch in Android's settings, where Android may refuse it ([mayBeRestricted]). */
@Composable
internal fun RestrictedSettingHint() {
    val context = LocalContext.current
    val shown = remember { mayBeRestricted(Build.VERSION.SDK_INT, installer(context)) }
    if (shown) Text(
        RESTRICTED_SETTING,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The app that installed Kolahal, or null: Android 10 and older, a computer, or an app that is gone. */
private fun installer(context: Context): String? =
    if (Build.VERSION.SDK_INT < 30) null
    else runCatching { context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName }.getOrNull()
