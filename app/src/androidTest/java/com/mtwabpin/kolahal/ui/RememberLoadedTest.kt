// LAST_UPDATED: [2026-12-22 Tue 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A place that loads what it draws ([rememberLoaded]), as an app's icon, a photo or an icon font does. */
@RunWith(AndroidJUnit4::class)
class RememberLoadedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var app by mutableStateOf("maps")
    private var generation by mutableIntStateOf(0)

    /** Held shut, a load waits. */
    @Volatile
    private var gate = CountDownLatch(0)

    @After
    fun tearDown() = gate.countDown()

    private fun show(cached: () -> String? = { null }) = compose.setContent {
        val shown = rememberLoaded(app, again = generation, cached = cached) {
            gate.await(20, TimeUnit.SECONDS)
            "$app $generation"
        }
        Text(shown ?: "empty")
    }

    @Test
    fun anotherAppNeverShowsTheLastOnesIcon() {
        show()
        compose.waitForText("maps 0")
        gate = CountDownLatch(1)
        app = "clock"
        compose.waitForIdle()
        compose.onNodeWithText("empty").assertExists()
        gate.countDown()
        compose.waitForText("clock 0")
    }

    @Test
    fun aCachedOneShowsAtOnce() {
        show(cached = { if (app == "clock") "kept clock" else null })
        compose.waitForText("maps 0")
        gate = CountDownLatch(1)
        app = "clock"
        compose.waitForIdle()
        compose.onNodeWithText("kept clock").assertExists()
    }

    @Test
    fun theSameOneStaysWhileItIsReadAgain() {
        show()
        compose.waitForText("maps 0")
        gate = CountDownLatch(1)
        generation = 1
        compose.waitForIdle()
        compose.onNodeWithText("maps 0").assertExists()
        gate.countDown()
        compose.waitForText("maps 1")
    }
}
