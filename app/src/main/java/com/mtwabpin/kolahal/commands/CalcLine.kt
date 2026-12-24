// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import java.time.LocalTime
import java.util.Locale
import com.mtwabpin.kolahal.data.Lab

/**
 * The words after `=`, read: a unit conversion ([Units]), arithmetic ([Calc]) or a sum with times ([ClockMath]). The command, and the answer shown while
 * you type, read them here, so both give the same. Pure.
 */
object CalcLine {
    /**
     * An answer: the [value], in a few words (`3.1069 mi`), and what it is of (`5 km`). [next] is the number that a
     * calculation goes on from, and [line] says it all in one line, for a value too long for big type.
     */
    data class Answer(val value: String, val of: String, val next: String = value, val line: String = value)

    /**
     * Answers [expr] at [now], or null when it is none of these: a currency, or Lua code.
     * Throws [ArithmeticException] when the arithmetic has no answer.
     * Without Lab's Answers it reads a number of one unit in another (`5 km in mi`) and arithmetic alone.
     */
    fun read(expr: String, now: LocalTime = LocalTime.now()): Answer? = readPlain(CommandParsing.plainDigits(expr), now)

    private fun readPlain(expr: String, now: LocalTime): Answer? {
        Units.parse(expr)?.let { (amount, from, to) -> Units.convert(amount, from, to) }?.let {
            return of(it.substringBefore(" = "), it.substringAfter("= "))
        }
        if (!Lab.has(Lab.Feature.ANSWERS)) return Calc.answer(expr)?.let { Answer(it, expr.trim()) }
        Units.read(expr)?.let { return of(it.of, it.result) }
        ClockMath.answer(expr, now)?.let { return Answer(it, expr.trim()) }
        inBase(expr)?.let { return it }
        percents(expr)?.let { sum -> return Calc.answer(sum)?.let { Answer(it, expr.trim()) } }
        return Calc.answer(expr)?.let { Answer(it, expr.trim()) }
    }

    private val PERCENT_OFF = Regex("^(.+?)\\s*(?:%|percent) (off|on|more than|less than) (.+)$", RegexOption.IGNORE_CASE)
    private val PERCENT_OF = Regex("^(.+?) (?:(?:as|in) (?:a )?|is what )(?:%|percent(?:age)?) of (.+)$", RegexOption.IGNORE_CASE)

    /** A question about percents, as the sum [Calc] reads: `20% off 80` is `(80) - (20)%`. Null when [expr] is none. */
    private fun percents(expr: String): String? {
        val text = expr.trim()
        PERCENT_OFF.matchEntire(text)?.let { m ->
            val (share, how, of) = m.destructured
            return "($of) ${if (how.lowercase(Locale.ROOT) in setOf("off", "less than")) "-" else "+"} ($share)%"
        }
        PERCENT_OF.matchEntire(text)?.let { m -> return "(${m.groupValues[1]}) / (${m.groupValues[2]}) * 100" }
        return if (PERCENT_WORD in text) text.replace(PERCENT_WORD, "%") else null
    }

    private val PERCENT_WORD = Regex("\\s*\\bpercent\\b", RegexOption.IGNORE_CASE)

    private val IN_BASE = Regex("^(.+?) (?:in|to|as) (hex|hexadecimal|binary|bin|octal|oct|decimal|dec)$", RegexOption.IGNORE_CASE)
    private val WRITTEN_IN_BASE = Regex("^(-?)0([xbo])([0-9a-f]+)$", RegexOption.IGNORE_CASE)

    /** `255 in hex`, `0xff in binary`, and `0xff`, `0b101` or `0o17` alone, which are given in decimal. */
    private fun inBase(expr: String): Answer? {
        val m = IN_BASE.matchEntire(expr.trim())
        val typed = m?.groupValues?.get(1)?.trim() ?: expr.trim()
        val written = whole(typed)
        val n = written ?: (if (m == null) null else Calc.eval(typed)?.takeIf { it % 1.0 == 0.0 && Math.abs(it) < 1e15 }?.toLong()) ?: return null
        val sign = if (n < 0) "-" else ""
        val digits = Math.abs(n)
        val value = when (m?.groupValues?.get(2)?.lowercase(Locale.ROOT)?.take(3)) {
            "hex" -> sign + "0x" + digits.toString(16).uppercase(Locale.ROOT)
            "bin" -> sign + "0b" + digits.toString(2)
            "oct" -> sign + "0o" + digits.toString(8)
            else -> n.toString()
        }
        return Answer(value, typed, line = "$typed = $value")
    }

    private fun whole(text: String): Long? {
        val (sign, base, digits) = WRITTEN_IN_BASE.matchEntire(text)?.destructured ?: return null
        val radix = when (base.lowercase(Locale.ROOT)) {
            "x" -> 16
            "b" -> 2
            else -> 8
        }
        return digits.toLongOrNull(radix)?.let { if (sign.isEmpty()) it else -it }
    }

    /** The conversion of [amount] to [result], such as `3.1069 mi`. */
    private fun of(amount: String, result: String) =
        Answer(result, amount, next = result.substringBefore(' ').replace(",", ""), line = "$amount = $result")
}
