// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.ui.scripts.UNREACHED
import com.mtwabpin.kolahal.ui.scripts.downloadFailed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** What Get plugins says when GitHub can't be reached, and what it lists ([ScriptCatalog.unreachable], [ScriptCatalog.Listing]). */
class CatalogOfflineTest {
    /** Offline, no answer in time and no connection are all "can't reach GitHub". An answer that isn't a list says why. */
    @Test
    fun noAnswerIsNotAWrongAnswer() {
        for (e in listOf(UnknownHostException("mtwabpin.github.io"), SocketTimeoutException("timeout"), ConnectException("refused"))) {
            assertTrue("$e", ScriptCatalog.unreachable(e))
            assertEquals(UNREACHED, downloadFailed(e))
        }
        for (e in listOf(IOException("HTTP 500"), ScriptSources.Missing("no list there"))) {
            assertFalse("$e", ScriptCatalog.unreachable(e))
            assertEquals("Can't download it: ${e.message}", downloadFailed(e))
        }
    }

    private fun entry(name: String, source: String = ScriptCatalog.SOURCE) = ScriptCatalog.Entry(
        name, ScriptLang.LUA, "$name.lua", name, "", "", "1.0", emptyList(), emptyList(), emptyList(),
        false, null, emptyList(), null, "sha-$name", source,
    )

    /** Kolahal's templates are left out: New plugin has its own copies. A plugin of an added source may have such a name. */
    @Test
    fun templatesAreNotOffered() {
        val ours = ScriptCatalog.Listing(ScriptSources.DEFAULT, listOf(entry("template-page"), entry("weather")), null, null)
        assertEquals(listOf("weather"), ours.offered.map { it.name })
        // A copy of one from the old library still finds its entry.
        assertEquals(2, ours.entries.size)
        assertFalse(entry("template-page", source = "ann/plugins").isTemplate)
    }
}
