// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.HEADER_TAP_DEFAULTS
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.tty.HeaderCells
import com.mtwabpin.kolahal.ui.settings.HeaderModuleWords
import com.mtwabpin.kolahal.withDefaultZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Each header module's own options (`header.<module>.<option>`, [HeaderOptions]) and what they change. */
class HeaderOptionsTest {
    private val gb = 1_000_000_000L

    /** Friday 21 November 2025, 14:02:07 UTC. */
    private val at = 1_763_733_727_000L

    private fun part(
        kind: String,
        options: HeaderOptions,
        figures: MonitorFigures = MonitorFigures.NONE,
        status: Status = Status(network = "wifi"),
        clock24: Boolean = true,
    ) = withDefaultZone("UTC") {
        headerParts(
            listOf(kind), emptyList(), clock24, at, status, 0, emptyList(), 0,
            locale = Locale.UK, figures = figures, options = options,
        ).left
    }

    /** Every module has a tap key, and every key is a setting with a title and a line in the reference. */
    @Test
    fun theKeysAreSettings() {
        val reference = File(com.mtwabpin.kolahal.sourceFile("src").absoluteFile.parentFile.parentFile, "site/src/content/docs/reference/config.md")
            .readText()
        assertEquals(Keys.HEADER_PARTS.toSet(), Keys.HEADER_TAPS.keys)
        assertEquals(Keys.HEADER_PARTS.toSet(), HEADER_TAP_DEFAULTS.keys)
        assertEquals(Keys.HEADER_PARTS.toSet(), SettingTitles.MODULE_NAMES.keys)
        val keys = Keys.HEADER_TAPS.values + Keys.HEADER_MODULE_KEYS.values.flatten()
        assertEquals(27, keys.size)
        for (key in keys) {
            assertTrue(key.key, key in Keys.ALL)
            assertTrue(key.key, key in Keys.CONFIG_ONLY)
            assertEquals(key, Keys.byName(key.key))
            assertNotNull(key.key, SettingTitles[key.key])
            assertTrue(key.key, key.key.startsWith("header."))
        }
        for (key in Keys.HEADER_MODULE_KEYS.values.flatten()) {
            assertTrue(key.key, reference.lines().any { it.startsWith("| `${key.key}` |") })
        }
        assertTrue(reference.lines().any { it.startsWith("| `header.<module>.tap` |") })
    }

    /** The defaults are what the header did before it had options. */
    @Test
    fun theDefaultsAreTodays() {
        assertEquals(HeaderOptions.DEFAULT, HeaderOptions())
        assertEquals("percent", Keys.HEADER_MEMORY_SHOWS.default)
        assertEquals("90", Keys.HEADER_MEMORY_WARN.default)
        assertEquals("low", Keys.HEADER_MEMORY_ERROR.default)
        assertEquals("mem", Keys.HEADER_MEMORY_LABEL.default)
        assertEquals("free", Keys.HEADER_STORAGE_SHOWS.default)
        assertEquals("10", Keys.HEADER_STORAGE_WARN.default)
        assertEquals("5", Keys.HEADER_STORAGE_ERROR.default)
        assertEquals("disk", Keys.HEADER_STORAGE_LABEL.default)
        assertEquals("both", Keys.HEADER_SPEED_SHOWS.default)
        assertEquals("dashes", Keys.HEADER_SPEED_OFFLINE.default)
        assertEquals("c", Keys.HEADER_TEMPERATURE_UNIT.default)
        assertEquals("android", Keys.HEADER_TEMPERATURE_WARN.default)
        assertEquals("clock", Keys.HEADER_TIME_HOURS.default)
        assertFalse(Keys.HEADER_TIME_SECONDS.default)
        for (tap in Keys.HEADER_TAPS.values) assertEquals("", tap.default)
        // With the defaults, each part is as it was: no command, the figures as they were written.
        val m = MonitorFigures(memory = MemoryFigure(8 * gb, 2 * gb, false), temp = TempFigure(250))
        assertEquals("75%", part("memory", HeaderOptions.DEFAULT, m).single().text)
        assertEquals("25°", part("temperature", HeaderOptions.DEFAULT, m).single().text)
        assertNull(part("time", HeaderOptions.DEFAULT).single().command)
    }

    /** What each key takes, and what it turns down. */
    @Test
    fun theKeysValidate() {
        assertEquals("free", Keys.HEADER_MEMORY_SHOWS.parse("FREE"))
        assertNull(Keys.HEADER_MEMORY_SHOWS.parse("gb"))
        assertNull(Keys.HEADER_MEMORY_WARN.parse("70"))
        assertEquals("never", Keys.HEADER_MEMORY_ERROR.parse("never"))
        assertNull(Keys.HEADER_STORAGE_ERROR.parse("10"))
        assertEquals("f", Keys.HEADER_TEMPERATURE_UNIT.parse("F"))
        assertNull(Keys.HEADER_TEMPERATURE_UNIT.parse("k"))
        assertEquals("24", Keys.HEADER_TIME_HOURS.parse("24"))
        assertNull(Keys.HEADER_TIME_HOURS.parse("13"))
        assertEquals(true, Keys.HEADER_TIME_SECONDS.parse("on"))
        // A label: up to 8 characters, no spaces, empty for none.
        assertEquals("ram", Keys.HEADER_MEMORY_LABEL.parse(" ram "))
        assertEquals("", Keys.HEADER_MEMORY_LABEL.parse(""))
        assertNull(Keys.HEADER_MEMORY_LABEL.parse("my ram"))
        assertNull(Keys.HEADER_STORAGE_LABEL.parse("ninechars"))
        // A tap: one line, trimmed; empty is the module's own.
        val tap = Keys.HEADER_TAPS.getValue("memory")
        assertEquals("header.memory.tap", tap.key)
        assertEquals("open settings", tap.parse("  open settings "))
        assertEquals("", tap.parse(""))
        assertNull(tap.parse("one\ntwo"))
        assertNull(tap.parse("x".repeat(501)))
    }

    /** Memory as GB used of the total and GB free, and its colors from its options. */
    @Test
    fun memoryShowsAndColors() {
        val m = MonitorFigures(memory = MemoryFigure(7_600_000_000, 2_500_000_000, false))
        assertEquals("5.1/7.6G", part("memory", HeaderOptions(memoryShows = "used"), m).single().text)
        assertEquals("memory 5.1 of 7.6 GB in use", part("memory", HeaderOptions(memoryShows = "used"), m).single().description)
        assertEquals("2.5G", part("memory", HeaderOptions(memoryShows = "free"), m).single().text)
        assertEquals("memory 2.5 GB free", part("memory", HeaderOptions(memoryShows = "free"), m).single().description)
        assertEquals("67%", part("memory", HeaderOptions(), m).single().text)
        assertEquals("4/12G", HeaderFigures.usedOfTotal(MemoryFigure(12 * gb, 8 * gb, false)))
        // 85 % in use: warning over 80, not over 90.
        val at85 = MemoryFigure(100, 15, false)
        assertEquals(Ink.FG, HeaderFigures.memoryInk(at85))
        assertEquals(Ink.WARN, HeaderFigures.memoryInk(at85, warn = "80"))
        assertEquals(Ink.FG, HeaderFigures.memoryInk(MemoryFigure(100, 5, false), warn = "never", error = "never"))
        // 96 % in use: an error over 95; Android's warning only when it says so.
        val at96 = MemoryFigure(100, 4, false)
        assertEquals(Ink.WARN, HeaderFigures.memoryInk(at96))
        assertEquals(Ink.ERROR, HeaderFigures.memoryInk(at96, error = "95"))
        val low = MemoryFigure(100, 50, true)
        assertEquals(Ink.ERROR, HeaderFigures.memoryInk(low))
        assertEquals(Ink.FG, HeaderFigures.memoryInk(low, error = "95"))
    }

    /** Storage as the space used, and its colors from its options. */
    @Test
    fun storageShowsAndColors() {
        val s = MonitorFigures(storage = StorageFigure(free = 41 * gb, total = 128 * gb))
        assertEquals("41G", part("storage", HeaderOptions(), s).single().text)
        assertEquals("87G", part("storage", HeaderOptions(storageShows = "used"), s).single().text)
        assertEquals("87 GB of storage used", part("storage", HeaderOptions(storageShows = "used"), s).single().description)
        val at15 = StorageFigure(15, 100)
        assertEquals(Ink.FG, HeaderFigures.storageInk(at15))
        assertEquals(Ink.WARN, HeaderFigures.storageInk(at15, warn = "20"))
        val at4 = StorageFigure(4, 100)
        assertEquals(Ink.ERROR, HeaderFigures.storageInk(at4))
        assertEquals(Ink.WARN, HeaderFigures.storageInk(at4, error = "never"))
        assertEquals(Ink.FG, HeaderFigures.storageInk(at4, warn = "never", error = "never"))
    }

    /** Degrees Fahrenheit, and the warning colors: Android's, over 40 °C, or never. */
    @Test
    fun temperatureUnitAndWarning() {
        assertEquals(77, HeaderFigures.fahrenheit(250))
        assertEquals(32, HeaderFigures.fahrenheit(0))
        assertEquals(-4, HeaderFigures.fahrenheit(-200))
        assertEquals(104, HeaderFigures.fahrenheitOf(40))
        val t = MonitorFigures(temp = TempFigure(250))
        val f = part("temperature", HeaderOptions(tempUnit = "f"), t).single()
        assertEquals("77°", f.text)
        assertEquals("battery 77 degrees Fahrenheit", f.description)
        assertEquals("77°F", HeaderCells.segs(f).joinToString("") { it.text })
        assertEquals("25°C", HeaderCells.segs(part("temperature", HeaderOptions(), t).single()).joinToString("") { it.text })
        // Over 40 °C, whatever Android says; Android's heat warning; never.
        assertEquals(Ink.WARN, HeaderFigures.tempInk(TempFigure(405), "40"))
        assertEquals(Ink.FG, HeaderFigures.tempInk(TempFigure(400), "40"))
        assertEquals(Ink.FG, HeaderFigures.tempInk(TempFigure(300, thermal = 3), "40"))
        assertEquals(Ink.ERROR, HeaderFigures.tempInk(TempFigure(300, thermal = 3)))
        assertEquals(Ink.WARN, HeaderFigures.tempInk(TempFigure(300, thermal = 2)))
        assertEquals(Ink.FG, HeaderFigures.tempInk(TempFigure(500, thermal = 4), "never"))
        // The page says 40 degrees in the unit chosen.
        assertEquals("40°", HeaderModuleWords.choiceLabel(Keys.HEADER_TEMPERATURE_WARN, "40", false))
        assertEquals("104°", HeaderModuleWords.choiceLabel(Keys.HEADER_TEMPERATURE_WARN, "40", true))
    }

    /** The speed: one figure only, and nothing at all while offline with hide. */
    @Test
    fun speedShowsAndOffline() {
        val s = MonitorFigures(speed = SpeedFigure(1_200_000, 80_000))
        fun cells(p: HeaderPart) = HeaderCells.segs(p).joinToString("") { it.text }
        assertEquals("↓1.2M ↑80K", cells(part("speed", HeaderOptions(), s).single()))
        val down = part("speed", HeaderOptions(speedShows = "down"), s).single()
        assertEquals("↓1.2M", cells(down))
        assertEquals("download 1.2 megabytes a second", down.description)
        val up = part("speed", HeaderOptions(speedShows = "up"), s).single()
        assertEquals("↑80K", cells(up))
        assertEquals("upload 80 kilobytes a second", up.description)
        val offline = Status(network = "offline")
        assertEquals("--", part("speed", HeaderOptions(), s, offline).single().text)
        assertEquals(emptyList<HeaderPart>(), part("speed", HeaderOptions(speedOffline = "hide"), s, offline))
        // Online, hide changes nothing.
        assertEquals("1.2M", part("speed", HeaderOptions(speedOffline = "hide"), s).single().text)
    }

    /** The tty style's labels before memory and storage are the modules' own; none leaves the figure alone. */
    @Test
    fun theTtyLabels() {
        val m = MonitorFigures(memory = MemoryFigure(100, 33, false), storage = StorageFigure(41 * gb, 128 * gb))
        fun cells(p: HeaderPart) = HeaderCells.segs(p).joinToString("") { it.text }
        assertEquals("mem 67%", cells(part("memory", HeaderOptions(), m).single()))
        assertEquals("ram 67%", cells(part("memory", HeaderOptions(memoryLabel = "ram"), m).single()))
        assertEquals("67%", cells(part("memory", HeaderOptions(memoryLabel = ""), m).single()))
        assertEquals("disk 41G", cells(part("storage", HeaderOptions(), m).single()))
        assertEquals("sd 41G", cells(part("storage", HeaderOptions(storageLabel = "sd"), m).single()))
    }

    /** A tap command goes on each of the module's parts; a module without one opens its own. */
    @Test
    fun theTapCommand() {
        val options = HeaderOptions(taps = mapOf("memory" to "top", "battery" to "battery"))
        assertEquals("top", options.tap("memory"))
        assertNull(options.tap("time"))
        assertNull(HeaderOptions(taps = mapOf("time" to " ")).tap("time"))
        val m = MonitorFigures(memory = MemoryFigure(100, 33, false))
        val memory = part("memory", options, m).single()
        assertEquals("top", memory.command)
        assertEquals(HeaderTarget.MEMORY, memory.target)
        assertEquals("battery", part("battery", options, status = Status(batteryPct = 50)).single().command)
        assertNull(part("time", options).single().command)
        // The page's words for the two choices.
        assertEquals("A tap runs tty top", HeaderModuleWords.tapLine("memory", command = false))
        assertEquals("A tap opens the clock", HeaderModuleWords.tapLine("time", command = false))
        assertEquals("A tap opens data usage", HeaderModuleWords.tapLine("speed", command = false))
        assertEquals("A tap runs the command below", HeaderModuleWords.tapLine("speed", command = true))
        for (module in Keys.HEADER_PARTS) assertFalse(module, HeaderModuleWords.tapLine(module, false).endsWith("."))
        // Every module's page has its tap; memory's label comes last, after it.
        for (module in Keys.HEADER_PARTS) assertTrue(module, Keys.HEADER_TAPS.getValue(module) in HeaderModuleWords.rows(module))
        assertEquals(
            listOf(Keys.HEADER_MEMORY_SHOWS, Keys.HEADER_MEMORY_WARN, Keys.HEADER_MEMORY_ERROR, Keys.HEADER_TAPS.getValue("memory"), Keys.HEADER_MEMORY_LABEL),
            HeaderModuleWords.rows("memory"),
        )
        assertEquals(listOf<ConfigKey<*>>(Keys.HEADER_TAPS.getValue("date")), HeaderModuleWords.rows("date"))
    }

    /** The time: 12- or 24-hour of its own, and seconds. */
    @Test
    fun theTimeWithSeconds() {
        assertEquals("14:02", part("time", HeaderOptions()).single().text)
        assertEquals("14:02:07", part("time", HeaderOptions(timeSeconds = true)).single().text)
        assertEquals("2:02:07 pm", part("time", HeaderOptions(timeSeconds = true, timeHours = "12")).single().text.lowercase())
        assertEquals("14:02", part("time", HeaderOptions(timeHours = "24"), clock24 = false).single().text)
        assertEquals("2:02 pm", part("time", HeaderOptions(), clock24 = false).single().text.lowercase())
        assertEquals("HH:mm:ss", com.mtwabpin.kolahal.data.TimeFormats.clock(true, seconds = true))
        assertTrue(HeaderOptions(timeHours = "24").clock24(false))
        assertFalse(HeaderOptions(timeHours = "12").clock24(true))
    }

    /** The page's row titles are the settings' titles without the module's name. */
    @Test
    fun thePagesWords() {
        assertEquals("Warning color", HeaderModuleWords.rowTitle(Keys.HEADER_MEMORY_WARN))
        assertEquals("In the TTY style, label", HeaderModuleWords.rowTitle(Keys.HEADER_MEMORY_LABEL))
        assertEquals("12- or 24-hour", HeaderModuleWords.rowTitle(Keys.HEADER_TIME_HOURS))
        assertEquals("While offline", HeaderModuleWords.rowTitle(Keys.HEADER_SPEED_OFFLINE))
        assertEquals("Android", HeaderModuleWords.choiceLabel(Keys.HEADER_MEMORY_ERROR, "low", false))
        assertEquals("Used/total", HeaderModuleWords.choiceLabel(Keys.HEADER_MEMORY_SHOWS, "used", false))
        assertTrue(HeaderModuleWords.ttyOnly(Keys.HEADER_STORAGE_LABEL))
        assertFalse(HeaderModuleWords.ttyOnly(Keys.HEADER_STORAGE_SHOWS))
        // An on/off row's line is its own key's, not the seconds' for every one.
        assertEquals("Show seconds", HeaderModuleWords.switchLine(Keys.HEADER_TIME_SECONDS))
        assertEquals("Shows the battery", HeaderModuleWords.switchLine(ConfigKey.Bool("header.x", false, "Shows the battery.\nMore")))
    }

    /** Every choice on a module's page has a short label of its own, and a line under its group with no full stop. */
    @Test
    fun everyChoiceHasAShortLabelAndALine() {
        for (key in Keys.HEADER_MODULE_KEYS.values.flatten().filterIsInstance<ConfigKey.Choice>()) for (value in key.choices) {
            val label = HeaderModuleWords.choiceLabel(key, value, false)
            assertTrue("${key.key} $value: $label", label.length <= 10 && label != value || value.all(Char::isDigit))
            val line = HeaderModuleWords.choiceLine(key, value, MonitorFigures.NONE, false, true, true)
            assertFalse("${key.key} $value: $line", line.endsWith("."))
        }
    }

    /** The line under a group says the choice in full, with memory's and storage's figures, or a dash before them. */
    @Test
    fun theLinesUnderTheGroups() {
        fun line(key: ConfigKey.Choice, value: String, figures: MonitorFigures = MonitorFigures.NONE, f: Boolean = false, clock24: Boolean = true, heat: Boolean = true) =
            HeaderModuleWords.choiceLine(key, value, figures, f, clock24, heat)
        val m = MonitorFigures(memory = MemoryFigure(7_600_000_000, 2_500_000_000, false), storage = StorageFigure(41 * gb, 128 * gb))
        assertEquals("Shows 67% of memory in use", line(Keys.HEADER_MEMORY_SHOWS, "percent", m))
        assertEquals("Shows 5.1G used of 7.6G", line(Keys.HEADER_MEMORY_SHOWS, "used", m))
        assertEquals("Shows 2.5G free", line(Keys.HEADER_MEMORY_SHOWS, "free", m))
        assertEquals("Shows –% of memory in use", line(Keys.HEADER_MEMORY_SHOWS, "percent"))
        assertEquals("Shows – used of –", line(Keys.HEADER_MEMORY_SHOWS, "used"))
        assertEquals("Warning color over 80% in use", line(Keys.HEADER_MEMORY_WARN, "80"))
        assertEquals("No warning color", line(Keys.HEADER_MEMORY_WARN, "never"))
        assertEquals("Error color when Android says memory is low", line(Keys.HEADER_MEMORY_ERROR, "low"))
        assertEquals("Error color over 95% in use", line(Keys.HEADER_MEMORY_ERROR, "95"))
        assertEquals("No error color", line(Keys.HEADER_MEMORY_ERROR, "never"))
        assertEquals("Shows 41G free", line(Keys.HEADER_STORAGE_SHOWS, "free", m))
        assertEquals("Shows 87G used", line(Keys.HEADER_STORAGE_SHOWS, "used", m))
        assertEquals("Warning color under 20% free", line(Keys.HEADER_STORAGE_WARN, "20"))
        assertEquals("Error color under 5% free", line(Keys.HEADER_STORAGE_ERROR, "5"))
        assertEquals("Shows download only", line(Keys.HEADER_SPEED_SHOWS, "down"))
        assertEquals("Takes no room while offline", line(Keys.HEADER_SPEED_OFFLINE, "hide"))
        assertEquals("Degrees Fahrenheit", line(Keys.HEADER_TEMPERATURE_UNIT, "f"))
        assertEquals("Warning color over 104°", line(Keys.HEADER_TEMPERATURE_WARN, "40", f = true))
        assertEquals("Warning color from Android's heat warning", line(Keys.HEADER_TEMPERATURE_WARN, "android"))
        assertEquals(HeaderModuleWords.NO_HEAT_WARNING, line(Keys.HEADER_TEMPERATURE_WARN, "android", heat = false))
        assertEquals("Follows the clock setting (12-hour now)", line(Keys.HEADER_TIME_HOURS, "clock", clock24 = false))
        assertEquals("24-hour", line(Keys.HEADER_TIME_HOURS, "24"))
    }
}
