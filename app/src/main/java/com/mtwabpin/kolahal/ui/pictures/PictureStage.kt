// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntRect
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.widgets.SCENE_TAG
import com.mtwabpin.kolahal.ui.widgets.STAT_SCENE_TAG
import com.mtwabpin.kolahal.ui.widgets.WEB_AGAIN_TAG
import com.mtwabpin.kolahal.ui.widgets.WEB_TAG
import com.mtwabpin.kolahal.ui.widgets.WebArea
import com.mtwabpin.kolahal.ui.widgets.pageCardTag
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * A screen that nobody sees, for the pictures of plugins: a display of the app's own, [PicturePlan.WIDTH_DP] x [PicturePlan.HEIGHT_DP] dp at
 * [PicturePlan.DENSITY], with one window, which draws one shot after another ([draw]). What the display shows arrives as images, a
 * web card's page as well, which another process draws.
 *
 * The window never has the focus and isn't resumed, so scenes and waves keep to their still moment. All of it on the main thread. [close] it after use.
 */
internal class PictureStage(context: Context) : AutoCloseable {
    private class Shown(val plan: PicturePlan, val shot: PicturePlan.Shot)

    private val width = PicturePlan.WIDTH_DP * PicturePlan.DENSITY
    private val height = PicturePlan.HEIGHT_DP * PicturePlan.DENSITY
    private val main = Handler(Looper.getMainLooper())
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)

    /** The newest picture of the display, when it came, and how many there were. */
    private var last: Image? = null
    private var lastAt = 0L
    private var frames = 0

    private var shown by mutableStateOf<Shown?>(null)
    private var place: IntRect? = null
    private val owner = StageOwner()
    private val hidden = checkNotNull(
        context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "plugin-pictures", width, height, PicturePlan.DENSITY * 160, reader.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
    ) { "Android gave no screen to draw on" }
    private lateinit var view: ComposeView
    private val window: StageWindow

    init {
        reader.setOnImageAvailableListener({ from ->
            runCatching { from.acquireLatestImage() }.getOrNull()?.let { image ->
                last?.close()
                last = image
                lastAt = SystemClock.uptimeMillis()
                frames++
            }
        }, main)
        try {
            window = StageWindow(context)
            window.show()
        } catch (e: Exception) {
            release()
            throw IllegalStateException("Android gave no window to draw in", e)
        }
        owner.start()
    }

    private inner class StageWindow(context: Context) : Presentation(context, hidden.display, android.R.style.Theme_Material_NoActionBar) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val screen = this.context.createConfigurationContext(pictureConfiguration(this.context.resources.configuration))
            view = ComposeView(screen).apply {
                setContent {
                    shown?.let { now -> key(now) { DrawnShot(now.plan, now.shot, screen) { place = it } } }
                }
            }
            val w = checkNotNull(window)
            // An app's own display takes this kind of window alone, and it needs no activity.
            w.setType(WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION)
            w.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    // A scene's shader is drawn by the GPU alone, and a dialog's window doesn't ask for it by itself.
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )
            w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            w.decorView.let { decor ->
                decor.setViewTreeLifecycleOwner(owner)
                decor.setViewTreeViewModelStoreOwner(owner)
                decor.setViewTreeSavedStateRegistryOwner(owner)
                decor.setViewTreeOnBackPressedDispatcherOwner(owner)
            }
            setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    /** Draws [shot] of [plan], waits until all of it is there, and returns its picture. Throws with a sentence when it can't be drawn. */
    suspend fun draw(plan: PicturePlan, shot: PicturePlan.Shot): Bitmap {
        val before = frames
        place = null
        shown = Shown(plan, shot)
        val wrong = ready(shot)
        check(wrong == null) { wrong.orEmpty() }
        settle(before)
        val image = checkNotNull(last?.takeIf { frames > before }) { "nothing was drawn" }
        val at = checkNotNull(place) { "nothing was drawn" }
        return bitmap(image, IntRect(0, 0, width, height).intersect(at))
    }

    /** Waits until everything of [shot] is drawn. What isn't after the limit, in words, or null. */
    private suspend fun ready(shot: PicturePlan.Shot): String? {
        val began = SystemClock.uptimeMillis()
        while (true) {
            val nodes = nodes()
            fun count(tag: String) = nodes.count { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
            val awaited = Awaited.of(shot) { card -> count(pageCardTag(card)) > 0 }
            val waited = SystemClock.uptimeMillis() - began
            // The page inside says how tall it is once it is laid out.
            val start = WebArea.START_DP * PicturePlan.DENSITY
            val web = nodes.count { it.config.getOrNull(SemanticsProperties.TestTag) == WEB_TAG && abs(it.size.height - start) > 2 }
            if (count(WEB_AGAIN_TAG) > 0) return "its web page stopped"
            val missing = when {
                place == null -> "it wasn't laid out in time"
                count(SCENE_TAG) < awaited.scenes -> "its shader wasn't drawn in time"
                count(PICTURE_TAG) < awaited.pictures -> "its picture from the web wasn't there in time"
                web < awaited.web -> if (count(WEB_TAG) < awaited.web) "its web page wasn't there in time" else null
                count(STAT_SCENE_TAG) < awaited.grounds && waited < GROUND_MS -> null
                else -> return null
            }
            // A web page that never said a height of its own may be as tall as it was made.
            if (waited > (if (awaited.web > 0) WEB_MS else READY_MS)) return missing
            delay(50)
        }
    }

    /** Waits a moment for charts to grow and cards to fade in, then until the display stands still, or for [SETTLE_MOST_MS]. */
    private suspend fun settle(before: Int) {
        val began = SystemClock.uptimeMillis()
        delay(SETTLE_MS)
        while (SystemClock.uptimeMillis() - began < SETTLE_MOST_MS) {
            if (frames > before && SystemClock.uptimeMillis() - lastAt > STILL_MS) return
            delay(50)
        }
    }

    private fun nodes(): List<SemanticsNode> =
        (view.takeIf { it.childCount > 0 }?.getChildAt(0) as? RootForTest)?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = false).orEmpty()

    /** The part [at] of [image]. A row of an image can be longer than the picture is wide. */
    private fun bitmap(image: Image, at: IntRect): Bitmap {
        val plane = image.planes[0]
        val whole = createBitmap(plane.rowStride / plane.pixelStride, height)
        whole.copyPixelsFromBuffer(plane.buffer.apply { rewind() })
        val part = Bitmap.createBitmap(whole, at.left, at.top, at.width, at.height)
        if (part !== whole) whole.recycle()
        return part
    }

    override fun close() {
        shown = null
        owner.end()
        runCatching { window.dismiss() }
        release()
    }

    private fun release() {
        hidden.release()
        reader.setOnImageAvailableListener(null, null)
        last?.close()
        last = null
        reader.close()
    }

    /** What a window of an activity has from it, for one without: started, and never resumed. */
    private class StageOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher = OnBackPressedDispatcher(null)

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun start() {
            registry.currentState = Lifecycle.State.STARTED
        }

        fun end() {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }

    private companion object {
        /** The tag of a picture card's picture once it is there. */
        const val PICTURE_TAG = "widget-picture"

        /** The longest a scene or a picture from the web is waited for, and a web card's page. */
        const val READY_MS = 10_000L
        const val WEB_MS = 15_000L

        /** How long the scene behind a stat is waited for. */
        const val GROUND_MS = 3_000L

        const val SETTLE_MS = 600L
        const val SETTLE_MOST_MS = 4_000L
        const val STILL_MS = 400L
    }
}
