// REVIEWED: no
package com.mtwabpin.kolahal

import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptSources
import org.json.JSONArray
import org.json.JSONObject
import org.junit.rules.ExternalResource
import java.io.File
import java.io.IOException

/**
 * The plugins shared in kolahal-scripts, from the copies in the test APK (src/shared/scripts).
 * - A test that only runs them reads [entries] and [code].
 * - As a rule, it also keeps those a test names with [listed] as kolahal-scripts' list, as if downloaded a moment ago. The list
 *   read again and each file come from here too ([ScriptCatalog.reader]), so nothing goes online. Afterwards, the list kept
 *   is as it was, and the records of those plugins are gone.
 */
class SharedPlugins : ExternalResource() {
    data class Plugin(val file: String, val name: String, val lang: ScriptLang)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assets = instrumentation.context.assets

    val entries: List<Plugin> = assets.list("scripts").orEmpty().sorted().mapNotNull { file ->
        ScriptLang.of(file.substringAfterLast('.'))?.let { Plugin(file, file.substringBeforeLast('.'), it) }
    }

    fun named(name: String): Plugin = entries.single { it.name == name }

    fun code(p: Plugin): String = assets.open("scripts/${p.file}").use { it.readBytes().toString(Charsets.UTF_8) }

    // ---- as kolahal-scripts' list ----

    private val catalog by lazy { ScriptCatalog(context) }
    private val cache = File(context.filesDir, "script-catalog.json")
    private val prefs = Stores.SCRIPT_CATALOG.open(context)
    private var hadCache: ByteArray? = null
    private var hadFetched: Long? = null
    private var listed: List<Plugin> = emptyList()

    /** True: nothing answers, as with no network. */
    @Volatile
    var offline = false

    override fun before() {
        hadCache = cache.takeIf { it.exists() }?.readBytes()
        hadFetched = prefs.getLong("fetched", -1).takeIf { it >= 0 }
        ScriptCatalog.reader = { url ->
            if (offline) throw java.net.UnknownHostException("no network")
            val file = listed.firstOrNull { url.endsWith("/scripts/${it.name}/${it.file}") }
            when {
                file != null -> code(file)
                url == ScriptSources.DEFAULT.index -> list()
                ScriptSources.OWN.any { it.index == url } -> NOTHING_SHARED
                else -> throw ScriptSources.Missing("HTTP 404")
            }.toByteArray()
        }
    }

    /** The list has the plugins with these [names], in the versions here, and is kept. */
    fun listed(vararg names: String) {
        listed = names.map(::named)
        catalog.keepOwn(list())
    }

    private fun list(): String {
        val scripts = listed.map { p ->
            val code = code(p)
            JSONObject().put("name", p.name).put("lang", p.lang.ext).put("path", "scripts/${p.name}/${p.file}")
                .put("sha256", sha256Hex(code.toByteArray())).put("title", ScriptMeta.title(code) ?: p.name)
                .put("desc", ScriptMeta.description(code).orEmpty()).put("version", ScriptMeta.version(code).orEmpty())
                .put("command", ScriptMeta.isCommand(code)).put("uses", JSONArray(ScriptMeta.uses(code).toList()))
        }
        return JSONObject().put("format", 1).put("scripts", JSONArray(scripts)).toString()
    }

    private fun entry(p: Plugin): ScriptCatalog.Entry =
        catalog.cached().orEmpty().firstOrNull { it.name == p.name && it.source == ScriptCatalog.SOURCE }
            ?: throw IOException("${p.name} isn't listed")

    /** Installs [p] from the list, on, with everything it declares allowed. */
    fun install(p: Plugin): Script = catalog.install(entry(p), code(p), ScriptMeta.uses(code(p)).associateWith { true })

    /** Says that the copy of [name] was installed from kolahal-scripts as [code]: an older version than the list's. */
    fun record(name: String, code: String) =
        catalog.record(name, ScriptCatalog.Origin(sha256Hex(code.toByteArray()), code, ScriptCatalog.SOURCE).text())

    fun recorded(name: String): String? = catalog.origin(name)?.code

    /** Where the copy of [p] stands against the list. */
    fun state(p: Plugin): ScriptCatalog.State = catalog.state(entry(p), ScriptRepository.get(context).all())

    override fun after() {
        ScriptCatalog.reader = null
        listed.forEach { catalog.forget(it.name) }
        hadCache?.let { cache.writeBytes(it) } ?: cache.delete()
        prefs.edit { hadFetched?.let { putLong("fetched", it) } ?: remove("fetched") }
    }
}
