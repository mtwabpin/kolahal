// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.ServiceNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * About this service, waiting to be read: one at a time, over whatever screen is open
 * (the window in front shows it: WindowQuestions). A command (`script on`, `script install`), a tap on a log line, or a
 * script's switch asks with [show]; the page's two buttons answer with [answer].
 */
object ServiceAsks {
    /** A notice to show, and what Cancel ([onCancel]) and I understand ([onAgree]) do. They run on the main thread. */
    class Ask(val notice: ServiceNotice, val onCancel: () -> Unit, val onAgree: () -> Unit)

    private val _ask = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = _ask.asStateFlow()

    /** Shows [notice]. One that shows already is answered with Cancel first. */
    fun show(notice: ServiceNotice, onCancel: () -> Unit = {}, onAgree: () -> Unit) {
        val before = _ask.value
        _ask.value = Ask(notice, onCancel, onAgree)
        before?.onCancel?.invoke()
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

    /** The page's answer: [agreed] for I understand, false for Cancel or Back. It closes the page. */
    fun answer(agreed: Boolean) {
        val ask = _ask.value ?: return
        _ask.value = null
        if (agreed) ask.onAgree() else ask.onCancel()
    }
}
