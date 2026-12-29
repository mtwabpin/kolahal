// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Rules window's view model (`gui when`, [GuiWindow.RULES]): the writes to the rules ([actions]), the window's
 * messages ([notices]), and the rule in the open sheet ([sheet]). The rules are one store
 * ([com.mtwabpin.kolahal.rules.RuleStore]), so one that `when` or Next time… adds shows here at once.
 */
class RulesViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val notices = Notices(app)

    // Not the view model's own scope: that one stops in onCleared, and a write still waiting then
    // (Save just before Back) would be lost. Each write ends by itself, as in Reminders.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val actions = RuleActions(app, writes) { text, undo, ctx -> notices.show(text, undo, ctx = ctx) }

    private val _sheet = mutableStateOf(saved.get<ArrayList<String?>>(SHEET)?.let(RuleDraft::restored))

    /** The rule in the open sheet, null while none is open. It is in the saved state too: Android may stop the process behind another app. */
    val sheet: State<RuleDraft?> = _sheet

    /** Opens the sheet on [draft]. */
    fun open(draft: RuleDraft) = keep(draft)

    /** Something in the sheet changed. Nothing once it is closed: a keyboard may still hand over a word then. */
    fun change(draft: RuleDraft) {
        if (_sheet.value != null) keep(draft)
    }

    fun close() = keep(null)

    private fun keep(draft: RuleDraft?) {
        _sheet.value = draft
        saved[SHEET] = draft?.saved()
    }

    private companion object {
        const val SHEET = "rule-sheet"
    }
}
