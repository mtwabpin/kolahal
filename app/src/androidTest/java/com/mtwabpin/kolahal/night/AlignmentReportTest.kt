// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.PictureTool
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.OneFileEdits
import com.mtwabpin.kolahal.terminal.PictureAsks
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.RuleDraft
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DayPickDialog
import com.mtwabpin.kolahal.ui.PageContent
import com.mtwabpin.kolahal.ui.TimePickDialog
import com.mtwabpin.kolahal.ui.agenda.AgendaScreen
import com.mtwabpin.kolahal.ui.editor.ScriptEditor
import com.mtwabpin.kolahal.ui.feeds.FeedReaderScreen
import com.mtwabpin.kolahal.ui.forms.FormSheet
import com.mtwabpin.kolahal.ui.home.LaterPickSheet
import com.mtwabpin.kolahal.ui.home.LockAccessDialog
import com.mtwabpin.kolahal.ui.home.NotificationAccessDialog
import com.mtwabpin.kolahal.ui.home.OverlayAccessDialog
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.notes.NotesScreen
import com.mtwabpin.kolahal.ui.pictures.MakePicturesHost
import com.mtwabpin.kolahal.ui.reminders.EditReminderSheet
import com.mtwabpin.kolahal.ui.reminders.Moment
import com.mtwabpin.kolahal.ui.reminders.MoreSheet
import com.mtwabpin.kolahal.ui.reminders.PastActionsSheet
import com.mtwabpin.kolahal.ui.reminders.PickSheet
import com.mtwabpin.kolahal.ui.reminders.RemindAgainSheet
import com.mtwabpin.kolahal.ui.reminders.ReminderActionsSheet
import com.mtwabpin.kolahal.ui.reminders.ReminderHelpSheet
import com.mtwabpin.kolahal.ui.reminders.RemindersScreen
import com.mtwabpin.kolahal.ui.rules.RuleActionsSheet
import com.mtwabpin.kolahal.ui.rules.RuleSheet
import com.mtwabpin.kolahal.ui.rules.RulesScreen
import com.mtwabpin.kolahal.ui.scripts.AccessDialog
import com.mtwabpin.kolahal.ui.scripts.NewScriptDialog
import com.mtwabpin.kolahal.ui.scripts.OptionDialog
import com.mtwabpin.kolahal.ui.scripts.SecretDialog
import com.mtwabpin.kolahal.ui.settings.ABOUT_PAGE
import com.mtwabpin.kolahal.ui.settings.CRASHES_PAGE
import com.mtwabpin.kolahal.ui.settings.FOLDERS_PAGE
import com.mtwabpin.kolahal.ui.settings.HAPTICS_PAGE
import com.mtwabpin.kolahal.ui.settings.TABLES_PAGE
import com.mtwabpin.kolahal.ui.settings.allCategories
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.todo.TodoScreen
import com.mtwabpin.kolahal.ui.totp.AddSheet
import com.mtwabpin.kolahal.ui.totp.ExportPasswordDialog
import com.mtwabpin.kolahal.ui.totp.PlainExportDialog
import com.mtwabpin.kolahal.ui.totp.RenameDialog
import com.mtwabpin.kolahal.ui.totp.TotpActions
import com.mtwabpin.kolahal.ui.totp.TotpPhase
import com.mtwabpin.kolahal.ui.totp.TotpScreen
import com.mtwabpin.kolahal.ui.totp.TotpUi
import com.mtwabpin.kolahal.ui.usage.UsageScreen
import com.mtwabpin.kolahal.ui.widgets.PageOptionsSheet
import com.mtwabpin.kolahal.ui.widgets.WidgetsScreen
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.withUsageAccess
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import com.mtwabpin.kolahal.rules.Rule as KolahalRule
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Measures where things stand on every page, sheet and dialog it can open, to find what is a little off a line the rest is
 * on. A tool, not a check: it fails only when it measured nothing, and without its argument it is skipped.
 *
 *     tools/device-tests.sh --emulators 1 --keep --class com.mtwabpin.kolahal.night.AlignmentReportTest --arg align=all
 *     adb -s emulator-5554 pull /sdcard/Android/data/com.mtwabpin.kolahal.debug/files/alignment
 *
 * - `--arg align=Todo,Settings`: only the stops whose name has one of these words.
 * - `--arg fonts=1`: the font sizes, `1,1.5` without it.
 * - `--arg theme=nord`: another theme than the default, and `--arg light=1` its light version.
 *
 * Each stop is the default theme, dark, in the emulator's own window: first the pages with nothing on them, then all of them with
 * content. A long page is measured a screen at a time. It writes to `files/alignment`:
 * - `<font>-<stop>[-<screen>].png`: a picture of the screen.
 * - `bounds.tsv`: every text, icon, switch, box (a card, a chip, a filled button) and control of each picture, in dp from the
 *   screen's top left. A text's sides are its letters', not its box's.
 * - `marks.tsv`: what is 1 to 12 dp from a line that others on the same picture share ([Lines]).
 * - `columns.tsv`: how many things start and end at each dp, per picture, to compare pages with one another.
 * - `missed.tsv`: what it couldn't open, and why.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class AlignmentReportTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val windows = NoOtherApps()
    @get:Rule(order = -7) val data = DataKept()
    @get:Rule(order = -6) val lines = LogLinesSince()
    @get:Rule(order = -5) val phone = PhoneKept()
    @get:Rule(order = -2) val shaders = InstalledShaders()
    @get:Rule(order = -1) val configReset = ConfigReset()
    @get:Rule val vms = TestViewModels()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val asked = argument("align")
    private val widgets by lazy { TestScriptWidgets(PREFIX) }
    private val out by lazy { checkNotNull(app.getExternalFilesDir("alignment")) { "no external files" } }
    private val crash = File(app.filesDir, "crash/20261224-101500-crash.txt")
    private var measured = 0

    /** The window of the page that shows, apart from those of its sheets, dialogs and menus. */
    private var decor: View? = null

    /** Something to show: a page, or a sheet or dialog alone. [wait]: real time for what it reads from the internet. */
    private class Stop(val name: String, val wait: Long = 0, val before: () -> Unit = {}, val content: @Composable () -> Unit)

    /**
     * What to do on the [stop] of this name once it shows, one after the other: each is a word, description or test tag of
     * something to tap, or to hold with [HOLD] before it. What comes up is measured as a picture of its own.
     */
    private class Way(val stop: String, vararg val taps: String)

    @Before
    fun setUp() {
        assumeTrue("run it with --arg align=all", asked != null)
        out.listFiles()?.forEach { it.deleteRecursively() }
        File(out, "bounds.tsv").writeText("picture\twindow\tkind\twhat\tleft\ttop\tright\tbottom\twidth\theight\tbaseline\n")
        File(out, "marks.tsv").writeText("picture\twindow\tside\tat\toff\tthe line\tothers on it\tkind\twhat\ttop\n")
        File(out, "columns.tsv").writeText("picture\twindow\tside\tat\tthings\tsuch as\n")
        File(out, "missed.tsv").writeText("picture\twhy\n")
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @After
    fun tearDown() {
        if (asked == null) return
        widgets.close()
        crash.delete()
    }

    @Test
    @PictureTool
    fun everythingIsMeasured() = withUsageAccess("allow") {
        // The rows of these tables are put back after ([DataKept]).
        val db = Db.get(app).writableDatabase
        listOf("todos", "notes", "reminders", ReminderStore.PAST).forEach { db.delete(it, null, null) }
        val vm = vms.terminal(app)
        val pages = pages(vm)
        for (stop in pages.filter { it.name in EMPTY }) visit(stop, "empty", 1f, emptyList())
        fill(vm)
        val fonts = argument("fonts")?.split(",")?.mapNotNull { it.trim().toFloatOrNull() } ?: listOf(1f, 1.5f)
        for (font in fonts) for (stop in pages(vm) + windows() + sheets()) visit(stop, "$font", font, WAYS.filter { it.stop == stop.name })
        check(measured > 0) { "nothing was measured: ${File(out, "missed.tsv").readText()}" }
    }

    // What there is to show.

    private fun pages(vm: TerminalViewModel): List<Stop> {
        val screens = Screen.entries.filter { it != Screen.TERMINAL && it != Screen.PLUGIN_PAGE && (it != Screen.PICTURE || Shaders.supported) }.map { screen ->
            Stop(
                "Page ${screen.name}",
                wait = when (screen) {
                    Screen.GET_SCRIPTS -> 10_000
                    // The list of shaders and the phone's answers are read on other threads.
                    Screen.SHADERS, Screen.SETUP -> 3_000
                    else -> 0
                },
                before = {
                    vm.settingsCategory.value = null
                    vm.themeBuilderName.value = null
                    vm.headerModule.value = "time"
                    vm.widgetSettingsKey.value = widgets.key(PREFIX + "card")
                    vm.pluginData.value = ScriptRepository.get(app).byName(PREFIX + "data")?.id
                    PictureRequest.ask("pond")
                    if (screen == Screen.SETUP) vm.refreshSetup()
                },
            ) { if (screen == Screen.WIDGETS) WidgetsScreen(vm, onReAdd = { _, _ -> }) else PageContent(vm, screen, onPickWidget = {}) }
        }
        val ids = allCategories().map { it.id } + listOf(ABOUT_PAGE, CRASHES_PAGE, HAPTICS_PAGE, FOLDERS_PAGE, TABLES_PAGE)
        val settings = ids.distinct().map { id ->
            Stop("Settings $id", before = { vm.settingsCategory.value = id }) { PageContent(vm, Screen.SETTINGS, onPickWidget = {}) }
        }
        return screens + settings + ownWindows()
    }

    private fun ownWindows(): List<Stop> {
        val notes = vms.notes(app)
        val todo = vms.todo(app)
        val reminders = vms.reminders(app)
        val rules = vms.rules(app)
        return listOf(
            // A note or a todo left open by the way before is closed first: the view model is the same.
            Stop("Notes", before = { notes.actions.close() }) { NotesScreen(notes, onClose = {}) },
            Stop("Todo", before = { todo.closeTodo() }) { TodoScreen(todo, onClose = {}) },
            Stop("Reminders") { RemindersScreen(reminders, onClose = {}) },
            Stop("Agenda") { AgendaScreen(onClose = {}, onAllow = {}) },
            Stop("Rules", before = { rules.close() }) { RulesScreen(rules, onClose = {}) },
            Stop("Feeds") { FeedReaderScreen(null, onClose = {}, onSettings = {}) },
            codes("2FA", 0),
        )
    }

    /** The 2FA list with [count] accounts. */
    private fun codes(name: String, count: Int): Stop {
        val ui = TotpUi()
        val actions = object : TotpActions {}
        return Stop(name, before = {
            ui.phase = TotpPhase.Open
            ui.accounts = (1..count).map(::account)
        }) { TotpScreen(ui, actions) }
    }

    private fun account(n: Int) = TotpAccount("n$n", "Service $n", "me@example.com", ByteArray(20) { (it * n + 1).toByte() })

    private fun windows(): List<Stop> {
        val notice = TotpUi().apply { phase = TotpPhase.Beta }
        val actions = object : TotpActions {}
        val homes = listOf("gui", "tty").map { style ->
            val vm = vms.terminal(app)
            Stop("Home $style", before = { config.set(Keys.HOME_STYLE, style) }) { TerminalScreen(vm) }
        }
        return listOf(
            Stop("Usage", wait = 2_000, before = { config.reset(Keys.HOME_STYLE) }) { UsageScreen(onClose = {}) },
            Stop("2FA notice") { TotpScreen(notice, actions) },
            codes("2FA codes", 6),
            Stop("Editor") {
                val script = Script(1, "weather", ScriptLang.LUA, "-- @title Weather\nlocal t = http.get('https://api.example.com')\nlog(t.body)", 0, true, false, null, null)
                ScriptEditor(
                    script, jumpToLine = null, lastRun = null, lastStatus = "ok in 12ms", edits = OneFileEdits(), runLines = { emptyList() }, onClose = {},
                )
            },
        ) + homes
    }

    /** The sheets and dialogs that can be shown by themselves. The others come up by [WAYS]. */
    private fun sheets(): List<Stop> {
        val zone = ZoneId.systemDefault()
        val at = Moment.now(zone)
        val today = LocalDate.now()
        val reminder = Reminder(1, at.ms + 3_600_000, "Call the dentist", repeat = null)
        val past = PastReminder(1, 1, "Water the plants", at.ms - 3_600_000)
        val night = Hours(LocalTime.of(22, 0), LocalTime.of(6, 0))
        val rule = RuleDraft(
            1, RuleKind.NOTIFICATION, RuleApp("com.example.rides", "Rides"), "arriving", "ring normal && tts \"Your ride is here\"", night, "Your driver is arriving",
        )
        val option = ScriptMeta.Option("city", "London", emptyList(), "The city to show")
        val number = ScriptMeta.options("-- @option goal 8 [number 0..20 glasses] What you aim for in a day").single()
        val app = ScriptMeta.options("-- @option app \"\" [app] The app it counts").single()
        val choice = ScriptMeta.Option("units", "metric", listOf("metric", "imperial"), "What to measure in")
        val form = WidgetForm(
            title = "Add a trip", button = "Add",
            fields = listOf(
                FormField.Text("name", "Name", hint = "Where to"),
                FormField.Number("cost", "Cost", unit = "EUR"),
                FormField.Date("day", "Day"),
                FormField.Time("time", "Time"),
                FormField.Choice("by", "By", listOf("Train", "Bus", "Car").map { FormField.Choice.Option(it) }),
                FormField.Switch("back", "And back"),
                FormField.App("app", "App", optional = true),
            ),
        )
        fun sheet(name: String, content: @Composable () -> Unit) = Stop(name, before = { config.reset(Keys.HOME_STYLE) }) { GuiTheme(content) }
        return listOf(
            sheet("Dialog confirm") { ConfirmDialog("Delete all notes?", "The 12 notes are deleted. This can't be undone.", "Delete", onDismiss = {}) {} },
            sheet("Dialog time") { TimePickDialog("Time", LocalTime.of(9, 30), true, {}, {}, clearable = true) },
            sheet("Dialog day") { DayPickDialog("Due date", today, today, {}, {}, clearable = true) },
            sheet("Dialog new plugin") { NewScriptDialog(emptySet(), {}) { _, _, _ -> } },
            sheet("Dialog option") { OptionDialog("Weather", option, "Paris", changed = true, onDismiss = {}) {} },
            sheet("Dialog option with choices") { OptionDialog("Weather", choice, "imperial", changed = true, onDismiss = {}) {} },
            sheet("Dialog option number") { OptionDialog("Water", number, "12", changed = true, onDismiss = {}) {} },
            sheet("Dialog option number not used") { OptionDialog("Water", number, "8", changed = false, onDismiss = {}, unused = "40") {} },
            sheet("Dialog option app") {
                val apps by AppRepository.get(LocalContext.current).apps.collectAsState()
                OptionDialog("App time", app, "", changed = true, onDismiss = {}, apps = apps) {}
            },
            sheet("Dialog secret") { SecretDialog("weather", ScriptMeta.Secret("API_KEY", listOf("api.example.com"), "The key of your account"), isSet = true, onDismiss = {}) {} },
            sheet("Dialog access") {
                AccessDialog("Turn on weather.lua?", listOf("http", "location", "notifications"), "Turn on", hosts = "api.example.com", onDismiss = {}) {}
            },
            sheet("Dialog notification access") { NotificationAccessDialog({}, {}) },
            sheet("Dialog lock access") { LockAccessDialog({}, {}) },
            sheet("Dialog overlay access") { OverlayAccessDialog({}, {}) },
            sheet("Dialog 2FA rename") { RenameDialog(account(1), {}) { _, _ -> } },
            sheet("Dialog 2FA export password") { ExportPasswordDialog({}) {} },
            sheet("Dialog 2FA export plain") { PlainExportDialog({}) {} },
            sheet("Sheet 2FA add") { AddSheet({}) { null } },
            sheet("Sheet reminder edit") { EditReminderSheet(reminder, at, true, {}, { _, _ -> }) {} },
            sheet("Sheet reminder again") { RemindAgainSheet(past, at, true, {}) { _, _ -> } },
            sheet("Sheet reminder pick") { PickSheet(LocalDateTime.now().plusHours(1), ReminderChoice.Repeats.Once, at, true, "align", {}) { _, _ -> } },
            sheet("Sheet reminder more") { MoreSheet(ReminderChoice.Repeats.Once, today, "align", {}) {} },
            sheet("Sheet reminder actions") { ReminderActionsSheet(reminder, "Today 18:00", {}, {}, {}) {} },
            sheet("Sheet reminder past actions") { PastActionsSheet(past, "Today 08:00", {}, {}, {}) {} },
            sheet("Sheet reminder help") { ReminderHelpSheet(at, true) {} },
            sheet("Sheet later") { LaterPickSheet({}) { _, _ -> } },
            sheet("Sheet rule") { RuleSheet(rule, {}, {}, {}) },
            sheet("Sheet rule new") { RuleSheet(RuleDraft(), {}, {}, {}) },
            sheet("Sheet rule refused") { RuleSheet(rule, {}, {}, {}, refused = { "A rule can't run that\nIt deletes something" }) },
            sheet("Sheet rule actions") { RuleActionsSheet(rule.rule, "A notification from Rides with \"arriving\"", {}, {}, {}, {}, {}, {}) },
            sheet("Sheet page options") {
                PageOptionsSheet(listOf(WidgetPage(WidgetLocation.PANEL, "Main"), WidgetPage(WidgetLocation.PANEL + ":2", "More")), 1, 3, {}, {}, {}, {})
            },
            sheet("Sheet form") { FormSheet(FormRequest("trips", "", "Add a trip", form), { error("not run here") }, {}, plugin = "Trips") },
            // Its pictures are drawn in a process of their own.
            Stop("Sheet make pictures", wait = 20_000, before = { PictureAsks.show(PREFIX + "card") }) { MakePicturesHost() },
        )
    }

    private fun fill(vm: TerminalViewModel) {
        val today = LocalDate.now()
        val todos = TodoStore.get(app)
        todos.add("Buy milk", description = "Two liters, and bread if there is any", dueDay = today, dueTime = LocalTime.of(18, 0), pinned = true, tags = listOf("groceries", "home"))
        todos.add("Send the invoice", dueDay = today.minusDays(2), tags = listOf("work"))
        todos.add("Renew the passport before the trip, with a new picture and the old one", dueDay = today.plusDays(9))
        repeat(5) { todos.add("Todo ${it + 1}") }
        val notes = NoteStore.get(app)
        notes.add("Packing list\n- [ ] Charger\n- [x] Tickets", pinned = true)
        repeat(6) { notes.add("Note ${it + 1}\nIts second line") }
        val now = System.currentTimeMillis()
        val reminders = ReminderStore.get(app)
        reminders.moveToPast(reminders.add(now + 60_000L, "Take out the bins"))
        reminders.add(now + 2 * 3_600_000L, "Call the dentist")
        reminders.add(now + 86_400_000L, "Water the plants")
        repeat(3) { reminders.add(now + (it + 2) * 86_400_000L, "Reminder ${it + 1}") }
        val rules = RuleStore.get(app)
        rules.add(KolahalRule(on = RuleEvent(RuleKind.HEADSET), run = "open music && media play"))?.let { rules.ran(it.id, now - 3_600_000L) }
        rules.add(KolahalRule(on = RuleEvent(RuleKind.CHARGER), run = "dnd on && brightness 10", hours = Hours(LocalTime.of(22, 0))))
        rules.add(KolahalRule(on = RuleEvent(RuleKind.NOTIFICATION, RuleApp("com.example.rides", "Rides"), "arriving"), run = "ring normal && tts \"Your ride is here\""))
        rules.add(KolahalRule(on = RuleEvent(RuleKind.BATTERY_LOW), run = "brightness 20 && screen-timeout 15s", enabled = false))
        AppPrefs.get(app).setAlias("gm", "say good morning && agenda")
        AppPrefs.get(app).setAlias("wifi", "settings wifi")
        val feeds = FeedRepository.get(app)
        listOf("News of the day", "Compose notes").forEachIndexed { f, title ->
            val feed = feeds.add("https://align$f.invalid/feed.xml", title)
            feeds.changeTags(feed.id, add = listOf("reading"))
            feeds.insertItems(feed.id, (1..6).map {
                FeedRepository.NewItem("g$f-$it", "Story $it: something happened, and this is what it means", "https://align$f.invalid/$it", null, "What the story says, in a few words.", author = "A. Writer", published = now - it * 3_600_000L)
            })
        }
        val scripts = ScriptRepository.get(app)
        val kept = scripts.create(PREFIX + "data", ScriptLang.LUA, "-- @title Reading list\n-- @desc Keeps what you want to read\n-- @uses http, notifications\n-- @option city London The city to show\n-- @secret API_KEY api.example.com The key of your account\n-- @on daily 08:00\nlog('hi')")
        KvStore(app, ScriptRepository.scopeOf(kept.id)).apply {
            set("last", "2026-12-24")
            set("books", "[\"One\", \"Two\"]")
        }
        widgets.place(widgets.create("card", "-- @title Weather\n-- @widget stat 2x1\n-- @option city London The city to show\nwidget.show{ value = options.city }"))
        crash.parentFile?.mkdirs()
        crash.writeText("Kolahal 1.0\nAndroid\n2026-12-24 10:15:00\ncrash in the app, main\n\njava.lang.IllegalStateException: an example\n    at com.example.One.two(One.kt:3)")
        listOf(Keys.LAB_ON to "on", Keys.WIDGETS_SHOW to "on", Keys.HEADER_LEFT to "time").forEach { (key, value) -> config.set(key, value) }
        instrumentation.runOnMainSync { vm.settingsCategory.value = null }
    }

    // Showing and measuring.

    private fun visit(stop: Stop, prefix: String, font: Float, ways: List<Way>) {
        val words = asked.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if ("all" !in words && words.none { stop.name.contains(it, ignoreCase = true) }) return
        if (app.resources.configuration.fontScale != font) {
            shell("settings put system font_scale $font")
            waitUntil("the font size isn't $font") { app.resources.configuration.fontScale == font }
        }
        val base = "$prefix-${stop.name}"
        show(base, stop) { compose ->
            compose.measure(base)
            for (screen in 2..SCREENS) {
                if (!compose.scrollOn()) break
                compose.measure("$base-$screen")
            }
        }
        // Each way begins on the page as it opens.
        for (way in ways) show("$base-${way.taps.last()}", stop) { compose ->
            for (tap in way.taps) {
                if (!compose.tap(tap)) {
                    missed("$base-${way.taps.last()}", "nothing to tap says '$tap'")
                    return@show
                }
                compose.settle(1_200)
            }
            compose.measure("$base-${way.taps.joinToString("-") { it.removePrefix(HOLD) }}")
        }
    }

    private fun missed(picture: String, why: String) = File(out, "missed.tsv").appendText("$picture\t${why.replace(Regex("\\s+"), " ").take(300)}\n")

    /** Shows [stop] in an activity of its own, so one that throws ends only itself. The window's font size is the phone's setting. */
    private fun show(picture: String, stop: Stop, look: (ComposeContentTestRule) -> Unit) {
        val compose = createAndroidComposeRule<ComponentActivity>()
        val body = object : Statement() {
            override fun evaluate() {
                compose.mainClock.autoAdvance = false
                val before = Term.palette
                compose.runOnUiThread {
                    decor = compose.activity.window.decorView
                    Term.palette = Palettes.named(argument("theme") ?: Keys.THEME.default, dark = argument("light") == null)
                    stop.before()
                }
                try {
                    compose.setContent { KolahalTheme { Box(Modifier.fillMaxSize()) { stop.content() } } }
                    compose.settle(1_500)
                    if (stop.wait > 0) {
                        Thread.sleep(stop.wait)
                        compose.settle(1_000)
                    }
                    look(compose)
                } finally {
                    compose.runOnUiThread { Term.palette = before }
                }
            }
        }
        try {
            (compose as TestRule).apply(body, Description.createTestDescription("night", picture)).evaluate()
        } catch (e: Throwable) {
            missed(picture, stack(e))
        }
        net.take().forEach { (thread, e) -> missed(picture, "it crashed on $thread: ${stack(e)}") }
    }

    /** Taps what says [what], or holds it with [HOLD]: scrolls down to it when it isn't there yet. Whether it was found. */
    private fun ComposeContentTestRule.tap(what: String): Boolean {
        val word = what.removePrefix(HOLD)
        val action = if (what.startsWith(HOLD)) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        repeat(SCREENS * 3) {
            val nodes = onAllNodes(SemanticsMatcher.keyIsDefined(action)).fetchSemanticsNodes(false)
            // What says exactly this comes before what only has it in it.
            val node = nodes.firstOrNull { says(it).any { s -> s == word } } ?: nodes.firstOrNull { says(it).any { s -> word in s } }
            if (node != null) {
                runOnUiThread { node.config.getOrNull(action)?.action?.invoke() }
                return true
            }
            if (!scrollOn()) return false
        }
        return false
    }

    private fun says(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(n.config.getOrNull(SemanticsProperties.TestTag))

    /** Scrolls the largest list on by most of a screen. Whether it moved. */
    private fun ComposeContentTestRule.scrollOn(): Boolean {
        val list = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes(false)
            .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
            .maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height } ?: return false
        val range = list.config[SemanticsProperties.VerticalScrollAxisRange]
        val before = runOnUiThread { range.value() }
        if (runOnUiThread { before >= range.maxValue() }) return false
        val by = list.boundsInRoot.height * 0.8f * if (range.reverseScrolling) -1 else 1
        runOnUiThread { list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, by) }
        settle(800)
        return runOnUiThread { range.value() } != before
    }

    private fun ComposeContentTestRule.measure(picture: String) {
        val file = picture.replace(Regex("[^A-Za-z0-9.]+"), "-").trim('-')
        instrumentation.uiAutomation.takeScreenshot()?.let { shot ->
            File(out, "$file.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val density = app.resources.displayMetrics.density
        val roots = onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes(false)
        val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes(false).associateBy { it.id }
        val controls = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes(false).associateBy { it.id }
        // With a sheet, a dialog or a menu up, only that: the page under it was measured without it. The roots come in no order.
        val over = runOnUiThread { roots.indices.filter { (roots[it].root as? ViewRootForTest)?.view?.rootView !== decor } }
        for (window in over.ifEmpty { roots.indices.toList() }) {
            val things = runOnUiThread {
                val found = ArrayList<Thing>()
                val root = roots[window]
                collect(root.layoutInfo, density, texts, controls, root.layoutInfo.coordinates, found)
                found
            }
            if (things.isEmpty()) {
                missed(picture, "window $window has nothing to measure")
                continue
            }
            measured += things.size
            File(out, "bounds.tsv").appendText(things.joinToString("") { it.line(file, window) })
            val width = roots[window].size.width / density
            File(out, "marks.tsv").appendText(Lines.marks(things, width).joinToString("") { "$file\t$window\t$it\n" })
            File(out, "columns.tsv").appendText(Lines.columns(things, width).joinToString("") { "$file\t$window\t$it\n" })
        }
    }

    /** What [node] draws and everything in it, into [found]. What a list keeps but doesn't show, and what an edge cuts, is left out. */
    private fun collect(
        node: LayoutInfo, density: Float, texts: Map<Int, SemanticsNode>, controls: Map<Int, SemanticsNode>, root: LayoutCoordinates, found: MutableList<Thing>,
    ) {
        if (!node.isPlaced || !node.isAttached || node.isDeactivated) return
        val text = texts[node.semanticsId]
        val said = text?.let(::says)?.firstOrNull { it.isNotBlank() } ?: controls[node.semanticsId]?.let { says(it).firstOrNull() }.orEmpty()
        if (text != null) words(text, node, density, root)?.let(found::add)
        var boxed = false
        for (info in node.getModifierInfo()) {
            val kind = when (info.modifier::class.java.simpleName) {
                "PainterElement" -> "icon"
                "BackgroundElement" -> "box"
                "DrawBehindElement" -> if (inside(node).isEmpty()) "drawn" else continue
                "TextStringSimpleElement", "TextAnnotatedStringElement" -> if (text == null) "text" else continue
                else -> continue
            }
            // A surface has several backgrounds of one size.
            if (kind == "box" && boxed) continue
            val thing = thing(kind, said, info.coordinates, density, root) ?: continue
            if (kind == "box") boxed = true
            found += if (kind == "box" && abs(thing.width - 52) < 1 && abs(thing.height - 32) < 1) thing.copy(kind = "switch") else thing
        }
        if (node.semanticsId in controls) thing("control", said, node.coordinates, density, root)?.let(found::add)
        for (child in inside(node)) collect(child, density, texts, controls, root, found)
    }

    /** What is laid out in [node]. Compose has no public way to it; the method is on an interface of its own that Kotlin keeps internal. */
    @Suppress("UNCHECKED_CAST")
    private fun inside(node: LayoutInfo) = childrenOf.invoke(node) as List<LayoutInfo>

    private val childrenOf by lazy { Class.forName("androidx.compose.ui.semantics.SemanticsInfo").getMethod("getChildrenInfo") }

    private fun thing(kind: String, said: String, at: LayoutCoordinates, density: Float, root: LayoutCoordinates): Thing? {
        if (!at.isAttached || at.size.width == 0 || at.size.height == 0) return null
        // What an edge cuts has another place than its bounds say.
        val shown = root.localBoundingBoxOf(at, clipBounds = true)
        if (shown.width < at.size.width - 1 || shown.height < at.size.height - 1) return null
        val place = at.positionOnScreen()
        return Thing(kind, said, place.x / density, place.y / density, (place.x + at.size.width) / density, (place.y + at.size.height) / density, null)
    }

    /** A text by its letters: from where its leftmost line starts to where its longest ends. */
    private fun words(text: SemanticsNode, node: LayoutInfo, density: Float, root: LayoutCoordinates): Thing? {
        val box = thing("text", says(text).firstOrNull().orEmpty(), node.coordinates, density, root) ?: return null
        val results = ArrayList<TextLayoutResult>()
        text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val drawn = results.firstOrNull()?.takeIf { it.lineCount > 0 && it.layoutInput.text.isNotBlank() } ?: return null
        val left = (0 until drawn.lineCount).minOf(drawn::getLineLeft)
        val right = (0 until drawn.lineCount).maxOf(drawn::getLineRight)
        return box.copy(left = box.left + left / density, right = box.left + right / density, baseline = box.top + drawn.firstBaseline / density)
    }

    private companion object {
        const val PREFIX = "zzalign"
        const val HOLD = "hold:"

        /** The most screens of one page: `gui config` goes on for many more of the same rows. */
        const val SCREENS = 5

        /** The pages measured with nothing on them too. */
        val EMPTY = setOf(
            "Page SCRIPTS", "Page FEEDS", "Page ALIASES", "Page WIDGETS", "Settings $CRASHES_PAGE", "Settings $FOLDERS_PAGE",
            "Notes", "Todo", "Reminders", "Agenda", "Rules", "Feeds", "2FA",
        )

        val WAYS = listOf(
            Way("Page SCRIPTS", "Filters"), Way("Page SCRIPTS", "Sort"), Way("Page SCRIPTS", "Add plugin"), Way("Page SCRIPTS", "Show details"),
            Way("Page SCRIPTS", "Reading list"), Way("Page SCRIPTS", "Search plugins"),
            Way("Page SHADERS", "Aurora"), Way("Page SHADERS", "Aurora", "shader-panel-handle"), Way("Page SHADERS", "Search shaders"),
            Way("Page SHADERS", "More options"), Way("Page SHADERS", "Add shader"),
            Way("Page FEEDS", "News of the day"), Way("Page FEEDS", "More options"), Way("Page FEEDS", "Add feed"),
            Way("Page ALIASES", "alias-add"), Way("Page ALIASES", "gm"),
            Way("Page WIDGET_SETTINGS", "option city"), Way("Page WIDGET_SETTINGS", "scene"),
            Way("Settings $CRASHES_PAGE", "Crash"),
            Way("Notes", "note-", "More options"), Way("Notes", "Note 1"), Way("Notes", HOLD + "Note 1"),
            Way("Todo", "Buy milk"), Way("Todo", "Buy milk", "More options"), Way("Todo", HOLD + "Buy milk"), Way("Todo", "todo-add"),
            Way("Todo", "Sort"), Way("Todo", "More options"), Way("Todo", "Search todos"),
            Way("Reminders", "What you can type"), Way("Reminders", "More options"), Way("Reminders", "Call the dentist"),
            Way("Agenda", "More options"),
            Way("Sheet rule refused", "rule-save"),
            Way("Rules", "rule-add"), Way("Rules", "rule-add", "rule-event"), Way("Rules", "A headset connects"), Way("Rules", HOLD + "A headset connects"),
            Way("Usage", "usage-app-"), Way("Editor", HOLD + "editor-fab"),
            Way("Feeds", "feed-picker"), Way("Feeds", HOLD + "Story 2"), Way("Feeds", "Search"),
            Way("2FA codes", "Settings"), Way("2FA codes", "Settings", "Export"), Way("2FA codes", HOLD + "Service 1"), Way("2FA codes", "Search"),
        )
    }
}

/** A thing on the screen, in dp from its top left. [baseline]: a text's first. */
internal data class Thing(
    val kind: String, val said: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val baseline: Float?,
) {
    val width get() = right - left
    val height get() = bottom - top
    val middle get() = (top + bottom) / 2

    fun line(picture: String, window: Int) = listOf(
        picture, window, kind, name(), dp(left), dp(top), dp(right), dp(bottom), dp(width), dp(height), baseline?.let(::dp).orEmpty(),
    ).joinToString("\t") + "\n"

    fun name() = said.replace(Regex("\\s+"), " ").take(48)
}

/** [v] to a tenth of a dp. */
private fun dp(v: Float): String = ((v * 10).roundToInt() / 10f).toString()

/**
 * Finds the lines things stand on, and what is just off them. A line is a dp where [SHARED] things or more start, or end, at
 * different heights. What starts (or ends) on no such line but [NEAR] to one is marked, with the closest.
 * - Starts: all texts, icons, switches and boxes in the page's first half. Ends: the same in its second half, but a text
 *   only when it stands there by itself, as a row's value does: a paragraph's lines end anywhere.
 * - An icon also counts by its middle: a small one centered over a larger one is on its line.
 * - In a row (a box as wide as most of the page, up to [ROW] tall), an icon that is neither at the row's
 *   middle nor at its first line's is marked too.
 * - Boxes as wide, one under the other: a gap that is nearly the one most have is marked.
 * - Two texts side by side whose first lines are nearly on one baseline, neither at the row's middle, are marked.
 *
 * Left out, as each has a place of its own ([placed]): the top bar (what is as high as Back or Close), the tabs at the
 * bottom, a row of five or more alike (a calendar's days, a week's chart), what a button, a chip, a switch or a small card
 * holds, what is centered over something else, a field's own icon and button, and where a chip beside others ends. A
 * switch's height is Material's.
 */
internal object Lines {
    private const val SHARED = 3
    private const val SAME = 0.6f
    private const val ROW = 140f
    private val NEAR = 1f..12f

    /** How much of the screen's width a button, a chip or a small card has at most. */
    private const val SMALL = 0.6f

    private class Edge(val at: Float, val of: Thing)

    private val Thing.center get() = (left + right) / 2

    private fun Thing.holds(t: Thing) = this !== t && t.left >= left - 1 && t.right <= right + 1 && t.top >= top - 1 && t.bottom <= bottom + 1

    /** What of [things] has a place of its own, on no line of the page. */
    private fun placed(things: List<Thing>, width: Float): Set<Thing> {
        val bar = things.firstOrNull { it.kind == "control" && it.said in setOf("Back", "Close") && it.left < 40 && it.top < 120 }
        val controls = things.filter { it.kind == "control" }
        val boxes = things.filter { it.kind == "box" }
        val rows = controls.groupBy { it.top.roundToInt() to it.width.roundToInt() }.values.filter { it.size >= 5 || it.size >= 3 && it.sumOf { c -> c.width.toDouble() } > width * 0.9 }.flatten()
        val small = things.filter { b -> (b.kind == "box" || b.kind == "switch") && b.width < width * SMALL && b.height > 12 }
        // A field, or a bar with one: its icon is 12 dp in, and the button at its end 4.
        val fields = things.filter { it.kind != "text" && it.width > width * SMALL && it.height in 44f..72f }
        fun inField(t: Thing) = fields.any {
            it.holds(t) && (t.kind == "icon" && abs(t.left - it.left - 12) <= SAME || t.kind == "box" && (abs(it.right - t.right - 4) <= SAME || abs(t.left - it.left - 4) <= SAME))
        }
        // An icon button without an edge: its icon has the middle of it.
        val bare = controls.filter { it.width <= 64 && it.height <= 64 }
        return things.filterTo(LinkedHashSet()) { t ->
            bar != null && t.middle in bar.top..bar.bottom ||
                    rows.any { it === t || it.holds(t) } ||
                    small.any { it.holds(t) } || inField(t) ||
                    t.kind != "control" && bare.any { it.holds(t) && abs(it.center - t.center) <= 1 && t.kind != "box" }
        }
    }

    private fun starts(things: List<Thing>, width: Float) = things.filter { it.kind != "control" && it.left < width / 2 }.map { Edge(it.left, it) }

    private fun ends(things: List<Thing>, width: Float) = things.filter {
        it.kind != "control" && it.right > width / 2 && (it.kind != "text" || it.left > width / 2)
    }.map { Edge(it.right, it) }

    /** The lines of [edges], each with what is on it. Two things at one height count once. */
    private fun lines(edges: List<Edge>): List<Pair<Float, List<Edge>>> {
        val groups = ArrayList<MutableList<Edge>>()
        for (e in edges.sortedBy { it.at }) {
            val last = groups.lastOrNull()
            if (last != null && e.at - last.first().at <= SAME) last += e else groups += mutableListOf(e)
        }
        return groups.map { g -> g.first().at to g.distinctBy { it.of.middle.roundToInt() } }
    }

    fun columns(things: List<Thing>, width: Float): List<String> = listOf("start" to starts(things, width), "end" to ends(things, width)).flatMap { (side, edges) ->
        lines(edges).map { (at, on) -> "$side\t${dp(at)}\t${on.size}\t${on.take(3).joinToString(", ") { "${it.of.kind} ${it.of.name()}".trim() }}" }
    }

    private fun near(lines: List<Pair<Float, List<Edge>>>, at: Float) = lines.minOfOrNull { abs(it.first - at) } ?: Float.MAX_VALUE

    fun marks(all: List<Thing>, width: Float): List<String> = buildList {
        val placed = placed(all, width)
        val things = all.filter { it !in placed }
        for ((side, edges) in listOf("start" to starts(things, width), "end" to ends(things, width))) {
            val shared = lines(edges).filter { it.second.size >= SHARED }
            for (e in edges) {
                if (shared.any { abs(it.first - e.at) <= SAME }) continue
                // Centered over another: a small icon over a large one, a checkbox over an icon.
                if (e.of.kind != "text" && things.any { it !== e.of && it.kind != "text" && it.kind != "control" && it.width < width * SMALL && it.top != e.of.top && abs(it.center - e.of.center) <= SAME }) continue
                // A slider's handle and its track begin 2 dp in.
                if (e.of.kind == "drawn" && near(shared, e.at) < 2.5f) continue
                // A chip after another ends where its words do.
                if (side == "end" && e.of.kind == "box" && e.of.height < 44 && things.any { it.kind == "box" && abs(it.top - e.of.top) < 1 && e.of.left - it.right in 4f..12f }) continue
                // Centered on the page.
                if (e.of.width < width * SMALL && abs(e.of.center - width / 2) <= 1) continue
                val near = shared.filter { abs(it.first - e.at) in NEAR }.minByOrNull { abs(it.first - e.at) } ?: continue
                add(mark(side, e.at, near.first, near.second.size, e.of))
            }
        }
        val rows = things.filter { it.kind == "box" && it.width > width * 0.7f }
        for (t in things) {
            if (t.kind != "icon" && t.kind != "drawn" || t.height > 32) continue
            val row = rows.filter { it.height <= ROW && t.top >= it.top && t.bottom <= it.bottom && t.left >= it.left && t.right <= it.right }.minByOrNull { it.height } ?: continue
            // The texts whose line has the icon in it, as a mark before a small line has.
            val beside = things.filter { it.kind == "text" && it.top < t.bottom && it.bottom > t.top && it.top >= row.top && it.bottom <= row.bottom }
            val levels = listOf(row.middle) + beside.map { it.middle }
            val near = levels.minBy { abs(it - t.middle) }
            if (abs(near - t.middle) in NEAR) add(mark("height", t.middle, near, 1, t))
        }
        for (t in things) {
            if (t.kind != "text" || t.baseline == null) continue
            val row = rows.filter { it.height <= ROW && it.holds(t) }.minByOrNull { it.height }
            // A value in the middle of its row is where it belongs.
            if (row != null && abs(row.middle - t.middle) <= 1) continue
            val beside = things.filter { o ->
                o.kind == "text" && o !== t && o.baseline != null && o.right <= t.left && o.top < t.bottom && o.bottom > t.top && (row == null || row.holds(o) && abs(row.middle - o.middle) > 1)
            }.minByOrNull { abs(it.baseline!! - t.baseline) } ?: continue
            if (abs(beside.baseline!! - t.baseline) in NEAR) add(mark("baseline", t.baseline, beside.baseline, 1, t))
        }
        val stacked = rows.sortedBy { it.top }.zipWithNext().filter { (a, b) ->
            abs(a.left - b.left) <= SAME && abs(a.right - b.right) <= SAME && b.top >= a.bottom && things.none { it.top >= a.bottom - 1 && it.bottom <= b.top + 1 }
        }
        val gaps = stacked.map { (a, b) -> b.top - a.bottom }
        val usual = gaps.groupBy { it.roundToInt() }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= SHARED } ?: return@buildList
        stacked.forEachIndexed { i, (_, b) ->
            if (abs(gaps[i] - usual.key) in NEAR) add(mark("gap over", gaps[i], usual.key.toFloat(), usual.value.size, b))
        }
    }

    private fun mark(side: String, at: Float, line: Float, others: Int, of: Thing) =
        listOf(side, dp(at), dp(at - line), dp(line), others, of.kind, of.name(), dp(of.top)).joinToString("\t")
}
