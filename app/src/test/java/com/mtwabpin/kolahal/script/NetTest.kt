// LAST_UPDATED: [2026-12-22 Tue 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.ProtocolException
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

class NetTest {
    @Test
    fun webLinksOnly() {
        assertEquals("https://example.com/a", Net.webUrl(" https://example.com/a "))
        assertNull(Net.webUrl("upi://pay?pa=x@y&am=9"))
        assertNull(Net.webUrl("tel:*21*123#"))
        assertNull(Net.webUrl("intent://x#Intent;end"))
        assertNull(Net.webUrl("file:///sdcard/x"))
    }

    private fun post(url: String = "https://a.example.com/x", method: String = "POST") = Request.Builder().url(url)
        .header("Authorization", "Bearer k")
        .header("Content-Type", "text/plain")
        .method(method, "body".toRequestBody())
        .build()

    /** [post] without its Authorization. */
    private fun plain(url: String = "https://a.example.com/x", method: String = "POST") =
        post(url, method).newBuilder().removeHeader("Authorization").build()

    private fun Request.bodyText() = body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }

    @Test
    fun aRedirectWithoutABodyTurnsIntoAGet() {
        for (code in listOf(300, 301, 302, 303)) {
            val next = Net.redirect(post(), code, "/y")!!
            assertEquals("GET", next.method)
            assertNull(next.body)
            assertNull(next.header("Content-Type"))
            assertEquals("https://a.example.com/y", next.url.toString())
            // The same host keeps its Authorization.
            assertEquals("Bearer k", next.header("Authorization"))
        }
        val head = Request.Builder().url("https://a.example.com/").head().build()
        assertEquals("HEAD", Net.redirect(head, 301, "https://a.example.com/b")!!.method)
        // PROPFIND keeps its method and body, as OkHttp keeps them.
        assertEquals("PROPFIND", Net.redirect(post(method = "PROPFIND"), 302, "/y")!!.method)
        assertEquals("PROPFIND", Net.redirect(post(method = "PROPFIND"), 303, "/y")!!.method)
        // A QUERY is asked again, except on 303.
        assertEquals("QUERY", Net.redirect(post(method = "QUERY"), 302, "/y")!!.method)
        assertEquals("GET", Net.redirect(post(method = "QUERY"), 303, "/y")!!.method)
    }

    /** A change that is redirected to a page isn't made: the page's 200 must not read as if it was. */
    @Test
    fun aChangeIsNeverTurnedIntoAGet() {
        for (method in listOf("PUT", "PATCH", "DELETE", "MKCOL")) for (code in listOf(300, 301, 302, 303)) {
            for (to in listOf("/y", "https://login.example.org/")) {
                assertNull("$method $code $to", Net.redirect(post(method = method), code, to))
            }
        }
        // 307 and 308 ask for the same change at another address.
        val next = Net.redirect(post(method = "PUT"), 307, "/y")!!
        assertEquals("PUT", next.method)
        assertEquals("body", next.bodyText())
    }

    /** The script gets the redirect as its answer, so `ok` is false, and the page behind it is never asked for. */
    @Test
    fun anUploadThatIsRedirectedAnswersWithTheRedirect() {
        val r = Redirecting { "https://login.example.org/" }
        Net.follow(post(method = "PUT"), check = {}) { r.client.newCall(it) }.use { answer ->
            assertEquals(302, answer.code)
            assertEquals(false, answer.isSuccessful)
            assertEquals("https://login.example.org/", answer.header("Location"))
        }
        assertEquals(1, r.sent)
    }

    @Test
    fun aBodyNeverGoesOnFromHttpsToHttp() {
        for (code in listOf(307, 308)) {
            assertNull(Net.redirect(plain(), code, "http://a.example.com/"))
            assertNull(Net.redirect(plain(), code, "http://b.example.com/"))
        }
        assertNull(Net.redirect(plain(method = "PROPFIND"), 302, "http://a.example.com/"))
        // Up to https it does, and without a body there is nothing to protect.
        assertEquals("body", Net.redirect(plain("http://a.example.com/"), 307, "https://a.example.com/")!!.bodyText())
        val get = Request.Builder().url("https://a.example.com/").build()
        assertEquals("http://a.example.com/", Net.redirect(get, 307, "http://a.example.com/")!!.url.toString())
    }

    @Test
    fun aBodySentWithCredentialsStaysOnItsHost() {
        // An Authorization header counts by itself; a secret elsewhere in the request is told by the caller.
        assertNull(Net.redirect(post(), 307, "https://b.example.com/"))
        assertNull(Net.redirect(plain(), 308, "https://b.example.com/", credentials = true))
        assertEquals("body", Net.redirect(plain(), 307, "https://b.example.com/")!!.bodyText())
        assertEquals("body", Net.redirect(plain(), 307, "/y", credentials = true)!!.bodyText())
    }

    /** A hop to another port drops the Authorization header, but the body it was sent with still goes to no other host. */
    @Test
    fun aBodySentWithCredentialsStaysOnItsHostOverSeveralHops() {
        val r = Redirecting(307) { if (it.url.port == 443) "https://a.example.com:8443/" else "https://b.example.com/" }
        Net.follow(post(), check = {}) { r.client.newCall(it) }.use { assertEquals(307, it.code) }
        assertEquals(2, r.sent)
    }

    @Test
    fun a307Or308KeepsTheMethodAndTheBody() {
        for (code in listOf(307, 308)) {
            val next = Net.redirect(post(), code, "../z")!!
            assertEquals("POST", next.method)
            assertEquals("body", next.bodyText())
            assertEquals("https://a.example.com/z", next.url.toString())
        }
    }

    @Test
    fun anotherHostPortOrSchemeDropsTheAuthorization() {
        val get = post().newBuilder().get().build()
        for (to in listOf("https://b.example.com/", "https://a.example.com:8443/", "http://a.example.com/")) {
            val next = Net.redirect(get, 307, to)!!
            assertNull(to, next.header("Authorization"))
            assertEquals(to, next.url.toString())
        }
    }

    @Test
    fun noRedirectWithoutAWebLocation() {
        assertNull(Net.redirect(post(), 200, "/y"))
        assertNull(Net.redirect(post(), 304, "/y"))
        assertNull(Net.redirect(post(), 302, null))
        assertNull(Net.redirect(post(), 302, "ftp://a.example.com/"))
    }

    /** A client that answers every request with a [code] redirect to [to], without the network; [sent] counts the requests. */
    private class Redirecting(val code: Int = 302, val to: (Request) -> String) {
        var sent = 0
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            sent++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Redirect")
                .header("Location", to(chain.request())).build()
        }.build()
    }

    @Test
    fun aHopThatFailsItsCheckIsNeverSent() {
        val r = Redirecting { "https://other.example.org/" }
        val checked = mutableListOf<String>()
        try {
            Net.follow(Request.Builder().url("https://a.example.com/").build(), check = {
                checked += it.url.host
                if (it.url.host != "a.example.com") throw IOException("can't reach ${it.url.host}")
            }) { r.client.newCall(it) }
            fail("followed")
        } catch (e: IOException) {
            assertEquals("can't reach other.example.org", e.message)
        }
        assertEquals(listOf("a.example.com", "other.example.org"), checked)
        assertEquals(1, r.sent)
    }

    @Test
    fun moreThanTwentyRedirectsStop() {
        val r = Redirecting { "/${it.url.pathSegments.first().ifEmpty { "0" }.toInt() + 1}" }
        try {
            Net.follow(Request.Builder().url("https://a.example.com/").build(), check = {}) { r.client.newCall(it) }
            fail("followed")
        } catch (e: ProtocolException) {
            assertEquals("Too many follow-up requests: 21", e.message)
        }
        assertEquals(Net.MAX_REDIRECTS + 1, r.sent)
    }

    /**
     * Secure connections offer the post-quantum hybrid first, then the key exchanges Android offers on
     * its own, so a site that takes only the hybrid connects, and every other site still finds its own.
     */
    @Test
    fun secureSocketsOfferTheHybridFirst() {
        assertEquals(listOf("X25519MLKEM768", "x25519", "secp256r1", "secp384r1"), Net.NAMED_GROUPS.toList())
        val factory = Net.GroupsSocketFactory(SSLContext.getDefault().socketFactory, Net.NAMED_GROUPS)
        (factory.createSocket() as SSLSocket).use { socket ->
            assertEquals(Net.NAMED_GROUPS.toList(), socket.sslParameters.namedGroups.toList())
            // The rest of the socket's settings are its own.
            assertEquals(
                (SSLContext.getDefault().socketFactory.createSocket() as SSLSocket).use { it.enabledProtocols.toList() },
                socket.enabledProtocols.toList(),
            )
        }
    }
}
