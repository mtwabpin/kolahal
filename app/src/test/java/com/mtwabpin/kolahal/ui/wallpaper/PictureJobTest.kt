// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The drawing that the picture composer's page knows of ([launchAs]). */
class PictureJobTest {
    /** Save, Back while it is drawn, and Save again before the first drawing has stopped. */
    @Test
    fun aCancelledDrawingLeavesTheNextOneItsPlace() {
        runBlocking {
            val drawing = mutableStateOf<Job?>(null)
            val slow = CompletableDeferred<Unit>()
            launchAs(drawing) { withContext(NonCancellable) { slow.await() } }
            val first = drawing.value!!
            yield()
            first.cancel()
            drawing.value = null

            val end = CompletableDeferred<Unit>()
            launchAs(drawing) { end.await() }
            val second = drawing.value!!
            slow.complete(Unit)
            first.join()
            assertSame(second, drawing.value)
            end.complete(Unit)
            second.join()
            assertNull(drawing.value)
        }
    }
}
