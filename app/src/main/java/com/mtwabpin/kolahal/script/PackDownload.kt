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
     * - [coming] is told how many bytes are downloaded in all, before the first one is.
     * - [fetch] downloads a file and checks it against the list. It is ended by an interrupt of its thread.
     */
    suspend fun all(files: List<PackFile>, here: (PackFile) -> String?, coming: (Long) -> Unit = {}, fetch: (PackFile) -> String): Map<String, String> {
        val kept = each(files) { f -> here(f)?.takeIf { isOf(f, it) } }
        val missing = files.filterIndexed { i, _ -> kept[i] == null }
        coming(missing.sumOf { it.size })
        val fetched = missing.zip(each(missing, fetch)).toMap()
        return files.withIndex().associate { (i, f) -> f.name to (kept[i] ?: fetched.getValue(f)) }
    }

    /** What [work] gives for each of [files], in their order. As many workers as downloads at a time, each taking the next file: when one fails, none is left waiting to begin. */
    private suspend fun <T> each(files: List<PackFile>, work: (PackFile) -> T): List<T> = coroutineScope {
        val next = AtomicInteger()
        val done = arrayOfNulls<Any?>(files.size)
        List(minOf(AT_ONCE, files.size)) {
            async(Dispatchers.IO) {
                while (true) {
                    val i = next.getAndIncrement()
                    val file = files.getOrNull(i) ?: break
                    done[i] = runInterruptible { work(file) }
                }
            }
        }.awaitAll()
        @Suppress("UNCHECKED_CAST")
        done.map { it as T }
    }

    /** Whether [text] is the file [file] as the list has it. */
    fun isOf(file: PackFile, text: String): Boolean = text.toByteArray().let { it.size.toLong() == file.size && sha256Hex(it) == file.sha256 }
}
