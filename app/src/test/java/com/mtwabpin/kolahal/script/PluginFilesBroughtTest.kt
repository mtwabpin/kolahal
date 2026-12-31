// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.sha256Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The files a plugin brings, shaders and web files: which a list may name, and how they change ([PluginPack], [ScriptCatalog.packFiles]). */
class PluginFilesBroughtTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sha = "a".repeat(64)

    private fun listed(name: Any? = "shells", path: String = "scripts/atoms/shaders/$name.agsl", size: Any? = 100, sha: String = this.sha) =
        mapOf("name" to name, "path" to path, "size" to size, "sha256" to sha)

    private fun read(vararg items: Map<String, Any?>) = ScriptCatalog.packFiles("atoms", "shaders", items.toList())

    @Test
    fun aListNamesThem() {
        assertEquals(emptyList<ScriptCatalog.PackFile>(), ScriptCatalog.packFiles("atoms", "shaders", null))
        assertEquals(
            listOf(ScriptCatalog.PackFile("shells", "scripts/atoms/shaders/shells.agsl", 100, sha)),
            read(listed()),
        )
    }

    /** One that Kolahal can't install as it is written keeps the whole plugin out. */
    @Test
    fun whatCantBeInstalledIsRefused() {
        for (name in listOf("../shells", "Shells", "a/b", "", "-a", "a_b", "a".repeat(41), null)) assertNull("$name", read(listed(name)))
        assertNull(read(listed(path = "scripts/other/shaders/shells.agsl")))
        assertNull(read(listed(path = "shaders/shells/shells.agsl")))
        assertNull(read(listed(sha = "abc")))
        assertNull(read(listed(size = null)))
        assertNull(read(listed(size = 64 * 1024 + 1)))
        assertNull(read(listed(), listed()))
        assertNull(ScriptCatalog.packFiles("atoms", "shaders", "shells"))
        val names = (1..9).map { "s$it" }
        assertNull(read(*names.map { listed(it) }.toTypedArray()))
        assertEquals(8, read(*names.take(8).map { listed(it) }.toTypedArray())?.size)
        // 256 KB together: four of 64 KB, and no byte more.
        val large = names.take(4).map { listed(it, size = 64 * 1024) }
        assertEquals(4, read(*large.toTypedArray())?.size)
        assertNull(read(*(large + listed("s5", size = 1)).toTypedArray()))
    }

    private fun web(vararg items: Pair<String, Int>) = ScriptCatalog.packFiles(
        "atoms", "web", items.map { (n, size) -> listed(n, "scripts/atoms/web/$n", size) },
    )

    /** Web files are named with their endings, have a folder and limits of their own, and are only text. */
    @Test
    fun aListNamesItsWebFiles() {
        assertEquals(listOf(ScriptCatalog.PackFile("quiz.js", "scripts/atoms/web/quiz.js", 9, sha)), web("quiz.js" to 9))
        for (name in listOf("quiz", "quiz.png", "../quiz.js", "Quiz.js", "a/quiz.js", ".js", "quiz.js.exe", "a_b.css")) assertNull(name, web(name to 9))
        assertNull(ScriptCatalog.packFiles("atoms", "web", listOf(listed("quiz.js", "scripts/atoms/shaders/quiz.js"))))
        assertNull(web("quiz.js" to 0))
    }

    /** How many there are has no limit. Their sizes have one, for a list that is damaged. */
    @Test
    fun aListCanNameAnyNumberOfWebFiles() {
        assertEquals(300, web(*(1..300).map { "f$it.html" to 5000 }.toTypedArray())?.size)
        assertEquals(1, web("quiz.js" to MB)?.size)
        assertNull("one over 1 MB", web("quiz.js" to MB + 1))
        val large = (1..16).map { "f$it.svg" to MB }.toTypedArray()
        assertEquals(16, web(*large)?.size)
        assertNull("over 16 MB together", web(*large, "g.svg" to 1))
    }

    /** What a backup has of a plugin ([PluginPack.saved]) is read back whole, and refused over the same limits. */
    @Test
    fun aBackupKeepsThemAll() {
        val files = many + ("shells" to "one")
        val saved = listOf(mapOf("shells" to "one"), many)
        assertEquals(files, PluginPack.read(saved))
        assertNull(PluginPack.read(listOf(many + ("large.html" to "x".repeat(MB + 1)))))
        assertNull(PluginPack.read(listOf((1..17).associate { "f$it.html" to "x".repeat(MB) })))
    }

    /** Their checksums say which ones changed, without the files being read. */
    @Test
    fun theirChecksumsAreRead() {
        val names = many.keys.toList()
        val code = names.chunked(10).joinToString("") { "-- @web ${it.joinToString(", ")}\n" }
        fun sums(code: String) = PluginPack.webSums(folder.root, "atoms", code)
        assertEquals(emptyMap<String, String>(), sums(code))
        put(*many.toList().toTypedArray(), "shells" to "one", "old.css" to "p {}")
        assertEquals(many + ("old.css" to "p {}") + ("shells" to "one"), all())
        val first = sums(code)
        assertEquals("in the line's order, and only its names", names, first.keys.toList())
        assertEquals(PluginPack.sumsOf(many), first)
        assertEquals(emptyMap<String, String>(), sums("log(1)"))
        put(*(many + ("lesson-7.html" to "<p>mine</p>")).toList().toTypedArray())
        assertEquals(setOf("lesson-7.html"), names.filter { sums(code)[it] != first[it] }.toSet())
        // A folder from before there were any: they are made from the files.
        assertTrue(folder.root.resolve("atoms/.web").delete())
        assertEquals(PluginPack.sumsOf(many + ("lesson-7.html" to "<p>mine</p>")), sums(code))
        // And the same files again are no change.
        val before = PluginPack.versions.value["atoms"]
        put(*(many + ("lesson-7.html" to "<p>mine</p>")).toList().toTypedArray())
        assertEquals(before, PluginPack.versions.value["atoms"])
        assertTrue(folder.root.resolve("atoms/.web").isFile)
    }

    /** A folder that an older Kolahal wrote has no checksums. The start writes them once, and nothing else about the plugin changes. */
    @Test
    fun theStartWritesMissingChecksums() {
        val code = "-- @web lesson.html, quiz.js"
        val files = mapOf("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1", "shells" to "one")
        put(*files.toList().toTypedArray())
        PluginPack.put(folder.root, "rings", mapOf("shells" to "one")) {}
        val sums = folder.root.resolve("atoms/.web")
        val written = sums.readText()
        assertTrue(sums.delete())
        val before = PluginPack.versions.value["atoms"]
        fun start() = PluginPack.settle(folder.root, setOf("atoms", "rings", "none")) { null }
        start()
        assertEquals(written.lines().toSet(), sums.readText().lines().toSet())
        assertEquals(PluginPack.sumsOf(files), PluginPack.webSums(folder.root, "atoms", code))
        assertEquals(files, all())
        assertEquals(setOf("shells.agsl", "lesson.html", "quiz.js", ".web"), folder.root.resolve("atoms").list()?.toSet())
        assertEquals("no web files, no checksums", listOf("shells.agsl"), folder.root.resolve("rings").list()?.toList())
        assertEquals(setOf("atoms", "rings"), folder.root.list()?.toSet())
        assertEquals("no page loads again", before, PluginPack.versions.value["atoms"])
        // What is there isn't written again.
        sums.writeText("kept")
        start()
        assertEquals("kept", sums.readText())
        // The next change of the files brings its own.
        put("lesson.html" to "<p>2</p>")
        assertEquals(PluginPack.sumsOf(mapOf("lesson.html" to "<p>2</p>")), PluginPack.webSums(folder.root, "atoms", code))
    }

    /** One that can't be read keeps them unwritten: they would say for good that it isn't there. */
    @Test
    fun checksumsAreWrittenForAllOrNone() {
        put("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1")
        val at = folder.root.resolve("atoms")
        assertTrue(at.resolve(".web").delete())
        // A folder in the file's place can't be read as one.
        assertTrue(at.resolve("quiz.js").delete() && at.resolve("quiz.js").mkdir())
        PluginPack.settle(folder.root, setOf("atoms")) { null }
        assertEquals(setOf("lesson.html", "quiz.js"), at.list()?.toSet())
    }

    /** While files are changed and read, the start's checksums are always those of the files there. */
    @Test
    fun checksumsAreRightWhileTheFilesChange() {
        val code = "-- @web lesson.html"
        val texts = (0..1).map { "<p>$it</p>" }
        val right = texts.map { PluginPack.sumsOf(mapOf("lesson.html" to it)) }
        put("lesson.html" to texts[0])
        val changes = kotlin.concurrent.thread {
            repeat(200) {
                put("lesson.html" to texts[it % 2])
                folder.root.resolve("atoms/.web").delete()
            }
        }
        while (changes.isAlive) {
            PluginPack.settle(folder.root, setOf("atoms")) { null }
            assertTrue(PluginPack.webSums(folder.root, "atoms", code).let { it.isEmpty() || it in right })
        }
        changes.join()
        PluginPack.settle(folder.root, setOf("atoms")) { null }
        assertEquals(right[1], PluginPack.webSums(folder.root, "atoms", code))
        assertEquals(sha256Hex(all().getValue("lesson.html").toByteArray()), folder.root.resolve("atoms/.web").readText().substringBefore(' '))
    }

    private val many = (1..300).associate { "lesson-$it.html" to "<p>$it</p>".repeat(300) }

    private companion object {
        const val MB = 1024 * 1024
    }

    private fun entry(vararg shaders: Pair<String, String>) = ScriptCatalog.Entry(
        "atoms", ScriptLang.LUA, "scripts/atoms/atoms.lua", title = "Atoms", desc = "", author = "", version = "1.0",
        tags = emptyList(), uses = emptyList(), on = emptyList(), command = false, every = null, at = emptyList(),
        requires = null, sha256 = sha,
        shaders = shaders.map { (name, hash) -> ScriptCatalog.PackFile(name, "scripts/atoms/shaders/$name.agsl", 1, hash) },
    )

    /** Without shaders the stamp is the file's hash, as every plugin installed before is recorded. */
    @Test
    fun aChangedShaderIsAnotherVersion() {
        val b = "b".repeat(64)
        assertEquals(sha, entry().stamp)
        val one = entry("shells" to sha, "lattice" to b)
        assertEquals("the order doesn't count", one.stamp, entry("lattice" to b, "shells" to sha).stamp)
        assertNotEquals(one.stamp, entry("shells" to b, "lattice" to b).stamp)
        assertNotEquals(one.stamp, entry("shells" to sha).stamp)
        assertNotEquals(sha, one.stamp)
        // A web file counts as a shader does.
        val lesson = one.copy(web = listOf(ScriptCatalog.PackFile("lesson.html", "scripts/atoms/web/lesson.html", 1, sha)))
        assertNotEquals(one.stamp, lesson.stamp)
        assertEquals(listOf("shells", "lattice", "lesson.html"), lesson.files.map { it.name })
    }

    /** The main file and the list name the same files. Else nothing is downloaded: a list could name any number of others. */
    @Test
    fun theMainFileNamesTheListsFiles() {
        val e = entry("shells" to sha).copy(web = listOf(ScriptCatalog.PackFile("lesson.html", "scripts/atoms/web/lesson.html", 1, sha)))
        fun names(code: String) = ScriptCatalog.namesFilesOf(e, code)
        assertTrue(names("-- @web lesson.html\n-- @shaders shells\nlog(1)"))
        assertFalse("the list has one more", names("-- @shaders shells\nlog(1)"))
        assertFalse("the main file has one more", names("-- @web lesson.html, quiz.js\n-- @shaders shells\nlog(1)"))
        assertFalse(names("-- @web lesson.html\n-- @shaders shells\n-- @modules forecast\nlog(1)"))
        assertTrue(ScriptCatalog.namesFilesOf(entry(), "log(1)"))
    }

    @Test
    fun theHeaderNamesThem() {
        assertEquals(listOf("shells", "lattice", "spectrum"), ScriptMeta.shaders("-- @shaders shells, lattice, ../x\n-- @shaders spectrum shells\n"))
        assertEquals(emptyList<String>(), ScriptMeta.shaders("-- @title Atoms\n"))
        val said = ScriptCheck.check("-- @shaders ../x\n-- @shaders\n", ScriptLang.LUA).map { it.line to it.text }
        assertEquals(
            listOf(
                1 to "@shaders ../x isn't a name: small letters, digits and -, at most 40",
                2 to "@shaders needs the names of the shaders it brings, such as rings, waves",
            ),
            said,
        )
    }

    @Test
    fun theHeaderNamesItsWebFiles() {
        assertEquals(listOf("lesson.html", "quiz.js"), ScriptMeta.web("-- @web lesson.html, quiz.js, x.png\n-- @web quiz.js\n"))
        val said = ScriptCheck.check("-- @web lesson\n-- @web\n", ScriptLang.LUA).map { it.line to it.text }
        assertEquals(
            listOf(
                1 to "@web lesson isn't a web file's name: small letters, digits and -, at most 40, then .html, .css, .js or .svg",
                2 to "@web needs the names of the web files it brings, such as lesson.html, lesson.css",
            ),
            said,
        )
    }

    private fun all() = PluginPack.all(folder.root, "atoms")
    private fun put(vararg shaders: Pair<String, String>, change: () -> Unit = {}) =
        PluginPack.put(folder.root, "atoms", mapOf(*shaders), change)

    /** For the editor: the files that the @web line names, in its order. One that isn't there is left out, and one that isn't named stays unread. */
    @Test
    fun theWebFilesOfTheLineAreRead() {
        fun web(code: String) = PluginPack.webFiles(folder.root, "atoms", code)
        assertEquals(emptyMap<String, String>(), web("-- @web lesson.html"))
        put("shells" to "one", "lesson.html" to "<p>1</p>", "quiz.js" to "", "old.css" to "p {}")
        assertEquals(listOf("quiz.js" to "", "lesson.html" to "<p>1</p>"), web("-- @web quiz.js, lesson.html, none.svg").toList())
        assertEquals(emptyMap<String, String>(), web("log(1)"))
        assertEquals("p {}", all()["old.css"])
    }

    /** On the phone all text of a web file can be deleted. A list can't have an empty one ([aListNamesItsWebFiles]). */
    @Test
    fun anEmptyWebFileFits() {
        assertTrue(PluginPack.fits(mapOf("lesson.html" to 0L)))
        assertFalse(PluginPack.fits(mapOf("lesson.html" to 1024 * 1024L + 1)))
        assertFalse(PluginPack.fits(mapOf("shells" to 0L)))
    }

    /** The new ones take the place of all the old ones, and nothing is left beside them. */
    @Test
    fun theyAreSwappedTogether() {
        put("shells" to "one", "lattice" to "two")
        assertEquals(mapOf("lattice" to "two", "shells" to "one"), all())
        // A shader and a web file of one name are two files.
        put("shells" to "one", "shells.html" to "page")
        assertEquals(setOf("shells.agsl", "shells.html", ".web"), folder.root.resolve("atoms").list()?.toSet())
        assertEquals(mapOf("shells" to "one", "shells.html" to "page"), all())
        put("shells" to "three") { assertEquals("in place when the plugin changes", mapOf("shells" to "three"), all()) }
        assertEquals(mapOf("shells" to "three"), all())
        assertEquals(listOf("atoms"), folder.root.list()?.toList())
        put()
        assertEquals(emptyMap<String, String>(), all())
        assertEquals(emptyList<String>(), folder.root.list()?.toList())
    }

    /** Kolahal was closed between the two renames: the old ones are read where they are, and the next change starts from them. */
    @Test
    fun anInterruptedChangeLeavesTheOldOnes() {
        put("shells" to "one")
        assertTrue(folder.root.resolve("atoms").renameTo(folder.root.resolve("atoms.old")))
        assertEquals(mapOf("shells" to "one"), all())
        assertThrows(IllegalStateException::class.java) { put("lattice" to "two") { throw IllegalStateException("no") } }
        assertEquals(mapOf("shells" to "one"), all())
        assertEquals(listOf("atoms"), folder.root.list()?.toList())
    }

    /** A card reads its shader again when this counts on: at each change of the files, a failed one too, and at no other. */
    @Test
    fun eachChangeCounts() {
        fun count() = PluginPack.versions.value["atoms"] ?: 0
        val start = count()
        put()
        assertEquals("nothing to change", start, count())
        put("shells" to "one")
        assertEquals(start + 1, count())
        put("shells" to "one")
        assertEquals("the same files", start + 1, count())
        put("shells" to "two")
        assertEquals(start + 2, count())
        assertThrows(IllegalStateException::class.java) { put("shells" to "three") { throw IllegalStateException("no") } }
        assertEquals("a card may have read the new one", start + 3, count())
        put()
        assertEquals(start + 4, count())
    }

    /** When the plugin can't be changed, the old ones are as they were. */
    @Test
    fun aFailureLeavesTheOldOnes() {
        val fails = { throw IllegalStateException("no") }
        assertThrows(IllegalStateException::class.java) { put("shells" to "one", change = fails) }
        assertFalse(folder.root.resolve("atoms").exists())
        put("shells" to "one")
        assertThrows(IllegalStateException::class.java) { put("lattice" to "two", change = fails) }
        assertThrows(IllegalStateException::class.java) { put(change = fails) }
        assertThrows(IllegalArgumentException::class.java) { put("../x" to "two") }
        assertEquals(mapOf("shells" to "one"), all())
        assertEquals(listOf("atoms"), folder.root.list()?.toList())
        assertTrue(PluginPack.isShader("shells-2"))
    }
}
