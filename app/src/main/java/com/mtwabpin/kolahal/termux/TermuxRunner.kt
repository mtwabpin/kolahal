// LAST_UPDATED: [2026-12-21 Mon 13:45]
// REVIEWED: no
package com.mtwabpin.kolahal.termux

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Sends a line to Termux ([Termux]) and waits for its answer. Any process may run it: home's for `t`,
 * `:script` for a plugin's `termux.run`. It blocks, so call it off the main thread.
 *
 * The answer comes back by a pending intent to a receiver this call registers for itself, under an
 * action of its own, and drops when the answer is in or the wait is over. The receiver isn't exported:
 * Termux sends the pending intent, which goes out as Kolahal's own broadcast. The action is random,
 * so a call never gets the pending intent of an earlier one that is still waiting, even from a process
 * that started again, and the pending intent is canceled once the call is over.
 */
object TermuxRunner {
    /** Whether Termux is installed. */
    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(Termux.PACKAGE, 0) }.isSuccess

    /** Whether the Termux installed defines [Termux.PERMISSION]: a build that does takes commands from other apps. */
    fun takesCommands(context: Context): Boolean =
        runCatching { context.packageManager.getPermissionInfo(Termux.PERMISSION, 0) }.isSuccess

    /** Whether Kolahal may send Termux commands. */
    fun permitted(context: Context): Boolean =
        context.checkSelfPermission(Termux.PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** What stops a run before anything is sent: Termux missing, a build without commands, or no permission. Null when nothing does. */
    fun missing(context: Context): Termux.Outcome? = when {
        !installed(context) -> Termux.Outcome.NotInstalled
        !takesCommands(context) -> Termux.Outcome.NoCommands
        !permitted(context) -> Termux.Outcome.NoPermission
        else -> null
    }

    /**
     * Runs [request] and waits up to [waitMs] for Termux's answer. A request that opens a session
     * ([Termux.Request.background] false) waits only [Termux.OPEN_WAIT_MS], for a refusal: then
     * Termux has taken it, and this opens Termux ([Termux.Outcome.Opened]).
     */
    fun run(context: Context, request: Termux.Request, waitMs: Long = Termux.WAIT_MS): Termux.Outcome {
        missing(context)?.let { return it }
        val app = context.applicationContext
        val action = "${app.packageName}.TERMUX_RESULT.${java.util.UUID.randomUUID()}"
        val answer = AtomicReference<Bundle?>()
        val done = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // No bundle reads as "Termux sent no result" ([Termux.outcome]).
                answer.set(intent.getBundleExtra(Termux.RESULT))
                done.countDown()
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(action), null, handler, ContextCompat.RECEIVER_NOT_EXPORTED)
        var result: PendingIntent? = null
        try {
            // Mutable, so that Termux can add its result; explicit, as Android 14 asks of a mutable one.
            val flags = PendingIntent.FLAG_ONE_SHOT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            result = PendingIntent.getBroadcast(app, 0, Intent(action).setPackage(app.packageName), flags)
            val intent = Intent(Termux.ACTION).setClassName(Termux.PACKAGE, Termux.SERVICE)
            for ((key, value) in Termux.extras(request)) when (value) {
                is String -> intent.putExtra(key, value)
                is Boolean -> intent.putExtra(key, value)
                is Array<*> -> intent.putExtra(key, value.map { it.toString() }.toTypedArray())
            }
            intent.putExtra(Termux.EXTRA_PENDING_INTENT, result)
            // Termux's service goes to the foreground at once, so it may be started this way from the background too.
            val started = try {
                app.startForegroundService(intent)
            } catch (_: SecurityException) {
                return Termux.Outcome.NoPermission
            } catch (e: IllegalStateException) {
                return Termux.Outcome.NotStarted(e.message ?: e.javaClass.simpleName)
            }
            if (started == null) return Termux.Outcome.NotInstalled
            if (!request.background) {
                if (done.await(Termux.OPEN_WAIT_MS, TimeUnit.MILLISECONDS)) {
                    val outcome = Termux.outcome(map(answer.get()))
                    if (outcome !is Termux.Outcome.Done) return outcome
                }
                openTermux(app)
                return Termux.Outcome.Opened
            }
            if (!done.await(waitMs, TimeUnit.MILLISECONDS)) return Termux.Outcome.NoAnswer(waitMs)
            return Termux.outcome(map(answer.get()))
        } finally {
            runCatching { app.unregisterReceiver(receiver) }
            // A command that never ends would leave it with the system until Termux sends it.
            result?.cancel()
        }
    }

    /** Brings Termux to the front, on the session the run opened. Termux can't always do it itself from the background. */
    private fun openTermux(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(Termux.PACKAGE) ?: return
        runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** A result bundle's values by key, for [Termux.outcome]. */
    private fun map(bundle: Bundle?): Map<String, Any?>? = bundle?.let { b ->
        b.keySet().associateWith {
            @Suppress("DEPRECATION")
            b.get(it)
        }
    }

    /** The receivers' thread: the waiting thread blocks, and the main thread may be the one waiting in a test. */
    private val handler: Handler by lazy {
        Handler(HandlerThread("termux-results").apply { start() }.looper)
    }
}
