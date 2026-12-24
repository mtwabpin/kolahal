// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderSuits
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.ShaderRow
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Shaders screen says of a shader ([ShaderPage]). */
class ShaderPageTest {
    private val code =
        "// @name Glow\n// @author ann\n// @version 1.0\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    private val mine = ShaderRow("glow", yours = true, code = code)
    private val installed = ShaderRow("crt", yours = false, code = "// @animated\n$code", origin = ScriptCatalog.Copy(edited = false, newer = false))
    private val shared = mine.copy(
        yours = false,
        origin = ScriptCatalog.Copy(edited = false, newer = false),
        latest = SharedShader(
            "glow", "shaders/glow/glow.agsl", "Glow", "", "ann", "1.1", "MIT", emptyList(),
            animated = false, requires = null, sha256 = "a".repeat(64),
        ),
    )

    private fun notes(row: ShaderRow, inUse: String = "off") = ShaderPage.notes(row, inUse)

    @Test
    fun theOneInUseSaysSo() {
        assertEquals(listOf("In use", "Yours"), notes(mine, "glow"))
        assertEquals(listOf("Yours"), notes(mine, "crt"))
        assertEquals(listOf("Animated"), notes(installed))
    }

    /** A shader that follows the phone's lean says so, after whether it moves. */
    @Test
    fun oneThatUsesTiltSaysSo() {
        val leaning = code.replace("uniform shader content;", "uniform shader content;\nuniform float2 tilt;")
        assertEquals(listOf("Yours", "Uses tilt"), notes(mine.copy(code = leaning)))
        assertEquals(listOf("Animated", "Uses tilt"), notes(installed.copy(code = "// @animated\n$leaning")))
    }

    /** In Get shaders the list says it, and once the code is here the code does, whatever the list left out. */
    @Test
    fun aSharedOneThatUsesTiltSaysSo() {
        val e = shared.latest!!
        assertEquals("glow.agsl", ShaderPage.fileLine(e))
        assertEquals("glow.agsl · animated", ShaderPage.fileLine(e.copy(animated = true)))
        assertEquals("glow.agsl · uses tilt", ShaderPage.fileLine(e.copy(tilt = true)))
        assertEquals("glow.agsl · animated · uses tilt", ShaderPage.fileLine(e.copy(animated = true, tilt = true)))
        assertFalse(ShaderPage.usesTilt(e, null))
        assertFalse(ShaderPage.usesTilt(e, code))
        assertTrue(ShaderPage.usesTilt(e.copy(tilt = true), null))
        assertTrue(ShaderPage.usesTilt(e, "uniform shader content; uniform float2 tilt;"))
    }

    /** The search finds every word of the query, and each chip keeps what it says. */
    @Test
    fun searchAndChips() {
        val night = ShaderRow(
            "stars", yours = false,
            code = "// @name Night sky\n// @description A meteor now and then\n// @tags space, calm\n// @suits dark good, light poor, wallpaper fair\n// @param amount 0.0..1.0 = 0.5\n// @animated\nuniform shader content;\nuniform float amount;",
        )
        fun has(query: String, vararg f: ShaderPage.Filter) = ShaderPage.matches(night, query, f.toSet())
        for (query in listOf("", "night", "STARS", "meteor", "sky calm", "space")) assertTrue(query, has(query))
        for (query in listOf("rain", "night rain")) assertFalse(query, has(query))
        assertTrue(has("", ShaderPage.Filter.DARK, ShaderPage.Filter.ANIMATED, ShaderPage.Filter.ADJUSTABLE))
        for (f in listOf(
            ShaderPage.Filter.LIGHT, ShaderPage.Filter.WALLPAPER, ShaderPage.Filter.STILL, ShaderPage.Filter.TILT,
            ShaderPage.Filter.ONCE, ShaderPage.Filter.YOURS,
        )) assertFalse(f.name, has("", f))
        // Every chip has to pass, and the words too.
        assertFalse(has("", ShaderPage.Filter.DARK, ShaderPage.Filter.LIGHT))
        assertFalse(has("rain", ShaderPage.Filter.DARK))
        assertTrue(ShaderPage.matches(mine, "glow", setOf(ShaderPage.Filter.YOURS, ShaderPage.Filter.STILL)))
    }

    /**
     * A shader that is poor over a wallpaper is worth a warning once enough of one shows. A scene hides
     * the wallpaper while it is on, so none of it shows under one: no warning.
     */
    @Test
    fun theWallpaperWarning() {
        fun warning(suits: String, shows: Int, tags: String = "// @text\n") =
            ShaderActions.wallpaperWarning(ShaderMeta.parse("// @name CRT\n// @suits $suits\n$tags uniform shader content;"), "crt", shows)
        assertEquals("CRT doesn't work well with a wallpaper\nYours shows at 40%", warning("wallpaper poor", 40))
        assertEquals("CRT doesn't work well with a wallpaper\nYours shows at 40%", warning("wallpaper poor", 40, "// @once 3\n"))
        assertNull(warning("wallpaper poor", ShaderSuits.WALLPAPER_SHOWS))
        assertNull(warning("wallpaper poor", 0))
        assertNull(warning("wallpaper fair", 40))
        assertNull(warning("dark poor", 40))
        // A scene: pond is rated poor over a wallpaper, and hides it.
        assertNull(warning("wallpaper poor", 40, ""))
        assertNull(warning("wallpaper poor", 100, ""))
    }

    /** With a picture put on the lock screen alone, the shader is still home's, and can be set for the lock screen again. */
    @Test
    fun aWallpaperOnOneScreenCanBeSetAgain() {
        fun where(home: Boolean, lockOwn: Boolean, lock: Boolean) = WallpaperChoice.Shown(home, lockOwn, lock).where
        val both = where(home = true, lockOwn = false, lock = false)
        val home = where(home = true, lockOwn = true, lock = false)
        val lock = where(home = false, lockOwn = true, lock = true)
        assertEquals(WallpaperChoice.Where.BOTH, both)
        assertEquals(WallpaperChoice.Where.BOTH, where(home = true, lockOwn = true, lock = true))
        assertNull(where(home = false, lockOwn = true, lock = false))
        assertNull(where(home = false, lockOwn = false, lock = false))
        assertEquals("Your wallpaper", ShaderPage.wallpaperButton(both))
        for (other in listOf(home, lock, null)) assertEquals("Set as wallpaper", ShaderPage.wallpaperButton(other))
        assertEquals(listOf("Animated", "Your home screen wallpaper"), ShaderPage.notes(installed, "off", wallpaper = home))
        assertEquals(listOf("Animated", "Your lock screen wallpaper"), ShaderPage.notes(installed, "off", wallpaper = lock))
        val wallpaper = ShaderPage.Wallpaper(installed.name, both!!)
        assertEquals(both, wallpaper.of(installed.name))
        assertNull(wallpaper.of(mine.name))
        assertFalse(wallpaper.gaveUp(installed.name))
        val off = wallpaper.copy(turnedOff = true)
        assertTrue(off.gaveUp(installed.name))
        assertFalse(off.gaveUp(mine.name))
    }

    /** One that was turned off isn't in use, even while it is the one set; the reason shows when it is known. */
    @Test
    fun oneThatWasTurnedOffSaysWhy() {
        val off = installed.copy(turnedOff = true, why = "Kolahal stopped while it was on")
        assertEquals(listOf("Turned off: Kolahal stopped while it was on", "Animated"), notes(off, "crt"))
        assertEquals("Turned off", ShaderPage.turnedOff(off.copy(why = null)))
    }

    @Test
    fun itSaysWhereItIsFrom() {
        assertEquals("Yours", ShaderPage.from(mine))
        assertEquals("From ${ScriptCatalog.SOURCE}", ShaderPage.from(shared))
        // The page leaves that out, as nearly all are from there.
        assertTrue(notes(shared).isEmpty())
        val other = shared.copy(origin = ScriptCatalog.Copy(edited = true, newer = false, source = "owner/shaders"))
        assertEquals(listOf("From owner/shaders", "Edited"), notes(other))
    }

    /** The page names the version to update to, and no source: nearly all are from kolahal-scripts. */
    @Test
    fun aNewerVersionShows() {
        val newer = shared.copy(origin = ScriptCatalog.Copy(edited = false, newer = true))
        assertEquals(listOf("Update to 1.1"), notes(newer))
        assertEquals("Update available", ShaderPage.update(newer.copy(latest = null)))
        assertEquals("Update available", ShaderPage.update(newer.copy(latest = newer.latest!!.copy(version = ""))))
    }

    @Test
    fun itsFileItsVersionAndItsAuthor() {
        assertEquals("glow.agsl · v1.0 · by ann", ShaderPage.byLine(mine))
        assertEquals("glow.agsl", ShaderPage.byLine(mine.copy(code = "uniform shader content;")))
        assertEquals("Glow", mine.title)
        assertEquals("glow", mine.copy(code = "uniform shader content;").title)
    }

    /** Play is on a one-off alone, and can be pressed where it can play; with a screen reader on there is none. */
    @Test
    fun playIsOnOneOffsThatCanPlay() {
        val once = installed.copy(name = "hearts", code = "// @once 6\n$code")
        assertNull(ShaderPage.play(mine, null, supported = true, screenReader = false))
        assertNull(ShaderPage.play(installed, null, supported = true, screenReader = false))
        assertEquals(true, ShaderPage.play(once, null, supported = true, screenReader = false))
        assertEquals(false, ShaderPage.play(once, null, supported = false, screenReader = false))
        assertEquals(false, ShaderPage.play(once, "it doesn't compile", supported = true, screenReader = false))
        assertEquals(false, ShaderPage.play(once.copy(turnedOff = true), null, supported = true, screenReader = false))
        assertNull(ShaderPage.play(once, null, supported = true, screenReader = true))
    }

    /** With a screen reader on, a one-off's sheet says why it has no Play, where Play would be; nothing else does. */
    @Test
    fun aOneOffWithoutPlaySaysWhy() {
        val once = installed.copy(name = "hearts", code = "// @once 6\n$code")
        fun line(row: ShaderRow, screenReader: Boolean) =
            ShaderPage.noPlayLine(row, ShaderPage.play(row, null, supported = true, screenReader = screenReader))
        assertEquals("One-off shaders don't play while a screen reader is on", line(once, screenReader = true))
        assertNull(line(once, screenReader = false))
        assertNull(line(once.copy(turnedOff = true), screenReader = false))
        assertNull(line(installed, screenReader = true))
        assertNull(line(mine, screenReader = true))
    }

    /** Play in a one-off's sheet can be pressed where Play can, and for a turned-off one too, which is on again. */
    @Test
    fun theSheetsPlayPlaysATurnedOffOneToo() {
        val once = installed.copy(name = "hearts", code = "// @once 6\n$code")
        fun tap(row: ShaderRow, problem: String? = null, supported: Boolean = true, screenReader: Boolean = false) =
            ShaderPage.sheetPlays(row, ShaderPage.play(row, problem, supported, screenReader), problem, supported)
        assertTrue(tap(once))
        assertTrue(tap(once.copy(turnedOff = true)))
        assertFalse(tap(once, screenReader = true))
        assertFalse(tap(once.copy(turnedOff = true), screenReader = true))
        assertFalse(tap(once, supported = false))
        assertFalse(tap(once.copy(turnedOff = true), supported = false))
        assertFalse(tap(once, problem = "it doesn't compile"))
    }

    /**
     * Where the phone keeps a one-off from playing, as its play does ([ShaderClock.moves]), a tap says why: the first
     * reason that holds. Where it plays, nothing is said.
     */
    @Test
    fun aTapSaysWhyThePhoneDoesntPlayIt() {
        val fine = ShaderClock.Phone(batterySaver = false, animationsOff = false, hot = false, charging = false, batteryPercent = 80)
        assertNull(ShaderPage.noPlay(fine))
        // A minute without a touch doesn't count: the tap is one.
        assertNull(ShaderPage.noPlay(fine.copy(charging = true, batteryPercent = 5)))
        assertEquals("One-off shaders don't play in battery saver", ShaderPage.noPlay(fine.copy(batterySaver = true)))
        assertEquals(
            "One-off shaders don't play in battery saver",
            ShaderPage.noPlay(fine.copy(batterySaver = true, animationsOff = true, hot = true, batteryPercent = 5)),
        )
        assertEquals("One-off shaders don't play with Remove animations on", ShaderPage.noPlay(fine.copy(animationsOff = true)))
        assertEquals("One-off shaders don't play while the phone is hot", ShaderPage.noPlay(fine.copy(hot = true, charging = true)))
        assertEquals(
            "One-off shaders don't play while the phone is nearly out of battery",
            ShaderPage.noPlay(fine.copy(batteryPercent = ShaderClock.LOW_BATTERY - 1)),
        )
        assertNull(ShaderPage.noPlay(fine.copy(batteryPercent = ShaderClock.LOW_BATTERY)))
        // It says something exactly where the play would end at once.
        for (saver in listOf(false, true)) for (off in listOf(false, true)) for (hot in listOf(false, true))
            for (charging in listOf(false, true)) for (percent in listOf(5, 80)) {
                val phone = ShaderClock.Phone(saver, off, hot, charging, percent)
                assertEquals("$phone", !ShaderClock.moves(phone, 0L), ShaderPage.noPlay(phone) != null)
            }
    }

    private fun titled(name: String, title: String? = null) = ShaderRow(
        name, yours = false,
        code = (title?.let { "// @name $it\n" } ?: "") + "uniform shader content;",
    )

    /** The page lists them by the title shown, whatever its case. */
    @Test
    fun byTitle() {
        val rows = listOf(
            titled("crt", "CRT"), titled("lamp", "Reading lamp"), titled("aurora", "Aurora"),
            titled("contour", "contours"), titled("pond"), titled("aura", "Aura"),
        )
        assertEquals(
            listOf("aura", "aurora", "contour", "crt", "pond", "lamp"),
            ShaderPage.sorted(rows).map { it.name },
        )
        // Two of one title go by file name, so the order never depends on how they came.
        val twins = listOf(titled("glow-2", "Glow"), titled("glow", "glow"))
        assertEquals(listOf("glow", "glow-2"), ShaderPage.sorted(twins).map { it.name })
        assertEquals(listOf("glow", "glow-2"), ShaderPage.sorted(twins.reversed()).map { it.name })
    }

    /** The order by name is the same in every language of the phone: in Turkish, "Ice" still comes before "igloo". */
    @Test
    fun byNameIsTheSameInEveryLanguage() {
        val rows = listOf(titled("igloo", "igloo"), titled("ice", "Ice"))
        val before = Locale.getDefault()
        try {
            for (tag in listOf("en", "tr", "de")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(tag, listOf("ice", "igloo"), ShaderPage.sorted(rows).map { it.name })
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun itSaysWhatAShaderWorksWellOver() {
        val good = ShaderFit.GOOD
        assertEquals(
            "a dark theme, a light theme",
            ShaderPage.worksWellOver(mapOf(ShaderSurface.LIGHT to good, ShaderSurface.DARK to good, ShaderSurface.WALLPAPER to ShaderFit.POOR)),
        )
        assertNull(ShaderPage.worksWellOver(mapOf(ShaderSurface.APPS to good, ShaderSurface.DARK to ShaderFit.FAIR)))
    }

    /** One the user wrote or edited is their own, so it is removed and not uninstalled. */
    @Test
    fun whatIsTheUsersOwn() {
        assertTrue(mine.own)
        assertFalse(shared.own)
        assertTrue(shared.copy(origin = ScriptCatalog.Copy(edited = true, newer = false)).own)
    }

    /** The question before Uninstall all has the number, and says what stays. */
    @Test
    fun uninstallAllSaysHowMany() {
        val (question, text) = ShaderPage.uninstallAll(60, 2)
        assertEquals("Uninstall 60 shaders?", question)
        assertEquals("You can install them again from Get shaders. Their settings are kept. 2 shaders that are in use or edited stay.", text)
        assertEquals("Uninstall 1 shader?", ShaderPage.uninstallAll(1, 0).first)
        assertFalse("stay" in ShaderPage.uninstallAll(1, 0).second)
    }
}
