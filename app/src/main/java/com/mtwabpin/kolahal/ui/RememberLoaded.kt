// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * What [read] gave, or why it failed. When the caller was canceled meanwhile (something else is to be shown), it ends
 * here instead: a canceled read is no failure to show.
 */
internal suspend fun <T> resultOf(read: suspend () -> T): Result<T> =
    runCatching { read() }.onFailure { currentCoroutineContext().ensureActive() }

/**
 * What a place on screen draws once it is loaded, such as an app's icon: null until then, or when there is none.
 * - [keys] say what it is of. With other keys it starts over: a place that gets another app never shows the last
 *   app's icon. (`produceState` alone keeps its value when its keys change.)
 * - [cached] gives the one a cache holds, at once. It must not block. Without one, [load] runs on [Dispatchers.IO].
 * - A change of [again] reads the same thing again; the one shown stays until the new one is there.
 * - [onLoaded] is told what each read gave.
 */
@Composable
internal fun <T : Any> rememberLoaded(
    vararg keys: Any?,
    again: Any? = Unit,
    cached: () -> T? = { null },
    onLoaded: (T?) -> Unit = {},
    load: () -> T?,
): T? = key(keys.asList()) {
    val told by rememberUpdatedState(onLoaded)
    val shown by produceState(cached(), again) {
        val read = cached() ?: withContext(Dispatchers.IO) { load() }
        value = read
        told(read)
    }
    shown
}
