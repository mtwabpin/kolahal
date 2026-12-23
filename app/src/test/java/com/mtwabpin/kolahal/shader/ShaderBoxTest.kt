// LAST_UPDATED: [2026-12-23 Wed 21:40]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The shaders of 1.15 become installed ones ([ShaderBox]), and none is lost on the way. */
class ShaderBoxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var dir: File
    private var existing = true

    /** Writes that still have room; null: all of them. */
    private var room: Int? = null

    /** What was recorded as installed from kolahal-scripts, by name. */
    private val recorded = LinkedHashMap<String, String>()

    @Before
    fun aFolder() {
        dir = File(folder.root, "shaders")
    }

    private val names = listOf("rain", "pond", "hearts")
    private fun code(name: String) = "// @name $name\nhalf4 main(float2 p) { return half4(0); }\n"
    private fun file(name: String) = File(dir, "$name.agsl")

    private val zip: ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            names.forEach {
                z.putNextEntry(ZipEntry("$it.agsl"))
                z.write(code(it).toByteArray())
            }
        }
    }.toByteArray()

    /** The box as a process that starts now has it. */
    private fun box() = ShaderBox(
        dir, { existing }, { zip.inputStream() },
        write = { target, text ->
            room?.let {
                if (it == 0) throw IOException("No space left on device")
                room = it - 1
            }
            Shaders.write(target, text)
        },
        lock = this, names = names,
    )

    private fun ShaderBox.moveAll() = move { recorded += it }

    /** What a process reads of shader [name]: its file, or the box's, as `Shaders.sourceAnywhere` does. */
    private fun ShaderBox.reads(name: String): String? {
        fun read() = file(name).takeIf { it.isFile }?.readText()
        return read() ?: code(name) ?: read()
    }

    @Test
    fun anUpdateWritesEachAndRecordsIt() {
        val box = box()
        assertEquals(names.toSet(), box.waiting())
        assertEquals("they are there before the move", code("rain"), box.reads("rain"))
        box.moveAll()
        names.forEach { assertEquals(code(it), file(it).readText()) }
        assertEquals(names.associateWith(::code), recorded)
        assertTrue(box.finished())
        assertTrue(box().waiting().isEmpty())
        assertNull("the box is no longer read", box().code("rain"))
        assertTrue("nothing half written is left", dir.list().orEmpty().none { it.endsWith(".part") })
    }

    @Test
    fun aNewInstallationHasNone() {
        existing = false
        val box = box()
        assertTrue(box.waiting().isEmpty())
        assertNull(box.code("rain"))
        box.moveAll()
        assertFalse("nothing is decided before the first start", File(dir, "box-done").exists())
        box.finish()
        // From now on it counts as one that was there.
        existing = true
        assertTrue(box().waiting().isEmpty())
        box().moveAll()
        assertNull(box().reads("rain"))
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun onAFullPhoneTheBoxGoesOnAnswering() {
        room = 1
        val box = box()
        assertThrows(IOException::class.java) { box.moveAll() }
        assertTrue(file("rain").exists())
        names.forEach { assertEquals("$it is still there", code(it), box.reads(it)) }
        assertFalse(box.finished())
        // The next start, with room again.
        room = null
        val next = box()
        assertEquals(setOf("pond", "hearts"), next.waiting())
        next.moveAll()
        names.forEach { assertEquals(code(it), file(it).readText()) }
        assertTrue(next.finished())
    }

    /** Where they came from can't be saved: no file is written, or it would count as the user's own. */
    @Test
    fun noFileIsThereWithoutItsRecord() {
        val box = box()
        assertThrows(IOException::class.java) { box.move { throw IOException("full") } }
        names.forEach { assertFalse(file(it).exists()) }
        assertEquals(code("rain"), box.reads("rain"))
    }

    /** Kolahal was stopped after the first file, before what is done was kept. */
    @Test
    fun itGoesOnAfterAnInterruption() {
        val stopped = object : Error() {}
        val box = ShaderBox(dir, { true }, { zip.inputStream() }, { target, text ->
            if (file("rain").exists()) throw stopped
            Shaders.write(target, text)
        }, this, names)
        assertThrows(Error::class.java) { box.moveAll() }
        // A file it was writing stays behind.
        File(dir, "pond.agsl.part").writeText("// half")
        val next = box()
        assertEquals(code("pond"), next.reads("pond"))
        next.moveAll()
        names.forEach { assertEquals(code(it), file(it).readText()) }
    }

    @Test
    fun aFileOfTheUsersStaysTheirs() {
        dir.mkdirs()
        file("rain").writeText("// mine")
        val box = box()
        assertEquals(setOf("pond", "hearts"), box.waiting())
        assertEquals("// mine", box.reads("rain"))
        box.moveAll()
        assertEquals("// mine", file("rain").readText())
        assertFalse("rain" in recorded)
    }

    /** Saved from the editor in 1.15 without a change: it is recorded as installed, with the text it has, and updates later. */
    @Test
    fun aCopyOfThatOf115IsInstalled() {
        val boxed = "// @name Rain\n// @author Kolahal\n// @version 1.0\n// @tags sky\nhalf4 main(float2 p) {\n    return half4(0); }\n"
        val was = "// @name Rain\nhalf4 main(float2 p) { return half4(0); }\n"
        val one = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("rain.agsl"))
                it.write(boxed.toByteArray())
            }
        }.toByteArray()
        fun moved(text: String): Map<String, String> {
            dir.deleteRecursively()
            dir.mkdirs()
            file("rain").writeText(text)
            recorded.clear()
            ShaderBox(dir, { true }, { one.inputStream() }, Shaders::write, this, listOf("rain")).moveAll()
            assertEquals("its file stays", text, file("rain").readText())
            return LinkedHashMap(recorded)
        }
        assertEquals(mapOf("rain" to was), moved(was))
        for (edited in listOf(was.replace("half4(0)", "half4(1)"), "// mine\n$was", was.replace("Rain", "My rain"))) {
            assertTrue(edited, moved(edited).isEmpty())
        }
    }

    /** The box still answers for a card's scene once all is done ([SharedShaders.cardCode]). */
    @Test
    fun whatItHadStaysReadable() {
        val box = box()
        box.moveAll()
        assertEquals(code("pond"), box.original("pond"))
        assertEquals(code("pond"), box().original("pond"))
        assertNull(box.original("my-pond"))
    }

    /** One edited, or installed again, while the others are written. */
    @Test
    fun aFileThatComesMeanwhileStays() {
        val box = box()
        box.move {
            recorded += it
            Shaders.write(file("pond"), "// edited")
        }
        assertEquals("// edited", file("pond").readText())
        assertEquals(code("hearts"), file("hearts").readText())
    }

    @Test
    fun oneRemovedDoesntComeBack() {
        // Before it had a file.
        val box = box()
        box.removed("rain")
        assertNull(box.reads("rain"))
        assertEquals(setOf("pond", "hearts"), box().waiting())
        // After it had one, with others still to go.
        room = 1
        assertThrows(IOException::class.java) { box.moveAll() }
        room = null
        assertTrue(file("pond").exists())
        box.removed("pond")
        file("pond").delete()

        val next = box()
        assertEquals(setOf("hearts"), next.waiting())
        next.moveAll()
        assertNull(next.reads("rain"))
        assertNull(next.reads("pond"))
        assertEquals(code("hearts"), file("hearts").readText())
        // Nor once all is done.
        file("hearts").delete()
        next.removed("hearts")
        box().moveAll()
        assertNull(box().reads("hearts"))
    }

    /** That it was removed can't be kept on a full phone: it is said, and the shader stays. */
    @Test
    fun aRemovalThatCantBeKeptFails() {
        val box = box()
        room = 0
        assertThrows(IOException::class.java) { box.removed("rain") }
        assertEquals(code("rain"), box.reads("rain"))
    }

    /** A plugin's run, in a process of its own, reads a shader while the main process moves them. */
    @Test
    fun anotherProcessNeverMissesOne() {
        val missed = AtomicReference<String?>()
        repeat(40) {
            dir.deleteRecursively()
            val reader = box()
            val thread = Thread {
                while (!File(dir, "box-done").exists()) names.forEach { if (reader.reads(it) != code(it)) missed.set(it) }
                names.forEach { if (reader.reads(it) != code(it)) missed.set(it) }
            }
            thread.start()
            box().moveAll()
            thread.join(10_000)
        }
        assertNull(missed.get())
    }

    /** Android's backup brings the files and what is done back, but not a shader the user removed. */
    @Test
    fun aRestoredPhoneGoesOnWhereItWas() {
        box().run {
            moveAll()
            removed("rain")
        }
        file("rain").delete()
        val copy = File(folder.root, "copy").also { dir.copyRecursively(it) }
        dir = copy
        assertTrue(box().waiting().isEmpty())
        assertEquals(code("pond"), box().reads("pond"))
        assertNull(box().reads("rain"))
        // A backup of 1.15 has the flag and no mark: they are moved in.
        dir = File(folder.root, "older")
        assertEquals(names.toSet(), box().waiting())
    }

    /** The box in the app: all 62, each as kolahal-scripts shares it, so the list says it is installed and no more. */
    @Test
    fun theBoxHoldsThoseOf115() {
        val box = ShaderBox(dir, { true }, { sourceFile("src/main/assets/${ShaderBox.ASSET}").inputStream() }, Shaders::write, this)
        assertEquals(62, ShaderBox.NAMES.size)
        val seen = LinkedHashMap<String, String>()
        box.move { seen += it }
        assertEquals(ShaderBox.NAMES.toSet(), seen.keys)
        ShaderBox.NAMES.forEach { name ->
            assertEquals(name, sourceFile("src/shared/shaders/$name.agsl").readText(), file(name).readText())
            assertTrue(name, ShaderMeta.problems(file(name).readText()).isEmpty())
            assertNotNull(name, ShaderMeta.parse(file(name).readText()).title)
        }
        val origin = SharedShaders.Origin.shared(seen.getValue("rain"))
        assertEquals(ScriptCatalog.SOURCE, origin.source)
        assertTrue(origin.isCode(file("rain").readText()))
    }
}
