// LAST_UPDATED: [2026-12-22 Tue 12:42]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `http.request`'s `auth = { user, password }`: HTTP Basic auth, built by Kolahal after it fills the secrets'
 * marks ([HostApi.basicAuth], [HostApi.basicHeader]). What can't be sent as asked is an error.
 */
class HttpAuthTest {
    private fun refused(auth: Any?, headers: Map<*, *>? = null): String =
        assertThrows(IllegalArgumentException::class.java) { HostApi.basicAuth(auth, headers) }.message.orEmpty()

    @Test
    fun theHeaderIsBasicOfUserColonPasswordInUtf8() {
        // RFC 7617's own example.
        assertEquals("Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==", HostApi.basicHeader("Aladdin", "open sesame"))
        // A password may have a colon; text that isn't ASCII goes as UTF-8.
        assertEquals("Basic dGVzdDoxMjPCow==", HostApi.basicHeader("test", "123£"))
        assertEquals("Basic dTphOmI=", HostApi.basicHeader("u", "a:b"))
        assertEquals("Basic dTo=", HostApi.basicHeader("u", ""))
    }

    @Test
    fun authIsUserAndPassword() {
        assertNull(HostApi.basicAuth(null, null))
        assertEquals("you" to "pw", HostApi.basicAuth(mapOf("user" to "you", "password" to "pw"), mapOf("Depth" to "1")))
        // A mark from secrets.get stays a mark here: it is filled when the request goes out, for its site only.
        val mark = "__kolahal_secret_WEBDAV_PASSWORD_abc__"
        assertEquals("you" to mark, HostApi.basicAuth(mapOf("user" to "you", "password" to mark), null))
    }

    @Test
    fun anythingElseIsAnError() {
        assertTrue(refused("you:pw").contains("auth is { user, password }"))
        assertTrue(refused(listOf("you", "pw")).contains("auth is { user, password }"))
        // secrets.get gives nil when no value is set: then there is no password, which is an error, not an empty one.
        assertTrue(refused(mapOf("user" to "you")).contains("auth is { user, password }"))
        assertTrue(refused(mapOf("user" to "you", "password" to 42.0)).contains("auth is { user, password }"))
        assertTrue(refused(mapOf("user" to "you", "password" to "pw", "scheme" to "bearer")).contains("only user and password"))
        assertTrue(refused(mapOf("user" to "a:b", "password" to "pw")).contains("can't have a colon"))
        assertTrue(
            refused(mapOf("user" to "you", "password" to "pw"), mapOf("authorization" to "Bearer x"))
                .contains("auth and an Authorization header can't go together")
        )
        // A secret that fills the user with a colon is refused too, when the header is built.
        assertTrue(
            assertThrows(IllegalArgumentException::class.java) { HostApi.basicHeader("a:b", "pw") }.message!!.contains("can't have a colon")
        )
    }
}
