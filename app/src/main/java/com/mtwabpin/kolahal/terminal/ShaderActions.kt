// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.net.Uri
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptFiles
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.UndoneUpdate
import com.mtwabpin.kolahal.shader.ParamTarget
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderOverApps
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderSuits
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.UsageValues
import com.mtwabpin.kolahal.shader.UsageWatch
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import com.mtwabpin.kolahal.widgets.ShaderUses
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * One shader as the Shaders screen shows it.
 * - [yours]: the user wrote or imported it; no source has it as [origin].
 * - [turnedOff]: the watchdog or the safe mode turned it off ([ShaderSafety]), for the reason [why] when
 *   that is known.
 * - [origin]: for one from Get shaders, whether it was edited and whether the list has a newer
 *   version, which is then [latest].
 */
data class ShaderRow(
    val name: String,
    val yours: Boolean,
    val code: String,
    val turnedOff: Boolean = false,
    val why: String? = null,
    val origin: ScriptCatalog.Copy? = null,
    val latest: SharedShader? = null,
) {
    /** What its header says. Read once, as the rows are made. */
    val meta: ShaderMeta = ShaderMeta.parse(code)
    val title: String get() = meta.title ?: name

    /** Whether its code is nowhere else: the user wrote it, or edited it. Then it is removed, which asks first, and not uninstalled. */
    val own: Boolean get() = origin == null || origin.edited
}

/**
 * What the Shaders screen and Get shaders do: turn a shader on or off, import, check, edit, copy and
 * remove the user's own, and install shared ones.
 *
 * The shared lists are those of Get plugins ([ScriptActions.sharedScripts]): one download has
 * both. The view model holds one as `shaderActions`.
 */
class ShaderActions(
    private val context: Context,
    private val scripts: ScriptActions,
    private val host: ScriptActions.Host,
) : ParamTarget {
    private val config = Config.get(context)
    private val safety by lazy { ShaderSafety.get(context) }
    private val store by lazy { ShaderStore(context, scripts.scriptCatalog) }
    private val folder by lazy { ScriptFolder(context) }

    // ---- the list --------------------------------------------------------------------------

    /** The shaders and plugins that are being installed or updated ([ScriptActions.getting]). */
    val getting: StateFlow<Set<String>> get() = scripts.getting

    /** Grows when a setting changes: [inUse] may be another shader then. */
    val settings: StateFlow<Int> get() = config.version

    /** Grows when a shader is turned off by itself, or may be drawn again. */
    val trips: StateFlow<Int> get() = safety.version

    /** The shader that is set, or [ShaderCatalog.OFF]. */
    fun inUse(): String = config[Keys.SCREEN_SHADER]

    /** The installed shaders and the user's own, by name. Reads files: not on the main thread. */
    fun rows(): List<ShaderRow> {
        val latest = store.cached()
        return Shaders.names.mapNotNull { name ->
            val code = Shaders.source(context, name) ?: return@mapNotNull null
            val off = safety.isTripped(name, code)
            val origin = store.copy(name, code, latest)
            ShaderRow(
                name = name,
                yours = origin == null,
                code = code,
                turnedOff = off,
                why = if (off) safety.why() else null,
                origin = origin,
                latest = if (origin != null) store.entry(name, latest) else null,
            )
        }
    }

    /** The shaders that something names and that aren't installed ([ShaderUses.missing]). */
    suspend fun missing(): List<String> = withContext(Dispatchers.IO) { ShaderUses.missing(context) }

    private val _problems = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Why each shader that was tried last couldn't be used, by name, until it can or its file changes. */
    val problems: StateFlow<Map<String, String>> = _problems.asStateFlow()

    private fun forgetProblems(names: Collection<String>) = _problems.update { it - names.toSet() }

    /** Shader [name] was saved in its editor's window ([EditorSaves]): what was found wrong with it before is forgotten. */
    fun forget(name: String) = forgetProblems(listOf(name))

    // ---- using one -------------------------------------------------------------------------

    /** Turns [name] on, if it compiles. Otherwise the one that is on stays, and the screen says why. */
    fun use(name: String) = host.io {
        val why = Shaders.use(context, name)
        if (why == null) {
            forgetProblems(listOf(name))
            wallpaperWarning(context, name)?.let { host.notice(it) }
        } else {
            _problems.update { it + (name to why) }
            host.notice("Shader $name: $why", error = true)
        }
    }

    /**
     * Play on the Shaders screen: the one-off shader [name] plays over the screen, which stays, or over home once it is
     * in front. As `shader play`, one that doesn't compile doesn't play, and the screen says why. Unlike it, [name]
     * plays at once: one that plays ends, with nothing said, and a tap on the one that plays starts it again. One that
     * was turned off is on again by this tap, as a shader over home is by the tap that uses it, but only when it plays.
     */
    fun playHere(name: String) = host.io {
        val why = Shaders.problem(context, name)
        if (why != null) {
            _problems.update { it + (name to why) }
            host.notice(Shaders.problemLine(name, why), error = true)
        } else {
            val safety = ShaderSafety.get(context)
            ShaderPlay.play(name, null, replace = true) {
                if (safety.tripped()?.let(ShaderSafety::nameOf) == name) safety.turnedOn()
            }
        }
    }

    /** The screens Kolahal's live wallpaper is on now; null for neither. Whether it gave its shader up is read too ([WallpaperChoice.turnedOff]). */
    suspend fun wallpaperWhere(): WallpaperChoice.Where? = withContext(Dispatchers.IO) {
        WallpaperChoice.look(context)
        WallpaperChoice.shown(context).where
    }

    /**
     * [name] is the live wallpaper's shader, shown in Android's own preview, where people set it: always,
     * also when Kolahal's wallpaper is the phone's already, as `wallpaper shader <name>` does. There the
     * person sees it and says where it goes, the home screen, the lock screen or both. One that this phone can't draw
     * isn't, as the wallpaper would be empty: the one it has stays, and the screen says why.
     */
    fun setWallpaper(name: String) = host.io {
        Shaders.problem(context, name)?.let { why ->
            _problems.update { it + (name to why) }
            host.notice(Shaders.problemLine(name, why), error = true)
            return@io
        }
        forgetProblems(listOf(name))
        WallpaperChoice.set(context, name)
        if (runCatching { context.startActivity(WallpaperChoice.preview(context)) }.isFailure) {
            host.notice("This phone has no preview for live wallpapers", error = true)
        }
    }

    /** How much of the wallpaper shows behind the log, in percent. */
    fun wallpaper(): Int = config[Keys.LOG_WALLPAPER]

    /** No shader. `shader on` turns the last one on again. */
    fun off() = host.io { Shaders.off(context) }

    // What its parameters are, as home uses them ([ParamTarget]).
    override val values: StateFlow<Map<String, Map<String, String>>> get() = ShaderParams.values
    override val follows: StateFlow<Map<String, Map<String, String>>> get() = ShaderParams.follows
    override val formulas: StateFlow<Map<String, Map<String, String>>> get() = ShaderParams.formulas

    /** Sets [param] of [name], and keeps it. */
    override fun setParam(name: String, param: ShaderParam, value: Float) = ShaderParams.set(context, name, param, value)

    override fun tryOut(name: String, param: ShaderParam, value: Float) = ShaderParams.tryOut(name, param, value)

    /** [param] of [name] follows the value [id], with [formula] if there is one; null for no value. */
    override fun follow(name: String, param: ShaderParam, id: String?, formula: String?) =
        ShaderParams.setFollow(context, name, param, id, formula)

    /** The one-off shader [name] plays when a notification has one of [words], with commas between; blank for never. */
    fun setWords(name: String, words: String) = ShaderWords.set(context, name, words)

    /** Whether Kolahal may see notifications. */
    fun seesNotifications(): Boolean = NotificationActions.isEnabled(context)

    /** Whether moving shaders are drawn as one frame (`screen.shader-still`). */
    fun still(): Boolean = config[Keys.SHADER_STILL]

    /** Whether this build, this Android and this phone can play a one-off shader over other apps ([ShaderOverApps.offered]). */
    val overAppsOffered: Boolean get() = ShaderOverApps.offered(context)

    /**
     * The values there are to follow, for the Follow menu: Kolahal's, and those of the scripts that are on. The rows
     * of days and blocks ([UsageValues.series]) aren't there: `shader follow` and a header's `@follow` take them.
     */
    override suspend fun sources(): List<ShaderValues.Source> = withContext(Dispatchers.IO) { sources(context, series = false, fresh = true) }

    /** Which shaders' parameters follow the values of [script], by the value's name: "rain (amount)". */
    suspend fun followers(script: String): Map<String, List<String>> = withContext(Dispatchers.IO) {
        Shaders.names.flatMap { name -> Shaders.params(context, name).map { name to it } }
            .mapNotNull { (shader, param) ->
                val id = ShaderParams.follow(shader, param)?.takeIf { it.startsWith("$script.") } ?: return@mapNotNull null
                id.substringAfter('.') to "$shader (${param.name})"
            }
            .groupBy({ it.first }, { it.second })
    }

    /** The phone as it is now, for the values that Kolahal gives. */
    override fun phone(): ShaderValues.Phone = phone(context)

    /** The parameters of [name] are as it comes. */
    override fun resetParams(name: String) = ShaderParams.reset(context, name)

    /** Whether Lab's pictures are on ([Lab.Feature.PICTURE]): a scene's details then have Make a picture. */
    fun picturesOn(): Boolean = Lab.has(config, Lab.Feature.PICTURE)

    /** Compiles [name] and reads its uniforms. Null when it can't be read. */
    suspend fun check(name: String): Shaders.Check? =
        withContext(Dispatchers.IO) { Shaders.check(context, name) }

    // ---- the editor ------------------------------------------------------------------------

    /**
     * Opens shader [name] in the editor, a window of its own ([UiEvent.OpenShaderEditor]). A name that isn't a
     * shader's, or one that can't be read, is said here instead, and no window opens. Reads a file, on
     * the view model's thread.
     */
    fun edit(name: String) = host.io {
        if (!Shaders.exists(name)) return@io host.notice("No shader '$name'", error = true)
        Shaders.source(context, name)
            ?: return@io host.notice("Shader $name can't be read", error = true)
        host.emit(UiEvent.OpenShaderEditor(name))
    }

    // ---- files -----------------------------------------------------------------------------

    /** Add shader → Import a file: each `.agsl` file becomes one of the user's own shaders. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        host.fileOp("import") {
            val r = ScriptFiles(context).importShaders(uris)
            forgetProblems(r.shaders)
            host.notice(
                listOfNotNull(
                    r.shaders.takeIf { it.isNotEmpty() }?.let { "Added ${it.joinToString()}" },
                    r.skipped.takeIf { it.isNotEmpty() }?.let { "skipped ${it.joinToString()}" },
                ).joinToString(" · ").replaceFirstChar { it.uppercase() },
                error = r.shaders.isEmpty(),
            )
        }
    }

    /** Add shader → Read the script folder again. Without a script folder, it asks for one. */
    fun readFolder() {
        host.fileOp("reading the plugin folder") {
            if (folder.uri == null) return@fileOp pickFolder("Pick a plugin folder, then read it again")
            val (found, skipped) = ShaderCommands.readAgain(context, folder)
            _problems.value = emptyMap()
            host.notice(
                listOfNotNull(found, skipped).joinToString(" · "),
                error = skipped != null
            )
        }
    }

    /** Writes [name] into the script folder's `shaders` folder. Without a script folder, it asks for one. */
    fun copyToFolder(name: String) {
        host.fileOp("copy") {
            val code = Shaders.source(context, name)
                ?: throw IllegalStateException("$name can't be read")
            if (folder.uri == null) return@fileOp pickFolder("Pick a plugin folder, then copy $name again")
            host.notice("Copied $name to ${folder.exportShader(name, code)} in the plugin folder")
        }
    }

    /** The templates to start a shader from ([ShaderCatalog.TEMPLATES]), each with what its header says. Reads files: not on the main thread. */
    fun templates(): List<Pair<String, ShaderMeta>> =
        ShaderCatalog.TEMPLATES.map { it to ShaderMeta.parse(Shaders.template(context, it)) }

    /**
     * Add shader → Start from a template: a shader of the user's from [template], to edit as a file
     * ([ShaderCommands.fromTemplate]). Without a script folder it is added all the same, and the page
     * asks for a folder, as Copy does.
     */
    fun startFrom(template: String) {
        host.fileOp("copy") {
            val (name, path) = ShaderCommands.fromTemplate(context, folder, template)
            forgetProblems(listOf(name))
            if (path == null) pickFolder("Added $name\nPick a plugin folder, then Save to folder in its details writes its file")
            else host.notice("Added $name to $path\n'shader reload' reads a file you changed elsewhere", copy = "shader reload")
        }
    }

    private fun pickFolder(text: String) {
        host.notice(text)
        host.emit(UiEvent.PickScriptFolder)
    }

    // ---- a shader's photo ------------------------------------------------------------------

    /** Saves the photo at [uri], from Android's photo picker, as shader [name]'s [image], over the one before. */
    fun pickPhoto(name: String, image: ShaderMeta.Image, uri: android.net.Uri) {
        host.fileOp("Saving the photo") { ShaderImages.pick(context, name, image.name, uri) }
    }

    /**
     * Removes shader [name]'s photo [image]. Undo puts it back. One whose photo is optional draws in the theme's colors
     * again, and the line says so.
     */
    fun removePhoto(name: String, image: ShaderMeta.Image) {
        host.fileOp("Removing the photo") {
            val bytes = ShaderImages.bytes(context, name)[image.name] ?: return@fileOp
            if (!ShaderImages.remove(context, name, image.name)) return@fileOp
            host.notice(
                "Removed the ${image.label.lowercase()} of $name" +
                    if (image.required) "" else "\n${ShaderCommands.THEME_COLORS_AGAIN}",
                undo = { host.io { ShaderImages.restore(context, name, image.name, bytes) } },
            )
        }
    }

    /**
     * Removes shader [name]: the user's own, or one from a list that they edited, which is uninstalled and keeps its photos.
     * Undo puts it back, with where it came from, its photos, and on if it was.
     */
    fun remove(name: String) {
        host.fileOp("remove") {
            val code = Shaders.source(context, name) ?: return@fileOp
            val from = store.recorded(name)
            val listed = store.origin(name) != null
            val photos = if (listed) emptyMap() else ShaderImages.bytes(context, name)
            val was = inUse() == name
            val uses = ShaderUses.now(context)
            if (!Shaders.remove(context, name)) throw IllegalStateException("$name can't be removed")
            forgetProblems(listOf(name))
            host.notice(
                if (listed) ShaderCommands.uninstalled(listOf(name), name.takeIf { was }, uses) else "Removed $name",
                undo = {
                    putBack(name, code, from, photos)
                    if (was) host.io { config.set(Keys.SCREEN_SHADER, name) }
                },
            )
        }
    }

    /**
     * What Uninstall all takes away: every shader from a list that nobody edited, but those in use ([ShaderUses.now]) and
     * those that a plugin, an alias or another command names ([ShaderUses.named]).
     */
    suspend fun uninstallable(): List<String> = withContext(Dispatchers.IO) {
        val used = ShaderUses.now(context).keys + ShaderUses.named(context, Shaders.names)
        Shaders.names.filter { it !in used && unedited(it) }
    }

    private fun unedited(name: String): Boolean {
        val origin = store.origin(name) ?: return false
        return Shaders.source(context, name)?.let(origin::isCode) == true
    }

    /**
     * Uninstalls [names] at once: shaders from a list that nobody edited, so nothing is lost; one that was edited meanwhile
     * stays. The one over home is turned off first, and the message says so. What they are set to stays, with their photos,
     * for when they are installed again. Undo puts them back as they were, and that one in use unless another is by then.
     */
    fun uninstall(names: List<String>) {
        host.fileOp("uninstall") {
            val uses = ShaderUses.now(context)
            val on = inUse()
            // Each with its code and where it came from, for Undo.
            val gone = LinkedHashMap<String, Pair<String, String?>>()
            for (name in names) {
                val origin = store.origin(name) ?: continue
                val code = Shaders.source(context, name)?.takeIf(origin::isCode) ?: continue
                val from = store.recorded(name) ?: origin.text()
                if (Shaders.remove(context, name)) gone[name] = code to from
            }
            if (gone.isEmpty()) throw IllegalStateException("nothing can be removed")
            forgetProblems(gone.keys)
            val off = on.takeIf { it in gone }
            host.notice(
                ShaderCommands.uninstalled(gone.keys.toList(), off, uses),
                undo = {
                    host.io {
                        gone.forEach { (name, was) -> if (!Shaders.exists(name)) restore(name, was.first, was.second) }
                        if (off != null && inUse() == ShaderCatalog.OFF) config.set(Keys.SCREEN_SHADER, off)
                    }
                },
            )
        }
    }

    /** Undo: the user's shader [name] gets the code [code], the record [from] and its [photos] again. */
    private fun putBack(name: String, code: String, from: String?, photos: Map<String, ByteArray> = emptyMap()) = host.io {
        photos.forEach { (image, bytes) -> ShaderImages.restore(context, name, image, bytes) }
        restore(name, code, from)
    }

    private fun restore(name: String, code: String, from: String?) {
        store.record(name, from)
        Shaders.save(context, name, code)
        forgetProblems(listOf(name))
    }

    // ---- Get more -----------------------------------------------------------------------

    /** The shared lists, with the scripts' ([ScriptActions.SharedScripts.shaders] are the shaders). */
    val shared: StateFlow<ScriptActions.SharedScripts> get() = scripts.sharedScripts

    /** Where [e] stands, and why its name is taken when it is. Reads a file: not on the main thread. */
    fun state(e: SharedShader): Pair<ScriptCatalog.State, String?> {
        val state = store.state(e)
        return state to if (state == ScriptCatalog.State.NAME_TAKEN) store.taken(e) else null
    }

    /** The source that the user's shader [name] was installed from, if it was. */
    fun installedFrom(name: String): String? = store.installedFrom(name)

    /** The code of [e], downloaded once ([ScriptActions.sharedCode]) and checked against the list. */
    suspend fun sharedCode(e: SharedShader): String = withContext(Dispatchers.IO) {
        scripts.sharedCode.getOrPut(e.sha256) { store.download(e) }
    }

    /**
     * Installs [e], or updates the copy installed from its source; it isn't turned on. An update can be
     * undone. [replace]: overwrite the user's edits.
     */
    fun install(e: SharedShader, replace: Boolean = false) {
        scripts.installing(e) {
            val code = sharedCode(e)
            val before = Shaders.source(context, e.name)
            val from = store.recorded(e.name) ?: store.origin(e.name)?.text()
            store.install(e, code, replace)
            forgetProblems(listOf(e.name))
            if (before == null) host.notice("Installed ${e.name}")
            else host.notice(
                "Updated ${e.name}" + e.version.ifBlank { null }?.let { " to $it" }.orEmpty(),
                // The daily check doesn't bring back the version that is undone.
                undo = { putBack(e.name, before, UndoneUpdate.mark(from, e.sha256)) },
            )
        }
    }

    companion object {
        /** That shader [name] doesn't go with a wallpaper, while enough of one shows. Reads a file: not on the main thread. */
        fun wallpaperWarning(context: Context, name: String): String? {
            val shows = Config.get(context)[Keys.LOG_WALLPAPER]
            val meta = Shaders.source(context, name)?.let(ShaderMeta::parse) ?: return null
            return wallpaperWarning(meta, name, shows)
        }

        /**
         * The same for a shader with [meta], while [shows] percent of the wallpaper does. A scene hides
         * the wallpaper while it is on ([WallpaperChoice.homeShare]): it gets no warning.
         */
        fun wallpaperWarning(meta: ShaderMeta, name: String, shows: Int): String? =
            if (WallpaperChoice.homeShare(shows, meta) <= ShaderSuits.WALLPAPER_SHOWS ||
                meta.suits[ShaderSurface.WALLPAPER] != ShaderFit.POOR
            ) null
            else "${meta.title ?: name} doesn't work well with a wallpaper\nYours shows at $shows%"

        fun phone(context: Context): ShaderValues.Phone {
            val status = DeviceStatus.get(context).status.value
            return ShaderValues.Phone((status.batteryPct ?: 100) / 100f, status.charging, LocalTime.now())
        }

        /**
         * The values there are to follow: Kolahal's, the rows of days and blocks of the phone's use with [series], and
         * those of the scripts that are on. [fresh]: the phone's use and the open to-dos are read now where no shader follows it, for a list
         * that shows the values ([UsageWatch] reads it only for what is followed). Reads scripts: not on the main thread.
         */
        fun sources(context: Context, series: Boolean = true, fresh: Boolean = false): List<ShaderValues.Source> {
            val phone = phone(context)
            val followed = ShaderValues.given.value
            val worked = UsageValues.IDS + ShaderValues.TODOS
            val given = if (fresh && worked.any { it !in followed }) {
                runCatching { UsageWatch.values(context, worked) }.getOrDefault(emptyMap()) + followed
            } else followed
            val scripts = ScriptRepository.get(context).all().filter { it.enabled && it.name !in ShaderValues.KEPT }
                .flatMap { s -> ScriptMeta.parse(s.code).gives.map { ShaderValues.id(s.name, it) } }.sorted()
            val use = if (series) UsageValues.IDS else UsageValues.LISTED.keys
            return (ShaderValues.BUILT_IN.keys + ShaderValues.TODOS + use + scripts).map { id ->
                ShaderValues.Source(id, ShaderValues.label(id), ShaderValues.of(id, given, phone))
            }
        }
    }
}
