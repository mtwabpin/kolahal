// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.InstallConsent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The question before a shared plugin is installed ([InstallConsent]): one at a time, over whatever screen is open, in the
 * window in front (WindowQuestions), as [ServiceAsks] has it. Install on a row of Get plugins and `plugin get` ask it.
 */
object InstallAsks {
    /** What to agree to, and what agreeing does ([onAgree], on the main thread). Cancel installs nothing. */
    class Ask(val consent: InstallConsent, val onAgree: () -> Unit)

    private val _ask = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = _ask.asStateFlow()

    /** Shows [consent], in place of one that still shows, which is dropped. */
    fun show(consent: InstallConsent, onAgree: () -> Unit) {
        _ask.value = Ask(consent, onAgree)
    }

    /** The sheet's answer to [ask]. One that no longer shows is not answered: nobody agrees to what they didn't see. */
    fun answer(ask: Ask, agreed: Boolean) {
        if (_ask.compareAndSet(ask, null) && agreed) ask.onAgree()
    }
}
