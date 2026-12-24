// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.commands.Money.Exchange
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/** Amounts of money as people write them. */
class MoneyTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private fun read(s: String, home: String? = "INR") = Money.read(s, home)

    @Test
    fun codesNamesAndSigns() {
        val expected = Exchange(100.0, "USD", "EUR")
        for (line in listOf("100 usd in eur", "$100 in eur", "100$ to €", "100 dollars in euros", "usd 100 to eur", "USD100 as EUR", "$ 100 -> euro")) {
            assertEquals(line, expected, read(line))
        }
        assertEquals(Exchange(100.0, "GBP", "USD"), read("100 pounds in dollars"))
        assertEquals(Exchange(1500.5, "INR", "GBP"), read("₹1,500.50 in £"))
        assertEquals(Exchange(20.0, "AUD", "SGD"), read("a$20 in s$"))
    }

    @Test
    fun thousandsAndMillions() {
        assertEquals(Exchange(5_000.0, "USD", "INR"), read("$5k in inr"))
        assertEquals(Exchange(1_500_000.0, "EUR", "USD"), read("1.5m eur in usd"))
        assertEquals("the m is the code's", Exchange(100.0, "MXN", "USD"), read("100mxn in usd"))
        assertEquals(Exchange(100.0, "KRW", "USD"), read("100 krw in usd"))
    }

    /** `usd to inr` is the rate; an amount alone is given in the currency of the phone's region. */
    @Test
    fun whatIsLeftOut() {
        assertEquals(Exchange(1.0, "USD", "INR"), read("usd to inr"))
        assertEquals(Exchange(100.0, "USD", "INR"), read("100 usd"))
        assertEquals(Exchange(20.0, "EUR", "INR"), read("€20"))
        assertEquals("its own currency", Exchange(100.0, "INR", "USD"), read("100 inr"))
        assertEquals(Exchange(100.0, "USD", "EUR"), read("$100", home = "USD"))
        assertEquals(Exchange(100.0, "GBP", "USD"), read("£100", home = null))
        assertEquals("GBP", Money.home(Locale.UK))
        assertNull(Money.home(Locale.ENGLISH))
    }

    @Test
    fun digitsOfOtherScripts() {
        assertEquals(Exchange(100.0, "USD", "INR"), read("१०० usd in inr"))
    }

    @Test
    fun linesThatAreNoMoney() {
        for (line in listOf("100", "$", "usd", "100 apples in eur", "100 usd in apples", "5 fit to fat", "3 day in out", "1,5,3 usd in eur", "")) {
            assertNull(line, read(line))
        }
    }
}
