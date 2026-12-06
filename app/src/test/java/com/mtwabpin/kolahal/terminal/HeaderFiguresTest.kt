// LAST_UPDATED: [2026-11-30 Mon 19:33]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.headerSide
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.tty.HeaderCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale
import com.mtwabpin.kolahal.data.headerParts as parseSide

/** The header's monitor parts: memory, storage, speed and temperature ([HeaderFigures]). */
class HeaderFiguresTest {
    private val gb = 1_000_000_000L

    private fun parts(left: String, figures: MonitorFigures, status: Status = Status(network = "wifi")) = headerParts(
        left.split(','),
        emptyList(),
        clock24 = true,
        now = 0L,
        status = status,
        unlocks = 0,
        profiles = emptyList(),
        todoCount = 0,
        locale = Locale.UK,
        figures = figures,
    ).left

    /** Speeds: none is `0`; one decimal under 10, none from 10; units of 1000. */
    @Test
    fun speedsAreShort() {
        assertEquals("0", HeaderFigures.rate(0))
        assertEquals("0", HeaderFigures.rate(-5))
        assertEquals("512B", HeaderFigures.rate(512))
        assertEquals("40K", HeaderFigures.rate(40_000))
        assertEquals("4.5K", HeaderFigures.rate(4_500))
        assertEquals("1.2M", HeaderFigures.rate(1_234_567))
        assertEquals("12M", HeaderFigures.rate(12_345_678))
        assertEquals("1M", HeaderFigures.rate(999_600))
        assertEquals("999K", HeaderFigures.rate(999_400))
        assertEquals("1G", HeaderFigures.rate(1_000_000_000))
    }

    /** Sizes: `41G`, `4.5G`, `512M`, and in words for a screen reader. */
    @Test
    fun sizesAreShort() {
        assertEquals("41G", HeaderFigures.size(41_200_000_000))
        assertEquals("4.5G", HeaderFigures.size(4_500_000_000))
        assertEquals("512M", HeaderFigures.size(512_000_000))
        assertEquals("1.5T", HeaderFigures.size(1_500_000_000_000))
        assertEquals("41 GB", HeaderFigures.sizeWords(41_200_000_000))
        assertEquals("1 byte", HeaderFigures.sizeWords(1))
        assertEquals("1.2 megabytes a second", HeaderFigures.rateWords(1_234_567))
        assertEquals("40 kilobytes a second", HeaderFigures.rateWords(40_000))
        assertEquals("0 bytes a second", HeaderFigures.rateWords(0))
    }

    /** Memory in percent, colored as `top` colors it: warning over 90 % in use, error when Android says it is low. */
    @Test
    fun memory() {
        val m = MemoryFigure(total = 8 * gb, available = (8 * gb * 33) / 100, low = false)
        assertEquals(67, HeaderFigures.usedPercent(m))
        assertEquals(Ink.FG, HeaderFigures.memoryInk(m))
        assertEquals(Ink.FG, HeaderFigures.memoryInk(MemoryFigure(100, 10, false)))
        assertEquals(Ink.WARN, HeaderFigures.memoryInk(MemoryFigure(100, 9, false)))
        assertEquals(Ink.ERROR, HeaderFigures.memoryInk(MemoryFigure(100, 50, true)))
        assertEquals(0, HeaderFigures.usedPercent(MemoryFigure(0, 0, false)))

        val part = parts("memory", MonitorFigures(memory = m)).single()
        assertEquals(HeaderPart.Kind.MEMORY, part.kind)
        assertEquals("67%", part.text)
        assertEquals("memory 67% in use", part.description)
        assertEquals(HeaderTarget.MEMORY, part.target)
        assertEquals("memory 50% in use, low", parts("memory", MonitorFigures(memory = MemoryFigure(100, 50, true))).single().description)
    }

    /** Free storage: warning under 10 % free, error under 5 %. */
    @Test
    fun storage() {
        assertEquals(Ink.FG, HeaderFigures.storageInk(StorageFigure(10, 100)))
        assertEquals(Ink.WARN, HeaderFigures.storageInk(StorageFigure(9, 100)))
        assertEquals(Ink.WARN, HeaderFigures.storageInk(StorageFigure(5, 100)))
        assertEquals(Ink.ERROR, HeaderFigures.storageInk(StorageFigure(4, 100)))
        assertEquals(Ink.FG, HeaderFigures.storageInk(StorageFigure(0, 0)))

        val part = parts("storage", MonitorFigures(storage = StorageFigure(41 * gb, 128 * gb))).single()
        assertEquals("41G", part.text)
        assertEquals(Ink.FG, part.ink)
        assertEquals("41 GB free", part.description)
        assertEquals(HeaderTarget.STORAGE, part.target)
    }

    /** The speed down and up; muted dashes while offline, or before the first second is counted. */
    @Test
    fun speed() {
        val part = parts("speed", MonitorFigures(speed = SpeedFigure(1_234_567, 40_000))).single()
        assertEquals("1.2M", part.text)
        assertEquals("40K", part.up)
        assertEquals(Ink.FG, part.ink)
        assertEquals("download 1.2 megabytes a second, upload 40 kilobytes a second", part.description)
        assertEquals(HeaderTarget.SPEED, part.target)

        val offline = parts("speed", MonitorFigures(speed = SpeedFigure(5, 5)), Status(network = "offline")).single()
        assertEquals(HeaderFigures.NONE, offline.text)
        assertEquals(HeaderFigures.NONE, offline.up)
        assertEquals(Ink.DIM, offline.ink)
        assertEquals("network speed offline", offline.description)

        val first = parts("speed", MonitorFigures.NONE).single()
        assertEquals(HeaderFigures.NONE, first.text)
        assertEquals(Ink.DIM, first.ink)
    }

    /** The battery's temperature in whole degrees, colored from Android's thermal status where it has one. */
    @Test
    fun temperature() {
        assertEquals(34, HeaderFigures.degrees(344))
        assertEquals(35, HeaderFigures.degrees(345))
        assertEquals(Ink.FG, HeaderFigures.thermalInk(null))
        assertEquals(Ink.FG, HeaderFigures.thermalInk(0))
        assertEquals(Ink.FG, HeaderFigures.thermalInk(1))
        assertEquals(Ink.WARN, HeaderFigures.thermalInk(2))
        assertEquals(Ink.ERROR, HeaderFigures.thermalInk(3))
        assertEquals(Ink.ERROR, HeaderFigures.thermalInk(6))

        val part = parts("temperature", MonitorFigures(temp = TempFigure(342, thermal = 2))).single()
        assertEquals("34°", part.text)
        assertEquals(Ink.WARN, part.ink)
        assertEquals("battery 34 degrees", part.description)
        assertEquals(HeaderTarget.TEMPERATURE, part.target)
        // Android 9 has no thermal status: no color from it.
        assertEquals(Ink.FG, parts("temperature", MonitorFigures(temp = TempFigure(342))).single().ink)
    }

    /** Before its first reading a part shows muted dashes, and a screen reader hears that it isn't known. */
    @Test
    fun beforeTheFirstReading() {
        val parts = parts("memory,storage,temperature", MonitorFigures.NONE)
        assertEquals(listOf("--", "--", "--"), parts.map { it.text })
        assertEquals(listOf(Ink.DIM, Ink.DIM, Ink.DIM), parts.map { it.ink })
        assertEquals("memory not known", parts[0].description)
    }

    /** The settings take the four names on either side, alone or with the others; the defaults stay as they were. */
    @Test
    fun theSettingsTakeTheNewNames() {
        assertEquals("memory,storage,speed,temperature", parseSide("memory storage, speed,temperature"))
        assertEquals("time,memory", parseSide("time,memory"))
        assertNull(parseSide("memory,memory"))
        assertNull(parseSide("temp"))
        assertEquals(listOf("speed", "battery"), headerSide("speed,battery"))
        assertEquals("time,date", Keys.HEADER_LEFT.default)
        assertEquals("alarm,todo,battery", Keys.HEADER_RIGHT.default)
        assertEquals(emptySet<HeaderPart.Kind>(), HeaderFigures.kinds(listOf("time", "date", "alarm", "todo", "battery")))
        assertEquals(
            setOf(HeaderPart.Kind.MEMORY, HeaderPart.Kind.SPEED),
            HeaderFigures.kinds(listOf("time", "memory", "speed")),
        )
    }

    /** On the grid: `mem 67%`, `disk 41G`, the speeds after their arrows, `34°C`. */
    @Test
    fun onTheGrid() {
        val figures = MonitorFigures(
            memory = MemoryFigure(100, 33, false),
            storage = StorageFigure(41 * gb, 128 * gb),
            speed = SpeedFigure(1_234_567, 40_000),
            temp = TempFigure(342),
        )
        fun text(name: String) = HeaderCells.row(HeaderParts(parts(name, figures), emptyList()), 30).text()
        assertEquals("mem 67%", text("memory"))
        assertEquals("disk 41G", text("storage"))
        assertEquals("↓1.2M ↑40K", text("speed"))
        assertEquals("34°C", text("temperature"))
        // An idle speed takes the room of its figures alone, not of the widest one.
        val idle = figures.copy(speed = SpeedFigure(0, 0))
        assertEquals("↓0 ↑0", HeaderCells.row(HeaderParts(parts("speed", idle), emptyList()), 30).text())
    }
}
