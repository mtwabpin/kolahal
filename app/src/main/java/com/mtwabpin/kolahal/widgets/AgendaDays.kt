// LAST_UPDATED: [2026-12-10 Thu 17:02]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

/**
 * Days: the Agenda card's choice, on its settings page, of how many days it shows from today
 * ([PlacedWidget.days]): 1, 3, 7 or 14, 14 by default. It is kept with the card, in its stored line
 * and in a backup's entry, so each Agenda card has its own.
 * - The stored line and a backup hold it only when it is not the default.
 * - `widgets.agenda-days` held it for every Agenda card until 0.5.35. A value saved under that name
 *   ([OLD_KEY]) goes onto the Agenda cards that have no days of their own ([carried]), once; the name
 *   is dropped after. A value on this phone goes onto its cards; one in an imported backup onto that
 *   backup's cards only.
 */
object AgendaDays {
    /** The choices, in the order the settings page shows them. */
    val CHOICES = listOf(1, 3, 7, 14)

    /** The days an Agenda card shows when none were chosen: two weeks. */
    const val DEFAULT = 14

    /** Its key in a backup's entry, there only when not [DEFAULT]. */
    const val BACKUP = "days"

    /** The setting that held the days for every Agenda card until 0.5.35. */
    const val OLD_KEY = "widgets.agenda-days"

    /** That setting's old value that looked as far ahead as the card reads: 14 days. */
    private const val OLD_AUTO = "auto"

    /** Whether the settings page offers the choice: for the built-in Agenda card ([builtin]) only. */
    fun offered(builtin: String?): Boolean = builtin == WidgetSource.AGENDA

    /** The days the card [w] shows: its own, else [DEFAULT]. */
    fun of(w: PlacedWidget): Int = w.days ?: DEFAULT

    /** [days] as [PlacedWidget.days] keeps it: null for [DEFAULT] and for a number that is no choice. */
    fun kept(days: Int?): Int? = days?.takeIf { it in CHOICES && it != DEFAULT }

    /** The stored line's field for [days]: empty for the default. */
    fun write(days: Int?): String = kept(days)?.toString().orEmpty()

    /** The days a stored line's field or a backup's entry holds ([write]): null for none, the default or a number that is no choice. */
    fun read(raw: Any?): Int? = kept(
        when (raw) {
            is Number -> raw.toDouble().takeIf { it % 1.0 == 0.0 }?.toInt()
            else -> raw?.toString()?.trim()?.toIntOrNull()
        }
    )

    /** The days a saved `widgets.agenda-days` value means ([OLD_KEY]): `auto` is 14. Null for a value that is no choice. */
    fun old(raw: String?): Int? {
        val value = raw?.trim()?.lowercase() ?: return null
        return if (value == OLD_AUTO) DEFAULT else value.toIntOrNull()?.takeIf { it in CHOICES }
    }

    /**
     * [all] with the days of a saved `widgets.agenda-days` value ([old]) on each Agenda card that has
     * none of its own. Unchanged when there is no such value, or when it is the default.
     */
    fun carried(all: List<PlacedWidget>, old: String?): List<PlacedWidget> {
        val days = kept(old(old)) ?: return all
        return all.map {
            if (it.days == null && WidgetSource.builtinId(it.source) == WidgetSource.AGENDA) it.copy(days = days) else it
        }
    }
}
