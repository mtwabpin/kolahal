// LAST_UPDATED: [2026-12-25 Fri 00:53]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Which words of `mute <app> [<time>]` are the app, and when the mute ends ([MuteTime]). */
class MuteTimeTest {
    private val zone = ZoneId.of("Europe/Berlin")

    /** A Friday. */
    private val now = ms(LocalDateTime.of(2026, 12, 25, 14, 0))

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
    private fun read(line: String, at: Long = now) = MuteTime.read(line.split(' '), at, zone)

    private fun check(line: String, app: String, until: LocalDateTime) {
        val read = read(line)
        assertEquals(line, app, read.app.joinToString(" "))
        assertEquals(line, until, read.until?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), zone) })
    }

    /** With and without Lab's Answers, which reads more ways to write a time. */
    private fun either(block: () -> Unit) {
        withLab(Lab.Feature.MUTE_FOR, block = block)
        withLab(Lab.Feature.MUTE_FOR, Lab.Feature.ANSWERS, block = block)
    }

    @Test
    fun theTimeIsTheEndOfTheLine() = either {
        check("whatsapp 1h", "whatsapp", LocalDateTime.of(2026, 12, 25, 15, 0))
        check("google maps 1h30m", "google maps", LocalDateTime.of(2026, 12, 25, 15, 30))
        check("whatsapp for 2h", "whatsapp", LocalDateTime.of(2026, 12, 25, 16, 0))
        check("whatsapp tomorrow", "whatsapp", LocalDateTime.of(2026, 12, 26, 9, 0))
        check("whatsapp until tomorrow 18:30", "whatsapp", LocalDateTime.of(2026, 12, 26, 18, 30))
        check("whatsapp until sun 8am", "whatsapp", LocalDateTime.of(2026, 12, 27, 8, 0))
        check("whatsapp 18:30", "whatsapp", LocalDateTime.of(2026, 12, 25, 18, 30))
        // A profile's flag names the app, wherever it stands.
        check("whatsapp -w 1h", "whatsapp -w", LocalDateTime.of(2026, 12, 25, 15, 0))
        check("whatsapp 1h -w", "whatsapp -w", LocalDateTime.of(2026, 12, 25, 15, 0))
    }

    @Test
    fun withoutATimeItStays() = either {
        for (line in listOf("whatsapp", "google maps", "sync for reddit", "radio 10", "whatsapp until", "tomorrow", "1h", "maps -w")) {
            val read = read(line)
            assertEquals(line, line, read.app.joinToString(" "))
            assertNull(line, read.until)
        }
    }

    /** A time that is past is no time: its day stays with the name, so the line names no app and nothing is muted. */
    @Test
    fun aTimeThatIsPastIsNone() = either { assertEquals("whatsapp today", read("whatsapp today 9:00").app.joinToString(" ")) }

    /** The clocks go forward at 2:00 on 28 March 2027: an hour is an hour. */
    @Test
    fun anHourIsAnHourOverAClockChange() = either {
        val at = ms(LocalDateTime.of(2027, 3, 28, 1, 30))
        assertEquals(at + 3_600_000, read("whatsapp 1h", at).until)
        // 9:00 is what the clock says.
        assertEquals(ms(LocalDateTime.of(2027, 3, 29, 9, 0)), read("whatsapp tomorrow", at).until)
    }
}
