// REVIEWED: no
package com.mtwabpin.kolahal.apps

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Stores
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What is kept of a private space's apps is in a file that Android's cloud backup leaves out ([AppPrefs.sortPrivate]). A
 * profile this phone has never had counts as one, as it does for Kolahal's own backup.
 */
@RunWith(AndroidJUnit4::class)
class PrivateAppsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = AppPrefs.get(context)
    private val apps = Stores.APPS.open(context)
    private val privateApps = Stores.PRIVATE_APPS.open(context)

    private val theirs = "com.example.pabank/.Main#987654"
    private val first = "com.example.pafirst/.Main#0"
    private val last = "com.example.palast/.Main#0"
    private val pinnedBefore = prefs.pinned()

    @Before
    fun setUp() = assumeTrue(ProfileMemory.hasPrivateSpaces)

    @After
    fun tearDown() {
        for (key in listOf(theirs, first, last)) {
            prefs.setHidden(key, false)
            prefs.setLabel(key, null)
            prefs.setPinned(key, false)
        }
        assertEquals(pinnedBefore, prefs.pinned())
    }

    private fun theirsIn(file: android.content.SharedPreferences) = file.all.filter { (k, v) -> "pabank" in k || "pabank" in v.toString() }.keys

    private fun assertAllThere() {
        assertTrue(prefs.isHidden(theirs))
        assertTrue(theirs in prefs.hiddenKeys())
        assertEquals("Money", prefs.label(theirs))
        assertEquals("Money", prefs.labels()[theirs])
        assertEquals("First", prefs.label(first))
        assertEquals(pinnedBefore + listOf(first, theirs, last), prefs.pinned())
    }

    private fun assertSorted() {
        assertAllThere()
        assertEquals("nothing for the cloud", emptySet<String>(), theirsIn(apps))
        assertEquals(setOf("hidden:$theirs", "label:$theirs", AppPrefs.PINNED), theirsIn(privateApps))
        assertEquals("First", apps.getString("label:$first", null))
        assertEquals(listOf(first, last), AppPrefs.parsePinned(apps.getString(AppPrefs.PINNED, null)).takeLast(2))
    }

    /** As an older version kept it: all in one file. */
    private fun keepAllInOne() = apps.edit()
        .putBoolean("hidden:$theirs", true).putString("label:$theirs", "Money").putString("label:$first", "First")
        .putString(AppPrefs.PINNED, AppPrefs.formatPinned(pinnedBefore + listOf(first, theirs, last))).commit()

    @Test
    fun whatAnOlderVersionKeptIsMoved() {
        keepAllInOne()
        assertAllThere()
        prefs.sortPrivate()
        assertSorted()
    }

    /** Kolahal ended after the first file was written and before the other one was: nothing is lost or there twice, and the next start ends it. */
    @Test
    fun aMoveThatWasStoppedGoesOn() {
        keepAllInOne()
        prefs.sortPrivate()
        keepAllInOne()
        assertAllThere()
        prefs.sortPrivate()
        assertSorted()
        // Stopped there, a change is still a change.
        keepAllInOne()
        prefs.setHidden(theirs, false)
        prefs.setLabel(theirs, null)
        prefs.setPinned(theirs, false)
        assertFalse(prefs.isHidden(theirs))
        assertEquals(null, prefs.label(theirs))
        assertEquals(pinnedBefore + listOf(first, last), prefs.pinned())
        assertEquals(emptySet<String>(), theirsIn(apps) + theirsIn(privateApps))
    }

    @Test
    fun aChangeGoesToItsFileAtOnce() {
        prefs.setPinned(first, true)
        prefs.setPinned(theirs, true)
        prefs.setPinned(last, true)
        prefs.setHidden(theirs, true)
        prefs.setLabel(theirs, "Money")
        prefs.setLabel(first, "First")
        assertSorted()
    }

    /** A profile that counted as a private space turns out to be another: its apps go back into Android's backup. */
    @Test
    fun anAppOfAnotherProfileGoesBack() {
        prefs.setPinned(first, true)
        privateApps.edit().putBoolean("hidden:$last", true).putString("label:$last", "Last")
            .putString(AppPrefs.PINNED, "$last\t$first").commit()
        assertEquals(pinnedBefore + listOf(first, last), prefs.pinned())
        prefs.sortPrivate()
        assertEquals(pinnedBefore + listOf(first, last), prefs.pinned())
        assertTrue(apps.getBoolean("hidden:$last", false))
        assertEquals("Last", apps.getString("label:$last", null))
        assertEquals(listOf(first, last), AppPrefs.parsePinned(apps.getString(AppPrefs.PINNED, null)).takeLast(2))
        assertEquals(emptyList<String>(), privateApps.all.filter { (k, v) -> "palast" in k || "palast" in v.toString() }.keys.toList())
    }
}
