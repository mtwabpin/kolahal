// LAST_UPDATED: [2026-12-28 Mon 16:29]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Text that Kolahal offers to another app through Android's share sheet: a note, a shader's code, what
 * `| share` was given, a crash report.
 * - Up to [MAX_INLINE] characters it goes along as text.
 * - A longer one goes as a text file, from the app's cache. What passes between two apps can hold about 1 MB in all,
 *   half of that on its way to the other app, and Android puts the text in a share up to three times, two bytes for a
 *   character. Past that the share fails: nothing opened, and nothing said why.
 */
object SharedText {
    /** The most characters that go along as text: about 300 KB as Android sends them. */
    const val MAX_INLINE = 50_000

    /** The cache's folder that Kolahal's provider for pictures shares too ([authority]): the text shared last, as a file. */
    const val CACHE = "shared-text"

    private const val MAX_NAME = 60

    /** What a file's name can't hold on the phone, or on the computer it may end on. */
    private val NOT_IN_NAMES = Regex("""[\\/:*?"<>|\p{Cntrl}]+""")

    /** The provider that shares Kolahal's pictures and texts from the cache, in every build. */
    fun authority(context: Context): String = "${context.packageName}.shared"

    /** [title]'s first line as a text file's name: "Trip plan.txt", or "Kolahal.txt" when it has nothing for one. */
    fun fileName(title: String): String = safeName(title).ifEmpty { "Kolahal" } + ".txt"

    /** [title]'s first line without what a file's name can't hold, at most [MAX_NAME] characters; empty when nothing is left. */
    fun safeName(title: String): String =
        title.trim().lineSequence().first().replace(NOT_IN_NAMES, " ").replace(Regex(" +"), " ")
            .takeWhole(MAX_NAME).trim(' ', '.')

    /**
     * The share sheet with [text], under [subject] if there is one and with [title] over it. A long text is written to
     * a file called [file] first, so call it off the main thread where it can be long. Throws when that can't be written.
     */
    fun intent(context: Context, text: String, file: String, subject: String? = null, title: String? = null): Intent {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        if (text.length <= MAX_INLINE) send.putExtra(Intent.EXTRA_TEXT, text)
        else {
            val uri = write(context, text, file)
            send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, uri)
        }
        return Intent.createChooser(send, title)
    }

    /** Writes [text] as [name] in the cache's folder, in place of the one before, and its address for other apps. */
    private fun write(context: Context, text: String, name: String): Uri {
        val dir = File(context.cacheDir, CACHE)
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, name)
        file.writeText(text)
        return FileProvider.getUriForFile(context, authority(context), file)
    }
}
