// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager

/**
 * How long something with a button stays before it goes by itself (Undo, a list left open): [ms], or longer where
 * the phone's Accessibility settings ask for more time to take action. Material's snackbars do this by themselves.
 * Android 9 has no such setting.
 */
fun timeToAct(context: Context, ms: Long): Long {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ms
    val manager = context.getSystemService(AccessibilityManager::class.java) ?: return ms
    val flags = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
    return maxOf(ms, manager.getRecommendedTimeoutMillis(ms.toInt(), flags).toLong())
}
