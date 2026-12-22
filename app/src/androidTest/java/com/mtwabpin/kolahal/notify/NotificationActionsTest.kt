// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.notify

import android.app.NotificationManager
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The buttons of a plugin's notification: each runs the plugin with its own args while it is on, and takes the notification away. */
@RunWith(AndroidJUnit4::class)
class NotificationActionsTest {
    @get:Rule
    val logLines = LogLinesSince()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val nm = context.getSystemService(NotificationManager::class.java)

    @Before
    fun allow() {
        if (android.os.Build.VERSION.SDK_INT >= 33) shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
    }

    @After
    fun tidy() {
        shown()?.let { nm.cancel(it.tag, it.id) }
        scripts.all().filter { it.name == NAME }.forEach { scripts.delete(it.id) }
    }

    private fun shown(): StatusBarNotification? = nm.activeNotifications.firstOrNull { it.tag == NAME }
    private fun lines() = logs.recent(400, afterId = logLines.start).filter { it.source == NAME }.map { it.text }

    private fun plugin(): Script {
        val s = scripts.create(NAME, ScriptLang.LUA, "if event then log(event.name .. ' ' .. event.label .. ' ' .. argline) end")
        scripts.setEnabled(s.id, true)
        return scripts.byId(s.id)!!
    }

    private fun post(s: Script): StatusBarNotification {
        assertTrue(
            Notifier.post(
                context, NAME, "title", "body", url = null, plugin = NotificationActions.Plugin(s.id, s.name),
                buttons = listOf(NotificationActions.Button("Done", "done 12", null), NotificationActions.Button("Later", "later", null)),
            )
        )
        return waitForValue("it shows") { shown() }
    }

    @Test
    fun aButtonRunsThePluginAndTheNotificationGoes() {
        val actions = post(plugin()).notification.actions
        assertEquals(listOf("Done", "Later"), actions.map { it.title.toString() })
        assertNotEquals(actions[0].actionIntent, actions[1].actionIntent)
        assertTrue(android.os.Build.VERSION.SDK_INT < 31 || actions.all { it.actionIntent.isImmutable })
        actions[0].actionIntent.send()
        waitUntil("it ran with its own args", ms = 30_000) { "notification-action Done done 12" in lines() }
        waitUntil("the notification is gone") { shown() == null }
    }

    @Test
    fun aPluginThatIsOffDoesNotRun() {
        val s = plugin()
        val n = post(s)
        scripts.setEnabled(s.id, false)
        n.notification.actions[0].actionIntent.send()
        waitUntil("the notification is gone") { shown() == null }
        stays("it doesn't run") { lines().isEmpty() }
    }

    private companion object {
        const val NAME = "kn-buttons"
    }
}
