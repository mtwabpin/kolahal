// LAST_UPDATED: [2026-12-01 Tue 18:42]
// REVIEWED: no
package com.mtwabpin.kolahal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** A native crash's tombstone (Android 12+), read by [CrashText.tombstone]. The values are made up. */
class CrashTombstoneTest {
    /** A tiny protobuf writer, to build tombstones as Android writes them. */
    private class Pb {
        private val out = ByteArrayOutputStream()
        fun varint(field: Int, v: Long) = apply { key(field, 0); raw(v) }
        fun fixed64(field: Int, v: Long) = apply { key(field, 1); repeat(8) { out.write((v ushr (8 * it)).toInt() and 0xff) } }
        fun fixed32(field: Int, v: Int) = apply { key(field, 5); repeat(4) { out.write((v ushr (8 * it)) and 0xff) } }
        fun bytes(field: Int, b: ByteArray) = apply { key(field, 2); raw(b.size.toLong()); out.write(b) }
        fun string(field: Int, s: String) = bytes(field, s.toByteArray())
        fun message(field: Int, m: Pb) = bytes(field, m.toBytes())
        fun toBytes(): ByteArray = out.toByteArray()
        private fun key(field: Int, wire: Int) = raw((field.toLong() shl 3) or wire.toLong())
        private fun raw(v: Long) {
            var x = v
            while (x and 0x7fL.inv() != 0L) {
                out.write(((x and 0x7f) or 0x80).toInt())
                x = x ushr 7
            }
            out.write(x.toInt())
        }
    }

    private fun frame(file: String, function: String = "", offset: Long = 0, relPc: Long = 0) = Pb().apply {
        if (relPc != 0L) varint(1, relPc)
        varint(2, 0x7a00000000L + relPc) // pc
        varint(3, 0x7ff0000000L) // sp
        if (function.isNotEmpty()) string(4, function)
        if (offset != 0L) varint(5, offset)
        string(6, file)
        string(8, "0123456789abcdef") // build_id
    }

    private fun thread(id: Int, name: String, frames: List<Pb>) = Pb().apply {
        varint(1, id.toLong())
        string(2, name)
        message(3, Pb().string(1, "x0").varint(2, 0x5eed)) // a register
        string(7, "a backtrace note")
        frames.forEach { message(4, it) }
        message(5, Pb().string(1, "x0").string(2, "[anon:scudo]").bytes(4, "MEMORYBYTES".toByteArray()))
    }

    private fun threadEntry(tid: Int, t: Pb) = Pb().varint(1, tid.toLong()).message(2, t)

    private val crashingFrames = listOf(
        frame("/apex/com.android.runtime/lib64/bionic/libc.so", "abort", 164, 0x5c3a8),
        frame("/apex/com.android.art/lib64/libart.so", "art::JavaVMExt::JniAbort(char const*, char const*)", 1124, 0x3f1000),
        frame("/data/app/~~Rnd0mName==/com.mtwabpin.kolahal-Xy12Ab==/lib/arm64/libquickjs.so", "Java_com_dokar_quickjs_QuickJs_initGlobals", 184, 0x8a10),
        frame("/data/app/~~Rnd0mName==/com.mtwabpin.kolahal-Xy12Ab==/base.apk", relPc = 0x2f1c0),
    )

    private fun tombstone(abort: String? = "JNI ERROR (app bug): attempt to remove stale Global 0x1a2 (should be 0x1a6)") = Pb()
        .varint(1, 1) // arch: ARM64
        .string(2, "made/up/fingerprint:16/TEST.1/1:user/release-keys")
        .string(4, "2026-11-30 10:00:00.000000000+0530")
        .varint(5, 4100) // pid
        .varint(6, 4123) // tid
        .varint(7, 10234) // uid
        .string(9, "com.mtwabpin.kolahal:script")
        .message(10, Pb().varint(1, 6).string(2, "SIGABRT").varint(3, -1).string(4, "SI_QUEUE"))
        .apply { if (abort != null) string(14, abort) }
        .message(16, threadEntry(4100, thread(4100, "main", listOf(frame("/system/lib64/libother.so", "otherThreadOnly", 8, 0x100)))))
        .message(16, threadEntry(4123, thread(4123, "ScriptEngine", crashingFrames)))
        .message(17, Pb().varint(1, 0x7000).varint(2, 0x8000).string(7, "/data/app/mapped/secret-map.so"))
        .message(18, Pb().string(1, "main").message(2, Pb().string(5, "SomeTag").string(6, "a note the user typed")))
        .message(19, Pb().varint(1, 42).string(2, "/storage/emulated/0/Documents/private.txt"))
        .varint(22, 4096) // page_size
        .fixed64(900, 0x1122334455667788L) // unknown fields are skipped
        .fixed32(901, 0x11223344)
        .toBytes()

    private val expected = """
        JNI ERROR (app bug): attempt to remove stale Global 0x1a2 (should be 0x1a6)

        Signal 6 (SIGABRT), code -1 (SI_QUEUE)
        Thread: ScriptEngine (tid 4123)
          #00 libc.so (abort+164)
          #01 libart.so (art::JavaVMExt::JniAbort(char const*, char const*)+1124)
          #02 libquickjs.so (Java_com_dokar_quickjs_QuickJs_initGlobals+184)
          #03 base.apk (pc 0x2f1c0)
    """.trimIndent()

    @Test
    fun abortMessageSignalAndTheCrashingThreadsStack() {
        assertEquals(expected, CrashText.tombstone(tombstone(), 6))
    }

    @Test
    fun theRestOfTheTombstoneIsLeftOut() {
        val text = CrashText.tombstone(tombstone(), 6)!!
        for (left in listOf(
            "otherThreadOnly", "libother.so", "main", // another thread
            "a note the user typed", "SomeTag", // a log buffer
            "private.txt", "secret-map", "fingerprint", "kolahal:script",
            "x0", "5eed", "MEMORYBYTES", "scudo", "backtrace note", "0123456789abcdef",
        )) assertFalse(left, text.contains(left))
    }

    @Test
    fun installPathsBecomeFileNames() {
        val text = CrashText.tombstone(tombstone(), 6)!!
        assertFalse(text, text.contains("/"))
        assertFalse(text, text.contains("Rnd0mName"))
        assertTrue(text, text.contains(" libquickjs.so ("))
        assertTrue(text, text.contains(" base.apk ("))
    }

    @Test
    fun aFrameWithoutAFunctionShowsItsPc() {
        val text = CrashText.tombstone(tombstone(), 6)!!
        assertTrue(text, text.lines().contains("  #03 base.apk (pc 0x2f1c0)"))
    }

    /** A bad memory access: the signal has a fault address, and Android names a cause. */
    private fun segv(address: Long) = Pb()
        .varint(6, 812)
        .message(10, Pb().varint(1, 11).string(2, "SIGSEGV").varint(3, 1).string(4, "SEGV_MAPERR")
            .varint(8, 1).apply { if (address != 0L) varint(9, address) }) // proto3 leaves out a 0
        .message(15, Pb().string(1, "null pointer dereference"))
        .message(16, threadEntry(812, thread(812, "ScriptEngine", crashingFrames.drop(2).take(1))))
        .toBytes()

    @Test
    fun aFaultAddressAndACauseGoWithTheSignal() {
        assertEquals(
            """
            Signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0
            Cause: null pointer dereference
            Thread: ScriptEngine (tid 812)
              #00 libquickjs.so (Java_com_dokar_quickjs_QuickJs_initGlobals+184)
            """.trimIndent(),
            CrashText.tombstone(segv(0), 11),
        )
        val far = CrashText.tombstone(segv(0x7b1c2d3e40L), 11)!!
        assertEquals("Signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x7b1c2d3e40", far.lines().first())
    }

    @Test
    fun noFaultAddressOrCauseWhenTheTombstoneHasNone() {
        val text = CrashText.tombstone(tombstone(), 6)!!
        assertFalse(text, text.contains("fault addr"))
        assertFalse(text, text.contains("Cause"))
        assertTrue(text, text.lines().contains("Signal 6 (SIGABRT), code -1 (SI_QUEUE)"))
    }

    @Test
    fun theSummaryIsTheAbortMessage() {
        val report = CrashText.format(
            app = "Kolahal 0.5.29 (56, play)",
            device = "Android 16 (API 36) · made-up phone",
            time = "2026-11-30 10:00:00 +0530",
            what = "native crash in com.mtwabpin.kolahal:script, pid 4100",
            body = CrashText.tombstone(tombstone(), 6) + "\n\ncrash",
        )
        val summary = "JNI ERROR (app bug): attempt to remove stale Global 0x1a2 (should be 0x1a6)"
        assertEquals(summary, CrashText.summary(report))
        assertEquals(summary, CrashText.shortName(CrashText.summary(report)))
    }

    @Test
    fun withoutAnAbortMessageTheSignalComesFirst() {
        val text = CrashText.tombstone(tombstone(abort = null), 6)!!
        assertEquals("Signal 6 (SIGABRT), code -1 (SI_QUEUE)", text.lines().first())
    }

    @Test
    fun androidsSignalNumberStandsInForAMissingSignal() {
        val bytes = Pb().varint(6, 77).message(16, threadEntry(77, thread(77, "RenderThread", crashingFrames.take(1)))).toBytes()
        assertEquals(
            "Signal 11 (SIGSEGV)\nThread: RenderThread (tid 77)\n  #00 libc.so (abort+164)",
            CrashText.tombstone(bytes, 11),
        )
    }

    @Test
    fun onlyTheTopFramesAreShown() {
        val frames = (0 until 30).map { frame("/system/lib64/libdeep.so", "f$it", 4, 0x10L + it) }
        val bytes = Pb().varint(6, 5).message(16, threadEntry(5, thread(5, "deep", frames))).toBytes()
        val lines = CrashText.tombstone(bytes)!!.lines()
        assertEquals("Thread: deep (tid 5)", lines[0])
        assertEquals("  #23 libdeep.so (f23+4)", lines[24])
        assertEquals("  (6 more frames)", lines[25])
        assertEquals(26, lines.size)
    }

    @Test
    fun brokenBytesNeverThrow() {
        val good = tombstone()
        // Cut short anywhere: what came before the cut, or null.
        for (n in good.indices) CrashText.tombstone(good.copyOf(n), 6)
        // The cut keeps the abort message once it's whole.
        val cut = CrashText.tombstone(good.copyOf(good.size - 40), 6)!!
        assertTrue(cut, cut.startsWith("JNI ERROR (app bug)"))
        assertNull(CrashText.tombstone(ByteArray(0)))
        assertNull(CrashText.tombstone(ByteArray(64) { 0xff.toByte() }))
        assertNull(CrashText.tombstone(byteArrayOf(0x0f, 1, 2, 3))) // wire type 7
        assertNull(CrashText.tombstone(byteArrayOf(0x72, 0x7f, 'a'.code.toByte()))) // a length past the end
        val random = Random(29)
        repeat(2000) { CrashText.tombstone(random.nextBytes(random.nextInt(1, 300)), 6) }
        // Garbage inside a thread: the signal and the abort message still show.
        val odd = Pb().varint(6, 9).message(10, Pb().varint(1, 11).string(2, "SIGSEGV").varint(3, 1).string(4, "SEGV_MAPERR"))
            .string(14, "boom").message(16, Pb().varint(1, 9).bytes(2, byteArrayOf(0x22, 0x7f, 0x01))).toBytes()
        assertEquals("boom\n\nSignal 11 (SIGSEGV), code 1 (SEGV_MAPERR)", CrashText.tombstone(odd, 11))
    }
}
