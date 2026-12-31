// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.withUsageAccess
import com.mtwabpin.kolahal.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** `usage summary`, `week`, `month`, `year` and `full`: Android's weeks, months and years, read on a real device. */
@RunWith(AndroidJUnit4::class)
class UsageSummaryCommandsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val commands = CommandRunner(context)

    private fun texts(line: String) = commands.ownLines(line).map { StyledText.plain(it.text) }

    /** Without usage access it says to allow it, with a tap that opens the page. */
    @Test
    fun itNeedsUsageAccess() = withUsageAccess("ignore") {
        val denied = commands.ownLines("usage summary").single()
        assertEquals("Usage summary needs usage access\nTap to allow it", denied.text)
        assertEquals("allow usage", denied.ctx.values[LogContext.RUN])
    }

    /** `summary`: a line for each level that has data, each a tap that runs more. Skipped while Android has recorded none. */
    @Test
    fun theOverview() = withUsageAccess("allow") {
        val shown = commands.ownLines("usage summary")
        val first = StyledText.plain(shown.first().text)
        assumeFalse("no usage is recorded here yet", first == "No usage recorded yet")
        // A dim header over the columns, then the lines: no sentences around them.
        assertTrue(first, first.contains("since") && first.endsWith("≈ a day"))
        val rows = shown.drop(1)
        assertTrue(rows.isNotEmpty())
        rows.forEach { row ->
            assertTrue(
                row.text,
                Regex("\\d+ (days?|weeks?|months?|years?) +\\d+ \\w+( \\d{4})? +(\\d+h( \\d+m)?|\\d+m)").matches(
                    row.text
                )
            )
            assertTrue(
                row.ctx.values[LogContext.RUN].orEmpty(),
                Regex("usage \\d+|usage (week|month|year)").matches(row.ctx.values[LogContext.RUN].orEmpty())
            )
        }
    }

    /** `week` and `month` start with big numbers, ≈ before the time a day, then a table; no footnote. Skipped when neither has data. */
    @Test
    fun weeksAndMonths() = withUsageAccess("allow") {
        val recorded = listOf("week", "month").map { it to texts("usage $it") }
            .filterNot { (_, shown) -> shown.size == 1 && shown.single().startsWith("No usage recorded") }
        assumeTrue("no week or month is recorded here yet", recorded.isNotEmpty())
        for ((word, shown) in recorded) {
            // The time a day needs a week or a month that is over, or a week of the current one: a new emulator has neither.
            val over = shown.any { Regex(" – (?!now)").containsMatchIn(it) }
            val aDay = if (over) "≈(\\d+h( \\d+m)?|\\d+m) A day .*" else ""
            assertTrue(shown.first(), Regex("${aDay}Total").containsMatchIn(shown.first()))
            assertTrue(shown.toString(), shown.none { it.startsWith("Android's") })
            // A row for each week or month, with its total and its time a day.
            val head = if (word == "week") "Week" else "Month"
            assertTrue(shown.toString(), shown.any { it.startsWith("$head\tTotal\tA day") })
        }
    }

    /** `full` holds the overview and a part for each of weeks, months and years, in that order, each after its rule. */
    @Test
    fun full() = withUsageAccess("allow") {
        val shown = texts("usage full")
        val parts = listOf("weeks", "months", "years").map { shown.indexOf("── $it ──") }
        assertTrue(shown.toString(), parts.all { it > 0 } && parts == parts.sorted())
    }

    /** `year`: the big numbers, then a row for each year. Skipped while Android has recorded none. */
    @Test
    fun years() = withUsageAccess("allow") {
        val shown = texts("usage year")
        assumeFalse("no year is recorded here yet", shown.size == 1 && shown.single().startsWith("No usage recorded"))
        assertTrue(shown.first(), shown.first().contains("Total"))
        val rows = shown.first { it.startsWith("Year\tTotal\tA day") }.lines().drop(1)
        assertTrue(
            rows.toString(),
            rows.isNotEmpty() && rows.all {
                Regex("\\w+ \\d{4} – (\\w+ \\d{4}|now)\t.+\t.+").matches(it)
            })
    }

    /** `summary` and `full` take no app, so with words after them they are an app's name. */
    @Test
    fun wordsAfterSummaryAreAnApp() = withUsageAccess("allow") {
        assertEquals(listOf("No app matches 'summary zzqqxx'"), texts("usage summary zzqqxx"))
        assertEquals(listOf("No app matches 'full zzqqxx'"), texts("usage full zzqqxx"))
    }

    /** An app renamed like a word is still found: `usage weekly` is the app, `usage week` Android's weeks. */
    @Test
    fun anAppNamedLikeAWord() = withUsageAccess("allow") {
        val apps = AppRepository.get(context)
        val prefs = AppPrefs.get(context)
        apps.refresh()
        waitUntil("the app list") { apps.apps.value.isNotEmpty() }
        val app = apps.apps.value.first { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
        try {
            prefs.setLabel(app.key, "Weekly")
            apps.refresh()
            waitUntil("the new name") { apps.apps.value.any { it.key == app.key && it.label == "Weekly" } }
            // Found by the name it was given, shown by its own.
            val real = com.mtwabpin.kolahal.apps.AppNames.real(context, app)
            val shown = texts("usage weekly")
            assertTrue(shown.toString(), shown.first().contains("$real today"))
            val weeks = texts("usage week")
            assertTrue(weeks.toString(), weeks.none { it.contains("$real today") })
            assertTrue(
                weeks.toString(),
                weeks.first().startsWith("No usage recorded") || weeks.any { it.startsWith("Week\tTotal\tA day") })
        } finally {
            prefs.setLabel(app.key, null)
            apps.refresh()
        }
    }

    /** One app over the months: its own numbers, or that it has none; a name that matches no app says so. */
    @Test
    fun oneApp() = withUsageAccess("allow") {
        val shown = texts("usage month kolahal")
        assertTrue(
            shown.toString(),
            shown.first().startsWith("No use of ") || shown.first().contains("of screen time", ignoreCase = true)
        )
        if (shown.first().contains("of screen time", ignoreCase = true)) assertTrue(
            shown.toString(),
            shown.any { it.startsWith("Month\tTotal\tA day") })
        assertEquals(listOf("No app matches 'zzqqxx'"), texts("usage month zzqqxx"))
    }

    /** An app is found by the name you gave it, and shown by its own name. */
    @Test
    fun aRenamedAppShowsItsRealName() = withUsageAccess("allow") {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        val list = AppRepository.get(context)
        val app = list.apps.value.first { it.profile.kind == com.mtwabpin.kolahal.apps.ProfileKind.PERSONAL }
        try {
            prefs.setLabel(app.key, "Zzqq Renamed")
            list.refresh()
            waitUntil("the rename in the list") { list.apps.value.any { it.key == app.key && it.label == "Zzqq Renamed" } }
            val shown = texts("usage month Zzqq Renamed")
            assertTrue(shown.toString(), shown.none { it.contains("Zzqq Renamed") })
            assertTrue(shown.toString(), shown.none { it.startsWith("No app matches") })
        } finally {
            prefs.setLabel(app.key, null)
            list.refresh()
        }
    }

    private fun lua(code: String, uses: Set<String> = setOf("usage")): String? {
        val host =
            com.mtwabpin.kolahal.script.HostApi(
                context, "summarytest", scriptId = null, notifyEnabled = false,
                grants = com.mtwabpin.kolahal.script.ScriptAccess.Grants(
                    uses,
                    uses.associateWith { true }
                )
            )
        return runCatching {
            kotlinx.coroutines.runBlocking {
                com.mtwabpin.kolahal.script.LuaEngine().run(code, "t", host, 20_000, true)
            }
        }
            .exceptionOrNull()?.let { it.message ?: it.toString() }
    }

    /** `usage.summary` in a script: rows with their dates, nil without usage access, and a wrong period said so. */
    @Test
    fun usageSummaryInAScript() {
        withUsageAccess("allow") {
            val code = """
                local s = usage.summary("month")
                assert(s, "nil with access")
                for _, r in ipairs(s.rows) do
                  assert(r.from < r.to and r.seconds >= 0 and r.perDay >= 0, "a row")
                  assert(math.type(r.seconds) == "integer" and math.type(r.perDay) == "integer", "whole seconds")
                end
                assert(s.top, "top for all apps")
                local one = usage.summary("week", "com.android.settings")
                assert(one and one.top == nil, "no top for one app")
            """.trimIndent()
            assertEquals(null, lua(code))
            assertTrue(
                lua("usage.summary(\"decade\")").orEmpty(),
                lua("usage.summary(\"decade\")").orEmpty().contains("period must be")
            )
        }
        withUsageAccess("ignore") {
            assertEquals(
                null,
                lua("assert(usage.summary(\"year\") == nil)")
            )
        }
    }
}
