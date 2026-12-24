// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import java.util.Currency
import java.util.Locale
import com.mtwabpin.kolahal.data.Lab

/**
 * Amounts of money as people write them, for the `=` calculator: `$100 in eur`, `100 dollars in euros`, `usd 100 to inr`,
 * and an amount alone, which is given in the currency of the phone's region. Pure: the rates come from elsewhere.
 */
object Money {
    /** An amount of [from] to give in [to], both as codes: `USD`. */
    data class Exchange(val amount: Double, val from: String, val to: String)

    /** Names and signs of currencies. A sign or name that several countries use is left out, except `$` and `¥`: they are USD and JPY. */
    private val NAMES: Map<String, String> = buildMap {
        fun add(code: String, vararg names: String) = names.forEach { put(it, code) }
        add("USD", "$", "us$", "dollar", "dollars", "bucks")
        add("EUR", "€", "euro", "euros")
        add("GBP", "£", "pound", "pounds", "sterling", "quid")
        add("INR", "₹", "rs", "rs.", "rupee", "rupees")
        add("JPY", "¥", "yen")
        add("CNY", "yuan", "rmb", "renminbi")
        add("KRW", "₩", "won")
        add("CHF", "franc", "francs", "fr.")
        add("RUB", "₽", "ruble", "rubles", "rouble", "roubles")
        add("BRL", "r$", "real", "reais")
        add("TRY", "₺", "lira")
        add("THB", "฿", "baht")
        add("ILS", "₪", "shekel", "shekels")
        add("VND", "₫", "dong")
        add("UAH", "₴", "hryvnia")
        add("NGN", "₦", "naira")
        add("BDT", "৳", "taka")
        add("PLN", "zł", "zloty")
        add("AED", "dirham", "dirhams")
        add("MYR", "ringgit")
        add("ZAR", "rand")
        add("AUD", "a$", "au$")
        add("CAD", "c$", "ca$")
        add("NZD", "nz$")
        add("SGD", "s$")
        add("HKD", "hk$")
    }

    private val CODES: Set<String> by lazy { Currency.getAvailableCurrencies().mapTo(HashSet()) { it.currencyCode } }

    /** The code of the currency [text] names, by its code, name or sign, or null. */
    fun code(text: String): String? {
        val t = text.trim().lowercase(Locale.ROOT)
        return NAMES[t] ?: t.uppercase(Locale.ROOT).takeIf { it.length == 3 && it in CODES }
    }

    /** The currency of [locale]'s region, or null when it names no region. */
    fun home(locale: Locale = Locale.getDefault()): String? =
        runCatching { Currency.getInstance(locale)?.currencyCode }.getOrNull()

    private val CONNECTOR = Regex("\\s+(?:in|into|to|as|->|=)\\s+", RegexOption.IGNORE_CASE)
    private val AFTER = Regex("^(-?[\\d.,]+)\\s*(k|m)?\\s*(\\D+)$", RegexOption.IGNORE_CASE)
    private val BEFORE = Regex("^(\\D+?)\\s*([\\d.,]+)\\s*(k|m)?$", RegexOption.IGNORE_CASE)

    /**
     * Reads [text] as an exchange. `usd to inr` is of one, `$5k` is five thousand, and an amount alone is given in
     * [home], or in USD or EUR when it is of [home] itself. Null when it is none, a unit's amount included: `100 pounds`
     * is a weight, `100 pounds in euros` is money.
     */
    fun read(text: String, home: String? = home()): Exchange? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return null
        val line = CommandParsing.plainDigits(text.trim())
        val connector = CONNECTOR.findAll(line).lastOrNull()
        if (connector != null) {
            val to = code(line.substring(connector.range.last + 1)) ?: return null
            val left = line.substring(0, connector.range.first)
            val (amount, from) = amount(left) ?: code(left)?.let { 1.0 to it } ?: return null
            return Exchange(amount, from, to)
        }
        val (amount, from) = amount(line) ?: return null
        val to = home?.takeIf { it != from } ?: if (from == "USD") "EUR" else "USD"
        return Exchange(amount, from, to)
    }

    private fun amount(text: String): Pair<Double, String>? {
        val t = text.trim()
        val (number, times, name) = AFTER.matchEntire(t)?.destructured?.let { (n, k, c) -> Triple(n, k, c) }
            ?: BEFORE.matchEntire(t)?.destructured?.let { (c, n, k) -> Triple(n, k, c) }
            ?: return null
        // `100 mxn`: the m is the code's, not a million's.
        val code = code(times + name)?.let { it to 1.0 }
            ?: code(name)?.let { it to when (times.lowercase(Locale.ROOT)) { "k" -> 1e3; "m" -> 1e6; else -> 1.0 } }
            ?: return null
        return Units.number(number)?.let { it * code.second to code.first }
    }
}
