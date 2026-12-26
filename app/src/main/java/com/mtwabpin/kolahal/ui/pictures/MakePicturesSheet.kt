// LAST_UPDATED: [2026-12-26 Sat 11:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.SharedText
import com.mtwabpin.kolahal.pictures.Made
import com.mtwabpin.kolahal.pictures.MadePictures
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.PictureAsks
import com.mtwabpin.kolahal.terminal.pictures.PictureParts
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The title of the sheet, and the row in a plugin's sheet that opens it. */
internal const val MAKE_PICTURES = "Make pictures"

/** The tags of the sheet, of each picture in it by its name, and of its buttons: tests find them by these. */
internal const val PICTURES_SHEET_TAG = "make-pictures"
internal const val PICTURES_SAVE_TAG = "make-pictures-save"
internal const val PICTURES_SHARE_TAG = "make-pictures-share"
internal fun pictureTag(file: String) = "make-pictures-$file"

/** How high the pictures are in the sheet's row, and how wide one that isn't a phone's screen. */
private val PICTURE_HEIGHT = 300.dp
private val TILE_WIDTH = 200.dp
private val PICTURE_SHAPE = RoundedCornerShape(16.dp)

/** Around a picture that isn't a whole screen: the page's color in every picture, whatever this phone's theme is. */
private val PAGE_COLOR = Palettes.named(Keys.THEME.default).bg

/** The pictures of the sheet that is open. A window that comes to the front draws the sheet again, and nothing is made twice. */
private var kept: Pair<PictureAsks.Ask, MadeSet>? = null

/** Shows Make pictures when something asks for it ([PictureAsks]), in both styles. */
@Composable
internal fun MakePicturesHost() {
    val ask by PictureAsks.ask.collectAsStateWithLifecycle()
    val shown = ask ?: return
    key(shown) {
        GuiTheme {
            MakePicturesSheet(shown) {
                kept = null
                PictureAsks.closed(shown)
            }
        }
    }
}

/**
 * Make pictures of the plugin of [ask], for its author: what its page, its widget and its command show now, drawn as Get plugins will
 * have them ([PictureMaker]). A tap opens a picture, and its Remove takes it out of the set. Share sends the set as a zip, Save
 * writes it to a `pictures` folder in a folder you pick. What has no picture is said under them, with what to do.
 */
@Composable
private fun MakePicturesSheet(ask: PictureAsks.Ask, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var script by remember { mutableStateOf<Script?>(null) }
    var made by remember { mutableStateOf(kept?.takeIf { it.first === ask }?.second) }
    var failed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ask) {
        val s = withContext(Dispatchers.IO) { ScriptRepository.get(context).byName(ask.plugin) } ?: return@LaunchedEffect onDismiss()
        script = s
        if (made != null) return@LaunchedEffect
        try {
            made = PictureMaker.make(context, PictureParts.now(context.applicationContext, s)).also { kept = ask to it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = "The pictures couldn't be made: ${e.message ?: "something went wrong"}"
        }
    }
    val pictures = made?.pictures.orEmpty()

    fun take(gone: Made) {
        val left = pictures.filter { it !== gone }
        // Their numbers have no gaps.
        val names = PicturePlan.names(left.map { it.name.kind })
        made = made?.let { MadeSet(left.mapIndexed { i, one -> Made(names[i], one.webp) }, it.missing) }?.also { kept = ask to it }
    }

    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            val said = withContext(Dispatchers.IO) { save(context, uri, pictures) }
            Toast.makeText(context.applicationContext, said, Toast.LENGTH_LONG).show()
        }
    }
    GuiSheet(
        onDismiss,
        scroll = true,
        sides = 0.dp,
        foot = if (pictures.isEmpty()) null else {
            { _ ->
                TwoButtons(
                    "Share", PICTURES_SHARE_TAG,
                    onQuiet = {
                        scope.launch {
                            val send = withContext(Dispatchers.IO) { runCatching { zipToSend(context, ask.plugin, pictures) }.getOrNull() }
                            if (send == null || runCatching { context.startActivity(send) }.isFailure)
                                Toast.makeText(context.applicationContext, "The pictures couldn't be shared", Toast.LENGTH_LONG).show()
                        }
                    },
                    "Save", PICTURES_SAVE_TAG,
                    onMain = { launchPicker(context) { folder.launch(null) } },
                )
            }
        },
    ) {
        val type = MaterialTheme.typography
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag(PICTURES_SHEET_TAG)) {
            SheetTitle(MAKE_PICTURES)
            val s = script
            Text(
                listOfNotNull(s?.let { "${it.name}.${it.lang.ext}" } ?: ask.plugin, s?.let { ScriptMeta.version(it.code) }?.let { "v$it" }).joinToString(" · "),
                style = type.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = quiet,
            )
            Text(
                "Pictures of what ${s?.let { ScriptMeta.title(it.code) } ?: ask.plugin} shows now. Anyone can see them once you share the plugin, so use sample entries.",
                style = type.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        val set = made
        when {
            failed != null -> Note(failed.orEmpty())
            set == null -> Working()
            else -> {
                if (pictures.isNotEmpty()) Strip(pictures, ::take)
                set.missing.forEach { Note(it) }
                if (pictures.isEmpty() && set.missing.isEmpty()) Note("There are no pictures left. Open Make pictures again to make them.")
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Working() = Column(
    Modifier.fillMaxWidth().height(PICTURE_HEIGHT),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    LoadingIndicator()
    Text("Making the pictures", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.announced())
}

/** A sentence under the pictures: what has none, and what to do. */
@Composable
private fun Note(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp).announced(),
)

/** The [pictures] side by side, each with its name under it. */
@Composable
private fun Strip(pictures: List<Made>, onTake: (Made) -> Unit) {
    var whole by remember { mutableStateOf<ImageBitmap?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (made in pictures) key(made.webp) {
            val name = made.name.file.substringBefore('.')
            val image by produceState<ImageBitmap?>(null, made.webp) {
                value = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(made.webp, 0, made.webp.size)?.asImageBitmap() }
            }
            val page = made.name.kind == PluginPictures.Kind.PAGE
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .height(PICTURE_HEIGHT)
                        .width(if (page) PICTURE_HEIGHT * PicturePlan.WIDTH_DP / PicturePlan.HEIGHT_DP else TILE_WIDTH)
                        .clip(PICTURE_SHAPE)
                        .background(PAGE_COLOR)
                        .clickable(onClickLabel = "Open", role = Role.Button) { whole = image }
                        .testTag(pictureTag(made.name.file)),
                ) {
                    image?.let {
                        Image(
                            it,
                            contentDescription = name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(if (page) 0.dp else 8.dp),
                        )
                    }
                    RemoveButton("Remove $name", Modifier.align(Alignment.TopEnd)) { onTake(made) }
                }
                Text(
                    name,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    whole?.let { WholePicture(it) { whole = null } }
}

/** Takes a picture out of the set: the cross in its corner, as an attachment has it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RemoveButton(label: String, modifier: Modifier, onClick: () -> Unit) = Labeled(label, modifier) {
    FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        Icon(painterResource(R.drawable.ic_close), label, Modifier.size(20.dp))
    }
}

/** One picture over the whole screen. A tap or Back closes it. */
@Composable
private fun WholePicture(image: ImageBitmap, onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Close", role = Role.Button, onClick = onClose).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) { Image(image, contentDescription = "The picture", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
}

/** A sheet's two buttons at its foot: [quiet], then [main]. Side by side, and with a larger font one over the other, [main] first. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TwoButtons(quiet: String, quietTag: String, onQuiet: () -> Unit, main: String, mainTag: String, onMain: () -> Unit) {
    val inside = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    val first: @Composable (Modifier) -> Unit = { m ->
        FilledTonalButton(onQuiet, shapes = ButtonDefaults.shapes(), contentPadding = inside, modifier = m.heightIn(min = 48.dp).testTag(quietTag)) {
            Text(quiet, textAlign = TextAlign.Center)
        }
    }
    val second: @Composable (Modifier) -> Unit = { m ->
        Button(onMain, shapes = ButtonDefaults.shapes(), contentPadding = inside, modifier = m.heightIn(min = 48.dp).testTag(mainTag)) {
            Text(main, textAlign = TextAlign.Center)
        }
    }
    if (LocalDensity.current.fontScale <= 1f) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    } else {
        second(Modifier.fillMaxWidth())
        first(Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

/** The share of a zip with [pictures], for Android's sheet. Reads and writes files. */
private fun zipToSend(context: Context, plugin: String, pictures: List<Made>): Intent {
    val file = MadePictures(context).shared(plugin, pictures)
    val uri = FileProvider.getUriForFile(context, SharedText.authority(context), file)
    val send = Intent(Intent.ACTION_SEND).setType("application/zip")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    return Intent.createChooser(send, null)
}

/**
 * Writes [pictures] to a `pictures` folder in the folder [tree], or to that folder when it is one itself. The pictures there from before go: a
 * set is whole ([replacePictures]). Everything else there stays, a sample.json too. Returns what to say.
 */
internal fun save(context: Context, tree: Uri, pictures: List<Made>): String = runCatching {
    val picked = checkNotNull(DocumentFile.fromTreeUri(context, tree))
    val folder = when {
        picked.name == PluginPictures.FOLDER -> picked
        else -> picked.findFile(PluginPictures.FOLDER)?.takeIf { it.isDirectory } ?: checkNotNull(picked.createDirectory(PluginPictures.FOLDER))
    }
    replacePictures(folder, pictures) { file, webp -> checkNotNull(context.contentResolver.openOutputStream(file.uri)).use { it.write(webp) } }
    val where = if (folder === picked) PluginPictures.FOLDER else listOfNotNull(picked.name, PluginPictures.FOLDER).joinToString("/")
    "Saved ${if (pictures.size == 1) "1 picture" else "${pictures.size} pictures"} in $where"
}.getOrElse { "The pictures couldn't be saved there" }

/** What the name of a picture goes on with until all of the set are written. */
private const val PART = ".part"

/**
 * Puts [pictures] in [folder] in place of those there, with [write] for a file's bytes. They are written beside the old ones first, so
 * that a full phone, or a folder that takes no more files, leaves those as they were. Throws then.
 */
internal fun replacePictures(folder: DocumentFile, pictures: List<Made>, write: (DocumentFile, ByteArray) -> Unit) {
    val there = folder.listFiles().filter { it.isFile }
    // Of a save that was cut short. Android may have added an ending of its own.
    there.filter { file -> file.name.orEmpty().let { PART in it && PluginPictures.name(it.substringBefore(PART)) != null } }.forEach { it.delete() }
    val parts = ArrayList<DocumentFile>()
    try {
        for (one in pictures) {
            // As plain bytes: for a picture, Android would add .webp to the name.
            val part = checkNotNull(folder.createFile("application/octet-stream", one.name.file + PART))
            parts += part
            write(part, one.webp)
        }
    } catch (e: Exception) {
        parts.forEach { runCatching { it.delete() } }
        throw e
    }
    there.filter { PluginPictures.name(it.name.orEmpty()) != null }.forEach { it.delete() }
    for ((one, part) in pictures.zip(parts)) {
        if (runCatching { part.renameTo(one.name.file) }.getOrDefault(false)) continue
        // Not every app that keeps files can rename one.
        write(checkNotNull(folder.createFile("image/webp", one.name.file)), one.webp)
        part.delete()
    }
}
