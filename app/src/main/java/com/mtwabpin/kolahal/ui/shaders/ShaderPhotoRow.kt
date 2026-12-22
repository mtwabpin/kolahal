// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The height of the photo row's buttons and its picture: a touch target. */
private val PHOTO_ROW = 48.dp

/** The line under the label of a photo that a shader needs ([ShaderMeta.Image.required]) while none is chosen. */
internal const val NO_PHOTO_YET = "No photo yet"

/**
 * The row of a shader's photo ([ShaderMeta.image]) in its sheet, in the style of its parameters' rows: the header's
 * label, a small picture of the photo once one is chosen, and under them Choose… (Android's photo picker, which
 * needs no access to the phone's storage; a photo picked replaces the one before) and Remove while one is set. Both
 * buttons share the row evenly. While none is set, a line under the label says what the shader draws: an optional
 * photo's shader its own look in the theme's colors ("Theme colors"), one that needs a photo nothing much
 * ([NO_PHOTO_YET]).
 */
@Composable
internal fun ShaderPhotoRow(shader: String, image: ShaderMeta.Image, actions: ShaderActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val photos by ShaderImages.version.collectAsStateWithLifecycle()
    // The picture beside the label, read off the main thread, again when another is chosen.
    val photo by produceState<Bitmap?>(null, shader, image, photos) {
        value = withContext(Dispatchers.IO) { ShaderImages.read(context, shader, image.name) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) actions.pickPhoto(shader, image, uri)
    }
    SegmentedListItem(
        shapes = segShapes(0, 1),
        colors = segColors(),
        modifier = modifier.testTag("shader-photo"),
        leadingContent = photo?.let { bitmap ->
            {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(PHOTO_ROW)
                        .clip(RoundedCornerShape(8.dp)),
                )
            }
        },
        supportingContent = {
            Column {
                if (photo == null) {
                    Text(
                        if (image.required) NO_PHOTO_YET else ShaderCommands.THEME_COLORS,
                        Modifier.testTag("shader-photo state"),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val each = Modifier
                        .weight(1f)
                        .heightIn(min = PHOTO_ROW)
                    FilledTonalButton(
                        onClick = {
                            val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            launchPicker(context) { pick.launch(images) }
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = each.testTag("shader-photo choose"),
                    ) { Text("Choose…") }
                    if (photo != null) FilledTonalButton(
                        onClick = { actions.removePhoto(shader, image) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = each.testTag("shader-photo remove"),
                    ) { Text("Remove") }
                }
            }
        },
    ) {
        Text(image.label, Modifier.fillMaxWidth())
    }
}
