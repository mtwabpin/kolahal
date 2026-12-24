// LAST_UPDATED: [2026-12-24 Thu 11:49]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import androidx.compose.runtime.Immutable
import java.text.Normalizer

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
 * - Somebody whose message just went may be the one meant: with Sam Smith gone, `sam smith hi` isn't "smith hi" for
 *   Sam. Such a line is [Read.Almost] too, and Sam's number is put after his name ([unsure]).
 * - Names that look the same are the same ([same]), so two of them get their numbers.
 */
object ReplyTo {
    /** What a line says. [Named.text] is what is left after the name, as it was typed. */
    sealed interface Read {
        /** One person or chat, and what to send. */
        data class Named(val target: ReplyTarget, val text: String) : Read

        /**
         * One person fits, but the line may mean somebody else: only the start of the name was typed, or, with
         * [coded], more of a name than theirs. The line put in the prompt then has their number too.
         */
        data class Almost(val target: ReplyTarget, val text: String, val coded: Boolean = false) : Read

        /** More than one fits. [text] is what is left after the longest name that does. */
        data class Several(val targets: List<ReplyTarget>, val text: String) : Read

        data object Nobody : Read
    }

    private val WORD = Regex("\\S+")

    /** A name's last word with its number ([ReplyTarget.code]), whoever's it is. */
    private val CODED = Regex("#\\d{4}$")

    /** How many words after a name are looked at for the number of a longer one. */
    private const val NAME_WORDS = 5

    /** What joins the pictures of one emoji, or letters of some scripts, and the letters of a flag: they show. */
    private fun shows(format: Int) = format == 0x200C || format == 0x200D || format in 0xE0020..0xE007F

    private fun without(text: String, drop: (Int) -> Boolean): String {
        if (text.none { it.isSurrogate() || Character.getType(it) == Character.FORMAT.toInt() }) return text
        return buildString(text.length) {
            text.codePoints().forEach { cp -> if (Character.getType(cp) != Character.FORMAT.toInt() || !drop(cp)) appendCodePoint(cp) }
        }
    }

    /**
     * [text] without the signs that don't show: those that turn the direction of the text around, which could make a
     * name read as another one or reorder the line it stands in, and spaces of no width.
     */
    fun visible(text: String): String = without(text) { !shows(it) }

    /** A word as it is compared: letters with marks in one form, and nothing in it that doesn't show. */
    private fun fold(word: String): String = without(Normalizer.normalize(word, Normalizer.Form.NFC)) { true }

    private fun same(a: String, b: String) = a == b || fold(a).equals(fold(b), ignoreCase = true)

    private fun nameWords(name: String): List<String> =
        WORD.findAll(name).map { it.value }.filter { fold(it).isNotEmpty() }.toList()

    private fun startsWith(words: List<String>, name: List<String>) =
        words.size >= name.size && name.indices.all { same(words[it], name[it]) }

    /** How [target] fits what was typed: where the text starts, and how well. */
    private class Fit(val target: ReplyTarget, val end: Int, val whole: Boolean, val coded: Boolean)

    /**
     * Reads [rest], what follows `reply`, for the [targets] that can be answered now. [gone]: the names of those who
     * could be a while ago ([NotificationStore.gone]).
     */
    fun read(rest: String, targets: List<ReplyTarget>, gone: List<String> = emptyList()): Read {
        val all = targets.mapNotNull { fit(rest, it) }
        if (all.isEmpty()) return Read.Nobody
        // The start of a name counts only when no other name fits more of the words: "sam smith" isn't Sam Jones.
        val most = all.maxOf { it.end }
        val fits = all.filter { it.whole || it.end == most }
        fun text(f: Fit) = rest.substring(f.end).trim()
        val coded = fits.filter { it.coded }
        if (coded.size == 1) return Read.Named(coded[0].target, text(coded[0]))
        if (fits.size == 1) return fits[0].let {
            when {
                !it.whole -> Read.Almost(it.target, text(it))
                unsure(rest, it, gone) -> Read.Almost(it.target, text(it), coded = true)
                else -> Read.Named(it.target, text(it))
            }
        }
        return Read.Several(fits.map { it.target }, text(fits.maxBy { it.end }))
    }

    /**
     * Whether [rest], which starts with the whole name of [fit]'s, may mean somebody who isn't there: it goes on as a
     * longer name of [gone] does, or a name's number stands in it, which isn't [fit]'s.
     */
    private fun unsure(rest: String, fit: Fit, gone: List<String>): Boolean {
        val typed = WORD.findAll(rest).toList()
        val own = typed.count { it.range.first < fit.end }
        if (typed.drop(own - 1).take(1 + NAME_WORDS).any { CODED.containsMatchIn(it.value) }) return true
        val words = typed.map { it.value }
        return gone.any { name -> nameWords(name).let { it.size > own && startsWith(words, it) } }
    }

    private fun fit(rest: String, target: ReplyTarget): Fit? {
        val typed = WORD.findAll(rest).toList()
        val name = nameWords(target.name)
        if (name.isEmpty()) return null
        var n = 0
        while (n < name.size && n < typed.size && same(typed[n].value, name[n])) n++
        if (n == name.size) return Fit(target, typed[n - 1].range.last + 1, whole = true, coded = false)
        val last = typed.getOrNull(n)
        if (n == name.size - 1 && last != null && same(last.value, "${name[n]}#${target.code}")) {
            return Fit(target, last.range.last + 1, whole = true, coded = true)
        }
        if (n == 0 || target.group) return null
        // The last word typed may be the start of the name's next word (`sam smi`): it is no text yet.
        val typing = last != null && n == typed.lastIndex && fold(name[n]).startsWith(fold(last.value), ignoreCase = true)
        return Fit(target, typed[if (typing) n else n - 1].range.last + 1, whole = false, coded = false)
    }

    /** What names [target] and nobody else of [targets] in a line: its name, with its number only where the name isn't enough. */
    fun handle(target: ReplyTarget, targets: List<ReplyTarget>, gone: List<String> = emptyList()): String {
        val words = nameWords(target.name)
        val name = words.joinToString(" ")
        // "Sam" and "Sam Smith": what comes after the name could name the other one.
        val alone = (read(name, targets, gone) as? Read.Named)?.target?.key == target.key &&
                targets.none { it.key != target.key && startsWith(nameWords(it.name), words) } &&
                gone.none { other -> nameWords(other).let { it.size > words.size && startsWith(it, words) } }
        return if (alone) name else numbered(target)
    }

    /** [target]'s name with its number, which names that chat or nobody, whenever the line is entered. */
    private fun numbered(target: ReplyTarget) = "${nameWords(target.name).joinToString(" ")}#${target.code}"

    /**
     * The line that answers [target], among [targets], with [text] typed so far. [head]: the command as it was typed.
     * [coded]: with its number even where the name is enough, for a line that is used later than now.
     */
    fun line(
        target: ReplyTarget,
        targets: List<ReplyTarget>,
        text: String = "",
        head: String = "reply",
        gone: List<String> = emptyList(),
        coded: Boolean = false,
    ): String = "$head ${if (coded) numbered(target) else handle(target, targets, gone)} $text"

    /** The chat a line in the prompt names: [who], the name as it was typed, and that chat's [key]. */
    data class Meant(val who: String, val key: String)

    /**
     * The chat [rest] names as it is being typed, or null. The first chat a name stood for stays the one meant while
     * the name stays ([before]): when that chat goes and another of its name comes, the line isn't for the other one.
     */
    fun meant(rest: String, targets: List<ReplyTarget>, gone: List<String>, before: Meant?): Meant? {
        if (before != null && startsWith(nameWords(rest), nameWords(before.who))) return before
        val named = read(rest, targets, gone) as? Read.Named ?: return null
        return Meant(rest.trim().removeSuffix(named.text).trim(), named.target.key)
    }

    /**
     * Whether a notification's [line] ("Sam — Friday?", "Family: Sam — Friday?", "Sam (2 messages) — Friday?") is of
     * the chat [name]: it begins with the whole of it. A message that mentions Sam isn't Sam's, nor is Sam Smith's.
     */
    fun isOf(line: String, name: String): Boolean {
        val said = fold(line)
        // A very long name was cut.
        val whole = fold(name).removeSuffix("…")
        if (whole.isEmpty() || !said.startsWith(whole, ignoreCase = true)) return false
        val after = said.substring(whole.length)
        return after.isEmpty() || whole.length < fold(name).length || AFTER_NAME.any { after.startsWith(it) }
    }

    private val AFTER_NAME = listOf(":", " — ", " (", " · ")

    /**
     * Who to offer for [rest], in the order of [targets]. Each with the text already typed, which stays when it is picked.
     * Nothing typed offers everyone. A name being typed offers those with a word that starts so, and a group by somebody
     * who wrote in it too: it shows that it is a group.
     */
    fun offered(rest: String, targets: List<ReplyTarget>, gone: List<String> = emptyList()): List<Pair<ReplyTarget, String>> {
        val q = rest.trim()
        if (q.isEmpty()) return targets.map { it to "" }
        return when (val r = read(rest, targets, gone)) {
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
