// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.ActivityNotFoundException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A file picker that opens, and one the phone doesn't have ([launchPicker]). */
@RunWith(AndroidJUnit4::class)
class FilePickersTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Without a picker, it says that it didn't open instead of throwing. */
    @Test
    fun aMissingPickerDoesNotThrow() {
        var opened = true
        instrumentation.runOnMainSync {
            opened = launchPicker(instrumentation.targetContext) { throw ActivityNotFoundException() }
        }
        assertFalse(opened)
        instrumentation.runOnMainSync { opened = launchPicker(instrumentation.targetContext) {} }
        assertTrue(opened)
    }
}
