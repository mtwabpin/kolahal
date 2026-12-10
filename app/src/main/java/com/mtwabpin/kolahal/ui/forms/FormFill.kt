// LAST_UPDATED: [2026-12-10 Thu 17:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.forms

import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.widgets.FormChecks
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A form's sheet as it is filled in ([FormSheet]), apart from drawing it. Pure, so the unit tests
 * check it. Each change gives a new one.
 * - [raw]: each field's raw value by name ([FormChecks]), as typed or picked.
 * - [touched]: the fields that were changed. A field's message ([FormChecks.error]) shows once it
 *   was changed, or once Save was asked for ([tried]). A text that is too long, or already in the
 *   list, says so at once ([soon]): there is no reason to wait.
 * - [said]: what the script's run said under a field ([FormRuns.Outcome.Refused]), by name. It goes
 *   when that field changes.
 * - [top]: what shows under the title: the run's message for no field, "Failed: …", or why
 *   nothing ran.
 * - [running]: Save was pressed and the run hasn't answered. The fields are locked.
 */
internal data class FormFill(
    val form: WidgetForm,
    val today: LocalDate,
    val raw: Map<String, String?>,
    val touched: Set<String> = emptySet(),
    val tried: Boolean = false,
    val said: Map<String, String> = emptyMap(),
    val top: String? = null,
    val running: Boolean = false,
) {
    /** [name] set to [value] (null or blank: empty). What the run said under it goes. */
    fun set(name: String, value: String?): FormFill =
        copy(raw = raw + (name to value), touched = touched + name, said = said - name)

    /** The message under [field], or null: its check's once it shows, else what the run said. */
    fun message(field: FormField): String? {
        val value = raw[field.name]
        val check = FormChecks.error(field, value, today)
        if (check != null && (field.name in touched || tried || soon(field, value))) return check
        return said[field.name]
    }

    /** The values the script gets ([FormChecks.values]), or null while a field isn't right. */
    val values: Map<String, Any>? get() = FormChecks.values(form, raw, today)

    /** Save is on: every field is right and no run is waiting. */
    val canSave: Boolean get() = !running && values != null

    /** Save was asked for while a field isn't right (Enter on the last field): every field says what is wrong. */
    fun tried(): FormFill = copy(tried = true)

    /** Save was pressed: the run starts, and the fields are locked. The message under the title goes. */
    fun saving(): FormFill = copy(tried = true, running = true, top = null)

    /**
     * After the run's [outcome]: null when the sheet closes (it ran, or goes on past the wait), else
     * the sheet with the run's message, the values kept and Save on again. A message for a field
     * the form doesn't have shows under the title.
     */
    fun answered(outcome: FormRuns.Outcome): FormFill? = when (outcome) {
        FormRuns.Outcome.Done, is FormRuns.Outcome.Late -> null
        is FormRuns.Outcome.Refused -> {
            val field = outcome.field?.takeIf { name -> form.fields.any { it.name == name } }
            if (field != null) copy(running = false, said = said + (field to outcome.message), top = null)
            else copy(running = false, top = outcome.message)
        }

        is FormRuns.Outcome.Failed -> copy(running = false, top = "$FAILED ${outcome.line}")
        is FormRuns.Outcome.NotRun -> copy(running = false, top = outcome.message)
    }

    companion object {
        /** What a failed run says under the title, before the error's first line. */
        const val FAILED = "Failed:"

        /** The word on the button, and the title, when the form and the action name none. */
        const val SAVE = "Save"

        /** A form as its sheet opens: each field with what it starts with ([FormChecks.initial]). */
        fun start(form: WidgetForm, today: LocalDate): FormFill =
            FormFill(form, today, FormChecks.initial(form, today))

        /** The sheet's title: the form's, else the action's label, else "Save". */
        fun title(request: FormRequest): String =
            request.form.title?.takeIf { it.isNotBlank() } ?: request.label?.takeIf { it.isNotBlank() } ?: SAVE

        /** The word on the sheet's button: the form's, else "Save". */
        fun button(form: WidgetForm): String = form.button?.takeIf { it.isNotBlank() } ?: SAVE

        /**
         * Whether [field]'s message shows as soon as [raw] is typed: a text over its length, or one
         * that matches an entry of `notIn` without capitals and extra spaces ("Already in the list").
         */
        fun soon(field: FormField, raw: String?): Boolean {
            if (field !is FormField.Text || raw.isNullOrBlank()) return false
            return raw.trim().length > field.max || field.notIn.any { same(it, raw) }
        }

        /** Whether [a] and [b] are the same words, without capitals and extra spaces. */
        fun same(a: String, b: String): Boolean = plain(a) == plain(b)

        private fun plain(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

        /** The fields that take the keyboard: text and number. The first gets the focus, and Enter on the last saves. */
        fun typed(form: WidgetForm): List<FormField> =
            form.fields.filter { it is FormField.Text || it is FormField.Number }

        /** What an optional field's label ends with when it has no default. */
        const val OPTIONAL = " (optional)"

        /** A text default in a label is cut to this many characters, the last of them "…". */
        const val DEFAULT_LENGTH = 16

        /**
         * [field]'s label as the sheet shows it: its label, else its name, then its [suffix]. A
         * picker's dialog has the plain label.
         */
        fun label(
            field: FormField,
            today: LocalDate,
            clock24: Boolean,
            locale: Locale = Locale.getDefault(),
            appName: (String) -> String? = { null },
        ): String = (field.label ?: field.name) + suffix(field, today, clock24, locale, appName)

        /**
         * What [field]'s label ends with: " (default: 30 days)" for an optional field with a default
         * ([shownDefault]), " (optional)" ([OPTIONAL]) for one without, and nothing for a needed field
         * or a switch, which is never empty.
         */
        fun suffix(
            field: FormField,
            today: LocalDate,
            clock24: Boolean,
            locale: Locale = Locale.getDefault(),
            appName: (String) -> String? = { null },
        ): String {
            if (!field.optional || field is FormField.Switch) return ""
            val shown = shownDefault(field, today, clock24, locale, appName) ?: return OPTIONAL
            return " (default: $shown)"
        }

        /**
         * [field]'s default as the field would show it, or null when it has none: a number with its
         * unit ("30 days"), a day as its chip says it (Today, Yesterday, "2 Dec"), a time in the
         * clock's form, a choice by its label, an app by its name ([appName], else its package), a
         * text as it is, cut at [DEFAULT_LENGTH].
         */
        fun shownDefault(
            field: FormField,
            today: LocalDate,
            clock24: Boolean,
            locale: Locale = Locale.getDefault(),
            appName: (String) -> String? = { null },
        ): String? {
            val raw = FormChecks.defaultOf(field, today)?.trim() ?: return null
            return when (field) {
                is FormField.Text -> cut(raw, DEFAULT_LENGTH)
                is FormField.Number -> field.unit?.let { "$raw $it" } ?: raw
                is FormField.Date -> FormDays.day(raw, today)?.let { day ->
                    when (day) {
                        today -> FormDays.TODAY
                        today.minusDays(1) -> FormDays.YESTERDAY
                        else -> FormDays.short(day, today, locale)
                    }
                } ?: raw

                is FormField.Time -> FormTimes.shown(raw, clock24, locale) ?: raw
                is FormField.Choice -> field.choices.firstOrNull { it.value == raw }?.label ?: raw
                is FormField.App -> appName(raw) ?: raw
                is FormField.Switch -> null
            }
        }

        /** [text] up to [max] characters as they are counted: a longer one ends with "…" at [max]. */
        private fun cut(text: String, max: Int): String {
            if (text.codePointCount(0, text.length) <= max) return text
            return text.substring(0, text.offsetByCodePoints(0, max - 1)).trimEnd() + "…"
        }

        /** Shows a counter under a text field from this many characters before its limit. */
        const val COUNT_FROM = 10

        /** The counter under a text field ("72/80") once [length] is near [max], else null. */
        fun counter(length: Int, max: Int): String? =
            if (max - length <= COUNT_FROM) "$length/$max" else null
    }
}

/** The days of a date field ([FormField.Date]): its chips, its limits, and the calendar's. Pure. */
internal object FormDays {
    const val TODAY = "Today"
    const val YESTERDAY = "Yesterday"
    const val PICK = "Pick a day…"

    /** [text] as a day: "today" is [today], else "2026-12-05". Null when it is neither. */
    fun day(text: String?, today: LocalDate): LocalDate? = when {
        text.isNullOrBlank() -> null
        text.trim().equals("today", ignoreCase = true) -> today
        else -> runCatching { LocalDate.parse(text.trim()) }.getOrNull()
    }

    /** Whether [day] is within [field]'s `min` and `max`. */
    fun inside(day: LocalDate, field: FormField.Date, today: LocalDate): Boolean {
        val min = day(field.min, today)
        val max = day(field.max, today)
        return (min == null || !day.isBefore(min)) && (max == null || !day.isAfter(max))
    }

    /** The chips before Pick a day…: Today and Yesterday, each where the field's limits allow it. */
    fun chips(field: FormField.Date, today: LocalDate): List<Pair<String, LocalDate>> =
        listOf(TODAY to today, YESTERDAY to today.minusDays(1)).filter { inside(it.second, field, today) }

    /** The day [raw] holds when no chip ([chips]) is that day: it shows on Pick a day…'s chip. */
    fun picked(field: FormField.Date, raw: String?, today: LocalDate): LocalDate? {
        val day = day(raw, today) ?: return null
        return day.takeIf { d -> chips(field, today).none { it.second == d } }
    }

    /** [day] short: "2 Dec", with the year when it isn't [today]'s ("2 Dec 2025"). */
    fun short(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", locale).format(day)

    /** [day] as the calendar counts it: its start, in UTC milliseconds. */
    fun millis(day: LocalDate): Long = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** The day the calendar's [millis] (UTC) is. */
    fun of(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

    /** The years the calendar offers: from the field's `min` to its `max`, within 1900 to 2100. */
    fun years(field: FormField.Date, today: LocalDate): IntRange {
        val from = (day(field.min, today)?.year ?: FIRST_YEAR).coerceIn(FIRST_YEAR, LAST_YEAR)
        val to = (day(field.max, today)?.year ?: LAST_YEAR).coerceIn(FIRST_YEAR, LAST_YEAR)
        return if (from <= to) from..to else FIRST_YEAR..LAST_YEAR
    }

    /** The calendar's own years: Material's date picker offers these. */
    private const val FIRST_YEAR = 1900
    private const val LAST_YEAR = 2100
}

/** The times of a time field ([FormField.Time]): raw "07:30", shown as the clock setting says. Pure. */
internal object FormTimes {
    const val PICK = "Pick a time…"

    /** [raw] as a time of day, or null. */
    fun time(raw: String?): LocalTime? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it.trim()) }.getOrNull() }

    /** The raw form of [hour]:[minute]: "07:30". */
    fun raw(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

    /** [raw] as the clock shows times: "07:30", or "7:30 AM" without [clock24]. Null when it isn't a time. */
    fun shown(raw: String?, clock24: Boolean, locale: Locale = Locale.getDefault()): String? =
        time(raw)?.let { TimeFormats.clockFormat(clock24, locale).format(it) }
}
