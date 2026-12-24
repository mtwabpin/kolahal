// LAST_UPDATED: [2026-12-25 Fri 00:29]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.shortTime
import com.mtwabpin.kolahal.script.RunMarks
import com.mtwabpin.kolahal.script.RunWatchdog
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash reports that stay on the phone until the user shares them. There is no crash reporting service.
 * - An uncaught exception in either process is written to `filesDir/crash` before the process ends.
 * - On Android 11+, the exit reasons that Android recorded add what that handler can't see: freezes
 *   (not responding) and crashes in native code, such as the script engines. On Android 12+, a native
 *   crash's report also has its abort message and the crashing thread's stack ([CrashText.tombstone]).
 * - A report of the `:script` process names the plugins that ran in it then ([RunMarks]).
 * - Each new report gets one log line. A tap shares it. `crashes` lists all reports.
 */
object CrashReports {
    /** The share sheet with a crash report: email, a chat, or any app that accepts text. */
    fun shareIntent(report: String): android.content.Intent =
        android.content.Intent.createChooser(
            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_SUBJECT, "Kolahal crash report")
                .putExtra(android.content.Intent.EXTRA_TEXT, report),
            "Share the crash report",
        )

    private const val DIR = "crash"
    private const val KEEP = 10
    private const val MAX_BODY = 64 * 1024
    private const val MAX_TOMBSTONE = 2 * 1024 * 1024

    enum class Kind(val key: String, val label: String) {
        CRASH("crash", "crash"),
        FREEZE("freeze", "not responding"),
        NATIVE("native", "native crash"),
        START("start", "start-up failure"),
    }

    class Report(val id: String, val kind: Kind, private val file: File) {
        /** The file name without .txt. [announce] remembers this key. */
        val key: String get() = file.name.removeSuffix(".txt")
        val time: Long get() = file.lastModified()
        fun delete() = file.delete()
        fun text(): String = runCatching { file.readText() }.getOrDefault("")

        /** The error's first line with the short exception name, for the log. */
        val summary: String get() = CrashText.shortName(CrashText.summary(text()))
        val inScriptProcess: Boolean
            get() = text().lineSequence().take(8)
                .any { it.startsWith("What:") && it.substringBefore(',').contains(":script") }

        /** The line that names the plugins that ran, or null: "Plugins running: hn, weather". */
        val running: String? get() = CrashText.running(text())
    }

    /** Call this first in [LauncherApp.onCreate], in every process. */
    fun install(context: Context) {
        if (Singleton.inWebProcess) return endQuietly()
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            // First, as it is the shorter: whether home stopped as it started ([PlainStart]).
            PlainStart.crashed(app, thread)
            runCatching {
                val drawn = PlainStart.drawnOn(thread)?.let { ", drawing $it" }.orEmpty()
                save(
                    app,
                    Kind.CRASH,
                    processName(),
                    "thread ${thread.name}$drawn",
                    e.stackTraceToString(),
                    System.currentTimeMillis(),
                    if (Singleton.inScriptProcess) RunWatchdog.runningNow() else emptyList(),
                )
            }
            // Android's own handler shows the "stopped" dialog and ends the process.
            if (previous != null) previous.uncaughtException(
                thread,
                e
            ) else android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    /**
     * The `:web` process ends without a report and without Android's "stopped" dialog: the code of a plugin's page can
     * bring it down at will, and the page's card says that it stopped.
     */
    private fun endQuietly() = Thread.setDefaultUncaughtExceptionHandler { _, e ->
        runCatching { android.util.Log.e("Kolahal", "a web card's process ended", e) }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun processName(): String =
        runCatching { android.app.Application.getProcessName() }.getOrNull() ?: "?"

    private fun dir(context: Context) = File(context.filesDir, DIR)

    private fun save(
        context: Context,
        kind: Kind,
        process: String,
        where: String,
        body: String,
        time: Long,
        running: List<String> = emptyList(),
    ) {
        val dir = dir(context).apply { mkdirs() }
        val id = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(time))
        var file = File(dir, "$id-${kind.key}.txt")
        var n = 2
        while (file.exists()) file = File(dir, "$id-${n++}-${kind.key}.txt")
        file.writeText(
            CrashText.format(
                app = "Kolahal ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})",
                device = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}",
                time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(time)),
                what = "${kind.label} in $process, $where",
                body = body.take(MAX_BODY),
                running = RunWatchdog.named(running),
            ),
        )
        file.setLastModified(time)
        // Keep only the newest few reports.
        list(context).drop(KEEP).forEach { it.delete() }
    }

    /** Returns the reports, newest first. */
    fun list(context: Context): List<Report> =
        dir(context).listFiles { f -> f.name.endsWith(".txt") }.orEmpty()
            .mapNotNull { f ->
                val stem = f.name.removeSuffix(".txt")
                val kind = Kind.entries.firstOrNull { stem.endsWith("-" + it.key) }
                    ?: return@mapNotNull null
                Report(stem.removeSuffix("-" + kind.key), kind, f)
            }
            .sortedByDescending { it.time }

    /** Android may show its "stopped" dialog between a crash and the end of the process, for as long as it is left there: a few minutes at most. */
    private const val DIALOG_MS = 10 * 60_000L

    /** The text of the report of [process]'s crash, which Android says ended at [at] (milliseconds). Null when none was saved, or it is deleted. */
    fun crashOf(context: Context, process: String, at: Long): String? =
        list(context).filter { it.kind == Kind.CRASH && it.time in at - DIALOG_MS..at + 5_000 }
            .firstNotNullOfOrNull { r -> r.text().takeIf { CrashText.crashedIn(it, process) } }

    /** Deletes every report and returns how many there were. */
    fun clear(context: Context): Int {
        val files = dir(context).listFiles().orEmpty()
        files.forEach { it.delete() }
        return files.size
    }

    /**
     * Saves what Android recorded about earlier exits (Android 11+). Then logs one line for each report
     * that wasn't announced yet. It runs in the main process, off the main thread, on start and on
     * each return to home. So a crash in the script process shows up without a restart. Plugins whose run that process
     * took with it, whatever ended it, say so in their last run ([RunMarks]).
     */
    @Synchronized
    fun announce(context: Context) {
        val prefs = Stores.CRASH.open(context)
        val marks = RunMarks.of(context)
        val left = runCatching { marks.left() }.getOrDefault(emptyList())
        if (Build.VERSION.SDK_INT >= 30) runCatching { collectExits(context, prefs, left) }
        runCatching {
            RunMarks.record(context, left)
            marks.forget(left, System.currentTimeMillis())
        }
        val reports = list(context)
        val announced = prefs.getStringSet("announced", null).orEmpty()
        val fresh = reports.filter { it.key !in announced }.sortedBy { it.time }
        if (fresh.isEmpty()) return
        // Save the list before logging, so a second caller can't announce the same report again.
        prefs.edit(commit = true) { putStringSet("announced", reports.map { it.key }.toSet()) }
        val logs = LogRepository.get(context)
        for (r in fresh) {
            val stopped =
                if (r.kind == Kind.FREEZE) "stopped responding" else "stopped unexpectedly"
            val detail = r.summary.take(160) + (if (r.inScriptProcess) " (plugin process)" else "") +
                r.running?.let { "\n$it" }.orEmpty()
            logs.add(
                LogKind.ERROR,
                "Kolahal $stopped\n${whenText(context, r.time).replaceFirstChar(Char::uppercase)}\n$detail\nTap to share the report",
                ctx = LogContext.of(LogContext.RUN to "crashes share ${r.id}"),
            )
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun collectExits(context: Context, prefs: android.content.SharedPreferences, left: List<RunMarks.Left>) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 16)
        val newest = exits.maxOfOrNull { it.timestamp } ?: 0L
        // The first time, only remember where Android's record ends. Older exits happened before this feature.
        if (!prefs.contains("exits_seen")) {
            prefs.edit(commit = true) { putLong("exits_seen", newest) }
            return
        }
        val seen = prefs.getLong("exits_seen", 0L)
        for (info in exits.filter { it.timestamp > seen }) {
            // The processes of plugins' web cards, which a page can bring down: its card says that it stopped ([endQuietly]).
            if (info.processName.orEmpty().let { it.endsWith(":web") || ":sandboxed_process" in it }) continue
            val kind = when (info.reason) {
                ApplicationExitInfo.REASON_ANR -> Kind.FREEZE
                ApplicationExitInfo.REASON_CRASH_NATIVE -> Kind.NATIVE
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> Kind.START
                // The handler already saved Java crashes, with the whole stack. The other reasons
                // (memory pressure, updates, force stop) aren't bugs.
                else -> continue
            }
            val trace = if (kind == Kind.FREEZE) {
                runCatching {
                    info.traceInputStream?.bufferedReader()
                        ?.use { r -> CrashText.mainThread(r.lineSequence().take(20_000)) }
                }.getOrNull()
            } else null
            // On Android 12+, a native crash's trace is its tombstone. CrashText.tombstone reads only
            // the abort message, the signal and the crashing thread's stack from it.
            val tombstone = if (kind == Kind.NATIVE && Build.VERSION.SDK_INT >= 31) {
                runCatching {
                    info.traceInputStream?.use {
                        CrashText.tombstone(it.readAtMost(MAX_TOMBSTONE), info.status)
                    }
                }.getOrNull()
            } else null
            // For a native crash, Android's status is the signal number (11 is a bad memory access).
            val signal =
                if (kind == Kind.NATIVE && info.status > 0) CrashText.signal(info.status) else null
            val body = listOfNotNull(
                tombstone ?: signal,
                info.description?.takeIf { it.isNotBlank() },
                trace
            ).joinToString("\n\n").ifEmpty { "(Android gave no details)" }
            runCatching {
                save(
                    context,
                    kind,
                    info.processName,
                    "pid ${info.pid}",
                    body,
                    info.timestamp,
                    RunMarks.names(context, left.filter { it.pid == info.pid }),
                )
            }
        }
        if (newest > seen) prefs.edit(commit = true) { putLong("exits_seen", newest) }
    }

    /** Reads at most [max] bytes. A tombstone can be large, and the parts read from it come first. */
    private fun InputStream.readAtMost(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Returns "at 19:55" for today, else "on 20 Oct at 19:55". The time follows `clock.24h`, like the log. */
    fun whenText(context: Context, time: Long): String {
        val clock = Config.get(context).shortTime(time)
        val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        return if (day.format(Date(time)) == day.format(Date())) "at $clock"
        else "on " + SimpleDateFormat(
            "d MMM",
            Locale.getDefault()
        ).format(Date(time)) + " at $clock"
    }
}

/** The text part of [CrashReports]. It uses no Android APIs, so it can be unit-tested. */
internal object CrashText {
    /** [running]: the names of the plugins that ran, "" for none. */
    fun format(app: String, device: String, time: String, what: String, body: String, running: String = ""): String =
        "Kolahal crash report\n$app\n$device\nWhen: $time\nWhat: $what\n${if (running.isEmpty()) "" else "$RUNNING$running\n"}\n$body\n"

    private const val RUNNING = "Plugins running: "

    /** The line of [report] that names the plugins that ran, or null. */
    fun running(report: String): String? =
        report.substringBefore("\n\n").lineSequence().firstOrNull { it.startsWith(RUNNING) }

    /** Whether [report] is of a crash of the process [name], and not of another one of Kolahal's. */
    fun crashedIn(report: String, name: String): Boolean =
        report.lineSequence().take(8).any { it.startsWith("What: ${CrashReports.Kind.CRASH.label} in $name,") }

    /** Returns the error's first line: the exception and its message, or the first line Android gave. */
    fun summary(report: String): String =
        report.substringAfter("\n\n", "").lineSequence().map { it.trim() }
            .firstOrNull { it.isNotEmpty() } ?: "(no details)"

    /** Shortens the class name: `java.lang.IllegalStateException: boom` → `IllegalStateException: boom`, `Outer$Inner` → `Inner`. */
    fun shortName(line: String): String {
        val name = line.substringBefore(':')
        if (name.isEmpty() || name.any { it.isWhitespace() }) return line
        return name.substringAfterLast('.').substringAfterLast('$') + line.substring(name.length)
    }

    fun signal(n: Int): String {
        val name =
            mapOf(4 to "SIGILL", 6 to "SIGABRT", 7 to "SIGBUS", 8 to "SIGFPE", 11 to "SIGSEGV")[n]
        return if (name != null) "Signal $n ($name)" else "Signal $n"
    }

    private const val MAX_FRAMES = 24

    /**
     * Returns what a native crash's tombstone (Android 12+) tells about the crash: the abort message
     * first, so that it is the report's summary, then the signal and the crashing thread's stack.
     * The bytes are a `Tombstone` protobuf, as in AOSP's `system/core/debuggerd/proto/tombstone.proto`.
     * [status] is Android's signal number, used when the tombstone has none. Returns null when the
     * bytes hold none of these, and never throws: bytes that end early give what came before.
     *
     * Nothing else is read. Registers, memory dumps, memory maps, open files, log buffers (they can
     * hold other apps' or the user's text), the command line, other threads and the build
     * fingerprint stay out of the report.
     */
    fun tombstone(bytes: ByteArray, status: Int = 0): String? =
        runCatching { readTombstone(bytes, status) }.getOrNull()

    private fun readTombstone(bytes: ByteArray, status: Int): String? {
        var tid = 0L
        var abort = ""
        var signalLine: String? = null
        val causes = ArrayList<String>()
        val threads = HashMap<Long, ProtoWire.Field>()
        // Bytes that end early or make no sense stop the reading. What came before is kept.
        runCatching {
            ProtoWire.forEach(bytes, 0, bytes.size) { f ->
                when {
                    f.number == 6 && f.wire == ProtoWire.VARINT -> tid = f.value // Tombstone.tid
                    f.wire != ProtoWire.LEN -> {}
                    f.number == 10 -> signalLine = runCatching { signalText(f) }.getOrNull() // signal_info
                    f.number == 14 -> abort = f.text(2000).trim() // Tombstone.abort_message
                    f.number == 15 && causes.size < MAX_CAUSES -> // causes
                        runCatching { causeText(f) }.getOrNull()?.let { causes += "Cause: $it" }
                    f.number == 16 -> runCatching { threadEntry(f) }.getOrNull() // threads
                        ?.let { (key, thread) -> threads[key] = thread }
                }
            }
        }
        val thread = threads[tid]?.let { runCatching { threadText(it, tid) }.getOrNull() }
        if (abort.isEmpty() && signalLine == null && causes.isEmpty() && thread == null) return null
        val crash = listOfNotNull(signalLine ?: if (status > 0) signal(status) else null) + causes +
                listOfNotNull(thread)
        return listOfNotNull(abort.ifEmpty { null }, crash.joinToString("\n").ifEmpty { null })
            .joinToString("\n\n")
    }

    private const val MAX_CAUSES = 3

    /**
     * `Signal`: number 1, name 2, code 3, code_name 4, has_fault_address 8, fault_address 9. Returns
     * "Signal 6 (SIGABRT), code -1 (SI_QUEUE)", or "Signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0"
     * for a signal that has an address.
     */
    private fun signalText(f: ProtoWire.Field): String? {
        var number = 0
        var name = ""
        var code = 0
        var codeName = ""
        var hasAddress = false
        var address = 0L
        f.forEach { s ->
            when {
                s.number == 1 && s.wire == ProtoWire.VARINT -> number = s.value.toInt()
                s.number == 2 && s.wire == ProtoWire.LEN -> name = s.text(40).trim()
                s.number == 3 && s.wire == ProtoWire.VARINT -> code = s.value.toInt()
                s.number == 4 && s.wire == ProtoWire.LEN -> codeName = s.text(40).trim()
                s.number == 8 && s.wire == ProtoWire.VARINT -> hasAddress = s.value != 0L
                s.number == 9 && s.wire == ProtoWire.VARINT -> address = s.value
            }
        }
        if (number == 0 && name.isEmpty()) return null
        val head = if (name.isNotEmpty()) "Signal $number ($name)" else signal(number)
        return "$head, code $code" + (if (codeName.isNotEmpty()) " ($codeName)" else "") +
                if (hasAddress) ", fault addr 0x" + java.lang.Long.toHexString(address) else ""
    }

    /** `Cause`: human_readable 1, such as "null pointer dereference". */
    private fun causeText(f: ProtoWire.Field): String? {
        var text = ""
        f.forEach { c -> if (c.number == 1 && c.wire == ProtoWire.LEN) text = c.text(200).trim() }
        return text.lineSequence().firstOrNull()?.trim()?.ifEmpty { null }
    }

    /** One entry of `Tombstone.threads`, a map: the key (a tid) is field 1, the `Thread` field 2. */
    private fun threadEntry(f: ProtoWire.Field): Pair<Long, ProtoWire.Field>? {
        var key = 0L
        var value: ProtoWire.Field? = null
        f.forEach { e ->
            if (e.number == 1 && e.wire == ProtoWire.VARINT) key = e.value
            if (e.number == 2 && e.wire == ProtoWire.LEN) value = e
        }
        return value?.let { key to it }
    }

    /** `Thread`: name 2, current_backtrace 4. The thread's line, then its top frames. */
    private fun threadText(f: ProtoWire.Field, tid: Long): String {
        var name = ""
        val frames = ArrayList<String>()
        var count = 0
        f.forEach { t ->
            when {
                t.number == 2 && t.wire == ProtoWire.LEN -> name = t.text(80).trim()
                t.number == 4 && t.wire == ProtoWire.LEN -> {
                    if (count < MAX_FRAMES) frames += "  #" + count.toString().padStart(2, '0') + " " +
                            (runCatching { frameText(t) }.getOrNull() ?: "?")
                    count++
                }
            }
        }
        val head = if (name.isNotEmpty()) "Thread: $name (tid $tid)" else "Thread: tid $tid"
        val more = if (count > MAX_FRAMES) listOf("  (${count - MAX_FRAMES} more frames)") else emptyList()
        return (listOf(head) + frames + more).joinToString("\n")
    }

    /**
     * `BacktraceFrame`: rel_pc 1, function_name 4, function_offset 5, file_name 6. Returns
     * "libquickjs.so (Java_com_dokar_quickjs_QuickJs_initGlobals+184)", or "base.apk (pc 0x2f1c0)"
     * without a function name. The file's name only: its folder holds random names.
     */
    private fun frameText(f: ProtoWire.Field): String {
        var pc = 0L
        var function = ""
        var offset = 0L
        var file = ""
        f.forEach { b ->
            when {
                b.number == 1 && b.wire == ProtoWire.VARINT -> pc = b.value
                b.number == 4 && b.wire == ProtoWire.LEN -> function = b.text(300).trim()
                b.number == 5 && b.wire == ProtoWire.VARINT -> offset = b.value
                b.number == 6 && b.wire == ProtoWire.LEN -> file = b.text(1000)
            }
        }
        val lib = file.substringAfterLast('/').trim().ifEmpty { "?" }
        val where = when {
            function.isEmpty() -> "pc 0x" + java.lang.Long.toHexString(pc)
            offset != 0L -> "$function+$offset"
            else -> function
        }
        return "$lib ($where)"
    }

    /** Returns only the main thread from a "not responding" thread dump, because the freeze is there. */
    fun mainThread(lines: Sequence<String>): String? {
        val out = mutableListOf<String>()
        for (line in lines) {
            if (out.isEmpty()) {
                if (line.startsWith("\"main\"")) out += line
            } else {
                if (line.isBlank()) break
                out += line
                if (out.size >= 80) break
            }
        }
        return out.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}

/**
 * A small reader of the protobuf wire format, enough for [CrashText.tombstone]: varint, 64-bit,
 * length-delimited and 32-bit fields. Callers skip the fields they don't know. Groups, long out of
 * use, stop the reading like bytes that aren't protobuf.
 */
internal object ProtoWire {
    const val VARINT = 0
    const val I64 = 1
    const val LEN = 2
    const val I32 = 5

    /** One field: [value] holds a number, or a length-delimited field's bytes are [from] until [to]. */
    class Field(val number: Int, val wire: Int, val value: Long, val bytes: ByteArray, val from: Int, val to: Int) {
        /** The bytes as UTF-8 text, at most [max] characters. */
        fun text(max: Int): String =
            String(bytes, from, minOf(to - from, max * 4), Charsets.UTF_8).take(max)

        /** The fields of the message in this field's bytes. */
        fun forEach(f: (Field) -> Unit) = ProtoWire.forEach(bytes, from, to, f)
    }

    /** Calls [f] for each field from [from] until [to]. Throws where the bytes end early or aren't protobuf. */
    fun forEach(bytes: ByteArray, from: Int, to: Int, f: (Field) -> Unit) {
        var pos = from
        fun varint(): Long {
            var v = 0L
            var shift = 0
            while (true) {
                require(pos < to && shift < 64) { "bad varint" }
                val b = bytes[pos++].toInt()
                v = v or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return v
                shift += 7
            }
        }

        fun fixed(n: Int): Long {
            require(to - pos >= n) { "ends early" }
            var v = 0L
            for (i in 0 until n) v = v or ((bytes[pos + i].toLong() and 0xff) shl (8 * i))
            pos += n
            return v
        }
        while (pos < to) {
            val key = varint()
            val number = key ushr 3
            require(number in 1L..0x1fffffffL) { "bad field number" }
            when (val wire = (key and 7).toInt()) {
                VARINT -> f(Field(number.toInt(), wire, varint(), bytes, 0, 0))
                I64 -> f(Field(number.toInt(), wire, fixed(8), bytes, 0, 0))
                I32 -> f(Field(number.toInt(), wire, fixed(4), bytes, 0, 0))
                LEN -> {
                    val n = varint()
                    require(n in 0L..(to - pos).toLong()) { "ends early" }
                    val start = pos
                    pos += n.toInt()
                    f(Field(number.toInt(), wire, n, bytes, start, pos))
                }

                else -> throw IllegalArgumentException("wire type $wire")
            }
        }
    }
}
