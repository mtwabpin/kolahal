// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.theme.GuiTheme

/**
 * A widgets page with no widgets ([EmptyPage]): its picture, "No widgets yet", one line, and Add a widget
 * ([onAdd]: the picker, for this page). A page that isn't the only one has Remove page under it too
 * ([onRemove]), a quieter text button: the page is empty, so it goes at once, with nothing to undo.
 * The same on every widgets page; the strip above names the page. A short page scrolls.
 */
@Composable
internal fun EmptyWidgetsPage(onAdd: () -> Unit, modifier: Modifier = Modifier, onRemove: (() -> Unit)? = null) {
    GuiTheme {
        Column(
            modifier
                .fillMaxSize()
                .testTag("widgets-empty")
                .verticalScroll(rememberScrollState()),
        ) {
            EmptyPage(EmptyPicture.WIDGETS, "No widgets yet", "Add a clock, weather, music or a plugin's card") {
                Button(onClick = onAdd, shapes = ButtonDefaults.shapes()) { IconLabel(R.drawable.ic_add, ADD_WIDGET) }
                onRemove?.let {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = it, shapes = ButtonDefaults.shapes()) { Text(REMOVE_PAGE) }
                }
            }
        }
    }
}
