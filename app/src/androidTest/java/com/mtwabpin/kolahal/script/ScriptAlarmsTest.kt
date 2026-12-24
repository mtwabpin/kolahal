// LAST_UPDATED: [2026-12-25 Fri 00:20]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A script's daily times are alarms: one fired runs the script, told which time it was, and sets the next. */
@RunWith(AndroidJUnit4::class)
class ScriptAlarmsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val name = "at${System.nanoTime() % 1_000_000}"

    /** The script alarms waiting: dumpsys also lists ones gone, in its histories further down. */
    private fun alarms() = shell("dumpsys alarm").substringBefore("Allow while idle history")
        .substringBefore("Removal history")
        .lines().filter { ScriptAlarms.ACTION in it }

    /** Makes [time] of the script [id] due, as when its moment has passed: an alarm runs only what is due ([DueTimes]). */
    private fun makeDue(id: Long, time: String) = Stores.DAILY_SCHEDULE.open(context).edit(commit = true) {
        val now = System.currentTimeMillis()
        val times = DueTimes.read(Stores.DAILY_SCHEDULE.open(context).getString("script:$id", null), now)
        putString("script:$id", DueTimes.write(times.map { if (it.time == time) DailyTime(time, now - 25 * 3_600_000L) else it }))
    }

    @After
    fun tearDown() {
        scripts.byName(name)?.let { ScriptScheduler.cancel(context, it.id); scripts.delete(it.id) }
        logs.recent(limit = 200).filter { it.source == name }.forEach { logs.delete(it.id) }
    }

    /** A timer waits for a network only when the script goes online: a battery log runs offline too. */
    @Test
    fun onlyAScriptThatGoesOnlineWaitsForANetwork() {
        val wm = androidx.work.WorkManager.getInstance(context)
        fun network(id: Long) = wm.getWorkInfosForUniqueWork("script-$id").get()
            .single().constraints.requiredNetworkType

        val script = scripts.create(name, ScriptLang.LUA, "log(device.battery())")
        scripts.setInterval(script.id, 60)
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        assertEquals(androidx.work.NetworkType.NOT_REQUIRED, network(script.id))

        scripts.saveCode(script.id, "log(http.get(\"https://example.com\").status)")
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        assertEquals(androidx.work.NetworkType.CONNECTED, network(script.id))
    }

    @Test
    fun anAlarmRunsTheScriptAndSetsTheNextOne() {
        val script = scripts.create(
            name,
            ScriptLang.LUA,
            "-- @at 23:00, 07:00\nlog(\"ran at \" .. event.name .. \" \" .. event.time)"
        )
        scripts.setAtTimes(script.id, listOf("23:00", "07:00"))
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        // An alarm each.
        assertTrue(
            alarms().joinToString("\n"),
            alarms().any { "${script.id}/23:00" in it } && alarms().any { "${script.id}/07:00" in it })
        // As when it fires: the alarm is gone, and only the run can set the next one.
        ScriptAlarms.cancel(context, script.id, "23:00")
        makeDue(script.id, "23:00")
        assertTrue(alarms().none { "${script.id}/23:00" in it })

        context.sendBroadcast(
            Intent(context, ScriptAlarmReceiver::class.java)
                .setAction("${ScriptAlarms.ACTION}/${script.id}/23:00")
                .putExtra(ScriptAlarms.EXTRA_ID, script.id)
                .putExtra(ScriptAlarms.EXTRA_TIME, "23:00")
        )
        val until = System.currentTimeMillis() + 15_000
        var ran: String? = null
        while (ran == null && System.currentTimeMillis() < until) {
            Thread.sleep(200)
            ran = logs.recent(limit = 200)
                .firstOrNull { it.source == name }?.text?.let(StyledText::plain)
        }
        assertEquals("ran at at 23:00", ran)
        // The next one is set again.
        val deadline = System.currentTimeMillis() + 5_000
        while (alarms().none { "${script.id}/23:00" in it } && System.currentTimeMillis() < deadline) Thread.sleep(
            100
        )
        assertTrue(alarms().joinToString("\n"), alarms().any { "${script.id}/23:00" in it })
    }

    /** A script that goes online, at its daily time with a network up: it runs, and its request reaches the server. */
    @Test
    fun aScriptThatGoesOnlineRunsAtItsTime() {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        assumeTrue(
            "no network",
            cm.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        )
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                client.use { c ->
                    val reader = c.getInputStream().bufferedReader()
                    while (reader.readLine()?.isNotEmpty() == true) Unit
                    c.getOutputStream()
                        .write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\npong".toByteArray())
                }
            }
        }
        try {
            val script = scripts.create(
                name,
                ScriptLang.LUA,
                "-- @uses internet\nlocal r = http.get('http://127.0.0.1:${server.localPort}/')\nlog('got ' .. r.body .. ' at ' .. event.time)"
            )
            scripts.setAtTimes(script.id, listOf("21:15"))
            // As the app does when the times are set: the tear-down then knows the alarm to cancel.
            ScriptScheduler.sync(context, scripts.byId(script.id)!!)
            makeDue(script.id, "21:15")
            context.sendBroadcast(
                Intent(context, ScriptAlarmReceiver::class.java)
                    .setAction("${ScriptAlarms.ACTION}/${script.id}/21:15")
                    .putExtra(ScriptAlarms.EXTRA_ID, script.id)
                    .putExtra(ScriptAlarms.EXTRA_TIME, "21:15")
            )
            val until = System.currentTimeMillis() + 30_000
            var ran: String? = null
            while (ran == null && System.currentTimeMillis() < until) {
                Thread.sleep(200)
                ran = logs.recent(limit = 200).firstOrNull { it.source == name }?.text?.let(
                    StyledText::plain
                )
            }
            assertEquals("got pong at 21:15", ran)
        } finally {
            server.close()
        }
    }

    /**
     * Home sets every alarm again while a daily time is due and its alarm is late. The run still comes, and only
     * once: the alarm that was late and the one set again both arrive.
     */
    @Test
    fun aTimeThatIsDueRunsOnceWhenAlarmsAreSetAgain() {
        val script = scripts.create(name, ScriptLang.LUA, "log('ran at ' .. event.time)")
        scripts.setAtTimes(script.id, listOf("21:15"))
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        makeDue(script.id, "21:15")
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        repeat(2) {
            context.sendBroadcast(
                Intent(context, ScriptAlarmReceiver::class.java)
                    .setAction("${ScriptAlarms.ACTION}/${script.id}/21:15")
                    .putExtra(ScriptAlarms.EXTRA_ID, script.id)
                    .putExtra(ScriptAlarms.EXTRA_TIME, "21:15")
            )
        }
        fun ran() = logs.recent(limit = 200).filter { it.source == name }.map { StyledText.plain(it.text) }
        waitUntil("it didn't run", 30_000) { ran().isNotEmpty() }
        holdsFor(5_000, every = 250) { assertEquals(listOf("ran at 21:15"), ran()) }
    }

    /** A run that has waited for a network since an earlier day gives way to today's, so they don't all run at once later. */
    @Test
    fun aRunLeftFromAnEarlierDayGivesWay() {
        val wm = androidx.work.WorkManager.getInstance(context)
        val script = scripts.create(name, ScriptLang.LUA, "log('ran at ' .. event.time)")
        scripts.setAtTimes(script.id, listOf("21:15"))
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        // Yesterday's, still waiting: here for its delay, as the test's phone is online.
        val waiting = androidx.work.OneTimeWorkRequestBuilder<ScriptWorker>()
            .setInitialDelay(1, java.util.concurrent.TimeUnit.HOURS).build()
        wm.enqueueUniqueWork(
            ScriptScheduler.dailyQueue(script.id, "21:15"),
            androidx.work.ExistingWorkPolicy.REPLACE,
            waiting
        ).result.get()
        makeDue(script.id, "21:15")
        context.sendBroadcast(
            Intent(context, ScriptAlarmReceiver::class.java)
                .setAction("${ScriptAlarms.ACTION}/${script.id}/21:15")
                .putExtra(ScriptAlarms.EXTRA_ID, script.id)
                .putExtra(ScriptAlarms.EXTRA_TIME, "21:15")
        )
        waitUntil("today's didn't run", 30_000) { logs.recent(limit = 200).any { it.source == name } }
        assertEquals(androidx.work.WorkInfo.State.CANCELLED, wm.getWorkInfoById(waiting.id).get()?.state)
    }

    @Test
    fun switchedOffItsAlarmsGo() {
        val script = scripts.create(name, ScriptLang.LUA, "log(\"x\")")
        scripts.setAtTimes(script.id, listOf("06:15"))
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        assertTrue(alarms().any { "${script.id}/06:15" in it })
        scripts.setEnabled(script.id, false)
        ScriptScheduler.sync(context, scripts.byId(script.id)!!)
        assertTrue(alarms().none { "${script.id}/06:15" in it })
    }
}
