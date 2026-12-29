// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which shared plugins update by themselves, and when the daily check is due ([PluginUpdates]). */
class PluginUpdatesTest {
    private val old = "a".repeat(64)
    private val new = "b".repeat(64)

    private fun script(name: String, code: String = "-- $name 1.0", lang: ScriptLang = ScriptLang.LUA) =
        Script(1, name, lang, code, 0, true, false, null, null)

    private fun entry(
        name: String,
        sha: String = new,
        source: String = ScriptCatalog.SOURCE,
        requires: String? = null,
        lang: ScriptLang = ScriptLang.LUA,
    ) = ScriptCatalog.Entry(
        name,
        lang,
        "scripts/$name/$name.${lang.ext}",
        title = name,
        desc = "",
        author = "",
        version = "2.0",
        tags = emptyList(),
        uses = emptyList(),
        on = emptyList(),
        command = false,
        every = null,
        at = emptyList(),
        requires = requires,
        sha256 = sha,
        source = source,
    )

    /** What was recorded at install: [script]'s code from kolahal-scripts, at the list's [old] version. */
    private fun origins(vararg recorded: Pair<String, ScriptCatalog.Origin>): (String) -> ScriptCatalog.Origin? =
        recorded.toMap()::get

    private fun installedFrom(s: Script, sha: String = old, source: String = ScriptCatalog.SOURCE) =
        s.name to ScriptCatalog.Origin(sha, s.code, source)

    private fun due(
        installed: List<Script>,
        originOf: (String) -> ScriptCatalog.Origin?,
        list: List<ScriptCatalog.Entry>,
        kolahal: String = "1.1.0",
    ) = PluginUpdates.toUpdate(installed, originOf, list, kolahal).map { it.first.name }

    @Test
    fun anUneditedCopyWithANewerVersionUpdates() {
        val mood = script("mood")
        val list = listOf(entry("mood"))
        assertEquals(listOf("mood"), due(listOf(mood), origins(installedFrom(mood)), list))
        // The entry it updates to is the list's.
        assertEquals(list.single(), PluginUpdates.toUpdate(listOf(mood), origins(installedFrom(mood)), list, "1.1.0").single().second)
    }

    @Test
    fun anEditedCopyStays() {
        val mood = script("mood")
        val edited = mood.copy(code = mood.code + "\n-- mine")
        assertEquals(emptyList<String>(), due(listOf(edited), origins(installedFrom(mood)), listOf(entry("mood"))))
    }

    /** A web file you changed is an edit, so no update writes over it. A record of an older Kolahal says nothing of web files, and the copy updates. */
    @Test
    fun aCopyWithAnEditedWebFileStays() {
        val mood = script("mood").copy(web = mapOf("lesson.html" to "<p>1</p>"))
        val old = installedFrom(mood).second
        val recorded = old.copy(web = mood.web)
        val edited = mood.copy(web = mapOf("lesson.html" to "<p>mine</p>"))
        assertEquals(listOf("mood"), due(listOf(mood), origins("mood" to recorded), listOf(entry("mood"))))
        assertEquals(emptyList<String>(), due(listOf(edited), origins("mood" to recorded), listOf(entry("mood"))))
        assertEquals(listOf("mood"), due(listOf(mood), origins("mood" to old), listOf(entry("mood"))))
    }

    @Test
    fun theSameVersionStays() {
        val mood = script("mood")
        assertEquals(emptyList<String>(), due(listOf(mood), origins(installedFrom(mood, sha = new)), listOf(entry("mood", sha = new))))
    }

    /** Only a shader it brings changed: its file is the same, and it updates. */
    @Test
    fun aCopyWithAChangedShaderUpdates() {
        val mood = script("mood")
        fun brings(sha: String) = entry("mood", sha = old)
            .copy(shaders = listOf(ScriptCatalog.PackFile("sky", "scripts/mood/shaders/sky.agsl", 9, sha)))
        val origin = origins(installedFrom(mood, sha = brings(old).stamp))
        assertEquals(emptyList<String>(), due(listOf(mood), origin, listOf(brings(old))))
        assertEquals(listOf("mood"), due(listOf(mood), origin, listOf(brings(new))))
    }

    /** The version that Undo took away isn't installed again by itself; the next one is, and so is any after a record of 1.17. */
    @Test
    fun aVersionThatWasUndoneStaysAway() {
        val mood = script("mood")
        val installed = installedFrom(mood).second
        val undone = ScriptCatalog.originIn(UndoneUpdate.mark(installed.text(), new))!!
        assertEquals(installed.copy(undone = new), undone)
        assertFalse("still as it came", undone.edited(mood))
        assertEquals(emptyList<String>(), due(listOf(mood), origins("mood" to undone), listOf(entry("mood"))))
        assertEquals(listOf("mood"), due(listOf(mood), origins("mood" to undone), listOf(entry("mood", sha = "c".repeat(64)))))
        // Stored again, as a backup's copy is, it stays so.
        assertEquals(undone, ScriptCatalog.originIn(undone.text()))
        assertNull(ScriptCatalog.originIn(installed.text())!!.undone)
        assertNull("nothing was recorded", UndoneUpdate.mark(null, new))
    }

    @Test
    fun aVersionThatNeedsANewerKolahalStays() {
        val mood = script("mood")
        val origin = origins(installedFrom(mood))
        assertEquals(emptyList<String>(), due(listOf(mood), origin, listOf(entry("mood", requires = "1.2.0"))))
        // Once Kolahal is that version, it updates.
        assertEquals(listOf("mood"), due(listOf(mood), origin, listOf(entry("mood", requires = "1.2.0")), kolahal = "1.2.0"))
        assertEquals(listOf("mood"), due(listOf(mood), origin, listOf(entry("mood", requires = "1.0.0"))))
    }

    @Test
    fun aCopyFromASourceTheUserAddedStays() {
        val mood = script("mood")
        // Installed from the user's source, and listed there with a newer version.
        assertEquals(
            emptyList<String>(),
            due(listOf(mood), origins(installedFrom(mood, source = "ann/plugins")), listOf(entry("mood", source = "ann/plugins")))
        )
        // Installed from the user's source: kolahal-scripts' entry of the same name is another plugin.
        assertEquals(
            emptyList<String>(),
            due(listOf(mood), origins(installedFrom(mood, source = "ann/plugins")), listOf(entry("mood")))
        )
        // Installed from kolahal-scripts: only kolahal-scripts' list counts.
        assertEquals(
            emptyList<String>(),
            due(listOf(mood), origins(installedFrom(mood)), listOf(entry("mood", source = "ann/plugins")))
        )
    }

    @Test
    fun aPluginTheListNoLongerHasStays() {
        val mood = script("mood")
        assertEquals(emptyList<String>(), due(listOf(mood), origins(installedFrom(mood)), listOf(entry("chess"))))
        assertEquals(emptyList<String>(), due(listOf(mood), origins(installedFrom(mood)), emptyList()))
    }

    /** Your own plugins have no record from Get plugins. */
    @Test
    fun aPluginNotInstalledFromTheListStays() {
        assertEquals(emptyList<String>(), due(listOf(script("mood")), origins(), listOf(entry("mood"))))
    }

    @Test
    fun aCopyInAnotherLanguageStays() {
        val mood = script("mood")
        assertEquals(emptyList<String>(), due(listOf(mood), origins(installedFrom(mood)), listOf(entry("mood", lang = ScriptLang.JS))))
    }

    @Test
    fun eachPluginIsDecidedOnItsOwn() {
        val mood = script("mood")
        val chess = script("chess")
        val mine = script("mine")
        val list = listOf(entry("chess"), entry("mood"), entry("mine"))
        assertEquals(
            listOf("mood", "chess"),
            due(listOf(mood, mine, chess), origins(installedFrom(mood), installedFrom(chess)), list)
        )
    }

    /** Each taker gets the one list read, also after one that asks for another try; the check counts only when none does. */
    @Test
    fun everythingUpdatesFromTheOneRead() {
        val asked = ArrayList<String>()
        fun updater(name: String, ok: Boolean) = { asked += name; ok }
        assertFalse(PluginUpdates.allDone(listOf(updater("plugins", false), updater("shaders", true))))
        assertEquals(listOf("plugins", "shaders"), asked)
        assertTrue(PluginUpdates.allDone(listOf(updater("plugins", true), updater("shaders", true))))
    }

    @Test
    fun aCheckIsDueOnceADay() {
        val day = PluginUpdates.DAY_MS
        val now = 100 * day
        // Never checked: due.
        assertTrue(PluginUpdates.checkDue(on = true, lastCheck = null, lastTry = null, now = now))
        // Checked less than a day ago: not yet.
        assertFalse(PluginUpdates.checkDue(true, lastCheck = now - day + 1, lastTry = null, now = now))
        assertFalse(PluginUpdates.checkDue(true, lastCheck = now, lastTry = null, now = now))
        // A day after the last check: due.
        assertTrue(PluginUpdates.checkDue(true, lastCheck = now - day, lastTry = null, now = now))
        // A clock set back before the last check: due, rather than never again.
        assertTrue(PluginUpdates.checkDue(true, lastCheck = now + 1, lastTry = null, now = now))
    }

    @Test
    fun offNothingIsChecked() {
        assertFalse(PluginUpdates.checkDue(on = false, lastCheck = null, lastTry = null, now = 0))
        assertFalse(PluginUpdates.checkDue(on = false, lastCheck = 0, lastTry = null, now = 10 * PluginUpdates.DAY_MS))
    }

    /** A check that failed doesn't count as the day's: the next one tries again, after a short wait. */
    @Test
    fun aFailedCheckIsTriedAgain() {
        val now = 100 * PluginUpdates.DAY_MS
        val tried = now - 1_000
        // The last good check was two days ago; the try a second ago failed.
        assertFalse(PluginUpdates.checkDue(true, lastCheck = now - 2 * PluginUpdates.DAY_MS, lastTry = tried, now = now))
        assertTrue(PluginUpdates.checkDue(true, lastCheck = now - 2 * PluginUpdates.DAY_MS, lastTry = now - PluginUpdates.RETRY_MS, now = now))
        // Never checked, and the first try failed.
        assertTrue(PluginUpdates.checkDue(true, lastCheck = null, lastTry = now - PluginUpdates.RETRY_MS, now = now))
    }

    @Test
    fun theLogLineNamesEachPluginWithItsVersion() {
        assertEquals(
            "Plugins updated: Daily mood 2.6, Live chess 3.0",
            PluginUpdates.line(listOf(PluginUpdates.label("Daily mood", "2.6", "mood"), PluginUpdates.label("Live chess", "3.0", "chess")))
        )
        // Without a title, the name; without a version, none.
        assertEquals("mood", PluginUpdates.label(null, "", "mood"))
        assertEquals("mood 1.2", PluginUpdates.label(" ", "1.2", "mood"))
        assertNull(PluginUpdates.line(emptyList()))
    }
}
