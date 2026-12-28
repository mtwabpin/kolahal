// LAST_UPDATED: [2026-12-28 Mon 16:29]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import org.junit.Assert.assertEquals
import org.junit.Test

/** The file name a web picture is saved and shared under ([PictureOut.nameOf]). */
class PictureOutTest {
    private fun name(path: String, type: String = "image/png") = PictureOut.nameOf(path.split('/').filter { it.isNotEmpty() }, type)

    @Test
    fun itIsThePicturesOwnName() {
        assertEquals("exploits_of_a_mom.png", name("comics/exploits_of_a_mom.png"))
        // A wiki puts more after the name.
        assertEquals("Arrakis.jpg", name("dune/images/a/ab/Arrakis.jpg/revision/latest/scale-to-width-down/400", "image/jpeg"))
        assertEquals("320px-Oak tree.png", name("thumb/a/a9/Oak.svg/320px-Oak tree.png"))
    }

    @Test
    fun itEndsAsThePictureIs() {
        // Many sites send WebP for a link that says .jpg.
        assertEquals("Arrakis.webp", name("images/Arrakis.jpg", "image/webp"))
        assertEquals("photo.jpg", name("photo.JPEG", "image/jpeg"))
        assertEquals("photo", name("photo.jpg", "image/x-unknown"))
    }

    @Test
    fun aLinkWithoutANameGivesImage() {
        assertEquals("Image.png", name(""))
        assertEquals("Image.jpg", name("200/300", "image/jpeg"))
        assertEquals("Image.png", name("...png"))
    }

    @Test
    fun whatAFilesNameCantHoldIsLeftOut() {
        assertEquals("a b.png", name("a:*?b.png"))
        assertEquals("secret.png", name("..secret.png"))
        assertEquals(64, name("x".repeat(300) + ".png").length)
    }
}
