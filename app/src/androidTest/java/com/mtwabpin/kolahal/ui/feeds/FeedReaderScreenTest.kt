// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.mtwabpin.kolahal.feeds.Feed
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.ui.EMPTY_PICTURE_TAG
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Feeds window (`gui feeds`): every feed's items together, the feed picker and Unread, All and
 * Saved in the row at the bottom, Mark all read with Undo and the actions in the title row, and the
 * rows a feed's page had. Feeds here point at this phone itself (127.0.0.1, a port nothing listens
 * on), and their items are stored directly, so nothing is fetched from the internet. Mark all read
 * and Refresh are tried on a test feed picked alone, so the phone's own feeds are left as they are.
 */
@RunWith(AndroidJUnit4::class)
class FeedReaderScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val repo = FeedRepository.get(app)
    private var settings = 0

    @After
    fun tearDown() {
        val wm = WorkManager.getInstance(app)
        val mine = repo.all(withRemoved = true).filter { MARK in it.url }.map { it.id }
        // A fetch a pull started and still to run doesn't run after the test.
        mine.forEach { wm.cancelUniqueWork("feeds-now-$it").result.get() }
        wm.cancelUniqueWork("feeds-now-#$TAG").result.get()
        // Unsaved first, or removing would keep the saved items.
        mine.forEach { id -> repo.items(id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) } }
        mine.forEach { repo.remove(it) }
        FeedScheduler.sync(app)
    }

    /** A feed of the test's: fetched just now, with [unread] unread and [read] read items, item 1 the newest. */
    private fun feed(
        title: String,
        unread: Int = 0,
        read: Int = 0,
        fetched: Boolean = true,
        link: (Int) -> String? = { null }
    ): Feed {
        val f = repo.add("http://127.0.0.1:9/$MARK/${System.nanoTime()}.xml", title)
        val total = unread + read
        if (total > 0) {
            val stored = repo.insertItems(
                f.id,
                (1..total).map { FeedRepository.NewItem("g$it", "$title $it", link(it), null, null) }
            )
            repo.markRead(stored.takeLast(read).map { it.id })
        }
        if (fetched) repo.recordFetch(f.id, "ok")
        return f
    }

    private fun show(asked: FeedPick? = null) {
        compose.setContent { FeedReaderScreen(asked, onClose = {}, onSettings = { settings++ }) }
    }

    /** Unread, All or Saved: the connected button that says [text], in the row at the bottom. */
    private fun filter(text: String) =
        compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag(FEED_BAR_TAG)))

    /** The feed picker, at the start of the row at the bottom. */
    private fun picker() = compose.onNodeWithTag(FEED_PICKER_TAG)

    /** The line of the feed picker's menu that names [title]. */
    private fun menuItem(title: String) = hasTestTag(FEED_MENU_ITEM_TAG) and hasText(title)

    /** Opens the feed picker's menu and picks [title] ([ALL_FEEDS] for every feed); the menu closes. */
    private fun pickFeed(title: String) {
        picker().performClick()
        compose.waitForNode(menuItem(title))
        compose.onNode(menuItem(title)).performClick()
        compose.waitFor("the menu closed") { compose.onAllNodes(hasTestTag(FEED_MENU_ITEM_TAG)).fetchSemanticsNodes().isEmpty() }
    }

    /** The feed picker says [title], and a screen reader reads it as "Feed: [title]". */
    private fun assertPicked(title: String) {
        picker().assert(hasText(title)).assert(hasContentDescription("Feed: $title"))
    }

    /** The feed picker says [tag] as `#tag`, and a screen reader reads it as "Tag: [tag]". */
    private fun assertTagPicked(tag: String) {
        picker().assert(hasText("#$tag")).assert(hasContentDescription("Tag: $tag"))
    }

    /** Alpha and Bravo, tagged [TAG] (Bravo [OTHER_TAG] too), and Charlie, with no tag: two unread and a read item each. */
    private fun taggedFeeds(): List<Feed> {
        val feeds = listOf("KR Alpha", "KR Bravo", "KR Charlie").map { feed(it, unread = 2, read = 1) }
        repo.changeTags(feeds[0].id, add = listOf(TAG))
        repo.changeTags(feeds[1].id, add = listOf(OTHER_TAG, TAG))
        return feeds
    }

    /** The item row titled [title], in the list. */
    private fun row(title: String) =
        compose.onNode(hasText(title) and hasClickAction() and hasAnyAncestor(hasTestTag("feed-items")))

    private fun top(title: String) = row(title).fetchSemanticsNode().boundsInRoot.top

    /** Every feed's items show together, newest first, each led by its feed's name. */
    @Test
    fun everyFeedsItemsShowTogetherNewestFirst() {
        feed("KR Alpha", unread = 2)
        feed("KR Bravo", unread = 1)
        show()
        compose.waitForText("KR Bravo 1")
        compose.waitForText("KR Alpha 1")
        // Bravo's item was stored last: it is the newest.
        assertTrue("the newest first", top("KR Bravo 1") < top("KR Alpha 1"))
        assertTrue("then the feed's own order", top("KR Alpha 1") < top("KR Alpha 2"))
        // The row reads its title, its feed and its age.
        val texts = row("KR Alpha 1").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertTrue(texts.toString(), "KR Alpha 1" in texts && "KR Alpha" in texts && texts.any { "now" in it })
    }

    /**
     * A feed picked in the feed picker's menu shows its items alone, with Unread kept; All feeds
     * shows every feed's again. The menu lists All feeds and each feed with its unread count.
     */
    @Test
    fun theFeedPickerShowsOneFeedAlone() {
        feed("KR Alpha", unread = 2)
        feed("KR Bravo", unread = 1)
        show()
        compose.waitForText("KR Alpha 1")
        assertPicked(ALL_FEEDS)
        picker().performClick()
        compose.waitForNode(menuItem(ALL_FEEDS))
        compose.onNode(menuItem("KR Alpha")).assert(hasText("2"))
        compose.onNode(menuItem("KR Bravo")).assert(hasText("1")).performClick()
        compose.waitFor("Alpha's items gone") {
            compose.onAllNodes(hasText("KR Alpha 1")).fetchSemanticsNodes().isEmpty()
        }
        row("KR Bravo 1").assertIsDisplayed()
        assertPicked("KR Bravo")
        filter("Unread").assertIsOn()
        pickFeed(ALL_FEEDS)
        compose.waitForText("KR Alpha 1")
        row("KR Bravo 1").assertIsDisplayed()
        assertPicked(ALL_FEEDS)
    }

    /**
     * With more feeds than the room above the row at the bottom, the feed picker's menu stays on the
     * screen and scrolls: the last feed can be reached and picked, and it is in view when the menu
     * opens again.
     */
    @Test
    fun aLongMenuOfFeedsScrollsToTheLast() {
        val titles = (1..30).map { "KR Many %02d".format(it) }
        titles.forEach { feed(it, unread = 1) }
        val last = titles.last()
        show()
        compose.waitForText("$last 1")
        picker().performClick()
        compose.waitForNode(menuItem(titles.first()))
        compose.onNode(menuItem(last)).assertIsNotDisplayed()
        compose.onNode(menuItem(last)).performScrollTo().assertIsDisplayed()
        compose.onNode(menuItem(last)).performClick()
        compose.waitFor("the menu closed") { compose.onAllNodes(hasTestTag(FEED_MENU_ITEM_TAG)).fetchSemanticsNodes().isEmpty() }
        assertPicked(last)
        compose.waitFor("only its items") { compose.onAllNodes(hasText("${titles.first()} 1")).fetchSemanticsNodes().isEmpty() }
        row("$last 1").assertIsDisplayed()
        // Opened again, the picked feed is in view without a scroll.
        picker().performClick()
        compose.waitForNode(menuItem(last))
        compose.waitFor("the picked feed in view") {
            runCatching { compose.onNode(menuItem(last)).assertIsDisplayed() }.isSuccess
        }
    }

    /**
     * With tags on the feeds, the picker's menu lists them between All feeds and the feeds, by the
     * alphabet, each with the unread items of its feeds; a screen reader reads the word tag.
     */
    @Test
    fun thePickerListsTheTags() {
        taggedFeeds()
        show()
        compose.waitForText("KR Alpha 1")
        picker().performClick()
        compose.waitForNode(menuItem("#$TAG"))
        compose.onNode(menuItem("#$TAG")).assert(hasText("4")).assert(hasContentDescription("Tag $TAG, 4 unread"))
        compose.onNode(menuItem("#$OTHER_TAG")).assert(hasText("2"))
        fun top(title: String) = compose.onNode(menuItem(title)).fetchSemanticsNode().boundsInRoot.top
        val tops = listOf(ALL_FEEDS, "#$OTHER_TAG", "#$TAG", "KR Alpha").map(::top)
        assertTrue("in order: $tops", tops.zipWithNext().all { (a, b) -> a < b })
        val least = with(compose.density) { 48.dp.toPx() }
        for (t in listOf("#$OTHER_TAG", "#$TAG")) {
            val height = compose.onNode(menuItem(t)).fetchSemanticsNode().touchBoundsInRoot.height
            assertTrue("$t: $height of $least px", height >= least - 1f)
        }
    }

    /** With no tag on any feed that is on, the menu is All feeds and the feeds. */
    @Test
    fun withoutTagsTheMenuHasNoGroupOfThem() {
        assumeTrue("no tags on the phone's own feeds", repo.all().all { it.tags.isEmpty() })
        feed("KR Alpha", unread = 1)
        val off = feed("KR Bravo", unread = 1)
        repo.changeTags(off.id, add = listOf(TAG))
        repo.setEnabled(off.id, false)
        show()
        compose.waitForText("KR Alpha 1")
        picker().performClick()
        compose.waitForNode(menuItem("KR Alpha"))
        compose.onAllNodes(hasTestTag(FEED_MENU_ITEM_TAG) and hasText("#", substring = true)).assertCountEquals(0)
    }

    /** A tag shows the items of the feeds that have it and are on, and no others, in Unread, All and Saved. */
    @Test
    fun aTagShowsItsFeedsInUnreadAllAndSaved() {
        val (a, b, c) = taggedFeeds()
        val off = feed("KR Delta", unread = 1)
        repo.changeTags(off.id, add = listOf(TAG))
        repo.setEnabled(off.id, false)
        for ((f, title) in listOf(b to "KR Bravo 3", c to "KR Charlie 1", off to "KR Delta 1")) {
            repo.setSaved(repo.items(feedId = f.id).single { it.title == title }.id, true)
        }
        show()
        compose.waitForText("KR Charlie 1")
        pickFeed("#$TAG")
        gone("KR Charlie 1")
        assertTagPicked(TAG)
        filter("Unread").assertIsOn()
        compose.waitForText("KR Alpha 1")
        row("KR Bravo 1").assertExists()
        compose.onAllNodes(hasText("KR Alpha 3")).assertCountEquals(0)

        filter("All").performClick()
        compose.waitForText("KR Alpha 3")
        assertTagPicked(TAG)
        compose.onAllNodes(hasText("KR Charlie 1")).assertCountEquals(0)
        compose.onAllNodes(hasText("KR Delta 1")).assertCountEquals(0)

        filter("Saved").performClick()
        gone("KR Alpha 1")
        compose.waitForText("KR Bravo 3")
        compose.onAllNodes(hasText("KR Charlie 1")).assertCountEquals(0)
        compose.onAllNodes(hasText("KR Delta 1")).assertCountEquals(0)

        // A feed picked in its place takes the tag off, and All feeds shows every feed's again.
        filter("Unread").performClick()
        pickFeed("KR Alpha")
        assertPicked("KR Alpha")
        gone("KR Bravo 1")
        pickFeed(ALL_FEEDS)
        compose.waitForText("KR Charlie 1")
        assertPicked(ALL_FEEDS)
        assertEquals(2, repo.unreadCount(a.id))
    }

    /** The search stays within the tag, and its line says so. */
    @Test
    fun theSearchStaysWithinTheTag() {
        val (a, _, c) = taggedFeeds()
        for (f in listOf(a, c)) {
            repo.insertItems(f.id, listOf(FeedRepository.NewItem("q1", "KR zqplum of ${f.title}", null, null, null)))
        }
        show()
        compose.waitForText("KR zqplum of KR Charlie")
        pickFeed("#$TAG")
        gone("KR zqplum of KR Charlie")
        openSearch()
        searchField().performTextInput("zqplum")
        gone("KR Bravo 1")
        row("KR zqplum of KR Alpha").assertIsDisplayed()
        compose.onAllNodes(hasText("KR zqplum of KR Charlie")).assertCountEquals(0)
        compose.waitForNode(hasTestTag(MATCH_COUNT_TAG) and hasText("1 item matches in #$TAG, Unread"))
    }

    /** Mark all read marks the tag's feeds that are on, and Undo brings just those back. */
    @Test
    fun markAllReadMarksTheTagsFeedsWithUndo() {
        val (a, b, c) = taggedFeeds()
        val off = feed("KR Delta", unread = 1)
        repo.changeTags(off.id, add = listOf(TAG))
        repo.setEnabled(off.id, false)
        show()
        compose.waitForText("KR Charlie 1")
        pickFeed("#$TAG")
        gone("KR Charlie 1")
        compose.onNodeWithContentDescription("Mark all read").assertIsEnabled().performClick()
        compose.waitForText("Marked 4 read")
        assertEquals(listOf(0, 0, 2, 1), listOf(a, b, c, off).map { repo.unreadCount(it.id) })
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("unread again") { repo.unreadCount(null, TAG) == 5 }
        assertEquals(listOf(2, 2, 2, 1), listOf(a, b, c, off).map { repo.unreadCount(it.id) })
    }

    /** Refresh fetches the feeds with the tag, and those alone. */
    @Test
    fun refreshFetchesTheTagsFeeds() {
        val (a, b, c) = taggedFeeds()
        val before = repo.all().first { it.id == c.id }.lastStatus
        show()
        compose.waitForText("KR Alpha 1")
        pickFeed("#$TAG")
        compose.onNode(hasContentDescription("Refresh") and hasClickAction()).performClick()
        val work = WorkManager.getInstance(app)
        compose.waitFor("a fetch of the tag", ms = 10_000) { work.getWorkInfosForUniqueWork("feeds-now-#$TAG").get().isNotEmpty() }
        compose.waitFor("the fetch done", ms = 30_000) { work.getWorkInfosForUniqueWork("feeds-now-#$TAG").get().all { it.state.isFinished } }
        // Nothing listens on the port: the ones fetched say so.
        for (f in listOf(a, b)) assertEquals(true, repo.all().first { it.id == f.id }.lastStatus?.startsWith("error"))
        assertEquals(before, repo.all().first { it.id == c.id }.lastStatus)
    }

    /** The tag picked is taken off its last feed, or that feed is turned off: the window shows All feeds. */
    @Test
    fun aTagNoFeedHasAnyMoreShowsAllFeeds() {
        val (a, b, _) = taggedFeeds()
        show()
        compose.waitForText("KR Charlie 1")
        pickFeed("#$TAG")
        gone("KR Charlie 1")
        repo.changeTags(a.id, remove = listOf(TAG))
        gone("KR Alpha 1")
        assertTagPicked(TAG)
        repo.setEnabled(b.id, false)
        compose.waitForText("KR Charlie 1")
        assertPicked(ALL_FEEDS)
    }

    /** At twice the font size on a narrow phone, a long tag stays within its part of the row, and its line in the menu can be picked. */
    @Test
    fun aLongTagFitsAtALargeFontSize() {
        val long = TAG + "-" + "a".repeat(com.mtwabpin.kolahal.productivity.TodoTags.MAX_LENGTH - TAG.length - 1)
        val f = feed("KR Alpha", unread = 1)
        feed("KR Bravo", unread = 1)
        repo.changeTags(f.id, add = listOf(long))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.width(360.dp)) { FeedReaderScreen(null, onClose = {}, onSettings = {}) }
            }
        }
        compose.waitForText("KR Bravo 1")
        pickFeed("#$long")
        gone("KR Bravo 1")
        assertTagPicked(long)
        val bar = compose.onNode(hasTestTag(FEED_BAR_TAG)).fetchSemanticsNode().boundsInRoot
        val saved = filter("Saved").fetchSemanticsNode().boundsInRoot
        assertTrue("$saved in $bar", saved.right <= bar.right && saved.width > 0)
        assertTrue(picker().fetchSemanticsNode().boundsInRoot.right <= filter("Unread").fetchSemanticsNode().boundsInRoot.left)
    }

    /** The picked tag is kept when the window is built again. */
    @Test
    fun thePickedTagSurvivesAWindowBuiltAgain() {
        taggedFeeds()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FeedReaderScreen(null, onClose = {}, onSettings = {}) }
        compose.waitForText("KR Charlie 1")
        pickFeed("#$TAG")
        gone("KR Charlie 1")
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForText("KR Alpha 1")
        assertTagPicked(TAG)
        compose.onAllNodes(hasText("KR Charlie 1")).assertCountEquals(0)
    }

    /** Unread is on at each open, All and Saved beside it; a screen reader reads each as "Show: Unread". */
    @Test
    fun unreadIsOnAtEachOpen() {
        feed("KR Alpha", unread = 2, read = 1)
        show()
        compose.waitForText("KR Alpha 1")
        filter("Unread").assertIsOn().assert(hasContentDescription("Show: Unread"))
        filter("All").assertIsOff().assert(hasContentDescription("Show: All"))
        filter("Saved").assertIsOff().assert(hasContentDescription("Show: Saved"))
    }

    /**
     * The feed and Unread, All or Saved pick independently: one feed with All shows its read and
     * unread items, and nobody else's; Unread then hides its read ones, and the feed stays picked.
     */
    @Test
    fun oneFeedWithAllShowsItsReadItems() {
        feed("KR Alpha", unread = 1, read = 1)
        feed("KR Bravo", unread = 1, read = 1)
        show()
        compose.waitForText("KR Alpha 1")
        pickFeed("KR Bravo")
        filter("All").performClick()
        compose.waitForText("KR Bravo 2")
        row("KR Bravo 1").assertIsDisplayed()
        compose.onAllNodes(hasText("KR Alpha 1")).assertCountEquals(0)
        compose.onAllNodes(hasText("KR Alpha 2")).assertCountEquals(0)
        assertPicked("KR Bravo")
        filter("All").assertIsOn()
        filter("Unread").performClick()
        gone("KR Bravo 2")
        assertPicked("KR Bravo")
    }

    /** Unread hides read items and says at the end how many; All shows them. */
    @Test
    fun unreadHidesReadItemsAndSaysHowMany() {
        val f = feed("KR Alpha", unread = 2, read = 1)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 2")
        compose.onAllNodes(hasText("KR Alpha 3")).assertCountEquals(0)
        compose.waitForText("All caught up · 1 read hidden")
        filter("All").performClick()
        compose.waitForText("KR Alpha 3")
        filter("All").assertIsOn()
        compose.onAllNodes(hasText("All caught up", substring = true)).assertCountEquals(0)
    }

    /** Unread, All and Saved keep the list on the page until the other one is read: it never goes blank. */
    @Test
    fun switchingKeepsTheListUntilTheOtherIsRead() {
        val f = feed("KR Alpha", unread = 2)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 2")
        compose.mainClock.autoAdvance = false
        filter("Saved").performClick()
        compose.mainClock.advanceTimeByFrame()
        // The tap's own frame: Saved is still being read, so Unread's rows are on the page.
        filter("Saved").assertIsOn()
        row("KR Alpha 1").assertExists()
        row("KR Alpha 2").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForText("Nothing saved")
        compose.waitFor("Unread's rows are gone") {
            compose.onAllNodes(hasText("KR Alpha 1")).fetchSemanticsNodes().isEmpty()
        }
    }

    /** With nothing unread, Unread says so, and how many read items it hides. */
    @Test
    fun nothingUnreadSaysAllCaughtUp() {
        val f = feed("KR Alpha", read = 2)
        show(FeedPick(f.id))
        compose.waitForText("All caught up")
        compose.onNodeWithText("2 read hidden").assertExists()
        compose.onAllNodes(hasText("KR Alpha 1")).assertCountEquals(0)
    }

    /**
     * An item read on the page stays where it is, read, so nothing moves under the thumb; it goes
     * once the filter changes. Mark all read leaves what it marked in place too.
     */
    @Test
    fun anItemReadOnThePageStaysUntilTheFilterChanges() {
        val f = feed("KR Alpha", unread = 3)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 3")
        val first = top("KR Alpha 1")
        markReadByAction("KR Alpha 1")
        compose.waitFor("read") { repo.unreadCount(f.id) == 2 }
        Thread.sleep(500)
        row("KR Alpha 1").assertIsDisplayed()
        assertEquals("in its place", first, top("KR Alpha 1"))
        filter("All").performClick()
        filter("Unread").performClick()
        compose.waitFor("gone once the filter changed") {
            compose.onAllNodes(hasText("KR Alpha 1")).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForText("All caught up · 1 read hidden")
        compose.onNodeWithContentDescription("Mark all read").performClick()
        compose.waitForText("Marked 2 read")
        Thread.sleep(500)
        row("KR Alpha 2").assertIsDisplayed()
        row("KR Alpha 3").assertIsDisplayed()
    }

    /** Marks the row titled [title] read by its screen reader action, as a swipe does. */
    private fun markReadByAction(title: String) = action(title, "Mark read")

    /**
     * Runs the screen reader action [label] of the row titled [title]. The action must be on the
     * row's own node, the clickable one a screen reader moves to, as Android reads it: unmerged, not
     * on a node around the row or inside it.
     */
    private fun action(title: String, label: String) {
        val node = compose.onNode(
            hasClickAction() and hasAnyDescendant(hasText(title)) and hasAnyAncestor(hasTestTag("feed-items")),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.CustomActions)?.firstOrNull { it.label == label }
        assertNotNull("$label on the row of $title", action)
        compose.runOnIdle { action!!.action() }
    }

    /** Opened on a feed (a feed's row on the Feeds tab), it is picked, Unread is kept, and only its items show. */
    @Test
    fun aFeedAskedForIsPicked() {
        feed("KR Alpha", unread = 1)
        val b = feed("KR Bravo", unread = 1)
        show(FeedPick(b.id))
        compose.waitForText("KR Bravo 1")
        assertPicked("KR Bravo")
        filter("Unread").assertIsOn()
        compose.onAllNodes(hasText("KR Alpha 1")).assertCountEquals(0)
    }

    /**
     * The feed picker's menu lists the feeds in the order given on the Feeds tab
     * ([FeedRepository.move]), after All feeds, not the order the feeds were added in, and follows it
     * when it changes.
     */
    @Test
    fun theMenuFollowsTheFeedsOrder() {
        val a = feed("KR Alpha", unread = 1)
        val b = feed("KR Bravo", unread = 1)
        val c = feed("KR Charlie", unread = 1)
        // The first feeds: Charlie, Alpha, Bravo.
        repo.move(c.id, 0)
        repo.move(a.id, 1)
        repo.move(b.id, 2)
        show()
        compose.waitForText("KR Charlie 1")

        /** Where the menu's line of [title] starts, down the menu. */
        fun at(title: String): Float = compose.onNode(menuItem(title)).fetchSemanticsNode().boundsInRoot.top

        /** Whether the menu's lines come in the order of [titles], down the menu. */
        fun inOrder(vararg titles: String) = titles.map { at(it) }.zipWithNext().all { (a, b) -> a < b }
        picker().performClick()
        compose.waitForNode(menuItem("KR Bravo"))
        assertTrue("All feeds, Charlie, Alpha, Bravo", inOrder(ALL_FEEDS, "KR Charlie", "KR Alpha", "KR Bravo"))
        // Alpha moved first: the open menu follows.
        repo.move(a.id, 0)
        compose.waitFor("All feeds, Alpha, Charlie, Bravo") { inOrder(ALL_FEEDS, "KR Alpha", "KR Charlie", "KR Bravo") }
    }

    /** A feed turned off isn't shown: not in the feed picker's menu, no items. */
    @Test
    fun aFeedTurnedOffIsNotShown() {
        feed("KR Alpha", unread = 1)
        val b = feed("KR Bravo", unread = 1)
        repo.setEnabled(b.id, false)
        show()
        compose.waitForText("KR Alpha 1")
        compose.onAllNodes(hasText("KR Bravo 1")).assertCountEquals(0)
        picker().performClick()
        compose.waitForNode(menuItem("KR Alpha"))
        compose.onAllNodes(menuItem("KR Bravo")).assertCountEquals(0)
    }

    /** Mark all read marks what is shown at once and says how many; Undo makes just those unread again. */
    @Test
    fun markAllReadMarksWhatIsShownWithUndo() {
        val a = feed("KR Alpha", unread = 2, read = 1)
        val b = feed("KR Bravo", unread = 1)
        show()
        compose.waitForText("KR Alpha 1")
        pickFeed("KR Alpha")
        compose.waitFor("Alpha alone") { compose.onAllNodes(hasText("KR Bravo 1")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Mark all read").assertIsEnabled().performClick()
        compose.waitForText("Marked 2 read")
        assertEquals(0, repo.unreadCount(a.id))
        // Another feed's items are left as they were.
        assertEquals(1, repo.unreadCount(b.id))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("unread again") { repo.unreadCount(a.id) == 2 }
        // The item that was read before stays read.
        assertTrue(repo.items(feedId = a.id).single { it.title == "KR Alpha 3" }.read)
    }

    /** With only the test's feeds, Mark all read on All marks every feed's items, with Undo. */
    @Test
    fun markAllReadOnAllMarksEveryFeed() {
        assumeTrue("no feeds of the phone's own", repo.all().isEmpty())
        val a = feed("KR Alpha", unread = 2)
        val b = feed("KR Bravo", unread = 1)
        show()
        compose.waitForText("KR Alpha 1")
        compose.onNodeWithContentDescription("Mark all read").performClick()
        compose.waitForText("Marked 3 read")
        assertEquals(0, repo.unreadCount(a.id) + repo.unreadCount(b.id))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("unread again") { repo.unreadCount(a.id) + repo.unreadCount(b.id) == 3 }
    }

    /**
     * The bottom is one row: the feed picker, then Unread, All and Saved, as tall as each other, filling
     * the row. Refresh, Mark all read and Settings are in the title row, after the title, in that
     * order. The list's last row scrolls clear of the bottom row.
     */
    @Test
    fun theBottomIsOneRow() {
        feed("KR Alpha", unread = 1)
        show()
        compose.waitForText("KR Alpha 1")
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        val chips = compose.onNode(hasTestTag(FEED_BAR_TAG)).fetchSemanticsNode().boundsInRoot
        assertTrue("the row in the lower part: $chips of $height", chips.top > height / 2)
        // Nothing under the row but the navigation bar: at most 48 dp of it.
        val navigation = with(compose.density) { 48.dp.toPx() }
        assertTrue("$chips at the bottom of $height", height - chips.bottom <= navigation)
        // The picker, then Unread, All and Saved: one line, one height, from the row's start to its end.
        val parts = listOf(picker().fetchSemanticsNode().boundsInRoot) +
            listOf("Unread", "All", "Saved").map { filter(it).fetchSemanticsNode().boundsInRoot }
        assertTrue("in order: $parts", parts.zipWithNext().all { (a, b) -> a.right <= b.left })
        assertTrue("one height: $parts", parts.all { kotlin.math.abs(it.height - parts[0].height) <= 1f })
        val side = with(compose.density) { 24.dp.toPx() }
        assertTrue("the row filled: $parts in $chips", parts.first().left - chips.left <= side && chips.right - parts.last().right <= side)
        val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        assertTrue(back.top < height / 4)
        val buttons = listOf("Refresh", "Mark all read", "Settings").map {
            compose.onNode(hasContentDescription(it) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        }
        for (b in buttons) {
            assertTrue("$b in the title row with $back", b.top < back.bottom && b.bottom > back.top)
            // After the title, at the row's end.
            assertTrue("$b at the end of the row", b.left > back.right + with(compose.density) { 96.dp.toPx() })
        }
        assertTrue("in order: $buttons", buttons.zipWithNext().all { (a, b) -> a.right <= b.left })
        // The list ends above the controls once it is scrolled to its end.
        val list = compose.onNode(hasTestTag("feed-items"))
        list.performTouchInput { swipeUp() }
        compose.waitForText(HINT)
        val hint = compose.onNodeWithText(HINT)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("$hint clear of $chips", hint.bottom <= chips.top)
    }

    /** A feed with a long name keeps the feed picker within its part of the row: its name ends in "…". */
    @Test
    fun aLongFeedNameFitsInThePicker() {
        val title = "KR " + "A long feed name ".repeat(10).trim()
        val f = feed(title, unread = 1)
        show(FeedPick(f.id))
        compose.waitForText("$title 1")
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        val bounds = picker().fetchSemanticsNode().boundsInRoot
        assertTrue("$bounds within half of $width", bounds.width < width / 2)
        // Unread, All and Saved stay on the screen beside it.
        assertTrue(filter("Saved").fetchSemanticsNode().boundsInRoot.right <= width)
    }

    /** Settings opens the Feeds tab ([FeedReaderScreen]'s onSettings), at once. */
    @Test
    fun settingsOpensTheFeedsTab() {
        feed("KR Alpha", unread = 1)
        show()
        compose.waitForText("KR Alpha 1")
        compose.onNode(hasContentDescription("Settings") and hasClickAction()).performClick()
        compose.waitFor("Settings asked for") { settings == 1 }
    }

    /** Pulling the list down refreshes what is shown: here, the picked feed. */
    @Test
    fun pullingDownRefreshesThePickedFeed() {
        val a = feed("KR Alpha", unread = 1)
        show(FeedPick(a.id))
        compose.waitForText("KR Alpha 1")
        compose.onNode(hasTestTag("feed-items")).performTouchInput { swipeDown() }
        compose.waitFor("a fetch of KR Alpha", ms = 10_000) {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork("feeds-now-${a.id}").get().isNotEmpty()
        }
        compose.waitFor("the fetch done", ms = 30_000) {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork("feeds-now-${a.id}").get().all { it.state.isFinished }
        }
    }

    private fun px(dp: Dp) = with(compose.density) { dp.toPx() }

    /** The list's area on the screen. */
    private fun area() = compose.onNode(hasTestTag("feed-items")).fetchSemanticsNode().boundsInRoot

    /** The fetches asked for the feed [id] ("feeds-now-…"), as a pull to refresh asks for them. */
    private fun fetches(id: Long) = WorkManager.getInstance(app).getWorkInfosForUniqueWork("feeds-now-$id").get()

    /**
     * Drags the list by [dy] pixels, down when more than 0, slowly, and holds still before lifting so
     * nothing flings. The touch slop is added: the list is dragged by [dy]. A drag down starts in the
     * room above the first item, one up low in the list, clear of the bottom row.
     */
    private fun dragList(dy: Float) {
        compose.onNode(hasTestTag("feed-items")).performTouchInput {
            val way = dy + kotlin.math.sign(dy) * viewConfiguration.touchSlop
            val steps = (kotlin.math.abs(way) / 8.dp.toPx()).toInt().coerceAtLeast(1)
            down(Offset(centerX, if (dy > 0) 4.dp.toPx() else height * 0.7f))
            repeat(steps) { moveBy(Offset(0f, way / steps)) }
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
    }

    /**
     * The list rests with its first item at the top. A drag down at the top brings it down with the
     * finger until the first item's top is at the middle of the list's area, and no further; it
     * stays there. A drag up takes it back to the top. Unread, All or Saved puts it back at the top too.
     */
    @Test
    fun aDragDownBringsTheListToTheMiddle() {
        val f = feed("KR India", unread = 3)
        show(FeedPick(f.id))
        compose.waitForText("KR India 3")
        val area = area()
        val rest = top("KR India 1")
        assertEquals("at the top when the page opens", area.top + px(8.dp), rest, 2f)
        val middle = area.top + area.height / 2
        // Past the middle, short of a refresh: the first item stops at the middle.
        dragList(middle - rest + px(60.dp))
        assertEquals("at the middle", middle, top("KR India 1"), 2f)
        Thread.sleep(500)
        assertEquals("it stays", middle, top("KR India 1"), 2f)
        assertTrue("no refresh", fetches(f.id).isEmpty())
        // The rows under it came down with it.
        assertTrue("the order kept", top("KR India 1") < top("KR India 2"))
        dragList(-(middle - rest))
        assertEquals("back at the top", rest, top("KR India 1"), 2f)
        // Down again, then All: the first item is at the top.
        dragList(middle - rest)
        assertEquals("at the middle again", middle, top("KR India 1"), 2f)
        filter("All").performClick()
        compose.waitFor("at the top after All") { kotlin.math.abs(top("KR India 1") - rest) <= 2f }
        filter("All").assertIsOn()
    }

    /**
     * Brought down, the list follows a window made shorter (turned to landscape, split screen): its
     * first item comes up to the middle of the shorter list, on the screen.
     */
    @Test
    fun aListBroughtDownFollowsAShorterWindow() {
        val f = feed("KR November", unread = 3)
        val tall = mutableStateOf(true)
        // One ask for the feed, made once: a new one would put the list back at its top.
        val asked = FeedPick(f.id)
        compose.setContent {
            Box(if (tall.value) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(400.dp)) {
                FeedReaderScreen(asked, onClose = {}, onSettings = {})
            }
        }
        compose.waitForText("KR November 3")
        val before = area()
        val middle = before.top + before.height / 2
        dragList(middle - top("KR November 1"))
        assertEquals("at the middle", middle, top("KR November 1"), 2f)
        tall.value = false
        compose.waitForIdle()
        val after = area()
        assertTrue("a shorter list: $after, was $before", after.height < before.height)
        val shorterMiddle = after.top + after.height / 2
        compose.waitFor("the first item at the middle of the shorter list") {
            compose.onAllNodes(hasText("KR November 1") and hasClickAction() and hasAnyAncestor(hasTestTag("feed-items")))
                .fetchSemanticsNodes().singleOrNull()?.let { kotlin.math.abs(it.boundsInRoot.top - shorterMiddle) <= 2f } == true
        }
        row("KR November 1").assertIsDisplayed()
    }

    /** Once the list is down, a drag down pulls to refresh, as at the top of any list. */
    @Test
    fun aDragDownFromTheMiddleRefreshes() {
        val f = feed("KR Juliett", unread = 3)
        show(FeedPick(f.id))
        compose.waitForText("KR Juliett 3")
        val area = area()
        val rest = top("KR Juliett 1")
        val middle = area.top + area.height / 2
        dragList(middle - rest)
        assertEquals("at the middle", middle, top("KR Juliett 1"), 2f)
        assertTrue("no refresh yet", fetches(f.id).isEmpty())
        dragList(px(240.dp))
        compose.waitFor("a fetch of KR Juliett", ms = 10_000) { fetches(f.id).isNotEmpty() }
        compose.waitFor("the fetch done", ms = 30_000) { fetches(f.id).all { it.state.isFinished } }
        assertEquals("still at the middle", middle, top("KR Juliett 1"), 2f)
    }

    /** One drag down from the top that goes on past the middle refreshes too, without lifting. */
    @Test
    fun aLongDragDownRefreshes() {
        val f = feed("KR Kilo", unread = 3)
        show(FeedPick(f.id))
        compose.waitForText("KR Kilo 3")
        val middle = area().let { it.top + it.height / 2 }
        dragList(middle - top("KR Kilo 1") + px(240.dp))
        compose.waitFor("a fetch of KR Kilo", ms = 10_000) { fetches(f.id).isNotEmpty() }
        compose.waitFor("the fetch done", ms = 30_000) { fetches(f.id).all { it.state.isFinished } }
    }

    /** A page with no items, only a note, doesn't come down: there is nothing to reach. */
    @Test
    fun anEmptyPageDoesNotComeDown() {
        val f = feed("KR Lima", fetched = false)
        show(FeedPick(f.id))
        val note = "Not fetched yet"
        compose.waitForText(note)
        fun noteTop() = compose.onNodeWithText(note).fetchSemanticsNode().boundsInRoot.top
        val before = noteTop()
        // Held, short of a refresh.
        compose.onNode(hasTestTag("feed-items")).performTouchInput {
            down(Offset(centerX, 4.dp.toPx()))
            repeat(12) { moveBy(Offset(0f, 8.dp.toPx())) }
        }
        assertEquals("held, the note stays", before, noteTop(), 1f)
        compose.onNode(hasTestTag("feed-items")).performTouchInput {
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
        assertEquals("let go, the note stays", before, noteTop(), 1f)
    }

    /** A swipe to the right marks an item read, and a read one unread again; a screen reader has the same. */
    @Test
    fun aSwipeRightMarksAnItemReadOrUnread() {
        val f = feed("KR Alpha", unread = 2)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 1")
        val newest = repo.items(feedId = f.id).first { it.title == "KR Alpha 1" }
        row("KR Alpha 1").performTouchInput { swipeRight() }
        compose.waitFor("read") { repo.items(feedId = f.id).first { it.id == newest.id }.read }
        // Read on the page, it stays in the unread list.
        row("KR Alpha 1").performTouchInput { swipeRight() }
        compose.waitFor("unread again") { !repo.items(feedId = f.id).first { it.id == newest.id }.read }
        assertTrue("not saved", !repo.items(feedId = f.id).first { it.id == newest.id }.saved)
        // The row is back where it was, and the hint says how.
        row("KR Alpha 1").assertIsDisplayed()
        compose.onNodeWithText(HINT).assertExists()
        action("KR Alpha 2", "Mark read")
        compose.waitFor("read by its action") { repo.unreadCount(f.id) == 1 }
    }

    /**
     * A swipe to the left saves an item: a strip says so while the row moves, the row gets its star,
     * and Saved lists it. Another swipe to the left, or the screen reader's action, unsaves it.
     */
    @Test
    fun aSwipeLeftSavesAnItem() {
        val f = feed("KR Alpha", unread = 2)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 2")
        // At rest no row has a strip under it.
        assertEquals(0, count(SWIPE_STRIP_TAG))
        val width = row("KR Alpha 1").fetchSemanticsNode().boundsInRoot.width
        row("KR Alpha 1").performTouchInput {
            down(centerRight - androidx.compose.ui.geometry.Offset(20f, 0f))
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-width / 30f, 0f)) }
        }
        // Mid-swipe, the strip under the row says what releasing it does.
        compose.onNode(hasText("Saved") and hasAnyAncestor(hasTestTag(SWIPE_STRIP_TAG)), useUnmergedTree = true).assertExists()
        row("KR Alpha 1").performTouchInput {
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-width / 30f, 0f)) }
            up()
        }
        compose.waitFor("saved") { repo.items(feedId = f.id).first { it.title == "KR Alpha 1" }.saved }
        assertTrue("still unread", !repo.items(feedId = f.id).first { it.title == "KR Alpha 1" }.read)
        compose.waitFor("its star") { count(SAVED_MARK_TAG) == 1 }
        filter("Saved").performClick()
        compose.waitFor("only the saved one") {
            compose.onAllNodes(hasText("KR Alpha 2")).fetchSemanticsNodes().isEmpty()
        }
        row("KR Alpha 1").assertIsDisplayed()
        // Unsaved on the Saved list, it stays there until the filter changes.
        row("KR Alpha 1").performTouchInput { swipeLeft() }
        compose.waitFor("unsaved") { !repo.items(feedId = f.id).first { it.title == "KR Alpha 1" }.saved }
        row("KR Alpha 1").assertIsDisplayed()
        filter("All").performClick()
        filter("Saved").performClick()
        compose.waitForText("Nothing saved")
        filter("All").performClick()
        compose.waitForText("KR Alpha 2")
        action("KR Alpha 2", "Save")
        compose.waitFor("saved by its action") { repo.items(feedId = f.id).first { it.title == "KR Alpha 2" }.saved }
    }

    /**
     * In a right-to-left layout a swipe right still marks an item read and a swipe left saves it, as
     * the page's words and a log line's swipes say: right and left are the screen's. The strip's
     * words are on the side the row moves away from.
     */
    @Test
    fun theSwipesAreTheSameRightToLeft() {
        val f = feed("KR Quebec", unread = 2)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FeedReaderScreen(FeedPick(f.id), onClose = {}, onSettings = {})
            }
        }
        compose.waitForText("KR Quebec 2")
        val place = row("KR Quebec 1").fetchSemanticsNode().boundsInRoot
        row("KR Quebec 1").performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop + 60.dp.toPx(), 0f))
        }
        // Held to the right: the strip says Read, on the left, where the row moved away from.
        val says = compose.onNode(hasText("Read") and hasAnyAncestor(hasTestTag(SWIPE_STRIP_TAG)), useUnmergedTree = true)
        says.assertExists()
        assertTrue("the strip's words on the left", says.fetchSemanticsNode().boundsInRoot.right < place.center.x)
        row("KR Quebec 1").performTouchInput { up() }
        compose.waitFor("read by a swipe right") { stored(f.id, "KR Quebec 1").read }
        assertTrue("not saved", !stored(f.id, "KR Quebec 1").saved)
        row("KR Quebec 2").performTouchInput { swipeLeft() }
        compose.waitFor("saved by a swipe left") { stored(f.id, "KR Quebec 2").saved }
        assertTrue("still unread", !stored(f.id, "KR Quebec 2").read)
    }

    /**
     * Saved lists every saved item: also those of a feed turned off and of a feed removed, which
     * still names its feed. The removed feed isn't in the feed picker's menu. Unsaving its item
     * deletes it, and the feed with it.
     */
    @Test
    fun savedListsItemsOfFeedsOffAndRemoved() {
        val on = feed("KR Alpha", unread = 1)
        val off = feed("KR Bravo", unread = 1)
        val gone = feed("KR Charlie", unread = 2)
        for ((f, title) in listOf(on to "KR Alpha 1", off to "KR Bravo 1", gone to "KR Charlie 1")) {
            repo.setSaved(repo.items(feedId = f.id).single { it.title == title }.id, true)
        }
        repo.setEnabled(off.id, false)
        assertEquals(1, repo.remove(gone.id))
        show()
        compose.waitForText("KR Alpha 1")
        picker().performClick()
        compose.waitForNode(menuItem("KR Alpha"))
        compose.onAllNodes(menuItem("KR Charlie")).assertCountEquals(0)
        compose.onNode(menuItem(ALL_FEEDS)).performClick()
        filter("Saved").performClick()
        compose.waitForText("KR Bravo 1")
        compose.waitForText("KR Charlie 1")
        row("KR Alpha 1").assertIsDisplayed()
        compose.onAllNodes(hasText("KR Charlie 2")).assertCountEquals(0)
        // The removed feed's item says where it came from.
        val texts = row("KR Charlie 1").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertTrue(texts.toString(), "KR Charlie" in texts)
        action("KR Charlie 1", "Unsave")
        compose.waitFor("deleted, with its feed") { repo.all(withRemoved = true).none { it.id == gone.id } }
        compose.waitFor("gone from Saved") { compose.onAllNodes(hasText("KR Charlie 1")).fetchSemanticsNodes().isEmpty() }
    }

    /**
     * An item shows its age ("2 h"), not the feed's date text; the text when the feed's date can't be
     * read; and when it was fetched when the feed gave none.
     */
    @Test
    fun anItemShowsItsAge() {
        val f = feed("KR Alpha")
        val now = System.currentTimeMillis()
        repo.insertItems(
            f.id, listOf(
                FeedRepository.NewItem("a1", "KR aged", null, "Wed, 02 Dec 2026 15:56:39 GMT", null, published = now - 2 * 3_600_000L - 60_000),
                FeedRepository.NewItem("a2", "KR odd date", null, "sometime last week", null),
                FeedRepository.NewItem("a3", "KR undated", null, null, null),
            )
        )
        show(FeedPick(f.id))
        compose.waitForText("KR aged")
        compose.onNodeWithText("2 h", substring = true).assertExists()
        compose.onNodeWithText("Wed, 02 Dec 2026 15:56:39 GMT", substring = true).assertDoesNotExist()
        compose.onNodeWithText("sometime last week", substring = true).assertExists()
    }

    /**
     * A row without a picture is as tall as its title and its line, with its padding: no empty band
     * under the line. Its content sits in the middle, the gap under the line as the gap over the title.
     */
    @Test
    fun aRowIsAsTallAsItsContent() {
        feed("KR Delta", unread = 1)
        show()
        compose.waitForText("KR Delta 1")
        fun bounds(text: String) = compose.onNode(
            hasText(text) and hasAnyAncestor(hasTestTag("feed-items")),
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val row = row("KR Delta 1").fetchSemanticsNode().boundsInRoot
        val title = bounds("KR Delta 1")
        val line = bounds("KR Delta")
        val dp = app.resources.displayMetrics.density
        val above = (title.top - row.top) / dp
        val below = (row.bottom - line.bottom) / dp
        val content = (line.bottom - title.top) / dp
        val height = row.height / dp
        val sizes = "row $height dp: $above dp, $content dp of text, $below dp"
        assertTrue("no band under the line: $sizes", kotlin.math.abs(below - above) <= 3f)
        // 10 dp of padding above and below, and at most Material's two-line height.
        assertTrue("as tall as its content: $sizes", height <= maxOf(content + 20f, 72f) + 2f)
    }

    /**
     * An unread item has a bar down its card's start edge and a read one has none. The bar is cut to
     * its card: between two cards, at the bar's place, the page shows. No row keeps a column for a
     * mark: a title starts where its line does.
     */
    @Test
    fun anUnreadRowHasABarOnItsEdge() {
        feed("KR Golf", unread = 1, read = 1)
        show()
        filter("All").performClick()
        compose.waitForText("KR Golf 2")
        val dp = app.resources.displayMetrics.density
        // A row's color 1 dp from its start edge, and well inside its card before the text.
        fun edgeAndCard(title: String) = row(title).captureToImage().toPixelMap().let { map ->
            map[(1 * dp).toInt(), map.height / 2] to map[(10 * dp).toInt(), map.height / 2]
        }
        val unread = edgeAndCard("KR Golf 1")
        assertNotEquals("an unread row's edge is its bar", unread.second, unread.first)
        val read = edgeAndCard("KR Golf 2")
        assertEquals("a read row has no bar", read.second, read.first)

        val list = compose.onNode(hasTestTag("feed-items"))
        val within = list.fetchSemanticsNode().boundsInRoot
        val first = row("KR Golf 1").fetchSemanticsNode().boundsInRoot
        val second = row("KR Golf 2").fetchSemanticsNode().boundsInRoot
        assertTrue("a gap between the cards: $first, $second", second.top - first.bottom >= 1f)
        val map = list.captureToImage().toPixelMap()
        val gap = ((first.bottom + second.top) / 2 - within.top).toInt()
        val bar = (first.left - within.left + 1 * dp).toInt()
        assertEquals("no bar between the cards", map[1, gap], map[bar, gap])

        // Each row's line says the feed's name: the first is this row's.
        fun left(text: String) = compose.onAllNodes(
            hasText(text) and hasAnyAncestor(hasTestTag("feed-items")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().first().boundsInRoot.left
        assertEquals("a title starts where its line does", left("KR Golf"), left("KR Golf 1"), 1f)
    }

    /**
     * A short swipe is enough, each way: 48 dp, slowly, marks an item read and saves another, at
     * once, and the row is back in its place: it doesn't slide away first. Both are taken back by
     * the same swipe.
     */
    @Test
    fun aShortSwipeIsEnough() {
        val f = feed("KR Hotel", unread = 2)
        show(FeedPick(f.id))
        compose.waitForText("KR Hotel 2")
        val place = row("KR Hotel 1").fetchSemanticsNode().boundsInRoot.left
        row("KR Hotel 1").performTouchInput {
            swipe(center, center.copy(x = center.x + 48.dp.toPx()), durationMillis = 900)
        }
        compose.waitFor("read by a short swipe") { repo.unreadCount(f.id) == 1 }
        compose.waitFor("back in its place") { row("KR Hotel 1").fetchSemanticsNode().boundsInRoot.left == place }
        assertEquals("no strip left under a row at rest", 0, count(SWIPE_STRIP_TAG))
        row("KR Hotel 2").performTouchInput {
            swipe(center, center.copy(x = center.x - 48.dp.toPx()), durationMillis = 900)
        }
        compose.waitFor("saved by a short swipe") {
            repo.items(f.id, limit = 10, savedOnly = true).size == 1
        }
        // Less than the short way does nothing. A change would be written off the main thread, which
        // the idle wait doesn't cover: the count is read after a while.
        row("KR Hotel 2").performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(viewConfiguration.touchSlop + 12.dp.toPx(), 0f)); up()
        }
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, repo.unreadCount(f.id))
    }

    /** The screen reader actions of the row titled [title]: what they say is what the row shows. */
    private fun actions(title: String) = compose.onNode(
        hasClickAction() and hasAnyDescendant(hasText(title)) and hasAnyAncestor(hasTestTag("feed-items")),
        useUnmergedTree = true,
    ).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    /**
     * Stops the clock, swipes the row titled [title] well past the short way, to the right or the
     * left, and lets go. The row then moves back only as the clock is moved on.
     */
    private fun swipeAndLetGo(title: String, right: Boolean) {
        compose.mainClock.autoAdvance = false
        row(title).performTouchInput {
            down(center)
            val by = viewConfiguration.touchSlop + 60.dp.toPx()
            moveBy(Offset(if (right) by else -by, 0f))
            up()
        }
        compose.mainClock.advanceTimeBy(48)
    }

    /** Moves the stopped clock on a frame at a time, with time for the reads between, until [done]. */
    private fun framesUntil(what: String, done: () -> Boolean) = compose.waitFor(what) {
        done().also {
            if (!it) {
                Thread.sleep(50)
                compose.mainClock.advanceTimeByFrame()
            }
        }
    }

    /** Whether Mark all read, in the title row, can be tapped: not once what is shown has nothing unread. */
    private fun markAllReadEnabled() =
        SemanticsProperties.Disabled !in compose.onNodeWithContentDescription("Mark all read").fetchSemanticsNode().config

    private fun stripSays(text: String) =
        compose.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(SWIPE_STRIP_TAG)), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    /**
     * A swipe to the right marks the item read as the finger lifts, while the row still moves back.
     * The page has it read then, but the strip and the row show what was swiped until the row is in
     * its place.
     */
    @Test
    fun aSwipeRightMarksReadAsTheFingerLifts() {
        val f = feed("KR India", unread = 1)
        show(FeedPick(f.id))
        compose.waitForText("KR India 1")
        swipeAndLetGo("KR India 1", right = true)
        // The clock stands still: the row is away from its place all this time.
        compose.waitFor("read as the finger lifted") { repo.unreadCount(f.id) == 0 }
        framesUntil("the page has it read: Mark all read is off") { !markAllReadEnabled() }
        assertEquals("the row still moving back", 1, count(SWIPE_STRIP_TAG))
        assertTrue("the strip still says Read", stripSays("Read"))
        assertTrue("the row still shows it unread", "Mark read" in actions("KR India 1"))
        compose.mainClock.autoAdvance = true
        compose.waitFor("the row back in its place") { count(SWIPE_STRIP_TAG) == 0 }
        compose.waitFor("the row shows it read") { "Mark unread" in actions("KR India 1") }
        assertEquals(0, repo.unreadCount(f.id))
    }

    /**
     * A swipe to the left saves the item as the finger lifts, while the row still moves back; the row
     * gets its star once it is in its place.
     */
    @Test
    fun aSwipeLeftSavesAsTheFingerLifts() {
        val f = feed("KR Juliett", unread = 1)
        show(FeedPick(f.id))
        compose.waitForText("KR Juliett 1")
        swipeAndLetGo("KR Juliett 1", right = false)
        compose.waitFor("saved as the finger lifted") { stored(f.id, "KR Juliett 1").saved }
        // Nothing on the page counts saved items: some frames, with time for the reads between.
        var frames = 0
        framesUntil("the page has had time to read it saved") { ++frames > 10 }
        assertEquals("the row still moving back", 1, count(SWIPE_STRIP_TAG))
        assertTrue("the strip still says Saved", stripSays("Saved"))
        assertTrue("the row still shows it not saved", "Save" in actions("KR Juliett 1"))
        assertEquals("no star yet", 0, count(SAVED_MARK_TAG))
        compose.mainClock.autoAdvance = true
        compose.waitFor("the row back in its place") { count(SWIPE_STRIP_TAG) == 0 }
        compose.waitFor("its star") { count(SAVED_MARK_TAG) == 1 }
        assertTrue("Unsave now", "Unsave" in actions("KR Juliett 1"))
        assertTrue("still unread", !stored(f.id, "KR Juliett 1").read)
    }

    /**
     * A swipe's change is made also when the page goes away while the row moves back: the window
     * closed, or stopped (the screen off), before the row is in its place.
     */
    @Test
    fun aSwipeIsMadeAlsoWhenThePageGoesAwayAsTheRowMovesBack() {
        val f = feed("KR Kilo", unread = 2)
        val showing = mutableStateOf(true)
        compose.setContent {
            if (showing.value) FeedReaderScreen(FeedPick(f.id), onClose = {}, onSettings = {})
        }
        compose.waitForText("KR Kilo 2")
        swipeAndLetGo("KR Kilo 1", right = true)
        swipeAndLetGo("KR Kilo 2", right = false)
        assertEquals("both rows still moving back", 2, count(SWIPE_STRIP_TAG))
        compose.runOnUiThread { showing.value = false }
        framesUntil("the page gone") { compose.onAllNodes(hasTestTag("feed-items")).fetchSemanticsNodes().isEmpty() }
        compose.mainClock.autoAdvance = true
        compose.waitFor("read") { stored(f.id, "KR Kilo 1").read }
        compose.waitFor("saved") { stored(f.id, "KR Kilo 2").saved }
        Thread.sleep(500)
        assertTrue("the read one not saved", !stored(f.id, "KR Kilo 1").saved)
        assertTrue("the saved one still unread", !stored(f.id, "KR Kilo 2").read)
    }

    /**
     * What a swipe sets is decided as the finger lifts: an item swiped read, then opened by a tap
     * while the row still moves back, stays read once the row is back. After the tap the row shows
     * the item as it is, read, though it still moves back.
     */
    @Test
    fun aTapWhileTheRowMovesBackDoesNotTurnTheSwipeRound() {
        val f = feed("KR Romeo", unread = 1)
        show(FeedPick(f.id))
        compose.waitForText("KR Romeo 1")
        fun showsRead() = compose.onNode(
            hasClickAction() and hasAnyDescendant(hasText("KR Romeo 1")) and hasAnyAncestor(hasTestTag("feed-items")),
            useUnmergedTree = true,
        ).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Mark unread" }
        compose.mainClock.autoAdvance = false
        row("KR Romeo 1").performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop + 60.dp.toPx(), 0f))
            up()
        }
        compose.mainClock.advanceTimeBy(48)
        compose.waitFor("read as the finger lifted") { repo.unreadCount(f.id) == 0 }
        // It has no link: the tap only marks it read.
        row("KR Romeo 1").performClick()
        // A frame at a time, with time for the reads between: the row shows the item read while it
        // still moves back.
        compose.waitFor("the row shows the item read") {
            showsRead().also { read ->
                if (!read) {
                    Thread.sleep(50)
                    compose.mainClock.advanceTimeByFrame()
                }
            }
        }
        assertEquals("the row still moving back", 1, count(SWIPE_STRIP_TAG))
        compose.mainClock.autoAdvance = true
        compose.waitFor("the row back in its place") { count(SWIPE_STRIP_TAG) == 0 }
        Thread.sleep(500)
        assertEquals("read, as the swipe said", 0, repo.unreadCount(f.id))
    }

    /**
     * The page shows no feed's icon, also for a feed that has one: not on a row, not in the feed picker, not
     * in the preview. A feed's icon is its first letter until its picture is read, and for good when
     * it has none: both are counted, so an icon put back shows from the first frame.
     */
    @Test
    fun noFeedIconOnARowOrInThePicker() {
        val icon = "https://example.com/kr-icon-${System.nanoTime()}.png"
        val file = picture(icon, 32, 32)
        try {
            val f = feed("KR Echo", unread = 1)
            repo.recordFetch(f.id, "ok", icon = icon)
            feed("KR Foxtrot", unread = 1)
            show()
            compose.waitForText("KR Echo 1")
            picker().performClick()
            compose.waitForNode(menuItem("KR Echo"))
            assertEquals(0, count("feed-icon") + count("feed-letter"))
            compose.onNode(menuItem("KR Echo")).performClick()
            compose.waitForText("KR Echo 1")
            assertEquals(0, count("feed-icon") + count("feed-letter"))
            row("KR Echo 1").performTouchInput { longClick() }
            compose.waitForNode(inPreview("KR Echo 1"))
            assertEquals("none in the preview", 0, count("feed-icon") + count("feed-letter"))
        } finally {
            file.delete()
        }
    }

    /**
     * A long press previews an item in a sheet: its title, its feed and its whole summary, with Open,
     * Share, Mark read and Save at its foot. Its buttons act on the item and say what they would do
     * next; Open does what a tap does.
     */
    @Test
    fun aLongPressPreviewsTheItem() {
        val f = feed("KR Alpha")
        val summary = (1..120).joinToString(" ") { "word$it" }
        repo.insertItems(f.id, listOf(FeedRepository.NewItem("p1", "KR previewed", null, null, summary)))
        show(FeedPick(f.id))
        compose.waitForText("KR previewed")
        row("KR previewed").performTouchInput { longClick() }
        compose.waitForNode(hasTestTag(PREVIEW_SUMMARY_TAG))
        compose.onNode(hasTestTag(PREVIEW_SUMMARY_TAG)).assertTextEquals(summary)
        fun button(label: String) = compose.onNode(
            (hasText(label) or hasContentDescription(label)) and hasClickAction() and hasAnyAncestor(hasTestTag(com.mtwabpin.kolahal.ui.SHEET_FOOT_TAG))
        )
        for (b in listOf("Open", "Share", "Mark read", "Save")) button(b).assertExists()
        button("Save").performClick()
        compose.waitFor("saved") { repo.items(feedId = f.id).single().saved }
        compose.waitForNode((hasText("Unsave") or hasContentDescription("Unsave")) and hasClickAction())
        button("Mark read").performClick()
        compose.waitFor("read") { repo.items(feedId = f.id).single().read }
        compose.waitForNode((hasText("Mark unread") or hasContentDescription("Mark unread")) and hasClickAction())
        button("Open").performClick()
        compose.waitForText("This item has no link")
        compose.onAllNodes(hasTestTag(PREVIEW_SUMMARY_TAG)).assertCountEquals(0)
        // Read and saved on the page, it is still in the unread list.
        row("KR previewed").assertIsDisplayed()
    }

    /** What says [text] on the preview's page. */
    private fun inPreview(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(PREVIEW_PAGER_TAG))

    /** The button of the preview's foot that says [label], in words or by its icon alone. */
    private fun footButton(label: String) =
        (hasText(label) or hasContentDescription(label)) and hasClickAction() and hasAnyAncestor(hasTestTag(com.mtwabpin.kolahal.ui.SHEET_FOOT_TAG))

    /** Swipes the preview to the left (to the next item) or to the right (to the one before). */
    private fun swipePreview(left: Boolean) {
        compose.onNode(hasTestTag(PREVIEW_PAGER_TAG)).performTouchInput { if (left) swipeLeft() else swipeRight() }
        compose.waitForIdle()
    }

    /** The item of the feed [feed] titled [title], as stored. */
    private fun stored(feed: Long, title: String) = repo.items(feedId = feed).single { it.title == title }

    /**
     * In the preview a swipe left shows the next item and where it is in the list, and the foot then
     * acts on that item. A swipe right goes back, and the first has none before it. Previewing marks
     * nothing read.
     */
    @Test
    fun aSwipeInThePreviewShowsTheNextItem() {
        val f = feed("KR Kilo", unread = 3)
        show(FeedPick(f.id))
        compose.waitForText("KR Kilo 3")
        row("KR Kilo 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 3"))
        compose.onNode(inPreview("KR Kilo 1")).assertIsDisplayed()
        swipePreview(left = true)
        compose.waitForNode(inPreview("2 of 3"))
        compose.onNode(inPreview("KR Kilo 2")).assertIsDisplayed()
        assertEquals("nothing read by previewing", 3, repo.unreadCount(f.id))
        compose.onNode(footButton("Mark read")).performClick()
        compose.waitFor("the second read") { stored(f.id, "KR Kilo 2").read }
        assertTrue("the first still unread", !stored(f.id, "KR Kilo 1").read)
        compose.waitForNode(footButton("Mark unread"))
        swipePreview(left = false)
        compose.waitForNode(inPreview("1 of 3"))
        compose.onNode(inPreview("KR Kilo 1")).assertIsDisplayed()
        // The foot is the first item's again, and it is unread.
        compose.waitForNode(footButton("Mark read"))
        // Nothing comes before the first.
        swipePreview(left = false)
        Thread.sleep(500)
        compose.onNode(inPreview("1 of 3")).assertIsDisplayed()
        compose.onNode(inPreview("KR Kilo 1")).assertIsDisplayed()
    }

    /**
     * In a right-to-left layout a swipe left on the preview still shows the next item and a swipe
     * right the one before: left and right are the screen's, as on the guide and a row's swipes. The
     * page itself is still laid out right to left: its title starts on the right.
     */
    @Test
    fun thePreviewSwipesAreTheSameRightToLeft() {
        val f = feed("KR Uniform", unread = 3)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FeedReaderScreen(FeedPick(f.id), onClose = {}, onSettings = {})
            }
        }
        compose.waitForText("KR Uniform 3")
        row("KR Uniform 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 3"))
        val pager = compose.onNode(hasTestTag(PREVIEW_PAGER_TAG)).fetchSemanticsNode().boundsInRoot
        val title = compose.onNode(inPreview("KR Uniform 1")).fetchSemanticsNode().boundsInRoot
        assertTrue("the title starts on the right", title.left > pager.center.x)
        swipePreview(left = true)
        compose.waitForNode(inPreview("2 of 3"))
        compose.onNode(inPreview("KR Uniform 2")).assertIsDisplayed()
        swipePreview(left = false)
        compose.waitForNode(inPreview("1 of 3"))
        compose.onNode(inPreview("KR Uniform 1")).assertIsDisplayed()
    }

    /**
     * With more items than the page has read (100 at a time), the preview's place doesn't claim a
     * total: "1 of 100+". Paged near the end of what was read, the next items are read, as scrolling
     * there does, and the place counts them all: "86 of 120".
     */
    @Test
    fun thePreviewCountsOnlyWhatItKnows() {
        val f = feed("KR Papa", unread = 120)
        show(FeedPick(f.id))
        compose.waitForText("KR Papa 1")
        row("KR Papa 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 100+"))
        // To the 86th at once, as a screen reader's scroll does: the list behind stays at its top.
        compose.onNode(hasTestTag(PREVIEW_PAGER_TAG)).performScrollToIndex(85)
        compose.waitForNode(inPreview("86 of 120"))
        compose.onNode(inPreview("KR Papa 86")).assertIsDisplayed()
    }

    /**
     * The preview opens on the item pressed, also after Android built the window again: it keeps no
     * page number of its own. Here the item it showed last was marked read in it, so that item is gone
     * from Unread in the window built again, and the sheet with it; a long press then opens on the
     * item pressed, not at the old page number.
     */
    @Test
    fun aPreviewInAWindowBuiltAgainOpensOnTheItemPressed() {
        val f = feed("KR Sierra", unread = 5)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FeedReaderScreen(FeedPick(f.id), onClose = {}, onSettings = {}) }
        compose.waitForText("KR Sierra 5")
        row("KR Sierra 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 5"))
        swipePreview(left = true)
        compose.waitForNode(inPreview("2 of 5"))
        swipePreview(left = true)
        compose.waitForNode(inPreview("3 of 5"))
        compose.onNode(footButton("Mark read")).performClick()
        compose.waitFor("the third read") { stored(f.id, "KR Sierra 3").read }
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForText("KR Sierra 5")
        compose.waitFor("the third gone from Unread") {
            compose.onAllNodes(hasText("KR Sierra 3")).fetchSemanticsNodes().isEmpty()
        }
        row("KR Sierra 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 4"))
        compose.onNode(inPreview("KR Sierra 1")).assertIsDisplayed()
    }

    /**
     * Unsave in the preview, on an item of a removed feed, deletes the item, as unsaving it does
     * anywhere, and the preview closes: nothing is left to show.
     */
    @Test
    fun unsavingARemovedFeedsItemInThePreviewClosesIt() {
        val gone = feed("KR Tango", unread = 1)
        repo.setSaved(stored(gone.id, "KR Tango 1").id, true)
        assertEquals(1, repo.remove(gone.id))
        show()
        val saved = hasText("Saved") and hasClickAction() and hasAnyAncestor(hasTestTag(FEED_BAR_TAG))
        compose.waitForNode(saved)
        compose.onNode(saved).performClick()
        compose.waitForText("KR Tango 1")
        row("KR Tango 1").performTouchInput { longClick() }
        compose.waitForNode(footButton("Unsave"))
        compose.onNode(footButton("Unsave")).performClick()
        compose.waitFor("deleted, with its feed") { repo.all(withRemoved = true).none { it.id == gone.id } }
        compose.waitFor("the preview closed") {
            compose.onAllNodes(hasTestTag(PREVIEW_PAGER_TAG)).fetchSemanticsNodes().isEmpty()
        }
    }

    /**
     * The preview is as tall as the sheet can be whatever the item: for a short item it fills the
     * screen down to its buttons, and it is no taller or shorter after a swipe to a long one and back.
     */
    @Test
    fun thePreviewIsAsTallWhateverTheItem() {
        val f = repo.add("http://127.0.0.1:9/$MARK/${System.nanoTime()}.xml", "KR Mike")
        repo.insertItems(
            f.id,
            listOf(
                FeedRepository.NewItem("g1", "KR Mike short", null, null, null),
                FeedRepository.NewItem("g2", "KR Mike long", null, null, "A long summary of the item. ".repeat(30)),
            )
        )
        repo.recordFetch(f.id, "ok")
        show(FeedPick(f.id))
        compose.waitForText("KR Mike long")
        row("KR Mike short").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 2"))
        compose.waitForIdle()
        fun pager() = compose.onNode(hasTestTag(PREVIEW_PAGER_TAG)).fetchSemanticsNode()
        val short = pager().boundsInRoot
        val window = pager().root!!.semanticsOwner.rootSemanticsNode.boundsInRoot.height
        assertTrue("a short item's preview fills the sheet: ${short.height} of $window px", short.height > window * 0.6f)
        swipePreview(left = true)
        compose.waitForNode(inPreview("2 of 2"))
        assertEquals("as tall with a long item", short, pager().boundsInRoot)
        swipePreview(left = false)
        compose.waitForNode(inPreview("1 of 2"))
        assertEquals("and with the short one again", short, pager().boundsInRoot)
    }

    /**
     * Closed, the preview leaves the row of the item it showed last on the screen: the list stays as
     * it is when that row is on it, and scrolls to it when it isn't.
     */
    @Test
    fun closingThePreviewShowsTheLastItemsRow() {
        val f = feed("KR Lima", unread = 40)
        show(FeedPick(f.id))
        compose.waitForText("KR Lima 1")
        val device =
            androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        fun closed() = compose.waitFor("the preview closed") {
            compose.onAllNodes(hasTestTag(PREVIEW_PAGER_TAG)).fetchSemanticsNodes().isEmpty()
        }
        fun rows(title: String) =
            compose.onAllNodes(hasText(title) and hasClickAction() and hasAnyAncestor(hasTestTag("feed-items"))).fetchSemanticsNodes()

        val first = top("KR Lima 1")
        row("KR Lima 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 40"))
        device.pressBack()
        closed()
        Thread.sleep(500)
        assertEquals("the list didn't move", first, top("KR Lima 1"))

        row("KR Lima 1").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 40"))
        for (n in 2..20) {
            swipePreview(left = true)
            compose.waitForNode(inPreview("$n of 40"))
        }
        compose.onNode(inPreview("KR Lima 20")).assertIsDisplayed()
        assertTrue("its row off the screen", rows("KR Lima 20").isEmpty())
        device.pressBack()
        closed()
        val chips = compose.onNode(hasTestTag(FEED_BAR_TAG)).fetchSemanticsNode().boundsInRoot.top
        compose.waitFor("its row on the screen") {
            rows("KR Lima 20").singleOrNull()?.boundsInRoot?.let { it.top >= area().top && it.bottom <= chips } == true
        }
        row("KR Lima 20").assertIsDisplayed()
    }

    /** Share hands Android's share sheet the item's title and its link. */
    @Test
    fun shareGivesTheTitleAndTheLink() {
        val item = com.mtwabpin.kolahal.feeds.FeedItem(
            1, 1, "g", "A title", "https://example.com/a", null, null, 0, false,
        )
        @Suppress("DEPRECATION")
        val sent = shareIntent(item).getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals(android.content.Intent.ACTION_SEND, sent.action)
        assertEquals("A title\nhttps://example.com/a", sent.getStringExtra(android.content.Intent.EXTRA_TEXT))
        assertEquals("A title", sent.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        val bare = shareIntent(item.copy(link = null)).getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals("A title", bare.getStringExtra(android.content.Intent.EXTRA_TEXT))
    }

    /** A [width] by [height] picture as [url]'s download: put there, nothing is fetched. */
    private fun picture(url: String, width: Int, height: Int) = downloadedPicture(url).also { file ->
        file.outputStream().use {
            android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun count(tag: String) =
        compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    /**
     * An item shows its author and comment count on its grey line, and its picture as a thumbnail
     * with the length of the episode on it. With no picture to show, the length is on the line.
     */
    @Test
    fun anItemShowsItsDetailsAndItsPicture() {
        val f = feed("KR Alpha")
        val shown = "https://example.com/kr-thumb-${System.nanoTime()}.png"
        val file = picture(shown, 120, 90)
        try {
            repo.insertItems(
                f.id, listOf(
                    FeedRepository.NewItem("d1", "KR talked", null, null, null, author = "Jane Doe", comments = 214, durationS = 3860),
                    FeedRepository.NewItem("d2", "KR pictured", null, null, null, image = shown, durationS = 1478),
                    FeedRepository.NewItem("d3", "KR unreachable", null, null, null, image = "https://127.0.0.1:9/none.png"),
                )
            )
            // Read, so neither leads the page as the larger card.
            repo.markRead(repo.items(feedId = f.id).filter { it.guid != "d1" }.map { it.id })
            show(FeedPick(f.id))
            compose.waitForText("KR talked")
            filter("All").performClick()
            compose.waitForText("KR pictured")
            compose.onNodeWithText("KR Alpha · Jane Doe", useUnmergedTree = true).assertExists()
            compose.onNodeWithText("214 comments", substring = true, useUnmergedTree = true).assertExists()
            compose.onNodeWithText("now · 1:04:20", substring = true, useUnmergedTree = true).assertExists()
            compose.waitFor("a thumbnail") { count("feed-thumbnail") == 1 }
            compose.onNodeWithText("24:38", useUnmergedTree = true).assertExists()
            row("KR unreachable").assertExists()
        } finally {
            file.delete()
        }
    }

    /** The newest unread item with a picture, of what is shown, leads as a larger card. */
    @Test
    fun theNewestUnreadPictureLeads() {
        val f = feed("KR Alpha")
        val urls = (1..2).map { "https://example.com/kr-lead-$it-${System.nanoTime()}.png" }
        val files = urls.map { picture(it, 160, 90) }
        try {
            repo.insertItems(
                f.id, listOf(
                    FeedRepository.NewItem("e1", "KR plain", null, null, null),
                    FeedRepository.NewItem("e2", "KR leading", null, null, null, image = urls[0], durationS = 768),
                    FeedRepository.NewItem("e3", "KR thumbnail", null, null, null, image = urls[1]),
                )
            )
            show(FeedPick(f.id))
            compose.waitForText("KR leading")
            compose.waitFor("a lead and a thumbnail") { count("feed-lead-picture") == 1 && count("feed-thumbnail") == 1 }
            compose.onNodeWithText("12:48", useUnmergedTree = true).assertExists()
            assertTrue("the larger card first", top("KR leading") < top("KR plain"))
            // Read elsewhere, not on the page, it leaves the Unread list, and the next one leads.
            repo.markRead(repo.items(feedId = f.id).filter { it.guid == "e2" }.map { it.id })
            compose.waitFor("the next one leads") { top("KR thumbnail") < top("KR plain") }
        } finally {
            files.forEach { it.delete() }
        }
    }

    /**
     * The lead, opened or marked read on the page, stays the first row and the larger card; the next
     * unread item with a picture stays where it was, a thumbnail.
     */
    @Test
    fun theLeadReadOnThePageStaysTheLead() {
        val f = feed("KR Alpha")
        val urls = (1..2).map { "https://example.com/kr-held-$it-${System.nanoTime()}.png" }
        val files = urls.map { picture(it, 160, 90) }
        try {
            repo.insertItems(
                f.id, listOf(
                    FeedRepository.NewItem("h1", "KR plain", null, null, null),
                    FeedRepository.NewItem("h2", "KR leading", null, null, null, image = urls[0]),
                    FeedRepository.NewItem("h3", "KR thumbnail", null, null, null, image = urls[1]),
                )
            )
            show(FeedPick(f.id))
            compose.waitForText("KR leading")
            compose.waitFor("a lead and a thumbnail") { count("feed-lead-picture") == 1 && count("feed-thumbnail") == 1 }
            val leading = top("KR leading")
            val next = top("KR thumbnail")
            assertTrue("the larger card first", leading < top("KR plain"))
            // Opened: it has no link, so it is only marked read.
            row("KR leading").performClick()
            compose.waitForText("This item has no link")
            compose.waitFor("read") { repo.items(feedId = f.id).single { it.guid == "h2" }.read }
            Thread.sleep(500)
            assertEquals("the lead in its place", leading, top("KR leading"))
            assertEquals("the next one in its place", next, top("KR thumbnail"))
            assertTrue("still before the rest", top("KR leading") < top("KR plain"))
            assertTrue("still the larger card", count("feed-lead-picture") == 1 && count("feed-thumbnail") == 1)
            // Marked unread and read again by its action: still the lead.
            action("KR leading", "Mark unread")
            compose.waitFor("unread") { !repo.items(feedId = f.id).single { it.guid == "h2" }.read }
            action("KR leading", "Mark read")
            compose.waitFor("read again") { repo.items(feedId = f.id).single { it.guid == "h2" }.read }
            Thread.sleep(500)
            assertEquals("the lead in its place", leading, top("KR leading"))
            assertEquals("the next one in its place", next, top("KR thumbnail"))
        } finally {
            files.forEach { it.delete() }
        }
    }

    /** An item without a link says so, and counts as read. */
    @Test
    fun anItemWithoutALinkSaysSo() {
        val f = feed("KR Alpha", unread = 1)
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 1")
        row("KR Alpha 1").performClick()
        compose.waitForText("This item has no link")
        compose.waitFor("read") { repo.unreadCount(f.id) == 0 }
    }

    /** An item whose link no app opens says so, and stays unread. */
    @Test
    fun anItemNoAppOpensStaysUnread() {
        val f = feed("KR Alpha", unread = 1) { "kolahal-test-nothing:item-$it" }
        show(FeedPick(f.id))
        compose.waitForText("KR Alpha 1")
        row("KR Alpha 1").performClick()
        compose.waitForText("No app can open kolahal-test-nothing:item-1")
        Thread.sleep(1_000)
        assertEquals(1, repo.unreadCount(f.id))
    }

    /** A feed never fetched says to pull down, not an empty page. */
    @Test
    fun aFeedNeverFetchedSaysToRefresh() {
        val f = feed("KR Alpha", fetched = false)
        show(FeedPick(f.id))
        compose.waitForText("Not fetched yet")
    }

    /** With no feeds, the page says so, and Add a feed opens the Feeds tab. */
    @Test
    fun withNoFeedsItSaysHowToStart() {
        assumeTrue("no feeds of the phone's own", repo.all().isEmpty())
        show()
        compose.waitForText("No feeds yet")
        compose.onNodeWithText("Add a feed").performClick()
        compose.waitFor("Settings asked for") { settings == 1 }
    }

    /** With every feed turned off, the page says so, and Manage feeds opens the Feeds tab. */
    @Test
    fun withEveryFeedOffItSaysSo() {
        assumeTrue("no feeds of the phone's own", repo.all().isEmpty())
        val f = feed("KR Alpha", unread = 1)
        repo.setEnabled(f.id, false)
        show()
        compose.waitForText("Your feeds are all turned off")
        compose.waitForNode(hasText("Manage feeds") and hasClickAction())
        compose.onNodeWithText("Manage feeds").performClick()
        compose.waitFor("Settings asked for") { settings == 1 }
    }

    /** Items of a test feed, as [titleAndSummary] gives them: the first the newest, all unread. */
    private fun searchFeed(vararg titleAndSummary: Pair<String, String?>): Feed {
        val f = feed("KR Search")
        repo.insertItems(f.id, titleAndSummary.mapIndexed { i, (t, s) -> FeedRepository.NewItem("s$i", t, null, null, s) })
        return f
    }

    /** The search field in the title row. */
    private fun searchField() = compose.onNode(hasTestTag(SEARCH_FIELD_TAG))

    /** What the search field holds. */
    private fun typed() = searchField().fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** Opens the search from the title row's button. */
    private fun openSearch() {
        compose.onNode(hasContentDescription("Search") and hasClickAction()).performClick()
        compose.waitForNode(hasTestTag(SEARCH_FIELD_TAG))
    }

    /** Waits until no row says [title]. */
    private fun gone(title: String) = compose.waitFor("$title gone") {
        compose.onAllNodes(hasText(title) and hasAnyAncestor(hasTestTag("feed-items"))).fetchSemanticsNodes().isEmpty()
    }

    /**
     * Search, in the title row, puts a focused field in the row's place and hides the row's other
     * buttons. Typing keeps the items with every word in the title or the summary, in any order and
     * case, and a line over them says how many match.
     */
    @Test
    fun theSearchFindsItemsByTitleAndSummary() {
        searchFeed(
            "KR zqapple pie" to null,
            "KR plain title" to "about zqapple trees",
            "KR other" to "nothing",
        )
        show()
        compose.waitForText("KR other")
        openSearch()
        searchField().assertIsFocused()
        for (hidden in listOf("Refresh", "Mark all read", "Settings")) {
            compose.onAllNodes(hasContentDescription(hidden)).assertCountEquals(0)
        }
        searchField().performTextInput("ZQAPPLE")
        gone("KR other")
        row("KR zqapple pie").assertIsDisplayed()
        row("KR plain title").assertIsDisplayed()
        compose.waitForNode(hasTestTag(MATCH_COUNT_TAG) and hasText("2 items match in $ALL_FEEDS, Unread"))
        searchField().performTextClearance()
        searchField().performTextInput("pie zqapple")
        gone("KR plain title")
        row("KR zqapple pie").assertIsDisplayed()
        compose.waitForNode(hasTestTag(MATCH_COUNT_TAG) and hasText("1 item matches in $ALL_FEEDS, Unread"))
    }

    /** The words found are marked in the titles, whatever their case. */
    @Test
    fun theWordsFoundAreMarkedInTheTitle() {
        searchFeed("KR Zqmango season" to null, "KR other" to null)
        show()
        compose.waitForText("KR other")
        openSearch()
        searchField().performTextInput("zqmango")
        gone("KR other")
        val title = compose.onAllNodes(
            hasText("KR Zqmango season") and hasAnyAncestor(hasTestTag("feed-items")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull() }
            .first { it.text == "KR Zqmango season" }
        val marked = title.spanStyles.filter { it.item.background.isSpecified }
        assertEquals(listOf("Zqmango"), marked.map { title.text.substring(it.start, it.end) })
    }

    /**
     * The search stays within what the bottom row picks, and it still works while the search is open: an
     * item only under Saved isn't found under Unread, which then says nothing matches.
     */
    @Test
    fun theSearchFollowsTheBottomRow() {
        val f = searchFeed("KR zqpear saved" to null, "KR other" to null)
        val saved = repo.items(feedId = f.id).single { it.title == "KR zqpear saved" }
        repo.markRead(saved.id)
        repo.setSaved(saved.id, true)
        show()
        compose.waitForText("KR other")
        openSearch()
        searchField().performTextInput("zqpear")
        compose.waitForText("No item matches “zqpear”")
        compose.onAllNodes(hasText("KR zqpear saved")).assertCountEquals(0)
        filter("Saved").performClick()
        compose.waitForNode(hasText("KR zqpear saved") and hasClickAction())
        compose.waitForNode(hasTestTag(MATCH_COUNT_TAG) and hasText("1 item matches in $ALL_FEEDS, Saved"))
        searchField().assertExists()
        filter("Unread").performClick()
        compose.waitForText("No item matches “zqpear”")
        // A search that finds nothing is a line, not the page's picture.
        compose.onNodeWithTag(EMPTY_PICTURE_TAG).assertDoesNotExist()
    }

    /**
     * One feed and All search that feed's read items too, and only that feed's: a word only a read
     * item of it has is found, and the line names where the search looked.
     */
    @Test
    fun theSearchFindsAReadItemOfOneFeed() {
        val f = searchFeed("KR zqquince read" to null, "KR other" to null)
        repo.markRead(repo.items(feedId = f.id).single { it.title == "KR zqquince read" }.id)
        // Another feed's item with the word, unread: not found once the one feed is picked.
        val elsewhere = feed("KR Elsewhere")
        repo.insertItems(elsewhere.id, listOf(FeedRepository.NewItem("e1", "KR zqquince elsewhere", null, null, null)))
        show()
        compose.waitForText("KR other")
        pickFeed("KR Search")
        filter("All").performClick()
        compose.waitForText("KR zqquince read")
        openSearch()
        searchField().performTextInput("zqquince")
        gone("KR other")
        row("KR zqquince read").assertIsDisplayed()
        compose.onAllNodes(hasText("KR zqquince elsewhere")).assertCountEquals(0)
        compose.waitForNode(hasTestTag(MATCH_COUNT_TAG) and hasText("1 item matches in KR Search, All"))
    }

    /** The preview, from a result, pages through the results only. */
    @Test
    fun thePreviewPagesThroughTheResults() {
        searchFeed("KR zqplum one" to null, "KR other" to null, "KR zqplum two" to null)
        show()
        compose.waitForText("KR other")
        openSearch()
        searchField().performTextInput("zqplum")
        gone("KR other")
        row("KR zqplum one").performTouchInput { longClick() }
        compose.waitForNode(inPreview("1 of 2"))
        swipePreview(left = true)
        compose.waitForNode(inPreview("2 of 2"))
        compose.onNode(inPreview("KR zqplum two")).assertIsDisplayed()
    }

    /**
     * Back closes the search first and empties it, the list showing everything again; then it closes
     * the window. The arrow at the start of the field does the same as the first Back.
     */
    @Test
    fun backClosesTheSearchFirstThenThePage() {
        searchFeed("KR zqfig" to null, "KR other" to null)
        var closed = 0
        var back: OnBackPressedDispatcher? = null
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            FeedReaderScreen(null, onClose = { closed++ }, onSettings = {})
        }
        compose.waitForText("KR other")
        openSearch()
        searchField().performTextInput("zqfig")
        gone("KR other")
        compose.runOnIdle { back!!.onBackPressed() }
        compose.waitFor("the search closed") { compose.onAllNodes(hasTestTag(SEARCH_FIELD_TAG)).fetchSemanticsNodes().isEmpty() }
        compose.waitForText("KR other")
        assertEquals("the window stays open", 0, closed)
        compose.onAllNodes(hasTestTag(MATCH_COUNT_TAG)).assertCountEquals(0)
        compose.runOnIdle { back!!.onBackPressed() }
        compose.waitFor("the window closed") { closed == 1 }

        // The arrow at the field's start closes the search too, and it opens again empty.
        openSearch()
        searchField().performTextInput("zqfig")
        gone("KR other")
        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
        compose.waitFor("the search closed") { compose.onAllNodes(hasTestTag(SEARCH_FIELD_TAG)).fetchSemanticsNodes().isEmpty() }
        compose.waitForText("KR other")
        openSearch()
        assertEquals("", typed())
        assertEquals(1, closed)
    }

    /** The query and its results stay when Android builds the window again (turned). */
    @Test
    fun theSearchSurvivesAWindowBuiltAgain() {
        searchFeed("KR zqlime" to null, "KR other" to null)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FeedReaderScreen(null, onClose = {}, onSettings = {}) }
        compose.waitForText("KR other")
        openSearch()
        searchField().performTextInput("zqlime")
        gone("KR other")
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForNode(hasTestTag(SEARCH_FIELD_TAG))
        assertEquals("zqlime", typed())
        row("KR zqlime").assertIsDisplayed()
        compose.onAllNodes(hasText("KR other") and hasAnyAncestor(hasTestTag("feed-items"))).assertCountEquals(0)
    }

    /**
     * On a narrow phone (360 dp), the row at the bottom keeps its words whole on one line at the usual font size and
     * at 1.5 and 2 times it: All feeds, Unread, All and Saved shrink where they don't fit.
     */
    @Test
    fun theBarsWordsFitAtLargeFontSizes() {
        feed("KR Alpha", unread = 1)
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current.density
            // Made again at each scale, as Android makes the window again when the font size changes.
            key(scale) {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    Box(Modifier.width(360.dp)) { FeedReaderScreen(null, onClose = {}, onSettings = {}) }
                }
            }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                hasAnyAncestor(hasTestTag(FEED_BAR_TAG))
        for (s in listOf(1f, 1.5f, 2f)) {
            compose.runOnIdle { scale = s }
            compose.waitFor("the bar shown at $s") {
                compose.onAllNodes(words and hasText(ALL_FEEDS), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(FEED_SHOW_TAG + "UNREAD").assertIsOn()
            val nodes = compose.onAllNodes(words, useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(4, nodes.size)
            for (node in nodes) {
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                val size = "${layout.layoutInput.style.fontSize}, ${layout.size.width} of ${layout.layoutInput.constraints.maxWidth} px"
                assertEquals("$text at $s", 1, layout.lineCount)
                assertFalse("$text at $s ends in … ($size)", layout.isLineEllipsized(0))
                assertFalse("$text at $s ($size)", layout.hasVisualOverflow)
            }
        }
    }

    private companion object {
        /** In every test feed's address, so the clean-up finds them. */
        const val MARK = "kolahal-feed-reader-test"

        /** Tags no feed of the phone's own has. */
        const val TAG = "krtesttech"
        const val OTHER_TAG = "krtestnews"
    }
}
