// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.Left
import com.mtwabpin.kolahal.pictures.SampleEnd
import com.mtwabpin.kolahal.pictures.SampleEntries
import com.mtwabpin.kolahal.pictures.SamplePlugin
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.terminal.pictures.SampleRun
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The pictures of a plugin ([PictureMaker]) from a sample run ([SampleRun]), as a computer asks for them: which there are, their
 * sizes and their look, that the user's own look stays, and that nothing of the plugin is left.
 */
@RunWith(AndroidJUnit4::class)
class PictureMakerTest {
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)

    @Before
    @After
    fun removeIt() {
        Left.file(context).delete()
        scripts.byName(NAME)?.let { scripts.delete(it.id) }
    }

    private fun sample(json: String) = SamplePlugin(NAME, ScriptLang.LUA, TALLY, emptyMap(), SampleEntries.parse(json))

    private fun make(json: String): MadeSet = runBlocking { SampleRun.with(context, sample(json)) { PictureMaker.make(context, it) } }

    @Test
    fun aPluginHasItsPicturesInOrderAndInTheDefaultLook() {
        val config = Config.get(context)
        config.set(Keys.THEME, "nord")
        config.set(Keys.FONT_SIZE, "20")
        val look = Term.palette
        val set = make("""{"commands": ["add", "add"], "widgets": ["2x1", "2x2"]}""")
        assertEquals(emptyList<String>(), set.missing)
        assertEquals(listOf("page-1.webp", "widget-1.webp", "widget-2.webp", "command-1.webp"), set.pictures.map { it.name.file })
        val sizes = set.pictures.map { made ->
            assertTrue("${made.name.file} is ${made.webp.size} bytes", made.webp.size <= PluginPictures.MAX_BYTES)
            val picture = BitmapFactory.decodeByteArray(made.webp, 0, made.webp.size)
            // The corner is the page's: that of the default theme, a little off as the file is lossy.
            if (made.name.kind != PluginPictures.Kind.PAGE) assertNear(Palettes.named(Keys.THEME.default).bg.toArgb(), picture.getPixel(1, 1))
            picture.width to picture.height
        }
        assertEquals(824 to 1830, sizes[0])
        assertTrue("$sizes", sizes[1].first < 824 && sizes[1].second < sizes[2].second)
        assertEquals(824, sizes[3].first)
        assertTrue("$sizes", sizes[3].second <= 1200)
        // What the user has set is as it was.
        assertEquals(listOf<Any>("nord", 20), listOf<Any>(config[Keys.THEME], config[Keys.FONT_SIZE]))
        assertSame(look, Term.palette)
    }

    @Test
    fun aSampleRunLeavesNothing() {
        val todo = TodoStore.get(context).add("$NAME stays open")
        try {
            val newest = LogRepository.get(context).maxId()
            val made = make("""{"commands": ["add"], "store": {"n": "4"}}""")
            assertTrue(made.missing.toString(), made.pictures.isNotEmpty())
            assertNull(scripts.byName(NAME))
            assertFalse(Left.file(context).exists())
            assertNull(WidgetStates.read(context, NAME).spec)
            assertTrue(WidgetStates.placedIds(context, NAME).isNullOrEmpty())
            assertEquals(emptyList<String>(), LogRepository.get(context).recent(400, afterId = newest).filter { it.source == NAME }.map { it.text })
        } finally {
            TodoStore.get(context).remove(todo)
        }
    }

    /** A plugin that is there is never touched. */
    @Test
    fun aNameThatIsTakenStopsIt() {
        val mine = scripts.create(NAME, ScriptLang.LUA, "-- @command\nlog('mine')")
        val said = assertThrows(IllegalStateException::class.java) { make("{}") }.message
        assertEquals(SamplePlugin.taken(NAME), said)
        assertEquals(mine.code, scripts.byName(NAME)?.code)
        assertFalse(Left.file(context).exists())
    }

    /** As after a crash: the note is there, and the next start takes the plugin away. */
    @Test
    fun whatACrashLeftGoesAtTheNextStart() {
        val script = scripts.create(NAME, ScriptLang.LUA, TALLY)
        Left(NAME, script.id, emptySet(), logLines.start, emptyMap()).write(context)
        SampleEnd.clean(context)
        assertNull(scripts.byName(NAME))
        assertFalse(Left.file(context).exists())
        // Of a run that stopped before its plugin was there, one of that name made later isn't its.
        val mine = scripts.create(NAME, ScriptLang.LUA, TALLY)
        Left(NAME, mine.id + 1_000, emptySet(), logLines.start, emptyMap()).write(context)
        SampleEnd.clean(context)
        assertEquals(mine.id, scripts.byName(NAME)?.id)
    }

    private fun assertNear(expected: Int, was: Int) {
        val off = listOf<(Int) -> Int>(Color::red, Color::green, Color::blue).maxOf { kotlin.math.abs(it(expected) - it(was)) }
        assertTrue("${Integer.toHexString(was)} isn't ${Integer.toHexString(expected)}", off <= 6)
    }

    private companion object {
        const val NAME = "picturemakertest"
    }
}
