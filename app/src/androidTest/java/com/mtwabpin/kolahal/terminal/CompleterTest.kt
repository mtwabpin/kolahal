// LAST_UPDATED: [2026-12-25 Fri 10:09]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.notifications.Notif
import com.mtwabpin.kolahal.notifications.NotifActions
import com.mtwabpin.kolahal.notifications.NotificationStore
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the suggestion strip offers for what is typed (with the real app list and settings). */
@RunWith(AndroidJUnit4::class)
class CompleterTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val apps = AppRepository.get(context)

    private var history = emptyList<String>()
    private var todos = emptyList<Todo>()
    private var sources = emptyList<String>()
    private val completer = Completer(context, object : Completer.Data {
        override val history get() = this@CompleterTest.history
        override val scripts = emptyList<Script>()
        override val commandNames = emptyList<String>()
        override val scriptUsages = emptyMap<String, String>()
        override val statusNames = emptySet<String>()
        override val feeds = emptyList<com.mtwabpin.kolahal.feeds.FeedInfo>()
        override val todos get() = this@CompleterTest.todos
        override val notes = emptyList<com.mtwabpin.kolahal.productivity.Note>()
        override val reminders = emptyList<com.mtwabpin.kolahal.productivity.Reminder>()
        override val logSources get() = this@CompleterTest.sources
    })

    /** A notification of the Settings app with a reply box, which answers [name]. */
    private fun canBeAnswered(name: String, text: String): Notif {
        val pi = android.app.PendingIntent.getBroadcast(
            context, 0, android.content.Intent("llreply.none").setPackage(context.packageName), android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val serial = context.getSystemService(android.os.UserManager::class.java).getSerialNumberForUser(android.os.Process.myUserHandle())
        val n = Notif("0|llreply|$name", "com.android.settings", serial, "Settings", name, text, System.currentTimeMillis())
        val box = android.app.RemoteInput.Builder("text").build()
        NotificationStore.put(n, null, NotifActions(NotifActions.Reply(pi, name, false, name, arrayOf(box), "text"), emptyList()))
        return n
    }

    /** Without Lab's `reply` the word is no command: nothing offers it, and it is a line like any other. */
    @Test
    fun withoutLabReplyIsNoCommand() {
        fun rows(text: String) = completer.suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement.trim() }
        assertFalse("reply" in rows("rep"))
        assertFalse("reply" in rows("reply"))
        withLab(Lab.Feature.REPLY) { assertTrue("reply" in rows("rep")) }
        assertFalse("reply" in rows("rep"))
    }

    /** `reply ` offers who can be answered, the newest first, and the row that is left says who gets the text. */
    @Test
    fun replyOffersWhoCanBeAnswered(): Unit = withLab(Lab.Feature.REPLY) {
        apps.refresh()
        waitUntil("the app list") { apps.apps.value.isNotEmpty() }
        val before = NotificationStore.items.value
        fun rows(text: String) = completer.suggestions(text).filterIsInstance<Suggestion.Completion>()
        try {
            NotificationStore.clear()
            assertEquals(emptyList<Suggestion>(), completer.suggestions("reply "))
            val sam = canBeAnswered("Llsam Smith", "Friday?")
            canBeAnswered("Llalex", "Near the window")
            val all = rows("reply ")
            assertEquals(listOf("Llalex", "Llsam Smith"), all.map { it.label })
            assertEquals("Settings: Near the window", all.first().help)
            assertEquals(listOf("reply Llalex ", "reply Llsam Smith "), all.map { it.replacement })
            assertTrue("a row holds somebody's name and words", all.all { it.ownFrom == 0 && !it.enter })
            // The start of the name: the row fills in the whole of it, and Enter doesn't send yet.
            val start = rows("reply llsam Yes").single()
            assertEquals("reply Llsam Smith Yes", start.replacement)
            assertFalse(start.enter)
            assertTrue(rows("reply Llsam Smith Yes").single().enter)
            NotificationStore.markRemoved(sam.key)
            assertEquals(emptyList<Suggestion>(), completer.suggestions("reply llsam"))
        } finally {
            NotificationStore.clear()
            before.asReversed().forEach { NotificationStore.put(it, null) }
        }
    }

    /**
     * The rows that hold the user's own words say where they start, for `scramble`: an earlier line
     * after its command, a sum after its `=`, a source of the log from its start. A kind holds none.
     */
    @Test
    fun ownWordsAreMarked() {
        history = listOf("note buy ring for Anna", "= 12*7")
        val earlier = completer.suggestions("note b").filterIsInstance<Suggestion.Completion>()
            .single { it.replacement == "note buy ring for Anna" }
        assertEquals(5, earlier.ownFrom)
        val sum = completer.suggestions("= 12").filterIsInstance<Suggestion.Completion>()
            .single { it.replacement == "= 12*7" }
        assertEquals(1, sum.ownFrom)
        sources = listOf("Quokka Chat")
        val source = completer.suggestions("log only quo").filterIsInstance<Suggestion.Completion>()
            .single { it.replacement == "log only quokkachat" }
        assertEquals(0, source.ownFrom)
        val kind = completer.suggestions("log only fe").filterIsInstance<Suggestion.Completion>()
            .single { it.replacement == "log only feeds" }
        assertNull(kind.ownFrom)
        assertNull(completer.suggestions("torc").filterIsInstance<Suggestion.Completion>().first().ownFrom)
    }

    /** `log only …` suggests the kinds (and the log's sources, when there are any). */
    @Test
    fun logOnlySuggestsTheKinds() {
        val all =
            completer.suggestions("log only ").map { (it as Suggestion.Completion).replacement }
        assertTrue(all.toString(), "log only feeds" in all && "log only plugins" in all && "log only scripts" !in all)
        assertEquals(
            listOf("log only feeds"),
            completer.suggestions("log only fe").map { (it as Suggestion.Completion).replacement })
    }

    /**
     * `tty …` offers the screens' names in the tty style; in the gui style it is offered to nobody, so
     * nothing. `screen`, the prefix before it, is no command: it offers no screen.
     */
    @Test
    fun ttySuggestsTheScreens() {
        fun replacements(text: String) = completer.suggestions(text)
            .filterIsInstance<Suggestion.Completion>().map { it.replacement }
        config.set(Keys.HOME_STYLE, "tty")
        val all = replacements("tty ")
        assertTrue(all.toString(), com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens.names.all { "tty $it" in all })
        assertEquals(listOf("tty clock"), replacements("tty cl"))
        assertTrue(replacements("screen ").none { it.startsWith("screen clock") })
        config.set(Keys.HOME_STYLE, "gui")
        assertEquals(emptyList<String>(), replacements("tty "))
    }

    @get:Rule
    val configReset = ConfigReset()

    @Before
    fun setUp() {
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
    }

    private fun labels(text: String) = completer.suggestions(text).map { it.label }
    private fun lines(text: String) =
        completer.suggestions(text).filterIsInstance<Suggestion.Completion>()
            .map { it.replacement.trim() }

    /** After `&&` comes a fresh command line: its suggestions, with the commands before it kept in front. */
    @Test
    fun afterAndComesAFreshLine() {
        fun line(s: Suggestion) = when (s) {
            is Suggestion.App -> s.line
            is Suggestion.Completion -> s.replacement
        }
        val fresh = completer.suggestions("tor")
        val chained = completer.suggestions("echo a && tor")
        assertTrue(fresh.toString(), fresh.isNotEmpty())
        assertEquals(fresh.map { "echo a && " + line(it) }.distinct(), chained.map(::line))
        assertTrue(chained.toString(), chained.all { it is Suggestion.Completion })
        // An argument too, and the spaces before it are tidied.
        assertEquals(lines("log only fe").map { "echo a && $it" }, lines("echo a &&log only fe"))
        // An app is put in the line, not opened: as `open`, so a command of that name isn't run.
        val app = apps.apps.value.first { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
        val rows = completer.suggestions("echo a && ${app.label}").filterIsInstance<Suggestion.Completion>()
        assertTrue(rows.toString(), rows.any { it.app?.key == app.key && it.replacement.startsWith("echo a && open ") })
        // In quotes, `&&` is text.
        assertTrue(lines("note \"a && tor").none { it.startsWith("note \"a && torch") })
    }

    /** `shortcuts ` offers apps before a letter is typed, the most used first; a letter narrows them. */
    @Test
    fun shortcutsOffersAppsAtOnce() {
        val rows = completer.suggestions("shortcuts ").filterIsInstance<Suggestion.Completion>()
            .filter { it.app != null }
        assertTrue(rows.toString(), rows.isNotEmpty())
        assertTrue(rows.all { it.replacement.startsWith("shortcuts ") })
        val app = apps.apps.value.first { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
        val typed = completer.suggestions("shortcuts ${app.label.take(3)}")
            .filterIsInstance<Suggestion.Completion>()
        assertTrue(typed.toString(), typed.any { it.app?.key == app.key })
        // Which apps have shortcuts is asked off the main thread, once in 30 seconds, also when the
        // answer is "Kolahal may not read them" (it isn't the home app here).
        eventually(5_000) { completer.loaded.value > 0 }
        val asked = completer.loaded.value
        completer.suggestions("shortcuts ${app.label.take(2)}")
        Thread.sleep(500)
        assertEquals(asked, completer.loaded.value)
    }

    /**
     * `shader play ` offers the one-off shaders, such as hearts, and not one without `@once`, such as lcd, which it
     * would refuse; `shader use ` offers both. Which are one-offs is read off the main thread, so it comes a moment later.
     */
    @Test
    fun shaderPlayOffersOnlyOneOffs() {
        assertTrue(eventually(5_000) { "shader play hearts" in lines("shader play ") })
        val play = lines("shader play ")
        assertFalse(play.toString(), "shader play lcd" in play)
        val use = lines("shader use ")
        assertTrue(use.toString(), "shader use hearts" in use && "shader use lcd" in use)
    }

    /** Two apps of one name (one renamed to the other's): each completes to its package, and that names it. */
    @Test
    fun twoAppsOfOneNameCompleteApart() {
        val personal =
            apps.apps.value.filter { it.profile.kind == com.mtwabpin.kolahal.apps.ProfileKind.PERSONAL && !it.hidden }
        val (a, b) = personal.groupBy { it.pkg }.values.map { it.first() }.take(2)
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        try {
            prefs.setLabel(b.key, a.label)
            apps.refresh()
            eventually(5_000) { apps.apps.value.count { it.label == a.label } >= 2 }
            val got = lines("uninstall ${a.label}")
            assertTrue(got.toString(), "uninstall ${a.pkg}" in got && "uninstall ${b.pkg}" in got)
            // And a package names its app exactly.
            assertEquals(b.key, apps.search(b.pkg).first().key)
        } finally {
            prefs.setLabel(b.key, null)
            apps.refresh()
        }
    }

    /**
     * The first word's names are worked out once, not on each key. A new alias, an alias removed,
     * a command turned off or on, and a command used lately each show at the next key.
     */
    @Test
    fun firstWordNamesFollowEachChange() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        val alias = "zqcomp${System.nanoTime() % 10_000}"
        assertFalse(alias in lines("zqcomp"))
        prefs.setAlias(alias, "echo hi")
        try {
            assertTrue(alias in lines("zqcomp"))
        } finally {
            prefs.setAlias(alias, null)
        }
        assertFalse(alias in lines("zqcomp"))

        assertTrue("torch" in lines("torc"))
        config.set(Keys.COMMANDS_OFF, "torch")
        assertFalse("torch" in lines("torc"))
        config.set(Keys.COMMANDS_OFF, "")
        assertTrue("torch" in lines("torc"))

        // Used lately: first among the commands that start alike.
        history = listOf("note buy milk")
        assertEquals("note", lines("no").first())
        history = listOf("notifs")
        assertEquals("notifs", lines("no").first())
    }

    @Test
    fun firstWordOffersCommands() {
        assertTrue(labels("hel").toString(), "help" in labels("hel"))
        assertTrue(labels("cras").toString(), "crashes" in labels("cras"))
    }

    @Test
    fun aWholeCommandOffersItsOptions() {
        assertTrue(labels("restart").toString(), "restart plugins" in labels("restart"))
        assertTrue(
            lines("crashes ").toString(),
            lines("crashes ").containsAll(listOf("crashes share", "crashes clear"))
        )
        assertTrue(lines("apps w").toString(), "apps work" in lines("apps w"))
    }

    /**
     * `usage ` offers the days, then its words, each with what it shows beside it; a letter gives the
     * words it starts, then the apps; after a level, the apps. `usage-summary` is no command.
     */
    @Test
    fun usageOffersItsWordsThenApps() {
        val words = listOf("usage summary", "usage week", "usage month", "usage year", "usage full")
        val rows = completer.suggestions("usage ").filterIsInstance<Suggestion.Completion>()
        assertTrue(rows.toString(), "usage 7" in rows.map { it.replacement.trim() })
        val offered = rows.filter { it.replacement.trim() in words }
        assertEquals(words, offered.map { it.replacement.trim() })
        assertTrue(offered.toString(), offered.all { !it.help.isNullOrBlank() })
        assertEquals("usage month", lines("usage mo").first())
        val app = apps.apps.value.first { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
        val after = lines("usage month ${app.label.take(3)}")
        assertTrue(after.toString(), "usage month ${app.label}" in after)
        for (typed in listOf("usage", "usage-", "usage-s")) {
            assertTrue(labels(typed).toString(), labels(typed).none { it.contains("usage-summary") })
        }
        assertTrue(lines("usage-summary ").toString(), lines("usage-summary ").isEmpty())
    }

    /** An app whose name starts like a word is still offered: `usage week` offers Weekly. */
    @Test
    fun usageWeekStillOffersWeekly() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        val app = apps.apps.value.first { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
        try {
            prefs.setLabel(app.key, "Weekly")
            apps.refresh()
            eventually(5_000) { apps.apps.value.any { it.key == app.key && it.label == "Weekly" } }
            assertTrue(lines("usage week").toString(), "usage Weekly" in lines("usage week"))
            assertTrue(lines("usage wee").toString(), lines("usage wee").containsAll(listOf("usage week", "usage Weekly")))
            assertTrue(lines("usage week wee").toString(), "usage week Weekly" in lines("usage week wee"))
        } finally {
            prefs.setLabel(app.key, null)
            apps.refresh()
        }
    }

    /** `widget ` offers its three subcommands; `widgets` alone opens a screen, so it offers none, as `plugins`. */
    @Test
    fun widgetOffersItsSubcommands() {
        assertTrue(
            lines("widget ").toString(),
            lines("widget ").containsAll(listOf("widget add", "widget ls", "widget page"))
        )
        assertTrue(lines("widgets ").toString(), lines("widgets ").none { it.startsWith("widgets ") })
        assertTrue(lines("plugins ").toString(), lines("plugins ").none { it.startsWith("plugins ") })
        assertTrue(lines("scripts ").toString(), lines("scripts ").none { it.startsWith("scripts ") })
    }

    /**
     * `plugin` and `plugins` are offered; `script` and `scripts`, their names before, are not, anywhere a
     * command is offered: as a first word, after `help`, and as a `gui` page. Typed in full they still run.
     */
    @Test
    fun pluginIsOfferedAndScriptIsNot() {
        assertTrue(labels("plu").toString(), "plugin" in labels("plu") && "plugins" in labels("plu"))
        for (typed in listOf("s", "sc", "scr", "scri", "scrip")) {
            assertTrue(labels(typed).toString(), labels(typed).none { it == "script" || it == "scripts" })
        }
        assertTrue(lines("plugin ").toString(), lines("plugin ").containsAll(listOf("plugin ls", "plugin new", "plugin get")))
        assertTrue(lines("help plu").toString(), "help plugin" in lines("help plu"))
        assertTrue(lines("help scr").toString(), lines("help scr").none { it == "help script" || it == "help scripts" })
        assertTrue(lines("gui ").toString(), "gui plugins" in lines("gui ") && "gui scripts" !in lines("gui "))
        assertTrue(lines("gui s").toString(), "gui scripts" !in lines("gui s"))
    }

    /** `plugin page` is one of `plugin`'s subcommands, offered with Lab off, and takes on or off. */
    @Test
    fun pluginPageIsOffered() {
        assertTrue(lines("plugin pa").toString(), "plugin page" in lines("plugin pa"))
        assertTrue(lines("plugin p").toString(), lines("plugin p").containsAll(listOf("plugin page", "plugin pin")))
        assertTrue(lines("plugin page x ").toString(), lines("plugin page x ").containsAll(listOf("plugin page x on", "plugin page x off")))
    }

    /** `[days]` or `[n]` in a usage line is a value to type, not a word to offer. */
    @Test
    fun placeholdersAreNotOffered() {
        for (cmd in listOf("unlocks", "usage", "calls", "installs", "agenda")) {
            val offered = labels(cmd) + lines("$cmd ")
            assertFalse(
                "$cmd offers $offered",
                offered.any { it.endsWith(" days") || it.endsWith(" n") })
        }
    }

    @Test
    fun configKeysThenValues() {
        assertTrue("font.size" in labels("config set font.s"))
        assertTrue(
            lines("config set clock.24h ").containsAll(
                listOf(
                    "config set clock.24h on",
                    "config set clock.24h off"
                )
            )
        )
        assertTrue("amber" in labels("theme am"))
        assertTrue(labels("config set no.such.key ").isEmpty())
    }

    /** `config set tty.<part> ` offers gui and tty, and says beside each what it does, as `home.style` does. */
    @Test
    fun theTtyPartsOfferTheirValuesWithNotes() {
        val parts = listOf(
            Keys.TTY_SUGGESTIONS,
            Keys.TTY_SELECTOR,
            Keys.TTY_KEYBAR,
            Keys.TTY_QUICK_ACTIONS,
            Keys.TTY_MENU,
        )
        assertTrue(
            labels("config set tty.").toString(),
            labels("config set tty.").containsAll(parts.map { it.key })
        )
        for (key in parts + Keys.HOME_STYLE) {
            val rows = completer.suggestions("config set ${key.key} ").filterIsInstance<Suggestion.Completion>()
            for (value in listOf("gui", "tty")) {
                val row = rows.firstOrNull { it.replacement.trim() == "config set ${key.key} $value" }
                assertEquals("${key.key} $value", key.notes[value], row?.help)
            }
        }
    }

    @Test
    fun fontOffersSansAndItsModes() {
        assertTrue(lines("font s").toString(), "font sans" in lines("font s"))
        assertTrue(lines("font sans p").toString(), "font sans prompt" in lines("font sans p"))
        assertTrue(
            lines("font sans ").containsAll(
                listOf(
                    "font sans off",
                    "font sans prompt",
                    "font sans all"
                )
            )
        )
    }

    @Test
    fun historyContinuesTheLine() {
        history = listOf("search kotlin flow", "search compose", "note buy milk")
        assertTrue(lines("search ko").toString(), "search kotlin flow" in lines("search ko"))
        assertFalse("search compose" in lines("search ko"))
    }

    @Test
    fun todoDoneOffersOnlyOpenItems() {
        val now = System.currentTimeMillis()
        todos = listOf(Todo(1, "milk", false), Todo(2, "bread", true))
        assertTrue(lines("todo done ").toString(), "todo done 1" in lines("todo done "))
        assertFalse("todo done 2" in lines("todo done "))
        assertTrue("todo undo 2" in lines("todo undo "))
    }

    /** `todo done`, `undo` and `rm` take several: each place offers those that aren't typed yet. `due` and `edit` take one. */
    @Test
    fun todoOffersTheOnesNotTypedYet() {
        todos = listOf(Todo(1, "milk", false), Todo(2, "bread", false), Todo(3, "eggs", true))
        assertEquals(listOf("todo done 1 2"), lines("todo done 1 "))
        assertEquals(listOf("todo rm 3 1", "todo rm 3 2"), lines("todo rm 3 "))
        assertEquals(listOf("todo rm 3 2"), lines("todo rm 3 br"))
        assertEquals(listOf("todo pin 1 2"), lines("todo pin 1 "))
        assertEquals(emptyList<String>(), lines("todo due 1 "))
        assertEquals(lines("todo done "), lines("todo Done "))
    }

    /** Commands and settings by what they do: `flash` finds torch, `silent` ring, `24` the 24-hour clock. */
    @Test
    fun commandsAndSettingsByWhatTheyDo() {
        assertTrue(labels("flash").toString(), "torch" in labels("flash"))
        assertTrue(labels("silent").toString(), "ring" in labels("silent"))
        assertTrue(labels("music").toString(), "media" in labels("music"))
        for (word in listOf("colors", "colours")) assertTrue(labels(word).toString(), "theme" in labels(word))
        assertTrue(lines("24").toString(), "config set clock.24h" in lines("24"))
        // A command's own name doesn't bring in others that mention it.
        assertTrue(labels("clear").none { it == "crashes" || it == "notifs" })
        assertTrue(labels("fl").none { it == "torch" })
    }

    /** `= …` shows the answer while you type; a tap puts it in the prompt. */
    @Test
    fun theAnswerShowsAsYouType() {
        val first = completer.suggestions("= 2^10").first() as Suggestion.Completion
        assertEquals("= 1024", first.label)
        assertEquals("= 1024", first.replacement)
        assertEquals("5 km = 3.1069 mi", completer.suggestions("= 5 km in mi").first().label)
        // Drawn large, as Enter logs it: the value, and what it answers under it.
        assertEquals("1024" to "2^10 · tap to continue", first.big)
        assertEquals(
            "3.1069 mi" to "5 km · tap to continue",
            (completer.suggestions("= 5 km in mi").first() as Suggestion.Completion).big
        )
        assertTrue(completer.suggestions("= 2 +").isEmpty())
        // Without the `=` too, with Lab's Answers, when no command or app has that name.
        val lines = listOf("2^10", "5 km in mi", "days until 2099-03-14")
        for (line in lines) assertFalse(line, completer.suggestions(line).any { it is Suggestion.Completion && it.big != null })
        withLab(Lab.Feature.ANSWERS) {
            assertEquals("= 1024", completer.suggestions("2^10").first().label)
            assertEquals("5 km = 3.1069 mi", completer.suggestions("5 km in mi").first().label)
            assertEquals("remind 2099-03-14 ", (completer.suggestions("days until 2099-03-14").first() as Suggestion.Completion).replacement)
        }
        for (line in lines) assertFalse(line, completer.suggestions(line).any { it is Suggestion.Completion && it.big != null })
    }

    /** The names after a pipe, and the days after `data` and `agenda`, come with Lab's Answers alone. */
    @Test
    fun whatAnswersAddsAfterACommand() {
        fun rows(text: String) = completer.suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement.trim() }
        fun added() = listOf("help | copy" to "help | c", "data yesterday" to "data ", "unlocks yesterday" to "unlocks ", "agenda tomorrow" to "agenda ")
            .filter { (line, typed) -> line in rows(typed) }.map { it.first }
        assertEquals(emptyList<String>(), added())
        withLab(Lab.Feature.ANSWERS) { assertEquals(listOf("help | copy", "data yesterday", "unlocks yesterday", "agenda tomorrow"), added()) }
    }

    @Test
    fun theTypedLineIsNotOfferedAgain() {
        history = listOf("echo hi")
        assertFalse(lines("echo hi").contains("echo hi"))
    }

    @Test
    fun appsAreSuggestedByName() {
        val app =
            apps.apps.value.first { it.profile.kind == ProfileKind.PERSONAL && it.label.length >= 4 }
        val found = completer.suggestions(app.label.take(4)).filterIsInstance<Suggestion.App>()
        assertTrue(
            "${app.label} not in ${found.map { it.label }}",
            found.any { it.app.key == app.key })
    }

    /** The line of an app's row opens that app, and no copy of it or app of the same name. */
    @Test
    fun anAppsLineOpensThatApp() {
        for (app in apps.apps.value.filter { !it.hidden && !it.profile.quiet }.take(6)) {
            val row = completer.suggestions("open ${app.label}").filterIsInstance<Suggestion.App>().first { it.app.key == app.key }
            assertTrue(row.line, row.line.startsWith("open "))
            val args = com.mtwabpin.kolahal.commands.CommandParsing.words(row.line).args
            val found = apps.search(
                com.mtwabpin.kolahal.commands.CommandParsing.withoutFlags(args),
                com.mtwabpin.kolahal.apps.ProfileKind.fromFlags(args),
            )
            assertEquals(row.line, app.key, found.first().key)
        }
    }

    /** Two letters swapped still find the app, when nothing matches as typed; it never launches as you type. */
    @Test
    fun aSlipStillFindsTheApp() {
        val (app, slip) = apps.apps.value.asSequence()
            .filter {
                it.profile.kind == ProfileKind.PERSONAL && it.label.length >= 5 && it.label.all(
                    Char::isLetter
                )
            }
            .map { it to it.label.lowercase().let { l -> "" + l[1] + l[0] + l.drop(2) } }
            .first { (_, slip) -> apps.searchRanked(slip).all { it.second == 5 } }
        assertTrue(
            "$slip should find ${app.label}",
            completer.suggestions(slip).any { it is Suggestion.App && it.app.key == app.key })
        assertTrue(
            InstantRun.target(
                slip,
                InstantRun.APPS,
                2,
                rankedApps = { apps.searchRanked(it) },
                appLabel = { it.label },
                commands = emptyMap(),
                aliases = emptyMap(),
                scriptCommands = emptyList()
            ) == null
        )
    }

    @Test
    fun emptyPromptFollowsSuggestionsIdle() {
        assertTrue(completer.suggestions("").isEmpty())
        config.set(Keys.SUGGEST_IDLE, "on")
        // Most-used apps, never more than `suggestions`.
        val app = apps.apps.value.first { it.profile.kind == ProfileKind.PERSONAL }
        // The app's launches as they were, put back after: one more counts for good.
        val usage = com.mtwabpin.kolahal.data.Stores.APP_USAGE.open(context)
        val launchesBefore = usage.getString("launch:${app.key}", null)
        try {
            com.mtwabpin.kolahal.apps.AppPrefs.get(context).recordLaunch(app.key)
            val idle = completer.suggestions("")
            assertTrue(
                idle.toString(),
                idle.size <= config[Keys.SUGGESTIONS] && idle.all { it is Suggestion.App })
            assertTrue(idle.toString(), idle.any { (it as Suggestion.App).app.key == app.key })
        } finally {
            usage.edit().putString("launch:${app.key}", launchesBefore).commit()
        }
    }

    /**
     * A command offered to nobody (`skill.md`) is suggested for no prefix of its name, not for the
     * whole name, not after `help`, and not by the words of its description.
     */
    @Test
    fun aHiddenCommandIsNeverSuggested() {
        val name = com.mtwabpin.kolahal.commands.SkillText.NAME
        val typed = (1..name.length).map { name.take(it) } + listOf("help ", "help sk", "assistant", "shaders")
        for (text in typed) {
            val offered = completer.suggestions(text).filterIsInstance<Suggestion.Completion>()
                .filter { name in it.label || name in it.replacement }
            assertTrue("$text: $offered", offered.isEmpty())
        }
    }

    /** Typed in full, `skill.md` offers its words: the two focused guides. */
    @Test
    fun skillMdTypedInFullOffersItsWords() {
        val name = com.mtwabpin.kolahal.commands.SkillText.NAME
        fun offered(text: String) = completer.suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement }
        assertEquals(listOf("$name shaders ", "$name widgets "), offered("$name "))
        assertEquals(listOf("$name widgets "), offered("$name wi"))
        assertEquals(emptyList<String>(), offered("$name widgets "))
    }
}

/** Completions: synonyms, ordering, case, what each argument offers, icons. */
@RunWith(AndroidJUnit4::class)
class CompleterReviewTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val apps = AppRepository.get(context)

    private var history = emptyList<String>()
    private var todos = emptyList<Todo>()
    private var feeds = emptyList<com.mtwabpin.kolahal.feeds.FeedInfo>()
    private var shared = listOf("moon")
    private val completer = Completer(context, object : Completer.Data {
        override val history get() = this@CompleterReviewTest.history
        override val scripts = listOf(
            Script(
                1,
                "ona",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "-- @command\n-- @desc Says hi\nreturn 1",
                0,
                true,
                false,
                null,
                null
            ),
            Script(
                2,
                "offb",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "-- @option icon drop The icon\n-- @option units metric|imperial\nreturn 1",
                0,
                false,
                false,
                null,
                null
            ),
            // Both keep a status line: the first is pinned to the top, the second isn't.
            Script(
                3,
                "pinc",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "status('x')",
                0,
                true,
                false,
                null,
                null,
                access = mapOf(com.mtwabpin.kolahal.script.ScriptAccess.HEADER to true)
            ),
            Script(
                4,
                "stad",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "status('y')",
                0,
                true,
                false,
                null,
                null
            ),
            // Two that are off, with a status line: one not pinned, one pinned.
            Script(
                5,
                "offs",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "status('z')",
                0,
                false,
                false,
                null,
                null
            ),
            Script(
                6,
                "offp",
                com.mtwabpin.kolahal.data.ScriptLang.LUA,
                "status('w')",
                0,
                false,
                false,
                null,
                null,
                access = mapOf(com.mtwabpin.kolahal.script.ScriptAccess.HEADER to true)
            ),
        )
        override val commandNames = listOf("ona")
        override val scriptUsages = emptyMap<String, String>()
        override val scriptDescriptions = mapOf("ona" to "Says hi")
        override val statusNames = emptySet<String>()
        override val feeds get() = this@CompleterReviewTest.feeds
        override val todos get() = this@CompleterReviewTest.todos
        override val notes = emptyList<com.mtwabpin.kolahal.productivity.Note>()
        override val reminders = emptyList<com.mtwabpin.kolahal.productivity.Reminder>()
        override fun isCopy(plugin: String) = plugin == "pinc"
        override val sharedNames get() = shared
        override val scriptSources = listOf("alice/scripts")
    })

    @get:Rule
    val configReset = ConfigReset()

    @Before
    fun setUp() {
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
    }

    private fun rows(text: String) =
        completer.suggestions(text).filterIsInstance<Suggestion.Completion>()

    private fun lines(text: String) = rows(text).map { it.replacement.trim() }
    private fun labels(text: String) = completer.suggestions(text).map { it.label }

    @Test
    fun synonymsCompleteLikeTheirCommandAndKeepTheirSpelling() {
        assertTrue(lines("ls wor").toString(), "ls work" in lines("ls wor"))
        assertTrue(lines("cls hi").toString(), "cls history" in lines("cls hi"))
        assertTrue(lines("screentime ").toString(), "screentime 7" in lines("screentime "))
    }

    /** Enter runs the command typed: it is the first row, marked, then its options, then longer commands. */
    @Test
    fun aWholeCommandsOptionsComeBeforeLongerCommands() {
        val all = completer.suggestions("feed")
        assertEquals("feed", all.first().label)
        assertTrue(all.first().enter)
        assertEquals("feed add", all[1].label)
        assertTrue(labels("feed").toString(), "feeds" in labels("feed"))
        assertTrue(all.drop(1).none { it.enter })
    }

    /**
     * `unhide` offers the hidden apps and `unpin` the pinned ones, before a letter is typed; `pin` and
     * `hide` offer only apps not pinned or hidden yet. Earlier lines aren't offered: they may name an app
     * that has changed since.
     */
    @Test
    fun hideAndPinOfferOnlyTheAppsTheyCanChange() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        val (hidden, pinned) = apps.apps.value.filter { !it.hidden && it.profile.kind == ProfileKind.PERSONAL }
            .distinctBy { it.label }.take(2)
        val pinnedBefore = prefs.pinned()
        fun rows(text: String) =
            completer.suggestions(text).filterIsInstance<Suggestion.Completion>()
        try {
            pinnedBefore.forEach { prefs.setPinned(it, false) }
            prefs.setPinned(pinned.key, true)
            prefs.setHidden(hidden.key, true)
            apps.refresh()
            eventually(5_000) { apps.apps.value.single { it.key == hidden.key }.hidden }
            history = listOf(
                "unhide ${pinned.label}",
                "hide ${hidden.label}",
                "pin ${pinned.label}",
                "unpin ${hidden.label}"
            )

            val unhide = rows("unhide ")
            assertTrue(
                unhide.toString(),
                unhide.any { it.app?.key == hidden.key } && unhide.all {
                    it.app != null && prefs.isHidden(it.app!!.key)
                })
            assertEquals(listOf(pinned.key), rows("unpin ").map { it.app?.key })
            val pin = rows("pin ")
            assertTrue(
                pin.toString(),
                pin.isNotEmpty() && pin.all { it.app != null && it.app!!.key != pinned.key })
            assertTrue(rows("pin ${pinned.label}").none { it.app?.key == pinned.key })
            assertTrue(rows("hide ${hidden.label}").none { it.app?.key == hidden.key })
            // Typing narrows them, and the first row is the app Enter acts on.
            val unpin = rows("unpin ${pinned.label.take(2)}")
            assertTrue(
                unpin.toString(),
                unpin.first().app?.key == pinned.key && unpin.first().enter
            )
            assertTrue(
                rows("unhide ${hidden.label.take(2)}").first()
                    .let { it.app?.key == hidden.key && it.enter })
        } finally {
            history = emptyList()
            prefs.setHidden(hidden.key, false)
            prefs.pinned().forEach { prefs.setPinned(it, false) }
            pinnedBefore.forEach { prefs.setPinned(it, true) }
            apps.refresh()
            eventually(5_000) { !apps.apps.value.single { it.key == hidden.key }.hidden }
        }
    }

    /** Only a row Enter acts on is marked: not `torch on` when Enter toggles, but the app `open` picks. */
    @Test
    fun theEnterRowIsWhatEnterDoes() {
        assertEquals("torch", labels("torch").first())
        assertTrue(labels("torch").toString(), "torch on" in labels("torch"))
        assertTrue(completer.suggestions("torch").first().enter)
        assertTrue(completer.suggestions("torch ").none { it.enter })
        // Part of a command's name, and no app's: Enter says it isn't one.
        val partial = listOf("torc", "restar", "crashe").first { apps.searchRanked(it).isEmpty() }
        assertTrue(completer.suggestions(partial).none { it.enter })
        // One word, and not a command's name, so Enter launches it.
        val app = apps.apps.value.first {
            it.profile.kind == ProfileKind.PERSONAL && it.label.length >= 4 && ' ' !in it.label &&
                    it.label.lowercase() !in CommandCatalog.COMMAND_NAMES && it.label.lowercase() !in CommandCatalog.SYNONYMS
        }
        val best = apps.search(app.label.take(4)).first()
        val open = completer.suggestions("open ${app.label.take(4)}")
        assertTrue(
            open.toString(),
            (open.first() as Suggestion.App).app == best && open.first().enter
        )
        assertTrue(
            completer.suggestions(best.label).first()
                .let { it is Suggestion.App && it.app == best && it.enter })
    }

    /** A command turned off (commands.off) isn't offered: its names are plain words, so Enter launches the app they match. */
    @Test
    fun aCommandTurnedOffIsntOffered() {
        val config = com.mtwabpin.kolahal.data.Config.get(context)
        assertTrue("yt" in labels("y"))
        assertTrue(config.set(com.mtwabpin.kolahal.data.Keys.COMMANDS_OFF, "yt,contacts"))
        assertFalse(labels("y").toString(), "yt" in labels("y"))
        assertFalse(labels("help y").toString(), "yt" in labels("help y"))
        assertTrue("no options after it", rows("contacts ").isEmpty())
        // `contact` was another name for the command; now Enter opens the Contacts app.
        val contacts =
            apps.apps.value.firstOrNull { it.label == "Contacts" && it.profile.kind == ProfileKind.PERSONAL }
        org.junit.Assume.assumeTrue("the Contacts app", contacts != null)
        assertTrue(
            completer.suggestions("contact").first()
                .let { it is Suggestion.App && it.app.key == contacts!!.key && it.enter })
    }

    /** Among the commands; an app Enter would launch still comes before them. */
    @Test
    fun commandsUsedLatelyComeFirst() {
        history = listOf("todo milk", "help")
        assertEquals("todo", rows("t").first().label)
        history = emptyList()
        assertEquals("torch", rows("t").first().label)
    }

    @Test
    fun namesMatchInAnyCase() {
        assertTrue(labels("theme Am").toString(), "amber" in labels("theme Am"))
        assertTrue(
            labels("config set Font.S").toString(),
            "font.size" in labels("config set Font.S")
        )
        assertTrue(
            lines("script every ona ").toString(),
            "script every ona 1h" in lines("script every ona ")
        )
        assertTrue("script at ona off" in lines("script at ona "))
        assertTrue("script data ona clear" in lines("script data ona "))
        // Offered, but never what Enter makes of a part of it: it deletes.
        entersAs("script data ona cl", null)
    }

    @Test
    fun scriptSubcommandsOfferWhatTheyTake() {
        assertEquals(listOf("script get moon"), lines("script get m"))
        assertEquals(listOf("script install moon"), lines("script install m"))
        assertEquals(listOf("script diff pinc"), lines("script diff "))
        assertEquals(listOf("script new x js"), lines("script new x j"))
        assertTrue("script new x widget-list" in lines("script new x w"))
        assertEquals(listOf("script sources", "script source"), lines("script sour"))
        assertEquals(listOf("script source add", "script source rm"), lines("script source "))
        assertEquals(listOf("script source rm alice/scripts"), lines("script source rm "))
        assertTrue(lines("script sources ").isEmpty())
        assertTrue(lines("script ls ").isEmpty())
        assertEquals(listOf("script on offb", "script on offs", "script on offp"), lines("script on "))
        assertEquals(listOf("script on offb offs", "script on offb offp"), lines("script on offb "))
        assertEquals(
            listOf("script off ona", "script off pinc", "script off stad"),
            lines("script off ")
        )
        // Only what the command can act on: unpin offers the pinned scripts, on or off; pin, the ones
        // that are on, with a status line not pinned yet. One that is off would show nothing pinned.
        assertEquals(listOf("script unpin pinc", "script unpin offp"), lines("script unpin "))
        assertEquals(listOf("script pin stad"), lines("script pin "))
        assertTrue(lines("script pin of").isEmpty())
        assertTrue(
            lines("script notify ona ").containsAll(
                listOf(
                    "script notify ona on",
                    "script notify ona off"
                )
            )
        )
    }

    /** `script set` offers an icon option's icon names, as it offers a choice's words; other options get none. */
    @Test
    fun scriptSetOffersTheIconNames() {
        val co = lines("script set offb icon co")
        assertTrue(co.toString(), co.containsAll(listOf("script set offb icon code", "script set offb icon coffee")))
        assertTrue(co.toString(), co.all { it.startsWith("script set offb icon co") })
        assertTrue(lines("script set offb icon ").toString(), "script set offb icon alarm" in lines("script set offb icon "))
        assertEquals(listOf("script set offb units metric", "script set offb units imperial", "script set offb units --reset"), lines("script set offb units "))
    }

    /**
     * `allow ` offers each access this build has, with what it is for, so the two about notifications read
     * apart; `allow notif` finds both, by the second half of their words. The commands that asked for an
     * access themselves offer that no more.
     */
    @Test
    fun allowOffersEachAccess() {
        val offered = com.mtwabpin.kolahal.commands.Accesses.OFFERED
        val rows = rows("allow ")
        assertEquals(offered.map { "allow ${it.word}" }, rows.map { it.replacement.trim() }.filter { it.startsWith("allow ") }.take(offered.size))
        val notif = rows("allow notif").associate { it.label to it.help }
        assertEquals(setOf("send-notifications", "read-notifications"), notif.keys)
        assertTrue(notif.toString(), notif.getValue("send-notifications")!!.startsWith("Notifications: send"))
        assertTrue(notif.toString(), notif.getValue("read-notifications")!!.startsWith("Notification access: read"))
        assertEquals(listOf("read-notifications"), rows("allow read").map { it.label })
        for ((typed, gone) in listOf(
            "dnd " to "dnd access",
            "brightness " to "brightness access",
            "notifs " to "notifs enable",
            "agenda -" to "agenda --allow",
            "calls -" to "calls --allow",
        )) assertFalse(lines(typed).toString(), gone in lines(typed))
    }

    @Test
    fun valuesAfterAnId() {
        assertTrue(
            lines("feed notify 3 ").containsAll(
                listOf(
                    "feed notify 3 on",
                    "feed notify 3 off"
                )
            )
        )
        assertTrue(lines("feed history 3 ").containsAll(listOf("feed history 3 on", "feed history 3 off")))
        assertTrue(lines("feed every 3 ").toString(), "feed every 3 30m" in lines("feed every 3 "))
        assertTrue(
            lines("config set gesture.double-tap ").containsAll(
                listOf(
                    "config set gesture.double-tap lock",
                    "config set gesture.double-tap none"
                )
            )
        )
        assertTrue(lines("remind ").toString(), "remind every" in lines("remind "))
        assertFalse(lines("remind ").toString(), "remind exact" in lines("remind "))
        assertTrue(lines("remind ").toString(), "remind past" in lines("remind "))
        assertTrue(lines("remind past ").toString(), lines("remind past ").containsAll(listOf("remind past clear", "remind past rm")))
        assertTrue(
            labels("agenda ").toString(),
            labels("agenda ").containsAll(listOf("today", "3 days"))
        )
    }

    /**
     * `feed tag <id>` offers the tags other feeds have, `feed untag <id>` the feed's own; a listing or
     * reading subcommand offers the tags in use after the feeds.
     */
    @Test
    fun feedTagsAreOffered() {
        feeds = listOf(feedInfo(1, "Alpha", "tech", "linux"), feedInfo(2, "Bravo", "tech"), feedInfo(3, "Charlie", "news"), feedInfo(4, "Delta"))
        assertTrue(lines("feed t").toString(), "feed tag" in lines("feed t"))
        assertEquals(listOf("feed tag 1", "feed tag 2", "feed tag 3", "feed tag 4"), lines("feed tag "))
        assertEquals("only the feeds with a tag", listOf("feed untag 1", "feed untag 2", "feed untag 3"), lines("feed untag "))
        // The most used first, without those the feed has.
        assertEquals(listOf("feed tag 3 tech", "feed tag 3 linux"), lines("feed tag 3 "))
        assertEquals(listOf("feed tag 4 linux"), lines("feed tag 4 li"))
        assertEquals(listOf("feed tag 4 #linux"), lines("feed tag 4 #li"))
        assertEquals(listOf("feed untag 1 #tech"), lines("feed untag 1 #te"))
        assertEquals(listOf("feed untag 1 tech", "feed untag 1 linux"), lines("feed untag 1 "))
        assertEquals(emptyList<String>(), lines("feed untag 4 "))

        assertEquals(listOf("feed ls #tech", "feed ls #linux", "feed ls #news"), lines("feed ls "))
        for (sub in listOf("read", "all", "open", "fetch", "refresh")) {
            val offered = lines("feed $sub ")
            assertEquals(listOf("feed $sub 1", "feed $sub 2", "feed $sub 3", "feed $sub 4", "feed $sub #tech"), offered.take(5))
            assertEquals(listOf("feed $sub #linux"), lines("feed $sub #li"))
        }
        // These take one feed.
        assertTrue(lines("feed off ").toString(), lines("feed off ").none { '#' in it })
        feeds = emptyList()
        assertEquals(emptyList<String>(), lines("feed ls "))
    }

    private fun feedInfo(id: Long, title: String, vararg tags: String) = com.mtwabpin.kolahal.feeds.FeedInfo(
        id, "https://example.com/$id", title, unread = 0, total = 0, lastFetch = null, lastStatus = null,
        notify = false, intervalMin = 60, enabled = true, tags = tags.toList(),
    )

    @Test
    fun staleNumberedLinesAndCoveredLinesAreLeftOut() {
        val now = System.currentTimeMillis()
        todos = listOf(Todo(1, "milk", false))
        history = listOf("todo done 3", "todo done 1")
        assertEquals(listOf("todo done 1"), lines("todo done "))
        val app =
            apps.apps.value.first { it.profile.kind == ProfileKind.PERSONAL && it.label.length >= 4 }
        history = listOf("open ${app.label.lowercase()}")
        assertTrue(lines("open ${app.label.take(4)}").none {
            it.equals(
                "open ${app.label}",
                ignoreCase = true
            )
        })
    }

    /** Places and months complete; `time` like `date`, keeping its spelling. */
    @Test
    fun datePlacesAndCalMonthsComplete() {
        assertTrue(lines("date new y").toString(), "date New York" in lines("date new y"))
        assertTrue(
            lines("date london tok").toString(),
            "date london Tokyo" in lines("date london tok")
        )
        assertTrue(lines("time tok").toString(), "time Tokyo" in lines("time tok"))
        val month = java.time.Month.DECEMBER.getDisplayName(
            java.time.format.TextStyle.FULL,
            java.util.Locale.getDefault()
        ).lowercase()
        assertTrue(
            lines("cal ${month.take(3)}").toString(),
            "cal $month" in lines("cal ${month.take(3)}")
        )
        assertTrue(lines("cal $month 2").isEmpty())
    }

    @Test
    fun personalAppsCarryNoTagAndRowsHaveIcons() {
        val app =
            apps.apps.value.first { it.profile.kind == ProfileKind.PERSONAL && it.label.length >= 4 }
        assertTrue(
            labels("info ${app.label.take(4)}").toString(),
            app.label in labels("info ${app.label.take(4)}")
        )
        assertTrue(rows("log only ").all { it.icon == com.mtwabpin.kolahal.R.drawable.ic_visibility })
        assertEquals("Says hi", rows("on").first { it.label == "ona" }.help)
        assertEquals(
            com.mtwabpin.kolahal.R.drawable.ic_extension,
            rows("on").first { it.label == "ona" }.icon
        )
    }

    /** The first row, when it is Enter's ([Suggestion.enter]): its line. Null when no row is. */
    private fun enterRow(text: String): String? = completer.suggestions(text).firstOrNull()?.takeIf { it.enter }
        ?.let { (it as Suggestion.Completion).replacement.trim() }

    /**
     * Checks that [text] has [line] as Enter's row and Enter's line ([Completer.enterLine]), or neither
     * when [line] is null: the highlight and what Enter runs agree.
     */
    private fun entersAs(text: String, line: String?) {
        assertEquals("Enter's line for '$text'", line, completer.enterLine(text))
        assertEquals("Enter's row for '$text'", line, enterRow(text))
        assertTrue(text, completer.suggestions(text).drop(1).none { it.enter })
    }

    /** `config get` and `config reset` take several keys and no value, so the place after a key offers other keys. */
    @Test
    fun configGetAndResetOfferMoreKeys() {
        for (sub in listOf("get", "reset")) {
            val rows = lines("config $sub clock.24h ")
            assertTrue(rows.toString(), "config $sub clock.24h font.size" in rows.map { it.trim() })
            assertTrue(rows.toString(), rows.none { it.trim() == "config $sub clock.24h on" || it.trim() == "config $sub clock.24h clock.24h" })
        }
        assertTrue("all" in labels("config reset "))
        assertFalse("all" in labels("config get "))
        entersAs("config get clock.24h font.si", "config get clock.24h font.size")
        entersAs("config reset al", null)
    }

    /** `gui fe`: only feeds starts with it, so its row is first and highlighted, and Enter runs it. */
    @Test
    fun aValueOnlyOneFitsIsWhatEnterRuns() {
        entersAs("gui fe", "gui feeds")
        // Any case: the line keeps what was typed, the row is the command's own spelling.
        assertEquals("GUI feeds", completer.enterLine("GUI Fe"))
        // settings, scripts, shaders, setup: the lists aren't ordered by likelihood, so none.
        entersAs("gui s", null)
        // A screen's other name, even one that starts with a figure: `2fa` for the 2FA codes.
        entersAs("gui 2", "gui 2fa")
        entersAs("gui 2f", "gui 2fa")
        entersAs("gui tot", "gui totp")
        // A whole value runs as typed, as before.
        entersAs("gui feeds", null)
        // A name that fits nothing stays, and `gui` says so.
        entersAs("gui zq", null)
        entersAs("theme ro", "theme rose-pine")
        entersAs("theme gruvbox", null)
        entersAs("help torc", "help torch")
        // A phone's keyboard starts a word with a capital: a subcommand is itself all the same.
        entersAs("script Off st", "script off stad")
        entersAs("font fi", "font fira-code")
        entersAs("font sans pr", "font sans prompt")
        entersAs("crashes s", "crashes share")
        entersAs("feed rea", "feed read")
        entersAs("dnd al", "dnd alarms")
        // After `&&`, the command being typed.
        entersAs("echo a && gui fe", "echo a && gui feeds")
    }

    /**
     * A line that is no command and no app gets rows that save it. Enter runs the reminder when the line has
     * a time, else the line as typed, which is told it isn't a command.
     */
    @Test
    fun aLineThatMatchesNothingCanBeSaved() {
        Config.get(context).set(Keys.SUGGESTIONS_SAVE_LINE, "on")
        val word = "zqdentist"
        assertTrue(apps.search(word).isEmpty())
        val timed = "$word tomorrow 10:30"
        entersAs(timed, "remind $timed")
        val rows = completer.suggestions(timed).filterIsInstance<Suggestion.Completion>()
        assertEquals(listOf("Remind me", "Add a todo", "Save as a note", "Search the web"), rows.map { it.label })
        assertEquals(
            listOf("remind $timed", "todo add $word due tomorrow 10:30", "note $timed", "search $timed"),
            rows.map { it.replacement },
        )
        assertTrue(rows.toString(), rows.all { it.runs && it.help!!.startsWith(word) && it.icon != null })
        entersAs(word, null)
        assertEquals(listOf("todo add $word", "note $word", "search $word"), completer.suggestions(word).map { (it as Suggestion.Completion).replacement })
        entersAs("$word x", null)
        // Only a day: the reminder's row shows, not highlighted, and Enter leaves the line as typed.
        entersAs("$word friday", null)
        assertEquals("remind friday 09:00 $word", (completer.suggestions("$word friday").first() as Suggestion.Completion).replacement)
        // After `&&` a tap puts the row in the line, with the command before it.
        val chained = completer.suggestions("echo a && $timed").first() as Suggestion.Completion
        assertEquals("echo a && remind $timed", chained.replacement)
        assertFalse(chained.runs)
        assertEquals("echo a && remind $timed", completer.enterLine("echo a && $timed"))
    }

    /** With Lab's switches off such a line has no rows but earlier lines, no app's either, and Enter runs it as typed. */
    @Test
    fun withoutLabALineThatMatchesNothingHasNoRows() {
        for (line in listOf("zqdentist", "zqdentist tomorrow 10:30", "zqdentist x")) {
            assertEquals(line, emptyList<Suggestion>(), completer.suggestions(line))
            entersAs(line, null)
            entersAs("echo a && $line", null)
        }
        val app = apps.apps.value.first {
            !it.hidden && it.profile.kind == ProfileKind.PERSONAL && it.label.substringBefore(' ').lowercase() !in CommandCatalog.RESERVED_NAMES
        }
        assertTrue(completer.suggestions("${app.label} ").none { it is Suggestion.App })
    }

    /**
     * App shortcuts are found by their names: below the apps, at most three, a tap starts one, and Enter starts
     * the first when no app and no command matches. None for one letter, nor with `open` turned off.
     */
    @Test
    fun appShortcutsAreFoundByTheirNames(): Unit = withLab(Lab.Feature.APP_SHORTCUTS) {
        // One word that no command takes, alone in its name: the line that starts a shortcut names the app by it.
        val app = apps.apps.value.first { a ->
            !a.hidden && a.profile.kind == ProfileKind.PERSONAL && a.label.all(Char::isLetter) &&
                    a.label.lowercase() !in CommandCatalog.RESERVED_NAMES &&
                    apps.apps.value.count { it.label.equals(a.label, ignoreCase = true) } == 1
        }
        fun shortcut(label: String, rank: Int) = com.mtwabpin.kolahal.apps.NamedShortcut(app, listOf(app.label.lowercase()), label, rank = rank)
        val config = Config.get(context)
        try {
            apps.standInShortcutsForTests(
                listOf("Zqnew tab", "Zqnew window", "Zqnew note", "Zqnew chat", "Zq && zq").mapIndexed { i, label -> shortcut(label, i) },
            )
            // They are read off the main thread: a moment after the first letter.
            assertTrue(eventually(5_000) { completer.suggestions("zqnew").any { it is Suggestion.Completion && it.app != null } })
            val rows = completer.suggestions("zqnew").filterIsInstance<Suggestion.Completion>()
            assertEquals(listOf("tab", "window", "note").map { "${app.label} › Zqnew $it" }, rows.map { it.label })
            assertTrue(rows.toString(), rows.all { it.runs && it.app?.key == app.key })
            entersAs("zqnew", "open ${app.label}:Zqnew tab")
            entersAs("zqnew w", "open ${app.label}:Zqnew window")
            // With the app's name first.
            entersAs("${app.label.lowercase()} zqnew ch", "open ${app.label}:Zqnew chat")
            // A name a line can't hold as it is, and one letter: none.
            assertTrue(completer.suggestions("zq &").none { it is Suggestion.Completion && it.app != null })
            assertTrue(completer.suggestions("z").none { it is Suggestion.Completion && it.app != null })
            // Enter picks the best of several only with launch.top, as for apps.
            config.set(Keys.LAUNCH_TOP, "off")
            entersAs("zqnew", null)
            config.set(Keys.LAUNCH_TOP, "on")
            config.set(Keys.COMMANDS_OFF, "open")
            entersAs("zqnew", null)
            assertTrue(completer.suggestions("zqnew").none { it is Suggestion.Completion && it.app != null })
            // With Lab off none shows, though they were read.
            config.set(Keys.COMMANDS_OFF, "")
            assertTrue(completer.suggestions("zqnew").isNotEmpty())
            config.set(Keys.LAB_ON, "off")
            assertEquals(emptyList<Suggestion>(), completer.suggestions("zqnew"))
            entersAs("zqnew", null)
        } finally {
            apps.standInShortcutsForTests(null)
        }
    }

    /** An app comes before every shortcut, and Enter opens the app. */
    @Test
    fun appsComeBeforeShortcuts(): Unit = withLab(Lab.Feature.APP_SHORTCUTS) {
        val app = apps.apps.value.first { a ->
            !a.hidden && a.profile.kind == ProfileKind.PERSONAL && a.label.length >= 4 && a.label.all(Char::isLetter) &&
                    a.label.lowercase() !in CommandCatalog.RESERVED_NAMES
        }
        try {
            apps.standInShortcutsForTests(listOf(com.mtwabpin.kolahal.apps.NamedShortcut(app, listOf(app.label.lowercase()), app.label + " zqmore")))
            val typed = app.label.lowercase()
            assertTrue(eventually(5_000) { completer.suggestions(typed).any { it is Suggestion.Completion && it.runs } })
            val rows = completer.suggestions(typed)
            assertTrue(rows.toString(), rows.first().let { it is Suggestion.App && it.enter })
            assertTrue(rows.toString(), rows.indexOfLast { it is Suggestion.App } < rows.indexOfFirst { it is Suggestion.Completion && it.runs })
            assertNull(completer.enterLine(typed))
        } finally {
            apps.standInShortcutsForTests(null)
        }
    }

    /** Commands, their slips, an app's name and a command turned off keep what Enter does with them. */
    @Test
    fun aLineThatMatchesIsNotSaved() {
        Config.get(context).set(Keys.SUGGESTIONS_SAVE_LINE, "on")
        fun saves(text: String) = completer.suggestions(text).any { it is Suggestion.Completion && it.runs }
        for (line in listOf("torch", "torc", "todo zq tomorrow 10:30", "echo zq", "= 1", "flash")) assertFalse(line, saves(line))
        // A slip of `remind` keeps its "Did you mean": the rows are there to tap, and Enter runs the line as typed.
        entersAs("remnd zq tomorrow 10:30", null)
        // Two words that name an app: its row, as Enter opens it.
        val app = apps.apps.value.first {
            !it.hidden && it.profile.kind == ProfileKind.PERSONAL &&
                    it.label.substringBefore(' ').lowercase() !in CommandCatalog.RESERVED_NAMES
        }
        val named = completer.suggestions("${app.label} ")
        assertTrue(named.toString(), named.any { it is Suggestion.App && it.app.key == app.key })
        assertFalse(saves("${app.label} "))
        val config = Config.get(context)
        config.set(Keys.COMMANDS_OFF, "remind")
        entersAs("zqdentist tomorrow 10:30", null)
        assertFalse(saves("remind zq tomorrow 10:30"))
        config.set(Keys.COMMANDS_OFF, "")
        // With no suggestions shown, nothing says what Enter would do: it runs the line as typed.
        config.set(Keys.SUGGESTIONS, "0")
        assertNull(completer.enterLine("zqdentist tomorrow 10:30"))
    }

    /** Fresh, before any suggestion was worked out: Enter's line comes from the text alone. */
    @Test
    fun enterLineNeedsNoSuggestionsFirst() {
        val fresh = Completer(context, object : Completer.Data {
            override val history = emptyList<String>()
            override val scripts = emptyList<Script>()
            override val commandNames = emptyList<String>()
            override val scriptUsages = emptyMap<String, String>()
            override val statusNames = emptySet<String>()
            override val feeds = emptyList<com.mtwabpin.kolahal.feeds.FeedInfo>()
            override val todos = emptyList<Todo>()
            override val notes = emptyList<com.mtwabpin.kolahal.productivity.Note>()
            override val reminders = emptyList<com.mtwabpin.kolahal.productivity.Reminder>()
        })
        assertEquals("gui feeds", fresh.enterLine("gui fe"))
        assertEquals("theme rose-pine", fresh.enterLine("theme ro"))
    }

    /** Script names: what the subcommand offers; one that is there already but not offered counts too. */
    @Test
    fun aScriptsNameAfterItsSubcommand() {
        // stad is on: `script off` offers it.
        entersAs("script off st", "script off stad")
        // `script on` offers only the scripts that are off, and stad isn't: nothing.
        entersAs("script on st", null)
        // offb, offs and offp.
        entersAs("script on of", null)
        entersAs("script edit pi", "script edit pinc")
        entersAs("script diff pi", "script diff pinc")
        entersAs("script set offb un", "script set offb units")
        entersAs("script set offb units me", "script set offb units metric")
        entersAs("script ne", "script new")
        // Left out: a script deleted on a guess, a shared name (the list can be stale), a new name, an icon.
        entersAs("script rm pi", null)
        entersAs("script get m", null)
        entersAs("script install m", null)
        entersAs("script new o", null)
        entersAs("script set offb icon dr", null)
    }

    /** A setting's key, and the value of a key with a few choices or on/off. */
    @Test
    fun aSettingsKeyAndValue() {
        entersAs("config set font.si", "config set font.size")
        entersAs("config font.si", "config font.size")
        entersAs("config set theme.name ro", "config set theme.name rose-pine")
        entersAs("config set font.sans pr", "config set font.sans prompt")
        entersAs("config set header.show of", "config set header.show off")
        entersAs("config set header.show o", null)
        // A number, and `reset`, which would put back a setting on a guess.
        entersAs("config set font.size 1", null)
        entersAs("config reset font.si", null)
    }

    /** Free text, numbers, contacts, places, URLs and new names are never guessed: they run as typed. */
    @Test
    fun freeTextRunsAsTyped() {
        for (line in listOf(
            "todo li", "todo d", "note s", "remind every d", "timer 1", "search fe", "yt fe", "echo fe",
            "alias fe", "edit n", "feed add h", "usage s", "usage 7", "installs 5", "volume 5", "screen-timeout 1",
            "cal de", "date lo", "call a", "sms a", "contacts a", "open ma", "clear h", "notifs c", "crashes c",
            "shader get m", "torch ", "log only fe", "= 1",
        )) {
            assertNull(line, completer.enterLine(line))
            assertTrue(line, completer.suggestions(line).none { it is Suggestion.Completion && it.enter && it.app == null })
        }
    }

    /**
     * What would delete, reset, overwrite, grant or install on a guess is never picked: `status clear` clears
     * every script's line, `shader reset` drops a shader's tuned values, `shader save` can write over a file,
     * `script allow` grants access, `update` installs, `dnd none` silences everything.
     */
    @Test
    fun heavyActionsAreNeverGuessed() {
        for (line in listOf(
            "status c", "status cl", "status clear a", "status clear st", "shader rese",
            "script allo", "script allow pi", "script allow pinc h", "script exp", "script imp",
            "update i", "dnd n",
        )) entersAs(line, null)
        // A shader's name with one letter less, which no other shader, subcommand or `off` starts with.
        val names = com.mtwabpin.kolahal.shader.Shaders.names
        val words = names + com.mtwabpin.kolahal.terminal.commands.ShaderCommands.SUBCOMMANDS + "list" + "remove" + "delete" + "off"
        val (name, part) = names.map { it to it.dropLast(1) }
            .firstOrNull { (_, p) -> p.isNotEmpty() && words.count { it.startsWith(p, ignoreCase = true) } == 1 }
            .also { org.junit.Assume.assumeNotNull(it) }!!
        entersAs("shader use $part", "shader use $name")
        entersAs("shader reset $part", null)
        entersAs("shader save $part", null)
    }

    /**
     * Every spelling a command takes counts when only one value may fit, though only the offered ones are
     * picked: `feed re` is `read`, `refresh` or `remove`; `script ins` is `install`, which is `get`.
     */
    @Test
    fun otherSpellingsCountButAreNotPicked() {
        for (line in listOf("feed re", "script ins", "script de", "script ev", "ring s", "media n", "config set header.show t")) {
            entersAs(line, null)
        }
        entersAs("feed rea", "feed read")
    }

    /** A command turned off (commands.off) is a plain word: nothing after it is guessed. */
    @Test
    fun aCommandTurnedOffGuessesNothing() {
        assertEquals("theme rose-pine", completer.enterLine("theme ro"))
        Config.get(context).set(Keys.COMMANDS_OFF, "theme")
        entersAs("theme ro", null)
    }

    /**
     * A value the rows don't list (an alias, for `help`) gets a row made for it: first, highlighted, and its
     * line is what TAB puts in the prompt ([PromptActions.complete] takes the first row) and what Enter runs.
     */
    @Test
    fun aMadeRowIsWhatTabAndEnterGive() {
        val prefs = com.mtwabpin.kolahal.apps.AppPrefs.get(context)
        val alias = "zqtabalias"
        prefs.setAlias(alias, "echo hi")
        try {
            val first = completer.suggestions("help zqtab").first() as Suggestion.Completion
            assertTrue(first.enter)
            assertEquals("help $alias", first.replacement.trim())
            assertEquals(first.replacement.trim(), completer.enterLine("help zqtab"))
        } finally {
            prefs.setAlias(alias, null)
        }
    }

    /** `tty cl` in the tty style; in the gui style `tty` is offered to nobody, so nothing. */
    @Test
    fun ttyScreensInTheTtyStyleOnly() {
        val config = Config.get(context)
        val before = config[Keys.HOME_STYLE]
        try {
            config.set(Keys.HOME_STYLE, "tty")
            entersAs("tty cl", "tty clock")
            config.set(Keys.HOME_STYLE, "gui")
            entersAs("tty cl", null)
        } finally {
            config.set(Keys.HOME_STYLE, before)
        }
    }
}
