// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.webkit.WebView
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.Left
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.pictures.SampleEnd
import com.mtwabpin.kolahal.pictures.SampleEntries
import com.mtwabpin.kolahal.pictures.SamplePlugin
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.terminal.pictures.PictureParts
import com.mtwabpin.kolahal.terminal.pictures.SampleRun
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.web.WebPage
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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

    /**
     * A page made in HTML is drawn at the pictures' own density, whatever the phone's is: all of a box 300 dp tall is there, down to the
     * 40 dp in red at its foot. At the phone's density it was larger than its card, and cut off.
     */
    @Test
    fun aWebCardIsWhole() {
        val chrome = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        assumeTrue("web cards need Android 11 and a WebView of ${WebPage.MIN_CHROME}", Build.VERSION.SDK_INT >= 30 && chrome >= WebPage.MIN_CHROME)
        assumeTrue("the phone's density is the pictures'", context.resources.displayMetrics.densityDpi != PicturePlan.DENSITY * 160)
        val html = "<style>body{padding:0;margin:0}</style><div style='height:260px;background:#00f'></div><div style='height:40px;background:#f00'></div>"
        val code = "-- @title Web\n-- @command\n-- @page\npage.show{ title = 'Web', cards = { { kind = 'web', alt = 'A box', html = [[$html]] } } }"
        val sample = SamplePlugin(NAME, ScriptLang.LUA, code, emptyMap(), SampleEntries.parse("{}"))
        val set = runBlocking { SampleRun.with(context, sample) { PictureMaker.make(context, it) } }
        assertEquals(emptyList<String>(), set.missing)
        val page = set.pictures.first { it.name.kind == PluginPictures.Kind.PAGE }.webp.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val column = (0 until page.height).map { page.getPixel(page.width / 2, it) }
        val blue = column.count { Color.blue(it) > 200 && Color.red(it) < 60 && Color.green(it) < 60 }
        val red = column.count { Color.red(it) > 200 && Color.blue(it) < 60 && Color.green(it) < 60 }
        assertEquals("blue", 260f * PicturePlan.DENSITY, blue.toFloat(), 6f)
        assertEquals("red", 40f * PicturePlan.DENSITY, red.toFloat(), 6f)
    }

    @Test
    fun aSampleRunLeavesNothing() {
        val newest = LogRepository.get(context).maxId()
        val made = make("""{"commands": ["add"], "store": {"n": "4"}}""")
        assertTrue(made.missing.toString(), made.pictures.isNotEmpty())
        assertNull(scripts.byName(NAME))
        assertFalse(Left.file(context).exists())
        assertNull(WidgetStates.read(context, NAME).spec)
        assertTrue(WidgetStates.placedIds(context, NAME).isNullOrEmpty())
        assertEquals(emptyList<String>(), lines(newest))
    }

    /** A plugin of yours whose widget is on no page: it is run for the picture, and then the widget is as empty and as unplaced as before. */
    @Test
    fun aWidgetOnNoPageIsFilledForItsPictureOnly() {
        val script = scripts.create(NAME, ScriptLang.LUA, TALLY, enabled = true)
        val parts = runBlocking { PictureParts.now(context, script) }
        assertEquals(
            listOf(PluginPictures.Kind.PAGE, PluginPictures.Kind.WIDGET, PluginPictures.Kind.WIDGET), parts.plan.shots.map { it?.kind },
        )
        WidgetHost.get(context).settle()
        assertNull(WidgetStates.read(context, NAME).spec)
        assertTrue(WidgetStates.placedIds(context, NAME).isNullOrEmpty())
        assertFalse(scripts.byName(NAME)!!.access[ScriptAccess.WIDGET] == true)
        // Off, it can't run: what that leaves out is said.
        scripts.setEnabled(script.id, false)
        val off = runBlocking { PictureParts.now(context, scripts.byName(NAME)!!) }
        assertEquals(emptyList<PicturePlan.Shot>(), off.plan.shots)
        assertTrue(off.missing.toString(), "$NAME is off. Turn it on to have a picture of its page and its widget." in off.missing)
    }

    private fun lines(after: Long) = LogRepository.get(context).recent(400, afterId = after).filter { it.source == NAME }.map { it.text }

    /** It reads the todos and can't tick them, and no event starts it. */
    @Test
    fun aSampleRunChangesNoTodoAndHearsNoEvent() {
        val todos = TodoStore.get(context)
        val mine = todos.add("$NAME stays open")
        val code = """
            -- @command
            -- @uses todos
            -- @on unlock, todo
            for _, t in ipairs(todos.list()) do
              if t.id == $mine then log('ticked ' .. tostring(todos.setDone(t.id, true))) end
            end
        """.trimIndent()
        val newest = LogRepository.get(context).maxId()
        try {
            runBlocking {
                SampleRun.with(context, SamplePlugin(NAME, ScriptLang.LUA, code, emptyMap(), SampleEntries())) {
                    val grants = scripts.byName(NAME)!!.grants
                    assertTrue(grants.allows("todos"))
                    for (event in listOf("unlock", "todo")) assertFalse(event, grants.runsOn(event))
                    assertEquals(setOf("ticked false"), lines(newest).toSet())
                }
            }
            assertEquals(false, todos.all().single { it.id == mine }.done)
        } finally {
            todos.remove(mine)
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
        LogRepository.get(context).add(LogKind.SCRIPT, "of the run", source = NAME)
        left(script.id).write(context)
        SampleEnd.clean(context)
        assertNull(scripts.byName(NAME))
        assertEquals(emptyList<String>(), lines(logLines.start))
        assertFalse(Left.file(context).exists())
    }

    /** The process died after the plugin was put in place, and before its id was noted: its code tells. */
    @Test
    fun aCrashBeforeTheIdIsFoundByTheCode() {
        scripts.create(NAME, ScriptLang.LUA, TALLY)
        left(null).write(context)
        SampleEnd.clean(context)
        assertNull(scripts.byName(NAME))
        assertFalse(Left.file(context).exists())
    }

    /** A plugin of the user's own that has the name now stays, with its widget and its lines, whether the run noted an id or not. */
    @Test
    fun aPluginOfYourOwnStaysWithAllItHas() {
        val mine = scripts.create(NAME, ScriptLang.LUA, "-- @command\n-- @widget stat 2x1\nlog('mine')")
        scripts.setWidgetPlaced(NAME, setOf(""))
        LogRepository.get(context).add(LogKind.SCRIPT, "mine", source = NAME)
        try {
            for (id in listOf(null, mine.id + 1_000)) {
                left(id).write(context)
                SampleEnd.clean(context)
                assertEquals("$id", mine.id, scripts.byName(NAME)?.id)
                assertEquals("$id", setOf(""), WidgetStates.placedIds(context, NAME))
                assertEquals("$id", listOf("mine"), lines(logLines.start))
                assertFalse("$id", Left.file(context).exists())
            }
        } finally {
            scripts.setWidgetPlaced(NAME, emptySet())
        }
    }

    private fun left(id: Long?) = Left(NAME, Left.hashOf(TALLY), id, emptySet(), logLines.start)

    private fun assertNear(expected: Int, was: Int) {
        val off = listOf<(Int) -> Int>(Color::red, Color::green, Color::blue).maxOf { kotlin.math.abs(it(expected) - it(was)) }
        assertTrue("${Integer.toHexString(was)} isn't ${Integer.toHexString(expected)}", off <= 6)
    }

    private companion object {
        const val NAME = "picturemakertest"
    }
}
