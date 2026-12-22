// LAST_UPDATED: [2026-12-22 Tue 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.os.Build
import androidx.annotation.RequiresApi
import com.mtwabpin.kolahal.script.Net.hopGuard
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.InetAddress
import java.net.ProtocolException
import java.net.Socket
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** One HTTP client for the whole app: scripts, feeds, pictures in the log, Get more scripts, `update` and currency rates. */
object Net {
    const val USER_AGENT = "Kolahal-Launcher/0.1 (+https://github.com/mtwabpin)"

    /** The longest time a whole request may take, redirects included. A script's own run may set less. */
    const val CALL_TIMEOUT_MS = 30_000L

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .addNetworkInterceptor(hopGuard)
            .apply { if (Build.VERSION.SDK_INT >= 37) runCatching { offerPostQuantum(this) } }
            .build()
    }

    /**
     * The key exchanges a secure connection offers, most preferred first: the post-quantum hybrid that
     * browsers offer, then the ones Android offers on its own. Some sites take only the hybrid and turn
     * down a phone that doesn't offer it (kerkour.com: "handshake failure"). A site that doesn't know it
     * takes x25519, whose key goes in the same first message, so no site needs another round trip.
     */
    val NAMED_GROUPS = arrayOf("X25519MLKEM768", "x25519", "secp256r1", "secp384r1")

    /**
     * Secure connections offer [NAMED_GROUPS]. Android 17 lets an app ask for them; before it, Android
     * offers only x25519, P-256 and P-384 and has no way to add the hybrid. The trust manager and the
     * context are the ones OkHttp makes itself, so certificates are checked as before.
     */
    @RequiresApi(37)
    private fun offerPostQuantum(builder: OkHttpClient.Builder) {
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        builder.sslSocketFactory(GroupsSocketFactory(context.socketFactory, NAMED_GROUPS), trust)
    }

    /**
     * [delegate]'s sockets, each offering [groups] ([SSLParameters.setNamedGroups]). A socket that
     * refuses them keeps its own.
     */
    @RequiresApi(37)
    internal class GroupsSocketFactory(
        private val delegate: SSLSocketFactory,
        private val groups: Array<String>,
    ) : SSLSocketFactory() {
        private fun <T : Socket> offer(socket: T): T {
            if (socket is SSLSocket) runCatching {
                socket.sslParameters = socket.sslParameters.apply { namedGroups = groups }
            }
            return socket
        }

        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
        override fun createSocket(): Socket = offer(delegate.createSocket())
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
            offer(delegate.createSocket(s, host, port, autoClose))

        override fun createSocket(host: String, port: Int): Socket = offer(delegate.createSocket(host, port))
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            offer(delegate.createSocket(host, port, localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket = offer(delegate.createSocket(host, port))
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            offer(delegate.createSocket(address, port, localAddress, localPort))
    }

    /**
     * [client] without redirects: a script's request follows them itself, one hop at a time ([follow]).
     * It shares [client]'s connections.
     */
    val oneHop: OkHttpClient by lazy {
        client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    }

    /** The most redirects one request follows, as OkHttp follows. */
    const val MAX_REDIRECTS = 20

    /** The status codes that redirect, as OkHttp takes them. */
    private val REDIRECTS = setOf(300, 301, 302, 303, 307, 308)

    /**
     * Sends [first] and each redirect that may be followed ([redirect]), and returns the first answer that
     * isn't one: a redirect that isn't followed is returned as it came. [check] runs before each hop is
     * looked up or sent, and throws to stop it. [credentials]: the request carries a key or a password
     * outside its Authorization header, which counts by itself. [newCall] makes the call of one hop, on a
     * client that follows no redirects ([oneHop]). More than [MAX_REDIRECTS] redirects throw, with
     * OkHttp's message.
     */
    fun follow(
        first: Request,
        check: (Request) -> Unit,
        credentials: Boolean = false,
        newCall: (Request) -> okhttp3.Call,
    ): Response {
        // Read from the first request: a hop to another port drops the header, and the body is still private.
        val holdsKey = credentials || first.header("Authorization") != null
        var request = first
        var redirects = 0
        while (true) {
            check(request)
            val response = newCall(request).execute()
            val next = redirect(request, response.code, response.header("Location"), holdsKey) ?: return response
            response.close()
            if (++redirects > MAX_REDIRECTS) throw ProtocolException("Too many follow-up requests: $redirects")
            request = next
        }
    }

    /**
     * The request that a [code] answer to [request] with [location] asks for. Null when there is none to
     * send: [code] isn't a redirect, [location] is missing or not a web address, or the redirect may not
     * be followed.
     * - 301, 302 and 303 (and 300) turn a POST into a GET without its body, as browsers do. GET, HEAD and
     *   PROPFIND stay as they are, and a QUERY too except on 303, which makes it a GET.
     * - Any other method (PUT, PATCH, DELETE, MKCOL, …) isn't followed there: the page a GET would bring
     *   back says nothing of whether the change was made.
     * - 307 and 308 keep the method and the body.
     * - A body never goes on from https to http, nor to another host when the request carries
     *   [credentials]: what is sent with a password is meant for the site that asked for it.
     * - A relative [location] is read against the request's address. Https to http is followed without a body.
     * - On another host, port or scheme, the Authorization header is dropped.
     */
    fun redirect(
        request: Request,
        code: Int,
        location: String?,
        credentials: Boolean = request.header("Authorization") != null,
    ): Request? {
        if (code !in REDIRECTS) return null
        val url = location?.let { request.url.resolve(it) } ?: return null
        val from = request.url
        // It keeps the method and the body unless it becomes a GET.
        val next = request.newBuilder()
        if (keepsMethod(request.method, code)) {
            val sendsBody = request.body?.let { it.contentLength() != 0L } == true
            if (sendsBody && ((from.isHttps && !url.isHttps) || (credentials && from.host != url.host))) return null
        } else {
            if (request.method != "POST" && request.method != "QUERY") return null
            next.method("GET", null)
                .removeHeader("Transfer-Encoding")
                .removeHeader("Content-Length")
                .removeHeader("Content-Type")
        }
        if (from.host != url.host || from.port != url.port || from.scheme != url.scheme) {
            next.removeHeader("Authorization")
        }
        return next.url(url).build()
    }

    /** Whether a [code] redirect asks for the same [method] again ([redirect]). */
    private fun keepsMethod(method: String, code: Int): Boolean = when (code) {
        307, 308 -> true
        303 -> method == "GET" || method == "HEAD" || method == "PROPFIND"
        else -> method == "GET" || method == "HEAD" || method == "PROPFIND" || method == "QUERY"
    }

    /** A check that every hop of a request must pass before it is sent, redirects included ([hopGuard]). */
    fun interface HopCheck {
        /** Throws an IOException to stop [hop]. */
        fun check(hop: okhttp3.Request)
    }

    private val hopGuard = Interceptor { chain ->
        chain.request().tag(HopCheck::class.java)?.check(chain.request())
        chain.proceed(chain.request())
    }

    /** [link], normalized, if it is an http(s) link. Null for any other scheme (tel:, upi:, intent:, file: …). */
    fun webUrl(link: String?): String? = link?.trim()?.toHttpUrlOrNull()?.toString()

    /** A simple blocking GET. Returns the body, or throws with the HTTP status. */
    fun get(url: String): String {
        val request = okhttp3.Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return resp.body.string()
        }
    }
}
