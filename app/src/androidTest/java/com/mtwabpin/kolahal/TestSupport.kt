// LAST_UPDATED: [2026-12-24 Thu 21:41]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.Activity
import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.terminal.commands.CommandProcessor
import com.mtwabpin.kolahal.ui.theme.Palette
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import java.io.File
import java.security.MessageDigest

/*
 * What many device tests need, written once: waiting for something to happen or not, the shell,
 * usage access, the keyboard, pictures that need no fetch, a terminal with no screen, command lines
 * run as typed, the window in front and the app's tasks. The rules are in TestRules.kt.
 */

/**
 * A test that draws pictures for people and tools (the website's, a design's), not a check of
 * behavior. A run of the whole suite leaves these out (tools/device-tests.sh, `notAnnotation`);
 * a run that names the class or test runs them.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class PictureTool

/**
 * Looks at [check] every 50 ms until it holds or [ms] have passed, then once more: a slow moment
 * at the deadline doesn't fail what holds a moment later. Whether it held.
 */
fun eventually(ms: Long = 10_000, check: () -> Boolean): Boolean {
    val until = SystemClock.uptimeMillis() + ms
    while (SystemClock.uptimeMillis() < until) {
        if (check()) return true
        Thread.sleep(50)
    }
    return check()
}

/** Waits up to [ms] for [check] to hold ([eventually]); fails with [what] if it doesn't. */
fun waitUntil(what: String, ms: Long = 10_000, check: () -> Boolean) =
    assertTrue(what, eventually(ms, check))

/**
 * Runs [check], which asserts, every [every] ms for [ms]: for what must not happen, such as a
 * wrong change still on its way.
 */
fun holdsFor(ms: Long = 1_000, every: Long = 50, check: () -> Unit) {
    val until = System.currentTimeMillis() + ms
    while (System.currentTimeMillis() < until) {
        check()
        Thread.sleep(every)
    }
}

/** [check] holds for a second ([holdsFor]); fails with [what] if it stops holding. */
fun stays(what: String, every: Long = 50, check: () -> Boolean) =
    holdsFor(every = every) { assertTrue(what, check()) }

/** Waits up to [ms] for [find] to find something, and returns it; fails with [what] if it doesn't. */
fun <T : Any> waitForValue(what: String, ms: Long = 10_000, find: () -> T?): T {
    var found: T? = null
    waitUntil(what, ms) { find().also { found = it } != null }
    return found!!
}

/**
 * Compose's [ComposeTestRule.waitUntil], which gives up at the deadline without looking again:
 * here [check] is looked at once more first, so one slow frame doesn't fail it. Fails with [what].
 */
fun ComposeTestRule.waitFor(what: String, ms: Long = 5_000, check: () -> Boolean) {
    try {
        waitUntil(ms) { check() }
    } catch (e: ComposeTimeoutException) {
        if (!check()) throw AssertionError(what, e)
    }
}

/** A node whose tap says [label] to a screen reader: its click action's label. */
fun hasClickLabel(label: String?): SemanticsMatcher =
    SemanticsMatcher("click label \"$label\"") {
        it.config.getOrNull(SemanticsActions.OnClick)?.let { click -> click.label == label } == true
    }

/** Waits up to [ms] for a node [matcher] matches ([waitFor]). */
fun ComposeTestRule.waitForNode(matcher: SemanticsMatcher, ms: Long = 5_000) =
    waitFor(
        "nothing shown is ${matcher.description}",
        ms
    ) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

/**
 * A tab page's search field ([tag]), opened first by its button ([label]: "Search shaders") as a tap
 * does (com.mtwabpin.kolahal.ui.SearchButton). A search already open is left as it is.
 */
fun ComposeTestRule.openSearch(label: String, tag: String = "page-search"): SemanticsNodeInteraction {
    val field = hasTestTag(tag) and hasSetTextAction()
    if (onAllNodes(field).fetchSemanticsNodes().isEmpty()) {
        val button = hasContentDescription(label) and hasClickAction()
        waitForNode(button)
        onNode(button).performClick()
        waitForNode(field)
    }
    return onNode(field)
}

/** Waits up to [ms] for [text] on screen, or text holding it with [substring] ([waitFor]). */
fun ComposeTestRule.waitForText(text: String, substring: Boolean = false, ms: Long = 5_000) =
    waitFor("“$text” isn't shown", ms) {
        onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty()
    }

/** Whether nothing shown is [text], or holds it with [substring]. */
fun ComposeTestRule.gone(text: String, substring: Boolean = false): Boolean =
    onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isEmpty()

/** Back, as the system's Back does: the activity's back dispatcher, on the main thread. */
fun AndroidComposeTestRule<*, *>.pressBack() =
    runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }

/**
 * An action on a long-press sheet, by its full words ("Star line", "Run weather now"): what a
 * screen reader hears, on its icon or chip ([com.mtwabpin.kolahal.ui.ActionSheet]), which shows
 * shorter words.
 */
fun ComposeTestRule.sheetAction(label: String) =
    onNode(androidx.compose.ui.test.hasContentDescription(label) and androidx.compose.ui.test.hasClickAction())

/**
 * Runs [command] as the shell user and returns what it printed; with [errors], what it printed to
 * stderr after. No shell runs it: arguments are split at spaces, and quotes are kept as they are.
 */
fun shell(command: String, errors: Boolean = false): String {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    if (!errors) return ParcelFileDescriptor.AutoCloseInputStream(
        automation.executeShellCommand(
            command
        )
    ).use { it.readBytes().decodeToString() }
    val (out, input, err) = automation.executeShellCommandRwe(command)
    input.close()
    val text =
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
    return text + ParcelFileDescriptor.AutoCloseInputStream(err)
        .use { it.readBytes().decodeToString() }
}

/** The app's usage access, as Android's GET_USAGE_STATS app op has it: `allow`, `ignore`, … or `default`. */
fun usageAccess(): String {
    val pkg = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    return Regex("GET_USAGE_STATS: (\\w+)").find(shell("appops get $pkg GET_USAGE_STATS"))
        ?.groupValues?.get(1) ?: "default"
}

/** Sets the app's usage access to [mode] (allow, ignore, default). */
fun setUsageAccess(mode: String) {
    val pkg = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    shell("appops set $pkg GET_USAGE_STATS $mode")
}

/** Runs [block] with usage access [mode] (allow, ignore), and puts it back as it was after. */
fun withUsageAccess(mode: String, block: () -> Unit) {
    val before = usageAccess()
    try {
        setUsageAccess(mode)
        block()
    } finally {
        setUsageAccess(before)
    }
}

/**
 * Runs [block] with Android's animations on (the animator duration scale at 1), as on a phone, whatever the
 * test run set. The scale is put back after.
 */
fun withAnimations(block: () -> Unit) = withAnimatorScale(1, block)

/** Runs [block] with Android's animations off (Remove animations: the scale at 0), whatever the test run set. */
fun withoutAnimations(block: () -> Unit) = withAnimatorScale(0, block)

private fun withAnimatorScale(scale: Int, block: () -> Unit) {
    val key = "animator_duration_scale"
    val before = shell("settings get global $key").trim()
    val wasOn = android.animation.ValueAnimator.areAnimatorsEnabled()
    shell("settings put global $key $scale")
    try {
        waitUntil(if (scale == 0) "Android's animations didn't turn off" else "Android's animations didn't turn on") {
            android.animation.ValueAnimator.areAnimatorsEnabled() == (scale != 0)
        }
        block()
    } finally {
        shell(
            if (before == "null" || before.isEmpty()) "settings delete global $key"
            else "settings put global $key $before"
        )
        eventually { android.animation.ValueAnimator.areAnimatorsEnabled() == wasOn }
    }
}

/**
 * Puts the keyboard away from [view]'s window and waits until its insets say so. With [idleFirst],
 * after Compose is idle. A test's home focuses the prompt, so the keyboard comes up.
 */
fun ComposeTestRule.keyboardDown(view: View?, idleFirst: Boolean = true) {
    if (idleFirst) waitForIdle()
    val v = view ?: return
    val ime = WindowInsetsCompat.Type.ime()
    runOnUiThread {
        val window = (v.context as? Activity)?.window
        if (window != null) WindowCompat.getInsetsController(window, v).hide(ime)
        // The window's own outer view (decorView) isn't the activity's, and has its controller itself.
        else if (Build.VERSION.SDK_INT >= 30) v.windowInsetsController?.hide(ime)
    }
    waitUntil(5_000) { ViewCompat.getRootWindowInsets(v)?.isVisible(ime) != true }
}

/**
 * After words were typed in a field of [view]'s window: waits until the keyboard is up and what [over] matches has
 * stood still for 300 ms. A tap's place is worked out before the tap is sent, so one on something that is still moving
 * up with the keyboard lands beside it. A phone that shows no keyboard goes on after 2 seconds.
 */
fun ComposeTestRule.keyboardUp(view: View?, over: SemanticsMatcher) {
    waitForIdle()
    eventually(2_000) { view != null && ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    var at: Rect? = null
    var since = 0L
    waitFor("it still moves: ${over.description}") {
        val now = onNode(over).fetchSemanticsNode().boundsInRoot
        if (now != at) {
            at = now
            since = SystemClock.uptimeMillis()
        }
        SystemClock.uptimeMillis() - since >= 300
    }
}

/**
 * The file where LogImages keeps [url]'s download (`log-images` in the cache, named by the url's
 * SHA-256): a picture a test puts there is shown without a fetch.
 */
fun downloadedPicture(url: String): File {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        .joinToString("") { "%02x".format(it) }
    return File(File(context.cacheDir, "log-images").apply { mkdirs() }, name)
}

/** A strip with two stick figures in [p]'s colors, as a comic has them: a stand-in for the xkcd picture. */
fun comic(p: Palette): Bitmap {
    val picture = Bitmap.createBitmap(720, 300, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.drawColor(lerp(p.surface, p.fg, 0.08f).toArgb())
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.fg.toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }
    for (x in listOf(230f, 490f)) {
        canvas.drawCircle(x, 110f, 26f, ink)
        canvas.drawLine(x, 136f, x, 215f, ink)
        canvas.drawLine(x - 34f, 172f, x + 34f, 160f, ink)
        canvas.drawLine(x, 215f, x - 26f, 270f, ink)
        canvas.drawLine(x, 215f, x + 26f, 270f, ink)
    }
    // What one of them says.
    canvas.drawLine(280f, 50f, 440f, 50f, ink)
    canvas.drawLine(300f, 72f, 400f, 72f, ink)
    canvas.drawRect(12f, 12f, 708f, 288f, ink)
    return picture
}

/**
 * The personal Settings app, which every test phone has. The test is skipped where it is missing
 * or has another name.
 */
fun settingsApp(): AppEntry {
    val apps = AppRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)
    val s = apps.apps.value.firstOrNull {
        it.pkg == "com.android.settings" && it.profile.kind == ProfileKind.PERSONAL
    }
    assumeTrue("Settings is installed", s != null)
    assumeTrue("Settings is called Settings", s!!.label == "Settings")
    return s
}

/** Types [text] into a list page's search field, scrolled to the top where the field is. */
fun ComposeTestRule.searchList(text: String) {
    onNode(hasScrollToNodeAction()).performScrollToIndex(0)
    onNode(hasSetTextAction()).performTextReplacement(text)
}

/** A terminal with no screen: what commands ask of it is ignored. Override what a test wants to see. */
open class TerminalUiStub : TerminalUi {
    override fun requestContactsPermission() = Unit
    override fun openScreen(screen: Screen) = Unit
    override fun openWindow(window: com.mtwabpin.kolahal.terminal.GuiWindow) = Unit
    override fun openTodo(id: Long) = Unit
    override fun openPluginPage(script: String, args: String) = Unit
    override fun pickScriptFolder() = Unit
    override fun requestFontImport() = Unit
    override fun openEditor(script: Script) = Unit
    override fun openShaderEditor(name: String) = Unit
    override fun askSecret(script: Script, name: String) = Unit
    override fun pickPluginFolder(script: Script) = Unit
    override fun requestNotificationPermission() = Unit
    override fun clearScreen() = Unit
    override fun offerUndo(text: String, undo: () -> Unit) = Unit
    override fun pickContact(then: (com.mtwabpin.kolahal.contacts.Contact) -> Unit) = Unit
    override fun freshScreen() = Unit
    override fun fillPrompt(line: String) = Unit
    override fun requestCalendarPermission() = Unit
    override fun requestCallLogPermission() = Unit
    override fun requestTermuxPermission() = Unit
    override fun askNotificationAccess() = Unit
    override fun askOverlayAccess() = Unit
    override fun askLockAccess() = Unit
    override fun filterLog(filter: com.mtwabpin.kolahal.commands.LogFilter?) = Unit
    override fun logWidthPx(): Int? = null
    override fun askBackupFolder(thenBackUp: Boolean) = Unit
    override fun pickTextFile() = Unit
    override fun newTextFile(name: String) = Unit
    override fun openTextFile(uri: String) = Unit
    override fun askResume(app: com.mtwabpin.kolahal.apps.AppEntry) = Unit
    override fun showWidgetsPage() = Unit
    override fun showWidgetsPage(page: Int) = Unit
    override fun showTtyScreen(name: String) = Unit
    override fun openReference(lang: com.mtwabpin.kolahal.data.ScriptLang) = Unit
}

/** Runs command lines as typed at the prompt, through a [CommandProcessor] on [ui], and reads back what each printed. */
class CommandRunner(context: Context, ui: TerminalUi = TerminalUiStub()) {
    val processor = CommandProcessor(context, ui)
    private val logs = LogRepository.get(context)

    /** The lines [line] printed, its own command line left out. */
    fun lines(line: String): List<LogEntry> {
        val from = logs.maxId()
        processor.run(line)
        return logs.recent(400, afterId = from).filter { it.kind != LogKind.COMMAND }
    }

    /** The lines [line] printed, as text. */
    fun run(line: String): List<String> = lines(line).map { it.text }

    /** The lines [line] printed, without their styles, once [done] says they are all there: for a command that goes on in the background. */
    fun later(line: String, done: (List<String>) -> Boolean): List<String> {
        val from = logs.maxId()
        processor.run(line)
        fun printed() = logs.recent(400, afterId = from).filter { it.kind != LogKind.COMMAND }.map { StyledText.plain(it.text) }
        waitUntil("the lines of '$line'") { done(printed()) }
        return printed()
    }

    /** Only the lines of [line]'s own run (its command line's id in [LogContext.FROM]): not one another run printed meanwhile. */
    fun ownLines(line: String): List<LogEntry> {
        val from = logs.maxId()
        processor.run(line)
        val command = commandId(line)
        return logs.recent(400, afterId = from)
            .filter { it.kind != LogKind.COMMAND && it.ctx.values[LogContext.FROM] == command }
    }

    /** The id of the newest command line [line]. */
    fun commandId(line: String) =
        logs.recent(400).last { it.kind == LogKind.COMMAND && it.text == line }.id.toString()
}

/** Rows of a table as stored, every column, to [putBack] as they were, ids and all. */
class TableRows private constructor(
    private val db: SQLiteDatabase,
    private val table: String,
    val rows: List<ContentValues>
) {
    /** Puts the rows back; one whose id is taken again meanwhile stays as it is now. */
    fun putBack() =
        rows.forEach { db.insertWithOnConflict(table, null, it, SQLiteDatabase.CONFLICT_IGNORE) }

    /** The largest value of [column] among the rows, 0 for none. */
    fun maxOf(column: String): Long = rows.maxOfOrNull { it.getAsLong(column) ?: 0L } ?: 0L

    companion object {
        /** The rows of [table] that [where] (with [args]) takes, all of them without one. */
        fun take(
            db: SQLiteDatabase,
            table: String,
            where: String? = null,
            vararg args: String
        ): TableRows {
            val rows =
                db.query(table, null, where, args.ifEmpty { null }, null, null, null).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(ContentValues().apply {
                                for (i in 0 until c.columnCount) {
                                    val name = c.getColumnName(i)
                                    when (c.getType(i)) {
                                        Cursor.FIELD_TYPE_INTEGER -> put(name, c.getLong(i))
                                        Cursor.FIELD_TYPE_FLOAT -> put(name, c.getDouble(i))
                                        Cursor.FIELD_TYPE_BLOB -> put(name, c.getBlob(i))
                                        Cursor.FIELD_TYPE_NULL -> putNull(name)
                                        else -> put(name, c.getString(i))
                                    }
                                }
                            })
                        }
                    }
                }
            return TableRows(db, table, rows)
        }
    }
}

/**
 * Puts home's pages in the order of [ids] (`home.pages`), from the left: `homeOrder("log", "widgets")`
 * has the log first and the widgets pages right of it. No ids is the default order.
 */
fun homeOrder(vararg ids: String) {
    com.mtwabpin.kolahal.data.Config.get(InstrumentationRegistry.getInstrumentation().targetContext)
        .set(com.mtwabpin.kolahal.data.Keys.HOME_PAGES, ids.joinToString(","))
}

/** The resumed activity of class [type] that [where] picks now, or null when there is none. */
fun <T : Activity> resumedNow(type: Class<T>, where: (T) -> Boolean = { true }): T? {
    var found: T? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            .filterIsInstance(type).firstOrNull(where)
    }
    return found
}

/** The resumed activity of class [type] that [where] picks, once there is one ([resumedNow]). */
fun <T : Activity> resumed(type: Class<T>, where: (T) -> Boolean = { true }): T =
    waitForValue("${type.simpleName} in front") { resumedNow(type, where) }

/** The app's tasks whose first activity is [activity]. */
fun tasksOf(activity: Class<*>): List<ActivityManager.AppTask> =
    InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(ActivityManager::class.java).appTasks
        .filter { runCatching { it.taskInfo?.baseIntent?.component?.className == activity.name }.getOrDefault(false) }

/** Closes the app's tasks whose first activity is [activity], with their cards in Recents. */
fun closeTasksOf(activity: Class<*>) = tasksOf(activity).forEach { runCatching { it.finishAndRemoveTask() } }
