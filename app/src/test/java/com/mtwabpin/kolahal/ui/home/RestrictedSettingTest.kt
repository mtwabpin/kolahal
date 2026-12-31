// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Android 13 and newer refuse some switches to an app that a browser installed: when Kolahal says how to allow them, and where. */
class RestrictedSettingTest {
    @Test
    fun saidFromAndroid13OnUnlessGooglePlayInstalledIt() {
        assertFalse(mayBeRestricted(32, null))
        assertTrue(mayBeRestricted(33, null))
        assertTrue(mayBeRestricted(37, "com.google.android.packageinstaller"))
        assertFalse(mayBeRestricted(37, "com.android.vending"))
    }

    /** Every dialog before a page of Android's with such a switch has the line. */
    @Test
    fun eachAccessDialogHasIt() {
        val dialogs = sourceFile("src/main/java/com/mtwabpin/kolahal/ui/home").listFiles().orEmpty()
            .filter { it.name.endsWith("AccessDialog.kt") }
        assertEquals(
            listOf("LockAccessDialog.kt", "NotificationAccessDialog.kt", "OverlayAccessDialog.kt"),
            dialogs.filter { "RestrictedSettingHint()" in it.readText() }.map { it.name }.sorted(),
        )
        assertEquals(3, dialogs.size)
    }

    /** The website's Install page has the same steps, in the words Android has. */
    @Test
    fun theWebsiteSaysTheSame() {
        val steps = sourceFile("../site/src/content/docs/getting-started/install.mdx").readText()
            .substringAfter("\n### If Android says Restricted setting\n", "").substringBefore("\n### ")
        for (words in listOf("Restricted setting", "Apps → Kolahal", "Allow restricted settings")) {
            assertTrue(words, words in RESTRICTED_SETTING)
            assertTrue("install.mdx: $words", words in steps)
        }
    }
}
