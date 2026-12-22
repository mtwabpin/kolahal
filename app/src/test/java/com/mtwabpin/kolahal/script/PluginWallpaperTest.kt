// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.control.PictureWallpaper.Where
import com.mtwabpin.kolahal.data.TimeFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** `wallpaper.set`'s rules: which screen, how large a picture, and how often in runs nobody started. */
class PluginWallpaperTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun at(hour: Int, minute: Int, second: Int = 0) = ZonedDateTime.of(2026, 12, 22, hour, minute, second, 0, zone).toInstant().toEpochMilli()
    private fun now(ms: Long) = TimeFormats.Now(ms, zone, Locale.ENGLISH, clock24 = true)

    @Test
    fun theLockScreenUnlessItSaysAnother() {
        assertEquals(Where.LOCK, PluginWallpaper.where(null))
        assertEquals(Where.LOCK, PluginWallpaper.where(emptyMap<String, Any>()))
        assertEquals(Where.LOCK, PluginWallpaper.where(mapOf("where" to "lock")))
        assertEquals(Where.HOME, PluginWallpaper.where(mapOf("where" to "home")))
        assertEquals(Where.BOTH, PluginWallpaper.where(mapOf("where" to "both")))
        // Never a guess at which screen was meant.
        for (bad in listOf(mapOf("where" to "Home "), mapOf("where" to true), mapOf("screen" to "home"), "home", listOf("home"))) {
            assertTrue("$bad", runCatching { PluginWallpaper.where(bad) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun onceInFifteenMinutes() {
        val last = at(10, 30, 20)
        assertNull(PluginWallpaper.tooSoon(null, now(last)))
        for (ms in listOf(last, last + 1, last + PluginWallpaper.EVERY_MS - 1)) {
            assertEquals(
                "The wallpaper can change again at 10:46\nA run you didn't start can change it every 15 minutes",
                PluginWallpaper.tooSoon(last, now(ms)),
            )
        }
        assertNull(PluginWallpaper.tooSoon(last, now(last + PluginWallpaper.EVERY_MS)))
        // At the time it says, it can.
        assertNull(PluginWallpaper.tooSoon(last, now(at(10, 46))))
        assertTrue(PluginWallpaper.tooSoon(at(10, 30), now(at(10, 31)))!!.startsWith("The wallpaper can change again at 10:45\n"))
        // The clock was set back since: it doesn't wait for a time that is far off.
        assertNull(PluginWallpaper.tooSoon(at(23, 0), now(at(10, 0))))
    }

    @Test
    fun aHugePictureIsRefusedByItsSize() {
        for ((w, h) in listOf(1 to 1, 1080 to 2400, 8160 to 6144, 16_384 to 1000)) assertNull("$w x $h", PluginWallpaper.sizeProblem(w, h))
        for ((w, h) in listOf(9000 to 9000, 16_385 to 10, 10 to 100_000, Int.MAX_VALUE to Int.MAX_VALUE)) {
            assertTrue("$w x $h", PluginWallpaper.sizeProblem(w, h)!!.startsWith("The picture is too large"))
        }
        assertNotNull(PluginWallpaper.sizeProblem(-1, -1))
        assertTrue(PluginWallpaper.sizeProblem(-1, -1)!!.startsWith("The file isn't a picture"))
    }

    @Test
    fun itIsCheckedSmall() {
        assertEquals(1, PluginWallpaper.sample(200, 100))
        assertEquals(2, PluginWallpaper.sample(300, 100))
        assertEquals(32, PluginWallpaper.sample(8160, 6144))
    }
}
