// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The databases of released versions that the device test ReleasedDbUpgradeTest updates (`androidTest/assets/databases/`)
 * reach the version of today's source. A new version without its file would leave that test on an older one, and the next
 * step from it untried.
 */
class ReleasedDbFilesTest {
    private fun number(pattern: String, text: String, where: String): Int =
        Regex(pattern).find(text)?.groupValues?.get(1)?.toInt() ?: error("no version in $where")

    /** The version in [source], and the highest of the files that begin with [prefix]. */
    private fun check(source: String, prefix: String) {
        val version = number("""const val VERSION = (\d+)""", sourceFile("src/main/java/com/mtwabpin/kolahal/$source").readText(), source)
        val files = sourceFile("src/androidTest/assets/databases").listFiles { f -> f.name.startsWith(prefix) && f.extension == "sql" }.orEmpty()
        val newest = files.maxOf { number("""PRAGMA user_version = (\d+);""", it.readText(), it.name) }
        assertEquals(
            "$source is at version $version: add androidTest/assets/databases/$prefix<release>.sql, its CREATE statements, its number and a row in every table",
            version, newest,
        )
    }

    @Test
    fun kolahalsDatabase() = check("data/Db.kt", "kolahal-")

    @Test
    fun theFeedsDatabase() = check("feeds/FeedDb.kt", "feeds-")
}
