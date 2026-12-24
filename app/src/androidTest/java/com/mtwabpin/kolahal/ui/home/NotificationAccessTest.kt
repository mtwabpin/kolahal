// LAST_UPDATED: [2026-12-25 Fri 01:13]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.data.LogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Turning notification access on, Kolahal first says what it reads and asks (Play's prominent disclosure). */
@RunWith(AndroidJUnit4::class)
class NotificationAccessTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()
    @get:Rule
    val access = NotificationAccess()
    @get:Rule
    val logLines = LogLinesSince()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    /** What it reads, what for and that it stays on the phone; Not now and Allow each answer. */
    @Test
    fun theDialogSaysWhatItReadsAndAsks() {
        var answer: Boolean? = null
        compose.setContent {
            NotificationAccessDialog(
                onAllow = { answer = true },
                onDismiss = { answer = false })
        }
        compose.onNodeWithText("Let Kolahal read your notifications?").assertExists()
        compose.onNodeWithText("which app, the title and the text", substring = true).assertExists()
        compose.onNodeWithText("They stay on this phone", substring = true).assertExists()
        compose.onNodeWithText("Plugins can read them only if you allow it", substring = true).assertExists()
        compose.onNodeWithText("Not now").performClick()
        assertEquals(false, answer)
        compose.onNodeWithText("Allow").performClick()
        assertEquals(true, answer)
    }

    /** With large text, what is said is taller than the dialog: its last words are a scroll away, not cut off. */
    @Test
    fun theWholeTextIsInReach() {
        compose.setContent { NotificationAccessDialog(onAllow = {}, onDismiss = {}) }
        compose.onNodeWithText("Android's Notification access screen opens next", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Allow").assertIsDisplayed()
    }

    /** `allow read-notifications` with access off asks before anything opens; Not now leaves a line to ask again. */
    @Test
    fun notifsEnableAsksFirst() {
        access.set(false)
        val vm = vms.terminal(app)
        val logs = LogRepository.get(app)
        val before = logs.recent(1).lastOrNull()?.id ?: 0
        compose.runOnUiThread { vm.runCommand("allow read-notifications") }
        compose.waitUntil(5_000) { vm.notificationAccessAsk.value }
        compose.runOnUiThread { vm.answerNotificationAccess(false) }
        assertFalse(vm.notificationAccessAsk.value)
        compose.waitUntil(5_000) {
            logs.recent(50)
                .any { it.id > before && it.text.startsWith("Notification access is off") }
        }
    }
}
