// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.a2ui.model.protocol.A2uiClientErrorMessage
import android.widget.Toast
import androidx.a2ui.model.protocol.A2uiClientEventMessage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.a2ui.A2uiSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.assistant.Asker
import com.mtwabpin.kolahal.assistant.AssistantKeys
import com.mtwabpin.kolahal.assistant.ConversationStore
import com.mtwabpin.kolahal.assistant.KeyRule
import com.mtwabpin.kolahal.assistant.KvShelf
import com.mtwabpin.kolahal.assistant.Problem
import com.mtwabpin.kolahal.assistant.Service
import com.mtwabpin.kolahal.assistant.Services
import com.mtwabpin.kolahal.assistant.Summary
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.ui.ComposerAdd
import com.mtwabpin.kolahal.ui.GuiDialog
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.ComposerBar
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.LeftToRight
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.PAGE_MARGIN
import com.mtwabpin.kolahal.ui.RowEndIconButton
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.composerTextPadding
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.growIn
import com.mtwabpin.kolahal.ui.inComposer
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.settings.ChipChoices
import com.mtwabpin.kolahal.ui.settings.VERSION_TEXT
import com.mtwabpin.kolahal.ui.settings.emailDeveloper
import com.mtwabpin.kolahal.ui.settings.openLink
import com.mtwabpin.kolahal.ui.shrinkAway
import com.mtwabpin.kolahal.ui.theme.OnGround
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.wordsAtStart
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.cutoutSafePadding
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What the page says about what is sent, the first time and on its settings page. */
internal fun sentLine(service: Service) =
    "Your questions and the conversation go to ${service.name} with your own API key. Nothing else from the phone is sent."

/** The service and model of an answer, as its caption says them: "Claude · Sonnet". */
internal fun choiceLabel(service: Service, model: String) = "${service.name} · ${service.modelName(model)}"

/**
 * The Assistant's page (`assistant.page`, full build only): a thread of questions and answers with the
 * service and model of `assistant.service` and `assistant.model`, drawn as A2UI (`assistant.rich`) or
 * written as text. A button in the title row names the service and model and opens their picker (TitleRow).
 * [asker] sends the questions: tests give a fake one. [onSettings] opens Settings → Assistant. Report under an
 * answer keeps the report in the app ([AssistantSession.reported]); only when the user asks for it too, [mail]
 * opens its draft (subject, text) and says whether it could: by default in the mail app ([emailDeveloper]);
 * tests keep it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class) // LoadingIndicator, isImeVisible
@Composable
fun AssistantPage(config: Config, onSettings: () -> Unit, asker: Asker? = null, mail: ((String, String) -> Boolean)? = null) {
    val window = LocalContext.current
    val app = window.applicationContext
    // On the main thread: what a launch does after its IO call (an answer, a saved key, a conversation opened)
    // changes the thread. A test's effects run unconfined, and went on on the IO thread, where a change made
    // while the thread was measured broke it (IndexOutOfBounds) or wasn't shown.
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val keys = remember { AssistantKeys(app) }
    val store = remember { ConversationStore(KvShelf(app)) }
    // Kept while the app runs: the conversation, and a question waiting, outlive the page.
    val session = remember(asker) { AssistantSessions.get(app, asker) }
    val version by config.version.collectAsStateWithLifecycle()
    val service = remember(version) { Services.byId(config[Keys.ASSISTANT_SERVICE]) }
    val model = remember(version, service) { service.modelFor(config[Keys.ASSISTANT_MODEL]) }
    val keep = remember(version) { config[Keys.ASSISTANT_HISTORY] }
    // Read when a question goes, not when the page was drawn: a tap's collector outlives a change of service.
    fun askWith(): AskWith {
        val s = Services.byId(config[Keys.ASSISTANT_SERVICE])
        return AskWith(s, s.modelFor(config[Keys.ASSISTANT_MODEL]), config[Keys.ASSISTANT_RICH], config[Keys.ASSISTANT_INSTRUCTIONS], config[Keys.ASSISTANT_HISTORY])
    }

    // Whether this service has a key, read again after one is saved or removed, here or in Settings.
    val hasKey by produceIo<Boolean?>(null, service, KeyWrites.count.intValue, what = "Reading the API key") { keys.has(service) }
    // Whose key a failure's Enter another key asks for: the service that failed, which may not be the one chosen
    // now. Another service chosen, or a key saved or removed, puts the card away.
    var enterKey by remember(service, KeyWrites.count.intValue) { mutableStateOf<Service?>(null) }
    var history by remember { mutableStateOf(false) }
    // The place in the thread of the answer being reported.
    var reporting by remember { mutableStateOf<Int?>(null) }
    // Whether the Ask field has the focus: with the keyboard up too, the title row makes room for the thread.
    var typing by remember { mutableStateOf(false) }

    val processor = session.processor
    LaunchedEffect(processor) {
        try {
            withContext(Dispatchers.Default) { processor.collectMessages() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The renderer stopped on an answer: say so, and start it again without losing the page.
            session.restart(e.message ?: e.javaClass.simpleName)
        } catch (e: StackOverflowError) {
            session.restart("The components are nested too deep")
        }
    }
    LaunchedEffect(processor) {
        var said: Toast? = null
        processor.outboundEvents.collect { event ->
            when (event) {
                // An answer's own buttons can't be dimmed while a question waits, as the page's are: a tap says why it
                // does nothing. Once for several taps in a row.
                is A2uiClientEventMessage -> if (!session.tapped(askWith(), event)) {
                    said?.cancel()
                    said = Toast.makeText(app, tapWaits(session.waitingFor), Toast.LENGTH_SHORT).also { it.show() }
                }
                is A2uiClientErrorMessage -> session.rendererError(errorJson(event), event.message)
            }
        }
    }
    val surfaces by processor.activeSurfaces.collectAsStateWithLifecycle()

    GuiTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .cutoutSafePadding()
                    .imePadding()
                    .padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Actions, not settings, and rarely wanted mid-sentence: hidden while a question is typed, the
                // picker too. "Waiting for" says who will answer.
                // It closes upward as the keyboard comes up, and opens again as it goes.
                AnimatedVisibility(visible = !(typing && WindowInsets.isImeVisible), enter = openIn(Alignment.Bottom), exit = closeOut(Alignment.Bottom), label = "title row") {
                    TitleRow(service, model, icons = if (keep) 3 else 2, onPick = { s, m ->
                        config.set(Keys.ASSISTANT_SERVICE, s.id)
                        config.set(Keys.ASSISTANT_MODEL, m)
                    }) { picker ->
                        // Not while a question waits: its answer belongs to the conversation shown.
                        if (keep) LabeledIconButton(R.drawable.ic_schedule, "Earlier conversations", { history = true }, enabled = !session.busy)
                        LabeledIconButton(R.drawable.ic_add, "New conversation", { session.newConversation() }, enabled = !session.busy)
                        picker()
                        LabeledIconButton(R.drawable.ic_settings, "Assistant settings", onSettings)
                    }
                }

                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    // A surface never measures without a limit: four screens is more than an answer needs.
                    val most = maxHeight * 4
                    // A list of its own for each conversation: the last one's place in a longer list made it
                    // measure an item that no longer was (IndexOutOfBounds after New or an earlier one opened).
                    // A conversation opens at its last question (the list's item 0 is the line at the start).
                    val list = remember(session.shown) { androidx.compose.foundation.lazy.LazyListState(session.lastTurn() + 1) }
                    // The service the key card is for, or null for no card.
                    val keyFor = enterKey ?: service.takeIf { hasKey == false }
                    suspend fun toEnd() = list.animateScrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                    // A question that waits: the end, where the spinner is. An answer that came: its question at the
                    // top, so a long answer reads from its start. A short one looks the same either way.
                    LaunchedEffect(session.items.size, session.busy) {
                        if (session.items.isEmpty()) return@LaunchedEffect
                        val turn = session.lastTurn()
                        if (!session.busy && turn in 0 until session.items.lastIndex) list.animateScrollToItem(turn + 1) else toEnd()
                    }
                    // The key card, asked for: it is at the end.
                    LaunchedEffect(keyFor) {
                        if (keyFor != null && session.items.isNotEmpty()) toEnd()
                    }
                    // At its end, the thread stays at its end when its height changes: in the layout pass with the new
                    // height, before the list measures, a list with nothing below is asked for its last item, which
                    // it places at the bottom. Scrolled up, the place is kept.
                    val lastHeight = remember(list) { intArrayOf(0) }
                    LazyColumn(
                        Modifier
                            .layout { measurable, constraints ->
                                // As the last layout left the list: it hasn't measured with the new height yet. Not
                                // observed, so a scroll doesn't measure this again.
                                if (lastHeight[0] != 0 && constraints.maxHeight != lastHeight[0]) Snapshot.withoutReadObservation {
                                    if (!list.canScrollForward) list.requestScrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                                }
                                lastHeight[0] = constraints.maxHeight
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                            }
                            .fillMaxSize()
                            .testTag("assistant-thread"),
                        state = list,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // The thread's items only ever grow (a new conversation gets a list of its own): the line at
                        // the start and the key card are always there, empty when not shown. A list that lost an
                        // item while it was scrolled or focused measured one past its end (IndexOutOfBounds).
                        item(key = "start") {
                            if (session.items.isEmpty()) Text(
                                sentLine(service),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        // A new question, answer or note fades in at the end.
                        animatedItemsIndexed(session.items, key = { i, _ -> "item$i" }) { i, item ->
                            val retry = if (session.canRetry(i)) { { session.retry(askWith(), i) } } else null
                            // An answer's text or surface says, to a screen reader, whose answer it is.
                            val from = if (item is Item.Written || item is Item.Drawn) session.answerFrom(i)?.name else null
                            ThreadItem(item, surfaces, most, from, onKey = { enterKey = (item as? Item.Failed)?.service ?: service }, onSettings = onSettings, onRetry = retry, onReport = { reporting = i })
                        }
                        // Under the thread, just above the Ask field: where the next question needs it.
                        item(key = "key") {
                            if (keyFor != null) KeyEntry(keyFor) { key ->
                                scope.launch {
                                    keys.write(keyFor, key)?.let { session.items += Item.Failed(it, null, null) }
                                }
                            }
                        }
                        item(key = "end") {
                            // The wait opens and fades in under the question, and closes as the answer comes.
                            androidx.compose.animation.AnimatedVisibility(visible = session.busy, enter = openIn(), exit = closeOut(), label = "waiting") {
                                Column(
                                    Modifier.fillMaxWidth().testTag("assistant-busy"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    LoadingIndicator()
                                    Text(
                                        "Waiting for ${session.waitingFor}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    // Announced by a screen reader when an answer arrives: the wait is over.
                    Box(
                        Modifier.size(1.dp).testTag("assistant-arrived").semantics {
                            liveRegion = LiveRegionMode.Polite
                            if (session.arrived.isNotEmpty()) contentDescription = session.arrived
                        },
                    )
                    val more by remember(list) { derivedStateOf { list.canScrollForward } }
                    // Scroll to the end: a small floating button with a down arrow and no label; the name is what
                    // TalkBack says and the bubble on a long-press. Grows in and shrinks away, as Material's
                    // floating buttons show and hide.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = more,
                        enter = growIn(),
                        exit = shrinkAway(),
                        label = "scroll to the end",
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Labeled("Scroll to the end") {
                            SmallFloatingActionButton(onClick = { scope.launch { toEnd() } }) {
                                Icon(painterResource(R.drawable.ic_arrow_down), "Scroll to the end")
                            }
                        }
                    }
                }
                // Without a key, the key card is the next step: Ask waits for it.
                AskBar(busy = session.busy, keyed = hasKey != false, onStop = session::stop, onFocus = { typing = it }) { session.ask(askWith(), it) }
            }
        }
        reporting?.let { i ->
            // Gone with a new conversation: nothing to report.
            val answer = session.items.getOrNull(i) as? Item.Answer
            // Report is done in the app: the answer says Reported, and the report is kept with it. The email is an
            // extra the user turns on in the dialog, and only it leaves the app.
            if (answer != null) ReportDialog(onDismiss = { reporting = null }) { reason, note, email ->
                reporting = null
                session.reported(i, AnswerReport.kept(reason, note))
                if (email) {
                    val body = AnswerReport.body(reason, note, answer.service, answer.model, answer.question, answer.kind, answer.text, VERSION_TEXT)
                    val opened = mail?.invoke(AnswerReport.SUBJECT, body) ?: emailDeveloper(window, AnswerReport.SUBJECT, body)
                    if (!opened) Toast.makeText(app, "Reported. No app on this phone can send email", Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (history) HistorySheet(
            store,
            session.conversationId,
            onDismiss = { history = false },
            // The one open, deleted: the page starts a new one, so it isn't kept again.
            onDeleted = { session.deleted(it) },
            // Undone: the one that was open opens again, unless something was asked since.
            onRestored = { c, wasOpen ->
                if (wasOpen && session.conversationId == null && session.items.isEmpty() && session.open(c)) {
                    config.set(Keys.ASSISTANT_SERVICE, c.service)
                    config.set(Keys.ASSISTANT_MODEL, c.model)
                }
            },
        ) { c ->
            history = false
            if (session.open(c)) {
                config.set(Keys.ASSISTANT_SERVICE, c.service)
                config.set(Keys.ASSISTANT_MODEL, c.model)
            }
        }
    }
}


/** What a tap on an answer's button says while [service] is asked something else. */
internal fun tapWaits(service: String) = "Waiting for $service. Tap again after its answer"

@Composable
private fun ThreadItem(
    item: Item,
    surfaces: List<androidx.a2ui.model.processor.A2uiSurfaceModel>,
    most: androidx.compose.ui.unit.Dp,
    from: String?,
    onKey: () -> Unit,
    onSettings: () -> Unit,
    onRetry: (() -> Unit)?,
    onReport: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    when (item) {
        is Item.Asked -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            // A long-press opens a menu with Copy, which copies the whole question.
            var menu by remember { mutableStateOf(false) }
            Box {
                Surface(
                    color = colors.primaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { menu = true }) }
                        // One node for a screen reader, which says it is a question.
                        .semantics(mergeDescendants = true) {
                            contentDescription = "You asked: ${item.text}"
                            onLongClick("Copy") {
                                menu = true
                                true
                            }
                        },
                ) {
                    Text(item.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                }
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            onClick = {
                                menu = false
                                copyText(context, "Question", item.text)
                            },
                            text = { Text("Copy") },
                            shape = MenuDefaults.standaloneItemShape,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), null) },
                        )
                    }
                }
            }
            // It failed: it isn't part of the conversation, so the model didn't get it.
            if (item.notSent) Text(
                "Not sent",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, end = 8.dp),
            )
        }

        is Item.Tapped -> Text(
            "You tapped ${item.name.ifEmpty { "a button" }}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
        )

        // Its prose as text, a fenced code block and a table each on its own (answerParts).
        is Item.Written -> SelectionContainer {
            Column(
                Modifier.fillMaxWidth().semantics { if (from != null) contentDescription = "Answer from $from" },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val parts = remember(item.text) { answerParts(item.text) }
                for (part in parts) when (part) {
                    is Part.Prose -> Text(
                        remember(part.text, colors.primary) { answerText(part.text, block = true, code = colors.primary) },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().testTag("assistant-text"),
                    )
                    is Part.Code -> CodeBlock(part.code) { copyText(context, "Code", part.code) }
                    is Part.Table -> TableBlock(part.rows, colors.primary)
                }
            }
        }

        is Item.Drawn -> surfaces.firstOrNull { it.id == item.surfaceId }?.let { surface ->
            A2uiSurface(
                surface,
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = most)
                    .semantics { if (from != null) contentDescription = "Answer from $from" }
                    .testTag("surface ${item.surfaceId}"),
                errorContent = { e -> Failure("The answer couldn't be drawn\n${e.message.orEmpty()}", null, null, onKey, onSettings, null) },
            )
        }

        Item.Changed -> Text(
            "Changed the answer above",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )

        is Item.By -> Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.testTag("assistant-by"),
        )

        is Item.Failed -> Failure(item.message, item.raw, item.problem, onKey, onSettings, onRetry)

        is Item.Answer -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LabeledIconButton(R.drawable.ic_content_copy, "Copy", { copyText(context, "Answer", item.copied) })
            LabeledIconButton(R.drawable.wi_flag, "Report", onReport)
            if (item.reported) Text("Reported", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }

        Item.Dropped -> Unit
    }
}

/**
 * A question with no answer, or an answer that can't be drawn: what happened, and the answer as it came.
 * [onRetry], where the question can go again: a Try again button.
 */
@Composable
private fun Failure(message: String, raw: String?, problem: Problem?, onKey: () -> Unit, onSettings: () -> Unit, onRetry: (() -> Unit)?) {
    val words = rememberWordsOn(MaterialTheme.colorScheme.errorContainer)
    val accent = ButtonDefaults.textButtonColors(contentColor = words.accent)
    Surface(color = words.ground, contentColor = words.title, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().testTag("assistant-error")) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val lines = message.lines()
            SelectionContainer { Text(lines.first(), fontWeight = FontWeight.Medium) }
            if (lines.size > 1) SelectionContainer { Text(lines.drop(1).joinToString("\n"), style = MaterialTheme.typography.bodySmall) }
            if (raw != null) SelectionContainer {
                Text(raw, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, maxLines = 30, overflow = TextOverflow.Ellipsis)
            }
            when (problem) {
                Problem.BAD_KEY ->
                    TextButton(shapes = ButtonDefaults.shapes(), colors = accent, onClick = onKey, modifier = Modifier.wordsAtStart()) { Text("Enter another key") }
                Problem.NO_KEY ->
                    TextButton(shapes = ButtonDefaults.shapes(), colors = accent, onClick = onKey, modifier = Modifier.wordsAtStart()) { Text("Add a key") }
                Problem.NO_MODEL, Problem.NO_CREDIT ->
                    TextButton(shapes = ButtonDefaults.shapes(), colors = accent, onClick = onSettings, modifier = Modifier.wordsAtStart()) { Text("Open settings") }
                else -> Unit
            }
            if (onRetry != null) TextButton(shapes = ButtonDefaults.shapes(), colors = accent, onClick = onRetry, modifier = Modifier.wordsAtStart()) { Text("Try again") }
        }
    }
}

/**
 * Report this answer: a reason (one tap), an optional note, what Report does ([AnswerReport.KEPT]), and a switch,
 * off at first, that emails the report to the developer too, with what the email has ([AnswerReport.SENT]).
 * Report hands them to [onReport], which keeps the report and, with the switch on, opens the draft.
 */
@Composable
private fun ReportDialog(onDismiss: () -> Unit, onReport: (reason: String, note: String, email: Boolean) -> Unit) {
    var reason by remember { mutableStateOf(AnswerReport.REASONS.first()) }
    var note by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(false) }
    GuiDialog(
        onDismissRequest = onDismiss,
        title = {
            DialogBars()
            Text("Report this answer")
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChipChoices(AnswerReport.REASONS, reason) { reason = it }
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    maxLines = 4,
                    modifier = Modifier.noAutofill().fillMaxWidth().testTag("report-note"),
                )
                Text(AnswerReport.KEPT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SwitchRow(AnswerReport.EMAIL, AnswerReport.SENT, email, MaterialTheme.colorScheme.surfaceContainerHighest) { email = it }
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { onReport(reason, note.trim(), email) }) { Text("Report") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A fenced code block of a plain answer: monospace, on its own background, scrolling sideways, with its own Copy. */
@Composable
private fun CodeBlock(code: String, onCopy: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("assistant-code"),
    ) {
        Row {
            LeftToRight {
                Text(
                    code,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = false,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(12.dp),
                )
            }
            LabeledIconButton(R.drawable.ic_content_copy, "Copy code", onCopy)
        }
    }
}

/** A table of a plain answer: aligned monospace columns ([tableText]), scrolling sideways when wide. */
@Composable
private fun TableBlock(rows: List<List<String>>, code: Color) = LeftToRight {
    Text(
        remember(rows, code) { tableText(rows) { answerText(it, block = false, code = code) } },
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall,
        softWrap = false,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("assistant-table"),
    )
}

/** The field for [service]'s key, where it has none. The key is kept sealed on this phone. */
@Composable
private fun KeyEntry(service: Service, onSave: (String) -> Unit) = OnGround(MaterialTheme.colorScheme.surfaceContainerHigh) {
    var key by remember(service) { mutableStateOf("") }
    val fits = key.isEmpty() || KeyRule.fits(key)
    val ok = key.length >= AssistantKeys.MIN_LENGTH && fits
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${service.company} API key", style = MaterialTheme.typography.titleMedium)
            Text(
                "${service.name} needs your own API key from ${service.company}. It's kept sealed on this phone and sent only to ${service.host}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // The app's own link to the service's key page: answers never open anything.
            val context = LocalContext.current
            val link = rowWords().accent
            Text(
                remember(service, link) {
                    buildAnnotatedString {
                        append("Get a key at ")
                        val style = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
                        withLink(LinkAnnotation.Clickable("key-page", style, LinkInteractionListener {
                            if (!openLink(context, service.keyPage)) {
                                Toast.makeText(context, "No browser to open ${service.keyPage}", Toast.LENGTH_SHORT).show()
                            }
                        })) { append(service.keyPageHost) }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("assistant-key-page"),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = key,
                    onValueChange = { key = it.trim() },
                    label = { Text("API key") },
                    singleLine = true,
                    isError = !fits,
                    supportingText = if (!fits) { { Text(KeyRule.UNFIT) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ok) onSave(key) }),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.noAutofill().weight(1f).testTag("assistant-key"),
                )
                // As tall as the field beside it, as Ask is beside its field.
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = ok,
                    onClick = { onSave(key) },
                    modifier = Modifier.height(TextFieldDefaults.MinHeight),
                ) { Text("Save") }
            }
        }
    }
}

/**
 * The Ask bar, as Todo's composer is ([ComposerBar]): one rounded container holding the "Ask" text, which
 * has no box of its own and wraps over up to 4 lines, the bar growing with it, and at its right end the
 * round Ask button with the send icon. Ask needs words in the text and a key for the service ([keyed]):
 * dimmed and off until then. While a question waits ([busy]), Stop (tonal, a square) cross-fades into its
 * place. Send on the keyboard asks too. [onFocus] says whether the text has the focus.
 */
@Composable
private fun AskBar(busy: Boolean, keyed: Boolean, onStop: () -> Unit, onFocus: (Boolean) -> Unit, onAsk: (String) -> Unit) {
    val field = rememberTextFieldState()
    val ready = !busy && keyed && field.text.isNotBlank()
    fun ask() {
        if (ready) {
            onAsk(field.text.toString().trim())
            field.clearText()
        }
    }
    ComposerBar("assistant-ask-bar") {
        TextField(
            state = field,
            placeholder = { Text("Ask", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            onKeyboardAction = { ask() },
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors().inComposer(),
            contentPadding = composerTextPadding(chip = false),
            modifier = Modifier.noAutofill().fieldName("Ask", filled = field.text.isNotEmpty()).weight(1f)
                .onFocusChanged { onFocus(it.isFocused) }.testTag("assistant-ask"),
        )
        // Ask and Stop cross-fade in one place.
        AnimatedContent(targetState = busy, transitionSpec = fadeSwap(), label = "ask or stop") { waiting ->
            if (waiting) ComposerAdd("Stop", onClick = onStop, tag = "assistant-stop", icon = R.drawable.ic_stop_fill, tonal = true)
            else ComposerAdd("Ask", onClick = { ask() }, tag = "assistant-send", enabled = ready, icon = R.drawable.ic_send)
        }
    }
}

/**
 * The conversations kept: each one's first question and date; a tap slides the sheet down and opens
 * it, the bin deletes it. A tap that fails (the storage is full) says so in the sheet, and changes nothing.
 */
@Composable
internal fun HistorySheet(
    store: ConversationStore,
    current: String?,
    onDismiss: () -> Unit,
    onDeleted: (String) -> Unit,
    onRestored: (com.mtwabpin.kolahal.assistant.Conversation, Boolean) -> Unit,
    onOpen: (com.mtwabpin.kolahal.assistant.Conversation) -> Unit,
) {
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate } // As the page's: on the main thread.
    var reads by remember { mutableIntStateOf(0) }
    val list by produceIo<List<Summary>?>(null, reads, what = "Reading the conversations") { store.list() }
    // In the sheet, as the page is behind it: "Deleted conversation" with Undo.
    val snackbar = remember { SnackbarHostState() }

    suspend fun sayFailed(what: String, e: Throwable) {
        reads++
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(Saving.failed(what, e))
    }

    // Deletes [id], and keeps it while Undo shows: Undo saves it back as it was, in its place.
    fun delete(id: String) {
        scope.launch {
            val c = withContext(Dispatchers.IO) { runCatching { store.load(id).also { store.delete(id) } } }
                .getOrElse { return@launch sayFailed("Couldn't delete the conversation", it) }
            onDeleted(id)
            reads++
            if (c == null) return@launch
            snackbar.currentSnackbarData?.dismiss()
            val undo = snackbar.showSnackbar("Deleted conversation", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (undo == SnackbarResult.ActionPerformed) {
                withContext(Dispatchers.IO) { runCatching { store.save(c) } }
                    .onFailure { return@launch sayFailed("Couldn't restore the conversation", it) }
                onRestored(c, id == current)
                reads++
            }
        }
    }
    GuiSheet(onDismiss = onDismiss) { sheet ->
        SheetTitle("Earlier conversations", Modifier.padding(bottom = 12.dp))
        val rows = list ?: return@GuiSheet
        if (rows.isEmpty()) EmptyNote("No conversations kept yet")
        // The list scrolls; the snackbar under it stays in view.
        // A deleted conversation's row goes and the list closes up, with the sheet, in one motion.
        Column(
            Modifier
                .weight(1f, fill = false)
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            rows.forEachIndexed { i, s ->
                val title = s.title.ifEmpty { "(no question)" }
                SegmentedListItem(
                    colors = segColors(),
                    shapes = segShapes(i, rows.size),
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { store.load(s.id) } }
                                .getOrElse { return@launch sayFailed("Couldn't open the conversation", it) }
                                ?.let { c -> sheet.close { onOpen(c) } }
                        }
                    },
                    supportingContent = {
                        Text("${dateOf(s.updated)} · ${Services.byId(s.service).name}${if (s.id == current) " · open now" else ""}")
                    },
                    trailingContent = {
                        RowEndIconButton(R.drawable.ic_delete, "Delete $title", { delete(s.id) }, modifier = Modifier.testTag("delete ${s.id}"))
                    },
                    modifier = Modifier.testTag("conversation ${s.id}"),
                ) { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        SnackbarHost(snackbar)
    }
}

private fun dateOf(millis: Long): String =
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(millis))

private fun errorJson(e: A2uiClientErrorMessage): String = JSONObject().put(
    "error", JSONObject(e.context).put("code", e.code).put("surfaceId", e.surfaceId).put("message", e.message),
).toString()
