// LAST_UPDATED: [2026-12-24 Thu 11:58]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.productivity.TodoTags

/**
 * Tags on feeds ([FeedInfo.tags]): what the Feeds window's picker shows of them, and the suggestions on
 * a feed's sheet. What makes a tag, how many a feed has and how the table keeps them are a todo's
 * rules ([TodoTags]). Pure.
 */
object FeedTags {
    /** The feeds of [feeds] tagged [tag], in their order; all of them for a null [tag]. */
    fun filter(feeds: List<FeedInfo>, tag: String?): List<FeedInfo> =
        if (tag == null) feeds else feeds.filter { tag in it.tags }

    /** Each tag on a feed of [feeds], in the order of the alphabet, with the unread items of the feeds that have it. */
    fun unreadCounts(feeds: List<FeedInfo>): List<Pair<String, Int>> =
        TodoTags.inOrder(feeds.map { it.tags }).map { tag -> tag to filter(feeds, tag).sumOf { it.unread } }

    /** The tag the Feeds window shows ([wanted]), while a feed of [feeds] has it; else null, all of them. */
    fun shown(feeds: List<FeedInfo>, wanted: String?): String? = wanted?.takeIf { w -> feeds.any { w in it.tags } }

    /** The tags on [feeds], most used first: the order a feed's sheet offers them in. */
    fun byUse(feeds: List<FeedInfo>): List<String> = TodoTags.mostUsed(feeds.map { it.tags })
}
