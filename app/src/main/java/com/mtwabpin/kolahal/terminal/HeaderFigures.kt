/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlin.math.roundToInt

/** The phone's memory as last read (ActivityManager.MemoryInfo): its size, what is available, and whether Android says it is low. */
@Immutable
data class MemoryFigure(val total: Long, val available: Long, val low: Boolean)

/** The phone's own storage as last read: what is free of [total], in bytes. */
@Immutable
data class StorageFigure(val free: Long, val total: Long)

/** The network's speed over the last second, in bytes a second, down and up. */
@Immutable
data class SpeedFigure(val down: Long, val up: Long)

/**
 * The battery's temperature as last read, in tenths of a degree Celsius, and Android's thermal
 * status (PowerManager.THERMAL_STATUS_*), or null where Android has none (before Android 10).
 */
@Immutable
data class TempFigure(val tenths: Int, val thermal: Int? = null)

/** The figures the header's monitor parts show. A null one hasn't been read yet, or Android has none. */
@Immutable
data class MonitorFigures(
    val memory: MemoryFigure? = null,
    val storage: StorageFigure? = null,
    val speed: SpeedFigure? = null,
    val temp: TempFigure? = null,
) {
    companion object {
        val NONE = MonitorFigures()
    }
}

/**
 * The header's monitor parts (`memory`, `storage`, `speed`, `temperature`): how their figures are
 * written, in which ink, and what a screen reader hears. Sizes are in units of 1000, as Android's
 * own storage and data pages count them.
 */
object HeaderFigures {
    /** The parts' names, as `header.left` and `header.right` list them. */
    const val MEMORY = "memory"
    const val STORAGE = "storage"
    const val SPEED = "speed"
    const val TEMPERATURE = "temperature"
    val NAMES = listOf(MEMORY, STORAGE, SPEED, TEMPERATURE)

    private val KINDS = mapOf(
        MEMORY to HeaderPart.Kind.MEMORY,
        STORAGE to HeaderPart.Kind.STORAGE,
        SPEED to HeaderPart.Kind.SPEED,
        TEMPERATURE to HeaderPart.Kind.TEMPERATURE,
    )

    /** The monitor parts named in [names] (both sides' parts): the figures to read while home is on screen. */
    fun kinds(names: List<String>): Set<HeaderPart.Kind> = names.mapNotNullTo(mutableSetOf()) { KINDS[it] }

    /** What a part shows before its first reading, or when it has none: muted dashes. */
    const val NONE = "--"

    // PowerManager's thermal statuses, as numbers.
    private const val THERMAL_MODERATE = 2
    private const val THERMAL_SEVERE = 3

    private val UNITS = listOf("B", "K", "M", "G", "T")
    private val SHORT_WORDS = listOf("bytes", "KB", "MB", "GB", "TB")
    private val LONG_WORDS = listOf("bytes", "kilobytes", "megabytes", "gigabytes", "terabytes")

    /** [bytes] as a number and its unit's index in [UNITS]: one decimal under 10, none from 10 (`4.5`, `41`). */
    private fun scaled(bytes: Long): Pair<String, Int> {
        var v = bytes.coerceAtLeast(0).toDouble()
        var unit = 0
        while (v >= 999.5 && unit < UNITS.lastIndex) {
            v /= 1000
            unit++
        }
        val text = if (unit == 0 || v >= 9.95) v.roundToInt().toString()
        else String.format(Locale.ROOT, "%.1f", v).removeSuffix(".0")
        return text to unit
    }

    /** A size, short: `41G`, `4.5G`, `512M`, `980B`. */
    fun size(bytes: Long): String = scaled(bytes).let { (n, u) -> n + UNITS[u] }

    /** A speed in bytes a second, short: `1.2M`, `40K`, and `0` for none. */
    fun rate(perSecond: Long): String = if (perSecond <= 0) "0" else size(perSecond)

    /** A speed as wide as the widest ([rate] is at most 4 characters: `1.2M`), so the parts beside it stay put. The room goes after it, so each figure stays beside its arrow. */
    fun padded(figure: String): String = figure.padEnd(4)

    /** A size for a screen reader: `41 GB`. */
    fun sizeWords(bytes: Long): String = scaled(bytes).let { (n, u) -> "$n ${if (u == 0 && n == "1") "byte" else SHORT_WORDS[u]}" }

    /** A speed for a screen reader: `1.2 megabytes a second`. */
    fun rateWords(perSecond: Long): String {
        val (n, u) = scaled(perSecond)
        return "$n ${if (u == 0 && n == "1") "byte" else LONG_WORDS[u]} a second"
    }

    /** The share of the memory in use, in percent. */
    fun usedPercent(m: MemoryFigure): Int =
        if (m.total <= 0) 0 else ((m.total - m.available).coerceAtLeast(0) * 100.0 / m.total).roundToInt()

    /** As `top` colors it: the error ink when Android says memory is low, the warning ink over 90 % in use. */
    fun memoryInk(m: MemoryFigure): Ink = when {
        m.low -> Ink.ERROR
        m.total > 0 && (m.total - m.available) * 10 > m.total * 9 -> Ink.WARN
        else -> Ink.FG
    }

    /** The warning ink under 10 % free, the error ink under 5 %. */
    fun storageInk(s: StorageFigure): Ink = when {
        s.total <= 0 -> Ink.FG
        s.free * 100 < s.total * 5 -> Ink.ERROR
        s.free * 100 < s.total * 10 -> Ink.WARN
        else -> Ink.FG
    }

    /** From Android's thermal status: the warning ink at moderate, the error ink at severe or worse; none without one. */
    fun thermalInk(thermal: Int?): Ink = when {
        thermal == null -> Ink.FG
        thermal >= THERMAL_SEVERE -> Ink.ERROR
        thermal >= THERMAL_MODERATE -> Ink.WARN
        else -> Ink.FG
    }

    /** Whole degrees from tenths, rounded: 345 is 35. */
    fun degrees(tenths: Int): Int = (tenths / 10.0).roundToInt()

    /**
     * The part [name] (one of [NAMES]) with [figures]. [offline]: the phone has no network
     * (the `network` part says offline), so the speeds are muted dashes.
     */
    fun part(name: String, figures: MonitorFigures, offline: Boolean): HeaderPart? = when (name) {
        MEMORY -> figures.memory.let { m ->
            if (m == null) unknown(HeaderPart.Kind.MEMORY, MEMORY, "top", "memory", HeaderTarget.MEMORY)
            else {
                val pct = usedPercent(m)
                HeaderPart(
                    HeaderPart.Kind.MEMORY, "$pct%", memoryInk(m), MEMORY, "top",
                    description = "memory $pct% in use" + if (m.low) ", low" else "",
                    target = HeaderTarget.MEMORY,
                )
            }
        }

        STORAGE -> figures.storage.let { s ->
            if (s == null) unknown(HeaderPart.Kind.STORAGE, STORAGE, "storage", "free storage", HeaderTarget.STORAGE)
            else HeaderPart(
                HeaderPart.Kind.STORAGE, size(s.free), storageInk(s), STORAGE, "storage",
                description = "${sizeWords(s.free)} free",
                target = HeaderTarget.STORAGE,
            )
        }

        SPEED -> figures.speed.let { s ->
            if (offline || s == null) HeaderPart(
                HeaderPart.Kind.SPEED, NONE, Ink.DIM, SPEED, "data usage",
                description = "network speed " + if (offline) "offline" else "not known",
                target = HeaderTarget.SPEED,
                up = NONE,
            )
            else HeaderPart(
                HeaderPart.Kind.SPEED, rate(s.down), Ink.FG, SPEED, "data usage",
                description = "download ${rateWords(s.down)}, upload ${rateWords(s.up)}",
                target = HeaderTarget.SPEED,
                up = rate(s.up),
            )
        }

        TEMPERATURE -> figures.temp.let { t ->
            if (t == null) unknown(HeaderPart.Kind.TEMPERATURE, TEMPERATURE, "battery", "battery temperature", HeaderTarget.TEMPERATURE)
            else {
                val deg = degrees(t.tenths)
                HeaderPart(
                    HeaderPart.Kind.TEMPERATURE, "$deg°", thermalInk(t.thermal), TEMPERATURE, "battery",
                    description = "battery $deg ${if (deg == 1 || deg == -1) "degree" else "degrees"}",
                    target = HeaderTarget.TEMPERATURE,
                )
            }
        }

        else -> null
    }

    /** A part with no figure yet: muted dashes, and a screen reader hears that it isn't known. */
    private fun unknown(kind: HeaderPart.Kind, tag: String, label: String, what: String, target: HeaderTarget) =
        HeaderPart(kind, NONE, Ink.DIM, tag, label, description = "$what not known", target = target)
}
