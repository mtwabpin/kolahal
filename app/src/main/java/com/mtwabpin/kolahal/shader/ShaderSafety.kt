// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import com.mtwabpin.kolahal.CrashReports
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Keeps a shader that crashes or hangs home from doing it again (pure, over a [Store];
 * [get] gives it the phone's).
 * - A shader is named with what it draws ([id]): one whose drawing changed is another shader, and starts over. One whose
 *   header only says something else is the same.
 * - While a shader that isn't [proven] yet is on screen, it is [arm]ed in the store before its first
 *   frame. If Kolahal then ends by a crash or a hang, the mark is still there at the next start, and
 *   [recover] turns the shader off: a safe mode.
 * - A tripped shader isn't drawn until its code changes or the user turns a shader on again
 *   ([turnedOn]). After [MAX_TRIPS] trips in a row with none [proven] in between, `screen.shader` goes off.
 * - A one-off shader that plays over another app ([ShaderOverApps]) has a mark of its own ([overBegin]): home's
 *   mark is for what home draws, and stays as it is.
 * - The shaders behind widgets pages have marks of their own ([Mark.PAGE]), several at a time, one for each
 *   shader drawn there; one that was drawn when Kolahal crashed or hung is kept from the pages ([pageRecover]).
 */
class ShaderSafety(private val store: Store, private val alsoOn: () -> Unit = {}) {
    interface Store {
        fun get(key: String): String?

        /** Writes [value] (null removes it). With [now], it is on disk when this returns. */
        fun set(key: String, value: String?, now: Boolean = false)
    }

    /** How the process that held the mark ended. A crash in Kotlin code that no shader had a part in ([crashed]) is [OTHER]. */
    enum class Exit { CRASH, HANG, OTHER, UNKNOWN }

    /**
     * Whose marks: each has its own in the store, so neither takes the other's place or takes it away. [max]: how
     * many shaders it marks and keeps [proven] at a time, the last ones.
     */
    enum class Mark(internal val armed: String, internal val proven: String, internal val max: Int) {
        /** Home's own shader: one. */
        HOME("shader.armed", "shader.proven", 1),

        /** The shaders behind widgets pages: one for each page that is drawn, beside home's. */
        PAGE("shader.page-armed", "shader.page-proven", ShaderSafety.MAX_BARRED),
    }

    private val _version = MutableStateFlow(0)

    /** Grows at each change of what is tripped. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun tripped(): String? = store.get(TRIPPED)

    fun isTripped(id: String): Boolean = tripped() == id

    /**
     * [isTripped] for the shader [name] whose code is [source]. Its [id] is worked out from the whole code, so only when one of
     * its name is tripped: for a list of shaders, where that is one at most.
     */
    fun isTripped(name: String, source: String): Boolean = tripped()?.takeIf { nameOf(it) == name }?.let { it == id(name, source) } == true

    /** Why the [tripped] shader was turned off, when that is known. */
    fun why(): String? = store.get(WHY)

    /** The shader named last, so `shader on` turns it on again. */
    var last: String?
        get() = store.get(LAST)
        set(name) = store.set(LAST, name)

    /** How many surfaces draw each shader now (home, and a screen over it; each widgets page), by [Mark]. */
    private val shown = HashMap<Pair<Mark, String>, Int>()

    /**
     * [id] is about to be compiled: it is marked, on disk, unless it is [proven] already, so a crash
     * while compiling is caught too. [arm] follows when it is drawn, [cancel] when it isn't. [mark]: whose
     * mark it is; another's stays as it is.
     */
    @Synchronized
    fun begin(id: String, mark: Mark = Mark.HOME) = addMark(id, mark, now = true)

    /** Marks [id] under [mark] unless it is [proven] or marked already. With [now], it is on disk when this returns. */
    private fun addMark(id: String, mark: Mark, now: Boolean) {
        val armed = list(mark.armed)
        if (id in list(mark.proven) || id in armed) return
        store.set(mark.armed, join((armed + id).takeLast(mark.max)), now)
    }

    /** [id] was [begin]ned and won't be drawn: its mark goes, unless a surface draws it. */
    @Synchronized
    fun cancel(id: String, mark: Mark = Mark.HOME) {
        if ((mark to id) !in shown) unmark(mark, id)
    }

    /**
     * A surface starts drawing [id]: it is marked until it is [proven]. Each needs its [disarm]. It is [begin]ned
     * before it compiles, so its first mark is on disk already. Marked again here after a [disarm] (home comes back),
     * the write doesn't wait for the disk: this runs on the main thread.
     */
    @Synchronized
    fun arm(id: String, mark: Mark = Mark.HOME) {
        shown[mark to id] = (shown[mark to id] ?: 0) + 1
        addMark(id, mark, now = false)
    }

    /** A surface stopped drawing [id] without trouble. The mark goes with the last of them. */
    @Synchronized
    fun disarm(id: String, mark: Mark = Mark.HOME) {
        val left = (shown[mark to id] ?: return) - 1
        if (left > 0) {
            shown[mark to id] = left
            return
        }
        shown.remove(mark to id)
        unmark(mark, id)
    }

    /** [id] ran well for long enough. Its mark goes, and so does the count of trips. */
    @Synchronized
    fun proven(id: String, mark: Mark = Mark.HOME) {
        store.set(mark.proven, join((list(mark.proven) - id + id).takeLast(mark.max)))
        store.set(TRIPS, null)
        unmark(mark, id)
    }

    private fun unmark(mark: Mark, id: String) {
        val armed = list(mark.armed)
        if (id in armed) store.set(mark.armed, join(armed - id))
    }

    /** The ids kept under [key], one to a line: one id is written as it is. */
    private fun list(key: String): List<String> = store.get(key)?.split('\n').orEmpty()

    /** [ids] as [list] reads them; none removes the key. */
    private fun join(ids: List<String>): String? = ids.joinToString("\n").ifEmpty { null }

    /**
     * Turns [id] off: gone with a crash ([why], for the Shaders screen). Returns how many
     * trips in a row there are with this one, or null when it was tripped already. Without [counts],
     * this trip doesn't add to them.
     */
    @Synchronized
    fun trip(id: String, why: String? = null, counts: Boolean = true): Int? {
        if (isTripped(id)) return null
        val before = store.get(TRIPS)?.toIntOrNull() ?: 0
        val count = if (counts) before + 1 else before
        Mark.entries.forEach { unmark(it, id) }
        store.set(TRIPPED, id)
        store.set(WHY, why)
        if (counts) store.set(TRIPS, count.toString())
        _version.update { it + 1 }
        return count
    }

    /**
     * The user turned a shader on: it may be drawn again, and tripped again. One kept from other apps may play there
     * again, and one kept from widgets pages may be drawn there again. [alsoOn] does the same for the marks kept elsewhere.
     */
    fun turnedOn() {
        alsoOn()
        if (store.get(OVER_BARRED) != null) store.set(OVER_BARRED, null)
        val pages = store.get(PAGE_BARRED) != null
        if (pages) store.set(PAGE_BARRED, null)
        val tripped = tripped() != null
        if (tripped) {
            store.set(TRIPPED, null)
            store.set(WHY, null)
        }
        if (pages || tripped) _version.update { it + 1 }
    }

    /**
     * At the first use of shaders in a process: the shader that an earlier process was drawing when
     * it ended, if that ended by a crash or a hang (or for a reason nobody knows). The mark is
     * removed either way; the caller trips the shader.
     */
    @Synchronized
    fun recover(exit: Exit): String? {
        val id = store.get(Mark.HOME.armed) ?: return null
        store.set(Mark.HOME.armed, null)
        return id.takeIf { exit != Exit.OTHER }
    }

    /**
     * As [recover], for the shaders that an earlier process was drawing behind widgets pages ([Mark.PAGE]) when it
     * ended. They are kept from the pages ([pageBarred]) until their code changes or the user turns a shader on
     * ([turnedOn]), also after another shader trips. The caller trips each; only the last one tripped is
     * kept from home too ([tripped] holds one id).
     */
    @Synchronized
    fun pageRecover(exit: Exit): List<String> {
        val ids = list(Mark.PAGE.armed)
        if (ids.isEmpty()) return emptyList()
        store.set(Mark.PAGE.armed, null)
        if (exit == Exit.OTHER) return emptyList()
        store.set(PAGE_BARRED, join((list(PAGE_BARRED) - ids.toSet() + ids).takeLast(MAX_BARRED)))
        _version.update { it + 1 }
        return ids
    }

    /** Whether [id] was drawn behind a widgets page when Kolahal crashed or hung: it isn't drawn there again. */
    fun pageBarred(id: String): Boolean = id in list(PAGE_BARRED)

    /** Whether [id] isn't drawn behind a widgets page: it was turned off ([isTripped]) or kept from the pages ([pageBarred]). */
    fun keptFromPages(id: String): Boolean = isTripped(id) || pageBarred(id)

    /** [keptFromPages] for the shader [name] whose code is [source], as [isTripped] of the same: mostly none of its name is kept. */
    fun keptFromPages(name: String, source: String): Boolean {
        val kept = (list(PAGE_BARRED) + listOfNotNull(tripped())).filter { nameOf(it) == name }
        return kept.isNotEmpty() && id(name, source) in kept
    }

    /**
     * [id] is about to be compiled, to play over another app: it is marked, on disk, apart from home's mark
     * ([begin]). [overEnd] follows when its window is gone, or when it never got one.
     */
    @Synchronized
    fun overBegin(id: String) = store.set(OVER, id, now = true)

    /** [id] has played over the app, or won't. Its mark goes. */
    @Synchronized
    fun overEnd(id: String) {
        if (store.get(OVER) == id) store.set(OVER, null)
    }

    /**
     * As [recover], for the shader that an earlier process was playing over another app when it ended. It is
     * kept from other apps ([overBarred]) until its code changes or the user turns a shader on ([turnedOn]).
     * The caller trips it, which keeps it from home too.
     */
    @Synchronized
    fun overRecover(exit: Exit): String? {
        val id = store.get(OVER) ?: return null
        store.set(OVER, null)
        if (exit == Exit.OTHER) return null
        store.set(OVER_BARRED, (barred() - id + id).takeLast(MAX_BARRED).joinToString("\n"))
        return id
    }

    /** Whether [id] was playing over another app when Kolahal crashed or hung: it doesn't play there by itself again. */
    fun overBarred(id: String): Boolean = id in barred()

    private fun barred(): List<String> = store.get(OVER_BARRED)?.split('\n').orEmpty()

    /**
     * Once, before anything is recovered or drawn: each mark that Kolahal 1.15 or older left becomes what [now] makes of
     * it ([renewed]), so a shader that was off stays off. It named a shader by its whole file. Stopped half way, the next
     * start does it again.
     */
    @Synchronized
    fun renew(now: (String) -> String) {
        if (store.get(IDS) == IDS_NOW) return
        var changed = false
        for (key in Mark.entries.flatMap { listOf(it.armed, it.proven) } + listOf(TRIPPED, OVER, OVER_BARRED, PAGE_BARRED)) {
            val ids = list(key)
            val then = ids.map(now).distinct()
            if (then == ids) continue
            store.set(key, join(then))
            changed = true
        }
        store.set(IDS, IDS_NOW, now = true)
        if (changed) _version.update { it + 1 }
    }

    companion object {
        /** After this many trips in a row, `screen.shader` goes off. */
        const val MAX_TRIPS = 3

        /**
         * How many shaders are kept from other apps, or from widgets pages, at most: the last ones. As many are marked on the
         * pages, and known there as [proven]: more than the pages' cards have, or the first ones are marked over and over.
         */
        const val MAX_BARRED = 64

        private const val TRIPPED = "shader.tripped"
        private const val WHY = "shader.why"
        private const val TRIPS = "shader.trips"
        private const val LAST = "shader.last"
        private const val OVER = "shader.over"
        private const val OVER_BARRED = "shader.over-barred"
        private const val PAGE_BARRED = "shader.page-barred"

        /** How the marks name shaders ([id]): none is stored by 1.15 and older. */
        private const val IDS = "shader.ids"
        private const val IDS_NOW = "2"

        /** The shader [name] whose code is [source], as the store names it: by what it draws ([ShaderMeta.drawing]). */
        fun id(name: String, source: String): String = hashed(name, ShaderMeta.drawing(source))

        private fun hashed(name: String, text: String) = name + "@" + sha256Hex(text.toByteArray()).take(12)

        /**
         * The [id] now of the shader that Kolahal 1.15 or older called [old], whose code is [code] now (null: it is gone).
         * [box]: the code of the one of its name that came with 1.15 ([ShaderBox]); its text isn't quite that of 1.15, so
         * it is known by its name. Any other is known by its whole text. One that changed since keeps [old], which is no
         * shader's any more.
         */
        internal fun renewed(old: String, code: String?, box: String?): String {
            val name = nameOf(old)
            val same = code != null && (old == hashed(name, code) || box != null && ShaderMeta.sameDrawing(code, box))
            return if (same) id(name, code) else old
        }

        fun nameOf(id: String): String = id.substringBefore('@')

        private val holder = Singleton(::create, mainOnly = true)

        fun get(context: Context): ShaderSafety = holder.get(context)

        /** A shader turned on lets plugins' pictures be drawn again too ([pictures], [drawn]). In `:pictures` it is [drawn]: home's file isn't read there. */
        private fun create(context: Context): ShaderSafety =
            if (Singleton.inPicturesProcess) drawn(context)
            else ShaderSafety(PrefsStore(Stores.CRASH.open(context))) {
                pictures(context).turnedOn()
                drawn(context).turnedOn()
            }

        /**
         * The marks of the shaders that `shader.picture` draws, in the `:script` process ([Mark.PAGE]). They are in the
         * database, as only the main process may read home's file. Nothing is kept in memory, so each process has them as they are.
         */
        fun pictures(context: Context) = ShaderSafety(PictureMarks(context, "picture:"))

        /** The marks of the shaders on the cards that the `:pictures` process draws, kept as those of [pictures] are, but apart from them. */
        fun drawn(context: Context) = ShaderSafety(PictureMarks(context, "drawn:"))

        /** What a crash's report names when a shader may have done it: Android's shader classes, or the end of the memory, which any code may meet. */
        private val SHADER_TRACE = Regex("""\bandroid\.graphics\.\w*(Shader|RenderEffect)\b|\bOutOfMemoryError\b""")

        /**
         * What a crash in Kotlin code, with its saved [report], says of the shaders that were marked. Every shader on the
         * widgets pages is marked, so without this one card's fault would turn off all of them. A graphics driver doesn't
         * fail this way: it ends Kolahal in native code, or hangs. Without a report nobody knows, so the marks count.
         */
        internal fun crashed(report: String?): Exit =
            if (report == null || SHADER_TRACE.containsMatchIn(report)) Exit.CRASH else Exit.OTHER

        /** How the last process of Kolahal's that is gone ended: the exit that left a mark. [process]: home's, or another by its name. */
        fun lastExit(context: Context, process: String = context.packageName): Exit {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Exit.UNKNOWN
            return runCatching { exit(context, process) }.getOrDefault(Exit.UNKNOWN)
        }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun exit(context: Context, process: String): Exit {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return Exit.UNKNOWN
            // The one process only: the :script process ends all the time, without home.
            val info = manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
                .filter { it.processName == process }.maxByOrNull { it.timestamp }
                ?: return Exit.UNKNOWN
            return when (info.reason) {
                ApplicationExitInfo.REASON_CRASH -> crashed(CrashReports.crashOf(context, process, info.timestamp))
                ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> Exit.CRASH

                ApplicationExitInfo.REASON_ANR -> Exit.HANG
                // The user, an update, a settings change, low memory or Kolahal itself ended it: no sign of the shader's fault.
                ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED,
                ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
                ApplicationExitInfo.REASON_EXIT_SELF, ApplicationExitInfo.REASON_LOW_MEMORY,
                ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_PERMISSION_CHANGE,
                ApplicationExitInfo.REASON_FREEZER -> Exit.OTHER

                else -> Exit.UNKNOWN
            }
        }
    }

    /** Each is written when [set] returns. */
    private class PictureMarks(context: Context, private val prefix: String) : Store {
        private val store = KvStore(context, Stores.WORKER)
        override fun get(key: String): String? = store.get(prefix + key)
        override fun set(key: String, value: String?, now: Boolean) = store.set(prefix + key, value)
    }

    private class PrefsStore(private val prefs: SharedPreferences) : Store {
        override fun get(key: String): String? = prefs.getString(key, null)
        override fun set(key: String, value: String?, now: Boolean) =
            prefs.edit(commit = now) { if (value == null) remove(key) else putString(key, value) }
    }
}
