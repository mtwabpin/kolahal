// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.closeTasksOf
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.SharedFile
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Add to Notes ([ShareToNotesActivity]): a share's text and the selected text become a new note at
 * once, and the bar says "Saved to Notes" with Open, which opens the note in the Notes window; so does a
 * shared text file; an empty share saves nothing. Notes of the test hold [MARK].
 */
@RunWith(AndroidJUnit4::class)
class ShareToNotesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notes = NoteStore.get(context)
    private val made = mutableListOf<Uri>()

    private fun mine() = notes.all().filter { MARK in it.text }

    @Before
    fun setUp() = closeTasksOf(NotesActivity::class.java)

    @After
    fun tearDown() {
        closeTasksOf(NotesActivity::class.java)
        mine().forEach { notes.remove(it.id) }
        made.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
    }

    private fun share(action: String) = Intent(context, ShareToNotesActivity::class.java).setAction(action).setType("text/plain")

    @Test
    fun aSharedPageIsSavedAtOnceAndOpenOpensIt() {
        val intent = share(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_SUBJECT, "A page $MARK")
            .putExtra(Intent.EXTRA_TEXT, "  https://example.org/$MARK\n")
        ActivityScenario.launch<ShareToNotesActivity>(intent).use {
            val note = waitForValue("the note is saved") { mine().singleOrNull() }
            assertEquals("A page $MARK\nhttps://example.org/$MARK", note.text)
            // Newest first, as any new note.
            assertEquals(note.id, notes.all().first { !it.pinned }.id)
            compose.waitForText(ShareToNotesActivity.SAVED)
            compose.onNodeWithText("Open").performClick()
            resumed(NotesActivity::class.java)
            waitUntil("the bar's window is closed") { it.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
        }
    }

    /** The selection is saved, and nothing is given back: the other app's text stays as it was. */
    @Test
    fun selectedTextIsSavedAndLeftAsItWas() {
        val intent = share(Intent.ACTION_PROCESS_TEXT)
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "selected $MARK")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        ActivityScenario.launchActivityForResult<ShareToNotesActivity>(intent).use { scenario ->
            val note = waitForValue("the note is saved") { mine().singleOrNull() }
            assertEquals("selected $MARK", note.text)
            compose.waitForText(ShareToNotesActivity.SAVED)
            compose.onNodeWithText("Open").assertExists()
            // The bar goes by itself (its timer runs on the test's clock); nothing comes back for the selection.
            compose.mainClock.advanceTimeBy(10_000)
            val result = scenario.result
            assertEquals(Activity.RESULT_CANCELED, result.resultCode)
            assertNull(result.resultData?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT))
        }
    }

    @Test
    fun anEmptyShareSavesNothing() {
        val before = notes.all().size
        val intent = share(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, " \n ")
        ActivityScenario.launch<ShareToNotesActivity>(intent).use {
            compose.waitForText(ShareToNotesActivity.NOTHING_TO_SAVE)
            assertTrue(compose.onAllNodes(hasText("Open")).fetchSemanticsNodes().isEmpty())
            assertEquals(before, notes.all().size)
        }
    }

    /** A file in Downloads called [name], holding [bytes], and the share another app makes of it. */
    private fun shareFile(name: String, bytes: ByteArray): Intent {
        assumeTrue("the media store takes any file in Downloads from Android 10", Build.VERSION.SDK_INT >= 29)
        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            },
        )!!
        made += uri
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
        // As Android sends a share on: the file in the clip too, with the permission to read it.
        return share(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("", uri) }
    }

    /** A text file is a note under its name. */
    @Test
    fun aSharedTextFileIsSavedUnderItsName() {
        val name = "List $MARK ${System.nanoTime()}"
        ActivityScenario.launch<ShareToNotesActivity>(shareFile("$name.txt", "oat milk\r\neggs\r\n".toByteArray())).use {
            assertEquals("$name\noat milk\neggs", waitForValue("the note is saved") { mine().singleOrNull() }.text)
            compose.waitForText(ShareToNotesActivity.SAVED)
        }
    }

    /** What is no text isn't saved, and the bar says so. */
    @Test
    fun aFileThatIsNoTextSavesNothing() {
        val before = notes.all().size
        ActivityScenario.launch<ShareToNotesActivity>(shareFile("Photo ${System.nanoTime()}.txt", byteArrayOf(1, 0, 2, 0))).use {
            compose.waitForText(SharedFile.NOT_TEXT)
            assertTrue(compose.onAllNodes(hasText("Open")).fetchSemanticsNodes().isEmpty())
            assertEquals(before, notes.all().size)
        }
    }

    /** The bar goes by itself after a few seconds, and the window with it. */
    @Test
    fun theBarGoesByItself() {
        val intent = share(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "gone $MARK")
        ActivityScenario.launch<ShareToNotesActivity>(intent).use { scenario ->
            compose.waitForText(ShareToNotesActivity.SAVED)
            // The bar's timer is a delay in the composition, which runs on the test's clock: move it on.
            compose.mainClock.advanceTimeBy(10_000)
            waitUntil("the window is closed", ms = 15_000) {
                scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED
            }
        }
    }

    companion object {
        const val MARK = "sharetest"
    }
}
