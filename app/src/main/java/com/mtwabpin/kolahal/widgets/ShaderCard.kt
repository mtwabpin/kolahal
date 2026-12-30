// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A shader a plugin asks for in a picture (`shader.picture`), read by [WidgetParser.picture]: as a card's
 * ([WidgetSpec.Shader]), with up to [MAX_LINES] small [lines] more. [dark]: with the theme's dark or light colors, null for
 * the ones the theme has now. [time]: the moment of the shader's clock, in seconds, null for its own (`@still`).
 */
data class ShaderPicture(
    val shader: String,
    val params: Map<String, String> = emptyMap(),
    val data: Map<String, List<Float>> = emptyMap(),
    val value: String? = null,
    val label: String? = null,
    val caption: String? = null,
    val lines: List<String> = emptyList(),
    val dark: Boolean? = null,
    val time: Float? = null,
    /** A passage of several lines, such as a quote. */
    val text: String? = null,
    /** Whether [text] may take the room from the lock screen's clock down, not only the lower part. */
    val tall: Boolean = false,
) {
    companion object {
        const val MAX_LINES = 4
        const val MAX_TEXT = 2_000

        /** The latest moment, in seconds: an hour. */
        const val MAX_TIME = 3_600f

        val FIELDS = listOf("shader", "params", "data", "value", "label", "caption", "lines", "dark", "time", "text", "tall")
    }
}

/** What a plugin gives a shader, against what the shader's header takes. Pure. */
object ShaderCard {
    /**
     * The value of each parameter of [meta], in its header's order: a slider's ([sliders], by parameter), else the one
     * [given], else its own. One that it can't have counts as not given, and a number is brought into its range.
     */
    fun params(meta: ShaderMeta, given: Map<String, String>, sliders: Map<String, Float> = emptyMap()): List<Float> =
        meta.params.map { p -> sliders[p.name]?.let(p::clean) ?: given[p.name]?.let(p::parse) ?: p.default }

    /** What in [params], [data] and [sliders] the shader [name] hasn't got, as an error says it. Null when it has them all. */
    fun problem(
        name: String, meta: ShaderMeta, params: Map<String, String>, data: Map<String, List<Float>>,
        sliders: List<WidgetSpec.ShaderSlider> = emptyList(),
    ): String? {
        fun param(key: String): ShaderParam? = meta.params.firstOrNull { it.name == key }
        fun has(all: List<String>) = if (all.isEmpty()) "it has none" else "it has ${all.joinToString()}"
        for (key in params.keys + sliders.map { it.param }) {
            if (param(key) == null) return "the shader $name has no parameter '$key': ${has(meta.params.map { it.name })}"
        }
        for ((key, value) in params) {
            if (param(key)?.parse(value) == null) return "the shader $name can't take '$value' for $key: it is ${param(key)?.range}"
        }
        for (s in sliders) if (param(s.param)?.choices?.isNotEmpty() == true) return "the shader $name takes words for ${s.param}: a slider sets a number"
        for ((key, values) in data) {
            val list = meta.data.firstOrNull { it.name == key }
                ?: return "the shader $name has no @data '$key': ${has(meta.data.map { it.name })}"
            if (values.size > list.length) return "the shader $name takes ${list.length} numbers for $key, not ${values.size}"
        }
        return null
    }

    /**
     * What is wrong with the first card of [specs] whose shader hasn't got what it is given ([problem]), as an error says it;
     * null when all is well. [metaOf]: a shader's header by its name, null when it isn't there. That is no error: the card
     * shows its texts, and home says so in the log. Nor is a stat's scene ever one, whatever the phone has under its name:
     * the card shows without it ([StatScenes]).
     */
    fun refused(specs: List<WidgetSpec>, metaOf: (String) -> ShaderMeta?): String? =
        specs.filterIsInstance<WidgetSpec.Shader>().firstNotNullOfOrNull { spec ->
            metaOf(spec.shader)?.let { problem(spec.shader, it, spec.params, spec.data, spec.sliders) }
        }

    /** Where [slider] starts: at its own value, else at what [params] or the shader's header [meta] (null while it isn't read) says. */
    fun start(slider: WidgetSpec.ShaderSlider, meta: ShaderMeta?, params: Map<String, String>): Float {
        val given = params[slider.param]
        val param = meta?.params?.firstOrNull { it.name == slider.param }
        val at = slider.value ?: given?.let { param?.parse(it) ?: it.toFloatOrNull()?.takeIf(Float::isFinite) } ?: param?.default ?: slider.min
        return at.coerceIn(slider.min, slider.max)
    }

    /** [value] on one of [slider]'s steps, counted from its start, or as it is without steps. */
    fun snap(slider: WidgetSpec.ShaderSlider, value: Float): Float {
        val at = value.coerceIn(slider.min, slider.max)
        val step = slider.step ?: return at
        return (slider.min + ((at - slider.min) / step).roundToInt() * step).coerceIn(slider.min, slider.max)
    }

    /** How many stops [slider] has between its ends, where they are few enough to be told apart; 0 for a line without stops. */
    fun stops(slider: WidgetSpec.ShaderSlider): Int {
        val step = slider.step ?: return 0
        val parts = (slider.max - slider.min) / step
        val whole = parts.roundToInt()
        return if (kotlin.math.abs(parts - whole) < 0.01f && whole in 2..MAX_PARTS) whole - 1 else 0
    }

    /** [value] of [slider] in words, with its unit: "0.8", "45°". It has as many decimals as the step, so it keeps its width in a drag. */
    fun text(slider: WidgetSpec.ShaderSlider, value: Float): String {
        val decimals = listOfNotNull(slider.step ?: 0.01f, slider.min.takeIf { slider.step != null })
            .maxOf { BigDecimal(it.toString()).stripTrailingZeros().scale() }.coerceIn(0, 3)
        val number = String.format(Locale.ROOT, "%.${decimals}f", value).let { if (it.trimStart('-').all { c -> c == '0' || c == '.' }) it.trimStart('-') else it }
        val unit = slider.unit ?: return number
        // A degree or a percent sign follows its number at once, a word after a space.
        return if (unit.first().isLetter()) "$number $unit" else number + unit
    }

    private const val MAX_PARTS = 12
}
