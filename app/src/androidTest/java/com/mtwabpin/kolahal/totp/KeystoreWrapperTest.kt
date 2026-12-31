// REVIEWED: no
package com.mtwabpin.kolahal.totp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The 2FA accounts behind the real Keystore key ([KeystoreWrapper]), which works only for a while after an unlock and
 * goes with the screen lock. The test gives the phone a PIN and always takes it away again. A run killed in between
 * leaves it: tools/device-tests.sh clears the same [PIN] at its start. The key and the folder are the test's own.
 */
@RunWith(AndroidJUnit4::class)
class KeystoreWrapperTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "totp-key-test")
    private val store = TotpStore(FolderFiles(folder), KeystoreWrapper("kolahal-totp-test"))
    private val account = TotpAccount("1", "Site", "user@example.com", ByteArray(20) { it.toByte() })

    /** Whether the PIN is the test's to take away. */
    private var pinIsOurs = false
    private var lockScreenOff = false

    @Before
    fun setPin() {
        // Never touch a screen lock somebody set.
        assumeFalse("the phone has a screen lock", TotpUnlock.isDeviceSecure(context))
        store.startOver()
        lockScreenOff = shell("locksettings get-disabled").trim() == "true"
        pinIsOurs = true
        val said = shell("locksettings set-pin $PIN", errors = true)
        waitUntil("no PIN was set: $said") { TotpUnlock.isDeviceSecure(context) }
    }

    @After
    fun takePinAway() {
        if (!pinIsOurs) return
        val said = if (TotpUnlock.isDeviceSecure(context)) shell("locksettings clear --old $PIN", errors = true) else ""
        if (lockScreenOff) shell("locksettings set-disabled true")
        // The screen may have gone off while the test waited.
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        store.startOver()
        folder.deleteRecursively()
        waitUntil("the PIN is still set: $said") { !TotpUnlock.isDeviceSecure(context) }
    }

    /** Confirms the PIN with Android, which counts as an unlock for the Keystore, as the lock screen's own does. */
    private fun unlock() {
        val said = shell("locksettings verify --old $PIN", errors = true)
        assertTrue("the PIN wasn't taken: $said", "verified successfully" in said)
    }

    private fun accounts(): List<TotpAccount> {
        val opening = store.open()
        assertTrue("$opening", opening is TotpStore.Opening.Open)
        return (opening as TotpStore.Opening.Open).vault.list()
    }

    /**
     * One test for the key's whole life, as each step needs the one before. Were the end of the unlock's time read as a
     * lost key, the screen would offer Start over, which deletes accounts that are fine.
     */
    @Test
    fun theKeyWorksAfterAnUnlockAndGoesWithTheScreenLock() {
        unlock()
        (store.open() as TotpStore.Opening.Open).vault.add(account)
        assertEquals(listOf(account), accounts())

        // Past the key's time. The accounts are there, and wait for an unlock.
        Thread.sleep((KeystoreWrapper.VALID_SECONDS + 2) * 1_000L)
        assertEquals(TotpStore.Opening.NotUnlocked, store.open())
        unlock()
        assertEquals(listOf(account), accounts())

        // Without the screen lock the key is gone for good, and the screen says so. Nothing is deleted by itself.
        val said = shell("locksettings clear --old $PIN", errors = true)
        waitUntil("the PIN is still set: $said") { !TotpUnlock.isDeviceSecure(context) }
        eventually { store.open() == TotpStore.Opening.KeyLost }
        assertEquals(TotpStore.Opening.KeyLost, store.open())
        assertTrue(store.hasAccounts())
    }

    private companion object {
        /** The PIN tools/device-tests.sh clears: change both together. */
        const val PIN = "4719"
    }
}
