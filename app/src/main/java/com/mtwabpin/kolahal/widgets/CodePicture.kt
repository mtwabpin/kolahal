// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import kotlin.math.abs
import kotlin.math.max

/**
 * A code to draw, black where [dark] is true, row by row. A barcode has one row. [quiet] is the
 * white room scanners need around it, in modules (a barcode needs it at its sides only).
 */
internal class CodePicture(val rows: List<BooleanArray>, val quiet: Int) {
    val width: Int get() = rows[0].size
    val isBars: Boolean get() = rows.size == 1
}

/** The code of [value] in [format] (`qr`, `ean13`, `code128`), or null for one that can't be made ([codeProblem] says why). */
internal fun codePicture(format: String, value: String): CodePicture? = when (format) {
    "qr" -> QrCode.encode(value)?.let { CodePicture(it, 4) }
    "ean13" -> Barcodes.ean13(value)?.let { CodePicture(listOf(it), 11) }
    "code128" -> Barcodes.code128(value)?.let { CodePicture(listOf(it), 10) }
    else -> null
}

/**
 * Why [value] makes no code in [format], in words that follow the field's name ("is empty"), or null
 * when it makes one. The words never quote the value: it may be a secret, such as a Wi-Fi password.
 */
internal fun codeProblem(format: String, value: String): String? = when {
    value.isEmpty() -> "is empty: give the text the code holds"
    codePicture(format, value) != null -> null
    format == "qr" -> "is ${value.toByteArray(Charsets.UTF_8).size} bytes, too long for a QR code: give ${QrCode.MOST_BYTES} at most"
    format == "ean13" -> {
        val digits = Barcodes.eanDigits(value)
        if (digits == null) "must be 12 or 13 digits for an EAN-13 code"
        else "has a wrong last digit for an EAN-13 code: it must be ${Barcodes.eanCheck(digits)}, or give the first 12 digits alone"
    }

    format == "code128" ->
        if (value.length > Barcodes.MOST) "is ${value.length} characters, too long for a Code 128: give ${Barcodes.MOST} at most"
        else "must be plain ASCII for a Code 128: letters without accents, digits, spaces and signs"

    else -> "has no code of the format $format"
}

/** QR codes by ISO/IEC 18004: byte mode in UTF-8, versions 1 to 10, error correction M (up to 213 bytes). */
internal object QrCode {
    /** The most bytes of UTF-8 a code holds: what version 10 has room for. */
    const val MOST_BYTES = 213

    private val TOTAL = intArrayOf(26, 44, 70, 100, 134, 172, 196, 242, 292, 346)
    private val EC_PER_BLOCK = intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
    private val BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)
    private val ALIGN = arrayOf(
        intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30), intArrayOf(6, 34),
        intArrayOf(6, 22, 38), intArrayOf(6, 24, 42), intArrayOf(6, 26, 46), intArrayOf(6, 28, 50),
    )

    /** The modules of [text]'s code, or null when it is empty or too long. */
    fun encode(text: String): List<BooleanArray>? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) return null
        val version = (1..10).firstOrNull { v -> 4 + countBits(v) + bytes.size * 8 <= dataWords(v) * 8 } ?: return null
        val words = withCorrection(dataOf(bytes, version), version)
        return (0..7).map { Grid(version, words, it) }.minBy { it.penalty() }.dark.toList()
    }

    private fun countBits(version: Int) = if (version < 10) 8 else 16
    private fun dataWords(version: Int) = TOTAL[version - 1] - EC_PER_BLOCK[version - 1] * BLOCKS[version - 1]

    private fun dataOf(bytes: ByteArray, version: Int): IntArray {
        val bits = ArrayList<Int>()
        fun put(v: Int, n: Int) {
            for (i in n - 1 downTo 0) bits.add((v shr i) and 1)
        }
        val room = dataWords(version)
        put(4, 4)
        put(bytes.size, countBits(version))
        bytes.forEach { put(it.toInt() and 0xff, 8) }
        put(0, minOf(4, room * 8 - bits.size))
        while (bits.size % 8 != 0) bits.add(0)
        val used = bits.size / 8
        return IntArray(room) { i ->
            if (i < used) (0 until 8).fold(0) { a, b -> (a shl 1) or bits[i * 8 + b] }
            else if ((i - used) % 2 == 0) 0xec else 0x11
        }
    }

    private fun mul(a: Int, b: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11d)
            z = z xor (((b ushr i) and 1) * a)
        }
        return z
    }

    /** The data split in blocks, each with its Reed-Solomon words, interleaved. */
    private fun withCorrection(data: IntArray, version: Int): IntArray {
        val ec = EC_PER_BLOCK[version - 1]
        val count = BLOCKS[version - 1]
        // The generator polynomial, without its leading 1.
        val gen = IntArray(ec).also { it[ec - 1] = 1 }
        var root = 1
        repeat(ec) {
            for (j in 0 until ec) {
                gen[j] = mul(gen[j], root)
                if (j + 1 < ec) gen[j] = gen[j] xor gen[j + 1]
            }
            root = mul(root, 2)
        }
        // The first blocks are the shorter ones, by one word.
        val short = data.size / count
        val longer = data.size % count
        var at = 0
        val blocks = List(count) { b ->
            val n = short + if (b >= count - longer) 1 else 0
            data.copyOfRange(at, at + n).also { at += n }
        }
        val checks = blocks.map { block ->
            val rem = IntArray(ec)
            for (w in block) {
                val f = w xor rem[0]
                for (j in 0 until ec - 1) rem[j] = rem[j + 1]
                rem[ec - 1] = 0
                for (j in 0 until ec) rem[j] = rem[j] xor mul(gen[j], f)
            }
            rem
        }
        val out = ArrayList<Int>(TOTAL[version - 1])
        for (i in 0..short) blocks.forEach { if (i < it.size) out.add(it[i]) }
        for (i in 0 until ec) checks.forEach { out.add(it[i]) }
        return out.toIntArray()
    }

    /** One finished code with [mask]. */
    private class Grid(val version: Int, words: IntArray, val mask: Int) {
        val size = version * 4 + 17
        val dark = Array(size) { BooleanArray(size) }
        private val fixed = Array(size) { BooleanArray(size) }

        init {
            patterns()
            place(words)
        }

        private fun set(x: Int, y: Int, on: Boolean) {
            dark[y][x] = on
            fixed[y][x] = true
        }

        private fun patterns() {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                val d = max(abs(dx), abs(dy))
                if (x in 0 until size && y in 0 until size) set(x, y, d != 2 && d != 4)
            }
            val at = ALIGN[version - 1]
            for (i in at.indices) for (j in at.indices) {
                // Not over the three finders.
                if (i == 0 && j == 0 || i == 0 && j == at.size - 1 || i == at.size - 1 && j == 0) continue
                for (dy in -2..2) for (dx in -2..2) set(at[i] + dx, at[j] + dy, max(abs(dx), abs(dy)) != 1)
            }
            // Error correction M is 00, so the format is the mask alone.
            var rem = mask
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val format = ((mask shl 10) or rem) xor 0x5412
            fun bit(i: Int) = (format ushr i) and 1 == 1
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6))
            set(8, 8, bit(7))
            set(7, 8, bit(8))
            for (i in 9..14) set(14 - i, 8, bit(i))
            for (i in 0..7) set(size - 1 - i, 8, bit(i))
            for (i in 8..14) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
            if (version >= 7) {
                var r = version
                repeat(12) { r = (r shl 1) xor ((r ushr 11) * 0x1f25) }
                val bits = (version shl 12) or r
                for (i in 0..17) {
                    val on = (bits ushr i) and 1 == 1
                    set(size - 11 + i % 3, i / 3, on)
                    set(i / 3, size - 11 + i % 3, on)
                }
            }
        }

        private fun place(words: IntArray) {
            var k = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                val up = (right + 1) and 2 == 0
                for (v in 0 until size) for (x in intArrayOf(right, right - 1)) {
                    val y = if (up) size - 1 - v else v
                    if (fixed[y][x]) continue
                    val on = k < words.size * 8 && (words[k ushr 3] ushr (7 - (k and 7))) and 1 == 1
                    k++
                    dark[y][x] = on != masked(x, y)
                }
                right -= 2
            }
        }

        private fun masked(x: Int, y: Int): Boolean = when (mask) {
            0 -> (x + y) % 2
            1 -> y % 2
            2 -> x % 3
            3 -> (x + y) % 3
            4 -> (x / 3 + y / 2) % 2
            5 -> x * y % 2 + x * y % 3
            6 -> (x * y % 2 + x * y % 3) % 2
            else -> ((x + y) % 2 + x * y % 3) % 2
        } == 0

        /** How hard the code is to read: the mask with the lowest is used. */
        fun penalty(): Int {
            var sum = 0
            for (turned in listOf(false, true)) for (a in 0 until size) {
                fun on(b: Int) = if (turned) dark[b][a] else dark[a][b]
                var run = 1
                for (b in 1..size) {
                    if (b < size && on(b) == on(b - 1)) run++
                    else {
                        if (run >= 5) sum += run - 2
                        run = 1
                    }
                }
                for (b in 0..size - 11) {
                    if ((0..10).all { on(b + it) == FINDER[it] } || (0..10).all { on(b + it) == FINDER[10 - it] }) sum += 40
                }
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = dark[y][x]
                if (c == dark[y][x + 1] && c == dark[y + 1][x] && c == dark[y + 1][x + 1]) sum += 3
            }
            val share = dark.sumOf { row -> row.count { it } } * 100.0 / (size * size)
            return sum + (abs(share - 50) / 5).toInt() * 10
        }
    }

    private val FINDER = "10111010000".map { it == '1' }
}

/** The bars of EAN-13 and of Code 128 (set B). */
internal object Barcodes {
    /** The most characters of a Code 128: with more, its bars are too thin on a phone to scan. */
    const val MOST = 40

    private val EAN_L = arrayOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
    private val EAN_SIDES = arrayOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")

    /** The 12 or 13 digits of [value], with spaces and dashes left out. Null for anything else. */
    fun eanDigits(value: String): List<Int>? {
        val text = value.filter { it != ' ' && it != '-' }
        if (text.length !in 12..13 || text.any { it !in '0'..'9' }) return null
        return text.map { it - '0' }
    }

    /** The check digit that goes after the first 12 of [digits]. */
    fun eanCheck(digits: List<Int>): Int =
        (10 - digits.take(12).withIndex().sumOf { (i, d) -> if (i % 2 == 0) d else d * 3 } % 10) % 10

    /** 13 digits with a right check digit, or 12, whose check digit is added. Spaces and dashes are left out. */
    fun ean13(value: String): BooleanArray? {
        val given = eanDigits(value) ?: return null
        val check = eanCheck(given)
        if (given.size == 13 && given[12] != check) return null
        val d = given.take(12) + check
        fun flipped(s: String) = s.map { if (it == '1') '0' else '1' }.joinToString("")
        val bars = buildString {
            append("101")
            for (i in 1..6) append(if (EAN_SIDES[d[0]][i - 1] == 'L') EAN_L[d[i]] else flipped(EAN_L[d[i]]).reversed())
            append("01010")
            for (i in 7..12) append(flipped(EAN_L[d[i]]))
            append("101")
        }
        return BooleanArray(bars.length) { bars[it] == '1' }
    }

    /** The widths of each symbol's bars and gaps, by its value: 0 to 105, then the stop. */
    private val C128 = (
        "212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 221312 231212 112232 122132 122231 113222 " +
            "123122 123221 223211 221132 221231 213212 223112 312131 311222 321122 321221 312212 322112 322211 212123 212321 " +
            "232121 111323 131123 131321 112313 132113 132311 211313 231113 231311 112133 112331 132131 113123 113321 133121 " +
            "313121 211331 231131 213113 213311 213131 311123 311321 331121 312113 312311 332111 314111 221411 431111 111224 " +
            "111422 121124 121421 141122 141221 112214 112412 122114 122411 142112 142211 241211 221114 413111 241112 134111 " +
            "111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 214121 412121 111143 111341 131141 114113 " +
            "114311 411113 411311 113141 114131 311141 411131 211412 211214 211232 2331112"
        ).split(" ")

    private const val START_B = 104
    private const val STOP = 106

    /** Up to [MOST] letters, digits and signs of ASCII. */
    fun code128(value: String): BooleanArray? {
        if (value.isEmpty() || value.length > MOST || value.any { it !in ' '..'~' }) return null
        val values = value.map { it - ' ' }
        val check = (START_B + values.withIndex().sumOf { (i, v) -> (i + 1) * v }) % 103
        val out = ArrayList<Boolean>()
        for (symbol in listOf(START_B) + values + check + STOP) {
            C128[symbol].forEachIndexed { i, w -> repeat(w - '0') { out.add(i % 2 == 0) } }
        }
        return out.toBooleanArray()
    }
}
