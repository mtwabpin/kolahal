// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

/** What `=` reads by itself: units and arithmetic, the ways people write them. */
class CalcLineTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private fun line(s: String) = CalcLine.read(s)?.line
    private fun value(s: String) = CalcLine.read(s)?.value

    @Test
    fun unitsAndSums() {
        assertEquals(CalcLine.Answer("3.1069 mi", "5 km", "3.1069", "5 km = 3.1069 mi"), CalcLine.read("5 km in mi"))
        assertEquals("the number alone goes on", "1000000000", CalcLine.read("1 gb in b")?.next)
        assertEquals(CalcLine.Answer("1024", "2^10"), CalcLine.read(" 2^10 "))
        assertThrows(ArithmeticException::class.java) { CalcLine.read("1/0") }
        assertNull(line("math.random(6)"))
    }

    /** The Arabic, Persian and Hindi keyboards type digits of their own. On Android a span in them threw while it was typed. */
    @Test
    fun digitsOfOtherScripts() {
        assertEquals("8", value("٥+٣"))
        assertEquals("3.1069 mi", value("५ km in mi"))
        assertEquals("6h 30m", value("۵h + 1h30m"))
        assertEquals("8h 30m", value("١٨:٠٠ - ٩:٣٠"))
    }

    @Test
    fun timesOfDay() {
        assertEquals(CalcLine.Answer("8h 30m", "18:00 - 9:30"), CalcLine.read("18:00 - 9:30"))
        assertEquals("a conversion comes first", "1 h 45 min = 105 min", line("1 h 45 min in min"))
    }

    @Test
    fun percentsInWords() {
        assertEquals("64", value("20% off 80"))
        assertEquals("92", value("15% on 80"))
        assertEquals("72", value("10 percent off 50+30"))
        assertEquals("25", value("20 is what % of 80"))
        assertEquals("25", value("20 as a percentage of 80"))
        assertEquals("12", value("15 percent of 80"))
        assertEquals("12", value("15% of 80"))
        assertNull(value("20% off milk"))
    }

    @Test
    fun otherBases() {
        assertEquals(CalcLine.Answer("0xFF", "255", line = "255 = 0xFF"), CalcLine.read("255 in hex"))
        assertEquals("0b1010", value("10 to binary"))
        assertEquals("0o17", value("5*3 in octal"))
        assertEquals("255", value("0xff"))
        assertEquals("5", value("0b101"))
        assertEquals("0b11111111", value("0xFF in binary"))
        assertEquals("16", value("0x10 in decimal"))
        assertEquals("-0xA", value("-10 in hex"))
        assertNull("no whole number", value("2.5 in hex"))
        assertNull("Lua's", value("0xff + 1"))
        assertNull(value("0xfg"))
        assertNull(value("0x"))
    }

    @Test
    fun anAmountInTwoUnits() {
        assertEquals("5 ft 10 in = 177.8 cm", line("5 ft 10 in in cm"))
        assertEquals("5 ft 10 in = 177.8 cm", line("5'10\" to cm"))
        assertEquals("5 ft 10 in = 177.8 cm", line("5'10 in cm"))
        assertEquals("5 ft 10 in = 177.8 cm", line("5ft 10 in cm"))
        assertEquals("a height alone", "5 ft 10 in = 177.8 cm", line("5 ft 10 in"))
        assertEquals("1 h 30 min = 90 min", line("1 h 30 min in min"))
        assertEquals("6 lb 4 oz = 2.835 kg", line("6 lb 4 oz to kg"))
        // Not smaller, not the same kind, or no unit to guess.
        assertNull(line("5 in 10 ft in cm"))
        assertNull(line("5 ft 10 kg in cm"))
        assertNull(line("5 km 10 in mi"))
    }

    /** Feet with a decimal are read as feet and inches too. */
    @Test
    fun aLengthInFeetSaysTheInches() {
        assertEquals(CalcLine.Answer("5.8399 ft", "178 cm, or 5 ft 10.1 in", "5.8399", "178 cm, or 5 ft 10.1 in = 5.8399 ft"), CalcLine.read("178 centimeters into ft"))
        assertEquals("6 yd = 18 ft", line("6 yards into ft"))
    }

    @Test
    fun anAmountThatIsACalculation() {
        assertEquals("36 km = 22.3694 mi", line("12*3 km in mi"))
        assertEquals("0.5 cup = 120 ml", line("1/2 cup in ml"))
        assertEquals("2.5 cup = 600 ml", line("2 1/2 cups in ml"))
        assertEquals("1 mi = 1.6093 km", line("a mile in km"))
        assertEquals("-40 °C = -40 °F", line("-40 °C to fahrenheit"))
        assertThrows(ArithmeticException::class.java) { line("1/0 km in mi") }
    }

    @Test
    fun unitsOfMoreThanOneWord() {
        assertEquals("100 m² = 1,076.391 ft²", line("100 square meters in sq ft"))
        assertEquals("100 m² = 1,076.391 ft²", line("100 m2 into sqft"))
        assertEquals("8 floz = 236.5882 ml", line("8 fl oz in ml"))
        assertEquals("60 mph = 96.5606 km/h", line("60 miles per hour in km per hour"))
        assertEquals("1 m³ = 1,000 l", line("1 cubic meter in liters"))
        assertEquals("1 UK pt = 568.2613 ml", line("1 uk pint in ml"))
    }

    @Test
    fun otherKinds() {
        assertEquals("2.2 bar = 31.9083 psi", line("2.2 bar in psi"))
        assertEquals("250 kcal = 1,046 kJ", line("250 calories in kj"))
        assertEquals("150 hp = 111.855 kW", line("150 hp in kw"))
        assertEquals("100 Mbps = 12.5 MB/s", line("100 mbps in mb/s"))
        assertEquals("180 deg = 3.1416 rad", line("180 degrees in rad"))
        assertEquals("30 mpg = 7.8405 L/100km", line("30 mpg in l/100km"))
        assertEquals("30 mpg = 7.8405 L/100km", line("30 miles per gallon in l/100km"))
        assertEquals("5 L/100km = 47.0429 mpg", line("5 l/100km in mpg"))
        assertEquals("5 L/100km = 20 km/L", line("5 l/100km in km/l"))
        assertNull(line("0 mpg in l/100km"))
        assertNull(line("5 bar in kg"))
    }

    /** An amount alone is given in the unit of the other system, or the one next to it. */
    @Test
    fun anAmountAlone() {
        assertEquals("5 km = 3.1069 mi", line("5 km"))
        assertEquals("72 °F = 22.2222 °C", line("72 f"))
        assertEquals("70 kg = 154.3236 lb", line("70kg"))
        assertEquals("90 min = 1.5 h", line("90 min"))
        // `2k` is more likely two thousand than two kelvin.
        assertNull(line("2k"))
        assertNull(line("5 km to"))
        assertNull(line("3 in a row"))
        assertNull(line("1 in 10"))
        assertNull(line("5 in to go"))
    }

    @Test
    fun howManyOfOneAreInAnother() {
        assertEquals("1 ft = 30.48 cm", line("how many cm in a foot"))
        assertEquals("2 mi = 3.2187 km", line("How many km are in 2 miles?"))
        assertEquals("1 wk = 168 h", line("how many hours in a week"))
        assertNull(line("how many apples in a week"))
    }

    /** Every answer's unit reads back, so it can be typed again. */
    @Test
    fun whatIsPrintedReadsBack() {
        for (typed in listOf("5 km", "3 l", "40 m/s", "8 GB", "3 bar", "4 kwh", "30 mpg", "6 ac", "2 uk gal", "90 deg")) {
            val value = value(typed)!!
            assertEquals(typed, value, value("$value in ${value.substringAfter(' ')}"))
        }
    }
}
