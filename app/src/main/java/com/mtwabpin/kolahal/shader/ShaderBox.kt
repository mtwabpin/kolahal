// LAST_UPDATED: [2026-12-23 Wed 21:44]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * The shaders that came with Kolahal up to 1.15, for a phone that had it then: `assets/shaders-1.15.zip`, the same files
 * that kolahal-scripts shares. They become installed shaders there ([move]), so nothing that was in use is lost. A new
 * installation gets none of them.
 * - Until each has its file, [code] answers for it, in every process. So it is there from the first frame on, also when the
 *   phone has no room for the files, or Kolahal stops half way: the next start goes on.
 * - A shader the user has a file of stays the user's, unless it is the one of 1.15, saved as it was: that is an installed one
 *   too. One they removed doesn't come back ([removed]).
 * - What is done is kept in [dir] beside the shaders, so Android's backup of the app brings it back with them.
 *
 * A backup from 1.15 or older gets the ones it uses from here too, on any phone ([original], `ShaderStore.installFromBox`).
 *
 * A later version drops this class and the box: whoever updates from 1.15 straight to that one gets them from Get shaders.
 *
 * Plain Kotlin, so the JVM tests check it (ShaderBoxTest). [Shaders] holds the app's.
 * - [existing]: Kolahal was in use on this phone before this version.
 * - [open]: opens the box, a zip of `<name>.agsl`.
 * - [write]: writes a file whole or not at all. [lock]: held for each write and removal in [dir].
 */
class ShaderBox(
    private val dir: File,
    private val existing: () -> Boolean,
    private val open: () -> InputStream,
    private val write: (File, String) -> Unit,
    private val lock: Any,
    private val names: List<String> = NAMES,
) {
    private val doneMark = File(dir, "box-done")
    private val removedMark = File(dir, "box-removed")

    /** Once done it stays so: the marks aren't read again. */
    @Volatile
    private var done = false

    /** The box as it was read, while it is needed. */
    @Volatile
    private var codes: Map<String, String>? = null

    /** Whether there is nothing to move: it is done, or this is a new installation. */
    fun finished(): Boolean {
        if (done) return true
        if (doneMark.exists()) done = true
        return done || !existing()
    }

    /** The shaders that have no file yet and are answered for here. */
    fun waiting(): Set<String> {
        if (finished()) return emptySet()
        val gone = removedNames()
        return names.filterTo(LinkedHashSet()) { it !in gone && !file(it).exists() }
    }

    /** The code of shader [name] while it has no file yet; null for any other. Reads the box: not on the main thread. */
    fun code(name: String): String? {
        if (name !in names || finished() || name in removedNames() || file(name).exists()) return null
        return read()[name]
    }

    /** The code the box has for [name], also once all is done; null for a name it doesn't have. Reads the box: not on the main thread. */
    fun original(name: String): String? {
        if (name !in names) return null
        codes?.let { return it[name] }
        return ZipInputStream(open()).use { zip ->
            generateSequence { zip.nextEntry }.firstOrNull { nameIn(it) == name }?.let { zip.readBytes().toString(Charsets.UTF_8) }
        }
    }

    /**
     * Writes each waiting shader's file, and then that it is done. [record] is given their codes first, and keeps where
     * they came from: a file is never there without it. With them are the files that are there and have what 1.15 had
     * ([ShaderMeta.asIn115]): they stay as they are, and update from then on. Throws when something can't be written, such as on a full phone;
     * what was written stays, and the next call goes on. Not on the main thread.
     */
    fun move(record: (Map<String, String>) -> Unit) {
        if (finished()) return
        val codes = read()
        val waiting = synchronized(lock) {
            waiting().also { all ->
                val same = (names - all).mapNotNull { name ->
                    file(name).takeIf { it.isFile }?.readText()?.takeIf { ShaderMeta.asIn115(it, codes.getValue(name)) }?.let { name to it }
                }
                val from = all.associateWith(codes::getValue) + same
                if (from.isNotEmpty()) record(from)
            }
        }
        for (name in waiting) synchronized(lock) {
            // Another file may have come meanwhile, or the user removed this one.
            if (name !in removedNames() && !file(name).exists()) write(file(name), codes.getValue(name))
        }
        finish()
    }

    /** Nothing of the box is wanted: a new installation, before it counts as an [existing] one. Throws when it can't be written. */
    fun finish() {
        synchronized(lock) {
            write(doneMark, "")
            done = true
            removedMark.delete()
        }
        codes = null
    }

    /**
     * The user removes shader [name]: it won't come back from here. Call it before its file is deleted, with [lock] held.
     * Throws when it can't be written; the shader is there as before then.
     */
    fun removed(name: String) {
        if (name !in names || finished()) return
        val gone = removedNames()
        if (name !in gone) write(removedMark, (gone + name).joinToString("\n"))
    }

    private fun removedNames(): Set<String> =
        if (removedMark.exists()) removedMark.readLines().filterTo(LinkedHashSet()) { it.isNotEmpty() } else emptySet()

    private fun file(name: String) = File(dir, "$name.${ShaderCatalog.EXT}")

    private fun nameIn(entry: ZipEntry): String? = ShaderCatalog.nameOf(entry.name.substringAfterLast('/'))

    private fun read(): Map<String, String> = codes ?: buildMap {
        ZipInputStream(open()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                nameIn(entry)?.let { put(it, zip.readBytes().toString(Charsets.UTF_8)) }
            }
        }
        if (!keys.containsAll(names)) throw IOException("the shaders of 1.15 can't be read")
    }.also { if (!finished()) codes = it }

    companion object {
        /** The box, in the app's assets. */
        const val ASSET = "shaders-1.15.zip"

        /** What came with Kolahal up to 1.15: the shaders in the box. */
        val NAMES = listOf(
            "crt", "lcd", "eink", "paper", "riso", "graph", "foil", "lamp", "dusk", "frost", "mountains", "pond", "dunes",
            "blossom", "rain", "snowfall", "flurries", "leaf-fall", "cherry-fall", "aurora", "night", "fireflies", "meadow",
            "woods", "trails", "starry", "plant-shadow", "stained-glass", "paper-boats", "lighthouse", "clockwork", "koi",
            "rain-window", "rain-valley", "rain-eaves", "mandala", "contour", "ink", "aura", "day-ring", "lanterns", "kintsugi",
            "record", "candle", "hourglass", "windows", "seismograph", "hearts", "hearts-fountain", "hearts-falling",
            "hearts-stream", "hearts-poppers", "hearts-fireworks", "hearts-bounce", "pulse", "comet", "breath", "scan-line",
            "spill", "trace", "northern-lights", "photo-frame",
        )
    }
}
