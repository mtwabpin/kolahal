// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.control.WallpaperMatch
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * A plugin's folder, saved answers and `wallpaper.set`, from both languages: files in a folder behind a provider of
 * the test's own ([TestFolder]), and requests to a server on this phone. What must never happen is tested as much as
 * what must: a file outside the folder, a part left behind, and a run's own file after the run.
 */
@RunWith(AndroidJUnit4::class)
class PluginFolderRunTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(app)
    private val base = File(app.cacheDir, "bk-plugin-folder")
    private val cache = File(app.cacheDir, "plugin-files")
    private lateinit var folder: TestFolder

    private val png = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }.compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before
    fun setUp() {
        // ContentResolver.wrap, which TestFolder needs, came with Android 10.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        base.deleteRecursively()
        folder = TestFolder(app, File(base, "folder").apply { mkdirs() })
        File(base, "outside.txt").writeText("not yours")
    }

    @After
    fun tearDown() {
        scripts.all().filter { it.name.startsWith("pf-") }.forEach { scripts.delete(it.id) }
        base.deleteRecursively()
    }

    /** One request as the server got it. */
    private class Got(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

    /** A web server on this phone. [answer] writes the whole answer; each connection has a thread, as one may stall. */
    private class Server(private val answer: (Got, OutputStream) -> Unit) : AutoCloseable {
        private val socket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}"
        val got = LinkedBlockingQueue<Got>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        // The run may hang up in the middle, which is no failure of the server's.
                        runCatching {
                            client.use { c ->
                                val request = read(BufferedInputStream(c.getInputStream()))
                                got += request
                                c.getOutputStream().let { answer(request, it); it.flush() }
                            }
                        }
                    }
                }
            }
        }

        private fun read(input: BufferedInputStream): Got {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) {
                val b = input.read()
                if (b < 0) break
                head.append(b.toChar())
            }
            val lines = head.trim().lines()
            val headers = lines.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
            var at = 0
            while (at < body.size) {
                val n = input.read(body, at, body.size - at)
                if (n < 0) break
                at += n
            }
            val (method, path) = lines.first().split(' ')
            return Got(method, path, headers, body)
        }

        override fun close() = socket.close()
    }

    private fun OutputStream.answer(status: String, type: String, body: ByteArray, length: Long? = body.size.toLong()) {
        write("HTTP/1.1 $status\r\nContent-Type: $type\r\n${length?.let { "Content-Length: $it\r\n" }.orEmpty()}Connection: close\r\n\r\n".toByteArray())
        write(body)
        flush()
    }

    private fun picture() = Server { _, out -> out.answer("200 OK", "image/png", png) }

    private fun head(lang: ScriptLang, uses: String) = (if (lang == ScriptLang.LUA) "--" else "//") + " @uses $uses\n"

    /** A saved plugin that is on, with [uses]. Its files are allowed, in the test's folder, unless [withFolder] is false. */
    private fun plugin(lang: ScriptLang, uses: String = "files", withFolder: Boolean = true): Script {
        val name = "pf-" + lang.name.lowercase()
        scripts.byName(name)?.let { scripts.delete(it.id) }
        val script = scripts.create(name, lang, head(lang, "internet, $uses") + "http.get")
        if (withFolder) {
            PluginFolders.remember(app, script.id, folder.tree)
            scripts.setAccess(script.id, "files", true)
        }
        return scripts.byId(script.id)!!
    }

    private fun host(script: Script, started: Boolean = true) =
        HostApi(folder.context, script.name, script.id, notifyEnabled = false, interactive = started, grants = script.grants)

    /** Runs [code] as [script], and ends the run as the worker does. What it returned, or its error. */
    private fun run(script: Script, code: String, host: HostApi = host(script), timeoutMs: Long = 10_000): Result<String?> = try {
        runCatching { runBlocking { ScriptEngine.forLang(script.lang).run(code, script.name, host, timeoutMs, false) } }
    } finally {
        host.finish()
        assertEquals("the run's own files are gone", emptyList<String>(), cache.list().orEmpty().toList())
    }

    private fun assertFails(expected: String, result: Result<String?>) {
        val message = result.exceptionOrNull()?.message
        assertTrue("expected \"$expected\", got ${result.getOrNull()} / $message", message.orEmpty().contains(expected))
    }

    private fun inFolder() = folder.dir.list().orEmpty().sorted()

    /** Each language with its own code for the same thing. */
    private fun both(lua: String, js: String, block: (ScriptLang, String) -> Unit) {
        block(ScriptLang.LUA, lua)
        block(ScriptLang.JS, js)
    }

    // ---- files.* -------------------------------------------------------------------------

    @Test
    fun filesAreWrittenListedReadAndDeleted() = both(
        """
        files.write("b.txt", "first and longer")
        files.write("b.txt", "é日🙂")
        files.write("a.txt", "")
        local l = files.list()
        local out = #l .. " " .. l[1].name .. " " .. l[2].name .. " " .. string.format("%d %d", l[1].size, l[2].size)
        out = out .. " " .. tostring(l[1].changed > 1700000000 and l[1].changed < 100000000000) .. " " .. files.read("b.txt")
        return out .. " " .. tostring(files.delete("a.txt")) .. " " .. tostring(files.delete("a.txt"))
        """.trimIndent(),
        """
        files.write("b.txt", "first and longer");
        files.write("b.txt", "é日🙂");
        files.write("a.txt", "");
        const l = files.list();
        let out = l.length + " " + l[0].name + " " + l[1].name + " " + l[0].size + " " + l[1].size;
        out += " " + (l[0].changed > 1700000000 && l[0].changed < 100000000000) + " " + files.read("b.txt");
        return out + " " + files.delete("a.txt") + " " + files.delete("a.txt");
        """.trimIndent(),
    ) { lang, code ->
        assertEquals("$lang", "2 a.txt b.txt 0 9 true é日🙂 true false", run(plugin(lang), code).getOrThrow())
        assertEquals(listOf("b.txt"), inFolder())
        assertTrue(File(folder.dir, "b.txt").delete())
    }

    /** A crafted name reaches nothing outside the folder, whichever call it is given to. */
    @Test
    fun noNameLeavesTheFolder() {
        File(folder.dir, "inside").mkdirs()
        File(folder.dir, "inside/deep.txt").writeText("deep")
        File(folder.dir, ".hidden").writeText("hidden")
        for (lang in ScriptLang.entries) {
            val script = plugin(lang)
            for (name in listOf("../outside.txt", "..", "inside/deep.txt", ".hidden", "/etc/hosts", "root/../outside.txt", "")) {
                for (call in listOf("files.read('$name')", "files.write('$name', 'x')", "files.delete('$name')")) {
                    val message = run(script, call).exceptionOrNull()?.message.orEmpty()
                    assertTrue("$lang $call: $message", "file name" in message || "A file needs a name" in message)
                }
            }
            assertFails("There is no file inside", run(script, "files.read('inside')"))
            assertFails("inside is a folder there", run(script, "files.write('inside', 'x')"))
            val count = if (lang == ScriptLang.LUA) "return tostring(#files.list())" else "return String(files.list().length);"
            assertEquals("folders and hidden files aren't listed", "0", run(script, count).getOrThrow())
        }
        assertEquals("not yours", File(base, "outside.txt").readText())
        assertEquals("deep", File(folder.dir, "inside/deep.txt").readText())
        assertEquals(listOf(".hidden", "inside"), inFolder())
    }

    @Test
    fun whatIsNotTextOrTooLongIsNotRead() {
        File(folder.dir, "a.png").writeBytes(png)
        File(folder.dir, "long.txt").writeText("x".repeat(PluginFiles.MAX_TEXT.toInt() + 1))
        for (lang in ScriptLang.entries) {
            assertFails("a.png isn't text", run(plugin(lang), "files.read('a.png')"))
            assertFails("long.txt is over 4 MB", run(plugin(lang), "files.read('long.txt')"))
            assertFails("There is no file report.pdf", run(plugin(lang), "files.read('report.pdf')"))
        }
    }

    /** A folder whose app can't rename still takes files, and what a killed run left there goes. */
    @Test
    fun aFolderThatCantRenameAndALeftPart() {
        folder.renames = false
        File(folder.dir, PluginFiles.PART + "9").writeText("half")
        File(folder.dir, "a.txt").writeText("old")
        run(plugin(ScriptLang.LUA), "files.write('a.txt', 'new')").getOrThrow()
        assertEquals("new", File(folder.dir, "a.txt").readText())
        assertEquals(listOf("a.txt"), inFolder())
    }

    // ---- when it can't have the folder -----------------------------------------------------

    /** Each reason is an error that the plugin can catch and go on from; not caught, it stops the run with a tap that helps. */
    @Test
    fun aPluginCanGoOnWithoutItsFolder() = both(
        "local ok, e = pcall(files.list)\nreturn tostring(ok) .. ' ' .. tostring(e):match('[^\\n]*')",
        "try { files.list(); return 'true'; } catch (e) { return 'false ' + e.message.split('\\n')[0]; }",
    ) { lang, code ->
        val script = plugin(lang)
        fun check(reason: String, tap: String) {
            val now = scripts.byId(script.id)!!
            val caught = run(now, code).getOrThrow().orEmpty()
            assertTrue("$lang: $caught", caught.startsWith("false") && caught.endsWith(reason))
            val host = host(now)
            val error = run(now, "files.list()", host).exceptionOrNull()
            assertNotNull(error)
            val outcome = runOutcome(now.name, error!!, host.stoppedBy, repl = false, redact = { it }, errorLine = { null })
            assertTrue(outcome.line, outcome.line.startsWith("${now.name}: ${reason.replaceFirstChar { it.lowercase() }}\nTap to "))
            assertEquals(tap, outcome.extra["run"])
        }
        folder.lost = true
        check("Its folder can't be opened", "gui plugins ${script.name}")
        folder.lost = false
        PluginFolders.clear(app, script.id)
        check("This plugin has no folder yet", "gui plugins ${script.name}")
        scripts.setAccess(script.id, "files", false)
        check("Files are off for this plugin", "plugin allow ${script.name} files")
    }

    @Test
    fun withoutItsLineItIsAnError() {
        for (lang in ScriptLang.entries) {
            val script = plugin(lang, uses = "wallpaper", withFolder = false)
            assertFails("files.list needs a `${ScriptCheck.usesLine(lang, "files")}` line", run(script, "files.list()"))
        }
    }

    /** The switch and the folder are given up together, and both go with the plugin. The files stay. */
    @Test
    fun whenTheFolderIsGivenUp() {
        File(folder.dir, "mine.txt").writeText("mine")
        fun has(script: Script) = PluginFolders.of(app, script.id) != null

        val off = plugin(ScriptLang.LUA)
        assertTrue(has(off))
        assertTrue(PluginFolders.uses(app, folder.tree))
        scripts.setAccess(off.id, "files", false)
        assertFalse(has(off))
        assertFalse(PluginFolders.uses(app, folder.tree))

        val edited = plugin(ScriptLang.LUA)
        scripts.saveCode(edited.id, "-- @uses files\nreturn 2", byUser = true)
        assertTrue(has(edited))
        scripts.saveCode(edited.id, "return 2", byUser = true)
        assertFalse(has(edited))

        val deleted = plugin(ScriptLang.LUA)
        scripts.delete(deleted.id)
        assertFalse(has(deleted))

        val restored = plugin(ScriptLang.LUA)
        PluginFolders.clear(app, restored.id)
        assertFalse(has(restored))
        assertEquals("mine", File(folder.dir, "mine.txt").readText())
    }

    /** On, saved by you, or allowed with everything else: a plugin never gets its files without a folder. */
    @Test
    fun filesAreNotAllowedOnTheirOwn() {
        val script = scripts.create("pf-new", ScriptLang.LUA, "-- @uses files, wallpaper\nreturn 1")
        assertNull(scripts.byId(script.id)!!.access["files"])
        assertEquals(true, scripts.byId(script.id)!!.access["wallpaper"])
        scripts.setEnabled(script.id, true, grant = true)
        scripts.saveCode(script.id, "-- @uses files, wallpaper, notes\nreturn 1", byUser = true)
        assertNull(scripts.byId(script.id)!!.access["files"])
    }

    // ---- saved answers -------------------------------------------------------------------

    /** Saved for the run, sent on with its type and length, and gone after. It needs no permission. */
    @Test
    fun anAnswerSavedForTheRunCanBeSent() = picture().use { server ->
        both(
            """
            local r = http.request{ url = "${server.url}/a", save = true }
            local up = http.request{ url = "${server.url}/up", method = "PUT", file = r.file }
            return tostring(r.ok) .. " " .. string.format("%d", r.size) .. " [" .. r.body .. "] " .. r.headers["content-type"] .. " " .. up.status
            """.trimIndent(),
            """
            const r = await http.request({ url: "${server.url}/a", save: true });
            const up = await http.request({ url: "${server.url}/up", method: "PUT", file: r.file });
            return r.ok + " " + r.size + " [" + r.body + "] " + r.headers["content-type"] + " " + up.status;
            """.trimIndent(),
        ) { lang, code ->
            val script = plugin(lang, uses = "wallpaper", withFolder = false)
            assertEquals("$lang", "true ${png.size} [] image/png 200", run(script, code).getOrThrow())
            assertEquals("/a", server.got.poll(5, TimeUnit.SECONDS)?.path)
            val up = server.got.poll(5, TimeUnit.SECONDS)!!
            assertEquals("PUT", up.method)
            assertEquals("image/png", up.headers["content-type"])
            assertEquals(png.size.toString(), up.headers["content-length"])
            assertArrayEquals(png, up.body)
        }
    }

    @Test
    fun anAnswerSavedWithANameIsInTheFolder() = picture().use { server ->
        both(
            """
            local r = http.request{ url = "${server.url}/a", save = "photo.png" }
            http.request{ url = "${server.url}/up", method = "POST", file = r.file, contentType = "image/x-test" }
            return r.file .. " " .. string.format("%d", r.size)
            """.trimIndent(),
            """
            const r = await http.request({ url: "${server.url}/a", save: "photo.png" });
            await http.request({ url: "${server.url}/up", method: "POST", file: r.file, contentType: "image/x-test" });
            return r.file + " " + r.size;
            """.trimIndent(),
        ) { lang, code ->
            File(folder.dir, "photo.png").writeText("the old one")
            assertEquals("$lang", "photo.png ${png.size}", run(plugin(lang), code).getOrThrow())
            assertArrayEquals(png, File(folder.dir, "photo.png").readBytes())
            assertEquals(listOf("photo.png"), inFolder())
            server.got.poll(5, TimeUnit.SECONDS)
            val up = server.got.poll(5, TimeUnit.SECONDS)!!
            assertEquals("image/x-test", up.headers["content-type"])
            assertArrayEquals(png, up.body)
        }
    }

    /** An answer that isn't ok is no file: its text is in `body`, and the file there stays. */
    @Test
    fun anAnswerThatIsNotOkIsNotSaved() = Server { _, out -> out.answer("404 Not Found", "text/plain", "no such picture".toByteArray()) }.use { server ->
        both(
            "local r = http.request{ url = '${server.url}', save = 'photo.png' }\nreturn r.status .. ' ' .. r.body .. ' ' .. tostring(r.file) .. ' ' .. tostring(r.size)",
            "const r = await http.request({ url: '${server.url}', save: 'photo.png' });\nreturn r.status + ' ' + r.body + ' ' + (r.file ?? 'nil') + ' ' + (r.size ?? 'nil');",
        ) { lang, code ->
            File(folder.dir, "photo.png").writeText("the old one")
            assertEquals("$lang", "404 no such picture nil nil", run(plugin(lang), code).getOrThrow())
            assertEquals("the old one", File(folder.dir, "photo.png").readText())
        }
    }

    /** Without save or file, a request answers as it always did. */
    @Test
    fun anOrdinaryRequestIsAsBefore() = Server { got, out -> out.answer("200 OK", "text/plain; charset=utf-8", "é ${got.method}".toByteArray()) }.use { server ->
        both(
            "local r = http.request{ url = '${server.url}', method = 'POST', body = { a = 1 }, save = false }\nreturn r.body .. ' ' .. tostring(r.file) .. ' ' .. tostring(r.size)",
            "const r = await http.request({ url: '${server.url}', method: 'POST', body: { a: 1 }, save: false });\nreturn r.body + ' ' + ('file' in r ? 'file' : 'nil') + ' ' + ('size' in r ? 'size' : 'nil');",
        ) { lang, code ->
            assertEquals("$lang", "é POST nil nil", run(plugin(lang, uses = "wallpaper", withFolder = false), code).getOrThrow())
            val got = server.got.poll(5, TimeUnit.SECONDS)!!
            assertEquals("application/json; charset=utf-8", got.headers["content-type"])
            assertTrue(String(got.body).replace(".0", "").replace(" ", "") == "{\"a\":1}")
        }
    }

    /** What can't work is said before anything is sent. */
    @Test
    fun aRequestThatCantSaveOrSendIsNotSent() = picture().use { server ->
        fun request(rest: String) = "http.request{ url = '${server.url}', $rest }"
        val plain = plugin(ScriptLang.LUA)
        assertFails("A file name can't have /", run(plain, request("save = '../outside.txt'")))
        assertFails("There is no file photo.png", run(plain, request("method = 'PUT', file = 'photo.png'")))
        // A name that looks like a saved answer's, made up, or from an earlier run.
        assertFails("There is no file saved/1", run(plain, request("method = 'PUT', file = 'saved/1'")))
        assertFails("There is no file saved/../../outside.txt", run(plain, request("method = 'PUT', file = 'saved/../../outside.txt'")))
        assertFails("takes body or file, not both", run(plain, request("method = 'PUT', file = 'a', body = 'b'")))
        assertFails("a GET sends no file", run(plain, request("file = 'a'")))
        assertFails("save is true, or a file name", run(plain, request("save = 1")))
        PluginFolders.clear(app, plain.id)
        assertFails("This plugin has no folder yet", run(plain, request("save = 'a.png'")))
        val without = plugin(ScriptLang.LUA, uses = "wallpaper", withFolder = false)
        assertFails("needs a `-- @uses files` line", run(without, request("save = 'a.png'")))
        assertEquals(0, server.got.size)
        assertEquals("not yours", File(base, "outside.txt").readText())
        assertEquals(emptyList<String>(), inFolder())
    }

    /** Over the limit, by the length it is said to have or by what arrives: an error, no part, and the old file stays. */
    @Test
    fun aFileThatIsTooLargeLeavesNothing() {
        val part = ByteArray(1024 * 1024)
        Server { got, out ->
            if (got.path == "/said") out.answer("200 OK", "image/png", png, length = RunFiles.MAX_FILE + 1)
            else {
                out.answer("200 OK", "image/png", png, length = null)
                repeat(70) { out.write(part) }
            }
        }.use { server ->
            File(folder.dir, "photo.png").writeText("the old one")
            for (path in listOf("/said", "/more")) for (save in listOf("true", "'photo.png'")) {
                val code = "http.request{ url = '${server.url}$path', save = $save }"
                assertFails("The file is over 64 MB", run(plugin(ScriptLang.LUA), code, timeoutMs = 30_000))
            }
            assertEquals("the old one", File(folder.dir, "photo.png").readText())
            assertEquals(listOf("photo.png"), inFolder())
        }
    }

    /** A download that stalls: it ends with the run's time, or when the run is stopped, and leaves nothing. */
    @Test
    fun aStoppedDownloadLeavesNothing() {
        val hold = CountDownLatch(1)
        Server { _, out ->
            out.answer("200 OK", "image/png", png, length = png.size + 1000L)
            hold.await(30, TimeUnit.SECONDS)
        }.use { server ->
            try {
                File(folder.dir, "photo.png").writeText("the old one")
                val code = "http.request{ url = '${server.url}', save = 'photo.png' }"
                assertTrue(run(plugin(ScriptLang.LUA), code, timeoutMs = 1_500).isFailure)

                val script = plugin(ScriptLang.LUA)
                val host = host(script)
                val ended = AtomicReference<Result<String?>?>()
                val runner = thread { ended.set(runCatching { runBlocking { LuaEngine().run(code, script.name, host, 30_000, false) } }) }
                // The part is there, so the download is under way.
                val until = System.currentTimeMillis() + 10_000
                while (cache.walkTopDown().none { it.isFile && it.length() > 0 } && System.currentTimeMillis() < until) Thread.sleep(20)
                assertTrue("the download began", cache.walkTopDown().any { it.isFile })
                host.finish()
                runner.join(10_000)
                assertFalse("the run ended with its download", runner.isAlive)
                assertTrue(ended.get()!!.isFailure)
                assertEquals(emptyList<String>(), cache.list().orEmpty().toList())
                assertEquals("the old one", File(folder.dir, "photo.png").readText())
                assertEquals(listOf("photo.png"), inFolder())
            } finally {
                hold.countDown()
            }
        }
    }

    // ---- wallpaper.set ---------------------------------------------------------------------

    /** Sets the home screen's, and `wallpaper theme` lets go of it: a new theme doesn't put its color over it. */
    @Test
    fun theWallpaperStaysWhenTheThemeChanges() = withWallpapers { wallpapers ->
        picture().use { server ->
            both(
                "local r = http.request{ url = '${server.url}', save = true }\nwallpaper.set(r.file, { where = 'home' })",
                "const r = await http.request({ url: '${server.url}', save: true });\nwallpaper.set(r.file, { where: 'home' });",
            ) { lang, code ->
                assertTrue(WallpaperMatch.set(app, Color.RED))
                val before = wallpapers.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                run(plugin(lang, uses = "wallpaper", withFolder = false), code).getOrThrow()
                val theirs = wallpapers.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                assertNotEquals("$lang", before, theirs)
                assertFalse(WallpaperMatch.isMatched(app))
                WallpaperMatch.follow(app, Color.BLUE)
                Thread.sleep(1_000)
                assertEquals("$lang", theirs, wallpapers.getWallpaperId(WallpaperManager.FLAG_SYSTEM))
            }
        }
    }

    /** From the folder, for the lock screen unless it says another. The home screen's stays. */
    @Test
    fun aPictureInTheFolderIsForTheLockScreen() = withWallpapers { wallpapers ->
        File(folder.dir, "photo.png").writeBytes(png)
        val home = wallpapers.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
        val lock = wallpapers.getWallpaperId(WallpaperManager.FLAG_LOCK)
        run(plugin(ScriptLang.LUA, uses = "files, wallpaper"), "wallpaper.set('photo.png')").getOrThrow()
        assertEquals(home, wallpapers.getWallpaperId(WallpaperManager.FLAG_SYSTEM))
        assertNotEquals(lock, wallpapers.getWallpaperId(WallpaperManager.FLAG_LOCK))
        assertEquals(listOf("photo.png"), inFolder())
    }

    /** Once in 15 minutes in runs you didn't start, across runs. One you start isn't held up. */
    @Test
    fun aTimersRunWaitsFifteenMinutes() = withWallpapers {
        File(folder.dir, "photo.png").writeBytes(png)
        val script = plugin(ScriptLang.LUA, uses = "files, wallpaper")
        val code = "wallpaper.set('photo.png')"
        run(script, code, host(script, started = false)).getOrThrow()
        assertFails("The wallpaper can change again at ", run(script, code, host(script, started = false)))
        run(script, code, host(script, started = true)).getOrThrow()
        // Another plugin has its own 15 minutes, and so does the next one with this name.
        val next = plugin(ScriptLang.LUA, uses = "files, wallpaper")
        run(next, code, host(next, started = false)).getOrThrow()
    }

    /** A run that a rule or another plugin started, and the screensaver's, wait as a timer's does: nobody asked for them. */
    @Test
    fun aRulesRunAndTheScreensaversWaitToo() = withWallpapers {
        File(folder.dir, "photo.png").writeBytes(png)
        val script = plugin(ScriptLang.LUA, uses = "files, wallpaper")
        val code = "wallpaper.set('photo.png')"
        fun host(byScript: Boolean = false, saver: String? = null) = HostApi(
            folder.context, script.name, script.id, notifyEnabled = false, interactive = true, byScript = byScript,
            grants = script.grants, saver = saver,
        )
        run(script, code, host(byScript = true)).getOrThrow()
        assertFails("The wallpaper can change again at ", run(script, code, host(byScript = true)))
        assertFails("The wallpaper can change again at ", run(script, code, host(saver = "a")))
        run(script, code, host()).getOrThrow()
    }

    @Test
    fun whatCantBeAWallpaperIsRefused() = withWallpapers { wallpapers ->
        File(folder.dir, "notes.txt").writeText("not a picture")
        val script = plugin(ScriptLang.LUA, uses = "files, wallpaper")
        val lock = wallpapers.getWallpaperId(WallpaperManager.FLAG_LOCK)
        assertFails("The file isn't a picture", run(script, "wallpaper.set('notes.txt')"))
        assertFails("There is no file saved/1", run(script, "wallpaper.set('saved/1')"))
        assertFails("where can't be top", run(script, "wallpaper.set('notes.txt', { where = 'top' })"))
        scripts.setAccess(script.id, "wallpaper", false)
        assertFails("Changing your wallpaper is off for this plugin", run(scripts.byId(script.id)!!, "wallpaper.set('notes.txt')"))
        assertEquals(lock, wallpapers.getWallpaperId(WallpaperManager.FLAG_LOCK))
    }

    /** Runs [block], then puts the phone's own wallpaper back. */
    private fun withWallpapers(block: (WallpaperManager) -> Unit) {
        val wallpapers = WallpaperManager.getInstance(app)
        WallpaperMatch.forget(app)
        try {
            block(wallpapers)
        } finally {
            WallpaperMatch.forget(app)
            wallpapers.clear(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        }
    }
}
