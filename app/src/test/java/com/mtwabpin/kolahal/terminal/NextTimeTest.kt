// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.notifications.NotifFormat
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which lines Next time… is for, and what its sheet opens with. */
class NextTimeTest {
    private val notif = KolahalNotificationListener.CTX_KEY to "0|x"
    private val app = LogContext.PKG to "com.example.rides"

    private fun entry(text: String, vararg ctx: Pair<String, String?>, id: Long = 1) =
        LogEntry(id, 0, LogKind.SCRIPT, "Rides", text, LogContext.of(*ctx))

    @Test
    fun itIsForNotificationsOnly() {
        assertTrue(NextTime.offered(entry("Your driver", app, notif)))
        assertFalse("a feed's line", NextTime.offered(entry("A story", LogContext.URL to "https://example.com/a")))
        assertFalse("an app's line", NextTime.offered(entry("Rides", app)))
        assertFalse("no app", NextTime.offered(entry("Your driver", notif)))
        assertFalse("a row that isn't in the log", NextTime.offered(entry("Your driver", app, notif, id = -1)))
    }

    @Test
    fun theTitleIsTheWords() {
        val line = entry(NotifFormat.line("Your driver is arriving", "Grey car, 2 minutes away"), app, notif)
        val draft = NextTime.draft(line, "Rides")
        assertEquals(RuleKind.NOTIFICATION, draft.kind)
        assertEquals(RuleApp("com.example.rides", "Rides"), draft.app)
        assertEquals("Your driver is arriving", draft.words)
        assertEquals("Your driver is arriving", draft.about)
        assertTrue(draft.next)
        assertEquals("", draft.run)
    }

    /** Without a title, the text. A line cut short has a "…" of Kolahal's, which no notification has. */
    @Test
    fun aLineWithoutATitleOrCutShort() {
        assertEquals("Grey car", NextTime.title(entry(NotifFormat.line(null, "Grey car"), app, notif)))
        val long = NextTime.title(entry(NotifFormat.line("word ".repeat(100), null), app, notif))
        assertTrue(long, long.endsWith("word") && long.length < NotifFormat.MAX_LINE)
    }
}
