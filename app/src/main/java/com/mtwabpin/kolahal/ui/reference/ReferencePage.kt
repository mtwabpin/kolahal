// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.script.ApiDoc
import com.mtwabpin.kolahal.script.ApiDocs
import com.mtwabpin.kolahal.script.ApiExamples
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.clearOfSides
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.editor.EditorLogic
import com.mtwabpin.kolahal.ui.home.markMatches
import com.mtwabpin.kolahal.ui.saysChoice
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.widgets.WidgetIconText
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import com.mtwabpin.kolahal.widgets.WidgetIcons

private typealias RefTab = ReferenceSearch.Tab

/** What the reference page has open over its tabs or its search's results: an example's own view. */
private sealed interface Opened {
    /** A widget example ([ex], a guide's example), with its [variant] chosen (0: the guide's). */
    data class Widget(val ex: ReferenceExamples.Widget, val variant: Int) : Opened
    data class Log(val ex: ReferenceExamples.Log) : Opened
}

/**
 * Where the reference page was: its search, tab, Functions group and each list's scroll position.
 * The editor holds one for each script ([com.mtwabpin.kolahal.ui.editor.ScriptEditor]), so after an insert, which closes the page,
 * it reopens where it was. An example's view is not kept: an insert from it ends with the list.
 */
@androidx.compose.runtime.Stable
internal class ReferenceState {
    var query by mutableStateOf("")
        private set
    var tab by mutableStateOf(ReferenceSearch.Tab.FUNCTIONS)

    /** The Functions group the chips show; null for All. */
    var namespace by mutableStateOf<String?>(null)

    /** Each tab's list, kept while an example's view is open over it and while the page is closed. */
    val lists: Map<ReferenceSearch.Tab, LazyListState> =
        ReferenceSearch.Tab.entries.associateWith { LazyListState() }

    /** The search's results. A new search starts them at the top. */
    var resultsList by mutableStateOf(LazyListState())
        private set

    /** Sets the search to [text]; results for a changed search start at the top. */
    fun search(text: String) {
        if (text != query) resultsList = LazyListState()
        query = text
    }
}

/**
 * The script editor's reference, a page over the editor: the API for the script's language, its `@`
 * lines, the widget and log examples, and the widget icons, in tabs ([ReferenceSearch.Tab]), with one
 * search for all of them.
 * - Functions: the API in groups, a namespace's own line over its entries. Chips show one group.
 *   A tap on an entry gives it to [onPick].
 * - Directives: the `@` lines; a tap gives the whole comment line to [onDirective]. The language's
 *   keywords follow them.
 * - Widgets and Log lines: a row for each example. A tap opens its view ([WidgetExampleView],
 *   [LogExampleView]); its Insert gives the code to [onExample].
 * - Forms: a form's fields, an action's, a card's button and menus, the field kinds and the run
 *   ([ReferenceForms]), in groups, then an example. A tap gives a line's code, or the example's, to
 *   [onExample].
 * - Icons: a grid by group, then every Material Symbols name A to Z ([MaterialSymbols]); a tap
 *   gives the name to [onIcon], a long press on a Material Symbol its filled form (`name.fill`).
 * - The search looks in every tab at once ([ReferenceSearch.find]) and lists what it finds by tab.
 *   A tap does what it does in the tab. Back from an example opened there returns to the results.
 * - The log examples show their lines as the GUI style's log draws them, or the TTY style's: home's
 *   style when the page opens. A log example's view changes it for every example, until the page
 *   closes; the setting stays as it is.
 * Back closes an example's view, then clears the search, then closes the page ([onBack]).
 *
 * The search, tab, group and scroll positions are in [ref], which outlives the page, so it reopens
 * where it was.
 *
 * [copying]: the page is over home (`api`), with no script to put things in. The callbacks copy
 * instead, the lines that say what a tap does say so, and an example's view offers Copy alone.
 */
@Composable
internal fun ReferencePage(
    lang: ScriptLang,
    onBack: () -> Unit,
    onPick: (ApiDoc) -> Unit,
    onDirective: (String) -> Unit,
    onIcon: (String) -> Unit,
    onExample: (String) -> Unit,
    ref: ReferenceState = remember { ReferenceState() },
    copying: Boolean = false,
) = GuiTheme { CompositionLocalProvider(LocalTapVerb provides if (copying) "Copy" else "Insert") {
    val query = ref.query
    val tab = ref.tab
    val namespace = ref.namespace
    var opened by remember { mutableStateOf<Opened?>(null) }
    val context = LocalContext.current
    // The log examples' style: home's, until a log example's view picks the other.
    var tty by rememberSaveable { mutableStateOf(HomeStyles.ttyNow(Config.get(context))) }
    val lists = ref.lists
    val resultsList = ref.resultsList
    // Read once and kept (MaterialSymbols): LauncherApp has read the names already.
    val symbols = remember { MaterialSymbols.all() }
    BackHandler {
        when {
            opened != null -> opened = null
            query.isNotEmpty() -> ref.search("")
            else -> onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .testTag("reference")
    ) {
        when (val o = opened) {
            is Opened.Widget -> WidgetExampleView(
                o.ex,
                o.variant,
                lang,
                onBack = { opened = null },
                onInsert = onExample.takeUnless { copying }
            )

            is Opened.Log -> LogExampleView(
                o.ex,
                lang,
                tty,
                onTty = { tty = it },
                onBack = { opened = null },
                onInsert = onExample.takeUnless { copying }
            )

            null -> Scaffold(
                topBar = {
                    ReferenceBar(
                        "Reference",
                        if (lang == ScriptLang.LUA) "Lua" else "JavaScript",
                        onBack
                    )
                },
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.imePadding(),
            ) { padding ->
                val bottom = padding.calculateBottomPadding() + 16.dp
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(top = padding.calculateTopPadding())
                        .clearOfSides()
                ) {
                    SearchField(
                        query, { ref.search(it) }, "Search functions, widgets, icons",
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("reference-search"),
                        clear = "Clear the search",
                    )
                    val words = SearchWords.of(query)
                    val openWidget = { w: ReferenceExamples.Widget ->
                        val guide = ReferenceExamples.widgets.firstOrNull { it.name == w.of } ?: w
                        opened = Opened.Widget(
                            guide,
                            ReferenceExamples.variantsOf(guide.name).indexOf(w) + 1
                        )
                    }
                    if (words.isEmpty()) {
                        PrimaryScrollableTabRow(
                            selectedTabIndex = tab.ordinal,
                            edgePadding = 8.dp,
                            minTabWidth = 72.dp,
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            RefTab.entries.forEach { t ->
                                Tab(
                                    selected = t == tab,
                                    onClick = { ref.tab = t },
                                    text = { Text(t.label, maxLines = 1) },
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("tab ${t.label}"),
                                )
                            }
                        }
                        val state = lists.getValue(tab)
                        when (tab) {
                            RefTab.FUNCTIONS -> FunctionsTab(
                                lang,
                                namespace,
                                { ref.namespace = it },
                                state,
                                bottom,
                                copying,
                                onPick,
                                onExample
                            )

                            RefTab.DIRECTIVES -> RefList(state, bottom) {
                                item { TabHint("Comment lines at the top of a plugin. " + if (copying) "A tap copies one." else "A tap puts one above the cursor's line.") }
                                items(ApiDocs.directives) {
                                    DirectiveRow(
                                        it,
                                        lang,
                                        words,
                                        onDirective
                                    )
                                }
                                item { Keywords(lang) }
                            }

                            RefTab.WIDGETS -> RefList(state, bottom) {
                                items(ReferenceExamples.widgets, key = { it.name }) { ex ->
                                    WidgetExampleRow(
                                        ex,
                                        AnnotatedString(ex.heading),
                                        AnnotatedString(ex.line)
                                    ) { opened = Opened.Widget(ex, 0) }
                                }
                            }

                            RefTab.FORMS -> RefList(state, bottom) {
                                item { TabHint("Values an action asks for in a sheet before the plugin runs. " + if (copying) "A tap copies a line." else "A tap puts a line in.") }
                                ReferenceForms.groups.forEach { (group, line) ->
                                    // No keys, as in the Functions tab: two groups have a "button" and a "label".
                                    item { FormGroupHead(group, line) }
                                    items(ReferenceForms.entries.filter { it.group == group }) {
                                        FormEntryRow(it, lang, words, onExample)
                                    }
                                }
                                item { FormExample(lang, onExample) }
                            }

                            RefTab.LOGS -> RefList(state, bottom) {
                                items(ReferenceExamples.logs, key = { it.name }) { ex ->
                                    LogExampleRow(ex, AnnotatedString(ex.heading), null, tty) {
                                        opened = Opened.Log(ex)
                                    }
                                }
                            }

                            RefTab.ICONS -> RefList(state, bottom) {
                                item { TabHint("For a widget's icon, such as icon = \"sun\". A tap " + (if (copying) "copies" else "puts") + " the name in quotes.") }
                                WidgetIcons.GROUPS.forEach { (group, names) ->
                                    iconGroup(
                                        group,
                                        names,
                                        words,
                                        onIcon
                                    )
                                }
                                if (symbols.isNotEmpty()) {
                                    item(key = "icons symbols") { SymbolsHead() }
                                    iconGroup(null, symbols, words, onIcon)
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        val found = remember(query, lang) { ReferenceSearch.find(query, lang) }
                        Results(
                            found,
                            query,
                            words,
                            lang,
                            resultsList,
                            bottom,
                            onPick,
                            onDirective,
                            onIcon,
                            onExample,
                            openWidget,
                            tty
                        ) { opened = Opened.Log(it) }
                    }
                }
            }
        }
    }
} }

/** One tab's list. Its test tag is the same in every tab: one shows at a time. */
@Composable
private fun RefList(state: LazyListState, bottom: Dp, content: LazyListScope.() -> Unit) {
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(bottom = bottom),
        modifier = Modifier
            .fillMaxSize()
            .testTag("reference-list"),
        content = content,
    )
}

/** A short line at the top of a tab: what it holds and what a tap does. */
@Composable
private fun TabHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** [text] with each place one of [words] is found marked. */
private fun marked(text: String, words: List<String>): AnnotatedString =
    markMatches(AnnotatedString(text), words)

/**
 * The Functions tab: a chip for each group ([ReferenceSearch.groups]) over the list. "All" shows
 * every group; a group's chip shows only that one ([namespace]), from its top.
 */
@Composable
private fun FunctionsTab(
    lang: ScriptLang,
    namespace: String?,
    onNamespace: (String?) -> Unit,
    state: LazyListState,
    bottom: Dp,
    copying: Boolean,
    onPick: (ApiDoc) -> Unit,
    onExample: (String) -> Unit,
) {
    val groups = remember(lang) { ReferenceSearch.groups(lang) }
    val shown = if (namespace == null) groups else groups.filter { it.name == namespace }
    Column {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            modifier = Modifier.testTag("namespaces"),
        ) {
            item {
                FilterChip(
                    selected = namespace == null,
                    onClick = { onNamespace(null); state.requestScrollToItem(0) },
                    label = { Text("All") },
                    shapes = FilterChipDefaults.shapes(),
                    colors = FilterChipDefaults.filterChipColors(),
                    modifier = Modifier.saysChoice().testTag("namespace All"),
                )
            }
            items(groups, key = { it.name }) { g ->
                FilterChip(
                    selected = namespace == g.name,
                    onClick = { onNamespace(g.name); state.requestScrollToItem(0) },
                    label = {
                        Text(
                            g.name,
                            fontFamily = if (g.head != null) Term.code.fontFamily else null
                        )
                    },
                    shapes = FilterChipDefaults.shapes(),
                    colors = FilterChipDefaults.filterChipColors(),
                    modifier = Modifier.saysChoice().testTag("namespace ${g.name}"),
                )
            }
        }
        RefList(state, bottom) {
            if (namespace == null) item {
                TabHint(if (copying) "Tap a function to copy its name. Tap an example to copy it." else "Tap a function to insert its name. Tap an example to insert it.")
            }
            shown.forEach { g ->
                // No keys: a key would keep the list at the same group when the chips change it.
                item { GroupHead(g, onPick) }
                items(g.entries) { EntryRow(it, lang, emptyList(), onPick, onExample) }
            }
        }
    }
}

/** A group's header: the namespace's name and its own line. A tap puts the namespace's name in, as its entry did. */
@Composable
private fun GroupHead(g: ReferenceSearch.Group, onPick: (ApiDoc) -> Unit) {
    val head = g.head
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (head != null) Modifier.clickable(onClickLabel = LocalTapVerb.current, role = Role.Button) { onPick(head) } else Modifier)
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Text(
            g.name,
            style = if (head != null) codeStyle().copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            head?.doc ?: "Functions and values outside a namespace",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * An API entry: its signature, its line and its fields, with [words] marked, and its example in [lang]
 * ([ApiExamples]). A `fmt` function has its sample's code there, and under it the line that makes,
 * as the log draws it. A tap on the example gives its code to [onExample]; a tap anywhere else, the
 * drawn line too, gives the entry to [onPick].
 */
@Composable
private fun EntryRow(
    d: ApiDoc,
    lang: ScriptLang,
    words: List<String>,
    onPick: (ApiDoc) -> Unit,
    onExample: (String) -> Unit,
) {
    val sample = ReferenceExamples.fmtSample(d.name)
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = LocalTapVerb.current, role = Role.Button) { onPick(d) }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(marked(d.signature, words), style = codeStyle())
        Text(
            marked(d.doc, words),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FieldList(d.fields, Modifier.padding(top = 6.dp), words)
        (sample?.code(lang) ?: ApiExamples.of(d.name, lang))?.let { code ->
            ExampleCode(code, Modifier.testTag("api-example ${d.name}"), onExample)
        }
        sample?.let {
            LinesPreview(
                it,
                Modifier
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .testTag("fmt-sample ${d.name}"),
                source = false
            )
        }
    }
    RowDivider()
}

/** An entry's example on a surface of its own, its long lines wrapped. A tap gives [code] to [onExample]. */
@Composable
private fun ExampleCode(code: String, modifier: Modifier, onExample: (String) -> Unit) {
    Box(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = "${LocalTapVerb.current} the example", role = Role.Button) { onExample(code) }
            .then(modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(code, style = codeStyle().copy(fontSize = 12.sp, lineHeight = 18.sp))
    }
}

/**
 * A directive: its comment line, what it does and the words it takes, with [words] marked, and the line as a plugin
 * has it when that says more. A tap gives the line to [onDirective].
 */
@Composable
private fun DirectiveRow(
    d: ApiDocs.Directive,
    lang: ScriptLang,
    words: List<String>,
    onDirective: (String) -> Unit
) {
    val comment = if (lang == ScriptLang.LUA) "--" else "//"
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = LocalTapVerb.current, role = Role.Button) { onDirective("$comment @${d.name}" + if (d.args.isEmpty()) "\n" else " ") }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(marked("$comment @${d.name} ${d.args}".trimEnd(), words), style = codeStyle())
        Text(
            marked(d.doc, words),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FieldList(d.fields, Modifier.padding(top = 6.dp), words)
        // A line without arguments is its own example.
        if (d.args.isNotEmpty()) Text(
            "$comment ${d.example}",
            style = codeStyle().copy(fontSize = 12.sp, lineHeight = 18.sp),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    RowDivider()
}

/** A group's header in the Forms tab: its name and its line. */
@Composable
private fun FormGroupHead(name: String, line: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(
            line,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A line of the Forms tab ([ReferenceForms.Entry]): how it is written in [lang] and what it is, with
 * [words] marked, as a directive's row. A tap gives its code to [onCode].
 */
@Composable
private fun FormEntryRow(
    e: ReferenceForms.Entry,
    lang: ScriptLang,
    words: List<String>,
    onCode: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = LocalTapVerb.current, role = Role.Button) { onCode(e.code(lang)) }
            .padding(horizontal = 16.dp, vertical = 9.dp)
            .testTag("form ${e.group} ${e.name}"),
    ) {
        Text(marked(e.code(lang), words), style = codeStyle())
        Text(
            marked(e.doc, words),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    RowDivider()
}

/** The Forms tab's example in [lang], at its end. A tap gives the whole of it to [onCode]. */
@Composable
private fun FormExample(lang: ScriptLang, onCode: (String) -> Unit) {
    val code = ReferenceForms.example(lang)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = LocalTapVerb.current, role = Role.Button) { onCode(code) }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
            .testTag("form example"),
    ) {
        Text(
            "Example",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        Text(code, style = codeStyle(), modifier = Modifier.padding(top = 6.dp))
    }
}

/** The language's keywords, at the end of the Directives tab. */
@Composable
private fun Keywords(lang: ScriptLang) {
    Text(
        buildAnnotatedString {
            append("Keywords: ")
            withStyle(SpanStyle(fontFamily = Term.code.fontFamily)) {
                append(
                    ApiDocs.keywords(lang).joinToString(" ")
                )
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

/** The icons per row of the grid. */
private const val ICON_COLUMNS = 5

/**
 * An icon group's name, then its icons, [ICON_COLUMNS] to a row, each with its name under it. A tap
 * gives the name to [onIcon]; on a Material Symbols icon ([MaterialSymbols]) a long press gives its
 * filled form, `name.fill`. A long name breaks after an underscore, on two lines at most.
 */
private fun LazyListScope.iconGroup(
    group: String?,
    names: List<String>,
    words: List<String>,
    onIcon: (String) -> Unit
) {
    if (group != null) {
        item(key = "icons $group") {
            Text(
                group,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
                    .semantics { heading() },
            )
        }
    }
    items(names.chunked(ICON_COLUMNS)) { row ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            row.forEach { name ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .then(iconTaps(name, onIcon))
                        .padding(vertical = 4.dp)
                        .testTag("icon $name"),
                ) {
                    WidgetIconText(name, codeStyle(), size = 22.dp)
                    Text(
                        markMatches(AnnotatedString(breakable(name)), words.map(::breakable)),
                        style = codeStyle().copy(fontSize = 11.sp, lineHeight = 13.sp),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            repeat(ICON_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** [name] with a place to break after each underscore: Google's names are long. */
private fun breakable(name: String): String = name.replace("_", "_​")

/** A tap on an icon gives [name] to [onIcon]; a long press on a Material Symbols icon gives its filled form. */
@Composable
private fun iconTaps(name: String, onIcon: (String) -> Unit): Modifier {
    val verb = LocalTapVerb.current
    return if (MaterialSymbols.isName(name) && !name.endsWith(MaterialSymbols.FILL)) Modifier.combinedClickable(
        role = Role.Button,
        onClickLabel = verb,
        onLongClickLabel = "$verb filled",
        onLongClick = { onIcon(name + MaterialSymbols.FILL) },
    ) { onIcon(name) }
    else Modifier.clickable(onClickLabel = verb, role = Role.Button) { onIcon(name) }
}

/** What a tap on an entry does, for TalkBack: Insert in the editor, Copy over home. */
private val LocalTapVerb = staticCompositionLocalOf { "Insert" }

/** The name of a group of search results: the tab's, and how many were found there. */
@Composable
private fun ResultsHead(tab: RefTab, count: Int) {
    Text(
        "${tab.label.uppercase()} · $count",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.06.em,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

/**
 * What the search for [query] found ([found]), by tab, each group under its name and count, with [words] marked.
 * A tap does what it does in the tab: it puts an entry, a directive or an icon in, or opens an
 * example ([onWidget], [onLog]). [onForm] also gets the code of an entry's example. [tty]: the log examples' lines are on the grid.
 */
@Composable
private fun Results(
    found: ReferenceSearch.Results,
    query: String,
    words: List<String>,
    lang: ScriptLang,
    state: LazyListState,
    bottom: Dp,
    onPick: (ApiDoc) -> Unit,
    onDirective: (String) -> Unit,
    onIcon: (String) -> Unit,
    onForm: (String) -> Unit,
    onWidget: (ReferenceExamples.Widget) -> Unit,
    tty: Boolean,
    onLog: (ReferenceExamples.Log) -> Unit,
) {
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(bottom = bottom),
        modifier = Modifier
            .fillMaxSize()
            .testTag("reference-results"),
    ) {
        if (found.count == 0) item { NoMatchNote(noMatchText("entry", query)) }
        if (found.functions.isNotEmpty()) {
            item { ResultsHead(RefTab.FUNCTIONS, found.functions.size) }
            items(found.functions) { EntryRow(it, lang, words, onPick, onForm) }
        }
        if (found.directives.isNotEmpty()) {
            item { ResultsHead(RefTab.DIRECTIVES, found.directives.size) }
            items(found.directives) { DirectiveRow(it, lang, words, onDirective) }
        }
        if (found.widgets.isNotEmpty()) {
            item { ResultsHead(RefTab.WIDGETS, found.widgets.size) }
            items(found.widgets, key = { "widget ${it.name}" }) { w ->
                val name = w.heading + (w.variant?.let { " · $it" } ?: "")
                val line = ReferenceSearch.lineWith(w.code(lang), words)
                    ?: ReferenceSearch.fieldWith(w, words) ?: w.line
                WidgetExampleRow(w, marked(name, words), marked(line, words)) { onWidget(w) }
            }
        }
        if (found.forms.isNotEmpty()) {
            item { ResultsHead(RefTab.FORMS, found.forms.size) }
            items(found.forms) { FormEntryRow(it, lang, words, onForm) }
        }
        if (found.logs.isNotEmpty()) {
            item { ResultsHead(RefTab.LOGS, found.logs.size) }
            items(found.logs, key = { "log ${it.name}" }) { ex ->
                val line = ReferenceSearch.lineWith(ex.code(lang), words)
                LogExampleRow(
                    ex,
                    marked(ex.heading, words),
                    line?.let { marked(it, words) },
                    tty
                ) { onLog(ex) }
            }
        }
        if (found.icons.isNotEmpty()) {
            item { ResultsHead(RefTab.ICONS, found.icons.size) }
            iconGroup(null, found.icons, words, onIcon)
        }
    }
}

/** The head of the Material Symbols in the Icons tab: their name, and how to get the filled form. */
@Composable
private fun SymbolsHead() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        Text(
            "Material Symbols",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Google's Material Symbols Rounded. Long-press one for the filled form, such as \"rocket_launch.fill\".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The reference over home, for `api` ([com.mtwabpin.kolahal.commands.ApiCommand]): the editor's
 * page in [lang], with no script to put things in. A tap copies what the editor would insert
 * ([onCopy] gets it, to put on the clipboard), and an example's view has Copy alone. [ref] keeps
 * where the page was, as the editor's does.
 */
@Composable
internal fun ReferenceOverHome(
    lang: ScriptLang,
    ref: ReferenceState,
    onClose: () -> Unit,
    onCopy: (String) -> Unit,
) = ReferencePage(
    lang,
    onBack = onClose,
    onPick = { doc -> onCopy(doc.name + if (doc.kind == ApiDoc.Kind.FUNCTION) "(" else "") },
    onDirective = { onCopy(it.trimEnd('\n')) },
    // As the editor puts it in an empty script: in quotes.
    onIcon = { onCopy(EditorLogic.iconInsert("", 0, it)) },
    onExample = onCopy,
    ref = ref,
    copying = true,
)
