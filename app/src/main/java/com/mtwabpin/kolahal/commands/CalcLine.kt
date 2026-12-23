// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

/**
 * The words after `=`, read: a unit conversion ([Units]) or arithmetic ([Calc]). The command, and the answer shown while
 * you type, read them here, so both give the same. Pure.
 */
object CalcLine {
    /**
     * An answer: the [value], in a few words (`3.1069 mi`), and what it is of (`5 km`). [next] is the number that a
     * calculation goes on from, and [line] says it all in one line, for a value too long for big type.
     */
    data class Answer(val value: String, val of: String, val next: String = value, val line: String = value)

    /**
     * Answers [expr], or null when it is none of these: a currency, or Lua code.
     * Throws [ArithmeticException] when the arithmetic has no answer.
     */
    fun read(expr: String): Answer? {
        Units.parse(expr)?.let { (amount, from, to) -> Units.convert(amount, from, to) }?.let {
            return of(it.substringBefore(" = "), it.substringAfter("= "))
        }
        Units.read(expr)?.let { return of(it.of, it.result) }
        return Calc.answer(expr)?.let { Answer(it, expr.trim()) }
    }

    /** The conversion of [amount] to [result], such as `3.1069 mi`. */
    private fun of(amount: String, result: String) =
        Answer(result, amount, next = result.substringBefore(' ').replace(",", ""), line = "$amount = $result")
}
