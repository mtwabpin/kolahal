// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.script.ScreenSession
import com.mtwabpin.kolahal.script.ScriptMeta

/**
 * When the idle screensaver opens (`screen.saver`, `screen.saver-after`). Home asks [next] each
 * time something about it changes, and again when the answer says to wait. It is pure, so a JVM
 * test can walk it through time.
 *
 * The screensaver opens after the set minutes (or half a minute, [waitMs]) with no touch and no key, while home is in front
 * with its log page showing and nothing over it. It never opens while the screen is off, in
 * battery saver, or with Android's "Remove animations" on.
 */
object ScreenSaver {
    /** `screen.saver`'s value for no screensaver. */
    const val OFF = "off"

    /** Kolahal's own: home's log lines scramble and settle. In the gui style too, where they are. */
    const val DECODE = "decode"

    /** Whether [saver], a value of `screen.saver`, is the name of a plugin: one that draws a screen (`tty.screen`). */
    fun isPlugin(saver: String): Boolean = saver != OFF && saver != DECODE

    /** The plugins among [scripts] that can be the screensaver: the ones `tty` lists ([TtyNames.plugins]). */
    fun plugins(scripts: List<Script>): List<Script> = TtyNames.plugins(scripts).filter { isPlugin(it.name) }

    /**
     * `screen.saver`'s values that the home style offers ([tty]: `home.style tty`): off, [DECODE], and in the tty
     * style the [plugins] of [scripts], as home draws a plugin's screen over an idle home only there. The [saver] that
     * is set stays among them there, also when its plugin isn't installed.
     */
    fun choices(tty: Boolean, scripts: List<Script>, saver: String = OFF): List<String> {
        if (!tty) return listOf(OFF, DECODE)
        return (listOf(OFF, DECODE) + plugins(scripts).map { it.name } + saver).distinct()
    }

    /**
     * The screensaver that runs in the home style with [saver] stored. A plugin's is off in the gui
     * style, and the stored value stays: it runs again in the tty style.
     */
    fun inEffect(saver: String, tty: Boolean): String = if (tty || !isPlugin(saver)) saver else OFF

    /** What `config` says after `screen.saver`'s value when it is off in the gui style ([inEffect]), or null. */
    fun note(saver: String, tty: Boolean): String? =
        if (saver != OFF && inEffect(saver, tty) == OFF) "off in the GUI style, which has decode only; $saver runs with home.style tty" else null

    /** Why the plugin set as the screensaver shows nothing: [why], and the [command] that does something about it, with [what] it does. */
    data class Problem(val why: String, val command: String? = null, val what: String = "") {
        /** [why], then the command under it. */
        val text: String get() = if (command == null) why else "$why\n'$command' $what"
    }

    /**
     * Why the plugin [saver] can't run as the screensaver with [scripts] installed, on Kolahal [version], or null when it
     * can, and for a value that is no plugin's name.
     */
    fun problem(saver: String, scripts: List<Script>, version: String): Problem? {
        if (!isPlugin(saver)) return null
        val script = scripts.firstOrNull { it.name == saver }
            ?: return Problem("$saver isn't installed", "plugin get $saver", "installs it")
        return when {
            !script.parsed.isScreen -> Problem("$saver has no screen of its own")
            !script.enabled -> Problem("$saver is off", "plugin on $saver", "turns it on")
            ScriptMeta.needsNewer(script.code, version) -> Problem("$saver needs Kolahal ${ScriptMeta.requires(script.code)} or newer")
            !script.grants.allows(ScreenSession.USES) ->
                Problem("Full screen is off for $saver", "plugin allow $saver ${ScreenSession.USES}", "allows it")
            else -> null
        }
    }

    /**
     * [problem], or that the plugin's last run failed or opened no screen ([ScreenSession.NO_SCREEN]). It may work the
     * next time, so home still tries it.
     */
    fun problemOrLastRun(saver: String, scripts: List<Script>, version: String): Problem? {
        problem(saver, scripts, version)?.let { return it }
        val status = scripts.firstOrNull { it.name == saver }?.lastStatus ?: return null
        if (!isPlugin(saver) || status.startsWith("ok")) return null
        val why = if (status == ScreenSession.NO_SCREEN) "$saver opened no screen" else "$saver ended with an error"
        return Problem(why, saver, "runs it and says more")
    }

    /**
     * What home is doing.
     * - [inFront]: home is resumed and its window has the focus (no other app, no dialog).
     * - [logPage]: the log page shows, not the widgets page.
     * - [sheetOpen]: a long-press sheet, a menu or a box is open over home.
     * - [typing]: the prompt has text in it, or the keyboard is up (except with keyboard.on-home,
     *   which keeps it up on an idle home).
     * - [screenOpen]: a screen (`top`, a plugin's…) already runs.
     * - [tried]: the screensaver is a plugin that was run, and nothing was touched since. Its screen is on its
     *   way, or it opened none: it isn't run again before the next touch.
     */
    data class Home(
        val inFront: Boolean,
        val logPage: Boolean,
        val sheetOpen: Boolean = false,
        val typing: Boolean = false,
        val screenOpen: Boolean = false,
        val tried: Boolean = false,
    ) {
        /** Home is idle and nothing covers it. */
        val idle: Boolean get() = inFront && logPage && !sheetOpen && !typing && !screenOpen

        /** A screensaver may come: home is [idle], and it wasn't [tried] since the last touch. */
        val ready: Boolean get() = idle && !tried
    }

    /** The phone's state: the screen is on, battery saver is on, "Remove animations" is on. */
    data class Phone(val screenOn: Boolean, val batterySaver: Boolean, val animationsOff: Boolean) {
        /** Whether the phone allows a screensaver now. */
        val allows: Boolean get() = screenOn && !batterySaver && !animationsOff
    }

    /** What home does next. */
    sealed interface Next {
        /** Open [screen] now: [DECODE], or a plugin by its name. */
        data class Open(val screen: String) : Next

        /** Ask again in [ms]. */
        data class Wait(val ms: Long) : Next

        /** Nothing, until something about home changes (it asks again then). */
        data object Never : Next
    }

    /**
     * How long home must be quiet: `screen.saver-after` minutes, and half a minute for 0, the least
     * the setting has. [minuteMs] is a minute's length.
     */
    fun waitMs(afterMinutes: Int, minuteMs: Long = 60_000L): Long =
        if (afterMinutes <= 0) minuteMs / 2 else afterMinutes * minuteMs

    /**
     * What to do at [now] (uptime ms), with [saver] and [afterMinutes] from the settings, when
     * nothing has touched home since [quietSince]: the later of the last touch or key and the
     * moment home became [Home.ready]. [minuteMs] is a minute's length; a test makes it short.
     * - Off, or home not ready: [Next.Never].
     * - Not quiet long enough yet: wait for the rest.
     * - Long enough, but the phone doesn't allow it ([Phone.allows]): nothing opens; it asks again
     *   in a minute, as battery saver may end while home stays idle.
     */
    fun next(
        saver: String,
        afterMinutes: Int,
        quietSince: Long,
        now: Long,
        home: Home,
        phone: Phone,
        minuteMs: Long = 60_000L,
    ): Next {
        if (saver == OFF || !home.ready) return Next.Never
        val due = quietSince + waitMs(afterMinutes, minuteMs)
        if (now < due) return Next.Wait(due - now)
        if (!phone.allows) return Next.Wait(minuteMs)
        return Next.Open(saver)
    }
}
