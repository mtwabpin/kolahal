// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.semantics

/**
 * A text field that is never offered to an autofill service (a password manager). Every text field in
 * the app takes it (NoAutofillTest checks), on the field's own modifier: the `modifier =` of
 * `TextField(` or `BasicTextField(`.
 *
 * Compose tells Android when a field that can be filled is entered, whatever the window says, and a
 * text field says it holds text that can be filled. This says it holds nothing to fill, and as the
 * modifier passed in comes before the field's own, it decides. No autofill session starts then, in
 * any window: an activity's, a sheet's, a dialog's. The activities' windows are excluded as well
 * ([com.mtwabpin.kolahal.AutofillOff]). The keyboard's suggestions and clipboard stay.
 */
fun Modifier.noAutofill(): Modifier = semantics { contentDataType = ContentDataType.None }
