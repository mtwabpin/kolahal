// REVIEWED: no
package com.mtwabpin.kolahal.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a locked private space shows, which copy of an app is taken, and the words for each state. */
class PrivateSpaceTest {
    /** An app: its name, its profile, whether that is paused or locked. */
    private data class App(val name: String, val kind: ProfileKind, val quiet: Boolean = false)

    private fun locked(a: App) = PrivateSpace.locked(a.kind, a.quiet)

    @Test
    fun onlyAPrivateSpaceIsLocked() {
        assertTrue(PrivateSpace.locked(ProfileKind.PRIVATE, quiet = true))
        assertFalse(PrivateSpace.locked(ProfileKind.PRIVATE, quiet = false))
        // A paused work profile still lists its apps, faded.
        assertFalse(PrivateSpace.locked(ProfileKind.WORK, quiet = true))
        assertFalse(PrivateSpace.locked(ProfileKind.CLONE, quiet = true))
    }

    /** Android lists no private space while Kolahal isn't the home app, and at a start before the profiles are read. */
    @Test
    fun aSpaceThatIsntListedStaysLocked() {
        val remembered = mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.WORK, 11L to ProfileKind.PRIVATE)
        fun locked(vararg listed: Pair<Long, Boolean>) = PrivateSpace.lockedSerials(mapOf(*listed), remembered)
        assertEquals(setOf(11L), locked(0L to false, 10L to false))
        assertEquals(setOf(11L), locked())
        // Listed, what Android says counts.
        assertEquals(setOf(11L), locked(0L to false, 11L to true))
        assertEquals(emptySet<Long>(), locked(0L to false, 11L to false))
        // A work profile that is gone doesn't hide its lines.
        assertEquals(emptySet<Long>(), PrivateSpace.lockedSerials(mapOf(0L to false), remembered - 11L))
    }

    /** Where Android has private spaces, a profile whose kind can't be told counts as one. */
    @Test
    fun aProfileOfUnknownKindIsPrivate() {
        assertTrue(PrivateSpace.isPrivate(null, spaces = true))
        assertFalse(PrivateSpace.isPrivate(null, spaces = false))
        assertTrue(PrivateSpace.isPrivate(ProfileKind.PRIVATE, spaces = true))
        assertFalse(PrivateSpace.isPrivate(ProfileKind.WORK, spaces = true))
    }

    /** The kinds are there again at the next start, and a kind that was wrong is put right. */
    @Test
    fun theKindsOfProfilesAreRemembered() {
        val dir = java.nio.file.Files.createTempDirectory("profiles").toFile()
        try {
            val file = java.io.File(dir, "profiles.tsv")
            assertEquals(emptyMap<Long, ProfileKind>(), ProfileMemory(file).kinds())
            ProfileMemory(file).remember(mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.PRIVATE))
            val next = ProfileMemory(file)
            assertEquals(mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.PRIVATE), next.kinds())
            // The private space isn't listed any more: it stays known. The other turned out to be a work profile.
            next.remember(mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE))
            next.remember(mapOf(10L to ProfileKind.WORK))
            val all = mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.WORK, 11L to ProfileKind.PRIVATE)
            assertEquals(all, next.kinds())
            assertEquals(all, ProfileMemory(file).kinds())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aLockedSpaceShowsNoneOfItsApps() {
        val maps = App("Maps", ProfileKind.PERSONAL)
        val mail = App("Mail", ProfileKind.WORK, quiet = true)
        val privateMaps = App("Maps", ProfileKind.PRIVATE, quiet = true)
        assertEquals(listOf(maps, mail), PrivateSpace.shown(listOf(maps, mail, privateMaps), ::locked))
        // Unlocked, they are all there, and nothing is copied.
        val unlocked = listOf(maps, mail, privateMaps.copy(quiet = false))
        assertSame(unlocked, PrivateSpace.shown(unlocked, ::locked))
    }

    @Test
    fun androidsHideSettingHidesEvenTheLockedLine() {
        // Locked: one line in apps, and the header's lock, unless Android hides the space when locked.
        assertTrue(PrivateSpace.shows(ProfileKind.PRIVATE, quiet = true, hiddenWhenLocked = false))
        assertFalse(PrivateSpace.shows(ProfileKind.PRIVATE, quiet = true, hiddenWhenLocked = true))
        // Unlocked, it shows whatever the setting says.
        assertTrue(PrivateSpace.shows(ProfileKind.PRIVATE, quiet = false, hiddenWhenLocked = true))
        assertTrue(PrivateSpace.shows(ProfileKind.WORK, quiet = true, hiddenWhenLocked = false))
    }

    @Test
    fun aGridWithoutItsAppsSaysWhy() {
        val known = setOf(0L, 10L, 11L)
        fun gone(serials: List<Long?>, locked: Set<Long> = emptySet(), hidden: Boolean = false) =
            PrivateSpace.gridGone(serials, locked, hidden) { it in known }
        assertEquals(PrivateSpace.GRID_GONE, gone(listOf(0L, null)))
        assertEquals(PrivateSpace.GRID_LOCKED, gone(listOf(11L), locked = setOf(11L)))
        // Not the home app: the private space is hidden from Kolahal, so its serial is unknown.
        assertEquals(PrivateSpace.GRID_NOT_HOME, gone(listOf(12L), hidden = true))
        // The home app: an unknown profile was removed, and its apps with it.
        assertEquals(PrivateSpace.GRID_GONE, gone(listOf(12L)))
        // Known profiles: uninstalled apps, even while Kolahal isn't the home app.
        assertEquals(PrivateSpace.GRID_GONE, gone(listOf(0L, 10L), hidden = true))
    }

    @Test
    fun copiesThatAreOnComeFirst() {
        val privateYt = App("YouTube", ProfileKind.PRIVATE, quiet = true)
        val yt = App("YouTube", ProfileKind.PERSONAL)
        val ytMusic = App("YT Music", ProfileKind.PERSONAL)
        fun order(vararg apps: App) = AppRepository.onCopiesFirst(apps.map { it to 1 }, { it.name.lowercase() }, { !it.quiet })
            .map { it.first }
        // The private copy was used last, so it ranked first: the personal one takes its place.
        assertEquals(listOf(yt, ytMusic, privateYt), order(privateYt, ytMusic, yt))
        // A paused work copy too.
        val workYt = yt.copy(kind = ProfileKind.WORK, quiet = true)
        assertEquals(listOf(yt, workYt), order(workYt, yt))
        // Two copies that are on, or none that is, keep their order.
        val runningWork = yt.copy(kind = ProfileKind.WORK)
        assertEquals(listOf(runningWork, yt), order(runningWork, yt))
        assertEquals(listOf(workYt, privateYt), order(workYt, privateYt))
    }

    @Test
    fun theGuidesWordsForEachProfile() {
        assertEquals("private space", ProfileWords.name(ProfileKind.PRIVATE))
        assertEquals("Work profile", ProfileWords.title(ProfileKind.WORK))
        assertEquals(listOf("locked", "unlocked", "unlock", "lock"), ProfileWords.run {
            listOf(off(ProfileKind.PRIVATE), on(ProfileKind.PRIVATE), resume(ProfileKind.PRIVATE), pause(ProfileKind.PRIVATE))
        })
        assertEquals(listOf("paused", "on", "resume", "pause"), ProfileWords.run {
            listOf(off(ProfileKind.WORK), on(ProfileKind.WORK), resume(ProfileKind.WORK), pause(ProfileKind.WORK))
        })
        assertEquals(
            listOf("Unlocking", "Locking", "Resuming", "Pausing"),
            listOf(
                ProfileWords.changing(ProfileKind.PRIVATE, on = true), ProfileWords.changing(ProfileKind.PRIVATE, on = false),
                ProfileWords.changing(ProfileKind.WORK, on = true), ProfileWords.changing(ProfileKind.WORK, on = false),
            ),
        )
    }

    /** The pinned apps are kept in two files, those of a private space in their own, and come together in the same order. */
    @Test
    fun pinsKeepTheirOrderInTwoFiles() {
        fun isPrivate(key: String) = key.endsWith("#11")
        val lists = listOf(
            listOf("a#0", "s#11", "b#0"), listOf("s#11", "t#11", "a#0"), listOf("a#0", "b#0", "s#11", "c#10", "t#11", "u#11"),
            listOf("s#11"), listOf("a#0"), emptyList(),
        )
        for (pins in lists) {
            val (ordinary, private) = AppPrefs.splitPins(pins, ::isPrivate)
            assertEquals(pins.filterNot(::isPrivate), ordinary)
            assertEquals(pins, AppPrefs.joinPins(ordinary, private))
            assertEquals("still in both, as after a stop in between", pins, AppPrefs.joinPins(pins, private))
        }
        assertEquals(listOf("a#0") to "s#11\ta#0", AppPrefs.splitPins(listOf("a#0", "s#11"), ::isPrivate))
    }

    /** Another list of ordinary pins, as a restored backup brings, keeps its order, and a private one stays behind its neighbor. */
    @Test
    fun aPrivatePinStaysBehindItsNeighbor() {
        val private = AppPrefs.splitPins(listOf("a#0", "s#11", "b#0")) { it == "s#11" }.second
        assertEquals(listOf("b#0", "a#0", "s#11", "c#0"), AppPrefs.joinPins(listOf("b#0", "a#0", "c#0"), private))
        assertEquals("its neighbor is gone", listOf("b#0", "c#0", "s#11"), AppPrefs.joinPins(listOf("b#0", "c#0"), private))
        assertEquals(listOf("a#0"), AppPrefs.joinPins(listOf("a#0"), null))
    }

    /** What names an app hides with the private space only when no other profile has the app. */
    @Test
    fun anAppInNoOtherProfileIsThePrivateSpaces() {
        fun only(vararg apps: App) = PrivateSpace.onlyIn(apps.toList()) { it.kind }
        val private = App("Diary", ProfileKind.PRIVATE, quiet = true)
        assertSame(private, only(private))
        assertEquals(null, only(private, App("Diary", ProfileKind.PERSONAL)))
        assertEquals(null, only(App("Diary", ProfileKind.WORK), private))
        assertEquals("no longer installed", null, only())
    }
}
