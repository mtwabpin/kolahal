// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.PictureTool
import com.mtwabpin.kolahal.comic
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.night.cutTexts
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.commands.ProductivityCommands
import com.mtwabpin.kolahal.ui.DocsExamples
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.reference.ReferenceExamples
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.AlbumArt
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.Shortcut
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetPlacement
import com.mtwabpin.kolahal.widgets.WidgetShape
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import com.mtwabpin.kolahal.withLab
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A picture of every kind of card and of every ready-made widget, as the real code draws them.
 * It is a tool: the pictures are for looking at the cards beside a design mockup. It checks only
 * that each picture was made. It also reports the short texts that are cut off on a card ([cutTexts]), in
 * the manifest and in the log of the device, and fails for none of them.
 *
 * - The cards have the example content of the widgets mockup, as far as
 *   a card's description can carry it.
 * - A built-in card is made by the code that makes it on the page ([OwnCards], [BatteryCards]),
 *   so it has what the real card has, and no more.
 * - Each card has the size the widgets page gives it on this screen ([WidgetSizes], [WidgetLayout]),
 *   in the Gruvbox Material dark theme, with 24-hour times.
 * - A clock shows the time of the run. Countdowns and events are set from the time of the run.
 * - No script runs, nothing is stored, and nothing is fetched.
 *
 * The pictures go to the app's own files on the device, a folder for each test, with a list of
 * them (`manifest.json`).
 *
 * The website's pictures ([theGuidesExamplesAreDrawnAndSaved], [thePageIsDrawnAndSaved]) take
 * instrumentation arguments, so they can be drawn again in another theme (tools/site-pictures.sh):
 * `theme` (a theme's name; Kolahal's default without it), `light` (`true` for the theme's light
 * version) and `look` (one look for every card; without it each card has its [siteLook]).
 *
 * Those two are picture tools ([PictureTool]), as [theTallShapesAreDrawnAndSaved] is: a run of the whole
 * suite leaves them out.
 * [everyLookIsDrawnAndSaved] runs with the suite, since no other test draws every look of every card.
 */
@RunWith(AndroidJUnit4::class)
class WidgetGalleryTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val paletteBefore = Term.palette
    private val arguments = InstrumentationRegistry.getArguments()
    private val zone: ZoneId = ZoneId.systemDefault()
    private val nowMs = System.currentTimeMillis()
    private val now = nowMs / 1000
    private val today: LocalDate = LocalDate.now(zone)

    /** The widgets page's width inside its margins, as the page counts it for a new widget. */
    private val pageDp =
        (context.resources.configuration.screenWidthDp - 2 * WidgetLayout.GAP_DP).coerceAtLeast(120)

    @Before
    fun setUp() {
        Term.palette = Palettes.gruvboxMaterial
        // Shown, not saved: nothing is left behind.
        config.preview(Keys.CLOCK_24H, "on")
        downloadedPicture(HILLS).outputStream()
            .use { hills().compress(Bitmap.CompressFormat.PNG, 100, it) }
        downloadedPicture(COMIC).outputStream()
            .use { comic(Palettes.gruvboxMaterial).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After
    fun tearDown() {
        Term.palette = paletteBefore
        config.preview(Keys.CLOCK_24H, null)
        downloadedPicture(HILLS).delete()
        downloadedPicture(COMIC).delete()
        LogImages.trim()
    }

    /**
     * One picture: [spec]'s card at [size], under [title], saved as `real-<name>-<size>.png`.
     * With [inView] the card is drawn as on the page in view: a wave moves and a picture loads.
     * With [taps] the card takes taps, as on the page: a media card's bar is then a slider.
     * With [battery] the card is the Battery and network card of that status ([LocalBattery]).
     * With [body] the card is one of Kolahal's own in a look of its own (Next, Stack): [spec] is
     * then only what it says.
     * With [color] the card has that color chosen for it in Arrange widgets ([LocalChosenColor]).
     * With [hidden] the card hides those parts, as its settings page does ([LocalHiddenParts]): a
     * `-noname` shot has its name hidden. With [add] an empty card has its button ([LocalEmptyAdd]),
     * as Kolahal's own Todos and Reminders cards have it where they take taps.
     */
    private data class Shot(
        val name: String,
        val size: WidgetSize,
        val title: String,
        val spec: WidgetSpec,
        val inView: Boolean = false,
        val prefix: String = "real",
        val look: WidgetLook = WidgetLook.PLAIN,
        val taps: Boolean = false,
        val battery: Status? = null,
        val body: OwnBody? = null,
        val color: ColorRole? = null,
        /** The Todos card's rows have dots ([DoneMark.DOT]); a plugin's list has checkboxes. */
        val doneMark: DoneMark = DoneMark.CHECK,
        val hidden: Set<String> = emptySet(),
        val add: String? = null,
        /** One of the tall shapes, in place of [size]. */
        val tall: Tall? = null,
    ) {
        val shape get() = tall?.id ?: size.id
        val file get() = "$prefix-$name-$shape.png"
    }

    /** How wide a shot's card is, in dp. */
    private fun widthOf(shot: Shot): Int = shot.tall?.widthDp ?: WidgetLayout.widthDp(pageDp, shot.size.span)

    /** How tall a shot's card is, in dp. */
    private fun heightOf(shot: Shot): Int = shot.tall?.heightDp ?: WidgetSizes.heightDp(shot.size, pageDp)

    private var shown by mutableStateOf<Shot?>(null)

    /**
     * Every card in each look ([WidgetLook]), saved in `files/gallery-looks` as
     * `<look>-<name>-<size>.png`. Instrumentation arguments narrow it down: `looks` (a comma list
     * such as `tonal,shape`; all looks without it) and `names` (a comma list of card names, as in the
     * file names; all cards without it). With `light` set to `true` the cards are in the theme's
     * light version, and with `theme` (a theme's name) in that theme instead of Gruvbox Material.
     * With `layouts` set to `true` they are drawn with Lab's Card layouts.
     *
     *     adb pull /sdcard/Android/data/com.mtwabpin.kolahal.debug/files/gallery-looks
     */
    @Test
    fun everyLookIsDrawnAndSaved() {
        if (arguments.getString("layouts") == "true") withLab(Lab.Feature.CARD_LAYOUTS) { drawEveryLook() } else drawEveryLook()
    }

    private fun drawEveryLook() {
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("light") == "true") Term.palette = Palettes.gruvboxMaterialLight
        args.getString("theme")?.let { Term.palette = Palettes.named(it, args.getString("light") != "true") }
        val looks = args.getString("looks")?.split(',')?.mapNotNull { WidgetLook.named(it) }
            ?.ifEmpty { null } ?: WidgetLook.entries
        val names =
            args.getString("names")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?.toSet()
        // A card in a look of its own ([Shot.body]) looks the same whatever look is chosen.
        val cards = (kinds() + readyMade()).filter { (names == null || it.name in names) && it.body == null }
        draw(
            looks.flatMap { look -> cards.map { it.copy(prefix = look.id, look = look) } },
            "gallery-looks"
        )
    }

    /** The tall shapes a card can be dragged to on the page, one and two cells wide on a page 376 dp wide. */
    private enum class Tall(val id: String, val widthDp: Int, val heightDp: Int) {
        ONE_BY_TWO("1x2", 88, 184),
        ONE_BY_THREE("1x3", 88, 280),
        ONE_BY_FOUR("1x4", 88, 376),
        TWO_BY_FOUR("2x4", 184, 376),
        TWO_BY_SIX("2x6", 184, 568),
    }

    /**
     * Every kind of card, full, in the tall shapes ([tallCards]), saved in `files/gallery-tall` as
     * `<look>-<name>-<shape>.png`. It needs the instrumentation argument `shapes`: `tall` for all five
     * ([Tall]), or a comma list such as `1x4,2x4`. Each card is in the looks it has, without Tonal,
     * which is laid out as Plain. `looks` and `names` narrow it down as in [everyLookIsDrawnAndSaved],
     * and a look named there is drawn, Tonal too.
     *
     *     tools/device-tests.sh --emulators 1 --keep --arg shapes=tall \
     *       --class com.mtwabpin.kolahal.ui.widgets.WidgetGalleryTest#theTallShapesAreDrawnAndSaved
     *     adb pull /sdcard/Android/data/com.mtwabpin.kolahal.debug/files/gallery-tall
     */
    @Test
    @PictureTool
    fun theTallShapesAreDrawnAndSaved() {
        arguments.getString("theme")?.let { Term.palette = Palettes.named(it, arguments.getString("light") != "true") }
        fun list(name: String) = arguments.getString(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val asked = list("shapes").orEmpty()
        val shapes = Tall.entries.filter { "tall" in asked || it.id in asked }
        assumeTrue("needs the argument shapes=tall", shapes.isNotEmpty())
        val looks = list("looks")?.mapNotNull { WidgetLook.named(it) }
        val names = list("names")
        val shots = tallCards().filter { names == null || it.name in names }.flatMap { shot ->
            // A card with a body of its own has that one look.
            val offered = if (shot.body != null) listOf(shot.look)
            else WidgetLook.offeredFor(WidgetJson.kindOf(shot.spec), shot.name.removePrefix("own-")) - WidgetLook.ownOnly.toSet()
            offered.filter { if (looks == null) it != WidgetLook.TONAL else it in looks }
                .flatMap { look -> shapes.map { shot.copy(prefix = look.id, look = look, tall = it) } }
        }
        draw(shots, "gallery-tall")
    }

    /**
     * The website's pictures of the scripting guide's widget examples: each example's Lua code runs
     * as a script ([DocsExamples]), and its card is drawn from what it handed to `widget.show`. They
     * go to `files/gallery-docs`, as `docs-<name>-<size>.png`, with the ready-made
     * cards as `real-<name>-<size>.png`: all in Kolahal's default theme ([Keys.THEME]), each card in
     * its [siteLook], as the website's other screenshots are. The class's arguments change both.
     */
    @Test
    @PictureTool
    fun theGuidesExamplesAreDrawnAndSaved() {
        Term.palette = sitePalette()
        downloadedPicture(DocsExamples.PICTURE).outputStream()
            .use { hills().compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            val shots = DocsExamples.widgets.map { ex ->
                val spec = DocsExamples.spec(context, ex)
                // Without a title in the code, the card has the script's @title.
                Shot(
                    ex.name,
                    ex.size,
                    spec.base.title ?: ex.title,
                    spec,
                    inView = ex.kind == com.mtwabpin.kolahal.widgets.WidgetKind.IMAGE,
                    prefix = "docs"
                )
            }
            // The ready-made cards too, for the website's pages on plugins and widgets.
            draw((shots + readyMade()).map { it.copy(look = siteLookOf(it)) }, "gallery-docs")
        } finally {
            downloadedPicture(DocsExamples.PICTURE).delete()
        }
    }

    /**
     * The website's picture of the widgets page (site/src/assets/parts/widgets-page.png): the strip with
     * the page's name and marks, and a few ready-made cards laid out as the page lays them out. It goes to
     * `files/gallery-page/widgets-page.png`.
     */
    @Test
    @PictureTool
    fun thePageIsDrawnAndSaved() {
        Term.palette = sitePalette()
        val out = checkNotNull(context.getExternalFilesDir("gallery-page")) { "no external files" }
        out.listFiles()?.forEach { it.delete() }
        val ready = readyMade()
        val cards = listOf(
            "weather" to WidgetSize.S2X1,
            "battery" to WidgetSize.S2X1,
            "todos" to WidgetSize.S2X2,
            "habit" to WidgetSize.S2X2,
            "shortcuts" to WidgetSize.S4X1
        )
            .map { (name, size) -> ready.single { it.name == name && it.size == size } }
        // Each card's place, as a page from 0.5.14 gets them at its first start.
        val places = WidgetPlacement.placeMissing(
            cards.mapIndexed { i, shot ->
                PlacedWidget(
                    null,
                    WidgetSource.script("gallery$i"),
                    0L,
                    WidgetSizes.heightDp(shot.size, pageDp),
                    i,
                    span = shot.size.span
                )
            },
        )
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    androidx.compose.foundation.layout.Column(
                        Modifier
                            .testTag(SHOT)
                            .width((pageDp + 2 * WidgetLayout.GAP_DP).dp)
                            .background(Term.bg)
                            .padding(vertical = 8.dp),
                    ) {
                        StripLine("Widgets", listOf(PageMark(PageKind.WIDGETS, current = true), PageMark(PageKind.LOG, current = false)))
                        WidgetGrid(
                            WidgetLayout.GAP_DP.dp,
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = WidgetLayout.GAP_DP.dp, vertical = 4.dp),
                        ) {
                            cards.forEachIndexed { i, shot ->
                                Box(Modifier.gridPlace(places[i])) {
                                    // A shot with a cover shows it on play or pause ([AlbumArt.BUTTON]), not the default None.
                                    CompositionLocalProvider(LocalWidgetLook provides siteLookOf(shot), LocalAlbumArt provides AlbumArt.BUTTON) {
                                    WidgetCard(
                                        title = shot.title,
                                        height = WidgetSizes.heightDp(shot.size, pageDp).dp,
                                        spec = shot.spec,
                                        note = null,
                                        description = WidgetWords.description(
                                            shot.title,
                                            shot.spec,
                                            now,
                                            zone,
                                            clock24 = true
                                        ),
                                    )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val file = File(out, "widgets-page.png")
        file.outputStream().use {
            compose.onNodeWithTag(SHOT).captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue("${file.name} is empty", file.length() > 0)
    }

    /** The website's palette: the `theme` and `light` arguments, else Kolahal's default theme, dark. */
    private fun sitePalette() = Palettes.named(
        arguments.getString("theme") ?: Keys.THEME.default,
        arguments.getString("light") != "true"
    )

    /** [shot]'s look on the website: the `look` argument, else its [siteLook]. */
    private fun siteLookOf(shot: Shot): WidgetLook =
        WidgetLook.named(arguments.getString("look"))
            ?: siteLook(shot.name.removePrefix("kind-"), WidgetJson.kindOf(shot.spec))

    /** Draws each of [all] and saves it in the app's files, in [dir], with a list of them. */
    private fun draw(all: List<Shot>, dir: String) {
        val out = checkNotNull(context.getExternalFilesDir(dir)) { "no external files" }
        out.listFiles()?.forEach { it.delete() }
        assertEquals("two pictures have one name", all.size, all.map { it.file }.toSet().size)

        // A wave moves for as long as it is drawn. So the test moves the clock itself.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    val shot = shown
                    if (shot != null) key(shot) {
                        CompositionLocalProvider(
                            LocalWidgetsShown provides shot.inView,
                            LocalWidgetLook provides shot.look,
                            LocalBattery provides shot.battery,
                            LocalChosenColor provides shot.color,
                            LocalDoneMark provides shot.doneMark,
                            LocalHiddenParts provides shot.hidden,
                            LocalEmptyAdd provides shot.add?.let { EmptyAdd(it) {} },
                            // A shot with a cover shows it on play or pause, not the default None.
                            LocalAlbumArt provides AlbumArt.BUTTON
                        ) {
                            // The page's color shows around the card's round corners.
                            Box(
                                Modifier
                                    .testTag(SHOT)
                                    .background(Term.bg)
                                    .padding(MARGIN_DP.dp)
                            ) {
                                Box(Modifier.width(widthOf(shot).dp)) {
                                    WidgetCard(
                                        title = shot.title,
                                        height = heightOf(shot).dp,
                                        spec = shot.spec,
                                        note = null,
                                        description = WidgetWords.description(
                                            shot.title,
                                            shot.spec,
                                            now,
                                            zone,
                                            clock24 = true
                                        ),
                                        onTap = if (shot.taps) ({ _: WidgetTap -> }) else null,
                                        body = shot.body,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val cards = ArrayList<String>()
        var cut = 0
        for (shot in all) {
            shown = shot
            // A wave grows to its full height in about half a second.
            compose.mainClock.advanceTimeBy(if (shot.inView) 1_200 else 200)
            if (shot.spec is WidgetSpec.Image) waitForPicture(shot)
            if (hasScene(shot)) waitForScene(shot)
            compose.waitForIdle()
            val picture = compose.onNodeWithTag(SHOT).captureToImage().asAndroidBitmap()
            val file = File(out, shot.file)
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("${shot.file} is empty", file.length() > 0)
            val texts = cutTexts(compose)
            if (texts.isNotEmpty()) android.util.Log.w("WidgetGallery", "${shot.file} cuts off ${texts.joinToString { "'$it'" }}")
            cut += texts.size
            val noted = if (texts.isEmpty()) "" else ""","cut":[${texts.joinToString(",", transform = JSONObject::quote)}]"""
            cards += """{"name":"${shot.name}-${shot.shape}","w":${widthOf(shot)},"h":${heightOf(shot)}$noted}"""
        }
        android.util.Log.i("WidgetGallery", "$dir: $cut texts cut off on ${all.size} cards")
        val density = context.resources.displayMetrics.density
        File(
            out,
            "manifest.json"
        ).writeText(
            """{"density":$density,"pageDp":$pageDp,"margin":$MARGIN_DP,"cards":[${
                cards.joinToString(
                    ","
                )
            }]}"""
        )
        assertEquals(all.size + 1, out.listFiles()?.size)
    }

    /** Waits until the card in view draws its picture. The file is read off the main thread. */
    private fun waitForPicture(shot: Shot) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (compose.onAllNodes(hasTestTag("widget-picture"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        ) {
            assertTrue(
                "${shot.file}: the picture didn't load",
                SystemClock.uptimeMillis() < deadline
            )
            Thread.sleep(20)
            compose.mainClock.advanceTimeByFrame()
        }
    }

    /** Whether [shot] draws a scene behind its stat ([StatScene]): Plain, Tonal and Bold, from Android 13. */
    private fun hasScene(shot: Shot): Boolean =
        (shot.spec as? WidgetSpec.Stat)?.scene != null &&
                shot.look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.BOLD) &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU

    /**
     * Waits until the card in view draws its scene. The shader is read and compiled off the main
     * thread, and the card draws it at the next frame after that: this test moves the clock itself.
     */
    private fun waitForScene(shot: Shot) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (compose.onAllNodes(hasTestTag(STAT_SCENE_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        ) {
            assertTrue(
                "${shot.file}: the scene wasn't drawn",
                SystemClock.uptimeMillis() < deadline
            )
            Thread.sleep(20)
            compose.mainClock.advanceTimeByFrame()
        }
        // One more frame, so the layer has its effect.
        compose.mainClock.advanceTimeByFrame()
    }

    // ---- what the cards hold ------------------------------------------------------------------

    private fun base(title: String? = null, icon: String? = null, color: ColorRole? = null) =
        WidgetBase(title = title, icon = icon, color = color)

    private fun link(n: Int) = WidgetTap(url = "https://example.com/$n")

    /** A time of day on the day [daysOn] days from today, in seconds. */
    private fun at(daysOn: Long, hour: Int, minute: Int): Long =
        today.plusDays(daysOn).atTime(hour, minute).atZone(zone).toEpochSecond()

    private val media = OwnCards.media(
        NowPlaying(
            pkg = "com.example.music",
            app = "Music",
            title = "Gymnopédie No. 1",
            artist = "Erik Satie",
            // Speed 0: the position stays at 1:12 while the picture is taken.
            state = PlaybackState.STATE_PLAYING,
            position = 72_000,
            positionAt = nowMs,
            speed = 0f,
            duration = 185_000,
            idleSince = 0,
        ),
    )

    /** The same track from a player that gives its cover and can seek: on the page its bar is a slider. */
    private val mediaCover = media.copy(canSeek = true, cover = album())

    /** The card with nothing playing: the player that played last, with Play. */
    private val mediaLast = OwnCards.lastPlayed(
        com.mtwabpin.kolahal.control.LastPlayer(
            "com.example.music",
            "Music",
            "Clair de lune",
            "Claude Debussy"
        )
    )

    private val room =
        listOf(23.5f, 23.1f, 22.7f, 22.4f, 22.6f, 23.3f, 24.2f, 25.1f, 25.8f, 26.0f, 25.5f, 24.6f)

    /** Five weeks of a habit, the oldest day first: one day in seven missed, and two more. The last five, today too, are done. */
    private val habitDays = List(35) { if (it % 7 == 1 || it == 12 || it == 26) 0f else 1f }

    /** Unlocks a day, as the mockup has them, for dots that are as large as their value. */
    private val unlockDays = listOf(
        44f, 38f, 52f, 47f, 61f, 30f, 28f, 46f, 41f, 55f, 49f, 58f, 33f, 26f, 40f, 45f, 50f,
        43f, 62f, 35f, 31f, 47f, 39f, 53f, 48f, 57f, 29f, 27f, 45f, 40f, 51f, 44f, 42f,
    )

    /** Seven days of a habit, the oldest first: one missed, the others done. */
    private val habitWeek = WidgetSpec.Chart(
        base("Exercise", "check", ColorRole.GOOD),
        listOf(1f, 0f, 1f, 1f, 1f, 1f, 1f),
        style = "dots",
        value = "5",
        label = "Days in a row"
    )

    /** A habit's card, done today: five days in a row. */
    private val habit = WidgetSpec.Chart(
        base("Exercise", "check", ColorRole.GOOD).copy(note = "Done today"),
        habitDays,
        style = "dots",
        value = "5",
        label = "Days in a row"
    )

    /** Three days as forecast.js sends them: each with its sky, its low and high, and a bar from the one to the other. */
    private val forecast = WidgetSpec.Rows(
        base("Tokyo", "sun", ColorRole.INFO),
        listOf(
            WidgetSpec.Row(
                "Sat",
                detail = "Clear",
                trailing = "22–31°",
                icon = "sun",
                range = WidgetSpec.Range(22f, 31f)
            ),
            WidgetSpec.Row(
                "Sun",
                detail = "Overcast",
                trailing = "21–30°",
                icon = "cloud",
                range = WidgetSpec.Range(21f, 30f)
            ),
            WidgetSpec.Row(
                "Mon",
                detail = "Rain",
                trailing = "20–27°",
                icon = "rain",
                range = WidgetSpec.Range(20f, 27f)
            ),
        ),
    )

    /** A countdown to a day 26 days on, as a dot a day: the trip was booked 14 days ago. */
    private val countdownDots = WidgetSpec.Countdown(
        base("Paris", color = ColorRole.LINK),
        to = today.plusDays(26).atStartOfDay(zone).toEpochSecond(),
        from = today.minusDays(14).atStartOfDay(zone).toEpochSecond(),
        label = "A dot a day",
        style = "dots"
    )

    /** The same day as a calendar page. */
    private val countdownPage = WidgetSpec.Countdown(
        base("Paris trip", color = ColorRole.LINK),
        to = today.plusDays(26).atStartOfDay(zone).toEpochSecond(),
        style = "page"
    )

    /** Events from the time of the run, as the mockup has them: on now, then after free time. */
    private val agendaNow = WidgetSpec.Agenda(
        base("Agenda"),
        listOf(
            WidgetSpec.Event("Team call", now - 54 * 60, now + 36 * 60, color = ColorRole.ACCENT),
            WidgetSpec.Event("Lunch", now + 126 * 60, now + 186 * 60, where = "Lisbon office", color = ColorRole.WARN),
            WidgetSpec.Event("Dentist", now + 276 * 60, now + 321 * 60, color = ColorRole.BAD),
        ),
    )

    /** One or two cards for each kind, with the mockup's examples. */
    private fun kinds(): List<Shot> = listOf(
        Shot(
            "kind-stat", WidgetSize.S2X2, "Site visits",
            WidgetSpec.Stat(
                base("Site visits", "up"),
                value = "1,284",
                label = "today",
                delta = "+2.4%",
                trend = "up",
                more = listOf(
                    WidgetSpec.Small("312", "new"),
                    WidgetSpec.Small("4.1", "minutes"),
                    WidgetSpec.Small("38%", "mobile")
                ),
            ),
        ),
        Shot(
            "kind-stat",
            WidgetSize.S1X1,
            "Weather",
            WidgetSpec.Stat(base("Weather"), value = "27°", label = "Sunny")
        ),
        // A number over its recent ones (sheet 2): the week's steps, and a rate.
        Shot(
            "kind-stat-points", WidgetSize.S2X1, "Steps",
            WidgetSpec.Stat(
                base("Steps"), value = "6,240", label = "7 days",
                points = listOf(5120f, 7400f, 4310f, 8020f, 6650f, 3980f, 6240f),
            ),
        ),
        Shot(
            "kind-stat-points", WidgetSize.S2X2, "1 EUR in USD",
            WidgetSpec.Stat(
                base("1 EUR in USD", color = ColorRole.INFO), value = "1.0824", label = "this week",
                delta = "+0.4%", trend = "up",
                points = listOf(1.0781f, 1.0802f, 1.0769f, 1.0795f, 1.0811f, 1.0818f, 1.0824f),
            ),
        ),
        // On a scene (sheet 5). The shader is compiled off the main thread: a picture taken too early has the plain card.
        Shot(
            "kind-stat-scene", WidgetSize.S2X1, "Lisbon",
            WidgetSpec.Stat(base("Lisbon"), value = "14°", label = "Clear night", scene = "pond"),
            inView = true,
        ),
        Shot(
            "kind-stat-scene", WidgetSize.S4X2, "Nairobi",
            WidgetSpec.Stat(
                base("Nairobi", "sun"), value = "31°", label = "Sunny", scene = "dunes",
                more = listOf(
                    WidgetSpec.Small("31°", "15:00"),
                    WidgetSpec.Small("27°", "18:00"),
                    WidgetSpec.Small("22°", "21:00")
                ),
            ),
            inView = true,
        ),
        // Poster (sheet 3): a stat, a countdown and a clock.
        Shot(
            "kind-poster-stat", WidgetSize.S1X1, "Lisbon",
            WidgetSpec.Stat(base("Lisbon"), value = "27°"),
            look = WidgetLook.POSTER,
        ),
        Shot(
            "kind-poster-stat", WidgetSize.S2X1, "Air",
            WidgetSpec.Stat(base("Air", color = ColorRole.WARN), value = "118", label = "AQI"),
            look = WidgetLook.POSTER,
        ),
        Shot(
            "kind-poster-countdown", WidgetSize.S2X1, "Paris",
            WidgetSpec.Countdown(base("Paris", color = ColorRole.INFO), to = now + 36 * 86_400 + 3_600, style = "days"),
            look = WidgetLook.POSTER,
        ),
        Shot(
            "kind-poster-clock", WidgetSize.S2X2, "Tokyo",
            WidgetSpec.Clock(base("Tokyo"), listOf(WidgetSpec.Zone("Asia/Tokyo", "Tokyo"))),
            look = WidgetLook.POSTER,
        ),
        // Shape with another shape than the card's own (sheet 14), named here as a script names it.
        Shot(
            "kind-shape-stat", WidgetSize.S1X1, "Air",
            WidgetSpec.Stat(base("Air", color = ColorRole.WARN).copy(shape = WidgetShape.CLOVER8), value = "118", label = "AQI"),
            look = WidgetLook.SHAPE,
        ),
        Shot(
            "kind-shape-stat", WidgetSize.S2X2, "Streak",
            WidgetSpec.Stat(base("Streak").copy(shape = WidgetShape.BURST), value = "128", label = "days"),
            look = WidgetLook.SHAPE,
        ),
        Shot(
            "kind-shape-progress", WidgetSize.S2X1, "Lisbon",
            WidgetSpec.Progress(base("Lisbon").copy(shape = WidgetShape.SUN), value = 72f, max = 100f, label = "Trip saved"),
            look = WidgetLook.SHAPE,
        ),
        // Three of the shapes the settings page adds (sheet 18): a gem, an arch and a pill.
        Shot(
            "kind-shape-gem", WidgetSize.S1X1, "Paris",
            WidgetSpec.Stat(base("Paris", color = ColorRole.INFO).copy(shape = WidgetShape.GEM), value = "118", label = "AQI"),
            look = WidgetLook.SHAPE,
        ),
        Shot(
            "kind-shape-arch", WidgetSize.S2X2, "Nairobi",
            WidgetSpec.Stat(base("Nairobi", "sun").copy(shape = WidgetShape.ARCH), value = "31°", label = "Sunny"),
            look = WidgetLook.SHAPE,
        ),
        Shot(
            "kind-shape-pill", WidgetSize.S2X1, "Tokyo",
            WidgetSpec.Stat(base("Tokyo").copy(shape = WidgetShape.PILL), value = "6,240", label = "Steps today"),
            look = WidgetLook.SHAPE,
        ),
        // One card in three colors chosen on its settings page (sheet 14): its script gives warn.
        Shot(
            "kind-color-link", WidgetSize.S2X1, "Air",
            WidgetSpec.Stat(base("Air", color = ColorRole.WARN), value = "118", label = "AQI"),
            look = WidgetLook.BOLD,
            color = ColorRole.LINK,
        ),
        Shot(
            "kind-color-good", WidgetSize.S2X1, "Air",
            WidgetSpec.Stat(base("Air", color = ColorRole.WARN), value = "118", label = "AQI"),
            look = WidgetLook.BOLD,
            color = ColorRole.GOOD,
        ),
        Shot(
            "kind-color-text", WidgetSize.S2X1, "Air",
            WidgetSpec.Stat(base("Air", color = ColorRole.WARN), value = "118", label = "AQI"),
            look = WidgetLook.BOLD,
            color = ColorRole.TEXT,
        ),
        Shot(
            "kind-text", WidgetSize.S4X1, "Weather note",
            WidgetSpec.Text(
                base("Weather note"),
                "Carry an umbrella after 4 pm. Rain is likely until late evening, then the sky clears.",
                "Today · from your weather script"
            ),
        ),
        Shot(
            "kind-list", WidgetSize.S4X2, "Parcels",
            WidgetSpec.Rows(
                base("Parcels", "parcel"),
                listOf(
                    WidgetSpec.Row("Keyboard", "Out for delivery", "Today", color = ColorRole.GOOD),
                    WidgetSpec.Row("Books", "In transit · Nagpur", "Mon", color = ColorRole.INFO),
                    WidgetSpec.Row("Charger", "Delayed by 2 days", "Wed", color = ColorRole.WARN),
                    WidgetSpec.Row("Headphones", "Shipped", "Thu"),
                    WidgetSpec.Row("Desk lamp", "Ordered", "Fri"),
                    WidgetSpec.Row("USB cable", "Ordered", "Sat"),
                ),
            ),
        ),
        Shot(
            "kind-progress",
            WidgetSize.S1X1,
            "Goal",
            WidgetSpec.Progress(base("Goal"), value = 72f, max = 100f, label = "Goal")
        ),
        Shot(
            "kind-progress", WidgetSize.S2X1, "Usage",
            WidgetSpec.Progress(
                base("Usage"), value = 0f,
                items = listOf(
                    WidgetSpec.Bar("Storage", 41f, 64f, "41 / 64 GB", null),
                    WidgetSpec.Bar("Mobile data", 4.1f, 5f, "4.1 / 5 GB", ColorRole.WARN)
                ),
            ),
        ),
        // A gauge: the arc in good, warn and bad, filled to the value, and the word in its zone's color.
        Shot(
            "kind-gauge", WidgetSize.S2X2, "Air · Nairobi",
            WidgetSpec.Progress(
                base("Air · Nairobi"), value = 118f, max = 300f, label = "Unhealthy for some",
                style = "gauge", unit = "US AQI",
                zones = listOf(
                    WidgetSpec.GaugeZone(0f, ColorRole.GOOD),
                    WidgetSpec.GaugeZone(51f, ColorRole.WARN),
                    WidgetSpec.GaugeZone(151f, ColorRole.BAD),
                ),
            ),
        ),
        Shot(
            "kind-gauge", WidgetSize.S2X1, "Wind · Paris",
            WidgetSpec.Progress(
                base("Wind · Paris"), value = 34f, max = 80f, label = "Strong", style = "gauge",
                unit = "km/h",
                zones = listOf(
                    WidgetSpec.GaugeZone(0f, ColorRole.GOOD),
                    WidgetSpec.GaugeZone(20f, ColorRole.WARN),
                    WidgetSpec.GaugeZone(50f, ColorRole.BAD),
                ),
            ),
        ),
        // Nested rings: steps still under way is a wave.
        Shot(
            "kind-rings", WidgetSize.S4X2, "Today",
            WidgetSpec.Progress(
                base("Today"), value = 0f, style = "rings",
                items = listOf(
                    WidgetSpec.Bar("Steps", 6240f, 8000f, "6,240", ColorRole.ACCENT, moving = true),
                    WidgetSpec.Bar("Water", 5f, 8f, null, ColorRole.LINK, unit = "glasses"),
                    WidgetSpec.Bar("Sleep", 7.2f, 8f, "7:10", ColorRole.WARN, unit = "h"),
                    WidgetSpec.Bar("Stand", 4f, 12f, null, ColorRole.GOOD, unit = "h"),
                ),
            ),
            inView = true,
        ),
        Shot(
            "kind-rings", WidgetSize.S2X2, "Today",
            WidgetSpec.Progress(
                base("Today"), value = 0f, style = "rings",
                items = listOf(
                    WidgetSpec.Bar("Steps", 6240f, 8000f, "6,240", ColorRole.ACCENT, moving = true),
                    WidgetSpec.Bar("Water", 5f, 8f, "5/8", ColorRole.LINK),
                    WidgetSpec.Bar("Sleep", 7.2f, 8f, "7h 10", ColorRole.WARN),
                ),
            ),
            inView = true,
        ),
        // Stages: a parcel with each stage named, and a flight with the marks alone.
        Shot(
            "kind-stages", WidgetSize.S4X1, "Parcel",
            WidgetSpec.Progress(
                base("Parcel"), value = 0.4f, label = "By 18:00",
                stages = listOf("Ordered", "Shipped", "On its way", "Delivered"), stage = 3,
            ),
        ),
        Shot(
            "kind-stages", WidgetSize.S2X1, "Flight to Paris",
            WidgetSpec.Progress(
                base("Flight to Paris", color = ColorRole.LINK), value = 0f, label = "Gate 23",
                stages = listOf("Check-in", "Security", "Boarding", "Departed"), stage = 3,
            ),
        ),
        Shot(
            "kind-chart", WidgetSize.S2X2, "Room",
            WidgetSpec.Chart(
                base("Room", "temp", ColorRole.INFO),
                room,
                value = "24.6°",
                label = "now",
                labels = listOf("24 h ago", "now")
            ),
        ),
        Shot(
            "kind-chart",
            WidgetSize.S2X1,
            "Sensor",
            WidgetSpec.Chart(
                base("Sensor", color = ColorRole.INFO),
                room,
                value = "24.6°",
                label = "Room"
            )
        ),
        // Dots: a habit's days done and missed, today still open in the smaller card; and values by size.
        Shot("kind-dots", WidgetSize.S4X2, "Exercise", habit),
        Shot(
            "kind-dots",
            WidgetSize.S2X1,
            "Exercise",
            WidgetSpec.Chart(
                base("Exercise", "check"),
                habitDays.dropLast(1) + 0f,
                style = "dots",
                value = "4",
                label = "Days in a row"
            )
        ),
        Shot(
            "kind-dots",
            WidgetSize.S2X2,
            "Unlocks",
            WidgetSpec.Chart(
                base("Unlocks", "unlock", ColorRole.INFO).copy(note = "42 today"),
                unlockDays,
                style = "dots"
            )
        ),
        // A week of a habit: in Shape, a flower with a leaf for each day done.
        Shot("kind-dots-week", WidgetSize.S2X2, "Exercise", habitWeek),
        Shot("kind-dots-week", WidgetSize.S1X1, "Exercise", habitWeek),
        Shot(
            "kind-countdown", WidgetSize.S2X1, "Match starts",
            // 3:25:10 to go, and 72% of the wait is over.
            WidgetSpec.Countdown(
                base("Match starts", "bell", ColorRole.WARN),
                to = now + 12_310,
                from = now - 31_654,
                style = "clock"
            ),
        ),
        Shot(
            "kind-countdown", WidgetSize.S1X1, "Exam",
            WidgetSpec.Countdown(
                base("Exam", color = ColorRole.WARN),
                to = now + 12 * 86_400 + 3_600,
                label = "exam",
                style = "days"
            ),
        ),
        // In Shape, a sun that loses a ray as each day goes: 7 days left has 7 of its 12 rays, 2 days 2.
        Shot(
            "kind-countdown-sun", WidgetSize.S2X2, "Paris",
            WidgetSpec.Countdown(
                base("Paris", color = ColorRole.INFO),
                to = now + 7 * 86_400 + 3_600,
                label = "to Paris",
                style = "days"
            ),
        ),
        Shot(
            "kind-countdown-sun", WidgetSize.S1X1, "Paris",
            WidgetSpec.Countdown(
                base("Paris", color = ColorRole.INFO),
                to = now + 2 * 86_400 + 3_600,
                label = "to Paris",
                style = "days"
            ),
        ),
        // A dot a day (sheet 12): 40 days from the start, 14 of them over, today's ringed.
        Shot("kind-countdown-dots", WidgetSize.S2X2, "Paris", countdownDots),
        Shot("kind-countdown-dots", WidgetSize.S2X1, "Paris", countdownDots),
        // The date as a calendar page: the month on a band, the day, the weekday, and when.
        Shot("kind-countdown-page", WidgetSize.S2X1, "Paris trip", countdownPage),
        Shot("kind-countdown-page", WidgetSize.S2X2, "Paris trip", countdownPage.copy(from = now - 14 * 86_400)),
        Shot(
            "kind-buttons", WidgetSize.S2X2, "Timer",
            WidgetSpec.Buttons(
                base("Timer"),
                listOf(
                    "5 min" to "5",
                    "10 min" to "10",
                    "25 min" to "25",
                    "Stop" to "stop"
                ).map { (label, args) -> WidgetSpec.Button(label, WidgetTap(args = args)) },
            ),
        ),
        Shot(
            "kind-toggles", WidgetSize.S2X1, "Home",
            WidgetSpec.Toggles(
                base("Home"),
                listOf(
                    WidgetSpec.Toggle("Lamp", on = true, tap = WidgetTap(args = "lamp")),
                    WidgetSpec.Toggle("Fan", on = false, tap = WidgetTap(args = "fan"))
                ),
            ),
        ),
        // One switch on a wide card: it sits in the middle, no wider than a switch gets, or fills the row with Lab's Card layouts.
        Shot(
            "kind-toggle-one", WidgetSize.S4X1, "Home",
            WidgetSpec.Toggles(
                base("Home"),
                listOf(
                    WidgetSpec.Toggle(
                        "Do Not Disturb",
                        on = true,
                        tap = WidgetTap(args = "dnd")
                    )
                )
            ),
        ),
        Shot(
            "kind-clock", WidgetSize.S2X1, "Clocks",
            WidgetSpec.Clock(
                base("Clocks", color = ColorRole.LINK),
                listOf(
                    WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                    WidgetSpec.Zone("Europe/London", "London")
                )
            ),
        ),
        Shot(
            "kind-agenda", WidgetSize.S2X2, "Matches",
            // No ends: the events stay for the whole day, at whatever hour the test runs.
            WidgetSpec.Agenda(
                base("Matches", "trophy", ColorRole.INFO),
                listOf(
                    WidgetSpec.Event("IND v NZ", at(0, 19, 30)),
                    WidgetSpec.Event("AUS v ENG", at(1, 14, 0)),
                    WidgetSpec.Event("SA v PAK", at(1, 19, 30))
                ),
            ),
        ),
        // More events than fit on a low card and beside a date: with Lab's Card layouts "+3 more" is said, and tomorrow's day is never cut.
        *listOf(WidgetSize.S4X1, WidgetSize.S4X2, WidgetSize.S2X2).map { size ->
            Shot(
                "kind-agenda-more", size, "Calendar",
                WidgetSpec.Agenda(
                    base("Calendar", "calendar", ColorRole.INFO),
                    listOf(
                        WidgetSpec.Event("Design review", at(0, 23, 30)),
                        WidgetSpec.Event("Dentist appointment", at(1, 9, 0), where = "Main Street 4"),
                        WidgetSpec.Event("Lunch with the team", at(1, 13, 0)),
                        WidgetSpec.Event("Gym", at(1, 18, 0)),
                        WidgetSpec.Event("Piano lesson", at(2, 16, 0)),
                    ),
                ),
            )
        }.toTypedArray(),
        // The Now look (sheet 10): a call 60% through, an hour and a half free, then lunch and the dentist.
        Shot("kind-agenda-now", WidgetSize.S4X1, "Agenda", agendaNow, look = WidgetLook.NOW),
        Shot("kind-agenda-now", WidgetSize.S4X2, "Agenda", agendaNow, look = WidgetLook.NOW),
        Shot("kind-media", WidgetSize.S4X1, "Now playing", media),
        Shot("kind-media-cover", WidgetSize.S4X1, "Now playing", mediaCover, taps = true),
        Shot(
            "kind-image", WidgetSize.S2X2, "Photo of the day",
            WidgetSpec.Image(
                base("Photo of the day"),
                image = HILLS,
                alt = "Hills at sunrise",
                caption = "Sunrise over the ghats"
            ),
            inView = true,
        ),
        // In Shape, the picture in a clover with the caption beside it.
        Shot(
            "kind-image", WidgetSize.S2X1, "Today",
            WidgetSpec.Image(
                base("Today"),
                image = HILLS,
                alt = "Hills at sunrise",
                caption = "Sunrise over the hills"
            ),
            inView = true,
        ),
        // A game of chess whose running clock counts down, a match with possession as its bar, and the narrow card.
        Shot("kind-versus", WidgetSize.S4X1, "Blitz", chess, inView = true),
        Shot("kind-versus", WidgetSize.S2X2, "League", match),
        Shot("kind-versus", WidgetSize.S2X1, "League", match),
        // The sun by day, the sun at night under the horizon, and the moon with its next phases.
        Shot("kind-sky", WidgetSize.S2X2, "Lisbon", sunByDay),
        Shot("kind-sky", WidgetSize.S2X1, "Nairobi", sunByDay.copy(base = base("Nairobi", color = ColorRole.WARN))),
        Shot("kind-sky-night", WidgetSize.S2X2, "Lisbon", sunAtNight),
        Shot("kind-sky-moon", WidgetSize.S2X2, "Moon", moon),
        Shot("kind-sky-moon", WidgetSize.S2X1, "Moon", moon),
    ) + everySize()

    /** The kinds of Kolahal 1.12.0 from tiles on, and a countdown's `since`: the reference's own examples, at every size their kind has. */
    private fun everySize(): List<Shot> = (ReferenceExamples.widgets + ReferenceExamples.variants)
        .filter { it.kind >= WidgetKind.TILES && it.kind != WidgetKind.MEDIA && !it.kind.pageOnly || it.name == "countdown-since" }
        .flatMap { ex -> ex.kind.sizes.map { size -> Shot("kind-${ex.name}", size, ex.title, ex.spec(now, zone)) } }

    /** A game of blitz: Black to move, its clock running. */
    private val chess = WidgetSpec.Versus(
        base("Blitz"),
        listOf(
            WidgetSpec.Side("Iris Novak", mark = "IN", detail = "2214 · White", clock = 252),
            WidgetSpec.Side("Tomas Brandt", mark = "TB", detail = "2187 · Black", clock = 238),
        ),
        turn = 2,
        moving = true,
        line = "31. Nf3",
        badge = "3+2",
    )

    /** A match in its 67th minute, with possession as the bar. */
    private val match = WidgetSpec.Versus(
        base("League"),
        listOf(
            WidgetSpec.Side("Lisbon", value = 58f),
            WidgetSpec.Side("Paris", value = 42f),
        ),
        score = "2–1",
        line = StyledText.color(ColorRole.ACCENT, "64' Goal") + " · Possession",
        badge = "67'",
    )

    /** The sun up four hours ago and down in five: by day whenever the test runs. */
    private val sunByDay = WidgetSpec.Sky(base("Lisbon", color = ColorRole.WARN), rises = now - 4 * 3600, sets = now + 5 * 3600)

    /** The sun down eight hours ago and up again in six: at night whenever the test runs. */
    private val sunAtNight = WidgetSpec.Sky(base("Lisbon", color = ColorRole.WARN), rises = now + 6 * 3600, sets = now + 16 * 3600)

    /** The moon, 78% lit and waxing, up two hours ago, with its next three phases. */
    private val moon = WidgetSpec.Sky(
        base("Moon", color = ColorRole.LINK),
        rises = now - 2 * 3600,
        sets = now + 11 * 3600,
        phase = 0.78f,
        waxing = true,
        phases = listOf(
            WidgetSpec.Phase(1f, waxing = true, at = at(3, 4, 0)),
            WidgetSpec.Phase(0.5f, waxing = false, at = at(10, 9, 0)),
            WidgetSpec.Phase(0f, waxing = false, at = at(17, 22, 0)),
        ),
    )

    /** The ready-made widgets of the mockup: the shared plugins' cards, and Kolahal's own. */
    private fun readyMade(): List<Shot> {
        val weather = WidgetSpec.Stat(
            base("Tokyo", "sun"), value = "27°", label = "Sunny",
            more = listOf(WidgetSpec.Small("62%", "humidity"), WidgetSpec.Small("9 km/h", "wind")),
        )
        // As aqi.js writes it on the US scale: a gauge to 300, a zone for each color of its bands.
        val aqi = WidgetSpec.Progress(
            base("Tokyo", "wind", ColorRole.WARN),
            value = 118f,
            max = 300f,
            text = "118",
            label = "Unhealthy for sensitive groups",
            style = "gauge",
            unit = "US AQI",
            zones = listOf(
                WidgetSpec.GaugeZone(0f, ColorRole.GOOD),
                WidgetSpec.GaugeZone(51f, ColorRole.WARN),
                WidgetSpec.GaugeZone(151f, ColorRole.BAD),
            ),
        )
        // Its label as countdown.lua writes it: "to 20 December".
        val goaDay = today.plusDays(37)
        val goa = WidgetSpec.Countdown(
            base("Goa trip", "calendar", ColorRole.LINK),
            to = goaDay.atStartOfDay(zone).toEpochSecond(),
            label = "to ${
                goaDay.format(
                    java.time.format.DateTimeFormatter.ofPattern(
                        "d MMMM",
                        java.util.Locale.ENGLISH
                    )
                )
            }",
            style = "days",
            reached = "Today",
        )
        val headlines = listOf(
            "Show HN: A terminal launcher for Android" to "412",
            "SQLite as a document database" to "368",
            "The unreasonable effectiveness of plain text" to "301",
            "Why your battery percentage lies" to "274",
            "A font made of one line" to "253",
            "Notes on writing a small Lua VM" to "197",
            "The last floppy disk factory" to "166",
            "Ask HN: What do you self-host?" to "140",
        )
        val feed = listOf(
            "Release notes 2.4",
            "Faster test runs",
            "Lua tables guide",
            "A week with tiling",
            "Pixel fonts",
            "Small tools",
            "Reading logs",
            "Old phones"
        )
        val battery = Status(batteryPct = 68, charging = true, network = "wifi")
        val halfFull = Status(batteryPct = 48, network = "wifi")
        val low = Status(batteryPct = 11, network = "cell")
        val week = listOf(41f, 58f, 37f, 64f, 52f, 71f, 46f)
        val ago = listOf("6 days ago", "today")
        val todos = listOf(
            "Pay electricity bill",
            "Book train tickets",
            "Call the plumber",
            "Renew the passport",
            "Water the plants"
        )
        val calendar = listOf(
            AgendaEvent(
                1,
                "Team call",
                at(0, 10, 0) * 1000,
                at(0, 10, 30) * 1000,
                allDay = false,
                where = "Meet",
                calendar = 1
            ),
            AgendaEvent(
                2,
                "Dentist",
                at(0, 15, 30) * 1000,
                at(0, 16, 15) * 1000,
                allDay = false,
                where = "MG Road",
                calendar = 2
            ),
            // The calendar keeps an all-day event at midnight UTC.
            AgendaEvent(
                3,
                "Mum's birthday",
                today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                today.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                allDay = true,
                calendar = 3
            ),
        )
        // As read at the start of the day. Without the ends, no event drops out or says "now" at the hour of the run.
        val agenda = OwnCards.agenda(
            calendar,
            zone,
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            ProductivityCommands.DEFAULT_AGENDA_DAYS
        ).let { a -> a.copy(events = a.events.map { it.copy(ends = null) }) }
        val reminders = listOf(
            Reminder(1, nowMs + 42 * 60_000, "Call the bank"),
            Reminder(2, at(1, 7, 0) * 1000, "Water plants"),
            Reminder(3, at(3, 9, 0) * 1000, "Pay rent")
        )
        // With reminders and todos among the events, as a new Agenda card has them.
        val agendaPlans = OwnCards.plans(
            calendar,
            listOf(Reminder(1, at(0, 23, 30) * 1000, "Call the bank"), Reminder(2, at(1, 7, 0) * 1000, "Water plants")),
            listOf(
                Todo(1, "Post the letter", done = false, dueDay = today.minusDays(1), rank = 1),
                Todo(2, "Pay the rent", done = false, dueDay = today, rank = 2),
                Todo(3, "Pick up the parcel", done = false, dueDay = today.plusDays(1), rank = 3),
            ),
            zone,
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            ProductivityCommands.DEFAULT_AGENDA_DAYS
        ).let { a -> a.copy(events = a.events.map { it.copy(ends = null) }) }
        // The Next look: 3 of 7 ticked, the next one first.
        val nextList = listOf("Pay electricity bill", "Book train tickets", "Post the letter")
            .mapIndexed { i, text -> Todo(i + 1L, text, done = true) } +
                listOf("Book the dentist", "Renew the passport", "Water the plants", "Call the plumber")
                    .mapIndexed { i, text -> Todo(i + 4L, text, done = false) }
        val nextTodos = OwnDesigns.nextTodos(nextList)
        val timeline = checkNotNull(OwnDesigns.timeline(reminders, nowMs, zone, clock24 = true))
        val notes = listOf(
            Note(3, "Parcel comes Tuesday. The gate code is with the guard.", nowMs),
            Note(2, "Wi-Fi in Lisbon: blue-heron-42", nowMs - 86_400_000L),
            Note(1, "Book: The Dispossessed", nowMs - 3 * 86_400_000L)
        )
        val stack = checkNotNull(OwnDesigns.stack(notes, zone, clock24 = true))
        val shortcuts = listOf(
            Shortcut("torch", "torch", "torch"),
            Shortcut("dnd", "dnd", "moon"),
            Shortcut("todo", "todo", "check"),
            Shortcut("maps", "maps", "pin")
        )
        val releases = WidgetSpec.Rows(
            base("Releases", "code", ColorRole.LINK),
            listOf(
                Triple("neovim/neovim", "3 days ago", "v0.11.4"),
                Triple("junegunn/fzf", "1 week ago", "v0.65"),
                Triple("lua/lua", "2 weeks ago", "v5.4.8")
            )
                .mapIndexed { i, (repo, age, tag) ->
                    WidgetSpec.Row(
                        repo,
                        age,
                        tag,
                        tap = link(i)
                    )
                },
        )
        val noMatch = WidgetSpec.Rows(
            base(icon = "cricket", color = ColorRole.GOOD),
            emptyList(),
            empty = "No live match",
            emptyDetail = "Next: India v Australia · Sat 14:00",
        )
        val unlocks = WidgetSpec.Chart(
            base("Unlocks", "unlock", ColorRole.INFO),
            week,
            style = "bars",
            min = 0f,
            max = 71f,
            value = "46",
            label = "unlocks today",
            labels = ago
        )
        return listOf(
            Shot("weather", WidgetSize.S2X1, "Tokyo", weather),
            Shot("weather", WidgetSize.S1X1, "Tokyo", weather),
            // A long word at the end of a wide card, whole with Lab's Card layouts.
            Shot("weather-long", WidgetSize.S2X1, "Reykjavik", weather.copy(label = "Thunderstorm")),
            Shot("aqi", WidgetSize.S2X2, "Tokyo", aqi),
            Shot("aqi", WidgetSize.S1X1, "Tokyo", aqi),
            Shot("forecast", WidgetSize.S2X2, "Tokyo", forecast),
            Shot("forecast", WidgetSize.S4X2, "Tokyo", forecast),
            // The larger card has a start, for its bar: 55% of the wait is over.
            Shot("countdown-date", WidgetSize.S2X2, "Goa trip", goa.copy(from = now - 44 * 86_400)),
            Shot("countdown-date", WidgetSize.S2X1, "Goa trip", goa),
            // With a start the label is beside the number, which stays whole also beside a long date.
            Shot("countdown-date-bar", WidgetSize.S2X1, "Goa trip", goa.copy(from = now - 44 * 86_400)),
            Shot(
                "countdown-long-date-bar", WidgetSize.S2X1, "Goa trip",
                goa.copy(to = today.plusDays(267).atStartOfDay(zone).toEpochSecond(), from = now - 44 * 86_400, label = "To 23 September 2027"),
            ),
            Shot("countdown-date-bar", WidgetSize.S4X1, "Goa trip", goa.copy(from = now - 44 * 86_400)),
            Shot("countdown-clock-bar", WidgetSize.S2X1, "Goa trip", goa.copy(to = now + 5 * 3600 + 720, from = now - 86_400, style = "clock")),
            Shot("countdown-date", WidgetSize.S1X1, "Goa trip", goa),
            Shot(
                "hn", WidgetSize.S4X2, "Hacker News",
                WidgetSpec.Rows(
                    base("Hacker News", "news", ColorRole.WARN),
                    headlines.mapIndexed { i, (title, points) ->
                        WidgetSpec.Row(
                            title,
                            trailing = points,
                            tap = link(i)
                        )
                    }),
            ),
            Shot(
                "feed",
                WidgetSize.S2X2,
                "My feed",
                WidgetSpec.Rows(
                    base("My feed", "feed", ColorRole.LINK),
                    feed.mapIndexed { i, title -> WidgetSpec.Row(title, tap = link(i)) })
            ),
            Shot(
                "quote", WidgetSize.S2X2, "Quote of the day",
                WidgetSpec.Text(
                    base("Quote of the day", "quote"),
                    "Simplicity is prerequisite for reliability.",
                    "Edsger W. Dijkstra"
                ),
            ),
            Shot(
                "battery",
                WidgetSize.S2X1,
                BatteryCards.title(battery),
                BatteryCards.spec(battery)
            ),
            Shot(
                "battery",
                WidgetSize.S1X1,
                BatteryCards.title(battery),
                BatteryCards.spec(battery)
            ),
            // On battery, Shape gives the card a shape by its level: scalloped at 48%, spiky at 11%.
            Shot(
                "battery-level",
                WidgetSize.S2X2,
                BatteryCards.title(halfFull),
                BatteryCards.spec(halfFull),
                battery = halfFull
            ),
            Shot(
                "battery-low",
                WidgetSize.S1X1,
                BatteryCards.title(low),
                BatteryCards.spec(low),
                battery = low
            ),
            Shot("unlocks", WidgetSize.S2X2, "Unlocks", unlocks),
            Shot(
                "webnumber", WidgetSize.S2X1, "Living room",
                WidgetSpec.Stat(
                    base("Living room", "bolt", ColorRole.INFO),
                    value = "21.4",
                    unit = "°C",
                    label = "sensor at home"
                ),
            ),
            Shot(
                "webnumber",
                WidgetSize.S1X1,
                "Stars",
                WidgetSpec.Stat(base("Stars", "bolt", ColorRole.INFO), value = "847", label = "stars")
            ),
            Shot(
                "crypto", WidgetSize.S4X2, "Crypto",
                WidgetSpec.Rows(
                    base("Crypto", "chart"),
                    listOf(
                        WidgetSpec.Row("Bitcoin", "+1.8% today", "$97,420", color = ColorRole.GOOD),
                        WidgetSpec.Row("Ethereum", "−0.6% today", "$3,310", color = ColorRole.BAD),
                        WidgetSpec.Row("Solana", "+3.1% today", "$212", color = ColorRole.GOOD),
                    ),
                ),
            ),
            Shot(
                "shortcuts",
                WidgetSize.S4X1,
                "Shortcuts",
                checkNotNull(OwnCards.shortcuts(shortcuts))
            ),
            Shot("nowplaying", WidgetSize.S4X2, "Now playing", media),
            Shot("nowplaying-cover", WidgetSize.S4X2, "Now playing", mediaCover, taps = true),
            Shot(
                "nowplaying-seek",
                WidgetSize.S4X2,
                "Now playing",
                media.copy(canSeek = true),
                taps = true
            ),
            Shot("nowplaying-last", WidgetSize.S4X2, "Now playing", mediaLast, taps = true),
            Shot("nowplaying-last", WidgetSize.S4X1, "Now playing", mediaLast, taps = true),
            Shot(
                "todos",
                WidgetSize.S2X2,
                "Todos",
                OwnCards.todos(todos.mapIndexed { i, text -> Todo(i + 1L, text, done = false) }),
                doneMark = DoneMark.DOT,
            ),
            Shot("todos-next", WidgetSize.S2X2, "Todos", OwnCards.todos(nextList), body = nextTodosBody(nextTodos)),
            Shot("todos-next", WidgetSize.S4X1, "Todos", OwnCards.todos(nextList), body = nextTodosBody(nextTodos)),
            Shot("todos-next", WidgetSize.S4X2, "Todos", OwnCards.todos(nextList), body = nextTodosBody(nextTodos)),
            Shot("agenda", WidgetSize.S4X2, "Agenda", agenda),
            Shot("agenda-plans", WidgetSize.S4X2, "Agenda", agendaPlans),
            Shot("agenda-plans", WidgetSize.S4X4, "Agenda", agendaPlans),
            Shot("agenda-plans-bold", WidgetSize.S4X4, "Agenda", agendaPlans, look = WidgetLook.BOLD),
            Shot("agenda-plans-split", WidgetSize.S4X4, "Agenda", agendaPlans, look = WidgetLook.SPLIT),
            Shot("agenda-plans-now", WidgetSize.S4X4, "Agenda", agendaPlans, look = WidgetLook.NOW),
            Shot(
                "reminders",
                WidgetSize.S2X2,
                "Reminders",
                OwnCards.reminders(reminders, nowMs, zone, clock24 = true)
            ),
            Shot(
                "reminders-next",
                WidgetSize.S2X2,
                "Reminders",
                OwnCards.reminders(reminders, nowMs, zone, clock24 = true),
                body = timelineBody(timeline)
            ),
            Shot(
                "reminders-next",
                WidgetSize.S4X1,
                "Reminders",
                OwnCards.reminders(reminders, nowMs, zone, clock24 = true),
                body = timelineBody(timeline)
            ),
            Shot(
                "notes",
                WidgetSize.S2X1,
                "Notes",
                checkNotNull(
                    OwnCards.notes(
                        listOf(
                            Note(
                                1,
                                "Parcel comes Tuesday. The gate code is with the guard.",
                                nowMs
                            )
                        )
                    )
                )
            ),
            Shot(
                "notes-stack",
                WidgetSize.S2X2,
                "Notes",
                checkNotNull(OwnCards.notes(notes, zone = zone, clock24 = true)),
                body = noteStackBody(stack)
            ),
            Shot(
                "notes-stack",
                WidgetSize.S4X1,
                "Notes",
                checkNotNull(OwnCards.notes(notes, zone = zone, clock24 = true)),
                body = noteStackBody(stack)
            ),
            Shot(
                "worldclocks", WidgetSize.S2X2, "World clocks",
                WidgetSpec.Clock(
                    base("World clocks", "globe", ColorRole.LINK),
                    listOf(
                        WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                        WidgetSpec.Zone("Europe/London", "London"),
                        WidgetSpec.Zone("America/New_York", "New York")
                    ),
                ),
            ),
            // At 4×2 the places have their day strips.
            Shot(
                "worldclocks", WidgetSize.S4X2, "World clocks",
                WidgetSpec.Clock(
                    base("World clocks", "globe", ColorRole.LINK),
                    listOf(
                        WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                        WidgetSpec.Zone("Europe/London", "London"),
                        WidgetSpec.Zone("America/New_York", "New York")
                    ),
                ),
            ),
            Shot("habit", WidgetSize.S2X2, "Exercise", habit),
            Shot(
                "quicktoggles", WidgetSize.S4X1, "Quick toggles",
                WidgetSpec.Toggles(
                    base("Quick toggles"),
                    listOf(
                        WidgetSpec.Toggle(
                            "Do Not Disturb",
                            on = true,
                            tap = WidgetTap(args = "dnd"),
                            icon = "moon"
                        ),
                        WidgetSpec.Toggle(
                            "Work profile",
                            on = false,
                            tap = WidgetTap(args = "work"),
                            icon = "work"
                        ),
                    ),
                ),
            ),
            Shot(
                "currency", WidgetSize.S2X2, "1 USD",
                WidgetSpec.Rows(
                    base("1 USD", "money", ColorRole.INFO),
                    listOf(
                        "INR" to "84.40",
                        "EUR" to "0.92",
                        "GBP" to "0.79"
                    ).map { (to, rate) -> WidgetSpec.Row(to, trailing = rate) }),
            ),
            Shot("releases", WidgetSize.S4X2, "Releases", releases),
            Shot(
                "livescore", WidgetSize.S4X1, "Live cricket",
                // As cricket.js writes a chase: the runs against the target as the bar.
                WidgetSpec.Versus(
                    base(icon = "cricket", color = ColorRole.GOOD),
                    listOf(
                        WidgetSpec.Side("India", mark = "I", value = 237f, text = "40 ov", score = "237/4"),
                        WidgetSpec.Side("New Zealand", mark = "NZ", value = 63f, text = "50 ov", score = "299/8"),
                    ),
                    turn = 1,
                    moving = true,
                    line = "India require 63 runs with 60 balls remaining",
                    badge = "LIVE",
                ),
                inView = true,
            ),
            Shot(
                "comic", WidgetSize.S2X2, "xkcd",
                WidgetSpec.Image(
                    base("xkcd"),
                    image = COMIC,
                    alt = "Two stick figures talk",
                    caption = "Today's comic",
                    fit = "fit"
                ),
                inView = true,
            ),
            // With the name hidden on the card's settings page: the rows start at the top, and more show.
            // The lists have a row more than their named shots, so the one more is seen.
            Shot(
                "todos-noname",
                WidgetSize.S2X2,
                "Todos",
                OwnCards.todos(todos.mapIndexed { i, text -> Todo(i + 1L, text, done = false) }),
                doneMark = DoneMark.DOT,
                hidden = setOf(WidgetParts.NAME),
            ),
            Shot(
                "releases-noname", WidgetSize.S4X2, "Releases",
                releases.copy(items = releases.items + WidgetSpec.Row("sharkdp/bat", "3 weeks ago", "v0.25.0", tap = link(3))),
                hidden = setOf(WidgetParts.NAME),
            ),
            Shot(
                "reminders-noname",
                WidgetSize.S2X2,
                "Reminders",
                OwnCards.reminders(reminders + Reminder(4, at(4, 18, 0) * 1000, "Renew insurance"), nowMs, zone, clock24 = true),
                hidden = setOf(WidgetParts.NAME),
            ),
            Shot("agenda-noname", WidgetSize.S4X2, "Agenda", agenda, hidden = setOf(WidgetParts.NAME)),
            Shot("unlocks-noname", WidgetSize.S2X2, "Unlocks", unlocks, hidden = setOf(WidgetParts.NAME)),
            // Empty cards: the card's icon and its words, and Add todo or Add reminder on Kolahal's own.
            Shot(
                "todos-empty", WidgetSize.S2X2, "Todos", OwnCards.todos(emptyList()),
                doneMark = DoneMark.DOT,
                add = OwnCards.ADD_TODO,
            ),
            Shot(
                "reminders-empty", WidgetSize.S2X2, "Reminders",
                OwnCards.reminders(emptyList(), nowMs, zone, clock24 = true),
                add = OwnCards.ADD_REMINDER,
            ),
            Shot(
                "agenda-empty", WidgetSize.S4X2, "Agenda",
                OwnCards.agenda(
                    emptyList(),
                    zone,
                    today.atStartOfDay(zone).toInstant().toEpochMilli(),
                    ProductivityCommands.DEFAULT_AGENDA_DAYS
                ),
            ),
            Shot(
                "releases-empty", WidgetSize.S4X2, "Releases",
                WidgetSpec.Rows(base("Releases", "code", ColorRole.LINK), emptyList(), empty = "No releases yet"),
            ),
            // No `empty`: the card says "Nothing to show".
            Shot(
                "unused-empty", WidgetSize.S4X2, "Unused apps",
                WidgetSpec.Rows(base("Unused apps", "moon"), emptyList()),
            ),
            // As cricket.js and football.js write a day with no match: an empty list with the next one under its words.
            Shot("livescore-empty", WidgetSize.S4X1, "Live cricket", noMatch),
            Shot("livescore-empty", WidgetSize.S2X2, "Live cricket", noMatch),
            // Kolahal's own cards with nothing to show: Now playing before any player played, Notes, Shortcuts.
            Shot("nowplaying-empty", WidgetSize.S4X2, "Now playing", OwnCards.nowPlaying(true, null, null)),
            Shot("nowplaying-empty", WidgetSize.S4X1, "Now playing", OwnCards.nowPlaying(true, null, null)),
            Shot("notes-empty", WidgetSize.S2X2, "Notes", OwnCards.quiet(WidgetSource.NOTES, "No notes yet", OwnCards.NOTES_ICON)),
        )
    }

    // ---- the tall shapes ----------------------------------------------------------------------

    /**
     * Every kind with as much as it takes, Kolahal's own cards (`own-…`), and cards as our plugins fill
     * them where those have more or other parts (`plugin-…`): what [theTallShapesAreDrawnAndSaved] draws.
     * What follows `own-` is the card's id in [WidgetSource], which decides the looks it has.
     */
    private fun tallCards(): List<Shot> {
        fun card(
            name: String,
            title: String,
            spec: WidgetSpec,
            inView: Boolean = false,
            taps: Boolean = false,
            doneMark: DoneMark = DoneMark.CHECK,
        ) = Shot(name, WidgetSize.S2X2, title, spec, inView = inView, taps = taps, doneMark = doneMark)

        fun own(id: String, look: WidgetLook, title: String, spec: WidgetSpec, body: OwnBody) =
            Shot("own-$id", WidgetSize.S2X2, title, spec, look = look, body = body)

        val shortcuts = listOf(
            Shortcut("Torch", "torch", "torch"),
            Shortcut("DND", "dnd", "moon"),
            Shortcut("Todos", "todo", "check"),
            Shortcut("Maps", "maps", "pin"),
            Shortcut("Wi-Fi", "wifi", "wifi"),
            Shortcut("Music", "play", "music"),
            Shortcut("Weather", "weather", "sun"),
            Shortcut("Timer", "timer 5", "timer"),
        )
        val todos = listOf(
            "Pay electricity bill", "Book train tickets", "Call the plumber", "Renew the passport",
            "Water the plants", "Post the letter", "Book the dentist", "Fix the shelf", "Return the books", "Buy stamps",
        ).mapIndexed { i, text -> Todo(i + 1L, text, done = false, dueDay = if (i % 3 == 0) today.plusDays(i + 1L) else null) }
        // For the Next look: three more are done.
        val nextTodos = todos + List(3) { Todo(20L + it, "Done $it", done = true) }
        val reminders = listOf(
            Reminder(1, nowMs + 42 * 60_000, "Call the bank"),
            Reminder(2, at(1, 7, 0) * 1000, "Water plants"),
            Reminder(3, at(3, 9, 0) * 1000, "Pay rent"),
            Reminder(4, at(4, 18, 0) * 1000, "Renew insurance"),
        )
        val notes = listOf(
            Note(3, "Parcel comes Tuesday. The gate code is with the guard.", nowMs),
            Note(2, "Wi-Fi in Lisbon: blue-heron-42", nowMs - 86_400_000L),
            Note(1, "Book: The Dispossessed", nowMs - 3 * 86_400_000L),
        )
        // Without ends, no event drops out or says "now" at the hour of the run.
        val events = listOf(
            WidgetSpec.Event("Team call", at(0, 10, 0), where = "Meeting room 2", color = ColorRole.ACCENT),
            WidgetSpec.Event("Dentist", at(0, 15, 30), where = "Harbour Street", color = ColorRole.INFO),
            WidgetSpec.Event("Dinner with Asha", at(0, 19, 0), color = ColorRole.LINK),
            WidgetSpec.Event("Mum's birthday", at(1, 0, 0), allDay = true, color = ColorRole.WARN),
            WidgetSpec.Event("Train to Porto", at(1, 9, 15), where = "Platform 3", color = ColorRole.ACCENT),
            WidgetSpec.Event("Yoga", at(2, 18, 0), where = "Studio", color = ColorRole.INFO),
        )
        val airZones = listOf(
            WidgetSpec.GaugeZone(0f, ColorRole.GOOD),
            WidgetSpec.GaugeZone(51f, ColorRole.WARN),
            WidgetSpec.GaugeZone(151f, ColorRole.BAD),
        )
        val clocks = listOf(
            WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
            WidgetSpec.Zone("Europe/London", "London"),
            WidgetSpec.Zone("America/New_York", "New York"),
            WidgetSpec.Zone("Asia/Kolkata", "Mumbai"),
        )
        return listOf(
            // Kolahal's own cards.
            card("own-shortcuts", "Shortcuts", checkNotNull(OwnCards.shortcuts(shortcuts))),
            card("own-todos", "Todos", OwnCards.todos(todos, today = today, clock24 = true), doneMark = DoneMark.DOT),
            own("todos", WidgetLook.NEXT, "Todos", OwnCards.todos(nextTodos), nextTodosBody(OwnDesigns.nextTodos(nextTodos))),
            card("own-reminders", "Reminders", OwnCards.reminders(reminders, nowMs, zone, clock24 = true)),
            own(
                "reminders", WidgetLook.NEXT, "Reminders", OwnCards.reminders(reminders, nowMs, zone, clock24 = true),
                timelineBody(checkNotNull(OwnDesigns.timeline(reminders, nowMs, zone, clock24 = true)))
            ),
            card("own-notes", "Notes", checkNotNull(OwnCards.notes(notes, OwnCards.MAX_NOTES, zone, clock24 = true))),
            own(
                "notes", WidgetLook.STACK, "Notes", checkNotNull(OwnCards.notes(notes, zone = zone, clock24 = true)),
                noteStackBody(checkNotNull(OwnDesigns.stack(notes, zone, clock24 = true)))
            ),
            card("own-agenda", "Agenda", WidgetSpec.Agenda(base("Agenda", OwnCards.AGENDA_ICON), events)),
            card("own-media", "Now playing", mediaCover, taps = true),
            card("own-media-last", "Now playing", mediaLast, taps = true),
            // The kinds a plugin can fill, full.
            card(
                "stat", "Site visits",
                WidgetSpec.Stat(
                    base("Site visits", "up"), value = "1,284", unit = "visits", label = "Today", delta = "+2.4%", trend = "up",
                    more = listOf(
                        WidgetSpec.Small("312", "new"), WidgetSpec.Small("4.1", "minutes"), WidgetSpec.Small("38%", "mobile")
                    ),
                    progress = 0.64f,
                ),
            ),
            card(
                "text", "Weather note",
                WidgetSpec.Text(
                    base("Weather note", "rain"),
                    "Carry an umbrella after 4 pm. Rain is likely until late evening, then the sky clears.",
                    "Today, from your weather plugin"
                ),
            ),
            card(
                "list", "Parcels",
                WidgetSpec.Rows(
                    base("Parcels", "parcel"),
                    listOf("Keyboard", "Books", "Charger", "Headphones", "Desk lamp", "USB cable", "Notebook", "Kettle", "Umbrella", "Gloves", "Teapot", "Rug")
                        .mapIndexed { i, name ->
                            WidgetSpec.Row(name, if (i % 2 == 0) "Out for delivery" else "In transit", if (i % 2 == 0) "Today" else "Monday", icon = "parcel")
                        },
                ),
            ),
            card(
                "bars", "Usage",
                WidgetSpec.Progress(
                    base("Usage"), value = 0f,
                    items = listOf(
                        WidgetSpec.Bar("Storage", 41f, 64f, "41 / 64 GB", null),
                        WidgetSpec.Bar("Mobile data", 4.1f, 5f, "4.1 / 5 GB", ColorRole.WARN),
                        WidgetSpec.Bar("Memory", 5.2f, 8f, "5.2 / 8 GB", ColorRole.INFO),
                        WidgetSpec.Bar("Backup", 9f, 15f, "9 / 15 GB", ColorRole.LINK),
                    ),
                ),
            ),
            card(
                "stages", "Parcel",
                WidgetSpec.Progress(
                    base("Parcel"), value = 0.4f, label = "By 18:00",
                    stages = listOf("Ordered", "Packed", "Shipped", "On its way", "Delivered"), stage = 4,
                    details = listOf("Mon 09:10", "Mon 17:30", "Tue 08:00", "Today 11:20", "By 18:00"),
                ),
            ),
            card(
                "chart", "Room",
                WidgetSpec.Chart(
                    base("Room", "temp", ColorRole.INFO), room, value = "24.6°", label = "Now, two rooms",
                    labels = listOf("24 h ago", "Now"),
                    goal = WidgetSpec.ChartGoal(25f, "Limit"),
                    series = listOf(
                        WidgetSpec.ChartSeries(room, "Bedroom", ColorRole.INFO),
                        WidgetSpec.ChartSeries(room.map { it - 1.5f }, "Kitchen", ColorRole.WARN),
                    ),
                ),
            ),
            card(
                "countdown-clock", "Match starts",
                WidgetSpec.Countdown(
                    base("Match starts", "bell", ColorRole.WARN), to = now + 12_310, from = now - 31_654, label = "Kick-off", style = "clock"
                ),
            ),
            card("countdown-dots", "Paris", countdownDots),
            card("countdown-page", "Paris trip", countdownPage.copy(from = now - 14 * 86_400)),
            card("clock-one", "Tokyo", WidgetSpec.Clock(base("Tokyo", "globe"), clocks.take(1))),
            card("clock-four", "Clocks", WidgetSpec.Clock(base("Clocks", "globe", ColorRole.LINK), clocks)),
            card(
                "toggles", "Home",
                WidgetSpec.Toggles(
                    base("Home"),
                    listOf("Lamp" to "sun", "Fan" to "wind", "Heating" to "temp", "Music" to "music", "Lock" to "unlock", "Alarm" to "bell")
                        .mapIndexed { i, (label, icon) -> WidgetSpec.Toggle(label, i % 2 == 0, WidgetTap(args = label), icon) },
                ),
            ),
            card(
                "image", "Photo of the day",
                WidgetSpec.Image(base("Photo of the day"), image = HILLS, alt = "Hills at sunrise", caption = "Sunrise over the hills"),
                inView = true,
            ),
            card("sky-moon", "Moon", moon),
            card(
                "tiles", "Home",
                WidgetSpec.Tiles(
                    base("Home"),
                    listOf(
                        WidgetSpec.Tile("Living room", "21.4", "°C", "temp", trend = "up"),
                        WidgetSpec.Tile("Air", "912", "ppm", "wind", ColorRole.WARN),
                        WidgetSpec.Tile("Humidity", "48", "%", "rain"),
                        WidgetSpec.Tile("Power", "340", "W", "bolt"),
                        WidgetSpec.Tile("Bedroom", "19.8", "°C", "temp", trend = "down"),
                        WidgetSpec.Tile("Door", "Shut", icon = "unlock"),
                        WidgetSpec.Tile("Light", "120", "lx", "sun"),
                        WidgetSpec.Tile("Noise", "38", "dB", "music"),
                    ),
                ),
            ),
            card(
                "columns", "Weather",
                WidgetSpec.Columns(
                    base("Weather"),
                    List(12) { i ->
                        WidgetSpec.Moment(
                            "${8 + i}", if (i < 7) "sun" else "cloud", "${9 + i % 6}°", "${5 * i}%", level = 0.3f + 0.05f * i,
                            color = if (i < 7) ColorRole.WARN else ColorRole.MUTED, now = i == 2
                        )
                    },
                ),
            ),
            card(
                "table", "League",
                WidgetSpec.Table(
                    base("League"),
                    listOf(
                        listOf("Team", "P", "GD", "Pts"), listOf("Harbor City", "17", "+21", "39"), listOf("Eastfield", "17", "+14", "35"),
                        listOf("Mill Rovers", "17", "+9", "33"), listOf("Northgate", "16", "+6", "29"), listOf("Old Town", "17", "+2", "26"),
                        listOf("Westbrook", "17", "−1", "22"), listOf("Lakeside", "16", "−4", "19"), listOf("Hillside", "17", "−9", "14"),
                    ),
                    header = true, align = "lrrr", mark = 3, strong = 4,
                ),
            ),
            card("code", "Guest Wi-Fi", WidgetSpec.Code(base("Guest Wi-Fi", "wifi"), "WIFI:T:WPA;S:Guest;P:morning-tea;;", label = "Scan to join")),
            card("code-bars", "Library card", WidgetSpec.Code(base("Library card", "book"), "29104471", format = "code128", label = "2910 4471")),
            card(
                "terminal", "Release build",
                WidgetSpec.Terminal(
                    base("Release build"),
                    listOf("$ make release", "Reading the settings", "Compiling 214 files", "2 unused imports", "Running 1,204 tests", "All passed", "Signing", "Copying to dist"),
                    running = true,
                ),
            ),
            card(
                "choice", "Heating",
                WidgetSpec.Choice(
                    base("Heating"),
                    listOf("Off" to null, "Eco" to "17°", "Home" to "20°", "Warm" to "22°", "Guests" to "21°", "Away" to "12°")
                        .mapIndexed { i, (label, value) -> WidgetSpec.Option(label, WidgetTap(args = "mode $i"), "temp", value) },
                    selected = 3,
                ),
            ),
            card(
                "share", "December budget",
                WidgetSpec.Share(
                    base("December budget"),
                    listOf(
                        WidgetSpec.Part("Rent", 950f, "€950"), WidgetSpec.Part("Food", 410f, "€410"), WidgetSpec.Part("Travel", 180f, "€180"),
                        WidgetSpec.Part("Fun", 160f, "€160"), WidgetSpec.Part("Bills", 140f, "€140"), WidgetSpec.Part("Left", 460f, "€460", ColorRole.MUTED),
                    ),
                    value = "€460", unit = "left", label = "€1,840 of €2,300",
                ),
            ),
            card(
                "trip", "NA 482",
                WidgetSpec.Trip(
                    base("NA 482", "plane"),
                    WidgetSpec.Stop("Lisbon", "LIS", now - 3600), WidgetSpec.Stop("Stockholm", "ARN", now + 3 * 3600),
                    status = "On time", statusColor = ColorRole.GOOD,
                    facts = listOf(
                        WidgetSpec.Fact("Gate", "B14"), WidgetSpec.Fact("Seat", "21A"), WidgetSpec.Fact("Terminal", "1"), WidgetSpec.Fact("Bag", "Belt 6")
                    ),
                ),
            ),
            // As our plugins fill them.
            card(
                "plugin-weather", "Tokyo",
                WidgetSpec.Stat(
                    base("Tokyo", "sun"), value = "27°C", label = "Partly cloudy",
                    more = listOf(WidgetSpec.Small("62%", "humidity"), WidgetSpec.Small("9 km/h", "wind"))
                ),
            ),
            card(
                "plugin-app-time", "Reader",
                WidgetSpec.Stat(
                    base("Reader", "timer", ColorRole.INFO), value = "1h 12m", label = "Reader today", delta = "+18m", trend = "up",
                    more = listOf(WidgetSpec.Small("54m", "7 day average")),
                    points = listOf(41f, 58f, 37f, 64f, 52f, 71f, 72f)
                ),
            ),
            card(
                "plugin-lend", "Lending",
                WidgetSpec.Rows(
                    base("Lending", "money").copy(button = WidgetButton("add", WidgetTap(args = "add", label = "Lend"))),
                    listOf(
                        WidgetSpec.Row("Asha", "Lent 3 days ago", "€45"), WidgetSpec.Row("Tomas", "Lent 12 Nov", "€20"),
                        WidgetSpec.Row("Iris", "Paid back €10", "€12.50"), WidgetSpec.Row("Mateo", "Lent 2 Oct", "€8"),
                    ),
                    lead = WidgetSpec.Lead("€85.50", label = "owed to you by 4 people"),
                ),
            ),
            card(
                "plugin-habits", "Today, 2 of 5",
                WidgetSpec.Rows(
                    base("Today, 2 of 5", "check"),
                    listOf("Read" to "12 days", "Floss" to "3 days", "Walk" to "41 days", "Stretch" to "0 days", "Water" to "5 days")
                        .mapIndexed { i, (name, streak) -> WidgetSpec.Row(name, trailing = streak, done = i < 2, tap = WidgetTap(args = "done $i")) },
                ),
            ),
            card("plugin-forecast", "Tokyo", forecast),
            card(
                "plugin-books", "Books",
                WidgetSpec.Progress(
                    base("Books", "book", ColorRole.GOOD).copy(shape = WidgetShape.COOKIE9), value = 17f, max = 24f, text = "17/24",
                    label = "2 books behind", style = "ring"
                ),
            ),
            card(
                "plugin-aqi", "Tokyo",
                WidgetSpec.Progress(
                    base("Tokyo", "wind", ColorRole.WARN), value = 118f, max = 300f, text = "118",
                    label = "Unhealthy for sensitive groups", style = "gauge", unit = "US AQI", zones = airZones
                ),
            ),
            card(
                "plugin-notifiers", "Notifications today",
                WidgetSpec.Progress(
                    base("Notifications today", "bell", ColorRole.ACCENT), value = 0f, style = "rings", label = "148 today",
                    items = listOf(
                        WidgetSpec.Bar("Messages", 61f, 148f, "61+", ColorRole.ACCENT), WidgetSpec.Bar("Mail", 38f, 148f, "38+", ColorRole.INFO),
                        WidgetSpec.Bar("Calendar", 22f, 148f, "22+", ColorRole.WARN), WidgetSpec.Bar("News", 11f, 148f, "11+", ColorRole.MUTED),
                    ),
                ),
            ),
            card(
                "plugin-screen-time", "Screen time",
                WidgetSpec.Chart(
                    base("Screen time", "timer"), listOf(182f, 240f, 131f, 205f, 260f, 174f, 143f), style = "bars", min = 0f,
                    value = "2h 23m", label = "Today", labels = listOf("Tue", "Today"), goal = WidgetSpec.ChartGoal(210f, "Limit")
                ),
            ),
            card("plugin-habit", "Exercise", habit),
            card(
                "plugin-mood", "Mood",
                WidgetSpec.Chart(
                    base("Mood", "heart", ColorRole.TEXT), List(30) { if (it % 9 == 4) 0f else 2f + (it * 7 % 5) }, style = "dots", min = 1f, max = 6f,
                    value = "Good", label = "Today, tap to change", labels = listOf("23 Nov", "Today"),
                    zones = listOf(ColorRole.BAD, ColorRole.WARN, ColorRole.MUTED, ColorRole.TEXT, ColorRole.GOOD)
                        .mapIndexed { i, role -> WidgetSpec.GaugeZone(i + 2f, role) },
                ),
            ),
            card(
                "plugin-countdown", "Goa trip",
                WidgetSpec.Countdown(
                    base("Goa trip", "calendar"), to = today.plusDays(37).atStartOfDay(zone).toEpochSecond(), from = now - 44 * 86_400,
                    label = "to 28 January", style = "days", reached = "Today"
                ),
            ),
            card(
                "plugin-counter", "Water",
                WidgetSpec.Counter(
                    base("Water", "drop").copy(tap = WidgetTap(args = "set")), value = 5.0, min = 0.0, goal = 8.0, unit = "glasses"
                ),
                taps = true,
            ),
            card(
                "plugin-coin-dice", "Coin and dice",
                WidgetSpec.Buttons(
                    base("Coin and dice", "casino"),
                    listOf(
                        WidgetSpec.Button("Heads", WidgetTap(args = "coin"), "toll", ColorRole.ACCENT),
                        WidgetSpec.Button("Die: 4", WidgetTap(args = "die"), "casino", ColorRole.INFO),
                    ),
                ),
            ),
            card(
                "plugin-cricket", "Live cricket",
                WidgetSpec.Versus(
                    base(icon = "cricket", color = ColorRole.GOOD),
                    listOf(
                        WidgetSpec.Side("India", mark = "I", value = 237f, text = "40 ov", score = "237/4"),
                        WidgetSpec.Side("New Zealand", mark = "NZ", value = 63f, text = "50 ov", score = "299/8"),
                    ),
                    turn = 1, line = "India require 63 runs with 60 balls remaining", badge = "LIVE",
                ),
            ),
            card(
                "plugin-football", "Live football",
                WidgetSpec.Versus(
                    base(icon = "ball", color = ColorRole.GOOD),
                    listOf(
                        WidgetSpec.Side("Rivertown", mark = "RT", value = 58f, text = "58%", score = "2", lines = listOf("Novak 12'", "Silva 64'")),
                        WidgetSpec.Side("Hillside", mark = "HS", value = 42f, text = "42%", score = "1", lines = listOf("Brandt 31'")),
                    ),
                    line = "Silva 64'", badge = "67'",
                ),
            ),
            card(
                "plugin-chess", "Live chess",
                chess.copy(
                    base = base(icon = "♞", color = ColorRole.GOOD),
                    sides = chess.sides.map { it.copy(detail = null, score = "1½") },
                    moving = false,
                    badge = "LIVE",
                ),
            ),
            card("plugin-sun", "Lisbon", sunByDay.copy(base = base("Lisbon", "sun", ColorRole.WARN))),
            card(
                "plugin-your-day", "Your day",
                WidgetSpec.Deck(
                    base("Your day", "today"),
                    listOf(
                        WidgetSpec.DeckCard("Lunch with Asha", "13:00 to 14:00", icon = "calendar"),
                        WidgetSpec.DeckCard("Book the dentist", "Due today", icon = "check"),
                        WidgetSpec.DeckCard("A comet you can see this week", "Night sky, 2h ago", icon = "feed", color = ColorRole.LINK),
                    ).mapIndexed { i, card ->
                        if (i == 0) card else card.copy(button = WidgetButton("check", WidgetTap(args = "done $i")))
                    },
                ),
                taps = true,
            ),
        )
    }

    // ---- the pictures of the image cards ------------------------------------------------------

    /** Hills at sunrise, in the theme's colors. */
    private fun hills(): Bitmap {
        val p = Palettes.gruvboxMaterial
        val picture = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(lerp(p.surface, p.link, 0.34f).toArgb())
        paint.color = p.script.toArgb()
        canvas.drawCircle(430f, 215f, 70f, paint)
        paint.color = lerp(p.surface, p.info, 0.6f).toArgb()
        canvas.drawPath(hill(310f, 190f, 250f), paint)
        paint.color = lerp(p.bg, p.good, 0.78f).toArgb()
        canvas.drawPath(hill(380f, 330f, 400f), paint)
        return picture
    }

    /** A hill across the picture: it starts at [left], and bends through [top] to [right]. */
    private fun hill(left: Float, top: Float, right: Float) = Path().apply {
        moveTo(0f, left)
        quadTo(320f, top - (left + right) / 2 + top, 640f, right)
        lineTo(640f, 480f)
        lineTo(0f, 480f)
        close()
    }

    /** An album's cover, as a player sends it: a disc on a field of color, at 512 pixels. */
    private fun album(): Bitmap {
        val p = Palettes.gruvboxMaterial
        val picture = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(lerp(p.surface, p.warn, 0.7f).toArgb())
        paint.color = lerp(p.bg, p.surface, 0.5f).toArgb()
        canvas.drawCircle(256f, 256f, 180f, paint)
        paint.color = lerp(p.surface, p.error, 0.8f).toArgb()
        canvas.drawCircle(256f, 256f, 60f, paint)
        return picture
    }

    private companion object {
        const val SHOT = "gallery-shot"

        /** Room around a card in its picture, in dp. */
        const val MARGIN_DP = 4
        const val HILLS = "https://example.com/widget-gallery-hills.png"
        const val COMIC = "https://example.com/widget-gallery-comic.png"

        /** Cards whose look differs from their kind's ([siteLook]), so that cards side by side differ. */
        val LOOK_BY_NAME = mapOf(
            "weather" to WidgetLook.SPLIT,
            "habit" to WidgetLook.SHAPE,
            "water" to WidgetLook.BOLD,
            // Their label is cut short in Shape, and Split drops the styled second line.
            "aqi" to WidgetLook.BOLD,
            "styles" to WidgetLook.BOLD,
        )

        /**
         * A card's look on the website: one of the expressive looks, Bold, Split or Shape, by its
         * [name] or else its [kind]. A picture is Tonal.
         */
        fun siteLook(name: String, kind: WidgetKind): WidgetLook = LOOK_BY_NAME[name] ?: when (kind) {
            WidgetKind.STAT, WidgetKind.CHART, WidgetKind.COUNTDOWN, WidgetKind.CLOCK -> WidgetLook.BOLD
            WidgetKind.PROGRESS, WidgetKind.BUTTONS -> WidgetLook.SHAPE
            WidgetKind.TEXT, WidgetKind.LIST, WidgetKind.AGENDA, WidgetKind.TOGGLES, WidgetKind.MEDIA -> WidgetLook.SPLIT
            WidgetKind.IMAGE -> WidgetLook.TONAL
            WidgetKind.VERSUS -> WidgetLook.BOLD
            WidgetKind.SKY -> WidgetLook.SHAPE
            // The kinds with one drawing, which a look only colors.
            WidgetKind.TILES, WidgetKind.COLUMNS, WidgetKind.TABLE, WidgetKind.CODE, WidgetKind.TERMINAL, WidgetKind.CHOICE,
            WidgetKind.COUNTER, WidgetKind.SHARE, WidgetKind.TRIP, WidgetKind.DECK, WidgetKind.SHADER, WidgetKind.WEB,
            WidgetKind.CONTENTS -> WidgetLook.PLAIN
        }
    }
}

/**
 * The line at the top of a widgets page as it shows under the status bar ([WidgetsStrip]), for a picture
 * without home's pager: [name] at the start corner and the [marks] at the end corner, in line with the
 * cards' sides, 20 dp tall.
 */
@Composable
private fun StripLine(name: String, marks: List<PageMark>) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(20.dp)
            .padding(horizontal = WidgetLayout.GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = Term.small.copy(color = Term.prompt, fontWeight = FontWeight.Bold), maxLines = 1)
        WidgetPageDots(marks)
    }
}
