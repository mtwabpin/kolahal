// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * The codes a `code` widget draws ([codePicture]), against patterns other encoders make: the QR codes
 * of the Python package qrcode (byte mode, error correction M, the same mask), and the barcodes of
 * python-barcode. And what the parser says of a value that makes no code ([codeProblem]).
 */
class CodePictureTest {
    private fun bars(format: String, value: String): String =
        codePicture(format, value)!!.rows.single().joinToString("") { if (it) "1" else "0" }

    /** The SHA-256 of a code's modules, a row a line, for one too large to write out here. */
    private fun digest(value: String): String {
        val text = codePicture("qr", value)!!.rows.joinToString("\n") { row -> row.joinToString("") { if (it) "1" else "0" } }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    @Test
    fun aQrCodeIsTheKnownPattern() {
        val code = codePicture("qr", "HELLO")!!
        assertEquals(
            listOf(
                "#######.##.#..#######",
                "#.....#..##.#.#.....#",
                "#.###.#..####.#.###.#",
                "#.###.#.#..#..#.###.#",
                "#.###.#.#...#.#.###.#",
                "#.....#.#.##..#.....#",
                "#######.#.#.#.#######",
                "........#####........",
                "#...#.######.#####..#",
                "...###..#.###..#.####",
                "#.##..#.#.##..###..#.",
                "###..#...#...##.#....",
                "..#.###..#..###...##.",
                "........###.###..#.##",
                "#######.##..##...#.#.",
                "#.....#....##..#...#.",
                "#.###.#.#..#..###.#.#",
                "#.###.#....##....#.##",
                "#.###.#..###..####...",
                "#.....#..#...##......",
                "#######.#...#####.#.#",
            ),
            code.rows.map { row -> row.joinToString("") { if (it) "#" else "." } },
        )
        assertEquals(21, code.width)
        assertEquals(4, code.quiet)
        assertFalse(code.isBars)
    }

    /** Versions 2 to 10: an alignment mark, several blocks, the version's own bits, a longer count, UTF-8. */
    @Test
    fun largerQrCodesAreTheKnownPatterns() {
        assertEquals("74d9360c7e51b43c69bef31f279072356f072b3f482fcbe6e62084c8d5797624", digest("https://example.com"))
        assertEquals("77615e72fc2dd0c4fe8caa4620e23bce7407283921410259b276e8c241ca2103", digest("WIFI:T:WPA;S:Home;P:example;;"))
        assertEquals("438f8261c08532719bba9527757eca7343342ad15bb0803d3d06f4f597167360", digest("a".repeat(100)))
        assertEquals("bcc8f366ecec4c08b3e8139425fdc29d3ef90fec46c1919571825f13e21b7881", digest("é".repeat(60)))
        assertEquals("21e02ceea8d235cf29ba53f809c61e9bca5b25910dfa51ccb01292bb14777f09", digest("x".repeat(180)))
        assertEquals("f8a692e420006d88c10e55f6fb2f048c68ad07db0d7c3f134adf4ff3fc04aae2", digest("x".repeat(QrCode.MOST_BYTES)))
    }

    @Test
    fun anEan13IsTheKnownPattern() {
        val known = "10100010110100111011001100100110111101001110101010110011011011001000010101110010011101000100101"
        assertEquals(known, bars("ean13", "5901234123457"))
        // The check digit is added to 12 digits, and spaces and dashes are left out.
        assertEquals(known, bars("ean13", "590123412345"))
        assertEquals(known, bars("ean13", "5-901234-123457"))
        assertTrue(codePicture("ean13", "5901234123457")!!.isBars)
    }

    @Test
    fun aCode128IsTheKnownPattern() {
        assertEquals(
            "1101001000010110001110100011110101100101000010010110000100110000101001011000011001010000110110011001001110011011001110010110100010001100011101011",
            bars("code128", "Kolahal 12"),
        )
        assertNotNull(codePicture("code128", "x".repeat(Barcodes.MOST)))
    }

    /** A value that makes no code: the words say why, and never what the value is. */
    @Test
    fun aValueThatMakesNoCodeSaysWhy() {
        assertNull(codeProblem("qr", "HELLO"))
        assertNull(codeProblem("ean13", "5901234123457"))
        assertNull(codeProblem("code128", "A-1"))
        for (format in listOf("qr", "ean13", "code128")) assertEquals("is empty: give the text the code holds", codeProblem(format, ""))
        assertEquals("is 214 bytes, too long for a QR code: give 213 at most", codeProblem("qr", "x".repeat(214)))
        // Bytes, not letters.
        assertEquals("is 214 bytes, too long for a QR code: give 213 at most", codeProblem("qr", "é".repeat(107)))
        for (value in listOf("12345", "59012341234x", "59012341234567"))
            assertEquals("must be 12 or 13 digits for an EAN-13 code", codeProblem("ean13", value))
        assertEquals(
            "has a wrong last digit for an EAN-13 code: it must be 7, or give the first 12 digits alone",
            codeProblem("ean13", "5901234123450"),
        )
        assertEquals("is 41 characters, too long for a Code 128: give 40 at most", codeProblem("code128", "x".repeat(41)))
        assertEquals(
            "must be plain ASCII for a Code 128: letters without accents, digits, spaces and signs",
            codeProblem("code128", "café"),
        )
    }
}
