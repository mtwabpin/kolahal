// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import okhttp3.MediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.File
import java.io.FilterOutputStream
import java.util.Base64
import java.util.UUID

/**
 * One run's `http.base64` ([HostApi.httpBase64]): marks that stand for files in a request's body, as those of
 * `secrets.get` stand for secrets ([RunSecrets]). The script puts a mark in the JSON it sends, and the file goes there
 * as Base64 while the request is sent. So a file of tens of MB is never a text in the script, or whole in memory.
 */
internal class FileMarks {
    /** This run's own number, so a mark means nothing in another run. */
    private val nonce = UUID.randomUUID().toString().replace("-", "").take(12)

    /** ASCII letters, digits and underscores, which JSON carries unchanged. */
    private val marks = Regex("__kolahal_file_([0-9]{1,6})_${nonce}__")
    private val files = ArrayList<File>()

    /** The mark that stands for [file], which must stay as it is until the run ends. */
    fun mark(file: File): String = synchronized(files) {
        val known = files.indexOf(file)
        val n = if (known >= 0) known else files.size.also { files += file }
        "__kolahal_file_${n}_${nonce}__"
    }

    fun isIn(text: String): Boolean = marks.containsMatchIn(text)

    /** [text] as the body of a request of type [type], with its files, or null when it has no mark. */
    fun body(text: String, type: MediaType?): Body? {
        val pieces = ArrayList<Any>()
        // An empty text has the type that OkHttp makes of [type] for every text: with its charset.
        val resolved = "".toRequestBody(type).contentType()
        val charset = resolved?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        var from = 0
        for (m in marks.findAll(text)) {
            val file = synchronized(files) { files.getOrNull(m.groupValues[1].toInt()) } ?: continue
            pieces += text.substring(from, m.range.first).toByteArray(charset)
            pieces += file
            from = m.range.last + 1
        }
        if (pieces.isEmpty()) return null
        pieces += text.substring(from).toByteArray(charset)
        return Body(pieces, resolved)
    }

    /** Text as bytes, and files that go as Base64 between them. It can be sent more than once, as a redirect may ask. */
    class Body internal constructor(private val pieces: List<Any>, private val type: MediaType?) : RequestBody() {
        val files: List<File> get() = pieces.filterIsInstance<File>().distinct()

        override fun contentType(): MediaType? = type

        /** Known before it is sent, as many sites refuse a body without its length. Base64 has 4 characters for each 3 bytes begun. */
        override fun contentLength(): Long = pieces.sumOf { if (it is File) (it.length() + 2) / 3 * 4 else (it as ByteArray).size.toLong() }

        override fun writeTo(sink: BufferedSink) {
            for (piece in pieces) {
                if (piece !is File) {
                    sink.write(piece as ByteArray)
                    continue
                }
                // Closing the encoder writes the last characters. It must not close the request.
                val open = object : FilterOutputStream(sink.outputStream()) {
                    override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                    override fun close() = flush()
                }
                Base64.getEncoder().wrap(open).use { encoder -> piece.inputStream().use { it.copyTo(encoder, BUFFER) } }
            }
        }
    }

    private companion object {
        const val BUFFER = 48 * 1024
    }
}
