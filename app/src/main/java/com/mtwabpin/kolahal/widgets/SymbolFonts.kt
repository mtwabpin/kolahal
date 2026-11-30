/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.widgets

import android.content.Context
import android.graphics.Typeface

/**
 * The debug build's Material Symbols fonts ([MaterialSymbols]): the names from its assets, and each
 * style's typeface, read once. The release build has no such assets: no names, no typeface.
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

    private val faces = arrayOfNulls<Typeface>(2)
    private val tried = BooleanArray(2)

    /** The typeface of the [filled] or outline style once [load] has read it, or null. */
    fun loaded(filled: Boolean): Typeface? = synchronized(faces) { faces[if (filled) 1 else 0] }

    /** Reads the [filled] or outline style's typeface, once: it is about 2 MB, so not on the main thread. Null without the font. */
    fun load(context: Context, filled: Boolean): Typeface? = synchronized(faces) {
        val i = if (filled) 1 else 0
        if (!tried[i]) {
            tried[i] = true
            faces[i] = runCatching {
                val file = if (filled) MaterialSymbols.FILLED_FILE else MaterialSymbols.OUTLINE_FILE
                Typeface.createFromAsset(context.applicationContext.assets, file)
            }.getOrNull()
        }
        faces[i]
    }
}
