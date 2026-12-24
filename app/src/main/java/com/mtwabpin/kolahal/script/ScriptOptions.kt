// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.widgets.WidgetRef

/**
 * The values you gave a script's `@option`s ([ScriptMeta.options]), stored by script name, apart
 * from its code. An update keeps them, and backups include them. An option reads as its
 * default if you never set it, or if you set it to a choice its code no longer offers, or to a text
 * that isn't the number, the day or the time the code asks for since ([OptionField]). What you set stays
 * stored all the same, and its row says that it isn't used ([unused]).
 *
 * A script can have several widgets on the page, and each further one can have values of its own.
 * - `widget` is the widget's id ([WidgetRef.id]). "" is the script itself: its first widget, and
 *   every run that is not for a widget.
 * - A further widget keeps only what you set for it, in a scope of its own (`option:weather#2`).
 *   Every other option follows the script's value.
 */
class ScriptOptions(private val context: Context) {
    private fun store(script: String, widget: String = "") = KvStore(context, scope(script, widget))

    /** What you set for the further widget [widget] only. Nothing for the script itself. */
    private fun forWidget(script: String, widget: String): Map<String, String> =
        if (widget.isEmpty()) emptyMap() else store(script, widget).all()

    /** The value of every declared option: the widget's, else the script's, else its default. */
    fun values(
        script: String,
        declared: List<ScriptMeta.Option>,
        widget: String = ""
    ): Map<String, String> =
        values(declared, store(script).all(), forWidget(script, widget))

    /** The declared options that you set: for the script itself, or with [widget] for that widget only. */
    fun changed(
        script: String,
        declared: List<ScriptMeta.Option>,
        widget: String = ""
    ): Set<String> =
        changed(declared, store(script, widget).all())

    /**
     * What you set, for the script or with [widget] for that widget only, that isn't used: it was set before the
     * code asked for a number, a day or a time, and is none, or it is out of the range the code has now. By name.
     */
    fun unused(
        script: String,
        declared: List<ScriptMeta.Option>,
        widget: String = ""
    ): Map<String, String> =
        unused(declared, store(script, widget).all())

    /** Sets [option] to [value], for the script or for its widget [widget]. Null resets it: to its default, or to the script's value. */
    fun set(script: String, option: String, value: String?, widget: String = "") =
        store(script, widget).set(option, value)

    /**
     * Forgets everything you set for the further widget [widget]: it is taken off the page, and its
     * id is never given again ([com.mtwabpin.kolahal.widgets.GivenIds]). The script's own values are
     * not a widget's: with "" this changes nothing.
     */
    fun clear(script: String, widget: String) {
        if (widget.isEmpty()) return
        val store = store(script, widget)
        store.setAll(store.all().mapValues { null })
    }

    companion object {
        /** The scope of the script's own values, or of what you set for its further widget [widget]. */
        fun scope(script: String, widget: String = "") =
            Stores.OPTION_PREFIX + WidgetRef(script, widget).key

        /**
         * What the scope of every further widget of [script] starts with: `option:weather#`. A
         * rename moves these scopes with the script's own, and a delete removes them.
         */
        fun furtherScopes(script: String) = Stores.OPTION_PREFIX + WidgetRef.further(script)

        /** Whether [value] can be [option]'s: any text, one of its choices when it has them, or what its field takes. */
        private fun takes(option: ScriptMeta.Option, value: String?): Boolean = when {
            value == null -> false
            option.field != null -> OptionField.accepts(option.field, value)
            else -> option.choices.isEmpty() || value in option.choices
        }

        /**
         * The value of every option in [declared]. [own] is what you set for the script, and
         * [forWidget] what you set for one widget. The widget's value wins, then the script's, then
         * the default. A value that is no longer one of the choices, or that the option's field doesn't
         * take, counts as not set.
         */
        internal fun values(
            declared: List<ScriptMeta.Option>,
            own: Map<String, String>,
            forWidget: Map<String, String> = emptyMap()
        ): Map<String, String> =
            declared.associate { o ->
                o.name to (listOf(
                    forWidget[o.name],
                    own[o.name]
                ).firstOrNull { takes(o, it) }?.let { if (o.field == null) it else OptionField.clean(o.field, it) } ?: o.default)
            }

        /** The options in [declared] that have a value of their own in [set]. */
        internal fun changed(
            declared: List<ScriptMeta.Option>,
            set: Map<String, String>
        ): Set<String> =
            declared.filter { takes(it, set[it.name]) }.mapTo(HashSet()) { it.name }

        /** The values in [set] that the fields of [declared] don't take, by name ([unused]). An empty one is left out. */
        internal fun unused(
            declared: List<ScriptMeta.Option>,
            set: Map<String, String>
        ): Map<String, String> = buildMap {
            for (o in declared) {
                val value = set[o.name]
                if (o.field != null && !value.isNullOrBlank() && !takes(o, value)) put(o.name, value)
            }
        }

        /**
         * The widgets whose runs read an option's value that was just set for [changed]. They are
         * the ones to run again, so that their cards show what the new value gives.
         * - [placed]: the script's widgets on the page.
         * - [own]: whether a further widget has a value of its own for that option.
         *
         * A value set for a further widget is read by that widget only. The script's own value
         * ([changed] is its first widget) is read by the first widget, and by each further widget
         * that has no value of its own and so follows the script.
         */
        internal fun readers(
            changed: WidgetRef,
            placed: List<WidgetRef>,
            own: (WidgetRef) -> Boolean
        ): List<WidgetRef> =
            if (changed.first) placed.filter { it.first || !own(it) } else placed.filter { it == changed }
    }
}
