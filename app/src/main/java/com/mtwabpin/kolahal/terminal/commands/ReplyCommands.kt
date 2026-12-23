// LAST_UPDATED: [2026-12-24 Thu 11:47]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.notifications.NotificationStore
import com.mtwabpin.kolahal.notifications.Replies
import com.mtwabpin.kolahal.notifications.ReplyTarget
import com.mtwabpin.kolahal.notifications.ReplyTo
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.TerminalUi

/**
 * `reply <who> <text>`: answers a message through its notification's own reply box ([NotificationActions.reply]).
 * It sends words to another person, so:
 * - It sends only a line that you wrote and pressed Enter on ([run]'s `entered`). The same line from anywhere else
 *   (an alias, a gesture, a widget's button, a swipe that runs a line, Run again) goes into the prompt and waits.
 *   A plugin can't send it at all.
 * - It never guesses who is meant ([ReplyTo]). When it isn't sure it sends nothing, says so, and puts the line back.
 * - What it logs says who the text went to and through which app. It says that the app has it, not that it arrived.
 */
class ReplyCommands(context: Context, private val ui: TerminalUi) : CommandGroup(context) {
    private val apps = AppRepository.get(context)

    /** Runs `reply [rest]`. [entered]: the user wrote the line in the prompt and pressed Enter. */
    fun run(rest: String, entered: Boolean) {
        if (ScriptScheduler.runningSentCommand) return error("A plugin can't send a reply")
        if (!NotificationActions.isEnabled(context)) {
            keep(rest)
            return fix("Notification access is off\nTap to allow it", "allow read-notifications")
        }
        val targets = Replies.targets(context)
        if (rest.isBlank()) return list(targets)
        when (val read = ReplyTo.read(rest, targets)) {
            is ReplyTo.Read.Named -> named(read.target, targets, read.text, entered)
            is ReplyTo.Read.Almost -> {
                typedFor(read.target)
                ui.fillPrompt(ReplyTo.line(read.target, targets, read.text))
                notYet(read.target)
            }

            is ReplyTo.Read.Several -> {
                read.targets.forEach(::typedFor)
                keep(rest)
                info("Not sent: more than one fits\nTap who you mean", LogContext.of(LogContext.PERSONAL to "1"))
                read.targets.forEach { choice(it, targets, read.text) }
            }

            ReplyTo.Read.Nobody -> {
                keep(rest)
                error(
                    "Not sent: nobody by that name to answer\nA message can be answered while its notification is there\n'reply' lists them",
                    LogContext.of(LogContext.COPY to "reply"),
                )
            }
        }
    }

    private fun named(target: ReplyTarget, targets: List<ReplyTarget>, text: String, entered: Boolean) {
        typedFor(target)
        if (text.isEmpty()) return ui.fillPrompt(ReplyTo.line(target, targets))
        if (!entered) {
            ui.fillPrompt(ReplyTo.line(target, targets, text))
            return notYet(target)
        }
        when (NotificationActions.reply(context, target, text)) {
            NotificationActions.Sent.HANDED -> info(
                "Sent to ${target.shown}\nKolahal handed it to ${target.app}, and can't see whether it arrived",
                personal(target),
            )

            NotificationActions.Sent.GONE -> {
                ui.fillPrompt(ReplyTo.line(target, targets, text))
                error("Not sent: the notification is gone\nTap to open ${target.app}", personal(target))
            }

            NotificationActions.Sent.REFUSED -> {
                ui.fillPrompt(ReplyTo.line(target, targets, text))
                error("Not sent: ${target.app} no longer takes the reply\nTap to open ${target.app}", personal(target))
            }
        }
    }

    private fun notYet(target: ReplyTarget) =
        info("Not sent yet\nEnter sends it to ${target.shown}", personal(target, opens = false))

    /** The line back in the prompt, so that nothing typed is lost. */
    private fun keep(rest: String) {
        if (rest.isNotBlank()) ui.fillPrompt("reply $rest")
    }

    /** `reply` alone: who can be answered, as `notifs` shows the notifications. A tap puts the name in the prompt. */
    private fun list(targets: List<ReplyTarget>) {
        if (targets.isEmpty()) return info("No messages to answer\nA message can be answered while its notification is there")
        targets.forEach { choice(it, targets, "") }
    }

    /** [target] as a line of a list. Its tap fills the prompt with the line that answers it, [text] kept. */
    private fun choice(target: ReplyTarget, targets: List<ReplyTarget>, text: String) {
        val line = target.shown + if (target.message.isEmpty()) "" else "\n${target.message}"
        logs.add(
            LogKind.SCRIPT, line, target.app,
            LogContext.of(
                LogContext.PKG to target.pkg,
                LogContext.USER to serial(target),
                LogContext.COPY to line,
                LogContext.COMMAND to ReplyTo.line(target, targets, text),
                KolahalNotificationListener.CTX_KEY to target.key,
                LogContext.ICON to NotificationStore.find(target.key)?.icon,
            ) + LogContext.ITEM,
        )
    }

    /** The typed line names somebody in [target]'s profile: a private space's hides with it ([CommandGroup.typedFor]). */
    private fun typedFor(target: ReplyTarget) {
        apps.profileBySerial(target.userSerial)?.let { typedFor(it) }
    }

    /** A line that names [target]: it stays out of backups, as the typed line does ([LogContext.PERSONAL]). [opens]: a tap opens the app. */
    private fun personal(target: ReplyTarget, opens: Boolean = true) = LogContext.of(
        LogContext.PERSONAL to "1",
        LogContext.PKG to target.pkg.takeIf { opens },
        LogContext.USER to serial(target),
    )

    private fun serial(target: ReplyTarget): String? = target.userSerial.takeIf { it >= 0 }?.toString()
}
