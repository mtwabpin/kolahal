// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import android.content.Context
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.settingsApp
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** Home's view model: permission answers, the quick actions and header, gestures, the prompt's keys and suggestions, log line taps and swipes, script runs. */
@RunWith(AndroidJUnit4::class)
class TerminalViewModelTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val logs = LogRepository.get(app)
    private val config = Config.get(app)
    private val scripts = ScriptRepository.get(app)
    private val token = "tvm${System.nanoTime() % 1_000_000}"
    private var before = 0L

    /** Where home notes that its first run's tour was shown. */
    private val launcher = app.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val toured = launcher.contains("intro_shown")

    /** Collects a view model's events; canceled after the test. */
    private val collectors = CoroutineScope(Dispatchers.Default + Job())

    @Before
    fun setUp() {
        // Not a first run: the tour and its welcome lines would land among the lines checked.
        launcher.edit().putBoolean("intro_shown", true).commit()
        // Typing at the prompt types; nothing launches on its own.
        config.set(Keys.LAUNCH_INSTANT, InstantRun.OFF)
        config.set(Keys.LOG_TIPS, "off")
        before = logs.maxId()
    }

    @After
    fun tearDown() {
        try {
            collectors.cancel()
        } finally {
            if (!toured) launcher.edit().remove("intro_shown").commit()
        }
    }

    private fun home() = vms.terminal(app)

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    /** Lines logged since the test began. */
    private fun added(): List<LogEntry> = logs.recent(400).filter { it.id > before }

    /** Waits for the one line added with [text] and returns it. */
    private fun line(text: String): LogEntry {
        waitUntil("a line '$text'") { added().any { it.text == text } }
        return added().single { it.text == text }
    }

    private fun events(vm: TerminalViewModel): List<UiEvent> {
        val seen = CopyOnWriteArrayList<UiEvent>()
        collectors.launch(start = CoroutineStart.UNDISPATCHED) { vm.events.collect { seen += it } }
        return seen
    }

    /** Puts [text] in the prompt, the cursor at its end. */
    private fun TerminalViewModel.typed(text: String) =
        main { onInputChange(TextFieldValue(text, TextRange(text.length))) }

    /** Turning down contacts, calendar, call log or notifications says so, each with a tap to where it's allowed. */
    @Test
    fun deniedPermissionsSayWhereToAllowThem() {
        val vm = home()
        main {
            vm.onContactsPermission(false)
            vm.onCalendarPermission(false)
            vm.onCallLogPermission(false)
            vm.onNotificationPermission(false)
        }
        val contacts = line("Contacts permission denied\nTap to open app settings")
        assertEquals(LogKind.ERROR, contacts.kind)
        assertEquals("allow contacts", contacts.ctx.values[LogContext.RUN])
        val calendar = line("Calendar permission denied\nTap to open app settings")
        assertEquals(LogKind.ERROR, calendar.kind)
        assertEquals("allow calendar", calendar.ctx.values[LogContext.RUN])
        val calls = line("Call log permission denied\nTap to open app settings")
        assertEquals(LogKind.ERROR, calls.kind)
        assertEquals("allow calls", calls.ctx.values[LogContext.RUN])
        val notifications = line("Notifications denied\nTap to open notification settings")
        assertEquals(LogKind.ERROR, notifications.kind)
        assertEquals("allow send-notifications", notifications.ctx.values[LogContext.RUN])
    }

    /** Allowing the calendar or notifications says so; the calendar's line opens the agenda. */
    @Test
    fun allowedPermissionsAreConfirmed() {
        val vm = home()
        main {
            vm.onCalendarPermission(true)
            vm.onNotificationPermission(true)
        }
        val calendar = line("Calendar allowed\nTap to see your agenda")
        assertEquals(LogKind.INFO, calendar.kind)
        assertEquals("agenda", calendar.ctx.values[LogContext.RUN])
        assertEquals(LogKind.INFO, line("Notifications allowed").kind)
    }

    /** A phone with no contact picker gets an error line instead of nothing. */
    @Test
    fun aMissingContactPickerIsReported() {
        val vm = home()
        main { vm.onContactPickerMissing() }
        assertEquals(LogKind.ERROR, line("This phone has no contact picker").kind)
    }

    /** A font that can't be loaded is reported once per run, with a tap to import another. */
    @Test
    fun anUnloadableFontIsReportedOnce() {
        val vm = home()
        val text =
            "Font '$token' can't be loaded\nThe system's monospace font is used\nTap to import a font"
        main {
            vm.onFontUnavailable(token)
            vm.onFontUnavailable(token)
        }
        val reported = line(text)
        assertEquals(LogKind.ERROR, reported.kind)
        assertEquals("font import", reported.ctx.values[LogContext.RUN])
        stays("reported twice") { added().count { it.text == text } == 1 }
    }

    /** Not now on the notification-access question closes it and leaves a line to ask again. */
    @Test
    fun notNowForNotificationAccessLeavesALineToAskAgain() {
        val vm = home()
        main { vm.askNotificationAccess() }
        assertTrue(vm.notificationAccessAsk.value)
        main { vm.answerNotificationAccess(false) }
        assertFalse(vm.notificationAccessAsk.value)
        assertEquals(
            "allow read-notifications",
            line("Notification access is off\nTap to turn it on").ctx.values[LogContext.RUN]
        )
    }

    /**
     * The quick actions list the header's places, top to bottom, the most used last (nearest the
     * thumb), and its entries open their pages or run their commands.
     */
    @Test
    fun quickActionsOpenTheirPlaces() {
        val vm = home()
        val actions = vm.quickActions()
        val labels = actions.map { it.label }
        assertEquals(
            listOf(
                "Plugins",
                "Feeds",
                "Widgets",
                "Apps",
                "Unlocks this week",
                "Network",
                "Battery",
                "Alarms & clock",
                "Notifications",
                "Settings",
            ),
            labels.filter { !it.endsWith(" profile") && it != "Lock screen" },
        )
        // Lock screen, when the build has it, is the first row: the farthest from the thumb.
        if ("Lock screen" in labels) assertEquals("Lock screen", labels.first())
        fun tap(label: String) = main { actions.single { it.label == label }.run() }
        tap("Settings")
        assertEquals(Screen.SETTINGS, vm.screen.value)
        tap("Widgets")
        assertEquals(Screen.WIDGETS, vm.screen.value)
        main { vm.openScreen(Screen.TERMINAL) }
        val seen = events(vm)
        // Feeds opens the Feeds window, every feed's items, beside home.
        tap("Feeds")
        waitUntil("the Feeds window") { UiEvent.OpenWindow(GuiWindow.FEEDS) in seen }
        assertEquals(Screen.TERMINAL, vm.screen.value)
        // Widgets page isn't a quick action: a swipe turns home to it.
        assertFalse("Widgets page" in labels)
        tap("Unlocks this week")
        tap("Apps")
        waitUntil("both commands run") {
            added().filter { it.kind == LogKind.COMMAND }.map { it.text }
                .containsAll(listOf("unlocks 7", "apps"))
        }
    }

    /**
     * A page turn asked from another thread, as a command asks it, reaches home on the main thread. Home's pager
     * starts the turn on the thread the ask reaches it on, and a collector whose dispatcher doesn't move it, as a
     * Compose test's, runs on the thread that emits. Off the main thread, a turn of three pages stopped Compose
     * with "performMeasureAndLayout called during measure layout".
     */
    @Test
    fun aPageTurnIsAskedOnTheMainThread() {
        val vm = home()
        val threads = CopyOnWriteArrayList<Thread>()
        // Unconfined: the collector runs on the thread that emits.
        val inPlace = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            inPlace.launch { vm.widgetsTurns.collect { threads += Thread.currentThread() } }
            // From this thread, which is not the main one, as a command's.
            vm.showWidgetsPage(2)
            waitUntil("the turn asked from another thread") { threads.size == 1 }
            main { vm.showWidgetsPage(1) }
            waitUntil("the turn asked from the main thread") { threads.size == 2 }
            val mainThread = android.os.Looper.getMainLooper().thread
            assertEquals(listOf(mainThread, mainThread), threads.toList())
        } finally {
            inPlace.cancel()
        }
    }

    /** `api` opens the reference over home, and a Home press closes it, as it closes home's sheets and questions. */
    @Test
    fun homeClosesTheReference() {
        val vm = home()
        main { vm.openReference(ScriptLang.LUA) }
        assertEquals(ScriptLang.LUA, vm.reference.value)
        main { vm.onHomePressed() }
        assertNull(vm.reference.value)
    }

    /**
     * A tap on an app opens it while a command holds the queue: only what was typed waits for the command. In one
     * queue, the app would open once the command ends.
     */
    @Test
    fun anAppOpensWhileACommandRuns() {
        val settings = settingsApp()
        val vm = home()
        val done = CountDownLatch(1)
        try {
            vm.io { done.await() }
            main { vm.runCommand("echo $token waits") }
            main { vm.launchApp(settings) }
            waitUntil("the app opens") { added().any { it.text == "Launched Settings" } }
            assertTrue(added().none { "$token waits" in it.text })
            done.countDown()
            waitUntil("the command after it") { added().any { it.text == "$token waits" } }
        } finally {
            done.countDown()
        }
    }

    /**
     * While the pages' window shows over home, the script list follows a save in the editor, a run and a status
     * line. Home is stopped then and reads no log, so without that window's own reads the Plugins page would keep
     * the old code and the old "last run".
     */
    @Test
    fun thePagesFollowEditsAndRunsWhileHomeIsStopped() {
        val s = scripts.create("${token}p", ScriptLang.LUA, "log(1)")
        try {
            val vm = home()
            waitUntil("home has the plugin") { vm.scriptList.value.any { it.id == s.id } }
            fun shown() = vm.scriptList.value.single { it.id == s.id }
            // The pages' window starts, then home behind it stops.
            main {
                vm.onPagesStarted(true)
                vm.onStarted(false)
            }
            val saved = ScriptEdits(app).save(s.id, SaveRequest("log(2)", base = "log(1)"))
            assertTrue("$saved", saved is CodeSave.Done)
            waitUntil("the saved code") { shown().code == "log(2)" }
            // A run as the script process records it: the result, then a signal with no line of its own.
            scripts.recordRun(s.id, "ok $token")
            logs.touch()
            waitUntil("the last run") { shown().lastStatus == "ok $token" }
            // With the pages' window stopped too, nothing is read until one of the two comes back.
            main { vm.onPagesStarted(false) }
            scripts.recordRun(s.id, "later $token")
            logs.touch()
            stays("nothing read") { shown().lastStatus == "ok $token" }
            main { vm.onPagesStarted(true) }
            waitUntil("the run meanwhile") { shown().lastStatus == "later $token" }
        } finally {
            scripts.delete(s.id)
        }
    }

    /** Header taps: the todo count runs `todo`, the gear opens Settings. */
    @Test
    fun headerTapsRunTodoAndOpenSettings() {
        val vm = home()
        main { vm.onHeaderTap(HeaderTarget.TODO) }
        waitUntil("todo run") { added().any { it.kind == LogKind.COMMAND && it.text == "todo" } }
        main { vm.onHeaderTap(HeaderTarget.SETTINGS) }
        assertEquals(Screen.SETTINGS, vm.screen.value)
    }

    /**
     * A command turned off (commands.off) still runs from Kolahal's own header and tap-to-run lines:
     * they need the command, not the app its name opens. A command a script sends is still refused.
     */
    @Test
    fun aCommandTurnedOffStillRunsFromKolahalsOwnButtons() {
        assertTrue(config.set(Keys.COMMANDS_OFF, "todo"))
        val vm = home()
        fun runs() = added().filter { it.kind == LogKind.COMMAND && it.text == "todo" }
        fun printedAfter(id: Long) = added().any { it.id > id && it.kind != LogKind.COMMAND }
        main { vm.onHeaderTap(HeaderTarget.TODO) }
        waitUntil("todo ran from the header") { runs().size == 1 && printedAfter(runs().single().id) }
        val tapLine = logs.add(
            LogKind.INFO,
            "tvm tap to list todos",
            ctx = LogContext.of(LogContext.RUN to "todo")
        )
        main { vm.onTap(logs.byIds(listOf(tapLine)).single()) }
        waitUntil("todo ran from a tap") { runs().size == 2 && printedAfter(runs().last().id) }
        assertTrue(added().none { it.text.startsWith("Command not found") })
        // From a script, it is as if it weren't there.
        main { vm.runCommand("todo", byScript = true) }
        waitUntil("a script's todo is refused") { added().any { it.text.startsWith("Command not found: todo") } }
    }

    /**
     * A command a script sends (launcher.run) is checked again where it runs, with the aliases as they
     * are now: an alias for a sensitive command is refused there, with a line that says so. The script's
     * process checks only without aliases, as it can't see them change.
     */
    @Test
    fun aScriptsCommandHiddenInAnAliasIsRefusedAtHome() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(app)
        prefs.setAlias("${token}wipe", "clear")
        try {
            home()
            app.sendBroadcast(
                android.content.Intent(com.mtwabpin.kolahal.script.HostApi.ACTION_RUN_COMMAND)
                    .setPackage(app.packageName)
                    .putExtra(com.mtwabpin.kolahal.script.HostApi.EXTRA_COMMAND, "${token}wipe"),
            )
            waitUntil("refused") { added().any { it.text == "launcher.run refused '${token}wipe'\nSensitive commands must be typed" } }
            stays("it didn't run") { added().none { it.kind == LogKind.COMMAND && it.text == "${token}wipe" } }
        } finally {
            prefs.setAlias("${token}wipe", null)
        }
    }

    /** The log says when its first read is done, so an empty list then means an empty log (the hint shows only then). */
    @Test
    fun theFirstReadIsMarkedDone() {
        val vm = home()
        waitUntil("read") { vm.rowsLoaded.value }
    }

    /** Tapping a running work profile asks for a second tap, on a line that pauses it. */
    @Test
    fun pausingAProfileAsksForASecondTap() {
        val vm = home()
        val work = Profile(android.os.Process.myUserHandle(), 0L, ProfileKind.WORK, quiet = false)
        main { vm.onProfileTap(work) }
        val ask = line("Tap to pause the work profile")
        assertEquals(LogKind.INFO, ask.kind)
        assertEquals("work off", ask.ctx.values[LogContext.RUN])
    }

    /** Tapping a paused work profile resumes it at once: `work on` runs. */
    @Test
    fun resumingAProfileTakesOneTap() {
        val vm = home()
        val work = Profile(android.os.Process.myUserHandle(), 0L, ProfileKind.WORK, quiet = true)
        main { vm.onProfileTap(work) }
        waitUntil("work on run") { added().any { it.kind == LogKind.COMMAND && it.text == "work on" } }
    }

    /** A gesture set to `quick` opens the quick actions, as `$` does; one set to `none` does nothing; one set to a command runs it. */
    @Test
    fun gesturesOpenTheQuickActionsOrRunTheirCommand() {
        val vm = home()
        val seen = events(vm)
        main { vm.openQuick() }
        waitUntil("the quick actions from \$") { seen.count { it == UiEvent.ShowQuick } == 1 }
        config.set(Keys.GESTURE_SWIPE_UP, "quick")
        main { vm.onGesture(Keys.GESTURE_SWIPE_UP) }
        waitUntil("the quick actions from the gesture") { seen.count { it == UiEvent.ShowQuick } == 2 }
        config.set(Keys.GESTURE_SWIPE_UP, "none")
        main { vm.onGesture(Keys.GESTURE_SWIPE_UP) }
        config.set(Keys.GESTURE_SWIPE_UP, "echo $token")
        main { vm.onGesture(Keys.GESTURE_SWIPE_UP) }
        assertEquals(LogKind.OUTPUT, line(token).kind)
        // Commands run in order: had `none` run anything, its line would be here before the echo's.
        assertEquals(
            listOf("echo $token"),
            added().filter { it.kind == LogKind.COMMAND }.map { it.text })
        assertEquals(2, seen.count { it == UiEvent.ShowQuick })
    }

    /** In `launch.instant all`, typing a command's name runs it once no other command or app starts that way. */
    @Test
    fun aTypedCommandRunsOnceItIsTheOnlyMatch() {
        config.set(Keys.LAUNCH_INSTANT, InstantRun.ALL)
        val vm = home()
        // One letter at a time, as a keyboard types.
        for (n in 1.."his".length) main {
            vm.onInputChange(
                TextFieldValue(
                    "his".take(n),
                    TextRange(n)
                )
            )
        }
        assertEquals("", vm.input.text)
        waitUntil("history run") { added().any { it.kind == LogKind.COMMAND && it.text == "history" } }
    }

    /**
     * In `launch.instant all`, a whole `gui <page>` runs without Enter, though `gui` is sensitive: not
     * while the page is still being typed, and not for a page turned off (commands.off).
     */
    @Test
    fun aWholeGuiPageRunsWithoutEnter() {
        config.set(Keys.LAUNCH_INSTANT, InstantRun.ALL)
        val vm = home()
        val sent = events(vm)
        try {
            for (n in 1..<"gui todo".length) {
                vm.typed("gui todo".take(n))
                assertEquals("gui todo".take(n), vm.input.text)
            }
            vm.typed("gui todo")
            assertEquals("", vm.input.text)
            waitUntil("gui todo run") { added().any { it.kind == LogKind.COMMAND && it.text == "gui todo" } }
            waitUntil("the todo window") { UiEvent.OpenWindow(GuiWindow.TODO) in sent }
            assertTrue(config.set(Keys.COMMANDS_OFF, "plugins"))
            vm.typed("gui plugins")
            assertEquals("gui plugins", vm.input.text)
        } finally {
            config.set(Keys.COMMANDS_OFF, "")
            main { vm.openScreen(Screen.TERMINAL) }
        }
    }

    /** `log only` suggests where the log's lines came from. */
    @Test
    fun logOnlySuggestsTheLogsSources() {
        logs.add(LogKind.OUTPUT, "$token from a source", source = token)
        val vm = home()
        waitUntil("the source suggested") {
            vm.suggestions("log only ${token.dropLast(1)}")
                .any { it is Suggestion.Completion && it.replacement == "log only $token" }
        }
    }

    /**
     * A feed added outside the terminal (the Feeds screen writes no log line) is suggested for
     * `feed rm` too: the suggestions read the same lists as the widget cards, at each write.
     */
    @Test
    fun aFeedAddedOnTheFeedsScreenIsSuggested() {
        val vm = home()
        val (feed, _) = com.mtwabpin.kolahal.feeds.FeedSubscriptions(app)
            .subscribe("http://127.0.0.1:9/$token", com.mtwabpin.kolahal.feeds.FeedScheduler.DEFAULT_INTERVAL_MIN)
        try {
            waitUntil("the feed suggested") {
                vm.suggestions("feed rm ")
                    .any { it is Suggestion.Completion && it.replacement.startsWith("feed rm ${feed.id}") }
            }
        } finally {
            com.mtwabpin.kolahal.feeds.FeedSubscriptions(app).remove(feed.id)
        }
    }

    /** The header counts a todo written past the terminal (a card's checkbox, a script) too. */
    @Test
    fun theHeaderCountsATodoWrittenElsewhere() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(app)
        val vm = home()
        waitUntil("the todos read") { vm.todoCount.value == todos.all().count { !it.done } }
        val before = vm.todoCount.value
        val id = todos.add("$token todo")
        try {
            waitUntil("one more open todo") { vm.todoCount.value == before + 1 }
        } finally {
            todos.remove(id)
        }
    }

    /** A script started by name (the script sheet's Run) runs and says so. */
    @Test
    fun aScriptRunsByName() {
        val name = "${token}named"
        val s = scripts.create(name, ScriptLang.LUA, "log(\"$token by name\")")
        try {
            val vm = home()
            main { vm.runScriptNamed(name) }
            assertEquals(name, line("Running $name…").ctx.values[LogContext.SCRIPT])
            waitUntil(
                "its output",
                ms = 15_000
            ) { added().any { it.text == "$token by name" && it.source == name } }
        } finally {
            ScriptScheduler.cancel(app, s.id)
            scripts.delete(s.id)
        }
    }

    /** Without the accessibility service, a lock gesture explains once, not on every double-tap. */
    @Test
    fun aLockGestureWithoutTheServiceExplainsOnce() {
        assumeFalse(
            "the lock service is on: the gesture would lock the screen",
            com.mtwabpin.kolahal.gesture.LockService.isEnabled(app)
        )
        val vm = home()
        config.set(Keys.GESTURE_DOUBLE_TAP, "lock")
        main {
            vm.onGesture(Keys.GESTURE_DOUBLE_TAP)
            vm.onGesture(Keys.GESTURE_DOUBLE_TAP)
        }
        fun errors() = added().count { it.kind == LogKind.ERROR }
        waitUntil("the explanation") { errors() == 1 }
        stays("explained twice") { errors() == 1 }
    }

    /** The touch key bar's arrows, Home, End, space and backspace edit the prompt as a keyboard does. */
    @Test
    fun keyBarKeysEditThePrompt() {
        val vm = home()
        vm.typed("ac")
        main { vm.onKeyBar(KeyBarKey.LEFT) }
        assertEquals(1, vm.input.selection.end)
        main { vm.insert("b") }
        assertEquals(TextFieldValue("abc", TextRange(2)), vm.input)
        main { vm.onKeyBar(KeyBarKey.HOME) }
        assertEquals(0, vm.input.selection.end)
        // Backspace at the start has nothing to delete.
        main { vm.onKeyBar(KeyBarKey.BKSP) }
        assertEquals(TextFieldValue("abc", TextRange(0)), vm.input)
        main {
            vm.onKeyBar(KeyBarKey.END)
            vm.onKeyBar(KeyBarKey.RIGHT)
        }
        assertEquals(3, vm.input.selection.end)
        main {
            vm.onKeyBar(KeyBarKey.BKSP)
            vm.onKeyBar(KeyBarKey.SPACE)
        }
        assertEquals(TextFieldValue("ab ", TextRange(3)), vm.input)
        // A selection goes whole.
        main { vm.onInputChange(TextFieldValue("abcd", TextRange(1, 3))) }
        main { vm.deleteBackward() }
        assertEquals(TextFieldValue("ad", TextRange(1)), vm.input)
        main { vm.onKeyBar(KeyBarKey.ESC) }
        assertEquals("", vm.input.text)
    }

    /** An alias typed as the first word, then a space, becomes what it stands for; elsewhere it stays. */
    @Test
    fun anAliasExpandsWhenASpaceFollowsIt() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(app)
        prefs.setAlias("tvab", "echo expanded")
        try {
            val vm = home()
            // From the keyboard.
            vm.typed("tvab")
            vm.typed("tvab ")
            assertEquals(TextFieldValue("echo expanded ", TextRange(14)), vm.input)
            // From the key bar's space.
            main { vm.onKeyBar(KeyBarKey.ESC) }
            vm.typed("tvab")
            main { vm.onKeyBar(KeyBarKey.SPACE) }
            assertEquals("echo expanded ", vm.input.text)
            // Tab on its suggestion.
            main { vm.onKeyBar(KeyBarKey.ESC) }
            vm.typed("tva")
            main { vm.onKeyBar(KeyBarKey.TAB) }
            assertEquals("echo expanded ", vm.input.text)
            // Not as a later word, and not when pasted whole.
            main { vm.onKeyBar(KeyBarKey.ESC) }
            vm.typed("echo tvab")
            vm.typed("echo tvab ")
            assertEquals("echo tvab ", vm.input.text)
            main { vm.onKeyBar(KeyBarKey.ESC) }
            vm.typed("tvab ")
            assertEquals("tvab ", vm.input.text)
        } finally {
            prefs.setAlias("tvab", null)
        }
    }

    /** The key bar's keyboard key opens the keyboard on the prompt. */
    @Test
    fun theKeyboardKeyFocusesThePrompt() {
        val vm = home()
        val seen = events(vm)
        main { vm.onKeyBar(KeyBarKey.KBD) }
        waitUntil("the prompt focused") { UiEvent.FocusPrompt in seen }
    }

    /** ↑ walks back through the commands run, newest first; ↓ walks forward again and ends on what was being typed. */
    @Test
    fun historyKeysWalkBackAndReturnToTheDraft() {
        val vm = home()
        logs.add(LogKind.COMMAND, "echo $token-1")
        val newest = logs.add(LogKind.COMMAND, "echo $token-2")
        waitUntil("the commands loaded") { vm.entries.value.any { it.id == newest } }
        vm.typed("dr")
        main { vm.onKeyBar(KeyBarKey.UP) }
        assertEquals("echo $token-2", vm.input.text)
        main { vm.onKeyBar(KeyBarKey.UP) }
        assertEquals("echo $token-1", vm.input.text)
        main { vm.onKeyBar(KeyBarKey.DOWN) }
        assertEquals("echo $token-2", vm.input.text)
        main { vm.onKeyBar(KeyBarKey.DOWN) }
        assertEquals("dr", vm.input.text)
        main { vm.onKeyBar(KeyBarKey.DOWN) }
        assertEquals("dr", vm.input.text)
    }

    /** Tab puts the first suggestion in the prompt: the command that opens an app, or the line a completion makes. */
    @Test
    fun tabTakesTheFirstSuggestion() {
        val vm = home()
        for (text in listOf("ech", "config se", "open sett")) {
            vm.typed(text)
            val expected = when (val first = vm.suggestions(text).first()) {
                is Suggestion.App -> first.line
                is Suggestion.Completion -> first.replacement
            }
            main { vm.onKeyBar(KeyBarKey.TAB) }
            assertEquals(TextFieldValue(expected, TextRange(expected.length)), vm.input)
        }
        // Not `Settings` alone, which is a command and opens Kolahal's own settings.
        settingsApp()
        assertTrue(vm.input.text, vm.input.text.startsWith("open "))
    }

    /** A font file that can't be read is reported, on the page and in the log, and the font stays as it was. */
    @Test
    fun aFontThatCantBeReadIsReported() {
        val vm = home()
        main {
            vm.importFont(
                android.net.Uri.fromFile(
                    java.io.File(
                        app.cacheDir,
                        "$token-missing.ttf"
                    )
                )
            )
        }
        waitUntil("the notice") { vm.notice.value?.text?.startsWith("font import failed: ") == true }
        assertEquals(LogKind.ERROR, line(vm.notice.value!!.text).kind)
        assertNotEquals(FontFiles.CUSTOM, config[Keys.FONT])
    }

    /** Enter in a `/` search hides the keyboard and keeps the search: nothing runs. */
    @Test
    fun enterInALogSearchKeepsTheSearch() {
        val vm = home()
        val seen = events(vm)
        vm.typed("/$token")
        main { vm.onKeyBar(KeyBarKey.ENTER) }
        assertEquals("/$token", vm.input.text)
        waitUntil("the keyboard hidden") { UiEvent.HideKeyboard in seen }
        stays("a command ran") { added().none { it.kind == LogKind.COMMAND } }
    }

    /** A swiped-away line goes from the log and comes back with Undo. */
    @Test
    fun aSwipedLineComesBackWithUndo() {
        val vm = home()
        val id = logs.add(LogKind.OUTPUT, "$token swiped")
        waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
        val entry = vm.entries.value.single { it.id == id }
        main { vm.swipeDelete(entry) }
        waitUntil("the line deleted") { added().none { it.id == id } }
        waitUntil("its Undo") { vm.undo.value?.text == "Line deleted" }
        main { vm.undo() }
        assertNull(vm.undo.value)
        waitUntil("the line back") { added().any { it.id == id && it.text == "$token swiped" } }
    }

    /** A line that can't be deleted, as with a full storage, stays: no Undo is offered, and home hears of it. */
    @Test
    fun aLineThatCantBeDeletedOffersNoUndo() {
        val vm = home()
        val seen = events(vm)
        val id = logs.add(LogKind.OUTPUT, "$token kept")
        waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
        val entry = vm.entries.value.single { it.id == id }
        val db = Db.get(app).writableDatabase
        db.execSQL("CREATE TEMP TRIGGER keep_line BEFORE DELETE ON logs WHEN OLD.id = $id BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
        try {
            main { vm.swipeDelete(entry) }
            waitUntil("home hears of it") { UiEvent.NotDeleted(1) in seen }
            assertNull(vm.undo.value)
            // The same with lines picked together.
            main { vm.picked.start(entry); vm.picked.delete() }
            waitUntil("home hears of it again") { seen.count { it == UiEvent.NotDeleted(1) } == 2 }
            assertNull(vm.undo.value)
            assertTrue(added().any { it.id == id })
        } finally {
            db.execSQL("DROP TRIGGER IF EXISTS keep_line")
        }
    }

    /** A fresh screen hides the lines above it; showing them again brings them back. */
    @Test
    fun hiddenLinesComeBackWithShowHidden() {
        // Showing them again shows every hidden line, so only from a log with none hidden.
        assumeTrue("lines were hidden already", logs.hiddenCount() == 0)
        val vm = home()
        val id = logs.add(LogKind.OUTPUT, "$token hidden")
        waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
        try {
            main { vm.freshScreen() }
            waitUntil("the line hidden") { logs.isHidden(id) }
            waitUntil("home counts it") { vm.hiddenLines.value > 0 }
            vm.showHidden()
            waitUntil("the line back") { !logs.isHidden(id) }
        } finally {
            logs.unhide()
        }
    }

    /** A search result that's gone by the time it's shown doesn't stay a pending jump. */
    @Test
    fun aJumpToALineThatIsGoneIsDropped() {
        val vm = home()
        val id = logs.add(LogKind.OUTPUT, "$token gone")
        waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
        val entry = vm.entries.value.single { it.id == id }
        logs.delete(id)
        main { vm.showInLog(entry) }
        waitUntil("the jump asked for") { vm.jumpTo.value == id }
        waitUntil("the jump dropped") { vm.jumpTo.value == null }
    }

    /** The editor's Run saves the code, runs it, says so, and its lines come back for the editor. */
    @Test
    fun runningFromTheEditorSavesAndRuns() {
        val name = "${token}run"
        val s = scripts.create(name, ScriptLang.LUA, "log(1)")
        try {
            val editor = vms.scriptEditor(app)
            main { editor.open(s.id, null) }
            waitUntil("the script read") { editor.script.value?.id == s.id }
            val since = System.currentTimeMillis()
            val code = "log(\"$token ran\")"
            val result = runBlocking { editor.files.run(FilesToSave(SaveRequest(code, base = "log(1)")), emptyList(), null).result }
            assertTrue("$result", result is CodeSave.Done)
            assertEquals(code, scripts.byId(s.id)!!.code)
            assertEquals(name, line("Running $name…").ctx.values[LogContext.SCRIPT])
            waitUntil("its output", ms = 15_000) {
                runBlocking { editor.runLines(since) }.any { it.text == "$token ran" }
            }
        } finally {
            ScriptScheduler.cancel(app, s.id)
            scripts.delete(s.id)
        }
    }

    /** Settings, Feeds and Scripts are tabs: switching replaces the page, so Back goes home. */
    @Test
    fun switchingTabsReplacesThePage() {
        val vm = home()
        main {
            vm.openScreen(Screen.SETTINGS)
            vm.switchTab(Screen.FEEDS)
        }
        assertEquals(Screen.FEEDS, vm.screen.value)
        main { vm.closeScreen() }
        assertEquals(Screen.TERMINAL, vm.screen.value)
    }

    /**
     * Shaders opened from a Settings page (Look & feel's wallpaper) returns there on Back; after a switch
     * to another tab, Back goes home, as from any tab.
     */
    @Test
    fun shadersFromAPageReturnsThereUntilATabSwitch() {
        val vm = home()
        main {
            vm.openScreen(Screen.SETTINGS)
            vm.settingsCategory.value = "look"
            vm.openScreen(Screen.SHADERS)
            vm.closeScreen()
        }
        assertEquals(Screen.SETTINGS, vm.screen.value)
        assertEquals("look", vm.settingsCategory.value)
        main {
            vm.openScreen(Screen.SHADERS)
            vm.switchTab(Screen.SCRIPTS)
            vm.closeScreen()
        }
        assertEquals(Screen.TERMINAL, vm.screen.value)
    }

    /** What commands ask of the screen (a permission, a picker) goes to it as the matching event. */
    @Test
    fun requestsGoToTheScreen() {
        val vm = home()
        val seen = events(vm)
        main {
            vm.requestContactsPermission()
            vm.requestCalendarPermission()
            vm.requestCallLogPermission()
            vm.requestNotificationPermission()
            vm.pickScriptFolder()
            vm.requestFontImport()
            vm.pickContact { }
        }
        val asked = listOf(
            UiEvent.RequestContactsPermission,
            UiEvent.RequestCalendarPermission,
            UiEvent.RequestCallLogPermission,
            UiEvent.RequestNotificationPermission,
            UiEvent.PickScriptFolder,
            UiEvent.PickFont,
            UiEvent.PickContact,
        )
        waitUntil("every request in $seen") { seen.toList() == asked }
    }

    /**
     * Home from Arrange widgets, home's other screen, clears the prompt, lands on the terminal, and
     * leaves one arrival for it to pick up. The pages' window, which isn't home, keeps its page.
     */
    @Test
    fun homeFromAnotherPageLeavesAnArrival() {
        val vm = home()
        vm.typed("half typed")
        main {
            vm.openScreen(Screen.SETTINGS)
            vm.openScreen(Screen.WIDGETS)
            vm.onHomePressed()
        }
        assertEquals(Screen.TERMINAL, vm.screen.value)
        assertEquals(Screen.SETTINGS, vm.page.value?.screen)
        assertEquals("", vm.input.text)
        assertNotNull(vm.consumeArrival())
        assertNull(vm.consumeArrival())
    }

    /** An Undo not taken goes after a few seconds, and the swiped line stays deleted. */
    @Test
    fun anUndoNotTakenExpires() {
        val vm = home()
        val id = logs.add(LogKind.OUTPUT, "$token expires")
        waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
        val entry = vm.entries.value.single { it.id == id }
        main { vm.swipeDelete(entry) }
        waitUntil("its Undo") { vm.undo.value?.text == "Line deleted" }
        waitUntil("the Undo gone", ms = 12_000) { vm.undo.value == null }
        assertTrue(added().none { it.id == id })
    }

    /**
     * In `launch.instant all` a tapped command line runs again, unless it's sensitive (`echo`): that
     * one goes to the prompt, and its long-press Run again runs it.
     */
    @Test
    fun aCommandLineRunsAgain() {
        config.set(Keys.LAUNCH_INSTANT, InstantRun.ALL)
        val vm = home()
        val unlocks = logs.add(LogKind.COMMAND, "unlocks 2")
        val echo = logs.add(LogKind.COMMAND, "echo $token again")
        waitUntil("the lines shown") {
            vm.entries.value.map { it.id }.containsAll(listOf(unlocks, echo))
        }
        main { vm.onTap(vm.entries.value.single { it.id == unlocks }) }
        waitUntil("run by the tap") { added().count { it.kind == LogKind.COMMAND && it.text == "unlocks 2" } == 2 }
        val entry = vm.entries.value.single { it.id == echo }
        main { vm.onTap(entry) }
        assertEquals("echo $token again", vm.input.text)
        main { vm.actionsFor(entry).single { it.label == "Run again" }.run() }
        assertEquals(LogKind.OUTPUT, line("$token again").kind)
        assertEquals("", vm.input.text)
    }

    /** A script's error line opens the script's editor window at that line; the code stays as it is. */
    @Test
    fun aScriptErrorOpensTheEditorAtItsLine() {
        val name = "${token}err"
        val s = scripts.create(name, ScriptLang.LUA, "log(1)\nlog(2)\nerror(3)")
        try {
            val vm = home()
            val seen = events(vm)
            val id = logs.add(
                LogKind.ERROR,
                "$token failed",
                source = name,
                ctx = LogContext.of(LogContext.SCRIPT to name, LogContext.LINE to "3")
            )
            waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
            main { vm.onTap(vm.entries.value.single { it.id == id }) }
            waitUntil("the editor asked for") { UiEvent.OpenScriptEditor(s.id, 3) in seen }
            assertEquals("log(1)\nlog(2)\nerror(3)", scripts.byId(s.id)!!.code)
        } finally {
            scripts.delete(s.id)
        }
    }

    /** A todo line's Mark done marks that todo done. */
    @Test
    fun aTodoLineMarksItsTodoDone() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(app)
        val todo = todos.add("$token todo")
        try {
            val vm = home()
            val id = logs.add(
                LogKind.OUTPUT,
                "$token todo",
                ctx = LogContext.of(LogContext.TODO to todo.toString())
            )
            waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
            main {
                vm.actionsFor(vm.entries.value.single { it.id == id })
                    .single { it.label == "Mark done" }.run()
            }
            waitUntil("the todo done") { todos.all().single { it.id == todo }.done }
        } finally {
            todos.remove(todo)
        }
    }

    /**
     * A tap on a todo line, as `todo` prints it, still ticks the todo:
     * only the Todo page and the Todos card moved ticking to the checkbox and the dot.
     */
    @Test
    fun aTapOnATodoLineStillTicksIt() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(app)
        val todo = todos.add("$token tap todo")
        try {
            val vm = home()
            val id = logs.add(
                LogKind.OUTPUT,
                "[ ] $token tap todo",
                ctx = LogContext.of(
                    LogContext.RUN to "todo toggle #$todo",
                    LogContext.TODO to todo.toString(),
                    LogContext.TODO_DONE to "0",
                ),
            )
            waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
            main { vm.onTap(vm.entries.value.single { it.id == id }) }
            waitUntil("the todo done") { todos.all().single { it.id == todo }.done }
        } finally {
            todos.remove(todo)
        }
    }

    /** `todo rm`, `notes rm` and `remind rm` suggest the items there are, by number. */
    @Test
    fun removingSuggestsTheItemsThereAre() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(app)
        val notes = com.mtwabpin.kolahal.productivity.NoteStore.get(app)
        val reminders = com.mtwabpin.kolahal.productivity.ReminderStore.get(app)
        val todo = todos.add("$token todo")
        val note = notes.add("$token note")
        val reminder = reminders.add(System.currentTimeMillis() + 3_600_000L, "$token reminder")
        try {
            val vm = home()
            for ((line, item) in listOf(
                "todo rm $token" to "todo",
                "notes rm $token" to "note",
                "remind rm $token" to "reminder"
            )) {
                waitUntil("'$line' suggests the $item") {
                    vm.suggestions(line).any { it.label.endsWith(". $token $item") }
                }
            }
        } finally {
            todos.remove(todo)
            notes.remove(note)
            reminders.remove(reminder.id)
        }
    }

    /**
     * Enter runs the highlighted row: `help torc` runs `help torch`, and that is the line the log and the
     * history keep. Entered at once, before any suggestion was asked for. A line nothing fits runs as typed.
     */
    @Test
    fun enterRunsTheValueOnlyOneFits() {
        val vm = home()
        vm.typed("help torc")
        main { vm.submit() }
        waitUntil("help torch run") { added().any { it.kind == LogKind.COMMAND && it.text == "help torch" } }
        assertTrue(added().none { it.kind == LogKind.COMMAND && it.text == "help torc" })
        vm.typed("help zqx$token")
        main { vm.submit() }
        waitUntil("help as typed") { added().any { it.kind == LogKind.COMMAND && it.text == "help zqx$token" } }
    }
}
