// LAST_UPDATED: [2026-12-23 Wed 23:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.InstallConsent
import kotlinx.coroutines.flow.StateFlow

/**
 * The question before a shared plugin is installed ([InstallConsent]): one at a time, the others in line, over whatever screen
 * is open, in the window in front (WindowQuestions), as [ServiceAsks] has it. Install on a row of Get plugins and
 * `plugin get` ask it.
 */
object InstallAsks {
    /** What to agree to, and what agreeing does ([onAgree], on the main thread). Cancel installs nothing. */
    class Ask(val consent: InstallConsent, val onAgree: () -> Unit)

    private val line = QuestionLine<Ask> { it.consent.entry.key }
    val ask: StateFlow<Ask?> = line.first

    /** Shows [consent], once those asked before it are answered. One about the same plugin takes the place of the one there. */
    fun show(consent: InstallConsent, onAgree: () -> Unit) {
        line.ask(Ask(consent, onAgree))
    }

    /** The sheet's answer to [ask]. One that no longer shows is not answered: nobody agrees to what they didn't see. */
    fun answer(ask: Ask, agreed: Boolean) {
        if (line.answered(ask) && agreed) ask.onAgree()
    }

    /** Drops every question, as when the windows are gone: what agreeing would run is gone with them. Nothing is installed. */
    fun clear() = line.clear()
}
