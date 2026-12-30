// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plugins shared in kolahal-scripts, read as this version's editor reads them: Get plugins offers them to it. The copies in
 * src/shared/scripts are made by tools/copy-shared.mjs.
 */
class LibraryFilesTest {
    private val files = sourceFile("src/shared/scripts").listFiles().orEmpty()
        .mapNotNull { f -> ScriptLang.of(f.extension)?.let { f to it } }.sortedBy { it.first.name }

    /** The texts of plugin [file]'s other code files ([PluginModules]). */
    private fun modulesOf(file: java.io.File): List<String> =
        java.io.File(file.parentFile, "../modules/${file.nameWithoutExtension}").listFiles().orEmpty().map { it.readText() }

    /** A plugin has the files its `@modules` line names, and no others. */
    @Test
    fun theModulesNamedAreThere() {
        for ((f, lang) in files) assertEquals(
            f.name,
            ScriptMeta.modules(f.readText()).map { "$it.${lang.ext}" }.toSet(),
            java.io.File(f.parentFile, "../modules/${f.nameWithoutExtension}").list().orEmpty().toSet(),
        )
    }

    /**
     * Those that came with Kolahal until 1.15 are shared by the same names: copies of them update from
     * there ([LibraryTakeover]). Three of the 60 are not: since 1.25.0 habit is part of habits,
     * screen-time-months of screen-time, and unlock-chart of unlock-times.
     */
    @Test
    fun thoseOfTheLibraryAreAllThere() {
        val library = LibraryTakeover.parsePast(sourceFile("src/main/assets/library-1.15.txt").readLines()).keys
        assertEquals(60, library.size)
        val merged = setOf("habit.lua", "screen-time-months.lua", "unlock-chart.lua")
        assertEquals(merged, library - files.map { it.first.name }.toSet())
    }

    /**
     * No script has the name of a built-in command or of one of its synonyms. Such a script can't
     * be installed ([ScriptCatalog.state]). So the Unlocks widget's script is `unlock-times`,
     * not `unlocks`.
     */
    @Test
    fun noneHasABuiltInCommandsName() {
        val taken = files.map { it.first.nameWithoutExtension }
            .filter { it in CommandCatalog.RESERVED_NAMES }
        assertEquals(emptyList<String>(), taken)
    }

    /**
     * unlock-times asks for nothing: the unlock counts need no access.
     */
    @Test
    fun unlockTimesAsksForNoAccess() {
        val code = files.single { it.first.name == "unlock-times.lua" }.first.readText()
        assertEquals(emptyList<String>(), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET, "unlock"), ScriptAccess.items(code))
        assertFalse(ScriptMeta.postsNotifications(code))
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
     * None asks for a newer Kolahal than this one ([ScriptMeta.needsNewer]): it could call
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

    /**
     * Each `@option` is read, and each `options.<name>` read is declared: a typo would be nil. An option named as one of
     * Lua's own words is read as `options["break"]`. A plugin with several files may read them in any ([modulesOf]), and one
     * that looks an option up by a name it has in a variable, `options[id]`, may read each it declares.
     */
    @Test
    fun optionsDeclaredAreTheOnesRead() {
        val read = Regex("""\boptions(?:\.(\w+)|\["(\w+)"])""")
        for ((f, _) in files) {
            val code = f.readText()
            val declared = ScriptMeta.options(code).map { it.name }.toSet()
            val body = (listOf(code) + modulesOf(f)).flatMap(String::lines)
                .filterNot { it.trimStart().startsWith("--") || it.trimStart().startsWith("//") }
                .joinToString("\n")
            val named = read.findAll(body).map { it.groupValues[1] + it.groupValues[2] }.toSet()
            if (Regex("""\boptions\[\w""").containsMatchIn(body)) assertEquals(f.name, emptySet<String>(), named - declared)
            else assertEquals(f.name, declared, named)
        }
        // The search above finds what it should.
        assertTrue(files.any { (f, _) -> f.name == "weather.lua" && ScriptMeta.options(f.readText()).isNotEmpty() })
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
