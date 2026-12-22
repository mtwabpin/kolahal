// LAST_UPDATED: [2026-12-22 Tue 21:29]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

/**
 * When an `@animated` shader's time moves, so a frame loop costs power only when someone watches:
 * not in battery saver, with "Remove animations" on, when the phone is hot or nearly out of battery,
 * and not after a minute without a touch (unless it is charging). A touch counts there also with `screen.shader-touch`
 * off: the shader gets nothing of it, but it says that someone is looking. On a phone that is only warm it moves on,
 * drawn less often ([eased]).
 *
 * While it moves, how often it is drawn ([frameMs]): `@fps` times a second, or [FPS] for a while after a
 * touch on a shader that reads the touch (`@settles`, [Pace]).
 */
object ShaderClock {
    /** How many frames a second an animated shader draws at most, and without `@fps`. */
    const val FPS = 30

    /** Without a touch for this long, it stands still, unless the phone charges. */
    const val IDLE_MS = 60_000L

    /** Below this battery percent, it stands still, unless the phone charges. */
    const val LOW_BATTERY = 15

    /** The most frames a second on a warm phone, where drawing less lets it cool. */
    const val WARM_FPS = 15

    /** The longest step of the clock from one frame to the next, unless the frames are further apart: a longer gap is a pause. */
    const val PAUSE_MS = 250L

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

    /** [paused], or that they are drawn less often on a warm phone ([eased]). Null where they move as they always do. */
    fun note(phone: Phone): String? =
        paused(phone) ?: if (phone.warm) "Moving shaders use a lower frame rate while the phone is warm" else null

    /** [frameMs], or longer on a [warm] phone: [WARM_FPS] frames a second at most. */
    fun eased(frameMs: Long, warm: Boolean): Long = if (warm) maxOf(frameMs, 1_000L / WARM_FPS) else frameMs

    /** How often a shader that moves is drawn, from its header ([ShaderMeta.fps], [ShaderMeta.settles]) and what it reads. */
    data class Pace(
        /** Frames a second while nothing touches it. */
        val fps: Int = FPS,
        /** How long after a touch the touch still changes the picture. */
        val settlesMs: Long = IDLE_MS,
        /** It reads the touch (`touch`, `touchAge` or `pressed`): drawn [FPS] times a second for [settlesMs] after one. */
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

        companion object {
            /** A shader without `@fps` and `@settles`. */
            val DEFAULT = Pace()

            /** [meta]'s pace. A one-off shader (`@once`) keeps the default. [touch]: as [Pace.touch]. */
            fun of(meta: ShaderMeta, touch: Boolean = true): Pace {
                if (meta.once != null) return DEFAULT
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
     * The time from one frame to the next, in ms, for a shader whose time moves ([moves]); null when it stands
     * still until the next touch ([Pace.onlyAfterTouch]). [sinceTouchMs]: since the last touch on it, null
     * before the first (turning the shader on isn't one). With [Pace.touch] off a touch counts for nothing here.
     */
    fun frameMs(pace: Pace, sinceTouchMs: Long?): Long? {
        val settling = pace.touch && sinceTouchMs != null && sinceTouchMs < pace.settlesMs
        if (pace.onlyAfterTouch && !settling) return null
        return 1_000L / (if (pace.readsTouch && settling) FPS else pace.fps)
    }

    /** Whether a touch now would bring the next frame sooner than [frameMs] from the last: then it shouldn't wait. */
    fun touchHurries(pace: Pace, frameMs: Long): Boolean = frameMs(pace, 0L)?.let { it < frameMs } ?: false

    /**
     * How long a shader has moved, from [start] seconds on. The steps are added up in whole ms, so it keeps time however
     * long the shader is on: a float of seconds loses part of each step after a day, and stands still after twelve.
     */
    class Elapsed(private val start: Float = 0f) {
        private var ms = 0L

        /** In seconds, as a shader's `time`. */
        val seconds: Float get() = (start + ms / 1000.0).toFloat()

        fun add(stepMs: Long) {
            ms += stepMs
        }
    }

    /** How far the clock moves for [gapMs] between two frames [frameMs] apart: a long gap (a pause) is one step, so nothing jumps. */
    fun step(gapMs: Long, frameMs: Long): Long = gapMs.coerceIn(0L, maxOf(PAUSE_MS, 2 * frameMs))
}
