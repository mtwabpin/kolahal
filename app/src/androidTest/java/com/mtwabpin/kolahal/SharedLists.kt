// REVIEWED: no
package com.mtwabpin.kolahal

import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.rules.ExternalResource
import java.io.File
import java.security.MessageDigest

/** A shader in a shared list, with the code the list's checksum is for. */
data class ListedShader(
    val name: String,
    val title: String,
    val desc: String,
    val author: String,
    val version: String,
    val code: String,
    val tags: List<String> = emptyList(),
    val animated: Boolean = false,
    val requires: String? = null,
    val tilt: Boolean = false,
) {
    val sha: String = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun json() = JSONObject().put("name", name).put("path", "shaders/$name/$name.agsl")
        .put("sha256", sha).put("title", title).put("desc", desc).put("author", author)
        .put("version", version).put("license", "MIT").put("tags", JSONArray(tags))
        .put("animated", animated).apply { requires?.let { put("requires", it) } }
        // Optional: a list written before it doesn't have it.
        .apply { if (tilt) put("tilt", true) }
}

/**
 * The shared lists with shaders in them, kept as if downloaded a moment ago. A list read again, and a
 * shader's file, come from what was [listed] too ([ScriptCatalog.reader]), so nothing goes online.
 * After the test, kolahal-scripts' list is as it was, the added source is gone, and so are the shaders
 * and records of the names the test used.
 */
class SharedShaderLists : ExternalResource() {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val cache = File(context.filesDir, "script-catalog.json")
    private val prefs = Stores.SCRIPT_CATALOG.open(context)
    private var hadCache: ByteArray? = null
    private var hadFetched: Long? = null
    private val names = HashSet<String>()

    /** What the sources answer, by address. */
    private val served = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** True: nothing answers, as with no network. */
    @Volatile
    var offline = false

    val catalog = ScriptCatalog(context)
    val store = ShaderStore(context, catalog)

    /** A source of one's own, as `owner/name`. */
    val other = (ScriptSources.parse("slowner/shaders") as ScriptSources.Parsed.Ok).source

    override fun before() {
        hadCache = cache.takeIf { it.exists() }?.readBytes()
        hadFetched = prefs.getLong("fetched", -1).takeIf { it >= 0 }
        ScriptCatalog.reader = { url ->
            if (offline) throw java.io.IOException("no network")
            // A source with nothing listed has an empty list, and no list for this version.
            val empty = NOTHING_SHARED.takeIf { url == other.index || ScriptSources.OWN.any { it.index == url } }
            (served[url] ?: empty ?: throw ScriptSources.Missing("HTTP 404")).toByteArray()
        }
    }

    /** [source]'s list on the network has [shaders] and their files. The copy kept stays as it is until the list is read again. */
    fun serve(vararg shaders: ListedShader, source: ScriptSources.Source = ScriptSources.DEFAULT, folder: String? = null): String {
        names += shaders.map { it.name }
        val list = JSONObject().put("format", 1).put("scripts", JSONArray())
            .put("shaders", JSONArray(shaders.map { it.json() })).toString()
        served[if (folder == null) source.index else source.folderIndex(folder)] = list
        for (s in shaders) served[source.folderBase(folder) + "shaders/${s.name}/${s.name}.agsl"] = s.code
        return list
    }

    /**
     * Puts [shaders] in kolahal-scripts' list, or in [source]'s, which is then added. [folder]: the
     * version folder the list came from, null for the general list.
     */
    fun listed(
        vararg shaders: ListedShader,
        source: ScriptSources.Source = ScriptSources.DEFAULT,
        folder: String? = null,
    ) {
        val list = serve(*shaders, source = source, folder = folder)
        if (source == ScriptSources.DEFAULT) catalog.keepOwn(list, folder) else catalog.keep(source, list, folder)
        if (!source.builtIn) catalog.add(source)
        assertEquals(
            shaders.map { it.name },
            store.cached().filter { it.source == source.name }.map { it.name })
        // The scripts of a list with shaders are read as ever.
        assertEquals(emptyList<ScriptCatalog.Entry>(), catalog.cached(source))
    }

    /** Installs [shader] from kolahal-scripts' list, which has it now. */
    fun installed(shader: ListedShader) {
        listed(shader)
        store.install(store.cached().first { it.name == shader.name }, shader.code)
    }

    override fun after() {
        // Read once more, so no error of a test's is left with the list.
        offline = false
        catalog.listing(ScriptSources.DEFAULT, refresh = true)
        ScriptCatalog.reader = null
        catalog.add(other)
        catalog.remove(other.name)
        names.forEach {
            Shaders.remove(context, it)
            store.forget(it)
        }
        hadCache?.let { cache.writeBytes(it) } ?: cache.delete()
        prefs.edit { hadFetched?.let { putLong("fetched", it) } ?: remove("fetched") }
    }
}

/** A source's list with nothing in it. */
const val NOTHING_SHARED = """{"format":1,"scripts":[],"shaders":[]}"""

/** Keeps [raw] as kolahal-scripts' list, read now, and an empty one of each other of Kolahal's own: so none of them is read online. */
fun ScriptCatalog.keepOwn(raw: String, folder: String? = null) {
    keep(ScriptSources.DEFAULT, raw, folder)
    for (other in ScriptSources.OWN - ScriptSources.DEFAULT) keep(other, NOTHING_SHARED)
}
