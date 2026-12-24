// LAST_UPDATED: [2026-12-25 Fri 00:20]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.unlock.UnlockCounter
import com.mtwabpin.kolahal.usage.AppUsage
import com.mtwabpin.kolahal.usage.UsageAccess
import com.mtwabpin.kolahal.usage.UsageHistory
import com.mtwabpin.kolahal.widgets.WidgetHost
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Works out Kolahal's values from the phone's use ([UsageValues]) and how many to-dos are open
 * ([ShaderValues.TODOS]), and hands them to [ShaderValues], and so to the live wallpaper's process with the rest of
 * its state. Main process; started from home's activity.
 * - Only while a shader in use follows one ([followed]): home's (`screen.shader`), one behind a widgets page, or the live
 *   wallpaper's while Kolahal's is the phone's. While the Shaders screen is open, also those that the shaders it lists follow
 *   ([list]), so their details and previews show them. Only the values followed are handed over, and only when
 *   one changed.
 * - When: after an unlock ([UnlockCounter.unlocked], where `@on unlock` scripts fire); when home comes to the
 *   front, if the last read is [EVERY_MS] old; every [EVERY_MS] while home stays in front; and at once when a
 *   shader starts to follow one that wasn't read, or the Shaders screen opens with one that wasn't.
 * - The open to-dos are also counted, alone, after each write of the to-dos ([TodoStore.changes]): one made here, one a
 *   script made in the `:script` process, and a restored backup.
 * - What it costs: the unlocks come from [UnlockCounter] (a finished day is counted once and kept; today reads the
 *   unlock events since its last count). Screen time and `away` are one read of Android's usage events: from
 *   today's midnight, from yesterday's with `away`, and from the oldest day not read yet the first time in a day,
 *   as a finished day's screen time is kept. [UsageHistory] asks Android which days it has, at most once an hour.
 * - Screen time and `away` need usage access ([UsageAccess]): without it they have no value, and a parameter that
 *   follows one takes its slider. The unlocks are counted without it, as far as [UnlockCounter] sees them.
 */
object UsageWatch {
    /** How often it reads while home stays in front, at most. */
    const val EVERY_MS = 5 * 60_000L

    /** How long after an unlock it reads: Android writes the unlock's event a moment after it says so. */
    private const val AFTER_UNLOCK_MS = 2_000L

    /** Changes of settings, and of to-dos, that come together are looked at once. */
    private const val TOGETHER_MS = 300L

    private val lock = Mutex()

    /** What the shaders in use follow, of the values worked out here ([followed]). */
    @Volatile
    private var following: Set<String> = emptySet()

    /** What the last read was for. */
    @Volatile
    private var covered: Set<String> = emptySet()

    /** When the last read was, by [SystemClock.elapsedRealtime]; 0 before the first. */
    @Volatile
    private var readAt = 0L

    /** The parameters of each shader that the Shaders screen lists, by name, while it is open ([list]). */
    private val listed = MutableStateFlow<Map<String, List<ShaderParam>>>(emptyMap())

    /**
     * The Shaders screen lists [shaders], each with its parameters; none once it closes. While it is open, the values
     * that they follow are read as those of the shaders in use are.
     */
    fun list(shaders: Map<String, List<ShaderParam>>) {
        listed.value = shaders
    }

    /** Each finished day's screen time, in ms: such a day doesn't change, so it is read once. */
    private val pastScreen = ConcurrentHashMap<LocalDate, Long>()

    /** Runs while home's activity does: [lifecycle] is its own, which says when home is in front. */
    @OptIn(FlowPreview::class)
    suspend fun run(context: Context, lifecycle: Lifecycle): Unit = coroutineScope {
        launch {
            // The setting says too whether there are widgets pages.
            val chosen = combine(WallpaperChoice.name, WidgetHost.get(context).pages) { _, _ -> }
            combine(Config.get(context).version, chosen, ShaderParams.follows, Shaders.version, listed) { _, _, _, _, _ -> }
                .debounce(TOGETHER_MS)
                .collect { look(context) }
        }
        // The first is the count of writes as it is now: the to-dos may have changed since home's activity last ran.
        launch { TodoStore.get(context).changes.debounce(TOGETHER_MS).collect { countTodos(context) } }
        launch {
            UnlockCounter.get(context).unlocked.collect {
                if (following.none(UsageValues::has)) return@collect
                delay(AFTER_UNLOCK_MS)
                read(context)
            }
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Kolahal's live wallpaper may have been set or replaced in Android's settings meanwhile.
            look(context)
            while (true) {
                val since = SystemClock.elapsedRealtime() - readAt
                if (readAt != 0L && since < EVERY_MS) delay(EVERY_MS - since) else read(context)
            }
        }
    }

    /**
     * Sees what is followed now ([followed]). A value that wasn't read is read at once; when none is followed any
     * more, the values go. The to-dos are counted again when they weren't followed until now, as the count stood still.
     */
    private suspend fun look(context: Context) {
        val before = following
        following = withContext(Dispatchers.IO) { followed(context) }
        if (!covered.containsAll(following) || (following.isEmpty() && covered.isNotEmpty())) read(context)
        else if (ShaderValues.TODOS !in before) countTodos(context)
    }

    /** Counts the open to-dos while a shader follows them, and hands the count over with the values there are. */
    private suspend fun countTodos(context: Context) {
        if (ShaderValues.TODOS !in following) return
        withContext(Dispatchers.IO) {
            lock.withLock {
                // Not among what was read yet: the read that is to come counts them too.
                if (ShaderValues.TODOS in covered) Quietly.run(context, "Counting the open to-dos for shaders") {
                    hand(context, ShaderValues.use() + values(context, setOf(ShaderValues.TODOS)))
                }
            }
        }
    }

    /** Hands [values] over, and keeps them for the next start, when they changed. */
    private fun hand(context: Context, values: Map<String, String>) {
        if (ShaderValues.setUse(values)) ShaderValues.keepUse(context, values)
    }

    /** Reads what [following] needs, and hands it over. Nothing is read while it is empty. */
    private suspend fun read(context: Context) {
        withContext(Dispatchers.IO) {
            lock.withLock {
                val ids = following
                readAt = SystemClock.elapsedRealtime()
                covered = ids
                Quietly.run(context, "Reading the phone's use for shaders") {
                    hand(context, if (ids.isEmpty()) emptyMap() else values(context, ids).filterKeys { it in ids })
                }
            }
        }
    }

    /**
     * The values of [UsageValues], and [ShaderValues.TODOS], that the shaders in use follow: home's, those behind the widgets
     * pages, and the live wallpaper's while Kolahal's is the phone's (a card's follows none: its plugin sets it); and those of the shaders that the Shaders screen lists while it is open ([list]). Reads their
     * files and asks Android: not on the main thread.
     */
    private fun followed(context: Context): Set<String> {
        val config = Config.get(context)
        val home = config[Keys.SCREEN_SHADER].takeIf { it != ShaderCatalog.OFF && Shaders.exists(it) }
        val pages = if (config[Keys.WIDGETS_SHOW]) WidgetHost.get(context).pages.value.mapNotNull { it.shader }.filter(Shaders::exists) else emptyList()
        val wallpaper = if (WallpaperChoice.isWallpaper(context)) WallpaperChoice.drawn() else null
        val shown = listed.value
        return ((listOfNotNull(home, wallpaper) + pages).distinct()
            // All of them, not [Shaders.params]: the live wallpaper's shader can follow one for its fade, too ([ShaderParam.isFade]).
            .flatMap { name -> Shaders.source(context, name)?.let(ShaderMeta::parse)?.params.orEmpty().mapNotNull { ShaderParams.follow(name, it) } } +
                shown.flatMap { (name, params) -> params.mapNotNull { ShaderParams.follow(name, it) } })
            .filterTo(HashSet()) { UsageValues.has(it) || it == ShaderValues.TODOS }
    }

    /**
     * The values of the groups that [ids] are in, as they are now (more than [ids]: a day's values come together).
     * Without usage access, none of screen time or `away`. Reads Android's data and the to-dos: not on the main thread.
     */
    fun values(context: Context, ids: Collection<String>): Map<String, String> {
        val out = HashMap<String, String>()
        if (UsageValues.needsUnlocks(ids)) {
            out += UsageValues.unlocks(UnlockCounter.get(context).history(UsageValues.DAYS).map { it.second })
        }
        if (ShaderValues.TODOS in ids) out[ShaderValues.TODOS] = "${TodoStore.get(context).openCount()}"
        val screen = UsageValues.needsScreen(ids)
        val away = UsageValues.AWAY in ids
        if ((screen || away) && UsageAccess.granted(context)) out += fromEvents(context, screen, away)
        return out
    }

    /** Screen time's values and `away`, from one read of the usage events. */
    private fun fromEvents(context: Context, screen: Boolean, away: Boolean): Map<String, String> {
        val usage = AppUsage(context)
        val today = LocalDate.now(ZoneId.systemDefault())
        // The days Android has data for, today the last: a day before them has none, which isn't 0.
        val days = if (screen) UsageHistory.days(context, UsageValues.DAYS, today) else listOf(today)
        pastScreen.keys.removeAll { it.isBefore(today.minusDays(UsageValues.DAYS.toLong())) }
        val missing = days.filter { it.isBefore(today) && !pastScreen.containsKey(it) }
        // `away` may start before midnight: the lock before the first unlock of the day.
        val from = (missing + today + listOfNotNull(today.minusDays(1).takeIf { away })).minBy { it.toEpochDay() }
        val now = System.currentTimeMillis()
        val read = usage.read(usage.startOf(from), now, locks = away)
        for (day in missing) pastScreen[day] = usage.total(read.between(usage.startOf(day), usage.startOf(day.plusDays(1))))
        val out = HashMap<String, String>()
        if (screen) {
            val start = usage.startOf(today)
            val sessions = read.between(start, now)
            val perDay = days.map { if (it == today) usage.total(sessions) else pastScreen[it] ?: 0L }
            out += UsageValues.screen(perDay, UsageValues.blocks(sessions.map { it.start to it.end }, start, usage.startOf(today.plusDays(1))))
        }
        if (away) UsageValues.away(read.locks)?.let { out[UsageValues.AWAY] = UsageValues.number(it.toDouble()) }
        return out
    }
}
