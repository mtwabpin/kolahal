// LAST_UPDATED: [2026-12-02 Wed 01:59]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import android.app.usage.UsageStatsManager
import android.content.Context
import com.mtwabpin.kolahal.apps.AppNames
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Event

/**
 * Where the Usage screen (`gui usage`) reads Android's buckets from: [AndroidBucketSource] on a
 * phone, and a test's own rows in UsageScreenTest, so the screen can be tried without the
 * emulator's real usage. Every read but [granted] is called off the main thread.
 */
interface BucketSource {
    /** Whether Kolahal has usage access. Asked again each time the screen comes back. */
    fun granted(): Boolean

    /** Every row Android keeps for [level], from the oldest bucket to now. */
    fun read(level: UsageLevels.Level): AndroidBuckets.Read

    /** Android's own name for [pkg] (not a name given with `rename`), or null when it has none. */
    fun name(pkg: String): String?

    /** The time of the oldest event in Android's event log, or null when it has none: how far opens and the timeline reach back. */
    fun oldestEvent(): Long?

    /** Android's usage events in [from, until), of the kinds [AppSessions] reads, in time order. */
    fun events(from: Long, until: Long): List<Event>

    /** The data [pkg] used in [from, until), on mobile and Wi-Fi. */
    fun data(pkg: String, from: Long, until: Long): DataUsage.Used

    /** [pkg]'s size now: the app, its data and its cache; null when Android doesn't tell. */
    fun storage(pkg: String): StorageUsage.AppSize?

    /** Whether Android marks [pkg] inactive now (`isAppInactive`); null when it can't be asked. */
    fun inactive(pkg: String): Boolean?
}

/** [BucketSource] over Android's UsageStatsManager ([UsageLevels.query]), in the personal profile. */
class AndroidBucketSource(context: Context) : BucketSource {
    private val context = context.applicationContext

    override fun granted(): Boolean = UsageAccess.granted(context)

    /** From 0: whatever Android still keeps, which differs by phone ([UsageLevels.Level.lookBackDays] are a guess). */
    override fun read(level: UsageLevels.Level): AndroidBuckets.Read =
        UsageLevels(context).query(level, 0, System.currentTimeMillis())

    override fun name(pkg: String): String? = AppNames.android(context, pkg)

    override fun oldestEvent(): Long? = UsageHistory.oldestEvent(context)

    override fun events(from: Long, until: Long): List<Event> = AppUsage(context).events(from, until)

    /** By the app's user id; [DataUsage.Used] with nothing known when Android doesn't know the package. */
    override fun data(pkg: String, from: Long, until: Long): DataUsage.Used {
        val uid = runCatching { context.packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()
            ?: return DataUsage.Used(null, null)
        return DataUsage(context).ofUid(uid, from, until)
    }

    override fun storage(pkg: String): StorageUsage.AppSize? = StorageUsage(context).sizes(listOf(pkg)).firstOrNull()

    override fun inactive(pkg: String): Boolean? = runCatching {
        context.getSystemService(UsageStatsManager::class.java).isAppInactive(pkg)
    }.getOrNull()
}
