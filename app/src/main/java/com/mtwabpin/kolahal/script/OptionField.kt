// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.widgets.FormChecks
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import java.time.LocalDate

/**
 * The field of an `@option` that isn't plain text ([ScriptMeta.Option.field]): a number, a day, a time or an
 * app, in brackets before the description. It is set with a form's field ([FormField]) and checked by a form's
 * checks ([FormChecks]). The plugin still reads text.
 *
 *   -- @option goal 8 [number 0..20 glasses] What you aim for a day
 *   -- @option shade 0.5 [number 0.00..1.00] How dark it is
 *   -- @option until "" [date today..] The day it ends
 *   -- @option at 07:30 [time] When it tells you
 *   -- @option app "" [app] The app it counts
 *
 * - A number's range is `0..20`, `0..` or `..20`, then its unit, one word. Both can be left out. The most digits
 *   written after a point, in the range or the default, are how many a value may have: none, and it is a whole number.
 * - A day's range is written the same way, of days as `2026-12-25` or the word `today`.
 * - With the default `""` it may be left empty.
 *
 * Brackets that don't read well are left in the description of a text option, as an older Kolahal shows them all,
 * and the editor says what is wrong. kolahal-scripts' tools/rules.mjs reads and says the same: the cases in
 * site/scripts/plugin-cases.json hold both to it. Pure, so the unit tests check it.
 */
object OptionField {
    /** The words the brackets may start with: a form field's `kind`. */
    internal val KINDS = listOf("number", "date", "time", "app")

    private val ANY = KINDS.joinToString("|")
    private val BRACKETS = Regex("""^\[($ANY)(?:[ \t]+([^\]]*))?\][ \t]*(.*)$""")
    private val OPEN = Regex("""^\[($ANY)(?=[ \t]|$)""")

    /** The default is missing, so the brackets stand where it goes. */
    private val AS_DEFAULT = Regex("""^\[($ANY)\]?$""")
    private const val NUMBER = """-?\d{1,9}(?:\.\d+)?"""
    private const val DAY = """today|\d{4}-\d{2}-\d{2}"""
    private val ONE_NUMBER = Regex(NUMBER)
    private val NUMBERS = Regex("""($NUMBER)?\.\.($NUMBER)?""")
    private val DAYS = Regex("""($DAY)?\.\.($DAY)?""")

    /** A unit is one word that can't be a range written wrong, such as `0-20`. */
    private val UNIT = Regex("""[^\d.+-]\S*""")
    private val SPACES = Regex("""[ \t]+""")

    /** Stands for "today" where the day itself doesn't matter. */
    private val ANY_DAY: LocalDate = LocalDate.of(2026, 1, 1)

    /** What an option's line gives: its [field], null for text, its description [desc], and what is wrong with the brackets. */
    internal data class Read(val field: FormField?, val desc: String, val problem: String? = null)

    /** Reads the brackets of the option [name]. [raw]: its default as written, quotes and all. [rest]: what follows it. */
    internal fun read(name: String, raw: String, choices: Boolean, rest: String): Read {
        AS_DEFAULT.find(raw)?.let { return Read(null, rest, "its default goes before [${it.groupValues[1]}]") }
        val m = BRACKETS.find(rest)
            ?: return Read(null, rest, OPEN.find(rest)?.let { "[${it.groupValues[1]} has no ] at its end" })
        val (kind, inside, desc) = m.destructured
        fun wrong(why: String) = Read(null, rest, why)
        if (choices) return wrong("[$kind] doesn't go with choices")
        val default = raw.removeSurrounding("\"")
        val words = inside.trim().split(SPACES).filter { it.isNotEmpty() }
        val field = when (kind) {
            "number" -> {
                val range = words.firstOrNull()?.let(NUMBERS::matchEntire)?.takeIf { it.value != ".." }
                val more = if (range != null) words.drop(1) else words
                val unit = more.firstOrNull()
                if (more.size > 1 || (unit != null && !UNIT.matches(unit))) {
                    return wrong("[number] takes a range and a unit of one word, such as [number 0..20 glasses]")
                }
                if (unit != null && unit.codePointCount(0, unit.length) > FormField.MAX_UNIT) {
                    return wrong("its unit has at most ${FormField.MAX_UNIT} characters")
                }
                val min = range?.groupValues?.get(1).orEmpty()
                val max = range?.groupValues?.get(2).orEmpty()
                val decimals = listOf(min, max, default.takeIf(ONE_NUMBER::matches).orEmpty())
                    .maxOf { it.substringAfter('.', "").length }
                if (decimals > FormField.MAX_DECIMALS) return wrong("at most ${FormField.MAX_DECIMALS} digits after the point")
                val low = min.toDoubleOrNull()
                val high = max.toDoubleOrNull()
                if (low != null && high != null && low > high) return wrong("its range $min..$max ends before it starts")
                FormField.Number(name, min = low, max = high, decimals = decimals, unit = unit, optional = default.isEmpty())
            }

            "date" -> {
                val range = words.firstOrNull()?.let(DAYS::matchEntire)?.takeIf { it.value != ".." }
                val min = range?.groupValues?.get(1).orEmpty()
                val max = range?.groupValues?.get(2).orEmpty()
                val low = FormChecks.day(min, ANY_DAY)
                val high = FormChecks.day(max, ANY_DAY)
                if (words.size > 1 || (words.isNotEmpty() && range == null) ||
                    (min.isNotEmpty() && low == null) || (max.isNotEmpty() && high == null)
                ) return wrong("[date] takes a range of days, such as [date 2026-01-01..2026-12-31] or [date today..]")
                // Which of two days comes first is known when neither is "today".
                if (low != null && high != null && FormChecks.TODAY !in listOf(min, max) && low > high) {
                    return wrong("its range $min..$max ends before it starts")
                }
                FormField.Date(name, min = min.ifEmpty { null }, max = max.ifEmpty { null }, optional = default.isEmpty())
            }

            else -> {
                if (words.isNotEmpty()) return wrong("[$kind] has nothing else in its brackets")
                if (kind == "time") FormField.Time(name, optional = default.isEmpty())
                else FormField.App(name, optional = default.isEmpty())
            }
        }
        // A number's default is written as its range is: digits and a point.
        if (!accepts(field, default) || (field is FormField.Number && default.isNotEmpty() && !ONE_NUMBER.matches(default))) {
            return wrong("its default must be ${words(field)}${example(field)?.let { ", such as $it" }.orEmpty()}, or \"\"")
        }
        return Read(field, desc.trim())
    }

    /**
     * [field] as a value that was set is checked: without a limit that is "today". A day that was picked in time
     * stays the plugin's when it has passed.
     */
    private fun settled(field: FormField): FormField =
        if (field !is FormField.Date) field
        else field.copy(min = field.min?.takeIf { it != FormChecks.TODAY }, max = field.max?.takeIf { it != FormChecks.TODAY })

    /** Whether a plugin can read [value], as it is stored, for [field]. */
    internal fun accepts(field: FormField, value: String): Boolean =
        FormChecks.error(settled(field), value, ANY_DAY) == null

    /** [value], which [field] [accepts], as the plugin reads it: `8.5` for "8,5", without the spaces around it. */
    internal fun clean(field: FormField, value: String): String {
        val one = settled(field)
        return when (val v = FormChecks.values(WidgetForm(fields = listOf(one)), mapOf(one.name to value), ANY_DAY)?.get(one.name)) {
            null -> ""
            is Double -> FormChecks.numberText(v)
            else -> v.toString()
        }
    }

    /** What a value of [field] is, after "must be": "a whole number from 0 to 20", "a day from today on", "a time", "an app". */
    internal fun words(field: FormField): String = when (field) {
        is FormField.Number -> {
            val places = field.decimals
            (if (places == 0) "a whole number" else "a number") + when (val range = limits(field)) {
                null -> ""
                else -> (if (field.min != null && field.max != null) " " else ", ") + range.replaceFirstChar(Char::lowercase)
            } + if (places == 0) "" else ", with up to $places ${if (places == 1) "decimal" else "decimals"}"
        }

        is FormField.Date -> {
            val min = field.min
            val max = field.max
            when {
                min != null && max != null -> "a day from $min to $max"
                min != null -> "a day from $min on"
                max != null -> "a day up to $max"
                else -> "a day"
            }
        }

        is FormField.Time -> "a time"
        else -> "an app"
    }

    /** [field]'s range as a form's check says it: "From 0 to 20", "At least 0", "At most 20". Null without one. */
    private fun limits(field: FormField.Number): String? {
        val min = field.min?.let(FormChecks::numberText)
        val max = field.max?.let(FormChecks::numberText)
        return when {
            min != null && max != null -> "From $min to $max"
            min != null -> "At least $min"
            max != null -> "At most $max"
            else -> null
        }
    }

    /** How a day or a time is written, null for the others. */
    private fun example(field: FormField): String? = when (field) {
        is FormField.Date -> "2026-12-25"
        is FormField.Time -> "07:30"
        else -> null
    }

    /** What an option's row says of [value], which was set before the plugin asked for [field] and isn't one it can read. */
    internal fun unused(field: FormField, value: String): String = "“$value” isn't used: it must be ${words(field)}"

    /** An app as `plugin set` finds it: a [name] it goes by, and its package [pkg]. */
    internal data class AppName(val name: String, val pkg: String)

    /** What `plugin set` makes of a value: the text to store, or why it can't be. */
    internal sealed interface Typed {
        data class Ok(val value: String) : Typed
        data class No(val why: String) : Typed
    }

    /**
     * [text], typed after `plugin set <plugin> [name]`, for [field] on [today]. `7:30` is `07:30`. An app goes by its name or
     * its package, which is what is stored: a package that isn't in [apps] is taken, as the app may come later.
     */
    internal fun typed(name: String, field: FormField, text: String, today: LocalDate, apps: () -> List<AppName>): Typed {
        val given = text.trim().let { if (field is FormField.Time) ScriptScheduler.normalizeTime(it) ?: it else it }
        if (FormChecks.error(field, given, today) != null) {
            return Typed.No("$name must be ${words(field)}" + example(field)?.let { "\nWrite it as $it" }.orEmpty())
        }
        if (field !is FormField.App || given.isEmpty()) return Typed.Ok(clean(field, given))
        val all = apps()
        if (all.any { it.pkg == given }) return Typed.Ok(given)
        val named = all.filter { it.name.equals(given, ignoreCase = true) }.map { it.pkg }.distinct()
        return when {
            named.size == 1 -> Typed.Ok(named.single())
            named.size > 1 -> Typed.No("${named.size} apps are called $given\nName one by its package: ${named.joinToString()}")
            PACKAGE.matches(given) -> Typed.Ok(given)
            else -> Typed.No("No app is called $given")
        }
    }

    private val PACKAGE = Regex("""[A-Za-z]\w*(\.[A-Za-z]\w*)+""")
}
