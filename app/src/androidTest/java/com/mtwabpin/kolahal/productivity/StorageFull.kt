// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.content.Context
import com.mtwabpin.kolahal.data.Db

/**
 * Runs [block] while the database refuses rows of [table] whose text holds [mark], new or changed, as
 * it does when the phone's storage is full. Other rows are written as usual. The triggers are
 * temporary: they are this process's own, and go with it whatever happens.
 */
fun <T> storageFull(context: Context, table: String, mark: String, block: () -> T): T {
    val db = Db.get(context).writableDatabase
    val events = listOf("INSERT", "UPDATE")
    try {
        for (event in events) db.execSQL(
            "CREATE TEMP TRIGGER full_$event BEFORE $event ON $table WHEN NEW.text LIKE '%$mark%' " +
                "BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END"
        )
        return block()
    } finally {
        for (event in events) db.execSQL("DROP TRIGGER IF EXISTS full_$event")
    }
}
