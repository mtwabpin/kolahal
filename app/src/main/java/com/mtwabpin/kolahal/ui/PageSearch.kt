// LAST_UPDATED: [2026-12-24 Thu 16:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/**
 * A tab page's search, behind a button ([GuiListPage]): Settings', Scripts' and Shaders'.
 * - [label] names the button and is the field's placeholder: "Search scripts".
 * - [tag] is the field's test tag.
 */
internal class PageSearch(
    val query: String,
    val onQuery: (String) -> Unit,
    val label: String,
    val tag: String = "page-search",
    val keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
)

/**
 * The button that opens a tab page's search: a floating button with the search icon, at the bottom
 * end. [small] over the page's own floating button (Add script), stacked; a standard one alone.
 * The small one lines up with the end of the button under it ([smallFloating]).
 */
@Composable
internal fun SearchButton(label: String, small: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Labeled(label, modifier) {
        val icon = @Composable { Icon(painterResource(R.drawable.ic_search), contentDescription = label) }
        if (small) SmallFloatingActionButton(onClick = onClick, modifier = Modifier.smallFloating(), content = icon)
        else FloatingActionButton(onClick = onClick, content = icon)
    }

/** Material's small floating button, 40 dp square. */
private val SMALL_FAB = 40.dp

/**
 * For a small floating button at a page's end: its touch area is wider than it is, so it moves by the difference, to end
 * where the page's rows and its larger buttons do.
 */
@Composable
internal fun Modifier.smallFloating(): Modifier =
    offset(x = ((LocalMinimumInteractiveComponentSize.current - SMALL_FAB) / 2).coerceAtLeast(0.dp))

/**
 * The open search, in the navigation bar's place: the field, with the search icon in front and ✕ at
 * its end, which empties it and closes the search ([onClose]).
 * - On the page's own color, not the bar's. The page makes room for the keyboard, so the field
 *   sits right on it; with the keyboard down, above the navigation bar.
 * - [focus]: the field takes the focus as it opens and the keyboard comes up, as after the button.
 */
@Composable
internal fun OpenSearch(search: PageSearch, focus: Boolean, onClose: () -> Unit) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (focus) {
            requester.requestFocus()
            keyboard?.show()
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarScrim()
            .bottomBarRoom()
            .testTag("open-search"),
    ) {
        SearchField(
            search.query,
            search.onQuery,
            search.label,
            Modifier
                .fillMaxWidth()
                .focusRequester(requester)
                .testTag(search.tag),
            clear = "Close the search",
            onClear = onClose,
            keyboardOptions = search.keyboardOptions,
        )
    }
}

/**
 * A page's search in its top bar's place, as Gmail's and Android Settings' are: Back at the start
 * ([onClose]: closes the search and empties it), then the field, with [placeholder] while it is
 * empty and × ("Clear search") while it isn't. The field takes the focus as it opens and the
 * keyboard comes up. As tall as a small top bar, under the status bar. [tag] is the field's test tag.
 */
@Composable
internal fun SearchTopBar(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    tag: String = "page-search",
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        requester.requestFocus()
        keyboard?.show()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .heightIn(min = TopAppBarDefaults.TopAppBarExpandedHeight)
            .padding(start = 4.dp, end = 16.dp)
            .testTag("search-top-bar"),
    ) {
        BackButton(onClose)
        SearchField(
            query,
            onQuery,
            placeholder,
            Modifier
                .weight(1f)
                .focusRequester(requester)
                .testTag(tag),
            clear = "Clear search",
        )
    }
}
