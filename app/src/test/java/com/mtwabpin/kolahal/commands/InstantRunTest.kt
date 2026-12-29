// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.commands.InstantRun.Target
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstantRunTest {
    private val apps = listOf(
        "Groww",
        "Grove",
        "Settings",
        "Calendar",
        "Camera",
        "YouTube",
        "youtube",
        "Google Maps"
    )
    private val commands = mapOf(
        "settings" to "settings",
        "setup" to "setup [text]",
        "call" to "call <name|number>",
        "help" to "help",
        "history" to "history",
        "home" to "home",
        "theme" to "theme <name>",
        "system" to "system",
    )

    /** As app search ranks them ([AppRepository.tierOf]), with slips only when nothing else matched. */
    private fun ranked(q: String): List<Pair<String, Int>> {
        fun words(l: String) = l.split(' ', '-', '_', '.')
        val matched = apps.mapNotNull { a ->
            val l = com.mtwabpin.kolahal.apps.Fuzzy.fold(a)
            com.mtwabpin.kolahal.apps.AppRepository.tierOf(l, words(l), "", "", q)?.let { a to it }
        }
        return matched.ifEmpty {
            apps.filter { a ->
                com.mtwabpin.kolahal.apps.Fuzzy.fold(a)
                    .let { com.mtwabpin.kolahal.apps.Fuzzy.slip(q, listOf(it) + words(it)) }
            }.map { it to 5 }
        }.sortedBy { it.second }
    }

    private fun target(
        text: String,
        mode: String = InstantRun.ALL,
        aliases: Map<String, String> = emptyMap()
    ) =
        InstantRun.target(text, mode, 2, ::ranked, { it }, commands, aliases, listOf("weather"))

    @Test
    fun uniqueAppPrefixLaunches() {
        assertEquals(Target.App("Grove"), target("grov"))
        assertEquals(Target.App("Groww"), target("grow"))
        assertNull("gro is ambiguous", target("gro"))
        assertEquals(Target.App("YouTube"), target("yo", InstantRun.APPS))
    }

    @Test
    fun minimumLength() {
        assertNull(target("y"))
    }

    @Test
    fun commandWinsOverSameNamedApp() {
        assertEquals(Target.Command("settings"), target("setti"))
        assertNull("settings and setup", target("set"))
    }

    @Test
    fun appsModeIgnoresCommandsAndNeverLaunchesOverThem() {
        assertNull(target("setti", InstantRun.APPS))
        assertNull(target("hel", InstantRun.APPS))
    }

    @Test
    fun offDoesNothing() {
        assertNull(target("grov", InstantRun.OFF))
    }

    @Test
    fun sensitiveAndArgumentCommandsNeedEnter() {
        assertNull("call is sensitive", target("call"))
        assertNull("theme needs an argument", target("them"))
        assertEquals(Target.Command("help"), target("he"))
        // Leaves the launcher: never on a prefix typed on the way to something else.
        assertNull("system opens Android's settings", target("sy"))
        assertNull("battery opens a settings page", target("ba"))
    }

    @Test
    fun aliasesFollowTheirExpansion() {
        // Typed, an alias waits for a space or Enter; only an eager one acts as it is typed. Tapped, it follows its expansion.
        assertNull("a typed alias waits", target("st", aliases = mapOf("st" to "settings")))
        assertNull("so does its prefix", target("s", aliases = mapOf("st" to "settings")))
        assertFalse(InstantRun.canRun("mom", commands, mapOf("mom" to "call mom"), emptyList()))
        assertTrue(InstantRun.canRun("s", commands, mapOf("s" to "settings"), emptyList()))
        assertFalse(
            "chained aliases are followed",
            InstantRun.canRun("a", commands, mapOf("a" to "b", "b" to "clear all"), emptyList())
        )
        assertFalse(
            "alias cycles are refused",
            InstantRun.canRun("a", commands, mapOf("a" to "b", "b" to "a"), emptyList())
        )
    }

    /** An alias that stands for a chain (`morning = echo hi && clear`) waits for Enter, typed or tapped. */
    @Test
    fun anAliasOfAChainWaitsForEnter() {
        val usages = commands + mapOf("echo" to "echo <text>", "clear" to "clear [all]")
        val aliases = mapOf("morning" to "echo hi && clear", "m2" to "morning", "greet" to "setup wifi", "s" to "settings")
        fun target(text: String) =
            InstantRun.target(text, InstantRun.ALL, 2, ::ranked, { it }, usages, aliases, emptyList())
        assertNull("a prefix", target("morn"))
        assertNull(target("morning"))
        assertFalse(InstantRun.canRun("morning", usages, aliases, emptyList()))
        assertFalse("tapped", InstantRun.canRun("morning", usages, aliases, emptyList(), tapped = true))
        assertFalse("through another alias", InstantRun.canRun("m2", usages, aliases, emptyList(), tapped = true))
        assertFalse(
            "a sensitive command after a harmless one",
            InstantRun.canRun("m", usages, mapOf("m" to "echo hi&&clear all"), emptyList(), tapped = true)
        )
        // Quoted, `&&` is text: one command.
        assertTrue(InstantRun.canRun("quoted", usages, mapOf("quoted" to "setup \"a && b\""), emptyList()))
        // The aliases of one command still run when tapped; typed, they wait.
        assertNull("a typed alias waits for a space or Enter", target("gree"))
        assertTrue(InstantRun.canRun("greet", usages, aliases, emptyList(), tapped = true))
        assertTrue(InstantRun.canRun("s", usages, aliases, emptyList()))
    }

    /** In the tty style a screen's name is never an alias (the dispatcher runs the screen), so the screen decides. */
    @Test
    fun aScreenNameIsNoAliasInTheTtyStyle() {
        val aliases = mapOf("clock" to "settings")
        assertTrue("clock" in TtyCommands.SCREENS && "clock" in CommandCatalog.SENSITIVE)
        assertFalse(InstantRun.canRun("clock", commands, aliases, emptyList(), tty = true))
        assertTrue("in the gui style the alias stands", InstantRun.canRun("clock", commands, aliases, emptyList(), tty = false))
    }

    @Test
    fun historyLines() {
        assertTrue(InstantRun.canRun("settings", commands, emptyMap(), emptyList()))
        assertFalse(
            "changing the theme needs Enter",
            InstantRun.canRun("theme gruvbox", commands, emptyMap(), emptyList())
        )
        assertTrue(InstantRun.canRun("history", commands, emptyMap(), emptyList()))
        assertTrue(
            "an app name",
            InstantRun.canRun("grove", commands, emptyMap(), emptyList()) { it == "grove" })
        assertFalse(
            "unknown words are not apps by default",
            InstantRun.canRun("grove", commands, emptyMap(), emptyList())
        )
        assertFalse(
            "synonym of a sensitive command",
            InstantRun.canRun("cls", commands, emptyMap(), emptyList())
        )
        assertFalse(
            "synonym of a sensitive command",
            InstantRun.canRun("reboot", commands, emptyMap(), emptyList())
        )
        assertFalse(
            "optional-argument commands wait for Enter",
            InstantRun.canRun("setup", commands, emptyMap(), emptyList())
        )
        assertFalse(InstantRun.canRun("call mom", commands, emptyMap(), emptyList()))
        // Tapped in the log (a contact, a history line) a call runs: the dialer still waits for Call.
        assertTrue(InstantRun.canRun("call mom", commands, emptyMap(), emptyList(), tapped = true))
        assertTrue(
            InstantRun.canRun(
                "mom",
                commands,
                mapOf("mom" to "call mom"),
                emptyList(),
                tapped = true
            )
        )
        assertFalse(
            "only a call",
            InstantRun.canRun("sms mom hi", commands, emptyMap(), emptyList(), tapped = true)
        )
        assertFalse(InstantRun.canRun("work off", commands, emptyMap(), emptyList()))
        assertFalse(InstantRun.canRun("weather london", commands, emptyMap(), listOf("weather")))
    }

    /** What a script may not send through launcher.run, though a tap in the log runs a call. */
    @Test
    fun clearingTheFeedAndCallingAreSensitive() {
        assertTrue(InstantRun.isSensitive("notifications clear"))
        assertTrue("a script may not open the dialer", InstantRun.isSensitive("call mom"))
    }

    @Test
    fun scriptCommandsWithAKnownUsage() {
        // Script usages sit under the built-ins in the map the view model passes.
        val withScripts = mapOf("quote" to "quote", "xkcd" to "xkcd [random|<number>]") + commands
        val scripts = listOf("quote", "xkcd", "weather")
        fun target(text: String) = InstantRun.target(
            text,
            InstantRun.ALL,
            2,
            ::ranked,
            { it },
            withScripts,
            emptyMap(),
            scripts
        )
        assertEquals("no arguments: runs as typed", Target.Command("quote"), target("quo"))
        assertNull("optional arguments wait for Enter", target("xkcd"))
        assertNull("unknown usage waits for Enter", target("weat"))
        assertTrue(InstantRun.canRun("xkcd random", withScripts, emptyMap(), scripts))
        assertFalse(InstantRun.canRun("weather london", withScripts, emptyMap(), scripts) { true })
    }

    @Test
    fun wholeLinesWithNothingLeftToChoose() {
        val usages = mapOf(
            "torch" to "torch [on|off]",
            "dnd" to "dnd [on|off|alarms|none|access]",
            "volume" to "volume [0-100|up|down|mute]",
            "apps" to "apps [work|personal|private|hidden] [-l]",
            "work" to "work [on|off|status]",
            "feed" to "feed [add <url>|rm|fetch] [id]",
            "media" to "media [play|pause|toggle|next|prev|stop]",
            "xkcd" to "xkcd [random|<number>]",
            "ring" to "ring [normal|on|once]",
        )

        fun target(
            text: String,
            mode: String = InstantRun.ALL,
            aliases: Map<String, String> = emptyMap()
        ) =
            InstantRun.target(text, mode, 2, ::ranked, { it }, usages, aliases, listOf("xkcd"))
        assertEquals(Target.Command("torch on"), target("torch on"))
        assertEquals(Target.Command("dnd off"), target("dnd off"))
        assertEquals(Target.Command("apps work -l"), target("apps work -l"))
        assertEquals(Target.Command("media pause"), target("media pause"))
        assertNull("not finished", target("torch o"))
        assertNull("-l may follow", target("apps work"))
        assertNull("a number could go there", target("volume up"))
        assertNull("a number could go there", target("xkcd random"))
        assertNull("rm needs no value but the id may follow", target("feed rm"))
        assertNull("'once' starts with 'on'", target("ring on"))
        assertEquals(Target.Command("ring once"), target("ring once"))
        assertNull("profile switches stay sensitive", target("work off"))
        assertNull("only in all mode", target("torch on", InstantRun.APPS))
        assertNull("aliases wait for Enter", target("torch on", aliases = mapOf("torch" to "work")))
        assertFalse(
            "not by the history rule",
            InstantRun.canRun("torch on", usages, emptyMap(), emptyList())
        )
        assertTrue(
            "but a tapped line with nothing left to choose runs",
            InstantRun.wholeLine("Torch on", usages, emptyMap())
        )
        assertFalse(InstantRun.wholeLine("work off", usages, emptyMap()))
    }

    @Test
    fun sameAppInTwoProfilesThatAreOn() {
        data class App(val label: String, val on: Boolean)

        val personal = App("Gmail", on = true)
        fun target(work: App) = InstantRun.target(
            "gm",
            InstantRun.ALL,
            2,
            { q ->
                listOf(personal, work).filter { it.label.lowercase().startsWith(q) }.map { it to 1 }
            },
            { it.label },
            commands,
            emptyMap(),
            emptyList(),
            isOn = { it.on },
        )
        assertNull("work profile on: both Gmails are a choice", target(App("Gmail", on = true)))
        assertEquals(
            "work profile paused: launches as before",
            Target.App(personal),
            target(App("Gmail", on = false))
        )
    }

    /** The copy that is on opens, though a locked or paused copy was used last and ranks first. */
    @Test
    fun theCopyThatIsOnOpens() {
        data class App(val label: String, val on: Boolean)

        val personal = App("YouTube", on = true)
        val locked = App("YouTube", on = false)
        fun target(vararg ranked: App) = InstantRun.target(
            "yo", InstantRun.ALL, 2, { ranked.map { it to 1 } }, { it.label }, commands, emptyMap(), emptyList(),
            isOn = { it.on },
        )
        assertEquals(Target.App(personal), target(locked, personal))
        assertEquals(Target.App(personal), target(personal, locked))
        // None is on: the first, which asks to resume or unlock its profile.
        assertEquals(Target.App(locked), target(locked, App("YouTube", on = false)))
        assertEquals(listOf(personal), InstantRun.pickCopy(listOf(locked, personal)) { it.on })
    }

    /**
     * `help` takes a command (`help todo`): it waits for Enter, and so does `help t` on the way to `help todo`, and
     * `help learn` on the way to `help learn list`.
     */
    @Test
    fun helpWaitsForItsWord() {
        assertFalse(
            InstantRun.canRun(
                "help",
                CommandCatalog.COMMAND_USAGES,
                emptyMap(),
                emptyList()
            )
        )
        assertFalse(InstantRun.wholeLine("help t", CommandCatalog.COMMAND_USAGES, emptyMap()))
        assertFalse(InstantRun.wholeLine("help learn", CommandCatalog.COMMAND_USAGES, emptyMap()))
    }

    @Test
    fun calculatorLinesAreSensitive() {
        assertTrue("no space after =", InstantRun.isSensitive("=notify('Bank', 'x')"))
        assertTrue(InstantRun.isSensitive("= 6*7"))
        assertTrue(InstantRun.isSensitive("pin gpay"))
    }

    @Test
    fun anyKindOfSpaceAfterTheNameStillCounts() {
        assertTrue(InstantRun.isSensitive("clear\tall"))
        assertTrue(InstantRun.isSensitive("clear\u00A0all"))
        assertTrue(InstantRun.isSensitive("c\tall", mapOf("c" to "clear")))
    }

    @Test
    fun feedFetchesAndCrashReportsAreSensitive() {
        assertTrue(InstantRun.isSensitive("rss https://example.com/feed"))
        assertTrue(InstantRun.isSensitive("crashes clear"))
        // Opens the browser: typing `so` on the way to something else mustn't.
        assertTrue(InstantRun.isSensitive("source"))
        assertTrue(InstantRun.isSensitive("wallpaper theme --yes"))
    }

    @Test
    fun scriptsAndStatusAreSensitive() {
        assertTrue(InstantRun.isSensitive("scripts rm hn"))
        assertTrue(InstantRun.isSensitive("status clear all"))
    }

    /** What a script may not do through launcher.run, beyond the first word. */
    @Test
    fun shortcutsResumesPermissionsAndPanelsAreSensitive() {
        assertTrue(InstantRun.isSensitive("open phone:mom"))
        assertTrue(InstantRun.isSensitive("launch maps -w --resume"))
        assertTrue(InstantRun.isSensitive("allow contacts"))
        assertTrue(InstantRun.isSensitive("allow"))
        assertTrue(InstantRun.isSensitive("wifi"))
        assertTrue(InstantRun.isSensitive("bluetooth"))
        assertTrue(InstantRun.isSensitive("info maps"))
        assertTrue(!InstantRun.isSensitive("open maps"))
        assertTrue(!InstantRun.isSensitive("search how to resume"))
    }

    /** Quotes don't hide a word: the check reads the words the command gets ([CommandParsing.words]). */
    @Test
    fun quotesCantHideAnArgumentFromTheCheck() {
        for (line in listOf(
            "open mail -w \"--resume\"",
            "open mail -w '--resume'",
            "open mail -w \"\"--resume",
            "launch mail -w\t\"--resume\"",
            // A quote that never closes: the filter is cut off first, so the word is still `--resume`.
            "open mail -w \"--resume | head 3",
            "open mail -w \"--resume\"|head",
            "echo hi && open mail -w '--resume'",
            "open \"phone:mom\"",
        )) {
            assertTrue(line, InstantRun.isSensitive(line))
            assertTrue(line, InstantRun.isSensitive(line, emptyMap()))
        }
        assertTrue(InstantRun.isSensitive("m", mapOf("m" to "open mail -w \"--resume\"")))
        assertTrue(InstantRun.isSensitive("m '--resume'", mapOf("m" to "open mail -w")))
        assertFalse(InstantRun.isSensitive("open \"google maps\""))
        assertFalse(InstantRun.isSensitive("open maps | grep --resume"))
    }

    @Test
    fun forgettingAContactIsSensitive() {
        assertTrue(InstantRun.isSensitive("contacts --forget Mom"))
        assertTrue(InstantRun.isSensitive("contact --forget Mom"))
        assertFalse(InstantRun.isSensitive("contacts mom"))
        assertFalse(InstantRun.isSensitive("contacts"))
    }

    /** `torch|head` runs `torch`, spaces or not. */
    @Test
    fun aPipeCantCarryASensitiveCommandPastTheCheck() {
        for (line in listOf(
            "torch|head",
            "dnd|head",
            "restart|head",
            "wifi|head",
            "lock|head",
            "TORCH|head",
            "clear all|head"
        )) {
            assertTrue(line, InstantRun.isSensitive(line))
        }
        for (line in listOf(
            "allow contacts|head",
            "allow|head",
            "open maps -w --resume|head",
            "open phone:mom|head"
        )) {
            assertTrue(line, InstantRun.isSensitive(line))
        }
        assertTrue(InstantRun.isSensitive("c|head", mapOf("c" to "clear")))
        assertTrue(InstantRun.isSensitive("a", mapOf("a" to "c|head", "c" to "clear")))
        assertFalse(InstantRun.isSensitive("help|grep feed"))
        assertFalse(InstantRun.isSensitive("w|head", mapOf("w" to "weather")))
    }

    @Test
    fun aliasesCantCarrySensitiveCommandsPastTheCheck() {
        val aliases = mapOf("c" to "clear", "x" to "c all", "w" to "weather")
        assertTrue(InstantRun.isSensitive("c", aliases))
        assertTrue(InstantRun.isSensitive("x", aliases))
        assertFalse(InstantRun.isSensitive("w london", aliases))
        assertFalse(InstantRun.isSensitive("help", aliases))
        // A cycle deeper than the dispatcher expands is refused.
        assertTrue(InstantRun.isSensitive("a", mapOf("a" to "b", "b" to "a")))
    }

    /**
     * Only prefix matches launch: a word of the name (`maps` for Google Maps) does, but a part of
     * one (`ndar`), letters in order (`cmr`) or a slip (`cmaera`) only suggest.
     */
    @Test
    fun onlyPrefixMatchesLaunch() {
        assertEquals(listOf("Google Maps" to 2), ranked("maps"))
        assertEquals(Target.App("Google Maps"), target("maps"))
        assertEquals(listOf("Calendar" to 3), ranked("ndar"))
        assertNull(target("ndar"))
        assertEquals(listOf("Camera" to 4), ranked("cmr"))
        assertNull(target("cmr"))
        assertEquals(listOf("Camera" to 5), ranked("cmaera"))
        assertNull(target("cmaera"))
    }

    /**
     * `gui` stays sensitive, but a whole `gui <page>` runs without Enter: only on a page `gui` offers,
     * spelled out, that no other page starts with. Scripts still can't send it.
     */
    @Test
    fun aWholeGuiPageRunsWithoutEnter() {
        val usages = commands + mapOf("gui" to "gui [<name>]", "scripts" to "scripts", "torch" to "torch [on|off]")
        val pages = listOf("notes", "todo", "usage", "feeds", "settings", "scripts", "shaders", "widgets", "setup", "tour")
        fun target(text: String, offered: List<String> = pages, commands: Map<String, String> = usages) =
            InstantRun.target(text, InstantRun.ALL, 2, ::ranked, { it }, commands, emptyMap(), emptyList(), guiPages = offered)
        assertEquals(Target.Command("gui settings"), target("gui settings"))
        assertEquals(Target.Command("gui notes"), target("gui notes"))
        assertEquals(Target.Command("gui settings"), target("GUI Settings"))
        assertTrue("a tapped line runs too", InstantRun.wholeLine("gui todo", usages, emptyMap(), pages))
        for (line in listOf("gui", "gu", "gui ", "gui s", "gui setti", "gui se", "gui settings x", "gui matrix")) {
            assertNull(line, target(line))
        }
        assertNull("a page that another page starts with waits", target("gui set", pages + "set"))
        assertNull("a page turned off (commands.off) isn't offered", target("gui scripts", pages - "scripts", usages - "scripts"))
        assertNull("gui turned off", target("gui settings", commands = usages - "gui"))
        assertNull("without the offered pages, it waits", InstantRun.target("gui settings", InstantRun.ALL, 2, ::ranked, { it }, usages, emptyMap(), emptyList()))
        assertNull("a chain waits", target("gui settings && clear"))
        assertNull(target("gui settings && torch on"))
        assertFalse(InstantRun.wholeLine("gui settings && torch on", usages, emptyMap(), pages))
        assertNull("an alias waits", InstantRun.target("gui settings", InstantRun.ALL, 2, ::ranked, { it }, usages, mapOf("gui" to "torch"), emptyList(), guiPages = pages))
        assertFalse("not by the history rule", InstantRun.canRun("gui settings", usages, emptyMap(), emptyList()))
        assertTrue("a script still can't send it", InstantRun.isSensitive("gui settings"))
        assertTrue(InstantRun.isSensitive("gui settings", tty = false))
        assertTrue(InstantRun.isSensitive("gui"))
    }

    /** A line with `&&` always waits for Enter: typing a chain never launches or runs part of it. */
    @Test
    fun aChainNeverRunsWithoutEnter() {
        val usages = commands + mapOf("torch" to "torch [on|off]", "dnd" to "dnd [on|off|alarms|none|access]")
        fun target(text: String, mode: String = InstantRun.ALL) =
            InstantRun.target(text, mode, 2, ::ranked, { it }, usages, emptyMap(), emptyList())
        // Without the `&&`, these run at once.
        assertEquals(Target.App("Grove"), target("grov"))
        assertEquals(Target.Command("torch on"), target("torch on"))
        for (line in listOf("settings && grov", "torch on && grov", "torch on &&", "torch on && dnd off")) {
            assertNull(line, target(line))
            assertNull(line, target(line, InstantRun.APPS))
        }
        assertTrue(InstantRun.wholeLine("torch on", usages, emptyMap()))
        assertFalse(InstantRun.wholeLine("torch on && dnd off", usages, emptyMap()))
        // A tapped line of several commands waits too.
        assertTrue(InstantRun.canRun("settings", commands, emptyMap(), emptyList()))
        assertFalse(InstantRun.canRun("settings && help", commands, emptyMap(), emptyList()))
    }

    /** Each command of a `&&` line is checked: `echo hi && clear` clears, so a script may not send it. */
    @Test
    fun eachCommandOfAChainIsChecked() {
        assertTrue(InstantRun.isSensitive("echo hi && clear"))
        assertTrue(InstantRun.isSensitive("help | grep x && call mom"))
        assertTrue(InstantRun.isSensitive("echo hi&&= 1+1"))
        assertFalse(InstantRun.isSensitive("help && history | grep feed"))
        // Quoted, `&&` is text: this is one command, `help`.
        assertFalse(InstantRun.isSensitive("help \"a && clear\""))
        val aliases = mapOf("c" to "clear", "w" to "weather", "m" to "w && c", "ok" to "w && help")
        assertTrue(InstantRun.isSensitive("w && c", aliases))
        // An alias that stands for several commands.
        assertTrue(InstantRun.isSensitive("m", aliases))
        assertTrue(InstantRun.isSensitive("help && m", aliases))
        assertFalse(InstantRun.isSensitive("ok", aliases))
        assertFalse(InstantRun.isSensitive("ok && w london", aliases))
        // A cycle through `&&` is refused.
        assertTrue(InstantRun.isSensitive("a", mapOf("a" to "b && c", "b" to "help", "c" to "a")))
        // But a name in what it stands for itself isn't expanded again when it runs (Aliases.commands): the plugin of that name.
        assertFalse(InstantRun.isSensitive("hn", mapOf("hn" to "hn && help")))
        assertFalse(InstantRun.isSensitive("weather", mapOf("weather" to "weather berlin")))
        assertTrue(InstantRun.isSensitive("hn", mapOf("hn" to "hn && clear")))
    }

    /**
     * A command that isn't sensitive runs as it is typed, and a plugin can send it, with every word its usage has. So a
     * word it gains, such as `usage clear`, is sensitive ([InstantRun.sensitiveArguments]) or is looked at and listed here.
     */
    @Test
    fun everyWordOfAHarmlessCommandIsHarmless() {
        val harmless = mapOf(
            "apps" to "work personal private hidden -l -a",
            "open" to "shortcut -w -p -s",
            "unlocks" to "week month yesterday",
            "api" to "lua js",
            "usage" to "summary week month year full yesterday",
            "log" to "only all",
            "setup" to "text",
            "date" to "until since",
            "tts" to "stop voices",
        ).mapValues { it.value.split(" ") }
        val word = Regex("--?\\w+|\\w+")
        for (lab in listOf(emptyList(), Lab.Feature.entries)) withLab(*lab.toTypedArray()) {
            val asked = CommandCatalog.COMMANDS.filter { !it.sensitive }.flatMap { spec ->
                // What stands in < > is the user's own.
                word.findAll(spec.usage.substringAfter(' ', "").replace(Regex("<[^>]*>"), " ")).map { spec.name to it.value }
            }.filter { (name, w) -> w !in harmless[name].orEmpty() }
                .filter { (name, w) -> !InstantRun.isSensitive("$name $w") && !InstantRun.isSensitive("$name $w 1") }
            assertEquals(emptyList<Pair<String, String>>(), asked)
        }
    }
}
