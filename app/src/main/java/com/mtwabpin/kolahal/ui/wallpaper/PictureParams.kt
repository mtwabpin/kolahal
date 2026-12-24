// LAST_UPDATED: [2026-12-24 Thu 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.content.Context
import com.mtwabpin.kolahal.shader.ParamTarget
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.UsageWatch
import com.mtwabpin.kolahal.terminal.ShaderActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.LocalTime

/**
 * A picture's own parameters ([ParamTarget]): at first what home has for [shader], then what is changed in the
 * composer. They stay with the picture: nothing is kept, and the values home and the live wallpaper use stay as
 * they are. [phone] is the phone as it was when the composer opened: a battery that goes down doesn't change the picture
 * between Save and Set as wallpaper. [time] is the hour the picture shows, for the values that follow the time of day.
 * [from]: what [kept] gave, to go on with after Android stopped Kolahal.
 */
internal class PictureParams(
    private val context: Context,
    private val shader: String,
    private val phone: ShaderValues.Phone,
    from: List<Map<String, String>>? = null,
    private val time: () -> LocalTime,
) : ParamTarget {
    private val _values = MutableStateFlow(mapOf(shader to (from?.get(0) ?: ShaderParams.values.value[shader].orEmpty())))
    private val _follows = MutableStateFlow(mapOf(shader to (from?.get(1) ?: ShaderParams.follows.value[shader].orEmpty())))
    private val _formulas = MutableStateFlow(mapOf(shader to (from?.get(2) ?: ShaderParams.formulas.value[shader].orEmpty())))

    /** What is set, what is followed and the formulas, for a window's saved state. */
    fun kept(): ArrayList<HashMap<String, String>> =
        listOf(_values, _follows, _formulas).mapTo(ArrayList()) { HashMap(it.value[shader].orEmpty()) }

    override val values: StateFlow<Map<String, Map<String, String>>> = _values.asStateFlow()
    override val follows: StateFlow<Map<String, Map<String, String>>> = _follows.asStateFlow()
    override val formulas: StateFlow<Map<String, Map<String, String>>> = _formulas.asStateFlow()

    private val _given = MutableStateFlow(ShaderValues.given.value)

    /** The values there are for what the picture follows: home's ([ShaderValues.given]), and those that only the picture follows ([keepRead]). */
    override val given: StateFlow<Map<String, String>> = _given.asStateFlow()

    /** What [keepRead] read, for this picture alone. */
    private var read = emptyMap<String, String>()

    /**
     * Keeps [given] up to date for a picture with [params] until it is cancelled. A value that nothing in use follows is read
     * here ([PictureMath.unread]), once: home and the live wallpaper aren't told of it, and it stays as it is, so the picture does too.
     */
    suspend fun keepRead(params: List<ShaderParam>) = combine(ShaderValues.given, _follows) { home, followed -> home to followed[shader].orEmpty() }
        .collect { (home, followed) ->
            _given.value = read + home
            val unread = PictureMath.unread(params, followed, _given.value)
            if (unread.isEmpty()) return@collect
            read = read + withContext(Dispatchers.IO) { runCatching { UsageWatch.values(context, unread) }.getOrDefault(emptyMap()) }
            _given.value = read + home
        }

    private fun MutableStateFlow<Map<String, Map<String, String>>>.put(name: String, param: String, value: String) =
        update { it + (name to it[name].orEmpty() + (param to value)) }

    override fun setParam(name: String, param: ShaderParam, value: Float) = _values.put(name, param.name, param.text(value))

    override fun tryOut(name: String, param: ShaderParam, value: Float) = setParam(name, param, value)

    override fun follow(name: String, param: ShaderParam, id: String?, formula: String?) {
        _formulas.put(name, param.name, formula.orEmpty().take(ShaderParams.MAX_FORMULA))
        _follows.put(name, param.name, id.orEmpty())
    }

    override fun resetParams(name: String) {
        _values.update { it - name }
        _follows.update { it - name }
        _formulas.update { it - name }
    }

    /** The picture's phone, at the picture's hour. */
    override fun phone(): ShaderValues.Phone = phone.copy(time = time())

    /** The values there are to follow, each as the picture has it: the hour and the battery are the picture's. */
    override suspend fun sources(): List<ShaderValues.Source> = withContext(Dispatchers.IO) {
        ShaderActions.sources(context, series = false, fresh = true)
            .map { s -> if (s.id in ShaderValues.BUILT_IN) s.copy(value = ShaderValues.of(s.id, emptyMap(), phone())) else s }
    }
}
