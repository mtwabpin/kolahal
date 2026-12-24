// LAST_UPDATED: [2026-12-25 Fri 03:47]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.mtwabpin.kolahal.data.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** The profile an app belongs to. `tag` is the short marker printed in the terminal. */
/**
 * A kind of profile, with its tag in a list (`[W]`) and the flags that pick it in a command
 * ("-w", "--work"): the same table for every command and for completion.
 */
enum class ProfileKind(val tag: String, val label: String, val flag: String, val longFlag: String) {
    PERSONAL("P", "personal", "-p", "--personal"),
    WORK("W", "work", "-w", "--work"),
    PRIVATE("S", "private", "-s", "--private"),

    /** App-clone profile ("dual apps"). Never treated as the work profile. */
    CLONE("C", "clone", "-c", "--clone"),
    ;

    companion object {
        /** The profile [args] pick with a flag, or null. With several, the first of work, personal, private, clone. */
        fun fromFlags(args: List<String>): ProfileKind? =
            listOf(
                WORK,
                PERSONAL,
                PRIVATE,
                CLONE
            ).firstOrNull { it.flag in args || it.longFlag in args }
    }
}

private const val USER_TYPE_PROFILE_CLONE = "android.os.usertype.profile.CLONE"

/** Immutable, so a row that shows it (a suggestion) is skipped when it's the same. */
@androidx.compose.runtime.Immutable
data class Profile(
    val user: UserHandle,
    val serial: Long,
    val kind: ProfileKind,
    /** True when the profile is paused ("work apps off") or the private space is locked. */
    val quiet: Boolean,
    /**
     * A private space only: Android's "Hide private space when it's locked" is on (Android 16+, read
     * through [LauncherUserInfo.getUserConfig][android.content.pm.LauncherUserInfo.getUserConfig]).
     */
    val hiddenWhenLocked: Boolean = false,
)

@androidx.compose.runtime.Immutable
data class AppEntry(
    val label: String,
    val component: ComponentName,
    val profile: Profile,
    /** Label reported by the system, before any user rename. */
    val originalLabel: String = label,
    val hidden: Boolean = false,
) {
    val pkg: String get() = component.packageName
    val key: String by lazy(LazyThreadSafetyMode.PUBLICATION) { keyOf(component, profile) }

    /** For search: lowercase and without accents. Computed once per list load, not on every key press. */
    internal val lower: String = Fuzzy.fold(label)
    internal val words: List<String> = lower.split(' ', '-', '_', '.')

    /** Names that a typing mistake is checked against ([Fuzzy.slip]): the label, then its words. */
    internal val names: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { listOf(lower) + words }

    /** Its package and package/activity in lowercase. A search can also match these. Computed at the first search. */
    internal val lowerPkg: String by lazy(LazyThreadSafetyMode.PUBLICATION) { pkg.lowercase() }
    internal val lowerComponent: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        component.flattenToShortString().lowercase()
    }
}

/**
 * Lists launchable activities in every profile the launcher can see (personal, managed work
 * profile, Android 15 private space) and keeps the list up to date.
 */
class AppRepository private constructor(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs = AppPrefs.get(context)

    /** Every app, those of a locked private space too: what [find] looks in. */
    private val _all = MutableStateFlow<List<AppEntry>>(emptyList())

    /**
     * The apps that show: every list, the selector, the suggestions and the searches read these.
     * A locked private space's apps aren't in it ([PrivateSpace.shown]).
     */
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private var started = false
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    /** Set when this start's own load has arrived. From then on, the saved list ([saved]) is never shown. */
    private var loaded = false
    private val loadLock = Any()
    private val firstLoad = java.util.concurrent.CountDownLatch(1)

    /**
     * Waits up to [ms] for this start's first load of the list. Until then the list holds what was
     * saved last time ([saved]), or nothing on a first start. Returns false when it didn't arrive.
     */
    fun awaitLoaded(ms: Long): Boolean =
        firstLoad.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS)

    init {
        scope.launch {
            for (request in refreshRequests) {
                runCatching { reload() }
                // Even when the first try failed: a command waiting for the list ([awaitLoaded]) then
                // goes on with what there is, instead of waiting its full time on each launch.
                firstLoad.countDown()
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) =
                refreshSoon(listOf(packageName))

            override fun onPackageAdded(packageName: String, user: UserHandle) =
                refreshSoon(listOf(packageName))

            override fun onPackageChanged(packageName: String, user: UserHandle) =
                refreshSoon(listOf(packageName))

            override fun onPackagesAvailable(
                names: Array<out String>,
                user: UserHandle,
                replacing: Boolean
            ) = refreshSoon(names.asList())

            override fun onPackagesUnavailable(
                names: Array<out String>,
                user: UserHandle,
                replacing: Boolean
            ) = refreshSoon(names.asList())

            // Only the home app is told. An app with chats sends it at each message: the shortcuts are read
            // again at the next typed letter, not here.
            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: List<android.content.pm.ShortcutInfo>,
                user: UserHandle
            ) {
                shortcutChangeCount.incrementAndGet()
            }

            // Android 16+: "Hide private space when it's locked" was turned on or off.
            override fun onUserConfigChanged(info: android.content.pm.LauncherUserInfo) = refresh()
        })
        // This receiver stays registered between visits to home, and each of these events reloads the
        // list. App names depend on the language.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            // From Android 14: any profile added or removed, a clone too.
            if (Build.VERSION.SDK_INT >= 34) {
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
            }
            if (Build.VERSION.SDK_INT >= 35) {
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = refresh()
        }, filter, ContextCompat.RECEIVER_EXPORTED)
        // The list as last loaded, at once, until this start's own load arrives (up to a second for
        // every app's name), so app names are found and suggested meanwhile.
        scope.launch {
            val kept = runCatching { saved() }.getOrDefault(emptyList())
            if (kept.isNotEmpty()) synchronized(loadLock) {
                if (!loaded) {
                    _all.value = kept
                    _apps.value = kept
                }
            }
        }
        refresh()
    }

    /** Requests a reload. Requests are merged and run one at a time, so results never race. */
    fun refresh() {
        refreshRequests.trySend(Unit)
    }

    private var soon: kotlinx.coroutines.Job? = null

    private val _packageChanges = MutableStateFlow(0)

    /** Increases when an app is installed, updated or removed, because its icon may have changed. */
    val packageChanges: StateFlow<Int> = _packageChanges.asStateFlow()

    /** The packages that changed [packageChanges] since the last [takeChanged] call. */
    private val changed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Returns the packages installed, updated or removed since the last call. Their icons may have changed. */
    fun takeChanged(): Set<String> = changed.toSet().also { changed.removeAll(it) }

    /** An install or update sends several callbacks in a row. Reload once, after they stop. */
    private fun refreshSoon(packages: Collection<String>) {
        changed += packages
        _packageChanges.update { it + 1 }
        soon?.cancel()
        soon = scope.launch {
            kotlinx.coroutines.delay(300.milliseconds)
            refresh()
        }
    }

    /** Set while a test shows stand-in apps ([standInForTests]): a reload then waits. */
    @Volatile
    private var standIn = false

    /**
     * For device tests: shows [apps] and [profiles] as if Android had listed them, until called with
     * null, which loads the real list again.
     */
    @androidx.annotation.VisibleForTesting
    fun standInForTests(apps: List<AppEntry>?, profiles: List<Profile> = emptyList()) {
        if (apps == null) {
            standIn = false
            refresh()
            return
        }
        standIn = true
        synchronized(loadLock) { show(sorted(apps), profiles) }
    }

    /** Shortcuts that a test shows in place of the phone's ([standInShortcutsForTests]). */
    @Volatile
    private var shortcutsStandIn: List<NamedShortcut<AppEntry>>? = null

    /** For device tests, where Kolahal isn't the home app: [readShortcuts] gives [list], until called with null. */
    @androidx.annotation.VisibleForTesting
    fun standInShortcutsForTests(list: List<NamedShortcut<AppEntry>>?) {
        shortcutsStandIn = list
        shortcutChangeCount.incrementAndGet()
    }

    /** Shows [all] and its [profiles]: what lists show leaves a locked private space's apps out. */
    private fun show(all: List<AppEntry>, profiles: List<Profile>) {
        _profiles.value = profiles
        _all.value = all
        _apps.value = PrivateSpace.shown(all)
    }

    private fun reload() {
        if (standIn) return
        run {
            val profiles = loadProfiles()
            // Before they show: what hides a private space's lines reads this too.
            runCatching { remember(profiles) }
            val apps = profiles.flatMap { profile ->
                runCatching { launcherApps.getActivityList(null, profile.user) }
                    .getOrDefault(emptyList())
                    .map { info ->
                        // Remove styling: an app's name must not style a log line.
                        val original =
                            com.mtwabpin.kolahal.data.StyledText.strip(info.label.toString())
                        val key = keyOf(info.componentName, profile)
                        AppEntry(
                            label = prefs.label(key) ?: original,
                            component = info.componentName,
                            profile = profile,
                            originalLabel = original,
                            hidden = prefs.isHidden(key),
                        )
                    }
            }.let(::sorted)
            synchronized(loadLock) {
                if (standIn) return
                loaded = true
                show(apps, profiles)
            }
            firstLoad.countDown()
            runCatching { save(apps) }
        }
    }

    /** [apps] A–Z by name, each profile's after the personal one's. */
    private fun sorted(apps: List<AppEntry>): List<AppEntry> =
        apps.map { it to it.label.lowercase() }
            // Lowercase each label once, not at every comparison of the sort.
            .sortedWith(compareBy({ it.second }, { it.first.profile.kind.ordinal }))
            .map { it.first }

    // ---- the list as last loaded, for the next start ------------------------------------------

    /**
     * Where the list as last loaded is kept: one app per line, its profile's serial, kind and quiet
     * flag, its component and its name. In noBackupFilesDir: it belongs to this phone, so backups and
     * transfers leave it out. Private space apps aren't kept, so which apps are in it isn't in a file.
     */
    private val savedFile get() = java.io.File(context.noBackupFilesDir, "apps.tsv")

    /** What [savedFile] holds, so an unchanged list isn't written again. */
    @Volatile
    private var savedText: String? = null

    private fun save(apps: List<AppEntry>) {
        val text =
            apps.filter { it.profile.kind != ProfileKind.PRIVATE }.joinToString("\n") { app ->
                listOf(
                    app.profile.serial, app.profile.kind.name, if (app.profile.quiet) "1" else "0",
                    app.component.flattenToString(), app.originalLabel.replace(FIELD_BREAKS, " "),
                ).joinToString("\t")
            }
        if (text == savedText) return
        val tmp = java.io.File(savedFile.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(savedFile)) tmp.delete()
        savedText = text
    }

    /** The list [save] kept last, with today's names and hidden apps. Apps of a profile that is gone are left out. */
    internal fun saved(): List<AppEntry> {
        val file = savedFile
        if (!file.exists()) return emptyList()
        val text = file.readText()
        savedText = text
        val profiles = HashMap<Long, Profile?>()
        return sorted(text.lineSequence().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size != 5) return@mapNotNull null
            val serial = f[0].toLongOrNull() ?: return@mapNotNull null
            val kind = ProfileKind.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
            val profile = profiles.getOrPut(serial) {
                runCatching { userManager.getUserForSerialNumber(serial) }.getOrNull()
                    ?.let { Profile(it, serial, kind, quiet = f[2] == "1") }
            } ?: return@mapNotNull null
            val component = ComponentName.unflattenFromString(f[3]) ?: return@mapNotNull null
            val key = keyOf(component, profile)
            AppEntry(
                label = prefs.label(key) ?: f[4],
                component = component,
                profile = profile,
                originalLabel = f[4],
                hidden = prefs.isHidden(key)
            )
        }.toList())
    }

    private fun loadProfiles(): List<Profile> {
        val me = Process.myUserHandle()
        return launcherApps.profiles.map { user ->
            val kind = kindOf(context, launcherApps, user, me)
            Profile(
                user = user,
                serial = userManager.getSerialNumberForUser(user),
                kind = kind,
                quiet = user != me && runCatching { userManager.isQuietModeEnabled(user) }.getOrDefault(
                    false
                ),
                hiddenWhenLocked = kind == ProfileKind.PRIVATE && hiddenWhenLocked(user),
            )
        }.sortedBy { it.kind.ordinal }
    }

    /**
     * Keeps the kinds of [profiles] in [ProfileMemory]. The first time, a profile that lines in the log or
     * the installs are marked with, but that Android doesn't list, is kept as a private space: nothing
     * says what it was. If Android lists it later, its kind is put right.
     */
    private fun remember(profiles: List<Profile>) {
        if (profiles.isEmpty()) return
        val memory = ProfileMemory.get(context)
        val listed = profiles.associate { it.serial to it.kind }
        val marked = if (!ProfileMemory.hasPrivateSpaces || memory.kinds().isNotEmpty()) emptySet<Long>()
        else com.mtwabpin.kolahal.data.LogRepository.get(context).profileSerials() +
                PackageEvents.get(context).history().mapNotNull { it.serial }
        memory.remember((marked - listed.keys).associateWith { ProfileKind.PRIVATE } + listed)
    }

    /**
     * Whether Android's "Hide private space when it's locked" is on for the private space [user].
     * Android 16 gives it to the home app ([android.content.pm.LauncherUserInfo.getUserConfig]); the
     * secure setting behind it can't be read by an app that isn't part of the system. False before.
     */
    @SuppressLint("NewApi")
    private fun hiddenWhenLocked(user: UserHandle): Boolean = Build.VERSION.SDK_INT >= 36 && runCatching {
        launcherApps.getLauncherUserInfo(user)?.userConfig
            ?.getBoolean(android.content.pm.LauncherUserInfo.PRIVATE_SPACE_ENTRYPOINT_HIDDEN, false) == true
    }.getOrDefault(false)

    /**
     * Whether Android hides the private space from Kolahal: from Android 15, only the home app sees
     * it, and Kolahal isn't the home app.
     */
    fun privateHidden(): Boolean = Build.VERSION.SDK_INT >= 35 && runCatching {
        !context.getSystemService(android.app.role.RoleManager::class.java)
            .isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
    }.getOrDefault(false)

    /** What an apps grid in the log says when none of the apps of [serials] (its chips' profiles) are found ([PrivateSpace.gridGone]). */
    fun gridGone(serials: Collection<Long?>): String {
        val profiles = _profiles.value
        val known = profiles.mapTo(HashSet()) { it.serial }
        return PrivateSpace.gridGone(
            serials,
            profiles.filter(PrivateSpace::locked).mapTo(HashSet()) { it.serial },
            privateHidden(),
        ) { it in known }
    }

    /** The serials of the private spaces whose lines hide while the profiles are [profiles] ([PrivateSpace.lockedSerials]). */
    fun lockedSerials(profiles: List<Profile> = _profiles.value): Set<Long> =
        PrivateSpace.lockedSerials(profiles, ProfileMemory.get(context).kinds())

    fun profileBySerial(serial: Long): Profile? =
        _profiles.value.firstOrNull { it.serial == serial }

    /**
     * The app list by package: the personal app where several profiles have the same app. A tap on
     * its line opens that one, and Android gives usage data for the personal profile only.
     */
    fun byPackage(): Map<String, AppEntry> =
        _apps.value.groupBy { it.pkg }.mapValues { (_, list) ->
            list.firstOrNull { it.profile.kind == ProfileKind.PERSONAL } ?: list.first()
        }

    /**
     * The app [pkg] (its activity [cls], in the profile [serial]), among all apps: an app of a locked
     * private space too, so a line, a pinned key or a widget that points at one offers to unlock it.
     */
    fun find(pkg: String, cls: String?, serial: Long?): AppEntry? = _all.value.firstOrNull {
        it.pkg == pkg && (cls == null || it.component.className == cls) &&
                (serial == null || it.profile.serial == serial)
    }

    /** The app opened from Kolahal before the last one ([PreviousApp]). None that is hidden, or in a locked private space. */
    fun previous(): AppEntry? {
        val shown = _apps.value.mapNotNullTo(HashSet()) { app -> app.key.takeUnless(prefs::isHidden) }
        return PreviousApp.of(_all.value, { prefs.openedAt(it.key) }, { it.key in shown })
    }

    /**
     * Ranked fuzzy match: exact > prefix > word prefix > substring > subsequence. A typing mistake
     * counts only when nothing else matches.
     */
    fun search(
        query: String,
        kind: ProfileKind? = null,
        includeHidden: Boolean = false
    ): List<AppEntry> =
        searchRanked(query, kind, includeHidden).map { it.first }

    /**
     * The matches for a command that changes the app it names ([NamedApp]): as [searchRanked], and a hidden app too when
     * [query] is its whole name. `mute maps` is about Maps though it is hidden, not about the next app that matches.
     */
    internal fun named(query: String, kind: ProfileKind? = null): List<Pair<AppEntry, Int>> =
        searchRanked(query, kind, includeHidden = true).filter { (app, tier) -> !app.hidden || tier == EXACT }

    /** The app that `rename` gave another name, by its own: `maps` once `rename maps = M` is done. */
    internal fun renamed(name: String, kind: ProfileKind? = null): AppEntry? {
        val q = Fuzzy.fold(name.trim())
        return _apps.value.firstOrNull {
            (kind == null || it.profile.kind == kind) && it.label != it.originalLabel && Fuzzy.fold(it.originalLabel) == q
        }
    }

    /** The last search. Instant run and the suggestions ask the same search on every key press. */
    private class Memo(
        val q: String,
        val kind: ProfileKind?,
        val hidden: Boolean,
        val apps: List<AppEntry>,
        val version: Int,
        val result: List<Pair<AppEntry, Int>>,
    )

    @Volatile
    private var memo: Memo? = null

    /** Matches with their tier: 0 exact, 1 prefix, 2 word prefix, 3 substring, 4 subsequence, 5 typing mistake. */
    fun searchRanked(
        query: String,
        kind: ProfileKind? = null,
        includeHidden: Boolean = false
    ): List<Pair<AppEntry, Int>> {
        val q = Fuzzy.fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val apps = _apps.value
        val version = prefs.version.value
        memo?.let { m -> if (m.q == q && m.kind == kind && m.hidden == includeHidden && m.apps === apps && m.version == version) return m.result }
        val result = rank(apps, q, kind, includeHidden)
        memo = Memo(q, kind, includeHidden, apps, version, result)
        return result
    }

    private fun rank(
        apps: List<AppEntry>,
        q: String,
        kind: ProfileKind?,
        includeHidden: Boolean
    ): List<Pair<AppEntry, Int>> {
        val now = System.currentTimeMillis()
        val candidates = apps.asSequence()
            .filter { (kind == null || it.profile.kind == kind) && (includeHidden || !it.hidden) }
        // Check typing mistakes only when nothing matches as typed. So they never push out a real
        // match, or stop the only match from launching (launch.single).
        return (candidates.mapNotNull { app -> score(app, q)?.let { Ranked(app, it) } }.toList()
            .ifEmpty {
                candidates.filter { Fuzzy.slip(q, it.names) }.map { Ranked(it, SLIP) }.toList()
            })
            // Read frecency once per match, not on every comparison.
            .onEach { it.frecency = prefs.frecency(it.app.key, now) }
            .sortedWith(
                compareBy<Ranked> { it.tier }
                    .thenByDescending { it.frecency }
                    .thenBy { it.app.label.length }
                    .thenBy { it.app.profile.kind.ordinal }
            )
            .map { it.app to it.tier }
            .let { ranked -> onCopiesFirst(ranked, { it.lower }, { !it.profile.quiet }) }
    }

    /** Pinned apps (in pin order), then the visible apps with the highest frecency. For the idle suggestion strip. */
    fun top(n: Int): List<AppEntry> {
        val now = System.currentTimeMillis()
        val byKey = _apps.value.associateBy { it.key }
        val pinned =
            prefs.pinned().mapNotNull { byKey[it] }.filter { !it.hidden && !it.profile.quiet }
        val pinnedKeys = pinned.mapTo(HashSet()) { it.key }
        return pinned.take(n) + _apps.value.asSequence()
            .filter { !it.hidden && !it.profile.quiet && it.key !in pinnedKeys }
            .map { it to prefs.frecency(it.key, now) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take((n - pinned.size).coerceAtLeast(0))
            .map { it.first }
            .toList()
    }

    private class Ranked(val app: AppEntry, val tier: Int) {
        var frecency = 0.0
    }

    private fun score(app: AppEntry, q: String): Int? =
        tierOf(app.lower, app.words, app.lowerPkg, app.lowerComponent, q)

    fun launch(app: AppEntry) {
        launcherApps.startMainActivity(app.component, app.profile.user, null, null)
        prefs.recordLaunch(app.key)
    }

    /**
     * The app's launcher shortcuts (static, dynamic and pinned). Only the default launcher can read
     * them. Otherwise it returns an empty list.
     */
    fun shortcuts(app: AppEntry): List<android.content.pm.ShortcutInfo> = runCatching {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        launcherApps.getShortcuts(shortcutQuery().setPackage(app.pkg), app.profile.user).orEmpty()
            .filter { it.isEnabled }
            .sortedBy { it.rank }
    }.getOrDefault(emptyList())

    /** Every shortcut an app publishes, and those pinned from Kolahal. */
    private fun shortcutQuery() = LauncherApps.ShortcutQuery().setQueryFlags(
        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
    )

    private val shortcutChangeCount = java.util.concurrent.atomic.AtomicInteger()

    /** Goes up when an app's shortcuts changed, so what [readShortcuts] gave is old. */
    val shortcutChanges: Int get() = shortcutChangeCount.get()

    /** Whether Kolahal may read shortcuts: only while it is the default launcher. */
    fun mayReadShortcuts(): Boolean = shortcutsStandIn != null ||
            runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    /**
     * The shortcuts of [apps] (the list as it shows, [AppRepository.apps]) for the search while you type, in one
     * query per profile. None of a hidden app, nor of a profile that is paused or locked, and none when
     * Kolahal may not read them. It blocks for tens of milliseconds: call it off the main thread.
     */
    fun readShortcuts(apps: List<AppEntry>): List<NamedShortcut<AppEntry>> {
        shortcutsStandIn?.let { return it }
        if (!mayReadShortcuts()) return emptyList()
        val byPackage = apps.filter { !it.profile.quiet }.groupBy { it.pkg to it.profile.serial }
        return apps.map { it.profile }.distinct().filter { !it.quiet }.flatMap { profile ->
            runCatching { launcherApps.getShortcuts(shortcutQuery(), profile.user).orEmpty() }.getOrDefault(emptyList())
                .filter { it.isEnabled }
                .mapNotNull { s ->
                    // The app's icon the shortcut belongs to: a package can have several, some of them hidden.
                    val icons = byPackage[s.`package` to profile.serial] ?: return@mapNotNull null
                    val app = (icons.firstOrNull { it.component == s.activity } ?: icons.firstOrNull { !it.hidden })
                        ?.takeIf { !it.hidden } ?: return@mapNotNull null
                    val short = s.shortLabel?.toString().orEmpty()
                    val long = s.longLabel?.toString().orEmpty()
                    NamedShortcut(app, app.words, short.ifBlank { long }.trim(), long, s.rank).takeIf { it.label.isNotEmpty() }
                }
        }
    }

    /**
     * The apps with at least one launcher shortcut, as (package, profile serial), in one query per
     * profile. Null when Kolahal may not read shortcuts: only the default launcher can.
     */
    fun appsWithShortcuts(): Set<Pair<String, Long>>? {
        if (!runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) return null
        val query = shortcutQuery()
        return _profiles.value.filter { !it.quiet }.flatMap { profile ->
            runCatching { launcherApps.getShortcuts(query, profile.user).orEmpty() }.getOrDefault(
                emptyList()
            )
                .filter { it.isEnabled }.map { it.`package` to profile.serial }
        }.toSet()
    }

    fun startShortcut(app: AppEntry, id: String) {
        launcherApps.startShortcut(app.pkg, id, null, null, app.profile.user)
        prefs.recordLaunch(app.key)
    }

    fun openAppInfo(app: AppEntry) {
        launcherApps.startAppDetailsActivity(app.component, app.profile.user, null, null)
    }

    fun uninstall(app: AppEntry) {
        if (app.profile.kind == ProfileKind.PERSONAL) {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else {
            // Packages in other profiles can be removed only from their own settings page.
            openAppInfo(app)
        }
    }

    /**
     * Pauses or resumes the work profile, or locks or unlocks the private space ([ProfileQuiet]):
     * done, waiting for its PIN, or refused. It needs API 29+ and Kolahal as the default launcher.
     */
    fun setQuietMode(profile: Profile, quiet: Boolean): ProfileQuiet.Result =
        ProfileQuiet.set(context, profile.user, quiet).also { refresh() }

    companion object : Singleton<AppRepository>(::AppRepository) {
        /**
         * Returns how [q] matches an app. It checks the folded label ([lower]), the label's [words],
         * the package and package/activity. Tiers: 0 exact, 1 prefix, 2 word prefix, 3 substring,
         * 4 subsequence, null no match. A typing mistake ([Fuzzy.slip], tier 5) is tried only when
         * nothing matched in these ways.
         */
        internal fun tierOf(
            lower: String,
            words: List<String>,
            lowerPkg: String,
            lowerComponent: String,
            q: String
        ): Int? = when {
            lower == q -> EXACT
            // The package, or package/activity, names one app exactly. This tells apart two apps with the same name.
            lowerPkg == q || lowerComponent == q -> EXACT
            lower.startsWith(q) -> 1
            words.any { it.startsWith(q) } -> 2
            lower.contains(q) -> 3
            isSubsequence(q, lower) -> 4
            else -> null
        }

        private fun isSubsequence(q: String, s: String): Boolean {
            var i = 0
            for (ch in s) if (i < q.length && ch == q[i]) i++
            return i == q.length
        }

        /**
         * [ranked] with the copies of one app (the same [name]) that are on ([isOn]) before those
         * whose profile is paused or locked, in the places the copies had. So Enter, the first
         * suggestion and instant launch take the copy that can open, whichever was used last.
         */
        internal fun <A> onCopiesFirst(
            ranked: List<Pair<A, Int>>,
            name: (A) -> String,
            isOn: (A) -> Boolean,
        ): List<Pair<A, Int>> {
            val groups = ranked.indices.groupBy { name(ranked[it].first) }.values
                .filter { places -> places.size > 1 && places.any { isOn(ranked[it].first) } && places.any { !isOn(ranked[it].first) } }
            if (groups.isEmpty()) return ranked
            val out = ranked.toMutableList()
            for (places in groups) {
                val copies = places.map { ranked[it] }.sortedBy { !isOn(it.first) }
                places.forEachIndexed { i, place -> out[place] = copies[i] }
            }
            return out
        }

        /** The tier of a match that is only a typing mistake ([Fuzzy.slip]). */
        private const val SLIP = 5

        /** The tier of an app whose name, or package, is what was typed ([tierOf]). */
        internal const val EXACT = 0

        /**
         * Returns the kind of profile [user] is, as seen from [me] (this app's user). Any profile that
         * is not personal, a private space or a clone counts as work. From Android 15, one that Android
         * says nothing about counts as a private space: it tells only the home app about that one.
         */
        fun kindOf(
            context: Context,
            launcherApps: LauncherApps,
            user: UserHandle,
            me: UserHandle
        ): ProfileKind {
            if (user == me) return ProfileKind.PERSONAL
            if (Build.VERSION.SDK_INT >= 35) {
                val type =
                    runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull()
                when (type) {
                    UserManager.USER_TYPE_PROFILE_PRIVATE, null -> return ProfileKind.PRIVATE
                    USER_TYPE_PROFILE_CLONE -> return ProfileKind.CLONE
                }
            } else if (labeledAsClone(context, user)) {
                return ProfileKind.CLONE
            }
            return ProfileKind.WORK
        }

        /** The kind of each profile Android lists at this moment, by serial. This app's own is always there. */
        fun kindsListed(context: Context): Map<Long, ProfileKind> {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            val users = context.getSystemService(UserManager::class.java)
            val me = Process.myUserHandle()
            val listed = runCatching {
                launcherApps.profiles.associate { users.getSerialNumberForUser(it) to kindOf(context, launcherApps, it, me) }
            }.getOrDefault(emptyMap())
            return listed + (users.getSerialNumberForUser(me) to ProfileKind.PERSONAL)
        }

        /**
         * Below Android 15, a launcher can't ask what kind a profile is. But Android labels a clone's
         * apps as clones: "Clone Chrome", while a work profile's apps are "Work Chrome" (app cloning,
         * Android 14). Only that wording counts. A profile with any other label stays work, as before.
         */
        @SuppressLint("DiscouragedApi") // the badge's string isn't public: only its name finds it
        private fun labeledAsClone(context: Context, user: UserHandle): Boolean = runCatching {
            val res = android.content.res.Resources.getSystem()
            val clone = res.getIdentifier("clone_profile_label_badge", "string", "android")
            clone != 0 && context.packageManager.getUserBadgedLabel(PROBE_LABEL, user)
                .toString() == res.getString(clone, PROBE_LABEL)
        }.getOrDefault(false)

        /** Any app name works. Only the text that Android adds to it for a profile matters. */
        private const val PROBE_LABEL = "Kolahal"
    }
}

/** Tabs and line breaks in an app's name: the saved list ([AppRepository.saved]) separates its fields with them. */
private val FIELD_BREAKS = Regex("[\\t\\r\\n]")

/**
 * An app's key, "<component>#<serial>": the same app in two profiles has two keys. Package keys
 * ([PackageEvents]) are "<package>#<serial>". [nameOf] and [serialOf] read either kind back.
 */
internal fun keyOf(component: ComponentName, profile: Profile) =
    "${component.flattenToShortString()}#${profile.serial}"

/** The component or package of a key ([keyOf]). */
internal fun nameOf(key: String) = key.substringBeforeLast('#')

/** The profile's serial in a key ([keyOf]), or null for a key without one. */
internal fun serialOf(key: String): Long? = key.substringAfterLast('#', "").toLongOrNull()
