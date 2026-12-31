// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** One form at most is open in each window ([OpenForms]): home's, and each plugin's. */
class OpenFormsTest {
    private val forms = OpenForms()
    private val form = WidgetForm(fields = listOf(FormField.Text("what")))
    private val home = Navigation.Window.HOME

    private fun onPage(script: String) = FormRequest(script, "add", null, form, event = PluginPages.event(null))

    /** A form of a plugin's page is open in that plugin's window alone; a widget's or a log line's is over home. */
    @Test
    fun aFormOpensInTheWindowItWasAskedIn() {
        val card = FormRequest("lend", "add", null, form, widget = "lend", event = mapOf("name" to "action"))
        forms.open(card, null)
        assertSame(card, forms.form(home).value)
        val page = onPage("lend")
        forms.open(page, null)
        assertSame(page, forms.form(Navigation.Window.Plugin("lend")).value)
        assertSame("home's stays", card, forms.form(home).value)
        assertNull(forms.form(Navigation.Window.Plugin("todo")).value)
    }

    /** A form opened in one plugin's window leaves another window's open, and closing one closes no other. */
    @Test
    fun twoPluginsFormsAreOpenAtOnce() {
        val one = onPage("elements")
        val two = onPage("molecules")
        forms.open(one, null)
        forms.open(two, null)
        assertTrue(forms.shows(one) && forms.shows(two))
        forms.close(Navigation.Window.Plugin("molecules"))
        assertTrue(forms.shows(one))
        assertFalse(forms.shows(two))
    }

    /** What to do after a run is the open form's: a form closed or replaced since has none. */
    @Test
    fun onlyTheOpenFormSaysWhatFollowsItsRun() {
        var marked = 0
        val line = FormRequest("lend", "add", null, form)
        forms.open(line) { marked++ }
        forms.ran(line)?.invoke()
        assertEquals(1, marked)
        val next = FormRequest("lend", "add", null, form)
        forms.open(next, null)
        assertNull(forms.ran(line))
        assertNull(forms.ran(next))
        forms.close(home)
        assertFalse(forms.shows(next))
    }
}
