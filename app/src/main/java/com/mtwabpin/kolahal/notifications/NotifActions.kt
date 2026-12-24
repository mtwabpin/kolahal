// LAST_UPDATED: [2026-12-24 Thu 12:03]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.StyledText

/**
 * What a notification lets you do from the shade besides opening it: its [reply] box, and its other [buttons]
 * (Mark as read). Kept in memory while the notification is there ([NotificationStore.actions]), and only while Lab's
 * [Lab.Feature.REPLY] is on: without it none is read.
 */
class NotifActions(val reply: Reply?, val buttons: List<Button>) {
    /** A button of the app's: its words, and what it sends. */
    class Button(val title: String, val intent: PendingIntent)

    /**
     * The reply box: [name] is who the answer goes to, a [group] or a person ([ReplyTo.chat]), and [sender] wrote
     * the last message.
     */
    class Reply(
        val intent: PendingIntent,
        val name: String,
        val group: Boolean,
        val sender: String?,
        private val inputs: Array<RemoteInput>,
        private val box: String,
    ) {
        /** The intent that carries [text] as typed in the box, as the shade fills it in. */
        fun answer(text: String): Intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND).also { fill ->
            RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { putCharSequence(box, text) })
            RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
        }
    }

    companion object {
        /** The most buttons kept of one notification. The shade shows three. */
        private const val MAX_BUTTONS = 3

        /** What [n] offers, or null when it has neither a reply box nor a button. Another app made it: nothing in it may throw. */
        fun of(n: Notification): NotifActions? = if (!Lab.has(Lab.Feature.REPLY)) null else runCatching {
            val all = n.actions?.filterNotNull().orEmpty()
            val message = isMessage(n)
            val reply = all.firstNotNullOfOrNull { a -> box(a, message)?.let { replyOf(n, a, it) } }
            val buttons = all.filter { it.actionIntent != null && it.remoteInputs.isNullOrEmpty() && !contextual(it) }
                .mapNotNull { a -> words(a.title)?.let { Button(it, a.actionIntent) } }.take(MAX_BUTTONS)
            NotifActions(reply, buttons).takeIf { reply != null || buttons.isNotEmpty() }
        }.getOrNull()

        /** A suggestion of Android's (a link or a place in the message), not a button of the app's. */
        private fun contextual(a: Notification.Action) = Build.VERSION.SDK_INT >= 29 && a.isContextual

        /**
         * The box of [a] that takes typed text, or null. Not these:
         * - one that the app says is for something else than a reply; when it doesn't say, only a [message]'s counts:
         *   the box of another notification may be a search, or a command for a lamp;
         * - one whose intent can't be changed: the app would never get the text, and nothing would say so;
         * - one of several boxes: the text would be only a part of what the app asks for.
         */
        private fun box(a: Notification.Action, message: Boolean): RemoteInput? {
            val intent = a.actionIntent ?: return null
            when (a.semanticAction) {
                Notification.Action.SEMANTIC_ACTION_REPLY -> Unit
                Notification.Action.SEMANTIC_ACTION_NONE -> if (!message) return null
                else -> return null
            }
            if (Build.VERSION.SDK_INT >= 31 && intent.isImmutable) return null
            return a.remoteInputs?.filter { it.allowFreeFormInput }?.singleOrNull()
        }

        /** Whether [n] is a message from somebody: a chat's, or one its app calls a message or an email. */
        private fun isMessage(n: Notification): Boolean =
            KolahalNotificationListener.isMessage(n.extras.getString(Notification.EXTRA_TEMPLATE), n.category) ||
                    n.category == Notification.CATEGORY_EMAIL

        private fun replyOf(n: Notification, a: Notification.Action, box: RemoteInput): Reply? {
            val extras = n.extras
            val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
            // A message without a person, or by the one the app calls you, is yours.
            val you = words(style?.user?.name)
            val senders = style?.messages.orEmpty().mapNotNull { words(it.person?.name) }.filter { it != you }
            val (name, group) = ReplyTo.chat(
                title = words(extras.getCharSequence(Notification.EXTRA_TITLE)),
                conversation = words(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)),
                saysGroup = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) {
                    extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                } else null,
                senders = senders,
            ) ?: return null
            return Reply(a.actionIntent, name, group, senders.lastOrNull(), a.remoteInputs, box.resultKey)
        }

        /** [text] on one line, without styles or hidden signs: another app's words must not style or turn around a line. Null when nothing is left. */
        private fun words(text: CharSequence?): String? =
            text?.toString()?.let(StyledText::strip)?.let(ReplyTo::visible)?.let { NotifFormat.line(null, it, MAX_NAME) }?.ifEmpty { null }

        private const val MAX_NAME = 80
    }
}

/** Who can be answered now, for `reply`, its suggestions and Reply in a line's long-press sheet. */
object Replies {
    /**
     * Everyone whose notification is showing with a reply box, the newest first. Left out, as their lines and apps
     * are elsewhere: a hidden app's, and those of a work profile that is paused or a private space that is locked.
     */
    fun targets(context: Context): List<ReplyTarget> {
        if (!Lab.has(Lab.Feature.REPLY)) return emptyList()
        val showing = NotificationStore.active().filter { NotificationStore.actions(it.key)?.reply != null }
        if (showing.isEmpty()) return emptyList()
        val apps = AppRepository.get(context)
        val locked = apps.lockedSerials()
        return showing.filter { n ->
            // A profile Android doesn't list may be a private space. Below 0 is one posted for every user.
            val on = n.userSerial < 0 || n.userSerial !in locked && apps.profileBySerial(n.userSerial)?.quiet == false
            on && apps.find(n.pkg, null, n.userSerial.takeIf { it >= 0 })?.hidden != true
        }.mapNotNull { n ->
            val box = NotificationStore.actions(n.key)?.reply ?: return@mapNotNull null
            // As a line about an app says it: the work profile's copy of a chat app is another chat ("Messages [W]").
            val kind = apps.profileBySerial(n.userSerial)?.kind ?: ProfileKind.PERSONAL
            val app = if (kind == ProfileKind.PERSONAL) n.app else "${n.app} [${kind.tag}]"
            ReplyTarget(
                n.key, box.name, box.group, app, n.pkg, n.userSerial,
                message = NotifFormat.line(null, n.text?.let(ReplyTo::visible)), sender = box.sender,
            )
        }
    }

    /**
     * Who Reply on the line [text] of notification [key] answers, or null. A line may be older than what the
     * notification shows now, and some apps show every chat under one key: then the line doesn't name the chat.
     */
    fun forLine(key: String, text: String, targets: List<ReplyTarget>): ReplyTarget? =
        targets.firstOrNull { it.key == key && ReplyTo.isOf(StyledText.plain(text), it.name) }

    /** The chat that [line], in the prompt, names ([ReplyTo.meant]), or null: also for a line that isn't a `reply`. */
    fun meant(context: Context, line: String, before: ReplyTo.Meant?): ReplyTo.Meant? {
        val typed = CommandParsing.spaces(line).trim()
        if (!LabCommands.isReply(typed.substringBefore(' ', ""))) return null
        return ReplyTo.meant(CommandParsing.words(typed).rest, targets(context), NotificationStore.gone(), before)
    }
}
