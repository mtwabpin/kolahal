// LAST_UPDATED: [2026-12-09 Wed 17:07]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import android.content.Context
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.FontFiles

/**
 * The terminal fonts as Compose draws them: a font name ([FontFiles.names]) becomes a [FontFamily].
 * The names, the imported file and the import itself are in [FontFiles].
 */
object TermFonts {
    /** The bundled fonts' files, regular and bold, by name. */
    private val files: Map<String, Pair<Int, Int>> = mapOf(
        "jetbrains-mono" to (R.font.jetbrains_mono_regular to R.font.jetbrains_mono_bold),
        "fira-code" to (R.font.fira_code_regular to R.font.fira_code_bold),
        "ibm-plex-mono" to (R.font.ibm_plex_mono_regular to R.font.ibm_plex_mono_bold),
        "source-code-pro" to (R.font.source_code_pro_regular to R.font.source_code_pro_bold),
        "iosevka" to (R.font.iosevka_regular to R.font.iosevka_bold),
    )

    private val bundled: Map<String, FontFamily> by lazy {
        files.mapValues { (_, f) -> FontFamily(Font(f.first, FontWeight.Normal), Font(f.second, FontWeight.Bold)) }
    }

    /**
     * Reads the bundled font [name] ahead, on the calling thread, so that home's first text doesn't
     * wait for it on the main thread. Compose loads a font through [ResourcesCompat], which keeps what
     * it loaded. Laying out a line reads in the parts of the font file and of Android's line breaking
     * that text needs. Other names (system, an imported font) do nothing.
     */
    fun preload(context: Context, name: String) {
        val (regular, bold) = files[name] ?: return
        for (id in listOf(regular, bold)) runCatching {
            val face = ResourcesCompat.getFont(context, id) ?: return@runCatching
            val paint = TextPaint().apply { typeface = face }
            StaticLayout.Builder.obtain(LINE, 0, LINE.length, paint, 1_000).build()
        }
    }

    /** A line like the log's: words, digits and signs. */
    private const val LINE = "Kolahal, type 'help' or an app name: 0123456789 %"

    private class Loaded(val path: String, val stamp: Long, val family: FontFamily)

    @Volatile
    private var customCache: Loaded? = null

    /** The imported font as a family, or null if it is missing or unreadable. Cached per file version. */
    fun customFamily(context: Context): FontFamily? {
        val file = FontFiles.customFile(context) ?: return null
        val stamp = file.lastModified() xor file.length()
        customCache?.let { if (it.path == file.path && it.stamp == stamp) return it.family }
        val tf = FontFiles.loadTypeface(file) ?: return null
        return FontFamily(androidx.compose.ui.text.font.Typeface(tf))
            .also { customCache = Loaded(file.path, stamp, it) }
    }

    /** The font [name] as a family. Returns null only for a custom font that cannot be loaded. */
    fun family(context: Context, name: String): FontFamily? = when (name) {
        FontFiles.CUSTOM -> customFamily(context)
        else -> bundled[name] ?: FontFamily.Monospace
    }
}
