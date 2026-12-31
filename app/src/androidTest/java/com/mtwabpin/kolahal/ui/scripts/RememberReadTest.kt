// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.database.sqlite.SQLiteDiskIOException
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Plugins tab's reads ([rememberRead]) when the phone can't read its database: the log says so, and the page goes on. */
@RunWith(AndroidJUnit4::class)
class RememberReadTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val logLines = LogLinesSince()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val what = "Remember read test"
    private var key by mutableStateOf("a")

    @Volatile
    private var fails = false

    @After
    fun tearDown() = KvStore(context, Stores.WORKER).set("failed:$what", null)

    private fun show(without: (String?) -> String? = { it }) = compose.setContent {
        val read by rememberRead(key, KEPT, what, without) {
            if (fails) throw SQLiteDiskIOException("disk I/O error")
            "read $key"
        }
        Text(read ?: "empty")
    }

    private fun waitForTheLine() = compose.waitFor("the log says so", 20_000) {
        LogRepository.get(context).recent(50, afterId = logLines.start).any { it.text == "$what failed: disk I/O error" }
    }

    @Test
    fun whatWasShownStays() {
        KEPT.keep("other", "read other")
        show()
        compose.waitForText("read a", ms = 20_000)
        fails = true
        key = "b"
        waitForTheLine()
        compose.waitForIdle()
        compose.onNodeWithText("read a").assertExists()
        fails = false
        key = "c"
        compose.waitForText("read c", ms = 20_000)
    }

    /** The Plugins tab waits for the secrets, so a first read that fails must give it something. */
    @Test
    fun aFirstReadThatFailsGivesWhatTheCallerSays() {
        KEPT.keep("other", "read other")
        fails = true
        show(without = { shown -> "without ${shown ?: "any"}" })
        compose.waitForText("without any", ms = 20_000)
        waitForTheLine()
    }

    private companion object {
        /** As the page has it: outside the composition. */
        val KEPT = KeptRead<String, String>()
    }
}
