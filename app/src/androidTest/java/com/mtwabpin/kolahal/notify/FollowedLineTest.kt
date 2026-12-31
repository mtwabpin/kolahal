// REVIEWED: no
package com.mtwabpin.kolahal.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.script.LineFollower
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `follow` on a phone: the notification that shows a plugin's status line, how it follows the line, and each way it ends.
 * [com.mtwabpin.kolahal.script.FollowRulesTest] has the rules without a phone.
 */
@RunWith(AndroidJUnit4::class)
class FollowedLineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val follower = LineFollower.get(context)
    private val commands = CommandRunner(context)

    @get:Rule
    val logLines = LogLinesSince()

    @Before
    fun setUp() {
        // Not taken back after: Android stops an app whose permission is revoked.
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        Notifier.createChannels(context)
        follower.stop()
    }

    @After
    fun tearDown() {
        follower.stop()
        scripts.all().filter { it.name.startsWith("fl-") }.forEach { scripts.delete(it.id) }
    }

    private fun shown(): StatusBarNotification? =
        nm.activeNotifications.firstOrNull { it.tag == Notifier.CHANNEL_FOLLOWED && it.id == FollowedNotification.ID }

    private fun Notification.text(key: String) = extras.getCharSequence(key)?.toString()

    private fun showsTitle(title: String) =
        waitUntil("the notification shows $title") { shown()?.notification?.text(Notification.EXTRA_TITLE) == title }

    /** A plugin that can set a line, and does nothing when it runs. */
    private fun plugin(name: String, code: String = "if args[1] == 'never' then status('x') end"): Script =
        scripts.create(name, ScriptLang.LUA, code)

    private fun line(name: String, text: String?, refresh: Int? = null, progress: Float? = null) =
        StatusLines.set(context, name, text, text?.let { StatusLines.encodeExtras(progress, refresh) })

    private fun said(start: String): String? =
        logs.recent(100, afterId = logLines.start).firstOrNull { it.kind == LogKind.INFO && it.text.startsWith(start) }?.text

    private fun gone() = waitUntil("the notification is gone") { shown() == null }

    @Test
    fun theNotificationHoldsTheLine() {
        plugin("fl-football")
        line("fl-football", "ARS 2–1 CHE · 67'", progress = 0.7f)
        assertEquals("Following fl-football\n'unfollow' stops it", commands.run("follow fl-football").first())
        val n = waitForValue("the notification") { shown() }.notification
        assertEquals(Notifier.CHANNEL_FOLLOWED, n.channelId)
        assertEquals("ARS 2–1 CHE", n.text(Notification.EXTRA_TITLE))
        assertEquals("67'", n.text(Notification.EXTRA_TEXT))
        assertEquals("fl-football", n.text(Notification.EXTRA_SUB_TEXT))
        assertEquals("2-1", NotificationCompat.getShortCriticalText(n))
        assertTrue(NotificationCompat.isRequestPromotedOngoing(n))
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(Notification.CATEGORY_PROGRESS, n.category)
        assertEquals(listOf("Refresh", "Stop following"), n.actions.map { it.title.toString() })
        assertNotNull(n.contentIntent)
        assertNotNull(n.deleteIntent)
        // A lock screen that hides private notifications gets the plugin's name and nothing of the line.
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertEquals("fl-football", n.publicVersion.text(Notification.EXTRA_TITLE))
        assertNull(n.publicVersion.text(Notification.EXTRA_TEXT))
        assertNull(NotificationCompat.getShortCriticalText(n.publicVersion))
    }

    /** Each change of the line shows, a new name of the plugin keeps it, and `unfollow` takes it away without another line. */
    @Test
    fun itFollowsTheLineUntilUnfollow() {
        val s = plugin("fl-one")
        line("fl-one", "one")
        commands.run("follow fl-one")
        showsTitle("one")
        line("fl-one", "two")
        showsTitle("two")
        scripts.rename(s.id, "fl-renamed")
        waitUntil("its new name") { shown()?.notification?.text(Notification.EXTRA_SUB_TEXT) == "fl-renamed" }
        assertTrue(commands.run("follow").single().startsWith("Following fl-renamed since "))

        assertEquals(listOf("Stopped following fl-renamed"), commands.run("unfollow"))
        gone()
        assertEquals(listOf("Nothing is followed"), commands.run("unfollow"))
        line("fl-renamed", "three")
        stays("nothing is posted again") { shown() == null }
    }

    /** One at a time: the one before stops, and the answer says so. */
    @Test
    fun anotherTakesItsPlace() {
        for (name in listOf("fl-one", "fl-two")) {
            plugin(name)
            line(name, "$name line")
        }
        commands.run("follow fl-one")
        val said = commands.lines("follow fl-two").first()
        assertEquals("Following fl-two\nStopped following fl-one\n'unfollow' stops it", said.text)
        // Copy gives the command, here and where `follow` says what is followed.
        assertEquals("unfollow", said.ctx.values[LogContext.COPY])
        assertEquals("unfollow", commands.lines("follow").first().ctx.values[LogContext.COPY])
        showsTitle("fl-two line")
    }

    /** A match is over: its line is set without refreshes. The log keeps the result. */
    @Test
    fun itEndsWhenTheLineAsksForNoMoreRefreshes() {
        plugin("fl-football")
        line("fl-football", "Rovers 2 - 1 City", refresh = 30)
        assertEquals("Following fl-football\nRefreshes every minute\n'unfollow' stops it", commands.run("follow fl-football").first())
        line("fl-football", "Rovers 3 - 1 City")
        gone()
        assertEquals("fl-football ended: Rovers 3 - 1 City\nStopped following", waitForValue("the log's line") { said("fl-football ended") })
        assertNull(follower.followed.value)
    }

    @Test
    fun itEndsWhenTheLineIsCleared() {
        plugin("fl-one")
        line("fl-one", "one")
        commands.run("follow fl-one")
        line("fl-one", null)
        gone()
        assertEquals("fl-one ended: one\nStopped following", waitForValue("the log's line") { said("fl-one ended") })
    }

    /** A plugin that says "Checking…" while it works is still followed when it has its answer. */
    @Test
    fun itWaitsForTheRunThatChangedTheLine() {
        val s = plugin("fl-slow", "status('Checking…') sleep(0.004) status('done', { refresh = 60 })")
        line("fl-slow", "before", refresh = 60)
        commands.run("follow fl-slow")
        showsTitle("before")
        ScriptScheduler.refreshPinned(context, s)
        showsTitle("done")
        assertNotNull(follower.followed.value)
        assertNull(said("fl-slow ended"))
    }

    /** `unfollow` counts while the plugin's first run is still on its way. */
    @Test
    fun unfollowEndsAFollowThatWaits() {
        plugin("fl-late", "sleep(0.004) status('late')")
        commands.run("follow fl-late")
        assertEquals(listOf("Nothing is followed"), commands.run("unfollow"))
        waitUntil("the run set its line", 30_000) { StatusLines.of(context, "fl-late") != null }
        stays("it isn't followed") { follower.followed.value == null && shown() == null }
    }

    /** Off and deleted clear the line too, but the log gives the plugin as the reason. */
    @Test
    fun itEndsWithThePlugin() {
        val off = plugin("fl-off")
        line("fl-off", "one")
        commands.run("follow fl-off")
        scripts.setEnabled(off.id, false)
        gone()
        assertEquals("Stopped following fl-off\nThe plugin is off", waitForValue("the log's line") { said("Stopped following fl-off") })

        val deleted = plugin("fl-deleted")
        line("fl-deleted", "one")
        commands.run("follow fl-deleted")
        scripts.delete(deleted.id)
        gone()
        assertEquals("Stopped following fl-deleted\nThe plugin was deleted", waitForValue("the log's line") { said("Stopped following fl-deleted") })
    }

    /** Swiped away, or its Stop following: it stops, and the log says nothing. */
    @Test
    fun swipedAwayItStopsQuietly() {
        plugin("fl-one")
        line("fl-one", "one")
        for (action in listOf(FollowedReceiver.DISMISSED, FollowedReceiver.STOP)) {
            commands.run("follow fl-one")
            waitUntil("the notification") { shown() != null }
            context.sendBroadcast(Intent(context, FollowedReceiver::class.java).setAction(action))
            waitUntil("it stopped") { follower.followed.value == null }
            gone()
        }
        assertNull(said("Stopped following"))
    }

    /** With no line yet, the plugin runs once: the line it sets then is followed. */
    @Test
    fun withoutALineThePluginRunsOnce() {
        plugin("fl-sets", "status('set by a run')")
        commands.later("follow fl-sets") { it.any { line -> line.startsWith("Following fl-sets") } }
        showsTitle("set by a run")
        follower.stop()

        plugin("fl-none")
        val said = commands.later("follow fl-none") { it.isNotEmpty() }
        assertEquals("fl-none has no line to follow\nIt set no status line when it ran", said.first())
        assertNull(follower.followed.value)
    }

    /** What can't be followed says why, and leaves nothing followed. */
    @Test
    fun whatCantBeFollowedSaysWhy() {
        plugin("fl-never", "return 1")
        assertEquals(listOf("fl-never has no line to follow\nPlugins set one with status(text)"), commands.run("follow fl-never"))
        assertEquals(listOf("No plugin named 'fl-gone'\n'plugin ls' lists them"), commands.run("follow fl-gone"))
        assertTrue(commands.run("follow").single().startsWith("Nothing is followed\n"))
        assertNull(follower.followed.value)
    }

    /** The notification's Refresh runs the plugin, as a pinned line's refresh does. */
    @Test
    fun refreshRunsThePlugin() {
        plugin("fl-again", "if event and event.name == 'refresh' then status('fresh') end")
        line("fl-again", "old")
        commands.run("follow fl-again")
        showsTitle("old")
        context.sendBroadcast(Intent(context, FollowedReceiver::class.java).setAction(FollowedReceiver.REFRESH))
        waitUntil("the plugin's new line", 30_000) { shown()?.notification?.text(Notification.EXTRA_TITLE) == "fresh" }
    }
}
