// LAST_UPDATED: [2026-12-25 Fri 02:18]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Application
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.AliasEditing
import com.mtwabpin.kolahal.terminal.LastChange
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.waitUntil
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Undo a change: `undo` takes back the last change of a command or of Settings, puts it back, and says when it can't. */
@RunWith(AndroidJUnit4::class)
class UndoTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val prefs = AppPrefs.get(app)
    private val apps = AppRepository.get(app)
    private val last = LastChange.get(app)
    private val commands = CommandRunner(app)

    @Before
    fun setUp() {
        waitUntil("the app list") { apps.apps.value.any { it.pkg == SETTINGS } }
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.UNDO.switch!!.key, "on")
        prefs.setAlias(ALIAS, null)
        last.forget()
    }

    @After
    fun tearDown() {
        prefs.setAlias(ALIAS, null)
        prefs.setHidden(settings().key, false)
        prefs.setLabel(settings().key, null)
        apps.refresh()
        last.forget()
    }

    private fun settings() = apps.apps.value.first { it.pkg == SETTINGS && it.profile.kind == ProfileKind.PERSONAL }

    private fun undo() = commands.run("undo")

    @Test
    fun aSettingIsTakenBackAndPutBack() {
        assertEquals(listOf("Nothing to undo\nundo takes back settings, hidden and renamed apps, and aliases"), undo())
        config.set(Keys.THEME, "nord")
        commands.run("theme dracula")
        assertEquals(listOf("Undone: theme.name = nord\nType undo again to put it back"), undo())
        assertEquals("nord", config[Keys.THEME])
        assertEquals(listOf("Redone: theme.name = dracula\nType undo again to undo it"), undo())
        assertEquals("dracula", config[Keys.THEME])
        // The default is no value of its own.
        commands.run("config reset theme.name")
        undo()
        assertEquals("dracula", config[Keys.THEME])
        undo()
        assertTrue(config.isDefault(Keys.THEME))
    }

    @Test
    fun aChangeInSettingsCounts() {
        config.reset(Keys.LOG_SPACING)
        config.reset(Keys.FONT_SIZE)
        val vm = vms.terminal(app)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // One tap that sets two is one change.
            vm.setConfig(Keys.LOG_SPACING, "9")
            vm.setConfig(Keys.FONT_SIZE, "19")
        }
        val said = undo().single()
        assertTrue(said, "log.spacing = " in said && "font.size = " in said)
        assertTrue(config.isDefault(Keys.LOG_SPACING) && config.isDefault(Keys.FONT_SIZE))
    }

    /** The Shaders tab and an imported theme set theirs beside the settings' own rows. */
    @Test
    fun aShaderAndAnImportedThemeCount() {
        val vm = vms.terminal(app)
        val shared = File(app.cacheDir, "undo theme.json")
        try {
            Shaders.save(app, SHADER, "half4 main(float2 p) { return half4(0.0); }")
            config.set(Keys.SCREEN_SHADER, SHADER)
            vm.shaderActions.off()
            waitUntil("the shader is taken back") { undo().any { it.startsWith("Undone: screen.shader = $SHADER\n") } }
            assertEquals(SHADER, config[Keys.SCREEN_SHADER])

            config.set(Keys.THEME, "nord")
            last.forget()
            shared.writeText(CustomThemes.encode(Palettes.colorsOf(Palettes.amber), THEME))
            vm.importTheme(Uri.fromFile(shared))
            waitUntil("the theme is in use") { config[Keys.THEME] == THEME }
            waitUntil("the theme is taken back") { undo().any { it.startsWith("Undone: theme.name = nord\n") } }
        } finally {
            config.reset(Keys.SCREEN_SHADER)
            Shaders.remove(app, SHADER)
            CustomThemes.delete(app, THEME)
            shared.delete()
        }
    }

    @Test
    fun anAppAndAnAliasAreTakenBack() {
        val key = settings().key
        commands.run("hide settings")
        assertTrue(prefs.isHidden(key))
        assertTrue(undo().single().startsWith("Undone: Settings isn't hidden\n"))
        assertFalse(prefs.isHidden(key))

        commands.run("rename settings = Knobs")
        assertTrue(undo().single().startsWith("Undone: Settings has its own name\n"))
        assertNull(prefs.label(key))

        commands.run("alias $ALIAS = open maps --eager")
        assertTrue(undo().single().startsWith("Undone: no alias $ALIAS\n"))
        assertNull(prefs.alias(ALIAS))
        assertTrue(undo().single().startsWith("Redone: alias $ALIAS = open maps  (eager)\n"))
        assertTrue(prefs.isEager(ALIAS))

        // From the aliases' page too.
        AliasEditing(app).run { remove(rows().single { it.name == ALIAS }) }
        undo()
        assertEquals("open maps", prefs.alias(ALIAS))
    }

    @Test
    fun itSaysWhatItCantTakeBack() {
        commands.run("theme nord")
        commands.run("todo rm 99999")
        assertEquals(
            "undo can't take back 'todo'\nundo takes back settings, hidden and renamed apps, and aliases\nType undo again for the change before it",
            undo().single(),
        )
        assertEquals("nord", config[Keys.THEME])
        assertTrue(undo().single().startsWith("Undone: theme.name = "))
    }

    /** What has another value by now, set by Kolahal or by an import, isn't the change any more. */
    @Test
    fun whatHasChangedSinceStays() {
        commands.run("theme nord")
        config.set(Keys.THEME, "dracula")
        assertEquals("Not undone: theme.name\nChanged again since, or the app isn't available now", undo().single())
        assertEquals("dracula", config[Keys.THEME])
        assertTrue(undo().single().startsWith("Nothing to undo"))
    }

    @Test
    fun withTheSwitchOffNothingIsRemembered() {
        config.reset(Lab.Feature.UNDO.switch!!.key)
        commands.run("theme nord")
        assertTrue(undo().single().startsWith("Command not found"))
        config.set(Lab.Feature.UNDO.switch.key, "on")
        assertTrue(undo().single().startsWith("Nothing to undo"))
        assertEquals("nord", config[Keys.THEME])
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
        const val ALIAS = "undotest"
        const val SHADER = "zz-undo"
        const val THEME = "undo-test"
    }
}
