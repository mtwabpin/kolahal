// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.data.takeWhole
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

/** Pure URL helpers for feeds. They use no Android APIs, so they are unit-tested on the JVM. */
object FeedUrl {
    /** The longest feed address, in characters: about what web servers take. */
    private const val MAX_LENGTH = 8_000

    /**
     * Normalizes a feed address that the user typed:
     * - trims spaces
     * - adds https when there is no scheme, and maps `feed://` to https
     * - lowercases the scheme and host
     * - drops the fragment and a default port
     *
     * Returns null when the result isn't an http(s) URL with a host, or [raw] is over [MAX_LENGTH] characters.
     */
    fun normalize(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty() || s.length > MAX_LENGTH || s.any { it.isWhitespace() }) return null
        when {
            s.startsWith("feed://", ignoreCase = true) -> s = "https://" + s.substring(7)
            s.startsWith("feed:", ignoreCase = true) -> s = s.substring(5) // feed:https://...
        }
        if (!s.contains("://")) s = "https://$s"
        val uri = runCatching { URI(s) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        // java.net.URI finds no host in an international name (bücher.de), nor beside a login with an @ of its own
        // (me@example.com:secret@…), and then no login and no port either. OkHttp finds all three, the name as punycode.
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() }
        val read = if (host == null) s.toHttpUrlOrNull() ?: return null else null
        val login = if (read == null) uri.rawUserInfo
        else read.encodedUsername + if (read.encodedPassword.isEmpty()) "" else ":" + read.encodedPassword
        val port = (read?.port ?: uri.port)
            .takeUnless { it == -1 || (scheme == "http" && it == 80) || (scheme == "https" && it == 443) }
        return buildString {
            append(scheme).append("://")
            login?.takeIf { it.isNotEmpty() }?.let { append(it).append('@') }
            append(host ?: read?.host)
            port?.let { append(':').append(it) }
            append(uri.rawPath.orEmpty().ifEmpty { "/" })
            uri.rawQuery?.let { append('?').append(it) }
        }
    }

    /**
     * [url] as Kolahal shows it: without the name and password it may have (`https://me:secret@example.com/feed`). Every line,
     * message and page that names an address takes it from here. The feed keeps the whole one, which its fetches and a
     * backup need, and **Edit address** shows it. [url] may be as typed: with no scheme, or no address at all.
     */
    fun shown(url: String): String {
        val from = url.indexOf("://").let { if (it < 0) 0 else it + 3 }
        val end = url.indexOfAny(charArrayOf('/', '?', '#'), from).let { if (it < 0) url.length else it }
        val at = url.lastIndexOf('@', end - 1).takeIf { it >= from } ?: return url
        return url.substring(0, from) + url.substring(at + 1)
    }

    /** The host of [url], without `www.`: a feed's name before its first fetch. */
    fun host(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: shown(url)

    /**
     * Short label for log lines, at most [max] chars. It is the feed title, or else the host without `www.`.
     * A subtitle after ": " or " - " is dropped ("Hacker News: Front Page" → "Hacker News").
     */
    fun shortName(title: String?, url: String, max: Int = 16): String {
        val base = title?.trim()?.split(": ", " - ", " | ", " – ")?.first()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: host(url)
        return if (base.length > max) base.takeWhole(max - 1).trimEnd() + "…" else base
    }
}
