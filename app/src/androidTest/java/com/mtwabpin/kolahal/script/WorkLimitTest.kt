// LAST_UPDATED: [2026-12-23 Wed 19:36]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.annotation.SuppressLint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Each plugin with a timer keeps one of WorkManager's jobs. With its usual 20, the 21st plugin and every event wait for a free one. */
@RunWith(AndroidJUnit4::class)
class WorkLimitTest {
    @SuppressLint("RestrictedApi")
    @Test
    fun fiftyJobsMayWait() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Configuration.Provider
        assertEquals(50, app.workManagerConfiguration.maxSchedulerLimit)
    }
}
