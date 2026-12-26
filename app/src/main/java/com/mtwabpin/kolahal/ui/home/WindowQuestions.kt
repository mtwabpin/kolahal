// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.pictures.MakePicturesHost
import com.mtwabpin.kolahal.ui.scripts.InstallAskHost
import com.mtwabpin.kolahal.ui.scripts.ServiceNoticeHost

/**
 * The questions asked before an access is given, over whatever the window in front shows: home's
 * window (MainActivity) or the pages' window (Setup, the tour, Settings). Each window draws them only
 * while it is the one in front, so a question shows once. [overHome]: the window shows the log, where
 * the service notice may take the TTY style's look.
 */
@Composable
fun WindowQuestions(vm: TerminalViewModel, overHome: Boolean) {
    // `allow read-notifications` from the prompt, Setup or the tour shows this dialog over whatever screen is open.
    val askingNotifications by vm.notificationAccessAsk.collectAsStateWithLifecycle()
    if (askingNotifications) NotificationAccessDialog(
        onAllow = { vm.answerNotificationAccess(true) },
        onDismiss = { vm.answerNotificationAccess(false) },
    )
    // `allow overlay` from the prompt, Setup or the tour, when Display over other apps isn't given.
    val askingOverlay by vm.overlayAccessAsk.collectAsStateWithLifecycle()
    if (askingOverlay) OverlayAccessDialog(
        onAllow = { vm.answerOverlayAccess(true) },
        onDismiss = { vm.answerOverlayAccess(false) },
    )
    // `allow lock` from the prompt, Setup, the tour or the line a lock leaves, while the service is off.
    val askingLock by vm.lockAccessAsk.collectAsStateWithLifecycle()
    if (askingLock) LockAccessDialog(
        onAllow = { vm.answerLockAccess(true) },
        onDismiss = { vm.answerLockAccess(false) },
    )
    // About this service, before a script's access: from a script's switch, a plugin's page, or `script on`.
    ServiceNoticeHost(vm, overHome = overHome)
    // What a shared plugin asks for, before Install on its row or `plugin get` installs it.
    InstallAskHost()
    // Make pictures, from a plugin's sheet or `plugin pictures`.
    MakePicturesHost()
}
