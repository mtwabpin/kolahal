// LAST_UPDATED: [2026-12-14 Mon 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Intent
import android.provider.AlarmClock
import android.provider.Settings
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.apps.ProfileWords
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.status.Status

/** What a tap on a header item does. The header (ui/TerminalHeader) names the item tapped. */
enum class HeaderTarget { CLOCK, UNLOCKS, BATTERY, NETWORK, ALARM, SETTINGS, TODO, MEMORY, STORAGE, SPEED, TEMPERATURE }

/**
 * What a tap on the header does (the clock, battery, a profile, a pinned script's line), and the
 * quick actions (tap `$` on the prompt, or the `quick` gesture), which offer the same within thumb
 * reach. The view model holds one as `header`. Its own `onHeaderTap` and the rest hand over to it.
 *
 * [taps]: items that run a command or a script, or log a line, run at most once in 2 seconds, so
 * quick repeated taps log once. Items that only open a screen, and the music controls, are not held
 * back. The log's line buttons share the same gate.
 */
class HeaderActions(private val taps: TapGate, private val host: Host) {
    /** What these actions need from the view model. */
    interface Host {
        fun startActivity(intent: Intent)

        /** Starts [intent] if some app has an activity for it. Returns false, and logs nothing, if none has. */
        fun tryStartActivity(intent: Intent): Boolean
        fun openScreen(screen: Screen)

        /** Opens [window], a window of its own beside home. */
        fun openWindow(window: GuiWindow)

        /** Runs [cmd] as if typed, without alias expansion. */
        fun runCommand(cmd: String)

        /**
         * Runs [cmd] as if you had typed it and pressed Enter (aliases expand), as a Shortcuts button
         * does, and turns home to the log, where it answers.
         */
        fun runTyped(cmd: String)
        fun runScriptNamed(name: String)

        /**
         * Puts [line] in the prompt, the cursor at its end, turns home to the log and opens the
         * keyboard. Nothing runs: you type the rest and press Enter.
         */
        fun fillPrompt(line: String)
        fun expandNotifications()

        /** Logs an info line, off the main thread. */
        fun logInfo(text: String, ctx: LogContext)
        val status: Status
        val profiles: List<Profile>

        /** Whether home has a widgets page (`widgets.show` is on). */
        val widgetsPage: Boolean

        /** Turns home to the widgets page. */
        fun showWidgetsPage()
    }

    fun onHeaderTap(target: HeaderTarget) {
        when (target) {
            HeaderTarget.CLOCK, HeaderTarget.ALARM -> host.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            HeaderTarget.UNLOCKS -> if (taps.allow("header:unlocks")) host.runCommand("unlocks 7")
            HeaderTarget.BATTERY -> host.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            HeaderTarget.NETWORK -> host.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            HeaderTarget.SETTINGS -> host.openScreen(Screen.SETTINGS)
            HeaderTarget.TODO -> if (taps.allow("header:todo")) host.runCommand("todo")
            // `top`, the screen of the phone's memory; typed in full (`tty top`) it runs in both home styles.
            HeaderTarget.MEMORY -> if (taps.allow("header:memory")) host.runCommand("tty top")
            HeaderTarget.STORAGE -> open(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            // A phone without mobile data may have no data usage page: then what the network part opens.
            HeaderTarget.SPEED -> open(Intent(Settings.ACTION_DATA_USAGE_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            HeaderTarget.TEMPERATURE -> open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        }
    }

    /**
     * A tap on a header module that runs a command of yours (`header.<module>.tap`): it runs as if
     * typed at the prompt, at most once in 2 seconds, as the header's own commands do.
     */
    fun onCommandTap(cmd: String) {
        if (taps.allow("header:run")) host.runTyped(cmd)
    }

    /** Opens the first of [intents] that some app has, else Android's Settings (and if even that fails, says so in the log). */
    private fun open(vararg intents: Intent) {
        if (intents.none { host.tryStartActivity(it) }) host.startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    /** A tap on a pinned script's line: runs the script, at most once in 2 seconds. */
    fun onPinTap(name: String) {
        if (taps.allow("pin:$name")) host.runScriptNamed(name)
    }

    /**
     * Everything the header offers, as a list at the bottom of the screen, top to bottom. The most
     * used rows come last, nearest the thumb: Settings right above the navigation bar, Notifications
     * above it. The sheet opens showing this end of the list.
     */
    fun quickActions(): List<LogAction> = buildList {
        // Use the header's icons where it has them (battery and network as the header shows them now).
        fun icon(id: Int) = ActionIcon.Drawable(id)
        val s = host.status
        if (com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE) {
            add(
                LogAction(
                    "Lock screen",
                    icon = icon(R.drawable.ic_lock)
                ) { if (!com.mtwabpin.kolahal.gesture.LockService.lock()) host.runCommand("lock") })
        }
        add(
            LogAction(
                "Plugins",
                icon = icon(R.drawable.ic_extension)
            ) { host.openScreen(Screen.SCRIPTS) })
        // Every feed's items, as `gui feeds` shows them; the subscriptions are in its Settings.
        add(LogAction("Feeds", icon = icon(R.drawable.ic_rss)) { host.openWindow(GuiWindow.FEEDS) })
        // Turns home to the widgets page itself, as `widgets page` does; Widgets below arranges them.
        if (host.widgetsPage) add(
            LogAction(
                "Widgets page",
                icon = icon(R.drawable.ic_widgets)
            ) { host.showWidgetsPage() })
        add(
            LogAction(
                "Widgets",
                icon = icon(R.drawable.ic_widgets)
            ) { host.openScreen(Screen.WIDGETS) })
        // Puts `remind ` in the prompt for you to finish (`remind 5m tea`); nothing runs yet.
        add(LogAction("Remind…", icon = icon(R.drawable.ic_notifications)) { host.fillPrompt("remind ") })
        add(LogAction("Apps", icon = icon(R.drawable.ic_apps)) { host.runCommand("apps") })
        host.profiles.filter { (it.kind == ProfileKind.WORK || it.kind == ProfileKind.PRIVATE) && com.mtwabpin.kolahal.apps.PrivateSpace.shows(it) }
            .forEach { p ->
                val cmd = if (p.kind == ProfileKind.PRIVATE) "private" else "work"
                // As in the header: the profile's color while it runs, dim while it is paused.
                val res = if (p.kind == ProfileKind.WORK) R.drawable.ic_work else R.drawable.ic_lock
                add(
                    LogAction(
                        (if (p.quiet) ProfileWords.resume(p.kind) else ProfileWords.pause(p.kind)).replaceFirstChar { it.uppercase() } + " " + ProfileWords.name(p.kind),
                        icon = ActionIcon.Drawable(res, profile = p.kind.takeUnless { p.quiet }),
                    ) {
                        host.runCommand("$cmd ${if (p.quiet) "on" else "off"}")
                    },
                )
            }
        add(LogAction("Unlocks this week", icon = icon(R.drawable.ic_lock_open)) {
            onHeaderTap(
                HeaderTarget.UNLOCKS
            )
        })
        val net = when (s.network) {
            "wifi" -> icon(R.drawable.ic_wifi)
            "offline" -> ActionIcon.Drawable(R.drawable.ic_cloud_off, alert = true)
            else -> icon(R.drawable.ic_signal)
        }
        add(LogAction("Network", icon = net) { onHeaderTap(HeaderTarget.NETWORK) })
        add(
            LogAction(
                "Battery",
                icon = s.batteryPct?.let { ActionIcon.Battery(it, s.charging) }) {
                onHeaderTap(
                    HeaderTarget.BATTERY
                )
            })
        add(
            LogAction(
                "Alarms & clock",
                icon = icon(R.drawable.ic_alarm)
            ) { onHeaderTap(HeaderTarget.ALARM) })
        add(
            LogAction(
                "Notifications",
                icon = icon(R.drawable.ic_notifications)
            ) { host.expandNotifications() })
        add(
            LogAction(
                "Settings",
                icon = icon(R.drawable.ic_settings)
            ) { host.openScreen(Screen.SETTINGS) })
    }

    /** Resuming is harmless, so it runs at once. Pausing needs a second tap, on the logged line. */
    fun onProfileTap(profile: Profile) {
        if (!taps.allow("profile:${profile.kind}")) return
        val cmd = if (profile.kind == ProfileKind.PRIVATE) "private" else "work"
        if (profile.quiet) host.runCommand("$cmd on")
        else host.logInfo(
            com.mtwabpin.kolahal.terminal.commands.ProfileMessages.tapToPause(profile.kind),
            LogContext.of(LogContext.RUN to "$cmd off")
        )
    }
}
