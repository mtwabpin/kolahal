// LAST_UPDATED: [2026-12-26 Sat 11:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.productivity.NoteLinks
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * What you share with a plugin from another app's share menu (`@share`, [ScriptMeta.shares]).
 * - The share comes to [com.mtwabpin.kolahal.ui.scripts.ShareToPluginActivity], which any app can
 *   start with any intent: [item] and [picture] read it as untrusted.
 * - Your tap on a plugin there hands it over: the event and the picture go in a folder of their own in
 *   the cache ([handOver]), as WorkManager carries 10 KB at most. The run gets the folder's name,
 *   opens it ([open]) and deletes it ([drop]). One whose run never came goes after a day ([clean]).
 */
internal object PluginShare {
    /** The run's `event.name`. */
    const val EVENT = "share"

    /** The most characters of `event.text`. */
    const val MAX_TEXT = 100_000
    private const val MAX_TITLE = 500

    private const val DIR = "plugin-shares"
    private const val EVENT_FILE = "event.json"
    private const val PICTURE_FILE = "picture"
    private const val KEPT_MS = 24 * 3_600_000L
    private const val RECENT = "share_recent"
    private const val MAX_RECENT = 30
    private val TOKEN = Regex("[0-9a-f-]{36}")

    /** One share, cleaned: its [text], the first web address in it ([url]), its [title], and whether it is a [picture]. */
    data class Item(val text: String?, val url: String?, val title: String?, val picture: Boolean) {
        /**
         * The `event.kind` a plugin that takes [takes] gets this as, or null when it takes nothing of it.
         * Text with a web address is a link for a plugin that takes links, and text for one that takes only text.
         */
        fun kindFor(takes: Set<String>): String? = when {
            picture -> "image"
            url != null && "link" in takes -> "link"
            text != null -> "text"
            else -> null
        }?.takeIf { it in takes }

        /** The run's `event`, without the picture's `file`, which the run adds. */
        fun event(kind: String): Map<String, Any?> = buildMap {
            put("name", EVENT)
            put("kind", kind)
            text?.let { put("text", it) }
            if (kind == "link") put("url", url)
            title?.let { put("title", it) }
        }
    }

    /** The share of [text] and [subject], with a [picture] or without. Null when there is nothing in it. */
    fun item(text: CharSequence?, subject: CharSequence?, picture: Boolean): Item? {
        val words = clean(text, MAX_TEXT)
        val title = clean(subject, MAX_TITLE)?.replace('\n', ' ')
        // A subject alone is the text, as in Add to Notes.
        val body = words ?: title.takeIf { !picture }
        if (body == null && !picture) return null
        val url = body?.let { b -> NoteLinks.find(b).firstNotNullOfOrNull { Net.webUrl(it.url) } }
        return Item(body, url, title.takeIf { words != null || picture }, picture)
    }

    private fun clean(raw: CharSequence?, max: Int): String? =
        StyledText.strip(raw?.toString().orEmpty().replace("\r\n", "\n").replace('\r', '\n').takeWhole(max))
            .trim().ifEmpty { null }

    /** What [intent] shares. Null for any other action, for nothing, and for what can't be read. */
    fun item(context: Context, intent: Intent?): Item? = runCatching {
        if (intent?.action != Intent.ACTION_SEND) return null
        val image = isImage(intent)
        if (image && file(context, intent) == null) return null
        item(
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
            intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TITLE),
            image,
        )
        // Extras of another app's own classes, or of a wrong type.
    }.getOrNull()

    private fun isImage(intent: Intent) = intent.type.orEmpty().startsWith("image/", ignoreCase = true)

    /**
     * The address of the file that [intent] shares, a picture for a plugin or a text file for Notes, or null for one
     * that Kolahal won't open:
     * - only a `content:` address, and never one of Kolahal's own providers;
     * - only one that Android gave this window with the share: it is in the intent's clip, with the flag to
     *   read it. Android checks then that the app that shared may read it itself. Without this check,
     *   an app could name a file that only Kolahal may read, such as one in a folder you picked.
     */
    fun file(context: Context, intent: Intent): Uri? = runCatching {
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return null
        val clip = intent.clipData ?: return null
        val given = intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 &&
                (0 until clip.itemCount).any { clip.getItemAt(it).uri == uri }
        uri.takeIf { given && !isOwn(context, it) }
    }.getOrNull()

    /** Whether [uri] isn't a `content:` address of another app. */
    private fun isOwn(context: Context, uri: Uri): Boolean {
        if (uri.scheme != "content") return true
        // Android reads "10@authority" as the provider of the user 10.
        val authority = uri.authority?.substringAfterLast('@')?.ifEmpty { null } ?: return true
        if (authority == context.packageName || authority.startsWith(context.packageName + ".")) return true
        val owner = context.packageManager.resolveContentProvider(authority, 0)
        return owner?.packageName == context.packageName
    }

    /** Why a share didn't work, in words for the person. */
    class Problem(text: String) : IOException(text)

    /** Copies [input] to [to], up to [max] bytes. [going] is asked before each part; false stops it. */
    fun copy(input: InputStream, to: File, max: Long = RunFiles.MAX_FILE, going: () -> Boolean = { true }) {
        try {
            to.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    if (!going()) throw IOException("Stopped")
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > max) throw Problem("The picture is over ${max / (1024 * 1024)} MB")
                    out.write(buffer, 0, n)
                }
            }
        } catch (e: IOException) {
            throw plain(e)
        }
    }

    /** [e] as a [Problem] when the phone has no room left, else [e] itself. */
    private fun plain(e: IOException): IOException =
        RunFiles.plain(e).let { if (it === e) e else Problem(it.message.orEmpty()) }

    /** The type of the picture in [file], read from the picture itself, or null when it isn't one Android can read. */
    private fun typeOf(file: File): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outMimeType?.takeIf { bounds.outWidth > 0 && bounds.outHeight > 0 }
    }

    /**
     * Puts [item] in a folder of its own for the run of a plugin that gets it as [kind], and returns the
     * folder's name. [write] writes the picture to the file it is given, when there is one. Whatever
     * fails, the folder goes. A [Problem] has words for the notice.
     */
    fun handOver(context: Context, item: Item, kind: String, write: ((File) -> Unit)?): String {
        val token = UUID.randomUUID().toString()
        val dir = File(place(context), token)
        var done = false
        try {
            if (!dir.mkdirs()) throw Problem("Kolahal couldn't save what was shared")
            val type = write?.let {
                val file = File(dir, PICTURE_FILE)
                it(file)
                typeOf(file) ?: throw Problem("Kolahal can't read this picture")
            }
            try {
                File(dir, EVENT_FILE).writeText(Json.stringify(mapOf("event" to item.event(kind), "type" to type)))
            } catch (e: IOException) {
                throw plain(e)
            }
            done = true
            return token
        } finally {
            if (!done) dir.deleteRecursively()
        }
    }

    /** What a run was handed: its [event], and the [picture] of the type [type], if there is one. */
    class Handed(val event: Map<*, *>, val picture: File?, val type: String?)

    /** What [handOver] put under [token], or null when it is gone. */
    fun open(context: Context, token: String): Handed? = runCatching {
        if (!TOKEN.matches(token)) return null
        val dir = File(place(context), token)
        val all = Json.parse(File(dir, EVENT_FILE).readText()) as? Map<*, *> ?: return null
        val type = all["type"] as? String
        Handed(all["event"] as? Map<*, *> ?: return null, File(dir, PICTURE_FILE).takeIf { type != null && it.exists() }, type)
    }.getOrNull()

    /** Deletes what is under [token]. */
    fun drop(context: Context, token: String) {
        if (TOKEN.matches(token)) File(place(context), token).deleteRecursively()
    }

    /** Deletes what no run came for in a day. Called at the start of the app, which a share may have caused: one that came since [now] was read stays. */
    fun clean(context: Context, now: Long = System.currentTimeMillis()) = clean(place(context), now)

    internal fun clean(root: File, now: Long) {
        root.listFiles().orEmpty().filter { abs(now - it.lastModified()) > KEPT_MS }.forEach { it.deleteRecursively() }
    }

    private fun place(context: Context) = File(context.cacheDir, DIR)

    /** The plugins that are on and take [item], the ones you shared with last first, then by name. */
    fun takers(context: Context, item: Item): List<Script> {
        val takers = ScriptRepository.get(context).all().filter { takes(it, item) }
        return ordered(takers, recent(context)) { it.id }
    }

    /** Whether [script] is on and takes [item]. */
    fun takes(script: Script, item: Item): Boolean =
        script.enabled && item.kindFor(ScriptMeta.parse(script.code).shares) != null

    /** [all] with those whose [id] is in [recent] first, in its order. The others keep theirs. */
    internal fun <T> ordered(all: List<T>, recent: List<Long>, id: (T) -> Long): List<T> =
        all.sortedBy { t -> recent.indexOf(id(t)).let { if (it < 0) Int.MAX_VALUE else it } }

    private fun recent(context: Context): List<Long> =
        Stores.SCRIPTS_PAGE.open(context).getString(RECENT, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    /** Notes that you shared something with the plugin [id] now. */
    fun used(context: Context, id: Long) {
        val ids = (listOf(id) + (recent(context) - id)).take(MAX_RECENT)
        Stores.SCRIPTS_PAGE.open(context).edit { putString(RECENT, ids.joinToString(",")) }
    }
}

/**
 * "Kolahal plugin" in the share menus of other apps: one entry for text and links and one for a
 * picture, each an `activity-alias` in the manifest that is off until a plugin that is on takes that
 * kind ([ScriptMeta.shares]).
 */
internal object ShareTargets {
    const val TEXT = "com.mtwabpin.kolahal.script.ShareTextToPlugin"
    const val IMAGE = "com.mtwabpin.kolahal.script.ShareImageToPlugin"

    private val waiting = AtomicBoolean()

    /** Which entries show when the plugins that are on take [kinds]. */
    fun wanted(kinds: Set<String>): Map<String, Boolean> =
        mapOf(TEXT to ("text" in kinds || "link" in kinds), IMAGE to ("image" in kinds))

    /**
     * Switches the entries to what the plugins take now. Called at the start and after each change of a
     * plugin; it works on a thread of its own, in home's process only. Calls that come before it reads
     * the plugins add nothing.
     */
    fun sync(context: Context) {
        if (!Singleton.inMainProcess || waiting.getAndSet(true)) return
        val app = context.applicationContext
        thread(name = "share-targets") {
            // Before the read: a change after it asks again.
            waiting.set(false)
            Quietly.run(app, "Setting the share menu") { syncNow(app) }
        }
    }

    @Synchronized
    fun syncNow(context: Context) {
        val kinds = ScriptRepository.get(context).all().filter { it.enabled }
            .flatMapTo(HashSet()) { ScriptMeta.parse(it.code).shares }
        val pm = context.packageManager
        wanted(kinds).forEach { (name, on) ->
            val entry = ComponentName(context.packageName, name)
            val now = pm.getComponentEnabledSetting(entry) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            if (now != on) pm.setComponentEnabledSetting(
                entry,
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
