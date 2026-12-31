// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.Activity
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.closeTasksOf
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.resumedNow
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.ui.PagesActivity
import com.mtwabpin.kolahal.ui.PluginPageActivity
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetSize
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Taps, long presses, swipes, typing, Back, turning the phone and font sizes at random, across home, the app selector, the
 * widgets pages and the pages' window. When Kolahal crashes, or its main thread doesn't answer for 5 seconds, the report has the
 * seed and the last 30 actions, with their places. Then Kolahal starts again and the walk goes on, up to [MOST] times.
 *
 *     --class com.mtwabpin.kolahal.night.RandomWalkTest --arg minutes=60 --arg seed=1234
 *
 * - `minutes`: how long, 3 by default. `seed`: without it one is chosen, and said in logcat (KolahalNight) and the report.
 * - The same seed gives the same actions, on the same emulator with the app's data cleared before. What they hit also depends
 *   on how fast the screen follows, so a crash may take a few runs to come back.
 * - It stays in Kolahal: the internet is cut, other apps' windows aren't opened from it, and an app that opens all the same
 *   is left at once. The top edge and the bottom edge, where Android's own gestures begin, are never touched.
 * - It may change anything inside the app. Settings, the log, todos, notes, reminders, aliases, and the plugins, feeds and
 *   widgets it added are put back. One of the app's own switches may still reach further, such as the wallpaper in the theme's color.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class RandomWalkTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val phone = PhoneKept()
    @get:Rule(order = -7) val offline = Offline()
    @get:Rule(order = -6) val windows = NoOtherApps()
    @get:Rule(order = -5) val log = LogKept()
    @get:Rule(order = -4) val data = DataKept()
    @get:Rule(order = -2) val shaders = InstalledShaders()
    @get:Rule(order = -1) val configReset = ConfigReset()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation: UiAutomation = instrumentation.uiAutomation
    private val context: Context = instrumentation.targetContext
    private val config = Config.get(context)
    private val keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
    private val last = ArrayDeque<String>()
    private val seed = argument("seed")?.toLongOrNull() ?: (System.currentTimeMillis() % 1_000_000)
    private val random = Random(seed)

    @Test
    fun walk() {
        val minutes = argument("minutes")?.toDoubleOrNull() ?: 3.0
        val findings = Findings("random-walk")
        Log.i("KolahalNight", "random walk: seed $seed, $minutes minutes")
        setUp()
        var bad = 0
        var actions = 0
        try {
            front()
            val end = SystemClock.elapsedRealtime() + (minutes * 60_000).toLong()
            while (SystemClock.elapsedRealtime() < end && bad < MOST) {
                if (!inKolahal()) {
                    note("(another app was in front: back to Kolahal)")
                    front()
                    continue
                }
                act()
                actions++
                val silent = answers()
                if (silent == null && !net.any()) continue
                bad++
                val done = "seed $seed, after $actions actions; the last ${last.size}:\n      ${last.joinToString("\n      ")}"
                if (silent != null) findings.add(done, silent)
                net.into(findings, done)
                last.clear()
                closeAll()
                front()
            }
        } finally {
            automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            closeAll()
        }
        net.into(findings, "seed $seed, at the end")
        Log.i("KolahalNight", "random walk: $actions actions, $bad crashes")
        findings.assertNone()
    }

    /** Something on every page of home. Always the same, so a seed can be repeated. */
    private fun setUp() {
        notFirstStart(context)
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.SELECTOR_RAIL, "on")
        repeat(5) { TodoStore.get(context).add("Todo $it") }
        repeat(5) { NoteStore.get(context).add("Note $it") }
        val shared = SharedPlugins()
        val scripts = ScriptRepository.get(context)
        for (name in listOf("counter", "habits", "countdown", "world-clocks", "moon")) {
            if (scripts.byName(name) != null) continue
            val p = shared.named(name)
            val s = scripts.create(name, p.lang, shared.code(p))
            instrumentation.runOnMainSync { WidgetHost.get(context).placeScript(s, WidgetSize.S2X2) }
        }
    }

    // ---- the actions ----

    private fun act() {
        val screen = bounds()
        when (random.nextInt(100)) {
            in 0..24 -> tap(point(screen), "tap")
            // The middle of something that takes taps: a random place hits empty space too often.
            in 25..49 -> tap(target() ?: point(screen), "tap on")
            in 50..56 -> tap(target() ?: point(screen), "long press", LONG_MS)
            in 57..61 -> tap(point(screen), "long press", LONG_MS)
            in 62..78 -> swipe(point(screen), point(screen))
            in 79..88 -> type(WORDS[random.nextInt(WORDS.size)])
            in 89..95 -> {
                note("Back")
                key(KeyEvent.KEYCODE_BACK)
            }
            in 96..97 -> {
                val turn = random.nextInt(3)
                note("turn the phone to ${turn * 90} degrees")
                automation.setRotation(listOf(UiAutomation.ROTATION_FREEZE_0, UiAutomation.ROTATION_FREEZE_90, UiAutomation.ROTATION_FREEZE_180)[turn])
                SystemClock.sleep(400)
            }
            else -> {
                val size = listOf("0.85", "1.0", "1.3", "2.0")[random.nextInt(4)]
                note("font size $size")
                shell("settings put system font_scale $size")
                SystemClock.sleep(400)
            }
        }
        // Mostly at a person's pace, now and then as fast as it goes.
        if (random.nextInt(4) != 0) SystemClock.sleep(random.nextLong(30, 250))
    }

    private fun note(action: String) {
        Log.d("KolahalNight", action)
        last.addLast(action)
        if (last.size > 30) last.removeFirst()
    }

    /** The screen without the edges where Android's own gestures begin. */
    private fun bounds(): Rect {
        val metrics = context.resources.displayMetrics
        val window = context.getSystemService(android.view.WindowManager::class.java).let {
            if (android.os.Build.VERSION.SDK_INT >= 30) it.maximumWindowMetrics.bounds else Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }
        val edge = (32 * metrics.density).toInt()
        return Rect(window.left + edge / 2, window.top + edge, window.right - edge / 2, window.bottom - edge)
    }

    private fun point(r: Rect) = random.nextInt(r.left, r.right) to random.nextInt(r.top, r.bottom)

    /** The middle of a random thing on the screen that takes taps, or null. */
    private fun target(): Pair<Int, Int>? {
        val found = ArrayList<Pair<Int, Int>>()
        val screen = bounds()
        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 60 || found.size > 300) return
            if (node.isClickable && node.isVisibleToUser) {
                val at = Rect().also(node::getBoundsInScreen)
                if (screen.contains(at.centerX(), at.centerY())) found += at.centerX() to at.centerY()
            }
            for (i in 0 until node.childCount) visit(node.getChild(i), depth + 1)
        }
        runCatching { visit(automation.rootInActiveWindow, 0) }
        // The number is drawn either way, so the actions after it are the same ones.
        val pick = random.nextInt(1_000_000)
        return if (found.isEmpty()) null else found[pick % found.size]
    }

    private fun touch(action: Int, at: Pair<Float, Float>, down: Long) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.first, at.second, 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        automation.injectInputEvent(e, true)
        e.recycle()
    }

    private fun tap(at: Pair<Int, Int>, what: String, holdMs: Long = 40) {
        note("$what ${at.first}, ${at.second}")
        val place = at.first.toFloat() to at.second.toFloat()
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, place, down)
        SystemClock.sleep(holdMs)
        touch(MotionEvent.ACTION_UP, place, down)
    }

    private fun swipe(from: Pair<Int, Int>, to: Pair<Int, Int>) {
        val steps = random.nextInt(4, 25)
        note("swipe ${from.first}, ${from.second} to ${to.first}, ${to.second} in $steps steps")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, from.first.toFloat() to from.second.toFloat(), down)
        for (i in 1..steps) {
            val part = i / steps.toFloat()
            touch(MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * part to from.second + (to.second - from.second) * part, down)
            SystemClock.sleep(8)
        }
        touch(MotionEvent.ACTION_UP, to.first.toFloat() to to.second.toFloat(), down)
    }

    private fun type(text: String) {
        note("type '${text.replace("\n", "⏎")}'")
        for (e in keys.getEvents(text.toCharArray()).orEmpty()) {
            // The map's events are from the start of the phone: too old ones are dropped.
            automation.injectInputEvent(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0), true)
        }
    }

    private fun key(code: Int) {
        val now = SystemClock.uptimeMillis()
        automation.injectInputEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0), true)
        automation.injectInputEvent(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0), true)
    }

    // ---- Kolahal in front, and well ----

    private fun inKolahal(): Boolean = eventually(1_500) { automation.rootInActiveWindow?.packageName?.toString() == context.packageName }

    private fun front() {
        repeat(5) {
            // A question of Android's (a permission) goes with Back.
            if (automation.rootInActiveWindow?.packageName?.toString() != context.packageName) key(KeyEvent.KEYCODE_BACK)
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val there = eventually(10_000) { resumedNow(Activity::class.java) != null && automation.rootInActiveWindow?.packageName?.toString() == context.packageName }
            if (there) return
        }
    }

    private fun closeAll() {
        closeTasksOf(PagesActivity::class.java)
        closeTasksOf(PluginPageActivity::class.java)
        closeTasksOf(MainActivity::class.java)
        SystemClock.sleep(500)
    }

    /** Null when the main thread answers within 5 seconds; else what it was doing. Waits a while longer for it then. */
    private fun answers(): String? {
        val answered = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { answered.countDown() }
        if (answered.await(5, TimeUnit.SECONDS)) return null
        val at = Looper.getMainLooper().thread.stackTrace.take(12).joinToString("\n") { "    at $it" }
        val later = answered.await(30, TimeUnit.SECONDS)
        // Nothing more can be done in this process: the report must get out.
        if (!later) throw AssertionError("seed $seed: the main thread hangs for over 35 seconds\n$at\nThe last actions:\n${last.joinToString("\n")}")
        return "the main thread didn't answer for 5 seconds\n$at"
    }

    private companion object {
        /** After this many crashes the walk ends. */
        const val MOST = 10
        const val LONG_MS = 700L

        /** Typed into whatever has the keyboard. Only commands that stay in the app. */
        val WORDS = listOf(
            "a", "se", "zz", " ", "\n", "help\n", "todo milk\n", "todo\n", "note hello\n", "notes\n", "settings\n", "widgets\n", "shaders\n",
            "plugins\n", "gui config\n", "gui notes\n", "gui todo\n", "config ls\n", "clear\n", "fetch\n", "= 2 + 2\n", "shader pond\n",
            "shader off\n", "theme nord\n", "echo zz | grep z\n", "cal\n", "apps\n", "font\n", "0123456789", "'\"|;&&",
        )
    }
}
