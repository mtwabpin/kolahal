// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * One data file of a plugin, as one version of the plugin has it: its [name] on the `@data` line, its [size] in bytes and its
 * SHA-256. [url]: where it is downloaded from. Null for one that came in a zip or from the plugin folder.
 */
internal data class DataFile(val name: String, val size: Long, val sha256: String, val url: String? = null)

/**
 * What this phone knows of a plugin's setup ([PluginDataFiles] keeps it).
 * - [wanted]: the data files of the version of the plugin that is installed.
 * - [current]: those that the data in use was made from, which `db.read` gives.
 * - [done]: the [PluginSetup.stamp] of the last setup that ended well. Null when there was none.
 * - [failed]: why the last one didn't. While one goes on, it is what there is to say if its process ends in the middle ([PluginSetup.DIED]).
 * - [of]: the version in the plugin list that [wanted] is from ([ScriptCatalog.Entry.stamp]). Null for files that came another way.
 * - [auto]: the plugin ran before an update that brought its first setup, so that one starts by itself.
 * - [again]: when you asked for the data files anew ([PluginDataFiles.again]), in milliseconds since 1970: those older than that are downloaded again.
 * - [lost]: a file of [current] is gone from the phone. Not kept: [PluginDataFiles.state] looks.
 */
internal data class SetupState(
    val wanted: List<DataFile> = emptyList(),
    val current: List<DataFile> = emptyList(),
    val done: String? = null,
    val failed: Failure? = null,
    val of: String? = null,
    val auto: Boolean = false,
    val again: Long? = null,
    val lost: Boolean = false,
) {
    /**
     * A setup that failed: of what ([stamp]), why ([text]), and when ([at], in milliseconds since 1970). [deaths]: how many of
     * the same in a row ended with their process. [said]: the log told you that they do.
     */
    data class Failure(val stamp: String, val text: String, val at: Long, val deaths: Int = 0, val said: Boolean = false)

    fun encode(): String = Json.stringify(buildMap {
        put("wanted", wanted.map(::fields))
        put("current", current.map(::fields))
        done?.let { put("done", it) }
        failed?.let { put("failed", mapOf("stamp" to it.stamp, "text" to it.text, "at" to it.at, "deaths" to it.deaths, "said" to it.said)) }
        of?.let { put("of", it) }
        if (auto) put("auto", true)
        again?.let { put("again", it) }
    })

    companion object {
        private fun fields(f: DataFile): Map<String, Any> = buildMap {
            put("name", f.name)
            put("size", f.size)
            put("sha256", f.sha256)
            f.url?.let { put("url", it) }
        }

        /** What [encode] wrote. A text that can't be read is an empty state: the plugin is set up again. */
        fun decode(text: String): SetupState {
            val m = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull() ?: return SetupState()
            fun files(key: String) = (m[key] as? List<*>).orEmpty().mapNotNull { item ->
                val f = item as? Map<*, *> ?: return@mapNotNull null
                DataFile(
                    f["name"]?.toString() ?: return@mapNotNull null,
                    (f["size"] as? Number)?.toLong() ?: return@mapNotNull null,
                    f["sha256"]?.toString() ?: return@mapNotNull null,
                    f["url"]?.toString(),
                )
            }
            val failed = (m["failed"] as? Map<*, *>)?.let {
                Failure(it["stamp"].toString(), it["text"].toString(), (it["at"] as? Number)?.toLong() ?: 0, (it["deaths"] as? Number)?.toInt() ?: 0, it["said"] == true)
            }
            return SetupState(files("wanted"), files("current"), m["done"]?.toString(), failed, m["of"]?.toString(), m["auto"] == true, (m["again"] as? Number)?.toLong())
        }
    }
}

/**
 * When a plugin has to be set up: one with an `@data` or an `@setup` line ([ScriptMeta.data], [ScriptMeta.setup]). Pure.
 * - It is due when it was never set up on this phone, when a data file of it changed, and when the number on its `@setup`
 *   line did: the [stamp] of the last setup is another one. And when a file it was made from is gone, or you asked for the files anew.
 * - It is [blocked] while it was never set up: nothing of it runs. One that was set up before goes on with the data it
 *   has until the next setup has ended well.
 */
internal object PluginSetup {
    /** What a setup of a plugin of the number [setup], with the data files [names], is of. [wanted]: those files as they are now. */
    fun stamp(setup: Int?, names: List<String>, wanted: List<DataFile>): String {
        val known = wanted.associateBy { it.name }
        return (listOf("setup ${setup ?: 0}") + names.sorted().map { "$it ${known[it]?.sha256 ?: "?"}" }).joinToString("\n")
    }

    fun stamp(p: ScriptMeta.Parsed, state: SetupState): String = stamp(p.setup, p.data, state.wanted)

    /** Whether a plugin with this header is set up at all. */
    fun needed(p: ScriptMeta.Parsed): Boolean = p.setup != null || p.data.isNotEmpty()

    fun due(p: ScriptMeta.Parsed, state: SetupState): Boolean = needed(p) && (state.done != stamp(p, state) || state.lost || state.again != null)

    fun blocked(p: ScriptMeta.Parsed, state: SetupState): Boolean = needed(p) && state.done == null

    /** The files on the `@data` line whose size and hash this phone doesn't know: where the plugin came from didn't say, or it was restored from a backup. */
    fun unknown(p: ScriptMeta.Parsed, state: SetupState): List<String> = p.data - state.wanted.mapTo(HashSet()) { it.name }

    /**
     * Whether the files known are those of another version than the one [installed] from the list: Kolahal ended between storing
     * the plugin and saying which files it has.
     */
    fun stale(state: SetupState, installed: String?): Boolean = state.of != null && installed != null && state.of != installed

    /** Whether the last setup of this version ended because a file wasn't the one in the plugin list: the list may know better by now. */
    fun mismatched(p: ScriptMeta.Parsed, state: SetupState): Boolean = state.failed?.let { it.stamp == stamp(p, state) && MISMATCH in it.text } == true

    /** Whether the version before of a plugin, with this header, ran: it was on, and set up if it had to be. An update must not stop it for good. */
    fun ran(p: ScriptMeta.Parsed, state: SetupState, on: Boolean): Boolean = on && (!blocked(p, state) || state.auto)

    /**
     * Whether a setup starts by itself at [now]: for a plugin that was set up before, or ran before it needed a setup
     * ([SetupState.auto]). Not again for [AGAIN_MS] after one of the same version failed, and for [DAY_MS] after [DEATHS] in a
     * row that ended with their process.
     */
    fun byItself(p: ScriptMeta.Parsed, state: SetupState, now: Long): Boolean =
        due(p, state) && (!blocked(p, state) || state.auto) && unknown(p, state).isEmpty() &&
            state.failed?.takeIf { it.stamp == stamp(p, state) }?.let { now - it.at !in 0 until if (it.deaths < DEATHS) AGAIN_MS else DAY_MS } != false

    /** Whether the log has to say that the setup keeps ending with its process: once for each version ([died]). */
    fun toSay(p: ScriptMeta.Parsed, state: SetupState): Boolean =
        due(p, state) && state.failed?.let { it.stamp == stamp(p, state) && it.deaths >= DEATHS && !it.said } == true

    /** That line, of the plugin [name] with the [title]. While it is [blocked], its page can start the setup. */
    fun died(title: String, name: String, blocked: Boolean): String =
        "$title couldn't be set up\nThe plugin process ended $DEATHS times during the setup\nKolahal tries again once a day at most\n" +
            if (blocked) "'gui $name' sets it up now" else "Until then it goes on with the data it has"

    private const val AGAIN_MS = 6 * 60 * 60_000L

    /** After so many setups in a row that ended with their process, the next starts by itself only a day later. */
    const val DEATHS = 3
    private const val DAY_MS = 24 * 60 * 60_000L

    /** Why a setup failed whose process ended in the middle: nothing could say it then. */
    const val DIED = "The plugin process ended during the setup\nIt may have used too much memory"

    /** What is wrong with a data file that isn't the one in the plugin list. */
    const val MISMATCH = "doesn't match the plugin list"
    const val MISMATCH_HINT = "Update the plugin, or check your internet connection"
}

/**
 * One step of a setup that goes on, as the plugin's page shows it: what it does, and how much of it is [done] of [total], if that is known.
 * [bytes]: it is the download of the data files, and those two are bytes.
 */
internal data class SetupStep(val text: String, val done: Double? = null, val total: Double? = null, val bytes: Boolean = false) {
    /** From 0 to 1, or null when it isn't known. */
    val share: Float? get() = if (done == null || total == null || total <= 0) null else (done / total).coerceIn(0.0, 1.0).toFloat()

    fun encode(): String = Json.stringify(buildMap {
        put("text", text)
        done?.let { put("done", it) }
        total?.let { put("total", it) }
        if (bytes) put("bytes", true)
    })

    companion object {
        const val DOWNLOADING = "Downloading"
        const val PREPARING = "Preparing"

        /** What [encode] wrote, or null when it can't be read, as in the moment it is being written. */
        fun decode(text: String): SetupStep? {
            val m = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull() ?: return null
            return SetupStep(m["text"]?.toString() ?: return null, (m["done"] as? Number)?.toDouble(), (m["total"] as? Number)?.toDouble(), m["bytes"] == true)
        }

        /** What `setup.step(text, done?, total?)` says. [text] is one plain line already. Throws with what to write instead. */
        fun of(text: String, done: Any?, total: Any?): SetupStep {
            if (done == null && total == null) return SetupStep(text)
            fun number(v: Any?) = (v as? Number)?.toDouble()?.takeIf(Double::isFinite)
            val d = number(done)
            val t = number(total)
            require(d != null && t != null && t > 0) { "setup.step: done and total are numbers, and total is over 0\nSuch as setup.step(\"Reading words\", 3, 10)" }
            return SetupStep(text, d.coerceIn(0.0, t), t)
        }
    }
}
