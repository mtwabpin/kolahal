// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.graphics.Bitmap
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Contact photos as they are read ([Photos]). */
@RunWith(AndroidJUnit4::class)
class ContactPhotosTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** A photo that couldn't be read is not tried again at once, and shows once it can be read later. */
    @Test
    fun aPhotoThatFailedIsReadLater() {
        val file = File(context.cacheDir, "photo-${System.nanoTime()}.png")
        val uri = file.toUri().toString()
        val at = System.currentTimeMillis()
        try {
            assertNull(Photos.load(context, uri, 40, now = at))
            file.outputStream().use {
                Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertNull(Photos.load(context, uri, 40, now = at + 60_000))
            assertNotNull(Photos.load(context, uri, 40, now = at + PHOTO_RETRY_MS))
            assertNotNull(Photos.cached(uri))
        } finally {
            file.delete()
        }
    }
}
