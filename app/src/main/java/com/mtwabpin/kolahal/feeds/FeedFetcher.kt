// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.content.Context
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Net
import com.mtwabpin.kolahal.script.RssParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackReader
import java.io.Reader
import java.nio.charset.Charset
import javax.net.ssl.SSLException
import kotlin.coroutines.resumeWithException

/**
 * Downloads and stores feeds. It uses conditional GETs (ETag / Last-Modified), so an unchanged feed
 * costs only a 304 and no parsing. Every attempt is recorded in `feeds.last_status`.
 */
class FeedFetcher(context: Context) {
    private val repo = FeedRepository.get(context)

    /**
     * Result for one feed.
     * - [error] is null on success (including 304). Else it is why, for the log ([reason]): a first
     *   line, perhaps with a hint under it.
     * - [first] is true when this was the feed's first successful fetch. Then [newItems] is its
     *   backlog, not news.
     */
    data class Result(
        val feed: Feed,
        val newItems: List<FeedItem>,
        val error: String?,
        val first: Boolean = false
    )

    /**
     * Fetches [feed] and stores the items not seen before. Returns them newest first (empty on 304).
     * A failure is recorded as `error: ...` and thrown again.
     */
    suspend fun fetch(feed: Feed): List<FeedItem> = fetch(feed) {}

    /** [fetch], which hands the new items to [stored] once they are in the database: a cancellation right after would lose them. */
    private suspend fun fetch(feed: Feed, stored: (List<FeedItem>) -> Unit): List<FeedItem> = withContext(Dispatchers.IO) {
        try {
            fetchInternal(feed).also(stored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            runCatching { repo.recordFetch(feed.id, "error: ${describe(e)}") }
            throw e
        }
    }

    /**
     * Fetches one feed and returns its new items, or why it failed. A cancellation is thrown on, unless the new
     * items were stored by then: they are returned, as no later fetch finds them new.
     */
    suspend fun fetchOne(feed: Feed): Result {
        var done: Result? = null
        return try {
            val first = repo.neverFetched(feed.id)
            Result(feed, fetch(feed) { done = Result(feed, it, null, first) }, null, first)
        } catch (e: CancellationException) {
            done ?: throw e
        } catch (e: Throwable) {
            Result(feed, emptyList(), reason(e))
        }
    }

    private suspend fun fetchInternal(feed: Feed): List<FeedItem> {
        val request = Request.Builder()
            .url(feed.url)
            .header("User-Agent", Net.USER_AGENT)
            .header(
                "Accept",
                "application/rss+xml, application/atom+xml, application/rdf+xml, application/xml;q=0.9, text/xml;q=0.9, */*;q=0.5"
            )
            .apply {
                feed.etag?.let { header("If-None-Match", it) }
                feed.lastModified?.let { header("If-Modified-Since", it) }
                login(feed.url)?.let { header("Authorization", it) }
            }
            .build()
        val download = download(Net.client.newCall(request))
        if (download == null) {
            repo.recordFetch(feed.id, "not modified")
            return emptyList()
        }
        val (parsed, etag, lastModified) = download

        if (parsed.items.isEmpty() && parsed.title == null) throw IOException("not a feed")
        // Asked before its items are stored and this fetch is recorded.
        val first = repo.neverFetched(feed.id)
        val fresh = repo.insertItems(feed.id, parsed.items.map {
            FeedRepository.NewItem(
                // guid uses the raw link, not the safe one, so duplicate checks against existing rows still work.
                guid = it.id.ifBlank { it.link ?: it.title },
                title = it.title,
                link = safeLink(it.link, feed.url),
                publishedText = it.date,
                summary = it.summary,
                image = it.image,
                author = it.author,
                durationS = it.duration,
                comments = it.comments,
                published = it.published,
            )
        })
        val newTitle = parsed.title?.takeIf { feed.title.isNullOrBlank() && it.isNotBlank() }
        val n = parsed.items.size
        val status =
            if (first) "ok · $n ${if (n == 1) "item" else "items"}" else "ok · ${fresh.size} new"
        repo.recordFetch(feed.id, status, etag, lastModified, newTitle, parsed.icon)
        return fresh
    }

    /**
     * Runs [call] asynchronously and parses the feed as its body arrives, on OkHttp's thread.
     * Returns (feed, ETag, Last-Modified), or null on 304. Canceling the coroutine cancels the call,
     * which also stops a body read in progress.
     */
    private suspend fun download(call: Call): Triple<RssParser.Feed, String?, String?>? =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    // If the continuation was already canceled, it ignores this.
                    cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use { resp ->
                            when {
                                resp.code == 304 -> null
                                !resp.isSuccessful -> throw IOException("HTTP ${resp.code}")
                                else -> Triple(
                                    RssParser.parse(reader(resp)),
                                    resp.header("ETag"),
                                    resp.header("Last-Modified")
                                )
                            }
                        }
                    }
                    cont.resumeWith(result)
                }
            })
        }

    /**
     * The body as text, read as it arrives. The parser stops after its last item, so a long feed's
     * end is never downloaded; reading more than [MAX_BODY_BYTES] fails. The charset is the one the
     * server names, else the one a byte-order mark names, else the XML prolog's, else UTF-8.
     */
    private fun reader(resp: Response): Reader {
        val body = resp.body
        val stream = BufferedInputStream(Capped(body.byteStream(), MAX_BODY_BYTES.toLong()))
        stream.mark(HEAD_BYTES)
        // readNBytes needs Android 13.
        val buffer = ByteArray(HEAD_BYTES)
        var got = 0
        while (got < HEAD_BYTES) {
            val n = stream.read(buffer, got, HEAD_BYTES - got)
            if (n < 0) break
            got += n
        }
        val head = buffer.copyOf(got)
        stream.reset()
        val charset = body.contentType()?.charset() ?: bomCharset(head) ?: xmlDeclaredCharset(head)
        ?: Charsets.UTF_8
        // The parser takes no byte-order mark.
        val text = PushbackReader(InputStreamReader(stream, charset), 1)
        val first = text.read()
        if (first >= 0 && first != '\uFEFF'.code) text.unread(first)
        return text
    }

    /** [source], failing once more than [max] bytes have been read from it. */
    private class Capped(source: InputStream, private val max: Long) : FilterInputStream(source) {
        private var count = 0L

        private fun counted(n: Int): Int {
            if (n > 0) count += n
            if (count > max) throw IOException("feed too large (> ${max / (1024 * 1024)} MB)")
            return n
        }

        override fun read(): Int = super.read().also { if (it >= 0) counted(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = counted(super.read(b, off, len))

        override fun skip(n: Long): Long = super.skip(n).also { counted(it.toInt()) }

        override fun markSupported(): Boolean = false
    }

    companion object {
        /**
         * The most bytes read of one feed. A feed is parsed as it is read, and the parser stops at
         * [RssParser.MAX_ITEMS] items, so only a feed whose items take more than this fails.
         */
        const val MAX_BODY_BYTES = 30 * 1024 * 1024

        /** The bytes read ahead for a byte-order mark and the XML prolog. */
        private const val HEAD_BYTES = 256

        private val ENCODING = Regex("^<\\?xml[^>]*encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']")

        /**
         * Returns the charset named by a byte-order mark at the start. This is checked before the
         * prolog, because a UTF-16 prolog can't be read as bytes, and XML lets the mark decide.
         */
        internal fun bomCharset(bytes: ByteArray): Charset? {
            fun startsWith(vararg b: Int) =
                bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
            return when {
                startsWith(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8
                startsWith(0xFE, 0xFF) -> Charsets.UTF_16BE
                startsWith(0xFF, 0xFE) -> Charsets.UTF_16LE
                else -> null
            }
        }

        /** Reads `encoding="..."` from the XML prolog. Used when the server didn't send a charset. */
        internal fun xmlDeclaredCharset(bytes: ByteArray): Charset? {
            val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1).trimStart(
                '\uFEFF',
                ' ',
                '\n',
                '\r',
                '\t'
            )
            val name = ENCODING.find(head)?.groupValues?.get(1) ?: return null
            return runCatching { Charset.forName(name) }.getOrNull()
        }

        /**
         * Returns an item link that is safe to pass to ACTION_VIEW. A relative [link] is resolved
         * against [feedUrl]. The result is kept only when it is http(s). Anything else (javascript:,
         * intent:, file:, content:, garbage) becomes null.
         *
         * The name and password in a feed's address ([login]) stay out of it: an item's link is shared, copied and logged.
         */
        internal fun safeLink(link: String?, feedUrl: String): String? {
            val raw = link?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val resolved = raw.toHttpUrlOrNull()
                ?: if (SCHEME.containsMatchIn(raw)) null else feedUrl.toHttpUrlOrNull()
                    ?.newBuilder()?.username("")?.password("")?.build()
                    ?.resolve(raw)
            return resolved?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()
        }

        /**
         * The name and password in a feed's address (`https://me:secret@example.com/feed`), as the header that
         * gives them to its server; null with none. OkHttp leaves them out of the request by itself, and
         * drops the header when the server sends the request on to another site.
         */
        internal fun login(url: String): String? {
            val address = url.toHttpUrlOrNull() ?: return null
            if (address.username.isEmpty() && address.password.isEmpty()) return null
            return Credentials.basic(address.username, address.password, Charsets.UTF_8)
        }

        /** An explicit URI scheme (RFC 3986). Links with a scheme are never resolved relative to the feed. */
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

        /** The reason in one line, for `last_status`: [reason]'s lines joined. */
        fun describe(e: Throwable): String = reason(e).replace("\n", ": ").takeWhole(120)

        /**
         * Why a fetch failed, for the log. Mostly the first line that says something, at most 120
         * characters, else the exception's name. A secure connection that failed says so, with the
         * reason TLS gives under it as a hint (`SSLV3_ALERT_HANDSHAKE_FAILURE`), not the library's
         * "Read error: ssl=0x…: Failure in SSL library, usually a protocol error".
         */
        fun reason(e: Throwable): String {
            val tls = generateSequence(e) { it.cause }.take(8).firstOrNull { it is SSLException }
                ?: return firstLine(e)
            val hint = TLS_REASON.find(tls.message.orEmpty())?.groupValues?.get(1)
                ?: firstLine(tls).replace(SSL_POINTER, "")
            return "Secure connection failed\n${hint.takeWhole(120)}"
        }

        private fun firstLine(e: Throwable): String =
            e.message?.lines()?.firstOrNull { it.isNotBlank() }?.takeWhole(120) ?: e.javaClass.simpleName

        /** BoringSSL's reason in Conscrypt's message: `error:10000410:SSL routines:OPENSSL_internal:SSLV3_ALERT_HANDSHAKE_FAILURE (…)`. */
        private val TLS_REASON = Regex("OPENSSL_internal:([A-Z0-9_]+)")

        /** The native address Conscrypt puts in its message, which says nothing to a person. */
        private val SSL_POINTER = Regex("ssl=0x[0-9a-fA-F]+: ")
    }
}
