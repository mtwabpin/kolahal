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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.pictures.PictureOut
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogBody
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.LocalStepAside
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.home.rememberScreenReader
import com.mtwabpin.kolahal.ui.rememberStepAside
import com.mtwabpin.kolahal.ui.shaders.ShaderParamRows
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lab's picture composer ([com.mtwabpin.kolahal.data.Lab.Feature.PICTURE]): a still picture of the scene asked for
 * ([PictureRequest]), as large as the phone can draw, to save to the gallery, share or set as the wallpaper.
 * Nothing shows on an Android older than 13: shaders need it, and no way in is offered there.
 */
@Composable
fun PictureScreen(vm: TerminalViewModel) {
    val asked by PictureRequest.shader.collectAsStateWithLifecycle()
    // Kept with the page: after Android stopped Kolahal, nobody asks again.
    var kept by rememberSaveable { mutableStateOf<String?>(null) }
    val shader = asked ?: kept
    SideEffect { kept = shader }
    if (shader == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        LaunchedEffect(Unit) { vm.closeScreen() }
        return
    }
    GuiTheme {
        // Another scene asked for is another picture.
        key(shader) {
            PictureComposer(shader, vm.config, onBack = vm::closeScreen) {
                vm.closeScreen()
                vm.openShaderEditor(shader)
            }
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

/** Runs [work] as the job that [running] holds, until it ends. One that took its place after a cancel stays there. */
internal fun CoroutineScope.launchAs(running: MutableState<Job?>, work: suspend CoroutineScope.() -> Unit) {
    running.value = launch {
        try {
            work()
        } finally {
            if (running.value === coroutineContext.job) running.value = null
        }
    }
}

/** The picture Kolahal saved last ([uri]), and what it was made with ([key]): Share and Set as wallpaper use it while nothing changed. */
private class Saved(val uri: Uri, val key: Any)

/** The message after a save, with Open and Undo. */
private class SavedVisuals(val uri: Uri) : SnackbarVisuals {
    override val message = PictureOut.SAVED
    override val actionLabel = "Undo"
    override val withDismissAction = false
    override val duration = SnackbarDuration.Long
}

/** The question before the app sets the wallpaper itself, where the phone has no screen of its own for it. */
private class Asking(val uri: Uri, val live: Boolean)

/**
 * What was picked for a picture, and the day and the battery it is made with: kept while the page is open, over a rotation and
 * after Android stopped Kolahal. The picture stays the one that was saved until something on the page changes.
 */
@Stable
internal class PictureChoices(
    dark: Boolean, minute: Int, val day: Long, val battery: Float, val charging: Boolean, time: Float? = null, seed: Int = 0, size: String? = null,
) {
    var dark by mutableStateOf(dark)
    var minute by mutableIntStateOf(minute)

    /** The moment picked; null: the scene's first ([PictureMath.startTime]). */
    var time by mutableStateOf(time)
    var seed by mutableIntStateOf(seed)

    /** The size's id; null: the first there is. */
    var size by mutableStateOf(size)

    val hour: LocalTime get() = LocalTime.of(minute / 60, minute % 60)

    /** The phone in the picture: its battery when the page opened, at the hour picked. */
    fun phone() = ShaderValues.Phone(battery, charging, hour)

    companion object {
        val Saver = listSaver<PictureChoices, Any?>(
            save = { listOf(it.dark, it.minute, it.day, it.battery, it.charging, it.time, it.seed, it.size) },
            restore = { PictureChoices(it[0] as Boolean, it[1] as Int, it[2] as Long, it[3] as Float, it[4] as Boolean, it[5] as Float?, it[6] as Int, it[7] as String?) },
        )
    }
}

/**
 * The composer (D in the drafts): the picture is the whole window, under Android's bars, as the wallpaper will look. Over it
 * are Back with the scene's name and Share at the top, and one panel ([PicturePanel]) at the bottom, or at the end of a window
 * wider than tall: the scene's parameters (the picture's own: home's stay as they are), Frame, Time of day and the
 * arrangement where the scene has them, Dark or Light and the size, which scroll, then Set as wallpaper and Save to gallery.
 * - While a finger drags a slider only that slider stays ([StepAside]). A tap on the picture hides everything, and another or
 *   Back brings it back. With a screen reader on nothing hides.
 * - In a window of another shape than the picture ([PictureMath.place]) the whole picture is beside the controls, or over them.
 * - While the picture is drawn at full size the panel says so, and Back cancels it.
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

    val choices = rememberSaveable(saver = PictureChoices.Saver) {
        val phone = ShaderActions.phone(app)
        val now = LocalDateTime.now()
        PictureChoices(
            dark = config[Keys.THEME_ALWAYS_DARK] || systemDark, minute = now.hour * 60 + now.minute,
            day = now.toLocalDate().toEpochDay(), battery = phone.battery, charging = phone.charging,
        )
    }
    val params = rememberSaveable(
        saver = Saver(save = { it.kept() }, restore = { from: ArrayList<HashMap<String, String>> -> PictureParams(app, name, choices.phone(), from) { choices.hour } }),
    ) { PictureParams(app, name, choices.phone()) { choices.hour } }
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
    // The scene's photo, when it takes one: read off the main thread, again when one is picked.
    val photos by ShaderImages.version.collectAsStateWithLifecycle()
    val photo by produceState<Bitmap?>(null, name, meta, photos) {
        value = meta?.let { m -> withContext(Dispatchers.IO) { ShaderImages.read(app, name, m) } }
    }
    // Read where the picture is drawn, so a step of a slider draws it again and composes only the slider's row.
    val look = remember(meta, choices, params, palettes, screen, cell) {
        derivedStateOf {
            meta?.let { m ->
                val phone = choices.phone()
                PictureLook(
                    palettes.getValue(choices.dark), choices.dark,
                    PictureMath.values(m.params, set[name].orEmpty(), follows[name].orEmpty(), formulas[name].orEmpty(), phone, given),
                    choices.time ?: PictureMath.startTime(m), PictureMath.date(LocalDate.ofEpochDay(choices.day), choices.minute),
                    choices.seed.toFloat(), screen.width(), cell.first, cell.second, phone.battery, phone.charging, photo,
                    screenH = screen.height(),
                )
            }
        }
    }
    val sizes = remember(maxSide, screen) { PictureMath.sizes(screen.width(), screen.height(), maxSide) }
    val size = PictureMath.size(sizes, choices.size)

    val drawing = remember { mutableStateOf<Job?>(null) }
    var job by drawing
    var problem by remember { mutableStateOf<PictureProblem?>(null) }
    var saved by remember { mutableStateOf<Saved?>(null) }
    var asking by remember { mutableStateOf<Asking?>(null) }
    // A tap on the picture hid the rest. With a screen reader on nothing hides: what it reads would be gone.
    var hidden by rememberSaveable { mutableStateOf(false) }
    val screenReader = rememberScreenReader()
    val alone = hidden && !screenReader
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
    val ready = meta != null && preview != null && size != null && !busy

    // Draws the picture at full size, off the main thread, and hands it to [then] with what it was made of.
    fun draw(then: suspend (Bitmap, Any) -> Unit) {
        val c = code ?: return
        val l = look.value ?: return
        val s = size ?: return
        if (job != null) return
        problem = null
        scope.launchAs(drawing) {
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
            // It is on the panel.
            if (problem != null) hidden = false
        }
    }

    // The picture as an address another app can read: the one saved, while nothing changed, or a new one.
    fun withPicture(use: (Uri) -> Unit) {
        val l = look.value ?: return
        val s = size ?: return
        if (job != null) return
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

    PageBack(own = job != null || alone) {
        val running = job
        if (running != null) {
            running.cancel()
            job = null
            say("Cancelled")
        } else if (alone) hidden = false
        else onBack()
    }

    val title = meta?.title ?: name
    val aspect = size?.let { it.width.toFloat() / it.height } ?: (screen.width().toFloat() / screen.height().coerceAtLeast(1))
    val scroll = rememberScrollState()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics { paneTitle = "Make a picture" }
            .testTag("picture-page"),
    ) {
        val place = PictureMath.place(maxWidth.value, maxHeight.value, aspect)
        val color = MaterialTheme.colorScheme.surfaceContainer
        val aside = rememberStepAside(color, enabled = place.fills && !screenReader)
        if (place.fills && preview != null) PictureBars(code, look, aspect)

        // The picture, [fit] to the room it has; a tap on it hides the rest.
        val picture: @Composable (Modifier) -> Unit = { fit ->
            val ground = if (place.fills || alone) Modifier else Modifier.clip(RoundedCornerShape(24.dp)).background(color)
            if (preview == null) Spacer(fit.then(ground))
            else PicturePreview(
                preview, look, coarse = { aside.held != null },
                fit
                    .then(ground)
                    .then(
                        when {
                            screenReader -> Modifier
                            alone -> Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "Show the controls") { hidden = false }
                            else -> Modifier.pointerInput(aside) { detectTapGestures { if (aside.held == null) hidden = true } }
                        },
                    )
                    .semantics {
                        contentDescription = "Picture of $title"
                        if (!alone) role = Role.Image
                    }
                    .testTag("picture-preview"),
            )
        }
        val top: @Composable (Modifier) -> Unit = { modifier ->
            PictureTop(
                title.takeIf { place.fills }, shown = !alone && !busy,
                onBack = {
                    job?.cancel()
                    onBack()
                },
                onShare = onShare.takeIf { ready }, modifier,
            )
        }
        val panel: @Composable (Modifier) -> Unit = { modifier ->
            PicturePanel(
                state = when {
                    compileError != null -> PanelState.BROKEN
                    meta == null || preview == null -> PanelState.NONE
                    // Beside the picture it is said where the buttons are.
                    busy -> if (place.fills) PanelState.BUSY else PanelState.NONE
                    else -> PanelState.CONTROLS
                },
                problem = shown, scroll = scroll, onEdit = onEdit, modifier = modifier,
                buttons = { if (size != null && place.fills) PictureButtons(onSet, onSave) },
            ) {
                val m = meta ?: return@PicturePanel
                if (m.ownParams.isNotEmpty()) ShaderParamRows(name, m.ownParams, params, at = remember(choices.minute) { choices.phone() }, plain = true)
                if (PictureMath.hasFrame(m)) FrameRow(choices, PictureMath.startTime(m))
                if (PictureMath.hasHour(m, m.params.map { ShaderParams.follow(follows[name].orEmpty(), it) })) HourRow(choices)
                if (PictureMath.hasSeed(m)) SeedRow(choices)
                LookRow(choices)
                // With one size there is nothing to pick.
                if (sizes.size > 1) SizeRow(sizes, size) {
                    choices.size = it
                    // It was about the size before.
                    problem = null
                }
            }
        }
        val messages: @Composable (Modifier) -> Unit = { modifier ->
            SnackbarHost(snackbar, modifier) { data -> PictureSnackbar(data.visuals, { data.dismiss() }, { data.performAction() }, context) }
        }
        CompositionLocalProvider(LocalStepAside provides aside.takeIf { place.fills }) {
            if (place.fills) {
                picture(Modifier.fillMaxSize())
                PictureOver(place, maxWidth, maxHeight, shown = !alone, aside, top, panel, messages)
            } else {
                if (alone) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    picture(Modifier.aspectRatio(aspect))
                    messages(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(controlInsets()))
                } else PictureBeside(place, aspect, picture, top, panel, messages) {
                    if (busy) Drawing() else if (ready) PictureButtons(onSet, onSave)
                }
            }
        }
    }

    asking?.let { a ->
        var where by remember(a) { mutableStateOf(PictureWallpaper.Where.BOTH) }
        AlertDialog(
            onDismissRequest = { asking = null },
            icon = { Icon(painterResource(R.drawable.ic_wallpaper), null) },
            title = { DialogBars(); Text(PictureMath.QUESTION) },
            text = {
                DialogBody(16.dp) {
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
