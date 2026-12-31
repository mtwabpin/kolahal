// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.PluginPack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The shader files on the phone, `files/shaders/<name>.agsl`: installed from a source ([ShaderStore] has where from), or the
 * user's own, which arrive as scripts do (from the script folder, `script import`, or a picked file).
 * - Those that came with Kolahal up to 1.15 become such files after the update ([ShaderBox], [moveIn]). Until then every
 *   read here answers from the box.
 * - Names load at start ([load]), so `screen.shader` accepts and completes them at once. What people set
 *   for shaders loads then too, off the main thread.
 * - What goes wrong with a shader is a line in the log. Shaders need Android 13 ([supported]).
 */
object Shaders {
    /** Android 13, the first with AGSL. */
    const val MIN_SDK = Build.VERSION_CODES.TIRAMISU

    /** What a phone with an older Android is told. */
    const val NEEDS = "Shaders need Android 13 or newer"

    val supported: Boolean get() = Build.VERSION.SDK_INT >= MIN_SDK

    /** The folder for shaders, in Kolahal's files and in the script folder. */
    const val DIR = "shaders"

    private val _version = MutableStateFlow(0)

    /** Grows when a shader file is added, changed or removed. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var installed: List<String> = emptyList()

    /** Every shader's name, in order: the installed ones and the user's own. Empty until [load] runs. */
    val names: List<String> get() = installed

    /** What people set is read with the first names; later, it is what is in memory. */
    @Volatile
    private var paramsRead = false

    /**
     * The first read of what people set and scripts gave ([load]), on a thread of [scope]: it opens the
     * database, and home's first frame has no shader in it. Null in a process that never called [load].
     */
    @Volatile
    private var settings: Lazy<Unit>? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The problems already put in the log, so a redraw doesn't repeat them. */
    private val reported = ConcurrentHashMap.newKeySet<String>()

    private fun dir(context: Context) = File(context.filesDir, DIR)
    private fun file(context: Context, name: String) = File(dir(context), "$name.${ShaderCatalog.EXT}")

    /** A version of shader [name] that isn't used yet ([ShaderStore.update]). Its name is no shader's ([ShaderCatalog.nameOf]). */
    internal fun heldFile(context: Context, name: String) = File(dir(context), "$name.${ShaderCatalog.EXT}.next")

    @Volatile
    private var theBox: ShaderBox? = null

    /** The shaders of 1.15, for a phone that had it ([ShaderBox]). `intro_shown` is set by the first start, and only read here. */
    private fun box(context: Context): ShaderBox = theBox ?: synchronized(this) {
        theBox ?: (context.applicationContext ?: context).let { app ->
            ShaderBox(
                dir(app),
                existing = { Stores.LAUNCHER.open(app).getBoolean(Stores.INTRO_SHOWN, false) },
                open = { app.assets.open(ShaderBox.ASSET) },
                write = ::write,
                lock = this,
            )
        }.also { theBox = it }
    }

    /** Whether shader [name] is one of 1.15 that has no file yet ([ShaderBox]). It is installed all the same. */
    internal fun inBox(context: Context, name: String): Boolean = name in box(context).waiting()

    /**
     * After an update from 1.15 or older, makes the shaders that came with it installed ones ([ShaderBox.move]), from
     * kolahal-scripts. Nothing on the screen changes, so [version] doesn't grow. Does nothing once that is done, and on a new
     * installation. Throws when something can't be written: the next start goes on. Main process, not on its main thread.
     */
    fun moveIn(context: Context) {
        val box = box(context)
        if (box.finished()) return
        box.move { ShaderStore(context).recordShared(it) }
        readNames(context)
    }

    /** A new installation starts with no shaders: called at the first start, before that counts as one. Throws when it can't be kept. */
    fun startWithNone(context: Context) {
        box(context).finish()
        load(context)
    }

    /**
     * Reads the shaders' names. Called at start, before home is drawn. The first time, it also
     * reads what people set and scripts gave, off the main thread ([settings]), except the live
     * wallpaper's shader where there are shaders: the wallpaper's writer starts with home.
     */
    fun load(context: Context) {
        // First: what is read beside this asks which shaders there are ([ShaderStill.load], [ShaderParams.moveFade]).
        readNames(context)
        if (!paramsRead) {
            paramsRead = true
            val app = context.applicationContext
            if (supported) WallpaperChoice.load(app)
            readSoon({
                // A read that fails leaves that part empty, as before anything was set; home goes on.
                runCatching { ShaderWords.load(app) }
                // Together: values that couldn't be read aren't taken over, and the next start does it.
                runCatching {
                    ShaderParams.load(app)
                    ShaderParams.moveFade(app)
                }
                runCatching { ShaderParams.readFade(app) }
                if (!supported) runCatching { WallpaperChoice.load(app) }
                runCatching { ShaderValues.load(app) }
                runCatching { ShaderStill.load(app) }
            }) { read -> scope.launch { read() } }
        }
        _version.update { it + 1 }
    }

    /** One at a time, so a list read before a file came never replaces the one read after. */
    @Synchronized
    private fun readNames(context: Context) {
        val files = dir(context).list().orEmpty().mapNotNull(ShaderCatalog::nameOf)
        installed = (files + box(context).waiting()).distinct().sorted()
    }

    /**
     * Waits until the first read of what people set and scripts gave is done ([load]). If it hasn't
     * started yet, it reads them on this thread. Before a shader is read to be drawn, so a parameter
     * starts at the value it follows instead of gliding to it; and before a notification is looked at.
     */
    internal fun settingsRead() {
        settings?.value
    }

    /** Makes [read] the first read that [settingsRead] waits for, and has [start] run it on another thread. It runs once. */
    internal fun readSoon(read: () -> Unit, start: (run: () -> Unit) -> Unit) {
        val once = lazy(read)
        settings = once
        start { once.value }
    }

    /** Whether there is a shader [name]. */
    fun exists(name: String): Boolean = name in installed

    /**
     * The code of shader [name]; null when there is none. Reads a file: not on the main thread. Everything that draws a
     * shader reads its code here, so this waits for [settingsRead].
     */
    fun source(context: Context, name: String): String? {
        runCatching { settingsRead() }
        return if (exists(name)) sourceAnywhere(context, name) else null
    }

    /**
     * The code of shader [name], as [source], for a plugin's card and picture: the ":script" process never calls [load],
     * so this looks for the file itself. [name] is one a shader can have. Not on the main thread.
     */
    fun sourceAnywhere(context: Context, name: String): String? = runCatching {
        val file = file(context, name)
        fun read() = file.takeIf { it.isFile }?.readText()
        // Its file may come from the box between the two, in the main process.
        read() ?: box(context).code(name) ?: read()
    }.getOrNull()

    /** The code that shader [name] of 1.15 has in the box ([ShaderBox.original]), whatever file there is; null for any other. Not on the main thread. */
    internal fun original(context: Context, name: String): String? = runCatching { box(context).original(name) }.getOrNull()

    /** The code of the template [name] ([ShaderCatalog.TEMPLATES]). */
    fun template(context: Context, name: String): String =
        context.assets.open("$DIR/$name.${ShaderCatalog.EXT}").use { it.readBytes().toString(Charsets.UTF_8) }

    /** Whether [name] is a template ([ShaderCatalog.TEMPLATES]) and no shader of the user's has its name. */
    fun isTemplate(name: String): Boolean = name in ShaderCatalog.TEMPLATES && name !in installed

    /**
     * Saves a copy of the template [template] as a shader of the user's, under a free name
     * ([ShaderCatalog.yourName]): none of the user's shaders has it, and [taken] doesn't say it is taken.
     * Returns its name and its code. Reads a file: not on the main thread.
     */
    fun fromTemplate(context: Context, template: String, taken: (String) -> Boolean = { false }): Pair<String, String> {
        val code = template(context, template)
        val name = ShaderCatalog.yourName(template) { exists(it) || taken(it) }
        save(context, name, code)
        return name to code
    }

    /**
     * Saves shader [name] with code [code]. When it can't be written, the file there was stays as it is. When
     * `screen.shader` names it already, such as from a restored backup, it is on from now.
     */
    fun save(context: Context, name: String, code: String) {
        require(ShaderCatalog.valid(name)) { "'$name' can't be a shader's name" }
        require(code.toByteArray().size <= ShaderMeta.MAX_BYTES) { "larger than ${ShaderMeta.MAX_BYTES / 1024} KB" }
        val came = !exists(name)
        write(file(context, name), code)
        load(context)
        val conf = Config.get(context)
        // The setting's value counts from now, and home reads settings again only when one was set.
        if (came && conf.stored(Keys.SCREEN_SHADER) == name) conf.keep(Keys.SCREEN_SHADER, name)
    }

    /** Writes [code] under another name first, so [target] is always whole: the old code, or the new. */
    @Synchronized
    internal fun write(target: File, code: String) {
        target.parentFile?.mkdirs()
        // Not a shader's name ([ShaderCatalog.nameOf]), so a list read meanwhile doesn't show it.
        val part = File(target.parentFile, target.name + ".part")
        try {
            // On the storage before it takes the place of the one there, so a phone that goes off now has one or the other.
            FileOutputStream(part).use {
                it.write(code.toByteArray())
                it.fd.sync()
            }
            if (!part.renameTo(target)) throw IOException("the shader can't be saved")
        } finally {
            part.delete()
        }
    }

    /**
     * Deletes shader [name], and where it came from ([ShaderStore]). False when there is none. One that was on is off
     * then: a file of the same name that comes later doesn't turn itself on. The photos ([ShaderImages]) of the user's own go
     * too; one from a list, edited or not, finds them again when it is installed. Its parameters stay in any case.
     * The text that its editor couldn't save goes ([EditorTexts.unsavedShader]).
     */
    fun remove(context: Context, name: String): Boolean {
        val listed = ShaderStore(context).origin(name) != null
        val conf = Config.get(context)
        val on = conf[Keys.SCREEN_SHADER] == name
        val gone = synchronized(this) {
            val box = box(context)
            val boxed = name in box.waiting()
            val kept = runCatching { box.removed(name) }
            val deleted = file(context, name).delete()
            // On a full phone the file it had made room.
            if (kept.isFailure) box.removed(name)
            deleted || boxed
        }
        if (gone) {
            if (on) conf.reset(Keys.SCREEN_SHADER)
            ShaderStore(context).forget(name)
            if (!listed) ShaderImages.removeAll(context, name)
        }
        load(context)
        // After [load]: a save of its editor under way sees that the shader is gone, or this comes after it.
        if (gone) EditorTexts.unsavedShader(context, name).delete()
        return gone
    }

    /** What the compiler says is wrong with [code], or null when it compiles. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun compileError(code: String): ShaderMeta.CompileError? = try {
        RuntimeShader(code)
        null
    } catch (e: RuntimeException) {
        ShaderMeta.compileError(e.message.orEmpty())
    }

    // ---- using one ------------------------------------------------------------------------

    /**
     * What keeps shader [name] from being used: its first problem ([ShaderMeta.problems]), or the
     * compiler's error where Android has the compiler. Null when nothing does. Not on the main thread.
     */
    fun problem(context: Context, name: String): String? = fault(context, name)?.toString()

    /** The same as [problem], with the line the compiler names, when it names one. */
    private fun fault(context: Context, name: String): ShaderMeta.CompileError? {
        val source = source(context, name) ?: return ShaderMeta.CompileError(null, "its file can't be read")
        ShaderMeta.problems(source).firstOrNull()?.let { return ShaderMeta.CompileError(null, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            compileError(source)?.let { return it }
        }
        return null
    }

    /** The parameters of shader [name] that are its own ([ShaderMeta.ownParams]); none when it can't be read. Reads a file: not on the main thread. */
    fun params(context: Context, name: String): List<ShaderParam> =
        source(context, name)?.let { ShaderMeta.parse(it).ownParams }.orEmpty()

    /** The parameter of shader [name] that `screen.shader-fade` sets ([ShaderMeta.fade]), if it has one. Reads a file: not on the main thread. */
    fun fade(context: Context, name: String): ShaderParam? = source(context, name)?.let { ShaderMeta.parse(it).fade }

    /** Whether [name] is a one-off shader ([ShaderPlay]). Reads a file: not on the main thread. */
    fun once(context: Context, name: String): Boolean =
        source(context, name)?.let { ShaderMeta.parse(it).once } != null

    /**
     * What checking a shader found: its [problem] (null: none), the uniforms Kolahal [sets], those left [unset],
     * its [params], how often it is drawn while it moves ([pace]), and the header's lines that were left out ([warnings]).
     * [line]: the line of the problem, counted from 1, when the compiler names one. [image]: its photo, as the header's
     * `@image` line was read (optional or required).
     */
    class Check(
        val problem: String?,
        val sets: List<String>,
        val unset: List<String>,
        val animated: Boolean,
        val params: List<ShaderParam> = emptyList(),
        val pace: ShaderClock.Pace = ShaderClock.Pace.DEFAULT,
        val warnings: List<String> = emptyList(),
        val line: Int? = null,
        val image: ShaderMeta.Image? = null,
    )

    /** Compiles shader [name] and reads its uniforms. Null when it can't be read. Not on the main thread. */
    fun check(context: Context, name: String): Check? {
        val source = source(context, name) ?: return null
        val meta = ShaderMeta.parse(source)
        val fault = fault(context, name)
        return Check(
            fault?.toString(),
            meta.sets(),
            meta.unset(),
            meta.animated,
            meta.params,
            ShaderClock.Pace.of(meta),
            ShaderMeta.warnings(source),
            fault?.line,
            meta.image,
        )
    }

    /**
     * Turns shader [name] on, also one that was turned off because Kolahal stopped. Returns why it can't be
     * used, and then the one that is on stays; null when it is on. Not on the main thread: it compiles.
     */
    fun use(context: Context, name: String): String? {
        if (!supported) return NEEDS
        if (once(context, name)) return "it is a one-off: 'shader play $name' plays it"
        problem(context, name)?.let { return it }
        val safety = ShaderSafety.get(context)
        safety.turnedOn()
        safety.last = name
        Config.get(context).set(Keys.SCREEN_SHADER, name)
        return null
    }

    /** Turns shaders off. Returns the one that was on, which `shader on` turns on again; null when none was. */
    fun off(context: Context): String? {
        val conf = Config.get(context)
        val was = conf[Keys.SCREEN_SHADER]
        if (was == ShaderCatalog.OFF) return null
        ShaderSafety.get(context).last = was
        conf.set(Keys.SCREEN_SHADER, ShaderCatalog.OFF)
        return was
    }

    // ---- what it says in the log ----------------------------------------------------------

    /**
     * Logs [problem] with shader [name], once per [id] (and kind of trouble) while Kolahal runs: a
     * redraw doesn't repeat it. A tap on the line checks the shader.
     */
    fun report(context: Context, name: String, id: String, problem: String) {
        if (reported.add("$id: $problem")) log(context, LogKind.ERROR, problemLine(name, problem), "shader check $name")
    }

    private val _missed = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    /**
     * The shaders that plugins asked for since Kolahal started and that weren't installed, each with the plugins that did.
     * The Shaders tab names those of plugins that are still here ([com.mtwabpin.kolahal.widgets.ShaderUses.missing]).
     */
    val missed: StateFlow<Map<String, Set<String>>> = _missed.asStateFlow()

    /** [plugin] wants to draw shader [name], and it isn't installed. */
    fun miss(name: String, plugin: String) {
        if (ShaderCatalog.valid(name)) _missed.update { it + (name to it[name].orEmpty() + plugin) }
    }

    /** What is said of shaders [names] that something uses and that aren't installed. A tap gets them ([getCommand]). */
    fun missingLine(names: List<String>): String =
        (if (names.size == 1) "The shader ${names.single()} isn't installed" else "Shaders that aren't installed: ${names.joinToString()}") +
            "\nTap to get ${if (names.size == 1) "it" else "them"}"

    /** The command that installs shaders [names]. */
    fun getCommand(names: List<String>): String = "shader get ${names.joinToString(" ")}"

    /** Logs that [plugin] shows the shader [name], which isn't installed: once while Kolahal runs. A tap gets it. */
    fun reportMissing(context: Context, plugin: String, name: String) {
        miss(name, plugin)
        if (reported.add("$plugin/$name: missing")) log(
            context, LogKind.INFO, "$plugin shows the shader $name, which isn't installed\nTap to get it", getCommand(listOf(name)),
        )
    }

    /**
     * Logs what is wrong with shader [name] on a card of [plugin]'s, once per [id] while Kolahal runs. The card shows its
     * texts alone. A tap on the line opens the plugin's code.
     */
    fun reportCard(context: Context, plugin: String, name: String, id: String, problem: String) {
        if (reported.add("$id: $problem")) log(
            context, LogKind.ERROR, "The shader $name of $plugin can't be drawn\n${problem.replaceFirstChar { it.uppercase() }}", "plugin edit $plugin",
        )
    }

    /** Logs that a card names shader [name] as its scene and draws without it, and why ([problem]): once while Kolahal runs. */
    fun reportScene(context: Context, name: String, problem: String) {
        if (reported.add("$name: scene")) log(
            context, LogKind.ERROR, "A card can't show the shader $name\n${problem.replaceFirstChar { it.uppercase() }}", "shader check $name",
        )
    }

    /** Logs that home's pages slide, as this phone can't draw the page turn [name] (`home.page-turn`), and why ([problem]): once while Kolahal runs. */
    fun reportTurn(context: Context, name: String, problem: String) {
        if (reported.add("$name: page turn")) log(
            context, LogKind.ERROR, "The page turn $name can't be drawn, so pages slide\n${problem.replaceFirstChar { it.uppercase() }}", "config ${Keys.HOME_PAGE_TURN.key}",
        )
    }

    /**
     * The log's words when shader [name] can't be used for [problem] (what [use] or [problem] returns, or a
     * compiler's error): that it can't be used, then the problem on the line under it.
     */
    fun problemLine(name: String, problem: String): String =
        "Shader $name can't be used\n${problem.replaceFirstChar { it.uppercase() }}"

    /**
     * Turns the shader of [id] off for [why] until its code changes or the user turns it on again
     * ([ShaderSafety.trip]); one line says so. After several in a row that [count][counts], `screen.shader` goes off.
     */
    fun turnOff(context: Context, id: String, why: String, counts: Boolean = true) {
        val app = context.applicationContext
        val count = ShaderSafety.get(app).trip(id, why, counts) ?: return
        val off = counts && count >= ShaderSafety.MAX_TRIPS
        if (off) Config.get(app).set(Keys.SCREEN_SHADER, ShaderCatalog.OFF)
        val again =
            if (off) "screen.shader is off after $count times" else "'shader on' turns it on again"
        log(
            app, LogKind.ERROR,
            "Shader ${ShaderSafety.nameOf(id)} turned off\n${why.replaceFirstChar { it.uppercase() }}\n$again",
            "shader", copy = if (off) null else "shader on",
        )
    }

    /** Logs that the live wallpaper gave shader [name] up ([WallpaperGuard]), and how to try it again. */
    fun reportWallpaper(context: Context, name: String) = log(
        context, LogKind.ERROR,
        "Shader $name turned off as the wallpaper\n${WallpaperGuard.WHY.replaceFirstChar { it.uppercase() }}\n'wallpaper shader $name' tries it again",
        "wallpaper", copy = "wallpaper shader $name",
    )

    /** Two fingers held on home: no shader, whatever it did to the screen. One line says how to get it back. */
    fun offByHand(context: Context) {
        val app = context.applicationContext
        val was = off(app) ?: return
        log(
            app, LogKind.INFO,
            "Shader $was turned off\nTwo fingers were held on the screen\n'shader on' turns it on again",
            "shader", copy = "shader on",
        )
    }

    /** Logs [text]: a tap runs [command], and Copy gives [copy] when there is one. */
    private fun log(context: Context, kind: LogKind, text: String, command: String, copy: String? = null) {
        val app = context.applicationContext
        // Off the main thread: it writes to the database. A line that can't be written must not stop home.
        scope.launch {
            runCatching {
                LogRepository.get(app).add(kind, text, ctx = LogContext.of(LogContext.RUN to command, LogContext.COPY to copy))
            }
        }
    }

    /** The name of shader [name] on a card of [plugin]'s, as [ShaderSafety] marks it. */
    fun cardName(plugin: String, name: String): String = "$plugin/$name"

    @Volatile
    private var recovered = false

    /**
     * Before the marks in [safety] are first looked at: those that 1.15 left are named as they are now
     * ([ShaderSafety.renew]). Reads files, the first time after the update. Any process.
     */
    internal fun renewMarks(context: Context, safety: ShaderSafety) = safety.renew { old ->
        val marked = ShaderSafety.nameOf(old)
        // On a plugin's card and in its picture, the plugin's name is before the shader's ([cardName]).
        val name = marked.substringAfter('/')
        val code = if (name == marked) sourceAnywhere(context, name) else PluginPack.shader(context, marked.substringBefore('/'), name)
        ShaderSafety.renewed(old, code, original(context, name))
    }

    /**
     * Once per process, before a shader is first drawn on home or behind a widgets page: a shader that was on
     * screen when Kolahal last crashed or hung is turned off ([recoverFrom]). A second caller meanwhile waits until
     * that is done, so it doesn't draw a shader that is about to be turned off.
     */
    fun recover(context: Context) {
        if (recovered) return
        synchronized(this) {
            if (recovered) return
            try {
                // The marks are those of this process: home's, or those of the pictures of plugins ([ShaderSafety.drawn]).
                val process = context.packageName + if (Singleton.inPicturesProcess) ":pictures" else ""
                recoverFrom(context, ShaderSafety.lastExit(context, process))
            } finally {
                recovered = true
            }
        }
    }

    /**
     * What [recover] does after Kolahal ended by [exit]: each shader marked behind a widgets page
     * ([ShaderSafety.pageRecover]) and the one marked on home ([ShaderSafety.recover]) is turned off, with a line.
     * Home's goes last, so it is the turned-off one that home reads; the pages' stay kept from the pages.
     * Only home's counts toward `screen.shader`: one crash can find several shaders marked behind pages, and
     * `screen.shader` going off would not keep them from the pages anyway.
     */
    internal fun recoverFrom(context: Context, exit: ShaderSafety.Exit) {
        val safety = ShaderSafety.get(context)
        renewMarks(context, safety)
        safety.pageRecover(exit).forEach {
            // A plugin's card marks its shader with the plugin's name before it ([cardName]).
            val where = if ('/' in it) "on a plugin's card" else "behind a widgets page"
            turnOff(context, it, "Kolahal stopped while it was $where", counts = false)
        }
        val id = safety.recover(exit) ?: return
        turnOff(context, id, "Kolahal stopped while it was on")
    }
}
