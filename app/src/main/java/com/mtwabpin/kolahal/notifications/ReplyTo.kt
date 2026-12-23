// LAST_UPDATED: [2026-12-24 Thu 11:47]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import androidx.compose.runtime.Immutable

/**
 * Someone who can be answered through their notification ([Replies.targets]).
 * - [key]: the notification's key; [name]: who the answer goes to, a person or a chat.
 * - [group]: a chat of several people, who all get the answer.
 * - [app]: the app that sends it, by name; [pkg] and [userSerial]: that app, in its profile.
 * - [message]: what they wrote last, on one line, and [sender] who wrote it.
 */
@Immutable
data class ReplyTarget(
    val key: String,
    val name: String,
    val group: Boolean,
    val app: String,
    val pkg: String,
    val userSerial: Long,
    val message: String,
    val sender: String? = null,
) {
    /** Who and through which app, as the log says it: "Sam · Messages", "Family (group) · Messages". */
    val shown: String get() = "$name${if (group) " (group)" else ""} · $app"

    /** What stands beside the name in a suggestion: the app, then the message, with who wrote it in a group. */
    val help: String
        get() {
            val said = if (group && sender != null && message.isNotEmpty()) "$sender: $message" else message
            val from = if (group) "$app, group" else app
            return if (said.isEmpty()) from else "$from: $said"
        }

    /**
     * Four digits that tell this chat from another of the same name (`reply Sam#4170 Yes`). They are made from the
     * notification's key, so they stay the same while it is there, also after a restart: a line from the history
     * never reaches another chat that took a number over.
     */
    val code: String get() = ((key.hashCode() and Int.MAX_VALUE) % 10_000).toString().padStart(4, '0')
}

/**
 * Who `reply <who> <text>` means, and what the text is. It sends words to another person, so it never guesses.
 * Pure, so it is tested on the JVM (ReplyToTest).
 * - Only a whole name, or a name with its number ([ReplyTarget.code]), names someone, and only when nobody else who
 *   can be answered fits what was typed.
 * - The start of a name (`sam` for Sam Smith) is [Read.Almost]: the whole name goes into the prompt, and the next
 *   Enter sends.
 * - Several that fit are [Read.Several]: you pick one.
 * - A group is named by its own whole name, never by the start of it or by somebody in it.
 */
object ReplyTo {
    /** What a line says. [Named.text] is what is left after the name, as it was typed. */
    sealed interface Read {
        /** One person or chat, and what to send. */
        data class Named(val target: ReplyTarget, val text: String) : Read

        /** Only the start of one person's name was typed. */
        data class Almost(val target: ReplyTarget, val text: String) : Read

        /** More than one fits. [text] is what is left after the longest name that does. */
        data class Several(val targets: List<ReplyTarget>, val text: String) : Read

        data object Nobody : Read
    }

    private val WORD = Regex("\\S+")

    /** How [target] fits what was typed: where the text starts, and how well. */
    private class Fit(val target: ReplyTarget, val end: Int, val whole: Boolean, val coded: Boolean)

    /** Reads [rest], what follows `reply`, for the [targets] that can be answered now. */
    fun read(rest: String, targets: List<ReplyTarget>): Read {
        val all = targets.mapNotNull { fit(rest, it) }
        if (all.isEmpty()) return Read.Nobody
        // The start of a name counts only when no other name fits more of the words: "sam smith" isn't Sam Jones.
        val most = all.maxOf { it.end }
        val fits = all.filter { it.whole || it.end == most }
        fun text(f: Fit) = rest.substring(f.end).trim()
        val coded = fits.filter { it.coded }
        if (coded.size == 1) return Read.Named(coded[0].target, text(coded[0]))
        if (fits.size == 1) return fits[0].let { if (it.whole) Read.Named(it.target, text(it)) else Read.Almost(it.target, text(it)) }
        return Read.Several(fits.map { it.target }, text(fits.maxBy { it.end }))
    }

    private fun fit(rest: String, target: ReplyTarget): Fit? {
        val typed = WORD.findAll(rest).toList()
        val name = WORD.findAll(target.name).map { it.value }.toList()
        if (name.isEmpty()) return null
        var same = 0
        while (same < name.size && same < typed.size && typed[same].value.equals(name[same], ignoreCase = true)) same++
        if (same == name.size) return Fit(target, typed[same - 1].range.last + 1, whole = true, coded = false)
        val last = typed.getOrNull(same)
        if (same == name.size - 1 && last != null && last.value.equals("${name[same]}#${target.code}", ignoreCase = true)) {
            return Fit(target, last.range.last + 1, whole = true, coded = true)
        }
        if (same == 0 || target.group) return null
        // The last word typed may be the start of the name's next word (`sam smi`): it is no text yet.
        val typing = last != null && same == typed.lastIndex && name[same].startsWith(last.value, ignoreCase = true)
        return Fit(target, typed[if (typing) same else same - 1].range.last + 1, whole = false, coded = false)
    }

    /** What names [target] and nobody else of [targets] in a line: its name, with its number only where the name isn't enough. */
    fun handle(target: ReplyTarget, targets: List<ReplyTarget>): String {
        val name = WORD.findAll(target.name).joinToString(" ") { it.value }
        val alone = (read(name, targets) as? Read.Named)?.target?.key == target.key &&
                targets.none { it.key != target.key && startsWithName(target, it) }
        return if (alone) name else "$name#${target.code}"
    }

    /** Whether [other]'s name begins with [target]'s: "Sam" and "Sam Smith". What comes after the name could then name the other. */
    private fun startsWithName(target: ReplyTarget, other: ReplyTarget): Boolean {
        val a = WORD.findAll(target.name).map { it.value.lowercase() }.toList()
        val b = WORD.findAll(other.name).map { it.value.lowercase() }.toList()
        return b.size >= a.size && b.take(a.size) == a
    }

    /** The line that answers [target], among [targets], with [text] typed so far. [head]: the command as it was typed. */
    fun line(target: ReplyTarget, targets: List<ReplyTarget>, text: String = "", head: String = "reply"): String =
        "$head ${handle(target, targets)} $text"

    /**
     * Who to offer for [rest], in the order of [targets]. Each with the text already typed, which stays when it is picked.
     * Nothing typed offers everyone. A name being typed offers those with a word that starts so, and a group by somebody
     * who wrote in it too: it shows that it is a group.
     */
    fun offered(rest: String, targets: List<ReplyTarget>): List<Pair<ReplyTarget, String>> {
        val q = rest.trim()
        if (q.isEmpty()) return targets.map { it to "" }
        return when (val r = read(rest, targets)) {
            is Read.Named -> listOf(r.target to r.text)
            is Read.Almost -> listOf(r.target to r.text)
            is Read.Several -> r.targets.map { it to r.text }
            Read.Nobody -> targets.filter { t ->
                listOfNotNull(t.name, t.sender.takeIf { t.group }).any { name ->
                    name.startsWith(q, ignoreCase = true) || WORD.findAll(name).any { it.value.startsWith(q, ignoreCase = true) }
                }
            }.map { it to "" }
        }
    }

    /**
     * Who an answer to a chat's notification goes to: the name, and whether it is a group. Null without any name.
     * - [title]: the notification's title; [conversation]: the chat's own title; [saysGroup]: whether the app says it
     *   is a group, null when it says nothing; [senders]: who wrote its messages, oldest first, without you.
     * - A chat's title that isn't its one sender's name makes it a group, whatever the app says: older apps say
     *   "not a group" for every chat. Taking a group for a person would send your words to all of them.
     */
    fun chat(title: String?, conversation: String?, saysGroup: Boolean?, senders: List<String>): Pair<String, Boolean>? {
        val people = senders.map { it.trim() }.filter { it.isNotEmpty() }
        val last = people.lastOrNull()
        val chat = conversation?.trim()?.ifEmpty { null }
        // "Sam (3 messages)" is Sam.
        val one = last ?: title?.trim()
        val titled = chat != null && one != null && !chat.equals(one, ignoreCase = true) && !chat.startsWith("$one (")
        val group = saysGroup == true || people.distinct().size > 1 || titled
        val name = if (group) chat ?: title else last ?: title ?: chat
        return name?.trim()?.ifEmpty { null }?.let { it to group }
    }
}
