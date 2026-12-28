// LAST_UPDATED: [2026-12-28 Mon 18:32]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import java.io.File

/**
 * An empty file that is there while a full import replaces what is here ([Backup.import]). Found at a start, it means that the
 * import was stopped in the middle: Android ended Kolahal, or the phone went off. What is here is then partly the file's and
 * partly what was here before, and nothing else tells.
 *
 * It isn't in Backup.kt, which never names the folder it is in: the 2FA codes are there too (TotpBackupTest).
 */
internal object ImportMark {
    fun file(context: Context) = File(context.noBackupFilesDir, "import-under-way")

    /** Runs [import] with the mark there. It goes when the import ends, well or not, as the caller says which. */
    fun <T> during(context: Context, import: () -> T): T {
        // Without the mark, the import is still made: only its being stopped wouldn't be said.
        runCatching { Saving.file(file(context), "") }
        return try {
            import()
        } finally {
            file(context).delete()
        }
    }

    /** Home starts: says in the log that an import was stopped, if one was. One under way now is waited for, and takes its mark away itself. */
    fun sayStopped(context: Context) {
        val mark = file(context)
        if (!mark.exists()) return
        Backup.settled {
            if (mark.exists()) {
                val logs = LogRepository.get(context)
                // As after one that failed ([Backup.StoppedPartway]): no mark of the file's log may hide the next lines.
                runCatching { logs.marks.restored(logs.maxId()) }
                logs.add(LogKind.ERROR, STOPPED)
                mark.delete()
            }
        }
    }

    private const val STOPPED =
        "Kolahal stopped in the middle of an import\nSome of what was here is replaced\nImport the file again to finish"
}
