// LAST_UPDATED: [2026-11-21 Sat 16:22]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta

/**
 * A script's status line (`status(text, opts)`). It holds:
 * - the text,
 * - how far along the script is, if it gives that ([progress], 0 to 1),
 * - how often it asks to run again while it shows at the top of home ([refresh], seconds),
 * - its bar's color, by role ([color]; null: the theme's accent).
 * It shows at the top of home only after you pin the script.
 */
data class StatusLine(
    val name: String,
    val text: String,
    val progress: Float? = null,
    val refresh: Int? = null,
    val color: StyledText.ColorRole? = null
)

/**
 * Scripts' status lines, stored by script name. The text is stored as it always was
 * ([Stores.STATUS], which backups and older versions read). What `opts` adds is stored
 * next to it ([Stores.STATUS_EXTRAS]).
 */
object StatusLines {

    /** The fastest a status line can run again, and the slowest refresh worth asking for. */
    const val MIN_REFRESH = 10
    const val MAX_REFRESH = 3600

    /** What `opts` adds, as stored. Null when there is none of it. */
    fun encodeExtras(progress: Float?, refresh: Int?, color: StyledText.ColorRole? = null): String? =
        if (progress == null && refresh == null && color == null) null
        else Json.stringify(buildMap {
            progress?.let { put("progress", it.toDouble()) }
            refresh?.let { put("refresh", it) }
            color?.let { put("color", it.role) }
        })

    /** What `opts` added, read back. */
    data class Extras(
        val progress: Float? = null,
        val refresh: Int? = null,
        val color: StyledText.ColorRole? = null
    )

    /**
     * Reads [raw] back. A value that isn't a valid progress, refresh or color role is left out,
     * so it isn't shown wrong.
     */
    fun decodeExtras(raw: String?): Extras {
        val map =
            raw?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() } ?: return Extras()
        return Extras(
            progress = (map["progress"] as? Number)?.toFloat()?.takeIf { it.isFinite() }
                ?.coerceIn(0f, 1f),
            refresh = (map["refresh"] as? Number)?.toInt()?.takeIf { it > 0 }
                ?.coerceIn(MIN_REFRESH, MAX_REFRESH),
            color = (map["color"] as? String)?.let(StyledText.ColorRole::named),
        )
    }

    /** Every stored line with what it adds, by name. */
    fun all(context: Context): List<StatusLine> {
        val extras = KvStore(context, Stores.STATUS_EXTRAS).all()
        return KvStore(context, Stores.STATUS).all().map { (name, text) ->
            val (progress, refresh, color) = decodeExtras(extras[name])
            StatusLine(name, text, progress, refresh, color)
        }.sortedBy { it.name }
    }

    /** Whether [name]'s line is stored as [text], with [extras] ([encodeExtras]) beside it. Setting the same again changes nothing. */
    fun isSet(context: Context, name: String, text: String?, extras: String?): Boolean =
        KvStore(context, Stores.STATUS).get(name) == text && KvStore(
            context,
            Stores.STATUS_EXTRAS
        ).get(name) == extras

    /**
     * Stores [name]'s line as [text], with [extras] ([encodeExtras]) beside it, and tells home to draw
     * it. A null [text] removes the line. A run's `status(text, opts)` ends here
     * ([com.mtwabpin.kolahal.script.HostApi.status]).
     */
    fun set(context: Context, name: String, text: String?, extras: String?) {
        KvStore(context, Stores.STATUS).set(name, text)
        KvStore(context, Stores.STATUS_EXTRAS).set(name, extras)
        LogRepository.get(context).onStatusChanged()
    }

    /**
     * Removes a script's line and what it adds. Called when the script is deleted, switched off or
     * on, or changed from outside. It is [set] with no text, so it tells home the lines changed:
     * home reads them again only then (LogRepository.statusVersion).
     */
    fun clear(context: Context, name: String) = set(context, name, null, null)

    /** Saved after [pinShownOnce] has run on this phone. */
    private const val PINS_CARRIED = "pins_carried"

    /**
     * Runs once, on the first start of a version where you pin scripts (0.4.14).
     * - Scripts whose line the header showed before are pinned, so no line disappears without notice.
     * - A script whose line was switched off there stays unpinned.
     * - The dev builds' `pin()` items are removed too.
     */
    fun pinShownOnce(context: Context) {
        val prefs = Stores.LAUNCHER.open(context)
        if (prefs.getBoolean(PINS_CARRIED, false)) return
        val scripts = ScriptRepository.get(context)
        val lines = KvStore(context, Stores.STATUS).all().keys
        for (s in scripts.all()) {
            if (s.name in lines && ScriptAccess.HEADER !in s.access && ScriptMeta.setsStatus(s.code)) scripts.setAccess(
                s.id,
                ScriptAccess.HEADER,
                true
            )
        }
        KvStore(context, Stores.OLD_PINS).let { old ->
            old.all().keys.forEach {
                old.set(
                    it,
                    null
                )
            }
        }
        prefs.edit { putBoolean(PINS_CARRIED, true) }
        LogRepository.get(context).onStatusChanged()
    }
}
