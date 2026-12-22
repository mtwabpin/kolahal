// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * What a plugin does in its folder ([PluginFolders]), the [tree] the picker gave: the files at its top, and
 * nothing in a folder inside it.
 * - A name never becomes an address. It is looked up among what the folder says it holds ([find]), and the
 *   address is made from the id found there. So a crafted name finds nothing.
 * - A file is replaced whole, or not at all: its new content is written beside it first, under a name no
 *   plugin can use ([PART]), and takes its place only then ([put]).
 * - [Gone] is thrown when the folder can't be opened: it was deleted, or its grant is lost.
 */
internal class PluginFiles(private val context: Context, private val tree: Uri) {
    /** A file in the folder. [size] is in bytes and [changed] in milliseconds; null when its app doesn't say. */
    class Entry(val name: String, val size: Long?, val changed: Long?, internal val id: String, internal val folder: Boolean)

    /** The folder can't be opened. */
    class Gone(cause: Throwable? = null) : IOException(PluginFolders.LOST, cause)

    private val resolver get() = context.contentResolver
    private val root: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun address(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    /** The folder's own name, or null when it can't be opened. */
    fun displayName(): String? = runCatching {
        resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0).orEmpty() else null
        }
    }.getOrNull()

    /** Whether files can be made in it. */
    fun canCreate(): Boolean = runCatching {
        resolver.query(root, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { c ->
            c.moveToFirst() && c.getInt(0) and Document.FLAG_DIR_SUPPORTS_CREATE != 0
        }
    }.getOrNull() == true

    /** All that is at the folder's top, as its app lists it. */
    private fun children(): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cursor = try {
            resolver.query(uri, COLUMNS, null, null, null)
        } catch (e: RuntimeException) {
            // The grant is lost, the folder is gone, or its app was removed: which of them, each app says its own way.
            throw Gone(e)
        } ?: throw Gone()
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    // A file that has no bytes of its own, as a cloud drive's documents, can't be read as one.
                    if (!c.isNull(5) && c.getInt(5) and Document.FLAG_VIRTUAL_DOCUMENT != 0) continue
                    add(
                        Entry(
                            name,
                            if (c.isNull(3)) null else c.getLong(3),
                            if (c.isNull(4)) null else c.getLong(4),
                            id = c.getString(0) ?: continue,
                            folder = mime == Document.MIME_TYPE_DIR,
                        )
                    )
                }
            }
        }
    }

    /** The names of everything at the folder's top. Empty when it can't be opened. */
    fun names(): Set<String> = try {
        children().mapTo(HashSet()) { it.name }
    } catch (_: Gone) {
        emptySet()
    }

    /** The files a plugin sees, by name: not folders, and not a file whose name it couldn't use ([nameProblem]). */
    fun list(): List<Entry> = children().filter { !it.folder && nameProblem(it.name) == null }.sortedBy { it.name }

    /**
     * The file called [name], or null. One whose name differs only in capitals counts when there is no other:
     * Android's shared storage takes the two for one file.
     */
    fun find(name: String): Entry? = named(list(), name)

    private fun named(files: List<Entry>, name: String): Entry? =
        files.firstOrNull { it.name == name } ?: files.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Opens [file] to read. */
    fun open(file: Entry): InputStream = try {
        resolver.openInputStream(address(file.id))
    } catch (e: SecurityException) {
        throw Gone(e)
    } catch (_: java.io.FileNotFoundException) {
        null
    } ?: throw IOException("${file.name} can't be opened")

    /** Deletes the file called [name]. Whether there was one. */
    fun delete(name: String): Boolean = synchronized(lock(tree)) {
        val file = find(name) ?: return false
        remove(file.id) || throw IOException("$name can't be deleted")
    }

    /**
     * Makes [name] a file with what [write] writes, in place of the one there. [write] may be called twice: when the
     * folder's app can't rename a file. [going] is asked before the old file goes, and throws when the run is over.
     * Whatever fails, the part written so far is deleted.
     */
    fun put(name: String, going: () -> Unit = {}, write: (OutputStream) -> Unit): Unit =
        synchronized(lock(tree)) { putNow(name, going, write) }

    private fun putNow(name: String, going: () -> Unit, write: (OutputStream) -> Unit) {
        val here = children()
        if (here.any { it.folder && it.name.equals(name, ignoreCase = true) }) throw IOException("$name is a folder there\nUse another name")
        clearParts(here)
        val part = create(PART + parts.incrementAndGet(), OTHER)
        var placed = false
        try {
            fill(part, write)
            going()
            named(here.filter { !it.folder }, name)?.let { if (!remove(it.id)) throw IOException("$name can't be replaced") }
            placed = rename(part, name)
            if (!placed) fillNew(name, write)
        } finally {
            if (!placed) runCatching { DocumentsContract.deleteDocument(resolver, part) }
        }
    }

    /** Writes a new file called [name] at once, for a folder whose app can't rename. */
    private fun fillNew(name: String, write: (OutputStream) -> Unit) {
        val file = create(name, typeOf(name))
        try {
            fill(file, write)
            if (nameOf(file) != name) throw IOException("The folder can't hold a file called $name\nUse another name")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, file) }
            throw e
        }
    }

    private fun fill(file: Uri, write: (OutputStream) -> Unit) {
        val out = try {
            resolver.openOutputStream(file, "w")
        } catch (e: SecurityException) {
            throw Gone(e)
        } ?: throw IOException(REFUSED)
        out.use(write)
    }

    private fun create(name: String, type: String): Uri = try {
        DocumentsContract.createDocument(resolver, root, type, name)
    } catch (e: SecurityException) {
        throw Gone(e)
    } catch (e: java.io.FileNotFoundException) {
        throw Gone(e)
    } catch (e: IllegalStateException) {
        // How Android's storage says that it couldn't make the file.
        throw IOException(REFUSED, e)
    } ?: throw IOException(REFUSED)

    /** Whether the file at [file] is called [name] now. A name the app changed (`report (1).pdf`) isn't it. */
    private fun rename(file: Uri, name: String): Boolean {
        val now = runCatching { DocumentsContract.renameDocument(resolver, file, name) }.getOrNull() ?: return false
        if (nameOf(now) == name) return true
        // Its address may be another one since: this one goes here, as the caller knows only the first.
        if (now != file) runCatching { DocumentsContract.deleteDocument(resolver, now) }
        return false
    }

    private fun nameOf(file: Uri): String? = runCatching {
        resolver.query(file, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun remove(id: String): Boolean = try {
        DocumentsContract.deleteDocument(resolver, address(id))
    } catch (e: SecurityException) {
        throw Gone(e)
    } catch (_: Exception) {
        false
    }

    /** Deletes what a killed process left half written. Under the folder's lock, so no other run is writing one now. */
    fun clearParts(): Unit = synchronized(lock(tree)) { clearParts(children()) }

    private fun clearParts(here: List<Entry>) {
        here.filter { !it.folder && it.name.startsWith(PART) }.forEach { file ->
            runCatching { DocumentsContract.deleteDocument(resolver, address(file.id)) }
        }
    }

    companion object {
        /** The longest name, in characters. */
        const val MAX_NAME = 120

        /** The longest name in bytes: Android's storage takes 255, and shortens a longer one without a word. */
        private const val MAX_NAME_BYTES = 240

        /** The most text [HostApi.filesRead] gives, in bytes. */
        const val MAX_TEXT = 4L * 1024 * 1024

        /** How a file that is still being written is called. No plugin can use the name, as it starts with a dot. */
        internal const val PART = ".kolahal-part-"

        private const val REFUSED = "The folder refused the file"
        private const val OTHER = "application/octet-stream"

        /** What Android's storage puts a `_` in place of. The file would then not be there under its own name. */
        private const val NOT_IN_NAMES = ":*?\"<>|"

        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )

        private val parts = AtomicInteger()

        /** One lock for each folder: two plugins may have the same one. Every run is in one process. */
        private val locks = ConcurrentHashMap<Uri, Any>()
        private fun lock(tree: Uri): Any = locks.getOrPut(tree) { Any() }

        /** Why [name] can't be a file's name, or null when it can. */
        fun nameProblem(name: String): String? = when {
            name.isBlank() -> "A file needs a name"
            name.length > MAX_NAME || name.toByteArray().size > MAX_NAME_BYTES -> "The file name is too long\nAt most $MAX_NAME characters"
            '/' in name || '\\' in name -> "A file name can't have / or \\\nA plugin's folder has no folders inside"
            name.startsWith('.') -> "A file name can't start with a dot"
            name.any { it.isISOControl() } -> "A file name can't have line breaks or control characters"
            name.any { it in NOT_IN_NAMES } -> "A file name can't have ${NOT_IN_NAMES.toList().joinToString(" ")}"
            else -> null
        }

        /** The type of a file by its [name], for the folder's app and for a request that sends it. */
        fun typeOf(name: String): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: OTHER

        /** [bytes] as text, or null when they aren't text in UTF-8. */
        fun textOf(bytes: ByteArray): String? = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString().takeIf { '\u0000' !in it }
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
