// REVIEWED: no
package com.mtwabpin.kolahal.control

import com.mtwabpin.kolahal.control.SoundChange.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether Android left the volume as it was though `volume` asked for another ([SoundChange]), on a phone with 15 steps. */
class SoundChangeTest {
    private fun ignored(asked: String, was: Volume, now: Volume) =
        SoundChange.ignored(checkNotNull(ControlArgs.volume(asked)), was, now, max = 15)

    /** As on Android 17 with another app in front: `volume 80` at 13%, and it is still 13%. */
    @Test
    fun aChangeThatDidNothingIsIgnored() {
        val low = Volume(2, muted = false)
        for (asked in listOf("80", "+10", "-1", "up", "down", "mute")) assertTrue(asked, ignored(asked, low, low))
        val muted = Volume(0, muted = true)
        for (asked in listOf("80", "+10", "up", "unmute")) assertTrue(asked, ignored(asked, muted, muted))
    }

    /** What is asked for is what there is already: nothing had to change. In steps: 40 and 42 percent are both step 6 of 15. */
    @Test
    fun whatIsSoAlreadyIsNotIgnored() {
        val six = Volume(6, muted = false)
        for (asked in listOf("40", "42", "+0", "unmute")) assertFalse(asked, ignored(asked, six, six))
        val full = Volume(15, muted = false)
        for (asked in listOf("100", "up", "+10")) assertFalse(asked, ignored(asked, full, full))
        val none = Volume(0, muted = false)
        for (asked in listOf("0", "down", "-10")) assertFalse(asked, ignored(asked, none, none))
        val muted = Volume(0, muted = true)
        for (asked in listOf("0", "mute")) assertFalse(asked, ignored(asked, muted, muted))
    }

    /** It changed, if not to what was asked: a phone may stop at a level that is safe for the ears. */
    @Test
    fun aChangeIsNotIgnored() {
        assertFalse(ignored("40", Volume(2, muted = false), Volume(6, muted = false)))
        assertFalse(ignored("100", Volume(2, muted = false), Volume(9, muted = false)))
        assertFalse(ignored("unmute", Volume(0, muted = true), Volume(6, muted = false)))
    }


    /** What it still is on the first line, and why under it. */
    @Test
    fun theLogSaysWhatItStillIsAndWhy() = assertEquals(
        "The volume is still 13%\nSince Android 17, an app can change it only while it is on screen",
        SoundChange.said("The volume is still 13%"),
    )
}
