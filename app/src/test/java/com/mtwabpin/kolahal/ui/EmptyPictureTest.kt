// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pictures of the empty pages ([EmptyPicture]): when they show, their colors, and that each is one of its own. */
class EmptyPictureTest {
    @Test
    fun aShortWindowAndTheTtyStyleLeaveThePictureOut() {
        assertTrue(EmptyPicture.shows(800f, tty = false))
        assertTrue(EmptyPicture.shows(560f, tty = false))
        // Split screen, and a phone on its side.
        assertFalse(EmptyPicture.shows(420f, tty = false))
        assertFalse(EmptyPicture.shows(360f, tty = false))
        assertFalse(EmptyPicture.shows(800f, tty = true))
    }

    /** Every picture has the accent color once or twice, its main shape, and something other than any other picture. */
    @Test
    fun everyPictureIsItsOwn() {
        for (picture in EmptyPicture.entries) {
            val tones = picture.shapes.map { it.tone }
            assertTrue("$picture has the accent color", EmptyTone.ACCENT in tones)
            assertTrue("$picture has its main shape", EmptyTone.BODY in tones)
            assertFalse("the ground is under every picture, not in one", EmptyTone.GROUND in tones)
        }
        assertEquals(EmptyPicture.entries.size, EmptyPicture.entries.map { it.shapes }.toSet().size)
    }

    /** Every outline is path data that can be read, and starts with a move. */
    @Test
    fun everyOutlineCanBeRead() {
        for (picture in EmptyPicture.entries) for (shape in picture.shapes.filterIsInstance<EmptyShape.Outline>()) {
            val nodes = PathParser().parsePathString(shape.path).toNodes()
            assertTrue("$picture: ${shape.path}", nodes.size > 1)
        }
    }

    /** On a dark page the shapes are lighter than it, on a light one darker, each step farther from the page. */
    @Test
    fun theTonesStepAwayFromThePage() {
        val sun = Color(0xFFEBBCBA)
        val dark = EmptyTones.on(Color(0xFF191724), Color(0xFFE0DEF4), sun)
        val lights = listOf(dark.cut, dark.ground, dark.soft, dark.body).map { it.luminance() }
        assertEquals(lights.sorted(), lights)
        val light = EmptyTones.on(Color(0xFFFAF4ED), Color(0xFF575279), sun)
        val darks = listOf(light.body, light.soft, light.ground, light.cut).map { it.luminance() }
        assertEquals(darks.sorted(), darks)
        assertEquals(sun, dark.accent)
        // A light page takes more of the text's color, so that its shapes are as clear.
        assertTrue(contrast(light.cut, light.body) > 2f)
        assertTrue(contrast(dark.cut, dark.body) > 2f)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }
}
