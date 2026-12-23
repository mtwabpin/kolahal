// LAST_UPDATED: [2026-12-23 Wed 18:43]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.SecretStore.KeystoreFault
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.UnrecoverableKeyException

/**
 * Where a value may go, and which Keystore errors delete the key, and with it every secret of every plugin: only the key's own
 * ([SecretStore.mayPass] is false). One that may pass, or that is the Keystore's, keeps it.
 */
class SecretStoreTest {
    /** Stands in for Android's own error, which can't be made in a test, and what it says of itself. */
    private class Fault(val says: KeystoreFault) : Exception()

    private fun mayPass(e: Throwable) = SecretStore.mayPass(e) { (it as? Fault)?.says }

    /** As the Keystore throws it: Android's error is the cause. */
    private fun unreadable(cause: Throwable) = UnrecoverableKeyException("unreadable").apply { initCause(cause) }

    /** A value stored without its sites goes to none: it must be set again. A line that names no sites sends it nowhere. */
    @Test
    fun aValueWithoutItsSitesIsNotSent() {
        val value = SecretStore.Stored("value-1234", null)
        assertFalse(value.covers(ScriptMeta.Secret("KEY", listOf("api.example.com"), "")))
        assertTrue(value.covers(ScriptMeta.Secret("KEY", emptyList(), "")))
    }

    @Test
    fun anErrorThatMayPassKeepsTheKey() {
        val fault = Fault(KeystoreFault(transient = true, system = false))
        assertTrue(mayPass(fault))
        assertTrue(mayPass(unreadable(fault)))
        assertTrue(mayPass(unreadable(RuntimeException(fault))))
    }

    @Test
    fun theKeystoresOwnErrorKeepsTheKey() =
        assertTrue(mayPass(unreadable(Fault(KeystoreFault(transient = false, system = true)))))

    @Test
    fun theKeysOwnErrorStartsOver() {
        assertFalse(mayPass(unreadable(Fault(KeystoreFault(transient = false, system = false)))))
        assertFalse(mayPass(UnrecoverableKeyException("the key is damaged")))
    }
}
