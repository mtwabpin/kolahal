// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** What the share sheet gets ([SharedText.intent]): a text as text, and one too long for that as a file. */
@RunWith(AndroidJUnit4::class)
class SharedTextShareTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, SharedText.CACHE)

    @After
    fun tearDown() {
        folder.deleteRecursively()
    }

    /** The share inside the sheet's intent. */
    private fun sent(chooser: Intent): Intent {
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        return IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!.also {
            assertEquals(Intent.ACTION_SEND, it.action)
            assertEquals("text/plain", it.type)
        }
    }

    @Test
    fun aTextGoesAsText() {
        val text = "x".repeat(SharedText.MAX_INLINE)
        val send = sent(SharedText.intent(context, text, "a.txt", subject = "A"))
        assertEquals(text, send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("A", send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertFalse(send.hasExtra(Intent.EXTRA_STREAM))
    }

    /** Longer than Android takes in one share, as a file that the other app may read; only the last one stays. */
    @Test
    fun aLongTextGoesAsAFile() {
        val text = "ä".repeat(600_000)
        sent(SharedText.intent(context, "y".repeat(SharedText.MAX_INLINE + 1), "Before.txt"))
        val send = sent(SharedText.intent(context, text, SharedText.fileName("Trip plan\n$text")))
        assertFalse(send.hasExtra(Intent.EXTRA_TEXT))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        assertEquals("text/plain", context.contentResolver.getType(uri))
        assertEquals(text, context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use {
            assertTrue(it.moveToFirst())
            assertEquals("Trip plan.txt", it.getString(0))
        }
        assertEquals(listOf("Trip plan.txt"), folder.list()!!.toList())
    }
}
