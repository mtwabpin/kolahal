// LAST_UPDATED: [2026-12-10 Thu 17:02]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import okhttp3.HttpUrl
import java.io.IOException

/**
 * The hosts a script's pictures may come from: the ones its `@connects` lines list, as for its
 * requests ([ScriptMeta.connects], [ScriptMeta.hostAllowed]). Home fetches a picture that a script's
 * log line or widget asks for, after the run, and checks each hop here before it is looked up or
 * connected to, redirects included.
 */
object PictureReach {
    /** A hop of a picture's fetch that may not be made. The picture doesn't load. */
    class Refused(message: String) : IOException(message)

    /**
     * Stops [url], a hop of a picture's fetch, by throwing [Refused]:
     * - with [httpsOnly], when it isn't https;
     * - with [connects], when its host isn't one they list. Null [connects] allow any host.
     */
    fun check(url: HttpUrl, httpsOnly: Boolean, connects: ScriptMeta.Connects?) {
        if (httpsOnly && !url.isHttps) throw Refused("this picture is only fetched over https")
        if (connects != null && !connects.allows(url.host)) throw Refused("the script can't reach ${url.host}")
    }

    @Volatile
    private var cache: ConnectsCache? = null

    /**
     * The `@connects` hosts of the script named [script], from its code as it is now. Null when its
     * pictures may not be fetched: there is no such script (it was deleted, or renamed: its lines keep
     * the old name), or it is off, or its Internet is off ([fetchableCode]). Reads the database: call
     * it off the main thread.
     */
    fun connectsOf(context: Context, script: String): ScriptMeta.Connects? {
        val c = cache ?: synchronized(this) {
            cache ?: ConnectsCache { name -> fetchableCode(ScriptRepository.get(context.applicationContext).byName(name)) }
                .also { cache = it }
        }
        return c.of(script)
    }

    /**
     * The code of [s] when its pictures may be fetched: it is on, and its grants allow the internet,
     * as for its requests. Null otherwise, and for no script.
     */
    internal fun fetchableCode(s: Script?): String? =
        s?.takeIf { it.enabled && it.grants.allows(ScriptAccess.INTERNET) }?.code
}

/**
 * Each script's `@connects` hosts, by its name. [code] reads a script's code (null when there is none).
 * The code is read at each ask, a small query, so a change made in any process counts at once (scripts
 * run in `:script`, where the version count of this process doesn't move). It is parsed again only
 * when it changed. At most [size] scripts are kept.
 */
internal class ConnectsCache(private val size: Int = 32, private val code: (String) -> String?) {
    private class Entry(val code: String, val connects: ScriptMeta.Connects)

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = this.size > this@ConnectsCache.size
    }

    /** The hosts of the script named [name] ([ScriptMeta.connects]); null when there is no such script. */
    fun of(name: String): ScriptMeta.Connects? {
        val now = code(name)
        if (now == null) {
            synchronized(entries) { entries.remove(name) }
            return null
        }
        synchronized(entries) { entries[name]?.takeIf { it.code == now }?.let { return it.connects } }
        val connects = ScriptMeta.connects(now)
        synchronized(entries) { entries[name] = Entry(now, connects) }
        return connects
    }
}
