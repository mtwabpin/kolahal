// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.FormRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * The forms that are open, one at most in each window: a form of a plugin's page in that plugin's window, any other
 * (a widget's, a log line's) over home. So a form left open on one plugin's page keeps what was typed while another
 * window opens one of its own.
 */
class OpenForms {
    private class Of {
        val request = MutableStateFlow<FormRequest?>(null)

        /** What a run of the open form does after it ran, beside closing the sheet: a log line marks its button. */
        @Volatile
        var ran: (() -> Unit)? = null
    }

    private val all = ConcurrentHashMap<Navigation.Window, Of>()

    private fun of(window: Navigation.Window): Of = all.getOrPut(window) { Of() }

    /** The form open in [window], or null. */
    fun form(window: Navigation.Window): StateFlow<FormRequest?> = of(window).request.asStateFlow()

    /** Opens [request]'s form in its window, in place of one open there. [ran] is called after a run that ran. */
    fun open(request: FormRequest, ran: (() -> Unit)?) = with(of(windowOf(request))) {
        this.ran = ran
        this.request.value = request
    }

    /** Closes the form open in [window]. */
    fun close(window: Navigation.Window) = with(of(window)) {
        request.value = null
        ran = null
    }

    /** Whether [request]'s form is open. */
    fun shows(request: FormRequest): Boolean = of(windowOf(request)).request.value === request

    /** What to call after a run of [request]'s form, while it is open. */
    fun ran(request: FormRequest): (() -> Unit)? = of(windowOf(request)).takeIf { shows(request) }?.ran

    companion object {
        /** The window [request]'s form opens in: the one it was asked in. */
        fun windowOf(request: FormRequest): Navigation.Window =
            if (request.onPage) Navigation.Window.Plugin(request.script) else Navigation.Window.HOME
    }
}
