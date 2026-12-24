// LAST_UPDATED: [2026-12-25 Fri 01:03]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Stores
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/**
 * What people set a shader's parameters to ([ShaderParam]), by shader and name, and which values they
 * follow instead ([ShaderValues]). Kept as text, and kept when a shader is updated or removed: what its
 * new version doesn't have or allow isn't used.
 *
 * Shaders on screen follow [values], so a slider shows what it does while it is dragged ([tryOut]).
 *
 * One parameter isn't a shader's own where the newest lines are, on home and the full-screen screens: how much its picture
 * gives way to them ([ShaderParam.isFade]) is the setting `screen.shader-fade` there, in every shader ([fade]). A surface says
 * that it has them with `lines` ([of], [followed], [now]). Everywhere else what is kept for it here counts, as for any other.
 */
object ShaderParams {
    private val _values = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    /** What is set: a shader's name, then a parameter's, then its value. */
    val values: StateFlow<Map<String, Map<String, String>>> = _values.asStateFlow()

    private val _follows = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    /** What is followed: a shader's name, then a parameter's, then the value's id, or "" for nothing. */
    val follows: StateFlow<Map<String, Map<String, String>>> = _follows.asStateFlow()

    private val _formulas = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    /** The formulas for what is followed: a shader's name, then a parameter's, then the formula, or "" for none. */
    val formulas: StateFlow<Map<String, Map<String, String>>> = _formulas.asStateFlow()

    private val _fade = MutableStateFlow<Float?>(null)

    /**
     * `screen.shader-fade` from 0 to 1, as it is set or shown while its slider is dragged: the value of each shader's [ShaderParam.isFade]
     * parameter where the newest lines are. Null until it is read ([readFade]), and always in the live wallpaper's process.
     */
    val fade: StateFlow<Float?> = _fade.asStateFlow()

    private const val FOLLOW = ":follow"
    private const val FORMULA = ":formula"

    /** The longest formula. */
    const val MAX_FORMULA = 80

    /** Kept once [moveFade] is done. A switch and not text, so [load] passes it over; it travels in a backup with the values it is about. */
    private const val FADE_MOVED = "fade-moved"

    private fun key(shader: String, param: String) = "$shader:$param"

    private fun store(context: Context) = Stores.SHADER_PARAMS.open(context)

    /** Reads what was saved: at start, off the main thread ([Shaders.load]), and after a backup is imported. */
    fun load(context: Context) {
        val set = HashMap<String, HashMap<String, String>>()
        val followed = HashMap<String, HashMap<String, String>>()
        val worked = HashMap<String, HashMap<String, String>>()
        for ((key, value) in store(context).all) {
            val text = value as? String ?: continue
            val name = key.substringAfter(':')
            val to = if (name.endsWith(FOLLOW)) followed else if (name.endsWith(FORMULA)) worked else set
            to.getOrPut(key.substringBefore(':')) { HashMap() }[name.removeSuffix(FOLLOW).removeSuffix(FORMULA)] = text
        }
        _values.value = set
        _follows.value = followed
        _formulas.value = worked
    }

    /** Reads `screen.shader-fade`: at start, and whenever a setting changes. One at a time, so the last to finish read last. Main process. */
    @Synchronized
    fun readFade(context: Context) = showFade(Config.get(context)[Keys.SHADER_FADE] / 100f)

    /** [fade] is [value]. */
    internal fun showFade(value: Float?) {
        _fade.value = value
    }

    /**
     * Once, after an update from a version where each shader had a value of its own for [fade] everywhere, or after a backup from one
     * came in: the setting becomes what the shader over home had ([fadeBefore]), so home looks as it did. With home's shader off, it is
     * the one that `shader on` turns on again. The values kept for the parameter stay, for the surfaces without the newest lines.
     *
     * [restored]: the settings that the backup names. Its shader over home decides then, whatever the setting was here, unless
     * the backup names the setting too.
     *
     * After [load] and once the shaders' names are read. Reads the shader's file, also one that isn't moved in yet ([ShaderBox]). Main
     * process, not on its main thread.
     */
    fun moveFade(context: Context, restored: Map<String, String>? = null) {
        if (store(context).contains(FADE_MOVED)) return
        val config = Config.get(context)
        val home = if (restored != null) restored[Keys.SCREEN_SHADER.key]?.lowercase()
        else config[Keys.SCREEN_SHADER].takeIf { it != ShaderCatalog.OFF } ?: ShaderSafety.get(context).last
        val setting = if (restored != null) restored[Keys.SHADER_FADE.key] else config.stored(Keys.SHADER_FADE)
        if (home != null && ShaderCatalog.valid(home)) {
            // Not Shaders.source: that waits for the read that this is a part of ([Shaders.settingsRead]).
            val param = Shaders.sourceAnywhere(context, home)?.let { ShaderMeta.parse(it).fade }
            fadeBefore(setting, param, _values.value[home].orEmpty())
                ?.takeIf { it != config[Keys.SHADER_FADE] }
                ?.let { config.set(Keys.SHADER_FADE, it.toString()) }
        }
        store(context).edit { putBoolean(FADE_MOVED, true) }
    }

    /**
     * What `screen.shader-fade` becomes in [moveFade], in percent: the value that [param] of the shader over home had, of its [set] ones or its
     * default. Null when the setting stays: it is set already ([setting]), or the shader has no such parameter.
     */
    internal fun fadeBefore(setting: String?, param: ShaderParam?, set: Map<String, String>): Int? {
        if (setting != null || param == null) return null
        return (of(set, param) * 100).roundToInt()
    }

    /** What home handed over for [shader], in the live wallpaper's process: nothing is kept there. */
    fun restore(shader: String, set: Map<String, String>, follows: Map<String, String>, formulas: Map<String, String>) {
        _values.value = mapOf(shader to set)
        _follows.value = mapOf(shader to follows)
        _formulas.value = mapOf(shader to formulas)
    }

    /** The setting's value for [param] ([fade]), once it is read, on a surface with the newest [lines]. Null for any other parameter, and elsewhere. */
    private fun setting(param: ShaderParam, lines: Boolean): Float? = if (lines && param.isFade) _fade.value else null

    /**
     * The value of [param] of shader [shader]: what was set, or its default. With [lines], on a surface that has the newest
     * lines, the parameter for them has the setting's value ([fade]).
     */
    fun of(shader: String, param: ShaderParam, lines: Boolean = false): Float =
        setting(param, lines) ?: of(_values.value[shader].orEmpty(), param)

    /** The value of [param] where a shader's [set] values are these. */
    fun of(set: Map<String, String>, param: ShaderParam): Float = set[param.name]?.let(param::parse) ?: param.default

    /** The id of the value that [param] follows where a shader's [followed] ones are these: what was picked, or what the shader suggests. */
    fun follow(followed: Map<String, String>, param: ShaderParam): String? =
        followed[param.name].let { if (it == null) param.follow else it.ifEmpty { null } }

    /** The id of the value that [param] of [shader] follows, if it follows one. */
    fun follow(shader: String, param: ShaderParam): String? = follow(_follows.value[shader].orEmpty(), param)

    /** The formula for what [param] of [shader] follows: the one that was set, or the shader's own for the value it suggests. */
    fun formula(shader: String, param: ShaderParam): String? =
        formula(_formulas.value[shader].orEmpty(), _follows.value[shader].orEmpty(), param)

    /** The same where a shader's [worked] formulas and [followed] values are these. */
    fun formula(worked: Map<String, String>, followed: Map<String, String>, param: ShaderParam): String? =
        worked[param.name]?.let { return it.ifEmpty { null } }
            ?: param.formula.takeIf { follow(followed, param) == param.follow }

    /** What [param] of [shader] is now: the value it follows, when there is one that it can have, else what was set. [lines]: as [of]'s. */
    fun now(shader: String, param: ShaderParam, phone: ShaderValues.Phone, lines: Boolean = false): Float =
        followed(shader, param, phone, lines) ?: of(shader, param, lines)

    /** What the value that [param] follows makes it, or null when it follows none, or one that it can't have. With [lines], the setting's follows none ([of]). */
    fun followed(shader: String, param: ShaderParam, phone: ShaderValues.Phone, lines: Boolean = false): Float? =
        if (setting(param, lines) != null) null else follow(shader, param)?.let { followed(param, it, formula(shader, param), phone) }

    /**
     * What the value [id] makes [param], with [formula] or over its whole range; [ShaderValues.TODOS] is the number itself, in its range.
     * Null: there is none, or one that it can't have. [given]: the values there are, a picture's own where it has some.
     */
    fun followed(
        param: ShaderParam, id: String, formula: String?, phone: ShaderValues.Phone, given: Map<String, String> = ShaderValues.given.value,
    ): Float? {
        val value = ShaderValues.of(id, given, phone) ?: return null
        if (formula != null) return ShaderValues.work(formula, id, value)?.let(param::clean)
        // A count has no most to be a part of: 3 to-dos are 3 stones.
        if (id == ShaderValues.TODOS) return value.toFloatOrNull()?.let(param::clean)
        return param.followed(ShaderValues.unit(id, value))
    }

    /** [param] is [value] until [set] or [load]: for a slider that is being dragged. */
    fun tryOut(shader: String, param: ShaderParam, value: Float) =
        _values.update { it + (shader to it[shader].orEmpty() + (param.name to param.text(value))) }

    fun set(context: Context, shader: String, param: ShaderParam, value: Float) {
        tryOut(shader, param, value)
        store(context).edit { putString(key(shader, param.name), param.text(value)) }
    }

    /** [param] of [shader] follows the value [id], with [formula] if there is one; null for no value. */
    fun setFollow(context: Context, shader: String, param: ShaderParam, id: String?, formula: String? = null) {
        val work = formula.orEmpty().take(MAX_FORMULA)
        _formulas.update { it + (shader to it[shader].orEmpty() + (param.name to work)) }
        _follows.update { it + (shader to it[shader].orEmpty() + (param.name to id.orEmpty())) }
        store(context).edit {
            putString(key(shader, param.name) + FOLLOW, id.orEmpty())
            putString(key(shader, param.name) + FORMULA, work)
        }
    }

    /** Whether anything is kept for [shader]'s parameters, which [reset] takes away: a value, or what one follows. */
    fun isChanged(shader: String): Boolean =
        listOf(_values, _follows, _formulas).any { !it.value[shader].isNullOrEmpty() }

    /** The shader's parameters are as it comes, or only [param]: what they follow, too. */
    fun reset(context: Context, shader: String, param: ShaderParam? = null) {
        fun names(of: Map<String, Map<String, String>>) =
            if (param != null) setOf(param.name) else of[shader].orEmpty().keys

        fun Map<String, Map<String, String>>.without(names: Set<String>): Map<String, Map<String, String>> {
            val left = this[shader].orEmpty() - names
            return if (left.isEmpty()) this - shader else this + (shader to left)
        }

        val set = names(_values.value)
        val followed = names(_follows.value)
        _values.update { it.without(set) }
        _follows.update { it.without(followed) }
        val worked = names(_formulas.value)
        _formulas.update { it.without(worked) }
        store(context).edit {
            set.forEach { remove(key(shader, it)) }
            followed.forEach { remove(key(shader, it) + FOLLOW) }
            worked.forEach { remove(key(shader, it) + FORMULA) }
        }
    }

    /** The script [from] is called [to] now: what follows its values goes on. */
    fun renameScript(context: Context, from: String, to: String) {
        fun renamed(id: String) = if (id.startsWith("$from.")) to + id.removePrefix(from) else id
        store(context).edit {
            for ((shader, params) in _follows.value) for ((name, id) in params) {
                if (renamed(id) == id) continue
                putString(key(shader, name) + FOLLOW, renamed(id))
                // A formula can have the value by its whole name.
                _formulas.value[shader]?.get(name)?.let { f ->
                    val work = f.replace(id, renamed(id), ignoreCase = true)
                    putString(key(shader, name) + FORMULA, work)
                    _formulas.update { it + (shader to it[shader].orEmpty() + (name to work)) }
                }
            }
        }
        _follows.update { all -> all.mapValues { (_, params) -> params.mapValues { renamed(it.value) } } }
    }
}
