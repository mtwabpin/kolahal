// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import android.app.Notification
import android.app.NotificationManager
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener.Companion.isWanted
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which notifications reach the log, the store and plugins, and which stay out of all three. */
class WantedNotificationTest {
    private fun wanted(
        own: Boolean = false,
        ongoing: Boolean = false,
        visibility: Int = Notification.VISIBILITY_PRIVATE,
        flags: Int = Notification.FLAG_AUTO_CANCEL,
        importance: Int? = NotificationManager.IMPORTANCE_DEFAULT,
        hasWords: Boolean = true,
    ) = isWanted(own, ongoing, visibility, flags, { importance }, { hasWords })

    @Test
    fun anOrdinaryOneIsWanted() {
        assertTrue(wanted())
        assertTrue(wanted(visibility = Notification.VISIBILITY_PUBLIC))
        assertTrue(wanted(importance = NotificationManager.IMPORTANCE_HIGH))
    }

    /** A bank's or an authenticator's: its app says it must not be shown. */
    @Test
    fun aSecretOneStaysOut() {
        assertFalse(wanted(visibility = Notification.VISIBILITY_SECRET))
        assertFalse(wanted(visibility = Notification.VISIBILITY_SECRET, importance = NotificationManager.IMPORTANCE_HIGH))
    }

    @Test
    fun kolahalsOwnAndOngoingOnesStayOut() {
        assertFalse(wanted(own = true))
        assertFalse(wanted(ongoing = true))
    }

    @Test
    fun servicesAndGroupSummariesStayOut() {
        assertFalse(wanted(flags = Notification.FLAG_FOREGROUND_SERVICE))
        assertFalse(wanted(flags = Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_AUTO_CANCEL))
    }

    /** A channel whose importance isn't known counts as an ordinary one. */
    @Test
    fun silentChannelsStayOut() {
        assertFalse(wanted(importance = NotificationManager.IMPORTANCE_LOW))
        assertFalse(wanted(importance = NotificationManager.IMPORTANCE_MIN))
        assertTrue(wanted(importance = null))
    }

    @Test
    fun oneWithoutWordsStaysOut() = assertFalse(wanted(hasWords = false))
}
