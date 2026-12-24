// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.DayPhrase
import java.time.LocalDate

/**
 * Lines that ask something without naming a command: `5+3`, `5 km in mi`, `100 usd in eur`, `days until 14 march`,
 * `555-1234`. The prompt answers them when no command and no app has that name. Pure.
 */
object Answers {
    /** What answers a line. */
    enum class Kind {
        /** The `=` calculator, on the phone. */
        SUM,

        /** The `=` calculator, with a rate from the network. */
        MONEY,

        /** A question about a day ([DayPhrase.question]), or a date alone. */
        DAY,

        /** A phone number: `call` takes it. */
        PHONE,
    }

    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val PLAIN = Regex("^[\\d.,\\s]+$")
    private val PHONE = Regex("^\\+?\\(?\\d+\\)?(?:[ -]\\(?\\d+\\)?)*$")
    private val WORDS_FIRST = Regex("^(?:how (?:many|much)|an?) ", RegexOption.IGNORE_CASE)
    private val CONNECTED = Regex("\\s(?:in|into|to|as|->|=)\\s", RegexOption.IGNORE_CASE)

    /** What answers [line] on [today], or null when nothing does. Nothing does without Lab's switch ([Lab.Feature.ANSWERS]). */
    fun of(line: String, today: LocalDate = LocalDate.now()): Kind? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return null
        val text = line.trim()
        if (text.length < 2) return null
        if (DATE.matches(text) || DayPhrase.question(text, today) != null) return Kind.DAY
        if (isPhone(text)) return Kind.PHONE
        if (PLAIN.matches(text)) return null
        if (text.none(Char::isDigit) && !WORDS_FIRST.containsMatchIn(text) && !CONNECTED.containsMatchIn(text)) return null
        val sum = try {
            CalcLine.read(text) != null
        } catch (_: ArithmeticException) {
            true
        }
        if (sum) return Kind.SUM
        // `try 3` and `all 5` are more likely words than Turkish lira and Albanian lek.
        if (text[0].isLetter() && '$' !in text && !CONNECTED.containsMatchIn(text)) return null
        return if (Money.read(text) != null) Kind.MONEY else null
    }

    /**
     * Whether [text] is a phone number: seven digits or more, in one piece, after a `+`, or in groups as numbers are written.
     * `1000-250` is a sum: only two groups of which the first is the shorter are a number (`555-1234`).
     */
    private fun isPhone(text: String): Boolean {
        if (!PHONE.matches(text)) return false
        val groups = text.split(' ', '-').map { g -> g.count(Char::isDigit) }
        if (groups.sum() !in 7..15) return false
        return groups.size != 2 || text[0] == '+' || '-' !in text || groups[0] < groups[1]
    }
}
