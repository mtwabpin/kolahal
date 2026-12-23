// LAST_UPDATED: [2026-12-23 Wed 23:28]
// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.CrashReportsAside
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.shownText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/**
 * Every built-in command and every form its help lists, with words nobody meant: none, far too many, very long ones, emoji,
 * right to left, quotes, `|` and `;`, odd numbers and names that don't exist. And every setting with the same. Nothing may
 * crash, take over 5 seconds, or print a stack trace or an exception's name.
 *
 *     --class com.mtwabpin.kolahal.night.CommandsOddInputTest [--arg only=todo]
 *
 * Kolahal has no internet meanwhile, and no window opens: neither another app's nor its own.
 *
 * Left out ([LEFT_OUT]), as they act outside the app or can't be undone here:
 * - `uninstall`, `call`, `sms`, `lock`, `shade`, `restart` and `update`;
 * - `work on|off`, `private on|off`, `notifs clear`, and `wallpaper theme --yes`, which replaces the wallpaper;
 * - `maps` and `play` with nothing after them, which open those apps past the test's guard.
 * The volume, brightness, rotation and Do Not Disturb are changed, and put back ([PhoneKept]).
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class CommandsOddInputTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val phone = PhoneKept()
    @get:Rule(order = -7) val offline = Offline()
    @get:Rule(order = -6) val windows = NoOtherApps(own = false)
    @get:Rule(order = -5) val reports = CrashReportsAside()
    @get:Rule(order = -4) val log = LogKept()
    @get:Rule(order = -3) val data = DataKept()
    @get:Rule(order = -2) val shaders = InstalledShaders()
    @get:Rule(order = -1) val config = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val conf = Config.get(app)
    private val logs = LogRepository.get(app)
    private val commands = CommandRunner(app)
    private var thread = newThread()

    private fun newThread(): ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "night-command").apply { isDaemon = true } }

    private val long = "a long line of words ".repeat(1_000)

    /** What is typed after a command: what it is called in the report, and the words. */
    private val odd = listOf(
        "nothing" to "",
        "60 words" to "zz ".repeat(60).trim(),
        "20,000 letters in one word" to "z".repeat(20_000),
        "21,000 letters in words" to long.trim(),
        "emoji" to "👩‍👩‍👧‍👦 🏳️‍🌈 😀",
        "right to left" to "שלום עולם مرحبا \u202Eabc\u202C",
        "an open quote" to "\"zz qq",
        "quotes in quotes" to "'zz \"qq' \"",
        "a pipe" to "zz | zzqx",
        "only a pipe" to "|",
        "semicolons" to "zz ; zzqx ;;",
        "ands" to "zz && && zzqx",
        "a negative number" to "-1",
        "zero" to "0",
        "a huge number" to "99999999999999999999999",
        "the largest number" to "9223372036854775807 9223372036854775807",
        "not a number" to "1e999 NaN 0x1F 1,5",
        "a name that doesn't exist" to "zzqx-no-such-thing",
        "two names that don't exist" to "zzqx-none zzqx-neither",
        "an odd assignment" to "= = zz =",
        "path-like" to "../../../etc/hosts",
        "format marks" to "%s %d %n \\u0000 \${zz} {{zz}} <b>zz</b>",
        "control characters" to "zz\u0000\u0007\u001B[31mzz\tzz\nzz",
    )

    @Test
    fun everyCommandTakesOddWords() {
        val findings = Findings("commands")
        val only = argument("only")
        val specs = CommandCatalog.COMMANDS.filter { only == null || it.name == only }
        // An app that isn't there must not open the nearest one while the test types.
        conf.set(Keys.AUTO_LAUNCH, "off")
        conf.set(Keys.LAUNCH_TOP, "off")
        for (spec in specs) {
            val forms = (listOf(spec.name) + spec.aka + spec.uses.flatMap { forms(it.first) }).distinct()
            for (form in forms) for ((what, words) in odd) type(findings, form, what, words)
            // The screens of the TTY style run there too.
            if (spec.name == "tty" || spec.name in TtyCommands.SCREENS) {
                conf.set(Keys.HOME_STYLE, "tty")
                for ((what, words) in odd) type(findings, spec.name, "$what, TTY style", words)
                conf.reset(Keys.HOME_STYLE)
            }
        }
        // What a command may have left on.
        for (line in listOf("scramble off", "tts stop", "torch off", "backup every off")) type(findings, line, "nothing", "")
        findings.assertNone()
    }

    @Test
    fun everySettingTakesOddValues() {
        val findings = Findings("settings")
        for (key in Keys.ALL) {
            for ((what, words) in odd) type(findings, "config set ${key.key}", what, words)
            type(findings, "config get ${key.key}", "nothing", "")
            findings.watch("reading ${key.key} after odd values") { key.valueText(conf) }
            type(findings, "config reset ${key.key}", "nothing", "")
        }
        findings.assertNone()
    }

    /** The commands that [use], a form from the help such as `plugin on|off <name>`, stands for, up to its first placeholder; with names in place of all of them too. */
    private fun forms(use: String): List<String> {
        val start = use.substringBefore('<').substringBefore('[').substringBefore('#').substringBefore('…').trim()
        val filled = use.replace(Regex("<[^>]*>"), "zzqx").replace(Regex("[\\[\\]…]"), "").trim()
        return listOf(start, filled).filter { it.isNotEmpty() }.flatMap(::choices).distinct()
    }

    /** `a on|off b` as `a on b` and `a off b`. */
    private fun choices(form: String): List<String> = form.split(' ').filter { it.isNotEmpty() }.fold(listOf("")) { lines, word ->
        val each = if ('|' in word && word != "|") word.split('|').filter { it.isNotEmpty() } else listOf(word)
        lines.flatMap { line -> each.map { "$line $it".trim() } }
    }

    private fun leftOut(line: String): Boolean {
        val typed = line.trim().lowercase()
        return typed in NOT_ALONE || LEFT_OUT.any { typed == it || typed.startsWith("$it ") }
    }

    private fun type(findings: Findings, form: String, what: String, words: String) {
        val line = "$form $words".trim()
        if (leftOut(line)) return
        val done = "`${form.take(60)}` with $what"
        val from = logs.maxId()
        val worker = AtomicReference<Thread>()
        val run = thread.submit {
            worker.set(Thread.currentThread())
            commands.processor.run(line)
        }
        try {
            run.get(LIMIT_S, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            val at = worker.get()?.stackTrace.orEmpty().take(10).joinToString("\n") { "    at $it" }
            findings.add(done, "it takes over $LIMIT_S seconds\n$at")
            // A slow one may still end. One that hangs is left behind, and the next lines get a new thread.
            if (runCatching { run.get(25, TimeUnit.SECONDS) }.exceptionOrNull() is TimeoutException) {
                run.cancel(true)
                thread.shutdownNow()
                thread = newThread()
            }
        } catch (e: ExecutionException) {
            findings.add(done, "it threw", e.cause ?: e)
        }
        net.into(findings, done)
        for (e in logs.recent(400, afterId = from)) {
            if (e.kind == LogKind.COMMAND) continue
            // What was typed comes back in many answers: only Kolahal's own words are read.
            val said = if (words.length > 3) e.shownText.replace(words, "…") else e.shownText
            badWords(said)?.let { findings.add(done, "it prints '$it': ${said.replace("\n", " / ").take(200)}") }
        }
    }

    private companion object {
        const val LIMIT_S = 5L

        val LEFT_OUT = CommandCatalog.COMMANDS.filter { it.name in setOf("uninstall", "call", "sms", "lock", "shade", "restart", "update") }
            .flatMap { listOf(it.name) + it.aka } +
            listOf(
                "reboot", "work on", "work off", "private on", "private off", "notifs clear", "notifications clear", "wallpaper theme --yes",
            )
        val NOT_ALONE = setOf("maps", "map", "play", "store")
    }
}
