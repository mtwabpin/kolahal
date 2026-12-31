// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.ScriptCatalog.PackFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import java.util.concurrent.atomic.AtomicInteger

/** Gets the files that a plugin in a list brings ([ScriptCatalog.downloadFiles]). There may be hundreds, so a few come at a time. */
internal object PackDownload {
    /** How many files are downloaded at a time. */
    const val AT_ONCE = 6

    /**
     * The text of each of [files], by its name, in their order: all of them, or it throws. The first one that fails ends the
     * others, and so does canceling.
     * - [here] gives the text there is of a file already, on the phone or downloaded a moment ago, or null. It counts only when
     *   it is the one the list has ([isOf]), so an update downloads what changed.
     * - [fetch] downloads a file and checks it against the list. It is ended by an interrupt of its thread.
     */
    suspend fun all(files: List<PackFile>, here: (PackFile) -> String?, fetch: (PackFile) -> String): Map<String, String> = coroutineScope {
        // As many workers as downloads at a time, each taking the next file. When one fails, none is left waiting to begin.
        val next = AtomicInteger()
        val texts = arrayOfNulls<String>(files.size)
        List(minOf(AT_ONCE, files.size)) {
            async(Dispatchers.IO) {
                while (true) {
                    val i = next.getAndIncrement()
                    val file = files.getOrNull(i) ?: break
                    texts[i] = runInterruptible { here(file)?.takeIf { isOf(file, it) } ?: fetch(file) }
                }
            }
        }.awaitAll()
        files.indices.associate { files[it].name to texts[it]!! }
    }

    /** Whether [text] is the file [file] as the list has it. */
    fun isOf(file: PackFile, text: String): Boolean = text.toByteArray().let { it.size.toLong() == file.size && sha256Hex(it) == file.sha256 }
}
