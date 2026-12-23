// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.script.ScriptCatalog.State
import com.mtwabpin.kolahal.script.SetPlan
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.terminal.SetActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a starter set's sheet and its messages say: what stays as it is, and whether its shader is turned on. */
class StarterSetLabelsTest {
    @Test
    fun whatStaysSaysWhy() {
        assertNull(staysLabel(null, null))
        assertNull(staysLabel(SharedState(State.NOT_INSTALLED), null))
        for (state in listOf(State.INSTALLED, State.UPDATE_AVAILABLE, State.MODIFIED)) assertEquals("Installed already", staysLabel(SharedState(state), null))
        assertEquals("Not installed: its name is taken", staysLabel(SharedState(State.NAME_TAKEN), null))
        assertEquals("Installed already, from ann/plugins", staysLabel(SharedState(State.NAME_TAKEN, takenBy = "ann/plugins"), null))
        assertEquals(
            "Not installed: you have your own shader named pond",
            staysLabel(SharedState(State.NAME_TAKEN, taken = "You have your own shader named pond"), null),
        )
        assertEquals("Not installed: needs Kolahal 9.0", staysLabel(SharedState(State.NEEDS_NEWER), "9.0"))
    }

    @Test
    fun theShaderSaysWhetherItIsTurnedOn() {
        val on = SetPlan(emptyList(), null, use = true)
        val off = SetPlan(emptyList(), null, use = false)
        assertEquals("Turned on over home", shaderLabel(on, null, ShaderCatalog.OFF, draws = true))
        assertEquals("Installed already. Turned on over home", shaderLabel(on, "Installed already", ShaderCatalog.OFF, draws = true))
        assertEquals("Not turned on, as rain is in use", shaderLabel(off, null, "rain", draws = true))
        assertEquals("Installed already", shaderLabel(off, "Installed already", "rain", draws = true))
        assertEquals("Not installed: shaders need Android 13 or newer", shaderLabel(off, null, ShaderCatalog.OFF, draws = false))
    }

    @Test
    fun namesAreJoinedAsInASentence() {
        assertEquals("sun", SetActions.named(listOf("sun")))
        assertEquals("sun and moon", SetActions.named(listOf("sun", "moon")))
        assertEquals("sun, moon and mood", SetActions.named(listOf("sun", "moon", "mood")))
    }
}
