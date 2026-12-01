/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.usage

import android.content.Context
import com.mtwabpin.kolahal.apps.AppNames

/**
 * Where the Usage screen (`gui usage`) reads Android's buckets from: [AndroidBucketSource] on a
 * phone, and a test's own rows in UsageScreenTest, so the screen can be tried without the
 * emulator's real usage.
 */
interface BucketSource {
    /** Whether Kolahal has usage access. Asked again each time the screen comes back. */
    fun granted(): Boolean

    /** Every row Android keeps for [level], from the oldest bucket to now. Called off the main thread. */
    fun read(level: UsageLevels.Level): AndroidBuckets.Read

    /** Android's own name for [pkg] (not a name given with `rename`), or null when it has none. Called off the main thread. */
    fun name(pkg: String): String?
}

/** [BucketSource] over Android's UsageStatsManager ([UsageLevels.query]), in the personal profile. */
class AndroidBucketSource(context: Context) : BucketSource {
    private val context = context.applicationContext

    override fun granted(): Boolean = UsageAccess.granted(context)

    /** From 0: whatever Android still keeps, which differs by phone ([UsageLevels.Level.lookBackDays] are a guess). */
    override fun read(level: UsageLevels.Level): AndroidBuckets.Read =
        UsageLevels(context).query(level, 0, System.currentTimeMillis())

    override fun name(pkg: String): String? = AppNames.android(context, pkg)
}
