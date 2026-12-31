// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.net.Uri
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.ProfileMemory
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Backup.Companion.REVIEW
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.KeptInternet
import com.mtwabpin.kolahal.script.LibraryTakeover
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptImport
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderUpdates
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.widgets.ShaderUses
import com.mtwabpin.kolahal.widgets.Shortcuts

/**
 * One file with everything a user customizes: settings, aliases, hidden/renamed apps and
 * all scripts (code + timers). It is written and read through the Storage Access Framework, so it
 * can be kept on a computer, edited there, and imported again.
 *
 * The file is a zip ([BackupZip]): the JSON below as `kolahal.json`, and the plugins' databases as they are. Kolahal
 * 1.12 and older wrote the JSON alone, and [import] still takes it.
 *
 * ```
 * { "kolahal": 3,
 *   "app":     91,                                            // the version code of the Kolahal that wrote it; none before 1.22
 *   "config":  { "theme.name": "gruvbox", ... },          // only changed settings
 *   "aliases": { "m": "open maps", "gg": "gui " },
 *   "eagerAliases": [ "gg" ],                                // the aliases that expand as their name is typed
 *   "apps":    { "hidden": ["<component>#<user>"], "labels": { "<component>#<user>": "Name" }, "pinned": [...] },
 *   "scripts": [ { "name": "hn", "lang": "lua", "code": "...", "every": 30,
 *                  "at": ["08:00"], "notify": true, "enabled": true, "widget": true, "page": true,
 *                  "access": { "header": false },                         // only "false" is restored
 *                  "keepsInternet": false,                                // [KeptInternet]; none in a backup of 1.15.0 or older
 *                  "shaders": { "rings": "..." } } ],                     // only for a plugin that brought some
 *   "data":    { ... },                                     // everything else: [FullBackup]
 *   "font":    { "name": "...", "base64": "..." },          // an imported terminal font
 *   "widgets": [ ... ],                                     // so the app can offer to add them again
 *   "widgetPages": [ { "page": "panel:2", "name": "Work" } ],          // the widgets pages, in order
 *   "widgetIds": { "habit": 3 },                                       // the highest further widget id each script had
 *   "themes":  { "mine": { "background": "#0B0D0B", ... } },    // made in the theme builder
 *   "scriptSources": [ "https://owner.github.io/name/index.json" ],    // added to Get plugins
 *   "shaders": [ { "name": "glow", "code": "..." } ],                 // the user's own .agsl files, and those in use
 *   "sharedShaders": [ "pond" ],                            // the others, fetched from kolahal-scripts again ([shaderSections])
 *   "shaderImages": [ { "shader": "photo-frame", "image": "photo", "base64": "..." } ],    // photos picked for shaders
 *   "damaged": true }                                       // only when made while a damaged database is set aside ([DAMAGED])
 * ```
 */
class Backup(private val context: Context) {
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val scripts = ScriptRepository.get(context)

    /**
     * What [export] saved: how many plugins, how many of their databases, and the plugins whose database couldn't be
     * copied. [damaged]: it is without what was in a damaged database ([DamagedDb.held]).
     */
    class Exported(val plugins: Int, val databases: Int, val leftOut: List<String>, val damaged: Boolean)

    /** Writes the backup to [uri]. It is made whole on the phone first, so a failure to make it leaves [uri] as it was. */
    fun export(uri: Uri): Exported = BackupZip.make(context) { file, made ->
        Files.writeFile(context, uri, file)
        Exported(scripts.all().size, made.parts.count { it.name != BackupZip.JSON }, made.leftOut, DamagedDb.held(context))
    }

    /** The backup's JSON, without the plugins' databases. Throws when it's too big to import again. */
    internal fun text(): String = settled(::textNow)

    /**
     * When the text would be too large, the feed items you read and didn't save go in without their summaries. The items
     * themselves always do: one that is missing after a restore would come back from its feed as new.
     */
    private fun textNow(): String {
        val most = Files.MAX_BACKUP_BYTES.toLong()
        var data: Map<String, Any?>? = null
        try {
            val all = everything().also { data = it }
            if (BackupSize.of(all) < most) {
                val text = try {
                    Json.stringify(all)
                } catch (_: OutOfMemoryError) {
                    null
                }
                if (text != null && utf8Size(text) < most) return text
            }
            FullBackup.dropReadSummaries(all)
            // The text of a backup far too large may be more than the phone has memory for. Near the limit, only the text tells.
            val about = BackupSize.of(all)
            if (about >= most + most / 4) throw tooLarge(about, all)
            val text = Json.stringify(all)
            val size = utf8Size(text)
            if (size >= most) throw tooLarge(size, all)
            return text
        } catch (_: OutOfMemoryError) {
            throw TooBig("there isn't enough memory on the phone to make the backup\n" + BackupSize.hint(data))
        }
    }

    private fun tooLarge(size: Long, data: Map<String, Any?>) = TooBig(
        "the backup would be ${size / (1024 * 1024)} MB, more than the ${Files.MAX_BACKUP_BYTES / (1024 * 1024)} MB import limit\n" +
                BackupSize.hint(data)
    )

    /** What [text] holds, by its keys. */
    private fun everything(): Map<String, Any?> {
        val all = scripts.all()
        val isPrivate = ProfileMemory.privateCheck(context)
        // The photos picked for shaders ([ShaderImages]), as their files hold them.
        val photos = ShaderImages.all(context).mapNotNull { saved ->
            runCatching { saved.file.readBytes() }.getOrNull()?.let {
                mapOf(
                    "shader" to saved.shader, "image" to saved.image,
                    "base64" to android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP),
                )
            }
        }
        return mapOf(
            "kolahal" to VERSION,
            "app" to BuildConfig.VERSION_CODE,
            "config" to Keys.ALL.filterNot(config::isDefault)
                .associate { it.key to config.display(it) },
            "aliases" to prefs.aliases(),
            "eagerAliases" to prefs.eagerAliases().sorted(),
            "apps" to mapOf(
                "hidden" to prefs.hiddenKeys().filterNot { FullBackup.isPrivateApp(it, isPrivate) },
                "labels" to prefs.labels().filterKeys { !FullBackup.isPrivateApp(it, isPrivate) },
                "pinned" to prefs.pinned().filterNot { FullBackup.isPrivateApp(it, isPrivate) },
            ),
            "scripts" to all.map {
                mapOf(
                    "name" to it.name,
                    "lang" to it.lang.ext,
                    "code" to it.code,
                    "every" to it.intervalMin,
                    "at" to it.atTimes,
                    "notify" to it.notify,
                    "enabled" to it.enabled,
                    // Its widget and page switches ([com.mtwabpin.kolahal.script.PluginParts]).
                    "widget" to it.widgetOn,
                    "page" to it.pageOn,
                    // Only what you switched off. What a script may use must be allowed on each phone.
                    "access" to it.access.filterValues { allowed -> !allowed } - com.mtwabpin.kolahal.script.PluginParts.KEYS,
                    KeptInternet.KEY to it.keepsInternet,
                ) + PluginPack.saved(context, it.name)
            },
            // Everything else: todos, notes, reminders, feeds, script stores, log and history.
            "data" to FullBackup.export(context),
            // An imported terminal font travels with the backup (base64; imports are capped at 10 MB).
            "font" to FontFiles.customFile(context)?.let { f ->
                mapOf(
                    "name" to f.name,
                    "base64" to android.util.Base64.encodeToString(
                        f.readBytes(),
                        android.util.Base64.NO_WRAP
                    )
                )
            },
            // Widget ids can't move between devices. The list lets the Widgets page offer "Add again".
            "widgets" to runCatching {
                val isPrivate = com.mtwabpin.kolahal.apps.ProfileMemory.privateCheck(context)
                com.mtwabpin.kolahal.widgets.WidgetHost.get(context).exportWidgets().filterNot { privateWidget(it, isPrivate) }
            }.getOrDefault(emptyList()),
            // The widgets pages, in order, with their names. A widget's "location" says its page.
            "widgetPages" to runCatching {
                com.mtwabpin.kolahal.widgets.WidgetHost.get(context).exportPages()
            }.getOrDefault(emptyList()),
            // The highest further widget id each script had: what a script stored for a removed one comes back in "data".
            "widgetIds" to runCatching {
                com.mtwabpin.kolahal.widgets.WidgetHost.get(context).exportGiven()
            }.getOrDefault(emptyMap()),
            // Themes made in the theme builder: the name, mapped to colors by role as "#RRGGBB".
            "themes" to CustomThemes.themes.value.mapValues { (_, colors) ->
                colors.mapValues {
                    CustomThemes.hex(
                        it.value
                    )
                }
            },
            // The sources added to Get plugins, by address. Their lists aren't kept: they are read again.
            "scriptSources" to ScriptCatalog(context).added(),
            "shaderImages" to photos,
            // Where the installed shaders came from is in "data", as for scripts.
        ) + shaderSections(savedShaders()) +
            // Asked last: whatever was read above from an empty database, this knows.
            (if (DamagedDb.held(context)) mapOf<String, Any?>(DAMAGED to true) else emptyMap<String, Any?>())
    }

    /**
     * The shaders, by name: each with its code when that is nowhere else (the user's own, an edited one), when it is from
     * a source the user added, or when it is in use, so it is there at once after a restore. The others can be fetched from
     * kolahal-scripts again, and have null: they would be over 1 MB with all installed, so only their names are kept.
     */
    private fun savedShaders(): Map<String, String?> {
        val store = ShaderStore(context)
        val used = ShaderUses.now(context).keys
        return Shaders.names.mapNotNull { name ->
            val code = Shaders.source(context, name) ?: return@mapNotNull null
            val again = name !in used && store.origin(name)?.let { it.source == ScriptCatalog.SOURCE && it.isCode(code) } == true
            name to code.takeUnless { again }
        }.toMap()
    }

    /** A backup bigger than an import accepts, or than the phone has memory for. What [BackupSize.hint] says fixes it; another folder doesn't. */
    class TooBig(message: String) : IllegalStateException(message)

    /**
     * A restore that failed after it began to replace what is on the phone: some of it is the file's now, and what is
     * kept in memory no longer fits it. The app must start again.
     */
    class StoppedPartway(cause: Throwable) : Exception(cause.message ?: cause.javaClass.simpleName, cause)

    data class Result(
        val settings: Int,
        val aliases: Int,
        val scripts: Int,
        val disabled: Int,
        val skipped: List<String>,
        /** Rows restored from the raw data section (0 for older backups that hold only settings). */
        val restored: Int = 0,
        val full: Boolean = false,
        /**
         * What from the file is worth a look: where searches go, what gestures and taps on the header run
         * ([REVIEW_SETTINGS]), aliases that run code or change settings, the commands behind the Shortcuts widget's buttons, and new sources of Get plugins.
         */
        val review: List<String> = emptyList(),
        /** The file is from a newer Kolahal ([isNewer]). What this version doesn't know was skipped. */
        val newer: Boolean = false,
        /** The shaders the file brought. */
        val shaders: Int = 0,
        /** The plugins' databases put in place. Those that weren't are in [skipped]. */
        val databases: Int = 0,
        /** The file was made while a damaged database was set aside, so it is without what was in that ([DAMAGED]). */
        val damaged: Boolean = false,
    )

    /**
     * What a backup file says of itself, for the question before it is restored ([look]).
     * - [made]: when it was made, or null when the file doesn't tell.
     * - [full]: it has the todos, notes and the rest, not only settings and plugins.
     * - [damaged]: as in [Result].
     */
    data class About(val made: Long?, val full: Boolean, val damaged: Boolean)

    /** Reads what the backup at [uri] is, and changes nothing. A file that isn't one fails here as it does in [import]. */
    fun look(uri: Uri): About = BackupZip.work(context) { folder ->
        val file = open(uri).use { BackupZip.read(it, folder, check = null) }
        about(rootOf(file.text), file.made)
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("can't open the file")

    /**
     * Imports the file at [uri], a zip or an older JSON. All of it is read and checked, the databases too, before
     * anything here changes. Throws [StoppedPartway] when it fails after a full restore began.
     *
     * No backup is made while it runs ([settled]). [restarts]: the caller starts Kolahal again after a full restore, and no
     * backup is made until then either.
     *
     * A full restore also ends what a damaged database holds back ([DamagedDb.startOver]), but not one from a file that is
     * without the same ([Result.damaged]): the older backups and plugin databases are still the only ones with it.
     */
    fun import(uri: Uri, restarts: Boolean = false): Result = BackupZip.work(context) { folder ->
        val file = open(uri).use { BackupZip.read(it, folder, check = PluginDb::check) }
        synchronized(lock) {
            try {
                restoreFrom(file).also {
                    if (!it.full) return@also
                    awaitsRestart = restarts
                    if (it.damaged) return@also
                    // Left as it was when the mark can't be written: then nothing old is deleted, and the restore is still done.
                    runCatching { DamagedDb.startOver(context) }
                }
            } catch (e: StoppedPartway) {
                awaitsRestart = restarts
                throw e
            }
        }
    }

    private fun restoreFrom(file: BackupZip.Read): Result {
        val root = rootOf(file.text)
        // Asked before anything is replaced. The databases of the plugins are on the phone by now, and are only moved.
        if (root["data"] is Map<*, *>) roomFor(utf8Size(file.text)).let { needs ->
            if (context.filesDir.usableSpace < needs) throw java.io.IOException(
                "${Saving.FULL}\nThis backup needs ${needs / (1024 * 1024)} MB free\nNothing on the phone changed"
            )
        }
        return try {
            if (root["data"] is Map<*, *>) ImportMark.during(context) { restore(root, file) } else restore(root, file)
        } catch (e: Throwable) {
            if (root["data"] !is Map<*, *>) throw e
            // The log's marks may be the file's while its lines aren't, or the other way: none may hide the next lines.
            runCatching { LogRepository.get(context).let { it.marks.restored(it.maxId()) } }
            throw StoppedPartway(e)
        }
    }

    private fun restore(root: Map<*, *>, file: BackupZip.Read): Result {
        // A newer format still imports as far as this version understands it: unknown settings, columns and
        // sections are skipped. The result says so, rather than refusing the whole file.
        val newer = isNewer(root)
        val skipped = ArrayList<String>()

        // The Shortcuts widget's list as it is before the file's data replaces it. What the file brings is listed for a look below.
        val shortcutsBefore = runCatching { Shortcuts.read(context) }.getOrDefault(emptyList())
        // And your rules, which run by themselves.
        val rulesBefore = RuleStore.get(context).all()

        // Raw data first, so the readable sections below (which people edit by hand) win.
        val data = root["data"] as? Map<*, *>
        var restored = data?.let { FullBackup.importRaw(context, it, skipped) } ?: 0
        // Where the file's shaders came from. Each one's is recorded with it below; the shaders here keep theirs.
        val store = ShaderStore(context)
        val records = data?.let(store::recordsIn)

        // Themes before settings, because `theme.name` may name one of them.
        (root["themes"] as? Map<*, *>)?.forEach { (name, roles) ->
            val colors = (roles as? Map<*, *>)?.entries?.mapNotNull { (role, hex) ->
                hex?.toString()?.let(CustomThemes::parseHex)?.let { role.toString() to it }
            }?.toMap()?.filterKeys(CustomThemes::isKey)
            val n = name?.toString()?.lowercase()
            if (n != null && CustomThemes.NAME.matches(n) && n !in Keys.BUILT_IN_THEMES && colors != null && CustomThemes.complete(
                    colors
                ) != null
            ) {
                CustomThemes.save(context, n, colors)
            } else skipped += "theme $name"
        }

        // The shaders' parameters came with the stores.
        ShaderParams.load(context)
        ShaderWords.load(context)
        WallpaperChoice.load(context)
        RuleStore.get(context).reload()
        // Shaders before settings too: `screen.shader` may name one of them.
        var shaders = 0
        // Those that came with their code, and those that are fetched from kolahal-scripts ([ShaderStore.wanted]).
        val withCode = HashSet<String>()
        val wanted = LinkedHashSet(data?.let(store::wantedIn).orEmpty())
        (root[SHARED_SHADERS] as? List<*>)?.mapNotNull { it?.toString() }?.filterTo(wanted, ShaderCatalog::valid)
        (root["shaders"] as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach { m ->
            val name = m["name"]?.toString().orEmpty()
            val code = m["code"] as? String
            when {
                code != null && runCatching {
                    if (records == null) Shaders.save(context, name, code) else store.restore(name, code, records[name])
                }.isSuccess -> {
                    withCode += name
                    shaders++
                }

                else -> skipped += "shader $name"
            }
        }
        // One whose name the user's own shader has stays among them: a line then says that it didn't come.
        wanted -= withCode
        store.want(store.wanted() + wanted)
        if (wanted.isNotEmpty()) {
            store.absences = emptyMap()
            ShaderUpdates.again()
        }
        // Their photos, after them. One that isn't a picture, or whose names can't be a photo's, is skipped.
        (root["shaderImages"] as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach { m ->
            val shader = m["shader"]?.toString().orEmpty()
            val image = m["image"]?.toString().orEmpty()
            val bytes = (m["base64"] as? String)?.let { runCatching { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }.getOrNull() }
            if (bytes == null || !ShaderImages.restore(context, shader, image, bytes)) skipped += "photo $image of shader $shader"
        }

        var settings = 0
        // An older backup can hold a setting in an earlier form (Keys.migrate).
        val savedConfig = (root["config"] as? Map<*, *>)?.entries?.mapNotNull { (k, v) ->
            if (k != null && v != null) k.toString().lowercase() to v.toString() else null
        }?.toMap()
        // widgets.agenda-days, from before the Agenda card kept its own days, goes onto the Agenda card below.
        val agendaDays = savedConfig?.get(com.mtwabpin.kolahal.widgets.AgendaDays.OLD_KEY)
        // From 1.25.0 (code 95) on, a screensaver called clock is a plugin of that name.
        val saversArePlugins = ((root["app"] as? Number)?.toInt() ?: 0) >= 95
        val restoredConfig = savedConfig?.minus(com.mtwabpin.kolahal.widgets.AgendaDays.OLD_KEY)?.let { Keys.migrate(it, saversArePlugins) }
        restoredConfig?.forEach { (k, v) ->
            val key = Keys.byName(k)
            when {
                key != null && config.set(key, v) -> settings++
                // One that isn't installed yet: it is on once it is.
                key == Keys.SCREEN_SHADER && ShaderCatalog.valid(v.lowercase()) -> {
                    config.keep(key, v.lowercase())
                    settings++
                }

                else -> skipped += "config $k"
            }
        }

        var aliases = 0
        // An older file has no list: its aliases are normal ones.
        val eager = (root["eagerAliases"] as? List<*>)?.mapNotNull { it?.toString() }?.toSet().orEmpty()
        (root["aliases"] as? Map<*, *>)?.forEach { (k, v) ->
            val name = k?.toString()
            when {
                name == null || v == null -> Unit
                // The same rule as `alias`: an alias must never hide a built-in command. One named after
                // a screen comes back: it works in the gui style, where that name is no command.
                name in TtyCommands.ALWAYS_RESERVED -> skipped += "alias $name (built-in command)"
                else -> {
                    prefs.setAlias(name, v.toString(), name in eager); aliases++
                }
            }
        }

        (root["apps"] as? Map<*, *>)?.let { apps ->
            (apps["hidden"] as? List<*>)?.forEach { prefs.setHidden(it.toString(), true) }
            (apps["labels"] as? Map<*, *>)?.forEach { (k, v) ->
                if (k != null) prefs.setLabel(
                    k.toString(),
                    v?.toString()
                )
            }
            // The raw data has pinned them in this order, but for an edited file. Pinned again, each would go behind the pins
            // of this phone's private space, which stay.
            val pinned = (apps["pinned"] as? List<*>)?.map { it.toString() }.orEmpty()
            if (prefs.pinned().filter { it in pinned } != pinned) pinned.forEach { prefs.setPinned(it, true) }
        }

        var count = 0
        var disabled = 0
        // One for this import: it keeps a later entry with the same name from switching the script on.
        val importer = ScriptImport(context)
        // The file's plugins that came in. Any other plugin here isn't the file's, whatever its name, and keeps its own data and database.
        val taken = HashSet<String>()
        // Where the file's plugins came from. Each one's is recorded with it; the other plugins here keep theirs.
        val catalog = ScriptCatalog(context)
        val origins = data?.let(catalog::recordsIn)
        (root["scripts"] as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach { m ->
            val name = m["name"]?.toString()?.lowercase()
            val lang = m["lang"]?.toString()?.let(ScriptLang::of)
            val code = m["code"]?.toString()
            // Your own scripts: a name that an app also has is kept (the script arrives switched off, as all do).
            if (name == null || lang == null || code == null || !ScriptImport.named(name)) {
                skipped += "plugin ${m["name"]}"
                return@forEach
            }
            // The entry holds the script's timers and switch. Access that was switched off travels with a
            // backup too; what a script may use is only allowed on this phone.
            // The files it brings. Without any in the backup, those here stay.
            val own = listOfNotNull(m["shaders"] as? Map<*, *>, m["web"] as? Map<*, *>)
            val files = PluginPack.read(own)
            val otherFiles = !files.isNullOrEmpty() && files != PluginPack.all(context, name).filterKeys { !PluginPack.isModule(it) }
            // Its modules are part of its code. A backup from before there were any has none.
            val savedModules = m["modules"] as? Map<*, *>
            val modules = savedModules?.let(PluginPack::readModules)
            // Before the plugin comes in, which forgets it when its files aren't those.
            val originHere = catalog.recorded(name)
            if (origins != null) catalog.record(name, origins[name])
            when (val outcome = importer.add(name, lang, code, settings = m, accessOff = true, keepsInternet = KeptInternet.fromBackup(m, code), otherFiles = otherFiles, modules = modules, partial = true)) {
                is ScriptImport.Outcome.Skipped -> {
                    catalog.record(name, originHere)
                    skipped += when (val why = outcome.why) {
                        is ScriptImport.Why.NeedsNewer -> "plugin $name (needs Kolahal ${why.version})"
                        is ScriptImport.Why.OtherLanguage -> "plugin $name (language differs)"
                        is ScriptImport.Why.MissingModules -> "plugin $name (${why.text})"
                        is ScriptImport.Why.CodeTooLarge -> "plugin $name (${ScriptImport.Why.CodeTooLarge.TEXT})"
                        is ScriptImport.Why.ModulesTooLarge -> "plugin $name (${ScriptImport.Why.ModulesTooLarge.TEXT})"
                    }
                }

                is ScriptImport.Outcome.Imported -> {
                    taken += name
                    // New or changed scripts from a backup arrive switched off. Review them before they run.
                    if (outcome.off) disabled++
                    if (outcome.timersFailed) skipped += "timers of plugin $name"
                    // Named also when the backup says nothing of them: the plugin can't run without.
                    if (outcome.missing.isNotEmpty()) skipped += "modules of plugin $name (${outcome.missing.joinToString()})"
                    else if (savedModules != null && modules == null) skipped += "modules of plugin $name"
                    if (own.isNotEmpty() && (files == null || !PluginPack.restore(context, name, files))) skipped += "files of plugin $name"
                    count++
                }
            }
        }
        // Now that they are in: their options, and only theirs.
        if (data != null) restored += FullBackup.importOptions(context, data, taken, skipped)
        (root["font"] as? Map<*, *>)?.let { font ->
            val name = font["name"]?.toString()?.takeIf { it in FontFiles.CUSTOM_FILES }
            val data = (font["base64"] as? String)?.let {
                runCatching {
                    android.util.Base64.decode(
                        it,
                        android.util.Base64.NO_WRAP
                    )
                }.getOrNull()
            }
            if (name != null && data != null && data.size <= 10 * 1024 * 1024) {
                runCatching { FontFiles.restore(FontFiles.dir(context), name, data) }.onFailure { skipped += "font" }
            } else skipped += "font"
        }
        // Sources of Get plugins that aren't here yet are added after the ones here, and listed for a look.
        val sourcesBefore = catalog.added().toSet()
        (root["scriptSources"] as? List<*>)?.let { catalog.restore(it, skipped) }
        val newSources =
            (catalog.added() - sourcesBefore).map { "plugin source ${ScriptSources.nameOf(it)}" }
        runCatching { com.mtwabpin.kolahal.widgets.WidgetHost.get(context).importGiven(root["widgetIds"] as? Map<*, *>) }
        (root["widgets"] as? List<*>)?.let { list ->
            @Suppress("UNCHECKED_CAST")
            runCatching {
                com.mtwabpin.kolahal.widgets.WidgetHost.get(context).importWidgets(
                    list.filterIsInstance<Map<String, Any?>>(),
                    (root["widgetPages"] as? List<*>).orEmpty().filterIsInstance<Map<String, Any?>>(),
                    agendaDays,
                )
            }
                .onSuccess { into ->
                    // These name the backup's pages by id, and the import can give a page another id here.
                    restoredConfig?.get(Keys.WIDGETS_START.key)?.let(Keys.WIDGETS_START::parse)
                        ?.let { config.set(Keys.WIDGETS_START, WidgetsStart.imported(it, into)) }
                    restoredConfig?.get(Keys.HOME_PAGES.key)?.let(Keys.HOME_PAGES::parse)
                        ?.let { config.set(Keys.HOME_PAGES, HomeOrder.imported(it, into)) }
                }
                .onFailure { skipped += "widgets" }
        }
        if (data != null) FullBackup.importScriptStores(context, data, taken, skipped)
        // A backup from 1.15 or older has plugins from the library that came with Kolahal then.
        Quietly.run(context, "Updating library plugins") { LibraryTakeover.run(context) }
        // The last thing replaced, and before the timers are set again below: a plugin's next run finds all of its data.
        val databases = putDatabases(file.databases, taken, skipped)
        skipped += file.leftOut
        if (data != null) {
            // The backup's reminders whose time has passed don't all go off now: Past, or their next time.
            Quietly.run(
                context,
                "Filing past reminders"
            ) { com.mtwabpin.kolahal.productivity.ReminderScheduler.passRestored(context) }
            // Home restarts after this and does them again; a failure is logged either way.
            Quietly.run(
                context,
                "Setting reminders again"
            ) { com.mtwabpin.kolahal.productivity.ReminderScheduler.rescheduleAll(context) }
            Quietly.run(
                context,
                "Scheduling feeds"
            ) { com.mtwabpin.kolahal.feeds.FeedScheduler.sync(context) }
            // What the file's plugins had stored is the backup's now, so the runs they set before it go, and each asks for its
            // folder again. Any other plugin here has what it stored, and keeps both.
            val ids = taken.mapNotNull { scripts.byName(it)?.id }
            Quietly.run(context, "Clearing the runs plugins set") { ids.forEach { com.mtwabpin.kolahal.script.PlannedRuns.forget(context, it) } }
            Quietly.run(context, "Clearing the folders plugins had") { ids.forEach { com.mtwabpin.kolahal.script.PluginFolders.clear(context, it) } }
            Quietly.run(context, "Scheduling plugins") { ScriptScheduler.syncAll(context) }
        }
        // A backup decides where searches go, what a gesture or a tap on the header runs and what an alias runs. List those worth a look:
        // the settings that aren't the defaults, and the aliases that run code or change settings, or press Enter as
        // their name is typed ([aliasReview]). An alias can have an app's name, so typing that name would run it.
        // (Read from the file, the eager names too: the raw data skips the cache.)
        val sensitiveAliases = aliasReview(Stores.ALIASES.open(context).all)
        // A button of the Shortcuts widget runs its command at one tap, as a gesture does. So every shortcut
        // that the file brought is listed, whatever it runs ([Shortcuts.review]).
        val shortcuts = Shortcuts.review(
            shortcutsBefore,
            runCatching { Shortcuts.read(context) }.getOrDefault(emptyList())
        )
        val review = REVIEW_SETTINGS
            .filterNot(config::isDefault)
            .map { "${it.key} = ${config.display(it)}" } +
                // A shader from the file draws over home at once.
                listOfNotNull(config[Keys.SCREEN_SHADER].takeIf { it in withCode && store.installedFrom(it) != ScriptCatalog.SOURCE }
                    ?.let { "${Keys.SCREEN_SHADER.key} = $it" }) +
                sensitiveAliases + RuleStore.review(rulesBefore, RuleStore.get(context).all()) + shortcuts + newSources
        // A backup of 1.15.0 or older names no shader that came with Kolahal then. Those it uses are installed at once, offline too.
        if (data != null) Quietly.run(context, "Installing the shaders of the backup") {
            val used = ShaderUses.unmet(context) + ShaderUses.named(context, ShaderBox.NAMES)
            store.installFromBox(unnamed(root, used).filterNot(Shaders::exists))
        }
        // A backup from before `screen.shader-fade` was one setting for all shaders: as after an update from then, with its shaders here. Its settings decide, not this phone's.
        if (data != null) Quietly.run(context, "Reading the shaders' fade") { ShaderParams.moveFade(context, restoredConfig.orEmpty()) }
        // What came is drawn without a shader that isn't here, and this says which: a tap gets them.
        Quietly.run(context, "Looking for shaders in use") {
            (ShaderUses.missing(context) - store.wanted().toSet()).takeIf { it.isNotEmpty() }?.let {
                LogRepository.get(context).add(LogKind.INFO, Shaders.missingLine(it), ctx = LogContext.of(LogContext.RUN to Shaders.getCommand(it)))
            }
        }
        return Result(
            settings,
            aliases,
            count,
            disabled,
            skipped,
            restored,
            full = data != null,
            review = review,
            newer = newer,
            shaders = shaders,
            databases = databases,
            damaged = root[DAMAGED] == true,
        )
    }

    /**
     * The last data a restore replaces: each database goes in place of the one that the plugin of its name has, when that
     * plugin came from the file too ([taken]). A plugin
     * without one in the file keeps its own. One that can't be put in place stops nothing: the plugin keeps what it
     * had, and [skipped] names it. Returns how many were put in place.
     */
    private fun putDatabases(databases: List<BackupZip.Database>, taken: Set<String>, skipped: MutableList<String>): Int =
        databases.count { database ->
            val plugin = scripts.byName(database.name)
            val why = when {
                plugin == null -> "no plugin of that name"
                database.name !in taken -> "its plugin wasn't imported"
                else -> try {
                    PluginDb.put(context, plugin.id, database.file)
                    PluginData.changed(plugin)
                    null
                } catch (e: Exception) {
                    // Its first line: the names of what was skipped share one line.
                    (e.message ?: e.javaClass.simpleName).substringBefore('\n')
                }
            }
            if (why != null) skipped += "database of ${database.name} ($why)"
            why == null
        }

    companion object {
        /** The key of a backup that is without what was in a damaged database ([DamagedDb.held]). A complete one doesn't have it. */
        internal const val DAMAGED = "damaged"

        /** The backup in [text]. Throws when it is none. */
        internal fun rootOf(text: String): Map<*, *> {
            val root = Json.parse(text) as? Map<*, *> ?: throw IllegalStateException("not a Kolahal backup")
            if (root["kolahal"] == null) throw IllegalStateException("not a Kolahal backup (missing \"kolahal\")")
            return root
        }

        /**
         * Whether the backup [root] is from a newer Kolahal than this one, [app]: its format is newer, or the version that wrote
         * it. The format alone doesn't tell, as a release that only adds to the file keeps its number.
         */
        internal fun isNewer(root: Map<*, *>, app: Int = BuildConfig.VERSION_CODE): Boolean =
            ((root["kolahal"] as? Number)?.toInt() ?: 0) > VERSION || ((root["app"] as? Number)?.toInt() ?: 0) > app

        /** What the backup [root] is. [made] is the time its zip gives. An older JSON has none: it is as old as its last log line. */
        internal fun about(root: Map<*, *>, made: Long?): About {
            val data = root["data"] as? Map<*, *>
            val lines = (data?.get("tables") as? Map<*, *>)?.get("logs") as? List<*>
            return About(
                made ?: lines?.maxOfOrNull { ((it as? Map<*, *>)?.get("ts") as? Number)?.toLong() ?: 0L }?.takeIf { it > 0 },
                full = data != null,
                damaged = root[DAMAGED] == true,
            )
        }

        /** The key of the names of the shaders that are fetched again. A backup of 1.15.0 or older doesn't have it. */
        internal const val SHARED_SHADERS = "sharedShaders"

        /**
         * Those of the [used] shaders that the backup [root] relied on without saying so: what came with Kolahal 1.15, in a file
         * of that or an older version. A later one names every shader that was installed ([shaderSections]).
         */
        internal fun unnamed(root: Map<*, *>, used: Collection<String>): List<String> =
            if (root[SHARED_SHADERS] != null) emptyList() else used.filter { it in ShaderBox.NAMES }.distinct()

        /**
         * The two sections of the backup for [shaders], each name with its code, or with null for one that is fetched from
         * kolahal-scripts again. Those have a section of their own: Kolahal 1.15.0 lists a shader without its code as skipped,
         * and reads nothing of a section it doesn't know.
         */
        internal fun shaderSections(shaders: Map<String, String?>): Map<String, Any?> = mapOf(
            "shaders" to shaders.mapNotNull { (name, code) -> code?.let { mapOf("name" to name, "code" to it) } },
            SHARED_SHADERS to shaders.filterValues { it == null }.keys.toList(),
        )

        /** Held while an import replaces what is here, and while a backup is made of it. */
        private val lock = Any()

        /** A full restore is done, or stopped partway, and Kolahal is about to start again: what it has in memory isn't what it has stored. */
        @Volatile
        private var awaitsRestart = false

        /**
         * Runs [make], which makes a backup, while no import is under way: a backup of a half-imported Kolahal would take
         * the place of a good one. After a full import Kolahal starts again, and this doesn't return.
         */
        internal fun <T> settled(make: () -> T): T {
            synchronized(lock) { if (!awaitsRestart) return make() }
            Thread.sleep(RESTART_MS)
            throw IllegalStateException("Kolahal is restarting after an import")
        }

        /** Longer than a restart takes to begin. */
        private const val RESTART_MS = 10_000L

        /**
         * The settings from a file that are worth a look when they aren't the defaults: where searches go, the
         * commands that a gesture or a tap on a header module runs, and the commands turned on (`t` runs any line
         * in Termux).
         */
        internal val REVIEW_SETTINGS: List<ConfigKey<*>> = listOf(
            Keys.SEARCH_URL,
            Keys.GESTURE_DOUBLE_TAP,
            Keys.GESTURE_PROMPT_DOUBLE_TAP,
            Keys.GESTURE_PROMPT_LONG_PRESS,
            Keys.GESTURE_SWIPE_DOWN,
            Keys.GESTURE_SWIPE_UP,
            Keys.COMMANDS_ON,
        ) + Keys.HEADER_TAPS.values

        /**
         * Commands that an alias from a file is worth a look for: they run code, change settings or
         * aliases, delete things, or call and text. (Narrower than [CommandCatalog.SENSITIVE], which also
         * holds harmless commands that typing must not start by itself.)
         */
        private val REVIEW = setOf(
            "lua",
            "js",
            "t",
            "config",
            "alias",
            "unalias",
            "when",
            "script",
            "scripts",
            "plugin",
            "plugins",
            "clear",
            "uninstall",
            "update",
            "backup",
            "wallpaper",
            "call",
            "sms",
            "url",
        )

        /**
         * Whether [widget], as the backup lists it, is a private space app's: its provider names the app. A widget Kolahal
         * or a plugin draws (`script:weather`) is no app's.
         */
        internal fun privateWidget(widget: Map<String, Any?>, isPrivate: (Long) -> Boolean): Boolean =
            '/' in widget["provider"].toString() && (widget["profile"] as? Number)?.toLong()?.let(isPrivate) == true

        /**
         * Whether an alias that runs [body] is worth a look after an import: a command of it (each part of a `&&` chain and
         * of a pipe) is in [REVIEW], or is the calculator `=`, which runs Lua.
         */
        internal fun toReview(body: String): Boolean =
            Chains.split(body).flatMap { it.split('|') }.any { part ->
                val line = part.trim()
                line.startsWith("=") || InstantRun.canonical(line.substringBefore(' ').lowercase()) in REVIEW
            }

        /**
         * The review's lines for the [aliases] (name to expansion, as the aliases' file holds them; what isn't text is
         * skipped), A–Z: each one [toReview] lists, and each eager one (named in the same map under [AppPrefs.EAGER])
         * that ends in `RET`, which runs as soon as its name is typed, as a gesture does. An eager one says so after it,
         * as `alias` lists it.
         */
        internal fun aliasReview(aliases: Map<String, *>): List<String> {
            val eager = (aliases[AppPrefs.EAGER] as? Set<*>).orEmpty().filterIsInstance<String>().toSet()
            return aliases.mapNotNull { (name, body) ->
                val isEager = name in eager
                (body as? String)?.takeIf { toReview(it) || (isEager && pressesEnter(it)) }?.let { Triple(name, it, isEager) }
            }
                .sortedBy { it.first }
                .map { (name, body, isEager) ->
                    "alias $name = ${if (body.length > 60) body.takeWhole(59) + "…" else body}" + if (isEager) "  (eager)" else ""
                }
        }

        /** Whether an eager alias's [body] presses Enter: its last word is `RET`, as the prompt reads it. */
        private fun pressesEnter(body: String): Boolean = body == "RET" || body.endsWith(" RET")

        /**
         * The free storage that a full restore of a kolahal.json of [size] bytes needs: its rows are written beside the
         * database first, and then into it.
         */
        internal fun roomFor(size: Long): Long = 2 * size + 1024 * 1024

        const val VERSION = 3
    }
}

/**
 * How many bytes [text] takes in UTF-8, as the file holds it. It counts them instead of making a
 * copy to measure, because a backup can be tens of MB. A lone surrogate counts as one byte, as it is written.
 */
internal fun utf8Size(text: String): Long {
    var n = 0L
    var i = 0
    while (i < text.length) {
        val c = text[i]
        n += when {
            c.code < 0x80 -> 1
            c.code < 0x800 -> 2
            c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> {
                i++; 4
            }

            c.isSurrogate() -> 1
            else -> 3
        }
        i++
    }
    return n
}
