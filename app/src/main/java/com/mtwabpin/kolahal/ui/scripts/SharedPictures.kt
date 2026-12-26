// LAST_UPDATED: [2026-12-26 Sat 10:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mtwabpin.kolahal.LauncherApp
import com.mtwabpin.kolahal.script.CatalogPicture
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.OnSettled
import com.mtwabpin.kolahal.ui.arrival
import com.mtwabpin.kolahal.ui.barIcons
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.pictureScale
import com.mtwabpin.kolahal.ui.onboarding.keepsSideways
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The tags of the row of a plugin's pictures and of its pictures full screen, for tests. */
internal const val SHARED_PICTURES_TAG = "shared-pictures"
internal const val FULL_PICTURE_TAG = "shared-picture-full"

/** The tiles of a plugin's row, in order: each page alone, the widgets together, each output of its command alone. */
internal fun pictureTiles(pictures: List<CatalogPicture>): List<List<CatalogPicture>> {
    val (widgets, others) = pictures.sortedBy { it.name }.partition { it.name.kind == PluginPictures.Kind.WIDGET }
    val (pages, commands) = others.partition { it.name.kind == PluginPictures.Kind.PAGE }
    return pages.map { listOf(it) } + listOf(widgets).filter { it.isNotEmpty() } + commands.map { listOf(it) }
}

/** What a screen reader says of picture [index] of [count]: "Page of Expenses, picture 1 of 4". [title] is the plugin's. */
internal fun pictureSaid(p: CatalogPicture, title: String, index: Int, count: Int): String {
    val what = when (p.name.kind) {
        PluginPictures.Kind.PAGE -> "Page"
        PluginPictures.Kind.WIDGET -> "Widget"
        PluginPictures.Kind.COMMAND -> "Command"
    }
    return "$what of $title, picture ${index + 1} of $count"
}

/** The words under a tile. */
private fun caption(tile: List<CatalogPicture>): String = when (tile.first().name.kind) {
    PluginPictures.Kind.PAGE -> "Page"
    PluginPictures.Kind.WIDGET -> "Widgets"
    PluginPictures.Kind.COMMAND -> "Command"
}

/** The height of the row's tiles. */
private val TILE = 300.dp

/** The room around and between the widgets on their tile. */
private val WIDGET_ROOM = 12.dp
private val WIDGET_GAP = 8.dp

/** The widest that the widgets, and what a command prints, are in the row. */
private val WIDGETS_WIDE = 240.dp
private val COMMAND_WIDE = 252.dp

/** The sheet's margin. */
private val SIDE = 24.dp

/** A picture's pixels for each dp of the screen it was drawn for. A widget is never shown larger than it is. */
private const val DRAWN_DENSITY = 2f

/** How large [tile]'s pictures are at most [width] by [height]. All of one tile are drawn at one scale. */
private fun pictureSizes(tile: List<CatalogPicture>, width: Dp, height: Dp): List<DpSize> {
    val widgets = tile.first().name.kind == PluginPictures.Kind.WIDGET
    val tall = height - WIDGET_GAP * (tile.size - 1)
    val fits = minOf(width.value / tile.maxOf { it.width }, tall.value / tile.sumOf { it.height })
    val scale = if (widgets) minOf(fits, 1 / DRAWN_DENSITY) else fits
    return tile.map { DpSize((it.width * scale).dp, (it.height * scale).dp) }
}

/**
 * The pictures of the shared plugin [e] on its sheet, in one row: its pages, its widgets on one tile, and what its command
 * prints, each with a word under it.
 * - The row begins at the sheet's margin and scrolls to its edges. What is left of a swipe at its end stays in it, so it
 *   never turns to the next plugin. A row that fits leaves its swipes to the sheet.
 * - One picture alone has a tile as wide as the sheet.
 * - They load while [enabled]: once the sheet rests on this plugin. Until one is there, its tile has its size.
 * - One that can't be loaded is left out, and with none left the row goes. Another of [tries] tries them again.
 * - A tap opens one full screen ([FullPictures]). Closed, the row shows the one seen last.
 */
@Composable
internal fun SharedPictures(catalog: ScriptCatalog, e: ScriptCatalog.Entry, enabled: Boolean, tries: Int) {
    if (e.pictures.isEmpty()) return
    var failed by remember(e.pictures, tries) { mutableStateOf(emptySet<PluginPictures.Name>()) }
    // The name of the file of the one that is open full screen.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = e.pictures.filterNot { it.name in failed }
    if (shown.isEmpty()) {
        LaunchedEffect(Unit) { open = null }
        return
    }
    val said = { p: CatalogPicture -> pictureSaid(p, e.title, shown.indexOf(p), shown.size) }
    val requesters = remember(e.pictures) { e.pictures.associate { it.name to BringIntoViewRequester() } }
    val picture: @Composable (CatalogPicture, DpSize, Modifier, Alignment) -> Unit = { p, size, modifier, alignment ->
        PictureButton(
            catalog, e, p, size, said(p), enabled,
            onFailed = { failed = failed + p.name },
            onClick = { open = p.name.file },
            modifier = modifier.bringIntoViewRequester(requesters.getValue(p.name)),
            alignment = alignment,
        )
    }

    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
        val room = maxWidth - SIDE * 2
        if (e.pictures.size == 1) PictureTile(shown, room, alone = true, Modifier.padding(horizontal = SIDE).testTag(SHARED_PICTURES_TAG), picture)
        else {
            val scroll = rememberScrollState()
            Row(
                Modifier
                    .testTag(SHARED_PICTURES_TAG)
                    .keepsSideways()
                    .horizontalScroll(scroll, enabled = scroll.maxValue > 0)
                    .padding(horizontal = SIDE),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (tile in pictureTiles(shown)) key(tile.first().name.kind, if (tile.first().name.kind == PluginPictures.Kind.WIDGET) 0 else tile.first().name.number) {
                    PictureTile(tile, room, alone = false, Modifier, picture)
                }
            }
        }
    }

    open?.let { file ->
        FullPictures(
            catalog, e, shown, start = shown.indexOfFirst { it.name.file == file }.coerceAtLeast(0), said,
            onSeen = { open = it.name.file },
            onFailed = { failed = failed + it.name },
            onClose = { open = null },
        )
        // The row behind goes along, so it shows the one seen last.
        LaunchedEffect(file) { requesters.entries.firstOrNull { it.key.file == file }?.value?.bringIntoView() }
    }
}

/** One [tile] of the row with its word under it, at most [room] wide. [alone]: it is the only one, and as wide as the sheet. */
@Composable
private fun PictureTile(
    tile: List<CatalogPicture>, room: Dp, alone: Boolean, modifier: Modifier,
    picture: @Composable (CatalogPicture, DpSize, Modifier, Alignment) -> Unit,
) {
    val kind = tile.first().name.kind
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surface
    Column(modifier) {
        if (kind == PluginPictures.Kind.WIDGET) {
            val sizes = pictureSizes(tile, if (alone) room - WIDGET_ROOM * 2 else minOf(WIDGETS_WIDE, room - WIDGET_ROOM * 2), TILE - WIDGET_ROOM * 2)
            val width = if (alone) room else sizes.maxOf { it.width } + WIDGET_ROOM * 2
            val height = if (alone) sizes.first().height + WIDGET_ROOM * 2 else TILE
            Column(
                Modifier.size(width, height).clip(shape).background(color),
                verticalArrangement = Arrangement.spacedBy(WIDGET_GAP, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tile.forEachIndexed { i, p -> key(p.name.number) { picture(p, sizes[i], Modifier.size(sizes[i]), Alignment.Center) } }
            }
        } else {
            val widest = if (alone || kind == PluginPictures.Kind.PAGE) room else minOf(COMMAND_WIDE, room)
            val size = pictureSizes(tile, widest, TILE).first()
            val place = if (alone) Modifier.size(room, size.height) else Modifier.size(size.width, TILE)
            picture(tile.first(), size, place.clip(shape).background(color), if (alone) Alignment.Center else Alignment.TopCenter)
        }
        // A screen reader hears it with the picture.
        Text(
            caption(tile),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp).semantics { hideFromAccessibility() },
        )
    }
}

/** The picture [p], drawn [size] large in the place [modifier] gives it. Once it is there, a tap on the place opens it. */
@Composable
private fun PictureButton(
    catalog: ScriptCatalog, e: ScriptCatalog.Entry, p: CatalogPicture, size: DpSize, said: String, enabled: Boolean,
    onFailed: () -> Unit, onClick: () -> Unit, modifier: Modifier, alignment: Alignment,
) {
    val (width, height) = with(LocalDensity.current) { size.width.roundToPx() to size.height.roundToPx() }
    val image = rememberSharedPicture(catalog, e, p, width, height, enabled, onFailed)
    Box(
        if (image == null) modifier
        else modifier
            .clickable(onClickLabel = "open full screen", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = said },
        contentAlignment = alignment,
    ) {
        Box(Modifier.size(size).arrival(image != null)) {
            if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * The pictures of [e] over the whole screen on black, in a window of its own, from the one at [start]: a swipe shows the next
 * in the row's order ([onSeen]). A tap or Back closes it.
 */
@Composable
private fun FullPictures(
    catalog: ScriptCatalog, e: ScriptCatalog.Entry, pictures: List<CatalogPicture>, start: Int, said: (CatalogPicture) -> String,
    onSeen: (CatalogPicture) -> Unit, onFailed: (CatalogPicture) -> Unit, onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        val view = LocalView.current
        DisposableEffect(view) {
            // Light icons in the bars: the page is black in every theme.
            (view.parent as? DialogWindowProvider)?.window?.barIcons(dark = false)
            onDispose { }
        }
        // The pager's count, its keys and its pages all read this one state, as the sheet's do.
        val current by rememberUpdatedState(pictures)
        val pager = remember { PagerState(currentPage = start) { current.size } }
        OnSettled(pager) { page -> current.getOrNull(page)?.let(onSeen) }
        HorizontalPager(
            pager,
            key = { current[it].name.file },
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag(FULL_PICTURE_TAG),
        ) { index ->
            val p = current.getOrNull(index) ?: return@HorizontalPager
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = null, indication = null, onClickLabel = "close", role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = said(p) }
                    .safeDrawingPadding(),
                contentAlignment = Alignment.Center,
            ) {
                val image = rememberSharedPicture(
                    catalog, e, p, constraints.maxWidth, constraints.maxHeight, enabled = true, onFailed = { onFailed(p) },
                )
                if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * The picture [p] of [e], decoded no larger than [widthPx] by [heightPx]; null until it is there. While [enabled] it is
 * downloaded, once, and decoded, off the main thread. Without it, only one in memory shows. [onFailed]: it can't be loaded.
 */
@Composable
private fun rememberSharedPicture(
    catalog: ScriptCatalog, e: ScriptCatalog.Entry, p: CatalogPicture, widthPx: Int, heightPx: Int, enabled: Boolean, onFailed: () -> Unit,
): ImageBitmap? {
    var image by remember(p.sha256) { mutableStateOf(SharedPictureMemory.any(p, widthPx, heightPx)) }
    val fail by rememberUpdatedState(onFailed)
    if (enabled) LaunchedEffect(p, widthPx, heightPx) {
        val got = SharedPictureMemory.get(p, widthPx, heightPx)
            ?: withContext(SharedPictureMemory.loader) { SharedPictureMemory.load(catalog, e, p, widthPx, heightPx) }
        if (got != null) image = got else if (image == null) fail()
    }
    return image
}

/** The decoded pictures of shared plugins. Let go with the rest of what the screen keeps, as [LogImages]' are. */
private object SharedPictureMemory {
    /** At most three load at a time. */
    val loader = Dispatchers.IO.limitedParallelism(3)

    private val memory = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    init {
        LauncherApp.keepsInMemory { memory.evictAll() }
    }

    private fun key(p: CatalogPicture, widthPx: Int, heightPx: Int) = "${p.sha256}@${widthPx}x$heightPx"

    fun get(p: CatalogPicture, widthPx: Int, heightPx: Int): ImageBitmap? = memory.get(key(p, widthPx, heightPx))

    /** [p] at that size, or at any size it is in memory: it shows until the right one is decoded. */
    fun any(p: CatalogPicture, widthPx: Int, heightPx: Int): ImageBitmap? =
        get(p, widthPx, heightPx) ?: memory.snapshot().entries.firstOrNull { it.key.startsWith(p.sha256) }?.value

    /** Downloads [p] when it isn't kept, and decodes it. Null when it can't. It blocks. */
    fun load(catalog: ScriptCatalog, e: ScriptCatalog.Entry, p: CatalogPicture, widthPx: Int, heightPx: Int): ImageBitmap? = runCatching {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(catalog.picture(e, p)))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Checked before a pixel is read: a small file can claim to be huge.
            if (info.size.width != p.width || info.size.height != p.height) throw IOException("${p.path} isn't as large as its list says")
            val scale = pictureScale(p.width.toFloat(), p.height.toFloat(), widthPx, heightPx, LogImages.MAX_PIXELS)
            decoder.setTargetSize((p.width * scale).roundToInt().coerceAtLeast(1), (p.height * scale).roundToInt().coerceAtLeast(1))
        }.asImageBitmap().also { memory.put(key(p, widthPx, heightPx), it) }
    }.getOrNull()
}
