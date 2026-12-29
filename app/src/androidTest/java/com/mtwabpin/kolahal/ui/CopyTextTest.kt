// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Copy on the GUI pages ([copyText]) says whether the text is on the clipboard. */
@RunWith(AndroidJUnit4::class)
class CopyTextTest {
    private fun copies(text: String): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var copied = false
        // On the main thread, as a tap is: it may show a toast.
        instrumentation.runOnMainSync { copied = copyText(instrumentation.targetContext, "test", text) }
        return copied
    }

    @Test
    fun aTextLargerThanAndroidTakesIsNotCopied() {
        assertTrue(copies("short"))
        assertFalse(copies("x".repeat(4_000_000)))
    }
}
