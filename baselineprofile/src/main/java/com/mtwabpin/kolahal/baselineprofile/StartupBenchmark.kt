// LAST_UPDATED: [2026-12-09 Wed 16:00]
// REVIEWED: no
package com.mtwabpin.kolahal.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times home's start: cold, with and without the baseline profile (what the profile buys), and warm.
 * No hot start: an app brought back to the front while its activity lives is a home press for a
 * launcher, and Android reports no launch for it. The last test times the frames of the first scroll
 * of the log and a swipe to the widgets page and back. Each iteration leaves a Perfetto trace in the
 * test's output folder.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val target = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "com.mtwabpin.kolahal"

    @Test
    fun coldNoProfile() = startup(StartupMode.COLD, CompilationMode.None())

    @Test
    fun coldProfile() = startup(StartupMode.COLD, CompilationMode.Partial(BaselineProfileMode.Require))

    @Test
    fun warm() = startup(StartupMode.WARM, CompilationMode.Partial(BaselineProfileMode.Require))

    /**
     * The first start of a new install shows the tour, so it starts once and stops again; the timed
     * starts come after it. Then `help`, for enough lines in the log to scroll.
     */
    private fun MacrobenchmarkScope.pastFirstRun() {
        startActivityAndWait()
        device.waitForIdle()
        killProcess()
        startActivityAndWait()
        device.waitForIdle()
        device.executeShellCommand("input text help")
        device.wait(Until.hasObject(By.text("help")), 2_000)
        device.executeShellCommand("input keyevent ENTER")
        device.waitForIdle()
        killProcess()
    }

    private fun startup(mode: StartupMode, compilation: CompilationMode) {
        var first = true
        rule.measureRepeated(
            packageName = target,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilation,
            startupMode = mode,
            iterations = ITERATIONS,
            setupBlock = {
                if (first) {
                    pastFirstRun()
                    first = false
                    // A warm start needs an activity that was there before.
                    if (mode == StartupMode.WARM) startActivityAndWait()
                }
                pressHome()
            },
        ) {
            startActivityAndWait()
        }
    }

    /**
     * After a cold start: the log scrolled back and forth, then the widgets page and back to the log.
     * The keyboard is up, so the gestures stay in the top half. A drag down where the log can't
     * scroll further opens the notifications, so the log has `help` in it ([pastFirstRun]).
     */
    @Test
    fun firstScrollAndWidgetsPage() {
        var first = true
        rule.measureRepeated(
            packageName = target,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            // Not StartupMode.COLD: that stops the app after setupBlock, and the gestures would go to
            // the other launcher. setupBlock makes the cold start itself.
            startupMode = null,
            iterations = ITERATIONS,
            setupBlock = {
                if (first) {
                    pastFirstRun()
                    first = false
                }
                killProcess()
                pressHome()
                startActivityAndWait()
                device.waitForIdle()
            },
        ) {
            val w = device.displayWidth
            val h = device.displayHeight
            device.swipe(w / 2, h / 5, w / 2, h / 2, 20)
            device.swipe(w / 2, h / 2, w / 2, h / 5, 20)
            device.waitForIdle()
            // The widgets page is left of the log in the default order (home.pages empty).
            device.swipe(w / 5, h / 3, w * 9 / 10, h / 3, 20)
            device.waitForIdle()
            device.swipe(w * 9 / 10, h / 3, w / 5, h / 3, 20)
            device.waitForIdle()
        }
    }

    private companion object {
        const val ITERATIONS = 10
    }
}
