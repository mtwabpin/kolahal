// REVIEWED: no
package com.mtwabpin.kolahal.rules

import android.content.Context
import java.util.ServiceLoader

/**
 * Runs a rule's command. Commands are run in terminal/, which the Model can't reach (LayersTest), and an event may
 * start Kolahal's process without a window, so nothing of terminal/ may have been made yet that could register itself.
 * So the class is named in `resources/META-INF/services`, as a library's would be, and made when the first rule runs.
 */
interface RuleHost {
    /**
     * Runs [rule], unless it was changed or turned off meanwhile. [happened] is what the log says of it; null when you run it
     * yourself, which works for one that is off too. Returns once its commands have run, but maybe not yet what they left running
     * (a plugin). [busy] is told when each of them starts and ends, that included, and what it causes ([RuleEvents.busy]).
     */
    suspend fun run(context: Context, rule: Rule, happened: String?, busy: (on: Boolean, causes: Set<String>) -> Unit)

    companion object {
        val here: RuleHost by lazy { ServiceLoader.load(RuleHost::class.java, RuleHost::class.java.classLoader).first() }
    }
}
