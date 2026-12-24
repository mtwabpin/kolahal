// LAST_UPDATED: [2026-12-25 Fri 00:21]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.CrashText
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.shader.ShaderSafety.Exit
import com.mtwabpin.kolahal.shader.ShaderSafety.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a shader that crashes, hangs or is slow is kept off home ([ShaderSafety]). */
class ShaderSafetyTest {
    /** The store, with the keys written before anything else could happen ([ShaderSafety.Store.set] with `now`). */
    private class Memory : ShaderSafety.Store {
        val values = HashMap<String, String>()
        val synced = ArrayList<String>()

        override fun get(key: String) = values[key]
        override fun set(key: String, value: String?, now: Boolean) {
            if (value == null) values.remove(key) else values[key] = value
            if (now) synced += key
        }
    }

    private val store = Memory()
    private val safety = ShaderSafety(store)
    private val id = ShaderSafety.id("crt", "half4 main() {}")
    private val other = ShaderSafety.id("crt", "half4 main() { return half4(1); }")

    private val armed get() = store.values["shader.armed"]
    private val pageArmed get() = store.values["shader.page-armed"]
    private val third = ShaderSafety.id("lcd", "half4 main() {}")

    @Test
    fun anIdIsTheNameAndTheCode() {
        assertTrue(id, id.startsWith("crt@"))
        assertEquals("crt", ShaderSafety.nameOf(id))
        assertEquals(id, ShaderSafety.id("crt", "half4 main() {}"))
        assertNotEquals(id, other)
        assertNotEquals(id, ShaderSafety.id("lcd", "half4 main() {}"))
    }

    /** A list of shaders asks by name and code, and gets what the id says. */
    @Test
    fun aListAsksByNameAndCode() {
        val off = "half4 main() {}"
        val changed = "half4 main() { return half4(1); }"
        val names = listOf("crt", "lcd")
        fun same(on: ShaderSafety) {
            for (name in names) for (code in listOf(off, changed)) {
                assertEquals("$name $code", on.isTripped(ShaderSafety.id(name, code)), on.isTripped(name, code))
                assertEquals("$name $code", on.keptFromPages(ShaderSafety.id(name, code)), on.keptFromPages(name, code))
            }
        }
        same(safety)
        safety.trip(id)
        assertTrue(safety.isTripped("crt", off) && safety.keptFromPages("crt", off))
        assertFalse("its code changed", safety.isTripped("crt", changed))
        same(safety)
        safety.arm(other, Mark.PAGE)
        safety.arm(third, Mark.PAGE)
        val next = ShaderSafety(store)
        next.pageRecover(Exit.CRASH)
        assertTrue(next.keptFromPages("crt", changed) && next.keptFromPages("crt", off) && next.keptFromPages("lcd", off))
        assertFalse(next.isTripped("lcd", off))
        same(next)
    }

    /** An update that only says something else of a shader, or breaks its lines elsewhere, doesn't let one that crashed try again. */
    @Test
    fun anIdIsWhatIsDrawn() {
        val code = "// @fps 20\n// The rain.\nhalf4 main(float2 p) {\n    return half4(0.0, 1.0,\n        1.0, 1.0);\n}\n"
        val said = "// @name Rain\n// @version 1.1\n// @fps 20\nhalf4 main(float2 p) {\n    return half4(0.0, 1.0, 1.0, 1.0); /* wet */\n}"
        assertEquals(ShaderSafety.id("rain", code), ShaderSafety.id("rain", said))
        assertNotEquals("the header changes the picture", ShaderSafety.id("rain", code), ShaderSafety.id("rain", code.replace("20", "30")))
        assertNotEquals("the code does", ShaderSafety.id("rain", code), ShaderSafety.id("rain", code.replace("0.0", "0.5")))
    }

    /** What 1.15 turned off stays off after the update, though the box has other text for it: once, and home's as the pages'. */
    @Test
    fun theMarksOf115GoOnCounting() {
        fun old(name: String, text: String) = name + "@" + sha256Hex(text.toByteArray()).take(12)
        val was = "// @name Koi\nhalf4 main(float2 p) { return half4(0); }\n"
        val box = "// @name Koi\n// @version 1.0\nhalf4 main(float2 p) { return half4(0); }\n"
        val own = "// mine\nhalf4 main(float2 p) { return half4(1); }"
        store.values["shader.tripped"] = old("koi", was)
        store.values["shader.page-barred"] = listOf(old("fish/koi", was), old("mine", own), old("pond", was)).joinToString("\n")
        // The person's own pond took the place of the one that crashed.
        val codes = mapOf("koi" to box, "fish/koi" to box, "mine" to own, "pond" to own)
        val now = { id: String ->
            val name = ShaderSafety.nameOf(id)
            ShaderSafety.renewed(id, codes[name], box.takeIf { name != "mine" })
        }
        safety.renew(now)
        assertTrue(safety.isTripped(ShaderSafety.id("koi", box)))
        assertTrue(safety.pageBarred(ShaderSafety.id("fish/koi", box)))
        assertTrue("the user's own", safety.pageBarred(ShaderSafety.id("mine", own)))
        assertFalse("another shader now", safety.pageBarred(ShaderSafety.id("pond", own)))
        // Only the first time: a mark made since is as it should be.
        val marked = HashMap(store.values)
        safety.renew { error("asked again") }
        assertEquals(marked, store.values)
    }

    /** The marks of plugins' pictures are elsewhere: turning a shader on frees them too, also when nothing of home's is off. */
    @Test
    fun turningAShaderOnFreesWhatIsKeptElsewhere() {
        val pictures = ShaderSafety(Memory())
        val home = ShaderSafety(store) { pictures.turnedOn() }
        pictures.begin(id, ShaderSafety.Mark.PAGE)
        assertEquals(listOf(id), pictures.pageRecover(Exit.UNKNOWN))
        assertTrue(pictures.pageBarred(id))
        home.turnedOn()
        assertFalse(pictures.pageBarred(id))
    }

    /** The mark is on disk before the shader compiles, so a crash in it is found at the next start. */
    @Test
    fun aShaderIsMarkedBeforeItIsDrawn() {
        safety.begin(id)
        assertEquals(id, armed)
        assertEquals(listOf("shader.armed"), store.synced)
        // Only once: the surfaces that draw it are no second write.
        safety.arm(id)
        safety.arm(id)
        assertEquals(1, store.synced.size)
    }

    /**
     * Drawn again after its surfaces stopped (home comes back), a compiled shader is marked again on the main
     * thread: the write doesn't wait for the disk.
     */
    @Test
    fun markedAgainItDoesntWaitForTheDisk() {
        for (mark in Mark.entries) {
            val key = if (mark == Mark.HOME) "shader.armed" else "shader.page-armed"
            safety.begin(id, mark)
            safety.arm(id, mark)
            safety.disarm(id, mark)
            assertNull(store.values[key])
            store.synced.clear()
            safety.arm(id, mark)
            assertEquals(id, store.values[key])
            assertTrue(store.synced.isEmpty())
        }
    }

    @Test
    fun theMarkGoesWithTheLastSurface() {
        safety.arm(id)
        safety.arm(id)
        safety.disarm(id)
        assertEquals(id, armed)
        safety.disarm(id)
        assertNull(armed)
        // One more than it was given is no harm.
        safety.disarm(id)
        assertNull(armed)
    }

    @Test
    fun aProvenShaderIsNeitherMarkedNorCounted() {
        safety.arm(id)
        assertEquals(id, armed)
        safety.trip(other)
        safety.proven(id)
        assertNull(armed)
        safety.arm(id)
        assertNull(armed)
        assertEquals(1, safety.trip(id))
    }

    /** A changed file is a new shader, so it must prove itself again. */
    @Test
    fun aChangedFileIsMarkedAgain() {
        safety.proven(id)
        safety.arm(other)
        assertEquals(other, armed)
    }

    @Test
    fun theMarkFromACompileThatFailsIsTakenBack() {
        safety.begin(id)
        assertEquals(id, armed)
        assertEquals(listOf("shader.armed"), store.synced)
        safety.cancel(id)
        assertNull(armed)
        // While a surface draws it, it stays.
        safety.arm(id)
        safety.cancel(id)
        assertEquals(id, armed)
        safety.disarm(id)
        assertNull(armed)
    }

    @Test
    fun aCrashOrAHangWhileMarkedIsFoundAtTheNextStart() {
        safety.arm(id)
        // A new process reads the same store.
        val next = ShaderSafety(store)
        assertEquals(id, next.recover(Exit.CRASH))
        // The mark is gone: a second look finds nothing.
        assertNull(next.recover(Exit.CRASH))

        safety.arm(id)
        assertEquals(id, ShaderSafety(store).recover(Exit.HANG))
        safety.arm(id)
        assertEquals(id, ShaderSafety(store).recover(Exit.UNKNOWN))
    }

    /** Kolahal also stops for an update, a low memory or a force-stop: that isn't the shader's fault. */
    @Test
    fun anotherEndIsNotACrash() {
        safety.arm(id)
        val next = ShaderSafety(store)
        assertNull(next.recover(Exit.OTHER))
        assertNull(next.recover(Exit.CRASH))
        assertNull(armed)
    }

    @Test
    fun aTrippedShaderStaysOffUntilItsFileChanges() {
        var seen = safety.version.value
        assertEquals(1, safety.trip(id))
        assertTrue(safety.isTripped(id))
        assertFalse(safety.isTripped(other))
        assertEquals(id, safety.tripped())
        assertTrue(safety.version.value > seen)
        // Told once: the second slow verdict in a row changes nothing.
        seen = safety.version.value
        assertNull(safety.trip(id))
        assertEquals(seen, safety.version.value)
    }

    @Test
    fun turningItOnAgainClearsTheTrip() {
        safety.trip(id)
        safety.turnedOn()
        assertNull(safety.tripped())
        assertFalse(safety.isTripped(id))
        // Nothing to clear, nothing changes.
        val seen = safety.version.value
        safety.turnedOn()
        assertEquals(seen, safety.version.value)
    }

    /** The Shaders screen says why one was turned off, until it is turned on again. */
    @Test
    fun theReasonIsKeptWhileItIsOff() {
        assertNull(safety.why())
        safety.trip(id, "the GPU takes 60 ms")
        assertEquals("the GPU takes 60 ms", ShaderSafety(store).why())
        safety.turnedOn()
        assertNull(safety.why())
        // One turned off without a reason doesn't keep the last one's.
        safety.trip(id, "slow")
        safety.trip(other)
        assertNull(safety.why())
    }

    /** Turned on again after each trip, it gives up at the third, unless it ran well in between. */
    @Test
    fun theThirdTripInARowIsTheLast() {
        assertEquals(1, safety.trip(id))
        safety.turnedOn()
        assertEquals(2, safety.trip(id))
        safety.turnedOn()
        assertEquals(3, safety.trip(id))
        assertEquals(ShaderSafety.MAX_TRIPS, 3)

        safety.turnedOn()
        safety.proven(id)
        assertEquals(1, safety.trip(id))
    }

    /**
     * The shaders found behind pages after one crash are turned off without counting toward `screen.shader`:
     * several of them are one crash, not several in a row.
     */
    @Test
    fun tripsThatDontCountLeaveTheCount() {
        assertEquals(1, safety.trip(id))
        val ids = (0..ShaderSafety.MAX_TRIPS).map { ShaderSafety.id("page$it", "half4 main() {}") }
        ids.forEach { assertEquals(1, safety.trip(it, "behind a page", counts = false)) }
        assertEquals(ids.last(), safety.tripped())
        assertEquals("1", store.values["shader.trips"])
        // Told once, as a counted one is.
        assertNull(safety.trip(ids.last(), counts = false))
        // With none before, there are none after.
        safety.proven(id)
        assertEquals(0, safety.trip(id, counts = false))
        assertNull(store.values["shader.trips"])
        assertEquals(1, safety.trip(other))
    }

    /**
     * A one-off that plays over another app has a mark of its own, on disk before it is compiled: home's mark
     * stays whose it is, and each goes without the other.
     */
    @Test
    fun aShaderOverAnAppHasAMarkOfItsOwn() {
        safety.begin(id)
        safety.arm(id)
        safety.overBegin(other)
        assertEquals(id, armed)
        assertEquals(other, store.values["shader.over"])
        assertEquals(listOf("shader.armed", "shader.over"), store.synced)
        // Another one's end leaves it, its own takes it away, and home's mark is as it was.
        safety.overEnd(id)
        assertEquals(other, store.values["shader.over"])
        safety.overEnd(other)
        assertNull(store.values["shader.over"])
        assertEquals(id, armed)
        safety.disarm(id)
        assertNull(armed)
    }

    /**
     * One that was playing over an app when Kolahal crashed or hung is found at the next start and kept from
     * other apps, also after another shader trips. Home's own mark is found apart from it.
     */
    @Test
    fun aCrashOverAnAppKeepsItFromOtherApps() {
        safety.arm(id)
        safety.overBegin(other)
        val next = ShaderSafety(store)
        assertFalse(next.overBarred(other))
        assertEquals(other, next.overRecover(Exit.CRASH))
        assertTrue(next.overBarred(other))
        assertFalse(next.overBarred(id))
        // The mark is gone: a second look finds nothing. Home's is still there to be found.
        assertNull(next.overRecover(Exit.CRASH))
        assertEquals(id, next.recover(Exit.CRASH))
        // Tripped as home's is, it stays kept from apps when another shader takes the trip's place.
        next.trip(other)
        next.trip(id)
        assertFalse(next.isTripped(other))
        assertTrue(next.overBarred(other))
        // A hang and an end nobody knows count as well, and several are kept.
        next.overBegin(id)
        assertEquals(id, ShaderSafety(store).overRecover(Exit.HANG))
        assertTrue(next.overBarred(id) && next.overBarred(other))
        next.overBegin(id)
        assertEquals(id, ShaderSafety(store).overRecover(Exit.UNKNOWN))
        assertEquals("$other\n$id", store.values["shader.over-barred"])
    }

    /** An update, a low memory or a force-stop while one plays over an app isn't its fault. */
    @Test
    fun anotherEndOverAnAppIsNotACrash() {
        safety.overBegin(id)
        val next = ShaderSafety(store)
        assertNull(next.overRecover(Exit.OTHER))
        assertNull(next.overRecover(Exit.CRASH))
        assertFalse(next.overBarred(id))
        assertNull(store.values["shader.over"])
    }

    /** It plays over apps again when the user turns a shader on, as a tripped one is drawn again; a changed file is another shader. */
    @Test
    fun turningAShaderOnLetsItPlayOverAppsAgain() {
        safety.overBegin(id)
        assertEquals(id, safety.overRecover(Exit.CRASH))
        assertTrue(safety.overBarred(id))
        assertFalse(safety.overBarred(other))
        // Not tripped, so nothing else changes: the screens aren't told.
        val seen = safety.version.value
        safety.turnedOn()
        assertFalse(safety.overBarred(id))
        assertEquals(seen, safety.version.value)
    }

    /** Only the last few are kept. */
    @Test
    fun theOldestKeptFromAppsMakesRoom() {
        val ids = (0..ShaderSafety.MAX_BARRED).map { ShaderSafety.id("s$it", "half4 main() {}") }
        for (one in ids) {
            safety.overBegin(one)
            assertEquals(one, safety.overRecover(Exit.CRASH))
        }
        assertFalse(safety.overBarred(ids.first()))
        assertTrue(ids.drop(1).all(safety::overBarred))
    }

    /**
     * The shaders behind widgets pages have marks of their own, on disk before they are compiled, one for each
     * shader drawn there: home's mark stays whose it is, and each goes without the others.
     */
    @Test
    fun aPageShaderHasAMarkOfItsOwn() {
        safety.begin(id)
        safety.arm(id)
        safety.begin(other, Mark.PAGE)
        assertEquals(id, armed)
        assertEquals(other, pageArmed)
        assertEquals(listOf("shader.armed", "shader.page-armed"), store.synced)
        // A second page's shader is marked beside the first.
        safety.arm(other, Mark.PAGE)
        safety.arm(third, Mark.PAGE)
        assertEquals("$other\n$third", pageArmed)
        // Home's own end leaves the pages' marks, and one page's end leaves home's and the other page's.
        safety.disarm(id)
        assertNull(armed)
        assertEquals("$other\n$third", pageArmed)
        safety.arm(id)
        safety.disarm(other, Mark.PAGE)
        assertEquals(third, pageArmed)
        assertEquals(id, armed)
        // The same shader on home and behind a page: each mark goes with its own surfaces.
        safety.arm(id, Mark.PAGE)
        safety.disarm(id)
        assertNull(armed)
        assertEquals("$third\n$id", pageArmed)
        safety.cancel(third, Mark.PAGE)
        assertEquals("$third\n$id", pageArmed)
        safety.disarm(third, Mark.PAGE)
        safety.disarm(id, Mark.PAGE)
        assertNull(pageArmed)
    }

    /** A compile behind a page that fails takes its mark back, and only its own. */
    @Test
    fun aPageShaderThatFailsToCompileTakesItsMarkBack() {
        safety.begin(id)
        safety.begin(id, Mark.PAGE)
        safety.cancel(id, Mark.PAGE)
        assertNull(pageArmed)
        assertEquals(id, armed)
    }

    /** Proven behind a page, it isn't marked there again; several are kept, and home's proven one stays. */
    @Test
    fun aProvenPageShaderIsNotMarkedAgain() {
        safety.proven(id)
        safety.arm(other, Mark.PAGE)
        safety.proven(other, Mark.PAGE)
        assertNull(pageArmed)
        safety.proven(third, Mark.PAGE)
        safety.disarm(other, Mark.PAGE)
        safety.arm(other, Mark.PAGE)
        safety.arm(third, Mark.PAGE)
        assertNull(pageArmed)
        // Home's own is still proven: no mark, no write.
        store.synced.clear()
        safety.arm(id)
        assertNull(armed)
        assertTrue(store.synced.isEmpty())
        // Proven on home only, a page marks it.
        safety.arm(id, Mark.PAGE)
        assertEquals(id, pageArmed)
    }

    /**
     * Shaders drawn behind pages when Kolahal crashed or hung are found at the next start, apart from home's, and
     * kept from the pages, also after another shader trips.
     */
    @Test
    fun aCrashBehindAPageKeepsItFromThePages() {
        safety.arm(id)
        safety.arm(other, Mark.PAGE)
        safety.arm(third, Mark.PAGE)
        val next = ShaderSafety(store)
        val seen = next.version.value
        assertEquals(listOf(other, third), next.pageRecover(Exit.CRASH))
        assertTrue(next.version.value > seen)
        assertTrue(next.pageBarred(other) && next.pageBarred(third))
        assertTrue(next.keptFromPages(other))
        assertFalse(next.pageBarred(id))
        // The marks are gone: a second look finds nothing. Home's is still there to be found.
        assertEquals(emptyList<String>(), next.pageRecover(Exit.CRASH))
        assertEquals(id, next.recover(Exit.CRASH))
        // Tripped, each is kept from home too; when home's takes the trip's place, the pages' stay kept from the pages.
        next.trip(other)
        assertTrue(next.isTripped(other))
        next.trip(id)
        assertFalse(next.isTripped(other))
        assertTrue(next.keptFromPages(other) && next.keptFromPages(id))
        assertFalse(ShaderSafety(store).keptFromPages(ShaderSafety.id("crt", "half4 main() { return half4(0); }")))
        // A hang and an end nobody knows count as well.
        next.begin(id, Mark.PAGE)
        assertEquals(listOf(id), ShaderSafety(store).pageRecover(Exit.HANG))
        next.begin(id, Mark.PAGE)
        assertEquals(listOf(id), ShaderSafety(store).pageRecover(Exit.UNKNOWN))
        assertEquals("$other\n$third\n$id", store.values["shader.page-barred"])
    }

    /** An update, a low memory or a force-stop while one is behind a page isn't its fault. */
    @Test
    fun anotherEndBehindAPageIsNotACrash() {
        safety.arm(id, Mark.PAGE)
        val next = ShaderSafety(store)
        assertEquals(emptyList<String>(), next.pageRecover(Exit.OTHER))
        assertEquals(emptyList<String>(), next.pageRecover(Exit.CRASH))
        assertFalse(next.pageBarred(id))
        assertNull(pageArmed)
    }

    /** Turning a shader on lets the pages draw it again, and the screens are told. */
    @Test
    fun turningAShaderOnLetsThePagesDrawItAgain() {
        safety.arm(id, Mark.PAGE)
        assertEquals(listOf(id), safety.pageRecover(Exit.CRASH))
        val seen = safety.version.value
        safety.turnedOn()
        assertFalse(safety.keptFromPages(id))
        assertTrue(safety.version.value > seen)
    }

    /** A crash that no shader had a part in, such as a card's own, leaves the shaders beside it on. */
    @Test
    fun aCrashElsewhereIsNoShadersFault() {
        fun report(error: String) = CrashText.format("Kolahal", "Android", "x", "crash in com.mtwabpin.kolahal, thread main, drawing the widget weather", error)
        val card = "java.lang.IllegalArgumentException: maxWidth(-8) must be >= than minWidth(0)\n\tat android.graphics.Canvas.drawRect(Canvas.java:1)\n\tat a.b(c:1)"
        assertEquals(Exit.OTHER, ShaderSafety.crashed(report(card)))
        assertEquals(Exit.CRASH, ShaderSafety.crashed(report("$card\nCaused by: x\n\tat android.graphics.RuntimeShader.setInputShader(RuntimeShader.java:9)")))
        assertEquals(Exit.CRASH, ShaderSafety.crashed(report("$card\n\tat android.graphics.Shader.getNativeInstance(Shader.java:9)")))
        assertEquals(Exit.CRASH, ShaderSafety.crashed(report("$card\n\tat android.graphics.RenderEffect.createRuntimeShaderEffect(RenderEffect.java:9)")))
        assertEquals("it may be the shader that took it", Exit.CRASH, ShaderSafety.crashed(report("java.lang.OutOfMemoryError: Failed to allocate")))
        assertEquals("nobody knows", Exit.CRASH, ShaderSafety.crashed(null))
        safety.arm(id, Mark.PAGE)
        safety.arm(third, Mark.PAGE)
        assertEquals(emptyList<String>(), safety.pageRecover(ShaderSafety.crashed(report(card))))
        assertFalse(safety.keptFromPages(id) || safety.keptFromPages(third))
        assertNull(pageArmed)
    }

    /** A dozen shader cards that ran well are all known: none is marked again as its page comes back. */
    @Test
    fun aDozenProvenShadersStayProven() {
        val ids = (1..12).map { ShaderSafety.id("s$it", "half4 main() {}") }
        ids.forEach { safety.proven(it, Mark.PAGE) }
        ids.forEach { safety.arm(it, Mark.PAGE) }
        assertNull(pageArmed)
    }

    /** Only the last few pages' shaders are marked, and kept from the pages. */
    @Test
    fun theOldestBehindAPageMakesRoom() {
        val ids = (0..ShaderSafety.MAX_BARRED).map { ShaderSafety.id("s$it", "half4 main() {}") }
        ids.forEach { safety.arm(it, Mark.PAGE) }
        assertEquals(ids.drop(1), ShaderSafety(store).pageRecover(Exit.CRASH))
        assertFalse(safety.pageBarred(ids.first()))
        assertTrue(ids.drop(1).all(safety::pageBarred))
    }

    @Test
    fun theShaderThatWasOnIsRemembered() {
        assertNull(safety.last)
        safety.last = "lcd"
        assertEquals("lcd", ShaderSafety(store).last)
    }
}
