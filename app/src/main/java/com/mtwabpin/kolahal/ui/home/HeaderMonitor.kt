// LAST_UPDATED: [2026-11-30 Mon 16:35]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.mtwabpin.kolahal.terminal.HeaderPart
import com.mtwabpin.kolahal.terminal.MemoryFigure
import com.mtwabpin.kolahal.terminal.MonitorFigures
import com.mtwabpin.kolahal.terminal.SpeedFigure
import com.mtwabpin.kolahal.terminal.StorageFigure
import com.mtwabpin.kolahal.terminal.TempFigure
import com.mtwabpin.kolahal.usage.StorageUsage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The figures of the header's monitor parts ([HeaderPart.Kind.monitor]), read only while a header
 * that shows one is on screen ([Hold]) and the screen is on:
 * - the memory in use (ActivityManager.MemoryInfo) and the network's speed (TrafficStats' byte
 *   counts, a second apart), each second;
 * - the free storage, as the `storage` command counts it, each minute;
 * - the battery's temperature, from the battery's broadcast, and Android's thermal status (Android
 *   10 and later) as it changes.
 * Each figure is a state of its own, so a part that draws one redraws alone. The reads that can
 * wait on the system run off the main thread; the states are set on it.
 */
internal object HeaderMonitor {
    var memory by mutableStateOf<MemoryFigure?>(null)
        private set
    var storage by mutableStateOf<StorageFigure?>(null)
        private set
    var speed by mutableStateOf<SpeedFigure?>(null)
        private set
    var temp by mutableStateOf<TempFigure?>(null)
        private set

    /** The figures of [kinds] alone: reading them in a composition reads only their states. */
    fun figures(kinds: Set<HeaderPart.Kind>) = MonitorFigures(
        memory = if (HeaderPart.Kind.MEMORY in kinds) memory else null,
        storage = if (HeaderPart.Kind.STORAGE in kinds) storage else null,
        speed = if (HeaderPart.Kind.SPEED in kinds) speed else null,
        temp = if (HeaderPart.Kind.TEMPERATURE in kinds) temp else null,
    )

    /** The figure of [kind] alone. */
    fun figures(kind: HeaderPart.Kind) = figures(setOf(kind))

    private const val EVERY_MS = 1_000L
    private const val STORAGE_EVERY_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // The rest is used on the main thread only.
    private class Holder(val kinds: Set<HeaderPart.Kind>)

    private val holders = mutableListOf<Holder>()
    private var running = emptySet<HeaderPart.Kind>()
    private var ticker: Job? = null
    private var screenOn = true
    private var screen: BroadcastReceiver? = null
    private var battery: BroadcastReceiver? = null
    private var thermal: Any? = null
    private var thermalNow: Int? = null

    /**
     * Reads [kinds]' figures while the screen that calls this is started (home, or the preview in
     * Settings). With none of them, it reads nothing.
     */
    @Composable
    fun Hold(kinds: Set<HeaderPart.Kind>) {
        if (kinds.isEmpty()) return
        val context = LocalContext.current.applicationContext
        LifecycleStartEffect(kinds, context) {
            val holder = Holder(kinds)
            holders += holder
            update(context)
            onStopOrDispose {
                holders -= holder
                update(context)
            }
        }
    }

    /** Starts and stops the readers for what the holders want now. */
    private fun update(context: Context) {
        if (holders.isEmpty()) unwatchScreen(context) else watchScreen(context)
        val want = if (screenOn) holders.flatMapTo(mutableSetOf()) { it.kinds } else emptySet()
        if (want == running) return
        val reads = want - HeaderPart.Kind.TEMPERATURE
        if (reads != running - HeaderPart.Kind.TEMPERATURE) {
            ticker?.cancel()
            ticker = if (reads.isEmpty()) null else scope.launch { tick(context, reads) }
        }
        if (HeaderPart.Kind.TEMPERATURE in want) watchTemperature(context) else unwatchTemperature(context)
        running = want
    }

    /** Reads memory and speed each second, and storage each minute, until cancelled. */
    private suspend fun tick(context: Context, kinds: Set<HeaderPart.Kind>) {
        val activities = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        val fast = HeaderPart.Kind.MEMORY in kinds || HeaderPart.Kind.SPEED in kinds
        var counted: Triple<Long, Long, Long>? = null
        var storageAt = 0L
        while (true) {
            val started = SystemClock.elapsedRealtime()
            if (HeaderPart.Kind.MEMORY in kinds) memory = withContext(Dispatchers.Default) {
                activities?.let {
                    runCatching { it.getMemoryInfo(info); MemoryFigure(info.totalMem, info.availMem, info.lowMemory) }.getOrNull()
                }
            }
            if (HeaderPart.Kind.SPEED in kinds) {
                val (rx, tx) = withContext(Dispatchers.Default) { TrafficStats.getTotalRxBytes() to TrafficStats.getTotalTxBytes() }
                val at = SystemClock.elapsedRealtime()
                // Android has no counts (TrafficStats.UNSUPPORTED): no figure.
                if (rx < 0 || tx < 0) speed = null
                else {
                    counted?.let { (lastRx, lastTx, lastAt) ->
                        val ms = (at - lastAt).coerceAtLeast(1)
                        // A count that went down was reset: nothing moved that Android counted.
                        speed = SpeedFigure((rx - lastRx).coerceAtLeast(0) * 1_000 / ms, (tx - lastTx).coerceAtLeast(0) * 1_000 / ms)
                    }
                    counted = Triple(rx, tx, at)
                }
            }
            if (HeaderPart.Kind.STORAGE in kinds && (storageAt == 0L || started - storageAt >= STORAGE_EVERY_MS)) {
                storageAt = started
                storage = withContext(Dispatchers.IO) { readStorage(context) }
            }
            val every = if (fast) EVERY_MS else STORAGE_EVERY_MS
            delay((every - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(EVERY_MS / 4))
        }
    }

    /** The free storage, as the `storage` command and Android's storage page count it; else the data partition's, from StatFs. */
    private fun readStorage(context: Context): StorageFigure? =
        StorageUsage(context).space()?.let { StorageFigure(it.free, it.total) }
            ?: runCatching { StatFs(Environment.getDataDirectory().path).let { StorageFigure(it.availableBytes, it.totalBytes) } }.getOrNull()

    /** Stops every reader while the screen is off, and starts them again when it comes on. */
    private fun watchScreen(context: Context) {
        if (screen != null) return
        screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                screenOn = intent.action != Intent.ACTION_SCREEN_OFF
                update(context)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(context, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screen = r
    }

    private fun unwatchScreen(context: Context) {
        screen?.let { runCatching { context.unregisterReceiver(it) } }
        screen = null
        screenOn = true
    }

    /** The battery's broadcast comes with each change of level or temperature; its sticky value gives the temperature at once. */
    private fun watchTemperature(context: Context) {
        if (battery != null) return
        val power = context.getSystemService(PowerManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power != null) {
            thermalNow = power.currentThermalStatus
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                thermalNow = status
                temp = temp?.copy(thermal = status)
            }
            power.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
            thermal = listener
        }
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = onBattery(intent)
        }
        ContextCompat.registerReceiver(
            context,
            r,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let(::onBattery)
        battery = r
    }

    private fun unwatchTemperature(context: Context) {
        battery?.let { runCatching { context.unregisterReceiver(it) } }
        battery = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (thermal as? PowerManager.OnThermalStatusChangedListener)?.let { listener ->
                context.getSystemService(PowerManager::class.java)?.removeThermalStatusListener(listener)
            }
        }
        thermal = null
    }

    private fun onBattery(intent: Intent) {
        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        temp = if (tenths == Int.MIN_VALUE) null else TempFigure(tenths, thermalNow)
    }
}
