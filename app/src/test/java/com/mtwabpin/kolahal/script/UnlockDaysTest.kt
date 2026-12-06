// LAST_UPDATED: [2026-11-30 Mon 22:37]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** How `device.unlocks(days)` reads its argument ([unlockDays]). The counts themselves are read on a device. */
class UnlockDaysTest {
    /** No argument is the call from before: today's count as a number, not a list. */
    @Test
    fun noArgumentAsksForNoList() {
        assertEquals(null, unlockDays(null))
    }

    /** Lua passes every number as a double. JavaScript passes a whole number as an int or a long. */
    @Test
    fun aNumberIsThatManyDays() {
        assertEquals(7, unlockDays(7.0))
        assertEquals(7, unlockDays(7))
        assertEquals(7, unlockDays(7L))
        assertEquals(1, unlockDays(1))
        assertEquals(MAX_UNLOCK_DAYS, unlockDays(30))
    }

    @Test
    fun aFractionIsDropped() {
        assertEquals(7, unlockDays(7.9))
        assertEquals(1, unlockDays(1.5))
    }

    /** As the `unlocks` command does: at least today, at most 30 days. */
    @Test
    fun outOfRangeIsHeldAtTheNearestEnd() {
        assertEquals(1, unlockDays(0))
        assertEquals(1, unlockDays(-3))
        assertEquals(1, unlockDays(0.2))
        assertEquals(30, unlockDays(31))
        assertEquals(30, unlockDays(365.0))
        assertEquals(30, unlockDays(Double.POSITIVE_INFINITY))
        assertEquals(1, unlockDays(Double.NEGATIVE_INFINITY))
        assertEquals(1, unlockDays(Double.NaN))
    }

    @Test
    fun anythingElseIsAnErrorThatSaysWhatToPass() {
        for (wrong in listOf("7", "week", true, listOf(7), mapOf("days" to 7))) {
            val e = assertThrows(wrong.toString(), IllegalArgumentException::class.java) {
                unlockDays(wrong)
            }
            assertEquals("device.unlocks: days must be a number from 1 to 30", e.message)
        }
    }

    /** `device.unlockLimit()` ([unlockLimitOf]): the limit you set, or nil/null for 0, which is none. */
    @Test
    fun unlockLimitIsTheSettingOrNil() {
        assertEquals(40, unlockLimitOf(40))
        assertEquals(1, unlockLimitOf(1))
        assertEquals(500, unlockLimitOf(500))
        // 0 is the setting's default: no limit.
        assertEquals(null, unlockLimitOf(Keys.USAGE_UNLOCK_LIMIT.default))
        assertEquals(null, unlockLimitOf(0))
    }

    /**
     * Both engines bind `device.unlockLimit()` to the one host call, which reads the setting the
     * :script process is given (a setting not in [SharedSettings.KEYS] would always read 0). It needs
     * no `@uses` item, and the editor's reference has it.
     */
    @Test
    fun unlockLimitInBothEngines() {
        val lua = sourceFile("src/main/java/com/mtwabpin/kolahal/script/LuaEngine.kt").readText()
        val js = sourceFile("src/main/java/com/mtwabpin/kolahal/script/JsEngine.kt").readText()
        assertTrue(lua.contains("\"unlockLimit\" to { l: Lua -> l.pushValue(host.unlockLimit()); 1 },"))
        assertTrue(js.contains("function(\"unlockLimit\") { host.unlockLimit() }"))
        assertTrue(Keys.USAGE_UNLOCK_LIMIT in SharedSettings.KEYS)
        assertTrue(ScriptCheck.NEEDS.values.none { it.containsMatchIn("device.unlockLimit()") })
        for (lang in listOf(ScriptLang.LUA, ScriptLang.JS)) {
            assertEquals(emptyList<ScriptCheck.Issue>(), ScriptCheck.check("log(device.unlockLimit())", lang))
        }
        assertTrue(ApiDocs.all.any { it.name == "device.unlockLimit" })
    }
}
