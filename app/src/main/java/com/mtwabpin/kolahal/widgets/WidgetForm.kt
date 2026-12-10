// LAST_UPDATED: [2026-12-10 Thu 16:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A form on an action ([WidgetTap.form]): the values a script needs before it runs. A tap on the action
 * opens a sheet that Kolahal draws ([com.mtwabpin.kolahal.ui.forms.FormSheet]) with these [fields]. On
 * Save the script runs with the action's `args`, as a tap without a form does, and `event.values`: the
 * values by field name ([FormChecks.values]). The script never draws the form, so every form looks the
 * same.
 * - [title]: the sheet's title, up to [MAX_TITLE] characters. Without one, the action's label, else "Save".
 * - [button]: the word on the button that saves, up to [MAX_BUTTON] characters. Without one, "Save".
 * - [fields]: none to [MAX_FIELDS]. With none, the form is a confirmation: its title and its button
 *   ("Remove Haircut?", Remove). A form whose only field is a [FormField.Choice] has no button: picking
 *   a choice saves it.
 */
data class WidgetForm(
    val title: String? = null,
    val button: String? = null,
    val fields: List<FormField> = emptyList(),
) {
    /** A form whose only field is a choice: picking one saves it, so the sheet has no button. */
    val savesOnPick: Boolean get() = fields.size == 1 && fields[0] is FormField.Choice

    companion object {
        const val MAX_TITLE = 40
        const val MAX_BUTTON = 16
        const val MAX_FIELDS = 6
    }
}

/**
 * One field of a [WidgetForm]. Every field has a [name] (letters, digits and `_`, up to [MAX_NAME]
 * characters, unique in its form), a [label] (up to [MAX_LABEL]; without one, the name) and [optional]
 * (fields are needed unless it says so). Each kind's [value] is what the field starts with. An optional
 * field, but a switch, may have a `default`: what the script gets when the field is left empty
 * ([FormChecks.defaultOf]). The field starts empty all the same, and its label says the default.
 *
 * What the sheet keeps for a field while you fill it in is text, its raw form ([FormChecks]): the text
 * typed, "78.4", "2026-12-05", "07:30", a choice's value, "true" or "false", a package name.
 */
sealed interface FormField {
    val name: String
    val label: String?
    val optional: Boolean

    /**
     * One line of text, the keyboard up. The script gets the text without the spaces around it.
     * [max] is up to [MAX_TEXT] characters. [hint] (up to [MAX_HINT]) shows in the empty field.
     * [notIn]: texts the value must not match, compared without capitals and extra spaces
     * ("Already in the list"), up to [MAX_NOT_IN] of them.
     */
    data class Text(
        override val name: String,
        override val label: String? = null,
        val value: String? = null,
        val hint: String? = null,
        val max: Int = DEFAULT_TEXT,
        val notIn: List<String> = emptyList(),
        override val optional: Boolean = false,
        val default: String? = null,
    ) : FormField

    /**
     * A number, the number keyboard up, [unit] (up to [MAX_UNIT] characters) after the field. [decimals]
     * is how many digits may follow the point, 0 to 6; with 0 the script gets a whole number.
     */
    data class Number(
        override val name: String,
        override val label: String? = null,
        val value: Double? = null,
        val min: Double? = null,
        val max: Double? = null,
        val decimals: Int = 0,
        val unit: String? = null,
        override val optional: Boolean = false,
        val default: Double? = null,
    ) : FormField

    /**
     * A day: Today and Yesterday as chips, and Pick a day… for the calendar. The script gets "2026-12-05".
     * [value], [min] and [max] are "YYYY-MM-DD" or "today", which is the phone's day when the sheet opens.
     */
    data class Date(
        override val name: String,
        override val label: String? = null,
        val value: String? = null,
        val min: String? = null,
        val max: String? = null,
        override val optional: Boolean = false,
        val default: String? = null,
    ) : FormField

    /** A time of day, from the time picker in the clock's 12 or 24-hour form. The script gets "07:30". */
    data class Time(
        override val name: String,
        override val label: String? = null,
        val value: String? = null,
        override val optional: Boolean = false,
        val default: String? = null,
    ) : FormField

    /** One of [choices], 1 to [MAX_CHOICES], as chips. The script gets the picked choice's [Option.value]. */
    data class Choice(
        override val name: String,
        override val label: String? = null,
        val choices: List<Option>,
        val value: String? = null,
        override val optional: Boolean = false,
        val default: String? = null,
    ) : FormField {
        /** A choice: the [value] the script gets, the [label] on its chip (up to [MAX_LABEL]), an [icon] name. */
        data class Option(val value: String, val label: String = value, val icon: String? = null)
    }

    /** On or off. The script gets true or false. A switch is never empty, so it is never needed. */
    data class Switch(
        override val name: String,
        override val label: String? = null,
        val value: Boolean = false,
    ) : FormField {
        override val optional: Boolean get() = true
    }

    /**
     * An app, picked from the apps the app list shows. The script gets its package name. It needs no
     * access switch: the user picked the one app, as Android's contact picker hands one contact over.
     */
    data class App(
        override val name: String,
        override val label: String? = null,
        val value: String? = null,
        override val optional: Boolean = false,
        val default: String? = null,
    ) : FormField

    companion object {
        const val MAX_NAME = 24
        const val MAX_LABEL = 24
        const val MAX_HINT = 60
        const val DEFAULT_TEXT = 80
        const val MAX_TEXT = 200
        const val MAX_NOT_IN = 200
        const val MAX_UNIT = 8
        const val MAX_DECIMALS = 6
        const val MAX_CHOICES = 12

        /** A field's [name]: what `event.values` calls it. */
        val NAME = Regex("[A-Za-z_][A-Za-z0-9_]{0,23}")

        /** The kind words a script writes (`kind = "date"`), each with its class. */
        val KINDS = listOf("text", "number", "date", "time", "choice", "switch", "app")
    }
}

/**
 * The card's button ([WidgetBase.button]): one icon button at the end of a card's title row, for the
 * card's main input (Add a thing). [icon] is an icon name or an emoji. Its [tap] runs args, with or
 * without a form; its label is what a screen reader says and is needed.
 */
data class WidgetButton(val icon: String, val tap: WidgetTap)

/**
 * The checks a form's fields get as they are filled in, before anything runs, and the values a script
 * gets. Pure: no Android, so unit tests check it, and the sheet and the parser share it. Each kind's
 * raw form is as [FormField] says.
 *
 * Messages are short and conventional, without a full stop: "Required", "At most 80 characters",
 * "Already in the list", "Not a number", "Whole numbers only", "At most 1 decimal", "Too large", "From 1 to 3650",
 * "At least 1", "At most 3650", "Not a valid date", "Not before 2 Nov 2026", "Not after today",
 * "Not a valid time", "Not one of the choices".
 */
object FormChecks {
    const val REQUIRED = "Required"
    const val IN_THE_LIST = "Already in the list"
    const val NOT_A_NUMBER = "Not a number"
    const val WHOLE_ONLY = "Whole numbers only"
    const val TOO_LARGE = "Too large"
    const val NOT_A_DATE = "Not a valid date"
    const val NOT_A_TIME = "Not a valid time"
    const val NOT_A_CHOICE = "Not one of the choices"

    /** The word a day's [FormField.Date.value], [FormField.Date.min] or [FormField.Date.max] may be: the day the sheet opens. */
    const val TODAY = "today"

    /** A day in a message, as the app writes days: "2 Nov 2026". */
    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val ISO_DAY = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val TIME = Regex("([01]\\d|2[0-3]):[0-5]\\d")

    /** A number as it is typed: digits, with "." or "," as the decimal point, and a sign. */
    private val NUMBER = Regex("[+-]?(\\d+([.,]\\d*)?|[.,]\\d+)")
    private val SPACES = Regex("\\s+")

    /** The whole numbers a script can get: a Long's range. */
    private val LONG_RANGE = BigDecimal.valueOf(Long.MIN_VALUE)..BigDecimal.valueOf(Long.MAX_VALUE)

    /** What each field starts with, raw, by name: its value, "today" made [today]'s day, a switch "true" or "false". */
    fun initial(form: WidgetForm, today: LocalDate): Map<String, String?> =
        form.fields.associate { it.name to start(it, today) }

    /**
     * [field]'s `default`, raw as [initial] gives a value ("today" made [today]'s day), or null when it
     * has none. A switch has none: it is never empty.
     */
    fun defaultOf(field: FormField, today: LocalDate): String? = when (field) {
        is FormField.Text -> field.default
        is FormField.Number -> field.default?.let(::numberText)
        is FormField.Date -> field.default?.let { day(it, today)?.toString() ?: it }
        is FormField.Time -> field.default
        is FormField.Choice -> field.default
        is FormField.Switch -> null
        is FormField.App -> field.default
    }?.takeIf { it.isNotBlank() }

    /**
     * What an empty [field] counts as in [values]: its default ([defaultOf]) when that passes the
     * field's checks on [today] (a day against "today" is only known then), else empty.
     */
    private fun fallback(field: FormField, today: LocalDate): String =
        defaultOf(field, today)?.trim()?.takeIf { error(field, it, today) == null }.orEmpty()

    private fun start(field: FormField, today: LocalDate): String? = when (field) {
        is FormField.Text -> field.value
        is FormField.Number -> field.value?.let(::numberText)
        is FormField.Date -> field.value?.let { day(it, today)?.toString() ?: it }
        is FormField.Time -> field.value
        is FormField.Choice -> field.value
        is FormField.Switch -> field.value.toString()
        is FormField.App -> field.value
    }

    /** The message under [field] for its raw value [raw] (null or blank: empty), or null when it is fine. */
    fun error(field: FormField, raw: String?, today: LocalDate): String? {
        val given = raw?.trim().orEmpty()
        if (given.isEmpty()) return if (field.optional) null else REQUIRED
        return when (field) {
            is FormField.Text -> textError(field, given)
            is FormField.Number -> numberError(field, given)
            is FormField.Date -> dateError(field, given, today)
            is FormField.Time -> if (TIME.matches(given)) null else NOT_A_TIME
            is FormField.Choice -> if (field.choices.any { it.value == given }) null else NOT_A_CHOICE
            is FormField.Switch -> if (given == "true" || given == "false") null else NOT_A_CHOICE
            is FormField.App -> null
        }
    }

    /** Its length in characters as they are counted, then [FormField.Text.notIn], compared without capitals and extra spaces. */
    private fun textError(field: FormField.Text, given: String): String? {
        if (given.codePointCount(0, given.length) > field.max) return "At most ${field.max} characters"
        val key = compared(given)
        return if (field.notIn.any { compared(it) == key }) IN_THE_LIST else null
    }

    /** [text] as [FormField.Text.notIn] compares it: trimmed, each run of spaces one space, in small letters. */
    internal fun compared(text: String): String = text.trim().replace(SPACES, " ").lowercase(Locale.ROOT)

    private fun numberError(field: FormField.Number, given: String): String? {
        val n = number(given) ?: return NOT_A_NUMBER
        val places = n.stripTrailingZeros().scale().coerceAtLeast(0)
        if (places > field.decimals) {
            return if (field.decimals == 0) WHOLE_ONLY
            else "At most ${field.decimals} ${if (field.decimals == 1) "decimal" else "decimals"}"
        }
        val v = n.toDouble()
        val min = field.min
        val max = field.max
        val outside = (min != null && v < min) || (max != null && v > max)
        return when {
            // The script gets a whole number as a Long and a decimal one as a Double ([values]): one
            // that doesn't fit would reach it as another number, or as nil.
            !outside -> if (if (field.decimals == 0) n in LONG_RANGE else v.isFinite()) null else TOO_LARGE
            min != null && max != null -> "From ${numberText(min)} to ${numberText(max)}"
            min != null -> "At least ${numberText(min)}"
            else -> "At most ${numberText(max!!)}"
        }
    }

    /** [given] as a number, with "." or "," as its decimal point. Null when it isn't one. */
    private fun number(given: String): BigDecimal? {
        if (!NUMBER.matches(given)) return null
        return runCatching { BigDecimal(given.replace(',', '.')) }.getOrNull()
    }

    /** A number as a message and a field show it: "3650", "78.4", never "3650.0" or "1E+3". */
    internal fun numberText(d: Double): String =
        if (d.isFinite()) BigDecimal.valueOf(d).stripTrailingZeros().toPlainString() else d.toString()

    private fun dateError(field: FormField.Date, given: String, today: LocalDate): String? {
        val d = parseDay(given) ?: return NOT_A_DATE
        field.min?.let { day(it, today) }?.let { if (d < it) return "Not before ${said(it, today)}" }
        field.max?.let { day(it, today) }?.let { if (d > it) return "Not after ${said(it, today)}" }
        return null
    }

    /** "today" as [today], or a day written as "2026-12-05". Null for anything else. */
    internal fun day(text: String, today: LocalDate): LocalDate? =
        if (text.trim().equals(TODAY, ignoreCase = true)) today else parseDay(text.trim())

    /** A day written as "2026-12-05", a real one. Null for anything else. */
    private fun parseDay(text: String): LocalDate? =
        if (ISO_DAY.matches(text)) runCatching { LocalDate.parse(text) }.getOrNull() else null

    /** [d] in a message: "today" when it is [today], else "2 Nov 2026". */
    private fun said(d: LocalDate, today: LocalDate): String = if (d == today) TODAY else DAY.format(d)

    /**
     * The values the script gets, by field name, when every field passes [error], else null: a text
     * trimmed, a number as a Long with no decimals else a Double, a day or a time as text, a choice's
     * value, a switch as a Boolean, an app's package. An optional field left empty gets its default
     * ([fallback]) as if it were filled in with it, else it is left out. A number field's
     * [FormField.Number.decimals] says which: with 0 a Long, else a Double.
     */
    fun values(form: WidgetForm, raw: Map<String, String?>, today: LocalDate): Map<String, Any>? {
        val out = LinkedHashMap<String, Any>()
        for (field in form.fields) {
            val given = raw[field.name]
            if (error(field, given, today) != null) return null
            val text = given?.trim().orEmpty().ifEmpty { fallback(field, today) }
            if (field is FormField.Switch) {
                out[field.name] = text == "true"
                continue
            }
            if (text.isEmpty()) continue
            out[field.name] = when (field) {
                is FormField.Number -> number(text)!!.let { if (field.decimals == 0) it.toLong() else it.toDouble() }
                is FormField.Date -> parseDay(text)!!.toString()
                else -> text
            }
        }
        return out
    }
}
