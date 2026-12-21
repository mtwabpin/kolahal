// LAST_UPDATED: [2026-12-21 Mon 13:37]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A shader's photo: its `@image` line ([ShaderMeta.image]), how it is bound ([ShaderUniforms.bind]) and the size it is kept at ([ShaderImages.fit]). */
class ShaderPhotoTest {
    private val frame = """
        // @name Frame
        // @requires 1.4.0
        // @image photo Your photo
        uniform shader content;
        uniform shader photo;
        uniform float2 photoSize;
        half4 main(float2 p) { return photoSize.x > 0.0 ? photo.eval(p) : content.eval(p); }
    """.trimIndent()

    @Test
    fun theLineNamesTheUniformAndTheLabel() {
        val image = ShaderMeta.parse(frame).image
        assertEquals(ShaderMeta.Image("photo", "Your photo"), image)
        assertEquals("photoSize", image?.size)
        // Without words, the label is the name with a capital.
        assertEquals("Picture", ShaderMeta.parse("// @image picture\nuniform shader content;").image?.label)
        assertNull(ShaderMeta.parse("uniform shader content;").image)
        assertTrue(ShaderMeta.problems(frame).isEmpty())
        assertTrue(ShaderMeta.warnings(frame).isEmpty())
    }

    /**
     * A photo is optional unless the line's last word is `required`, which isn't part of the label. Any other word,
     * `optional` too, is.
     */
    @Test
    fun aLastWordRequiredMakesThePhotoRequired() {
        fun image(line: String) = ShaderMeta.parse("$line\nuniform shader content;").image
        assertEquals(false, ShaderMeta.parse(frame).image?.required)
        assertEquals(ShaderMeta.Image("photo", "Photo", required = false), image("// @image photo Photo"))
        assertEquals(ShaderMeta.Image("photo", "Photo", required = true), image("// @image photo Photo required"))
        assertEquals(ShaderMeta.Image("photo", "Your photo", required = true), image("// @image photo Your photo required"))
        assertEquals(ShaderMeta.Image("photo", "Your photo", required = true), image("// @image photo Your photo  REQUIRED "))
        // Alone, it leaves the label to the name.
        assertEquals(ShaderMeta.Image("photo", "Photo", required = true), image("// @image photo required"))
        // Only the last word, and only the whole word.
        assertEquals(ShaderMeta.Image("photo", "Required photo", required = false), image("// @image photo Required photo"))
        assertEquals(ShaderMeta.Image("photo", "Photo notrequired", required = false), image("// @image photo Photo notrequired"))
        assertEquals(ShaderMeta.Image("photo", "Photo optional", required = false), image("// @image photo Photo optional"))
        // A uniform named so is still a name, not the word.
        assertEquals(ShaderMeta.Image("required", "Required", required = false), image("// @image required"))
        val required = frame.replace("// @image photo Your photo", "// @image photo Your photo required")
        assertTrue(ShaderMeta.problems(required).isEmpty())
        assertTrue(ShaderMeta.warnings(required).isEmpty())
    }

    /** Kolahal sets the photo and its size, so neither is left unset; Check lists them with the rest it sets. */
    @Test
    fun itsUniformsAreKnown() {
        val meta = ShaderMeta.parse(frame)
        assertEquals(emptyList<String>(), meta.unset())
        assertEquals(listOf("photo", "photoSize"), meta.sets())
        // Without the line, they are the shader's own, and a second shader input is a problem.
        val bare = frame.replace("// @image photo Your photo\n", "")
        assertEquals(listOf("photo", "photoSize"), ShaderMeta.parse(bare).unset())
        assertEquals(1, ShaderMeta.problems(bare).size)
        assertTrue(ShaderMeta.problems(bare).single(), "@image photo" in ShaderMeta.problems(bare).single())
    }

    /** Check says what the line needs: the shader input and the size, of the right kinds. */
    @Test
    fun theLineNeedsItsUniforms() {
        fun problems(vararg lines: String) = ShaderMeta.problems((listOf("// @image photo Photo", "uniform shader content;") + lines).joinToString("\n"))
        assertEquals(
            listOf("'@image photo' needs 'uniform shader photo;', the photo", "'@image photo' needs 'uniform float2 photoSize;', its size"),
            problems(),
        )
        assertEquals(listOf("'@image photo' needs 'uniform float2 photoSize;', its size"), problems("uniform shader photo;"))
        assertEquals(listOf("'photo' must be a shader, not float"), problems("uniform float photo;", "uniform float2 photoSize;"))
        assertEquals(listOf("'photoSize' must be a float2, not float"), problems("uniform shader photo;", "uniform float photoSize;"))
        // Only the line's name is another input: a third shader isn't.
        assertEquals(1, problems("uniform shader photo;", "uniform float2 photoSize;", "uniform shader noise;").size)
        // Neither can be a parameter.
        assertTrue(
            problems("uniform shader photo;", "uniform float2 photoSize;", "// @param photoSize 0.0..1.0 = 0.5 Size", "uniform float other;")
                .any { "can't be a parameter" in it },
        )
    }

    /** One photo for now: a second line is left out, and one that names what Kolahal sets can't be read. Both are warnings. */
    @Test
    fun aSecondLineAndABadNameAreLeftOut() {
        val two = frame.replace("// @image photo Your photo", "// @image photo Your photo\n// @image other Other")
        assertEquals("photo", ShaderMeta.parse(two).image?.name)
        assertEquals(listOf("'@image other Other': a shader takes one photo, so this line is left out"), ShaderMeta.warnings(two))
        assertTrue(ShaderMeta.problems(two).isEmpty())
        for (bad in listOf("time", "content", "", "2photo")) {
            val source = "// @image $bad\nuniform shader content;"
            assertNull(bad, ShaderMeta.parse(source).image)
            assertEquals(bad, 1, ShaderMeta.warnings(source).size)
        }
    }

    /** With no photo the shader still gets one, clear, and a size of 0, 0: it draws its empty state. */
    @Test
    fun withNoPhotoItIsBoundEmpty() {
        val meta = ShaderMeta.parse(frame)
        assertEquals(ShaderUniforms.Bind("photo", "photoSize", 0f, 0f), ShaderUniforms.bind(meta, null))
        assertEquals(ShaderUniforms.Bind("photo", "photoSize", 1600f, 1200f), ShaderUniforms.bind(meta, 1600 to 1200))
        // Nothing to bind without the line, or without the shader input; no size without its uniform.
        assertNull(ShaderUniforms.bind(ShaderMeta.parse("uniform shader content;"), 10 to 10))
        assertNull(ShaderUniforms.bind(ShaderMeta.parse("// @image photo\nuniform shader content;\nuniform float2 photoSize;"), null))
        assertEquals(
            ShaderUniforms.Bind("photo", null, 0f, 0f),
            ShaderUniforms.bind(ShaderMeta.parse("// @image photo\nuniform shader content;\nuniform shader photo;"), null),
        )
    }

    /** A photo is kept with its long side at most the screen's, and never over 2048 px; a smaller one stays as it is. */
    @Test
    fun aPhotoIsKeptAtMostAsLargeAsTheScreen() {
        assertEquals(2048, ShaderImages.longSide(1440, 3200))
        assertEquals(2048, ShaderImages.longSide(1080, 2400))
        assertEquals(1920, ShaderImages.longSide(1080, 1920))
        assertEquals(1920, ShaderImages.longSide(1920, 1080))
        assertEquals(ShaderImages.MAX_SIDE, ShaderImages.longSide(0, 0))

        assertEquals(2048 to 1536, ShaderImages.fit(4000, 3000, 2048))
        assertEquals(1536 to 2048, ShaderImages.fit(3000, 4000, 2048))
        assertEquals(800 to 600, ShaderImages.fit(800, 600, 2048))
        assertEquals(2048 to 1, ShaderImages.fit(20000, 2, 2048))
        assertEquals(0 to 0, ShaderImages.fit(0, 600, 2048))
    }

    /**
     * A backup's photo over the limit is decoded at a power of two first: the largest that keeps its long side at least
     * the limit, so it decodes at under twice the limit a side and [ShaderImages.fit] makes it the limit.
     */
    @Test
    fun aLargePhotoIsDecodedSmallerFirst() {
        assertEquals(1, ShaderImages.sampleSize(2048, 1536, 2048))
        assertEquals(1, ShaderImages.sampleSize(800, 600, 2048))
        assertEquals(1, ShaderImages.sampleSize(4000, 3000, 2048))
        assertEquals(2, ShaderImages.sampleSize(4096, 3072, 2048))
        assertEquals(2, ShaderImages.sampleSize(3000, 8000, 2048))
        assertEquals(4, ShaderImages.sampleSize(8192, 6144, 2048))
        assertEquals(16, ShaderImages.sampleSize(40000, 2, 2048))
        assertEquals(1, ShaderImages.sampleSize(0, 0, 2048))
        for (long in listOf(2049, 4095, 4096, 8191, 8192, 30000)) {
            val decoded = long / ShaderImages.sampleSize(long, 10, 2048)
            assertTrue("$long", decoded in 2048 until 4096)
        }
    }

    /** Only a shader's name and a uniform's name a photo's file: nothing else reaches the folder. */
    @Test
    fun onlyNamesReachTheFiles() {
        assertTrue(ShaderImages.valid("photo-frame", "photo"))
        assertFalse(ShaderImages.valid("../x", "photo"))
        assertFalse(ShaderImages.valid("photo-frame", "../photo"))
        assertFalse(ShaderImages.valid("photo-frame", "a/b"))
        assertFalse(ShaderImages.valid("Photo Frame", "photo"))
    }
}
