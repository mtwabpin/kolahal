// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The templates a new plugin can start from ([PluginTemplates]): their files, and the plugin made from one. */
class PluginTemplatesTest {
    private val files = sourceFile("src/main/assets/${PluginTemplates.DIR}").listFiles().orEmpty().associateBy { it.name }

    @After
    fun noFont() = MaterialSymbols.install { null }

    private fun file(kind: String, lang: ScriptLang) = "${PluginTemplates.fileName(kind, lang)}.${lang.ext}"

    /** Each chip has a file in both languages, and each file has a chip. */
    @Test
    fun everyKindIsThereInBothLanguages() {
        val named = PluginTemplates.KINDS.keys.flatMap { kind -> ScriptLang.entries.map { file(kind, it) } }
        assertEquals(files.keys.sorted(), named.sorted())
        assertTrue(PluginTemplates.COMMAND in PluginTemplates.KINDS && PluginTemplates.SCREEN in PluginTemplates.KINDS)
    }

    /** New plugin says what each is, from its `@desc`. */
    @Test
    fun everyKindIsDescribed() {
        for (kind in PluginTemplates.KINDS.keys) {
            val desc = ScriptMeta.description(files.getValue(file(kind, ScriptLang.LUA)).readText())
            assertFalse(kind, desc.isNullOrBlank())
        }
    }

    /** They are the ones in kolahal-scripts, which are the ones that are read on GitHub. */
    @Test
    fun theyAreTheSharedOnes() {
        for ((name, f) in files) assertEquals(name, sourceFile("src/shared/scripts/$name").readText(), f.readText())
    }

    /** A plugin made from any of them is the person's own: its name, version 1.0, no author, and nothing to point out. */
    @Test
    fun aPluginFromEachIsYourOwn() {
        // Their icons may be the font's.
        MaterialSymbols.install { sourceFile("src/main/assets/${MaterialSymbols.NAMES_FILE}").readText() }
        for (kind in PluginTemplates.KINDS.keys) for (lang in ScriptLang.entries) {
            val template = PluginTemplates.fileName(kind, lang)
            val code = PluginTemplates.named(files.getValue(file(kind, lang)).readText(), template, "mood-log")
            assertFalse(template, Regex("(?<![a-z0-9_-])$template(?![a-z0-9_-])") in code)
            assertEquals(template, "Mood log", ScriptMeta.title(code))
            assertEquals(template, "1.0", ScriptMeta.version(code))
            assertEquals(template, null, ScriptMeta.parse(code).author)
            assertEquals(template, emptyList<ScriptCheck.Issue>(), ScriptCheck.check(code, lang))
            // What it asks for is the template's.
            assertEquals(template, ScriptMeta.uses(files.getValue(file(kind, lang)).readText()), ScriptMeta.uses(code))
        }
    }

    /** Only the name itself is replaced: a longer name that starts or ends with it stays. */
    @Test
    fun onlyItsOwnNameIsReplaced() {
        val code = "-- @title Template: page\n-- @author Kolahal\n-- gui template-page, not template-page-js or my-template-page"
        assertEquals(
            "-- @title Mood\n-- gui mood, not template-page-js or my-template-page",
            PluginTemplates.named(code, "template-page", "mood")
        )
    }
}
