// LAST_UPDATED: [2026-12-24 Thu 20:35]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.SearchPageBack
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.widgets.PlacedIds
import com.mtwabpin.kolahal.widgets.ProviderEntry
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetPages
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.providerApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


private class ProviderGroup(
    val key: String,
    val label: String,
    val icon: ImageBitmap?,
    val work: ProfileKind?,
    val providers: List<ProviderEntry>,
    /** The labels of [providers] in lowercase, loaded once for the search. */
    val names: List<String>,
    /** The card text of [providers], loaded with them off the main thread. */
    val texts: List<CardText>,
    /** Where the app is installed: an update installs it in a new folder ([pickerPicturesKey]). */
    val install: String?,
)

/** A widget's name and, from Android 12, its description. */
private class CardText(val label: String, val description: String?)

/** Previews and icons decoded while the picker is open. A card that scrolls back into view shows them at once. */
private val pickerImages = object : android.util.LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

private fun Drawable.toImage(maxPx: Int): ImageBitmap? = runCatching {
    val w = intrinsicWidth.takeIf { it > 0 } ?: maxPx
    val h = intrinsicHeight.takeIf { it > 0 } ?: maxPx
    val scale = minOf(1f, maxPx.toFloat() / maxOf(w, h))
    toBitmap(
        (w * scale).toInt().coerceAtLeast(1),
        (h * scale).toInt().coerceAtLeast(1)
    ).asImageBitmap()
}.getOrNull()

/** The picker's groups: the widgets by app and profile ([providerApps]), each with its app's icon and profile badge. Off the main thread. */
private fun loadGroups(
    context: Context,
    widgets: WidgetHost,
    profiles: List<Profile>,
    iconPx: Int
): List<ProviderGroup> {
    val pm = context.packageManager
    return widgets.providerApps(context).map { a ->
        val icon = a.app?.let {
            runCatching {
                pm.getUserBadgedIcon(
                    pm.getApplicationIcon(it),
                    a.user
                )
            }.getOrNull()
        }?.toImage(iconPx)
        val kind =
            profiles.firstOrNull { it.serial == a.serial }?.kind?.takeIf { it != ProfileKind.PERSONAL }
        val texts = a.names.zip(a.descriptions) { name, description -> CardText(name, description) }
        ProviderGroup(
            "${a.pkg}:${a.serial}",
            a.label,
            icon,
            kind,
            a.providers,
            a.names.map { it.lowercase() },
            texts,
            a.app?.sourceDir,
        )
    }.sortedWith(compareBy({ it.label.lowercase() }, { it.work?.ordinal ?: -1 }))
}

/**
 * A saved script's widget, for the picker's Kolahal section.
 * - [script] is the script's name.
 * - [what] is the row's second line: the kind.
 * - [search] is its title, name and kind in lowercase.
 */
internal class PickerScriptRow(
    val script: String,
    val title: String,
    val what: String,
    val size: WidgetSize,
    val search: String
) {
    /** The source of the script's first widget: `script:<name>`. */
    val source: String get() = WidgetSource.script(script)
}

/**
 * The widgets your scripts have, by title: one for each script that is on and has a `@widget` line.
 * A switched-off script offers none: its card would never fill. Nor does one whose widget you switched
 * off on its sheet ([WidgetScript.widgetOn]).
 *
 * [scripts] are the scripts as the view model has read them ([WidgetScript]). No code is read here,
 * so this is cheap enough for the main thread.
 */
internal fun pickerScriptRows(scripts: Collection<WidgetScript>): List<PickerScriptRow> =
    scripts.filter { it.enabled && it.widgetOn }.mapNotNull { s ->
        val title = s.title ?: s.name
        s.widget?.let { w ->
            PickerScriptRow(
                s.name,
                title,
                w.kind.id.replaceFirstChar { it.uppercase() },
                w.size,
                "$title ${s.name} ${w.kind.id}".lowercase()
            )
        }
    }.sortedBy { it.title.lowercase() }

/**
 * What a row of the picker's Kolahal section says about the widgets of its kind that are on the
 * page already. Null when none is: the row then says nothing.
 * - [placed]: how many are on the page. [most]: how many there may be.
 * - A built-in widget is placed once: "Added".
 * - A script's own widget may be placed again, each with its own options, up to
 *   [WidgetRef.MAX_PER_SCRIPT]: the row counts them, "Added · 1 of 6".
 */
internal fun pickerAdded(placed: Int, most: Int = 1): String? = when {
    placed <= 0 -> null
    most > 1 -> "Added · $placed of $most"
    else -> "Added"
}

/** Whether a row of the picker's Kolahal section can add no more: [placed] is at [most] ([pickerAdded]). */
internal fun pickerFull(placed: Int, most: Int = 1): Boolean = placed >= most

/**
 * A built-in widget, for the picker's Kolahal section. Kolahal fills it from its own data, so it has no script.
 * - [id] is its id in its source: `battery` in `builtin:battery`.
 * - [what] is the row's second line.
 * - [search] is its title and what it shows, in lowercase.
 */
internal class PickerBuiltinRow(
    val id: String,
    val title: String,
    val what: String,
    val size: WidgetSize,
    val search: String
) {
    val source: String get() = WidgetSource.builtin(id)
}

/**
 * The picker's row for the built-in widget [id], which starts at [size]. Its title is the widget's
 * one name ([WidgetSource.builtinTitle]). [words] are more words to find it by, in lowercase.
 */
private fun builtinRow(id: String, size: WidgetSize, words: String): PickerBuiltinRow {
    val title = WidgetSource.builtinTitle(id) ?: id
    return PickerBuiltinRow(id, title, "Built-in", size, "${title.lowercase()} built-in $words")
}

/**
 * The built-in widgets, in the order the picker lists them. They come before your scripts' widgets.
 * Only a widget whose card is drawn is listed ([OwnCards.draws]; Battery and network has a card of
 * its own). So a widget is taken out of this version in one place.
 */
internal val pickerBuiltinRows: List<PickerBuiltinRow> get() = if (Lab.has(Lab.Feature.AGENDA)) rowsWithPlans else plainRows

private val plainRows: List<PickerBuiltinRow> = builtinRows("calendar events")

/** With Lab's reminders and todos in the agenda, a search for them finds the Agenda card too. */
private val rowsWithPlans: List<PickerBuiltinRow> = builtinRows("calendar events, reminders, todos")

private fun builtinRows(agenda: String): List<PickerBuiltinRow> = listOf(
    builtinRow(WidgetSource.BATTERY, WidgetSize.S2X1, "charging wi-fi"),
    builtinRow(WidgetSource.SHORTCUTS, WidgetSize.S4X1, "buttons commands quick"),
    builtinRow(WidgetSource.MEDIA, WidgetSize.S4X1, "media music player song"),
    builtinRow(WidgetSource.TODOS, WidgetSize.S4X2, "todo to-do tasks checklist"),
    builtinRow(WidgetSource.AGENDA, WidgetSize.S4X2, agenda),
    builtinRow(WidgetSource.REMINDERS, WidgetSize.S2X2, "remind alarm"),
    builtinRow(WidgetSource.NOTES, WidgetSize.S2X2, "note"),
).filter { it.id == WidgetSource.BATTERY || OwnCards.draws(it.id) }

/** The header of the picker's first section: Kolahal's own widgets. Some are built in, and your scripts fill the others. */
private val kolahalGroup =
    ProviderGroup("kolahal", "Kolahal", null, null, emptyList(), emptyList(), emptyList(), null)

/**
 * The widget picker.
 * - First come Kolahal's own widgets: the built-in ones, then each saved script with a `@widget`
 *   line. A built-in widget shows a preview: the real card at its starting size, with sample data,
 *   never yours ([BuiltinPreview]). One whose card needs a permission Kolahal doesn't have
 *   ([BuiltinNeeds]) is a plain row, as a script's widget is: that one would have to run to be drawn.
 *   Picking one places it at once ([WidgetHost.placeBuiltin], [WidgetHost.placeScript]) and goes
 *   to the Widgets screen, as an app's widget does once it is bound.
 * - A built-in widget is placed once: then its row is off and dimmed, and says "Added". A script's
 *   widget can be placed up to [WidgetRef.MAX_PER_SCRIPT] times, and is off at the most. Below it, it can be placed
 *   again: a tap on a row that says "Added" places a further widget of the script
 *   ([WidgetHost.placeAnother]), and the Widgets screen then shows that widget's options, so you
 *   can set what differs from the first one. When the script's first widget was removed and a
 *   further one is still there, the tap places the first one again: only that one is filled by
 *   the runs on the script's timer.
 * - Then the installed providers from every profile, grouped by app. Work and private apps get a
 *   badge. Each provider shows its preview and default size. Picking one starts the bind flow in the pages' window
 *   ([com.mtwabpin.kolahal.widgets.WidgetBinder]).
 */
@Composable
fun WidgetPickerScreen(vm: TerminalViewModel, onPick: (ProviderEntry) -> Unit) {
    val context = LocalContext.current
    val widgets = remember { WidgetHost.get(context) }
    // The view model reads each script's title, `@widget` line and `@option` lines from its code, off the
    // main thread, and again only when the code changes. Its answer changes only when one of these
    // does. The script list itself changes at every run, and no row is made again for that.
    val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
    val placed by widgets.widgets.collectAsStateWithLifecycle()
    val own = remember(scripts) { pickerScriptRows(scripts?.values.orEmpty()) }
    val added = remember(placed) { placed.mapNotNull { it.source }.toSet() }
    // How many widgets of each script are on the page, by script name: a script can have several.
    val scriptWidgets = remember(placed) { PlacedIds.of(placed).mapValues { it.value.size } }
    val providersVersion by widgets.providersVersion.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val version by vm.config.version.collectAsStateWithLifecycle()
    val pageOff = remember(version) { !vm.config[Keys.WIDGETS_SHOW] }
    // With more than one page, a new widget goes on the page being arranged, or the one home showed last.
    val pages by widgets.pages.collectAsStateWithLifecycle()
    val addingTo = if (pages.size > 1) {
        WidgetPages.title(pages, WidgetPages.indexOf(pages, widgets.addTo).coerceAtLeast(0))
    } else null
    val iconPx = with(LocalDensity.current) { 40.dp.roundToPx() }
    val groups by produceState<List<ProviderGroup>?>(null, providersVersion, profiles) {
        value = withContext(Dispatchers.IO) { loadGroups(context, widgets, profiles, iconPx) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    // The permissions the built-in widgets' previews need, checked again each time the picker
    // comes back: access granted in Android's settings shows the preview at once.
    var granted by remember { mutableStateOf(BuiltinNeeds.granted(context)) }
    LifecycleResumeEffect(Unit) {
        granted = BuiltinNeeds.granted(context)
        onPauseOrDispose {}
    }
    val snackbar = rememberWidgetMessages(widgets)
    SearchPageBack(query, onEmpty = { query = "" }, onBack = vm::closeScreen)
    // Free the pictures when the picker closes, and also when Android asks (the app is hidden or
    // memory is low). The more memory Kolahal holds, the more likely Android is to close it.
    // Cards decode their pictures again when the user returns.
    DisposableEffect(Unit) {
        val trim = object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) pickerImages.evictAll()
            }

            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit

            @Deprecated("Called on old Android versions only", ReplaceWith("onTrimMemory"))
            override fun onLowMemory() = pickerImages.evictAll()
        }
        context.registerComponentCallbacks(trim)
        onDispose {
            context.unregisterComponentCallbacks(trim)
            pickerImages.evictAll()
        }
    }

    GuiTheme {
        // The search finds each word typed, in any order ([SearchWords]), as the other pages do. A
        // widget is found by its own name and its app's together: "clock google" finds Google's clock.
        val shown = remember(groups, query) {
            val words = SearchWords.of(query)
            groups?.let { all ->
                if (words.isEmpty()) all else all.mapNotNull { g ->
                    if (SearchWords.allIn(words, listOf(g.label))) g
                    else g.providers.indices.filter {
                        SearchWords.allIn(
                            words,
                            listOf(g.label, g.names[it])
                        )
                    }
                        .takeIf { it.isNotEmpty() }?.let { found ->
                            ProviderGroup(
                                g.key,
                                g.label,
                                g.icon,
                                g.work,
                                found.map(g.providers::get),
                                found.map(g.names::get),
                                found.map(g.texts::get),
                                g.install,
                            )
                        }
                }
            }
        }
        val (builtinsShown, ownShown) = remember(own, query) {
            val words = SearchWords.of(query)
            // A search for "Kolahal" itself keeps the whole section, as an app's name keeps all its widgets.
            if (SearchWords.allIn(words, listOf(kolahalGroup.label))) pickerBuiltinRows to own
            else {
                val finds = { search: String ->
                    SearchWords.allIn(
                        words,
                        listOf(kolahalGroup.label, search)
                    )
                }
                pickerBuiltinRows.filter { finds(it.search) } to own.filter { finds(it.search) }
            }
        }
        val anyOwn = builtinsShown.isNotEmpty() || ownShown.isNotEmpty()
        // One of Kolahal's own widgets is placed at once. [placedNow] is false when nothing was placed: a card that can
        // add no more can't be tapped, so then the page changed between a frame and the tap, and nothing is said.
        val picked: (Boolean, String) -> Unit = { placedNow, name ->
            if (placedNow) {
                widgets.message("Added $name")
                // As after an app's widget is bound: the picker closes and Arrange widgets shows it, on home.
                vm.widgetPlaced()
            }
        }
        GuiListPage(
            title = { Text("Add widget") },
            subtitle = {
                Text(
                    when {
                        pageOff -> "Added to the widgets page, which is off"
                        addingTo != null -> "Added to $addingTo"
                        else -> "Added to the widgets page"
                    }
                )
            },
            onBack = { vm.closeScreen() },
            snackbar = snackbar,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "search") {
                SearchField(
                    query,
                    { query = it },
                    "Search widgets",
                    Modifier.fillMaxWidth(),
                    clear = "Clear the search"
                )
            }
            if (anyOwn) {
                item(key = "g:kolahal") { AppHeader(kolahalGroup) }
                items(builtinsShown, key = { "s:${it.source}" }) { b ->
                    KolahalWidgetCard(
                        b.title,
                        b.what,
                        b.size,
                        added = pickerAdded(if (b.source in added) 1 else 0),
                        full = pickerFull(if (b.source in added) 1 else 0),
                        preview = if (BuiltinNeeds.previewed(b.id, granted)) {
                            { BuiltinPreview(b.id, b.size) }
                        } else null,
                    ) {
                        picked(widgets.placeBuiltin(b.id, b.size), b.title)
                    }
                }
                items(ownShown, key = { "s:${it.source}" }) { w ->
                    // A script's widget can be placed several times.
                    KolahalWidgetCard(
                        w.title,
                        w.what,
                        w.size,
                        added = pickerAdded(scriptWidgets[w.script] ?: 0, WidgetRef.MAX_PER_SCRIPT),
                        full = pickerFull(scriptWidgets[w.script] ?: 0, WidgetRef.MAX_PER_SCRIPT),
                    ) {
                        // The script as it is now. One that was deleted a moment ago places nothing.
                        val script = vm.scriptList.value.firstOrNull { it.name == w.script }
                            ?: return@KolahalWidgetCard
                        val onPage = widgets.placedOf(w.script)
                        val full =
                            "${w.title} has ${WidgetRef.MAX_PER_SCRIPT} widgets already, the most a plugin may have"
                        when {
                            // Its first widget, when that one is not on the page. A run on the script's
                            // timer fills only the first, so it comes before any further widget.
                            onPage.none { it.first } -> picked(
                                widgets.placeScript(script, w.size),
                                w.title
                            )
                            // It has its first widget: this is a further one, with options of its own.
                            else -> when (val ref = widgets.placeAnother(script, w.size)) {
                                null -> widgets.message(full)
                                else -> {
                                    picked(true, ref.titled(w.title))
                                    // The Widgets screen shows its options, to set what differs from the
                                    // script's own. A script that declares none has nothing to set.
                                    if (scripts?.get(w.script)?.hasOptions == true) vm.askWidgetOptions(
                                        ref
                                    )
                                }
                            }
                        }
                    }
                }
            }
            when {
                shown == null -> Unit
                // With a search that found one of Kolahal's own, the apps have nothing to add.
                shown.isEmpty() -> if (query.isBlank() || !anyOwn) item(key = "empty") {
                    if (query.isNotBlank()) NoMatchNote("No widget matches “$query”")
                    else EmptyNote(
                        if (!widgets.supported) "This phone doesn't support other apps' widgets."
                        else "No apps offer widgets.",
                    )
                }

                else -> shown.forEach { g ->
                    item(key = "g:${g.key}") { AppHeader(g) }
                    itemsIndexed(
                        g.providers,
                        key = { _, p -> "p:${g.key}:${p.flat}" }) { i, p ->
                        ProviderCard(
                            p,
                            g.texts[i],
                            g.install,
                            widgets
                        ) { onPick(p) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(g: ProviderGroup) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // The icon and the words stand where a row's do, and the cards' words under them.
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    ) {
        if (g.icon != null) Image(
            g.icon,
            null,
            Modifier.size(24.dp)
        ) else Icon(painterResource(R.drawable.ic_widgets), null, Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            g.label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics { heading() }
        )
        if (g.work != null) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ) {
                Text(
                    g.work.label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * One of Kolahal's own widgets: its [title], [what] it is (its kind, or "Built-in"),
 * and the [size] it starts with. [added] is what it says when one is on the page already
 * ([pickerAdded]): "Added", or for a script's own widget how many of how many. Null says
 * nothing. A check mark comes before it ([AddedMark]).
 * - While a tap adds another, a screen reader says so.
 * - When it is [full], it can add no more: the card is off (no ripple, a tap does nothing, a
 *   screen reader says it is unavailable and reads "Added"), and its preview and title are drawn
 *   at 38%, as Material draws a disabled list item. Its "Added" stays legible, to say why.
 * - With a [preview], the card shows it above that line, as an app's widget shows its preview
 *   image: a built-in widget drawn with sample data ([BuiltinPreview]).
 * - Without one it is a plain row: a script's widget, which would have to run to be drawn, and a
 *   built-in widget whose card needs a permission Kolahal doesn't have ([BuiltinNeeds]).
 */
@Composable
private fun KolahalWidgetCard(
    title: String,
    what: String,
    size: WidgetSize,
    added: String?,
    full: Boolean,
    preview: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    Card(
        onClick = onClick,
        enabled = !full,
        shape = MaterialTheme.shapes.large,
        // Off, the card keeps its own container: only what is on it is dimmed.
        colors = CardDefaults.cardColors(
            containerColor = container,
            contentColor = contentColorFor(container),
            disabledContainerColor = container,
            disabledContentColor = contentColorFor(container),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (added != null && !full) Modifier.semantics { onClick(label = ADD_ANOTHER, action = null) } else Modifier),
    ) {
        if (preview != null) {
            Column(Modifier.padding(CARD_ROOM)) {
                Box(Modifier.alpha(if (full) DIMMED else 1f)) { preview() }
                Spacer(Modifier.height(10.dp))
                KolahalWidgetLine(title, what, size, added, full)
            }
        } else {
            Box(Modifier.padding(CARD_ROOM)) {
                KolahalWidgetLine(title, what, size, added, full)
            }
        }
    }
}

/** The room in a card of the list: its words start and end where a row's do. */
private val CARD_ROOM = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/** What a row that can add no more is drawn at: Material's emphasis for disabled content. */
private const val DIMMED = 0.38f

/** What a screen reader says a tap does on the row of a script whose widget is on the page already. */
internal const val ADD_ANOTHER = "Add another"

/**
 * The line of [KolahalWidgetCard]: the title and what it is, then [added] and the size. [full] dims all but [added].
 * With large text [added] is under the title, which needs the room beside it.
 */
@Composable
private fun KolahalWidgetLine(title: String, what: String, size: WidgetSize, added: String?, full: Boolean) {
    val dim = Modifier.alpha(if (full) DIMMED else 1f)
    val large = largeText()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Column(dim) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    what,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (added != null && large) AddedMark(added, full, Modifier.padding(top = 4.dp))
        }
        if (added != null && !large) AddedMark(added, full, Modifier.padding(start = 8.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "${size.cells}×${size.rows}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.outline,
            modifier = dim,
        )
    }
}

/** A check mark with [words] right after it, on one line. In the accent while the row can add another, else ([full]) in the quieter text color. */
@Composable
private fun AddedMark(words: String, full: Boolean, modifier: Modifier) {
    val on = rememberWordsOn(MaterialTheme.colorScheme.surfaceContainerHigh)
    val color = if (full) on.grey else on.accent
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(words, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/**
 * The memory key of the pictures of the widget [provider] (flattened) in the profile [serial], at
 * [maxPx]. It stays the same while the widget is the same: the same preview image, layout and icon
 * from the same install ([install]). After an update, the key is new, so the pictures are read again.
 */
internal fun pickerPicturesKey(
    provider: String,
    serial: Long,
    previewImage: Int,
    previewLayout: Int,
    icon: Int,
    install: String?,
    maxPx: Int
): String = "$provider#$serial:$previewImage:$previewLayout:$icon:$install:$maxPx"

@Composable
private fun ProviderCard(
    p: ProviderEntry,
    text: CardText,
    install: String?,
    widgets: WidgetHost,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val info = p.info
    val label = text.label
    val description = text.description
    val maxPx = with(LocalDensity.current) { 280.dp.roundToPx() }
    // The pictures are read again only when the widget changed ([pickerPicturesKey]).
    val loaded = pickerPicturesKey(
        p.flat,
        p.serial,
        info.previewImage,
        if (Build.VERSION.SDK_INT >= 31) info.previewLayout else 0,
        info.icon,
        install,
        maxPx
    )
    // A widget with a preview image shows it. Null while it loads; a failure when there is none, or it can't be read.
    val hasImage = info.previewImage != 0
    val preview by produceState(
        pickerImages.get("$loaded:preview")?.let { Result.success(it) } ?: NO_PREVIEW.takeIf { !hasImage },
        loaded
    ) {
        val image = pickerImages.get("$loaded:preview") ?: if (!hasImage) null else withContext(Dispatchers.IO) {
            runCatching { info.loadPreviewImage(context, 0) }.getOrNull()?.toImage(maxPx)
        }?.also { pickerImages.put("$loaded:preview", it) }
        value = image?.let { Result.success(it) } ?: NO_PREVIEW
    }
    val icon by produceState<ImageBitmap?>(pickerImages.get("$loaded:icon"), loaded) {
        value = pickerImages.get("$loaded:icon") ?: withContext(Dispatchers.IO) {
            runCatching { info.loadIcon(context, 0) }.getOrNull()?.toImage(maxPx / 3)
        }?.also { pickerImages.put("$loaded:icon", it) }
    }
    // The layout preview (Android 12) is only for a widget without a preview image, or whose image
    // can't be read. It is decided before anything loads, so no layout is inflated to be dropped.
    val canLayoutPreview =
        Build.VERSION.SDK_INT >= 31 && info.previewLayout != 0 && p.user == Process.myUserHandle() &&
                preview?.isFailure == true
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(CARD_ROOM)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                val img = preview?.getOrNull()
                when {
                    img != null -> Image(
                        img,
                        null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )

                    canLayoutPreview -> LayoutPreview(info)
                    icon != null -> Image(icon!!, null, Modifier.size(56.dp))
                    else -> Icon(painterResource(R.drawable.ic_widgets), null, Modifier.size(40.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    widgets.sizeLabel(info),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            if (!description.isNullOrBlank()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A widget's preview image that is not there: it has none, or it can't be read. */
private val NO_PREVIEW = Result.failure<ImageBitmap>(IllegalStateException("no preview image"))

/** The Android 12+ `previewLayout`, inflated as a view that ignores touches. Touches go to the card. */
@RequiresApi(31)
@Composable
private fun LayoutPreview(info: AppWidgetProviderInfo) {
    AndroidView(
        factory = { ctx ->
            object : FrameLayout(ctx) {
                override fun onInterceptTouchEvent(ev: MotionEvent) = true
                override fun dispatchTouchEvent(ev: MotionEvent) = false
            }.apply {
                runCatching {
                    val view = AppWidgetHostView(ctx)
                    view.setAppWidget(0, info)
                    view.updateAppWidget(RemoteViews(info.provider.packageName, info.previewLayout))
                    addView(
                        view,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}
