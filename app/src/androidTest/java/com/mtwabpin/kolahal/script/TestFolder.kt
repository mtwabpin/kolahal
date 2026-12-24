// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileNotFoundException

/**
 * A folder as Android's folder picker gives it, over [dir], for tests: a [DocumentsProvider] of its own that no
 * other app sees and that needs no pick. It can have folders in it. [context] is the app's, with this folder's provider behind its resolver.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal class TestFolder(base: Context, val dir: File) {
    private val files = Provider(dir)

    /** The folder's address, as [PluginFolders.remember] takes it. */
    val tree: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT)

    val context: Context = object : ContextWrapper(base) {
        private val resolver = ContentResolver.wrap(files)
        override fun getContentResolver(): ContentResolver = resolver
    }

    /** The folder's permission is lost: Android refuses every call. */
    var lost by files::lost

    /** Its app can't rename a file. */
    var renames by files::renames

    init {
        files.attachInfo(base, ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
        })
    }

    private class Provider(private val dir: File) : DocumentsProvider() {
        @Volatile
        var lost = false

        @Volatile
        var renames = true

        override fun onCreate() = true
        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))

        private fun allowed() {
            if (lost) throw SecurityException("Permission Denial")
        }

        private fun file(id: String): File {
            allowed()
            val file = if (id == ROOT) dir else File(dir, id.removePrefix("$ROOT/"))
            return if (file.exists()) file else throw FileNotFoundException(id)
        }

        private fun MatrixCursor.add(id: String, file: File) {
            val row = newRow()
            for (column in columnNames) row.add(
                column,
                when (column) {
                    Document.COLUMN_DOCUMENT_ID -> id
                    Document.COLUMN_DISPLAY_NAME -> file.name
                    Document.COLUMN_MIME_TYPE -> if (file.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"
                    Document.COLUMN_SIZE -> file.length()
                    Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                    Document.COLUMN_FLAGS -> if (file.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE
                    else -> null
                },
            )
        }

        private fun cursor(projection: Array<out String>?) = MatrixCursor(projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME))

        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
            cursor(projection).apply { add(documentId, file(documentId)) }

        override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
            cursor(projection).apply { file(parentDocumentId).listFiles().orEmpty().forEach { add("$parentDocumentId/${it.name}", it) } }

        override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith("$parentDocumentId/")

        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))

        /** As Android's storage: a name that is taken gets a number. */
        override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
            val parent = file(parentDocumentId)
            var file = File(parent, displayName)
            var n = 0
            while (file.exists()) file = File(parent, "${displayName.substringBeforeLast('.')} (${++n}).${displayName.substringAfterLast('.')}")
            check(if (mimeType == Document.MIME_TYPE_DIR) file.mkdir() else file.createNewFile()) { "Failed to create $file" }
            return "$parentDocumentId/${file.name}"
        }

        override fun renameDocument(documentId: String, displayName: String): String {
            if (!renames) throw UnsupportedOperationException("Rename not supported")
            val to = File(dir, displayName)
            check(!to.exists() && file(documentId).renameTo(to)) { "Failed to rename to $to" }
            return "$ROOT/$displayName"
        }

        override fun deleteDocument(documentId: String) {
            check(file(documentId).deleteRecursively()) { "Failed to delete $documentId" }
        }

        override fun getDocumentType(documentId: String): String =
            if (file(documentId).isDirectory) Document.MIME_TYPE_DIR
            else MimeTypeMap.getSingleton().getMimeTypeFromExtension(documentId.substringAfterLast('.', "")) ?: "application/octet-stream"
    }

    private companion object {
        const val AUTHORITY = "com.mtwabpin.kolahal.test.files"
        const val ROOT = "root"
    }
}
