// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `backup.text` in a plugin: `@uses backup` in its header, and its own switch on the plugin's sheet. */
class BackupUsesTest {
    private val lua = "-- @uses backup\nlocal text = backup.text()\nlog(#text)\n"
    private val js = "// @uses backup\nconst text = backup.text();\nlog(text.length);\n"

    @Test
    fun aUsesLineNamesIt() {
        assertTrue("backup" in ScriptMeta.USES)
        assertEquals(setOf("backup"), ScriptMeta.uses(lua))
        assertEquals(setOf("backup"), ScriptMeta.uses(js))
        assertTrue("backup" in ScriptAccess.switchable(lua))
        assertEquals(listOf("backup"), ScriptAccess.asksFor(lua))
    }

    @Test
    fun itIsOffUntilSwitchedOn() {
        assertFalse(ScriptAccess.grants(lua, emptyMap()).allows("backup"))
        assertTrue(ScriptAccess.grants(lua, mapOf("backup" to true)).allows("backup"))
        assertFalse(ScriptAccess.grants(lua, mapOf("backup" to false)).allows("backup"))
        assertEquals("Your full backup", ScriptAccess.label("backup"))
        assertEquals(
            "Reads a full backup, everything Export everything saves; when off, a run that asks for it stops",
            ScriptAccess.help("backup"),
        )
    }

    /** A backup holds your notes, the log and what other plugins saved: with the internet on too, the sheet warns. */
    @Test
    fun withTheInternetItWarns() {
        val upload = "-- @uses backup, internet\nhttp.request{ url = \"https://dav.example.com/k.json\", method = \"PUT\", body = backup.text() }\n"
        val grants = ScriptAccess.grants(upload, mapOf("backup" to true, ScriptAccess.INTERNET to true))
        assertEquals(listOf("backup"), ScriptAccess.privateWithInternet(grants))
        assertEquals("can read your full backup and use the internet", ScriptAccess.canRead(listOf("backup")))
        // It says what a backup holds, and what it doesn't.
        val why = ScriptAccess.PRIVATE.getValue("backup").why
        for (part in listOf("notes", "to-dos", "reminders", "the log", "feeds", "settings", "which apps you open", "every other plugin saved", "secrets and 2FA codes stay out")) {
            assertTrue(part, part in why)
        }
    }

    @Test
    fun theCallWithoutItsLineIsAnIssue() {
        val issues = ScriptCheck.check("local text = backup.text()\n", ScriptLang.LUA)
        assertTrue(issues.toString(), issues.any { it.text == "backup.text needs a `-- @uses backup` line" })
        assertEquals(
            listOf("backup.text needs a `// @uses backup` line"),
            ScriptCheck.check("const text = backup.text();\n", ScriptLang.JS).map { it.text },
        )
        assertTrue(ScriptCheck.check(lua, ScriptLang.LUA).isEmpty())
        assertTrue(ScriptCheck.check(js, ScriptLang.JS).isEmpty())
        // A misspelling is named as other calls are.
        assertEquals(
            listOf("backup.txt isn't in the API: backup.text?"),
            ScriptCheck.check("-- @uses backup\nlocal t = backup.txt()\n", ScriptLang.LUA).map { it.text },
        )
    }

    /** One entry for both languages: it waits for nothing the plugin can do meanwhile, so JavaScript has no await. */
    @Test
    fun itIsDocumentedForBothLanguages() {
        val doc = ApiDocs.all.single { it.name == "backup.text" }
        assertEquals(setOf(ScriptLang.LUA, ScriptLang.JS), doc.langs)
        assertFalse(doc.signature.startsWith("await "))
        assertTrue(doc.doc, doc.doc.endsWith("(needs @uses backup)"))
        assertTrue(ApiDocs.isNamespace("backup", ScriptLang.LUA) && ApiDocs.isNamespace("backup", ScriptLang.JS))
    }
}
