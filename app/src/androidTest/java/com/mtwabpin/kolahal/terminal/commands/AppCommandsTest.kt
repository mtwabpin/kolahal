// LAST_UPDATED: [2026-12-25 Fri 03:47]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.withUsageAccess
import com.mtwabpin.kolahal.terminal.SetupChecks
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What `apps`, `open`, `pin`, `hide`, `rename`, `usage` and the other app commands print, and what they change. */
@RunWith(AndroidJUnit4::class)
class AppCommandsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val apps = AppRepository.get(context)

    // The lines go after the test by the rule, also when a wait in tearDown times out.
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()
    private val pinnedBefore = prefs.pinned()

    private val commands = CommandRunner(context)

    @Before
    fun setUp() {
        apps.refresh()
        waitUntil("the app list") { apps.apps.value.isNotEmpty() }
        pinnedBefore.forEach { prefs.setPinned(it, false) }
    }

    @After
    fun tearDown() {
        // `open` and `info` leave Settings or its App info page in front.
        shell("am force-stop $SETTINGS")
        prefs.pinned().forEach { prefs.setPinned(it, false) }
        pinnedBefore.forEach { prefs.setPinned(it, true) }
        apps.apps.value.firstOrNull { it.pkg == SETTINGS }?.let { s ->
            prefs.setHidden(s.key, false)
            prefs.setLabel(s.key, null)
            apps.refresh()
            waitUntil("Settings as it was") { apps.apps.value.any { it.key == s.key && !it.hidden && it.label == it.originalLabel } }
        }
    }

    /** The personal Settings app, which every test phone has. */
    private fun settings(): AppEntry {
        val s =
            apps.apps.value.firstOrNull { it.pkg == SETTINGS && it.profile.kind == ProfileKind.PERSONAL }
        assumeTrue("Settings is installed", s != null)
        assumeTrue("Settings is called Settings", s!!.originalLabel == "Settings")
        return s
    }

    /** Runs [line] and returns the lines it printed: the ones marked as its output. */
    private fun lines(line: String) = commands.ownLines(line)

    private fun run(line: String): List<String> = lines(line).map { it.text }

    /** A command that acts on an app, with no app after it, says how it is used. */
    @Test
    fun aCommandWithoutItsAppSaysItsUsage() {
        assertEquals(listOf("Usage: info <app> [-w]"), run("info"))
        assertEquals(listOf("Usage: info <app> [-w]"), run("info -w"))
        assertEquals(listOf("Usage: uninstall <app> [-w]"), run("uninstall"))
        assertEquals(listOf("Usage: shortcuts <app>"), run("shortcuts"))
        assertEquals(listOf("Usage: unpin <app>"), run("unfav"))
        assertEquals(listOf("Usage: open <app>[:shortcut] [-w|-p|-s]"), run("open -s"))
    }

    /** The packages a grid line's chips stand for, in order. */
    private fun gridPackages(e: LogEntry): List<String> =
        (Json.parse(e.ctx.values.getValue(LogContext.APPS)) as List<*>).map { (it as Map<*, *>)["pkg"].toString() }

    /** The packages of the chips of every grid line [line] prints, in order. */
    private fun gridPackagesOf(line: String): List<String> =
        lines(line).filter { LogContext.APPS in it.ctx.values }.flatMap(::gridPackages)

    /** `apps` is a line that counts the apps, then one grid of every visible app; `-l` is a line per app, each one tappable. */
    @Test
    fun appsListsEveryVisibleApp() {
        val visible = apps.apps.value.filter { !it.hidden }
        assumeTrue(
            "one profile: with more, each has its own heading",
            visible.map { it.profile.kind }.distinct() == listOf(ProfileKind.PERSONAL)
        )
        val count = if (visible.size == 1) "1 app" else "${visible.size} apps"
        val listed = lines("apps")
        assertEquals(2, listed.size)
        assertEquals(count, listed[0].text)
        assertEquals(visible.joinToString(", ") { it.label }, listed[1].text)
        assertEquals(visible.map { it.pkg }, gridPackages(listed[1]))
        assertEquals(visible.joinToString("\n") { it.label }, listed[1].ctx.copy)
        assertEquals(run("apps"), run("ls"))
        // Asked for by name, the profile is in the count.
        val personal = if (visible.size == 1) "1 personal app" else "${visible.size} personal apps"
        assertEquals(listOf(personal) + run("apps").drop(1), run("apps personal"))
        assertEquals(run("apps personal"), run("apps -p"))

        val long = lines("apps -l")
        assertEquals(listOf(count) + visible.map { it.label }, long.map { it.text })
        val s = long.single { it.ctx.pkg == SETTINGS }
        assertEquals(settings().component.className, s.ctx.cls)
        assertEquals(settings().profile.serial, s.ctx.userSerial)
    }

    /**
     * A grid with more apps than six rows of three shows 17 of them until "+N more" opens it: a pinned
     * app among them, in the grid's order. A grid that fits has no cap, so never "+1 more".
     */
    @Test
    fun aLongGridShowsThePinnedAndMostUsedAppsFirst() {
        val visible = apps.apps.value.filter { !it.hidden }
        assumeTrue(
            "one profile: with more, each has fewer rows",
            visible.map { it.profile.kind }.distinct() == listOf(ProfileKind.PERSONAL)
        )
        val s = settings()
        prefs.setPinned(s.key, true)
        val grid = lines("apps")[1]
        val first = grid.ctx.values[LogContext.APPS_FIRST]?.split(',')?.map { it.toInt() }
        if (visible.size <= 18) {
            assertEquals(null, first)
            return
        }
        assertEquals(17, first!!.size)
        assertEquals(first.sorted(), first)
        assertTrue(visible.indexOfFirst { it.key == s.key } in first)
        // `-l` lists them all.
        assertEquals(visible.size + 1, run("apps -l").size)
    }

    /** A profile the phone doesn't have is named in what `apps`, `work` and `private` say. */
    @Test
    fun aProfileThePhoneLacksIsSaidToBeMissing() {
        val kinds = apps.profiles.value.map { it.kind }.toSet()
        assumeTrue("no work, private or clone profile", kinds == setOf(ProfileKind.PERSONAL))
        assertEquals(listOf("No apps in the work profile"), run("apps work"))
        assertEquals(listOf("No apps in the work profile"), run("apps -w"))
        assertEquals(listOf("No apps in the clone profile"), run("apps -c"))
        assertEquals(listOf("No work profile on this device"), run("work"))
        assertEquals(listOf("No work profile on this device"), run("work off"))
        // Android hides a private space from a launcher that isn't the home app: then it may be there.
        val none = ProfileMessages.none(ProfileKind.PRIVATE, hidden = apps.privateHidden())
        assertEquals(listOf(none), run("apps private"))
        assertEquals(listOf(none), run("apps --private"))
        assertEquals(listOf(none), run("private status"))
        assertEquals(listOf(if (apps.privateHidden()) none else "No app matches 'Settings'"), run("open Settings -s"))
        if (apps.privateHidden()) assertEquals("home", lines("private").single().ctx.copy)
        else assertEquals("No private space on this device", none)
        assertEquals(listOf("No app matches 'Settings'"), run("open Settings -w"))
    }

    /**
     * Shows the phone's apps with a copy of Settings in a stand-in profile of [kind] ([serial]), paused
     * or locked when [quiet], named [label] when given, runs [block] with that copy, then loads the real list again.
     */
    private fun withCopyIn(
        kind: ProfileKind,
        quiet: Boolean,
        hiddenWhenLocked: Boolean = false,
        label: String? = null,
        block: (AppEntry) -> Unit,
    ) {
        val s = settings()
        val serial = 4243L
        val copy = s.copy(profile = Profile(s.profile.user, serial, kind, quiet, hiddenWhenLocked))
            .let { if (label == null) it else it.copy(label = label, originalLabel = label) }
        val real = apps.apps.value
        try {
            apps.standInForTests(real + copy, apps.profiles.value + copy.profile)
            block(copy)
        } finally {
            apps.standInForTests(null)
            waitUntil("the real list") { apps.profiles.value.none { it.serial == serial } }
        }
    }

    /** A locked private space shows none of its apps: `apps` has one line in their place, with a tap that unlocks it. */
    @Test
    fun aLockedPrivateSpaceShowsOneLine() = withCopyIn(ProfileKind.PRIVATE, quiet = true) { copy ->
        assertTrue(apps.apps.value.none { it.key == copy.key })
        assertTrue(apps.search("Settings").none { it.key == copy.key })
        assertTrue(apps.top(50).none { it.key == copy.key })
        // A line or a pinned key that points at it still finds it, and offers to unlock.
        assertEquals(copy.key, apps.find(copy.pkg, copy.component.className, copy.profile.serial)?.key)
        val listed = lines("apps")
        val locked = listed.single { it.text == "Private space is locked\nTap to unlock it" }
        assertEquals("private on", locked.ctx.values[LogContext.RUN])
        assertTrue(listed.filter { LogContext.APPS in it.ctx.values }.flatMap(::gridPackages).isNotEmpty())
        assertTrue(listed.none { "4243" in it.ctx.values[LogContext.APPS].orEmpty() })
        assertTrue(listed.none { it.text.startsWith("── private") })
        for (asked in listOf("apps private", "apps -s", "shortcuts Settings -s", "open Settings:home -s", "pin Settings -s")) {
            val line = lines(asked).single()
            assertEquals(asked, "Private space is locked\nTap to unlock it", line.text)
            assertEquals(asked, "private on", line.ctx.values[LogContext.RUN])
        }
        // Opening it unlocks the space first, then opens what was asked: an alias for a private app.
        val open = lines("open settings -s").single()
        assertEquals("Private space is locked\nTap to unlock it and open settings", open.text)
        assertEquals("open settings -s --resume", open.ctx.values[LogContext.RUN])
        assertEquals("Private space: locked", com.mtwabpin.kolahal.data.StyledText.strip(run("private").single()))
        // Typed without -s, nothing says the private space has it.
        assertEquals(listOf("No app matches 'zzqqxx'"), run("open zzqqxx"))
    }

    /** With Android's "Hide private space when it's locked" on, `apps` shows no trace of it. */
    @Test
    fun aHiddenLockedSpaceLeavesNoLine() = withCopyIn(ProfileKind.PRIVATE, quiet = true, hiddenWhenLocked = true) {
        assertTrue(run("apps").none { "rivate" in it })
        // Typed in full, it still answers.
        assertEquals(listOf("Private space is locked\nTap to unlock it"), run("apps private"))
    }

    /** An unlocked private space's lines in `apps` are marked with it, so the log hides them when it locks. */
    @Test
    fun anUnlockedSpacesLinesAreMarked() = withCopyIn(ProfileKind.PRIVATE, quiet = false) { copy ->
        val listed = lines("apps private")
        assertEquals(listOf("1 private app", "Settings"), listed.map { it.text })
        assertTrue(listed.all { it.ctx.values[LogContext.USER] == copy.profile.serial.toString() })
        val all = lines("apps")
        assertEquals(copy.profile.serial.toString(), all.single { it.text == "── private · 1 ──" }.ctx.values[LogContext.USER])
        assertEquals(null, all.first().ctx.values[LogContext.USER])
    }

    /** The newest command line [typed]. */
    private fun commandLine(typed: String): LogEntry =
        logs.recent(400).last { it.kind == LogKind.COMMAND && it.text == typed }

    /**
     * What was typed for an app that only the unlocked private space has is marked with the space, as
     * its launch line is, and so is what it printed: they hide together when it locks, and ↑ history
     * leaves it out then. Typed for the personal app, nothing is marked.
     */
    @Test
    fun aLineTypedForAPrivateAppIsMarked() = withCopyIn(ProfileKind.PRIVATE, quiet = false, label = "Zzprivate Settings") { copy ->
        val serial = copy.profile.serial.toString()
        try {
            // By its name alone, by `open` with the private space's flag, and by a command that takes an app.
            for (typed in listOf("zzprivate settings", "open zzprivate settings -s", "pin zzprivate settings")) {
                val printed = lines(typed)
                assertEquals(typed, serial, commandLine(typed).ctx.values[LogContext.USER])
                assertTrue(typed, printed.isNotEmpty() && printed.all { it.ctx.values[LogContext.USER] == serial })
            }
            assertFalse("zzprivate settings" in logs.commandHistory(locked = setOf(copy.profile.serial)))
            assertTrue("zzprivate settings" in logs.commandHistory())
            lines("open Settings")
            assertEquals(null, commandLine("open Settings").ctx.values[LogContext.USER])
            assertTrue("open Settings" in logs.commandHistory(locked = setOf(copy.profile.serial)))
        } finally {
            context.getSharedPreferences("usage", android.content.Context.MODE_PRIVATE).edit()
                .remove("launch:${copy.key}").commit()
        }
    }

    /** `installs` leaves out what a locked private space installed; unlocked, its lines are marked with it. */
    @Test
    fun installsLeavesOutALockedSpace() {
        val store = KvStore(context, "packages")
        val historyBefore = store.get("history")
        try {
            store.set(
                "history",
                Json.stringify(
                    listOf(
                        mapOf("t" to 3L, "text" to "Installed Llat Private [S] +\ncom.example.private", "u" to 4243L),
                        mapOf("t" to 2L, "text" to "Installed Llat Mine +\ncom.example.mine", "u" to 0L),
                        mapOf("t" to 1L, "text" to "Installed Llat Old +\ncom.example.old"),
                    ),
                ),
            )
            withCopyIn(ProfileKind.PRIVATE, quiet = true) {
                assertEquals(
                    listOf("Installed Llat Mine +\ncom.example.mine", "Installed Llat Old +\ncom.example.old"),
                    run("installs")
                )
            }
            withCopyIn(ProfileKind.PRIVATE, quiet = false) {
                val listed = lines("installs")
                assertEquals(3, listed.size)
                assertEquals(listOf("4243", "0", null), listed.map { it.ctx.values[LogContext.USER] })
            }
        } finally {
            store.set("history", historyBefore)
        }
    }

    /** A paused work profile's app has no shortcuts while it is paused: that is what `shortcuts` says. */
    @Test
    fun aPausedProfilesShortcutsSaySo() = withCopyIn(ProfileKind.WORK, quiet = true) {
        for (asked in listOf("shortcuts Settings -w", "open Settings:home -w")) {
            val line = lines(asked).single()
            assertEquals(asked, "Work profile is paused\nTap to resume it", line.text)
            assertEquals(asked, "work on", line.ctx.values[LogContext.RUN])
        }
    }

    /** Typed, the copy that is on comes first, though the locked or paused one was used last. */
    @Test
    fun theCopyThatIsOnComesFirst() = withCopyIn(ProfileKind.WORK, quiet = true) { copy ->
        val usage = context.getSharedPreferences("usage", android.content.Context.MODE_PRIVATE)
        repeat(5) { prefs.recordLaunch(copy.key) }
        try {
            val ranked = apps.search("Settings")
            assertEquals(ProfileKind.PERSONAL, ranked.first { it.pkg == SETTINGS }.profile.kind)
        } finally {
            usage.edit().remove("launch:${copy.key}").commit()
        }
    }

    /**
     * An app's whole name is that app, and what can't be changed about it is said: typed again, `hide Settings` and `pin Settings`
     * leave "Settings Extra" alone. A part of the name takes the best match that can be unpinned: `unpin sett`.
     */
    @Test
    fun hideAndPinActOnAnAppTheyCanChange() {
        settings()
        val notHidden = lines("unhide Settings").single()
        assertEquals("Settings isn't hidden\n'apps hidden' lists the hidden apps", notHidden.text)
        assertEquals("apps hidden", notHidden.ctx.copy)
        val notPinned = lines("unpin Settings").single()
        assertEquals("Settings isn't pinned\n'pins' lists the pinned apps", notPinned.text)
        assertEquals("pins", notPinned.ctx.copy)
        run("pin Settings")
        assertEquals(listOf("Settings is pinned already"), run("pin Settings"))
        run("hide Settings")
        waitUntil("Settings hidden") { apps.apps.value.any { it.pkg == SETTINGS && it.hidden } }
        val hidden = lines("hide Settings").single()
        assertEquals("Settings is hidden already\n'unhide settings' shows it again", hidden.text)
        assertEquals("unhide settings", hidden.ctx.copy)
        run("unhide Settings")
        run("unpin Settings")

        val other =
            apps.apps.value.first { !it.hidden && it.pkg != SETTINGS && it.profile.kind == ProfileKind.PERSONAL }
        try {
            prefs.setLabel(other.key, "Settings Extra")
            apps.refresh()
            waitUntil("the other app renamed") { apps.apps.value.any { it.key == other.key && it.label == "Settings Extra" } }
            run("hide Settings")
            waitUntil("Settings hidden again") { apps.apps.value.any { it.pkg == SETTINGS && it.hidden } }
            assertEquals("Settings is hidden already\n'unhide settings' shows it again", run("hide Settings").single())
            assertFalse(prefs.isHidden(other.key))
            run("pin Settings")
            assertEquals(listOf("Settings is pinned already"), run("pin Settings"))
            assertFalse(prefs.isPinned(other.key))
            run("unhide Settings")
            run("unpin Settings")

            prefs.setPinned(other.key, true)
            assertEquals("Settings isn't pinned\n'pins' lists the pinned apps", run("unpin Settings").single())
            assertTrue(prefs.isPinned(other.key))
            assertEquals(listOf("Unpinned Settings Extra"), run("unpin sett"))
            assertFalse(prefs.isPinned(other.key))
        } finally {
            prefs.setLabel(other.key, null)
            apps.refresh()
            waitUntil("the other app's name back") { apps.apps.value.any { it.key == other.key && it.label == it.originalLabel } }
        }
    }

    /** A hidden app is out of `apps` and `open`, in `apps hidden` and `apps -a`, until `unhide`. */
    @Test
    fun hideTakesAnAppOutOfListsUntilUnhide() {
        val s = settings()
        val hidden = lines("hide Settings").single()
        assertEquals("Hidden Settings", hidden.text)
        assertEquals(SETTINGS, hidden.ctx.pkg)
        assertEquals(s.component.className, hidden.ctx.cls)
        assertTrue(prefs.isHidden(s.key))
        waitUntil("the list without it") { apps.apps.value.single { it.key == s.key }.hidden }

        assertFalse(gridPackagesOf("apps").contains(SETTINGS))
        val onlyHidden = apps.apps.value.filter { it.hidden }
        val count = if (onlyHidden.size == 1) "1 hidden app" else "${onlyHidden.size} hidden apps"
        assertEquals(listOf(count, onlyHidden.joinToString(", ") { it.label }), run("apps hidden"))
        assertTrue(gridPackagesOf("apps -a").contains(SETTINGS))
        assertEquals(listOf("No app matches 'Settings'"), run("open Settings"))

        assertEquals(listOf("Unhidden Settings"), run("unhide Settings"))
        assertFalse(prefs.isHidden(s.key))
        waitUntil("the list with it again") { !apps.apps.value.single { it.key == s.key }.hidden }
        assertTrue(gridPackagesOf("apps").contains(SETTINGS))
    }

    /** `rename` gives an app the name you type, `rename <app> =` gives it its own name back, and a line without `=` says how. */
    @Test
    fun renameNamesAnAppAndAnEmptyNameRestoresIt() {
        val s = settings()
        val renamed = lines("rename Settings = Llat Panel").single()
        assertEquals("Settings → Llat Panel", renamed.text)
        assertEquals(SETTINGS, renamed.ctx.pkg)
        assertEquals("Llat Panel", prefs.label(s.key))
        waitUntil("the new name") { apps.apps.value.single { it.key == s.key }.label == "Llat Panel" }
        assertTrue(run("apps -l").contains("Llat Panel"))

        assertEquals(listOf("Settings → Settings"), run("rename Llat Panel ="))
        assertEquals(null, prefs.label(s.key))
        waitUntil("its own name") { apps.apps.value.single { it.key == s.key }.label == "Settings" }

        // Its own name still finds it, so typed again it doesn't rename the next app that matches.
        run("rename Settings = Llat Panel")
        waitUntil("the new name again") { apps.apps.value.single { it.key == s.key }.label == "Llat Panel" }
        val names = prefs.labels()
        assertEquals(listOf("Settings is called Llat Panel already"), run("rename Settings = Llat Panel"))
        assertEquals(names, prefs.labels())
        assertEquals(listOf("Settings → Settings"), run("rename settings ="))
        waitUntil("its own name again") { apps.apps.value.single { it.key == s.key }.label == "Settings" }
        assertEquals(listOf("Settings has its own name already"), run("rename settings ="))

        val usage = listOf("Usage: rename <app> [-w] = <new name>")
        assertEquals(usage, run("rename Settings"))
        assertEquals(usage, run("rename = Llat"))
        assertEquals(listOf("No app matches 'zzqqxx'"), run("rename zzqqxx = Llat"))
    }

    /**
     * Pinning says where the app now shows, as the settings that place it are on or off, and how to unpin
     * it, which Copy gives. When the line names the setting's command too, Copy keeps the line's words.
     */
    @Test
    fun pinSaysWhereAPinnedAppShows() {
        val s = settings()
        val nowhere = lines("pin Settings").single()
        assertEquals(
            "Pinned Settings\nPinned apps come first on an empty prompt with 'config set suggestions.idle on'\n'unpin settings' removes it",
            nowhere.text
        )
        assertEquals(null, nowhere.ctx.copy)
        assertTrue(prefs.isPinned(s.key))
        assertEquals(listOf("Unpinned Settings"), run("unpin Settings"))
        assertFalse(prefs.isPinned(s.key))

        config.set(Keys.SUGGEST_IDLE, "on")
        val idle = lines("fav Settings").single()
        assertEquals(
            "Pinned Settings\nIt comes first in suggestions on an empty prompt\n'unpin settings' removes it",
            idle.text
        )
        assertEquals("unpin settings", idle.ctx.copy)
        // Pinned already, it would only say so: unpin it first.
        run("unpin Settings")
        config.set(Keys.SELECTOR_RAIL, "on")
        assertEquals(
            listOf("Pinned Settings\nIt comes first in suggestions on an empty prompt\nIt is a ★ favorite in the app selector\n'unpin settings' removes it"),
            run("pin Settings"),
        )
        config.reset(Keys.SUGGEST_IDLE)
        run("unpin Settings")
        assertEquals(
            listOf("Pinned Settings\nIt is a ★ favorite in the app selector\n'unpin settings' removes it"),
            run("pin Settings")
        )
        assertEquals(listOf(s.key), prefs.pinned())
        assertEquals(listOf("Unpinned Settings"), run("unfav Settings"))
        assertEquals(listOf("No app matches 'zzqqxx'"), run("pin zzqqxx"))
    }

    /**
     * `pins` is the pinned apps as one grid, in the order they were pinned, or how to pin one. Settings
     * is pinned first and an app whose name sorts before it second, so a list by name would differ.
     */
    @Test
    fun pinsListsThePinnedAppsInOrder() {
        val s = settings()
        assertEquals(listOf("No pinned apps\n'pin <app>' pins one\nOr long-press an app → Pin"), run("pins"))
        val other = apps.apps.value.firstOrNull {
            !it.hidden && it.pkg != SETTINGS && it.profile.kind == ProfileKind.PERSONAL && it.label.lowercase() < "settings"
        }
        assumeTrue("an app whose name sorts before Settings", other != null)
        run("pin Settings")
        prefs.setPinned(other!!.key, true)
        val listed = lines("pins")
        assertEquals("Settings, ${other.label}", listed[0].text)
        assertEquals(listOf(SETTINGS, other.pkg), gridPackages(listed[0]))
        assertEquals("2 pinned\n'unpin <app>' removes one", listed[1].text)
        assertEquals(run("pins"), run("pin"))
        assertEquals(run("pins"), run("favs"))
        assertEquals(listOf(s.key, other.key), prefs.pinned())
    }

    /**
     * `open` brings the app to the front, counts the launch and says so; `launch` says it on the same
     * line, however often; `info` says it opened the app's page.
     */
    @Test
    fun openLaunchesAnAppAndInfoOpensItsPage() {
        val s = settings()
        val usage = com.mtwabpin.kolahal.data.Stores.APP_USAGE.open(context)
        val launchesBefore = usage.getString("launch:${s.key}", null)
        try {
            shell("am force-stop $SETTINGS")
            val score = prefs.frecency(s.key)
            val launched = lines("open Settings").single()
            assertEquals("Launched Settings", launched.text)
            assertEquals(LogKind.INFO, launched.kind)
            assertEquals(SETTINGS, launched.ctx.pkg)
            // Typed, the line is the command's output, in its group.
            assertEquals(null, launched.ctx.values[LogContext.APART])
            assertTrue("$score, then ${prefs.frecency(s.key)}", prefs.frecency(s.key) > score + 0.5)
            val resumed = Regex("ResumedActivity.{0,120}${Regex.escape(SETTINGS)}/")
            waitUntil(
                "Settings in front",
                ms = 10_000
            ) { resumed.containsMatchIn(shell("dumpsys activity activities")) }
            assertEquals(listOf("Launched Settings"), run("launch Settings"))
            assertEquals(
                1,
                logs.recent(400, afterId = logLines.start).count { it.text == "Launched Settings" })
            // Launched by a tap, it stands apart: a group of its own in the log.
            val before = logs.maxId()
            commands.processor.launch(s)
            assertEquals(
                "1",
                logs.recent(50)
                    .single { it.id > before && it.text == "Launched Settings" }.ctx.values[LogContext.APART]
            )
            assertEquals(listOf("App info: Settings"), run("info Settings"))
            assertEquals(listOf("No app matches 'zzqqxx'"), run("open zzqqxx"))
            assertEquals(listOf("No app matches 'zzqqxx'"), run("launch zzqqxx -p"))
            assertEquals(listOf("No app matches 'zzqqxx'"), run("info zzqqxx"))
        } finally {
            usage.edit().putString("launch:${s.key}", launchesBefore).commit()
        }
    }

    /** `open app:shortcut` names the shortcut it couldn't find, but an app whose own name has a colon opens as itself. */
    @Test
    fun aNameWithAColonIsAnAppBeforeAShortcut() {
        val s = settings()
        val usage = com.mtwabpin.kolahal.data.Stores.APP_USAGE.open(context)
        val launchesBefore = usage.getString("launch:${s.key}", null)
        try {
            val none = lines("open Settings:zzqq").single()
            assertEquals("Settings has no shortcut matching 'zzqq'\n'shortcuts settings' lists them", none.text)
            assertEquals("shortcuts settings", none.ctx.copy)
            assertEquals(listOf("No app matches 'zzqqxx'"), run("open zzqqxx:thing"))
            run("rename Settings = Llat: Panel")
            waitUntil("the new name") { apps.apps.value.single { it.key == s.key }.label == "Llat: Panel" }
            assertEquals(listOf("Launched Llat: Panel"), run("open Llat: Panel"))
        } finally {
            usage.edit().putString("launch:${s.key}", launchesBefore).commit()
        }
    }

    /** A paused profile's app offers to resume it, with the right flag to tap; an app that can't start says why. */
    @Test
    fun anAppThatCantOpenSaysWhatToDo() {
        val me = Process.myUserHandle()
        val component = ComponentName("com.example.kolahal.llat", "com.example.kolahal.llat.Main")
        // As a typed `open` launches: a tap on a paused app asks instead (ResumeProfileTest).
        val typed = AppCommands(context) { _, block -> block() }
        fun launch(app: AppEntry): LogEntry {
            val before = logs.maxId()
            typed.launch(app)
            return logs.recent(50).single { it.id > before && app.label in it.text }
        }

        val work = launch(
            AppEntry(
                "Llat Work",
                component,
                Profile(me, 4242, ProfileKind.WORK, quiet = true)
            )
        )
        assertEquals(LogKind.INFO, work.kind)
        assertEquals("Work profile is paused\nTap to resume it and open Llat Work", work.text)
        assertEquals("open Llat Work -w --resume", work.ctx.values[LogContext.RUN])
        val private = launch(
            AppEntry(
                "Llat Private",
                component,
                Profile(me, 4243, ProfileKind.PRIVATE, quiet = true)
            )
        )
        assertEquals(
            "Private space is locked\nTap to unlock it and open Llat Private",
            private.text
        )
        assertEquals("open Llat Private -s --resume", private.ctx.values[LogContext.RUN])

        val personal = apps.profiles.value.first { it.kind == ProfileKind.PERSONAL }
        val gone = launch(AppEntry("Llat Gone", component, personal))
        assertEquals(LogKind.ERROR, gone.kind)
        assertTrue(gone.text, gone.text.startsWith("Can't launch Llat Gone\n"))
    }

    /** `shortcuts` lists an app's shortcuts, or says Kolahal must be the default launcher to read them. */
    @Test
    fun shortcutsNeedTheDefaultLauncher() {
        settings()
        val listed = lines("shortcuts Settings")
        if (!SetupChecks.isDefaultLauncher(context)) {
            assertEquals(
                listOf("Shortcuts need Kolahal as the home app\n'home' chooses the default launcher"),
                listed.map { it.text })
            assertEquals("home", listed.single().ctx.copy)
        } else if (listed.singleOrNull()?.text != "Settings has no shortcuts") {
            assertTrue(
                listed.toString(),
                listed.all { it.text.startsWith("Settings › ") && it.ctx.values[LogContext.SHORTCUT] != null })
        }
        assertEquals(listOf("No app matches 'zzqqxx'"), run("shortcuts zzqqxx"))
    }

    /** `uninstall` hands the app to Android's uninstall screen and prints nothing itself. */
    @Test
    fun uninstallAsksAndroidToRemoveTheApp() {
        settings()
        val opened = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_DELETE) return null
                opened += intent
                return Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            assertEquals(emptyList<String>(), run("uninstall Settings"))
            assertEquals("package:$SETTINGS", opened.single().dataString)
            assertEquals(listOf("No app matches 'zzqqxx'"), run("uninstall zzqqxx"))
            assertEquals(1, opened.size)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    /** Without usage access `usage` says to allow it, with a tap that opens the page. */
    @Test
    fun usageNeedsAccess() = withUsageAccess("ignore") {
        val denied = lines("usage").single()
        assertEquals("Screen time needs usage access\nTap to allow it", denied.text)
        assertEquals(LogKind.ERROR, denied.kind)
        assertEquals("allow usage", denied.ctx.values[LogContext.RUN])
    }

    /**
     * With usage access, screen time per app, longest first, with a bar each, for a day or up to 30;
     * with none recorded it says so. A fresh emulator often has none: then the test shows as skipped.
     */
    @Test
    fun usageShowsScreenTime() = withUsageAccess("allow") {
        // Every day has data here: which days the emulator keeps is not the test's to pick.
        com.mtwabpin.kolahal.usage.UsageHistory.firstDayForTests =
            { java.time.LocalDate.now().minusDays(40) }
        try {
            screenTimeRows()
        } finally {
            com.mtwabpin.kolahal.usage.UsageHistory.firstDayForTests = null
        }
    }

    private fun screenTimeRows() {
        // "14h 5m", "5m", or "14h" for a whole number of hours.
        val duration = "(\\d+h \\d+m|\\d+h|\\d+m)"
        var listed = false
        for ((typed, said) in listOf(
            "usage" to "today",
            "screentime 7" to "last 7 days",
            "usage 99" to "last 30 days"
        )) {
            val shown = lines(typed)
            val first = com.mtwabpin.kolahal.data.StyledText.plain(shown.first().text)
            if (first.startsWith("No app usage recorded")) {
                assertEquals(typed, 1, shown.size)
                assertEquals(
                    typed,
                    if (said == "today") "No app usage recorded today" else "No app usage recorded in ${
                        said.removePrefix("last ")
                    }",
                    first
                )
                continue
            }
            listed = true
            // Big numbers: the time today, or a day's average and the total.
            val big =
                if (said == "today") "$duration Screen time today" else "$duration A day · $duration In ${
                    said.removePrefix("last ")
                }"
            assertTrue(first, Regex(big).matches(first))
            val rows = shown.drop(1)
            // Up to 12 apps by name, then "Other apps" for the rest when it adds up to a minute.
            val perApp = rows.filter { it.text != "Other apps" }
            assertTrue(typed, perApp.size in 0..12)
            assertTrue(
                typed,
                rows.indexOfFirst { it.text == "Other apps" } in listOf(-1, rows.size - 1))
            assertTrue(
                rows.toString(),
                rows.all { Regex(duration).matches(it.ctx.values[LogContext.DESC].orEmpty()) })
            // Kolahal counts like any app: an app's use is its use. A tap on its line opens it, like the others.
            perApp.filter { it.ctx.pkg == context.packageName }.forEach {
                assertEquals(
                    it.toString(),
                    "com.mtwabpin.kolahal.MainActivity",
                    it.ctx.values["cls"]
                )
            }
            // An app's name, never its package (such as com.samsung.android.incallui).
            assertTrue(
                perApp.toString(),
                perApp.none { Regex("[a-z0-9_]+(\\.[a-z0-9_]+)+").matches(it.text) })
            // A drawn bar on one scale (LogContext.BAR, "0,share,"): the longest row fills its bar.
            val bars = rows.map { it.ctx.values.getValue(LogContext.BAR).split(",")[1].toDouble() }
            assertEquals(typed, 1.0, bars.max(), 0.0)
            assertEquals(typed, bars.take(perApp.size).sortedDescending(), bars.take(perApp.size))
        }
        assumeTrue("no app usage recorded in 30 days, so no list to check", listed)
    }

    /**
     * `usage <app>`: the app's time today, its opens and its longest session; when it was last used;
     * then a line for each of the last 7 days with data and their average. Here every day has data.
     */
    @Test
    fun usageOfOneApp() = withUsageAccess("allow") {
        com.mtwabpin.kolahal.usage.UsageHistory.firstDayForTests =
            { java.time.LocalDate.now().minusDays(40) }
        try {
            val shown = lines("usage settings")
            val label = settings().label
            // "14h 5m", "5m", or "14h" for a whole number of hours.
            val duration = "(\\d+h \\d+m|\\d+h|\\d+m)"
            val first = com.mtwabpin.kolahal.data.StyledText.plain(shown.first().text)
            assertTrue(
                first,
                Regex("$duration ${Regex.escape(label)} today · \\d+ Opens? · $duration Longest").matches(
                    first
                )
            )
            assertEquals(settings().pkg, shown.first().ctx.pkg)
            assertTrue(
                shown[1].text,
                shown[1].text == "In use now" || shown[1].text == "Not used today" || shown[1].text.startsWith(
                    "Last used "
                )
            )
            // A line a day for 7 days, then their average.
            val days = shown.filter { it.ctx.values.containsKey(LogContext.BAR) }
            assertEquals(shown.joinToString("\n") { it.text }, 7, days.size)
            assertTrue(
                shown.last().text,
                Regex("$duration a day · 6 days").matches(shown.last().text)
            )
        } finally {
            com.mtwabpin.kolahal.usage.UsageHistory.firstDayForTests = null
        }
    }

    /**
     * `installs` lists the recorded installs and updates in the order the history keeps them (newest
     * first, as the test writes them: the recording isn't run here), each with its time, or says none
     * are recorded; `updates 1` only the first.
     */
    @Test
    fun installsListsWhatChangedNewestFirst() {
        val store = KvStore(context, "packages")
        val historyBefore = store.get("history")
        try {
            store.set("history", null)
            assertEquals(
                listOf("No app installs, updates or uninstalls recorded yet"),
                run("installs")
            )
            val newer = 1_767_268_800_000L
            val older = newer - 86_400_000L
            store.set(
                "history",
                Json.stringify(
                    listOf(
                        mapOf(
                            "t" to newer,
                            "text" to "Updated Llat One ↑\ncom.example.one\n1.0 → 1.1"
                        ),
                        mapOf("t" to older, "text" to "Installed Llat Two +\ncom.example.two\n2.0"),
                    ),
                ),
            )
            // The day, and the time as the clock setting writes it.
            val clock24 =
                com.mtwabpin.kolahal.data.Config.get(context)[com.mtwabpin.kolahal.data.Keys.CLOCK_24H]
            val fmt = java.text.SimpleDateFormat(
                "${com.mtwabpin.kolahal.data.TimeFormats.DAY} ${
                    com.mtwabpin.kolahal.data.TimeFormats.clock(clock24)
                }", java.util.Locale.getDefault()
            )
            val listed = lines("installs")
            assertEquals(
                listOf(
                    "Updated Llat One ↑\ncom.example.one\n1.0 → 1.1",
                    "Installed Llat Two +\ncom.example.two\n2.0"
                ), listed.map { it.text })
            assertEquals(
                listOf(
                    fmt.format(java.util.Date(newer)),
                    fmt.format(java.util.Date(older))
                ), listed.map { it.ctx.values[LogContext.DESC] })
            assertEquals(listOf("Updated Llat One ↑\ncom.example.one\n1.0 → 1.1"), run("updates 1"))
        } finally {
            store.set("history", historyBefore)
        }
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
    }
}
