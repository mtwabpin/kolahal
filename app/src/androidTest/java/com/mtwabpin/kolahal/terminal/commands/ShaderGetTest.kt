// LAST_UPDATED: [2026-12-26 Sat 09:46]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.ListedShader
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.SharedShaderLists
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderUpdates
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.waitUntil
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `shader get` and `shader get --update`, and installing ([ShaderStore]), from a list kept as if just downloaded. Nothing goes online. */
@RunWith(AndroidJUnit4::class)
class ShaderGetTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders(emptyList())

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val lists = SharedShaderLists()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val commands = CommandRunner(context)

    private val code = "uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    private val glow = ListedShader("sg-glow", "Soft glow", "A glow", "ann", "1.0", code)
    private val later = ListedShader("sg-later", "Later", "", "di", "1.0", "$code\n// later", requires = "99.0")

    @After
    fun tearDown() {
        Shaders.remove(context, "sg-own")
    }

    /** Runs [line], whose work is in the background, and waits for the line that starts with [text]. */
    private fun run(line: String, text: String): LogEntry {
        val from = logs.maxId()
        commands.run(line)
        var found: LogEntry? = null
        waitUntil("a line '$text' after $line") {
            found = logs.recent(400, afterId = from).firstOrNull { StyledText.plain(it.text).startsWith(text) }
            found != null
        }
        return found!!
    }

    /** The list names each with a tap that installs it; one another source has first is called by its source. */
    @Test
    fun getListsTheSharedShaders() {
        lists.listed(glow, later)
        lists.listed(glow.copy(title = "Other glow"), source = lists.other)
        val from = logs.maxId()
        run("shader get", "sg-later needs Kolahal 99.0")
        waitUntil("the second source's") {
            logs.recent(400, afterId = from)
                .any { it.ctx.values[LogContext.COMMAND] == "shader get ${lists.other.name}/sg-glow" }
        }
        val first = logs.recent(400, afterId = from).first { it.text == "sg-glow" }
        assertEquals("shader get sg-glow", first.ctx.values[LogContext.COMMAND])
        assertEquals("Soft glow · v1.0 · by ann · A glow", first.ctx.values[LogContext.DESC])
    }

    /** What can't be installed says why; what is installed says so. */
    @Test
    fun getSaysWhyItDoesntInstall() {
        Shaders.save(context, "sg-own", code)
        lists.installed(glow)
        lists.listed(glow, later, glow.copy(name = "sg-own"))
        run("shader get sg-glow", "sg-glow is installed and up to date")
        run("shader get sg-later", "sg-later needs Kolahal 99.0 or newer")
        run("shader get sg-own", "You have your own shader named sg-own")
        val noSource = run("shader get nobody/here/sg-glow", "No source 'nobody/here'\n")
        assertEquals("plugin sources", noSource.ctx.values[LogContext.COPY])
        Shaders.save(context, "sg-glow", "$code\n// mine")
        val edited = run("shader get sg-glow", "You edited sg-glow\n")
        assertEquals(
            "You edited sg-glow\n'shader get sg-glow --replace' replaces it\n'shader save sg-glow' keeps a copy",
            StyledText.plain(edited.text),
        )
    }

    /** The list is read again first: a copy kept from before calls nothing up to date, and with no network Kolahal says so. */
    @Test
    fun getReadsTheListAgain() {
        lists.installed(glow)
        lists.offline = true
        val unread = run("shader get sg-glow", "Can't check sg-glow for an update")
        assertEquals("Can't check sg-glow for an update\nNo network", unread.text)
        lists.offline = false
        run("shader get sg-glow", "sg-glow is installed and up to date")
        val newer = glow.copy(version = "2.0", code = "$code\n// brighter")
        lists.serve(newer)
        run("shader get sg-glow", "Updated sg-glow to 2.0")
        assertEquals(newer.code, Shaders.source(context, "sg-glow"))
    }

    /** Only what was installed from a list is updated: a shader of the user's own isn't. */
    @Test
    fun updateNeedsAnInstalledShader() {
        Shaders.save(context, "sg-own", code)
        run("shader get --update", "No shader was installed with 'shader get'")
    }

    /** A list that can't be written leaves the one kept before as it was, and says why. */
    @Test
    fun aListThatCantBeKeptLeavesTheOneBefore() {
        lists.listed(glow)
        lists.serve(glow, later)
        // Something in the way of the file that the list is written to first.
        val part = File(context.filesDir, "script-catalog.json.part")
        assertTrue(File(part, "in-the-way").mkdirs())
        try {
            val listing = lists.catalog.listing(ScriptSources.DEFAULT, refresh = true)
            assertEquals(listOf("sg-glow"), listing.shaders.map { it.name })
            assertTrue(listing.error != null)
        } finally {
            part.deleteRecursively()
        }
        assertEquals(listOf("sg-glow", "sg-later"), lists.catalog.listing(ScriptSources.DEFAULT, refresh = true).shaders.map { it.name })
    }

    // ---- installing ------------------------------------------------------------------------

    private fun entry(name: String) = lists.store.cached().first { it.name == name }

    /** Installing saves the file and where it is from; removing it forgets that. */
    @Test
    fun removingForgetsWhereItIsFrom() {
        lists.installed(glow)
        assertEquals(code, Shaders.source(context, "sg-glow"))
        assertEquals(ScriptCatalog.State.INSTALLED, lists.store.state(entry("sg-glow")))
        assertEquals(ScriptCatalog.SOURCE, lists.store.installedFrom("sg-glow"))
        Shaders.remove(context, "sg-glow")
        assertNull(lists.store.recorded("sg-glow"))
        assertEquals(ScriptCatalog.State.NOT_INSTALLED, lists.store.state(entry("sg-glow")))
    }

    /** One from a list, edited too, leaves its photo for when it is installed again. The user's own takes its photo along. */
    @Test
    fun onlyTheUsersOwnTakesItsPhotoAlong() {
        fun photo(shader: String) = ShaderImages.save(
            context, shader, "photo", Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) },
        )
        try {
            lists.installed(glow)
            Shaders.save(context, "sg-glow", "$code\n// mine")
            Shaders.save(context, "sg-own", code)
            photo("sg-glow")
            photo("sg-own")
            run("shader rm sg-glow", "Uninstalled sg-glow")
            run("shader remove sg-own", "Removed your sg-own")
            assertTrue(ShaderImages.has(context, "sg-glow", "photo"))
            assertFalse(ShaderImages.has(context, "sg-own", "photo"))
        } finally {
            ShaderImages.removeAll(context, "sg-glow")
        }
    }

    /** The shaders a backup named: one comes, and a line says why each other doesn't. None is asked for again. */
    @Test
    fun aBackupsShaderThatIsRefusedIsNamed() {
        val before = lists.store.wanted()
        try {
            lists.listed(glow, later)
            Shaders.save(context, "sg-own", code)
            lists.store.want(listOf("sg-glow", "sg-later", "sg-own"))
            val from = logs.maxId()
            assertTrue(ShaderUpdates.installWanted(context))
            val said = logs.recent(400, afterId = from).map { StyledText.plain(it.text) }
            assertTrue("$said", "Not restored from your backup: sg-own\nYou have your own shader named sg-own" in said)
            assertTrue("$said", "Not restored from your backup: sg-later\nsg-later needs Kolahal 99.0" in said)
            assertTrue(Shaders.exists("sg-glow"))
            assertEquals(code, Shaders.source(context, "sg-own"))
            assertEquals(emptyList<String>(), lists.store.wanted())
            assertTrue(lists.store.wantedButTaken().isEmpty())
        } finally {
            lists.store.want(before)
        }
    }

    /** A file that can't be used, or that needs a newer Kolahal than its list says, isn't installed. */
    @Test
    fun whatCantBeUsedIsntInstalled() {
        lists.listed(glow)
        val e = entry("sg-glow")
        val none = assertThrows(IllegalStateException::class.java) { lists.store.install(e, "half4 main() {}") }
        assertTrue(none.message, "uniform shader content" in none.message!!)
        assertThrows(IllegalStateException::class.java) { lists.store.install(e, "// @requires 99\n$code") }
        assertNull(Shaders.source(context, "sg-glow"))
        assertNull(lists.store.recorded("sg-glow"))
    }

    /** A new version that this phone can't draw isn't taken by hand either: the one at hand may be in use. */
    @Test
    fun aVersionThePhoneCantDrawIsntTaken() {
        lists.installed(glow)
        val broken = glow.copy(version = "2.0", code = "$code\nhalf4 more() { return nothing; }")
        lists.listed(broken)
        val e = entry("sg-glow")
        val why = assertThrows(IllegalStateException::class.java) { lists.store.install(e, broken.code) }
        assertTrue(why.message, why.message!!.startsWith("this phone can't draw the new version of sg-glow, so yours stays\n"))
        assertThrows(IllegalStateException::class.java) { lists.store.install(e, broken.code, replace = true) }
        assertEquals(code, Shaders.source(context, "sg-glow"))
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, lists.store.state(e))
    }

    /** The daily check downloads a version that this phone can't draw once; the next one it takes. */
    @Test
    fun aVersionThePhoneCantDrawIsDownloadedOnce() {
        lists.installed(glow)
        // Another file each time the test runs: the phone keeps which one it couldn't draw.
        val broken = glow.copy(version = "2.0", code = "$code\nhalf4 more() { return nothing; } // ${System.nanoTime()}")
        val reads = AtomicInteger()
        val reader = ScriptCatalog.reader!!
        ScriptCatalog.reader = { url ->
            if (url.endsWith("sg-glow.agsl")) reads.incrementAndGet()
            reader(url)
        }
        fun check() = ShaderUpdates.update(context, lists.catalog, lists.catalog.listing(ScriptSources.DEFAULT))
        lists.listed(broken)
        repeat(2) { assertTrue(check()) }
        assertEquals(1, reads.get())
        assertEquals(code, Shaders.source(context, "sg-glow"))
        assertEquals(broken.sha, lists.store.refused("sg-glow"))
        val next = glow.copy(version = "2.1", code = "$code\n// 2.1")
        lists.listed(next)
        assertTrue(check())
        assertEquals(2, reads.get())
        assertEquals(next.code, Shaders.source(context, "sg-glow"))
    }

    /** An edited copy stays until it may be replaced, and one of another source always. */
    @Test
    fun anEditedCopyStays() {
        lists.installed(glow)
        Shaders.save(context, "sg-glow", "$code\n// mine")
        val e = entry("sg-glow")
        assertThrows(IllegalStateException::class.java) { lists.store.install(e, code) }
        assertEquals("$code\n// mine", Shaders.source(context, "sg-glow"))
        lists.store.install(e, code, replace = true)
        assertEquals(code, Shaders.source(context, "sg-glow"))
        lists.listed(glow, source = lists.other)
        val theirs = lists.store.cached().first { it.source == lists.other.name }
        assertThrows(IllegalStateException::class.java) { lists.store.install(theirs, code, replace = true) }
    }

    /** A source's list for this version installs as any other, with each file read from the version's folder. */
    @Test
    fun aVersionsListReadsItsFilesFromItsFolder() {
        val folder = checkNotNull(ScriptSources.folderOf(BuildConfig.VERSION_NAME))
        lists.listed(glow, source = lists.other, folder = folder)
        val e = lists.store.cached().first { it.source == lists.other.name }
        assertEquals(folder, e.folder)
        assertEquals(
            "${lists.other.base}$folder/shaders/sg-glow/sg-glow.agsl",
            lists.catalog.address(e, e.path)
        )
        lists.store.install(e, code)
        assertEquals(code, Shaders.source(context, "sg-glow"))
        assertEquals(lists.other.name, lists.store.installedFrom("sg-glow"))
    }

    /** The scripts of a list with shaders are read as ever, and the shaders of one with scripts. A `sets` beside them, which Lab once read, is ignored. */
    @Test
    fun oneListHasBoth() {
        val script = """{"name":"sg-script","lang":"lua","path":"scripts/sg-script/sg-script.lua","sha256":"${"d".repeat(64)}"}"""
        lists.listed(glow)
        lists.catalog.keep(
            ScriptSources.DEFAULT,
            """{"format":1,"scripts":[$script],"shaders":[${glow.json()},{"name":"../x"}],""" +
                    """"sets":[{"name":"calm","title":"A calm home","shader":"sg-glow","plugins":["sg-script"]}]}"""
        )
        val listing = lists.catalog.kept().first { it.source == ScriptSources.DEFAULT }
        assertEquals(listOf("sg-script"), listing.entries.map { it.name })
        assertEquals(listOf("sg-glow"), listing.shaders.map { it.name })
    }
}
