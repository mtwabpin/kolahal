// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.takeWhole

/**
 * Checks the SQL of a plugin before SQLite sees it ([RunDb]). This check is all that keeps a plugin in its own database:
 * the `:script` process may open every file of the app, and Android has no authorizer, SQLite's own way to say no. So a
 * statement passes only when each part of it is known to be harmless. What isn't known is refused, not looked up.
 *
 * What SQL could do otherwise, and what stops it:
 * - Open or write another file: `ATTACH`, `VACUUM INTO`, some PRAGMAs. Only the statements in [READS], [WRITES] and
 *   [SCHEMA] pass, with a few PRAGMAs ([READ_PRAGMAS]). `EXPLAIN` doesn't hide one: some PRAGMAs run while they are only
 *   being prepared.
 * - Call a function that does it: `load_extension`, the `_DELETE_FILE` of older Android, whatever a phone's maker added.
 *   Only [FUNCTIONS] may be called, also when the name is quoted, which SQLite allows.
 * - Name code in a virtual table: only [MODULES], and none of FTS4's options that name functions (`compress`).
 * - Damage its own database until SQLite's code trips over it: no PRAGMA that allows it, and no writing to the tables that
 *   full-text search keeps for itself ([isShadow]).
 * - Read differently here than in SQLite. The text SQLite gets is put together from the parts that were checked, and
 *   characters that SQLite's conversion from UTF-16 treats in a way of its own are refused ([Reader]).
 * - End the transaction that Android believes to be open: no `COMMIT` and no `ROLLBACK`, also not as `INSERT OR ROLLBACK`.
 *
 * Plain Kotlin without Android, so unit tests try every way out ([SqlCheckTest]).
 */
internal object SqlCheck {
    enum class Kind {
        /** Gives rows and changes nothing. */
        READ,

        /** Changes rows. */
        CHANGE,

        /** Changes the tables themselves, or `user_version`. */
        OTHER,

        /** Turns foreign keys on or off, which Kotlin does ([Statement.on]). */
        FOREIGN_KEYS,
    }

    /**
     * What a run may do with its plugin's data database, which is attached as `data` ([PluginDataFiles]).
     * - [NONE]: the plugin has none.
     * - [READ]: read it. SQLite looks for a table without a database's name in each of them, so a change of one is written
     *   with `main` in what SQLite gets, and never reaches `data`.
     * - [WRITE]: change it too, as in a setup.
     */
    enum class Data { NONE, READ, WRITE }

    /**
     * A statement that passed. [sql] is what SQLite gets.
     * - [params]: how many `?` it has.
     * - [inserts]: whether it adds rows, so that the last rowid is its own.
     * - [returning]: a change that gives rows.
     * - [onlyData]: it changes `data` and nothing else, and names it.
     * - [selects]: a part of it reads rows, which can take any time and may be of any table.
     */
    class Statement(
        val sql: String,
        val kind: Kind,
        val params: Int = 0,
        val inserts: Boolean = false,
        val returning: Boolean = false,
        val on: Boolean = false,
        val onlyData: Boolean = false,
        val selects: Boolean = false,
    )

    /** Why a statement doesn't pass, for the plugin's log line. */
    class Refused(message: String) : IllegalArgumentException(message)

    /** The longest statement, in characters: SQLite's own default limit. */
    const val MAX_CHARS = 1_000_000

    private const val ONE = "One statement a call\nUse db.transaction for several"
    private const val ONLY_SETUP = "data can only be changed in a setup\nKeep your own tables in main, without data. before the name"
    private const val USE_TRANSACTION = "Use db.transaction, which commits by itself"

    private val READS = setOf("select", "values")
    private val WRITES = setOf("insert", "replace", "update", "delete")
    private val SCHEMA = setOf("create", "drop", "alter", "reindex", "analyze")

    /** What the `sql` of a trigger's body may start with. */
    private val INNER = READS + WRITES + "with"

    /** The PRAGMAs that only read, each with one name in parentheses. As a table, `pragma_table_info('t')`, they are the same. */
    private val READ_PRAGMAS = setOf("table_info", "table_xinfo", "index_list", "index_info", "foreign_key_list")
    private val ON = mapOf(
        "on" to true, "yes" to true, "true" to true, "1" to true,
        "off" to false, "no" to false, "false" to false, "0" to false,
    )

    /**
     * What a virtual table may be. Not FTS5 and R*Tree, which some phone's SQLite may have: they trust the tables they keep
     * (`t_data`, `t_node`), Android lets anyone write to those, and their names are too common to refuse ([isShadow]).
     */
    private val MODULES = setOf("fts3", "fts4")

    /** The names of SQLite's own that may be used. */
    private val SQLITE_NAMES = setOf(
        "sqlite_master", "sqlite_schema", "sqlite_temp_master", "sqlite_temp_schema", "sqlite_sequence",
        "sqlite_version", "sqlite_source_id",
    )

    /** What `ANALYZE` makes. In a file from a backup they are there, but no statement of a plugin has to name them. */
    private val STATISTICS = setOf("sqlite_stat1", "sqlite_stat3", "sqlite_stat4")

    /** Modules with a table of their own name that reads files. Not in Android's SQLite, but a phone's maker decides that. */
    private val FILE_TABLES = setOf("fsdir", "zipfile")

    /** These speak of the statement before, which here may have run on another connection. */
    private val LAST = setOf("changes", "total_changes", "last_insert_rowid")

    private val FUNCTIONS = (
        // Values and text.
        "abs char coalesce concat concat_ws format glob hex if ifnull iif instr length like likelihood likely lower ltrim " +
            "max min nullif octet_length printf quote random randomblob replace round rtrim sign soundex sqlite_source_id " +
            "sqlite_version substr substring trim typeof unhex unicode unistr unlikely upper cast raise " +
            // Dates.
            "date time datetime julianday strftime unixepoch timediff " +
            // Several rows as one, and windows.
            "avg count group_concat string_agg sum total median row_number rank dense_rank percent_rank cume_dist ntile lag lead " +
            "first_value last_value nth_value " +
            // Mathematics, where Android's SQLite has it.
            "acos acosh asin asinh atan atan2 atanh ceil ceiling cos cosh degrees exp floor ln log log10 log2 mod pi pow power " +
            "radians sin sinh sqrt tan tanh trunc " +
            "json json_array json_array_length json_each json_error_position json_extract json_group_array json_group_object " +
            "json_insert json_object json_patch json_pretty json_quote json_remove json_replace json_set json_tree json_type " +
            "json_valid " +
            // Full-text search.
            "bm25 highlight matchinfo offsets snippet"
        ).split(' ').toSet() + LAST

    /** The words of SQL that can stand before a parenthesis without calling anything. Quoted, they are names like any other. */
    private val BEFORE_PARENTHESIS = (
        "all and as between by case check conflict default distinct else escape except exists filter from glob group having in " +
            "intersect is isnull join key like limit match materialized not notnull offset on or over regexp returning select set " +
            "then union unique using values when where"
        ).split(' ').toSet()

    /**
     * Checks [sql], one statement of a plugin. [inTransaction]: whether it runs in the plugin's `db.transaction`, on the
     * connection of the statement before. [data]: what the run may do with its data database. Throws [Refused].
     */
    fun statement(sql: String, inTransaction: Boolean = false, data: Data = Data.NONE): Statement = Check(sql, inTransaction, false, data).run()

    /**
     * Why [sql], a line of a database's own list of what is in it (`sqlite_master`), isn't what a plugin could have
     * written, or null when it is.
     */
    fun schema(sql: String): String? = try {
        if (Check(sql, false, true, Data.NONE).run().kind == Kind.OTHER) null else "not a CREATE statement"
    } catch (e: Refused) {
        e.message
    }

    // ---- the parts of a statement ----------------------------------------------------------

    private enum class Type { WORD, NAME, TEXT, NUMBER, BLOB, PARAM, SIGN }

    /**
     * One part of a statement. [value]: a word or a name in lower case and without its quotes, the text of a sign.
     * [at], [end]: where it is in [Reader.out]. [depth]: how many parentheses it is in.
     */
    private class Part(val type: Type, val value: String, val at: Int, val end: Int, val depth: Int) {
        val isName get() = type == Type.WORD || type == Type.NAME || type == Type.TEXT
        fun word(vararg words: String) = type == Type.WORD && value in words
        fun sign(sign: String) = type == Type.SIGN && value == sign
    }

    /** Only A to Z, as SQLite has it. Kotlin's own would also make a k of the Kelvin sign. */
    private fun lower(text: String) = buildString(text.length) { for (c in text) append(if (c in 'A'..'Z') c + 32 else c) }

    /**
     * Takes [sql] apart as SQLite's tokenizer does, and puts it together again in [out]: the same text, with a space for
     * each comment. Whatever SQLite could read in another way than this does is refused.
     */
    private class Reader(private val sql: String) {
        val out = StringBuilder(sql.length)
        val parts = ArrayList<Part>()
        private var at = 0
        private var depth = 0

        fun read() {
            if (sql.length > MAX_CHARS) throw Refused("The SQL is over ${"%,d".format(java.util.Locale.ROOT, MAX_CHARS)} characters\nBind long values with ?")
            characters()
            if (sql.startsWith('\uFEFF')) at = 1
            while (at < sql.length) next()
            if (depth > 0) throw Refused("The SQL has a ( without its )")
        }

        /**
         * SQLite gets the text as UTF-16 and makes UTF-8 of it. Half of a surrogate pair takes the character after it
         * along there, such as the quote that ends a string. A zero ends the text. U+FFFE turns the bytes of all of it.
         */
        private fun characters() {
            var i = 0
            while (i < sql.length) {
                val c = sql[i]
                val pair = c.isHighSurrogate() && i + 1 < sql.length && sql[i + 1].isLowSurrogate()
                if (c == '\u0000' || c == '\uFFFE' || c.isSurrogate() && !pair) {
                    throw Refused("The SQL has a character that SQLite can't read\nBind values with ?")
                }
                i += if (pair) 2 else 1
            }
        }

        private fun next() {
            val c = sql[at]
            val after = sql.getOrNull(at + 1)
            when {
                c == ' ' || c in '\t'..'\n' || c == '\u000C' || c == '\r' -> {
                    out.append(c)
                    at++
                }
                c == '-' && after == '-' -> comment(sql.indexOf('\n', at).let { if (it < 0) sql.length else it })
                c == '/' && after == '*' -> {
                    val end = sql.indexOf("*/", at + 2)
                    if (end < 0) throw Refused("The SQL has a /* without its */")
                    comment(end + 2)
                }
                c == '\'' || c == '"' || c == '`' -> quoted(c)
                c == '[' -> {
                    val end = sql.indexOf(']', at)
                    if (end < 0) throw Refused("The SQL has a [ without its ]")
                    add(Type.NAME, lower(sql.substring(at + 1, end)), end + 1)
                }
                (c == 'x' || c == 'X') && after == '\'' -> {
                    val end = BLOB.matchAt(sql, at)?.range?.last ?: throw Refused("The SQL has an x'…' that isn't hexadecimal")
                    add(Type.BLOB, "", end + 1)
                }
                c in '0'..'9' || c == '.' && after != null && after in '0'..'9' -> {
                    val end = NUMBER.matchAt(sql, at)!!.range.last + 1
                    if (end < sql.length && isOfName(end)) throw Refused("The SQL has a number that SQLite can't read: ${sql.substring(at, end + 1)}")
                    add(Type.NUMBER, sql.substring(at, end), end)
                }
                c == '?' -> {
                    if (after != null && after in '0'..'9') throw Refused(PLAIN)
                    add(Type.PARAM, "?", at + 1)
                }
                c == ':' || c == '@' || c == '$' || c == '#' -> throw Refused(PLAIN)
                isOfName(at) -> {
                    var end = at
                    while (end < sql.length && isOfName(end)) end += Character.charCount(sql.codePointAt(end))
                    // SQLite goes on over a $ within a name.
                    if (sql.getOrNull(end) == '$') throw Refused(PLAIN)
                    add(Type.WORD, lower(sql.substring(at, end)), end)
                }
                else -> sign()
            }
        }

        private fun comment(end: Int) {
            out.append(' ')
            at = end
        }

        /** A text or a name in [quote]s. The quote itself is written twice within them. */
        private fun quoted(quote: Char) {
            val value = StringBuilder()
            var i = at + 1
            while (true) {
                if (i >= sql.length) throw Refused("The SQL has a $quote without its end")
                if (sql[i] == quote) {
                    if (sql.getOrNull(i + 1) != quote) break
                    i++
                }
                value.append(sql[i++])
            }
            add(if (quote == '\'') Type.TEXT else Type.NAME, lower(value.toString()), i + 1)
        }

        private fun sign() {
            val sign = SIGNS.firstOrNull { sql.startsWith(it, at) }
                ?: throw Refused("The SQL has a character that doesn't belong there: ${String(Character.toChars(sql.codePointAt(at)))}")
            if (sign == ")") {
                if (depth == 0) throw Refused("The SQL has a ) without its (")
                depth--
            }
            add(Type.SIGN, sign, at + sign.length)
            if (sign == "(") depth++
        }

        /** Whether the character at [i] can be in a name without quotes. SQLite takes everything outside ASCII; here it must be a letter or a digit. */
        private fun isOfName(i: Int): Boolean {
            val c = sql[i]
            return if (c.code < 0x80) c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'
            else Character.isLetterOrDigit(sql.codePointAt(i))
        }

        private fun add(type: Type, value: String, end: Int) {
            val from = out.length
            out.append(sql, at, end)
            parts += Part(type, value, from, out.length, depth)
            at = end
        }

        private companion object {
            const val PLAIN = "Mark each value with a plain ?\nThe values are a list, in the same order"
            val BLOB = Regex("[xX]'(?:[0-9a-fA-F]{2})*'")
            val NUMBER = Regex("""0[xX][0-9a-fA-F]+|(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")

            /** Longer ones first. */
            val SIGNS = listOf("->>", "->", "||", "<=", "<>", "<<", ">=", ">>", "==", "!=") + "();+-*/%=<>|,&~.".map { it.toString() }
        }
    }

    // ---- the check -------------------------------------------------------------------------

    /** The check of one statement. [stored]: it is of a database's own list, not of a plugin's call. */
    private class Check(sql: String, private val inTransaction: Boolean, private val stored: Boolean, private val data: Data) {
        private val reader = Reader(sql).apply { read() }
        private val parts: List<Part> = reader.parts.dropWhile { it.sign(";") }.dropLastWhile { it.sign(";") }

        /** Where a name before a parenthesis is the name of what is made, or of a PRAGMA, not of a function. */
        private val made = HashSet<Int>()
        private var trigger = false

        /** The changed tables without a database's name, which get `main` ([target]): where they are in the reader's text. */
        private val mains = ArrayList<Int>()

        /** Whether a table of `data` is changed, and whether another one is or may be. */
        private var inData = false
        private var inMain = false

        /** The part at [i], or one that is nothing after the end. */
        private operator fun get(i: Int): Part = parts.getOrNull(i) ?: NOTHING

        fun run(): Statement {
            if (parts.isEmpty()) throw Refused("There is no SQL")
            var first = 0
            if (this[0].word("explain")) {
                first = if (this[1].word("query") && this[2].word("plan")) 3 else 1
                if (!this[first].word(*(READS + WRITES + SCHEMA + "with").toTypedArray())) throw Refused("EXPLAIN takes SELECT, INSERT, UPDATE, DELETE and the like")
            }
            val statement = one(first)
            if (!trigger && parts.any { it.sign(";") }) throw Refused(ONE)
            names(writes = statement.kind != Kind.READ)
            calls()
            // An EXPLAIN only says what the statement would do.
            return if (first == 0) statement else Statement(statement.sql, Kind.READ, statement.params)
        }

        private fun done(kind: Kind, inserts: Boolean = false, returning: Boolean = false, on: Boolean = false) = Statement(
            text(), kind, parts.count { it.type == Type.PARAM }, inserts, returning, on,
            onlyData = inData && !inMain, selects = parts.indices.any(::reads),
        )

        /** Whether the word at [i] says that rows are read: also those of a table after IN, and after the FROM of an UPDATE. DELETE FROM only names the one it changes. */
        private fun reads(i: Int): Boolean = this[i].word("select", "with") || this[i].word("in") && this[i + 1].isName ||
            this[i].word("from") && !this[i - 1].word("delete")

        /** What SQLite gets: the statement as it is, with `main.` before each of [mains]. */
        private fun text(): String {
            val text = StringBuilder(reader.out.substring(parts.first().at, parts.last().end))
            for (at in mains.sortedDescending()) text.insert(at - parts.first().at, " main.")
            return text.toString()
        }

        /**
         * The table, index, view or trigger whose name begins at [i] is changed. Without a data database there is only one it
         * can be in. With one, it is `data`'s when it says so, which only a setup may; without a database's name, it is
         * `main`'s, but in a setup, where SQLite may look for it in both. A name that is missing is SQLite's to complain of.
         */
        private fun target(i: Int) {
            if (data == Data.NONE || !this[i].isName) return
            if (this[i + 1].sign(".")) {
                if (this[i].value != "data") inMain = true
                else if (data == Data.READ) throw Refused(ONLY_SETUP)
                else inData = true
                return
            }
            inMain = true
            if (data == Data.READ) mains += this[i].at
        }

        /**
         * Where the change of a `WITH …` that begins at [from] is: after its tables. Read by SQLite's own grammar, as a table
         * there can be called `replace`.
         */
        private fun afterWith(from: Int): Int {
            var i = from + 1
            if (this[i].word("recursive")) i++
            while (true) {
                if (!this[i].isName) throw Refused(WITH)
                i++
                if (this[i].sign("(")) i = closing(i) + 1
                if (!this[i++].word("as")) throw Refused(WITH)
                if (this[i].word("not")) i++
                if (this[i].word("materialized")) i++
                if (!this[i].sign("(")) throw Refused(WITH)
                i = closing(i) + 1
                if (!this[i].sign(",")) return i
                i++
            }
        }

        private fun one(first: Int): Statement {
            val word = this[first]
            if (word.type != Type.WORD) throw Refused(startsWith(reader.out.substring(word.at, word.end)))
            return when (word.value) {
                in READS -> done(Kind.READ)
                in WRITES -> change(first)
                "with" if data != Data.NONE -> {
                    val at = afterWith(first)
                    when {
                        this[at].word(*READS.toTypedArray()) -> done(Kind.READ)
                        this[at].word(*WRITES.toTypedArray()) -> change(at)
                        else -> throw Refused(WITH)
                    }
                }
                "with" -> {
                    // What comes after the tables it names. A table named `replace` is taken for a change, which only asks for db.exec.
                    val verb = (first until parts.size).firstOrNull { this[it].depth == 0 && this[it].type == Type.WORD && (this[it].value in READS || this[it].value in WRITES) }
                        ?: throw Refused(WITH)
                    if (this[verb].value in READS) done(Kind.READ) else change(verb)
                }
                "create" -> {
                    create(first + 1)
                    done(Kind.OTHER)
                }
                "drop" -> {
                    if (!this[first + 1].word("table", "view", "trigger", "index")) throw Refused("DROP takes TABLE, VIEW, TRIGGER or INDEX")
                    target(if (this[first + 2].word("if") && this[first + 3].word("exists")) first + 4 else first + 2)
                    done(Kind.OTHER)
                }
                "alter" -> {
                    if (!this[first + 1].word("table")) throw Refused("ALTER takes TABLE")
                    target(first + 2)
                    done(Kind.OTHER)
                }
                "reindex" -> {
                    // Without a name it is of every database.
                    if (data == Data.READ && first == parts.size - 1) throw Refused("REINDEX needs a table's name here: REINDEX weight")
                    target(first + 1)
                    done(Kind.OTHER)
                }
                "analyze" -> {
                    analyze(first + 1)
                    done(Kind.OTHER)
                }
                "pragma" -> pragma(first + 1)
                "begin", "commit", "end", "savepoint", "release", "rollback" -> throw Refused("${word.value.uppercase()} can't be used here\n$USE_TRANSACTION")
                "attach", "detach" -> throw Refused("${word.value.uppercase()} can't be used here\nA plugin has one database of its own")
                "vacuum" -> throw Refused("VACUUM can't be used here\nSQLite uses the room of deleted rows again\nFor a copy, use db.export")
                else -> throw Refused(startsWith(word.value))
            }
        }

        private fun startsWith(what: String) = "SQL can't start with ${what.takeWhole(40)}"

        /** The change whose first word is at [at]. */
        private fun change(at: Int): Statement {
            var i = at + 1
            when (this[at].value) {
                // `UPDATE OR IGNORE weight`, `INSERT OR REPLACE INTO weight`.
                "update" -> if (this[i].word("or")) i += 2
                "delete" -> if (this[i].word("from")) i++
                else -> {
                    if (this[i].word("or")) i += 2
                    if (this[i].word("into")) i++
                }
            }
            target(i)
            val inserts = this[at].word("insert", "replace")
            return done(Kind.CHANGE, inserts = inserts, returning = parts.any { it.depth == 0 && it.word("returning") })
        }

        /** `ANALYZE`, `ANALYZE main` or `ANALYZE weight`: alone, it would write to every database. */
        private fun analyze(i: Int) {
            if (data == Data.NONE) return
            when {
                i == parts.size -> if (data == Data.READ) throw Refused("ANALYZE needs a name here: ANALYZE main") else inMain = true
                i < parts.size - 1 || this[i].value != "main" && this[i].value != "data" -> target(i)
                this[i].value == "main" -> inMain = true
                data == Data.READ -> throw Refused(ONLY_SETUP)
                else -> inData = true
            }
        }

        // ---- CREATE ------------------------------------------------------------------------

        private fun create(from: Int) {
            var i = from
            if (this[i].word("temp", "temporary")) throw Refused("Temporary tables can't be used here\nMake a table, and drop it when it is done with")
            if (this[i].word("unique") && this[i + 1].word("index")) i++
            val what = this[i++]
            if (what.word("virtual") && this[i].word("table")) i++
            else if (!what.word("table", "view", "index", "trigger")) throw Refused("CREATE takes TABLE, VIEW, INDEX, TRIGGER or VIRTUAL TABLE")
            if (this[i].word("if") && this[i + 1].word("not") && this[i + 2].word("exists")) i += 3
            i = named(i)
            when (what.value) {
                // Its columns follow, or AS SELECT.
                "table", "view" -> made += i
                // Its table is in the database that the index is in, and can't have its name.
                "index" -> if (this[i + 1].word("on") && this[i + 2].isName) made += if (this[i + 3].sign(".")) i + 4 else i + 2
                "virtual" -> module(i + 1)
                "trigger" -> body(i + 1)
            }
        }

        /** Where the name at [i] ends: `main.weight` has three parts. No other schema than `main` can be named, but `data` in a setup. */
        private fun named(i: Int): Int {
            if (!this[i].isName) throw Refused("The name after CREATE is missing")
            // SQLite makes what has no database's name in main.
            if (!this[i + 1].sign(".")) return i.also { inMain = true }
            if (this[i].value == "data" && data == Data.WRITE) inData = true
            else if (this[i].value == "data" && data == Data.READ) throw Refused(ONLY_SETUP)
            else if (this[i].value == "main") inMain = true
            else throw Refused("There is no database named ${this[i].value.takeWhole(40)}\nA plugin has one, main")
            if (!this[i + 2].isName) throw Refused("The name after CREATE is missing")
            return i + 2
        }

        /** `USING fts4(…)`. FTS4 puts the value of `compress` and `uncompress` in its own SQL as a function's name. */
        private fun module(i: Int) {
            val module = this[i + 1]
            if (!this[i].word("using") || module.type != Type.WORD || module.value !in MODULES) {
                throw Refused("CREATE VIRTUAL TABLE takes USING ${MODULES.joinToString(" or ")}")
            }
            made += i + 1
            if (parts.drop(i + 2).any { "compress" in it.value }) throw Refused("compress can't be used in a virtual table")
        }

        /** From after a trigger's name: `… BEGIN statement; statement; END`. */
        private fun body(from: Int) {
            trigger = true
            val begin = (from until parts.size).firstOrNull { this[it].depth == 0 && this[it].word("begin") } ?: throw Refused("The trigger has no BEGIN")
            val last = parts.size - 1
            if (!this[last].word("end") || !this[last - 1].sign(";") || last - 1 <= begin) throw Refused("The trigger must end with ; END")
            // A part of the head can't end the statement either.
            if ((0 until begin).any { this[it].sign(";") }) throw Refused(ONE)
            var start = begin + 1
            for (i in begin + 1 until last) {
                if (!this[i].sign(";")) continue
                // An END before the last one would leave the rest as a statement of its own.
                if (!this[start].word(*INNER.toTypedArray())) throw Refused("A trigger takes SELECT, INSERT, UPDATE and DELETE")
                start = i + 1
            }
        }

        // ---- PRAGMA ------------------------------------------------------------------------

        private fun pragma(from: Int): Statement {
            var i = from
            val ofData = data != Data.NONE && this[i].word("data") && this[i + 1].sign(".")
            if (ofData || this[i].word("main") && this[i + 1].sign(".")) i += 2
            // `user_version(3)` calls nothing.
            made += i
            val name = this[i++]
            val left = parts.size - i
            // `= value`, or `(value)`.
            val value = when {
                left == 0 -> emptyList()
                this[i].sign("=") -> parts.drop(i + 1)
                this[i].sign("(") && parts.last().sign(")") -> parts.subList(i + 1, parts.size - 1)
                else -> null
            }
            if (value == null || left > 0 && value.isEmpty() || name.type != Type.WORD) throw Refused(PRAGMAS)
            return when (name.value) {
                in READ_PRAGMAS -> {
                    if (value.singleOrNull()?.isName != true) throw Refused("PRAGMA ${name.value} takes one name: PRAGMA ${name.value}(weight)")
                    done(Kind.READ)
                }
                "user_version" -> when {
                    value.isEmpty() -> done(Kind.READ)
                    value.last().type == Type.NUMBER && (value.size == 1 || value.size == 2 && (value[0].sign("-") || value[0].sign("+"))) -> {
                        if (ofData && data == Data.READ) throw Refused(ONLY_SETUP)
                        if (ofData) inData = true else inMain = true
                        done(Kind.OTHER)
                    }
                    else -> throw Refused("PRAGMA user_version takes a number, not a ?")
                }
                "foreign_keys" -> when {
                    value.isEmpty() -> done(Kind.READ)
                    value.size == 1 && (value[0].type == Type.WORD || value[0].type == Type.NUMBER) && value[0].value in ON ->
                        done(Kind.FOREIGN_KEYS, on = ON.getValue(value[0].value))
                    else -> throw Refused("PRAGMA foreign_keys takes ON or OFF")
                }
                else -> throw Refused(PRAGMAS)
            }
        }

        // ---- names and calls ---------------------------------------------------------------

        /** Names that mean something to SQLite, wherever they are. A text can be a table's name too: `FROM 'weight'`. */
        private fun names(writes: Boolean) {
            for (part in parts) {
                if (part.word("rollback")) throw Refused("ROLLBACK can't be used here\nUse ABORT, or raise an error in db.transaction")
                if (!part.isName) continue
                val name = part.value
                val reserved = when {
                    // `LIKE 'sqlite_%'` is no name.
                    part.type == Type.TEXT && !PLAIN_NAME.matches(name) -> false
                    name.startsWith("sqlite_") -> name !in SQLITE_NAMES && !(stored && name in STATISTICS)
                    name.startsWith("pragma_") -> name.removePrefix("pragma_") !in READ_PRAGMAS
                    else -> part.type != Type.TEXT && name in FILE_TABLES
                }
                if (reserved) throw Refused("${name.takeWhole(40)} can't be used here${if (part.type == Type.TEXT) "\nBind it with ? if it is a value" else ""}")
                if (writes && !stored && isShadow(name)) throw Refused("${name.takeWhole(40)} can't be used here\nNames that end so belong to full-text search")
            }
        }

        /** Every name before a parenthesis is a function of [FUNCTIONS], a word of SQL, or a name where no function can be. */
        private fun calls() {
            for (i in 0 until parts.size - 1) {
                val part = this[i]
                if (!part.isName || !this[i + 1].sign("(") || i in made) continue
                if (part.type == Type.WORD && part.value in BEFORE_PARENTHESIS) continue
                if (isTable(i) || isWith(i) || isColumnType(i)) continue
                if (part.value !in FUNCTIONS && part.value.removePrefix("pragma_") !in READ_PRAGMAS) {
                    throw Refused("${part.value.takeWhole(40)}() can't be used here\nIt isn't one of the functions a plugin can call")
                }
                if (part.value in LAST && !inTransaction && !trigger && !stored) {
                    throw Refused("${part.value}() works only inside db.transaction\ndb.exec gives { changes, id }")
                }
            }
        }

        /** `INSERT INTO weight (`, `REFERENCES weight (`, `CAST(x AS varchar (`: a name follows these words, never a call. */
        private fun isTable(i: Int): Boolean {
            val before = if (this[i - 1].sign(".")) this[i - 3] else this[i - 1]
            return before.word("into", "references", "as")
        }

        /**
         * `WITH week (day, kg) AS (`, also with `MATERIALIZED` or `NOT MATERIALIZED` before that last parenthesis. All of
         * it is asked for: `materialized` alone is a name like any other, so `SELECT f(1) AS materialized` is a call.
         */
        private fun isWith(i: Int): Boolean {
            if (!this[i - 1].word("with", "recursive") && !this[i - 1].sign(",")) return false
            var next = closing(i + 1) + 1
            if (!this[next++].word("as")) return false
            if (this[next].word("not") && this[next + 1].word("materialized")) next += 2
            else if (this[next].word("materialized")) next++
            return this[next].sign("(")
        }

        /**
         * `kg decimal(10, 2)`: directly in the parentheses of a CREATE TABLE, or in an ALTER TABLE outside any. There is no
         * expression in either place, and a type has only numbers.
         */
        private fun isColumnType(i: Int): Boolean {
            val columns = when {
                this[0].word("alter") -> this[i].depth == 0
                this[0].word("create") && this[1].word("table") -> this[i].depth == 1 && made.any { this[it + 1].sign("(") }
                else -> false
            }
            return columns && (i + 2 until closing(i + 1)).all { this[it].type == Type.NUMBER || this[it].sign(",") || this[it].sign("+") || this[it].sign("-") }
        }

        /** Where the parenthesis at [open] closes. The reader made sure that it does. */
        private fun closing(open: Int): Int {
            var i = open + 1
            while (!(this[i].sign(")") && this[i].depth == this[open].depth)) i++
            return i
        }
    }

    private const val WITH = "WITH needs a SELECT, INSERT, UPDATE or DELETE"
    private val NOTHING = Part(Type.SIGN, "", 0, 0, 0)
    private val PLAIN_NAME = Regex("[a-z0-9_]+")
    private val PRAGMAS = "This PRAGMA can't be used here\nThese can: ${READ_PRAGMAS.joinToString()}, user_version, foreign_keys"

    /**
     * Whether [name] is of a table that FTS3 or FTS4 keeps its index in. SQLite lets anyone write to those, and its code
     * has trusted what it found there. `t_content` isn't among them: it holds the texts as they are.
     */
    private fun isShadow(name: String) = SHADOWS.any(name::endsWith)

    private val SHADOWS = listOf("_segdir", "_segments", "_docsize", "_stat")
}
