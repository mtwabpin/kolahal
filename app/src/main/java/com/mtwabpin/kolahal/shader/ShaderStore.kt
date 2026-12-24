// LAST_UPDATED: [2026-12-25 Fri 00:34]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.FullBackup
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.widgets.StatScenes
import java.io.IOException

/**
 * Installs the shaders shared in the sources of Get plugins ([ScriptCatalog] reads their lists),
 * and remembers where each came from. Used by the Shaders tab, and by `shader get`.
 * - A shader is installed only when the downloaded file matches its list and can be used
 *   ([ShaderMeta.problems]). It is then a file on the phone, as the user's own are ([Shaders]).
 * - Installing doesn't turn it on.
 * - One the user edited is never replaced without asking.
 */
class ShaderStore(
    private val context: Context,
    private val catalog: ScriptCatalog = ScriptCatalog(context)
) {
    private val prefs by lazy { Stores.SHADER_CATALOG.open(context) }

    /** What is about this phone, and in no backup. */
    private val phone by lazy { KvStore(context, Stores.WORKER) }

    /** Every source's shaders from the last download, in source order. Nothing is downloaded. */
    fun cached(): List<SharedShader> = catalog.cachedShaders()

    /** Downloads [e]'s file and checks it against the list. */
    fun download(e: SharedShader): String =
        catalog.download(e, e.path, e.sha256, ShaderMeta.MAX_BYTES.toLong(), "shader")

    /** Where [e] stands on this phone. Reads a file: not on the main thread. */
    fun state(e: SharedShader): ScriptCatalog.State = SharedShaders.state(
        e,
        Shaders.sourceAnywhere(context, e.name),
        origin(e.name),
        BuildConfig.VERSION_NAME
    )

    /** Why [e]'s name is taken ([ScriptCatalog.State.NAME_TAKEN]). */
    fun taken(e: SharedShader): String = taken(e.name, e.source)

    private fun taken(name: String, source: String): String {
        val from = installedFrom(name)
        return when {
            from != null && from != source -> "You installed $name from $from"
            else -> "You have your own shader named $name"
        }
    }

    /**
     * Installs [e] with [code] from [download]: a new file, or a new version of the one installed from the
     * same source. [replace] lets it overwrite a copy the user edited. A new version that this phone can't draw isn't taken:
     * the one at hand may be in use.
     */
    fun install(e: SharedShader, code: String, replace: Boolean = false) {
        check(e, code)
        if (Shaders.exists(e.name)) compileError(code)?.let {
            throw IllegalStateException("this phone can't draw the new version of ${e.name}, so yours stays\n$it")
        }
        when (state(e)) {
            ScriptCatalog.State.NEEDS_NEWER -> throw IllegalStateException("${e.name} needs Kolahal ${e.requires}")
            ScriptCatalog.State.NAME_TAKEN -> throw IllegalStateException(taken(e))
            ScriptCatalog.State.MODIFIED ->
                if (!replace) throw IllegalStateException("you edited ${e.name}; replace it to install this version")

            else -> Unit
        }
        put(e.name, code, SharedShaders.Origin.of(e, code))
    }

    /** Throws when [code], the file of [e], can't be used here: it needs a newer Kolahal, or something is wrong with it. */
    private fun check(e: SharedShader, code: String) {
        val requires = ShaderMeta.parse(code).requires
        if (requires != null && ScriptMeta.isNewer(requires, BuildConfig.VERSION_NAME)) {
            throw IllegalStateException("${e.name} needs Kolahal $requires")
        }
        ShaderMeta.problems(code).firstOrNull()
            ?.let { throw IllegalStateException("${e.name} can't be used: $it") }
    }

    /** Why this phone can't draw [code]; null when it can, and on an Android that draws no shader. */
    private fun compileError(code: String): ShaderMeta.CompileError? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Shaders.compileError(code) else null

    /** Saves [code] as shader [name], installed as [origin] says. A version that waited ([hold]) is no longer wanted. */
    private fun put(name: String, code: String, origin: SharedShaders.Origin) {
        val before = recorded(name)
        val was = origin(name)
        try {
            // Recorded first: saving the file makes the screens read it again, with where it is from. On the storage before the
            // file, and with the version before: Kolahal may end between the two.
            commit(mapOf(name to origin.text(before = was)))
            Shaders.save(context, name, code)
        } catch (failed: Exception) {
            record(name, before)
            throw failed
        }
        if (was != null) record(name, origin.text())
        drop(name)
    }

    /**
     * Saves [code] as shader [name], from a backup in which [raw] was recorded of it ([recordsIn]). Null, or no record: it
     * was the user's own there, and is here.
     */
    fun restore(name: String, code: String, raw: String?) {
        val origin = SharedShaders.Origin.read(raw) { code }
        if (origin != null) return put(name, code, origin)
        Shaders.save(context, name, code)
        forget(name)
    }

    /**
     * Updates to [e] with [code], by itself ([ShaderUpdates]). As [install], and only over a copy that nobody edited; and
     * the phone must be able to draw the new version, or the one at hand stays. With [redraw] it isn't used yet: it waits
     * until the still picture that shows the old one is drawn again ([takeHeld]), which has been so [redraw] times.
     * False when it wasn't taken. One the phone can't draw is remembered ([refused]), so it isn't downloaded again each day.
     */
    fun update(e: SharedShader, code: String, redraw: Int? = null): Boolean {
        check(e, code)
        if (compileError(code) != null) {
            // On a full phone it isn't kept, and is only downloaded once more.
            runCatching { phone.set(REFUSED + e.name, refusal(e.sha256, Build.FINGERPRINT)) }
            return false
        }
        // Asked last: it may have been edited or uninstalled while its file came.
        if (state(e) != ScriptCatalog.State.UPDATE_AVAILABLE) return false
        val origin = SharedShaders.Origin.of(e, code)
        if (redraw == null) put(e.name, code, origin)
        else {
            Shaders.write(held(e.name), code)
            record(NEXT + e.name, origin.text(redraw))
        }
        return true
    }

    /** The SHA-256 of the version of [name] that this phone couldn't draw ([update]), with the Android it has now; null for none. */
    fun refused(name: String): String? = refusedOn(runCatching { phone.get(REFUSED + name) }.getOrNull(), Build.FINGERPRINT)

    /** The SHA-256 of the version of [name] that waits ([update]); null when none does. */
    fun waiting(name: String): String? = SharedShaders.Origin.read(recorded(NEXT + name))?.sha256

    /**
     * Uses the versions that waited ([update]) and whose time has come: the picture was drawn again since, as [redraw] says,
     * or [still] says it isn't kept still any more. One whose shader was edited, updated or uninstalled meanwhile is
     * dropped. Reads and writes files, and not what people set: [ShaderStill.load] calls it while that is read.
     */
    fun takeHeld(redraw: Int, still: (String) -> Boolean = { true }) {
        for (name in prefs.all.keys.filter { it.startsWith(PREFIX + NEXT) }.map { it.removePrefix(PREFIX + NEXT) }) {
            val raw = recorded(NEXT + name)
            val next = SharedShaders.Origin.read(raw)
            val code = runCatching { held(name).takeIf { it.isFile }?.readText() }.getOrNull()
            val now = origin(name)
            val mine = Shaders.sourceAnywhere(context, name)
            if (next == null || code == null || !next.isCode(code) || now == null || mine == null || !now.isCode(mine) ||
                now.source != next.source
            ) drop(name)
            else if (SharedShaders.Origin.redrawOf(raw) != redraw || !still(name)) put(name, code, next)
        }
    }

    /** Forgets the version of [name] that waits. */
    private fun drop(name: String) {
        if (recorded(NEXT + name) != null) record(NEXT + name, null)
        held(name).delete()
    }

    private fun held(name: String) = Shaders.heldFile(context, name)

    /**
     * The code a card may draw as its scene for [name]: installed from kolahal-scripts, and as it came. A card's
     * shader is drawn beside home's and has no mark of its own in [ShaderSafety], so it can't be turned off after a crash: those
     * are tested before they are shared, and one of the user's own isn't. Where the user has one of their own, or edited it, a
     * card has the one that came with 1.15, if there was one ([SharedShaders.cardCode]). Reads files: not on the main thread.
     */
    fun cardCode(name: String): String? =
        SharedShaders.cardCode(Shaders.sourceAnywhere(context, name), origin(name)) { Shaders.original(context, name) }

    /** The shaders a card can have as its scene ([cardCode], [StatScenes.isScene]), by name. Reads files: not on the main thread. */
    fun scenes(): List<String> =
        Shaders.names.filter { name -> cardCode(name)?.let(ShaderMeta::parse)?.let(StatScenes::isScene) == true }

    // ---- shaders a backup had ------------------------------------------------------------------

    /**
     * What was [recorded] of each shader on the phone that a backup is from, by name: [data] is its raw data. A restore takes
     * those of the shaders it brings; what is recorded of the others here stays.
     */
    fun recordsIn(data: Map<*, *>): Map<String, String> = FullBackup.texts(data, Stores.SHADER_CATALOG)
        .filterKeys { it.startsWith(PREFIX) && !it.startsWith(PREFIX + NEXT) }.mapKeys { it.key.removePrefix(PREFIX) }

    /** What was still [wanted] on the phone that a backup is from, by its raw [data]. */
    fun wantedIn(data: Map<*, *>): List<String> = names(FullBackup.texts(data, Stores.SHADER_CATALOG)[WANTED])

    private fun names(said: String?): List<String> = said.orEmpty().split(' ').filter(ShaderCatalog::valid)

    /**
     * Installs the shaders [names] of 1.15 from the box, with no download: what a backup from then uses. One that can't be
     * written, as on a full phone, is [wanted] and comes later. Not on the main thread.
     */
    fun installFromBox(names: Collection<String>) {
        val left = names.filterNot { name ->
            val code = Shaders.original(context, name)
            code != null && runCatching { put(name, code, SharedShaders.Origin.shared(code)) }.isSuccess
        }
        if (left.isEmpty()) return
        want(wanted() + wantedButTaken().keys + left)
        ShaderUpdates.again()
    }

    /** The shaders of kolahal-scripts that a restored backup named without their code: [ShaderUpdates] installs them. */
    fun wanted(): List<String> = names(prefs.getString(WANTED, null)).filterNot(Shaders::exists)

    /**
     * Those that a restored backup named and that can't come, as another shader here has the name: why, by name. One that is
     * from kolahal-scripts already isn't among them. Reads files: not on the main thread.
     */
    fun wantedButTaken(): Map<String, String> = names(prefs.getString(WANTED, null))
        .filter { Shaders.exists(it) && installedFrom(it) != ScriptCatalog.SOURCE }.associateWith { taken(it, ScriptCatalog.SOURCE) }

    /** Sets what [wanted] and [wantedButTaken] go by. */
    fun want(names: Collection<String>) = prefs.edit {
        if (names.isEmpty()) remove(WANTED) else putString(WANTED, names.distinct().joinToString(" "))
    }

    /** How often the list was without each [wanted] one ([ShaderUpdates.absences]). A backup that comes in starts it over. */
    var absences: Map<String, ShaderUpdates.Absence>
        get() = prefs.getString(ABSENT, null).orEmpty().split(' ').mapNotNull { said ->
            val (name, times, day) = said.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
            name to ShaderUpdates.Absence(times.toIntOrNull() ?: return@mapNotNull null, day.toLongOrNull() ?: return@mapNotNull null)
        }.toMap()
        set(all) = prefs.edit {
            if (all.isEmpty()) remove(ABSENT) else putString(ABSENT, all.entries.joinToString(" ") { (name, a) -> "$name:${a.times}:${a.day}" })
        }

    /**
     * The user's shader [name] with code [mine], compared with what was installed and with the newest
     * version in [latest], the sources' lists. Null when it wasn't installed from a list.
     */
    fun copy(name: String, mine: String, latest: List<SharedShader>): ScriptCatalog.Copy? {
        val origin = origin(name) ?: return null
        return SharedShaders.compare(mine, origin, entry(name, latest), BuildConfig.VERSION_NAME)
    }

    /** The entry in [latest] of the shader that the user's [name] was installed from. Null when there is none. */
    fun entry(name: String, latest: List<SharedShader>): SharedShader? {
        val from = installedFrom(name) ?: return null
        return latest.firstOrNull { it.name == name && it.source == from }
    }

    /** The source that shader [name] was installed from. Null when it wasn't installed from a list. */
    fun installedFrom(name: String): String? = origin(name)?.source

    /** What was recorded when [name] was installed, as stored. Undo puts it back with [record]. */
    fun recorded(name: String): String? = prefs.getString(key(name), null)

    /** Sets what [recorded] returned. Null forgets it. */
    fun record(name: String, raw: String?) = prefs.edit {
        if (raw == null) remove(key(name)) else putString(key(name), raw)
    }

    /**
     * Records that shaders that came with Kolahal up to 1.15 are installed from kolahal-scripts, each with its code, all at
     * once. Throws when it can't be written: a file without its record would count as the user's own.
     */
    fun recordShared(codes: Map<String, String>) = commit(codes.mapValues { SharedShaders.Origin.shared(it.value).text() })

    /** Records [raws], by name, all on the storage when this returns. Throws when that can't be. */
    @SuppressLint("ApplySharedPref", "UseKtx") // Whether it was written matters here.
    private fun commit(raws: Map<String, String>) {
        val edit = prefs.edit()
        raws.forEach { (name, raw) -> edit.putString(key(name), raw) }
        if (!edit.commit()) throw IOException("where the shaders came from can't be saved")
    }

    /** Forgets that [name] was installed from a list, and the version of it that waits: its file is gone. */
    fun forget(name: String) {
        record(name, null)
        drop(name)
    }

    /**
     * What was installed under [name], as long as there is a shader of that name. One of 1.15 that has no file yet
     * ([ShaderBox]) counts as installed already. May read a file: not on the main thread.
     */
    fun origin(name: String): SharedShaders.Origin? =
        if (!Shaders.exists(name)) null
        else SharedShaders.Origin.read(recorded(name)) { Shaders.sourceAnywhere(context, name) }
            ?: Shaders.sourceAnywhere(context, name)?.takeIf { Shaders.inBox(context, name) }?.let(SharedShaders.Origin::shared)

    private fun key(name: String) = PREFIX + name

    companion object {
        /** What is kept of a version, by its [sha256], that can't be drawn with [android], Android's own name of its build. */
        internal fun refusal(sha256: String, android: String): String = "$sha256 $android"

        /** The version in what was kept ([refusal]); null for none, and once Android was updated: a newer one may draw it. */
        internal fun refusedOn(kept: String?, android: String): String? =
            kept?.substringBefore(' ')?.takeIf { kept == refusal(it, android) }

        private const val PREFIX = "installed:"

        /** Before a name in [phone]: the version that it couldn't draw. */
        private const val REFUSED = "shader-refused:"

        /** Before a name: the record of the version that waits. No shader's name has a colon. */
        private const val NEXT = "next:"
        private const val WANTED = "wanted"
        private const val ABSENT = "absent"
    }
}
