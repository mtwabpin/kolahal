// LAST_UPDATED: [2026-12-22 Tue 14:39]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import com.mtwabpin.kolahal.commands.Calc
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.Json
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The values that shaders' parameters can follow ([ShaderParams.follow]): Kolahal's own, and those that
 * scripts give with `shader.give(name, value)` under their `@gives` line. A value has one owner, and any
 * number of parameters can follow it.
 * - Kolahal's are one word (`battery`); a script's has the script's name first (`weather.rain`).
 * - Kolahal's values from the phone's use ([UsageValues]: `unlocks`, `screen.usual`, `away`) are worked out by
 *   [UsageWatch] and kept with the scripts' in [given], so they reach the live wallpaper the same way. Their
 *   first words are kept from scripts: a script's value under one is dropped ([give], [scripts]), whether or not it is a command. As
 *   they were last worked out, they are kept with the scripts' values too ([keepUse]), so a parameter that
 *   follows one starts there at the next start, rather than at its slider.
 * - [TODOS], how many to-dos are open, is counted, handed over and kept in the same way.
 * - A value is a number, or a word. Kolahal's numbers are in their own units: `battery` from 0 to 100 ([unit]).
 * - A script's values go when it is switched off, changed from outside or deleted. They stay over a restart.
 */
object ShaderValues {
    /** Kolahal's own values, and what they are called. */
    val BUILT_IN: Map<String, String> = linkedMapOf(
        "battery" to "Battery",
        "charging" to "Charging",
        "day" to "Time of day",
        "night" to "Night",
    )

    /** How many to-dos are open. A parameter takes the count itself, in its range ([ShaderParams.followed]). */
    const val TODOS = "todos"

    /** The names whose scripts give nothing: their values would pass for Kolahal's. */
    val KEPT: Set<String> = UsageValues.GROUPS + TODOS

    /** A value's name, after the script's. */
    val NAME = Regex("[a-z][a-z0-9_-]{0,19}")

    /** A value that is a word: one that a parameter can have. */
    private val WORD = Regex("[A-Za-z][A-Za-z0-9-]{0,19}")

    /** The most values a script can give. */
    const val MAX = 8

    /** The phone, for Kolahal's own values. */
    data class Phone(val battery: Float, val charging: Boolean, val time: LocalTime)

    /** A value to follow: its [id], what it is called, and what it is now (null: nothing yet). */
    data class Source(val id: String, val label: String, val value: String?)

    private val _given = MutableStateFlow<Map<String, String>>(emptyMap())

    /** What scripts gave, by id, and Kolahal's values from the phone's use ([UsageValues]) and [TODOS] while a shader follows them. */
    val given: StateFlow<Map<String, String>> = _given.asStateFlow()

    /** What scripts gave, as [load] read it, and Kolahal's values from the phone's use and [TODOS], as [UsageWatch] worked them out. */
    private var fromScripts: Map<String, String> = emptyMap()
    private var fromUse: Map<String, String> = emptyMap()

    /** [UsageWatch] worked out the phone's use in this process: what was kept from before is old. */
    private var useSet = false

    /** Where the values from the phone's use are kept among the scripts' ([keepUse]): no script has this name. */
    internal const val USE = "@use"

    fun id(script: String, name: String) = "$script.$name"

    /** Whether [id] is Kolahal's own value: one of [BUILT_IN], [TODOS], or one from the phone's use ([UsageValues]). */
    fun own(id: String): Boolean = id in BUILT_IN || id == TODOS || UsageValues.has(id)

    /** What the value [id] is called. */
    fun label(id: String): String = BUILT_IN[id] ?: UsageValues.label(id) ?: "Open to-dos".takeIf { id == TODOS } ?: id.replace(".", " · ")

    /**
     * The value [id] as people read it: a battery in percent, charging as yes or no, unlocks and open to-dos as a whole number,
     * screen time and time away in whole minutes, other numbers with two decimals at most.
     */
    fun shown(id: String, value: String): String {
        val n = value.toFloatOrNull() ?: return value
        return when (id) {
            "battery" -> "${n.roundToInt()}%"
            "charging" -> if (n > 0.5f) "yes" else "no"
            UsageValues.UNLOCKS, TODOS -> "${n.roundToInt()}"
            UsageValues.SCREEN, UsageValues.AWAY -> "${n.roundToInt()} min"
            else -> String.format(Locale.ROOT, "%.2f", n).trimEnd('0').trimEnd('.')
        }
    }

    /**
     * Reads what scripts gave: at start, off the main thread ([Shaders.load]), and when one may have given
     * something ([LogRepository.statusVersion]). Main process. One read at a time, so the last to finish is
     * the last to read. Until [UsageWatch] works out the phone's use, it reads that too, as it was kept ([keepUse]).
     */
    @Synchronized
    fun load(context: Context) {
        val all = KvStore(context, Stores.SHADER_VALUES).all()
        fromScripts = scripts(all)
        if (!useSet) fromUse = read(all[USE])
        _given.value = fromScripts + fromUse
    }

    /** What scripts gave, by id, of [all] that the store keeps ([load]). */
    internal fun scripts(all: Map<String, String>): Map<String, String> =
        // A script named `unlocks`, `screen` or `todos` (one can be restored from a backup, and the last two are no
        // commands): its values would pass for Kolahal's.
        all.filterKeys { it !in KEPT && it != USE }
            .flatMap { (script, raw) -> read(raw).map { (name, value) -> id(script, name) to value } }.toMap()

    /**
     * Kolahal's values from the phone's use, and [TODOS], are [values] now ([UsageWatch]); those that aren't there have none. True
     * when that changed something, and only then is [given] another, so the live wallpaper's state is written again.
     */
    @Synchronized
    fun setUse(values: Map<String, String>): Boolean {
        useSet = true
        if (values == fromUse) return false
        fromUse = values
        _given.value = fromScripts + fromUse
        return true
    }

    /** The values that [setUse] took last, or that were kept from before. */
    @Synchronized
    fun use(): Map<String, String> = fromUse

    /** Keeps [values], as [setUse] took them, for the next start ([load]). Not on the main thread. */
    fun keepUse(context: Context, values: Map<String, String>) = write(KvStore(context, Stores.SHADER_VALUES), USE, values)

    /** What home handed over, in the live wallpaper's process. */
    fun restore(given: Map<String, String>) {
        _given.value = given
    }

    /** The value [id] as it is now, or null when there is none. */
    fun of(id: String, given: Map<String, String>, phone: Phone): String? =
        if (id in BUILT_IN) builtIn(id, phone)?.toString() else given[id]

    private fun builtIn(id: String, phone: Phone): Float? = when (id) {
        "battery" -> (phone.battery.coerceIn(0f, 1f) * 100).roundToInt().toFloat()
        "charging" -> if (phone.charging) 1f else 0f
        "day" -> phone.time.toSecondOfDay() / 3_600f
        "night" -> night(phone.time.toSecondOfDay() / 3_600f)
        else -> null
    }

    /** The number [value] of [id] from 0 to 1, as a parameter without a formula takes it; a word as it is. */
    fun unit(id: String, value: String): String {
        val most = MOST[id] ?: return value
        return value.toFloatOrNull()?.let { (it / most).toString() } ?: value
    }

    /** The most that Kolahal's own values are, where it isn't 1. */
    private val MOST = mapOf(
        "battery" to 100f, "day" to 24f,
        UsageValues.UNLOCKS to 100f, UsageValues.SCREEN to 480f, UsageValues.AWAY to 240f,
        "${UsageValues.UNLOCKS}.usual" to UsageValues.MOST_USUAL, "${UsageValues.SCREEN}.usual" to UsageValues.MOST_USUAL,
    )

    /**
     * What [formula] makes of [value], the value [id]: `battery / 20`. The value is in it by its name, with or
     * without its script's, or as `value`; the rest is the calculator's ([Calc]). Null when it can't be worked out.
     */
    fun work(formula: String, id: String, value: String): Float? {
        val n = value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val number = "(" + BigDecimal(n).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + ")"
        var text = formula
        for (name in listOf(id, id.substringAfter('.'), "value")) {
            text = Regex("(?<![\\w.])" + Regex.escape(name) + "(?![\\w.])", RegexOption.IGNORE_CASE).replace(text, Regex.escapeReplacement(number))
        }
        // A division by zero is an error of the calculator's.
        return runCatching { Calc.eval(text) }.getOrNull()?.toFloat()?.takeIf { it.isFinite() }
    }

    /**
     * The value that [text] follows, and its formula if it has one: `battery`, `weather.rain`, `battery / 20`.
     * [known]: the ids there are, or null for any that could be one.
     */
    fun parse(text: String, known: Collection<String>? = null): Pair<String, String?>? {
        val words = ID.findAll(text.lowercase()).map { it.value }
        val id = words.firstOrNull { w -> if (known != null) w in known else own(w) || '.' in w } ?: return null
        return id to text.trim().takeIf { !it.equals(id, ignoreCase = true) }
    }

    private val ID = Regex("[a-z0-9_][a-z0-9_-]*\\.[a-z][a-z0-9_-]*|[a-z][a-z0-9_]*")

    /** 1 at night and 0 by day, with an hour and a half of dusk and dawn around 6 and 19. */
    private fun night(hour: Float): Float = when {
        hour < 5.25f || hour >= 19.75f -> 1f
        hour < 6.75f -> (6.75f - hour) / 1.5f
        hour < 18.25f -> 0f
        else -> (hour - 18.25f) / 1.5f
    }

    /**
     * What a script gave as [value], as it is kept: a number, or a word. `true` is 1 and
     * `false` 0. Null for nothing, which takes the value away. Anything else is an error.
     */
    fun clean(value: Any?): String? = when (value) {
        null -> null
        is Boolean -> if (value) "1" else "0"
        is Number -> {
            require(value.toDouble().isFinite()) { "shader.give: a value is a number or a word" }
            value.toFloat().toString()
        }

        is String -> value.trim().also {
            require(WORD.matches(it)) { "shader.give: a value is a number, or a word of letters, digits and '-', at most 20" }
        }

        else -> throw IllegalArgumentException("shader.give: a value is a number or a word")
    }

    /**
     * Keeps [script]'s value [name], and tells home. Null takes it away. True when that changed something. Any process.
     * A script named as one of [KEPT] (`screen` and `todos` are no commands, so a script can have their names) gives
     * nothing: its values would pass for Kolahal's.
     */
    fun give(context: Context, script: String, name: String, value: String?): Boolean {
        if (script in KEPT) return false
        val store = KvStore(context, Stores.SHADER_VALUES)
        val before = read(store.get(script))
        if (before[name] == value) return false
        write(store, script, if (value == null) before - name else before + (name to value))
        LogRepository.get(context).onStatusChanged()
        return true
    }

    /** Takes [script]'s values away, but those named in [keep]. */
    fun forget(context: Context, script: String, keep: Set<String> = emptySet()) {
        val store = KvStore(context, Stores.SHADER_VALUES)
        val before = read(store.get(script))
        val left = before.filterKeys { it in keep }
        if (left.size == before.size) return
        write(store, script, left)
        LogRepository.get(context).onStatusChanged()
    }

    private fun write(store: KvStore, script: String, values: Map<String, String>) =
        store.set(script, if (values.isEmpty()) null else Json.stringify(values))

    private fun read(raw: String?): Map<String, String> =
        (raw?.let { runCatching { Json.parse(it) }.getOrNull() } as? Map<*, *>)
            ?.entries?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap().orEmpty()
}
