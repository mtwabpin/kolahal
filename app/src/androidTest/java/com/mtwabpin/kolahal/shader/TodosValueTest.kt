// LAST_UPDATED: [2026-12-25 Fri 00:20]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.ContentValues
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperState
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.WidgetHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `todos`, how many to-dos are open, for a shader that follows it: each way the list changes reaches it ([UsageWatch]). */
@RunWith(AndroidJUnit4::class)
class TodosValueTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val todos = TodoStore.get(context)
    private val scripts = ScriptRepository.get(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val made = mutableListOf<Long>()
    private val stones = ShaderParam.read("stones 0..7 = 5 Stones @follow todos")!!

    @get:Rule
    val logLines = LogLinesSince()

    /** Home in front, for [UsageWatch.run]. */
    private val home = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Before
    fun start() {
        instrumentation.runOnMainSync { home.registry.currentState = Lifecycle.State.RESUMED }
        scope.launch { UsageWatch.run(context, home.lifecycle) }
    }

    @After
    fun tearDown() {
        UsageWatch.list(emptyMap())
        eventually { value() == null }
        scope.cancel()
        scripts.byName(SCRIPT)?.let {
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
        made.forEach { todos.remove(it) }
    }

    private fun value() = ShaderValues.given.value[ShaderValues.TODOS]

    /** The Shaders screen lists a shader that follows the count, as one on home does. */
    private fun follow() = UsageWatch.list(mapOf("todos-value-test" to listOf(stones)))

    private fun waitFor(what: String, count: Int) = waitUntil("$what: ${value()}, not $count") { value() == "$count" }

    private fun add(text: String) = todos.add(text).also { made += it }

    @Test
    fun eachChangeOfTheListReachesIt() {
        val before = todos.openCount()
        assertEquals(todos.open().size, before)
        follow()
        waitFor("at first", before)
        val id = add("todos value one")
        waitFor("added", before + 1)
        todos.setDone(id, true)
        waitFor("done", before)
        todos.setDone(id, false)
        waitFor("open again", before + 1)
        val kept = todos.take(id)!!
        waitFor("deleted", before)
        todos.restore(listOf(kept))
        waitFor("undone", before + 1)
        // For the next start.
        waitUntil("not kept") {
            "\"todos\":\"${before + 1}\"" in KvStore(context, Stores.SHADER_VALUES).get(ShaderValues.USE).orEmpty().replace(" ", "")
        }
    }

    /** A plugin ticks one in the `:script` process: the count changes here, in home's. */
    @Test
    fun aTickFromTheScriptProcessReachesIt() {
        val before = todos.openCount()
        val id = add("todos value from a run")
        follow()
        waitFor("at first", before + 1)
        val script = scripts.create(SCRIPT, ScriptLang.LUA, "-- @uses todos\ntodos.setDone($id, true)")
        ScriptScheduler.runNow(context, script)
        waitUntil("not ticked", 30_000) { todos.byId(id)?.done == true }
        waitFor("ticked", before)
    }

    /** A backup writes past the store, then has the todos let go of reminders that are gone, which counts as a write. */
    @Test
    fun aRestoredBackupReachesIt() {
        val before = todos.openCount()
        follow()
        waitFor("at first", before)
        made += Db.get(context).writableDatabase.insertOrThrow("todos", null, ContentValues().apply {
            put("text", "todos value restored")
            put("created", System.currentTimeMillis())
        })
        todos.forgetGoneReminders()
        waitFor("restored", before + 1)
    }

    /** The live wallpaper's process gets it with the rest of its state while its shader follows it, and not for another shader. */
    @Test
    fun itReachesTheLiveWallpaper() {
        val chosen = WallpaperChoice.name.value
        try {
            Shaders.save(context, FOLLOWS, CODE)
            WallpaperChoice.set(context, FOLLOWS)
            scope.launch { WallpaperWriter.run(context) }
            val before = todos.openCount()
            follow()
            add("todos value for the wallpaper")
            waitUntil("not in the wallpaper's state") {
                WallpaperState.read(context)?.let { it.name == FOLLOWS && it.given[ShaderValues.TODOS] == "${before + 1}" } == true
            }
            ShaderParams.setFollow(context, FOLLOWS, stones, null)
            waitUntil("still in the wallpaper's state") { WallpaperState.read(context)?.given?.isEmpty() == true }
        } finally {
            WallpaperChoice.set(context, chosen)
            ShaderParams.reset(context, FOLLOWS)
            Shaders.remove(context, FOLLOWS)
        }
    }

    /** A shader behind a widgets page follows it as one on home does. */
    @Test
    fun aShaderBehindAPageGetsIt() {
        val host = WidgetHost.get(context)
        val shader = host.pages.value.first().shader
        try {
            Shaders.save(context, FOLLOWS, CODE)
            assertEquals(null, value())
            host.setPageShader(0, FOLLOWS)
            waitFor("behind the page", todos.openCount())
            add("todos value for a page")
            waitFor("added", todos.openCount())
            host.setPageShader(0, null)
            waitUntil("the value stayed") { value() == null }
        } finally {
            host.setPageShader(0, shader)
            Shaders.remove(context, FOLLOWS)
        }
    }

    /** Nothing follows it: it has no value here, and the lists that show the values count it themselves. */
    @Test
    fun itIsCountedOnlyWhileFollowed() {
        follow()
        waitUntil("no value") { value() != null }
        UsageWatch.list(emptyMap())
        waitUntil("the value stayed") { value() == null }
        add("todos value unseen")
        val shown = ShaderActions.sources(context, series = false, fresh = true).first { it.id == ShaderValues.TODOS }
        assertEquals("Open to-dos" to "${todos.openCount()}", shown.label to shown.value)
        // Followed again: the count as it is now.
        follow()
        waitFor("followed again", todos.openCount())
    }

    /** A plugin of its name gives nothing. */
    @Test
    fun aPluginOfItsNameGivesNothing() {
        assertFalse(ShaderValues.give(context, ShaderValues.TODOS, "open", "9"))
        ShaderValues.load(context)
        assertTrue("todos.open" !in ShaderValues.given.value)
    }

    private companion object {
        const val SCRIPT = "todosvaluetest"

        /** A shader whose stones are the open to-dos. */
        const val FOLLOWS = "todos-follow-test"
        const val CODE = "// @param stones 0..7 = 5 Stones @follow todos\nuniform shader content;\nuniform float stones;\n" +
            "half4 main(float2 p) { return half4(stones / 7.0); }"
    }
}
