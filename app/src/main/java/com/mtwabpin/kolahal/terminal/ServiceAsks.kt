// LAST_UPDATED: [2026-12-23 Wed 23:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.ServiceNotice
import kotlinx.coroutines.flow.StateFlow

/**
 * About this service, waiting to be read: one at a time, over whatever screen is open
 * (the window in front shows it: WindowQuestions). A command (`plugin on`), a tap on a log line, or a
 * script's switch asks with [show]; the page's two buttons answer with [answer].
 */
object ServiceAsks {
    /** A notice to show, and what Cancel ([onCancel]) and I understand ([onAgree]) do. They run on the main thread. */
    class Ask(val notice: ServiceNotice, val onCancel: () -> Unit, val onAgree: () -> Unit)

    private val line = QuestionLine<Ask> { it.notice.script }
    val ask: StateFlow<Ask?> = line.first

    /** Shows [notice], once those asked before it are answered. One about the same plugin is answered with Cancel first. */
    fun show(notice: ServiceNotice, onCancel: () -> Unit = {}, onAgree: () -> Unit) {
        line.ask(Ask(notice, onCancel, onAgree))?.onCancel?.invoke()
    }

    /**
     * Runs [then] after About this service for the script [name] with [code], where [seen] is what
     * its access remembers ([com.mtwabpin.kolahal.data.Script.serviceSeen]; null for a script not
     * installed yet). When the notice isn't due ([ServiceNotice.due]), [then] runs at once with null.
     * Otherwise it shows, and I understand runs [then] with the fingerprint to remember; Cancel runs
     * [onCancel], and nothing else changes.
     */
    fun before(name: String, code: String, seen: String?, onCancel: () -> Unit = {}, then: (String?) -> Unit) {
        val notice = ServiceNotice.of(name, code)
        if (notice == null || !ServiceNotice.due(code, seen)) return then(null)
        show(notice, onCancel) { then(notice.fingerprint) }
    }

    /** The page's answer to [ask]: [agreed] for I understand, false for Cancel or Back. It closes the page. */
    fun answer(ask: Ask, agreed: Boolean) {
        if (!line.answered(ask)) return
        if (agreed) ask.onAgree() else ask.onCancel()
    }

    /** Drops every question, as when the windows are gone: what agreeing would run is gone with them. */
    fun clear() = line.clear()
}
