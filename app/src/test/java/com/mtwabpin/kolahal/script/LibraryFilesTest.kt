// LAST_UPDATED: [2026-12-12 Sat 02:10]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The scripts bundled in assets/library, read as the editor reads them. */
class LibraryFilesTest {
    private val files = sourceFile("src/main/assets/library").listFiles().orEmpty()
        .mapNotNull { f -> ScriptLang.of(f.extension)?.let { f to it } }.sortedBy { it.first.name }

    @Test
    fun theyAreAllThere() {
        assertEquals(60, files.size)
    }

    /**
     * No script has the name of a built-in command or of one of its synonyms. Such a script can't
     * be installed ([ScriptLibrary.install]). So the Unlocks widget's script is `unlock-chart`,
     * not `unlocks`.
     */
    @Test
    fun noneHasABuiltInCommandsName() {
        val taken = files.map { it.first.nameWithoutExtension }
            .filter { it in CommandCatalog.RESERVED_NAMES }
        assertEquals(emptyList<String>(), taken)
    }

    /**
     * unlock-chart asks for nothing: the unlock counts need no access. A word such as `url` or
     * `status` anywhere in its text, even in a comment, would give it a switch
     * ([ScriptMeta.usesInternet], [ScriptMeta.setsStatus]).
     */
    @Test
    fun unlockChartAsksForNoAccess() {
        val code = files.single { it.first.name == "unlock-chart.lua" }.first.readText()
        assertEquals(emptyList<String>(), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET, "unlock"), ScriptAccess.items(code))
        assertFalse(ScriptMeta.postsNotifications(code))
    }

    /**
     * The scripts a new install starts with ([ScriptLibrary.STARTING_SCRIPTS]) are library scripts,
     * and none asks for anything a person grants: no `@uses` item, no `@secret`, no site. They are
     * installed switched on at the first start, and nobody was asked, so switching them on allows
     * nothing ([ScriptAccess.allowUndecided]).
     */
    @Test
    fun startingScriptsAskForNothing() {
        for (name in ScriptLibrary.STARTING_SCRIPTS) {
            val file = files.singleOrNull { it.first.nameWithoutExtension == name }
            assertNotNull("$name is not in the library", file)
            val code = file!!.first.readText()
            assertEquals(name, emptySet<String>(), ScriptMeta.uses(code))
            assertEquals(name, emptyList<ScriptMeta.Secret>(), ScriptMeta.secrets(code))
            assertFalse(name, ScriptMeta.usesInternet(code))
            assertEquals(name, emptyList<String>(), ScriptAccess.asksFor(code))
            assertEquals(name, emptyMap<String, Boolean>(), ScriptAccess.allowUndecided(code, emptyMap()))
        }
    }

    /** headlines and webnumber go online, and ask for nothing else. */
    @Test
    fun headlinesAndWebnumberAskOnlyForTheInternet() {
        for (name in listOf("headlines.js", "webnumber.js")) {
            val code = files.single { it.first.name == name }.first.readText()
            assertEquals(name, listOf(ScriptAccess.INTERNET), ScriptAccess.asksFor(code))
            assertEquals(
                name,
                listOf(ScriptAccess.INTERNET, ScriptAccess.WIDGET),
                ScriptAccess.items(code)
            )
            assertFalse(name, ScriptMeta.postsNotifications(code))
        }
    }

    /**
     * None asks for a newer Kolahal than the one it comes with ([ScriptMeta.needsNewer]): it could call
     * what this build doesn't have. A -dev build counts as its release, so 0.5.17-dev ships @requires 0.5.17.
     */
    @Test
    fun noneNeedsANewerKolahal() {
        val newer = files.map { it.first }.filter { ScriptMeta.needsNewer(it.readText(), BuildConfig.VERSION_NAME) }
            .map { "${it.name} (${ScriptMeta.requires(it.readText())})" }
        assertEquals(BuildConfig.VERSION_NAME, emptyList<String>(), newer)
    }

    /** The icon names of the font in the assets, as the app reads them, for an `@icon` line. */
    private fun <T> withSymbols(block: () -> T): T {
        val names = sourceFile("src/main/assets/${MaterialSymbols.NAMES_FILE}").readText()
        MaterialSymbols.install { names }
        return try {
            block()
        } finally {
            MaterialSymbols.install { null }
        }
    }

    /** Nothing the editor would point out on saving one. */
    @Test
    fun nothingToPointOut() = withSymbols {
        for ((f, lang) in files) assertEquals(
            f.name,
            emptyList<ScriptCheck.Issue>(),
            ScriptCheck.check(f.readText(), lang)
        )
    }

    /** charge-reminder's log lines end with a charging battery in place of its name. */
    @Test
    fun chargeReminderHasAnIcon() = withSymbols {
        val code = files.single { it.first.name == "charge-reminder.lua" }.first.readText()
        assertEquals("battery_charging_full", ScriptMeta.icon(code))
    }

    /** Each `@option` is read, and each `options.<name>` read is declared: a typo would be nil. */
    @Test
    fun optionsDeclaredAreTheOnesRead() {
        val read = Regex("""\boptions\.(\w+)""")
        for ((f, _) in files) {
            val code = f.readText()
            val declared = ScriptMeta.options(code).map { it.name }.toSet()
            val body = code.lines()
                .filterNot { it.trimStart().startsWith("--") || it.trimStart().startsWith("//") }
                .joinToString("\n")
            assertEquals(f.name, declared, read.findAll(body).map { it.groupValues[1] }.toSet())
        }
        val withOptions = files.filter { (f, _) -> ScriptMeta.options(f.readText()).isNotEmpty() }
            .map { it.first.nameWithoutExtension }
        assertEquals(
            listOf(
                "aqi",
                "charge-reminder",
                "counter",
                "cricket",
                "crypto",
                "exchange",
                "football",
                "forecast",
                "habit",
                "headlines",
                "hn",
                "lobsters",
                "night-dnd",
                "template-timer-js",
                "template-timer",
                "template-widget-js",
                "template-widget-list-js",
                "template-widget-list",
                "template-widget",
                "tty-clock",
                "unused-apps",
                "weather",
                "webnumber",
                "wikipedia",
                "wiktionary",
                "world-clocks"
            ), withOptions
        )
    }

    @Test
    fun choicesAndQuotedDefaults() {
        fun options(name: String) =
            ScriptMeta.options(files.single { it.first.name == name }.first.readText())
                .associateBy { it.name }
        assertEquals(
            listOf("priority", "alarms", "none"),
            options("night-dnd.lua").getValue("mode").choices
        )
        assertEquals("bitcoin ethereum", options("crypto.js").getValue("coins").default)
        assertEquals("EUR GBP INR JPY", options("exchange.js").getValue("to").default)
        assertEquals("", options("weather.lua").getValue("city").default)
        // A default with a colon and slashes is read whole. webnumber starts with nothing set.
        assertEquals("https://hnrss.org/frontpage", options("headlines.js").getValue("url").default)
        assertEquals(
            listOf("", "", ""),
            listOf("url", "path", "label").map { options("webnumber.js").getValue(it).default })
    }
}
