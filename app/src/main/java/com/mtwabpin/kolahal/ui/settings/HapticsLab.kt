// LAST_UPDATED: [2026-12-10 Thu 01:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.annotation.SuppressLint
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants

/**
 * Lab's haptics test ([com.mtwabpin.kolahal.data.Lab.Feature.HAPTICS]): which kinds of touch feedback a phone plays.
 * Its rows ([USED], [OTHERS]), what the phone says it supports ([effects], [primitives]), and the report the page
 * copies ([report]). Pure: the page reads Android and gives the answers.
 */
// The constants are numbers copied in at build time, so a newer one is safe to name on an older Android.
@SuppressLint("InlinedApi")
internal object HapticsLab {
    /** A kind of touch feedback: its [name] in `HapticFeedbackConstants`, its [constant], the API level it came in ([since]) and, for one Kolahal uses, what for ([use]). */
    class Kind(val name: String, val constant: Int, val since: Int, val use: String? = null)

    /** What the user marks on a row after a tap. */
    enum class Mark(val label: String) { FELT("Felt"), FAINT("Faint"), NOTHING("Nothing") }

    /** A question to Android and its answer, as the page and the report show them. */
    class Answer(val name: String, val value: String)

    /** A group of [answers] under a [title]. */
    class Section(val title: String, val answers: List<Answer>)

    /** The kinds Kolahal plays ([com.mtwabpin.kolahal.Haptic], through `HapticFeedbackConstantsCompat`), in its order. */
    val USED = listOf(
        Kind("LONG_PRESS", HapticFeedbackConstants.LONG_PRESS, 3, "Long-press: a line's or a card's actions, Arrange widgets, editor menus"),
        Kind("DRAG_START", HapticFeedbackConstants.DRAG_START, 34, "Lift: a widget, a row by its handle"),
        Kind("GESTURE_END", HapticFeedbackConstants.GESTURE_END, 30, "Drop: a lifted widget or row let go"),
        Kind("GESTURE_THRESHOLD_ACTIVATE", HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE, 34, "Threshold: a swipe that will act, app selector's list and far side, a side page"),
        Kind("GESTURE_THRESHOLD_DEACTIVATE", HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE, 34, "Back under a threshold before letting go"),
        Kind("CONFIRM", HapticFeedbackConstants.CONFIRM, 30, "Done: a swipe's action, an app launched by holding still in the app selector"),
        Kind("SEGMENT_TICK", HapticFeedbackConstants.SEGMENT_TICK, 34, "Tick: app selector letters, grid steps, moving a row, a page turn"),
        Kind("SEGMENT_FREQUENT_TICK", HapticFeedbackConstants.SEGMENT_FREQUENT_TICK, 34, "Light tick: app selector apps, the clock's hours"),
        // KEYBOARD_PRESS (API 27) has the same value as KEYBOARD_TAP.
        Kind("KEYBOARD_TAP / KEYBOARD_PRESS", HapticFeedbackConstants.KEYBOARD_TAP, 8, "Key: the key bar's keys"),
    )

    /** The other platform kinds worth trying. NO_HAPTICS is a control: it should play nothing. */
    val OTHERS = listOf(
        Kind("CLOCK_TICK", HapticFeedbackConstants.CLOCK_TICK, 21),
        Kind("VIRTUAL_KEY", HapticFeedbackConstants.VIRTUAL_KEY, 5),
        Kind("TEXT_HANDLE_MOVE", HapticFeedbackConstants.TEXT_HANDLE_MOVE, 27),
        Kind("KEYBOARD_RELEASE", HapticFeedbackConstants.KEYBOARD_RELEASE, 27),
        Kind("CONTEXT_CLICK", HapticFeedbackConstants.CONTEXT_CLICK, 23),
        Kind("REJECT", HapticFeedbackConstants.REJECT, 30),
        Kind("GESTURE_START", HapticFeedbackConstants.GESTURE_START, 30),
        Kind("TOGGLE_ON", HapticFeedbackConstants.TOGGLE_ON, 34),
        Kind("TOGGLE_OFF", HapticFeedbackConstants.TOGGLE_OFF, 34),
        Kind("NO_HAPTICS", HapticFeedbackConstants.NO_HAPTICS, 34),
    )

    /** Every row, by its name. */
    val ALL = USED + OTHERS

    /** The API level of `Vibrator.areEffectsSupported` and `arePrimitivesSupported`. */
    const val QUERIES_SINCE = 30

    /** The effects asked about, with the API level each came in. */
    val EFFECTS = listOf(
        Triple("EFFECT_TICK", VibrationEffect.EFFECT_TICK, 29),
        Triple("EFFECT_CLICK", VibrationEffect.EFFECT_CLICK, 29),
        Triple("EFFECT_HEAVY_CLICK", VibrationEffect.EFFECT_HEAVY_CLICK, 29),
        Triple("EFFECT_DOUBLE_CLICK", VibrationEffect.EFFECT_DOUBLE_CLICK, 29),
    )

    /** The primitives asked about, with the API level each came in. */
    val PRIMITIVES = listOf(
        Triple("PRIMITIVE_TICK", VibrationEffect.Composition.PRIMITIVE_TICK, 30),
        Triple("PRIMITIVE_LOW_TICK", VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 31),
        Triple("PRIMITIVE_CLICK", VibrationEffect.Composition.PRIMITIVE_CLICK, 30),
        Triple("PRIMITIVE_THUD", VibrationEffect.Composition.PRIMITIVE_THUD, 31),
        Triple("PRIMITIVE_SPIN", VibrationEffect.Composition.PRIMITIVE_SPIN, 31),
        Triple("PRIMITIVE_QUICK_RISE", VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 30),
        Triple("PRIMITIVE_SLOW_RISE", VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 30),
        Triple("PRIMITIVE_QUICK_FALL", VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 30),
    )

    private val ANDROID = mapOf(
        3 to "1.5", 5 to "2.0", 8 to "2.2", 21 to "5.0", 23 to "6.0", 27 to "8.1", 28 to "9", 29 to "10",
        30 to "11", 31 to "12", 32 to "12L", 33 to "13", 34 to "14", 35 to "15", 36 to "16",
    )

    /** "Android 14 (API 34)" for [api]. */
    fun android(api: Int): String = ANDROID[api]?.let { "Android $it (API $api)" } ?: "API $api"

    /** Whether [kind] exists on Android [sdk]. */
    fun exists(kind: Kind, sdk: Int): Boolean = sdk >= kind.since

    /** The line under a row's name: where the kind came in, and whether this phone has it. */
    fun since(kind: Kind, sdk: Int): String =
        "Since ${android(kind.since)}" + if (exists(kind, sdk)) "" else ", not on this phone (API $sdk)"

    /** What the last tap's call returned, for a row: null before a tap. */
    fun result(returned: Boolean?): String? = returned?.let { "performHapticFeedback returned $it" }

    fun yesNo(b: Boolean): String = if (b) "yes" else "no"

    /** An answer of `areEffectsSupported`: yes, no or unknown. */
    fun support(code: Int): String = when (code) {
        Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> "yes"
        Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> "no"
        else -> "unknown"
    }

    /** The answer for a query this Android doesn't have. */
    fun needs(api: Int): String = "needs ${android(api)}"

    /** `areEffectsSupported` for each of [EFFECTS] on Android [sdk]; [ask] is the query, called once. */
    fun effects(sdk: Int, ask: (IntArray) -> IntArray): Section {
        if (sdk < QUERIES_SINCE) return Section("Effects", EFFECTS.map { Answer(it.first, needs(QUERIES_SINCE)) })
        val answers = ask(EFFECTS.map { it.second }.toIntArray())
        return Section("Effects", EFFECTS.mapIndexed { i, e -> Answer(e.first, answers.getOrNull(i)?.let(::support) ?: "unknown") })
    }

    /** `arePrimitivesSupported` for each of [PRIMITIVES] that Android [sdk] has; [ask] is the query, called once. */
    fun primitives(sdk: Int, ask: (IntArray) -> BooleanArray): Section {
        val here = PRIMITIVES.filter { sdk >= QUERIES_SINCE && sdk >= it.third }
        val answers = if (here.isEmpty()) BooleanArray(0) else ask(here.map { it.second }.toIntArray())
        return Section("Primitives", PRIMITIVES.map { p ->
            val i = here.indexOf(p)
            Answer(p.first, if (i < 0) needs(maxOf(QUERIES_SINCE, p.third)) else answers.getOrNull(i)?.let(::yesNo) ?: "unknown")
        })
    }

    /** The touch feedback setting (`Settings.System.HAPTIC_FEEDBACK_ENABLED`): null when it can't be read. */
    fun touchFeedback(value: Int?): String = when (value) {
        null -> "can't be read"
        0 -> "off"
        else -> "on"
    }

    /** The vibrator's answers: [has] a vibrator, [amplitude] control, and the touch feedback setting's [touch] value. */
    fun vibrator(has: Boolean, amplitude: Boolean, touch: Int?): Section = Section(
        "Vibrator",
        listOf(
            Answer("hasVibrator", yesNo(has)),
            Answer("hasAmplitudeControl", yesNo(amplitude)),
            Answer("Touch feedback setting", touchFeedback(touch)),
        ),
    )

    /** A row in the report: its name and value, the API it came in, what the call returned and the mark. */
    private fun line(kind: Kind, sdk: Int, returned: Boolean?, mark: Mark?): String =
        "  ${kind.name} (${kind.constant}, API ${kind.since}${if (exists(kind, sdk)) "" else ", not on this phone"}): " +
            (returned?.let { "returned $it" } ?: "not tried") + ", " + (mark?.label ?: "not marked")

    /**
     * The plain text the page copies: [phone] (maker and model), its Android [release] and [sdk], the [app]'s version,
     * the [support] sections, and every row with what its call [returned] and its [marks], by the row's name.
     */
    fun report(
        phone: String,
        release: String,
        sdk: Int,
        app: String,
        support: List<Section>,
        returned: Map<String, Boolean>,
        marks: Map<String, Mark>,
    ): String = buildString {
        appendLine("Haptics test")
        appendLine("Phone: $phone, Android $release (API $sdk)")
        appendLine(app)
        for (s in support) {
            appendLine()
            appendLine(s.title)
            for (a in s.answers) appendLine("  ${a.name}: ${a.value}")
        }
        appendLine()
        appendLine("Used by Kolahal")
        for (k in USED) appendLine(line(k, sdk, returned[k.name], marks[k.name]))
        appendLine()
        appendLine("Other kinds")
        for (k in OTHERS) appendLine(line(k, sdk, returned[k.name], marks[k.name]))
    }.trimEnd()
}
