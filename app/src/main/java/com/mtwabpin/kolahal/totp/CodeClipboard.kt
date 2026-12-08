// LAST_UPDATED: [2026-12-09 Wed 02:44]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

/**
 * Copies a 2FA code, marked sensitive, so the keyboard's clipboard preview and history hide it.
 * Android 13 and newer read the mark (ClipDescription.EXTRA_IS_SENSITIVE), and some keyboards read it
 * before that; on Android 12 and older, a keyboard that ignores it keeps the code in its history.
 * The log's own copy marks a sensitive line the same way, and scripts never read a clip with the
 * mark ([com.mtwabpin.kolahal.script.HostApi.clipboardGet]).
 *
 * The clear after [CLEAR_AFTER_MS] can miss: when another app is in front then, the clipboard can't
 * be read, and the 2FA window tries again only when it has the focus again, not when home has it.
 * By then the code has expired.
 */
object CodeClipboard {
    /** The clip's label, which [clearIfSame] checks too. */
    private const val LABEL = "2FA code"

    /** How long a copied code stays on the clipboard before the 2FA screen clears it ([clearIfSame]). */
    const val CLEAR_AFTER_MS = 45_000L

    /** Copies [code]. False when the clipboard refused it. */
    fun copy(context: Context, code: String): Boolean = runCatching {
        val clip = ClipData.newPlainText(LABEL, code)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip) ?: error("no clipboard")
    }.isSuccess

    /**
     * Clears the clipboard when it still holds [code] as [copy] put it there. What it says:
     * - [Clear.CLEARED]: it was the code, and it is gone.
     * - [Clear.OTHER]: the clipboard holds something else, someone else's clip, which stays.
     * - [Clear.UNSEEN]: nothing could be read. From Android 10 only the app whose window has the
     *   focus can read the clipboard; an empty clipboard reads the same. A caller in the background
     *   tries again when its window has the focus; one that has it can stop.
     */
    fun clearIfSame(context: Context, code: String): Clear = runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@runCatching Clear.UNSEEN
        val clip = clipboard.primaryClip ?: return@runCatching Clear.UNSEEN
        val ours = clip.description?.label?.toString() == LABEL && clip.itemCount == 1 &&
            clip.getItemAt(0)?.text?.toString() == code
        if (!ours) return@runCatching Clear.OTHER
        clipboard.clearPrimaryClip()
        Clear.CLEARED
    }.getOrDefault(Clear.UNSEEN)

    /** How [clearIfSame] went. */
    enum class Clear { CLEARED, OTHER, UNSEEN }
}
