// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import android.content.Context
import android.graphics.Typeface
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * The Material Symbols fonts ([MaterialSymbols]): the names from the app's assets, and each style's
 * typeface, read once.
 */
object SymbolFonts {
    /** Gives [MaterialSymbols] the names from [context]'s assets. Cheap: they are read when first asked for. */
    fun install(context: Context) {
        val assets = context.applicationContext.assets
        MaterialSymbols.install {
            runCatching {
                assets.open(MaterialSymbols.NAMES_FILE).bufferedReader().use { it.readText() }
            }.getOrNull()
        }
    }

    // Read without the lock: [loaded] runs on the main thread, and [load] holds the lock while a font is read.
    private val faces = AtomicReferenceArray<Typeface?>(2)
    private val tried = BooleanArray(2)

    /** The typeface of the [filled] or outline style once [load] has read it, or null. Never waits for [load]. */
    fun loaded(filled: Boolean): Typeface? = faces.get(if (filled) 1 else 0)

    /** Reads the [filled] or outline style's typeface, once: it is about 2 MB, so not on the main thread. Null if it can't be read. */
    fun load(context: Context, filled: Boolean): Typeface? = synchronized(tried) {
        val i = if (filled) 1 else 0
        if (!tried[i]) {
            tried[i] = true
            faces.set(i, runCatching {
                val file = if (filled) MaterialSymbols.FILLED_FILE else MaterialSymbols.OUTLINE_FILE
                Typeface.createFromAsset(context.applicationContext.assets, file)
            }.getOrNull())
        }
        faces.get(i)
    }
}
