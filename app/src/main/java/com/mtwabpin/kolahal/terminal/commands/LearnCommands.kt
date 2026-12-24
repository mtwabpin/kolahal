// LAST_UPDATED: [2026-12-24 Thu 12:55]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.terminal.Lessons

/**
 * `help learn` (Lab's Learn commands, [Lab.Feature.LEARN]): one command at a time, with a line to try. Once you ran the
 * command by yourself, the log says so, shows one more thing it does and names the next. What you typed before counts as
 * known. The lesson you are at and the ones learned are kept with the tips' marks, on this phone only. While the
 * feature is off, nothing is read or kept, and `help learn` looks for commands about "learn", as before.
 */
class LearnCommands(
    context: Context,
    /** The built-in commands turned off (commands.off). */
    private val off: () -> Set<String>,
) : CommandGroup(context) {
    private val conf = Config.get(context)
    private val prefs by lazy { Stores.TIPS.open(context) }

    private val on: Boolean get() = Lab.has(conf, Lab.Feature.LEARN)

    /** Whether `help` with [args] is for here: `help learn …`, while the feature is on. */
    fun answers(args: List<String>): Boolean = args.firstOrNull()?.lowercase() == LabCommands.LEARN && on

    /** The lessons there are: not those whose command is turned off, or not in this build or home style. */
    private fun lessons(): List<Lessons.Lesson> {
        val names = TtyCommands.offeredNames(HomeStyles.ttyNow(conf)) - off()
        return Lessons.ALL.filter { it.command in names }
    }

    private fun known(lessons: List<Lessons.Lesson>) =
        Lessons.known(lessons, logs.commandHistory(), prefs.getStringSet(LEARNED, emptySet()).orEmpty())

    private fun current(lessons: List<Lessons.Lesson>) = prefs.getString(CURRENT, null)?.let { now -> lessons.firstOrNull { it.command == now } }

    /**
     * `help learn`: the lesson you are at, or the next one. `next` goes on without trying it, `list` shows what is left, and
     * a command's name shows its lesson. [args]: the words after `learn`.
     */
    fun learn(args: List<String>) {
        val lessons = lessons()
        when (val word = args.firstOrNull()?.lowercase()) {
            null -> (current(lessons) ?: Lessons.next(lessons, known(lessons)))?.let { show(it, lessons) } ?: allLearned()
            "next" -> Lessons.next(lessons, known(lessons), after = current(lessons))?.let { show(it, lessons) } ?: allLearned()
            "list", "ls" -> list(lessons)
            else -> Lessons.named(lessons, word)?.let { show(it, lessons) }
                ?: error("No lesson for '$word'\n'help learn list' shows them", LogContext.of(LogContext.COPY to "help learn list"))
        }
    }

    /** Prints [lesson], and waits for its command from now on ([awaited]). A tap puts the line to try in the prompt. */
    private fun show(lesson: Lessons.Lesson, lessons: List<Lessons.Lesson>) {
        prefs.edit { putString(CURRENT, lesson.command) }
        out(
            StyledText.wrap(StyledText.Style.BOLD, lesson.command) + muted(" · ${lessons.indexOf(lesson) + 1} of ${lessons.size}"),
            LogContext(LogContext.ITEM),
        )
        out(lesson.does)
        info(muted("Try it: ") + key(lesson.example), LogContext.of(LogContext.COMMAND to lesson.example + " "))
    }

    private fun list(lessons: List<Lessons.Lesson>) {
        val known = known(lessons)
        val left = lessons.filter { it !in known }
        if (left.isEmpty()) return allLearned()
        val column = left.maxBy { it.command.length }.command
        for (lesson in left) out(
            lesson.command,
            LogContext.of(
                LogContext.RUN to "help ${LabCommands.LEARN} ${lesson.command}",
                LogContext.DESC to muted(lesson.does),
                LogContext.NAME_COL to column,
            ),
        )
        if (known.isNotEmpty()) info(muted("You know: ") + known.joinToString(", ") { it.command }, LogContext(LogContext.ITEM))
    }

    private fun allLearned() = info("You know every command here\n'help' lists them all", LogContext.of(LogContext.RUN to "help"))

    /** The lesson that waits for [command], a line typed alone with its aliases expanded, or null. */
    fun awaited(command: String): Lessons.Lesson? {
        if (!on) return null
        val now = prefs.getString(CURRENT, null) ?: return null
        return Lessons.ALL.firstOrNull { it.command == now && Lessons.nameOf(command) in it.used }
    }

    /** [lesson]'s command ran and printed no error: it is learned. The next one starts with a tap on its line, or `help learn`. */
    fun learned(lesson: Lessons.Lesson) {
        prefs.edit {
            putStringSet(LEARNED, prefs.getStringSet(LEARNED, emptySet()).orEmpty() + lesson.command)
            remove(CURRENT)
        }
        info(StyledText.color(StyledText.ColorRole.GOOD, "✓") + " ${lesson.command} learned", LogContext(LogContext.ITEM))
        val (what, example) = lesson.also
        info(muted("$what: ") + key(example), LogContext.of(LogContext.COMMAND to "$example "))
        val lessons = lessons()
        val next = Lessons.next(lessons, known(lessons), after = lesson) ?: return allLearned()
        info(muted("Next: ") + key(next.command), LogContext.of(LogContext.RUN to "help ${LabCommands.LEARN}"))
    }

    private fun muted(text: String) = StyledText.color(StyledText.ColorRole.MUTED, text)
    private fun key(text: String) = StyledText.tag(StyledText.ColorRole.TEXT, text)

    companion object {
        /** In [Stores.TIPS]: the command whose lesson was shown and isn't learned yet. */
        const val CURRENT = "learn.current"

        /** In [Stores.TIPS]: the commands learned here. */
        const val LEARNED = "learn.learned"
    }
}
