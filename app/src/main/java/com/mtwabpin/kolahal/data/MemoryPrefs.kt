// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.SharedPreferences

/**
 * Preferences without a file: empty when made, and gone with the process. The settings of the `:pictures` process are
 * in one ([Config]), so a plugin's pictures show the defaults and nothing there can change what the user has set.
 * Nobody listens there, so a listener isn't called.
 */
internal class MemoryPrefs : SharedPreferences {
    private val values = HashMap<String, Any?>()

    private inline fun <T> read(block: (Map<String, Any?>) -> T): T = synchronized(values) { block(values) }

    override fun getAll(): MutableMap<String, *> = read { HashMap(it) }
    override fun getString(key: String?, defValue: String?): String? = read { it[key] as? String } ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        read { (it[key] as? Set<String>)?.toMutableSet() } ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = read { it[key] as? Int } ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = read { it[key] as? Long } ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = read { it[key] as? Float } ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = read { it[key] as? Boolean } ?: defValue
    override fun contains(key: String?): Boolean = read { it.containsKey(key) }
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clears = false

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null) changes[key] = value
            return this
        }

        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear(): SharedPreferences.Editor {
            clears = true
            return this
        }

        override fun commit(): Boolean {
            synchronized(values) {
                if (clears) values.clear()
                // A null takes the key away, as Android's own does.
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            }
            return true
        }

        override fun apply() {
            commit()
        }
    }
}
