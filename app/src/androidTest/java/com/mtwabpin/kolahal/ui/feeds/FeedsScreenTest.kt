// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.feeds.Feed
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.feeds.FeedWorker
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.SentEvents
import com.mtwabpin.kolahal.ui.WindowPages
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Feeds tab: the subscriptions with their schedules and on/off switches, a feed's sheet,
 * adding a feed, and "Open feeds", which opens the Feeds window. Feeds here point at this phone itself (127.0.0.1, a port nothing listens on), and
 * their items are stored directly, so nothing is fetched from the internet.
 */
@RunWith(AndroidJUnit4::class)
class FeedsScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val repo = FeedRepository.get(app)
    private val logs = LogRepository.get(app)
    private val config = Config.get(app)
    private var logStart = 0L
    private val sent = SentEvents()
    private lateinit var vm: TerminalViewModel

    @Before
    fun setUp() {
        logStart = logs.maxId()
    }

    @After
    fun tearDown() {
        val wm = WorkManager.getInstance(app)
        val mine = repo.all(withRemoved = true).filter { MARK in it.url }.map { it.id }
        // A fetch Add feed started and still to run doesn't run after the test. (The test that
        // starts one waits for it to end: a canceled fetch already running can't be waited for.)
        mine.forEach { wm.cancelUniqueWork("feeds-now-$it").result.get() }
        // Unsaved first, or removing would keep the saved items.
        mine.forEach { id -> repo.items(id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) } }
        mine.forEach { repo.remove(it) }
        FeedScheduler.sync(app)
        val ids = mine.mapTo(HashSet()) { it.toString() }
        logs.recent(200).filter { it.id > logStart && it.ctx.values[FeedWorker.CTX_FEED] in ids }
            .forEach { logs.delete(it.id) }
        config.reset(Keys.FEEDS_BACKLOG_READ)
    }

    /** A feed of the test's: fetched just now (so no timer is due for it), with [unread] unread and [read] read items. */
    private fun feed(
        title: String?,
        unread: Int = 0,
        read: Int = 0,
        fetched: Boolean = true,
        link: (Int) -> String? = { null }
    ): Feed {
        val f = repo.add("http://127.0.0.1:9/$MARK/${System.nanoTime()}.xml", title)
        val total = unread + read
        if (total > 0) {
            // Newest first, as a feed lists them: item 1 is the newest.
            val stored = repo.insertItems(
                f.id,
                (1..total).map {
                    FeedRepository.NewItem(
                        "g$it",
                        "${title ?: "item"} $it",
                        link(it),
                        null,
                        null
                    )
                })
            repo.markRead(stored.takeLast(read).map { it.id })
        }
        if (fetched) repo.recordFetch(f.id, "ok")
        return f
    }

    /** The feeds the Feeds window was asked to open on, in order; null for every feed. */
    private val opened = mutableListOf<Long?>()

    private fun show() {
        vm = vms.terminal(app)
        compose.setContent {
            sent.Collect(vm)
            FeedsScreen(vm, openFeeds = { opened += it })
        }
    }

    /** The Feeds tab as the pages' window shows it, with the other tabs beside it. */
    private fun showTabs() {
        vm = vms.terminal(app)
        vm.openScreen(Screen.FEEDS)
        compose.setContent {
            sent.Collect(vm)
            WindowPages(vm, onPickWidget = {}, onFirstPage = { false })
        }
    }

    /** How often the screen asked the activity for the permission to post notifications. */
    private fun notificationsAsked() =
        sent.all.count { it == UiEvent.RequestNotificationPermission }

    /** How often [f] is fetched, as its row says it. */
    private fun every(f: Feed) = "every " + CommandParsing.formatInterval(f.intervalMin)

    /** The on/off switch of the feed titled [title], at its row's end: a screen reader hears its name. */
    private fun switchOf(title: String) =
        compose.onNode(hasContentDescription(title) and isToggleable())

    /** Opens the sheet of the feed titled [title]: a tap on its row. */
    private fun openSheet(title: String) {
        compose.waitForText(title)
        compose.onNodeWithText(title).performClick()
        compose.waitForText("Remove feed")
    }

    private fun inDialog(text: String) =
        compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    /** Taps the Add feed button and waits for its dialog's box. The button's label is a node of its own, unmerged. */
    private fun tapAddFeed() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Add feed", useUnmergedTree = true).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Add feed", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * With no feeds, the tab says how to start, Refresh all and Export OPML (in the title row's menu)
     * can't be used, and Add feed, the one button for it, opens the box for an address.
     */
    @Test
    fun withNoFeedsItSaysHowToStart() {
        assumeTrue("no feeds of the phone's own", repo.all().isEmpty())
        show()
        compose.waitForText("No feeds yet", substring = true)
        compose.onNodeWithContentDescription("Refresh all").assertIsNotEnabled()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Export OPML")
        // The page's own Import OPML row says what OPML is; the menu's item is the word alone.
        compose.onNode(hasText("Export OPML") and hasClickAction()).assertIsNotEnabled()
        compose.onNode(hasText("Import OPML") and hasClickAction() and !hasText("another feed reader", substring = true))
            .assertIsEnabled()
        // The menu is a focused popup: Back closes it.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitFor("the menu is still open") { compose.onAllNodesWithText("Export OPML").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Add a feed").assertDoesNotExist()
        // The button's words are its icon's description, for a screen reader: the text beside it is left out there.
        compose.onNode(hasContentDescription("Add feed") and hasClickAction()).performClick()
        compose.onNodeWithText("Feed URL").assertExists()
    }

    /**
     * The sheet's Tags: a feed's own as chips, a tap taking one away; the ones other feeds have to
     * tap; and a field for another, which stays open. Each change is kept at once.
     */
    @Test
    fun theSheetChangesAFeedsTags() {
        val a = feed("KT Alpha")
        val b = feed("KT Bravo")
        repo.changeTags(a.id, add = listOf("kttesttech"))
        repo.changeTags(b.id, add = listOf("kttestnews", "kttesttech"))
        fun tags() = repo.byId(a.id)!!.tags
        show()
        openSheet("KT Alpha")
        compose.onNodeWithTag("$FEED_TAGS_ID-tags-kttesttech").performScrollTo().assert(hasText("#kttesttech"))
        // The tags to pick are narrowed by what is typed; the feed's own isn't among them.
        compose.onNodeWithTag("$FEED_TAGS_ID-new-tag").performScrollTo().performTextInput("#KtTest")
        compose.waitFor("the other feed's tag offered") {
            compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-new-tag-kttestnews")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-new-tag-kttesttech")).assertCountEquals(0)
        compose.onNodeWithTag("$FEED_TAGS_ID-new-tag-kttestnews").performScrollTo()
            .assert(hasContentDescription("Add tag kttestnews")).performClick()
        compose.waitFor("added") { tags() == listOf("kttesttech", "kttestnews") }

        // A new one: Enter adds it.
        compose.onNodeWithTag("$FEED_TAGS_ID-new-tag").performScrollTo().performTextInput("KtTestNew")
        compose.onNodeWithTag("$FEED_TAGS_ID-new-tag").performImeAction()
        compose.waitFor("the new one added") { tags() == listOf("kttesttech", "kttestnews", "kttestnew") }
        compose.waitFor("its chip") {
            compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-tags-kttestnew")).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("$FEED_TAGS_ID-tags-kttesttech").performScrollTo().performClick()
        compose.waitFor("taken away") { tags() == listOf("kttestnews", "kttestnew") }
        // The other feed keeps its own.
        assertEquals(listOf("kttestnews", "kttesttech"), repo.byId(b.id)!!.tags)
    }

    /** A tag typed and not entered is added when the sheet closes; what is no tag isn't. */
    @Test
    fun theSheetKeepsATypedTag() {
        val a = feed("KT Alpha")
        show()
        openSheet("KT Alpha")
        compose.onNodeWithTag("$FEED_TAGS_ID-new-tag").performScrollTo().performTextInput("KtTestLeft")
        // The first Back may only put the keyboard away. A second waits, so it never reaches the page behind a closing sheet.
        var next = 0L
        compose.waitFor("the sheet closed", ms = 10_000) {
            val open = compose.onAllNodesWithText("Remove feed").fetchSemanticsNodes().isNotEmpty()
            if (open && android.os.SystemClock.uptimeMillis() >= next) {
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                next = android.os.SystemClock.uptimeMillis() + 2_000
            }
            !open
        }
        compose.waitFor("added") { repo.byId(a.id)!!.tags == listOf("kttestleft") }
    }

    /** A chip is a 48 dp target. With as many tags as a feed can have, there is no field and nothing to pick. */
    @Test
    fun theSheetsTagsAreTargetsAndHaveAMost() {
        val a = feed("KT Alpha")
        repo.changeTags(feed("KT Bravo").id, add = listOf("kttestother"))
        repo.changeTags(a.id, add = (1..TodoTags.MAX).map { "kttest$it" })
        show()
        openSheet("KT Alpha")
        val chip = compose.onNodeWithTag("$FEED_TAGS_ID-tags-kttest1").performScrollTo()
        val height = chip.fetchSemanticsNode().touchBoundsInRoot.height
        val least = with(compose.density) { 48.dp.toPx() }
        assertTrue("$height of $least px", height >= least - 1f)
        compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-new-tag")).assertCountEquals(0)
        compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-new-tag-kttestother")).assertCountEquals(0)
        chip.performClick()
        compose.waitFor("room for another") {
            compose.onAllNodes(hasTestTag("$FEED_TAGS_ID-new-tag")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A feed's row says how often it is fetched, and whether its notifications are on; the tab is
     * just "Feeds": the reading, and what is unread, are the Feeds window's.
     */
    @Test
    fun aFeedShowsItsSchedule() {
        val f = feed("KT Alpha", unread = 2, read = 1)
        val n = feed("KT Bravo")
        repo.setNotify(n.id, true)
        show()
        compose.waitForText("KT Alpha")
        compose.waitForText(every(f))
        compose.waitForText("${every(n)} · notifications on")
        compose.onAllNodesWithText("2 / 3").assertCountEquals(0)
        compose.onAllNodesWithText("Feeds · ", substring = true).assertCountEquals(0)
        compose.onNodeWithContentDescription("Refresh all").assertIsEnabled()
    }

    /** The switch at a row's end turns the feed off and on again at once, with no sheet. */
    @Test
    fun aRowsSwitchTurnsTheFeedOffAndOn() {
        val f = feed("KT Alpha", unread = 2)
        show()
        compose.waitForText("KT Alpha")
        switchOf("KT Alpha").assertIsOn().performClick()
        compose.waitFor("switched off") { !repo.byId(f.id)!!.enabled }
        switchOf("KT Alpha").assertIsOff()
        compose.onNodeWithText("Remove feed").assertDoesNotExist()
        switchOf("KT Alpha").performClick()
        compose.waitFor("on again") { repo.byId(f.id)!!.enabled }
        assertEquals(emptyList<Long?>(), opened)
    }

    /** Show items, on a feed's sheet, opens the Feeds window with that feed's chip picked. */
    @Test
    fun showItemsOpensTheFeedsWindowOnTheFeed() {
        val f = feed("KT Alpha", unread = 1)
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Show items").performClick()
        compose.waitFor("the window asked for, on KT Alpha") { opened == listOf<Long?>(f.id) }
        compose.waitFor("the sheet closed") { compose.onAllNodesWithText("Remove feed").fetchSemanticsNodes().isEmpty() }
    }

    /** "Open feeds", at the end of the Subscriptions heading, opens the Feeds window on every feed. */
    @Test
    fun openFeedsOpensTheFeedsWindow() {
        feed("KT Alpha", unread = 1)
        show()
        compose.waitForText("Subscriptions")
        compose.onNode(hasText("Open feeds") and hasClickAction()).performClick()
        compose.waitFor("the window asked for, on every feed") { opened == listOf<Long?>(null) }
    }

    /** The sheet says what the feed is, and Mark all read clears its count. */
    @Test
    fun theSheetMarksAFeedRead() {
        val f = feed("KT Alpha", unread = 3)
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText(f.url).assertExists()
        compose.onNodeWithText("3 unread of 3 · fetched just now · ok").assertExists()
        compose.onNodeWithText("Mark all read").performClick()
        compose.waitForText("Marked KT Alpha read")
        assertEquals(0, repo.unreadCount(f.id))
        compose.waitForText("0 unread of 3", substring = true)
        compose.onNodeWithText("Mark all read").assertIsNotEnabled()
    }

    /** Turning a feed's notifications on asks for the permission to post them. */
    @Test
    fun notificationsAskForThePermission() {
        val f = feed("KT Alpha")
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Notifications").performClick()
        compose.waitFor("notify on") { repo.byId(f.id)!!.notify }
        compose.waitFor("the permission asked for once") { notificationsAsked() == 1 }
        // The second tap switches from what the sheet shows: wait for it to show on, as the row
        // under it does (the sheet's switch has no state to read).
        compose.waitForText("${every(f)} · notifications on", substring = true)
        compose.onNodeWithText("Notifications").performClick()
        compose.waitFor("notify off") { !repo.byId(f.id)!!.notify }
        compose.runOnIdle { assertEquals(1, notificationsAsked()) }
    }

    /** A feed switched off on its sheet shows so in its row's switch. */
    @Test
    fun aFeedSwitchedOffLeavesTheCount() {
        val f = feed("KT Alpha", unread = 2)
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Enabled").performClick()
        compose.waitFor("switched off") { !repo.byId(f.id)!!.enabled }
        switchOf("KT Alpha").assertIsOff()
    }

    /**
     * Add to Unread, on a feed's sheet, turns the feed's history off: its row says "log only", and
     * the items it has stay, unread ones too. A second tap turns it on again.
     */
    @Test
    fun addToUnreadOffLogsNewItemsOnly() {
        val f = feed("KT Alpha", unread = 2)
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Off: new items show only in the log").assertExists()
        compose.onNodeWithText("Add to Unread").performClick()
        compose.waitFor("history off") { !repo.byId(f.id)!!.history }
        // The second tap switches from what the sheet shows: wait for the row under it to say so.
        compose.waitForText("${every(f)} · log only", substring = true)
        assertEquals(2, repo.unreadCount(f.id))
        compose.onNodeWithText("2 unread of 2", substring = true).assertExists()
        compose.onNodeWithText("Add to Unread").performClick()
        compose.waitFor("history on") { repo.byId(f.id)!!.history }
        compose.waitFor("the row no longer says log only") {
            compose.onAllNodesWithText("log only", substring = true).fetchSemanticsNodes().isEmpty()
        }
    }

    /** Refresh every sets how often the feed is fetched, and its row says so. */
    @Test
    fun refreshEverySetsTheInterval() {
        val f = feed("KT Alpha")
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Refresh every").performClick()
        compose.onNodeWithText("6 hours").performClick()
        compose.waitFor("every 6 hours") { repo.byId(f.id)!!.intervalMin == 360 }
        compose.waitForText("every 6h", substring = true)
    }

    /** Remove asks first: Cancel keeps the feed, Remove takes it and its items away. */
    @Test
    fun removeAsksFirst() {
        val f = feed("KT Alpha", unread = 2)
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Remove feed").performClick()
        compose.onNodeWithText("Remove KT Alpha?").assertExists()
        compose.onNodeWithText("Unsubscribes and deletes its 2 stored items. Export OPML first to keep your list.")
            .assertExists()
        inDialog("Cancel").performClick()
        compose.onNodeWithText("Remove KT Alpha?").assertDoesNotExist()
        assertNotNull(repo.byId(f.id))

        compose.onNodeWithText("Remove feed").performClick()
        inDialog("Remove").performClick()
        compose.waitFor("removed") { repo.byId(f.id) == null }
        compose.waitForText("Removed KT Alpha")
        compose.onNodeWithText("Remove feed").assertDoesNotExist()
    }

    /**
     * A feed with saved items: Remove says they are kept, and keeps them, deleting the rest; the
     * feed leaves the list.
     */
    @Test
    fun removeKeepsSavedItems() {
        val f = feed("KT Alpha", unread = 3)
        repo.items(feedId = f.id).filter { it.title == "KT Alpha 1" }.forEach { repo.setSaved(it.id, true) }
        show()
        openSheet("KT Alpha")
        compose.onNodeWithText("Remove feed").performClick()
        compose.onNodeWithText(
            "Unsubscribes and deletes its 2 stored items. Its saved item is kept. Export OPML first to keep your list."
        ).assertExists()
        inDialog("Remove").performClick()
        compose.waitFor("removed") { repo.byId(f.id) == null }
        compose.waitForText("Removed KT Alpha")
        assertEquals(listOf("KT Alpha 1"), repo.items(feedId = f.id, savedOnly = true).map { it.title })
        val kept = repo.all(withRemoved = true).single { it.id == f.id }
        assertTrue("kept as removed", kept.removed)
        assertEquals("the others deleted", 1, kept.total)
        compose.waitFor("gone from the list") { compose.onAllNodesWithText("KT Alpha").fetchSemanticsNodes().isEmpty() }
    }

    /** Edit address in a feed's sheet: the address filled in, changed, and the feed keeps its items. */
    @Test
    fun aFeedsAddressCanBeEdited() {
        val f = feed("KT Typo", unread = 2)
        show()
        openSheet("KT Typo")
        compose.onNodeWithText("Edit address").performClick()
        val box = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()) and !hasTestTag("feed-sheet-new-tag"))
        box.assert(hasText(f.url))
        val fixed = "http://127.0.0.1:9/$MARK/fixed.xml"
        box.performTextReplacement(fixed)
        inDialog("Save").performClick()
        compose.waitFor("moved") { repo.byId(f.id)?.url == fixed }
        compose.waitForText("KT Typo is at 127.0.0.1 now — fetching…")
        compose.onNodeWithText("Feed URL").assertDoesNotExist()
        assertEquals(2, repo.itemCount(f.id))
        compose.waitFor("the fetch done", ms = 30_000) {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork("feeds-now-${f.id}").get()
                .all { it.state.isFinished }
        }
    }

    /**
     * Add feed takes an address and how often to refresh it (an hour unless another is chosen), and the
     * new feed shows in the list.
     */
    @Test
    fun anAddedFeedShowsInTheList() {
        show()
        tapAddFeed()
        val url = "http://127.0.0.1:9/$MARK/added.xml"
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput(url)
        inDialog("Refresh every").assertExists()
        inDialog("1 hour").assertExists()
        inDialog("Refresh every").performClick()
        compose.onNodeWithText("6 hours").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("6 hours") and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()
        }
        inDialog("Subscribe").performClick()
        compose.waitForText("Subscribed to 127.0.0.1 — fetching…")
        val added = repo.byUrl(url)
        assertNotNull(added)
        assertEquals(360, added!!.intervalMin)
        compose.onNodeWithText("Feed URL").assertDoesNotExist()
        // Its row: no title yet, so its address's host.
        val row = hasContentDescription("127.0.0.1") and isToggleable()
        compose.waitUntil(5_000) { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        // The fetch it started fails at once (nothing listens there): over before the test is, its
        // last line, the failure, logged.
        compose.waitFor("the fetch's failure", ms = 30_000) {
            logs.recent(200)
                .any { it.id > logStart && it.ctx.values[FeedWorker.CTX_FEED] == added!!.id.toString() }
        }
        compose.waitFor("the fetch done", ms = 10_000) {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork("feeds-now-${added!!.id}").get()
                .all { it.state.isFinished }
        }
    }

    /** What isn't an http(s) address says so, and Subscribe stays off. */
    @Test
    fun aWrongAddressIsRefused() {
        show()
        tapAddFeed()
        val box = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        inDialog("RSS or Atom; https:// is added if missing").assertExists()
        box.performTextInput("ftp://example.com/feed")
        inDialog("Enter an http(s) address").assertExists()
        inDialog("Subscribe").assertIsNotEnabled()
        inDialog("Cancel").performClick()
        compose.onNodeWithText("Feed URL").assertDoesNotExist()
    }

    /**
     * An address already subscribed to says so, and nothing is added twice: also when it is typed
     * another way (the scheme in capitals, a #part), as the stored address is the normalized one.
     */
    @Test
    fun aFeedIsNotAddedTwice() {
        val f = feed("KT Alpha")
        show()
        compose.waitForText("KT Alpha")
        tapAddFeed()
        val box = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        box.performTextInput(Regex("^[a-z]+://").replace(f.url) { it.value.uppercase() } + "#top")
        box.performImeAction()
        compose.waitUntil(5_000) {
            compose.onAllNodes(
                hasText("Already subscribed to ${f.url}") and hasAnyAncestor(
                    isDialog()
                )
            ).fetchSemanticsNodes().isNotEmpty()
        }
        stays("added once") { repo.all().count { it.url == f.url } == 1 }
    }

    /** A feed with an icon shows it before its title; one without shows its first letter. */
    @Test
    fun aFeedShowsItsIconOrItsLetter() {
        val icon = "https://example.com/kt-icon-${System.nanoTime()}.png"
        val file = downloadedPicture(icon)
        file.outputStream().use {
            android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        fun count(tag: String) = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true)
            .fetchSemanticsNodes().size
        try {
            val iconed = feed("KT Iconed")
            repo.recordFetch(iconed.id, "ok", icon = icon)
            assumeTrue("no feeds of the phone's own", repo.all().size == 1)
            feed("KT Lettered")
            show()
            compose.waitForText("KT Lettered")
            compose.waitForText("KT Iconed")
            compose.waitUntil(5_000) { count("feed-icon") == 1 }
            assertEquals(1, count("feed-letter"))
        } finally {
            file.delete()
        }
    }

    /** Scrolls the list to the row titled [title], and on until the row is above the navigation bar. */
    private fun scrollAboveTheBar(title: String) {
        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText(title))
        // The list runs on under the navigation bar, where a tap lands on the bar: on until the row is above it.
        val barTop = compose.onNode(hasTestTag("feature-tabs")).fetchSemanticsNode().boundsInRoot.top
        val over = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.bottom - barTop
        if (over > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, over + 1f) }
        compose.waitForIdle()
    }

    /** With Lab's Feeds page the tab has the feeds alone: the settings for all of them are behind the gear. */
    @Test
    fun withLabTheFeedsTabHasNoSettings(): Unit = withLab(Lab.Feature.FEEDS_PAGE) {
        feed("KT Alpha")
        show()
        compose.waitForText("KT Alpha")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Drag it by its handle", substring = true))
        for (key in listOf(Keys.FEEDS_LOG, Keys.FEEDS_BACKLOG_READ, Keys.FEEDS_WIFI)) {
            compose.onNodeWithText(key.key, substring = true).assertDoesNotExist()
        }
        compose.onNodeWithContentDescription("Feed settings").assertExists()
    }

    /** The feeds settings sit under the subscriptions, and a switch there changes the setting. */
    @Test
    fun theFeedsSettingsAreInTheTab() {
        show()
        val title = "Mark existing posts read when subscribing"
        scrollAboveTheBar(title)
        assertFalse(config[Keys.FEEDS_BACKLOG_READ])
        compose.onNodeWithText(title).performClick()
        compose.waitFor("feeds.backlog-read on") { config[Keys.FEEDS_BACKLOG_READ] }
    }

    /**
     * A switch row slid a little sideways, as a thumb often moves a switch, changes when the finger
     * lifts, and the tab stays: a slide shorter than a swipe is a press.
     */
    @Test
    fun aSwitchSlidALittleSidewaysStillChanges() {
        showTabs()
        val title = "Mark existing posts read when subscribing"
        scrollAboveTheBar(title)
        assertFalse(config[Keys.FEEDS_BACKLOG_READ])
        compose.onNodeWithText(title).performTouchInput {
            down(center)
            // 24 dp toward the end, past the touch slop: a swipe that way would go to Shaders.
            repeat(6) { moveBy(Offset(4.dp.toPx(), 0f)) }
            up()
        }
        compose.waitFor("feeds.backlog-read on") { config[Keys.FEEDS_BACKLOG_READ] }
        assertEquals(Screen.FEEDS, vm.screen.value)
    }

    /** A sideways swipe along the title line, from past Back across the title: toward the start side ([toStart], leftward here) or the end. */
    private fun swipeOverTitle(toStart: Boolean) {
        compose.onNodeWithContentDescription("Back").performTouchInput {
            val near = Offset(centerX + 48.dp.toPx(), centerY)
            val far = Offset(centerX + 220.dp.toPx(), centerY)
            if (toStart) swipe(far, near, 300) else swipe(near, far, 300)
        }
        compose.waitForIdle()
    }

    /** Feeds is the last tab: a swipe toward the start does nothing, and one toward the end goes to Shaders. */
    @Test
    fun onTheLastTabASwipeGoesOnlyBack() {
        showTabs()
        // The button's label is a node of its own, unmerged.
        compose.waitFor("the Feeds tab is shown") {
            compose.onAllNodesWithText("Add feed", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        swipeOverTitle(toStart = true)
        Thread.sleep(300)
        assertEquals(Screen.FEEDS, vm.screen.value)
        swipeOverTitle(toStart = false)
        compose.waitFor("on Shaders") { vm.screen.value == Screen.SHADERS }
    }

    /** The ids of [feeds], in the order the repository lists them. */
    private fun order(vararg feeds: Feed): List<Long> =
        repo.all().map { it.id }.filter { id -> feeds.any { it.id == id } }

    /** Puts [feeds] first, in that order, so their rows are the list's first. */
    private fun first(vararg feeds: Feed) = feeds.forEachIndexed { i, f -> repo.move(f.id, i) }

    /** The row of feed [f]. */
    private fun row(f: Feed) = compose.onNodeWithTag("feed-${f.id}")

    private fun top(f: Feed) = row(f).getUnclippedBoundsInRoot().top

    /** What a screen reader offers on [f]'s row, besides a tap. */
    private fun actions(f: Feed) =
        row(f).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    /**
     * Every row has a handle at its start. Dragged by it above the feed before it, a feed moves there:
     * on the screen at once, and in the stored order once it is let go. It opens no sheet.
     */
    @Test
    fun aFeedDraggedByItsHandleMoves() {
        val a = feed("KT Alpha")
        val b = feed("KT Bravo")
        val c = feed("KT Charlie")
        first(a, b, c)
        show()
        compose.waitForText("KT Charlie")
        compose.onNodeWithContentDescription("Drag KT Alpha", useUnmergedTree = true).assertExists()
        val above = row(b).getUnclippedBoundsInRoot()
        val moved = row(c).getUnclippedBoundsInRoot()
        // Charlie's middle a little past Bravo's middle: above Bravo, not as far as Alpha.
        val px = with(compose.density) {
            ((above.top + above.bottom) / 2 - (moved.top + moved.bottom) / 2 - 8.dp).toPx()
        }
        compose.onNodeWithTag("drag-feed-${c.id}", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, px / 12)) }
            up()
        }
        compose.waitFor("stored in the new order") { order(a, b, c) == listOf(a.id, c.id, b.id) }
        compose.waitFor("shown in it") { top(a) < top(c) && top(c) < top(b) }
        compose.onNodeWithText("Remove feed").assertDoesNotExist()
        assertEquals(emptyList<Long?>(), opened)
    }

    /**
     * A swipe sideways that starts on a handle changes the tab, as it does anywhere on the page: a
     * feed lifts only on a drag up or down. Here to the right, so to the tab before, Shaders.
     */
    @Test
    fun aSwipeSidewaysFromAHandleChangesTheTab() {
        val a = feed("KT Alpha")
        val b = feed("KT Bravo")
        first(a, b)
        showTabs()
        compose.waitForText("KT Bravo")
        val px = with(compose.density) { 160.dp.toPx() }
        compose.onNodeWithTag("drag-feed-${a.id}", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(px / 12, 0f)) }
            up()
        }
        compose.waitFor("the tab before") { vm.screen.value == Screen.SHADERS }
        assertEquals(listOf(a.id, b.id), order(a, b))
    }

    /** For screen readers, a feed's row has Move up and Move down; the first one only Move down. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun moveUpAndMoveDownForScreenReaders() {
        val a = feed("KT Alpha")
        val b = feed("KT Bravo")
        first(a, b)
        show()
        compose.waitForText("KT Bravo")
        assertEquals(listOf("Move down"), actions(a))
        assertTrue(actions(b).toString(), "Move up" in actions(b))
        row(a).performCustomAccessibilityActionWithLabel("Move down")
        compose.waitFor("stored with Bravo first") { order(a, b) == listOf(b.id, a.id) }
        compose.waitFor("shown so") { top(b) < top(a) }
        assertEquals(listOf("Move down"), actions(b))
        row(a).performCustomAccessibilityActionWithLabel("Move up")
        compose.waitFor("stored with Alpha first again") { order(a, b) == listOf(a.id, b.id) }
        compose.waitFor("shown so") { top(a) < top(b) }
    }

    private companion object {
        /** In every test feed's address, so the clean-up finds them. */
        const val MARK = "kolahal-feeds-screen-test"
    }
}
