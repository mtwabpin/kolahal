// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.data.StyledText

/**
 * What a shader file (AGSL) says about itself, read from its text without compiling it:
 * - `// @name` and `// @description`, and `// @animated` for one that moves by itself;
 * - for one that is shared, `// @author`, `// @version`, `// @license` and `// @requires` (the least
 *   Kolahal version);
 * - `// @param`, for each thing that people can change ([ShaderParam]);
 * - `// @once 6`: a one-off shader, which runs for so many seconds and goes ([ShaderPlay]);
 * - `// @suits`: what it works well over ([ShaderSuits]);
 * - `// @text`: it works on text, and shows nothing without any;
 * - `// @fps 10`: how many frames a second it needs while nothing touches it, and `// @settles 4`: how many
 *   seconds a touch changes it ([ShaderClock.Pace]). A line that can't be read is left out ([warnings]);
 * - `// @still 41.5`: the moment, in seconds of `time`, where a picture of it starts (Lab's pictures). A line that
 *   can't be read is left out too;
 * - `// @image photo Photo`: a photo the user picks for it ([Image]), drawn through `uniform shader photo;` with
 *   its size in `uniform float2 photoSize;`. Optional: without one it draws in the theme's colors; a last word
 *   `required` (`// @image photo Photo required`) says it means little without one. One for now: a second line is
 *   left out ([warnings]);
 * - `// @data electrons 8`: a list of numbers that a plugin gives it ([Data]), in `uniform float electrons[8];`. Up to
 *   [Data.MAX]. Nothing else gives one, so elsewhere each number is 0;
 * - the uniforms it declares. The host sets the ones it knows ([KNOWN]); it skips the rest.
 *
 * Pure: the compiler runs in [Shaders.compile], on Android 13 and newer.
 */
class ShaderMeta private constructor(
    /** Its name for people, when the file gives one. */
    val title: String?,
    val description: String?,
    /** It is redrawn many times a second: `time` moves. A shader without it costs nothing while the screen is still. */
    val animated: Boolean,
    val uniforms: List<Uniform>,
    val author: String?,
    val version: String?,
    val license: String?,
    /** The oldest Kolahal it works with. */
    val requires: String?,
    /** What people can change, in the header's order. */
    val params: List<ShaderParam>,
    /** How long a one-off shader runs, in seconds; null for one that stays on. */
    val once: Float?,
    val suits: Map<ShaderSurface, ShaderFit>,
    /** It works on text: as a wallpaper it would be nothing. */
    val text: Boolean,
    /** Words that find it. */
    val tags: List<String>,
    /** How many frames a second it needs while nothing touches it, up to [ShaderClock.MAX_FPS]; null without a line that can be read: [ShaderClock.FPS]. */
    val fps: Int?,
    /** How many seconds after a touch the touch still changes it; null without a line that can be read: [ShaderClock.IDLE_MS]. */
    val settles: Float?,
    /** Where a picture of it starts, in seconds of `time`; null without a line that can be read: 0. */
    val still: Float?,
    /** The photo it takes ([Image]); null without an `@image` line that can be read. */
    val image: Image?,
    /** The lists of numbers a plugin gives it, in the header's order ([Data]). */
    val data: List<Data> = emptyList(),
) {
    /** The one of [params] that `screen.shader-fade` sets for every shader on home and the full-screen screens ([ShaderParam.isFade]); null without one. */
    val fade: ShaderParam? = params.firstOrNull { it.isFade }

    /** The [params] people change for this shader alone: all but [fade]. */
    val ownParams: List<ShaderParam> = params.filterNot { it.isFade }

    /**
     * A list of [length] numbers that a plugin gives a shader on its page or in its picture (`// @data electrons 8`),
     * held by the uniform of its [name] (`uniform float electrons[8];`). A number not given is 0.
     */
    data class Data(val name: String, val length: Int) {
        /** [values] at this list's length: what is over it is left out, and what is missing is 0. */
        fun fill(values: List<Float>?): FloatArray =
            FloatArray(length) { i -> values?.getOrNull(i)?.takeIf { it.isFinite() } ?: 0f }

        companion object {
            /** The header's word for one, how many a shader can have, and how many numbers one can hold. */
            const val DIRECTIVE = "data"
            const val MAX = 4
            const val MAX_LENGTH = 64

            private val LINE = Regex("""^([A-Za-z_]\w{0,39})\s+(\d{1,3})$""")

            /** Reads what follows `@data`. Null when it can't be read, and for a name that Kolahal sets. */
            fun read(line: String): Data? {
                val (name, length) = LINE.find(line.trim())?.destructured ?: return null
                if (name == INPUT || name in KNOWN) return null
                return length.toInt().takeIf { it in 1..MAX_LENGTH }?.let { Data(name, it) }
            }
        }
    }

    /**
     * A photo the user picks for a shader (`// @image photo Photo`): the uniform it is drawn through, [name]
     * (`uniform shader photo;`, sampled in the photo's own pixels), and the [label] its row shows in the
     * shader's settings. Its width and height in px are in [size] (`uniform float2 photoSize;`): 0, 0 while
     * none is chosen, and the shader draws without one ([ShaderImages]).
     * - Optional (the default): without one it draws its own look in the theme's colors, so a widget card can draw it.
     * - [required] (`// @image photo Photo required`): it means little without one, as a frame with nothing in it.
     *   It is no card scene ([com.mtwabpin.kolahal.widgets.StatScenes.isScene]).
     */
    data class Image(val name: String, val label: String, val required: Boolean = false) {
        /** The uniform of its width and height: the name and `Size`. */
        val size: String get() = name + SIZE
    }

    /** One declared uniform. [color]: declared with `layout(color)`. [length]: an array's, when it is written as a number. */
    data class Uniform(val name: String, val type: String, val color: Boolean, val array: Boolean, val length: Int? = null) {
        /** How many numbers it holds, or 0 for another kind (a shader, an integer, an array). */
        val floats: Int get() = if (array) 0 else FLOATS[type] ?: 0
    }

    /** A compiler error: the line it is on, counted from 1, when it names one, and what is wrong. */
    data class CompileError(val line: Int?, val text: String) {
        override fun toString() = if (line == null) text else "line $line: $text"
    }

    /** Whether it declares the uniform [name]. */
    fun uses(name: String): Boolean = uniforms.any { it.name == name }

    /** It follows how the phone leans ([ShaderTilt]), so the motion sensor is read while it shows. */
    val tilt: Boolean = uses(ShaderTilt.NAME)

    /** A finger can turn what it shows ([ShaderTurn]), where a drag has nothing else to do: in a scene over the whole screen. */
    val turns: Boolean = uses(ShaderTurn.NAME)

    /**
     * On home, the app selector is drawn under it with the rest of home: true for one that works on the
     * text itself ([text]), as a CRT's curve and lines cover the whole screen. Any other is a picture
     * behind the text. It takes a pixel close to the page's color for the page and one a little off it
     * for faint text, so it would wash out an app icon. The selector is drawn over its picture instead.
     */
    val coversSelector: Boolean get() = text

    /** The uniforms it declares that nothing sets: each stays 0. */
    fun unset(): List<String> =
        uniforms.map { it.name }.filter { name ->
            name != INPUT && name !in KNOWN && !isImage(name) && params.none { it.name == name } && data.none { it.name == name }
        }

    /** The uniforms it declares that Kolahal sets: those it knows ([KNOWN]) and its photo's ([image]). */
    fun sets(): List<String> = uniforms.map { it.name }.filter { it in KNOWN || isImage(it) }

    /** Whether [name] is its photo's uniform or its size's. */
    private fun isImage(name: String): Boolean = image != null && (name == image.name || name == image.size)

    companion object {
        /** The header's lines that say something about a shader and change nothing in what it draws. */
        private val SAYS = Regex("""^\s*//\s*@(name|title|description|desc|author|version|license|requires|tags|suits)\b.*$""")

        private val SPACES = Regex("""\s+""")

        /**
         * What is drawn with [code]: its code, without comments and however its lines are broken, and the lines of its header
         * that change something in that. Two shaders with the same are one to look at.
         */
        fun drawing(code: String): String {
            val header = code.lineSequence().filter { MARK in it && DIRECTIVE.containsMatchIn(it) && !SAYS.matches(it) }.map(String::trim)
            return (header + squeezed(COMMENTS.replace(code, " "))).joinToString("\n")
        }

        /** Whether [a] and [b] draw the same ([drawing]): they differ in nothing but comments and what their headers say. */
        fun sameDrawing(a: String, b: String): Boolean = a == b || drawing(a) == drawing(b)

        /** The header's lines that the shaders of 1.15 got with 1.16. */
        private val ADDED = Regex("""^\s*//\s*@(author|version|license|requires|tags)\b.*$""")

        /**
         * Whether [text] is [box], a shader of 1.15, as Kolahal 1.15 had it: without lines the header got since, and perhaps
         * with its lines broken elsewhere. Nobody edited it, not even a comment.
         */
        fun asIn115(text: String, box: String): Boolean {
            val lines = text.lines().toSet()
            return squeezed(text) == squeezed(box.lineSequence().filterNot { ADDED.matches(it) && it !in lines }.joinToString("\n"))
        }

        /** [text] with one space for all that is between two words. */
        private fun squeezed(text: String) = text.replace(SPACES, " ").trim()

        /** The shader's input: the surface it is drawn over. */
        const val INPUT = "content"

        /**
         * The alpha of the page a shader reads as [INPUT]: a step under opaque. Text and pictures drawn on
         * it are opaque, so a pixel at full alpha is covered and the bare page is the only thing below it:
         * a scene stays behind an icon, a photo or an emoji even where its color is the page's. Every
         * surface that hands its page to a shader draws it so, and only while a shader reads it.
         */
        const val PAGE_ALPHA = 254f / 255f

        /** The uniform that is 1 while a finger is down on the surface, else 0. */
        const val PRESSED = "pressed"

        /** The uniform that says how full the battery is, 0 to 1. */
        const val BATTERY = "battery"

        /** The uniform that is 1 while the phone is plugged in, else 0. */
        const val CHARGING = "charging"

        /** The uniform that is 1 in the live wallpaper, where no text is, else 0. */
        const val WALLPAPER = "wallpaper"

        /** The uniform that goes from 0 to 1 as a one-off shader runs. */
        const val PROGRESS = "progress"

        /**
         * The uniform that changes a scene's arrangement: 0 on home and as the live wallpaper, another number when
         * Shuffle in a picture's composer picks one. Declaring it is what offers Shuffle.
         */
        const val SEED = "seed"

        /**
         * The uniform that holds the radius of the screen's rounded corners, in pixels of the surface: 0 where
         * they are square, below Android 12, or on a surface that isn't the whole screen (a preview).
         */
        const val CORNER = "corner"

        /**
         * The uniform that holds the rectangle of the camera's cutout at the top of the screen, in pixels of the
         * surface: left, top, right, bottom. All 0 where there is none (as in landscape, where the camera is at a
         * side), or on a surface that isn't the whole screen (a preview).
         */
        const val CUTOUT = "cutout"

        /** The header's words for the frames a second ([fps]) and the seconds a touch lasts ([settles]). */
        const val FPS = "fps"
        const val SETTLES = "settles"

        /** The header's word for where a picture starts ([still]), and the latest moment it can say, in seconds. */
        const val STILL = "still"
        const val MAX_STILL = 120f

        /** The fewest seconds `@settles` can say; the most is the time without a touch after which a shader stops ([ShaderClock.IDLE_MS]). */
        const val MIN_SETTLES = 0.5f
        const val MAX_SETTLES = ShaderClock.IDLE_MS / 1000f

        /** The header's word for a photo ([Image]), and what its size's uniform adds to its name. */
        const val IMAGE = "image"
        const val SIZE = "Size"

        /** The last word of an `@image` line that makes its photo required ([Image.required]). */
        const val REQUIRED = "required"

        /** The most a file may have, in bytes: far more than any shader needs. */
        const val MAX_BYTES = 64 * 1024

        private val FLOATS = mapOf(
            "float" to 1, "half" to 1,
            "float2" to 2, "half2" to 2, "vec2" to 2,
            "float3" to 3, "half3" to 3, "vec3" to 3,
            "float4" to 4, "half4" to 4, "vec4" to 4,
        )

        /** The theme's colors, by the names of their roles. Each is four numbers, with its alpha. */
        val COLORS = listOf("bg", "surface", "fg", "dim", "accent", "error", "warn", "good", "info", "link")

        /** The uniforms the host sets, and how many numbers each may hold. */
        val KNOWN: Map<String, List<Int>> = mapOf(
            "resolution" to listOf(2),
            "cell" to listOf(2),
            "grid" to listOf(2),
            "origin" to listOf(2),
            "time" to listOf(1),
            "touch" to listOf(2),
            "touchAge" to listOf(1),
            "dark" to listOf(1),
            ShaderDate.NAME to listOf(ShaderDate.FLOATS),
            ShaderTilt.NAME to listOf(ShaderTilt.FLOATS),
            ShaderTurn.NAME to listOf(ShaderTurn.FLOATS),
            PRESSED to listOf(1),
            BATTERY to listOf(1),
            CHARGING to listOf(1),
            PROGRESS to listOf(1),
            WALLPAPER to listOf(1),
            CORNER to listOf(1),
            CUTOUT to listOf(4),
            SEED to listOf(1),
        ) + COLORS.associateWith { listOf(4) }

        private val COMMENTS = Regex("""//[^\n]*|/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
        private val UNIFORM =
            Regex("""(layout\s*\(\s*color\s*\)\s*)?\buniform\s+([A-Za-z_]\w*)\s+([^;]+);""")
        private val DIRECTIVE = Regex("""^\s*//\s*@([A-Za-z]+)\b[ \t]*(.*)$""")

        /** In each line of the header. A shader has hundreds of lines without it, and the check is far cheaper than [DIRECTIVE]. */
        private const val MARK = '@'
        private val ERROR = Regex("""error:\s*(\d+):\s*([^\n]*)""")
        private val IMAGE_LINE = Regex("""^([A-Za-z_]\w*)(?:\s+(.*))?$""")
        private val REQUIRED_WORD = Regex("""(?:^|\s)$REQUIRED$""", RegexOption.IGNORE_CASE)

        fun parse(source: String): ShaderMeta {
            val header = header(source)
            val tags = directives(header)
            // Its words reach Kolahal's own lines, so a shared shader can't put a link or a tag in them.
            fun said(vararg names: String) =
                names.firstNotNullOfOrNull { tags[it] }?.let { StyledText.strip(it).trim() }?.takeIf { it.isNotEmpty() }
            val once = said("once")?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(ShaderPlay.MIN_SECONDS, ShaderPlay.MAX_SECONDS)
            // The scripts' words for the same (`@title`, `@desc`) are read too.
            return ShaderMeta(
                title = said("name", "title"),
                description = said("description", "desc"),
                // A one-off shader moves, or it would be nothing.
                animated = "animated" in tags || once != null,
                uniforms = uniforms(source),
                author = said("author"),
                version = said("version"),
                license = said("license"),
                requires = said("requires"),
                params = linesOf(header, ShaderParam.DIRECTIVE).mapNotNull(ShaderParam::read).distinctBy { it.name }.take(ShaderParam.MAX),
                once = once,
                suits = said(ShaderSuits.DIRECTIVE)?.let(ShaderSuits::read).orEmpty(),
                text = "text" in tags,
                tags = said("tags")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                fps = tags[FPS]?.let(::fps),
                settles = tags[SETTLES]?.let(::settles),
                still = said("still")?.let(::still),
                image = linesOf(header, IMAGE).firstOrNull()?.let(::image),
                data = linesOf(header, Data.DIRECTIVE).mapNotNull(Data::read).distinctBy { it.name }.take(Data.MAX),
            )
        }

        /**
         * The photo an `@image` line says ([Image]): its uniform's name, then the words of its label (the name with a
         * capital without any), and a last word `required` ([Image.required]), which isn't part of the label. Null when
         * it can't be read: no name, or one that Kolahal sets itself.
         */
        internal fun image(said: String): Image? {
            val m = IMAGE_LINE.find(said.trim()) ?: return null
            val name = m.groupValues[1]
            if (name == INPUT || name in KNOWN || (name + SIZE) in KNOWN) return null
            val words = m.groupValues[2].trim()
            val required = REQUIRED_WORD.containsMatchIn(words)
            val label = (if (required) words.replace(REQUIRED_WORD, "") else words).trim()
                .ifEmpty { name.replaceFirstChar(Char::titlecase) }
            return Image(name, label, required)
        }

        /** The photo [source] asks for: its first `@image` line's. Null when it has none, or that one can't be read. */
        internal fun imageOf(source: String): Image? = linesOf(header(source), IMAGE).firstOrNull()?.let(::image)

        /** Each directive in [source], by its name in lower case, and what follows it, in order. */
        private fun header(source: String): List<Pair<String, String>> = source.lineSequence()
            .mapNotNull { if (MARK in it) DIRECTIVE.find(it) else null }
            .map { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
            .toList()

        /** What follows each `@`[directive] in the [header], in order. */
        private fun linesOf(header: List<Pair<String, String>>, directive: String): List<String> =
            header.mapNotNull { (name, said) -> said.takeIf { name == directive } }

        /** Each directive in the [header] and what follows it: the first of two wins. */
        private fun directives(header: List<Pair<String, String>>): Map<String, String> {
            val tags = LinkedHashMap<String, String>()
            for ((name, said) in header) tags.putIfAbsent(name, said)
            return tags
        }

        private fun fps(said: String): Int? = said.toIntOrNull()?.takeIf { it in 1..ShaderClock.MAX_FPS }

        private fun settles(said: String): Float? = said.toFloatOrNull()?.takeIf { it in MIN_SETTLES..MAX_SETTLES }

        private fun still(said: String): Float? = said.toFloatOrNull()?.takeIf { it in 0f..MAX_STILL }

        /**
         * The header's lines that can't be read, each with what to write instead. They are left out, and the
         * shader works without them: unlike [problems], they keep nothing from being used.
         */
        fun warnings(source: String): List<String> {
            val header = header(source)
            val tags = directives(header)
            val images = linesOf(header, IMAGE)
            fun quoted(name: String, said: String) = if (said.isEmpty()) "'@$name'" else "'@$name $said'"
            return listOfNotNull(
                tags[FPS]?.takeIf { fps(it) == null }
                    ?.let { "${quoted(FPS, it)}: write a whole number from 1 to ${ShaderClock.MAX_FPS}" },
                tags[SETTLES]?.takeIf { settles(it) == null }
                    ?.let { "${quoted(SETTLES, it)}: write the seconds, from ${number(MIN_SETTLES)} to ${number(MAX_SETTLES)}" },
                tags[STILL]?.takeIf { still(it) == null }
                    ?.let { "${quoted(STILL, it)}: write the seconds, from 0 to ${number(MAX_STILL)}" },
                images.firstOrNull()?.takeIf { image(it) == null }
                    ?.let { "${quoted(IMAGE, it)}: write '@$IMAGE photo Photo', a name that Kolahal doesn't set, then a label" },
            ) + images.drop(1).map { "${quoted(IMAGE, it)}: a shader takes one photo, so this line is left out" }
        }

        /** [x] as people write it: 60, not 60.0. */
        private fun number(x: Float): String = if (x == x.toInt().toFloat()) x.toInt().toString() else x.toString()

        /** The uniforms [source] declares, in order. One declaration can have several names. */
        fun uniforms(source: String): List<Uniform> =
            UNIFORM.findAll(COMMENTS.replace(source, " ")).flatMap { m ->
                val layout = m.groupValues[1]
                val type = m.groupValues[2]
                m.groupValues[3].split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { name ->
                    Uniform(
                        name = name.substringBefore('[').trim(),
                        type = type,
                        color = layout.isNotEmpty(),
                        array = '[' in name,
                        length = name.substringAfter('[', "").substringBefore(']').trim().toIntOrNull(),
                    )
                }
            }.toList()

        /**
         * What keeps [source] from being used, checked before it is compiled: its size, its input
         * and the types of the uniforms the host sets. Empty when it can be tried.
         */
        fun problems(source: String): List<String> = buildList {
            if (source.toByteArray().size > MAX_BYTES) add("the file is larger than ${MAX_BYTES / 1024} KB")
            val all = uniforms(source)
            if (all.none { it.name == INPUT && it.type == "shader" && !it.array }) {
                add("it needs 'uniform shader $INPUT;', the surface it draws over")
            }
            val header = header(source)
            val image = linesOf(header, IMAGE).firstOrNull()?.let(::image)
            for (u in all) {
                if (u.name == INPUT) continue
                val counts = KNOWN[u.name]
                val declared = "${u.type}${if (u.array) "[]" else ""}"
                when {
                    image != null && u.name == image.name ->
                        if (u.type != "shader" || u.array) add("'${u.name}' must be a shader, not $declared")
                    image != null && u.name == image.size ->
                        if (u.floats != 2) add("'${u.name}' must be a float2, not $declared")
                    u.type == "shader" ->
                        add("'${u.name}': the only shader inputs are $INPUT and a photo's ('// @$IMAGE ${u.name} Photo')")
                    counts == null -> Unit
                    u.floats !in counts ->
                        add("'${u.name}' must be a ${typeNames(counts)}, not ${u.type}${if (u.array) "[]" else ""}")
                }
            }
            if (image != null) {
                if (all.none { it.name == image.name }) add("'@$IMAGE ${image.name}' needs 'uniform shader ${image.name};', the photo")
                if (all.none { it.name == image.size }) add("'@$IMAGE ${image.name}' needs 'uniform float2 ${image.size};', its size")
            }
            val lines = linesOf(header, ShaderParam.DIRECTIVE)
            if (lines.size > ShaderParam.MAX) add("it has ${lines.size} parameters, and can have ${ShaderParam.MAX}")
            val seen = HashSet<String>()
            for (line in lines) {
                val param = ShaderParam.read(line)
                if (param == null) {
                    add("'@param $line' can't be read: write '@param amount 0.0..2.0 = 1.0 Title' or '@param shape a|b = a Title'")
                    continue
                }
                val name = param.name
                when {
                    name in KNOWN || name == INPUT || (image != null && (name == image.name || name == image.size)) ->
                        add("'$name' can't be a parameter: Kolahal sets it")
                    !seen.add(name) -> add("the parameter '$name' is there twice")
                    all.none { it.name == name && it.floats == 1 } -> add("the parameter '$name' needs 'uniform float $name;'")
                }
            }
            val lists = linesOf(header, Data.DIRECTIVE)
            if (lists.size > Data.MAX) add("it has ${lists.size} @data lines, and can have ${Data.MAX}")
            for (line in lists) {
                val data = Data.read(line)
                if (data == null) {
                    add("'@data $line' can't be read: write '@data electrons 8', a name that Kolahal doesn't set and 1 to ${Data.MAX_LENGTH} numbers")
                    continue
                }
                val name = data.name
                when {
                    image != null && (name == image.name || name == image.size) ->
                        add("'@data $name' can't be read: write '@data electrons 8', a name that Kolahal doesn't set and 1 to ${Data.MAX_LENGTH} numbers")
                    // The parameters' names are in it too.
                    !seen.add(name) -> add("the name '$name' is there twice")
                    all.none { it.name == name && it.type == "float" && it.length == data.length } ->
                        add("'@data $name' needs 'uniform float $name[${data.length}];'")
                }
            }
        }

        private fun typeNames(counts: List<Int>): String =
            counts.joinToString(" or ") { if (it == 1) "float" else "float$it" }

        /** [message] as the compiler gives it: "error: 12: unknown identifier 'x'", with more lines after. */
        fun compileError(message: String): CompileError {
            val m = ERROR.find(message)
                ?: return CompileError(
                    null,
                    message.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "it doesn't compile",
                )
            return CompileError(m.groupValues[1].toIntOrNull(), m.groupValues[2].trim())
        }
    }
}
