// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * About this service before a script's access ([ServiceNoticePage]): shown on the first turn-on of
 * a script with `@connects`, Cancel leaves it off, I understand turns it on, it isn't shown again,
 * and it is shown again after its service lines change.
 */
@RunWith(AndroidJUnit4::class)
class ServiceNoticeFlowTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private var started = false
    private lateinit var vm: TerminalViewModel

    private val code = """
        -- @uses internet
        -- @connects api.urbandictionary.com
        -- @service Urban Dictionary
        -- @terms https://www.urbandictionary.com/tos.php
        -- @content people
        local r = http.get("https://api.urbandictionary.com/v0/define?term=x")
    """.trimIndent()

    @Before
    fun setUp() {
        assumeTrue("a script by the test's name exists already", scripts.byName(NAME) == null)
        logStart = logs.maxId()
        started = true
    }

    @After
    fun tearDown() {
        if (!started) return
        scripts.byName(NAME)?.let { ScriptScheduler.cancel(app, it.id); scripts.delete(it.id) }
        logs.recent(200).filter { it.id > logStart && (it.source == NAME || NAME in it.text) }
            .forEach { logs.delete(it.id) }
    }

    private fun script() = scripts.byName(NAME)!!

    /** The Scripts tab with About this service over it when it is asked for, as MainActivity has it. */
    private fun showScripts() {
        vm = vms.terminal(app)
        compose.setContent {
            ScriptsScreen(vm)
            ServiceNoticeHost(vm, overHome = false)
        }
    }

    private val card = hasTestTag("script-card") and hasText("$NAME.lua")

    /** Taps the switch on the script's card. */
    private fun tapSwitch() {
        compose.waitForNode(card)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
        compose.onNode(isToggleable() and hasAnyAncestor(card)).performClick()
    }

    /** The access dialog that follows the notice, as the plugin declares the internet: allows it. */
    private fun allowAccess() {
        compose.waitForNode(isDialog() and androidx.compose.ui.test.hasAnyDescendant(hasText("Turn on $NAME.lua?")))
        compose.onNode(hasText("Turn on") and hasAnyAncestor(isDialog())).performClick()
    }

    private fun noticeShown() = compose.onAllNodes(hasTestTag(SERVICE_NOTICE_TAG)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun shownOnTheFirstTurnOnAndCancelLeavesItOff() {
        scripts.create(NAME, ScriptLang.LUA, code, enabled = false)
        showScripts()
        tapSwitch()
        compose.waitForNode(hasTestTag(SERVICE_NOTICE_TAG))
        compose.onNodeWithText(ServiceNotice.TITLE).assertExists()
        compose.onNodeWithText("$NAME uses Urban Dictionary (api.urbandictionary.com)").assertExists()
        compose.onNodeWithText("Entries are written by people on the web and may be offensive.").assertExists()
        compose.onNodeWithText("Urban Dictionary terms").assertExists()
        compose.onNodeWithTag(SERVICE_CANCEL_TAG).performClick()
        compose.waitFor("the notice closes") { !noticeShown() }
        stays("off after Cancel") { !script().enabled }
        assertNull(script().serviceSeen)
    }

    @Test
    fun iUnderstandTurnsItOnAndItIsNotShownAgain() {
        scripts.create(NAME, ScriptLang.LUA, code, enabled = false)
        showScripts()
        tapSwitch()
        compose.waitForNode(hasTestTag(SERVICE_NOTICE_TAG))
        compose.onNodeWithTag(SERVICE_AGREE_TAG).performClick()
        allowAccess()
        compose.waitFor("on") { script().enabled }
        assertEquals(ScriptMeta.service(code).fingerprint, script().serviceSeen)

        // Off and on again: no notice.
        tapSwitch()
        compose.waitFor("off") { !script().enabled }
        tapSwitch()
        compose.waitFor("on again") { script().enabled }
        assertTrue(!noticeShown())
    }

    @Test
    fun shownAgainAfterItsServiceLinesChange() {
        val s = scripts.create(NAME, ScriptLang.LUA, code, enabled = false)
        scripts.setServiceSeen(s.id, ScriptMeta.service(code).fingerprint!!)
        scripts.saveCode(s.id, code.replace("@content people", "@content ai"))
        showScripts()
        tapSwitch()
        compose.waitForNode(hasTestTag(SERVICE_NOTICE_TAG))
        compose.onNodeWithText("Answers are written by an AI and can be wrong.").assertExists()
        compose.onNodeWithTag(SERVICE_AGREE_TAG).performClick()
        allowAccess()
        compose.waitFor("on") { script().enabled }
    }

    /** The access dialog comes after I understand; its Cancel leaves the script off, and the notice shows next time too. */
    @Test
    fun theAccessDialogComesAfterIt() {
        scripts.create(NAME, ScriptLang.LUA, "-- @uses clipboard\nclipboard.get()\n$code", enabled = false)
        showScripts()
        tapSwitch()
        compose.waitForNode(hasTestTag(SERVICE_NOTICE_TAG))
        compose.onNodeWithTag(SERVICE_AGREE_TAG).performClick()
        compose.waitForNode(isDialog() and androidx.compose.ui.test.hasAnyDescendant(hasText("Turn on $NAME.lua?")))
        compose.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
        stays("off after the access dialog's Cancel") { !script().enabled }
        assertNull(script().serviceSeen)
    }

    /** An update that changes the lines of a script that is on switches it off, with a line to read the notice. */
    @Test
    fun anUpdateThatChangesTheLinesSwitchesItOff() {
        val s = scripts.create(NAME, ScriptLang.LUA, code, enabled = true)
        scripts.setServiceSeen(s.id, ScriptMeta.service(code).fingerprint!!)
        scripts.saveCode(s.id, code.replace("api.urbandictionary.com", "api.urbandictionary.com example.com"))
        assertTrue(!script().enabled)
        assertTrue(logs.recent(50).any { it.id > logStart && it.text.startsWith("$NAME: turned off\n") && "About this service" in it.text })
    }

    /** Undo after an update that switched it off puts back the old code and switches it on again. */
    @Test
    fun putBackAfterAnUpdateThatSwitchedItOffTurnsItOn() {
        val s = scripts.create(NAME, ScriptLang.LUA, code, enabled = true)
        scripts.setServiceSeen(s.id, ScriptMeta.service(code).fingerprint!!)
        val before = script()
        scripts.saveCode(s.id, code.replace("@content people", "@content ai"))
        assertTrue(!script().enabled)
        scripts.putBack(before)
        assertTrue(script().enabled)
        assertEquals(code, script().code)
    }

    /** Code that gains its first `@connects` stays on: the line only narrows where it may go. */
    @Test
    fun aFirstConnectsLineKeepsItOn() {
        val s = scripts.create(NAME, ScriptLang.LUA, "-- @uses internet\nlocal r = http.get('https://api.urbandictionary.com')", enabled = true)
        scripts.saveCode(s.id, code)
        assertTrue(script().enabled)
    }

    /**
     * An update that drops `@connects` from code that still declares the internet switches it off: it may
     * reach any website now. Its line turns it on, with no notice, as there is none to show.
     */
    @Test
    fun anUpdateThatRemovesTheConnectsLineSwitchesItOff() {
        val s = scripts.create(NAME, ScriptLang.LUA, code, enabled = true)
        scripts.setServiceSeen(s.id, ScriptMeta.service(code).fingerprint!!)
        scripts.saveCode(s.id, code.lines().filterNot { "@connects" in it }.joinToString("\n"))
        assertTrue(!script().enabled)
        val line = logs.recent(50).first { it.id > logStart && it.text.startsWith("$NAME: turned off\n") }
        assertTrue(line.text, "may reach any website" in line.text && "About this service" !in line.text)
    }

    private companion object {
        const val NAME = "sntest"
    }
}
