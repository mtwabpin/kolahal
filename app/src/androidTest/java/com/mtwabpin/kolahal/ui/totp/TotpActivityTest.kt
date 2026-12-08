// LAST_UPDATED: [2026-12-09 Wed 02:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.totp.TotpStore
import com.mtwabpin.kolahal.totp.TotpUnlock
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The 2FA window itself ([TotpActivity]) on the test emulator, which has no screen lock: the beta
 * notice first, then "Set a screen lock first", in a secure window. The 2FA settings file is put back
 * as it was after each test.
 */
@RunWith(AndroidJUnit4::class)
class TotpActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** The 2FA screen's settings, where the beta notice is recorded ([com.mtwabpin.kolahal.totp.TotpSettings]). */
    private val settings = File(File(context.noBackupFilesDir, TotpStore.FOLDER), "settings")
    private var before: ByteArray? = null

    @Before
    fun setUp() {
        // These tests are about a phone without a screen lock, as the test emulator is.
        assumeFalse("the phone has a screen lock", TotpUnlock.isDeviceSecure(context))
        before = settings.takeIf { it.exists() }?.readBytes()
        settings.delete()
    }

    @After
    fun tearDown() {
        val old = before
        if (old != null) settings.writeBytes(old) else settings.delete()
    }

    /**
     * First the beta notice; once accepted, without a screen lock, the window asks for one. The window
     * is secure, and autofill services are offered nothing in it.
     */
    @Test
    fun withoutAScreenLockItAsksForOne() {
        ActivityScenario.launch(TotpActivity::class.java).use { scenario ->
            scenario.onActivity {
                assertTrue((it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
                assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, it.window.decorView.importantForAutofill)
            }
            compose.waitForText(BETA_TITLE)
            compose.onNodeWithText("I understand").performClick()
            compose.waitForText(NO_LOCK_TITLE)
            compose.onNodeWithText(NO_LOCK_TEXT).assertExists()
            compose.onNodeWithText("Open security settings").assertExists()
            waitUntil("the notice is recorded") { TotpStore.open(context).settings.betaAcceptedAt != null }
        }
        // Accepted once, the notice doesn't show again.
        ActivityScenario.launch(TotpActivity::class.java).use {
            compose.waitForText(NO_LOCK_TITLE)
            assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText(BETA_TITLE)).fetchSemanticsNodes().isEmpty())
        }
    }

    /** Close on the beta notice closes the window. */
    @Test
    fun closeOnTheBetaNoticeClosesTheWindow() {
        val scenario = ActivityScenario.launch(TotpActivity::class.java)
        compose.waitForText(BETA_TITLE)
        compose.onNodeWithText("Close").performClick()
        waitUntil("the window closes") { scenario.state == Lifecycle.State.DESTROYED }
        assertTrue(TotpStore.open(context).settings.betaAcceptedAt == null)
        scenario.close()
    }
}
