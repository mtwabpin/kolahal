// LAST_UPDATED: [2026-12-25 Fri 00:34]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * An update made by hand and undone: the daily check leaves that version out, and takes the next one. For plugins
 * ([ScriptCatalog.Origin]) and shaders ([com.mtwabpin.kolahal.shader.SharedShaders.Origin]) alike.
 *
 * It is kept in the record of what the copy was installed as. So it goes into a backup with it, and is gone once another
 * version is installed, that one by hand too. A Kolahal that doesn't know it skips over it, and updates as it always did.
 */
object UndoneUpdate {
    private const val KEY = "undone"

    /** The record [raw] of the copy that Undo puts back, with the [version] that was undone: its SHA-256 as the list has it. Null for none. */
    fun mark(raw: String?, version: String): String? {
        val record = raw?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() } ?: return raw
        return Json.stringify(record + (KEY to version))
    }

    /** The version that was undone, in the parsed [record]; null for none. */
    fun of(record: Map<*, *>): String? = record[KEY]?.toString()

    /** What a record has of the [undone] version, to be stored with its other fields. */
    fun field(undone: String?): Map<String, String> = if (undone == null) emptyMap() else mapOf(KEY to undone)
}
