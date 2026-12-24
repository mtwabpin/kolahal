// LAST_UPDATED: [2026-12-25 Fri 04:01]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.RunFiles
import com.mtwabpin.kolahal.script.ScriptNames
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * The backup file, a zip:
 * ```
 * kolahal.json                 the backup's text ([Backup.text])
 * databases/<plugin name>.db   one for each plugin that has a database, the file as it is
 * ```
 * [parts] and [zip] write it, [read] reads it back. Only the text is ever held whole in memory: the rest goes from
 * file to file, in a folder of its own that is deleted afterwards ([work]).
 *
 * What a backup may hold is what an import accepts: [parts] leaves out, and names, a database that [read] would refuse.
 */
object BackupZip {
    const val FILE_NAME = "kolahal-backup.zip"
    const val MIME = "application/zip"

    /** The backup's text, in the zip. */
    const val JSON = "kolahal.json"

    /** The folder of the databases, in the zip. */
    private const val DATABASES = "databases/"
    private const val DB = ".db"

    /** The most that the files of one backup hold together, unzipped. */
    internal const val MAX_ALL = 1024L * 1024 * 1024

    /** The largest zip read: what is in it may not compress, and the zip's own lists take some room. */
    private const val MAX_ZIP = MAX_ALL + 16L * 1024 * 1024

    /** The most files a zip may list. A backup has one for each plugin at most; a repository may hold more beside it. */
    private const val MAX_ENTRIES = 20_000

    private const val BUFFER = 64 * 1024

    /** One file of the backup. [name] is its name in the zip: `kolahal.json`, `databases/weight.db`. */
    class Part(val name: String, val file: File)

    /**
     * What [parts] wrote: the text first, then the databases by name, A to Z.
     * [leftOut]: the plugins that have a database which couldn't be copied, by name, as `databases/<name>.db` would have
     * had it. So a plugin that keeps the parts somewhere can tell a database that is gone from one that couldn't be read,
     * and doesn't delete the last good copy.
     */
    class Made(val parts: List<Part>, val leftOut: List<String>)

    /**
     * Writes the backup's parts into [folder]: the text, then a copy of each plugin's database. In home's process only.
     * - A database's file has its plugin's name, as it is. No two plugins have one name, so the names are the same from one
     *   backup to the next, whatever the order. A name that an import
     *   wouldn't take ([ScriptNames.NAME]) counts as left out.
     * - A database that can't be copied whole, or whose copy isn't sound, is left out and its plugin named.
     * - A phone without room for the copies is no fault of a database: it fails the backup.
     * Throws [Backup.TooBig] when the text is too big to import again.
     */
    fun parts(context: Context, folder: File): Made = Backup.settled { partsNow(context, folder) }

    private fun partsNow(context: Context, folder: File): Made {
        val text = Backup(context).text()
        val json = File(folder.apply { mkdirs() }, JSON)
        room { json.bufferedWriter().use { it.write(text) } }
        val scripts = ScriptRepository.get(context)
        val parts = arrayListOf(Part(JSON, json))
        val leftOut = ArrayList<String>()
        var all = json.length()
        for (id in PluginDb.ids(context)) {
            // One that a deleted plugin left behind is in no backup, as its store isn't.
            val name = scripts.byId(id)?.name ?: continue
            if (!ScriptNames.NAME.matches(name)) {
                leftOut += name
                continue
            }
            val copy = File(folder, name + DB)
            val sound = try {
                PluginDb.copy(context, id, copy)
                copy.length() in 1..PluginDb.MAX_BYTES &&
                    all + copy.length() <= MAX_ALL && PluginDb.check(copy) == null
            } catch (e: Exception) {
                val full = (e as? IOException)?.let { RunFiles.plain(it) }?.takeIf { it !== e }
                if (full != null) throw full
                if (folder.usableSpace < PluginDb.file(context, id).length()) throw IOException(FULL, e)
                false
            }
            if (sound) {
                all += copy.length()
                parts += Part(DATABASES + name + DB, copy)
            } else {
                copy.delete()
                leftOut += name
            }
        }
        return Made(parts.take(1) + parts.drop(1).sortedBy { it.name }, leftOut.sorted())
    }

    /**
     * Writes the zip of [parts] to [out], and leaves [out] open. Only when this returns is the zip whole. Its comment names
     * the databases it is without ([leftOut]), so that an import can say so ([missing]).
     */
    fun zip(parts: List<Part>, out: OutputStream, leftOut: List<String> = emptyList()) {
        // Not closed when something fails: closing would end the zip properly, with the rest missing.
        val zip = ZipOutputStream(out.buffered(BUFFER))
        // A comment holds 65,535 bytes, and a name is 40 at most.
        val names = leftOut.filter(ScriptNames.NAME::matches).take(MAX_NAMED)
        if (names.isNotEmpty()) zip.setComment(WITHOUT + names.joinToString(" "))
        for (part in parts) {
            zip.putNextEntry(ZipEntry(part.name))
            part.file.inputStream().use { it.copyTo(zip, BUFFER) }
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /** Makes the backup's zip in a file and gives it to [use]. The file is gone when this returns. In home's process only. */
    internal fun <T> make(context: Context, use: (file: File, made: Made) -> T): T = work(context) { folder ->
        val made = parts(context, File(folder, "parts"))
        val file = File(folder, FILE_NAME)
        room { file.outputStream().use { zip(made.parts, it, made.leftOut) } }
        // Two copies are more than needed from here on.
        made.parts.forEach { it.file.delete() }
        use(file, made)
    }

    /**
     * The line that says whose databases aren't in the backup, or null when all are:
     * `Without the database of weight, which couldn't be copied`.
     */
    internal fun without(leftOut: List<String>): String? = when (leftOut.size) {
        0 -> null
        1 -> "Without the database of ${leftOut[0]}, which couldn't be copied"
        else -> "Without the databases of ${leftOut.dropLast(1).joinToString()} and ${leftOut.last()}, which couldn't be copied"
    }

    // ---- reading ---------------------------------------------------------------------------

    /** A plugin's database from a zip, by the plugin's name: whole and sound, in a file of ours. */
    internal class Database(val name: String, val file: File)

    /**
     * A backup as read. [leftOut]: the databases that aren't sound, with why: `database of weight (damaged)`. [made]: when
     * the text was put into the zip. Null for an older JSON, and for a zip that doesn't say.
     */
    internal class Read(val text: String, val databases: List<Database>, val leftOut: List<String>, val made: Long? = null)

    /**
     * Reads a backup from [input]: a zip, or the JSON that Kolahal 1.12 and older wrote. The first bytes tell which, not
     * a name or a type. A zip is read to its end here, into [folder], and nothing outside [folder] changes. [check] says
     * what is wrong with a database, or null ([PluginDb.check]). Without a [check], the databases aren't read.
     *
     * The zip comes from outside, so what it says of itself is not believed:
     * - Only [JSON] and the databases beside it are read, into files with names made here.
     * - Sizes are counted as the files are read, each against its limit and all together against [MAX_ALL].
     * - A file whose size or checksum isn't what the zip lists is damaged.
     *
     * Throws when there is no backup in it, or its text can't be read whole. A damaged database is left out and named.
     * [all] is [MAX_ALL], but in tests.
     */
    internal fun read(input: InputStream, folder: File, all: Long = MAX_ALL, check: ((File) -> String?)?): Read {
        val start = BufferedInputStream(input)
        if (!isZip(start)) {
            val text = ByteArrayOutputStream()
            if (!Files.copyLimited(start, text, Files.MAX_BACKUP_BYTES.toLong())) throw tooLarge("File", Files.MAX_BACKUP_BYTES.toLong())
            return Read(text.toString(Charsets.UTF_8.name()), emptyList(), emptyList())
        }
        // To a file first: a zip's list of files is at its end, so a zip that was cut short doesn't open at all.
        val file = File(folder.apply { mkdirs() }, "read.zip")
        if (!room { file.outputStream().use { Files.copyLimited(start, it, MAX_ZIP) } }) throw tooLarge("File", MAX_ZIP)
        try {
            return ZipFile(file).use { read(it, folder, all, check) }
        } catch (e: ZipException) {
            throw IllegalStateException(DAMAGED, e)
        } catch (e: IllegalArgumentException) {
            // A name in no readable encoding.
            throw IllegalStateException(DAMAGED, e)
        } catch (e: OutOfMemoryError) {
            throw IllegalStateException("there isn't enough memory to read the zip", e)
        } finally {
            file.delete()
        }
    }

    /** Whether [input] starts as a zip does. It is back at its start afterwards. */
    private fun isZip(input: BufferedInputStream): Boolean {
        val head = ByteArray(4)
        input.mark(head.size)
        var n = 0
        while (n < head.size) {
            val got = input.read(head, n, head.size - n)
            if (got < 0) break
            n += got
        }
        input.reset()
        // A file's header, or the end of a zip with no files.
        return n == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            ((head[2].toInt() == 3 && head[3].toInt() == 4) || (head[2].toInt() == 5 && head[3].toInt() == 6))
    }

    private fun read(zip: ZipFile, folder: File, all: Long, check: ((File) -> String?)?): Read {
        if (zip.size() > MAX_ENTRIES) throw IllegalStateException("the zip has too many files to be a backup")
        val entries = zip.entries().asSequence().toList()
        // Android 14 and newer don't open such a zip at all. No backup has such a name, so no Android reads one.
        if (entries.any { it.name.startsWith("/") || ".." in it.name.split('/') }) throw IllegalStateException(DAMAGED)
        val top = place(entries.map { it.name })
        val budget = Budget(all)

        val json = ByteArrayOutputStream()
        val main = entries.first { it.name == top + JSON }
        // A zip without a time gives one around 1980.
        val made = main.time.takeIf { it > YEAR_2000 }
        try {
            take(zip, main, json, Files.MAX_BACKUP_BYTES.toLong(), budget)
        } catch (e: Damaged) {
            throw IllegalStateException(if (e.large) "$JSON in the zip is larger than ${megabytes(Files.MAX_BACKUP_BYTES.toLong())}" else DAMAGED, e)
        }

        if (check == null) return Read(json.toString(Charsets.UTF_8.name()), emptyList(), emptyList(), made)
        val databases = ArrayList<Database>()
        val leftOut = ArrayList<String>()
        entries.groupBy { nameOf(it.name, top) }.forEach { (name, same) ->
            if (name == null) return@forEach
            val to = File(folder, "${databases.size + leftOut.size}$DB")
            val why = if (same.size > 1) "in the zip more than once" else try {
                room { to.outputStream().use { take(zip, same.single(), it, PluginDb.MAX_BYTES, budget) } }
                if (to.length() == 0L) "empty" else runCatching { check(to) }.getOrElse { "damaged" }
            } catch (e: Damaged) {
                if (e.large) "larger than ${megabytes(PluginDb.MAX_BYTES)}" else "damaged"
            }
            if (why == null) databases += Database(name, to)
            else {
                to.delete()
                leftOut += "database of $name ($why)"
            }
        }
        missing(zip.comment).filter { name -> databases.none { it.name == name } }.mapTo(leftOut) { "database of $it (it couldn't be copied when the backup was made)" }
        return Read(json.toString(Charsets.UTF_8.name()), databases, leftOut, made)
    }

    /** The plugins whose database a zip says it is without, from its [comment] ([zip]). Any other comment names none. */
    private fun missing(comment: String?): List<String> =
        if (comment?.startsWith(WITHOUT) != true) emptyList()
        else comment.removePrefix(WITHOUT).split(' ').filter(ScriptNames.NAME::matches).distinct().take(MAX_NAMED)

    /** What the comment of a zip begins with that is without some plugins' databases. */
    private const val WITHOUT = "Without the databases of: "
    private const val MAX_NAMED = 1_000

    /** 1 January 2000, UTC. */
    private const val YEAR_2000 = 946_684_800_000L

    /**
     * The folder of the zip that holds the backup, with its `/`, or "" for the top. GitHub's Download ZIP puts everything
     * in a folder, and the backup may be in one within it. The one nearest the top counts.
     */
    internal fun place(names: List<String>): String {
        val places = names.filter { it.substringAfterLast('/') == JSON }.map { it.removeSuffix(JSON) }
        if (places.isEmpty()) throw IllegalStateException("not a Kolahal backup (no $JSON in the zip)")
        val nearest = places.minOf { p -> p.count { it == '/' } }
        return places.filter { p -> p.count { it == '/' } == nearest }.singleOrNull()
            ?: throw IllegalStateException("the zip has more than one backup\nMake a zip of one of its folders, then import that")
    }

    /** The plugin whose database the file [entry] is, for a backup in the folder [place], or null when it is none. */
    private fun nameOf(entry: String, place: String): String? {
        val folder = place + DATABASES
        if (!entry.startsWith(folder) || !entry.endsWith(DB)) return null
        return entry.substring(folder.length).removeSuffix(DB).takeIf(ScriptNames.NAME::matches)
    }

    /** A file in the zip that isn't what the zip says, or, with [large], is over its limit. */
    private class Damaged(val large: Boolean, cause: Throwable? = null) : Exception(cause)

    /** The bytes that may still be read from the zip. */
    private class Budget(var left: Long)

    /** Writes the file [entry] to [out], counting as it goes. Throws [Damaged]; a failure of [out] is thrown on. */
    private fun take(zip: ZipFile, entry: ZipEntry, out: OutputStream, max: Long, budget: Budget) {
        val input = reading { zip.getInputStream(entry) } ?: throw Damaged(false)
        val crc = CRC32()
        var size = 0L
        input.use {
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = reading { input.read(buffer) }
                if (n < 0) break
                size += n
                budget.left -= n
                if (budget.left < 0) throw IllegalStateException("the files in the zip are over ${megabytes(MAX_ALL)} together")
                if (size > max) throw Damaged(true)
                crc.update(buffer, 0, n)
                out.write(buffer, 0, n)
            }
        }
        if (size != entry.size || crc.value != entry.crc) throw Damaged(false)
    }

    private fun <T> reading(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw Damaged(false, e)
    }

    private const val DAMAGED = "the zip is damaged or incomplete"
    private const val FULL = "The phone's storage is full"

    private fun tooLarge(what: String, max: Long) = IllegalStateException("$what is larger than ${megabytes(max)}")

    private fun megabytes(bytes: Long) = "${bytes / (1024 * 1024)} MB"

    /** Runs [block], which writes to the phone. A full phone says so in plain words. */
    private fun <T> room(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw RunFiles.plain(e)
    }

    // ---- the folder a backup is made or read in --------------------------------------------

    private const val DIR = "backup-work"

    /** The folders in use now. Any other in [DIR] was left by a process that was stopped. */
    private val live: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun root(context: Context) = File(context.noBackupFilesDir, DIR)

    /**
     * Gives [block] a new folder and deletes it afterwards. Not in the cache: Android may empty that at any time when
     * the phone is short of room, also half way through a restore. In home's process only.
     */
    internal fun <T> work(context: Context, block: (File) -> T): T {
        sweep(context)
        val folder = File(root(context), UUID.randomUUID().toString())
        live += folder.name
        try {
            if (!folder.mkdirs()) throw IOException("can't write to the phone's storage")
            return block(folder)
        } finally {
            folder.deleteRecursively()
            live -= folder.name
        }
    }

    /** Deletes what a stopped process left. Home calls this when it starts, and [work] before each use. */
    internal fun sweep(context: Context) {
        root(context).listFiles()?.filter { it.name !in live }?.forEach { it.deleteRecursively() }
    }
}
