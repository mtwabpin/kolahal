// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.ui.tty.GridMetrics
import java.util.concurrent.ConcurrentHashMap

/**
 * The shaders of the page turns that need one ([PageTurn.shaded]). Each of the two pages has its own copy of the effect
 * on its layer, so both stay live and neither is copied. One page's shader draws exactly what the other's leaves out:
 * home's pages are see-through, and nothing may show twice.
 */
internal object TurnShaders {
    /** What all four share. Lengths are in dp from the page's top left, or its top right in a right-to-left layout. */
    private const val HEAD = """
uniform shader content;
uniform float2 size;      // The page, in px
uniform float unit;       // One dp, in px
uniform float p;          // How far the turn is, 0 to 1
uniform float coming;     // 1 for the page that comes, 0 for the one that leaves
uniform float forward;    // 1 for a turn to the page after
uniform float mirror;     // 1 in a right-to-left layout
uniform float dark;       // 1 in a dark theme
uniform float2 touch;     // Where the finger went down, in px
layout(color) uniform half4 ground;
layout(color) uniform half4 paper;
layout(color) uniform half4 ink;
layout(color) uniform half4 glow;

float2 across(float2 px) { return mirror > 0.5 ? float2(size.x - px.x, px.y) : px; }
half4 page(float2 v) { return content.eval(across(v * unit)); }
half4 over(half4 top, half4 under) { return top + under * (1.0 - top.a); }
half4 darker(half4 c, float shade) { return over(half4(0.0, 0.0, 0.0, half(shade)), c); }
float hash(float2 v) {
    float3 k = fract(v.xyx * 0.1031);
    k += dot(k, k.yzx + 33.33);
    return fract((k.x + k.y) * k.z);
}
"""

    /**
     * The page at the left is paper that rolls up from its far side; its back is blank. The page under it shows where no
     * paper is, in the shadow of the roll.
     */
    private const val CURL = """
const float PI = 3.14159265;
float edge(float2 v, float2 whole) {
    float2 d = abs(v - whole * 0.5) - whole * 0.5;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}
half4 main(float2 at) {
    float2 v = across(at) / unit, whole = size / unit, middle = whole * 0.5;
    float one = 1.0 / unit;
    float lean = 0.26 * smoothstep(0.0, 0.18, min(p, 1.0 - p)) * (touch.y < size.y * 0.385 ? -1.0 : 1.0);
    float r = 6.0 + 40.0 * smoothstep(0.0, 0.3, p);
    float2 n = float2(cos(lean), sin(lean));
    float far = middle.x * n.x + middle.y * abs(n.y);
    // The line the paper leaves the ground at, and how far this place is past it
    float fold = mix(far, -far - r - 14.0, p);
    float s = dot(v - middle, n), d = s - fold;
    // The shadows come in and go away with the turn, so nothing jumps at its ends
    float shadow = smoothstep(0.0, 0.05, p) * (1.0 - smoothstep(0.9, 1.0, p));

    float th = asin(clamp(d / r, 0.0, 1.0));
    float rim = clamp((r - d) / one, 0.0, 1.0);
    float2 front = d > 0.0 ? v + n * (fold + r * th - s) : v;
    float shows = d > 0.0 ? clamp(0.5 - edge(front, whole) / one, 0.0, 1.0) * rim : 1.0;
    float2 back = v + n * ((d > 0.0 ? fold + r * (PI - th) : fold + PI * r - d) - s);
    float e = edge(back, whole);
    float up = clamp(0.5 - e / one, 0.0, 1.0) * rim;

    if (coming > 0.5) {
        float free = (1.0 - shows) * (1.0 - up);
        if (free <= 0.0) return half4(0.0);
        float under = mix(0.38, 0.68, dark) * exp(-max(d - r * 0.7, 0.0) / (8.0 + r * 0.75)) * shadow;
        return darker(page(v), under) * half(free);
    }
    if (d > r) return half4(0.0);
    half4 c = half4(0.0);
    if (up < 1.0 && shows > 0.0) {
        c = page(front);
        float bend = d > 0.0 ? 0.45 * d * d / (r * r) : 0.0;
        c.rgb *= half(1.0 - bend);
        c = darker(c, mix(0.30, 0.55, dark) * exp(-max(e, 0.0) / (5.0 + r * 0.35)) * shadow) * half(shows);
    }
    if (up > 0.0) {
        float light = d > 0.0 ? mix(0.56, 1.0, pow(max(cos(th), 0.0), 0.8)) + 0.16 * exp(-pow((th - 0.75) / 0.28, 2.0))
            : 1.0 - 0.10 * (1.0 - exp(d / 50.0));
        half4 print = page(back);
        // The blank back, with a trace of what is on the other side, and a bright rim
        half3 sheet = mix(paper.rgb, ink.rgb, half(0.13 * dark));
        sheet = mix(sheet, print.rgb + sheet * (1.0 - print.a), 0.09) * half(light) + half(0.05 * (1.0 - smoothstep(0.5, 2.5, -e)));
        c = over(half4(clamp(sheet, 0.0, 1.0), 1.0) * half(up), c);
    }
    return c;
}
"""

    /** The page goes grain by grain, in patches, first where the other comes from. */
    private const val DISSOLVE = """
float noise(float2 v) {
    float2 i = floor(v), f = fract(v);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
half4 main(float2 at) {
    float2 v = across(at) / unit;
    float along = v.x * unit / size.x;
    if (forward > 0.5) along = 1.0 - along;
    // More patch than grain: text stays readable up to the moment it goes
    float when = 0.14 * hash(floor(v / 3.0)) + 0.52 * noise(v / 38.0) + 0.34 * along;
    float past = p * 1.16 - 0.08 - when;
    float gone = smoothstep(-0.02, 0.02, past);
    if (coming > 0.5) return gone <= 0.0 ? half4(0.0) : page(v) * half(gone);
    if (gone >= 1.0) return half4(0.0);
    half4 c = page(v);
    // What is drawn lights up just before it goes; the empty ground hardly does
    float drawn = clamp(length(float3(c.rgb - ground.rgb * c.a)) * 2.2, 0.0, 1.0);
    float light = smoothstep(-0.09, 0.0, past) * (0.08 + 0.72 * drawn) * smoothstep(0.0, 0.06, min(p, 1.0 - p));
    c.rgb = mix(c.rgb, glow.rgb * c.a, half(light));
    return c * half(1.0 - gone);
}
"""

    /** A ring of water spreads from the finger. The other page is inside it, and both bend at the ring. */
    private const val RIPPLE = """
half4 main(float2 at) {
    float2 v = across(at) / unit, whole = size / unit, from = across(touch) / unit;
    float one = 1.0 / unit;
    float2 q = v - from;
    float radius = (length(max(from, whole - from)) + 30.0) * p;
    float l = length(q), d = l - radius;
    float inside = clamp(0.5 - d / one, 0.0, 1.0), mine = coming > 0.5 ? inside : 1.0 - inside;
    if (mine <= 0.0) return half4(0.0);
    float much = smoothstep(0.0, 0.06, p) * (1.0 - smoothstep(0.8, 1.0, p));
    float2 n = q / max(l, 1.0);
    float wave = d < 0.0 ? sin(d / 11.0) * exp(d / 48.0) : -0.9 * exp(-d / 9.0) * smoothstep(0.0, 3.0, d);
    float slope = d < 0.0 ? cos(d / 11.0) * exp(d / 48.0) : -exp(-d / 10.0);
    half4 c = page(clamp(v + n * wave * 13.0 * much, float2(0.5 * one), whole - 0.5 * one));
    // Light from the upper left on the slopes, never brighter than what is drawn there
    float light = slope * dot(n, float2(-0.507, -0.862)) * mix(0.10, 0.16, dark) * much;
    c.rgb = clamp(c.rgb + half(light) * c.a, half3(0.0), half3(c.a));
    float ring = mix(0.10, 0.28, dark) * exp(-abs(d) / 2.2) * much;
    return over(half4(glow.rgb, 1.0) * half(ring), c) * half(mine);
}
"""

    /** The characters that the cells show on their way. */
    private const val SHOWN = "$#%&*+-/<>=?@[]{}|~^01234579abde"
    private const val GLYPHS = 32

    /**
     * The cells of the terminal turn over in a wave, each showing a character on the way. A cell is the leaving page's for
     * the first half of its turn and the coming page's for the second.
     */
    private const val CHARACTERS = """
uniform shader glyphs;    // $GLYPHS characters side by side, each as large as a cell
uniform float2 cell;      // One cell, in px
half4 main(float2 at) {
    float columns = max(floor(size.x / cell.x), 1.0);
    float2 origin = float2(floor((size.x - columns * cell.x) * 0.5), 0.0);
    float2 c = floor((at - origin) / cell), center = origin + (c + 0.5) * cell, o = at - center;
    float x = (c.x + 0.5) / columns;
    if (mirror > 0.5) x = 1.0 - x;
    if (forward > 0.5) x = 1.0 - x;
    float wait = 0.60 * x + 0.10 * hash(c + 7.0) + 0.04 * sin(c.y * 0.45);
    float t = clamp((p * 1.04 - wait - 0.04 * (1.0 - p)) / 0.26, 0.0, 1.0);
    if ((t >= 0.5) != (coming > 0.5)) return half4(0.0);
    if (t <= 0.0 || t >= 1.0) return content.eval(at);
    // The cell turns around its middle: how tall it is now, 1 when it faces the eye
    float tall = max(abs(cos(6.2831853 * t)), 0.02);
    float2 z = float2(o.x, o.y / tall);
    float inside = clamp(cell.y * 0.5 * tall - abs(o.y) + 0.5, 0.0, 1.0);
    half4 k;
    if (t < 0.25 || t > 0.75) k = inside > 0.0 ? content.eval(center + z) : half4(0.0);
    else {
        float2 spot = clamp(z / cell + 0.5, 0.02, 0.98);
        float which = floor(hash(c + 3.0) * ${GLYPHS}.0);
        k = half4(mix(paper.rgb, ink.rgb, glyphs.eval(float2((which + spot.x) * cell.x, spot.y * cell.y)).a * 0.9), 1.0);
    }
    k.rgb *= half(mix(mix(0.8, 0.5, dark), 1.0, tall));
    // What is behind the cells shows a little darker in the gaps
    return over(k * half(inside), half4(0.0, 0.0, 0.0, half(mix(0.10, 0.35, dark) * (1.0 - tall))));
}
"""

    /** The program of [turn]; null for one that is drawn without a shader. */
    fun source(turn: PageTurn): String? = when (turn) {
        PageTurn.CURL -> HEAD + CURL
        PageTurn.DISSOLVE -> HEAD + DISSOLVE
        PageTurn.RIPPLE -> HEAD + RIPPLE
        PageTurn.CHARACTERS -> HEAD + CHARACTERS
        else -> null
    }

    /** What doesn't change during a turn: the theme, the layout, and for [PageTurn.CHARACTERS] the terminal's cells. */
    data class Look(
        val density: Float,
        val rtl: Boolean,
        val dark: Boolean,
        val ground: Int,
        val paper: Int,
        val ink: Int,
        val glow: Int,
        val metrics: GridMetrics? = null,
    )

    private val compiled = ConcurrentHashMap<PageTurn, RuntimeShader>()

    /**
     * The shader of [turn], compiled once while Kolahal runs. Not on the main thread. Throws a [RuntimeException] when this
     * phone can't compile it.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun compile(turn: PageTurn): RuntimeShader =
        compiled[turn] ?: RuntimeShader(source(turn) ?: error("${turn.id} has no shader")).also { compiled[turn] = it }

    /** Gives [shader] what stays the same during a turn, before the first [effect]. On the main thread. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun prepare(shader: RuntimeShader, look: Look) {
        shader.setFloatUniform("unit", look.density)
        shader.setFloatUniform("mirror", if (look.rtl) 1f else 0f)
        shader.setFloatUniform("dark", if (look.dark) 1f else 0f)
        shader.setColorUniform("ground", look.ground)
        shader.setColorUniform("paper", look.paper)
        shader.setColorUniform("ink", look.ink)
        shader.setColorUniform("glow", look.glow)
        val metrics = look.metrics ?: return
        shader.setFloatUniform("cell", metrics.cellW.toFloat(), metrics.cellH.toFloat())
        shader.setInputShader("glyphs", glyphs(metrics))
    }

    /**
     * What [shader] draws over one page at [step] of a turn, on pages [width] by [height] px: the page that comes when
     * [coming], else the one that leaves. The effect keeps the values it was made with, so both pages take theirs from
     * the one shader.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun effect(
        shader: RuntimeShader, step: TurnStep, coming: Boolean, width: Float, height: Float, touchX: Float, touchY: Float,
    ): RenderEffect {
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("p", step.far)
        shader.setFloatUniform("coming", if (coming) 1f else 0f)
        shader.setFloatUniform("forward", if (step.forward) 1f else 0f)
        shader.setFloatUniform("touch", touchX, touchY)
        return RenderEffect.createRuntimeShaderEffect(shader, ShaderMeta.INPUT)
    }

    /** The characters as the terminal draws them, side by side, a cell each. */
    private fun glyphs(metrics: GridMetrics): Shader {
        val picture = Bitmap.createBitmap(metrics.cellW * GLYPHS, metrics.cellH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(metrics.regular).apply { color = Color.WHITE }
        for (i in 0 until GLYPHS) {
            val text = SHOWN[i].toString()
            canvas.drawText(text, i * metrics.cellW + (metrics.cellW - paint.measureText(text)) / 2f, metrics.baseline, paint)
        }
        return BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
}
