// LAST_UPDATED: [2026-12-24 Thu 12:55]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.notifications.Notif
import com.mtwabpin.kolahal.notifications.NotifActions
import com.mtwabpin.kolahal.notifications.NotificationStore
import com.mtwabpin.kolahal.notifications.Replies
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * `reply` through real notifications with a reply box, posted by the test itself: the text reaches the app that
 * posted it, and only after an Enter. Kolahal leaves its own notifications out, so the test hands them to the
 * store as the listener does with another app's.
 */
@RunWith(AndroidJUnit4::class)
class ReplyCommandsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val logs = LogRepository.get(context)
    private val apps = AppRepository.get(context)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val before = NotificationStore.items.value
    private val action = "${context.packageName}.TEST_REPLY"

    @get:Rule
    val lab = LabOn(Lab.Feature.REPLY)

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val access = NotificationAccess()

    /** What the prompt was filled with, the last first. */
    private val filled = CopyOnWriteArrayList<String>()
    private val runner = CommandRunner(context, object : TerminalUiStub() {
        override fun fillPrompt(line: String) {
            filled.add(0, line)
        }
    })

    /** What the notifications' app got: which chat, and the text. */
    private val got = CopyOnWriteArrayList<Pair<String?, String?>>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            got += intent.getStringExtra("chat") to RemoteInput.getResultsFromIntent(intent)?.getCharSequence(BOX)?.toString()
        }
    }

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        apps.refresh()
        waitUntil("the profiles") { apps.apps.value.isNotEmpty() }
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reply test", NotificationManager.IMPORTANCE_LOW))
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        access.set(true)
        waitUntil("notification access", ms = 15_000) { KolahalNotificationListener.connected != null }
        // As it is bound, it puts what is showing in the store, on the main thread: only then is the store the test's.
        InstrumentationRegistry.getInstrumentation().runOnMainSync { NotificationStore.clear() }
    }

    @After
    fun tearDown() {
        context.unregisterReceiver(receiver)
        manager.deleteNotificationChannel(CHANNEL)
        NotificationStore.clear()
        before.asReversed().forEach { NotificationStore.put(it, null) }
    }

    /** The intent the reply box of [chat] fills. */
    private fun answer(chat: String, id: Int) = PendingIntent.getBroadcast(
        context, id, Intent(action).setPackage(context.packageName).putExtra("chat", chat),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    )

    /** Posts [sender]'s [text], in the chat [group] when it is one, and gives it to the store. Returns its key. */
    private fun post(id: Int, sender: String, text: String, group: String? = null): String {
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build())
            .setConversationTitle(group).setGroupConversation(group != null)
            .addMessage(text, System.currentTimeMillis(), Person.Builder().setName(sender).build())
        val reply = NotificationCompat.Action.Builder(0, "Reply", answer(group ?: sender, id))
            .addRemoteInput(RemoteInput.Builder(BOX).setLabel("Message").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build()
        manager.notify(
            TAG, id,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_email)
                .setStyle(style).addAction(reply).build(),
        )
        val sbn = waitForValue("the notification of $sender") {
            runCatching { KolahalNotificationListener.connected?.activeNotifications }.getOrNull()
                ?.firstOrNull { it.tag == TAG && it.id == id }
        }
        NotificationStore.put(
            Notif(sbn.key, sbn.packageName, apps.profileBySerial(serial)!!.serial, "Testchat", group ?: sender, text, sbn.postTime),
            null, NotifActions.of(sbn.notification),
        )
        return sbn.key
    }

    private val serial = context.getSystemService(android.os.UserManager::class.java)
        .getSerialNumberForUser(android.os.Process.myUserHandle())

    /** What [line] printed, entered in the prompt as the user does: [chat] is the one the prompt named. */
    private fun enter(line: String, chat: String? = Replies.meant(context, line, null)?.key): List<LogEntry> {
        val from = logs.maxId()
        runner.processor.run(line, chat = chat)
        return logs.recent(100, afterId = from).filter { it.kind != LogKind.COMMAND }
    }

    /** The number of [name]'s chat, of those that can be answered now. */
    private fun code(name: String) = Replies.targets(context).single { it.name == name }.code

    @Test
    fun anEnteredReplyReachesTheAppAndTheLogSaysWho() {
        post(1, "Llreply Sam", "Friday?")
        val said = enter("reply llreply sam Yes, Friday && Sunday | maybe").single()
        waitUntil("the reply") { got.isNotEmpty() }
        assertEquals(listOf("Llreply Sam" to "Yes, Friday && Sunday | maybe"), got.toList())
        assertEquals("Sent to Llreply Sam · Testchat", said.text.lines().first())
        assertTrue(said.text, "can't see whether it arrived" in said.text)
        assertEquals("1", said.ctx.values[LogContext.PERSONAL])
        assertEquals(emptyList<String>(), filled.toList())
    }

    /** While a lesson of `help learn` waits: your own Enter still sends, and nothing else does. */
    @Test
    fun aLessonNeitherSendsNorStopsAReply(): Unit = withLab(Lab.Feature.REPLY, Lab.Feature.LEARN) {
        val tips = Stores.TIPS.open(context)
        val learned = tips.getStringSet(LearnCommands.LEARNED, null)?.toSet()
        try {
            post(1, "Llreply Sam", "Friday?")
            enter("help learn cal")
            assertTrue(runner.run("reply Llreply Sam cal").single().startsWith("Not sent yet"))
            assertTrue(enter("cal && reply Llreply Sam cal").any { it.text.startsWith("Not sent yet") })
            assertEquals(LogKind.ERROR, enter("help learn reply").single().kind)
            stays("nothing sent") { got.isEmpty() }

            enter("reply Llreply Sam cal")
            waitUntil("the reply") { got.isNotEmpty() }
            assertEquals(listOf<Pair<String?, String?>>("Llreply Sam" to "cal"), got.toList())
            // The word in the message isn't the command the lesson waits for.
            assertEquals("cal", tips.getString(LearnCommands.CURRENT, null))
        } finally {
            tips.edit(commit = true) {
                remove(LearnCommands.CURRENT)
                putStringSet(LearnCommands.LEARNED, learned)
            }
        }
    }

    /** From an alias, a chain, a gesture, a button or Run again: it waits in the prompt. */
    @Test
    fun nothingIsSentWithoutTheUsersEnter() {
        post(1, "Llreply Sam", "Friday?")
        val line = "reply Llreply Sam Yes"
        assertTrue(runner.run(line).single().startsWith("Not sent yet"))
        assertEquals(line, filled.first())
        filled.clear()
        assertTrue(enter("echo llreply && $line").any { it.text.startsWith("Not sent yet") })
        assertEquals(line, filled.first())
        assertTrue(
            com.mtwabpin.kolahal.script.ScriptScheduler.sentByScript { enter(line) }.single().text.startsWith("A plugin can't"),
        )
        stays("nothing was sent") { got.isEmpty() }
    }

    /** Two of one name, the start of a name, a group and nobody: each asks or says so, and keeps the text. */
    @Test
    fun itAsksRatherThanGuess() {
        val sam = post(1, "Llreply Sam", "Friday?")
        val alex = post(2, "Llreply Alex", "Near the window")
        post(3, "Llreply Sam", "Photos", group = "Llfamily chat")
        val numbers = listOf("Llreply Alex", "Llreply Sam").associateWith(::code)
        val several = enter("reply llreply Yes")
        assertTrue(several.first().text.startsWith("Not sent: more than one fits"))
        assertEquals(
            numbers.map { (name, code) -> "reply $name#$code Yes" }.toSet(),
            several.drop(1).map { it.ctx.command }.toSet(),
        )
        assertEquals("reply llreply Yes", filled.first())
        NotificationStore.markRemoved(sam)
        // One left whose name starts so: the whole name goes in the prompt, for the next Enter.
        assertTrue(enter("reply llreply Yes").single().text.startsWith("Not sent yet"))
        assertEquals("reply Llreply Alex Yes", filled.first())
        // Sam wrote in the group too, which isn't reached by his name.
        NotificationStore.markRemoved(alex)
        assertEquals(LogKind.ERROR, enter("reply llreply sam Yes").single().kind)
        assertEquals("reply llreply sam Yes", filled.first())
        stays("nothing was sent") { got.isEmpty() }
        enter("reply llfamily chat Yes")
        waitUntil("the group's reply") { got.isNotEmpty() }
        assertEquals(listOf("Llfamily chat" to "Yes"), got.toList())
    }

    @Test
    fun aNotificationThatIsGoneSaysSoAndKeepsTheText() {
        val key = post(1, "Llreply Sam", "Friday?")
        val shown = NotificationStore.find(key)!!
        val own = NotificationStore.actions(key)
        manager.cancel(TAG, 1)
        // The listener hears of it too. The store is put back to how it is a moment before that.
        waitUntil("it goes") { NotificationStore.find(key)?.removed == true }
        NotificationStore.put(shown, null, own)
        val code = code("Llreply Sam")
        val said = enter("reply llreply sam Yes").single()
        assertEquals(LogKind.ERROR, said.kind)
        assertTrue(said.text, said.text.startsWith("Not sent: this chat's notification is gone"))
        assertEquals("reply Llreply Sam#$code Yes", filled.first())
        assertNull(NotificationStore.actions(key))
        assertTrue(Replies.targets(context).isEmpty())
    }

    @Test
    fun aCanceledReplyBoxSaysSoAndKeepsTheText() {
        post(1, "Llreply Sam", "Friday?")
        answer("Llreply Sam", 1).cancel()
        val code = code("Llreply Sam")
        val said = enter("reply llreply sam Yes").single()
        assertTrue(said.text, said.text.startsWith("Not sent: Testchat no longer takes the reply"))
        assertEquals("reply Llreply Sam#$code Yes", filled.first())
        assertTrue(got.isEmpty())
    }

    /** The prompt named one chat, and another of that name is there by the time the line runs. */
    @Test
    fun anotherChatOfTheSameNameIsNotSentTo() {
        val first = post(1, "Llreply Sam", "Friday?")
        NotificationStore.markRemoved(first)
        post(2, "Llreply Sam", "Who is this?")
        val code = code("Llreply Sam")
        assertTrue(enter("reply Llreply Sam Yes", chat = first).single().text.startsWith("Not sent yet"))
        assertEquals("reply Llreply Sam#$code Yes", filled.first())
        stays("nothing was sent") { got.isEmpty() }
    }

    /** A box that isn't a message's own: a search, a command for a lamp, or one of several. */
    @Test
    fun onlyAMessagesOneBoxIsAReply() {
        fun offers(meant: Int, category: String?, vararg boxes: String): Boolean {
            val action = NotificationCompat.Action.Builder(0, "Send", answer("Llreply Sam", 1)).setSemanticAction(meant)
            boxes.forEach { action.addRemoteInput(RemoteInput.Builder(it).setLabel(it).build()) }
            val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("Llreply Sam").setContentText("Friday?").setCategory(category).addAction(action.build()).build()
            return NotifActions.of(n)?.reply != null
        }
        val none = NotificationCompat.Action.SEMANTIC_ACTION_NONE
        val reply = NotificationCompat.Action.SEMANTIC_ACTION_REPLY
        assertTrue(offers(reply, null, BOX))
        assertTrue(offers(none, NotificationCompat.CATEGORY_MESSAGE, BOX))
        assertTrue(offers(none, NotificationCompat.CATEGORY_EMAIL, BOX))
        assertFalse(offers(none, null, BOX))
        assertFalse(offers(NotificationCompat.Action.SEMANTIC_ACTION_CALL, NotificationCompat.CATEGORY_MESSAGE, BOX))
        assertFalse(offers(reply, NotificationCompat.CATEGORY_MESSAGE, BOX, "room"))
    }

    /** `reply` alone lists who can be answered, the newest first; a tap puts the name in the prompt. */
    @Test
    fun aloneItListsWhoCanBeAnswered() {
        assertTrue(enter("reply").single().text.startsWith("No messages to answer"))
        post(1, "Llreply Sam", "Friday?")
        val key = post(2, "Llreply Alex", "Near the window")
        val listed = enter("reply")
        assertEquals(
            listOf("Llreply Alex · Testchat\nNear the window", "Llreply Sam · Testchat\nFriday?"), listed.map { it.text },
        )
        assertEquals("reply Llreply Alex#${code("Llreply Alex")} ", listed.first().ctx.command)
        assertEquals(key, listed.first().ctx.values[KolahalNotificationListener.CTX_KEY])
    }

    private companion object {
        const val CHANNEL = "llreply"
        const val TAG = "llreply"
        const val BOX = "text"
    }
}
