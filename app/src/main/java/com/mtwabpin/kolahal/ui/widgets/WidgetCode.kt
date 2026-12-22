// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.home.LocalHomeWindow
import com.mtwabpin.kolahal.widgets.CodePicture
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.codePicture
import kotlin.math.floor

/** The code full screen, for tests. */
internal const val FULL_CODE_TAG = "code-full"

/** From this width a wide card has a barcode's words beside it. */
private val WORDS_BESIDE_BARS = 240.dp

/** What a screen reader calls the picture. */
private val CodePicture.said: String get() = if (isBars) "Barcode" else "QR code"

/**
 * `code`: a QR code or a barcode, black on white in every theme, as scanners need it.
 * - A small card has the code alone. A wide or a large one has its title and its label where there is
 *   room beside or under the code. A large barcode without a label has its value under it.
 *   In a tall, narrow card a barcode runs down the card, so its bars are wide enough to scan.
 * - A tap on the code shows it full screen and bright ([FullCode]), in place of the card's own tap. A
 *   preview takes no taps, so there it does nothing.
 * - The parser refuses a value that makes no code. Should one come all the same, the card shows it as text.
 */
@Composable
internal fun CodeBody(spec: WidgetSpec.Code, box: WidgetSizes.Box) {
    val picture = remember(spec.format, spec.value) { codePicture(spec.format, spec.value) }
    if (picture == null) {
        QuietLine(spec.value, small = box == WidgetSizes.Box.SMALL)
        return
    }
    val title = LocalUntitled.current
    val label = spec.label
    var full by rememberSaveable { mutableStateOf(false) }
    // A card on a plugin's page has a tap of its own only when the plugin gives one; the code opens there too.
    val live = LocalCardTap.current != null || LocalOnPage.current
    val held = LocalCardLongPress.current
    val press = if (live) Modifier
        .combinedClickable(
            interactionSource = null,
            indication = null,
            onClickLabel = "show full screen",
            onLongClick = held,
        ) { full = true }
        .semantics { contentDescription = picture.said } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(press), contentAlignment = Alignment.Center) {
        val w = maxWidth
        val h = maxHeight
        when {
            box == WidgetSizes.Box.SMALL -> CodePanel(picture, if (picture.isBars) Modifier.fillMaxSize() else Modifier.size(min(w, h)))

            picture.isBars && box == WidgetSizes.Box.WIDE -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val words = w >= WORDS_BESIDE_BARS && (title != null || label != null)
                if (words) CodeWords(null, title, label, Modifier.weight(1f))
                CodePanel(picture, if (words) Modifier.width(w * 0.66f).height(h) else Modifier.fillMaxSize())
            }

            picture.isBars && box == WidgetSizes.Box.LARGE && NarrowCard.isNarrow(w, h) -> NarrowParts(gap = 6.dp) {
                val ink = MaterialTheme.colorScheme.onSurface
                title?.let { StackWords(cardText(it), MaterialTheme.typography.titleSmall, ink, rank = 2) }
                CodePanel(picture, Modifier.narrowPart(0, 84.dp, fills = true).fillMaxWidth(), upright = true)
                StackWords(
                    cardText(label ?: spec.value), MaterialTheme.typography.labelMedium, ink,
                    rank = 1, centered = true, modifier = Modifier.fillMaxWidth(), keeps = 2,
                )
            }

            picture.isBars -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                if (spec.base.icon != null || title != null) CodeWords(spec.base.icon, title, null, Modifier.fillMaxWidth())
                CodePanel(picture, Modifier.fillMaxWidth().weight(1f, fill = false).height(120.dp))
                CodeLabel(label ?: spec.value)
            }

            // Wider than tall, with room for words: the code at one side, its words beside it.
            w >= h + 88.dp && (title != null || label != null) -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CodePanel(picture, Modifier.size(h))
                CodeWords(spec.base.icon.takeIf { box == WidgetSizes.Box.LARGE }, title, label, Modifier.weight(1f))
            }

            box == WidgetSizes.Box.WIDE -> CodePanel(picture, Modifier.size(min(w, h)))

            else -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                // The words take their lines first, at any font size; the code is as large as the rest allows.
                // A tall card has room for three lines.
                val lines = if (box == WidgetSizes.Box.LARGE && isTall(w, h) && !LocalOnPage.current) 3 else 1
                CodePanel(picture, Modifier.weight(1f, fill = false).aspectRatio(1f))
                (label ?: title)?.let { CodeLabel(it, lines, w) }
            }
        }
    }
    if (full) FullCode(picture, title ?: spec.base.title, label ?: spec.value.takeIf { picture.isBars }) { full = false }
}

/** The words under a code, on one line, or on up to [lines] of them in a card [width] wide. */
@Composable
private fun CodeLabel(text: String, lines: Int = 1, width: Dp = 0.dp) = Text(
    cardText(text),
    style = if (lines > 1) fitWords(text, MaterialTheme.typography.titleSmall, width.value) else MaterialTheme.typography.titleSmall,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth(),
)

/** The card's icon, its title and the code's label, beside or over the code. */
@Composable
private fun CodeWords(icon: String?, title: String?, label: String?, modifier: Modifier) {
    val type = MaterialTheme.typography
    Column(modifier) {
        icon?.let {
            WidgetIconText(it, type.titleMedium, cardRoleColor(), 24.dp)
            if (title != null || label != null) Spacer(Modifier.height(8.dp))
        }
        title?.let { Text(cardText(it), style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        label?.let {
            Text(cardText(it), style = type.bodyMedium, color = lookColors().muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * [picture] in the middle of a white panel. Each module is a whole number of pixels, so every edge is sharp.
 * With [upright] a barcode runs from the top to the bottom.
 */
@Composable
private fun CodePanel(picture: CodePicture, modifier: Modifier, upright: Boolean = false) {
    Canvas(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
    ) {
        val across = picture.width + picture.quiet * 2
        // How long the barcode's room is and how high its bars are. Upright, the barcode lies on its side.
        val long = if (upright) size.height else size.width
        val high = if (upright) size.width else size.height
        val raw = if (picture.isBars) long / across else minOf(size.width, size.height) / across
        val cell = if (raw >= 1f) floor(raw) else raw
        val left = floor((long - cell * picture.width) / 2)
        val edge = if (picture.isBars) minOf(8.dp.toPx(), high / 6) else 0f
        val top = if (picture.isBars) edge else floor((size.height - cell * picture.rows.size) / 2)
        val tall = if (picture.isBars) high - edge * 2 else cell
        picture.rows.forEachIndexed { y, row ->
            // Dark modules side by side are one rectangle: no hairline between them.
            var x = 0
            while (x < row.size) {
                if (!row[x]) {
                    x++
                    continue
                }
                val from = x
                while (x < row.size && row[x]) x++
                val along = left + from * cell
                val down = top + y * cell
                val wide = (x - from) * cell
                if (upright) drawRect(Color.Black, Offset(down, along), Size(tall, wide))
                else drawRect(Color.Black, Offset(along, down), Size(wide, tall))
            }
        }
    }
}

/**
 * [picture] full screen on white, with its [title] and [label], at the screen's highest brightness. A
 * tap anywhere, Back and a Home press close it ([onClose]). The brightness is asked for by the dialog's own window
 * and given back when it closes, so the phone's setting never changes.
 */
@Composable
private fun FullCode(picture: CodePicture, title: String?, label: String?, onClose: () -> Unit) {
    LocalHomeWindow.current(onClose)
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val before = window?.attributes?.screenBrightness
            fun brightness(level: Float) {
                window?.let { it.attributes = it.attributes.apply { screenBrightness = level } }
            }
            brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL)
            // Dark icons in the bars: the page is white in every theme.
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
            onDispose { before?.let(::brightness) }
        }
        val type = MaterialTheme.typography
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.White)
                .clickable(interactionSource = null, indication = null, onClickLabel = "close", onClick = onClose)
                .testTag(FULL_CODE_TAG)
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // The words take their room first, so a phone on its side still shows the whole code.
                CodePanel(
                    picture,
                    Modifier
                        .weight(1f, fill = false)
                        .then(if (picture.isBars) Modifier.fillMaxWidth().height(200.dp) else Modifier.aspectRatio(1f))
                        .semantics { contentDescription = picture.said },
                )
                title?.let {
                    // Without its styles: the theme's colors are made for the theme's ground, not for white.
                    Text(
                        cardText(it).text,
                        style = type.headlineSmall,
                        color = Color.Black,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                label?.let {
                    Text(
                        cardText(it).text,
                        style = type.bodyLarge,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
