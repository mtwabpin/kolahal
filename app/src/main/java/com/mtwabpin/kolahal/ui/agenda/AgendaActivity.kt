// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.agenda

import android.Manifest
import android.os.Bundle
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.terminal.AgendaViewModel
import com.mtwabpin.kolahal.terminal.commands.AllowCommands
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Agenda (`gui agenda`, the Agenda card's tap) in a window of its own, with a card in Recents
 * ([WindowActivity], [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again
 * shows it as it was, read again.
 *
 * Its Allow asks for the calendar as `allow calendar` does: Android's question, or Kolahal's page in
 * Android's settings once Android said no, as Android stops asking after a second no.
 */
class AgendaActivity : WindowActivity() {
    private val vm: AgendaViewModel by viewModels()

    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            AllowCommands.answered(Accesses.CALENDAR, it)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setWindowContent { AgendaScreen(onClose = ::close, onAllow = ::allowCalendar, vm = vm) }
    }

    private fun allowCalendar() {
        if (AllowCommands.refused(Accesses.CALENDAR)) runCatching {
            startActivity(AllowCommands.appSettings(this))
        } else calendarPermission.launch(Manifest.permission.READ_CALENDAR)
    }
}
