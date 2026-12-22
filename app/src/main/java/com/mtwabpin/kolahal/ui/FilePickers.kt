// LAST_UPDATED: [2026-12-22 Tue 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast

/**
 * Opens a file or folder picker: [launch] calls the launcher of its contract. A phone without a file picker
 * (Android's Files app disabled or left out) says so instead of stopping Kolahal. Every picker opens
 * through here, but 2FA's, whose page says it itself (`FilePickerLaunchTest` checks). Returns whether it opened: no result comes when it didn't.
 */
internal fun launchPicker(context: Context, launch: () -> Unit): Boolean =
    try {
        launch()
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "This phone has no file picker", Toast.LENGTH_LONG).show()
        false
    }
