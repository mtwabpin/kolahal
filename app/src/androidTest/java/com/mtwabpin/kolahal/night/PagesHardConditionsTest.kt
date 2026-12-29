// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.ui.PageContent
import com.mtwabpin.kolahal.ui.agenda.AgendaScreen
import com.mtwabpin.kolahal.ui.feeds.FeedReaderScreen
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.notes.NotesScreen
import com.mtwabpin.kolahal.ui.reminders.RemindersScreen
import com.mtwabpin.kolahal.ui.rules.RulesScreen
import com.mtwabpin.kolahal.ui.settings.ABOUT_PAGE
import com.mtwabpin.kolahal.ui.settings.CRASHES_PAGE
import com.mtwabpin.kolahal.ui.settings.FOLDERS_PAGE
import com.mtwabpin.kolahal.ui.settings.HAPTICS_PAGE
import com.mtwabpin.kolahal.ui.settings.TABLES_PAGE
import com.mtwabpin.kolahal.ui.settings.allCategories
import com.mtwabpin.kolahal.ui.todo.TodoScreen
import com.mtwabpin.kolahal.ui.totp.TotpActions
import com.mtwabpin.kolahal.ui.totp.TotpPhase
import com.mtwabpin.kolahal.ui.totp.TotpScreen
import com.mtwabpin.kolahal.ui.totp.TotpUi
import com.mtwabpin.kolahal.ui.usage.UsageScreen
import com.mtwabpin.kolahal.ui.widgets.WidgetsScreen
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import com.mtwabpin.kolahal.rules.Rule as KolahalRule

/**
 * Every page ([Screen]), every Settings category and every window of its own (notes, todo, reminders, usage, feeds, 2FA,
 * agenda, rules), and home, in hard conditions ([Look.HARD]): font size 2 and 0.85 on 360 x 640 dp, on its side, dark and light,
 * right to left. Each opens and scrolls to its end, with [PageChecks] at each step.
 *
 *     --class com.mtwabpin.kolahal.night.PagesHardConditionsTest [--arg only=SHADERS] [--arg looks=all]
 *
 * The pages show long names and texts of the test's own, taken away after. A plugin's page is in PluginsHardConditionsTest.
 * Sheets and dialogs that a tap opens aren't checked.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class PagesHardConditionsTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val windows = NoOtherApps()
    @get:Rule(order = -7) val data = DataKept()
    @get:Rule(order = -6) val lines = LogLinesSince()
    @get:Rule(order = -2) val shaders = InstalledShaders()
    @get:Rule(order = -1) val configReset = ConfigReset()
    @get:Rule val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val widgets = TestScriptWidgets(PREFIX)
    private val only = argument("only")

    @Before
    fun setUp() {
        val todos = TodoStore.get(app)
        todos.add(LONG, description = "$LONG\n$LONG", dueDay = LocalDate.now(), dueTime = LocalTime.of(23, 59), pinned = true, tags = listOf("groceries", "averyveryverylongtagwithoutspaces"))
        repeat(12) { todos.add("Todo $it", dueDay = LocalDate.now().plusDays(it.toLong() - 2)) }
        val notes = NoteStore.get(app)
        notes.add("$LONG\n\n$LONG", pinned = true)
        repeat(12) { notes.add("Note $it\nsecond line") }
        val reminders = ReminderStore.get(app)
        repeat(8) { reminders.add(System.currentTimeMillis() + (it + 1) * 86_400_000L, if (it == 0) LONG else "Reminder $it") }
        AppPrefs.get(app).setAlias("zz-night", "echo $LONG && echo $LONG")
        val rules = RuleStore.get(app)
        val night = Hours(LocalTime.of(22, 0), LocalTime.of(6, 0))
        rules.add(KolahalRule(on = RuleEvent(RuleKind.NOTIFICATION, RuleApp("night.invalid", LONG), LONG), run = "echo $LONG", hours = night))
        repeat(12) { rules.add(KolahalRule(on = RuleEvent(RuleKind.entries[it]), run = "echo $it", enabled = it % 3 != 0)) }
        FeedRepository.get(app).add("https://night.invalid/feed.xml", LONG)
        config.set(Keys.LAB_ON, "on")
        config.set(Keys.WIDGETS_SHOW, "on")
    }

    @After
    fun tearDown() = widgets.close()

    @Test
    fun everyPage() {
        val findings = Findings("pages")
        val scripts = ScriptRepository.get(app)
        // One with everything its data page shows, and one with a card and an option for its settings page.
        val kept = scripts.create("${PREFIX}data", ScriptLang.LUA, "-- @title $LONG\nlog('hi')")
        KvStore(app, ScriptRepository.scopeOf(kept.id)).set("a-key-with-a-long-name", LONG)
        val card = widgets.place(widgets.create("card", "-- @title Night card\n-- @widget stat 2x1\n-- @option city London The city to show\nwidget.show{ value = options.city }"))
        config.set(Keys.HEADER_LEFT, "time")
        val vm = vms.terminal(app)
        for (screen in Screen.entries) {
            if (screen == Screen.TERMINAL || screen == Screen.PLUGIN_PAGE) continue
            if (only != null && screen.name != only) continue
            if (screen == Screen.PICTURE && !Shaders.supported) continue
            onMain {
                vm.settingsCategory.value = null
                vm.themeBuilderName.value = null
                vm.headerModule.value = "time"
                vm.widgetSettingsKey.value = widgets.key(card.name)
                vm.pluginData.value = kept.id
                PictureRequest.ask("pond")
            }
            check(findings, screen.name) {
                if (screen == Screen.WIDGETS) WidgetsScreen(vm, onReAdd = { _, _ -> }) else PageContent(vm, screen, onPickWidget = {})
            }
        }
        findings.assertNone()
    }

    @Test
    fun everySettingsCategory() {
        val findings = Findings("settings-pages")
        val vm = vms.terminal(app)
        val ids = allCategories().map { it.id } + listOf(ABOUT_PAGE, CRASHES_PAGE, HAPTICS_PAGE, FOLDERS_PAGE, TABLES_PAGE)
        for (id in ids.distinct()) {
            if (only != null && id != only) continue
            onMain { vm.settingsCategory.value = id }
            check(findings, "Settings, $id") { PageContent(vm, Screen.SETTINGS, onPickWidget = {}) }
        }
        findings.assertNone()
    }

    @Test
    fun everyWindow() {
        val findings = Findings("windows")
        val notes = vms.notes(app)
        val todo = vms.todo(app)
        val reminders = vms.reminders(app)
        val rulesPage = vms.rules(app)
        val codes = TotpUi()
        val actions = object : TotpActions {}
        val pages = listOf(
            Window("notes") { NotesScreen(notes, onClose = {}) },
            Window("todo") { TodoScreen(todo, onClose = {}) },
            Window("reminders") { RemindersScreen(reminders, onClose = {}) },
            Window("rules") { RulesScreen(rulesPage, onClose = {}) },
            Window("usage") { UsageScreen(onClose = {}) },
            Window("agenda") { AgendaScreen(onClose = {}, onAllow = {}) },
            Window("feeds") { FeedReaderScreen(null, onClose = {}, onSettings = {}) },
            Window("2FA, its notice") { TotpScreen(codes, actions) },
            Window("2FA, codes") { TotpScreen(codes, actions) },
        )
        for (window in pages) {
            val name = window.name
            if (only != null && name != only) continue
            onMain {
                codes.phase = if (name == "2FA, codes") TotpPhase.Open else TotpPhase.Beta
                codes.accounts = (1..12).map { n -> TotpAccount("n$n", if (n == 1) LONG else "Service $n", "me@example.com", ByteArray(20) { (it * n + 1).toByte() }) }
            }
            check(findings, name, window.content)
        }
        findings.assertNone()
    }

    private class Window(val name: String, val content: @Composable () -> Unit)

    /** Home's log page in both styles. */
    @Test
    fun home() {
        val findings = Findings("home")
        for (style in listOf("gui", "tty")) {
            config.set(Keys.HOME_STYLE, style)
            val vm: TerminalViewModel = vms.terminal(app)
            check(findings, "home, $style style") { TerminalScreen(vm) }
        }
        findings.assertNone()
    }

    private fun check(findings: Findings, page: String, content: @Composable () -> Unit) {
        val checks = PageChecks(findings, net)
        for (look in Look.asked()) checks.check(page, look, content)
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private companion object {
        const val PREFIX = "zznight"
        const val LONG = "A long text with Donaudampfschifffahrtsgesellschaft in it, to see where the words go when there is no room"
    }
}
