// LAST_UPDATED: [2026-12-24 Thu 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import androidx.compose.runtime.saveable.SaverScope
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** What was picked for a picture is kept with the page ([PictureChoices.Saver]). */
class PictureChoicesTest {
    /** Only what Android can put in a window's saved state. */
    private val bundle = SaverScope { it is Boolean || it is Int || it is Long || it is Float || it is String || it is ArrayList<*> }

    private fun kept(choices: PictureChoices): PictureChoices =
        PictureChoices.Saver.restore(with(PictureChoices.Saver) { bundle.save(choices) }!!)!!

    private fun all(c: PictureChoices) = listOf(c.dark, c.minute, c.day, c.battery, c.charging, c.time, c.seed, c.size)

    @Test
    fun everyChoiceComesBack() {
        val choices = PictureChoices(dark = true, minute = 600, day = 20_811, battery = 0.6f, charging = true)
        assertEquals("nothing picked", all(choices), all(kept(choices)))
        choices.dark = false
        choices.minute = 1125
        choices.time = 4.2f
        choices.seed = 17
        choices.size = PictureMath.K4
        assertEquals(listOf(false, 1125, 20_811L, 0.6f, true, 4.2f, 17, "4k"), all(kept(choices)))
    }

    @Test
    fun thePhoneInThePictureHasTheHourPicked() {
        val choices = PictureChoices(dark = true, minute = 600, day = 20_811, battery = 0.6f, charging = true)
        choices.minute = 1125
        val phone = choices.phone()
        assertEquals(LocalTime.of(18, 45), phone.time)
        assertEquals(0.6f, phone.battery)
    }
}
