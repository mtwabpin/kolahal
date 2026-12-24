// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.commands.CalcLine
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.ExchangeRates
import com.mtwabpin.kolahal.commands.Money
import com.mtwabpin.kolahal.commands.Units
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.Net
import com.mtwabpin.kolahal.script.ScriptScheduler
import java.time.LocalDate
import java.time.ZoneId

/** The `=` calculator, with unit and currency conversion, and the `lua` and `js` commands, which run a snippet. */
class CalcCommands(
    context: Context,
    /** Runs the currency lookup outside the command's thread. */
    private val background: (label: String, block: () -> Unit) -> Unit,
) : CommandGroup(context) {

    fun eval(lang: ScriptLang, code: String) {
        if (code.isBlank()) {
            usage(lang.ext)
            return
        }
        if (!ScriptScheduler.eval(context, lang, code)) error("Snippet too long\nUse 'plugin new' for a longer one")
    }

    // ---- calculator & conversions --------------------------------------------------------

    /** `= 2^10`, `= 5 km in mi`, `= 72 f to c`, `= 100 usd in inr`. Currency uses live rates, kept for 6h, or the last ones without internet. */
    fun calc(expr: String) {
        // Arithmetic and units are answered here at once. Anything else (Lua code) goes to Lua.
        val answer = try {
            CalcLine.read(expr)
        } catch (e: ArithmeticException) {
            return error("$expr: ${e.message}")
        }
        if (answer != null) return answer(
            answer.value,
            answer.of.takeIf { it.length <= ANSWER_LABEL_MAX }.orEmpty(),
            fallback = answer.line
        )
        Money.read(expr)?.let { (amount, from, to) -> return background("convert") { currency(amount, from, to) } }
        // A code this phone doesn't know may still have a rate.
        val money = Units.parse(CommandParsing.plainDigits(expr))
        if (money != null) {
            val (amount, from, to) = money
            if (Units.looksLikeCurrency(from) && Units.looksLikeCurrency(to)) {
                return background("convert") { currency(amount, from.uppercase(), to.uppercase()) }
            }
        }
        eval(ScriptLang.LUA, expr)
    }

    /**
     * A calculator's [result], large, with [of] (what it answers) under it. Copy gives [copy].
     * A result too long for big type stays a line of text, [fallback], so it doesn't wrap. [note] is
     * what to know about it, on a line of its own.
     */
    private fun answer(result: String, of: String, fallback: String, copy: String = result, note: String? = null) {
        val answer = if (result.length > ANSWER_MAX) fallback else StyledText.stats(listOf(result to of))
        val under = note?.let { "\n" + StyledText.color(StyledText.ColorRole.MUTED, it) }.orEmpty()
        out(answer + under, LogContext.of(LogContext.COPY to copy))
    }

    private fun currency(amount: Double, from: String, to: String) {
        val cache = KvStore(context, Stores.FX)
        val rates = ExchangeRates.latest(ExchangeRates.read(cache.get(from)), System.currentTimeMillis()) {
            fetchRates(from).also { new ->
                // A full phone can't keep them. They still answer this once.
                runCatching { cache.set(from, new.text()) }
            }
        }
        val rate = rates.rate(to) ?: throw IllegalStateException("unknown currency $to")
        val result = "${Units.format(amount * rate)} $to"
        answer(
            result,
            "${Units.format(amount)} $from",
            fallback = "${Units.format(amount)} $from = $result",
            copy = Units.format(amount * rate),
            note = if (rates.isFresh(System.currentTimeMillis())) null else rates.from(LocalDate.now(), ZoneId.systemDefault()),
        )
    }

    /** What one [from] is in every other currency, asked for now. */
    private fun fetchRates(from: String): ExchangeRates {
        val body = Json.parse(Net.get("https://open.er-api.com/v6/latest/$from")) as? Map<*, *>
            ?: throw IllegalStateException("invalid response")
        if (body["result"] != "success") throw IllegalStateException("unknown currency $from")
        val rates = body["rates"] as? Map<*, *> ?: throw IllegalStateException("invalid response")
        return ExchangeRates(System.currentTimeMillis(), rates)
    }
}

/** A calculator's result longer than this stays a line of text: in big type it would wrap. */
internal const val ANSWER_MAX = 16

/** An expression longer than this isn't shown under its result: it's on the command line above. */
private const val ANSWER_LABEL_MAX = 32
