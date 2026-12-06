// LAST_UPDATED: [2026-12-04 Fri 22:27]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Many JavaScript runs at once, as when several widgets refresh together. quickjs-kt keeps class
 * references for the whole process in native statics. Up to 1.1.0 two engines made or closed at the
 * same moment deleted one reference twice, and ART aborted the process; from 1.1.1 it sets each
 * reference once. [JsEngine] also makes and closes its engines one at a time. If that crash comes
 * back, this test takes the test process down.
 */
@RunWith(AndroidJUnit4::class)
class JsEnginesAtOnceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun manyRunsAtOnceKeepTheProcess() = runBlocking {
        val results = (0 until WORKERS).map { worker ->
            async(Dispatchers.Default) {
                (0 until RUNS).map { run ->
                    val host = HostApi(context, "t", scriptId = null, notifyEnabled = false)
                    JsEngine().run("$worker * 1000 + $run", "t", host, 5_000, repl = true)
                }
            }
        }.awaitAll()
        results.forEachIndexed { worker, runs ->
            assertEquals((0 until RUNS).map { "${worker * 1000 + it}" }, runs)
        }
    }

    private companion object {
        const val WORKERS = 16
        const val RUNS = 30
    }
}
