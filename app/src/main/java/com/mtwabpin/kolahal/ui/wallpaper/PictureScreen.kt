// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.control.PictureWallpaper
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.saidBySlider
import com.mtwabpin.kolahal.ui.saysValue
import com.mtwabpin.kolahal.ui.shaders.ResetHeading
import com.mtwabpin.kolahal.ui.shaders.ShaderParamRows
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.SHORT_WINDOW
import com.mtwabpin.kolahal.ui.widgets.fitLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random

/**
 * Lab's picture composer ([com.mtwabpin.kolahal.data.Lab.Feature.PICTURE]): a still picture of the scene asked for
 * ([PictureRequest]), as large as the phone can draw, to save to the gallery, share or set as the wallpaper.
 * Nothing shows on an Android older than 13: shaders need it, and no way in is offered there.
 */
@Composable
fun PictureScreen(vm: TerminalViewModel) {
    val name by PictureRequest.shader.collectAsStateWithLifecycle()
    val shader = name
    if (shader == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        LaunchedEffect(Unit) { vm.closeScreen() }
        return
    }
    GuiTheme {
        PictureComposer(shader, vm.config, onBack = vm::closeScreen) {
            vm.closeScreen()
            vm.openShaderEditor(shader)
        }
    }
}

/** What keeps a picture from being made ([PictureComposer]'s error), in the words it shows. [smaller]: a smaller size is offered too. */
internal sealed class PictureProblem(val text: String) {
    data object NoSize : PictureProblem("This phone can't draw a picture as large as its screen")
    class TooLarge(smaller: Boolean) : PictureProblem("This phone can't draw a picture this large" + if (smaller) PICK_SMALLER else "")
    class NoMemory(smaller: Boolean) : PictureProblem("There isn't enough memory for a picture this large" + if (smaller) PICK_SMALLER else "")
    class Compile(why: String) : PictureProblem("The shader doesn't compile\n${why.replaceFirstChar(Char::uppercase)}")
    class Failed(why: String) : PictureProblem("The picture couldn't be made\n${why.replaceFirstChar(Char::uppercase)}")
}

private const val PICK_SMALLER = "\nPick a smaller size"

/** The picture Kolahal saved last ([uri]), and what it was made with ([key]): Share and Set as wallpaper use it while nothing changed. */
private class Saved(val uri: Uri, val key: Any)

/** The message after a save, with Open and Undo. */
private class SavedVisuals(val uri: Uri) : SnackbarVisuals {
    override val message = "Saved to Pictures/${PictureFiles.FOLDER}"
    override val actionLabel = "Undo"
    override val withDismissAction = false
    override val duration = SnackbarDuration.Long
}

/** The question before the app sets the wallpaper itself, where the phone has no screen of its own for it. */
private class Asking(val uri: Uri, val live: Boolean)

/**
 * The composer (C1 in the drafts): the picture at the top in the phone's proportions, drawn live as the controls
 * change (a tap shows it on the whole screen); under it, scrolling, the scene's parameters (the picture's own:
 * home's stay as they are), Frame, Time of day and Arrangement where the scene has them, Dark or Light, and the size;
 * Save to gallery and Set as wallpaper pinned at the bottom, Share and Full screen above them. While the picture is
 * drawn at full size the buttons wait, and Back cancels it.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun PictureComposer(name: String, config: Config, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val version by config.version.collectAsStateWithLifecycle()
    val code by produceState<String?>(null, name) { value = withContext(Dispatchers.IO) { Shaders.source(app, name) } }
    val meta = remember(code) { code?.let(ShaderMeta::parse) }
    // The preview's shader, compiled off the main thread. A failure is the compiler's error, with Edit.
    val compiled by produceState<Result<PictureShader>?>(null, code) {
        val c = code ?: return@produceState
        value = withContext(Dispatchers.Default) { PictureShader.compile(c) }
    }
    val maxSide by produceState<Int?>(null) { value = withContext(Dispatchers.Default) { PictureRender.maxSide() } }
    // The whole screen, as the wallpaper fills it, in pixels. The page stays open over a rotation, a fold and another display size.
    val configuration = LocalConfiguration.current
    val screen = remember(configuration) { context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds }
    val cell = remember(version, configuration) { cellOf(context, config) }
    val systemDark = isSystemInDarkTheme()

    var dark by remember(name) { mutableStateOf(config[Keys.THEME_ALWAYS_DARK] || systemDark) }
    var time by remember(name, meta) { mutableFloatStateOf(meta?.let(PictureMath::startTime) ?: 0f) }
    var minute by remember(name) { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    var seed by remember(name) { mutableIntStateOf(0) }
    var sizeId by remember(name) { mutableStateOf<String?>(null) }
    // One picture has one phone and one day: as they were when the page opened, for the scene's own battery and for a
    // parameter that follows it. So the picture stays the one that was saved until something on the page changes.
    val opened = remember(name) { ShaderActions.phone(app) }
    val day = remember(name) { LocalDate.now() }
    val params = remember(name) { PictureParams(app, name, opened) { LocalTime.of(minute / 60, minute % 60) } }
    // At the hour picked.
    val phone = remember(params, minute) { params.phone() }
    val set by params.values.collectAsStateWithLifecycle()
    val follows by params.follows.collectAsStateWithLifecycle()
    val formulas by params.formulas.collectAsStateWithLifecycle()
    val given by params.given.collectAsStateWithLifecycle()
    // Again when the page comes back to the front: usage access may have been given meanwhile.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(params, meta, lifecycle) {
        if (meta != null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { params.keepRead(meta.params) }
    }
    val theme = remember(version) { config[Keys.THEME] }
    // Both looks at once: a Material You theme's colors are the wallpaper's, which the picture itself may change. Dark and Light
    // are then still the colors it was set with.
    val palettes = remember(theme) { listOf(true, false).associateWith { WallpaperWriter.colors(Palettes.named(theme, it)) } }
    val colors = palettes.getValue(dark)
    // The scene's photo, when it takes one: read off the main thread, again when one is picked.
    val photos by ShaderImages.version.collectAsStateWithLifecycle()
    val photo by produceState<Bitmap?>(null, name, meta, photos) {
        value = meta?.let { m -> withContext(Dispatchers.IO) { ShaderImages.read(app, name, m) } }
    }
    val look = remember(meta, set, follows, formulas, given, time, phone, day, dark, seed, colors, screen, cell, photo) {
        meta?.let { m ->
            PictureLook(
                colors, dark, params.now(m.params), time, PictureMath.date(day, minute),
                seed.toFloat(), screen.width(), cell.first, cell.second, phone.battery, phone.charging, photo,
                screenH = screen.height(),
            )
        }
    }
    val sizes = remember(maxSide, screen) { PictureMath.sizes(screen.width(), screen.height(), maxSide) }
    val size = PictureMath.size(sizes, sizeId)

    var job by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<PictureProblem?>(null) }
    var saved by remember { mutableStateOf<Saved?>(null) }
    var full by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Asking?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val say: (String) -> Unit = { text ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }
    val preview = compiled?.getOrNull()
    val compileError = compiled?.exceptionOrNull()?.message?.let { PictureProblem.Compile(it) }
    val shown = compileError ?: problem ?: PictureProblem.NoSize.takeIf { sizes.isEmpty() }
    val busy = job != null
    val ready = look != null && preview != null && size != null && code != null && !busy

    // Draws the picture at full size, off the main thread, and hands it to [then] with what it was made of.
    fun draw(then: suspend (Bitmap, Any) -> Unit) {
        val c = code ?: return
        val l = look ?: return
        val s = size ?: return
        if (job != null) return
        problem = null
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val r = PictureRender.draw(c, l, s.width, s.height) { !isActive }
                    if (!isActive && r is PictureResult.Drawn) {
                        r.bitmap.recycle()
                        PictureResult.Failed("cancelled")
                    } else r
                }
                when (result) {
                    is PictureResult.Drawn -> try {
                        then(result.bitmap, l to s)
                    } finally {
                        result.bitmap.recycle()
                    }
                    PictureResult.TooLarge -> problem = PictureProblem.TooLarge(smaller = s != sizes.first())
                    PictureResult.OutOfMemory -> problem = PictureProblem.NoMemory(smaller = s != sizes.first())
                    is PictureResult.Failed -> problem = PictureProblem.Failed(result.why)
                }
            } finally {
                job = null
            }
        }
    }

    // The picture as an address another app can read: the one saved, while nothing changed, or a new one.
    fun withPicture(use: (Uri) -> Unit) {
        val l = look ?: return
        val s = size ?: return
        saved?.takeIf { it.key == (l to s) }?.let { return use(it.uri) }
        draw { bitmap, _ ->
            val file = PictureMath.fileName(name, LocalDateTime.now())
            withContext(Dispatchers.IO) { runCatching { PictureFiles.cache(app, bitmap, file) } }
                .onSuccess(use)
                .onFailure { say("Couldn't write the picture") }
        }
    }

    val onSave: () -> Unit = {
        draw { bitmap, key ->
            val file = PictureMath.fileName(name, LocalDateTime.now())
            withContext(Dispatchers.IO) { runCatching { PictureFiles.save(app, bitmap, file) } }
                .onSuccess { uri ->
                    saved = Saved(uri, key)
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        if (snackbar.showSnackbar(SavedVisuals(uri)) == SnackbarResult.ActionPerformed) {
                            val gone = withContext(Dispatchers.IO) { PictureFiles.delete(app, uri) }
                            if (saved?.uri == uri) saved = null
                            say(if (gone) "Picture deleted" else "The picture was already gone")
                        }
                    }
                }
                .onFailure { say("Couldn't save the picture") }
        }
    }
    val onShare: () -> Unit = {
        withPicture { uri ->
            if (runCatching { context.startActivity(PictureFiles.share(uri)) }.isFailure) say("No app on this phone can share it")
        }
    }
    val onSet: () -> Unit = {
        withPicture { uri ->
            // Android's own screen first, where the phone has one: it asks home screen, lock screen or both.
            val crop = PictureFiles.cropAndSet(app, uri)
            if (crop == null || runCatching { context.startActivity(crop) }.isFailure) scope.launch {
                val live = withContext(Dispatchers.IO) { WallpaperChoice.isWallpaper(app) }
                asking = Asking(uri, live)
            }
        }
    }

    PageBack(own = job != null) {
        val running = job
        if (running != null) {
            running.cancel()
            job = null
            say("Cancelled")
        } else onBack()
    }

    // On a phone held sideways the picture scrolls with the controls: pinned over them, it left them no room.
    val short = configuration.screenHeightDp.dp < SHORT_WINDOW
    val picture: @Composable () -> Unit = {
        val high = (configuration.screenHeightDp * 0.36f).dp
        Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
            if (preview != null && look != null) PicturePreview(
                preview, look,
                Modifier
                    .height(high)
                    .aspectRatio(screen.width().toFloat() / screen.height().coerceAtLeast(1))
                    .clip(MaterialTheme.shapes.large)
                    .clickable { full = true }
                    .semantics {
                        contentDescription = "Picture of ${meta?.title ?: name}"
                        role = Role.Button
                        onClick(label = "Full screen") { full = true; true }
                    }
                    .testTag("picture-preview"),
            ) else Box(
                Modifier
                    .height(high)
                    .aspectRatio(screen.width().toFloat() / screen.height().coerceAtLeast(1))
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
    }

    GuiListPage(
        title = { Text("Make a picture") },
        subtitle = { Text(meta?.title ?: name) },
        onBack = {
            job?.cancel()
            onBack()
        },
        pinned = picture.takeUnless { short },
        bottomBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SnackbarHost(snackbar) { data -> PictureSnackbar(data.visuals, { data.dismiss() }, { data.performAction() }, context) }
                if (busy) {
                    LinearWavyProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Drawing the picture" },
                    )
                    Text(
                        "Drawing the picture. Back cancels it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.announced(),
                    )
                }
                // The page's actions, within reach, over its two buttons: there is no room beside them.
                Row(Modifier.testTag("picture-actions")) {
                    if (sizes.isNotEmpty()) LabeledIconButton(R.drawable.ic_share, "Share", onShare, enabled = ready)
                    LabeledIconButton(R.drawable.ic_image, "Full screen", { full = true }, enabled = look != null && preview != null)
                }
                if (sizes.isNotEmpty()) PictureButtons(ready, onSet, onSave)
            }
        },
    ) {
        if (short) item(key = "picture") { picture() }
        shown?.let { p -> problemItem(p, onEdit.takeIf { p is PictureProblem.Compile }) }
        val m = meta ?: return@GuiListPage
        if (m.ownParams.isNotEmpty()) {
            item(key = "params") { ShaderParamRows(name, m.ownParams, params, at = phone) }
        }
        if (PictureMath.hasFrame(m)) {
            item(key = "h:frame") { GroupHeader("Frame") }
            item(key = "frame") {
                ValueSlider(
                    "Frame", "%.1f s".format(time), time, 0f..PictureMath.MAX_TIME,
                    steps = 0, tag = "picture-frame",
                ) { time = it }
            }
        }
        if (PictureMath.hasHour(m, m.params.map { ShaderParams.follow(follows[name].orEmpty(), it) })) {
            item(key = "h:hour") { GroupHeader("Time of day") }
            item(key = "hour") {
                // Five minutes a step.
                ValueSlider(
                    "Time of day", PictureMath.clock(minute), minute.toFloat(), 0f..(PictureMath.MINUTES - 5).toFloat(),
                    steps = PictureMath.MINUTES / 5 - 2, tag = "picture-hour",
                ) { minute = (Math.round(it / 5f) * 5).coerceIn(0, PictureMath.MINUTES - 5) }
            }
        }
        if (PictureMath.hasSeed(m)) {
            // The same place and height as the page's other headings, which have no button.
            item(key = "h:seed") {
                ResetHeading("Arrangement", changed = seed != 0, onReset = { seed = 0 }, Modifier.padding(start = 16.dp, top = 8.dp).testTag("picture-seed-heading"))
            }
            item(key = "seed") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (seed == 0) "The scene's own" else "Arrangement $seed",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = { seed = Random.nextInt(1, PictureMath.MAX_SEED + 1) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.testTag("picture-shuffle"),
                    ) {
                        Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Shuffle")
                    }
                }
            }
        }
        item(key = "h:look") { GroupHeader("Look") }
        item(key = "look") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                ConnectedChoices(listOf(DARK, LIGHT), if (dark) DARK else LIGHT, tagPrefix = "picture-look ", label = { it.replaceFirstChar(Char::uppercase) }) {
                    dark = it == DARK
                }
            }
        }
        // With one size there is nothing to pick.
        if (sizes.size > 1) item(key = "h:size") { GroupHeader("Size") }
        if (sizes.size > 1) item(key = "size") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                sizes.forEachIndexed { i, s ->
                    SegmentedListItem(
                        selected = s.id == size?.id,
                        onClick = {
                            sizeId = s.id
                            // It was about the size before.
                            problem = null
                        },
                        shapes = segShapes(i, sizes.size),
                        colors = segColors(),
                        leadingContent = { RadioButton(selected = s.id == size?.id, onClick = null) },
                        supportingContent = { Text(s.pixels) },
                        modifier = Modifier.testTag("picture-size ${s.id}"),
                    ) { Text(s.label) }
                }
            }
        }
    }

    if (full && preview != null && look != null) Dialog(
        onDismissRequest = { full = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        PicturePreview(
            preview, look,
            Modifier
                .fillMaxSize()
                .clickable(role = Role.Button) { full = false }
                .semantics { contentDescription = "Picture of ${meta?.title ?: name}, full screen. Tap to close" }
                .testTag("picture-full"),
        )
    }

    asking?.let { a ->
        var where by remember(a) { mutableStateOf(PictureWallpaper.Where.BOTH) }
        AlertDialog(
            onDismissRequest = { asking = null },
            icon = { Icon(painterResource(R.drawable.ic_wallpaper), null) },
            title = { DialogBars(); Text(PictureMath.QUESTION) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(PictureMath.replaces(a.live))
                    ConnectedChoices(PictureWallpaper.Where.entries.map { it.name }, where.name, tagPrefix = "picture-where ",
                        label = { PictureWallpaper.Where.valueOf(it).label }) { where = PictureWallpaper.Where.valueOf(it) }
                }
            },
            confirmButton = {
                ErrorTextButton(onClick = {
                    asking = null
                    scope.launch {
                        val done = withContext(Dispatchers.IO) { PictureWallpaper.set(app, a.uri, where) }
                        say(if (done) "Wallpaper set" else "Couldn't change the wallpaper on this phone")
                    }
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { asking = null }) { Text("Cancel") } },
        )
    }
}

private const val DARK = "dark"
private const val LIGHT = "light"

/** The text cell's size on this screen, as the live wallpaper's writer works it out ([WallpaperState.cell]). */
private fun cellOf(context: Context, config: Config): Pair<Float, Float> {
    val metrics = context.resources.displayMetrics
    fun px(size: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.toFloat(), metrics)
    return WallpaperState.cell(px(config[Keys.FONT_SIZE]), px(config[Keys.LOG_LINE_HEIGHT]))
}

/**
 * Set as wallpaper and Save to gallery, as wide and as tall as each other. At a large font size their words take two
 * lines, and a word too long for its line makes them smaller ([fitLabel]).
 */
@Composable
private fun PictureButtons(ready: Boolean, onSet: () -> Unit, onSave: () -> Unit) {
    val height = ButtonDefaults.MediumContainerHeight
    val padding = ButtonDefaults.contentPaddingFor(height)
    val direction = LocalLayoutDirection.current
    val gap = 8.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = (maxWidth - gap) / 2 - padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction)
        val words = @Composable { text: String ->
            val fit = fitLabel(text, ButtonDefaults.textStyleFor(height), room.value)
            Text(text, style = fit.style, textAlign = TextAlign.Center, maxLines = fit.lines, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            FilledTonalButton(
                onClick = onSet,
                shapes = ButtonDefaults.shapesFor(height),
                enabled = ready,
                contentPadding = padding,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(height).testTag("picture-set"),
            ) { words("Set as wallpaper") }
            Button(
                onClick = onSave,
                shapes = ButtonDefaults.shapesFor(height),
                enabled = ready,
                contentPadding = padding,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(height).testTag("picture-save"),
            ) { words("Save to gallery") }
        }
    }
}

/** The scene drawn as [look] says, at this box's own size: a smaller copy of the picture. Nothing where Android refuses it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun PicturePreview(shader: PictureShader, look: PictureLook, modifier: Modifier) {
    val failed = remember(shader) { booleanArrayOf(false) }
    Box(
        modifier.drawBehind {
            if (failed[0] || size.width < 1f || size.height < 1f) return@drawBehind
            drawIntoCanvas { canvas ->
                try {
                    shader.draw(canvas.nativeCanvas, size.width.toInt(), size.height.toInt(), look)
                } catch (_: RuntimeException) {
                    failed[0] = true
                }
            }
        },
    )
}

/**
 * A control over a range ([range]): its [title] and [value] on a line, and a slider under it that a screen reader
 * adjusts, hearing the value.
 */
@Composable
private fun ValueSlider(
    title: String,
    value: String,
    at: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    tag: String,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).saidBySlider())
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.saidBySlider())
        }
        Slider(
            value = at.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            // The marks of the 286 steps of a day would run together into a line through the bar.
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .saysValue(title, value),
        )
    }
}

/** The error under the picture, and Edit for a shader that doesn't compile ([onEdit]). */
private fun LazyListScope.problemItem(problem: PictureProblem, onEdit: (() -> Unit)?) {
    item(key = "problem") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("picture-problem")) {
            Text(problem.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.announced())
            if (onEdit != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = onEdit) { Text("Edit") }
        }
    }
}

/** A message in the composer: after a save, with Open and Undo ([SavedVisuals]); else the message alone. */
@Composable
private fun PictureSnackbar(visuals: SnackbarVisuals, dismiss: () -> Unit, undo: () -> Unit, context: Context) {
    if (visuals !is SavedVisuals) return Snackbar { Text(visuals.message) }
    val colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)
    Snackbar(
        action = {
            Row {
                TextButton(shapes = ButtonDefaults.shapes(), colors = colors, onClick = {
                    dismiss()
                    runCatching { context.startActivity(PictureFiles.open(visuals.uri)) }
                }) { Text("Open") }
                TextButton(shapes = ButtonDefaults.shapes(), colors = colors, onClick = undo) { Text("Undo") }
            }
        },
    ) { Text(visuals.message) }
}
