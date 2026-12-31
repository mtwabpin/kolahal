// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

/** A backup's preference file goes in whole, or the restore stops and says so ([FullBackup.importPrefs]). */
class ImportPrefsTest {
    private val put = LinkedHashMap<String, Any?>()

    /** A preference file with [here] in it, whose write says [stores]. */
    private fun file(here: Map<String, Any?> = emptyMap(), stores: Boolean): SharedPreferences {
        lateinit var editor: SharedPreferences.Editor
        editor = proxy { name, args ->
            when (name) {
                "commit" -> stores
                "clear" -> editor.also { put.clear() }
                else -> editor.also { put[args[0] as String] = args[1] }
            }
        }
        return proxy { name, _ -> if (name == "edit") editor else here }
    }

    private inline fun <reified T> proxy(crossinline call: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args ?: emptyArray<Any?>())
        } as T

    @Test
    fun theFilesValuesGoIn() {
        FullBackup.importPrefs(
            file(mapOf("size" to 3, "kind" to true), stores = true),
            mapOf("theme" to mapOf("s" to "amber"), "size" to mapOf("i" to 5), "kind" to mapOf("s" to "of another kind")),
        )
        assertEquals(mapOf("theme" to "amber", "size" to 5), put)
    }

    /** A backup has nothing of a private space's apps, so a restore leaves this phone's as they are. */
    @Test
    fun aPrivateSpacesAppsKeepTheirLaunches() {
        val here = mapOf("launch:bank/.Main#11" to mapOf("s" to "3.0:9"), "launch:maps/.Main#0" to mapOf("s" to "1.0:9"))
        val backup = mapOf("launch:maps/.Main#0" to mapOf("s" to "7.0:5"))
        assertEquals(
            mapOf("launch:maps/.Main#0" to mapOf("s" to "7.0:5"), "launch:bank/.Main#11" to mapOf("s" to "3.0:9")),
            FullBackup.keepingPrivateApps(backup, here) { it == 11L },
        )
        assertEquals("no private space", backup, FullBackup.keepingPrivateApps(backup, here) { false })
    }

    /** On a full phone Android only answers false. The restore must not say that the settings came in. */
    @Test
    fun aWriteThatFailsStopsTheRestore() {
        assertThrows(IOException::class.java) {
            FullBackup.importPrefs(file(stores = false), mapOf("theme" to mapOf("s" to "amber")))
        }
    }
}
