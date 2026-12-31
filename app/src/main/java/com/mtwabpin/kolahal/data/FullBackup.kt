// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatatypeMismatchException
import android.util.Base64
import androidx.core.database.sqlite.transaction
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.ProfileMemory
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.FullBackup.APP_PREFS
import com.mtwabpin.kolahal.data.FullBackup.PREFS
import com.mtwabpin.kolahal.data.FullBackup.TABLES
import com.mtwabpin.kolahal.data.FullBackup.exportPrefs
import com.mtwabpin.kolahal.data.FullBackup.importPrefs
import com.mtwabpin.kolahal.feeds.FeedDb
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.widgets.WidgetRef
import java.io.IOException

/**
 * The raw half of a backup: the preference files and database tables that hold user data ([PREFS],
 * [TABLES]). A restore brings back everything: todos, notes, reminders and those that went off, feeds and their read state,
 * script stores, the log, launch history, unlock history, notification settings and so on.
 *
 * The readable sections of [Backup] (config, aliases, apps, scripts) are applied after this, so
 * hand edits to them win. Things that can't move between devices are left out:
 * - the picked script folder (a storage permission),
 * - WorkManager's own schedule state (rebuilt on restore),
 * - the phone boot that `@on boot` last fired for ("triggers"). An older value, once restored, would
 *   look like a new boot and run those scripts. If an older backup holds it, the restore skips it too.
 */
object FullBackup {
    /** The preferences files copied as they are ([Stores.Prefs.inBackup]), by name. */
    private val PREFS = Stores.PREFS.filter { it.inBackup }.associateBy { it.name }

    /** A table, and [what] its rows are, for what a restore says it skipped. */
    private class Table(val db: (Context) -> SQLiteDatabase, val name: String, val what: String)

    private val TABLES = listOf(
        Table({ Db.get(it).writableDatabase }, "logs", "log lines"),
        Table({ Db.get(it).writableDatabase }, "kv", "stored values"),
        Table({ Db.get(it).writableDatabase }, "todos", "todos"),
        Table({ Db.get(it).writableDatabase }, "notes", "notes"),
        Table({ Db.get(it).writableDatabase }, "reminders", "reminders"),
        // The reminders that went off (Past). A backup made before 1.10 has none: a restore of it keeps this phone's.
        Table({ Db.get(it).writableDatabase }, com.mtwabpin.kolahal.productivity.ReminderStore.PAST, "past reminders"),
        Table({ FeedDb.get(it).writableDatabase }, "feeds", "feeds"),
        Table({ FeedDb.get(it).writableDatabase }, "items", "feed items"),
    )

    /** The names of the tables a backup has. */
    internal val tableNames: List<String> get() = TABLES.map { it.name }

    fun export(context: Context): Map<String, Any?> {
        // A mark set just before (a hide) may still wait to be written. The backup must have it.
        LogRepository.get(context).marks.flush()
        val scriptNames = ScriptRepository.get(context).all()
            .associate { ScriptRepository.scopeOf(it.id) to it.name }
        val tables = LinkedHashMap<String, Any?>()
        val scriptKv = LinkedHashMap<String, MutableMap<String, String?>>()
        val isPrivate = ProfileMemory.privateCheck(context)
        val aliases = AppPrefs.get(context).aliases()
        for (t in TABLES) {
            val rows = query(t.db(context), t.name)
            tables[t.name] = if (t.name == "logs") rows.filterNot {
                private(it, aliases, isPrivate)
            } else if (t.name != "kv") rows else rows.filter { row ->
                val scope = row["scope"] as? String ?: return@filter false
                if (scope in Stores.THIS_PHONE) return@filter false
                // Script secrets never leave the phone (and only its Keystore key can read them anyway).
                if (scope.startsWith(Stores.SECRET_PREFIX)) return@filter false
                // Nor what http.cached keeps, also at the prompt: it is only a cache, and one from before 0.4.9 can hold a key.
                val k = row["k"].toString()
                if (k.startsWith(HostApi.HTTP_CACHE)) return@filter false
                if (!scope.startsWith(Stores.SCRIPT_PREFIX)) return@filter true
                // Stores of deleted scripts are dropped. The rest move under the script's name.
                scriptNames[scope]?.let { name ->
                    scriptKv.getOrPut(
                        name
                    ) { LinkedHashMap() }[k] = row["v"] as? String
                }
                false
            }
        }
        return mapOf(
            "prefs" to PREFS.mapValues { (file, prefs) ->
                exportPrefs(
                    context,
                    prefs
                ).let { if (file in APP_PREFS) withoutPrivateApps(it, isPrivate) else it }
            },
            "tables" to tables,
            "scriptStores" to scriptKv,
        )
    }

    /**
     * Takes the summaries of the feed items that were read and aren't saved out of the backup [root], for one that is too
     * large. In place: a copy of the rows may be more than the phone has memory for.
     */
    internal fun dropReadSummaries(root: Map<String, Any?>) {
        val items = ((root["data"] as? Map<*, *>)?.get("tables") as? Map<*, *>)?.get("items") as? List<*> ?: return
        for (item in items) {
            // As [query] made them.
            @Suppress("UNCHECKED_CAST") val row = item as? MutableMap<String, Any?> ?: continue
            if ((row["read"] as? Number)?.toInt() == 1 && (row["saved"] as? Number)?.toInt() != 1) row.remove("summary")
        }
    }

    /**
     * Replaces preferences and tables with the backup's. Returns how many rows were restored. A row that its
     * table doesn't take, or that is too large to read back, is left out, and [skipped] says how many there were.
     */
    fun importRaw(context: Context, data: Map<*, *>, skipped: MutableList<String> = ArrayList()): Int {
        var rows = 0
        val tables = data["tables"] as? Map<*, *>
        // A mark changed just before (leaving home) must not reach the database after the backup's.
        LogRepository.get(context).marks.flush()
        for (t in TABLES) {
            // What an export leaves out stays out, whatever the file holds:
            // - secrets (only this phone's are kept),
            // - this phone's own scopes,
            // - script stores by id (another phone's ids name other scripts here; stores come by name, in scriptStores).
            // Option values wait for their plugins ([importOptions]).
            val list = (tables?.get(t.name) as? List<*>)?.filterIsInstance<Map<*, *>>()
                ?.filterNot {
                    t.name == "kv" && it["scope"]?.toString().orEmpty()
                        .let { s -> KEPT_SCOPES.any { kept -> s.startsWith(kept) } || s in Stores.THIS_PHONE }
                } ?: continue
            val db = t.db(context)
            var refused = 0
            db.transaction {
                if (t.name == "kv") {
                    // Keep this device's script stores and option values (those of the file are matched to its plugins
                    // afterwards) and script secrets.
                    db.delete(
                        "kv",
                        KEPT_SCOPES.joinToString("") { "scope NOT LIKE ? AND " } + "scope NOT IN (${Stores.THIS_PHONE.joinToString { "?" }})",
                        (KEPT_SCOPES.map { "$it%" } + Stores.THIS_PHONE).toTypedArray(),
                    )
                } else {
                    db.delete(t.name, null, null)
                }
                // Only this device's columns: an unknown key would make the insert fail halfway through a restore.
                val columns = columns(db, t.name)
                for ((index, row) in list.withIndex()) {
                    // A backup from 0.4.1 or earlier has run headers, which are no longer written.
                    if (t.name == "logs" && LogContext.RUN_HEADER in LogContext.fromJson(row["ctx"] as? String).values) continue
                    val clean = when (t.name) {
                        "logs" -> withSafeCtx(row)
                        "reminders" -> withSafeOpens(withReadableRepeat(row))
                        com.mtwabpin.kolahal.productivity.ReminderStore.PAST -> withSafeOpens(row)
                        "items" -> withWebLink(row)
                        "feeds" -> withReadableTags(withPosition(withHttpsIcon(row), index))
                        "notes" -> com.mtwabpin.kolahal.productivity.NoteText.withUpdated(row)
                        else -> row
                    }
                    // A value too big to read back would break home for good: every row must fit the 2 MB
                    // window a query reads through. Only an edited file has one, or a note of more than 1 MB.
                    if (!oversized(t.name, clean) && numbered(clean) && insert(db, t.name, values(clean, columns))) rows++ else refused++
                }
                // A backup made before todos had places (1.2) puts them in the order they were made.
                if (t.name == "todos") Db.placeTodos(db)
            }
            if (refused > 0) skipped += "$refused of the file's ${t.what}"
        }
        // Pins, labels and hidden flags of a private space's apps are in a file that no restore touches, and are there now.
        AppPrefs.get(context).sortPrivate()
        (data["prefs"] as? Map<*, *>)?.forEach { (file, entries) ->
            if (file !is String || !replaces(file) || entries !is Map<*, *>) return@forEach
            val safe = when (file) {
                // The same rule as `alias`: an alias never hides a built-in command. One named after a
                // screen comes back: it works in the gui style, where that name is no command.
                "aliases" -> entries.filterKeys {
                    it?.toString()?.lowercase() !in TtyCommands.ALWAYS_RESERVED
                }
                // Settings are text. A number or a switch there (only an edited file has one) would
                // break home at every start.
                "config" -> entries.filterValues { tagged -> (tagged as? Map<*, *>)?.keys?.none { it in TYPED } == true }
                "app_usage" -> keepingPrivateApps(entries, exportPrefs(context, Stores.APP_USAGE), ProfileMemory.privateCheck(context))
                else -> entries
            }
            importPrefs(PREFS.getValue(file).open(context), safe)
        }
        // The log's marks came as kv rows. Now that the lines are in, no mark may point past the newest one ([LogMarks.restored]).
        LogRepository.get(context).let { it.marks.restored(it.maxId()) }
        // The same clean-up as after an update, in case an older file holds what a limit now refuses.
        runCatching { KvStore.repairOversized(context) }
        return rows
    }

    /** The key-value scopes a restore of the tables leaves as they are, by what they start with: each belongs to one plugin. */
    private val KEPT_SCOPES = listOf(Stores.SCRIPT_PREFIX, Stores.SECRET_PREFIX, Stores.OPTION_PREFIX)

    private fun columns(db: SQLiteDatabase, table: String): Set<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

    /**
     * Adds a row from a file. False for one that [table] refuses, which only an edited file has: without a value it
     * must have, or an item of a feed that isn't in the file. Any other failure (a full disk) is thrown on.
     */
    private fun insert(db: SQLiteDatabase, table: String, row: ContentValues): Boolean = try {
        row.size() > 0 && db.insertWithOnConflict(table, null, row, SQLiteDatabase.CONFLICT_REPLACE) != -1L
    } catch (_: SQLiteConstraintException) {
        false
    } catch (_: SQLiteDatatypeMismatchException) {
        false
    }

    /**
     * Whether a row from a file is larger than Kolahal writes: a log line's fields up to [LogRepository.MAX_FIELD]
     * characters, any other value up to [KvStore.MAX_VALUE] bytes, and all of them together up to [KvStore.MAX_ROW].
     */
    internal fun oversized(table: String, row: Map<*, *>): Boolean {
        var all = 0L
        for (v in row.values) {
            val size = when (v) {
                is String -> {
                    if (table == "logs" && v.length > LogRepository.MAX_FIELD) return true
                    KvStore.storedSize(v)
                }
                // Base64 is 4 characters for every 3 bytes.
                is Map<*, *> -> ((v["base64"] as? String)?.length ?: 0) / 4 * 3
                else -> 8
            }
            if (size > KvStore.MAX_VALUE) return true
            all += size
        }
        return all > KvStore.MAX_ROW
    }

    /**
     * Whether a row's own number is one the database can go on from. It counts up from the highest number it ever had, so one near
     * the largest there is (only an edited file has it) would leave no number for the next line, and nothing could be added again.
     * One written as text must read as a number here: the database reads more (" 9", "9.0").
     */
    internal fun numbered(row: Map<*, *>): Boolean = when (val id = row["id"]) {
        null -> true
        is Number -> id.toDouble() >= 0 && id.toDouble() < MAX_ID
        else -> (id as? String)?.toLongOrNull()?.let { it in 0 until MAX_ID.toLong() } == true
    }

    /** Far more than anything here is ever counted to, and far below the largest number there is. */
    private const val MAX_ID = 1e15

    /**
     * After the plugins are in: gives each that came from the file ([taken]) the option values it has there, in place of its
     * own. Any other plugin here isn't in the file, or only shares the name of one that was skipped: it keeps what was set for
     * it. Returns how many values came in, and [skipped] says how many didn't.
     */
    fun importOptions(context: Context, data: Map<*, *>, taken: Set<String>, skipped: MutableList<String> = ArrayList()): Int {
        val rows = ((data["tables"] as? Map<*, *>)?.get("kv") as? List<*>)?.filterIsInstance<Map<*, *>>() ?: return 0
        val db = Db.get(context).writableDatabase
        var set = 0
        var refused = 0
        db.transaction {
            for (name in taken) {
                val further = ScriptOptions.furtherScopes(name)
                db.delete("kv", "scope = ? OR substr(scope, 1, ${further.length}) = ?", arrayOf(ScriptOptions.scope(name), further))
            }
            val columns = columns(db, "kv")
            for (row in rows) {
                if (optionsOf(row["scope"]?.toString().orEmpty()) !in taken) continue
                if (!oversized("kv", row) && insert(db, "kv", values(row, columns))) set++ else refused++
            }
        }
        if (refused > 0) skipped += "$refused of the file's option values"
        return set
    }

    /** The plugin whose option values the key-value [scope] holds, for itself or for one of its further widgets. Null for any other scope. */
    internal fun optionsOf(scope: String): String? =
        if (scope.startsWith(Stores.OPTION_PREFIX)) scope.removePrefix(Stores.OPTION_PREFIX).substringBefore(WidgetRef.SEPARATOR) else null

    /**
     * After the scripts exist (by name), puts each script's store back under its new id. Only for those that came from the
     * file ([taken]): another plugin here that has the name of one that was skipped keeps its own data as it is.
     * - A store in the file replaces the one here, as the rest of the file does: with what was stored since beside it, a
     *   plugin would find two states mixed. A plugin that has none in the file keeps its own.
     * - What a store's limits refuse is left out, and [skipped] says how much.
     */
    fun importScriptStores(context: Context, data: Map<*, *>, taken: Set<String>, skipped: MutableList<String> = ArrayList()) {
        val stores = data["scriptStores"] as? Map<*, *> ?: return
        val repo = ScriptRepository.get(context)
        stores.forEach { (name, entries) ->
            if (name.toString() !in taken) return@forEach
            val script = repo.byName(name.toString()) ?: return@forEach
            // Not the responses http.cached kept, which only a file from before 0.4.9 has: they are only a cache.
            val stored = (entries as? Map<*, *> ?: return@forEach).entries
                .mapNotNull { (k, v) -> if (k == null || v == null) null else k.toString() to v.toString() }
                .filterNot { (k, _) -> k.startsWith(HostApi.HTTP_CACHE) }.toMap()
            val fits = KvStore.fitting(stored)
            KvStore(context, ScriptRepository.scopeOf(script.id)).replaceAll(fits)
            PluginData.changed(script)
            if (fits.size < stored.size) skipped += "${stored.size - fits.size} of the values plugin $name stored"
        }
    }

    // ---- preferences: values are tagged so that ints, longs and string sets survive JSON ---------

    /**
     * Whether a restore puts the backup's preference file [file] in place of the one here. Not where the shaders and the
     * plugins came from: those here that the file doesn't have would be without a record, count as the user's own, and get no
     * update again. [Backup] takes what it needs of it with each shader and plugin ([texts]).
     */
    internal fun replaces(file: String): Boolean =
        file in PREFS && file != Stores.SHADER_CATALOG.name && file != Stores.SCRIPT_CATALOG.name

    /** The texts that the preference file [prefs] had, by key, as a backup's raw [data] has them. */
    internal fun texts(data: Map<*, *>, prefs: Stores.Prefs): Map<String, String> =
        ((data["prefs"] as? Map<*, *>)?.get(prefs.name) as? Map<*, *>).orEmpty().entries
            .mapNotNull { (k, v) -> ((v as? Map<*, *>)?.get("s") as? String)?.let { k.toString() to it } }.toMap()

    /** The tags of values that aren't text ([importPrefs]). */
    private val TYPED = setOf("b", "i", "l", "f", "set")

    private fun exportPrefs(context: Context, prefs: Stores.Prefs): Map<String, Any?> =
        prefs.open(context).all.mapValues { (_, v) ->
            when (v) {
                is Boolean -> mapOf("b" to v)
                is Int -> mapOf("i" to v)
                is Long -> mapOf("l" to v)
                is Float -> mapOf("f" to v.toDouble())
                is Set<*> -> mapOf("set" to v.map { it.toString() })
                else -> mapOf("s" to v?.toString())
            }
        }

    /** The tag [exportPrefs] gives [value]: `s` for text. */
    private fun tagOf(value: Any?): String = when (value) {
        is Boolean -> "b"
        is Int -> "i"
        is Long -> "l"
        is Float -> "f"
        is Set<*> -> "set"
        else -> "s"
    }

    /** The tag [importPrefs] reads [tagged] by: the first of [TYPED] it has, else `s`. */
    private fun tagIn(tagged: Map<*, *>): String = listOf("b", "i", "l", "f", "set").firstOrNull { it in tagged } ?: "s"

    /** Makes [entries], tagged as [exportPrefs] tags them, what the preference [file] holds. Throws when they can't be stored. */
    internal fun importPrefs(file: SharedPreferences, entries: Map<*, *>) {
        // A value of another kind than this phone holds under the key (only an edited file has one) is left out:
        // Kolahal reads each key as one kind, and Android throws for another, at every start.
        val kinds = file.all.mapValues { (_, v) -> tagOf(v) }
        // Use commit, not apply, because the app restarts right after a restore, and only commit says when it couldn't be
        // written: the settings would be the file's until the restart, and the old ones again after it.
        val stored = file.edit().apply {
            clear()
            entries.forEach { (k, tagged) ->
                val key = k?.toString() ?: return@forEach
                val m = tagged as? Map<*, *> ?: return@forEach
                if (kinds[key]?.let { it != tagIn(m) } == true) return@forEach
                when {
                    "b" in m -> putBoolean(key, m["b"] == true)
                    "i" in m -> putInt(key, (m["i"] as? Number)?.toInt() ?: 0)
                    "l" in m -> putLong(key, (m["l"] as? Number)?.toLong() ?: 0L)
                    "f" in m -> putFloat(key, (m["f"] as? Number)?.toFloat() ?: 0f)
                    "set" in m -> putStringSet(
                        key,
                        (m["set"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
                    )

                    else -> putString(key, m["s"]?.toString())
                }
            }
        }.commit()
        if (!stored) throw IOException("The phone's storage can't be written")
    }

    // ---- tables ------------------------------------------------------------------------------

    private fun query(db: SQLiteDatabase, table: String): List<Map<String, Any?>> =
        db.rawQuery("SELECT * FROM $table", null).use { c ->
            val out = ArrayList<Map<String, Any?>>(c.count)
            while (c.moveToNext()) {
                val row = LinkedHashMap<String, Any?>()
                for (i in 0 until c.columnCount) {
                    row[c.getColumnName(i)] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> null
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_BLOB -> mapOf(
                            "base64" to Base64.encodeToString(
                                c.getBlob(
                                    i
                                ), Base64.NO_WRAP
                            )
                        )

                        else -> c.getString(i)
                    }
                }
                out += row
            }
            out
        }

    /**
     * Lines with other people's messages and numbers stay on the device: notifications, calls,
     * anything that carries a number, lines that repeat somebody's words ([LogContext.PERSONAL]), and the `call`
     * and `sms` lines you type ([toSomeone]; since 1.22 they are marked as they are typed). Lines from a private space also stay. They are found by the profile's
     * serial ([isPrivate], [ProfileMemory.privateCheck]), or by the `[S]` after the app's name.
     */
    internal fun private(row: Map<String, Any?>, aliases: Map<String, String> = emptyMap(), isPrivate: (Long) -> Boolean): Boolean {
        val text = row["text"] as? String ?: ""
        if (row["kind"] == LogKind.COMMAND.key && toSomeone(text, aliases)) return true
        val ctx = LogContext.fromJson(row["ctx"] as? String)
        if (ctx.ofPeople(row["source"] as? String)) return true
        if (ctx.userSerial?.let(isPrivate) == true) return true
        // A grid of apps has only the app names in its text. The [S] is in what it copies.
        return PRIVATE_TAG.containsMatchIn(text) || PRIVATE_TAG.containsMatchIn(ctx.values[LogContext.COPY].orEmpty())
    }

    /**
     * Whether a typed [line] calls or texts someone, in any command of a `&&` chain: it holds their name, and what an
     * `sms` says. A first word of [aliases] counts as what it stands for (`m = sms Mom`), a few aliases deep.
     */
    internal fun toSomeone(line: String, aliases: Map<String, String> = emptyMap(), depth: Int = 0): Boolean =
        Chains.split(line).any { command ->
            val head = command.substringBefore(' ')
            InstantRun.canonical(head) in TYPED_TO_SOMEONE ||
                depth < MAX_ALIASES && (aliases[head] ?: aliases[head.lowercase()])?.let { toSomeone(it, aliases, depth + 1) } == true
        }

    private const val MAX_ALIASES = 6

    private val TYPED_TO_SOMEONE = setOf("call", "sms")

    private val PRIVATE_TAG = Regex(
        " \\[${com.mtwabpin.kolahal.apps.ProfileKind.PRIVATE.tag}](?= \\S*$|$)",
        RegexOption.MULTILINE
    )

    /** Preference files that name apps by key, `<component>#<serial>`. */
    private val APP_PREFS = setOf(Stores.APPS.name, Stores.APP_USAGE.name)

    /** Whether [key], an app key, belongs to an app in a private space, as [isPrivate] says of its serial. */
    internal fun isPrivateApp(key: String, isPrivate: (Long) -> Boolean): Boolean =
        com.mtwabpin.kolahal.apps.serialOf(key)?.let(isPrivate) == true

    /** [entries] of an [APP_PREFS] file, tagged as [exportPrefs] tags them, without any app of a private space. */
    internal fun withoutPrivateApps(
        entries: Map<String, Any?>,
        isPrivate: (Long) -> Boolean
    ): Map<String, Any?> =
        entries.filterKeys { !isPrivateApp(it, isPrivate) }.mapValues { (key, tagged) ->
            val pinned = (tagged as? Map<*, *>)?.get("s") as? String
            if (key == AppPrefs.PINNED && pinned != null) mapOf(
                "s" to AppPrefs.formatPinned(
                    AppPrefs.parsePinned(pinned).filterNot { isPrivateApp(it, isPrivate) })
            ) else tagged
        }

    /**
     * [entries] of a backup's file with what this phone has [here] of the apps of a private space, both tagged as [exportPrefs]
     * tags them: a backup leaves those out ([withoutPrivateApps]), so a restore must not take them away.
     */
    internal fun keepingPrivateApps(entries: Map<*, *>, here: Map<String, Any?>, isPrivate: (Long) -> Boolean): Map<*, *> =
        entries + here.filterKeys { isPrivateApp(it, isPrivate) }

    /** A restored reminder opens only a web page or an app, as one made here does ([com.mtwabpin.kolahal.productivity.ReminderTarget]). */
    private fun withSafeOpens(row: Map<*, *>): Map<*, *> {
        val opens = row["opens"] ?: return row
        return row.toMutableMap()
            .apply { put("opens", com.mtwabpin.kolahal.productivity.ReminderTarget.read(opens as? String)?.toJson()) }
    }

    /** For a repeat rule this version can't read, the reminder still fires, but only once. */
    private fun withReadableRepeat(row: Map<*, *>): Map<*, *> {
        val rule = row["repeat_rule"] as? String ?: return row
        return if (com.mtwabpin.kolahal.productivity.Repeat.isValid(rule)) row else row.toMutableMap()
            .apply { put("repeat_rule", null) }
    }

    /**
     * A feed item opens its link as given (`feed open`, a tap in Feeds), so a restored one keeps only a
     * web link, as a fetched one does ([com.mtwabpin.kolahal.feeds.FeedFetcher.safeLink]). Any other
     * (`tel:`, an app or payment link, `content:`) only an edited file has. Its picture is kept only
     * when it is https.
     */
    private fun withWebLink(row: Map<*, *>): Map<*, *> {
        val link = row["link"] as? String
        val image = row["image"] as? String
        val badLink = link != null && com.mtwabpin.kolahal.script.Net.webUrl(link) == null
        val badImage = image != null && !isHttpsPicture(image)
        if (!badLink && !badImage) return row
        return row.toMutableMap().apply {
            if (badLink) put("link", null)
            // An item's picture loads by itself when its row shows: only over https, as a fetched one is.
            if (badImage) put("image", null)
        }
    }

    /** A feed's icon loads by itself when the feed shows: a restored one is kept only when it is https, as a fetched one is. */
    private fun withHttpsIcon(row: Map<*, *>): Map<*, *> {
        val icon = row["icon"] as? String ?: return row
        return if (isHttpsPicture(icon)) row else row.toMutableMap().apply { put("icon", null) }
    }

    private fun isHttpsPicture(url: String) = com.mtwabpin.kolahal.script.FeedFields.usable(url) != null

    /**
     * A feed keeps its place in the order ([com.mtwabpin.kolahal.feeds.FeedRepository.move]). One from
     * a backup made before feeds had an order (no `position`) takes its [index] in the file: the
     * feeds come back in the order the file lists them, as that Kolahal listed them.
     */
    private fun withPosition(row: Map<*, *>, index: Int): Map<*, *> =
        if (row["position"] is Number) row else row.toMutableMap().apply { put("position", index.toLong()) }

    /**
     * A feed's tags as Kolahal writes them ([com.mtwabpin.kolahal.productivity.TodoTags.write]): a query
     * looks for one as it is written, so those of an edited file are put right. A backup made before
     * feeds had tags has none, and gives its feeds without.
     */
    private fun withReadableTags(row: Map<*, *>): Map<*, *> {
        val tags = row["tags"] ?: return row
        return row.toMutableMap().apply {
            put("tags", com.mtwabpin.kolahal.productivity.TodoTags.let { it.write(it.read(tags.toString())) })
        }
    }

    /**
     * A restored line must not do more on a tap than the line it claims to be: no commands that
     * run at once, no app shortcuts or screens, no number to dial, and links only to the web, maps or the store.
     */
    private fun withSafeCtx(row: Map<*, *>): Map<*, *> {
        val ctx = LogContext.fromJson(row["ctx"] as? String)
        if (ctx.isEmpty) return row
        return row.toMutableMap().apply { put("ctx", safeCtx(ctx).toJson()) }
    }

    /**
     * [ctx] with only what a restored line may do on a tap:
     * - no command that runs, no app shortcut, and no app screen ([LogContext.ACTIVITY]),
     * - no number to dial ([LogContext.PHONE]): lines with numbers aren't exported, so only an edited file has one,
     * - links only to the web, maps or the store,
     * - a contact only from the contacts app.
     */
    internal fun safeCtx(ctx: LogContext): LogContext = LogContext(ctx.values.filter { (k, v) ->
        when (k) {
            LogContext.RUN, LogContext.SHORTCUT, LogContext.COMMAND, LogContext.ACTIVITY, LogContext.PHONE -> false
            LogContext.URL -> com.mtwabpin.kolahal.script.Net.webUrl(v) != null || v.startsWith("geo:") || v.startsWith(
                "market:"
            )

            LogContext.IMAGE -> com.mtwabpin.kolahal.script.Net.webUrl(v) != null
            LogContext.CONTACT -> v.startsWith("content://com.android.contacts/")
            else -> true
        }
    })

    private fun values(row: Map<*, *>, columns: Set<String>) = ContentValues().apply {
        row.forEach { (k, v) ->
            val col = k?.toString()?.takeIf { it in columns } ?: return@forEach
            when (v) {
                null -> putNull(col)
                is Boolean -> put(col, if (v) 1 else 0)
                is Int -> put(col, v)
                is Long -> put(col, v)
                is Double -> if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 9e15) put(
                    col,
                    v.toLong()
                ) else put(col, v)

                is Number -> put(col, v.toLong())
                // Bad base64 (only an edited file has it) is left out, as an unknown column is: thrown, it would stop the restore halfway.
                is Map<*, *> -> (v["base64"] as? String)
                    ?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
                    ?.let { put(col, it) }

                else -> put(col, v.toString())
            }
        }
    }
}
