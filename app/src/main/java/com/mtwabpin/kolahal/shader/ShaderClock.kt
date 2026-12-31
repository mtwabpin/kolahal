// REVIEWED: no
package com.mtwabpin.kolahal.shader

/**
 * When an `@animated` shader's time moves, so a frame loop costs power only when someone watches:
 * not in battery saver, with "Remove animations" on, when the phone is hot or nearly out of battery,
 * and not after a minute without a touch (unless it is charging). A touch counts there also with `screen.shader-touch`
 * off: the shader gets nothing of it, but it says that someone is looking. On a phone that is only warm it moves on,
 * drawn less often ([WARM_FPS]).
 *
 * While it moves, how often it is drawn ([fps]): `@fps` times a second, or [FPS] without the line, and at least [FPS] for
 * a while after a touch on a shader that reads the touch (`@settles`, [Pace]). Never more often than the user's Maximum
 * frame rate (`screen.shader-fps`, [most]). Everything that draws a moving shader asks here, and [ShaderPacer] picks the
 * screen's frames for the answer.
 */
object ShaderClock {
    /** How many frames a second an animated shader draws without `@fps`, and at least while a touch settles on one that reads it. */
    const val FPS = 30

    /** The most that `@fps` can say, and `screen.shader-fps`. */
    const val MAX_FPS = 120

    /** Without a touch for this long, it stands still, unless the phone charges. */
    const val IDLE_MS = 60_000L

    /** Below this battery percent, it stands still, unless the phone charges. */
    const val LOW_BATTERY = 15

    /** The most frames a second on a warm phone, where drawing less lets it cool. */
    const val WARM_FPS = 15

    /** The longest step of the clock from one frame to the next, unless the frames are further apart: a longer gap is a pause. */
    const val PAUSE_NS = 250_000_000L

    data class Phone(
        val batterySaver: Boolean,
        val animationsOff: Boolean,
        /** Android slows the phone down so much that it shows. */
        val hot: Boolean,
        val charging: Boolean,
        val batteryPercent: Int,
        /** It gets warm, but not so much that anything has to stop. */
        val warm: Boolean = false,
    )

    /** Whether time moves now; [sinceTouchMs] is how long home has been untouched. */
    fun moves(phone: Phone, sinceTouchMs: Long): Boolean = !phone.batterySaver &&
            !phone.animationsOff && !phone.hot &&
            (phone.charging || (phone.batteryPercent >= LOW_BATTERY && sinceTouchMs < IDLE_MS))

    /** Why nothing moves on [phone], as the end of a sentence: the first reason that holds. Null where a shader moves. */
    fun rests(phone: Phone): String? = when {
        moves(phone, 0L) -> null
        phone.batterySaver -> "in battery saver"
        phone.animationsOff -> "with Remove animations on"
        phone.hot -> "while the phone is hot"
        else -> "while the phone is nearly out of battery"
    }

    /** That the shaders that move by themselves are paused on [phone], and why. Null where they move. */
    fun paused(phone: Phone): String? = rests(phone)?.let { "Moving shaders are paused $it" }

    /** [paused], or that they are drawn less often on a warm phone ([WARM_FPS]). Null where they move as they always do. */
    fun note(phone: Phone): String? =
        paused(phone) ?: if (phone.warm) "Moving shaders use a lower frame rate while the phone is warm" else null

    /** The user's Maximum frame rate from what `screen.shader-fps` says ([com.mtwabpin.kolahal.data.Keys.SHADER_FPS]). */
    fun most(said: String): Int = said.toIntOrNull()?.coerceIn(1, MAX_FPS) ?: MOST

    /** `screen.shader-fps` until the user changes it. */
    const val MOST = 60

    /** How often a shader that moves is drawn, from its header ([ShaderMeta.fps], [ShaderMeta.settles]) and what it reads. */
    data class Pace(
        /** Frames a second while nothing touches it, before the user's maximum. */
        val fps: Int = FPS,
        /** How long after a touch the touch still changes the picture. */
        val settlesMs: Long = IDLE_MS,
        /** It reads the touch (`touch`, `touchAge` or `pressed`): drawn at least [FPS] times a second for [settlesMs] after one. */
        val readsTouch: Boolean = false,
        /**
         * Its only clock is the touch (`touchAge`, without `time` or `progress`), and the header says when the
         * touch settles: it is drawn only for [settlesMs] after a touch.
         */
        val onlyAfterTouch: Boolean = false,
        /**
         * A touch reaches the shader (`screen.shader-touch`). Off, no touch changes how often it is drawn: it keeps
         * [fps], and one whose only clock is the touch never moves ([stands]).
         */
        val touch: Boolean = true,
    ) {
        /** Its only clock is the touch, and no touch reaches it: it is drawn once and never moves, so nothing runs for it. */
        val stands: Boolean get() = onlyAfterTouch && !touch

        /** Frames a second while a touch settles on one that reads it: a slow scene follows the finger at [FPS]. */
        val touchedFps: Int get() = if (readsTouch) maxOf(fps, FPS) else fps

        companion object {
            /** A shader without `@fps` and `@settles`. */
            val DEFAULT = Pace()

            /**
             * [meta]'s pace. A one-off shader (`@once`) is short and quick: without `@fps` it is drawn as often as the user's
             * maximum lets it, touched or not. [touch]: as [Pace.touch].
             */
            fun of(meta: ShaderMeta, touch: Boolean = true): Pace {
                if (meta.once != null) return Pace(fps = meta.fps ?: MAX_FPS)
                val reads = meta.uses("touch") || meta.uses("touchAge") || meta.uses(ShaderMeta.PRESSED)
                val touchClock = meta.animated && meta.uses("touchAge") && !meta.uses("time") && !meta.uses(ShaderMeta.PROGRESS)
                return Pace(
                    fps = meta.fps ?: FPS,
                    settlesMs = meta.settles?.let { (it * 1000f).toLong() } ?: IDLE_MS,
                    readsTouch = reads && touch,
                    onlyAfterTouch = touchClock && meta.settles != null,
                    touch = touch,
                )
            }
        }
    }

    /**
     * How many frames a second a shader whose time moves ([moves]) is drawn; null when it stands still until the next
     * touch ([Pace.onlyAfterTouch]). [sinceTouchMs]: since the last touch on it, null before the first (turning the
     * shader on isn't one). With [Pace.touch] off a touch counts for nothing here. [most]: the user's maximum
     * (`screen.shader-fps`). On a [warm] phone it is [WARM_FPS] at most.
     */
    fun fps(pace: Pace, sinceTouchMs: Long?, most: Int, warm: Boolean = false): Int? {
        val settling = pace.touch && sinceTouchMs != null && sinceTouchMs < pace.settlesMs
        if (pace.onlyAfterTouch && !settling) return null
        return minOf(if (settling) pace.touchedFps else pace.fps, most, if (warm) WARM_FPS else MAX_FPS)
    }

    /**
     * Whether a touch now would bring the next frame sooner than at [fps] frames a second: then it shouldn't wait. Not on a
     * [warm] phone, where the frame it waits for is soon enough.
     */
    fun touchHurries(pace: Pace, fps: Int, most: Int, warm: Boolean = false): Boolean =
        !warm && (fps(pace, 0L, most) ?: 0) > fps

    /**
     * What a surface that draws [fps] frames a second asks the screen for, as Android's frame rate requests take it; 0, no
     * wish, up to [FPS]: every screen shows those evenly, and a screen that slows down for them saves more than a wish would.
     */
    fun asks(fps: Int): Float = if (fps > FPS) fps.toFloat() else 0f

    /**
     * How many times a second a shader of [pace] needs the phone's lean ([ShaderTilt]): as often as it is drawn when that is
     * more than [ShaderTilt.FPS], under the user's maximum [most]. A shader that stands still, [moves] false, needs no more.
     */
    fun tiltFps(pace: Pace, moves: Boolean, most: Int): Int = if (moves) maxOf(ShaderTilt.FPS, minOf(pace.fps, most)) else ShaderTilt.FPS

    /**
     * How many times a second a scene is drawn while it glides on after a finger turned it ([ShaderTurn]), whatever its header
     * says: under the user's maximum [most], and [WARM_FPS] on a [phone] that is warm or hot. Nothing else of the phone stops
     * it, as a finger started it and it is over in two seconds. Its own clock isn't part of it.
     */
    fun turnFps(phone: Phone, most: Int): Int = if (phone.warm || phone.hot) minOf(most, WARM_FPS) else most

    /**
     * How long a shader has moved, from [start] seconds on. The steps are added up in whole ns, so it keeps time however
     * long the shader is on: a float of seconds loses part of each step after a day, and stands still after twelve. Whole
     * ms would make steps of 16 and 17 at 60 frames a second, where the frames are as far apart as each other.
     */
    class Elapsed(private val start: Float = 0f) {
        private var ns = 0L

        /** In seconds, as a shader's `time`. */
        val seconds: Float get() = (start + ns / 1_000_000_000.0).toFloat()

        fun add(stepNs: Long) {
            ns += stepNs
        }
    }

    /** How far the clock moves for [gapNs] between two frames that should be [periodNs] apart: a long gap (a pause) is one step, so nothing jumps. */
    fun step(gapNs: Long, periodNs: Long): Long = gapNs.coerceIn(0L, maxOf(PAUSE_NS, 2 * periodNs))
}
