// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.content.Context
import com.mtwabpin.kolahal.data.Db

/**
 * Runs [block] while the database refuses rows of [table] whose text holds [mark], new or changed, as
 * it does when the phone's storage is full; with [deletes] it refuses to delete them too. Other rows are
 * written as usual. The triggers are temporary: they are this process's own, and go with it whatever happens.
 */
fun <T> storageFull(context: Context, table: String, mark: String, deletes: Boolean = false, block: () -> T): T {
    val db = Db.get(context).writableDatabase
    val events = if (deletes) listOf("INSERT", "UPDATE", "DELETE") else listOf("INSERT", "UPDATE")
    try {
        for (event in events) db.execSQL(
            "CREATE TEMP TRIGGER full_$event BEFORE $event ON $table WHEN ${if (event == "DELETE") "OLD" else "NEW"}.text LIKE '%$mark%' " +
                "BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END"
        )
        return block()
    } finally {
        for (event in events) db.execSQL("DROP TRIGGER IF EXISTS full_$event")
    }
}
