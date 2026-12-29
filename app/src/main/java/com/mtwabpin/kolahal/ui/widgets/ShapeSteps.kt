// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The numbers behind the Shape look's shapes that change with what they show, and behind the motion
 * of shapes and buttons. Pure, so it is unit tested. The drawing is in WidgetShapeValues.kt and
 * WidgetShapeMotion.kt.
 */
internal object ShapeSteps {
    // ---- a countdown's sun -------------------------------------------------------------------

    /** The most rays a countdown's sun has. */
    const val MAX_RAYS = 12

    private const val HOUR = 3600L
    private const val DAY = 86_400L
    private const val FIVE_MINUTES = 300L

    /**
     * The rays of a countdown's sun at [now], for a moment [to] with a start [from] (all in
     * seconds). Each ray is a step of the wait, and a ray goes as each step passes:
     * - The step is a day for a wait of a day or more, an hour for one of an hour or more, and five
     *   minutes for a shorter one. With a start, the wait is the whole of it; without one, the time
     *   left, so the sun has its rays again when the time left goes under a day or an hour.
     * - The rays are the whole steps left, at most [MAX_RAYS]: 12 days and more is a sun with 12
     *   rays, 7 days has 7, the last day (or the last five minutes) is a plain circle.
     * - Once the moment has come, the sun is a plain circle.
     */
    fun rays(to: Long, from: Long?, now: Long): Int {
        val left = to - now
        if (left <= 0) return 0
        val wait = if (from != null && from < to) to - from else left
        val step = when {
            wait >= DAY -> DAY
            wait >= HOUR -> HOUR
            else -> FIVE_MINUTES
        }
        return (left / step).coerceAtMost(MAX_RAYS.toLong()).toInt()
    }

    /** The outside of a shape that has a point out, in a box 1 wide: its edge. */
    const val OUTER = 0.5f

    /**
     * The sun's body, from its middle, in a box 1 wide. A ray rises from it to the edge: a tenth of
     * the shape's width (the mockup's are three quarters of that), so two rays side by side read as
     * two on a 1×1 card. The body is the same at every count, so the number and its words keep
     * their room, and a wait's thin ring (0.38 out) stays inside it.
     */
    const val SUN_BODY = 0.40f

    /** How pointed a ray is: the mockup's wave, soft with a pointed tip. */
    const val SUN_SHARPNESS = 1.25

    /** Corners for each of the sun's twelve places: enough for a smooth ray at any card's size. */
    const val SUN_STEPS = 16

    /** The flower's middle, from its middle, in a box 1 wide: where its leaves meet. */
    const val FLOWER_BODY = 0.35f

    /** How round a leaf is: under 1, so it stays full to near where it meets the next and is a round petal. */
    const val FLOWER_SHARPNESS = 0.55

    /** Corners for each leaf. */
    const val FLOWER_STEPS = 8

    /**
     * The corners of a shape with a point for each of [out], in a box 1 wide around (0.5, 0.5), as
     * x and y one after the other: [steps] corners for each point, the first of them where it meets
     * the point before. A point that is out rises from [body] to the edge ([OUTER]) and back as a
     * wave, as round as [sharpness] says (1 a plain wave, more a narrower point, less a fuller one).
     * A point that is not out lies on the body's circle, so a shape with none out is that circle.
     * The first point is at the top, and the others follow clockwise.
     */
    fun lobeCorners(out: List<Boolean>, body: Float, sharpness: Double, steps: Int): FloatArray {
        val n = out.size
        val corners = FloatArray(n * steps * 2)
        for (i in 0 until n) for (s in 0 until steps) {
            // Where on its point, from -0.5 (where it meets the one before) to 0 (its top).
            val f = s.toDouble() / steps - 0.5
            val rise = if (out[i]) ((1 + cos(2 * PI * f)) / 2).pow(sharpness) else 0.0
            val radius = body + (OUTER - body) * rise
            val angle = 2 * PI * (i + f) / n
            val at = 2 * (i * steps + s)
            corners[at] = (0.5 + radius * sin(angle)).toFloat()
            corners[at + 1] = (0.5 - radius * cos(angle)).toFloat()
        }
        return corners
    }

    /**
     * Which of the sun's [MAX_RAYS] places have a ray for [rays] rays: the first ones clockwise from
     * the top, as a dial running down. At 7 the rays go from the top down the right side, and the
     * left side, where the days have gone, is the round body.
     */
    fun sunRays(rays: Int): List<Boolean> {
        val n = rays.coerceIn(0, MAX_RAYS)
        return List(MAX_RAYS) { it < n }
    }

    /**
     * The corners of the countdown's sun with [rays] rays ([sunRays]), in a box 1 wide, as x and y
     * one after the other ([lobeCorners]). Every count has the same corners at the same angles,
     * [SUN_STEPS] for each of the twelve places: a place with a ray rises on them as a wave from the
     * body to the edge and back, a place without one lies on the body. So a ray's last corner meets
     * the next place on the body with no notch, and a morph from one count to the next pairs each
     * corner with itself: one ray sinks into the body and nothing else moves.
     */
    fun sunCorners(rays: Int): FloatArray =
        lobeCorners(sunRays(rays), SUN_BODY, SUN_SHARPNESS, SUN_STEPS)

    // ---- a habit's week as a flower ----------------------------------------------------------

    /**
     * Whether a chart is drawn as a flower in the Shape look's square card: a chart of dots whose
     * points are all 0 or 1 ([DotCalendar.yesNo]) and no more than a week of them. A longer run
     * keeps its calendar.
     */
    fun weekFlower(style: String?, points: List<Float>): Boolean =
        style == "dots" && points.size <= DotCalendar.DAYS && DotCalendar.yesNo(points)

    /**
     * The leaves of the week's flower, one for each day of the week in the order of its columns
     * ([DotCalendar.column]): true for a day done. The last point is the day in column [last], the
     * point before it the day before. A day after it is still to come, and a day of the week with
     * no point is not done.
     */
    fun weekLeaves(points: List<Float>, last: Int): List<Boolean> =
        List(DotCalendar.DAYS) { day ->
            val index = points.size - 1 - (last - day)
            day <= last && index >= 0 && points[index] == 1f
        }

    /**
     * The words under the days [done] in the middle of the week's flower: "this week", or "all week"
     * when all seven are done. Without [room] (a 1×1 card), "of 7": short enough for the small
     * flower's middle, and it still says out of what. "of 7" too when the flower's week isn't
     * [thisWeek].
     */
    fun weekWords(done: Int, room: Boolean, thisWeek: Boolean = true): String = when {
        !room || !thisWeek -> "of ${DotCalendar.DAYS}"
        done >= DotCalendar.DAYS -> "all week"
        else -> "this week"
    }

    /**
     * What the middle of the week's flower says, the big text and the words under it: the plugin's
     * own [value] with its [label] where it sends a value ("5", "Days in a row"), as the other looks
     * show them, and without [room] (a 1×1 card) the value alone. Without a value, the days [done]
     * in the flower's week over [weekWords].
     */
    fun flowerMiddle(value: String?, label: String?, done: Int, room: Boolean, thisWeek: Boolean = true): Pair<String, String?> =
        if (value != null) value to label.takeIf { room }
        else done.toString() to weekWords(done, room, thisWeek)

    // ---- the battery's shape -----------------------------------------------------------------

    /** The battery's shapes in the Shape look, from full to low: round, then scalloped, then spiky. */
    enum class BatteryForm { ROUND, FINE_SCALLOPS, SCALLOPS, SOFT_SPIKES, SPIKES }

    /**
     * The battery's shape at [level] (0 to 100): round from 80%, then scalloped, then spiky; the
     * sharpest at [BatteryCards.LOW] and under, where the card is in the bad color. Null while the
     * phone is [charging] or doesn't say its level: the card keeps its clover then.
     */
    fun batteryForm(level: Int?, charging: Boolean): BatteryForm? = when {
        level == null || charging -> null
        level >= 80 -> BatteryForm.ROUND
        level >= 60 -> BatteryForm.FINE_SCALLOPS
        level >= 35 -> BatteryForm.SCALLOPS
        level > BatteryCards.LOW -> BatteryForm.SOFT_SPIKES
        else -> BatteryForm.SPIKES
    }

    // ---- a level in a shape ------------------------------------------------------------------

    /** The steps a shape's body is looked for in ([bodySpan]): a two-hundredth of its height. */
    private const val BODY_STEP = 0.005f

    /** How many times a line across at [y] crosses the closed [outline] (x and y one after the other). */
    private fun crossings(outline: FloatArray, y: Float): Int {
        val n = outline.size / 2
        var count = 0
        for (i in 0 until n) {
            val y0 = outline[2 * i + 1]
            val y1 = outline[2 * ((i + 1) % n) + 1]
            if ((y0 <= y) != (y1 <= y)) count++
        }
        return count
    }

    /**
     * The top and the bottom, in a box 1 tall from the top, of a shape's body: the part from its
     * middle up and down where a line across cuts it in one piece. A burst's points and a clover's
     * leaves under or over it are cut in several. [outline] is the shape's edge as x and y one after
     * the other, in a box 1 by 1. (0, 1) for a shape whose middle is not one piece.
     */
    fun bodySpan(outline: FloatArray): Pair<Float, Float> {
        if (outline.size < 6 || crossings(outline, 0.5f) != 2) return 0f to 1f
        var top = 0.5f
        while (top - BODY_STEP > 0f && crossings(outline, top - BODY_STEP) == 2) top -= BODY_STEP
        var bottom = 0.5f
        while (bottom + BODY_STEP < 1f && crossings(outline, bottom + BODY_STEP) == 2) bottom += BODY_STEP
        return top to bottom
    }

    /**
     * How far up a shape's fill reaches for [fraction] of the way, as a share of the box's height
     * from the bottom: from the bottom of the shape's body ([bodySpan], [top] and [bottom] from the
     * box's top) to its top. So a fill under the body has its points full and a band of the body,
     * rather than loose slivers at the points' tips. Nothing at 0, and the whole shape, points too, at 1.
     */
    fun levelShare(fraction: Float, top: Float, bottom: Float): Float = when {
        fraction <= 0f -> 0f
        fraction >= 1f -> 1f
        else -> (1f - bottom) + fraction * (bottom - top)
    }

    /**
     * The top of a value [height] tall, put at [top], that a fill's [line] would cross: moved just
     * [gap] above the line or under it, whichever is the shorter move that keeps it from [least] to
     * [most] (its top's and its bottom's bounds); the other where only that one fits. It stays where
     * it is when the line misses it, or when it fits on neither side: it is in two inks there
     * ([OnLevel]). All in the same units, from the top.
     */
    fun clearOfLine(top: Float, height: Float, line: Float, gap: Float, least: Float, most: Float): Float {
        if (line <= top || line >= top + height) return top
        val above = line - gap - height
        val under = line + gap
        val aboveFits = above >= least
        val underFits = under + height <= most
        return when {
            aboveFits && underFits -> if (top - above <= under - top) above else under
            aboveFits -> above
            underFits -> under
            else -> top
        }
    }

    // ---- motion ------------------------------------------------------------------------------

    /**
     * How much of a spring's swing past its end a settling shape grows by. The theme's fast spring
     * goes about 10% past its end and back, so the shape grows by about 5%, once.
     */
    const val SETTLE_GROWTH = 0.5f

    /** How far a settling shape has morphed when its spring is at [progress]: the spring's swing past either end is not drawn. */
    fun settleMorph(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** The size of a settling shape when its spring is at [progress]: 1, and a little more while the spring swings past either end. */
    fun settleScale(progress: Float): Float =
        1f + SETTLE_GROWTH * maxOf(0f, progress - 1f, -progress)

    /** How much wider a pressed button gets, as a share of its width: Material's button group's own. */
    const val GIVE_WAY = 0.15f

    /**
     * The widths of [count] buttons in a row, as weights, while the one at [pressed] is held: it is
     * [ratio] wider, and the buttons beside it are narrower by as much, so the row keeps its width.
     * With two neighbours, each gives half. With none pressed (or one alone in its row) all are 1.
     */
    fun giveWay(count: Int, pressed: Int, ratio: Float = GIVE_WAY): List<Float> {
        if (count < 2 || pressed !in 0 until count) return List(count) { 1f }
        val neighbours = (if (pressed > 0) 1 else 0) + (if (pressed < count - 1) 1 else 0)
        val give = ratio / neighbours
        return List(count) {
            when (it) {
                pressed -> 1f + ratio
                pressed - 1, pressed + 1 -> 1f - give
                else -> 1f
            }
        }
    }
}
