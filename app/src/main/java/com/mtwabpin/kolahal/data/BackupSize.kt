// REVIEWED: no
package com.mtwabpin.kolahal.data

/**
 * What takes the room in a backup's text ([Backup.text]). A backup that is too large to import again, or for the phone's
 * memory, then says what to make smaller: the log, the feeds, the shader photos, or the store or the files of one plugin.
 */
internal object BackupSize {
    /** About how many bytes [value] takes as JSON. Only counted: the text itself may be more than the phone has memory for. */
    fun of(value: Any?): Long = when (value) {
        null -> 4L
        is String -> utf8Size(value) + 2
        is Boolean -> 5L
        is Number -> 10L
        is Map<*, *> -> value.entries.sumOf { (k, v) -> utf8Size(k.toString()) + of(v) + 4 } + 2
        is Collection<*> -> value.sumOf { of(it) + 1 } + 2
        else -> utf8Size(value.toString()) + 2
    }

    /**
     * What to make smaller in the backup [root]: the hint of the part of it that takes the most. Without [root], when not even
     * that could be read, the log's: it is the largest for most people.
     */
    fun hint(root: Map<*, *>?): String {
        val data = root?.get("data") as? Map<*, *>
        val tables = data?.get("tables") as? Map<*, *>
        val stores = (data?.get("scriptStores") as? Map<*, *>).orEmpty().map { (name, store) ->
            val size = of(store)
            size to "Plugin $name stores ${size / (1024 * 1024)} MB of it. See 'plugin data $name'"
        }
        // A plugin's web files may be several MB.
        val files = (root?.get("scripts") as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map { plugin ->
            val size = listOf("shaders", "web", "modules").sumOf { of(plugin[it]) }
            size to "The files of plugin ${plugin["name"]} are ${size / (1024 * 1024)} MB of it. Delete it if you don't use it ('plugin rm ${plugin["name"]}')"
        }
        val parts = listOf(
            of(tables?.get("logs")) to "Lower log.keep-lines or run 'clear all'",
            of(root?.get("shaderImages")) to "Remove shader photos ('shader set <name> <image> none')",
            of(tables?.get("items")) to "Feeds take the most of it. Remove some you don't read ('feed rm <id>')",
        ) + stores + files
        // The first of equals: the log.
        return parts.maxBy { it.first }.second + ", then export again"
    }
}
