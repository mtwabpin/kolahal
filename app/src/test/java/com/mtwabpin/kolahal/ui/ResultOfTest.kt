// REVIEWED: no
package com.mtwabpin.kolahal.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch

/** A read whose failure shows on screen ([resultOf]): canceled, it leaves the screen to the read that took its place. */
class ResultOfTest {
    @Test
    fun givesWhatWasReadOrWhyNot() = runBlocking {
        assertEquals("code", resultOf { "code" }.getOrNull())
        assertEquals("offline", resultOf<String> { throw IOException("offline") }.exceptionOrNull()?.message)
    }

    /** A download that blocks goes on after the cancellation, and may end well or badly. */
    @Test
    fun aCanceledReadGivesNothing() {
        for (fails in listOf(false, true)) runBlocking {
            var shown: Result<String>? = null
            val reading = CompletableDeferred<Unit>()
            val ends = CountDownLatch(1)
            val job = launch(Dispatchers.Default) {
                shown = resultOf {
                    withContext(Dispatchers.IO) {
                        reading.complete(Unit)
                        ends.await()
                        if (fails) throw IOException("offline")
                        "code"
                    }
                }
            }
            reading.await()
            job.cancel()
            ends.countDown()
            job.cancelAndJoin()
            assertNull("fails: $fails", shown)
        }
    }
}
