// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import java.time.LocalDateTime

/** What one frame of a shader is drawn with. Reused from frame to frame. */
class ShaderFrame {
    var width = 1f
    var height = 1f

    /** The grid's columns and where they start, in px, when they are known; otherwise what fits, in the middle. */
    var cols = 0
    var left = 0

    /**
     * The columns and rows of the screen that a picture is a copy of, larger or smaller: they stay the same at every size,
     * in the middle. 0 on a surface that is no copy: what fits.
     */
    var copyCols = 0
    var copyRows = 0

    /** The shader's own clock. */
    var seconds = 0f

    /** The last touch, in px; below 0 when there was none. */
    var touchX = -1f
    var touchY = -1f
    var touchAge = NEVER
    var pressed = false

    var battery = 1f
    var charging = 0f
    var tiltX = 0f
    var tiltY = 0f

    /** How far a finger turned it ([ShaderTurn]), in radians: 0 everywhere but in a scene over the whole screen. */
    var turnX = 0f
    var turnY = 0f

    /** The radius of the screen's rounded corners, in px; 0 when they are square or the surface isn't the whole screen. */
    var corner = 0f

    /**
     * The camera's cutout at the top of the screen, in px: left, top, right, bottom. All 0 when there is none or
     * the surface isn't the whole screen.
     */
    val cutout = FloatArray(4)

    /** The `date` it is drawn at ([ShaderDate.of]); null for now, as on home and as the live wallpaper. A picture sets its hour. */
    var date: FloatArray? = null

    /** The arrangement of a scene that declares `seed` ([ShaderMeta.SEED]): 0 but in a picture's composer. */
    var seed = 0f

    /**
     * The touch as before the first one: no place (-1, -1), an age of [NEVER] and no finger down. A shader gets it
     * until it is touched, wherever no touch reaches it (a preview, a one-off that plays, a picture), and always while
     * `screen.shader-touch` is off.
     */
    fun untouched() {
        touchX = -1f
        touchY = -1f
        touchAge = NEVER
        pressed = false
    }

    /**
     * The last touch, at [x], [y] px, when the shader's clock was at [atSeconds]. Its age counts up from it in a
     * shader that moves ([animated]); a still one is drawn at the touch and then not again, so it gets 0. Set
     * [seconds] first. Whether a finger is down is apart ([pressed]).
     */
    fun touched(x: Float, y: Float, atSeconds: Float, animated: Boolean) {
        touchX = x
        touchY = y
        touchAge = if (animated) (seconds - atSeconds).coerceAtLeast(0f) else 0f
    }

    companion object {
        /** `touchAge` before any touch: longer than any ring or fade. */
        const val NEVER = 1000f
    }
}

/**
 * Sets the uniforms of a compiled shader: those it declares, with the types Kolahal knows ([ShaderMeta.KNOWN]).
 * Home and the live wallpaper draw shaders with it. [colors]: the theme's, by role ([ShaderMeta.COLORS]).
 * A shader that takes a photo ([ShaderMeta.image]) always has one bound: the one given ([photo]), else a clear one
 * with a size of 0, 0, so it draws wherever it is drawn, with or without one.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class ShaderUniforms(
    private val meta: ShaderMeta,
    private val runtime: RuntimeShader,
    private val cellW: Float,
    private val cellH: Float,
    private val colors: Map<String, Int>,
    private val dark: Boolean,
    /** How long a one-off shader runs, in seconds. Where it isn't played it starts again after a second. */
    private val once: Float? = meta.once,
    /** It is the live wallpaper, with no text over it. */
    private val wallpaper: Boolean = false,
    /** The lists of numbers a plugin gives it, by name ([ShaderMeta.data]). What isn't given is 0. */
    data: Map<String, List<Float>> = emptyMap(),
) {
    /** Every list the header names, at its own length, so that one compiled shader never keeps another's numbers. */
    private val lists = meta.data.map { it.name to it.fill(data[it.name]) }
    private val declared = meta.uniforms.associateBy { it.name }

    // What a shader doesn't declare isn't read, so what can't change it doesn't draw it again.
    val usesTouch = "touch" in declared || "touchAge" in declared
    val usesClock = meta.animated && ("time" in declared || "touchAge" in declared || ShaderMeta.PROGRESS in declared)
    val usesDate = declared[ShaderDate.NAME]?.floats == ShaderDate.FLOATS
    val usesTilt = declared[ShaderTilt.NAME]?.floats == ShaderTilt.FLOATS
    val usesPressed = ShaderMeta.PRESSED in declared
    val usesBattery = ShaderMeta.BATTERY in declared
    val usesCharging = ShaderMeta.CHARGING in declared

    /** The corner doesn't change while a window lives: a rotation brings another size, which draws it again anyway. */
    val usesCorner = ShaderMeta.CORNER in declared

    /** The cutout changes only with the window's size (a rotation), which draws it again anyway. */
    val usesCutout = ShaderMeta.CUTOUT in declared

    /** It takes a photo ([ShaderMeta.image]) and declares its uniform: [photo] gives it one. */
    val usesPhoto: Boolean = bind(meta, null) != null

    /** The photo given last ([photo]), and the child shader that draws it: a clear one while there is none. */
    private var photo: Bitmap? = null
    private var child: Shader = clear()

    init {
        // Bound from the start: a shader whose child isn't bound can't be drawn. One that Android refuses throws at [set].
        runCatching { bindPhoto() }
    }

    /**
     * Gives the shader its photo, [bitmap], or none (null): then it gets a clear child and a size of 0, 0, and draws as
     * it does without one. The same again changes nothing. Set before [set], which binds it.
     */
    fun photo(bitmap: Bitmap?) {
        if (bitmap === photo) return
        photo = bitmap
        child = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } ?: clear()
        bindPhoto()
    }

    /**
     * Binds the photo's uniforms ([bind]). Also at each [set]: a compiled shader can be drawn by several surfaces, and
     * another's photo, or none, may have been bound to it since.
     */
    private fun bindPhoto() {
        val b = bind(meta, photo?.let { it.width to it.height }) ?: return
        runtime.setInputShader(b.uniform, child)
        b.size?.let { runtime.setFloatUniform(it, b.width, b.height) }
    }

    /** Sets them all for [f]; [param] is the value of the header's parameter at a place. Throws when Android refuses one. */
    fun set(f: ShaderFrame, param: (Int) -> Float) {
        bindPhoto()
        float1("time", f.seconds)
        if (once != null) float1(ShaderMeta.PROGRESS, ((f.seconds % (once + 1f)) / once).coerceAtMost(1f))
        float2("resolution", f.width, f.height)
        float2("cell", cellW, cellH)
        val columns = if (f.cols > 0) f.cols else if (f.copyCols > 0) f.copyCols else (f.width / cellW).toInt()
        val rows = if (f.copyRows > 0) f.copyRows else (f.height / cellH).toInt()
        float2("grid", columns.toFloat(), rows.toFloat())
        float2("origin", if (f.cols > 0) f.left.toFloat() else (f.width - columns * cellW) / 2f, 0f)
        float1("dark", if (dark) 1f else 0f)
        float1(ShaderMeta.WALLPAPER, if (wallpaper) 1f else 0f)
        float2("touch", f.touchX, f.touchY)
        float1("touchAge", f.touchAge)
        float1(ShaderMeta.PRESSED, if (f.pressed) 1f else 0f)
        float1(ShaderMeta.BATTERY, f.battery)
        float1(ShaderMeta.CHARGING, f.charging)
        float1(ShaderMeta.CORNER, f.corner)
        float4(ShaderMeta.CUTOUT, f.cutout)
        float2(ShaderTilt.NAME, f.tiltX, f.tiltY)
        float2(ShaderTurn.NAME, f.turnX, f.turnY)
        float1(ShaderMeta.SEED, f.seed)
        if (usesDate) {
            val now = f.date ?: ShaderDate.of(LocalDateTime.now())
            runtime.setFloatUniform(ShaderDate.NAME, now[0], now[1], now[2], now[3])
        }
        meta.params.forEachIndexed { i, p -> float1(p.name, param(i)) }
        for ((name, values) in lists) runtime.setFloatUniform(name, values)
        for (name in ShaderMeta.COLORS) colors[name]?.let { color(name, it) }
    }

    private fun float1(name: String, value: Float) {
        if (declared[name]?.floats == 1) runtime.setFloatUniform(name, value)
    }

    private fun float2(name: String, x: Float, y: Float) {
        if (declared[name]?.floats == 2) runtime.setFloatUniform(name, x, y)
    }

    private fun float4(name: String, v: FloatArray) {
        val d = declared[name] ?: return
        if (d.floats == 4 && !d.color) runtime.setFloatUniform(name, v[0], v[1], v[2], v[3])
    }

    private fun color(name: String, argb: Int) {
        val d = declared[name] ?: return
        if (d.color) runtime.setColorUniform(name, argb)
        else if (d.floats == 4) runtime.setFloatUniform(
            name,
            ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, (argb ushr 24) / 255f,
        )
    }

    /**
     * How a shader's photo is bound: the child shader's [uniform], its size's uniform ([size], null when the shader
     * doesn't declare it as a float2) and the size, in px: 0, 0 with no photo.
     */
    data class Bind(val uniform: String, val size: String?, val width: Float, val height: Float)

    companion object {
        /**
         * How [meta]'s photo is bound with one of [photo] px (width, height), or none (null): null when it takes no
         * photo, or doesn't declare `uniform shader <name>;`. Pure: [ShaderUniforms] binds what it says.
         */
        fun bind(meta: ShaderMeta, photo: Pair<Int, Int>?): Bind? {
            val image = meta.image ?: return null
            val declared = meta.uniforms.firstOrNull { it.name == image.name } ?: return null
            if (declared.type != "shader" || declared.array) return null
            val size = image.size.takeIf { name -> meta.uniforms.any { it.name == name && it.floats == 2 } }
            val (w, h) = photo ?: (0 to 0)
            return Bind(image.name, size, w.toFloat(), h.toFloat())
        }

        /** The child of a shader with no photo, or no picture now: clear everywhere. */
        fun clear(): Shader = LinearGradient(0f, 0f, 0f, 1f, Color.TRANSPARENT, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }
}
