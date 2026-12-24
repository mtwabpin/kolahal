// LAST_UPDATED: [2026-12-24 Thu 13:40]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * A plugin's run finished a todo, in the `:script` process: `@on todo` runs start from the main one. It is in the
 * manifest, not registered by the app, so that Android starts the main process for it when that isn't running.
 */
class EventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_TODO, -1)
        if (id < 0) return
        val chain = intent.getLongArrayExtra(EXTRA_CHAIN)?.toSet().orEmpty()
        val result = goAsync()
        Thread {
            try {
                runCatching { TriggerDispatcher.get(context).todoDoneNow(id, chain) }
            } finally {
                result.finish()
            }
        }.start()
    }

    companion object {
        private const val EXTRA_TODO = "todo"
        private const val EXTRA_CHAIN = "chain"

        /** Tells the main process that the todo [id] is done. [chain]: the plugins that led to it ([EventCauses]). */
        fun todoDone(context: Context, id: Long, chain: Set<Long>) = context.sendBroadcast(
            Intent(context, EventReceiver::class.java).putExtra(EXTRA_TODO, id).putExtra(EXTRA_CHAIN, chain.toLongArray())
        )
    }
}
