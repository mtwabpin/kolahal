// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.Links
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings → About: the home app's row, and the page that Privacy policy opens. */
class AboutTest {
    /** Android's dialog is asked only while Kolahal isn't the home app, and only where Android has it. */
    @Test
    fun theDialogIsOnlyForMakingKolahalTheHomeApp() {
        assertTrue(asksForHome(isHome = false, sdk = 29))
        assertTrue(asksForHome(isHome = false, sdk = 36))
        // Android 9 has no dialog: its page for the home app opens.
        assertFalse(asksForHome(isHome = false, sdk = 28))
        // Once Kolahal is the home app the dialog does nothing: the page is where another is chosen.
        assertFalse(asksForHome(isHome = true, sdk = 36))
        assertFalse(asksForHome(isHome = true, sdk = 28))
    }

    /** The row says which of the two states it is in, and what a tap does in each. */
    @Test
    fun theRowSaysBothStates() {
        assertNotEquals(homeAppLine(true), homeAppLine(false))
        assertTrue(homeAppLine(true).contains("is your home app"))
        assertTrue(homeAppLine(true).endsWith("tap to change"))
        assertTrue(homeAppLine(false).contains("isn't your home app"))
        assertTrue(homeAppLine(false).endsWith("tap to make it"))
    }

    /**
     * The website has the page that Privacy policy opens, and the page has what Google Play asks of a policy: the
     * words in its title, how long things are kept and how to delete them, and how to ask a question.
     */
    @Test
    fun thePrivacyPolicyIsAPageOfTheWebsite() {
        assertTrue(Links.PRIVACY, Links.PRIVACY.startsWith(Links.GUIDE) && Links.PRIVACY.endsWith("/"))
        val page = Links.PRIVACY.removePrefix(Links.GUIDE).removeSuffix("/")
        val lines = sourceFile("../site/src/content/docs/$page.mdx").readLines()
        val title = lines.first { it.startsWith("title:") }
        assertTrue(title, title.contains("Privacy policy"))
        listOf("## How long things are kept, and how to delete them", "## Questions").forEach {
            assertTrue("the privacy page has no part \"$it\"", it in lines)
        }
    }
}
