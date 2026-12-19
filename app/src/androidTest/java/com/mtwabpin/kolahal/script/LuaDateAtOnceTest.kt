// LAST_UPDATED: [2026-12-19 Sat 20:57]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * `os.date` in several plugins at once, as on an unlock (every `@on unlock` plugin and the widgets).
 * This Lua is built without localtime_r, so the real os.date fills the C library's one `struct tm` for
 * the whole process: without [LuaEngine]'s lock another plugin's call changed it half-way through, and
 * os.date gave part of another day (unlock-times: "bad argument #1 to 'floor' (number expected, got nil)").
 */
@RunWith(AndroidJUnit4::class)
class LuaDateAtOnceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun host() = HostApi(context, "t", scriptId = null, notifyEnabled = false)

    private fun lua(code: String) = runBlocking { LuaEngine().run(code, "t", host(), 5_000, repl = false) }

    /**
     * Each run names its own day, far from the others', in a tight loop for a few seconds: local time,
     * UTC (`!`, gmtime fills the same struct) and a `*t` table. Every answer is its own day.
     */
    @Test
    fun manyPluginsAtOnceEachGetTheirOwnDay() = runBlocking {
        val zone = ZoneId.systemDefault()
        val results = (0 until WORKERS).map { worker ->
            // Noon, so no clock change moves the day: 1 Jan 2001 and every 97 days after.
            val day = LocalDate.of(2001, 1, 1).plusDays(97L * worker)
            val utc = worker % 3 == 1
            val t = day.atTime(12, 0).atZone(if (utc) ZoneOffset.UTC else zone).toEpochSecond()
            val get = when (worker % 3) {
                0 -> "os.date('%Y-%m-%d', t)"
                1 -> "os.date('!%Y-%m-%d', t)"
                else -> "(function() local d = os.date('*t', t) return string.format('%04d-%02d-%02d', d.year, d.month, d.day) end)()"
            }
            val code = """
                local t, want = $t, '$day'
                local n, bad, first = 0, 0, nil
                local stop = os.time() + $SECONDS
                while os.time() < stop do
                  for _ = 1, 100 do
                    local got = $get
                    n = n + 1
                    if got ~= want then bad = bad + 1; first = first or got end
                  end
                end
                return n .. ' ' .. bad .. ' ' .. tostring(first)
            """.trimIndent()
            async(Dispatchers.Default) {
                day to LuaEngine().run(code, "t$worker", host(), (SECONDS + 10) * 1000L, repl = false)
            }
        }.awaitAll()
        results.forEachIndexed { worker, (day, out) ->
            val (n, bad, first) = out!!.split(" ")
            assertEquals("run $worker ($day): $bad of $n answers were another day, first $first", "0", bad)
            assertTrue("run $worker made only $n calls", n.toInt() > 1_000)
        }
    }

    /** os.date as it was: results, and an error from the line that called it, by the name it was called by. */
    @Test
    fun osDateKeepsItsAnswersAndErrors() {
        assertEquals("function", lua("return type(os.date)"))
        assertEquals("1970-01-02 03:04:05", lua("return os.date('!%Y-%m-%d %H:%M:%S', 97445)"))
        assertEquals(
            "1970 1 2 3 4 5 6 2 false",
            lua("local d = os.date('!*t', 97445) return table.concat({ d.year, d.month, d.day, d.hour, d.min, d.sec, d.wday, d.yday, tostring(d.isdst) }, ' ')"),
        )
        assertEquals("1", lua("return select('#', os.date())"))
        assertEquals("1970", lua("return os.date('!%Y', 5, 'extra')"))
        assertEquals("1970", lua("return coroutine.wrap(function() return os.date('!%Y', 0) end)()"))
        assertEquals("nil", lua("return tostring(__kolahal_date)"))

        fun error(call: String) = lua("local ok, e = pcall(function() $call end) return tostring(ok) .. ' ' .. tostring(e)")
        assertEquals("false t:1: bad argument #1 to 'date' (invalid conversion specifier '%Q')", error("return os.date('%Q')"))
        assertEquals("false t:1: bad argument #1 to 'date' (string expected, got table)", error("local r = os.date({}) return r"))
        assertEquals("false t:1: bad argument #2 to 'date' (number expected, got string)", error("return os.date('%Y', 'x')"))
        assertEquals("false t:1: bad argument #1 to 'd' (invalid conversion specifier '%Q')", error("local d = os.date; return d('%Q')"))
        assertEquals("false t:1: calling 'date' on bad self (string expected, got table)", error("return os:date('%Y')"))
        assertEquals(
            "false bad argument #1 to 'os.date' (invalid conversion specifier '%Q')",
            lua("local ok, e = pcall(os.date, '%Q') return tostring(ok) .. ' ' .. tostring(e)"),
        )
        // An error leaves the lock free: the next call, here and in another run, answers.
        assertEquals("1970", lua("pcall(os.date, '%Q') return os.date('!%Y', 0)"))
        assertEquals("1970", runBlocking(Dispatchers.Default) { LuaEngine().run("return os.date('!%Y', 0)", "t", host(), 5_000, repl = false) })
    }

    private companion object {
        const val WORKERS = 9
        const val SECONDS = 4
    }
}
