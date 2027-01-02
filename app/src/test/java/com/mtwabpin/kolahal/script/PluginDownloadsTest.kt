// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.PluginDownloads.Data
import com.mtwabpin.kolahal.script.PluginDownloads.Progress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the bars say while a plugin is installed or updated ([PluginDownloads]), and while its next data comes ([ComingData]). */
class PluginDownloadsTest {
    private class Listed(override val name: String, override val title: String = name) : ScriptSources.Listed {
        override val source = "own/list"
        override val desc = ""
        override val author = ""
        override val version = "1"
        override val tags = emptyList<String>()
        override val requires: String? = null
        override val folder: String? = null
    }

    @Test
    fun theLineSaysHowMuchOfIt() {
        val half = Progress("Learn", done = 12_000_000, total = 28_000_000)
        assertEquals("Downloading", half.verb)
        assertEquals("12 MB / 28 MB", half.amount)
        assertEquals("12 MB / 28 MB  42%", half.figures)
        assertEquals("more than the list says is all of it", "28 MB / 28 MB  100%", half.copy(done = 30_000_000).figures)
        val begins = Progress("Learn")
        assertEquals("nothing is known yet", "", begins.figures)
        assertNull(begins.filled)
        val after = half.copy(settingUp = true, share = 0.5f)
        assertEquals("Setting up", after.verb)
        assertEquals("50%", after.figures)
        assertEquals("", after.copy(share = null).figures)
    }

    @Test
    fun itShowsWhileItGoesOnAndIsGoneAfter() = runBlocking {
        val e = Listed("learn", "Learn")
        fun now() = PluginDownloads.all.value[e.key]
        val got = PluginDownloads.following(e) { track ->
            assertEquals(Progress("Learn"), now())
            track.expect(10)
            track.expect(30)
            track.add(10)
            assertEquals(Progress("Learn", 10, 40), now())
            assertEquals(10L, track.done)
            "done"
        }
        assertEquals("done", got)
        assertNull(now())
        runCatching { PluginDownloads.following(e) { error("no connection") } }
        assertNull("also after one that failed", now())
    }

    @Test
    fun theMessageSaysWhatBecameOfItsData() {
        assertNull(PluginDownloads.said(Data.READY, "learn", update = false))
        assertNull(PluginDownloads.said(Data.NONE, "learn", update = true))
        assertEquals("Its data is downloaded once there is a network", PluginDownloads.said(Data.WAITS, "learn", update = false))
        for (update in listOf(true, false)) assertTrue(PluginDownloads.said(Data.FAILED, "learn", update)!!.endsWith("\n'gui learn' tries again"))
    }

    private fun coming(now: PluginSetups.Now, step: SetupStep? = null, failed: String? = null, bytes: Long = 15_000_000, again: Boolean = false) =
        ComingData.of(now, step, failed, bytes, again)

    @Test
    fun aPageSaysWhereItsNextDataIs() {
        val loading = SetupStep(SetupStep.DOWNLOADING, 6_000_000.0, 15_000_000.0, bytes = true)
        assertEquals(ComingData("Downloading update", "6 MB / 15 MB", going = true, share = 0.4f), coming(PluginSetups.Now.WORKING, loading))
        assertEquals("before the first bytes", ComingData("Downloading update", going = true), coming(PluginSetups.Now.WORKING))
        // A plugin may call a step of its own Downloading: its numbers are no bytes.
        assertEquals(ComingData("Setting up the update", going = true, share = 0.3f), coming(PluginSetups.Now.WORKING, SetupStep("Downloading", 3.0, 10.0)))
        assertEquals("Downloading data", coming(PluginSetups.Now.WORKING, loading, again = true).text)
    }

    /** Whatever keeps it from coming, there is a button that starts it at once. */
    @Test
    fun whenItDoesntComeItSaysWhyAndCanBeStarted() {
        assertEquals(ComingData("This update needs 15 MB of downloads", button = "Download"), coming(PluginSetups.Now.NONE))
        assertEquals(ComingData("No room", button = "Try again"), coming(PluginSetups.Now.NONE, failed = "No room"))
        assertEquals("Try now", coming(PluginSetups.Now.WAITING).button)
        assertEquals("Set up", coming(PluginSetups.Now.NONE, bytes = 0).button)
        for (now in listOf(PluginSetups.Now.NONE, PluginSetups.Now.WAITING)) for (bytes in listOf(0L, 5L)) for (again in listOf(true, false))
            assertTrue(coming(now, bytes = bytes, again = again).let { it.button != null && !it.going })
    }
}
