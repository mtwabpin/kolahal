// LAST_UPDATED: [2026-12-24 Thu 16:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.unit.Density

/**
 * Where a plugin page's last card [card] ends, in dp from the window's top, or null while it isn't drawn. A list is
 * several items ([pageList]): its last one drawn counts, and it is null while its last row, of [rows], isn't there.
 */
internal fun SemanticsNodeInteractionsProvider.pageEndDp(card: Int, rows: Int, density: Density): Float? {
    val tag = pageCardTag(card)
    val parts = onAllNodes(
        SemanticsMatcher("part of card $card") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.let { it == tag || it.startsWith("$tag-") } == true
        },
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
    val last = if (rows > 1) pageRowTag(card, rows - 1) else null
    if (parts.isEmpty() || last != null && parts.none { it.config.getOrNull(SemanticsProperties.TestTag) == last }) return null
    return with(density) { parts.maxOf { it.positionInRoot.y + it.size.height }.toDp().value }
}
