// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * [content] laid out from left to right also in a right-to-left layout: for what reads that way in
 * every language, such as code, a table's columns and a chart's time. In a right-to-left layout a
 * sideways scroll starts at its right end, which is where a line of code ends, and a line's
 * brackets and semicolon jump to its other side.
 */
@Composable
internal fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
