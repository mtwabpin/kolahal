// LAST_UPDATED: [2026-12-25 Fri 01:03]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.os.Build
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPhone
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.UsageValues
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.widgets.ShaderUses
import java.io.IOException
import kotlin.math.roundToInt

/**
 * The `shader` command: the shader over home and the full-screen screens (`screen.shader`).
 * - `shader` lists them; `shader <name>` (or `use`) turns one on, if it compiles: the one that is on
 *   stays when it doesn't.
 * - `shader off` always works: the prompt takes the keys even when nothing can be read. `shader on`
 *   turns the last one on again, also after it was turned off for being slow.
 * - `set` changes a shader's parameters and `reset` puts them back ([ShaderParam]). How much its picture gives way to the
 *   newest lines isn't one of them: it is the setting `screen.shader-fade` ([saysFade]).
 * - `follow` makes a parameter follow a value, and `values` lists the values ([ShaderValues]).
 * - `play` plays a one-off shader ([ShaderPlay]), and `words` sets the words that play it ([ShaderWords]).
 * - `get` lists the shared shaders and installs or updates those named; `get --update` updates every one installed.
 *   No shader comes with Kolahal: one that isn't installed is offered to get where it is named ([noShader]).
 * - `edit` opens a shader in the editor ([TerminalUi.openShaderEditor]).
 * - `check`, `reload` and `save` work with the shaders' files, and `rm` uninstalls them. `save` of a template's
 *   name ([ShaderCatalog.TEMPLATES]) makes a shader of the user's from it.
 *
 * The live wallpaper's shader is set by `wallpaper shader <name>` ([SystemCommands.wallpaper]).
 *
 * On Android 12 and older, shaders are listed but can't be used.
 */
class ShaderCommands(
    context: Context,
    private val ui: TerminalUi,
    /** Runs slow work (the script folder) outside the serial command queue. Failures are logged. */
    private val background: (label: String, block: () -> Unit) -> Unit,
) : CommandGroup(context) {
    private val conf = Config.get(context)
    private val folder by lazy { ScriptFolder(context) }
    private val catalog by lazy { ScriptCatalog(context) }
    private val store by lazy { ShaderStore(context, catalog) }

    fun run(args: List<String>) {
        val sub = args.firstOrNull()?.lowercase().orEmpty()
        val name = args.getOrNull(1)?.lowercase()
        when (sub) {
            "", in CommandParsing.LIST -> list()
            "use" -> if (!takesOne("shader use", args.drop(1))) use(name ?: return usage("shader"))
            "on" -> on()
            ShaderCatalog.OFF -> off()
            "set" -> set(args.drop(1))
            "reset" -> reset(args.drop(1))
            "follow" -> follow(args.drop(1))
            "values" -> values()
            "words" -> words(name ?: return usage("shader"), args.drop(2).joinToString(" "))
            "play" -> play(name ?: return usage("shader"), args.getOrNull(2))
            // These use the network, so they run outside the serial command queue.
            "get" -> background("shader get") { getShared(args.drop(1)) }
            "check" -> named(args).ifEmpty { listOfNotNull(conf[Keys.SCREEN_SHADER].takeUnless { it == ShaderCatalog.OFF }) }
                .ifEmpty { return usage("shader") }.forEach { check(it) }
            "reload" -> reload()
            "edit" -> if (!takesOne("shader edit", args.drop(1))) edit(name ?: return usage("shader"))
            "save" -> if (!takesOne("shader save", args.drop(1))) save(name ?: return usage("shader"))
            in CommandParsing.REMOVE -> remove(named(args).ifEmpty { return usage("shader") })
            else -> if (!Shaders.exists(sub) || !takesOne("shader", args)) use(sub)
        }
    }

    /** The shaders named after the subcommand, each once. */
    private fun named(args: List<String>) = args.drop(1).map { it.lowercase() }.distinct()

    private fun list() {
        if (!Shaders.supported) needs()
        val current = conf[Keys.SCREEN_SHADER]
        val safety = ShaderSafety.get(context)
        val names = Shaders.names
        names.forEach { name ->
            val source = Shaders.source(context, name)
            val meta = source?.let(ShaderMeta::parse)
            val yours = store.installedFrom(name) == null
            val tags = buildList {
                if (name == current) add(StyledText.tag(StyledText.ColorRole.ACCENT, "on"))
                if (source != null && safety.isTripped(name, source)) {
                    add(StyledText.tag(StyledText.ColorRole.WARN, "turned off"))
                }
                if (meta?.once != null) add(StyledText.tag(StyledText.ColorRole.INFO, "one-off"))
                if (yours) add(StyledText.tag(StyledText.ColorRole.MUTED, "yours"))
                if (!Shaders.supported) add(StyledText.tag(StyledText.ColorRole.MUTED, "needs Android 13"))
            }
            out(
                (listOf(name) + tags).joinToString(" "),
                LogContext.of(
                    LogContext.RUN to if (meta?.once != null) "shader play $name" else "shader use $name",
                    LogContext.DESC to (meta?.description ?: if (yours) "Your shader" else ""),
                ) + LogContext.ITEM,
            )
        }
        ShaderUses.missing(context).takeIf { it.isNotEmpty() }
            ?.let { info(Shaders.missingLine(it), LogContext.of(LogContext.RUN to Shaders.getCommand(it))) }
        if (names.isEmpty()) return info("No shaders installed\nTap to see those you can get", LogContext.of(LogContext.RUN to "shader get"))
        ShaderClock.note(ShaderPhone.of(context))?.let { info(it) }
        info(
            "Tap a shader to use it\n'shader off' turns it off\n'shader get' lists more\n" +
                "Your own: put .agsl files in the plugin folder's ${Shaders.DIR} folder, then run 'shader reload'"
        )
    }

    private fun use(name: String) {
        if (name == ShaderCatalog.OFF) return off()
        if (!Shaders.exists(name)) return noShader(name, " and use it", getAndUse(name))
        if (!Shaders.supported) return needs()
        if (Shaders.once(context, name)) {
            return error("$name is a one-off shader\n'shader play $name' plays it", copy("shader play $name"))
        }
        Shaders.use(context, name)?.let { return error(Shaders.problemLine(name, it)) }
        info("Shader: $name\n'shader off' turns it off", copy("shader off"))
        if (Shaders.source(context, name)?.let(ShaderMeta::parse)?.animated == true) {
            ShaderClock.paused(ShaderPhone.of(context))?.let { info(it) }
        }
        ShaderActions.wallpaperWarning(context, name)?.let {
            info("$it\n'config set log.wallpaper 0' hides it", copy("config set log.wallpaper 0"))
        }
    }

    /** `shader words <name> <words>|off`: what plays it in a notification; without words, what they are. */
    private fun words(name: String, text: String) {
        if (!Shaders.exists(name)) return noShader(name)
        if (!Shaders.once(context, name)) return notOnce(name)
        when {
            text.isBlank() -> info(ShaderWords.words.value[name]?.let { "$name plays on: $it" } ?: "$name has no words")
            text.lowercase() == ShaderCatalog.OFF -> {
                if (ShaderWords.words.value[name] == null) return info("$name has no words")
                ShaderWords.set(context, name, "")
                info("$name plays on no words")
            }

            else -> {
                ShaderWords.set(context, name, text)
                info("$name plays when a notification has: ${ShaderWords.words.value[name]}")
                if (!NotificationActions.isEnabled(context)) fix("Kolahal can't see your notifications\nTap to allow it", "allow read-notifications")
            }
        }
    }

    private fun play(name: String, time: String?) {
        if (!Shaders.exists(name)) return noShader(name)
        if (!Shaders.supported) return needs()
        if (!Shaders.once(context, name)) return notOnce(name)
        Shaders.problem(context, name)?.let { return error(Shaders.problemLine(name, it)) }
        val seconds = time?.let { it.toFloatOrNull()?.takeIf { s -> s > 0f } ?: return usage("shader") }
        if (!ShaderPlay.play(name, seconds)) info(ShaderPlay.PLAYING)
    }

    private fun on() {
        if (!Shaders.supported) return needs()
        val safety = ShaderSafety.get(context)
        val current = conf[Keys.SCREEN_SHADER]
        val name = if (current != ShaderCatalog.OFF) current else safety.last
        if (name == null) {
            // No shader over home to turn on. One that was turned off without ever being over home is on again:
            // a one-off that stopped Kolahal while it played, whose line says 'shader on'.
            val was = safety.tripped()?.let(ShaderSafety::nameOf)
                ?: return error("No shader was on yet\n'shader use <name>' turns one on")
            safety.turnedOn()
            return info("Shader $was is on again")
        }
        use(name)
    }

    private fun off() {
        val was = Shaders.off(context) ?: return info("No shader is on")
        info("Shader off\n'shader on' turns $was on again", copy("shader on"))
    }

    /**
     * `shader set <name> <parameter> <value>`; without a value it says what it is, without a parameter it lists them.
     * `shader set <name> <image>` is the shader's photo ([photo]).
     */
    private fun set(args: List<String>) {
        val name = args.firstOrNull()?.lowercase() ?: return usage("shader")
        if (args.size >= 2 && saysFade(name, args[1], args.getOrNull(2))) return
        val image = if (Shaders.exists(name)) Shaders.source(context, name)?.let(ShaderMeta::parse)?.image else null
        if (image != null && args.size >= 2 && args[1].equals(image.name, ignoreCase = true)) return photo(name, image, args.getOrNull(2))
        if (image != null && args.size == 1) {
            photoLine(name, image)
            if (Shaders.params(context, name).isEmpty()) return
        }
        val params = paramsOf(name) ?: return
        if (args.size == 1) return params.forEach { line(name, it) }
        val param = params.find(args[1]) ?: return error("$name has no parameter '${args[1]}'\nIt has ${params.joinToString { it.name }}")
        if (args.size == 2) return line(name, param)
        val value = param.parse(args[2]) ?: return error("${param.name} can be ${param.range}")
        ShaderParams.set(context, name, param, value)
        info("$name: ${param.name} ${param.text(value)}")
    }

    /**
     * `shader set <name> <image>`: the photo is chosen in the shader's settings, which a tap on the line opens (a typed
     * command opens no page itself). `shader set <name> <image> none` removes it.
     */
    private fun photo(name: String, image: ShaderMeta.Image, value: String?) {
        when (value?.lowercase()) {
            null -> info(CHOOSE_PHOTO, LogContext.of(LogContext.RUN to "gui shaders $name"))
            NO_PHOTO ->
                if (ShaderImages.remove(context, name, image.name)) {
                    info("$name: ${image.name} $NO_PHOTO" + if (image.required) "" else "\n$THEME_COLORS_AGAIN")
                } else info("$name has no ${image.label.lowercase()}")
            else -> error(
                "${image.name} is a photo\nChoose it in the shader's settings\n'shader set $name ${image.name} $NO_PHOTO' removes it",
                LogContext.of(LogContext.RUN to "gui shaders $name"),
            )
        }
    }

    /**
     * The line of [name]'s photo, as `shader set <name>` lists it with the parameters: set or none, and under it
     * whether it is optional (the theme colors without one) or required.
     */
    private fun photoLine(name: String, image: ShaderMeta.Image) = out(
        "${image.name} ${if (ShaderImages.has(context, name, image.name)) "set" else NO_PHOTO}",
        LogContext.of(
            LogContext.RUN to "gui shaders $name",
            LogContext.DESC to "${image.label} · ${photoKind(image)}",
        ) + LogContext.ITEM,
    )

    /**
     * Whether [param] is the parameter of shader [name] that `screen.shader-fade` sets for all of them ([ShaderMeta.fade]): then it
     * says so, with what sets it to [value].
     */
    private fun saysFade(name: String, param: String, value: String? = null): Boolean {
        val fade = Shaders.fade(context, name)?.takeIf { it.name.equals(param, ignoreCase = true) } ?: return false
        val (text, command) = fadeLine(fade, value)
        error(text, copy(command))
        return true
    }

    /** `shader reset <name> [<parameter> …]`. */
    private fun reset(args: List<String>) {
        val name = args.firstOrNull()?.lowercase() ?: return usage("shader")
        if (args.drop(1).any { saysFade(name, it) }) return
        // One with only the fade has nothing to set, but can have a value kept for it, from 1.15 ([ShaderParams]).
        val params = if (args.size == 1 && Shaders.fade(context, name) != null) emptyList<ShaderParam>() else paramsOf(name) ?: return
        val given = args.drop(1).map {
            params.find(it) ?: return error("$name has no parameter '$it'\nIt has ${params.joinToString { p -> p.name }}")
        }.distinct()
        if (given.isEmpty()) {
            val changed = ShaderParams.isChanged(name)
            ShaderParams.reset(context, name, null)
            return info(if (changed) "$name: parameters reset" else "$name: no parameter was changed")
        }
        given.forEach { param ->
            ShaderParams.reset(context, name, param)
            info("$name: ${param.name} ${param.text(param.default)}")
        }
    }

    /** `shader follow <name> <parameter> <value or formula>|off`; without a value it says what it follows, without a parameter it lists them. */
    private fun follow(args: List<String>) {
        val name = args.firstOrNull()?.lowercase() ?: return usage("shader")
        if (args.size >= 2 && saysFade(name, args[1])) return
        val params = paramsOf(name) ?: return
        if (args.size == 1) return params.forEach { line(name, it) }
        val param = params.find(args[1]) ?: return error("$name has no parameter '${args[1]}'\nIt has ${params.joinToString { it.name }}")
        if (args.size == 2) return line(name, param)
        val text = args.drop(2).joinToString(" ")
        if (text.lowercase() == ShaderCatalog.OFF) {
            ShaderParams.setFollow(context, name, param, null)
            return info("$name: ${param.name} ${param.text(ShaderParams.of(name, param))}")
        }
        val (id, formula) = ShaderValues.parse(text, ShaderActions.sources(context).map { it.id })
            ?: return error("No value in '$text'\n'shader values' lists them", copy("shader values"))
        if (formula != null && ShaderValues.work(formula, id, "1") == null) return error("'$formula' can't be worked out\nTry $id / 20")
        ShaderParams.setFollow(context, name, param, id, formula)
        info("$name: ${param.name} follows ${formula ?: id}, ${param.text(ShaderParams.now(name, param, ShaderActions.phone(context)))} now")
    }

    /** `shader values`: one line for each value, and one for each row of days or blocks of the phone's use. */
    private fun values() {
        valueLines(ShaderActions.sources(context, fresh = true)).forEach { (id, desc) ->
            out(id, LogContext.of(LogContext.DESC to desc) + LogContext.ITEM)
        }
        info("Shader parameters can follow these values\nRun 'shader follow <name> <parameter> <value>'")
    }

    /** The parameters of [name]. Null, and it has said so, when there are none. */
    private fun paramsOf(name: String): List<ShaderParam>? {
        if (!Shaders.exists(name)) {
            noShader(name)
            return null
        }
        val params = Shaders.params(context, name)
        if (params.isEmpty()) info("$name has no parameters")
        return params.takeIf { it.isNotEmpty() }
    }

    private fun List<ShaderParam>.find(name: String) = firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun line(shader: String, param: ShaderParam) = out(
        "${param.name} ${param.text(ShaderParams.now(shader, param, ShaderActions.phone(context)))}",
        LogContext.of(
            LogContext.COMMAND to "shader set $shader ${param.name} ",
            LogContext.DESC to "${param.title} · ${param.range} · default ${param.text(param.default)}" +
                    ShaderParams.follow(shader, param)?.let { " · follows ${ShaderParams.formula(shader, param) ?: it}" }.orEmpty(),
        ) + LogContext.ITEM,
    )

    private fun check(name: String) {
        if (!Shaders.exists(name)) return noShader(name)
        val check = Shaders.check(context, name) ?: return error("Shader $name can't be read")
        val problem = check.problem
        if (problem != null) error(Shaders.problemLine(name, problem))
        else {
            val (first, rest) = checkLines(check, ShaderClock.most(Config.get(context)[Keys.SHADER_FPS])).let { it.first() to it.drop(1) }
            info(if (Shaders.supported) "Shader $name $first" else "Shader $name $NO_PROBLEMS\n$toCompile")
            rest.forEach { out(it) }
        }
        // Header lines that are left out: the shader works without them.
        check.warnings.forEach { error(it) }
    }

    /** `shader edit <name>`: the shader in the editor. */
    private fun edit(name: String) {
        if (!Shaders.exists(name)) return noShader(name)
        ui.openShaderEditor(name)
    }

    /** Reads the shader files again: the script folder's, when one is picked, and Kolahal's own. */
    private fun reload() = background("shader") {
        val (found, skipped) = readAgain(context, folder)
        info(found)
        skipped?.let { error(it) }
    }

    // ---- shared shaders --------------------------------------------------------------------

    /**
     * `shader get [<name>|<source>/<name>]… [--refresh] [--replace] [--update] [--use]`, as `script get`:
     * - without a name, lists the shaders of every source, with the source of those not from
     *   kolahal-scripts. A source that can't be read says why; the others still list.
     * - with names, installs or updates those shaders. They aren't turned on: a tap on the line does that. With `--use` the
     *   one named is, or it plays when it is a one-off: what a tap runs where a shader that isn't installed was named.
     *   The lists are read again first, so "up to date" is said of the version it would get; a list
     *   that can't be read gives its kept copy, and then nothing is called up to date.
     * - with `--update` and no name, updates every shader installed from a list ([update]).
     */
    private fun getShared(args: List<String>) {
        // `name`, `name.agsl` or `source/name`: the shader's name in lowercase, without its extension.
        val refs = args.filter { !it.startsWith("--") }.map { word ->
            val name = word.substringAfterLast('/').lowercase().substringBefore('.')
            if ('/' in word) "${word.substringBeforeLast('/')}/$name" else name
        }.distinct()
        if (refs.isEmpty()) return if ("--update" in args) update() else listShared("--refresh" in args)
        if ("--use" in args && takesOne("shader get --use", refs)) return
        val sources = catalog.sources()
        refs.firstOrNull { '/' in it && ScriptSources.find(sources, it.substringBeforeLast('/')) == null }?.let {
            return error("No source '${it.substringBeforeLast('/')}'\n'plugin sources' lists them", copy("plugin sources"))
        }
        // As `plugin get`: a copy kept from up to an hour ago may call an older shader up to date, or name
        // a file its source has replaced since.
        val listings = catalog.listings(refresh = true)
        for (ref in refs) {
            // One of several that fails doesn't keep the others from being installed.
            if (refs.size == 1) getOne(ref, args, listings, sources)
            else try {
                getOne(ref, args, listings, sources)
            } catch (e: IOException) {
                error("$ref isn't installed\n${e.reason()}")
            } catch (e: IllegalStateException) {
                error("$ref isn't installed\n${e.reason()}")
            }
        }
        val name = refs.first().substringAfterLast('/')
        if ("--use" in args && Shaders.exists(name)) if (Shaders.once(context, name)) play(name, null) else use(name)
    }

    /** `shader get` with one name, [ref]: installs or updates it from [listings]. Throws when its file can't be fetched or used. */
    private fun getOne(ref: String, args: List<String>, listings: List<ScriptCatalog.Listing>, sources: List<ScriptSources.Source>) {
        val entry = ScriptSources.pick(listings.flatMap { it.shaders }, ref, sources) ?: run {
            // Offline, before any list came: that is why it isn't known.
            val unread = listings.firstOrNull { it.error != null }
            return if (unread != null) error("Can't get $ref\n${sentence(unread.error.orEmpty())}")
            else error("No shared shader '$ref'\n'shader get' lists them", copy("shader get"))
        }
        // Why the source's list was read only from the copy kept. Null when it was read now.
        val unread = listings.firstOrNull { it.source.name == entry.source }?.error
        when (store.state(entry)) {
            ScriptCatalog.State.NEEDS_NEWER -> error("${entry.name} needs Kolahal ${entry.requires} or newer")
            ScriptCatalog.State.NAME_TAKEN -> error(store.taken(entry))
            ScriptCatalog.State.INSTALLED ->
                if (unread != null) error("Can't check ${entry.name} for an update\n${sentence(unread)}")
                else info("${entry.name} is installed and up to date")

            ScriptCatalog.State.MODIFIED ->
                if ("--replace" in args) install(entry, replace = true)
                else edited(entry.name, ref)

            ScriptCatalog.State.NOT_INSTALLED, ScriptCatalog.State.UPDATE_AVAILABLE -> install(entry, use = "--use" in args)
        }
    }

    private fun listShared(refresh: Boolean) {
        val listings = catalog.listings(refresh)
        val entries = listings.flatMap { it.shaders }
        info("Shared shaders from ${listings.joinToString(", ") { it.source.name }}\n'shader get <name> …' installs them")
        listings.forEach { l -> l.error?.let { error("Can't read ${l.source.name}\n$it") } }
        if (entries.isEmpty() && listings.none { it.error != null }) info("None yet")
        entries.forEach { e ->
            val state = when (store.state(e)) {
                ScriptCatalog.State.NOT_INSTALLED -> null
                ScriptCatalog.State.INSTALLED -> StyledText.tag(StyledText.ColorRole.GOOD, "installed")
                ScriptCatalog.State.UPDATE_AVAILABLE -> StyledText.tag(StyledText.ColorRole.WARN, "update")
                ScriptCatalog.State.MODIFIED -> StyledText.tag(StyledText.ColorRole.MUTED, "edited")
                ScriptCatalog.State.NAME_TAKEN -> StyledText.tag(
                    StyledText.ColorRole.BAD,
                    store.installedFrom(e.name)?.takeIf { it != e.source }?.let { "installed from $it" }
                        ?: "name taken",
                )

                ScriptCatalog.State.NEEDS_NEWER ->
                    StyledText.tag(StyledText.ColorRole.BAD, "needs Kolahal ${e.requires}")
            }
            val desc = listOfNotNull(
                e.source.takeIf { it != ScriptCatalog.SOURCE }?.let { "from $it" },
                e.title,
                e.version.ifBlank { null }?.let { "v$it" },
                e.author.ifBlank { null }?.let { "by $it" },
                e.desc.ifBlank { null },
            )
            out(
                listOfNotNull(e.name, state).joinToString(" "),
                LogContext.of(
                    LogContext.COMMAND to "shader get ${ScriptSources.ref(entries, e)}",
                    LogContext.DESC to desc.joinToString(" · "),
                ) + LogContext.ITEM,
            )
        }
    }

    /**
     * `shader get --update`: reads the lists again, then updates every shader installed from a list that has a
     * newer version. One the user edited stays: `shader get <name> --replace` replaces it.
     */
    private fun update() {
        val installed = Shaders.names.filter { store.installedFrom(it) != null }
        if (installed.isEmpty()) return info("No shader was installed with 'shader get'")
        val listings = catalog.listings(refresh = true)
        listings.forEach { l -> l.error?.let { error("Can't read ${l.source.name}\n$it") } }
        val latest = listings.flatMap { it.shaders }
        // How many have a newer version, updated or not.
        var newer = 0
        for (n in installed) {
            val e = store.entry(n, latest) ?: continue
            val copy = Shaders.source(context, n)?.let { store.copy(n, it, latest) } ?: continue
            if (!copy.newer) continue
            newer++
            if (copy.edited) {
                edited(n, n)
                continue
            }
            // One that fails doesn't keep the others from being updated.
            runCatching { install(e) }.onFailure { error("$n isn't updated\n${it.reason()}") }
        }
        // A list that couldn't be read has said so: nothing is known of its shaders.
        if (newer == 0 && listings.none { it.error != null }) info("The installed shaders are up to date")
    }

    /** Downloads and installs [e]. It stays off, unless the one that is on is updated. With [use] it is turned on next, which has a line of its own. */
    private fun install(e: SharedShader, replace: Boolean = false, use: Boolean = false) {
        val update = Shaders.exists(e.name)
        store.install(e, store.download(e), replace)
        if (update) info("Updated ${e.name}" + e.version.ifBlank { null }?.let { " to $it" }.orEmpty())
        else if (use) info("Installed ${e.name} from ${e.source}")
        else info(
            "Installed ${e.name} from ${e.source}\nTap to use it, or run 'shader ${e.name}'",
            LogContext.of(LogContext.RUN to "shader use ${e.name}", LogContext.COPY to "shader ${e.name}"),
        )
    }

    // ---- your own --------------------------------------------------------------------------

    /** `shader save <name>`: writes the shader's file into the script folder, to edit it there. */
    private fun save(name: String) {
        if (Shaders.isTemplate(name)) return background("shader") { startFrom(name) }
        val source = Shaders.source(context, name) ?: return noShader(name)
        if (folder.uri == null) return fix("Saving a shader needs a plugin folder\nTap to pick one", "plugin dir")
        background("shader") {
            val path = folder.exportShader(name, source)
            info("Saved $name to $path\nEdit it there, then run 'shader reload'", copy("shader reload"))
        }
    }

    /** `shader save template-…`: a shader of the user's from the template, to edit as a file. */
    private fun startFrom(template: String) {
        val (name, path) = fromTemplate(context, folder, template)
        val once = Shaders.once(context, name)
        info(
            "Added $name from $template\nTap to ${if (once) "play" else "use"} it",
            LogContext.of(LogContext.RUN to "shader ${if (once) "play" else "use"} $name"),
        )
        if (path != null) info("Its file is $path\nEdit it there, then run 'shader reload'", copy("shader reload"))
        else error(
            "Its file needs a plugin folder\nTap to pick one, then run 'shader save $name'",
            LogContext.of(LogContext.RUN to "plugin dir", LogContext.COPY to "shader save $name"),
        )
    }

    /**
     * `shader rm <name>…`: one installed from a list is uninstalled, also when it was edited, and keeps its settings and
     * photos for when it is installed again. One of the user's own is removed with its photos.
     */
    private fun remove(names: List<String>) {
        names.firstOrNull { !Shaders.exists(it) }?.let {
            return error("No shader '$it' is installed\n'shader' lists them", copy("shader"))
        }
        val (listed, own) = names.partition { store.origin(it) != null }
        val on = conf[Keys.SCREEN_SHADER].takeIf { it in names }
        // Where those that go are in use.
        val uses = ShaderUses.now(context)
        val failed = names.filterNot { Shaders.remove(context, it) }
        val uninstalled = listed - failed.toSet()
        val removed = own - failed.toSet()
        if (uninstalled.isNotEmpty()) {
            val again = Shaders.getCommand(uninstalled)
            info(
                uninstalled(uninstalled, on?.takeIf { it in uninstalled }, uses) +
                    "\n'$again' installs ${if (uninstalled.size == 1) "it" else "them"} again",
                copy(again),
            )
        }
        if (removed.isNotEmpty()) info(
            "Removed your ${removed.joinToString()}" + on?.takeIf { it in removed }?.let { "\n$it was in use, so the shader is off" }.orEmpty(),
        )
        failed.forEach { error("Shader $it can't be removed") }
    }

    /** What to do on a phone too old for shaders. */
    private fun needs() = info("${Shaders.NEEDS}\nThis phone has Android ${Build.VERSION.RELEASE}")

    /** [name] can't be played or given words: it isn't a one-off shader. */
    private fun notOnce(name: String) = error("$name isn't a one-off shader\nIt has no @once line")

    /** The user edited the installed shader [name], which `shader get [ref]` would replace. */
    private fun edited(name: String, ref: String) = error(
        "You edited $name\n'shader get $ref --replace' replaces it\n'shader save $name' keeps a copy"
    )

    /** A line's context where Copy gives [command], the one command the line names. */
    private fun copy(command: String) = LogContext.of(LogContext.COPY to command)

    companion object {
        /** What [checkLines] and `shader check` say of a shader without problems on a phone that can't compile it. */
        private const val NO_PROBLEMS = "has no problems"
        private val toCompile get() = "${Shaders.NEEDS} to compile it"

        /** What `shader set <name> <image>` says: a photo is chosen in the shader's settings, which a tap opens. */
        const val CHOOSE_PHOTO = "Choose the photo in the shader's settings"

        /** The word for no photo: `shader set <name> <image> none` removes it. */
        const val NO_PHOTO = "none"

        /** What an optional photo's shader draws without one, and the hint after one is removed. */
        const val THEME_COLORS = "Theme colors"
        const val THEME_COLORS_AGAIN = "Back to the theme colors"

        /**
         * What `shader set <name> fade <value>` says, and the command it names: [fade] is one setting for all shaders, in percent.
         * Without a [value] that it can have, the command that shows the setting.
         */
        internal fun fadeLine(fade: ShaderParam, value: String?): Pair<String, String> {
            val key = Keys.SHADER_FADE.key
            val percent = value?.let(fade::parse)?.let { (it * 100).roundToInt() }
            val command = if (percent != null) "config set $key $percent" else "config get $key"
            return "${fade.name} is one setting for all shaders\n'$command' ${if (percent != null) "sets" else "shows"} it" to command
        }

        /** What a shader's photo is, for `shader set <name>`: optional, drawn in the theme colors without one, or required. */
        internal fun photoKind(image: ShaderMeta.Image): String =
            if (image.required) "a photo, required" else "a photo, optional: ${THEME_COLORS.lowercase()} without one"

        /** How `shader check` read the header's `@image` line: the uniform, the label and whether it is required. */
        internal fun photoRead(image: ShaderMeta.Image): String =
            "Photo: ${image.name}, label \"${image.label}\", ${if (image.required) ShaderMeta.REQUIRED else "optional"}"

        val SUBCOMMANDS =
            listOf("ls", "use", "on", "off", "set", "reset", "follow", "values", "play", "words", "get", "check", "reload", "edit", "save", "rm")

        /** The subcommands that take a shader's name: those that take one offer names when typed. */
        val TAKE_NAME = setOf("use", "set", "reset", "follow", "play", "words", "get", "check", "edit", "save") + CommandParsing.REMOVE

        /**
         * What completes the last word of `shader …`: the subcommands and shaders, then the shaders of
         * the subcommand, then a shader's parameters and what they can be. [shared]: the shared shaders that `get` would
         * install or update, as far as they are known ([ScriptSources.ref]). [values]: the values to follow. [params]: a shader's parameters.
         * [once]: the one-off shaders, all `play` offers, as `play` refuses the rest ([notOnce]); asked only after `play`.
         * `get` and `rm` take several shaders: each place offers those that aren't typed yet. [installed]: the shaders there are.
         */
        fun completions(
            parts: List<String>,
            shared: List<String> = emptyList(),
            values: () -> List<String> = { emptyList() },
            params: (String) -> List<ShaderParam> = { emptyList() },
            once: () -> List<String> = { emptyList() },
            installed: List<String> = Shaders.names,
        ): List<String> = when {
            parts.size >= 4 && parts[1] == "reset" -> params(parts[2]).map { it.name } - parts.subList(3, parts.size - 1).toSet()
            parts.size == 4 && parts[1] in setOf("set", "follow") -> params(parts[2]).map { it.name }
            parts.size == 5 && parts[1] == "follow" ->
                if (params(parts[2]).any { it.name.equals(parts[3], ignoreCase = true) }) values() + ShaderCatalog.OFF else emptyList()

            parts.size == 5 && parts[1] == "set" ->
                params(parts[2]).firstOrNull { it.name.equals(parts[3], ignoreCase = true) }
                    ?.let { it.choices.ifEmpty { listOf(it.text(it.min), it.text(it.default), it.text(it.max)).distinct() } }.orEmpty()

            parts.size == 2 -> SUBCOMMANDS + installed
            parts.size >= 3 && parts[1] == "get" -> shared - parts.subList(2, parts.size - 1).toSet()
            parts.size >= 3 && (parts[1] in CommandParsing.REMOVE || parts[1] == "check") -> installed - parts.subList(2, parts.size - 1).toSet()
            parts.size != 3 -> emptyList()
            // A template's name makes a shader of the user's from it.
            parts[1] == "save" -> installed + ShaderCatalog.TEMPLATES.filter { it !in installed }
            parts[1] == "play" -> once()
            parts[1] in TAKE_NAME -> installed
            else -> emptyList()
        }

        /**
         * What `shader values` lists for [sources]: each value's id, and what it is now with Kolahal's own names. A row of
         * days or blocks of the phone's use ([UsageValues.series]) is one line, `unlocks.d1 … unlocks.d7`, with its values in order.
         */
        internal fun valueLines(sources: List<ShaderValues.Source>): List<Pair<String, String>> {
            val byId = sources.associateBy { it.id }
            val listed = HashSet<UsageValues.Series>()
            return sources.mapNotNull { s ->
                val series = UsageValues.series(s.id)
                    ?: return@mapNotNull s.id to listOfNotNull(
                        s.value?.let { ShaderValues.shown(s.id, it) } ?: "no value yet",
                        s.label.takeIf { ShaderValues.own(s.id) },
                    ).joinToString(" · ")
                if (!listed.add(series)) return@mapNotNull null
                val values = series.ids.map { id -> byId[id]?.value?.let { ShaderValues.shown(id, it) } }
                val now = if (values.all { it == null }) "no value yet" else values.joinToString(" ") { it ?: "-" }
                "${series.ids.first()} … ${series.ids.last()}" to "$now · ${series.label}"
            }
        }

        /**
         * What [check] found in a shader without problems, in lines: "compiles" first, for after its name. [most]: the user's
         * maximum frame rate, as [redrawn] takes it.
         */
        internal fun checkLines(check: Shaders.Check, most: Int = ShaderClock.MAX_FPS): List<String> = listOfNotNull(
            if (Shaders.supported) "compiles" else "$NO_PROBLEMS · $toCompile",
            check.sets.takeIf { it.isNotEmpty() }?.let { "Kolahal sets: ${it.joinToString()}" },
            check.unset.takeIf { it.isNotEmpty() }?.let { "Not set by Kolahal, so 0: ${it.joinToString()}" },
            check.image?.let(::photoRead),
            check.params.filterNot { it.isFade }.takeIf { it.isNotEmpty() }
                ?.let { all -> "Parameters: ${all.joinToString { "${it.name} ${it.range}" }}" },
            check.params.firstOrNull { it.isFade }?.let { "Set by ${Keys.SHADER_FADE.key}: ${it.name}" },
            if (check.animated) "Animated: ${redrawn(check.pace, most)}" else null,
        )

        /** How often a shader that moves is drawn, as [checkLines] says it, and where the user's maximum frame rate [most] is lower. */
        internal fun redrawn(pace: ShaderClock.Pace, most: Int = ShaderClock.MAX_FPS): String {
            val seconds = (pace.settlesMs / 1000f).let { if (it == it.toInt().toFloat()) it.toInt().toString() else it.toString() }
            val said = when {
                pace.onlyAfterTouch -> "redrawn ${pace.touchedFps} times a second for $seconds s after a touch"
                pace.touchedFps > pace.fps -> "redrawn ${pace.fps} times a second, ${pace.touchedFps} for $seconds s after a touch"
                else -> "redrawn ${pace.fps} times a second"
            }
            return if (pace.touchedFps > most) "$said, limited to $most by ${Keys.SHADER_FPS.key}" else said
        }

        /** The command that installs shader [name] and turns it on, or plays it when it is a one-off. */
        internal fun getAndUse(name: String): String = "shader get $name --use"

        /**
         * What is said of uninstalling [names]: that one was in use over home and is off ([off], null when none was), and
         * what else used them ([uses], as [ShaderUses.now] gave it before).
         */
        internal fun uninstalled(names: List<String>, off: String?, uses: Map<String, Set<ShaderUses.Use>>): String {
            fun used(vararg by: ShaderUses.Use) =
                names.filter { name -> uses[name].orEmpty().any { it in by } }.takeIf { it.isNotEmpty() }?.joinToString()
            return listOfNotNull(
                "Uninstalled ${if (names.size <= NAMES_SAID) names.joinToString() else "${names.size} shaders"}",
                off?.let { "$it was in use, so the shader is off" },
                used(ShaderUses.Use.WALLPAPER)?.let { "The live wallpaper no longer shows $it" },
                used(ShaderUses.Use.PAGE, ShaderUses.Use.CARD)?.let { "Your widgets no longer show $it" },
                used(ShaderUses.Use.WORDS)?.let { "Notifications no longer play $it" },
            ).joinToString("\n")
        }

        /** How many shaders [uninstalled] names; more are counted. */
        private const val NAMES_SAID = 6

        /**
         * After a save of the user's shader [name] with [code]: when the script [folder] has a file of it, the file
         * gets the same code, so `shader reload` reads what was saved. Why it couldn't, or null. Not on the main thread.
         */
        internal fun saveInFolder(folder: ScriptFolder, name: String, code: String): String? =
            if (folder.uri == null) null
            else saveInFolder(name, code, names = folder::shaderNames, write = { n, c -> folder.exportShader(n, c) })

        /** The same with the folder's [names] and its [write]r. */
        internal fun saveInFolder(name: String, code: String, names: () -> Set<String>, write: (String, String) -> Unit): String? =
            runCatching { if (name in names()) write(name, code) }.exceptionOrNull()
                ?.let { "not saved to the plugin folder: ${it.message ?: it.javaClass.simpleName}" }

        /**
         * A shader of the user's from [template] ([Shaders.fromTemplate]), under a name that no file in the
         * script [folder] has either, and written into its `shaders` folder when a folder is picked. Its
         * name, and its file's path in the folder (null: no folder). Not on the main thread.
         */
        internal fun fromTemplate(context: Context, folder: ScriptFolder, template: String): Pair<String, String?> {
            val picked = folder.uri != null
            val there = if (picked) folder.shaderNames() else emptySet()
            val (name, code) = Shaders.fromTemplate(context, template) { it in there }
            return name to if (picked) folder.exportShader(name, code) else null
        }

        /**
         * Reads the shader files again: Kolahal's own and, when one is picked, the script [folder]'s.
         * What it found, and what was skipped (null: nothing).
         */
        internal fun readAgain(context: Context, folder: ScriptFolder): Pair<String, String?> {
            Shaders.load(context)
            if (folder.uri == null) return "Shaders read again" to null
            val found = folder.importShaders()
            val text =
                if (found.names.isEmpty()) "No shaders in the plugin folder\nPut .agsl files in its ${Shaders.DIR} folder"
                else "Read from the plugin folder: ${found.names.joinToString()}"
            return text to found.skipped.takeIf { it.isNotEmpty() }?.let { "Skipped ${it.joinToString()}" }
        }
    }
}
