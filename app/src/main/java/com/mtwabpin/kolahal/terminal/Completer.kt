// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.apps.NamedApp
import com.mtwabpin.kolahal.apps.NamedShortcut
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.apps.ShortcutSearch
import com.mtwabpin.kolahal.commands.Answers
import com.mtwabpin.kolahal.commands.CalcLine
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.CommandSearch
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.commands.SkillText
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.commands.UsageLine
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.feeds.FeedTags
import com.mtwabpin.kolahal.feeds.FeedUrl
import com.mtwabpin.kolahal.notifications.NotifPrefs
import com.mtwabpin.kolahal.pictures.canBePictured
import com.mtwabpin.kolahal.productivity.DayPhrase
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.rules.RuleText
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.commands.ANSWER_MAX
import com.mtwabpin.kolahal.terminal.commands.ActivityCommands
import com.mtwabpin.kolahal.terminal.commands.ActivityItem
import com.mtwabpin.kolahal.terminal.commands.ActivityMatch
import com.mtwabpin.kolahal.terminal.commands.Aliases
import com.mtwabpin.kolahal.terminal.commands.AppCommands
import com.mtwabpin.kolahal.terminal.commands.EditCommands
import com.mtwabpin.kolahal.terminal.commands.FeedCommands
import com.mtwabpin.kolahal.terminal.commands.ProductivityCommands
import com.mtwabpin.kolahal.terminal.commands.ScriptCommands
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import com.mtwabpin.kolahal.terminal.commands.WhenCommands
import com.mtwabpin.kolahal.widgets.WidgetIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import java.time.LocalDate

/**
 * Builds the suggestion strip for the typed text:
 * - for the first word: commands, aliases, apps and the apps' shortcuts;
 * - after it: each command's arguments, the options its usage line lists, and earlier commands
 *   that continue the line.
 *
 * The first row is highlighted when Enter does what it says: an app Enter opens, a command typed in full,
 * or the one value of a fixed list that fits the argument typed ([enterLine]: `gui fe` runs `gui feeds`).
 *
 * With `suggestions.save-line`, one that is no command and no app gets rows to save it: a reminder when it has a time, a
 * todo, a note, or a web search ([SaveLine]).
 *
 * A synonym (`ls`, `cls`, `launch`) completes like the command it stands for, but keeps its own spelling.
 */
class Completer(private val context: Context, private val data: Data) {
    /** The data that suggestions read from the view model. It is read fresh on each keystroke. */
    interface Data {
        /** Earlier commands, newest first. */
        val history: List<String>
        val scripts: List<Script>

        /** Names of enabled `@command` scripts. */
        val commandNames: List<String>

        /** The ones of [commandNames] that draw a full-screen screen (`@uses tty`): the gui style doesn't offer them ([TtyCommands.offeredScripts]). */
        val screenScripts: Set<String> get() = emptySet()

        /** Usage lines of the command scripts that declare one. */
        val scriptUsages: Map<String, String>

        /** The `@desc` of each command script that has one. It is shown beside the name. */
        val scriptDescriptions: Map<String, String> get() = emptyMap()

        /** Scripts that have a status line. */
        val statusNames: Set<String>
        val feeds: List<com.mtwabpin.kolahal.feeds.FeedInfo>
        val todos: List<com.mtwabpin.kolahal.productivity.Todo>
        val notes: List<com.mtwabpin.kolahal.productivity.Note>
        val reminders: List<com.mtwabpin.kolahal.productivity.Reminder>

        /** The sources of the log's lines, newest first ([LogFilter]). */
        val logSources: List<String> get() = emptyList()

        /** Whether [plugin] was installed from Get plugins, so that there is a shared version to compare it with (`plugin diff`). */
        fun isCopy(plugin: String): Boolean = false

        /** The names of the shared scripts, as far as they are known (`script get`). `source/name` for one that another source has first. */
        val sharedNames: List<String> get() = emptyList()

        /** The names of the shared shaders, as far as they are known (`shader get`), as [sharedNames]. */
        val sharedShaders: List<String> get() = emptyList()

        /** The names of the sources added to Get plugins (`script source rm`). */
        val scriptSources: List<String> get() = emptyList()
    }

    private val config = Config.get(context)
    private val appsRepo = AppRepository.get(context)
    private val appPrefs = AppPrefs.get(context)

    /** The most rows of one kind: what the strip shows (`suggestions.max`), but never fewer than 12. */
    private val cap: Int get() = maxOf(12, config[Keys.SUGGESTIONS])

    /**
     * Lists asked from Android (an app's activities or shortcuts, the apps that have shortcuts) can
     * take tens of milliseconds, and so can those read from files and the scripts (a shader's
     * parameters, the values to follow), so they load off the main thread: the suggestions are worked
     * out there, on each key. Until a list arrives, the rows show without it. [loaded] goes up when one
     * arrives, so the suggestions are worked out again.
     */
    private val loads = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loading: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val _loaded = MutableStateFlow(0)
    val loaded: StateFlow<Int> = _loaded.asStateFlow()

    /** Runs [load] off the main thread, once at a time for each [key]. */
    private fun loadSoon(key: String, load: () -> Unit) {
        if (!loading.add(key)) return
        loads.launch {
            try {
                runCatching { load() }
            } finally {
                loading.remove(key)
                _loaded.update { it + 1 }
            }
        }
    }

    /** Finds the notes for [foundRows]. On the threads for work, not for waiting: it only reads texts. */
    private val noteSearch = NoteSearch(loads + Dispatchers.Default) { _loaded.update { it + 1 } }

    /** How many numbers each contact name has. Computed once per contact list, not on every keystroke. */
    private var countedContacts: List<Any>? = null
    private var namesCounted: Map<String, Int> = emptyMap()

    private fun numbersPerName(all: List<com.mtwabpin.kolahal.contacts.Contact>): Map<String, Int> {
        if (countedContacts !== all) {
            namesCounted = all.groupingBy { it.name.lowercase() }.eachCount()
            countedContacts = all
        }
        return namesCounted
    }

    /** What the first word can complete to, as [firstWords] made it last, and what it was made from. */
    private class FirstWords(
        val off: String,
        val tty: Boolean,
        val offered: Set<String>,
        val commandNames: List<String>,
        val screenScripts: Set<String>,
        val aliases: Map<String, String>,
        val names: List<String>
    ) {
        val set: Set<String> = names.toHashSet()
    }

    @Volatile
    private var firstWords: FirstWords? = null

    /**
     * The names a first word completes to: built-in commands not turned off, command scripts and
     * aliases, each once, as the home style offers them ([TtyCommands]). Made again only when one of
     * those or the style changes, not on each key.
     */
    private fun firstWords(): FirstWords {
        // Both values: `commands.on` turns on a command that is off until turned on (`t`).
        val off = config[Keys.COMMANDS_OFF] + "\n" + config[Keys.COMMANDS_ON]
        val tty = tty()
        val commandNames = data.commandNames
        val screenScripts = data.screenScripts
        // Another set while a Lab feature with a command of its own is on.
        val offered = TtyCommands.offeredNames(tty)
        val aliases = appPrefs.aliases()
        firstWords?.let {
            if (it.off == off && it.tty == tty && it.offered === offered && it.commandNames === commandNames &&
                it.screenScripts === screenScripts && it.aliases === aliases
            ) return it
        }
        val names = (offered - TtyCommands.off(CommandsOff.off(config), tty) +
                TtyCommands.offeredScripts(commandNames, screenScripts, tty) + aliases.keys).distinct()
        return FirstWords(off, tty, offered, commandNames, screenScripts, aliases, names).also { firstWords = it }
    }

    /** Whether home is in the tty style now ([HomeStyles.ttyNow]): it decides which commands are offered ([TtyCommands]). */
    private fun tty(): Boolean = HomeStyles.ttyNow(config)

    /** A command script the style doesn't offer: one that draws a screen, in the gui style. Typed in full, it still runs. */
    private fun unofferedScript(name: String, tty: Boolean): Boolean = !tty && name in data.screenScripts

    /** Each command's place in `history` (newest first), as [recentRanks] made it last. */
    @Volatile
    private var recent: Pair<List<String>, Map<String, Int>>? = null

    /**
     * This suggestion for the last command of a `&&` line, with [before] (the commands before it) in
     * front. An app becomes a completion, so a tap puts the command that opens it in the line rather than open it.
     */
    private fun Suggestion.after(before: String): Suggestion.Completion = when (this) {
        is Suggestion.App -> Suggestion.Completion(tagged(app), before + line, app = app, enter = enter)
        // The commands before it haven't run yet: the line waits for Enter.
        is Suggestion.Completion -> copy(replacement = before + replacement, runs = false)
    }

    /**
     * Whether a line that starts with [head] ([cmd]: the command it stands for) is no command's, so Enter
     * takes the whole line as an app's name (CommandProcessor's fallback): no built-in one, on or off, no
     * alias and no command script.
     */
    private fun isFree(head: String, cmd: String, tty: Boolean): Boolean {
        val names = firstWords().set
        return head.isNotEmpty() && head !in names && cmd !in names && !TtyCommands.isCommand(head, tty) &&
                head !in TtyCommands.hidden(tty) && data.scripts.none { it.name.equals(head, ignoreCase = true) && ScriptMeta.isCommand(it.code) }
    }

    /**
     * Whether Enter opens the first app of [ranked] for [text], as the prompt's fallback does: on its whole
     * name, on the only match, or with launch.top on a prefix match.
     */
    private fun enterOpens(text: String, ranked: List<Pair<AppEntry, Int>>): Boolean {
        val top = ranked.firstOrNull() ?: return false
        return top.first.label.equals(text, ignoreCase = true) || (ranked.size == 1 && config[Keys.AUTO_LAUNCH]) ||
                (config[Keys.LAUNCH_TOP] && top.second <= 2)
    }

    /**
     * The rows of a line of several words that is no command's ([isFree]): the apps it names (`google ma`)
     * and the apps' shortcuts (`camera se`), or else what it can be saved as, and then earlier lines ([SuggestionOrder]).
     */
    private fun freeRows(text: String): List<Suggestion> {
        val typed = text.trim()
        val ranked = appsRepo.searchRanked(typed).take(cap)
        val apps = openRows(ranked.map { it.first })
        val shortcuts = shortcutRows(typed, enter = apps.isEmpty())
        val found = foundRows(typed)
        val opens = apps.isNotEmpty() && enterOpens(typed, ranked)
        return SuggestionOrder.words(
            apps = if (opens) listOf(apps.first().copy(enter = true)) + apps.drop(1) else apps,
            shortcuts = shortcuts,
            found = found,
            earlier = historySuggestions(text).filter { it.replacement.trim() != typed },
        ) { saveRows(typed) }
    }

    /**
     * Every app's shortcuts as last read, for the list of [apps] and at the [changes] of theirs they were read at
     * ([AppRepository.shortcutChanges]). [allowed]: Kolahal was the home app then.
     */
    private class ShortcutsRead(
        val apps: List<AppEntry>,
        val changes: Int,
        val allowed: Boolean,
        val at: Long,
        val list: List<NamedShortcut<AppEntry>>,
    )

    @Volatile
    private var shortcutsRead: ShortcutsRead? = null

    /**
     * Every app's shortcuts, from memory. They are read off the main thread at the first letter typed, and again
     * at the next one after Android said they changed or the apps did. Whether Kolahal may still read them is
     * asked at most every 30 seconds while you type: Android doesn't say when the home app changes.
     */
    private fun namedShortcuts(): List<NamedShortcut<AppEntry>> {
        val apps = appsRepo.apps.value
        val known = shortcutsRead
        if (known == null || known.apps !== apps || known.changes != appsRepo.shortcutChanges ||
            System.currentTimeMillis() - known.at >= 30_000
        ) loadSoon("named-shortcuts", ::readShortcuts)
        // Read for another list of apps, they may hold those of a private space that locked since.
        return known?.takeIf { it.apps === apps }?.list.orEmpty()
    }

    private fun readShortcuts() {
        val apps = appsRepo.apps.value
        val changes = appsRepo.shortcutChanges
        val allowed = appsRepo.mayReadShortcuts()
        val last = shortcutsRead?.takeIf { it.apps === apps && it.changes == changes && it.allowed == allowed }
        shortcutsRead = ShortcutsRead(
            apps, changes, allowed, System.currentTimeMillis(), last?.list ?: appsRepo.readShortcuts(apps),
        )
    }

    /**
     * The app shortcuts that [typed] names, at most [SHORTCUT_ROWS] ([ShortcutSearch]); a tap starts one. With
     * [enter], nothing else matches, and Enter starts the first as it opens an app: the only match, or with
     * launch.top the best one. None with `open` turned off, the command that starts them.
     */
    private fun shortcutRows(typed: String, enter: Boolean): List<Suggestion.Completion> {
        // Asked at the first letter too, so they are there at the second.
        val all = namedShortcuts()
        if (all.isEmpty() || typed.length < ShortcutSearch.SHORTEST || CommandsOff.isOff("open", CommandsOff.off(config))) return emptyList()
        val now = System.currentTimeMillis()
        val rows = ShortcutSearch.find(all, Fuzzy.fold(typed)) { appPrefs.frecency(it.key, now) }.asSequence()
            .mapNotNull { s ->
                val line = shortcutLine(s.app, s.label) ?: return@mapNotNull null
                Suggestion.Completion("${s.app.label} › ${s.label}${tagOf(s.app)}", line, app = s.app, runs = true)
            }
            .take(SHORTCUT_ROWS).toList()
        val takes = enter && (config[Keys.LAUNCH_TOP] || (rows.size == 1 && config[Keys.AUTO_LAUNCH]))
        return if (takes) rows.mapIndexed { i, row -> if (i == 0) row.copy(enter = true) else row } else rows
    }

    /**
     * The line that starts [app]'s shortcut [label]: `open Browser:New tab`. An app that shares its name with
     * another is named by its package. Null for a label that a line can't hold as it is (`&&`, a word like `-w`).
     */
    private fun shortcutLine(app: AppEntry, label: String): String? {
        val shared = appsRepo.apps.value.any { it.lower == app.lower && it.pkg != app.pkg }
        val name = if (shared || ':' in app.label) app.pkg else AppCommands.nameOf(app.label, app.pkg)
        return if (shortcutReads(name, label)) "open $name:$label" + flagFor(app) else null
    }

    /**
     * What [typed], which is no command and no app, can be saved as or searched for ([SaveLine]). Asked
     * only when nothing else matches. A tap runs a row; Enter runs the first one when it is a
     * reminder at a clock time or after a span ([SaveLine.takesEnter]).
     * None while the apps aren't read yet: it may be an app's name.
     */
    private fun saveRows(typed: String): List<Suggestion.Completion> {
        val offers = saveOffers(typed)
        if (offers.isEmpty()) return emptyList()
        val enter = savedByEnter(typed, offers)
        // A chip has only its label, so a reminder's says when it goes off too.
        val chips = config[Keys.SUGGESTIONS_STYLE] == "chips"
        return offers.map { offer ->
            Suggestion.Completion(
                offer.kind.label + offer.due?.takeIf { chips }?.let { ", $it" }.orEmpty(),
                offer.line,
                icon = when (offer.kind) {
                    SaveLine.Kind.REMIND -> R.drawable.ic_alarm
                    SaveLine.Kind.TODO -> R.drawable.ic_check
                    SaveLine.Kind.NOTE -> R.drawable.ic_edit
                    SaveLine.Kind.SEARCH -> R.drawable.ic_search
                },
                help = offer.says,
                enter = offer == enter,
                ownFrom = offer.kind.label.length,
                runs = true,
            )
        }
    }

    /**
     * What you saved: the open todos, notes and contacts that hold [typed], one word
     * or a line that is no command's ([SavedSearch]). A tap on a todo opens its page, and on a note lists the notes with the word. A contact
     * puts `call` in the prompt: nothing is dialed by a tap on a row that only a name led to. A kind whose command is turned
     * off has no rows, and neither have contacts without access. The notes' row comes when they
     * have been searched ([NoteSearch]), and [loaded] goes up.
     */
    private fun foundRows(typed: String): List<Suggestion.Completion> {
        if (!SavedSearch.looksFor(typed)) return emptyList()
        val off = TtyCommands.off(CommandsOff.off(config), tty())
        val rows = ArrayList<Suggestion.Completion>()
        if ("gui" !in off && "todo" !in off) SavedSearch.todos(data.todos, typed).mapTo(rows) {
            Suggestion.Completion(it.text, "gui todo #${it.id}", icon = R.drawable.ic_check, help = "todo", ownFrom = 0, runs = true)
        }
        // One row for all the notes: the line it runs lists them.
        val notes = if ("notes" !in off && CommandParsing.readsBack("notes", "grep $typed")) noteSearch.with(typed, data.notes) else emptyList()
        if (notes.isNotEmpty()) {
            rows += Suggestion.Completion(
                SavedSearch.lineWith(notes.first().text, typed),
                "notes grep $typed",
                icon = R.drawable.ic_edit,
                help = if (notes.size == 1) "note" else "${notes.size} notes",
                ownFrom = 0,
                runs = true,
            )
        }
        if ("call" !in off) foundContacts(typed).mapTo(rows) { (label, target) ->
            Suggestion.Completion(label, "call $target", icon = R.drawable.ic_person, help = "contact", ownFrom = 0)
        }
        return rows.distinctBy { it.key }
    }

    /** The contacts [typed] finds, each with the label of its row and what `call` takes, as [contactSuggestions] has them. */
    private fun foundContacts(typed: String): List<Pair<String, String>> {
        val repo = com.mtwabpin.kolahal.contacts.ContactsRepository.get(context)
        if (!repo.picker && !repo.hasPermission()) return emptyList()
        val all = repo.contacts.value
        if (all.isEmpty() && !contactsLoadRequested) {
            contactsLoadRequested = true
            repo.refresh()
        }
        val numbers = numbersPerName(all)
        return repo.search(typed, SavedSearch.EACH).mapNotNull { c ->
            val shared = (numbers[c.name.lowercase()] ?: 1) > 1
            contactTarget("call", c.name, c.number, shared)
                ?.let { (if (shared) "${c.name} · ${c.label} ${c.number}" else c.name) to it }
        }
    }

    private fun saveOffers(typed: String): List<SaveLine.Offer> {
        if (!config[Keys.SUGGESTIONS_SAVE_LINE] || appsRepo.apps.value.isEmpty()) return emptyList()
        val now = SaveLine.Moment(System.currentTimeMillis(), java.time.ZoneId.systemDefault(), config[Keys.CLOCK_24H])
        return SaveLine.offers(typed, TtyCommands.off(CommandsOff.off(config), tty()), now)
    }

    /** The one of [offers] that Enter runs for [typed], or null ([SaveLine.takesEnter]). */
    private fun savedByEnter(typed: String, offers: List<SaveLine.Offer>): SaveLine.Offer? =
        offers.firstOrNull()?.takeIf { first ->
            SaveLine.takesEnter(first, typed.substringBefore(' ').lowercase(), firstWords().names) {
                it in appPrefs.aliases() || it in data.commandNames
            }
        }

    /**
     * What Enter runs for a line that is no command's ([isFree]) when no app matches: the shortcut it names,
     * or the reminder it reads as. Null with no suggestions shown (`suggestions.max 0`): nothing would say what Enter does.
     * Null too for one that is answered above the prompt, such as `9:30 + 1h45m`: Enter runs it as typed, which logs the answer.
     */
    private fun freeLine(typed: String): String? {
        if (config[Keys.SUGGESTIONS] == 0 || appsRepo.searchRanked(typed).isNotEmpty()) return null
        if (answerRow(typed, TtyCommands.off(CommandsOff.off(config), tty())) != null) return null
        val shortcuts = shortcutRows(typed, enter = true)
        if (shortcuts.isNotEmpty()) return shortcuts.first().takeIf { it.enter }?.replacement
        return savedByEnter(typed, saveOffers(typed))?.line
    }

    /** Where each command was last used: 0 for the newest. Made again only when the history changes. */
    private fun recentRanks(history: List<String>): Map<String, Int> {
        recent?.let { (from, ranks) -> if (from === history) return ranks }
        val ranks =
            history.asSequence().map { InstantRun.canonical(it.substringBefore(' ')) }.distinct()
                .withIndex().associate { (i, name) -> name to i }
        recent = history to ranks
        return ranks
    }

    fun suggestions(text: String): List<Suggestion> {
        // After `&&` comes a new command: its suggestions are those of a fresh line, the commands before it kept in front.
        Chains.lastStart(text)?.let { at ->
            val before = text.substring(0, at).trimEnd() + " "
            return suggestions(text.substring(at).trimStart()).map { it.after(before) }.distinctBy { it.key }
        }
        // After a rule's colon too: `when headset: op`.
        ruleCommand(text)?.let { at ->
            val before = text.substring(0, at) + " "
            return suggestions(text.substring(at).trimStart()).map { it.after(before) }.distinctBy { it.key }
        }
        // After a pipe: the filters, and what takes the output on.
        Pipes.offers(text)?.let { (before, names) ->
            return names.map { (name, help) -> Suggestion.Completion(name, before + name + if (name in Pipes.TAKERS) "" else " ", help = help) }
        }
        if (text.isBlank()) {
            return if (config[Keys.SUGGEST_IDLE]) openRows(appsRepo.top(config[Keys.SUGGESTIONS])) else emptyList()
        }
        if (text.trimStart().startsWith("=")) return calcSuggestions(text)
        val parts = typedWords(text)
        val head = parts.first().lowercase()
        // The command that a synonym stands for. It decides the completions. [head] is what goes back into the prompt.
        val cmd = InstantRun.canonical(head)
        val scriptList = data.scripts
        // Commands turned off (commands.off) aren't offered: their names are plain words, for apps.
        val tty = tty()
        val off = TtyCommands.off(CommandsOff.off(config), tty)
        answerRow(text, off)?.let { return (listOf(it) + historySuggestions(text)).distinctBy { row -> row.key } }
        if (parts.size == 1) {
            val first = firstWords()
            val names = first.set
            // Commands used lately come first, then the rest in their usual order.
            val recent = recentRanks(data.history)
            val cmds = first.names
                .filter { it.startsWith(head) && it != head }
                .sortedBy { recent[InstantRun.canonical(it)] ?: Int.MAX_VALUE }
                .map {
                    Suggestion.Completion(
                        it,
                        "$it ",
                        icon = if (it in data.commandNames) R.drawable.ic_extension else null,
                        help = helpFor(it)
                    )
                }
            val ranked = appsRepo.searchRanked(head).take(cap)
            // Enter may launch an app, as the prompt's fallback does: on its whole name, on the only
            // match, or with launch.top on a prefix match. Then that app is the first, highlighted row,
            // so Enter, TAB and the highlight agree. A command offered to nobody (`skill.md`, and in the
            // gui style `tty` and the screen scripts) runs on Enter, so then no app is that row.
            val enterLaunches =
                head !in names && head !in TtyCommands.hidden(tty) && !unofferedScript(head, tty) &&
                        (head !in CommandCatalog.SYNONYMS || cmd in off) && enterOpens(head, ranked)
            // `open` typed in full: the most used apps too, without a space first.
            val apps = openRows(ranked.map { it.first } + if (cmd == "open" && cmd in names) unnamedApps() else emptyList()).distinctBy { it.key }
            // The text is already a whole command name. Enter runs it, so it is the first row. Then come
            // its options, then longer commands (`feed` offers `feed add` before `feeds`). TAB adds the space.
            val whole = if (cmd in names) {
                listOf(
                    Suggestion.Completion(
                        head,
                        "$head ",
                        icon = if (head in data.commandNames) R.drawable.ic_extension else null,
                        help = helpFor(head)
                            ?: CommandCatalog.COMMANDS.firstOrNull { it.name == cmd && TtyCommands.isCommand(cmd, tty) }?.help,
                        enter = true
                    )
                )
            } else emptyList()
            val options = if (cmd in names) usageOptions(
                cmd,
                listOf(head, "")
            ).map { it.copy(label = "$head ${it.label}") } else emptyList()
            // Not a command name: after the apps, show commands and settings whose description matches it.
            val about = if (cmd !in names) described(
                head,
                shown = cmds.take(3).mapTo(HashSet()) { it.label } + off) else emptyList()
            // Below the apps, their shortcuts. Enter starts one only when no app and no command matches.
            val free = isFree(head, cmd, tty)
            val shortcuts = shortcutRows(head, enter = apps.isEmpty() && cmds.isEmpty() && free)
            // Then what is saved with the word in it, a command's name too: `call` runs on Enter, and "call the bank" is a todo.
            val found = foundRows(text.trim())
            return SuggestionOrder.word(
                whole, options, cmds,
                apps = if (enterLaunches) listOf(apps.first().copy(enter = true)) + apps.drop(1) else apps,
                launches = enterLaunches,
                shortcuts = shortcuts,
                found = found,
                about = about,
            ) { if (free) saveRows(text.trim()) else emptyList() }
        }
        // `skill.md` typed in full offers its words (`shaders`, `widgets`), though nothing offers its name.
        if (cmd == SkillText.NAME && parts.size == 2) return withEnterRow(usageOptions(cmd, parts), argumentLine(cmd, parts))
        if (isFree(head, cmd, tty)) return freeRows(text)
        // Commands that this build leaves out (Play build: the call log, `update`) and
        // those offered to nobody (`skill.md`; in the gui style `tty` and the screen scripts) get no suggestions.
        if (unoffered(cmd, tty, off)) return emptyList()
        val specific = argSuggestions(cmd, head, parts, scriptList)
        // Commands without their own completer still get the options that their usage line lists.
        val options = if (specific.isEmpty()) usageOptions(cmd, parts) else emptyList()
        val typed = text.trim()
        // Leave out an earlier line when a specific row already stands for it (`open maps` beside the Maps app).
        val covered = specific.flatMapTo(HashSet()) { s ->
            when (s) {
                is Suggestion.Completion -> listOf(s.replacement)
                is Suggestion.App -> listOf("$head ${s.app.label}", s.line)
            }.map { it.trim().lowercase() }
        }
        val earlier = (if (cmd in APP_STATE) emptyList() else historySuggestions(text)).filterNot { it.replacement.trim().lowercase() in covered }
        // Before an app is named, the list has every app: the earlier lines (`open maps:home`) come after the first few.
        val near = if (cmd == "open" && parts.drop(1).all { it.isBlank() }) NEAR_APPS else specific.size
        val rows = (specific.take(near) + options + earlier + specific.drop(near))
            .filter { it !is Suggestion.Completion || it.replacement.trim() != typed }
            .distinctBy { it.key }
        // Usually Enter runs the line as typed, and no row matches that (`torch ` toggles, it isn't `torch on`).
        // Two kinds of line have a row that Enter acts on, the first and highlighted one, so Enter, TAB and
        // the highlight agree:
        // - an argument from a fixed list that only one value fits (`gui fe`): Enter runs that row's line,
        //   `gui feeds` ([enterLine]);
        // - `open ma`, `info ma`, … act on the best match for the name themselves: that app's row.
        argumentLine(cmd, parts)?.let { return withEnterRow(rows, it) }
        val arg = parts.drop(1).joinToString(" ").trim()
        val best =
            if (cmd in PICK_BEST_APP && arg.isNotEmpty() && FLAGS.find(" $arg") == null && !(cmd == "open" && ':' in arg)) {
                bestApp(cmd, arg)
            } else null
        val first = rows.firstOrNull() ?: return rows
        val picksBest = best != null && when (first) {
            is Suggestion.App -> first.app == best
            is Suggestion.Completion -> first.app == best
        }
        if (!picksBest) return rows
        return listOf(
            if (first is Suggestion.App) first.copy(enter = true) else (first as Suggestion.Completion).copy(
                enter = true
            )
        ) + rows.drop(1)
    }

    /**
     * What the prompt's Enter runs for [text] instead of the line as typed, or null when it runs as typed.
     *
     * The last word of the line is an argument chosen from a fixed list, it isn't a whole value yet, and only
     * one value starts with it ([BestArgument]): `gui fe` gives `gui feeds`, `theme ro` gives
     * `theme rose-pine`. The suggestions show that line as their first row, highlighted ([suggestions]),
     * and TAB puts it in the prompt.
     *
     * A line that is no command and no app, but has a clock time in it, runs as a reminder: `dentist mon 10:30`
     * gives `remind dentist mon 10:30`, its highlighted row too ([SaveLine]). One that names an app's shortcut
     * starts it: `new t` gives `open Browser:New tab` ([ShortcutSearch]).
     *
     * It is worked out from [text] alone, not from the rows on screen, so an Enter faster than the
     * suggestions gives the same line. Only the prompt's Enter asks ([PromptActions.submit]), at the moment
     * it is pressed: a line from a script, a widget, an alias, a tap in the log or ↑ runs as given.
     *
     * Any thread, and quick enough for the main thread: it reads only lists in memory. What it reads from a
     * script's code (whether it has a screen, a status line, its options) is worked out once for each list
     * of scripts and shared with the suggestions, which usually have it ready ([pins], [wordsOf]).
     */
    fun enterLine(text: String): String? {
        // After `&&`, the last command is the one being typed, as for the suggestions.
        Chains.lastStart(text)?.let { at ->
            val before = text.substring(0, at).trimEnd() + " "
            return enterLine(text.substring(at).trimStart())?.let { before + it }
        }
        ruleCommand(text)?.let { at -> return enterLine(text.substring(at).trimStart())?.let { text.substring(0, at) + " " + it } }
        if (text.isBlank() || text.trimStart().startsWith("=")) return null
        val parts = typedWords(text)
        val head = parts.first().lowercase()
        val cmd = InstantRun.canonical(head)
        // One word that starts a command's name runs as typed: that command is the first row.
        if (parts.size < 2) return if (isFree(head, cmd, tty()) && firstWords().names.none { it.startsWith(head) }) freeLine(head) else null
        if (isFree(head, cmd, tty())) return freeLine(text.trim())
        if (cmd != SkillText.NAME) {
            val tty = tty()
            if (unoffered(cmd, tty, TtyCommands.off(CommandsOff.off(config), tty))) return null
        } else if (parts.size != 2) return null
        return argumentLine(cmd, parts)
    }

    /** Where the command of a rule starts in [text] ([RuleText.commandStart]), while `when` is offered. */
    private fun ruleCommand(text: String): Int? =
        RuleText.commandStart(text)?.takeIf { tty().let { tty -> !unoffered(RuleText.WHEN, tty, TtyCommands.off(CommandsOff.off(config), tty)) } }

    /**
     * The ghost text after [text] in the prompt ([Ghost.of]). [rows]: its suggestions; [usages]: the usage lines of the
     * commands offered now. As quick as [enterLine]: the history and the suggestions are in memory.
     */
    fun ghost(text: String, usages: Map<String, String>, rows: () -> List<Suggestion>): Ghost? = Ghost.of(
        text, data.history, ::knows, rows,
        // `hide ` with no app named yet: the first app of the list is no more than a guess, so a swipe doesn't hide it.
        waits = { InstantRun.waitsForEnter(it, appPrefs.aliases()) || noAppYet(text) },
        // `when headset:` has no command yet.
        unfinished = { NEEDS_NUMBER.matches(it) || it.endsWith(':') && RuleText.commandOf(it) == "" || InstantRun.unfinished(it, usages) },
    )

    /** Whether [text] is a command that changes an app's state, with no app after it. */
    private fun noAppYet(text: String): Boolean {
        val words = text.trim().split(' ')
        return words.size == 1 && InstantRun.canonical(words[0].lowercase()).let { it in APP_STATE || it == "mute" }
    }

    /** Whether an earlier [line] still means something: its first word is a command, an alias or a plugin's, or it is an app's name. */
    private fun knows(line: String): Boolean {
        val head = line.substringBefore(' ').lowercase()
        val names = firstWords().set
        return head in names || InstantRun.canonical(head) in names || appsRepo.searchRanked(line).firstOrNull()?.second == 0
    }

    /** The words of [text], split at each space. A subcommand is in lowercase, as it is when the line runs ([CommandParsing.words]). */
    private fun typedWords(text: String): List<String> {
        val parts = text.trimStart().split(' ')
        if (parts.size < 2 || !CommandParsing.takesOwnWord(parts.first())) return parts
        return parts.mapIndexed { i, word -> if (i == 1) word.lowercase() else word }
    }

    /**
     * Commands that this build leaves out (Play build: the call log, `update`), those offered to nobody
     * (`skill.md`; in the gui style `tty` and the screen scripts) and those turned off ([off]).
     */
    private fun unoffered(cmd: String, tty: Boolean, off: Set<String>): Boolean =
        cmd in CommandCatalog.UNAVAILABLE || cmd in TtyCommands.hidden(tty) || cmd in off || unofferedScript(cmd, tty)

    /**
     * [rows] with the row of [line] first and marked as Enter's, when there is a line: Enter runs it
     * ([enterLine]). A row that isn't among them is made, so the highlight always shows what Enter runs.
     */
    private fun withEnterRow(rows: List<Suggestion>, line: String?): List<Suggestion> {
        if (line == null) return rows
        val at = rows.indexOfFirst { it is Suggestion.Completion && it.replacement.trim().equals(line, ignoreCase = true) }
        val row = (rows.getOrNull(at) as? Suggestion.Completion)?.copy(enter = true)
            ?: Suggestion.Completion(line.substringAfterLast(' '), line, enter = true)
        return listOf(row) + rows.filterIndexed { i, _ -> i != at }
    }

    /**
     * The line with its last word made the one value of a fixed list it starts ([enterLine]), or null. A
     * script whose code can't be read gives null: the line runs as typed, and the rows are as before.
     */
    private fun argumentLine(cmd: String, parts: List<String>): String? = runCatching {
        val list = choiceAt(cmd, parts, data.scripts) ?: return@runCatching null
        val value = BestArgument.of(parts.last(), list.values, list.isWhole, list.offered, list.starts, list.numbersStart)
            ?: return@runCatching null
        (parts.dropLast(1) + value).joinToString(" ")
    }.getOrNull()

    /**
     * A fixed list an argument is chosen from ([BestArgument.of]): [values], every spelling the command
     * takes there, so all of them count when only one may fit; [offered], those Enter may pick, the ones the
     * suggestions show; [isWhole], what else is taken as it is (an old setting's name, a file's name);
     * [numbersStart], a number typed starts a value rather than being one (`gui 2` for `2fa`).
     */
    private class FixedList(
        val values: Collection<String>,
        val offered: Collection<String> = values,
        val isWhole: (String) -> Boolean = { false },
        val starts: (String, String) -> Boolean = BestArgument.PREFIX,
        val numbersStart: Boolean = false,
    )

    /**
     * A [FixedList] of [values], which Enter may pick, with [also] (other spellings the command takes:
     * `list` for `ls`) and [except] (words Enter never picks: `clear`) counted too. `feed re` picks nothing:
     * `read`, but also `refresh` and `remove`.
     */
    private fun choice(values: Collection<String>, also: Collection<String> = emptyList(), except: Set<String> = emptySet()) =
        FixedList(values + also, offered = values - except)

    /** The words of [cmd]'s usage line at the last word's place, as [choice] takes them, with [also] and [except]. */
    private fun usageChoice(cmd: String, parts: List<String>, also: Collection<String> = emptyList(), except: Set<String> = emptySet()): FixedList? =
        usageChoices(cmd, parts.size - 2).takeIf { it.isNotEmpty() }?.let { choice(it, also, except) }

    /**
     * The fixed list the last word of [parts] is chosen from, for Enter ([enterLine]); null where the word is
     * free, or where a wrong guess would cost something. Each of [argSuggestions]'s branches and the
     * usage-line options ([usageOptions]), with the place of the word (1: the first after the command).
     * Every spelling a command takes at a place counts when only one value may fit, also those Enter never
     * picks: `feed re` picks nothing (`read`, `refresh`, `remove`), nor `script li` (`list`, `lib`).
     *
     * Fixed lists:
     * - `gui` 1, `tty` 1: the screens; `theme` 1; `font` 1 (the fonts, `import`, `sans`), `font sans` 2;
     * - `help` 1: the commands, command scripts and aliases (`help` takes nothing else);
     * - `config` 1 (`ls|set|get|reset` and the keys), `config set|get` 2 (the keys), and the value of a key that is
     *   on/off or one of a few choices;
     * - `script` 1 (the subcommands but `allow`, `export`, `import`); 2, the script names, for every
     *   subcommand that takes one but `allow`; `script source` 2 (`add|rm`);
     *   `script every <name>` 3, `script notify|widget|page <name>` 3, `script set <name>` 3 (its options) and 4 (an
     *   option's choices), `script secret <name>` 3, `script deny <name>` 3…;
     * - `shader` 1 (the subcommands but `reset`, and the shaders), 2 after `use`, `set`, `follow`, `words`,
     *   `check`, `edit`;
     * - `wallpaper` 1 (and Lab's `picture`); `allow` 1 (the accesses, by any part of the word, as offered);
     * - `feed` 1, `feed notify|history <id>` 3, `feed every <id>` 3; `notifs` 1, `notifs log` 2; `log` 1; `notes` 1;
     *   `crashes` 1; `data` 1; `unlocks` 1 (words; days are numbers);
     * - the usage-line words of commands that take only those there: `apps`, `api`, `backup`, `private`,
     *   `work`, `restart`, `scramble`, `setup`, `skill.md`, `widget`, and the device controls (`media`,
     *   `torch`, `rotate`, `dnd` but `none`, `ring`, `volume`, `brightness`; a number is a value of its own).
     *
     * Left out:
     * - free text or open values: `todo`, `note`, `remind`, `timer`, `alarm`, `agenda`, `echo`, `search`,
     *   `yt`, `wiki`, `maps`, `play`, `url`, `rss`, `lua`, `js`, `=`, `alias`, `when`, `edit` (paths), `date` (places),
     *   `cal` (months and years), `feed add <url>`, `feed <sub> <id>` (numbers, or words of a title),
     *   `log only` (any script, feed or app), `widget page`, `notifs mute|unmute` (apps);
     * - apps: `open`, `info`, `uninstall`, `hide`, `unhide`, `rename`, `pin`, `unpin`, `shortcuts`, `activity`,
     *   `usage` (`usage <app>`); `open`, `info`, … pick the best app themselves;
     * - contacts: `call`, `sms`, `contacts`: a number or a name not in the list must still work;
     * - numbers: `usage`, `unlocks`, `installs`, `calls`, `agenda`, `screen-timeout` (all its values start
     *   with a digit);
     * - lists read later, off the main thread, so Enter would depend on timing: `shader play`, a shader's
     *   parameters and values, `wallpaper shader|picture`;
     * - lists that can be stale: `script get`, `shader get` (the shared scripts and shaders);
     * - new names: `script new`, `script mv <name> <new>`;
     * - a guess that deletes, resets or overwrites: `clear`, `unalias`, `config reset`, `status` (`status clear`
     *   clears every script's line), `script rm`, `script source rm`, `shader rm`, `shader reset`,
     *   `shader save` (it can write over a file), `notifs clear`, `crashes clear`;
     * - heavy actions: `script allow` (it grants access), `script export|import`, `update`, `dnd none`;
     * - `gesture.*` settings (a word or any command), number and text settings;
     * - command scripts' own arguments: a script decides what it takes.
     */
    private fun choiceAt(cmd: String, parts: List<String>, scripts: List<Script>): FixedList? {
        val place = parts.size - 1
        val sub = parts.getOrNull(1)?.lowercase()
        val tty = tty()
        return when (cmd) {
            // `gui 2` is the start of `2fa`: the screens take no number.
            "gui" -> if (place == 1) {
                val offered = GuiScreens.offered(TtyCommands.off(CommandsOff.off(config), tty))
                FixedList(offered.flatMap { it.names } + pagePlugins(scripts, offered), numbersStart = true)
            } else null
            "tty" -> if (place == 1) FixedList(com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens.names) else null
            "theme" -> if (place == 1) FixedList(Keys.THEME.choices) else null
            "font" -> when {
                place == 1 -> choice(FontFiles.names + "import" + "sans", also = listOf("ls", "list"))
                place == 2 && sub == "sans" -> FixedList(Keys.FONT_SANS.choices)
                else -> null
            }

            "help" -> if (place == 1) firstWords().names.let { names ->
                choice(
                    names,
                    also = CommandCatalog.COMMAND_NAMES + CommandCatalog.SYNONYMS.keys + CommandCatalog.HIDDEN + Lessons.WORD,
                )
            } else null

            "config" -> configChoice(parts)
            "plugin" -> scriptChoice(parts, scripts)
            "shader" -> shaderChoice(parts.map { it.lowercase() })
            "wallpaper" -> if (place == 1) {
                val lab = LabCommands.words(cmd, Lab.features(config))
                FixedList(usageChoices(cmd, 0) + lab)
            } else null

            // `allow notif` offers send-notifications and read-notifications: any part of the word counts.
            "allow" -> if (place == 1) com.mtwabpin.kolahal.commands.Accesses.let { a ->
                val accesses = a.typed(com.mtwabpin.kolahal.shader.ShaderPhone.lowRam(context))
                FixedList(
                    accesses.map { it.word },
                    isWhole = { a.find(it) != null },
                    starts = { word, typed -> a.matching(typed, accesses.filter { it.word == word }).isNotEmpty() },
                )
            } else null

            "feed" -> when {
                place == 1 -> usageChoice(cmd, parts, also = CommandParsing.LIST + CommandParsing.REMOVE + "refresh")
                place == 3 && (sub == "notify" || sub == "history") -> FixedList(listOf("on", "off"))
                place == 3 && sub == "every" -> FixedList(INTERVALS - "off")
                else -> null
            }

            "notifs" -> when {
                place == 1 -> usageChoice(cmd, parts, except = setOf("clear"))
                place == 2 && sub == "log" -> FixedList(listOf("on", "off"))
                else -> null
            }

            "notes" -> if (place == 1) choice(
                ProductivityCommands.NOTES_SUBCOMMANDS,
                also = listOf("ls", "list", "find", "search", "remove", "delete", "add")
            ) else null

            "crashes" -> if (place == 1) usageChoice(cmd, parts, also = CommandParsing.LIST, except = setOf("clear")) else null
            "data" -> if (place == 1) FixedList(DATA_WORDS) else null
            "unlocks" -> if (place == 1) FixedList(listOf("yesterday", "week", "month")) else null
            "log" -> if (place == 1) usageChoice(cmd, parts) else null
            "backup" -> if (place == 1) usageChoice(cmd, parts, also = listOf("auto", "folder")) else null
            "restart" -> if (place == 1) usageChoice(cmd, parts, also = listOf("launcher", "plugin", "scripts", "script")) else null
            "widget" -> if (place == 1) usageChoice(cmd, parts, also = listOf("list")) else null
            "dnd" -> if (place == 1) usageChoice(cmd, parts, also = CONTROL_SPELLINGS[cmd].orEmpty(), except = setOf("none")) else null
            in USAGE_WORDS_ONLY -> if (place == 1) usageChoice(cmd, parts, also = CONTROL_SPELLINGS[cmd].orEmpty()) else null
            else -> null
        }
    }

    /** The names of the plugins whose page `gui` opens ([GuiScreens.pagePlugins]). */
    private fun pagePlugins(scripts: List<Script>, offered: List<GuiScreens.Entry>): List<String> =
        GuiScreens.pagePlugins(scripts, offered).map { it.name }

    /** `config …`: the subcommands and keys, then a key's value when it is on/off or one of a few choices. `config reset` is left out. */
    private fun configChoice(parts: List<String>): FixedList? {
        val keyIndex = if (parts.getOrNull(1) in listOf("set", "get", "reset")) 2 else 1
        if (keyIndex == 2 && parts[1] == "reset") return null
        val tty = tty()
        return when (if (parts[1] in CONFIG_SEVERAL) minOf(parts.size, 3) else parts.size) {
            keyIndex + 1 -> {
                val subs = if (keyIndex == 1) listOf("ls", "set", "get", "reset") else emptyList()
                FixedList(
                    subs + (if (keyIndex == 1) listOf("list") else emptyList()) + Keys.ALL.map { it.key },
                    offered = subs + Keys.ALL.filter { HomeStyles.applies(it, tty) && Lab.shows(it, config) }.map { it.key },
                    isWhole = { Lab.setting(it, config) != null },
                )
            }

            keyIndex + 2 -> when (val key = Keys.byName(parts[keyIndex])) {
                // `true`, `yes`, … are on and off too.
                is ConfigKey.Bool -> FixedList(listOf("on", "off", "true", "false", "yes", "no"), offered = listOf("on", "off"))
                Keys.SCREEN_SAVER -> FixedList(Keys.SCREEN_SAVER.choices, offered = ScreenSaver.choices(tty))
                Keys.SCREEN_SHADER -> FixedList(Keys.SCREEN_SHADER.choices, isWhole = ::knownShader)
                is ConfigKey.Choice -> FixedList(key.choices)
                // A number, text, or a gesture's action: a word or any command.
                else -> null
            }

            else -> null
        }
    }

    /** `script …`: the subcommands, then the names and words each takes, as [argSuggestions] offers them. */
    private fun scriptChoice(parts: List<String>, scripts: List<Script>): FixedList? {
        val sub = parts[1]
        val names = scripts.map { it.name }
        // `script edit hn.lua`: a file's name is taken as it is.
        val named = { w: String -> '.' in w }
        fun of(script: String) = scripts.firstOrNull { it.name == script }
        return when {
            // `script allow` grants access, `export` and `import` copy every script: never a guess.
            parts.size == 2 -> choice(ScriptCommands.SUBCOMMANDS, also = SCRIPT_SPELLINGS, except = setOf("allow", "export", "import"))
            sub == "source" -> if (parts.size == 3) FixedList(listOf("add", "rm")) else null
            parts.size == 3 || parts.size > 3 && sub in ScriptCommands.TAKE_SEVERAL -> when (sub) {
                // A new name, a list that can be stale, a script to delete, or access to grant.
                "new", "get", "install", "allow", in CommandParsing.REMOVE, in SCRIPT_NO_NAME -> null
                "diff" -> FixedList(names, offered = names.filter(data::isCopy), isWhole = named)
                "pictures" -> FixedList(names, offered = pins(scripts).pictured, isWhole = named)
                "on" -> FixedList(names, offered = scripts.filter { !it.enabled }.map { it.name }, isWhole = named)
                "off" -> FixedList(names, offered = scripts.filter { it.enabled }.map { it.name }, isWhole = named)
                "pin" -> FixedList(names, offered = pins(scripts).pinnable, isWhole = named)
                "unpin" -> FixedList(names, offered = pins(scripts).pinned, isWhole = named)
                "every", "at" -> FixedList(names, offered = pins(scripts).timed, isWhole = named)
                else -> FixedList(names, isWhole = named)
            }

            parts.size == 4 && sub == "every" -> FixedList(INTERVALS)
            parts.size == 4 && (sub == "notify" || sub == "widget" || sub == "page") -> FixedList(listOf("on", "off"))
            parts.size == 4 && sub == "set" -> of(parts[2])?.let { s -> FixedList(wordsOf(s).options.map { it.name }) }
            // An option with choices takes only those; one without takes any text, and an icon any icon's name.
            parts.size == 5 && sub == "set" -> of(parts[2])?.let { wordsOf(it).options }?.firstOrNull { it.name == parts[3] }
                ?.takeIf { it.choices.isNotEmpty() && !WidgetIcons.isIconOption(it.name) }?.let { FixedList(it.choices) }

            parts.size == 4 && (sub == "secret" || sub == "secrets") -> of(parts[2])?.let { FixedList(wordsOf(it).secrets) }
            // `script allow` grants access: only `deny` guesses.
            parts.size >= 4 && sub == "deny" -> of(parts[2])?.let { s ->
                val given = parts.subList(3, parts.size - 1)
                wordsOf(s).switches.let { FixedList(it, offered = it - given.toSet()) }
            }

            else -> null
        }
    }

    /**
     * `shader …`: the subcommands and shaders, then the shaders of a subcommand that takes one. Not `get`
     * (the shared ones can be stale), `play` and a shader's parameters (read later), nor `rm`, `reset` (a
     * shader's tuned parameters go) and `save` (it can write over a file in the script folder).
     */
    private fun shaderChoice(parts: List<String>): FixedList? = when {
        parts.size == 2 -> FixedList(
            ShaderCommands.SUBCOMMANDS + Shaders.names + CommandParsing.LIST + CommandParsing.REMOVE,
            offered = ShaderCommands.SUBCOMMANDS + Shaders.names - "reset",
            isWhole = ::knownShader,
        )
        parts.size != 3 -> null
        parts[1] in setOf("get", "play", "reset", "save") || parts[1] in CommandParsing.REMOVE -> null
        // `shader use off` turns it off.
        parts[1] == "use" -> FixedList(Shaders.names + ShaderCatalog.OFF, isWhole = ::knownShader)
        parts[1] in ShaderCommands.TAKE_NAME -> FixedList(Shaders.names, isWhole = ::knownShader)
        else -> null
    }

    /** Whether [name] is a shader that can be had, installed or not: `shader rain` offers to get it, and isn't taken for `rain-window`. */
    private fun knownShader(name: String): Boolean = name in ShaderBox.NAMES || name in data.sharedShaders

    /**
     * For `= 2^10`: shows the answer while you type (also for a conversion). A tap puts the answer
     * in the prompt, so you can continue from it. Then come earlier calculations that continue the line.
     */
    private fun calcSuggestions(text: String): List<Suggestion> {
        return (listOfNotNull(sumRow(text.trimStart().drop(1).trim())) + historySuggestions(text)).distinctBy { it.key }
    }

    /** The answer to [expr] as a row. */
    private fun sumRow(expr: String): Suggestion.Completion? =
        runCatching { CalcLine.read(expr) }.getOrNull()?.takeIf { it.next != expr }?.let {
            // Large, as Enter will show it in the log: the value, and what it answers under it.
            Suggestion.Completion(
                if (it.line == it.value) "= ${it.value}" else it.line, "= ${it.next}", help = "the answer · tap to continue from it",
                big = (it.value to "${it.of} · tap to continue").takeIf { big -> big.first.length <= ANSWER_MAX },
            )
        }

    /**
     * The answer to a line that names no command ([Answers]), as Enter would give it: `5 km in mi`, `days until 14 march`.
     * Null when it is none, or when a command or an app has that name.
     */
    private fun answerRow(text: String, off: Set<String>): Suggestion.Completion? {
        val line = text.trim()
        val head = line.substringBefore(' ').lowercase()
        if (head in firstWords().set || head in CommandCatalog.SYNONYMS) return null
        val row = when (Answers.of(line)) {
            Answers.Kind.SUM -> if ("=" in off) null else sumRow(line)
            Answers.Kind.DAY -> if ("date" in off) null else {
                val today = LocalDate.now()
                (DayPhrase.question(line, today) ?: DayPhrase.date(listOf(line), today))?.let {
                    val ahead = it.day?.isAfter(today) == true
                    Suggestion.Completion(
                        it.value, if (ahead) "remind ${it.day} " else "date ${it.day}", help = it.label,
                        big = (it.value to it.label + if (ahead) " · tap to set a reminder" else "").takeIf { big -> big.first.length <= ANSWER_MAX },
                    )
                }
            }
            // A rate comes from the network, only on Enter.
            else -> null
        } ?: return null
        return row.takeIf { (appsRepo.searchRanked(line).firstOrNull()?.second ?: Int.MAX_VALUE) > 3 }
    }

    /**
     * Returns commands (built-in and your script commands) and settings whose description has a word
     * that starts with [word]. Examples: `flash` finds `torch` (Flashlight), `silent` finds `ring`,
     * `24` finds the 24-hour clock.
     * Returns at most three commands and three settings. Commands already [shown] by name are left out.
     */
    private fun described(word: String, shown: Set<String>): List<Suggestion> {
        if (word.length < (if (word.all(Char::isDigit)) 2 else 3)) return emptyList()
        fun says(text: String) = CommandSearch.says(text, word)
        val tty = tty()
        // The commands the style offers: none left out by this build or offered to nobody.
        val builtIn = TtyCommands.offered(tty).asSequence()
            .filter { it.name !in shown && it.name != word }
            .filter { CommandSearch.says(it, word) }
            .map { Suggestion.Completion(it.name, "${it.name} ", help = it.help) }
        val scripted = data.scriptDescriptions.asSequence()
            .filter { (name, desc) -> name !in shown && !unofferedScript(name, tty) && says(desc) }
            .map { (name, desc) ->
                Suggestion.Completion(
                    name,
                    "$name ",
                    icon = R.drawable.ic_extension,
                    help = desc
                )
            }
        val settings =
            Keys.ALL.asSequence().filter { HomeStyles.applies(it, tty) && Lab.shows(it, config) && (says(SettingTitles[it.key].orEmpty()) || says(it.help)) }
                .map {
                    Suggestion.Completion(
                        it.key,
                        "config set ${it.key} ",
                        icon = R.drawable.ic_tune,
                        help = SettingTitles[it.key] ?: it.help
                    )
                }
        return (builtIn + scripted).take(3).toList() + settings.take(3).toList()
    }

    /** The text beside a command's name in its row: a command script's `@desc`, or what an alias stands for. */
    private fun helpFor(name: String): String? =
        data.scriptDescriptions[name] ?: appPrefs.aliases()[name]?.let { "= " + Aliases.quotedIfSpaced(it) }

    /**
     * Returns earlier commands that continue the typed text. This is the completer for free text
     * (search, note, …).
     * A line that named an item by its number (`todo done 3`) is left out. The numbers may have
     * changed since, and the live rows show the current ones.
     */
    private fun historySuggestions(text: String): List<Suggestion.Completion> {
        val typed = text.trimStart()
        return data.history.asSequence()
            .filter {
                it.length > typed.length && it.startsWith(
                    typed,
                    ignoreCase = true
                ) && !staleNumbered(it)
            }
            .take(4)
            .map { Suggestion.Completion(it, it, ownFrom = afterCommand(it)) }
            .toList()
    }

    /** Returns the literal options at this argument position in the command's usage line (`apps [work|personal|…]`). */
    private fun usageOptions(cmd: String, parts: List<String>): List<Suggestion.Completion> {
        // A screen's name in the gui style is no command: a script of that name gives the usage.
        val usage = CommandCatalog.COMMAND_USAGES[cmd]?.takeIf { TtyCommands.isCommand(cmd, tty()) }
            ?: data.scriptUsages[cmd] ?: return emptyList()
        val last = parts.last()
        val before = parts.dropLast(1).joinToString(" ")
        return optionWords(usage, parts.size - 2).filter { it.starts(last) }
            .map { Suggestion.Completion(it, "$before $it ") }
    }

    /** The literal options of a built-in command's usage line at argument [index] (0: the first), for [enterLine]. */
    private fun usageChoices(cmd: String, index: Int): List<String> =
        CommandCatalog.COMMAND_USAGES[cmd]?.let { optionWords(it, index) }.orEmpty()

    /** The literal options of [usage] at argument [index] (0: the first); none at a placeholder (`<app>`, `<query>`). */
    private fun optionWords(usage: String, index: Int): List<String> {
        val token = UsageLine.tokens(usage).drop(1).getOrNull(index) ?: return emptyList()
        if (token.startsWith("<")) return emptyList() // a placeholder: <app>, <query>, …
        val inner = token.removeSurrounding("[", "]")
        return UsageLine.split(inner, '|').mapNotNull { alt ->
            val word = alt.trim().substringBefore(' ')
            val rest = alt.trim().substringAfter(' ', "")
            // `add <url>` and `mute <app>` take a value after them. `name = command` is not an option.
            word.takeIf {
                it.matches(UsageLine.OPTION) && (rest.isEmpty() || rest.startsWith("<") || rest.startsWith(
                    "["
                ))
            }
        }
    }

    /** True when this word starts with [prefix] (any case) and is longer than it. */
    private fun String.starts(prefix: String) =
        startsWith(prefix, ignoreCase = true) && !equals(prefix, ignoreCase = true)

    /**
     * The scripts `script pin` and `script unpin` take: on, with a status line and not pinned; and pinned,
     * on or off, so one that is off can still be unpinned. And those `script every` and `script at` take ([timed]), and `script pictures` ([pictured]).
     */
    private class Pins(val list: List<Script>) {
        val pinnable by lazy {
            list.filter {
                it.enabled && !it.grants.allows(ScriptAccess.HEADER) && it.parsed.setsStatus
            }.map { it.name }
        }
        val pinned by lazy { list.filter { it.grants.allows(ScriptAccess.HEADER) }.map { it.name } }

        /** The scripts `script every` and `script at` take: a script with a screen of its own has no timers. */
        val timed by lazy { list.filterNot { ScriptMeta.parse(it.code).isScreen }.map { it.name } }

        /** The scripts `script pictures` takes: with a page, a widget or a command. */
        val pictured by lazy { list.filter { canBePictured(it.code) }.map { it.name } }
    }

    /** Worked out once for each list of scripts, not at each key: it reads every script's code. */
    @Volatile
    private var lastPins: Pins? = null

    private fun pins(list: List<Script>): Pins =
        lastPins?.takeIf { it.list === list } ?: Pins(list).also { lastPins = it }

    /** What `script set`, `secret`, `allow` and `deny` complete from a script's code. */
    private class CodeWords(s: Script) {
        val code = s.code
        val allCode = s.allCode
        val keepsInternet = s.keepsInternet
        val options by lazy { ScriptMeta.options(code) }
        val secrets by lazy { ScriptMeta.secrets(code).map { it.name } }
        val switches by lazy {
            ScriptAccess.switchable(s) + listOfNotNull("notify".takeIf { s.parsed.postsNotifications })
        }
    }

    /** Kept for the script asked for last: its code is read once, not at each key. */
    @Volatile
    private var lastWords: CodeWords? = null

    private fun wordsOf(s: Script): CodeWords =
        lastWords?.takeIf { it.allCode == s.allCode && it.keepsInternet == s.keepsInternet } ?: CodeWords(s).also { lastWords = it }

    /**
     * Each shader's parameters, read off the main thread once for each version of the shader files: a
     * name gets its rows when they arrive ([loaded]).
     */
    private val paramsRead = ReadAtVersion<List<ShaderParam>>()

    /** The parameters of shader [name], or none until they are read. One that can't be read has none. */
    private fun shaderParams(name: String): List<ShaderParam> {
        if (!Shaders.exists(name)) return emptyList()
        val version = Shaders.version.value
        paramsRead.get(version, name)?.let { return it }
        loadSoon("shader-params $name") {
            paramsRead.put(version, name, runCatching { Shaders.params(context, name) }.getOrDefault(emptyList()))
        }
        return emptyList()
    }

    /** The shaders that can be a wallpaper, read off the main thread once for each version of the shader files. */
    private val wallpapersRead = ReadAtVersion<List<String>>()

    /** What `wallpaper shader` offers ([com.mtwabpin.kolahal.shader.WallpaperChoice.suits]): none until it is read. */
    private fun wallpaperShaders(): List<String> {
        val version = Shaders.version.value
        wallpapersRead.get(version, "wallpaper")?.let { return it }
        loadSoon("wallpaper-shaders") {
            wallpapersRead.put(version, "wallpaper", Shaders.names.filter { name ->
                runCatching {
                    Shaders.source(context, name)?.let(com.mtwabpin.kolahal.shader.ShaderMeta::parse)
                        ?.let(com.mtwabpin.kolahal.shader.WallpaperChoice::suits)
                }.getOrNull() == true
            })
        }
        return emptyList()
    }

    /** The installed shaders that have a newer version in the lists at hand, read off the main thread once for each version of the shader files. */
    private val newerRead = ReadAtVersion<List<String>>()

    /** What `shader get` offers: the shared shaders that aren't installed, and once they are read those with a newer version. */
    private fun shadersToGet(): List<String> {
        val all = data.sharedShaders
        val version = Shaders.version.value
        val newer = newerRead.get(version, "newer") ?: run {
            if (all.isNotEmpty()) loadSoon("newer-shaders") {
                val store = ShaderStore(context)
                val list = store.cached()
                newerRead.put(version, "newer", Shaders.names.filter { name ->
                    runCatching { Shaders.source(context, name)?.let { store.copy(name, it, list) }?.newer }.getOrNull() == true
                })
            }
            emptyList()
        }
        return all.filter { ref -> ref.substringAfterLast('/').let { !Shaders.exists(it) || it in newer } }
    }

    /** The one-off shaders, read off the main thread once for each version of the shader files. */
    private val onceRead = ReadAtVersion<List<String>>()

    /** What `shader play` offers, the shaders with `@once` ([Shaders.once]): none until it is read. */
    private fun onceShaders(): List<String> {
        val version = Shaders.version.value
        onceRead.get(version, "once")?.let { return it }
        loadSoon("once-shaders") {
            onceRead.put(version, "once", Shaders.names.filter { runCatching { Shaders.once(context, it) }.getOrDefault(false) })
        }
        return emptyList()
    }

    /**
     * The values a shader's parameter can follow, and the list of scripts ([Data.scripts]) they were read
     * for: a new list reads them again.
     */
    @Volatile
    private var valuesRead: Pair<List<Script>, List<String>>? = null

    /** What `shader follow <name> <param>` offers ([ShaderActions.sources]): none until it is read, off the main thread. */
    private fun valueIds(scripts: List<Script>): List<String> {
        valuesRead?.let { (from, ids) -> if (from === scripts) return ids }
        loadSoon("shader-values") {
            valuesRead = scripts to runCatching { ShaderActions.sources(context).map { it.id } }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    private fun argSuggestions(
        cmd: String,
        head: String,
        parts: List<String>,
        scriptList: List<Script>
    ): List<Suggestion> {
        val arg = parts.drop(1).joinToString(" ")
        val last = parts.last()
        fun words(options: List<String>, icon: Int? = null) = options.filter { it.starts(last) }
            .map {
                Suggestion.Completion(
                    it,
                    (parts.dropLast(1) + it).joinToString(" "),
                    icon = icon
                )
            }
        return when (cmd) {
            "activity" -> activitySuggestions(head, parts)
            "open" -> if (arg.contains(':')) shortcutSuggestions(head, arg)
            else openRows(if (arg.isBlank()) unnamedApps() else appsRepo.search(arg.replace(FLAGS, "").trim()).take(cap))
            // `unhide` and `unpin` offer only the apps they can act on, not every app.
            "shortcuts" -> shortcutApps(head, arg)
            "info", "uninstall", "hide", "unhide", "rename", "pin", "unpin" -> when (cmd) {
                "rename" if arg.contains('=') -> emptyList()
                // Before a name is typed: the hidden apps (A–Z), the pinned ones (in pin order), or the
                // most used ones not pinned yet, then the rest A–Z. Typing narrows them.
                "unhide" -> if (noName(arg)) appRows(
                    head,
                    appsRepo.apps.value.filter { appPrefs.isHidden(it.key) }.sortedBy { it.lower }
                        .take(cap)
                )
                else appCompletions(head, arg, includeHidden = true) { appPrefs.isHidden(it.key) }

                "unpin" -> appPrefs.pinned().let { pinned ->
                    if (noName(arg)) appsRepo.apps.value.associateBy { it.key }
                        .let { byKey -> appRows(head, pinned.mapNotNull { byKey[it] }.take(cap)) }
                    else pinned.toSet().let { keys ->
                        appCompletions(
                            head,
                            arg,
                            includeHidden = true
                        ) { it.key in keys }
                    }
                }

                "pin" -> appPrefs.pinned().toSet().let { pinned ->
                    appCompletions(head, arg) { it.key !in pinned }
                }

                else -> appCompletions(head, arg)
            }

            "notifs" -> when {
                parts.size >= 3 && parts[1] == "mute" -> appCompletions(
                    "$head mute",
                    parts.drop(2).joinToString(" ")
                )

                parts.size >= 3 && parts[1] == "unmute" -> NotifPrefs.get(context).let { prefs ->
                    appCompletions(
                        "$head unmute",
                        parts.drop(2).joinToString(" ")
                    ) { prefs.isMuted(it.pkg) }
                }

                parts.size == 3 && parts[1] == "log" -> words(listOf("on", "off"))
                else -> emptyList()
            }

            "mute" -> muteRows(head, parts)
            "unmute" -> NotifPrefs.get(context).let { prefs ->
                // Before a name is typed, the muted apps.
                if (noName(arg)) appRows(head, appsRepo.apps.value.filter { prefs.isMuted(it.pkg) }.sortedBy { it.lower }.take(cap))
                else appCompletions(head, arg) { prefs.isMuted(it.pkg) }
            }

            // `unalias` takes several: each place offers those that aren't typed yet.
            "alias", "unalias" -> if (parts.size == 2 || cmd == "unalias") appPrefs.aliases()
                .filterKeys { it.startsWith(last, ignoreCase = true) && it !in parts.subList(1, parts.size - 1) }.map { (name, command) ->
                    val eager = appPrefs.isEager(name)
                    val shown = Aliases.shown(name, command, eager)
                    if (cmd == "unalias") Suggestion.Completion(shown, (parts.dropLast(1) + name).joinToString(" "))
                    // Picked, it defines the alias as it is, quotes and --eager kept, to edit.
                    else Suggestion.Completion(shown, "$head $name = ${Aliases.quotedIfSpaced(command)}" + if (eager) " ${Aliases.EAGER}" else "")
                } else emptyList()
            "when" -> ruleRows(head, parts)
            // `help to`: offer the command names.
            "help" -> if (parts.size == 2) tty().let { tty ->
                TtyCommands.offeredNames(tty) - TtyCommands.off(CommandsOff.off(config), tty)
            }.filter {
                it.starts(
                    last
                )
            }
                .map {
                    Suggestion.Completion(
                        it,
                        "$head $it",
                        help = CommandCatalog.COMMANDS.firstOrNull { c -> c.name == it }?.help
                    )
                } + words(listOf(Lessons.WORD))
            else if (parts.size == 3 && parts[1].lowercase() == Lessons.WORD) words(listOf("next", "list"))
            else emptyList()

            "status" -> if (parts.size >= 3 && parts[1] == "clear") words(
                if (parts.size == 3) data.statusNames.toList() + "all" else data.statusNames.toList() - parts.subList(2, parts.size - 1).toSet(),
                R.drawable.ic_extension
            ) else emptyList()

            // Those with a line now, then those that set one.
            "follow" -> if (parts.size == 2) words(
                (data.statusNames.sorted() + data.scripts.filter { it.parsed.setsStatus }.map { it.name }.sorted()).distinct()
                    .filter { name -> data.scripts.any { it.name == name && it.enabled } },
                R.drawable.ic_extension
            ) else emptyList()

            "feed" -> when (if (parts[1] in FeedCommands.TAKE_SEVERAL) minOf(parts.size, 3) else parts.size) {
                // `feed untag` takes only a feed that has a tag. Where a tag can stand for its feeds
                // (`feed read #tech`), the tags come after them, or first once `#` is typed.
                3 if (parts[1] in FEED_ID_SUBCOMMANDS || parts[1] in FeedCommands.LISTS) -> {
                    val tags = if (parts.size == 3 && (parts[1] in FeedCommands.TAKE_ALL || parts[1] in FeedCommands.LISTS)) words(
                        FeedTags.byUse(data.feeds).map { "#$it" },
                        R.drawable.ic_rss
                    ) else emptyList()
                    val feeds = if (parts[1] in FeedCommands.LISTS) emptyList() else data.feeds
                        .filter { parts[1] != "untag" || it.tags.isNotEmpty() }
                        // Those typed already are left out where several can be given.
                        .filter { f -> parts.subList(2, parts.size - 1).none { it.removePrefix("#") == f.id.toString() } }
                        .filter {
                            last.isEmpty() || it.id.toString().startsWith(last) || (it.title
                                ?: FeedUrl.shown(it.url)).contains(last, ignoreCase = true)
                        }
                        .take(cap).map {
                            Suggestion.Completion(
                                "#${it.id} ${it.title ?: FeedUrl.shown(it.url)}",
                                (parts.dropLast(1) + "${it.id}").joinToString(" "),
                                icon = R.drawable.ic_rss
                            )
                        }
                    if (last.startsWith("#")) tags + feeds else feeds + tags
                }

                // The tags in use that the feed doesn't have, or those it has. With a `#` typed, they have one.
                4 if (parts[1] == "tag" || parts[1] == "untag") -> {
                    val has = data.feeds.firstOrNull { it.id.toString() == parts[2].removePrefix("#") }?.tags.orEmpty()
                    val tags = if (parts[1] == "untag") has else FeedTags.byUse(data.feeds) - has.toSet()
                    words(if (last.startsWith("#")) tags.map { "#$it" } else tags)
                }

                4 if (parts[1] == "notify" || parts[1] == "history") -> words(listOf("on", "off"))
                // `feed off` switches a feed off, so `every` takes only an interval.
                4 if parts[1] == "every" -> words(INTERVALS - "off")
                else -> emptyList()
            }
            // `usage month <app>`: after the period, the apps of the personal profile too.
            "usage" if parts.size >= 3 && parts[1].lowercase() in com.mtwabpin.kolahal.terminal.commands.UsageWords.LEVELS ->
                appCompletions(
                    "$head ${parts[1].lowercase()}",
                    parts.drop(2).joinToString(" ")
                ) { it.profile.kind == ProfileKind.PERSONAL }
            // `usage <app>`: a name gets the words it starts, then the apps of the personal profile, whose
            // use Android gives Kolahal. `usage week` still offers Weekly.
            "usage" if arg.isNotEmpty() && arg.trim().toIntOrNull() == null -> usageWords(
                head,
                parts
            ) + appCompletions(
                head,
                arg
            ) { it.profile.kind == ProfileKind.PERSONAL }

            "data" -> if (parts.size == 2) words(DATA_WORDS) else emptyList()
            "usage", "unlocks" -> if (parts.size == 2) listOf("1", "7", "14", "30")
                .filter { it.starts(last) }.map {
                    Suggestion.Completion(
                        if (it == "1") "today" else "$it days",
                        "$head $it"
                    )
                } + words(listOf("yesterday")) +
                    (if (cmd == "unlocks") words(
                        listOf(
                            "week",
                            "month"
                        )
                    ) else usageWords(head, parts)) else emptyList()

            "installs", "calls" -> if (parts.size == 2) listOf("20", "50", "200")
                .filter { it.starts(last) }
                .map { Suggestion.Completion("last $it", "$head $it") } else emptyList()

            "plugin" -> {
                if (parts.size == 2) {
                    ScriptCommands.SUBCOMMANDS.filter { it.starts(parts[1]) }
                        .map { Suggestion.Completion(it, "$head $it ") }
                } else {
                    val sub = parts[1]
                    if (sub == "source") {
                        // `script source add|rm`, then the added sources to remove.
                        when (parts.size) {
                            3 -> words(
                                listOf(
                                    "add",
                                    "rm"
                                )
                            ).map { it.copy(replacement = it.replacement + " ") }

                            4 if parts[2] in CommandParsing.REMOVE -> words(
                                data.scriptSources,
                                R.drawable.ic_download
                            )

                            else -> emptyList()
                        }
                    } else if (parts.size == 3 || sub in ScriptCommands.TAKE_SEVERAL) {
                        // The script names that the subcommand takes, those typed already left out:
                        // - a shared script to install;
                        // - a script to switch on or off, or to pin or unpin;
                        // - otherwise any script. Some subcommands take no name at all.
                        val names = when (sub) {
                            "get", "install" -> data.sharedNames
                            // Only a copy from Get plugins has a shared version to compare with.
                            "diff" -> scriptList.map { it.name }.filter(data::isCopy)
                            // Only a plugin with a page, a widget or a command.
                            "pictures" -> pins(scriptList).pictured
                            "on" -> scriptList.filter { !it.enabled }.map { it.name }
                            "off" -> scriptList.filter { it.enabled }.map { it.name }
                            // Only what the command can act on: a script that is on, with a status line
                            // and not pinned yet; or one that is pinned, on or off.
                            "pin" -> pins(scriptList).pinnable
                            "unpin" -> pins(scriptList).pinned
                            in SCRIPT_NO_NAME -> emptyList()
                            // A script with a screen of its own has no timers.
                            "every", "at" -> pins(scriptList).timed
                            else -> scriptList.map { it.name }
                        }
                        names.filter { it.starts(last) && it !in parts.subList(2, parts.size - 1) }.map {
                            Suggestion.Completion(
                                it,
                                (parts.dropLast(1) + it).joinToString(" ") + " ",
                                icon = R.drawable.ic_extension
                            )
                        }
                    } else if (parts.size == 4 && sub == "new") {
                        // Its language and its template. The one that draws a full screen, in the TTY style only.
                        words(ScriptLang.entries.map { it.ext } + PluginTemplates.KINDS.keys.filter { it != PluginTemplates.SCREEN || tty() })
                    } else if (parts.size == 4 && sub == "every") {
                        words(INTERVALS)
                    } else if (parts.size == 4 && sub == "at") {
                        words(listOf("off"))
                    } else if (parts.size == 4 && sub == "data") {
                        words(listOf("clear"))
                    } else if (parts.size == 5 && (sub == "secret" || sub == "secrets")) {
                        words(listOf("--clear"))
                    } else if (parts.size == 4 && (sub == "notify" || sub == "widget" || sub == "page")) {
                        words(listOf("on", "off"))
                    } else if (parts.size == 4 && sub == "set") {
                        // The script's @option names. The next word gets the option's choices.
                        val s = scriptList.firstOrNull { it.name == parts[2] }
                        words((s?.let { wordsOf(it).options.map { o -> o.name } }).orEmpty()).map {
                            it.copy(
                                replacement = it.replacement + " "
                            )
                        }
                    } else if (parts.size == 5 && sub == "set") {
                        val o = scriptList.firstOrNull { it.name == parts[2] }
                            ?.let { wordsOf(it).options }?.firstOrNull { it.name == parts[3] }
                        // An icon's option (`icon`, `left_icon`) gets the icon names, A to Z.
                        val icons = if (o != null && WidgetIcons.isIconOption(o.name)) WidgetIcons.completions(last) else emptyList()
                        words(o?.choices.orEmpty() + icons + listOf("--reset"))
                    } else if (parts.size == 4 && (sub == "secret" || sub == "secrets")) {
                        // The script's @secret names.
                        val s = scriptList.firstOrNull { it.name == parts[2] }
                        words((s?.let { wordsOf(it).secrets }).orEmpty())
                    } else if (parts.size >= 4 && (sub == "allow" || sub == "deny")) {
                        // What can be switched: its access items, and `notify` if it posts notifications. Each is offered once.
                        val s = scriptList.firstOrNull { it.name == parts[2] }
                        val given = parts.subList(3, parts.size - 1)
                        (s?.let { wordsOf(it).switches }).orEmpty()
                            .filter { it.starts(last) && it !in given }
                            .map {
                                Suggestion.Completion(
                                    it,
                                    (parts.dropLast(1) + it).joinToString(" ") + " "
                                )
                            }
                    } else emptyList()
                }
            }

            "config" -> {
                val keyIndex = if (parts.getOrNull(1) in listOf("set", "get", "reset")) 2 else 1
                // `config get` and `config reset` take several keys, and no value: each place offers those not typed yet.
                val several = parts.getOrNull(1) in CONFIG_SEVERAL
                when (if (several) minOf(parts.size, 3) else parts.size) {
                    2 if keyIndex == 2 -> emptyList()
                    keyIndex + 1 -> {
                        val prefix = parts.dropLast(1).joinToString(" ")
                        val typed = if (several) parts.subList(2, parts.size - 1) else emptyList()
                        val subs = if (keyIndex == 1) listOf(
                            "ls",
                            "set",
                            "get",
                            "reset"
                        ).filter { it.startsWith(last, ignoreCase = true) }
                        else if (parts[1] == "reset" && parts.size == 3) listOf("all").filter { it.starts(last) } else emptyList()
                        // A setting that does nothing in the home style (log.item-spacing in tty) isn't offered, nor
                        // lab.on while Lab is off: typed in full it still works.
                        val tty = tty()
                        subs.map { Suggestion.Completion(it, "$prefix $it ") } +
                                Keys.ALL.filter { it.key.starts(last) && it.key !in typed && HomeStyles.applies(it, tty) && Lab.shows(it, config) }
                                    .map {
                                        Suggestion.Completion(
                                            it.key,
                                            "$prefix ${it.key} ",
                                            icon = R.drawable.ic_tune
                                        )
                                    }
                    }

                    keyIndex + 2 -> {
                        val key = Keys.byName(parts[keyIndex]) ?: return emptyList()
                        val prefix = parts.take(keyIndex + 1).joinToString(" ")
                        val values = when {
                            key is ConfigKey.Bool -> listOf("on", "off")
                            // The screensavers of the home style: in the gui style only decode has a form there.
                            key == Keys.SCREEN_SAVER -> ScreenSaver.choices(tty())
                            key is ConfigKey.Choice -> key.choices
                            // A gesture's action is one of these words, or any command.
                            key.key.startsWith("gesture.") -> listOf(
                                "lock",
                                "shade",
                                "quick",
                                "none"
                            ) - CommandCatalog.UNAVAILABLE

                            else -> emptyList()
                        }
                        // A choice's value says what it does beside it, where its setting has notes.
                        val notes = (key as? ConfigKey.Choice)?.notes.orEmpty()
                        values.filter { it.starts(last) }
                            .map { Suggestion.Completion(it, "$prefix $it", help = notes[it]) }
                    }

                    else -> emptyList()
                }
            }

            // `gui n`: offer the screens' names, as `gui` lists them, each with its own icon: a plain word
            // turned off isn't one. A screen's other name (`2fa`) is offered too, with the same icon.
            "gui" -> GuiScreens.offered(TtyCommands.off(CommandsOff.off(config), tty())).let { offered ->
                offered.flatMap { it.names.filter { n -> n.starts(arg) }.map { n -> Suggestion.Completion(n, "$head $n", icon = it.icon) } } +
                        // A plugin with a page ([GuiScreens.pagePlugins]).
                        pagePlugins(scriptList, offered).filter { it.starts(arg) }.map { Suggestion.Completion(it, "$head $it") }
            }

            // `tty m`: offer the screens' names.
            "tty" -> com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens.names.filter { it.starts(arg) }
                .map { Suggestion.Completion(it, "$head $it") }

            // `shader c`: its subcommands and the shaders; `shader use c`: the shaders.
            "shader" -> ShaderCommands.completions(
                parts.map { it.lowercase() }, shadersToGet(), { valueIds(scriptList) }, { shaderParams(it) }, ::onceShaders,
            )
                .filter { it.starts(last) }
                .map {
                    val sub = parts.size == 2 && it in ShaderCommands.SUBCOMMANDS
                    Suggestion.Completion(
                        it,
                        (parts.dropLast(1) + it).joinToString(" ") + if (sub && it in ShaderCommands.TAKE_NAME || parts.size in 3..4 && parts[1].lowercase() in setOf("set", "follow")) " " else "",
                        icon = if (sub) null else R.drawable.ic_palette,
                    )
                }

            // `wallpaper shader d`: the shaders that can be a wallpaper. `wallpaper m`: the usage line's words. With Lab's
            // pictures on, `wallpaper p` offers `picture` too, and `wallpaper picture d` the same shaders.
            "wallpaper" -> {
                val lab = LabCommands.words(cmd, Lab.features(config))
                val sub = parts.getOrNull(1)?.lowercase()
                when {
                    parts.size == 3 && (sub == "shader" || sub in lab) -> wallpaperShaders().filter { it.starts(last) }
                        .map { Suggestion.Completion(it, "$head $sub $it", icon = R.drawable.ic_palette) }
                    parts.size == 2 && lab.isNotEmpty() -> usageOptions(cmd, parts) +
                        lab.filter { it.starts(last) }.map { Suggestion.Completion(it, "$head $it ") }
                    else -> emptyList()
                }
            }

            "theme" -> Keys.THEME.choices.filter { it.starts(arg) }
                .map { Suggestion.Completion(it, "$head $it", icon = R.drawable.ic_palette) }
            // `cal dec`: offer the month names.
            "cal" -> if (parts.size == 2) MonthCalendar.suggest(last)
                .map { Suggestion.Completion(it, "$head $it") } else emptyList()
            // The last words typed may be the start of one place (`new y` → New York), after other places.
            // `time` is a synonym, so [cmd] is `date` for both. The line keeps what was typed.
            "date" -> (minOf(3, parts.size - 1) downTo 1).firstNotNullOfOrNull { n ->
                WorldClock.suggest(parts.takeLast(n).joinToString(" ")).takeIf { it.isNotEmpty() }
                    ?.map {
                        Suggestion.Completion(
                            it.name,
                            (parts.dropLast(n) + it.name).joinToString(" ")
                        )
                    }
            }.orEmpty()

            "font" -> if (parts.size == 3 && parts[1] == "sans") {
                Keys.FONT_SANS.choices.filter { it.starts(last) }
                    .map { Suggestion.Completion(it, "$head sans $it") }
            } else {
                (FontFiles.names + "import" + "sans").filter { it.starts(arg) }
                    .map {
                        Suggestion.Completion(
                            it,
                            if (it == "sans") "$head sans " else "$head $it"
                        )
                    }
            }

            "call", "sms", "contacts" -> contactSuggestions(cmd, head, parts)
            // `allow <what>`: each access this build has and the phone can give, with what it is for.
            "allow" -> if (parts.size == 2) com.mtwabpin.kolahal.commands.Accesses.let {
                it.matching(last, it.typed(com.mtwabpin.kolahal.shader.ShaderPhone.lowRam(context)))
            }
                .map { Suggestion.Completion(it.word, "$head ${it.word}", help = "${it.title}: ${it.short}") } else emptyList()
            "edit" -> editSuggestions(head, arg)
            "tts" -> if (parts.size == 3 && parts[1] == "speed") words(Keys.TTS_SPEED.choices) else emptyList()
            in CommandCatalog.PRODUCTIVITY -> productivitySuggestions(cmd, head, parts)
            // `log only …`: offer the kinds, then the sources of the log's lines.
            "log" -> if (parts.size == 3 && parts[1] == "only") {
                LogFilter.suggestions(parts[2], data.logSources).take(cap)
                    .map {
                        Suggestion.Completion(
                            it.label,
                            "$head only ${it.word}",
                            icon = R.drawable.ic_visibility,
                            // A source is an app that notified, a script or a feed; a kind is the app's own word.
                            ownFrom = if (it is LogFilter.Named) 0 else null,
                        )
                    }
            } else emptyList()

            else -> com.mtwabpin.kolahal.commands.ControlSpecs.suggest(cmd, arg)
                .map { Suggestion.Completion(it, "$head $it") }
        }
    }

    /** True when [arg] has no app name yet (at most profile flags). */
    private fun noName(arg: String) = arg.replace(FLAGS, "").isBlank()

    /**
     * The app [cmd] acts on for [arg], as AppCommands picks it ([NamedApp]). Null, or one that has no row, when all it
     * would do is say that there is nothing to change.
     */
    private fun bestApp(cmd: String, arg: String): AppEntry? = when (cmd) {
        "open" -> appsRepo.search(arg).firstOrNull()
        "hide" -> NamedApp.best(appsRepo.searchRanked(arg, includeHidden = true)) { !it.hidden }
        "unhide" -> NamedApp.among(appsRepo.searchRanked(arg, includeHidden = true)) { appPrefs.isHidden(it.key) }
        "pin" -> appPrefs.pinned().toSet().let { pinned -> NamedApp.best(appsRepo.named(arg)) { it.key !in pinned } }
        "unpin" -> appPrefs.pinned().toSet().let { pinned ->
            NamedApp.among(appsRepo.searchRanked(arg, includeHidden = true)) { it.key in pinned }
        }

        else -> NamedApp.among(appsRepo.named(arg)) { !it.hidden }
    }

    /**
     * Returns `<head> <app>` completions.
     * - Before a name is typed ([arg] is blank): the apps of [unnamedApps].
     * - If [only] is given, only apps that pass it are included.
     * - The profile flag is added when the app exists in several profiles.
     * - Apps outside the personal profile show their profile tag.
     */
    private fun appCompletions(
        head: String,
        arg: String,
        includeHidden: Boolean = false,
        only: ((AppEntry) -> Boolean)? = null
    ): List<Suggestion> =
        appRows(
            head,
            if (arg.isBlank()) unnamedApps(only)
            else appsRepo.search(arg.replace(FLAGS, "").trim(), includeHidden = includeHidden)
                .filter { only == null || only(it) }.take(cap)
        )

    /**
     * The apps offered before a name is typed (`open `): the pinned and the most used ones, then the rest A–Z, as apps
     * never opened have no use count. If [only] is given, only apps that pass it. Hidden apps are left out.
     */
    private fun unnamedApps(only: ((AppEntry) -> Boolean)? = null): List<AppEntry> {
        val all = appsRepo.apps.value
        val rest = all.filter { !it.hidden && !it.profile.quiet }.sortedBy { it.lower }
        return (appsRepo.top(all.size) + rest).distinctBy { it.key }.filter { only == null || only(it) }.take(cap)
    }

    /** `mute <app> <time>`: the apps the words name, and after an app's name and a space, how long. An app's whole name leaves only the times. */
    private fun muteRows(head: String, parts: List<String>): List<Suggestion> {
        val arg = parts.drop(1).joinToString(" ")
        val name = parts.subList(1, parts.size - 1).joinToString(" ").replace(FLAGS, "").trim()
        val app = if (name.isEmpty()) null else appsRepo.search(name).firstOrNull()
        if (app == null) return appCompletions(head, arg)
        val before = parts.dropLast(1).joinToString(" ")
        val times = MUTE_TIMES.filter { it.starts(parts.last()) }.map { Suggestion.Completion(it, "$before $it") }
        return if (app.label.equals(name, ignoreCase = true) && times.isNotEmpty()) times else appCompletions(head, arg) + times
    }

    /**
     * `when `: what a rule can wait for, each with what happens, then the words that take a rule's number, and after those
     * the rules. After a whole event come the words that narrow it (`from`, `has`, `after`, `between`), and after `from` the
     * apps, those of the private space left out. What follows the colon is a command line ([ruleCommand]).
     */
    private fun ruleRows(head: String, parts: List<String>): List<Suggestion> {
        if (parts.size < 2) return emptyList()
        val rules = RuleStore.get(context).all()
        val sub = parts[1]
        if (parts.size > 2 && sub in WhenCommands.NUMBERED) return ruleNumbers(head, sub, parts, rules)
        val typed = parts.drop(1).joinToString(" ")
        val kind = RuleKind.entries.firstOrNull { typed.startsWith(it.words + " ", ignoreCase = true) }
        if (kind != null) return ruleWords(kind, parts)
        val events = RuleKind.entries.filter { it.words.startsWith(typed, ignoreCase = true) }.map {
            // A notification may be of one app, or have some words: the line goes on.
            val goesOn = it.hasText && !it.words.equals(typed, ignoreCase = true)
            Suggestion.Completion(it.words, "$head ${it.words}" + if (goesOn) " " else ": ", help = it.title)
        }
        val words = if (rules.isEmpty()) emptyList() else listOf("on" to "Turn a rule on", "off" to "Turn a rule off", "run" to "Run a rule now", "rm" to "Delete a rule")
        return events + words.filter { (word, _) -> word.starts(typed) }.map { (word, does) -> Suggestion.Completion(word, "$head $word ", help = does) }
    }

    /** `when off `: the rules by their numbers in the list, `when off 1 ` those not typed yet. `on` offers those that are off. */
    private fun ruleNumbers(head: String, sub: String, parts: List<String>, rules: List<Rule>): List<Suggestion> {
        if (sub == "run" && parts.size > 3) return emptyList()
        val named = parts.subList(2, parts.size - 1)
        val typed = parts.last()
        val clock = TimeFormats.clockFormat(config[Keys.CLOCK_24H])
        return rules.withIndex()
            .filter { (_, r) -> if (sub == "on") !r.enabled else sub != "off" || r.enabled }
            .map { (i, r) -> "${i + 1}" to RuleText.title(r.on, r.hours) { clock.format(it) } + ": " + r.run }
            .filter { (n, text) -> n !in named && (typed.isEmpty() || n.startsWith(typed) || text.contains(typed, ignoreCase = true)) }
            .take(cap).map { (n, text) -> Suggestion.Completion("$n. $text", (listOf(head, sub) + named + n).joinToString(" ")) }
    }

    /** What narrows the event [kind] of [parts]: the words not used yet, or the apps after `from`. */
    private fun ruleWords(kind: RuleKind, parts: List<String>): List<Suggestion> {
        val after = 1 + kind.words.split(' ').size
        val words = parts.subList(after, parts.size - 1).map { it.lowercase() }
        val used = words.filter { it in RuleText.JOINERS }
        val last = parts.last()
        val at = words.indexOfLast { it in RuleText.JOINERS }
        var named = emptyList<Suggestion>()
        if (at >= 0 && words[at] == RuleText.FROM && kind.hasApp) {
            val before = parts.subList(0, after + at + 1).joinToString(" ")
            val name = parts.drop(after + at + 1).joinToString(" ").trim()
            // An app of the private space starts no rule.
            val apps = (if (name.isEmpty()) unnamedApps { it.profile.kind != ProfileKind.PRIVATE } else appsRepo.search(name))
                .filter { it.profile.kind != ProfileKind.PRIVATE }.distinctBy { it.pkg }.take(cap)
            named = apps.map { Suggestion.Completion(it.label, "$before ${RuleText.name(it.label)}: ", app = it) }
            if (words.size == at + 1) return named
        }
        // Its value first: `after ` waits for a time, `has ` for words.
        if (at >= 0 && at == words.size - 1) return emptyList()
        if (at >= 0 && words[at] == RuleText.BETWEEN && RuleText.AND !in words.drop(at)) {
            return listOf(RuleText.AND).filter { it.starts(last) }.map { Suggestion.Completion(it, (parts.dropLast(1) + it).joinToString(" ") + " ") }
        }
        val time = RuleText.AFTER in used || RuleText.BETWEEN in used
        // `from maps h`: more of the name, or the next word.
        return named + listOfNotNull(
            RuleText.FROM.takeIf { kind.hasApp && it !in used }?.let { it to "Only from one app" },
            RuleText.HAS.takeIf { kind.hasText && it !in used }?.let { it to "Only with these words" },
            RuleText.AFTER.takeIf { !time }?.let { it to "Only after a time" },
            RuleText.BETWEEN.takeIf { !time }?.let { it to "Only between two times" },
        ).filter { (word, _) -> word.starts(last) }
            .map { (word, does) -> Suggestion.Completion(word, (parts.dropLast(1) + word).joinToString(" ") + " ", help = does) }
    }

    /** `usage s`: the words of [com.mtwabpin.kolahal.terminal.commands.UsageWords.WORDS] that start with the second word, each with a few words on what it shows. */
    private fun usageWords(head: String, parts: List<String>): List<Suggestion> =
        if (parts.size != 2) emptyList() else com.mtwabpin.kolahal.terminal.commands.UsageWords.WORDS.filterKeys { it.starts(parts[1]) }
            .map { (word, shows) -> Suggestion.Completion(word, "$head $word", help = shows) }

    /**
     * The text editor's recent files and those with unsaved text, and when they were read. The
     * editor is another window and changes them, so they are read again at most every 5 seconds
     * while you type.
     */
    @Volatile
    private var editFiles: Pair<Long, List<com.mtwabpin.kolahal.documents.Documents.Listed>>? = null

    /**
     * `edit `: the recent files by name, then `new` and `recent`; typing narrows them. A name that
     * two files share is offered once: `edit <name>` opens the newest. One that a line can't hold
     * completes to the file's address ([EditCommands.tapCommand]).
     */
    private fun editSuggestions(head: String, arg: String): List<Suggestion> {
        val known = editFiles
        if (known == null || System.currentTimeMillis() - known.first >= 5_000) {
            loadSoon("edit-files") {
                editFiles =
                    System.currentTimeMillis() to com.mtwabpin.kolahal.documents.Documents.listed(
                        context
                    )
            }
        }
        val all = known?.second.orEmpty()
        val files = all.distinctBy { it.name }
            // A file called `new` or `recent` would be the same row as that word: `edit recent` lists it.
            .filter {
                it.name.contains(arg, ignoreCase = true) && !it.name.equals(
                    arg,
                    ignoreCase = true
                ) && it.name.lowercase() !in setOf("new", "recent")
            }
            .take(cap)
            .map {
                Suggestion.Completion(
                    it.name,
                    head + EditCommands.tapCommand(all, all.indexOf(it)).removePrefix("edit"),
                    icon = R.drawable.ic_edit,
                    help = if (it.unsaved) "unsaved changes" else null
                )
            }
        val words = listOf(
            "new" to "make a new file",
            "recent" to "the files opened lately"
        ).filter { it.first.starts(arg) }
            .map { (word, help) -> Suggestion.Completion(word, "$head $word", help = help) }
        return files + words
    }

    /**
     * The apps that have launcher shortcuts, and when they were asked. Null inside when Kolahal may
     * not read shortcuts. Asked again at most every 30 seconds while you type.
     */
    @Volatile
    private var shortcutApps: Pair<Long, Set<Pair<String, Long>>?>? = null

    /**
     * `shortcuts `: the apps that have shortcuts, at once, the most used first; typing narrows them.
     * When Kolahal may not read shortcuts (it isn't the home app), or until the list arrives, every app is offered.
     */
    private fun shortcutApps(head: String, arg: String): List<Suggestion> {
        val known = shortcutApps
        if (known == null || System.currentTimeMillis() - known.first >= 30_000) {
            loadSoon("shortcut-apps") {
                shortcutApps = System.currentTimeMillis() to appsRepo.appsWithShortcuts()
            }
        }
        val has = known?.second
        val withShortcuts =
            { app: AppEntry -> has == null || (app.pkg to app.profile.serial) in has }
        if (arg.replace(FLAGS, "").isNotBlank()) return appCompletions(
            head,
            arg,
            only = withShortcuts
        )
        val order = appsRepo.top(appsRepo.apps.value.size).withIndex()
            .associate { it.value.key to it.index }
        val apps =
            appsRepo.apps.value.filter { !it.hidden && !it.profile.quiet && withShortcuts(it) }
                .sortedWith(compareBy<AppEntry> {
                    order[it.key] ?: Int.MAX_VALUE
                }.thenBy { it.lower })
        return appRows(head, apps.take(cap))
    }

    /** One completion row per app in [found]. */
    private fun appRows(head: String, found: List<AppEntry>): List<Suggestion> {
        val ids = twinIds(found)
        return found.map { app ->
            Suggestion.Completion(tagged(app) + (ids[app]?.let { " · $it" } ?: ""),
                "$head ${argFor(app, ids)}",
                app = app)
        }
    }

    /** One row per app in [found] that opens it. With `open` turned off (commands.off), its line is the app's name alone. */
    private fun openRows(found: List<AppEntry>): List<Suggestion.App> {
        val ids = twinIds(found)
        val open = !CommandsOff.isOff("open", CommandsOff.off(config))
        return found.map { app ->
            Suggestion.App(app, line = if (open) "open ${argFor(app, ids)}" else AppCommands.nameOf(app.label, app.pkg))
        }
    }

    /**
     * Two apps with the same name in one profile would complete to the same line, and the command
     * could reach only the first. So each one is named by its package (or package/activity) instead:
     * these are the ones of [found].
     */
    private fun twinIds(found: List<AppEntry>): Map<AppEntry, String> {
        val twins =
            found.groupBy { it.label.lowercase() to it.profile.kind }.values.filter { it.size > 1 }
        return twins.flatMap { group ->
            val packages = group.groupingBy { it.pkg }.eachCount()
            group.map { it to if (packages.getValue(it.pkg) > 1) it.component.flattenToShortString() else it.pkg }
        }.toMap()
    }

    /** How a command names [app], so that it finds this one: its name, or its id among [ids], and its profile's flag. */
    private fun argFor(app: AppEntry, ids: Map<AppEntry, String>): String =
        (ids[app] ?: AppCommands.nameOf(app.label, app.pkg)) + flagFor(app)

    /** [app]'s name, with its profile's tag when it isn't personal: `Gmail [W]`. */
    private fun tagged(app: AppEntry): String =
        app.label + tagOf(app)

    /** The tag of [app]'s profile after a name, ` [W]`; empty for a personal app. */
    private fun tagOf(app: AppEntry): String =
        if (app.profile.kind == ProfileKind.PERSONAL) "" else " [${app.profile.kind.tag}]"

    /** The activities of the last app, so typing after `activity settings ` doesn't ask the system on every key. */
    @Volatile
    private var activityCache: Pair<String, List<ActivityItem>>? = null

    /**
     * `activity set` offers apps (personal profile only). After the app's name and a space,
     * `activity settings wi` offers the app's activities that match.
     */
    private fun activitySuggestions(head: String, parts: List<String>): List<Suggestion> {
        val words = parts.drop(1).filter { it.isNotEmpty() && !it.startsWith("-") }
        if (words.isEmpty()) return emptyList()
        fun appRows() = appsRepo.search(words.joinToString(" "), ProfileKind.PERSONAL).take(cap)
            .map {
                Suggestion.Completion(
                    it.label,
                    "$head ${ActivityCommands.appToken(context, it)} ",
                    app = it
                )
            }
        val (appName, name) = ActivityMatch.split(words) {
            appsRepo.searchRanked(
                it,
                ProfileKind.PERSONAL
            ).firstOrNull()?.second
        }
            ?: return appRows()
        // Still typing the app's name.
        if (name.isEmpty() && parts.last().isNotEmpty()) return appRows()
        val app = appsRepo.search(appName, ProfileKind.PERSONAL).firstOrNull() ?: return emptyList()
        val items = activityCache?.takeIf { it.first == app.key }?.second ?: run {
            // An app can have hundreds of activities, each with a label to load: rows come when they're read.
            loadSoon("activities ${app.key}") {
                activityCache = app.key to ActivityCommands.activities(context, app)
            }
            return emptyList()
        }
        val shown =
            if (name.isEmpty()) items else when (val found = ActivityMatch.find(items, name)) {
                is ActivityMatch.Found.One -> listOf(found.item)
                is ActivityMatch.Found.Many -> found.items
                ActivityMatch.Found.None -> emptyList()
            }
        return shown.take(cap).map { item ->
            val itemName = ActivityMatch.nameFor(item, items)
            Suggestion.Completion(
                "${app.label} › ${item.label}",
                "$head ${ActivityCommands.appToken(context, app, itemName)} $itemName",
                app = app
            )
        }
    }

    /** The shortcut labels of the last app, so typing after `open maps:` doesn't ask the system on every key. */
    @Volatile
    private var shortcutCache: Pair<String, List<String>>? = null

    private var contactsLoadRequested = false

    /** `open maps:` → offers that app's launcher shortcuts, without those whose label a line can't hold ([shortcutReads]). */
    private fun shortcutSuggestions(head: String, arg: String): List<Suggestion> {
        val app =
            appsRepo.search(arg.substringBefore(':').trim()).firstOrNull() ?: return emptyList()
        val labels = shortcutCache?.takeIf { it.first == app.key }?.second ?: run {
            loadSoon("shortcuts ${app.key}") {
                shortcutCache = app.key to appsRepo.shortcuts(app)
                    .mapNotNull { (it.shortLabel ?: it.longLabel)?.toString() }.distinct()
            }
            return emptyList()
        }
        val wanted = arg.substringAfter(':').trim()
        val name = AppCommands.nameOf(app.label, app.pkg)
        return labels.filter { it.contains(wanted, ignoreCase = true) && shortcutReads(name, it) }.take(cap)
            .map {
                Suggestion.Completion(
                    "${app.label} › $it",
                    "$head $name:$it" + flagFor(app),
                    app = app
                )
            }
    }

    /**
     * Contact suggestions:
     * - `call ` lists favorites first, then everyone. Typing narrows the list by name or number.
     * - A name with several numbers gets one row per number, and completes to the number. So each
     *   row is different and dials the number it shows.
     * - `sms` always completes to the number, because its first word is the recipient.
     * - A name that a line can't hold completes to the number too ([contactTarget]).
     */
    private fun contactSuggestions(
        cmd: String,
        head: String,
        parts: List<String>
    ): List<Suggestion> {
        val repo = com.mtwabpin.kolahal.contacts.ContactsRepository.get(context)
        if (!repo.picker && !repo.hasPermission()) return listOf(
            Suggestion.Completion(
                "Allow contacts access",
                "allow contacts",
                icon = R.drawable.ic_person
            )
        )
        // `contacts --forget <name>`: offer the names picked before.
        if (repo.picker && cmd == "contacts" && parts.getOrNull(1) == "--forget") {
            val q = parts.drop(2).joinToString(" ")
            return (if (q.isBlank()) repo.contacts.value else repo.search(q, cap)).map { it.name }
                .distinct().filter { CommandParsing.readsBack("contacts", "--forget $it") }.take(cap)
                .map {
                    Suggestion.Completion(
                        it,
                        "$head --forget $it",
                        icon = R.drawable.ic_person
                    )
                }
        }
        val sms = cmd == "sms"
        // `sms <number> hello…`: the recipient is complete, and the rest is the message.
        if (sms && parts.size > 2 && com.mtwabpin.kolahal.contacts.ContactsRepository.looksLikeNumber(
                parts[1]
            )
        ) return emptyList()
        val query = parts.drop(1).joinToString(" ")
        val all = repo.contacts.value
        // Access may be allowed after start (e.g. from system settings). Load now. [contacts] triggers a recomposition when done.
        if (all.isEmpty() && !contactsLoadRequested) {
            contactsLoadRequested = true; repo.refresh()
        }
        val list = if (query.isBlank()) all.take(cap) else repo.search(query, cap)
        val numbersPerName = numbersPerName(all)
        // The Play build knows only the contacts picked before. So the last row opens the picker.
        val pick = if (repo.picker) Suggestion.Completion(
            "Pick a contact",
            cmd,
            icon = R.drawable.ic_person,
            help = "Enter opens Android's contact picker"
        ) else null
        return list.mapNotNull { c ->
            val shared = (numbersPerName[c.name.lowercase()] ?: 1) > 1
            val target = contactTarget(cmd, c.name, c.number, shared) ?: return@mapNotNull null
            val label =
                (if (c.starred) "★ " else "") + c.name + if (shared) " · ${c.label} ${c.number}" else ""
            Suggestion.Completion(
                label,
                "$head $target" + if (sms) " " else "",
                icon = R.drawable.ic_person
            )
        } + listOfNotNull(pick)
    }

    /** The flag that picks [app]'s profile; for a personal app, only when another profile has the same app. */
    private fun flagFor(app: AppEntry) = when (app.profile.kind) {
        ProfileKind.PERSONAL -> if (appsRepo.apps.value.any { it.pkg == app.pkg && it.profile.kind != ProfileKind.PERSONAL }) " -p" else ""
        else -> " " + app.profile.kind.flag
    }

    private fun productivitySuggestions(
        cmd: String,
        head: String,
        parts: List<String>
    ): List<Suggestion> {
        // `todo Done 1` too: these commands read their words themselves, in any case.
        val sub = parts.getOrNull(1).orEmpty().lowercase()
        fun subs(list: List<String>) = if (parts.size == 2) {
            list.filter { it.starts(sub) }.map { Suggestion.Completion(it, "$head $it ") }
        } else emptyList()

        // `todo done ` → the open items, by their list number (the one that `todo` shows). [several]: the command
        // takes more than one, and each place offers those that aren't typed yet (`todo done 1 `).
        fun items(labels: List<Pair<Int, String>>, icon: Int, several: Boolean = false) = if (parts.size == 3 || several && parts.size > 3) {
            val named = parts.subList(2, parts.size - 1)
            val typed = parts.last()
            labels.filter { (n, text) ->
                n.toString() !in named && (typed.isEmpty() || n.toString().startsWith(typed) || text.contains(typed, ignoreCase = true))
            }
                .take(cap).map { (n, text) ->
                    Suggestion.Completion(
                        "$n. $text",
                        (listOf(head, sub) + named + "$n").joinToString(" "),
                        icon = icon
                    )
                }
        } else emptyList()

        val numberedTodos = data.todos.mapIndexed { i, t -> i + 1 to t }
        return when (cmd) {
            "todo" -> when (sub) {
                "done", "toggle", "due", "tag" -> items(numberedTodos.filter { !it.second.done }
                    .map { it.first to it.second.text }, R.drawable.ic_check, several = sub == "done" || sub == "toggle")

                "undo" -> items(numberedTodos.filter { it.second.done }
                    .map { it.first to it.second.text }, R.drawable.ic_check, several = true)

                "rm", "edit" -> items(
                    numberedTodos.map { it.first to it.second.text },
                    R.drawable.ic_check,
                    several = sub == "rm",
                )

                "pin", "unpin" -> items(numberedTodos.filter { !it.second.done && it.second.pinned == (sub == "unpin") }
                    .map { it.first to it.second.text }, R.drawable.ic_check, several = true)

                "untag" -> items(numberedTodos.filter { it.second.tags.isNotEmpty() }
                    .map { it.first to it.second.text }, R.drawable.ic_check)

                else -> subs(ProductivityCommands.TODO_SUBCOMMANDS)
            }

            "notes" -> if (sub == "rm") items(
                data.notes.mapIndexed { i, n -> i + 1 to n.text },
                R.drawable.ic_edit,
                several = true,
            ) else subs(ProductivityCommands.NOTES_SUBCOMMANDS)

            "remind" -> when {
                sub == "rm" -> items(
                    data.reminders.mapIndexed { i, r -> i + 1 to r.text },
                    R.drawable.ic_alarm,
                    several = true,
                )

                parts.size == 2 -> (listOf("rm", "every", "past") + listOf(
                    "10m",
                    "30m",
                    "1h",
                    "tomorrow 9:00"
                ))
                    .filter { it.starts(sub) }.map { Suggestion.Completion(it, "$head $it ") }

                // The history: `remind past clear`, `remind past rm <n>`.
                sub == "past" && parts.size == 3 -> listOf("clear", "rm")
                    .filter { it.starts(parts[2]) }
                    .map { Suggestion.Completion(it, "$head past $it ") }

                sub == "every" && parts.size == 3 -> listOf(
                    "day",
                    "weekday",
                    "weekend",
                    "mon",
                    "tue",
                    "wed",
                    "thu",
                    "fri",
                    "sat",
                    "sun",
                    "month",
                    "year"
                )
                    .filter { it.starts(parts[2]) }
                    .map { Suggestion.Completion(it, "$head every $it ") }

                else -> emptyList()
            }

            "timer" -> if (parts.size == 2) listOf("5m", "10m", "15m", "25m", "1h")
                .filter { it.starts(sub) }
                .map { Suggestion.Completion(it, "$head $it ") } else emptyList()

            "agenda" -> if (parts.size == 2) listOf("1", "3", "7", "14", "31")
                .filter { it.starts(sub) }.map {
                    Suggestion.Completion(
                        if (it == "1") "today" else "$it days",
                        "$head $it"
                    )
                } + listOf("tomorrow", "week", "next week", "weekend").filter { it.starts(sub) }.map { Suggestion.Completion(it, "$head $it") } else emptyList()

            else -> emptyList()
        }
    }

    companion object {
        /** The words after `data`. */
        private val DATA_WORDS = listOf("today", "yesterday", "week", "month")

        /** The most app shortcuts among the suggestions: the apps matter more. */
        private const val SHORTCUT_ROWS = 3

        /** Profile flags typed after an app name (`-w`, `-p`). They are removed before searching. */
        private val FLAGS = Regex("\\s-\\w+")

        /** Commands that act on the best match for the app name typed after them. Their first row shows that match. */
        private val PICK_BEST_APP =
            setOf("open", "info", "uninstall", "hide", "shortcuts", "pin", "unpin", "unhide")

        /**
         * Commands that change an app's state. Their earlier lines aren't offered again: `hide Maps` from
         * history would offer an app that is hidden already. The rows offer only the apps each can change.
         */
        private val APP_STATE = setOf("hide", "unhide", "pin", "unpin")

        /** The apps after `open ` that come before the earlier lines. */
        private const val NEAR_APPS = 3

        /** `feed <sub> <id>`: the subcommands that take a feed. */
        private val FEED_ID_SUBCOMMANDS = setOf(
            "rm",
            "remove",
            "delete",
            "url",
            "read",
            "all",
            "open",
            "notify",
            "history",
            "every",
            "tag",
            "untag",
            "fetch",
            "refresh",
            "on",
            "off"
        )

        /** `script <sub>`: the subcommands that take no script name. */
        private val SCRIPT_NO_NAME =
            setOf("ls", "list", "sources", "triggers", "dir", "export", "import", "new")

        /**
         * Commands whose first argument is only one of the words of their usage line: Enter takes the one that
         * fits what is typed ([enterLine]). `volume` and `brightness` also take a number, which is never a guess.
         * `update` is left out: it downloads and installs. `dnd` has a branch of its own (never `none`).
         */
        private val USAGE_WORDS_ONLY = setOf(
            "apps", "api", "private", "work", "scramble", "setup", SkillText.NAME,
            "media", "torch", "rotate", "ring", "volume", "brightness",
        )

        /**
         * Other words the device controls take besides their usage line's ([com.mtwabpin.kolahal.commands.ControlArgs],
         * [com.mtwabpin.kolahal.control.Dnd.filterOf]). They count when only one word may fit, but are never
         * picked: `ring s` is `silent` or `sound`, so nothing.
         */
        private val CONTROL_SPELLINGS = mapOf(
            "media" to listOf("status", "now", "pp", "skip", "previous", "back"),
            "torch" to listOf("toggle", "true", "false", "yes", "no"),
            "rotate" to listOf("toggle", "true", "false", "yes", "no"),
            "volume" to listOf("louder", "quieter"),
            "brightness" to listOf("adaptive"),
            "ring" to listOf("on", "sound", "vib", "off", "mute"),
            "dnd" to listOf("toggle", "priority", "total", "silence"),
        )

        /** Other spellings `script` takes for its subcommands ([ScriptCommands.SUBCOMMANDS]): they count, but aren't picked. */
        private val SCRIPT_SPELLINGS = listOf(
            "list", "events", "folder", "install", "enable", "disable", "remove", "delete", "rename", "show", "option", "options", "secrets",
        )

        /** How long `mute <app>` offers. Any other time is typed. */
        private val MUTE_TIMES = listOf("30m", "1h", "2h", "8h", "tomorrow")

        /** `config <sub>`: the subcommands that take several keys and no value. */
        private val CONFIG_SEVERAL = setOf("get", "reset")

        /** Timer intervals offered for `script every`. `feed every` gets the same, without "off". */
        private val INTERVALS = listOf("15m", "30m", "1h", "2h", "6h", "12h", "1d", "off")

        /**
         * Matches an earlier line that named an item by its list number, `gui todo 2` too. It is not
         * offered again, because the numbers may have changed.
         */
        private val STALE_NUMBERED = Regex(
            "^(todo (${ProductivityCommands.TODO_NUMBERED.joinToString("|")})" +
                "|notes (${ProductivityCommands.NOTES_NUMBERED.joinToString("|")})" +
                "|remind (${ProductivityCommands.REMIND_NUMBERED.joinToString("|")})" +
                "|when (${WhenCommands.NUMBERED.joinToString("|")})" +
                "|gui todo" +
                "|feed (rm|remove|delete|read|all|open|notify|history|every|tag|untag|fetch|refresh|on|off)) #?\\d+.*",
            RegexOption.IGNORE_CASE
        )

        /** A line that still needs an item's number: `todo done`. */
        private val NEEDS_NUMBER = Regex(
            "^(todo (${ProductivityCommands.TODO_NUMBERED.joinToString("|")})" +
                "|notes (${ProductivityCommands.NOTES_NUMBERED.joinToString("|")})" +
                "|remind (${ProductivityCommands.REMIND_NUMBERED.joinToString("|")})" +
                "|when (${WhenCommands.NUMBERED.joinToString("|")}))$",
            RegexOption.IGNORE_CASE
        )

        /**
         * Whether `open <app>:<label>` starts the shortcut [label] as one command. An app writes the labels of its
         * shortcuts: one with `&&` or a filter (`| head`) would run a part of itself, and a word like `-w` picks a profile.
         */
        internal fun shortcutReads(app: String, label: String): Boolean {
            val words = "$app:$label"
            return CommandParsing.readsBack("open", words) && CommandParsing.withoutFlags(words.split(' ')) == words &&
                    StyledText.strip(label) == label
        }

        /**
         * How a line of [command] (`call`, `sms` or `contacts`) names a contact: by [name], or by [number] for `sms` and,
         * except in `contacts`, for a name with several numbers ([shared]). By the number too when the name doesn't read
         * back as one command (`Mom && Dad`). Null when neither does.
         */
        internal fun contactTarget(command: String, name: String, number: String, shared: Boolean): String? {
            val byNumber = if (command == "sms") number.filterNot { it.isWhitespace() }
            else number.trim().replace(Regex("\\s+"), " ")
            return (if (command == "sms" || (shared && command != "contacts")) listOf(byNumber) else listOf(name, byNumber))
                .firstOrNull { it.isNotEmpty() && CommandParsing.readsBack(command, it) }
        }

        /** Whether [line], from the history, named an item by its list number ([STALE_NUMBERED]). */
        internal fun staleNumbered(line: String): Boolean = STALE_NUMBERED.matches(line)
    }
}

/**
 * What was read for each name at one version of where it is read from: one read at another version is
 * left out, and a newer version forgets the rest. Any thread.
 */
internal class ReadAtVersion<T : Any> {
    private class At<T>(val version: Int, val byName: Map<String, T>)

    @Volatile
    private var at = At<T>(Int.MIN_VALUE, emptyMap())

    /** What was read for [name] at [version], or null. */
    fun get(version: Int, name: String): T? = at.takeIf { it.version == version }?.byName?.get(name)

    /** [value] was read for [name] at [version]. */
    @Synchronized
    fun put(version: Int, name: String, value: T) {
        val now = at
        if (version < now.version) return
        at = At(version, (if (now.version == version) now.byName else emptyMap()) + (name to value))
    }
}

/** Where the words after an earlier line's command start: after its first word, or after `=`. */
internal fun afterCommand(line: String): Int =
    if (line.startsWith('=')) 1 else line.indexOf(' ').let { if (it < 0) line.length else it + 1 }
