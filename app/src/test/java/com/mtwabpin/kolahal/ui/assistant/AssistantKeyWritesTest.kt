// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import com.mtwabpin.kolahal.assistant.Services
import org.junit.Assert.assertEquals
import org.junit.Test

/** A Keystore that throws as a key is saved or removed: the page says so in the log-message form, and home stays. */
class AssistantKeyWritesTest {
    @Test
    fun aFailedWriteSaysWhichKeyAndWhy() {
        val service = Services.ALL.first()
        assertEquals(
            "The ${service.company} API key couldn't be saved\nKeystore operation failed",
            keyNotWritten(service, removing = false, IllegalStateException("Keystore operation failed")),
        )
        assertEquals(
            "The ${service.company} API key couldn't be removed\nKeyStoreException",
            keyNotWritten(service, removing = true, java.security.KeyStoreException()),
        )
    }
}
