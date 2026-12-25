// LAST_UPDATED: [2026-12-25 Fri 09:48]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.data.Lab

/**
 * The lessons of `help learn`: one command each, with a line to try. The next one comes when you have tried it. Pure: what is learned is kept by
 * [com.mtwabpin.kolahal.terminal.commands.LearnCommands].
 */
object Lessons {
    /** The word after `help` that shows them. */
    const val WORD = "learn"

    /**
     * - [command]: its name, and the lesson's.
     * - [does]: what it does, in a few words.
     * - [example]: a line to try. It runs as it is.
     * - [also]: something more it does, said once the lesson is learned, and a line for that.
     * - [used]: the command names that show you know it already. A synonym counts as its command.
     */
    data class Lesson(
        val command: String,
        val does: String,
        val example: String,
        val also: Pair<String, String>,
        val used: Set<String> = setOf(command),
    )

    /** The lessons, in order. Some have another text or line while Lab's Answers or the agenda's reminders and todos are on: each line works as it is. */
    val ALL: List<Lesson> get() = all(answers = Lab.has(Lab.Feature.ANSWERS), plans = Lab.has(Lab.Feature.AGENDA))

    private fun all(answers: Boolean, plans: Boolean) = listOf(
        Lesson("todo", "Adds an item to your todo list", "todo milk", "With a date" to "todo pay rent due fri"),
        Lesson("remind", "Reminds you at the time you type", "remind 10m tea", "On a day" to "remind fri 8am gym"),
        Lesson("note", "Saves a quick note", "note buy stamps", "To see your notes" to "notes", used = setOf("note", "notes")),
        Lesson("=", "Works out a sum", "= 15% of 80", "It also converts" to "= 5 km in mi"),
        Lesson("timer", "Starts a timer in the clock app", "timer 5m", "With a label" to "timer 5m tea"),
        Lesson("alarm", "Sets an alarm in the clock app", "alarm 7am", if (answers) "On some days" to "alarm weekdays 6:30 gym" else "With a label" to "alarm 7am gym"),
        Lesson("agenda", if (plans) "Shows your events, reminders and todos" else "Shows your calendar events", "agenda", "For a week" to if (answers) "agenda week" else "agenda 7"),
        Lesson("date", "Shows the time in another place", "date tokyo", if (answers) "To count the days" to "date until 14 march" else "In two places" to "date tokyo london"),
        Lesson("cal", "Shows the month as a calendar", "cal", "Another month" to "cal dec"),
        Lesson("search", "Searches the web", "search weather tomorrow", "On Wikipedia" to "wiki moon", used = setOf("search", "wiki")),
        Lesson("apps", "Shows your apps as a grid", "apps", "One to a line" to "apps -l"),
        Lesson("usage", "Shows your time in each app today", "usage", if (answers) "The day before" to "usage yesterday" else "Over a week" to "usage 7"),
        Lesson("storage", "Shows free space and the largest apps", "storage", "About this phone" to "fetch"),
        Lesson("alias", "Makes a short name for a command", "alias m = open maps", "To see them all" to "alias"),
        Lesson("feed", "Shows the sites you follow", "feed", "To read the new posts" to "feed read", used = setOf("feed", "feeds")),
        Lesson("plugin", "Lists plugins you can install", "plugin get", "To see yours" to "plugin ls", used = setOf("plugin", "plugins")),
        Lesson("theme", "Changes the colors", "theme dracula", "The first one again" to "theme rose-pine"),
        Lesson("font", "Lists the fonts", "font", "To use one" to "font fira-code"),
        Lesson("log", "Shows only some lines of the log", "log only commands", "Every line again" to "log all"),
        Lesson("history", "Lists the commands you typed", "history", "Only some of them" to "history | grep todo"),
        Lesson("volume", "Sets the media volume", "volume 30", "A little louder" to if (answers) "volume +10" else "volume up"),
        Lesson("torch", "Turns the flashlight on or off", "torch", "To turn it off" to "torch off"),
        Lesson("tts", "Speaks a text aloud", "tts hello", "To stop it" to "tts stop"),
        Lesson("backup", "Backs up everything to a folder", "backup", "Every week by itself" to "backup every weekly"),
    )

    /** The name of [line]'s command: a synonym's command, and `=` for a sum, with a space after it or not. */
    fun nameOf(line: String): String =
        line.trim().let { if (it.startsWith("=")) "=" else InstantRun.canonical(it.substringBefore(' ')) }

    /** The lesson named [word], or that a command of this name belongs to; null when there is none. */
    fun named(lessons: List<Lesson>, word: String): Lesson? =
        nameOf(word).let { name -> lessons.firstOrNull { it.command == name } ?: lessons.firstOrNull { name in it.used } }

    /** The lessons of [lessons] you know: the ones [learned] here, and those whose command is in [history]. */
    fun known(lessons: List<Lesson>, history: List<String>, learned: Set<String>): Set<Lesson> {
        val typed = history.mapTo(HashSet(), ::nameOf)
        return lessons.filterTo(LinkedHashSet()) { it.command in learned || it.used.any(typed::contains) }
    }

    /**
     * The first lesson after [after] that isn't [known], and from the start again when there is none after it. Without
     * [after], the first one. Null when every other one is known.
     */
    fun next(lessons: List<Lesson>, known: Set<Lesson>, after: Lesson? = null): Lesson? {
        val from = if (after == null) 0 else lessons.indexOf(after) + 1
        return (lessons.drop(from) + lessons.take(from)).firstOrNull { it !in known && it != after }
    }
}
