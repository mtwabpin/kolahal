// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a plugin has to be set up ([PluginSetup]), what the phone keeps of it ([SetupState]), and what a setup says ([SetupStep]). */
class PluginSetupTest {
    private val a = DataFile("words.json", 5, "a".repeat(64), "https://example.com/words.json")
    private val b = DataFile("birds.jsonl", 7, "b".repeat(64))

    private fun header(vararg lines: String) = ScriptMeta.parse(lines.joinToString("\n") { "-- $it" } + "\nlog(1)")
    private val both = header("@data words.json, birds.jsonl", "@setup")
    private val ready = SetupState(wanted = listOf(a, b), current = listOf(a, b)).let { it.copy(done = PluginSetup.stamp(both, it)) }

    /** Download again on its Stored data page: it is due, and goes on with the data it has until then. */
    @Test
    fun askedForAnewItIsDueAndNotBlocked() {
        assertTrue(PluginSetup.due(both, ready.copy(again = 5)))
        assertFalse(PluginSetup.blocked(both, ready.copy(again = 5)))
    }

    @Test
    fun theHeaderSaysWhetherAPluginIsSetUp() {
        assertFalse(PluginSetup.needed(header("@title T")))
        assertTrue(PluginSetup.needed(header("@setup")))
        assertTrue(PluginSetup.needed(header("@data words.json")))
        assertFalse(PluginSetup.due(header("@title T"), SetupState()))
        assertFalse(PluginSetup.blocked(header("@title T"), SetupState()))
    }

    @Test
    fun theHeaderIsRead() {
        assertEquals(listOf("words.json", "birds.jsonl", "a.json"), ScriptMeta.data("-- @data words.json, Birds.jsonl  x.csv\n-- @data words.json a.json\r\nlog(1)"))
        assertEquals(emptyList<String>(), ScriptMeta.data("-- @title T\nlocal s = [[\n// @data electrons 8\n]]\n-- @data words.json"))
        assertEquals(emptyList<String>(), ScriptMeta.data("-- the @data line\n-- @database words.json"))
        assertEquals(PluginDataFiles.MAX_FILES, ScriptMeta.data((1..30).joinToString("\n") { "-- @data f$it.json" }).size)
        for ((line, number) in listOf("@setup" to 1, "@setup  2 " to 2, "@setup later" to 1, "@setup 0" to 1, "@setups 3" to null, "@title T" to null)) {
            assertEquals(line, number, ScriptMeta.setup("// $line\nlog(1);"))
        }
        assertNull("only the header counts", ScriptMeta.setup("log(1)\n-- @setup"))
    }

    @Test
    fun itIsDueUntilItWasSetUp() {
        assertTrue(PluginSetup.due(both, SetupState(wanted = listOf(a, b))))
        assertTrue("nothing of it runs before", PluginSetup.blocked(both, SetupState(wanted = listOf(a, b))))
        assertFalse(PluginSetup.due(both, ready))
        assertFalse(PluginSetup.blocked(both, ready))
    }

    @Test
    fun itIsDueAgainWhenAFileOrTheNumberChanged() {
        val other = ready.copy(wanted = listOf(a.copy(sha256 = "c".repeat(64)), b))
        assertTrue(PluginSetup.due(both, other))
        assertFalse("it goes on with the data it has", PluginSetup.blocked(both, other))
        assertTrue(PluginSetup.due(header("@data words.json, birds.jsonl", "@setup 2"), ready))
        assertFalse("1 is what no number is", PluginSetup.due(header("@data words.json, birds.jsonl", "@setup 1"), ready))
        assertTrue("a file went", PluginSetup.due(header("@data words.json", "@setup"), ready))
        assertTrue("the setup's code came", PluginSetup.due(both, ready.copy(done = PluginSetup.stamp(header("@data words.json, birds.jsonl"), ready))))
        // What makes no other data: the order, another address, a file the header doesn't name.
        assertFalse(PluginSetup.due(header("@title T", "@data birds.jsonl words.json", "@setup"), ready))
        assertFalse(PluginSetup.due(both, ready.copy(wanted = listOf(b, a.copy(url = null), b.copy(name = "old.json")))))
    }

    @Test
    fun aFileNobodySaidAnythingOfIsUnknown() {
        assertEquals(emptyList<String>(), PluginSetup.unknown(both, ready))
        assertEquals(listOf("birds.jsonl"), PluginSetup.unknown(both, SetupState(wanted = listOf(a))))
        assertNotEquals(PluginSetup.stamp(both, SetupState()), PluginSetup.stamp(both, ready))
    }

    @Test
    fun itStartsByItselfOnlyAfterAnUpdate() {
        val updated = ready.copy(wanted = listOf(a.copy(sha256 = "c".repeat(64)), b))
        val stamp = PluginSetup.stamp(both, updated)
        assertTrue(PluginSetup.byItself(both, updated, 1_000))
        assertFalse("nothing changed", PluginSetup.byItself(both, ready, 1_000))
        assertFalse("the first one waits for you", PluginSetup.byItself(both, SetupState(wanted = listOf(a, b)), 1_000))
        assertFalse("a file is unknown", PluginSetup.byItself(both, ready.copy(wanted = listOf(a)), 1_000))
        val hour = 60 * 60_000L
        val failed = updated.copy(failed = SetupState.Failure(stamp, "no", hour))
        assertFalse(PluginSetup.byItself(both, failed, hour))
        assertFalse(PluginSetup.byItself(both, failed, 6 * hour))
        assertTrue(PluginSetup.byItself(both, failed, 7 * hour))
        assertTrue("the clock was set back", PluginSetup.byItself(both, failed, 0))
        assertTrue("another version failed", PluginSetup.byItself(both, updated.copy(failed = SetupState.Failure("x", "no", hour)), hour))
    }

    /** An update that brings the first setup: the plugin ran before, so it starts by itself. */
    @Test
    fun aPluginThatRanBeforeIsSetUpByItself() {
        val first = SetupState(wanted = listOf(a, b))
        val plain = header("@title T")
        assertTrue(PluginSetup.ran(plain, SetupState(), on = true))
        assertFalse("it was off", PluginSetup.ran(plain, SetupState(), on = false))
        assertTrue(PluginSetup.ran(both, ready, on = true))
        assertFalse("it never ran", PluginSetup.ran(both, first, on = true))
        assertTrue("another update before it was done", PluginSetup.ran(both, first.copy(auto = true), on = true))
        assertTrue(PluginSetup.byItself(both, first.copy(auto = true), 1_000))
        assertTrue("nothing of it runs until then", PluginSetup.blocked(both, first.copy(auto = true)))
        assertFalse(PluginSetup.byItself(both, first.copy(auto = true, failed = SetupState.Failure(PluginSetup.stamp(both, first), "no", 1_000)), 2_000))
    }

    /** A setup that ended with its process is tried again later, and after three in a row only once a day, which the log says once. */
    @Test
    fun oneThatKeepsEndingWithItsProcessIsTriedOnceADay() {
        val updated = ready.copy(wanted = listOf(a.copy(sha256 = "c".repeat(64)), b))
        val stamp = PluginSetup.stamp(both, updated)
        val day = 24 * 60 * 60_000L
        fun died(times: Int, of: String = stamp, said: Boolean = false) = updated.copy(failed = SetupState.Failure(of, PluginSetup.DIED, 1_000, times, said))
        assertFalse(PluginSetup.byItself(both, died(1), 2_000))
        assertTrue(PluginSetup.byItself(both, died(2), day))
        assertFalse(PluginSetup.byItself(both, died(3), day))
        assertTrue(PluginSetup.byItself(both, died(3), day + 1_000))
        assertTrue(PluginSetup.byItself(both, died(7, said = true), day + 1_000))
        assertTrue("another version did", PluginSetup.byItself(both, died(3, "x"), 2_000))

        assertFalse(PluginSetup.toSay(both, died(2)))
        assertTrue(PluginSetup.toSay(both, died(3)))
        assertFalse(PluginSetup.toSay(both, died(4, said = true)))
        assertFalse(PluginSetup.toSay(both, died(3, "x")))
        assertEquals(
            "Learn couldn't be set up\nThe plugin process ended 3 times during the setup\nKolahal tries again once a day at most\n'gui learn' sets it up now",
            PluginSetup.died("Learn", "learn", blocked = true),
        )
        assertTrue(PluginSetup.died("Learn", "learn", blocked = false).endsWith("\nUntil then it goes on with the data it has"))
    }

    @Test
    fun aLostFileMakesItDue() {
        val lost = ready.copy(lost = true)
        assertTrue(PluginSetup.due(both, lost))
        assertFalse("it goes on with its database", PluginSetup.blocked(both, lost))
        assertTrue(PluginSetup.byItself(both, lost, 1_000))
        assertEquals("only the phone's files say so", ready, SetupState.decode(lost.encode()))
    }

    @Test
    fun theListIsAskedAgain() {
        assertFalse(PluginSetup.stale(ready, "v1"))
        assertFalse(PluginSetup.stale(ready.copy(of = "v1"), "v1"))
        assertFalse("not from a list any more", PluginSetup.stale(ready.copy(of = "v1"), null))
        assertTrue(PluginSetup.stale(ready.copy(of = "v1"), "v2"))
        val stamp = PluginSetup.stamp(both, ready)
        fun failed(of: String, text: String) = PluginSetup.mismatched(both, ready.copy(failed = SetupState.Failure(of, text, 1)))
        assertTrue(failed(stamp, "words.json ${PluginSetup.MISMATCH}\n${PluginSetup.MISMATCH_HINT}"))
        assertFalse(failed("x", "words.json ${PluginSetup.MISMATCH}"))
        assertFalse(failed(stamp, "The data can't be downloaded"))
        assertFalse(PluginSetup.mismatched(both, ready))
    }

    @Test
    fun theStateIsReadBackAsItWasWritten() {
        for (state in listOf(SetupState(), ready, ready.copy(of = "v1", auto = true, failed = SetupState.Failure("x", "y", 5, 2, said = true)), ready.copy(done = null, failed = SetupState.Failure("setup 1\nx", "It \"failed\"\nTry again", 12345678901234)))) {
            assertEquals(state, SetupState.decode(state.encode()))
            assertEquals(state.copy(again = 5), SetupState.decode(state.copy(again = 5).encode()))
        }
        for (broken in listOf("", "[]", "{", "null", "{\"wanted\":3}", "{\"wanted\":[1,{\"name\":\"x\"}]}")) assertEquals(broken, SetupState(), SetupState.decode(broken))
    }

    @Test
    fun aStepSaysHowFarItIs() {
        assertEquals(SetupStep("Reading"), SetupStep.of("Reading", null, null))
        assertNull(SetupStep.of("Reading", null, null).share)
        assertEquals(0.3f, SetupStep.of("Reading", 3, 10).share)
        assertEquals("more than all is all", 1f, SetupStep.of("Reading", 12.0, 10L).share)
        assertEquals(0f, SetupStep.of("Reading", -1, 10).share)
        for ((done, total) in listOf(3 to null, null to 10, 3 to 0, 3 to -1, "3" to 10, Double.NaN to 10, 3 to Double.POSITIVE_INFINITY)) {
            val e = runCatching { SetupStep.of("Reading", done, total) }.exceptionOrNull()
            assertTrue("$done of $total", e?.message.orEmpty().startsWith("setup.step: done and total are numbers"))
        }
        for (step in listOf(SetupStep("Reading \"words\""), SetupStep("é", 3.0, 10.0), SetupStep("Downloading", 3.0, 10.0, bytes = true))) assertEquals(step, SetupStep.decode(step.encode()))
        assertNull("half written", SetupStep.decode("{\"text\":\"Rea"))
    }

    /** A setup may say a step for each row: after the first thousand, ten a second go out. */
    @Test
    fun stepsAreLimited() {
        var now = 0L
        val said = ArrayList<SetupStep>()
        val steps = SetupSteps({ now }) { said += it }
        repeat(1_000) { steps.say(SetupStep("$it")) }
        assertEquals(1_000, said.size)
        repeat(500) {
            now++
            steps.say(SetupStep("$it"))
        }
        assertEquals(1_005, said.size)
    }
}
