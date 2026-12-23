// LAST_UPDATED: [2026-12-23 Wed 10:29]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import java.io.File

/**
 * The shaders a plugin brings with it, for its own page and pictures. They are the plugin's: they come and go with it,
 * and the Shaders tab doesn't list them.
 */
object PluginShaders {
    /** The folder of [plugin]'s shaders. */
    fun dir(context: Context, plugin: String) = File(File(context.filesDir, "plugin-shaders"), plugin)

    /** The code of the shader that [plugin] calls [name]: its own, else one of the Shaders tab's. Null for none. */
    fun source(context: Context, plugin: String, name: String): String? {
        if (!NAME.matches(name)) return null
        val own = File(dir(context, plugin), "$name.${ShaderCatalog.EXT}")
        return runCatching { own.takeIf { it.isFile }?.readText() }.getOrNull()
            ?: name.takeIf(Shaders::exists)?.let { Shaders.source(context, it) }
    }

    private val NAME = Regex("[a-z0-9][a-z0-9-]{0,39}")
}
