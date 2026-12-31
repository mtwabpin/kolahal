// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Configuration
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.PackageEvents
import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.contacts.ContactsRepository
import com.mtwabpin.kolahal.control.WallpaperMatch
import com.mtwabpin.kolahal.data.AutoBackup
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.ImportMark
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.PluginBackup
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Reserve
import com.mtwabpin.kolahal.data.SafetyCopy
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.notifications.NotifIcons
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.pictures.MadePictures
import com.mtwabpin.kolahal.pictures.SampleEnd
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.StartScheduling
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.LibraryTakeover
import com.mtwabpin.kolahal.script.LineFollower
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginShare
import com.mtwabpin.kolahal.script.PluginUpdates
import com.mtwabpin.kolahal.script.RunFiles
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ShareTargets
import com.mtwabpin.kolahal.script.TriggerDispatcher
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderUpdates
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.unlock.UnlockCounter
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import com.mtwabpin.kolahal.widgets.SymbolFonts
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class LauncherApp : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            // Scheduling happens in the UI process. ScriptWorker itself runs in :script.
            .setDefaultProcessName(packageName)
            // How many jobs Android holds for us at once: 50 is the most WorkManager takes, 20 its usual. Each plugin
            // with a timer keeps one, and work beyond the limit isn't started until another ends.
            .setMaxSchedulerLimit(50)
            // WorkManager has a database of its own, and would end Kolahal when it can't open it. On a full phone home goes
            // on without it: what is scheduled stays with Android, and WorkManager looks again at the next start.
            .setInitializationExceptionHandler { e ->
                val cause = e.cause?.takeIf(Quietly::isPhones) ?: throw e
                Quietly.report(this, "Starting background work", cause)
            }
            .build()

    /**
     * When Android is short of memory, we drop the log pictures and the app icons kept in memory for
     * scrolling back, and the photos of shaders. The pictures on disk stay: that cache is trimmed by
     * its size as pictures are saved. The less memory home uses, the less likely Android closes it.
     * If it is closed, the return to home is a cold start.
     *
     * We don't drop them as soon as another app covers home, because pictures would then load again
     * after every visit. We drop them after [AWAY_TRIM_MS] away. From Android 14, the home app never
     * hears about memory pressure, because it is never cached, and [onLowMemory] isn't called.
     */
    @Suppress("DEPRECATION") // TRIM_MEMORY_BACKGROUND is still sent, and is the pressure meant here
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= TRIM_MEMORY_BACKGROUND -> trimKept()
            level == TRIM_MEMORY_UI_HIDDEN -> {
                main.removeCallbacks(awayTrim)
                main.postDelayed(awayTrim, awayTrimMs)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimKept()
    }

    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val awayTrim = Runnable { trimKept(away = true) }

    /** [AWAY_TRIM_MS]. Tests make it shorter. */
    @androidx.annotation.VisibleForTesting
    internal var awayTrimMs = AWAY_TRIM_MS

    /**
     * Call when home shows (MainActivity's onStart): at a start, and each time it comes back. The kept
     * pictures and icons stay. Shared plugins check for updates, at most once a day, on a thread of
     * their own that waits until home is drawn ([PluginUpdates]). So is what is left to do for shaders ([ShaderUpdates]).
     */
    fun homeShown() {
        main.removeCallbacks(awayTrim)
        PluginUpdates.homeShown(this)
        ShaderUpdates.homeShown(this)
    }

    /**
     * Drops what the screen keeps in memory ([keepsInMemory]): log pictures, app icons, shaders' photos.
     * After time [away], the icons of the most-used apps stay (about 1 MB at most): they are the first
     * you type, and would pop in late otherwise. When Android is short of memory, everything goes.
     */
    private fun trimKept(away: Boolean = false) {
        if (caches.isEmpty()) return
        val keep = if (away) runCatching {
            AppRepository.get(this).top(KEEP_ICONS).map { it.key }.toSet()
        }.getOrDefault(emptySet()) else emptySet()
        caches.forEach { it(keep) }
    }

    override fun onCreate() {
        super.onCreate()
        startInEveryProcess()
        // The :script process only needs the database and notifications, and :wallpaper and :web less.
        if (!Singleton.inMainProcess) return
        // Before any window shows: password managers are never offered anything in Kolahal.
        AutofillOff.install(this)
        // Before anything reads the log, the widgets or the shaders: after crashes in a row, home starts without them.
        PlainStart.begin(this)
        prepareFirstFrame()
        PluginBackup.homeReady()
        startWhenIdle()
        repairAndScheduleInBackground()
        val logs = listenToOtherProcesses()
        followSettings(logs)
    }

    /**
     * The `:web` process has no clipboard: a page there can ask its WebView to copy after any tap, and Android lets a
     * process write the clipboard without focus. The WebView asks for it here, and does without one.
     */
    override fun getSystemService(name: String): Any? =
        if (name == CLIPBOARD_SERVICE && Singleton.inWebProcess) null else super.getSystemService(name)

    /** What every process needs: crash reports first, then the notification channels. */
    private fun startInEveryProcess() {
        // Install this before anything else can fail, so a crash in either process leaves a report (see `crashes`).
        CrashReports.install(this)
        if (Singleton.inMainProcess) readAhead()
        Notifier.createChannels(this)
        // A script's widget may name a Material Symbols icon: the font in the assets has its names.
        SymbolFonts.install(this)
    }

    /**
     * Opens the settings files that home's start reads on the main thread, so that Android reads them now, each on a thread
     * of its own: while the notification channels are made, and beside each other. Opened only where they are read, the main
     * thread would wait for one after the other.
     */
    private fun readAhead() = listOf(
        // Whether the last starts crashed (PlainStart), then every setting.
        Stores.CRASH, Stores.CONFIG,
        // The live wallpaper's shader (Shaders.load), and what the app list has of the user's (AppPrefs).
        Stores.WALLPAPER_SHADER, Stores.APPS, Stores.PRIVATE_APPS, Stores.ALIASES, Stores.APP_USAGE,
        // Whether home shows its real text: asked in its first frame (HomeScramble).
        Stores.SCRAMBLE,
    ).forEach { it.open(this) }

    /**
     * What the first frame needs: the widget host, made on a thread of its own, the wallpaper's
     * file read ahead, custom themes and shaders before the theme is applied, the apps and the device
     * status.
     */
    private fun prepareFirstFrame() {
        // Home's onStart needs the widget host. Making it reads the placed widgets, and Android's
        // AppWidgetManager waits for a thread of Android's to start: on the main thread that took
        // up to tens of ms at a cold start. Made here, it is ready by then. If home asks while it is
        // still being made, home waits for it (Singleton).
        Thread({ runCatching { WidgetHost.get(this) } }, "widget-host").start()
        // Home's theme asks whether the wallpaper is Kolahal's (WallpaperMatch.follow). Opened there
        // first, the file would be read while the main thread waits, up to tens of ms.
        WallpaperMatch.readAhead(this)
        // Load custom themes before the theme is applied, because `theme.name` may name one of them.
        PlainStart.step(this, "Loading themes") { CustomThemes.load(this) }
        // The same for the user's shaders: `screen.shader` may name one of them.
        PlainStart.step(this, "Loading shaders") { Shaders.load(this) }
        AppRepository.get(this).start()
        DeviceStatus.get(this).start()
    }

    /**
     * Once the main thread is idle, starts the unlock counter, `@on` triggers, contacts, and package
     * and call events.
     */
    private fun startWhenIdle() {
        // What the first frame doesn't need starts once the main thread is idle, after that frame:
        // each is a few calls to Android. Nothing is missed meanwhile: each catches up as it starts.
        android.os.Looper.getMainLooper().queue.addIdleHandler {
            PlainStart.step(this, "Counting unlocks") { UnlockCounter.get(this).start() }
            // Runtime receivers and a network callback for `@on` scripts. Charger and headset events need
            // these on Android 8+.
            PlainStart.step(this, "Starting plugins' events") { TriggerDispatcher.get(this).start() }
            PlainStart.step(this, "Reading contacts") { ContactsRepository.get(this).refresh() }
            PlainStart.step(this, "Following installed apps") { PackageEvents.get(this).start() }
            PlainStart.step(this, "Following calls") { CallEvents.get(this).start() }
            PlainStart.step(this, "Following a plugin's line") { LineFollower.get(this).start() }
            // Space for a start on a full phone, made again once there is room.
            Thread({ runCatching { Reserve.keep(this) } }, "reserve").start()
            false
        }
    }

    /**
     * On a thread of its own: sets daily script times again, restores schedules after updates,
     * trims the old log, and repairs rows from old versions.
     */
    private fun repairAndScheduleInBackground() {
        // Set daily script times again, restore schedules after updates, and trim the old log.
        Thread {
            // Do this first. Otherwise, the first log line with a notification icon would list the saved
            // icons on the main thread.
            runCatching { NotifIcons.preload(this) }
            // The Material Symbols names, so that a widget's check needn't read them.
            runCatching { MaterialSymbols.preload() }
            runCatching { CrashReports.announce(this) }
            runCatching { PlainStart.say(this) }
            runCatching { ImportMark.sayStopped(this) }
            // Files of plugins' runs whose process was killed: each run deletes its own.
            runCatching { RunFiles.clean(this) }
            // Shares whose run never came, and which entries the share menus of other apps have.
            runCatching { PluginShare.clean(this) }
            ShareTargets.sync(this)
            // Databases of plugins that are gone, and those kept for an Undo of an earlier process.
            runCatching { PluginDb.sweep(this) }
            runCatching { PluginDataFiles.sweep(this) }
            // Unsaved text of plugins that are gone.
            runCatching { EditorTexts.sweep(this) }
            // These must not stop each other, but a failure is logged (once a day): a reminder not set again stays unseen otherwise.
            val quietly = Quietly
            // After an update from 1.15 or older: the plugins from the library it came with are from kolahal-scripts now.
            LibraryTakeover.once(this)
            // After an update from 1.15 or older, the shaders that came with it become installed ones.
            if (!ShaderUpdates.instrumented()) quietly.run(this, "Moving the shaders") { Shaders.moveIn(this) }
            // Reminders and the scripts' timers. At boot and after an update, ReminderBootReceiver
            // asks for them too, in this process: they are set once, and it waits for that.
            StartScheduling.once(this)
            // A plugin that was here for its pictures only, when the process stopped before it was taken away again.
            runCatching { SampleEnd.clean(this) }
            // Pictures that a computer never came for.
            runCatching { MadePictures(this).deleteOld(System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime())) }
            // The placed widgets decide which scripts may store a widget: a restore or an older version may have left the two apart.
            runCatching { WidgetHost.get(this).syncAccess() }
            quietly.run(this, "Scheduling feeds") {
                FeedScheduler.sync(
                    this
                )
            }
            quietly.run(this, "Trimming the old log") {
                LogRepository.get(this).trimIfDue(Config.get(this)[Keys.LOG_KEEP_DAYS])
            }
            // This scans the whole table, so it runs once per app version. It repairs rows from old
            // versions before anything reads them. A backup's export depends on it.
            runCatching {
                val prefs = Stores.LAUNCHER.open(this)
                val version = packageManager.getPackageInfo(packageName, 0).longVersionCode
                if (prefs.getLong("repaired_for", -1L) != version) {
                    KvStore.repairOversized(this)
                    prefs.edit { putLong("repaired_for", version) }
                }
            }
        }.start()
    }

    /**
     * The messages from the :script process: the log, a script's widget and the todos. Returns the
     * log, which [followSettings] trims.
     */
    private fun listenToOtherProcesses(): LogRepository {
        // The :script process writes to the log too, and says so in a message. The log reads its own message.
        val logs = LogRepository.get(this)
        val shaders = followShadersOfRuns()
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                logs.onExternal(intent)
                if (logs.saysStatus(intent)) shaders.trySend(Unit)
            }
        }, IntentFilter(LogRepository.ACTION_LOGS_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        // A script's widget has its own message, so new content redraws the cards and the log is not read again.
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = WidgetStates.heard(intent)
            },
            IntentFilter(WidgetStates.ACTION_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // A script that ticks a todo (todos.setDone) or adds a todo, a note or a reminder writes in :script, to a todo's
        // reminder too. Home counts only its own writes, so the script's write says so in a message. The widgets, pages
        // and lists that show them then read them again: the notes on their own message, the todos and reminders on theirs.
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == NoteStore.ACTION_CHANGED) return NoteStore.get(this@LauncherApp).changedElsewhere()
                    TodoStore.get(this@LauncherApp).changedElsewhere()
                    ReminderStore.get(this@LauncherApp).changedElsewhere()
                }
            },
            IntentFilter(TodoStore.ACTION_CHANGED).apply { addAction(NoteStore.ACTION_CHANGED) },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        return logs
    }

    /**
     * Reads what runs gave shaders (`shader.give`, `shader.redraw`) each time the channel gets something, home shown or not:
     * home's first frame on return has it, and the live wallpaper gets it before the phone is unlocked
     * ([com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter]). Messages that come together are one read. Off the main thread.
     */
    private fun followShadersOfRuns(): SendChannel<Unit> {
        val asked = Channel<Unit>(Channel.CONFLATED)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (one in asked) {
                runCatching { ShaderStill.load(this@LauncherApp) }
                runCatching { ShaderValues.load(this@LauncherApp) }
            }
        }
        return asked
    }

    /**
     * Copies the settings :script reads, trims [logs], and follows backup.auto and the Wi-Fi-only
     * setting, whenever they change. A new time zone or a clock set by hand schedules the daily times
     * again.
     */
    private fun followSettings(logs: LogRepository) {
        // The :script process doesn't see settings changes. So home copies the ones it reads
        // (SharedSettings.KEYS) to a place where :script can read them, now and whenever one changes.
        val config = Config.get(this)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            config.version.map {
                SharedSettings.KEYS.map {
                    it.valueText(
                        config
                    )
                }
            }.distinctUntilChanged().collect {
                runCatching {
                    SharedSettings.mirror(
                        this@LauncherApp,
                        config
                    )
                }
            }
        }
        // The shader over home and the full-screen screens is drawn again when `screen.shader-fade` changes, also while its slider is dragged.
        scope.launch {
            config.version.map { config[Keys.SHADER_FADE] }.distinctUntilChanged()
                .collect { runCatching { ShaderParams.readFade(this@LauncherApp) } }
        }
        // The log is trimmed now, and whenever `log.keep-lines` changes.
        scope.launch {
            config.version.map { config[Keys.LOG_KEEP_LINES] }.distinctUntilChanged()
                .collect { keep -> runCatching { logs.trim(keep) } }
        }
        // A new time zone, or a clock set by hand, moves every daily time, so schedule them again.
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                scope.launch { runCatching { ScriptScheduler.syncAll(this@LauncherApp) } }
                // Repeating reminders keep the time the user asked for, in the new zone.
                if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                    scope.launch {
                        runCatching {
                            ReminderScheduler.followZone(
                                this@LauncherApp
                            )
                        }
                    }
                } else scope.launch {
                    // Set back after it was ahead: reminders that went off meanwhile have their next time from there.
                    runCatching { ReminderScheduler.followClock(this@LauncherApp) }
                }
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Automatic backups follow backup.auto, however it changes (Settings, config, a restore).
        scope.launch {
            config.version.map { config[Keys.BACKUP_AUTO] }.distinctUntilChanged().collect {
                runCatching { AutoBackup.sync(this@LauncherApp) }
            }
        }
        // The weekly safety copy, for a damaged database.
        scope.launch { runCatching { SafetyCopy.schedule(this@LauncherApp) } }
        // The Wi-Fi-only setting changes every feed's schedule, whether it is set, reset or restored.
        scope.launch {
            config.version.map { config[Keys.FEEDS_WIFI] }.distinctUntilChanged().drop(1).collect {
                runCatching { FeedScheduler.sync(this@LauncherApp) }
            }
        }
    }

    companion object {
        /** What the screen keeps in memory, in the order each began to keep something ([keepsInMemory]). */
        private val caches = java.util.concurrent.CopyOnWriteArrayList<(Set<String>) -> Unit>()

        /**
         * A cache of the screen's (pictures, icons) adds itself here the first time it is used, and
         * [trim] lets it go: when home is away a while, or memory is short. [trim] gets the keys of
         * the apps whose icons stay. So the app knows when to let go, but not what the screen keeps.
         */
        fun keepsInMemory(trim: (keepApps: Set<String>) -> Unit) {
            caches += trim
        }

        /**
         * Starts home again in a new process after [afterMs], so every cache is read again: `restart`, and
         * after a full restore replaced the files and tables under it. The wait lets the line saying so show.
         */
        fun restart(context: Context, afterMs: Long) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                context.startActivity(
                    Intent(
                        context,
                        MainActivity::class.java
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
                android.os.Process.killProcess(android.os.Process.myPid())
            }, afterMs)
        }

        /** The same as the default wait of `log.fresh`. After that time, home starts clean anyway. */
        const val AWAY_TRIM_MS = 10 * 60_000L

        /** The most-used apps whose icons stay after time away: more than a strip of suggestions shows. */
        const val KEEP_ICONS = 24
    }
}
