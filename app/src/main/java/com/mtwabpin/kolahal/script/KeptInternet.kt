// LAST_UPDATED: [2026-12-24 Thu 14:27]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.hasColumn
import com.mtwabpin.kolahal.data.hasTable

/**
 * The internet of plugins from before it had to be declared. Until 1.15.0 a plugin had the internet when its code
 * named something that uses it ([usedInternet]), with no word in its header. Such a plugin keeps it without the
 * `@uses internet` line until its code changes; then the line counts.
 *
 * That is one column of the plugin's row, [COLUMN] ([Script.keepsInternet]):
 * - 1: it keeps the internet without the line. It is still a switch that you allow and turn off as any other.
 * - 0: its header counts. Every plugin made since has this, and so has every one whose code changed.
 * - null: a row that nobody has looked at, from a version without the column.
 *
 * Code with an `@modules` line never keeps it ([mayKeep]): that line is newer than this one, and part of such code is in files
 * that can change while the main file stays the same.
 *
 * A column goes where the row goes: a rename keeps it, a delete removes it, and one write changes it together with
 * the code. The database's own update fills it in ([carryOver]), so no run can come before it, in any process, and one that
 * was interrupted starts again. A backup carries it ([fromBackup]).
 */
object KeptInternet {
    const val COLUMN = "keeps_internet"

    /** Its name in a backup's entry of a plugin. */
    const val KEY = "keepsInternet"

    private val names = Regex("""\b(http|rss|image|web)\b|(?<!\bevent\??\.)\burl\b|\b(launcher|termux)\s*(\.\s*run\b|\?\.|\[)|[=(,]\s*(launcher|termux)\b|["'`\[](launcher|termux)["'`\]]|\bfmt["'`\]\s]*((\?\.|\.)\s*link\b|(\?\.\s*)?\[\s*(["'`]|\[=*\[)\s*link\b)|\{[^{}]{0,200}\blink\b[^{}]{0,200}\}\s*=\s*fmt\b""")

    /**
     * Whether [code] had the internet by the names in it: `http`, `rss`, `web`, `url` and `image`, `fmt.link`,
     * `launcher.run` and `termux.run`. A name in a comment or in the prose of a string didn't count. Only for code
     * from before the line: it decides nothing about any other.
     */
    fun usedInternet(code: String): Boolean = names.containsMatchIn(ScriptMeta.bare(code))

    /** Whether [code] can have the internet without the line at all: not with modules, wherever it is from. */
    fun mayKeep(code: String): Boolean = ScriptMeta.modules(code).isEmpty()

    /** Whether [code], from before the line, keeps the internet without it: it used it, and its header doesn't declare it. */
    fun keeps(code: String): Boolean = ScriptAccess.INTERNET !in ScriptMeta.uses(code) && mayKeep(code) && usedInternet(code)

    /**
     * The [access] of a plugin from before the line, as it counts with it. The internet was on unless it was switched
     * off, so a plugin that used it and is on gets it allowed. Switched off, it stays off. A plugin that is off itself
     * gets nothing: turning it on asks for the internet, as for all it declares.
     */
    fun access(code: String, enabled: Boolean, access: Map<String, Boolean>): Map<String, Boolean> =
        if (enabled && ScriptAccess.INTERNET !in access && usedInternet(code) && (mayKeep(code) || ScriptAccess.INTERNET in ScriptMeta.uses(code))) access + (ScriptAccess.INTERNET to true) else access

    /**
     * Whether the plugin with [code] keeps the internet as it comes back from a backup's [entry]. A backup of 1.15.0
     * or older says nothing about it, so its code is looked at as at the update. The plugin arrives switched off, and
     * turning it on asks for the internet.
     */
    fun fromBackup(entry: Map<*, *>, code: String): Boolean =
        if (entry[KEY] is Boolean) entry[KEY] == true && mayKeep(code) && ScriptAccess.INTERNET !in ScriptMeta.uses(code) else keeps(code)

    /** Adds [COLUMN] and fills it in for every row without it. A step of the database's update, safe to run twice. */
    internal fun carryOver(db: SQLiteDatabase) {
        // A database without scripts (a test's) has nothing to change.
        if (!hasTable(db, "scripts")) return
        if (!hasColumn(db, "scripts", COLUMN)) db.execSQL("ALTER TABLE scripts ADD COLUMN $COLUMN INTEGER")
        val changes = ArrayList<Pair<Long, ContentValues>>()
        db.rawQuery("SELECT id, code, enabled, access FROM scripts WHERE $COLUMN IS NULL", null).use { c ->
            while (c.moveToNext()) {
                val code = c.getString(1)
                val before = ScriptAccess.parse(c.getString(3))
                changes += c.getLong(0) to ContentValues().apply {
                    // One plugin's strange code must not keep the database from opening.
                    put(COLUMN, if (runCatching { keeps(code) }.getOrDefault(false)) 1 else 0)
                    val after = runCatching { access(code, c.getInt(2) != 0, before) }.getOrDefault(before)
                    if (after != before) put("access", ScriptAccess.encode(after))
                }
            }
        }
        for ((id, values) in changes) db.update("scripts", values, "id = ?", arrayOf(id.toString()))
    }
}
