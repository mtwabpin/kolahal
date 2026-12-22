// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginShare
import com.mtwabpin.kolahal.script.ShareTargets
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Kolahal plugin in the share menu ([ShareToPluginActivity]): the entry shows while a plugin takes the
 * kind, only a tap in the sheet runs one, the run gets the share, and an intent that names what the
 * other app may not read is refused.
 */
@RunWith(AndroidJUnit4::class)
class ShareToPluginTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val logLines = LogLinesSince()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    @Before
    @After
    fun removeScripts() {
        scripts.all().filter { it.name.startsWith(NAME) }.forEach { scripts.delete(it.id) }
        ShareTargets.syncNow(context)
    }

    private fun plugin(code: String, name: String = NAME): Script {
        val s = scripts.create(name, ScriptLang.LUA, code)
        scripts.setEnabled(s.id, true)
        return scripts.byId(s.id)!!
    }

    private fun lines(name: String = NAME) = logs.recent(400, afterId = logLines.start).filter { it.source == name }.map { it.text }

    private fun text(words: String) = Intent(context, ShareToPluginActivity::class.java)
        .setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)

    private fun picture(uri: Uri) = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)

    private fun entryOn(name: String) =
        context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, name)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    @Test
    fun theEntryShowsWhileAPluginThatIsOnTakesTheKind() {
        val s = plugin("-- @share image\nlog('x')")
        waitUntil("the entry for pictures is on") { entryOn(ShareTargets.IMAGE) }
        scripts.setEnabled(s.id, false)
        waitUntil("it is off again") { !entryOn(ShareTargets.IMAGE) }
    }

    @Test
    fun aTapRunsThePluginWithTheShare() {
        plugin("-- @share link\nlog(event.name .. ' ' .. event.kind .. ' ' .. event.url)")
        ActivityScenario.launch<ShareToPluginActivity>(text("See https://example.com/a")).use {
            compose.waitForText(NAME)
            // The sheet for a single plugin too: nothing runs before the tap.
            stays("nothing runs by itself") { lines().isEmpty() }
            compose.onNodeWithText(NAME).performClick()
            waitUntil("it ran", ms = 30_000) { "share link https://example.com/a" in lines() }
        }
        waitUntil("the hand-over is gone") { File(context.cacheDir, "plugin-shares").listFiles().orEmpty().isEmpty() }
    }

    @Test
    fun aPluginSwitchedOffWhileTheSheetIsOpenDoesNotRun() {
        val s = plugin("-- @share text\nlog('ran')")
        ActivityScenario.launch<ShareToPluginActivity>(text("words")).use {
            compose.waitForText(NAME)
            Thread.sleep(ShareToPluginActivity.SETTLE_MS + 100)
            scripts.setEnabled(s.id, false)
            compose.onNodeWithText(NAME).performClick()
            stays("it doesn't run") { lines().isEmpty() }
        }
    }

    /** Only a picture that came with Android's permission, and never one of Kolahal's own. */
    @Test
    fun anAddressTheOtherAppMayNotReadIsRefused() {
        val other = Uri.parse("content://com.example.other/1")
        // Named, but not given.
        assertNull(PluginShare.picture(context, picture(other)))
        assertNull(PluginShare.picture(context, given(picture(other), Uri.parse("content://com.example.other/2"))))
        assertNotNull(PluginShare.picture(context, given(picture(other), other)))
        for (own in listOf(
            "content://${context.packageName}.fileprovider/x",
            "content://0@${context.packageName}.pictures/x",
            "file://${context.filesDir}/x",
            "android.resource://${context.packageName}/1",
        )) Uri.parse(own).let { assertNull(own, PluginShare.picture(context, given(picture(it), it))) }
        // Of another type.
        assertNull(PluginShare.item(context, Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, "text")))
        assertNull(PluginShare.item(context, Intent(Intent.ACTION_VIEW).putExtra(Intent.EXTRA_TEXT, "words")))
    }

    private fun given(intent: Intent, uri: Uri) = intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri("", uri) }

    @Test
    fun whatIsNoPictureIsNotHandedOver() {
        val item = PluginShare.Item(null, null, null, picture = true)
        val refused = runCatching { PluginShare.handOver(context, item, "image") { it.writeText("no picture") } }.exceptionOrNull()
        assertTrue(refused is PluginShare.Problem)
        val token = PluginShare.handOver(context, item, "image") { file ->
            file.outputStream().use {
                android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        assertEquals("image/png", PluginShare.open(context, token)?.type)
        PluginShare.drop(context, token)
        assertNull(PluginShare.open(context, token))
        assertNull(PluginShare.open(context, "../databases"))
    }

    companion object {
        const val NAME = "sharetest"
    }
}
