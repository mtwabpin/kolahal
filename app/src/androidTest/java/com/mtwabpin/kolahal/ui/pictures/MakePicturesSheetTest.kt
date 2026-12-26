// LAST_UPDATED: [2026-12-26 Sat 11:51]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.Left
import com.mtwabpin.kolahal.pictures.MadePictures
import com.mtwabpin.kolahal.pictures.PicturesStatus
import com.mtwabpin.kolahal.terminal.PictureAsks
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Make pictures on the phone ([MakePicturesHost]), and the question a computer's request opens ([PluginPicturesActivity]). */
@RunWith(AndroidJUnit4::class)
class MakePicturesSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val logLines = LogLinesSince()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)

    @Before
    fun setUp() {
        removeIt()
        scripts.create(NAME, ScriptLang.LUA, TALLY).let { scripts.setEnabled(it.id, true) }
    }

    @After
    fun removeIt() {
        PictureAsks.clear()
        for (name in listOf(NAME, SLOW)) scripts.byName(name)?.let { scripts.delete(it.id) }
    }

    @Test
    fun thePageIsThereAndWhatIsMissingIsSaid() {
        compose.setContent { MakePicturesHost() }
        compose.runOnUiThread { PictureAsks.show(NAME) }
        compose.waitForNode(hasTestTag(PICTURES_SHEET_TAG))
        compose.waitForNode(hasTestTag(pictureTag("page-1.webp")), ms = 60_000)
        compose.onNodeWithText("$NAME.lua · v1.2").assertIsDisplayed()
        // Its widget is on no page, and has its pictures all the same. It never ran as a command.
        for (name in listOf("widget-1.webp", "widget-2.webp")) compose.onNodeWithTag(pictureTag(name)).assertExists()
        compose.onNodeWithText("Nothing that $NAME printed is in the log. Run it so that it prints something to have a picture of that.").assertExists()
        for (button in listOf(PICTURES_SHARE_TAG, PICTURES_SAVE_TAG)) compose.onNodeWithTag(button).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        // A tap opens it whole, and a tap there closes it.
        compose.onNodeWithTag(pictureTag("page-1.webp")).performClick()
        compose.onNodeWithContentDescription("The picture").assertExists().performClick()
        compose.onNodeWithContentDescription("The picture").assertDoesNotExist()
        // With all taken out, there is nothing to share.
        for (name in listOf("widget-2", "widget-1", "page-1")) {
            compose.onNodeWithContentDescription("Remove $name").performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag(pictureTag("$name.webp")).fetchSemanticsNodes().isEmpty() }
        }
        compose.onNodeWithTag(PICTURES_SAVE_TAG).assertDoesNotExist()
    }

    /** As it is on this phone (`--as-is`): it asks, and Cancel is an answer that the computer reads. */
    @Test
    fun aComputersRequestAsksAndCanBeCancelled() {
        val files = MadePictures(context)
        val intent = Intent(context, PluginPicturesActivity::class.java).putExtra("plugin", NAME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<PluginPicturesActivity>(intent).use {
            compose.waitForText("Make pictures of Tally?")
            assertEquals(PicturesStatus.State.ASKING, files.status(NAME).state)
            compose.onNodeWithTag(PICTURES_AGREE_TAG).assertIsDisplayed()
            compose.onNodeWithTag(PICTURES_CANCEL_TAG).performClick()
            waitUntil("it is cancelled") { files.status(NAME).state == PicturesStatus.State.CANCELLED }
        }
    }

    @Test
    fun aComputerGetsThePicturesAfterTheTap() {
        val files = MadePictures(context)
        val intent = Intent(context, PluginPicturesActivity::class.java).putExtra("plugin", NAME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<PluginPicturesActivity>(intent).use {
            compose.waitForText("Make pictures of Tally?")
            Thread.sleep(500)
            compose.onNodeWithTag(PICTURES_AGREE_TAG).performClick()
            waitUntil("the pictures are made: ${files.status(NAME)}", ms = 90_000) { files.status(NAME).state == PicturesStatus.State.DONE }
        }
        assertEquals(listOf("page-1.webp", "widget-1.webp", "widget-2.webp"), files.status(NAME).pictures)
        assertTrue(files.ready(NAME).length() > 0)
        files.ready(NAME).delete()
    }

    /** A plugin the computer sent, in a run that takes long: a second request is refused, and Cancel ends the run and takes the plugin away. */
    @Test
    fun aRunIsRefusedToASecondRequestAndCanBeCancelled() {
        val files = MadePictures(context)
        ZipOutputStream(files.sent(SLOW).outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("$SLOW.lua"))
            zip.write("-- @title Slow\n-- @command\nsleep(30000)\nlog('done')".toByteArray())
            zip.closeEntry()
        }
        val intent = Intent(context, PluginPicturesActivity::class.java).putExtra("plugin", SLOW).putExtra("sample", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<PluginPicturesActivity>(intent).use {
            compose.waitForText("Make pictures of Slow?")
            Thread.sleep(500)
            compose.onNodeWithTag(PICTURES_AGREE_TAG).performClick()
            waitUntil("it is there for its pictures", ms = 20_000) { scripts.byName(SLOW)?.enabled == true }
            assertEquals(PicturesStatus.State.WORKING, files.status(SLOW).state)
            context.startActivity(intent)
            waitUntil("the second request is refused") { files.status(SLOW) == PicturesStatus(PicturesStatus.State.FAILED, MadePictures.busy(SLOW)) }
            waitUntil("the first one goes on", ms = 15_000) { files.status(SLOW).state == PicturesStatus.State.WORKING }
            // The second request took the first one's window with it, and shows that run.
            compose.waitForNode(hasTestTag(PICTURES_CANCEL_TAG))
            Thread.sleep(500)
            compose.onNodeWithTag(PICTURES_CANCEL_TAG).assertHeightIsAtLeast(48.dp).performClick()
            waitUntil("it is cancelled") { files.status(SLOW).state == PicturesStatus.State.CANCELLED }
        }
        assertNull(scripts.byName(SLOW))
        assertFalse(Left.file(context).exists())
        assertFalse(files.ready(SLOW).exists())
    }

    /** The zips go after ten minutes, and at a start all that were made before it. One just sent stays: it may have started Kolahal. */
    @Test
    fun theZipsDontStay() {
        val files = MadePictures(context)
        val now = System.currentTimeMillis()
        val zips = listOf(files.sent(SLOW), files.ready(SLOW))
        try {
            zips.forEach { it.writeText("PK") }
            files.deleteOld()
            assertEquals(listOf(true, true), zips.map { it.exists() })
            files.deleteOld(startedAt = now + 60_000)
            assertEquals(listOf(true, false), zips.map { it.exists() })
            zips.forEach { it.writeText("PK"); it.setLastModified(now - MadePictures.KEEP_MS - 1_000) }
            files.deleteOld()
            assertEquals(listOf(false, false), zips.map { it.exists() })
        } finally {
            zips.forEach { it.delete() }
        }
    }

    private companion object {
        const val NAME = "makepicturestest"
        const val SLOW = "makepicturesslow"
    }
}
