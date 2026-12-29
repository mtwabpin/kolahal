// REVIEWED: no
package com.mtwabpin.kolahal.commands

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * Unit conversion for the `=` calculator: `= 5 km in mi`, `= 72 f to c`, `= 3 cups in ml`.
 * Each unit has a factor relative to the base unit of its dimension. Temperature is handled separately.
 */
object Units {
    private const val PER_100_KM = "L/100km"

    private class Unit(val dimension: String, val factor: Double, val label: String)

    /** The units by each of their names. */
    private class Names(private val map: MutableMap<String, Unit>) {
        fun add(dimension: String, factor: Double, label: String, vararg names: String) = named(Unit(dimension, factor, label), names)

        /** More names for the unit [label]. */
        fun also(label: String, vararg names: String) = named(map.getValue(label.lowercase()), names)

        private fun named(unit: Unit, names: Array<out String>) {
            // The label is also a name, so that an answer can be typed back in as input. A name keeps the unit it has.
            for (name in names) map.putIfAbsent(name, unit)
            map.putIfAbsent(unit.label.lowercase(), unit)
        }
    }

    private val units: Map<String, Unit> = buildMap {
        with(Names(this)) {
            // length (m)
            add("length", 1e-3, "mm", "mm", "millimeter", "millimeters", "millimetre")
            add("length", 1e-2, "cm", "cm", "centimeter", "centimeters", "centimetre")
            add("length", 1.0, "m", "m", "meter", "meters", "metre", "metres")
            add("length", 1e3, "km", "km", "kilometer", "kilometers", "kilometre", "kms")
            add("length", 0.0254, "in", "inch", "inches", "\"")
            add("length", 0.3048, "ft", "ft", "foot", "feet", "'")
            add("length", 0.9144, "yd", "yd", "yard", "yards")
            add("length", 1609.344, "mi", "mi", "mile", "miles")
            add("length", 1852.0, "nmi", "nmi", "nautical")
            // mass (kg)
            add("mass", 1e-6, "mg", "mg", "milligram", "milligrams")
            add("mass", 1e-3, "g", "g", "gram", "grams")
            add("mass", 1.0, "kg", "kg", "kilogram", "kilograms", "kilo", "kilos")
            add("mass", 1000.0, "t", "t", "tonne", "tonnes", "ton")
            add("mass", 0.028349523125, "oz", "oz", "ounce", "ounces")
            add("mass", 0.45359237, "lb", "lb", "lbs", "pound", "pounds")
            add("mass", 6.35029318, "st", "st", "stone")
            // volume (l)
            add("volume", 1e-3, "ml", "ml", "milliliter", "milliliters", "millilitre")
            add("volume", 1.0, "l", "l", "liter", "liters", "litre", "litres")
            add("volume", 0.0049289215938, "tsp", "tsp", "teaspoon", "teaspoons")
            add("volume", 0.014786764781, "tbsp", "tbsp", "tablespoon", "tablespoons")
            add("volume", 0.24, "cup", "cup", "cups")
            add("volume", 0.0295735295625, "floz", "floz", "fl-oz")
            add("volume", 0.473176473, "pt", "pt", "pint", "pints")
            add("volume", 3.785411784, "gal", "gal", "gallon", "gallons")
            // speed (m/s)
            add("speed", 1.0, "m/s", "m/s", "mps")
            add("speed", 1 / 3.6, "km/h", "km/h", "kmh", "kph")
            add("speed", 0.44704, "mph", "mph")
            add("speed", 0.514444, "kn", "kn", "knot", "knots")
            // data (bytes)
            add("data", 1.0, "B", "b", "byte", "bytes")
            add("data", 1e3, "kB", "kb", "kilobyte", "kilobytes")
            add("data", 1e6, "MB", "mb", "megabyte", "megabytes")
            add("data", 1e9, "GB", "gb", "gigabyte", "gigabytes")
            add("data", 1e12, "TB", "tb", "terabyte", "terabytes")
            add("data", 1024.0, "KiB", "kib")
            add("data", 1048576.0, "MiB", "mib")
            add("data", 1073741824.0, "GiB", "gib")
            // time (s)
            add("time", 1e-3, "ms", "ms", "millisecond", "milliseconds")
            add("time", 1.0, "s", "s", "sec", "secs", "second", "seconds")
            add("time", 60.0, "min", "min", "mins", "minute", "minutes")
            add("time", 3600.0, "h", "h", "hr", "hrs", "hour", "hours")
            add("time", 86400.0, "d", "d", "day", "days")
            add("time", 604800.0, "wk", "wk", "week", "weeks")
            add("time", 31557600.0, "yr", "yr", "year", "years")
            // area (m²)
            add("area", 1.0, "m²", "m2", "sqm")
            add("area", 1e6, "km²", "km2", "sqkm")
            add("area", 0.09290304, "ft²", "ft2", "sqft")
            add("area", 4046.8564224, "ac", "acre", "acres")
            add("area", 10000.0, "ha", "ha", "hectare", "hectares")
            // temperature (handled by convertTemperature)
            add("temp", 1.0, "°C", "c", "°c", "celsius")
            add("temp", 1.0, "°F", "f", "°f", "fahrenheit")
            add("temp", 1.0, "K", "k", "kelvin")
            // More names for units above. A name keeps the unit it has, so the order counts from here on.
            also("nmi", "nauticalmile", "nauticalmiles")
            also("floz", "fluidounce", "fluidounces")
            also("m/s", "ms-1")
            also("km/h", "kmph")
            also("mph", "mi/h")
            also("°C", "degc", "degreesc", "degreescelsius", "centigrade")
            also("°F", "degf", "degreesf", "degreesfahrenheit")
            // length (m)
            add("length", 1e-9, "nm", "nm", "nanometer", "nanometers", "nanometre")
            add("length", 1e-6, "µm", "µm", "um", "μm", "micron", "microns", "micrometer", "micrometers")
            add("length", 9.4607304725808e15, "ly", "ly", "lightyear", "lightyears")
            // mass (kg)
            add("mass", 1e-9, "µg", "µg", "μg", "ug", "mcg", "microgram", "micrograms")
            add("mass", 0.0116638038, "tola", "tolas")
            // volume (l)
            add("volume", 1e-2, "cl", "cl", "centiliter", "centiliters", "centilitre", "centilitres")
            add("volume", 1e-1, "dl", "dl", "deciliter", "deciliters", "decilitre", "decilitres")
            add("volume", 0.946352946, "qt", "qt", "quart", "quarts")
            add("volume", 0.56826125, "UK pt", "ukpt", "ukpint", "ukpints", "imperialpint", "imperialpints")
            add("volume", 4.54609, "UK gal", "ukgal", "ukgallon", "ukgallons", "imperialgallon", "imperialgallons")
            add("volume", 1e-3, "cm³", "cm3", "cc")
            add("volume", 1e3, "m³", "m3", "cbm")
            add("volume", 0.016387064, "in³", "in3")
            add("volume", 28.316846592, "ft³", "ft3", "cuft")
            // speed (m/s)
            add("speed", 0.3048, "ft/s", "ft/s", "fps")
            // data (bytes)
            add("data", 0.125, "bit", "bit", "bits")
            add("data", 125.0, "kbit", "kilobit", "kilobits")
            add("data", 125e3, "Mbit", "megabit", "megabits")
            add("data", 125e6, "Gbit", "gigabit", "gigabits")
            add("data", 1099511627776.0, "TiB", "tib")
            // data rate (bytes a second)
            add("rate", 0.125, "bps", "bit/s")
            add("rate", 125.0, "kbps", "kbit/s")
            add("rate", 125e3, "Mbps", "mbit/s")
            add("rate", 125e6, "Gbps", "gbit/s")
            add("rate", 1e3, "kB/s")
            add("rate", 1e6, "MB/s")
            add("rate", 1e9, "GB/s")
            add("rate", 1048576.0, "MiB/s")
            // time (s)
            add("time", 2629800.0, "mo", "mo", "month", "months")
            // area (m²)
            add("area", 1e-4, "cm²", "cm2", "sqcm")
            add("area", 0.00064516, "in²", "in2", "sqin")
            add("area", 0.83612736, "yd²", "yd2", "sqyd")
            add("area", 2589988.110336, "mi²", "mi2", "sqmi")
            // pressure (Pa)
            add("pressure", 1.0, "Pa", "pascal", "pascals")
            add("pressure", 100.0, "hPa", "mbar", "millibar", "millibars")
            add("pressure", 1e3, "kPa", "kilopascal", "kilopascals")
            add("pressure", 1e5, "bar", "bars")
            add("pressure", 101325.0, "atm", "atmosphere", "atmospheres")
            add("pressure", 6894.757293168, "psi")
            add("pressure", 133.322387415, "mmHg", "torr")
            add("pressure", 3386.389, "inHg")
            // energy (J). "Calories" are those on a food label, which are kcal.
            add("energy", 1.0, "J", "joule", "joules")
            add("energy", 1e3, "kJ", "kilojoule", "kilojoules")
            add("energy", 1e6, "MJ", "megajoule", "megajoules")
            add("energy", 4.184, "cal")
            add("energy", 4184.0, "kcal", "kilocalorie", "kilocalories", "calorie", "calories")
            add("energy", 3600.0, "Wh", "watthour", "watthours")
            add("energy", 3.6e6, "kWh", "kilowatthour", "kilowatthours")
            add("energy", 1055.05585262, "BTU", "btus")
            // power (W)
            add("power", 1.0, "W", "watt", "watts")
            add("power", 1e3, "kW", "kilowatt", "kilowatts")
            add("power", 1e6, "MW", "megawatt", "megawatts")
            add("power", 745.69987158227, "hp", "horsepower", "bhp")
            add("power", 735.49875, "PS", "metrichorsepower")
            // angle (rad)
            add("angle", 1.0, "rad", "radian", "radians")
            add("angle", Math.PI / 180, "deg", "degree", "degrees")
            // fuel use (km a liter; "L/100km" the other way around, handled by convertFuel)
            add("fuel", 1.0, "km/L", "kmpl", "kpl")
            add("fuel", 1.609344 / 3.785411784, "mpg")
            add("fuel", 1.609344 / 4.54609, "UK mpg", "ukmpg", "imperialmpg")
            add("fuel", 100.0, PER_100_KM, "l/100km", "l/100", "liters/100km", "litres/100km")
        }
    }

    /** The longest text read as a conversion, in characters: every place in it is tried as the start of a unit, which takes seconds for a page. */
    private const val LONGEST = 200

    private val pattern = Regex(
        """^\s*(-?[\d.,]+)\s*([^\s\d][^\s]*)\s+(?:in|to|as|->)\s+([^\s]+)\s*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Reads a number that may contain commas:
     * - Commas that group digits in Western style (`1,000,000`) or Indian style (`12,34,567`),
     *   optionally followed by a dot and decimals (`1,000.5`).
     * - A single comma with no dot is a decimal comma (`1,5`, `2,50`). `0,500` is one too, because
     *   a grouped number can't start with a zero.
     * - Anything else that is unclear (`01,500`, `1,5,3`) is rejected, so it is never misread.
     */
    internal fun number(s: String): Double? = when {
        ',' !in s -> s.toDoubleOrNull()
        Regex("""^-?[1-9](\d{0,2}(,\d{3})+|\d?(,\d{2})+,\d{3})(\.\d+)?$""").matches(s) -> s.replace(
            ",",
            ""
        ).toDoubleOrNull()

        Regex("""^-?(0|[1-9]\d*),\d+$""").matches(s) -> s.replace(',', '.').toDoubleOrNull()
        else -> null
    }

    /**
     * Returns `amount from to` if [text] looks like a conversion. The units may be unknown here
     * (for example, currencies).
     * A word's position decides its role, so `in` can be both the unit and the connector (`5 in in cm`).
     * `5 in` alone is not a conversion, like `5 km`, because there is no target unit.
     */
    fun parse(text: String): Triple<Double, String, String>? {
        if (text.length > LONGEST) return null
        val m = pattern.find(text) ?: return null
        val amount = number(m.groupValues[1]) ?: return null
        return Triple(amount, m.groupValues[2].lowercase(), m.groupValues[3].lowercase())
    }

    /** Returns "5 km = 3.107 mi". Returns null if either unit is unknown or the dimensions differ. */
    fun convert(amount: Double, from: String, to: String): String? {
        val a = units[from] ?: return null
        val b = units[to] ?: return null
        val result = convert(amount, a, b) ?: return null
        return "${format(amount)} ${a.label} = ${format(result)} ${b.label}"
    }

    private fun convert(amount: Double, a: Unit, b: Unit): Double? = when {
        a.dimension != b.dimension -> null
        a.dimension == "temp" -> convertTemperature(amount, a.label, b.label)
        // Liters for 100 km, and distance for a liter: the more of one, the less of the other.
        (a.label == PER_100_KM) != (b.label == PER_100_KM) ->
            if (amount <= 0) null else a.factor.let { if (a.label == PER_100_KM) it / amount / b.factor else b.factor / (amount * it) }

        else -> amount * a.factor / b.factor
    }

    /** A line read as a conversion: the amount as asked (`5 ft 10 in`), and the answer (`177.8 cm`) with its [number] alone. */
    data class Converted(val of: String, val result: String, val number: Double)

    private val CONNECTOR = Regex("\\s(?:in|into|to|as|->|=)(?=\\s)", RegexOption.IGNORE_CASE)
    private val HOW_MANY = Regex("^how (?:many|much) (.+?) (?:(?:is|are) )?(?:there )?(?:in|is|are) (.+?)\\??$", RegexOption.IGNORE_CASE)

    /**
     * Reads [text] as a conversion the ways people write one, beyond [parse]:
     * - an amount in two units: `5 ft 10 in in cm`, `5'10" to cm`, `1 h 30 min in min`;
     * - an amount that is a calculation: `12*3 km in mi`, `1/2 cup in ml`, `2 1/2 cups in ml`, `a mile in km`;
     * - units of more than one word: `sq ft`, `fl oz`, `square meters`, `miles per hour`;
     * - `how many cm in a foot`;
     * - an amount alone, `5 km`: it is given in the unit that people most often want it in ([PARTNERS]).
     * Null when it is none of these, and for a text longer than [LONGEST].
     */
    fun read(text: String): Converted? {
        val line = text.trim()
        if (line.length > LONGEST) return null
        HOW_MANY.matchEntire(line)?.let { m ->
            val to = named(m.groupValues[1]) ?: return null
            return amount(m.groupValues[2])?.let { converted(it, to) }
        }
        // The last connecting word with a unit after it: `in` is also inches.
        for (m in CONNECTOR.findAll(line).toList().asReversed()) {
            val to = named(line.substring(m.range.last + 1)) ?: continue
            return amount(line.take(m.range.first))?.let { converted(it, to) }
        }
        val of = amount(line) ?: return null
        val to = if (of.parts > 1 && of.unit.label == "ft") "cm" else PARTNERS[of.unit.label] ?: return null
        return converted(of, units.getValue(to.lowercase()))
    }

    /** An amount as typed: [value] in [unit], which stands for [parts] amounts, and how it is written. */
    private class Amount(val value: Double, val unit: Unit, val written: String, val parts: Int = 1)

    private fun converted(of: Amount, to: Unit): Converted? {
        val number = convert(of.value, of.unit, to)?.takeIf { it.isFinite() } ?: return null
        // A height in feet: "5.8399 ft" is not how anyone says it.
        val tenths = if (to.label == "ft" && of.parts == 1 && number in 1.0..<100.0) Math.round(number * 120) else 0
        val inches = if (tenths % 120 == 0L) "" else ", or ${tenths / 120} ft ${format(tenths % 120 / 10.0)} in"
        return Converted(of.written + inches, "${format(number)} ${to.label}", number)
    }

    private val PART = Regex("(\\d[\\d.,]*)\\s*([^\\d]+?)?\\s*(?=\\d|$)")
    private val MIXED = Regex("^(\\d+) (\\d+)/(\\d+)$")

    /** The unit a number at the end is in when it has none: `5 ft 10`, `5'10`. */
    private val NEXT_SMALLER = mapOf("ft" to "in", "st" to "lb", "h" to "min")

    private fun amount(text: String): Amount? {
        val line = text.trim()
        // The amount ends where the rest is a unit.
        for (i in 1 until line.length) {
            val unit = named(line.substring(i)) ?: continue
            val value = value(line.take(i).trim()) ?: continue
            return Amount(value, unit, "${format(value)} ${unit.label}")
        }
        val parts = PART.findAll(line).toList()
        if (parts.size !in 2..4 || parts.sumOf { it.value.length } != line.length) return null
        var total = 0.0
        val written = ArrayList<String>()
        var first: Unit? = null
        var last: Unit? = null
        for (part in parts) {
            val number = number(part.groupValues[1]) ?: return null
            val unit = part.groupValues[2].takeIf { it.isNotEmpty() }?.let { named(it) ?: return null }
                ?: last?.let { NEXT_SMALLER[it.label] }?.let(units::get) ?: return null
            // Each part is of the same kind, in a smaller unit than the one before.
            if (unit.dimension !in IN_PARTS || last != null && (unit.dimension != last.dimension || unit.factor >= last.factor)) return null
            if (first == null) first = unit
            total += number * unit.factor
            written += "${format(number)} ${unit.label}"
            last = unit
        }
        return first?.let { Amount(total / it.factor, it, written.joinToString(" "), parts.size) }
    }

    private val IN_PARTS = setOf("length", "mass", "time", "volume")

    private fun value(text: String): Double? {
        if (text.lowercase() in setOf("a", "an", "one")) return 1.0
        MIXED.matchEntire(text)?.let { m ->
            val (whole, over, under) = m.destructured
            return (whole.toDouble() + over.toDouble() / under.toDouble()).takeIf { it.isFinite() }
        }
        return runCatching { Calc.eval(text) }.getOrNull()
    }

    /** The unit that [text] names, its words together (`fl oz`, `square feet`, `miles per hour`), or null. */
    private fun named(text: String): Unit? {
        val words = text.trim().lowercase().split(Regex("\\s+"))
        if (words.size > 4 || words[0].isEmpty()) return null
        units[words.joinToString("")]?.let { return it }
        if (words.size > 1) {
            val power = when (words[0]) {
                "square", "sq", "sq." -> "²"
                "cubic", "cu", "cu." -> "³"
                else -> null
            }
            if (power != null) return units[words.drop(1).joinToString("")]?.let { units[it.label.lowercase() + power] }
        }
        // `miles per hour`, `km / h`.
        val per = words.joinToString(" ").split(" per ", " / ", "/")
        if (per.size != 2) return null
        val over = units[per[0].replace(" ", "")] ?: return null
        val under = units[per[1].replace(" ", "")] ?: return null
        val label = "${over.label}/${under.label}".lowercase()
        return units[label] ?: PER_WORDS[label]?.let(units::get)
    }

    /** Units with a name of their own, by the two they are made of. */
    private val PER_WORDS = mapOf("mi/gal" to "mpg", "mbit/s" to "mbps", "nmi/h" to "kn")

    /** The unit an amount alone is given in: the other system's nearest one. */
    private val PARTNERS: Map<String, String> = mapOf(
        "mm" to "in", "cm" to "in", "m" to "ft", "km" to "mi", "in" to "cm", "ft" to "m", "yd" to "m", "mi" to "km", "nmi" to "km",
        "g" to "oz", "kg" to "lb", "t" to "lb", "oz" to "g", "lb" to "kg", "st" to "kg", "tola" to "g",
        "ml" to "floz", "cl" to "floz", "dl" to "floz", "l" to "gal", "tsp" to "ml", "tbsp" to "ml", "cup" to "ml", "floz" to "ml",
        "pt" to "ml", "qt" to "l", "gal" to "l", "UK pt" to "ml", "UK gal" to "l", "m³" to "ft³", "ft³" to "m³",
        "m/s" to "km/h", "km/h" to "mph", "mph" to "km/h", "kn" to "km/h", "ft/s" to "m/s",
        "GB" to "GiB", "GiB" to "GB", "MB" to "MiB", "MiB" to "MB", "TB" to "TiB", "TiB" to "TB", "Mbps" to "MB/s", "MB/s" to "Mbps",
        "s" to "min", "min" to "h", "h" to "min", "d" to "h", "wk" to "d", "mo" to "d", "yr" to "d",
        "m²" to "ft²", "ft²" to "m²", "km²" to "mi²", "mi²" to "km²", "ac" to "ha", "ha" to "ac",
        "bar" to "psi", "psi" to "bar", "atm" to "bar", "hPa" to "inHg", "inHg" to "hPa", "kPa" to "psi", "mmHg" to "kPa",
        "kcal" to "kJ", "kJ" to "kcal", "kWh" to "MJ", "MJ" to "kWh", "hp" to "kW", "PS" to "kW", "kW" to "hp",
        "deg" to "rad", "rad" to "deg", "mpg" to PER_100_KM, "UK mpg" to PER_100_KM, "km/L" to PER_100_KM, PER_100_KM to "km/L",
        "°C" to "°F", "°F" to "°C",
    )

    private fun convertTemperature(v: Double, from: String, to: String): Double {
        val celsius = when (from) {
            "°F" -> (v - 32) * 5 / 9
            "K" -> v - 273.15
            else -> v
        }
        return when (to) {
            "°F" -> celsius * 9 / 5 + 32
            "K" -> celsius + 273.15
            else -> celsius
        }
    }

    /**
     * Formats an amount for a conversion result:
     * - Below 10^15, it is written in full with separators (`1 GB = 1,000,000,000 B`). The
     *   calculator also writes numbers in full up to this limit.
     * - A whole number is written exactly.
     * - Other numbers get at most 4 decimals and 15 significant digits. Beyond that, a double's digits are noise.
     * - Below 0.0001, or from 10^15 up, it uses scientific notation.
     */
    fun format(v: Double): String = when {
        v == 0.0 -> "0"
        abs(v) !in 1e-4..<1e15 -> String.format(Locale.ROOT, "%.4g", v)
        v % 1.0 == 0.0 -> String.format(Locale.ROOT, "%,.0f", v)
        else -> BigDecimal(v).round(MathContext(15)).setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .let { String.format(Locale.ROOT, "%,.${it.scale().coerceAtLeast(0)}f", it) }
    }

    /** True for a three-letter code that could be a currency. Decides whether to try an exchange-rate lookup. */
    fun looksLikeCurrency(code: String) = code.length == 3 && code.all { it.isLetter() }
}
