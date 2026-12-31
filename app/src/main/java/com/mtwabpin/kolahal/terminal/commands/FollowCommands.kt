// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.shortTime
import com.mtwabpin.kolahal.notify.FollowedNotification
import com.mtwabpin.kolahal.script.FollowRules
import com.mtwabpin.kolahal.script.LineFollower
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import kotlinx.coroutines.runBlocking

/** `follow` and `unfollow`: a plugin's status line as a notification, outside Kolahal ([LineFollower]). */
internal class FollowCommands(context: Context, private val background: (String, () -> Unit) -> Unit) : CommandGroup(context) {
    private val scripts = ScriptRepository.get(context)
    private val follower = LineFollower.get(context)

    fun follow(args: List<String>) {
        val typed = args.firstOrNull() ?: return said()
        if (takesOne("follow", args, "plugin")) return
        val script = scripts.byName(typed.lowercase().removeSuffix(".lua").removeSuffix(".js"))
            ?: return error("No plugin named '$typed'\n'plugin ls' lists them", LogContext.of(LogContext.COPY to "plugin ls"))
        if (!script.enabled) return pluginOff(script.name)
        if (!FollowedNotification.canPost(context)) {
            return fix("Notifications are off\n${script.name} isn't followed: its line shows as a notification\nTap to allow them", "allow send-notifications")
        }
        val wish = follower.wishes.incrementAndGet()
        val line = StatusLines.of(context, script.name)
        when {
            line != null -> start(script, line, ran = false)
            !script.parsed.setsStatus -> noLine(script, "Plugins set one with status(text)")
            // It may have one to set: a run as on its timer, which most plugins keep quiet.
            else -> background("follow") {
                val run = ScriptScheduler.runIfOn(context, script, emptyList(), mapOf("name" to ScriptScheduler.EVERY))
                runBlocking { ScriptScheduler.waitForEnd(context, run, ScriptWorker.MAX_TIMEOUT_MS + 30_000) }
                // `unfollow`, or another `follow`, came while it ran: that counts.
                val set = StatusLines.of(context, script.name)
                when {
                    follower.wishes.get() != wish -> Unit
                    set != null -> start(script, set, ran = true)
                    else -> noLine(script, "It set no status line when it ran")
                }
            }
        }
    }

    fun unfollow(args: List<String>) {
        if (args.isNotEmpty()) return usage("unfollow")
        follower.wishes.incrementAndGet()
        val f = follower.stop() ?: return info(NOTHING)
        info("Stopped following ${f.name}", LogContext.of(LogContext.SCRIPT to f.name))
    }

    private fun noLine(script: Script, hint: String) =
        error("${script.name} has no line to follow\n$hint", LogContext.of(LogContext.SCRIPT to script.name))

    private fun start(script: Script, line: StatusLine, ran: Boolean) {
        val before = follower.follow(script, line, ran)
        // Battery Saver is on for a while at most: this says how often it runs without it.
        val every = line.refresh?.let { FollowRules.everyWords(FollowRules.every(it, saver = false)) }
        info(
            listOfNotNull("Following ${script.name}", every, before?.let { "Stopped following $it" }, "'unfollow' stops it").joinToString("\n"),
            LogContext.of(LogContext.SCRIPT to script.name, LogContext.COPY to "unfollow"),
        )
        if (FollowedNotification.liveUpdatesOff(context)) {
            info("Live Updates are off for Kolahal\nTap to allow them", LogContext.of(LogContext.RUN to "allow ${AllowCommands.LIVE_UPDATES}"))
        }
    }

    /** `follow` alone: what is followed, or how to. */
    private fun said() {
        val f = follower.followed.value ?: return info("$NOTHING\n'follow <plugin>' shows a plugin's status line as a notification")
        info(
            "Following ${f.name} since ${Config.get(context).shortTime(f.sinceClock)}\n'unfollow' stops it",
            LogContext.of(LogContext.SCRIPT to f.name, LogContext.COPY to "unfollow"),
        )
    }

    private companion object {
        const val NOTHING = "Nothing is followed"
    }
}
