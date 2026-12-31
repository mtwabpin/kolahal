// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import android.content.Context
import androidx.a2ui.compose.runtime.A2uiMessageParser
import androidx.a2ui.compose.runtime.A2uiMessageProcessor
import androidx.a2ui.compose.ui.toJsonSchemaString
import androidx.a2ui.model.processor.A2uiActionInterceptor
import androidx.a2ui.model.protocol.A2uiClientEventMessage
import androidx.a2ui.model.protocol.A2uiCreateSurfaceMessage
import androidx.a2ui.model.protocol.A2uiDeleteSurfaceMessage
import androidx.a2ui.model.protocol.A2uiEventAction
import androidx.a2ui.model.protocol.A2uiServerToClientMessage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.assistant.AnswerTexts
import com.mtwabpin.kolahal.assistant.AssistantException
import com.mtwabpin.kolahal.assistant.Asker
import com.mtwabpin.kolahal.assistant.AssistantKeys
import com.mtwabpin.kolahal.assistant.Conversation
import com.mtwabpin.kolahal.assistant.ConversationStore
import com.mtwabpin.kolahal.assistant.Entry
import com.mtwabpin.kolahal.assistant.HttpAsker
import com.mtwabpin.kolahal.assistant.Kind
import com.mtwabpin.kolahal.assistant.KvShelf
import com.mtwabpin.kolahal.assistant.OpenConversation
import com.mtwabpin.kolahal.assistant.Problem
import com.mtwabpin.kolahal.assistant.Prompts
import com.mtwabpin.kolahal.assistant.Service
import com.mtwabpin.kolahal.assistant.Services
import com.mtwabpin.kolahal.assistant.SurfaceShapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What the next question goes with: the settings when it is asked. */
internal class AskWith(
    val service: Service,
    val model: String,
    val rich: Boolean,
    val instructions: String,
    val keep: Boolean,
)

/**
 * What Try again sends: [entry] again. [asked]: its question's place in the thread, or null for a tap.
 * [answer]: an answer that couldn't be drawn, taken back from the conversation first.
 */
internal class Retry(val entry: Entry, val asked: Int?, val answer: String? = null)

/** One thing in the thread, in the order it came. */
internal sealed interface Item {
    /** A question. [notSent]: it got no answer, so it isn't part of the conversation. */
    data class Asked(val text: String, val notSent: Boolean = false) : Item

    /** A tap on an answer's button: [name] is its label, or its event's name when it has none. */
    data class Tapped(val name: String) : Item
    data class Written(val text: String) : Item

    /** A surface, where it first appeared: it shows in its latest state. */
    data class Drawn(val surfaceId: String) : Item

    /** An answer that only changed surfaces shown above. */
    data object Changed : Item

    /** Above an answer from another service or model than the answer before: its [label], "Gemini · Flash-Lite". */
    data class By(val label: String) : Item

    /**
     * A question with no answer, or an answer that can't be drawn: [raw] is the answer as it came.
     * [retry]: what Try again sends, where it can. [service]: who was asked, whose key Enter another key is for.
     */
    data class Failed(
        val message: String,
        val raw: String?,
        val problem: Problem?,
        val retry: Retry? = null,
        val service: Service? = null,
    ) : Item

    /**
     * The actions under an answer that came: [text] is the answer as it came, a [Kind.PLAIN] or
     * [Kind.RICH] one, to [question] (or a tap's words), from [service]'s [model]. [reported]: it was
     * reported, in this session or before (its [entry] says so). [entry]: the answer in the conversation.
     */
    data class Answer(
        val kind: Kind,
        val text: String,
        val question: String,
        val service: Service,
        val model: String,
        val reported: Boolean = false,
        val entry: Entry? = null,
    ) : Item {
        /** What Copy gives: a plain answer's Markdown, a rich answer's words ([AnswerTexts]). */
        val copied: String get() = if (kind == Kind.RICH) AnswerTexts.of(text).ifEmpty { text } else text
    }

    /**
     * A card Try again took away. It draws nothing: the thread's items are replaced, never removed, as a
     * list that lost an item while it was scrolled measured one past its end.
     */
    data object Dropped : Item
}

/**
 * The page's state: the conversation, the thread the page shows, and the A2UI processor that holds
 * the surfaces. Nothing in an answer reaches the app: a button's event goes back to the model as the
 * next turn, local function calls are dropped, and pictures, video and sound are never loaded
 * ([answerCatalog]).
 *
 * It outlives the page ([AssistantSessions]): a question goes from the session's own scope, so its
 * answer still comes, and is kept, when the page is left while it waits. [close] stops it.
 */
internal class AssistantSession(
    context: Context,
    private val asker: Asker,
    private val store: ConversationStore,
) {
    val catalog = answerCatalog(context)
    private val schema by lazy { catalog.toJsonSchemaString() }
    private val parser = A2uiMessageParser()

    // On the main thread: an answer changes the thread, which the page reads there.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    // The conversation's writes, one at a time in the order they go: a report kept just after an answer is
    // written after it, not overwritten by it.
    private val disk = Dispatchers.IO.limitedParallelism(1)

    private val talk = OpenConversation()
    private val shapes = SurfaceShapes()

    /** Made again for each conversation, after the renderer fails ([restart]), and when the page comes back ([reattach]). */
    var processor by mutableStateOf(newProcessor())
        private set

    val items = mutableStateListOf<Item>()

    /** The id of the conversation shown, or null for a new one not kept yet. */
    val conversationId: String? get() = talk.id

    /** Counts the conversations shown: the thread starts at its top for each one. */
    var shown by mutableIntStateOf(0)
        private set

    var busy by mutableStateOf(false)
        private set

    /** The service a waiting question went to, by name: the page says it waits for it. */
    var waitingFor by mutableStateOf("")
        private set

    /**
     * What a screen reader announces: "Answer from Claude" once an answer arrives, empty again when the
     * next question goes. An answer replayed (a conversation opened) isn't announced.
     */
    var arrived by mutableStateOf("")
        private set

    /** Set by [stop]: the question that ends now was stopped, so the thread says so. */
    private var stopping = false

    /** The waiting question's answer is in the conversation and on screen: [stop] does nothing now. */
    private var answerTaken = false

    // Only events go on (to the model); a local function call from an action is dropped.
    private fun newProcessor() =
        A2uiMessageProcessor(listOf(catalog), listOf(A2uiActionInterceptor { it as? A2uiEventAction }))

    /** A new renderer, with no surfaces. */
    private fun freshRenderer() {
        processor = newProcessor()
        shapes.clear()
    }

    /**
     * After the processor stopped on an error of its own: a new one, with this conversation's answers
     * drawn again, but not the newest ones, which likely stopped it ([OpenConversation.redraw]).
     */
    fun restart(message: String) {
        items += Item.Failed("The answer couldn't be drawn\n$message", null, null)
        freshRenderer()
        talk.redraw().forEach { draw(it.text, replay = true, inThread = false) }
    }

    /** The page is shown again: a new renderer for it, with the answers drawn again where they are in the thread. */
    fun reattach() {
        freshRenderer()
        talk.entries.filter { it.kind == Kind.RICH }.forEach { draw(it.text, replay = true, inThread = false) }
    }

    /** Stops a waiting question for good: the session isn't used again. */
    fun close() {
        scope.cancel()
    }

    /** Starts a new conversation. Not while a question waits: its answer belongs to this one. */
    fun newConversation() {
        if (talk.clear()) cleared()
    }

    private fun cleared() {
        shown++
        arrived = ""
        items.clear()
        freshRenderer()
    }

    /** Shows [c] and goes on with it. False, and nothing changes, while a question waits. */
    fun open(c: Conversation): Boolean {
        if (!talk.open(c)) return false
        cleared()
        var question = ""
        // As the answers before each tap left them: a later one can change a button's label.
        val labels = AnswerTexts.Labels()
        for (e in c.entries) {
            // An answer kept before answers had their own: the conversation's.
            val service = Services.byId(e.service ?: c.service)
            val model = e.model ?: c.model
            when (e.kind) {
                Kind.QUESTION -> {
                    question = e.text
                    items += Item.Asked(e.text)
                }
                Kind.ACTION -> {
                    val name = tapName(e.text, labels)
                    question = tapQuestion(name)
                    items += Item.Tapped(name)
                }
                Kind.PLAIN -> {
                    byLine(items.size, service, model)
                    items += Item.Written(e.text)
                    items += Item.Answer(Kind.PLAIN, e.text, question, service, model, e.reported != null, e)
                }
                Kind.RICH -> {
                    labels.add(e.text)
                    val at = items.size
                    if (draw(e.text, replay = true)) {
                        byLine(at, service, model)
                        items += Item.Answer(Kind.RICH, e.text, question, service, model, e.reported != null, e)
                    }
                }
            }
        }
        return true
    }

    /** Conversation [id] was deleted: when it is the one shown, a new one starts, and a waiting question is stopped, so it isn't kept again. */
    fun deleted(id: String) {
        if (talk.deleted(id)) stopped()
    }

    /** Every conversation was deleted (in Settings): the one shown, if it was kept, starts again as new. */
    fun deletedAll() {
        if (talk.deletedAll()) stopped()
    }

    private fun stopped() {
        job?.cancel()
        job = null
        busy = false
        cleared()
    }

    /** What the renderer said about an answer: shown, and sent with the next turn. */
    fun rendererError(json: String, message: String) {
        talk.note(json)
        items += Item.Failed("The answer couldn't be drawn\n$message", null, null)
    }

    /** Asks [text]. In the debug and fast builds, a hand-written answer typed in (starting with `[`) is drawn as a model's would be. */
    fun ask(with: AskWith, text: String) {
        if (busy || text.isBlank()) return
        if (BuildConfig.DEV_BUILD &&text.startsWith("[")) {
            draw(text, replay = false)
            return
        }
        items += Item.Asked(text)
        send(with, Entry(Kind.QUESTION, text, talk.takeNotes()), items.lastIndex, text)
    }

    /**
     * Stops the question that waits: it is treated as one that failed, with a "Stopped" card and Try
     * again. Its call is cancelled where the asker can ([Asker.send]). Once its answer is taken, the
     * question is answered, and nothing is stopped.
     */
    fun stop() {
        val waiting = job ?: return
        if (!busy || answerTaken) return
        stopping = true
        waiting.cancel()
    }

    /** A tap on an answer's button: its action goes to the model as the next turn. False, and nothing goes, while a question waits. */
    fun tapped(with: AskWith, event: A2uiClientEventMessage): Boolean {
        if (busy) return false
        val action = Entry(Kind.ACTION, actionJson(event), talk.takeNotes())
        val name = tapName(action.text, labelsAfter(talk.entries))
        items += Item.Tapped(name)
        send(with, action, null, tapQuestion(name))
        return true
    }

    /** The service of the answer the item at [index] is part of: the answer's own, up to the next question. */
    fun answerFrom(index: Int): Service? {
        for (i in index + 1 until items.size) when (val item = items[i]) {
            is Item.Answer -> return item.service
            is Item.Asked, is Item.Tapped -> return null
            else -> Unit
        }
        return null
    }

    /** The place in the thread of the last question or tap, or -1. */
    fun lastTurn(): Int = items.indexOfLast { it is Item.Asked || it is Item.Tapped }

    /**
     * The answer at [index] was reported for [reason] (with the note, [AnswerReport.kept]): it says Reported, and
     * the report is kept with it in the conversation, so it still says so when the conversation is opened again
     * (when conversations are kept: `assistant.history`). Nothing leaves the phone.
     */
    fun reported(index: Int, reason: String) {
        val answer = items.getOrNull(index) as? Item.Answer ?: return
        val entry = answer.entry?.let { talk.report(it, reason) }
        items[index] = answer.copy(reported = true, entry = entry ?: answer.entry)
        if (entry == null) return
        val c = talk.keptAgain() ?: return
        scope.launch(disk) { runCatching { store.update(c) } }
    }

    /**
     * Whether the card at [index] has Try again: it has something to send again, no question waits, and
     * nothing was asked after it.
     */
    fun canRetry(index: Int): Boolean =
        !busy && (items.getOrNull(index) as? Item.Failed)?.retry != null &&
            (index + 1 until items.size).none { items[it] is Item.Asked || items[it] is Item.Tapped }

    /**
     * Try again on the card at [index]: its question goes again, with the service and model chosen now,
     * and the card makes way for what comes. An answer that couldn't be drawn is taken back first.
     */
    fun retry(with: AskWith, index: Int) {
        if (!canRetry(index)) return
        val r = (items[index] as Item.Failed).retry ?: return
        if (r.answer != null && !talk.takeBack(r.answer)) return
        items[index] = Item.Dropped
        r.asked?.let { i -> (items.getOrNull(i) as? Item.Asked)?.let { items[i] = it.copy(notSent = false) } }
        send(with, r.entry, r.asked, questionOf(r.entry, talk.entries))
    }

    /**
     * [entry] goes, a question at [asked] in the thread or a tap (null). [question]: what it asks, in the thread's words
     * ([questionOf]), worked out before the answer, which can change the button's label.
     */
    private fun send(with: AskWith, entry: Entry, asked: Int?, question: String) {
        val ticket = talk.ask(entry) ?: return
        busy = true
        answerTaken = false
        waitingFor = with.service.name
        arrived = ""
        val system = Prompts.system(with.rich, catalogId, if (with.rich) schema else "", with.instructions)
        val turns = talk.turns()
        job = scope.launch {
            // Set once the answer is in the conversation: from then on the question can't fail.
            var taken = false
            try {
                val answer = asker.send(with.service, with.model, system, turns, with.rich)
                // Deleted while it waited: the answer goes nowhere.
                val kind = if (with.rich) Kind.RICH else Kind.PLAIN
                val reply = Entry(kind, answer, service = with.service.id, model = with.model)
                if (!talk.answered(ticket, reply)) return@launch
                taken = true
                answerTaken = true
                // The rest runs to its end, the save too: a Stop now does nothing, and closing the session
                // or deleting the conversation can't cut the save off half way, or skip the delete after it.
                withContext(NonCancellable) {
                    val at = items.size
                    if (!with.rich) {
                        byLine(at, with.service, with.model)
                        items += Item.Written(answer.trim())
                        items += Item.Answer(Kind.PLAIN, answer.trim(), question, with.service, with.model, entry = reply)
                    } else if (draw(answer, replay = false, retry = Retry(entry, asked, answer))) {
                        byLine(at, with.service, with.model)
                        items += Item.Answer(Kind.RICH, answer, question, with.service, with.model, entry = reply)
                    }
                    if (items.lastOrNull() is Item.Answer) arrived = "Answer from ${with.service.name}"
                    if (with.keep) keep(with, ticket)
                }
            } catch (e: CancellationException) {
                if (!taken && talk.failed(ticket) && stopping) failed(with, "Stopped", null, Retry(entry, asked), asked)
                throw e
            } catch (e: AssistantException) {
                if (!taken && talk.failed(ticket)) failed(with, e.message.orEmpty(), e.problem, Retry(entry, asked).takeIf { e.problem in RETRIED }, asked)
            } catch (e: Exception) {
                if (!taken && talk.failed(ticket)) failed(with, e.message ?: e.javaClass.simpleName, Problem.OTHER, Retry(entry, asked), asked)
            } finally {
                stopping = false
                talk.finished(ticket)
                busy = talk.busy
            }
        }
    }

    /**
     * Whose answer it is, at [at] (where the answer starts, above it), when the answer before came from
     * another service or model. Put there before anything is drawn, so nothing shown moves; an answer
     * that couldn't be drawn has none.
     */
    private fun byLine(at: Int, service: Service, model: String) {
        val last = items.lastOrNull { it is Item.Answer } as? Item.Answer ?: return
        if (last.service != service || last.model != model) items.add(at, Item.By(choiceLabel(service, model)))
    }

    /** A question that got no answer: its bubble says "Not sent", and the card says why. */
    private fun failed(with: AskWith, message: String, problem: Problem?, retry: Retry?, asked: Int?) {
        asked?.let { i -> (items.getOrNull(i) as? Item.Asked)?.let { items[i] = it.copy(notSent = true) } }
        items += Item.Failed(message, null, problem, retry, with.service)
    }

    private suspend fun keep(with: AskWith, ticket: OpenConversation.Ticket) {
        val c = talk.kept(with.service.id, with.model, System.currentTimeMillis())
        val saved = withContext(disk) { runCatching { store.save(c) } }
        // Deleted while it was being saved: deleted again, after the save.
        if (!talk.isCurrent(ticket)) {
            withContext(disk) { runCatching { store.delete(c.id) } }
            return
        }
        // Back on the main thread: what couldn't be kept, or kept whole, is said here, where it still shows whole.
        saved.exceptionOrNull()?.let { items += Item.Failed("This conversation couldn't be kept\n${it.message ?: it.javaClass.simpleName}", null, null) }
        if ((saved.getOrNull() ?: 0) > 0) items += Item.Failed("Too large to keep in full\nThe history keeps a short note in its place", null, null)
    }

    /**
     * Draws [answer]'s A2UI messages, all or none. A surface made again is made new in its place in the
     * thread; an answer that only changes surfaces says so. What can't be read is shown with the answer
     * as it came, and (for a new answer) goes to the model with the next turn. Components that hold
     * each other in a circle, nest too deep or are too many are refused before the renderer sees them
     * ([SurfaceShapes]). [inThread] false: only the renderer gets it, for answers already in the thread.
     * [retry]: what Try again sends when the answer can't be drawn. True when it was drawn.
     */
    private fun draw(answer: String, replay: Boolean, inThread: Boolean = true, retry: Retry? = null): Boolean {
        val messages: List<A2uiServerToClientMessage> = try {
            val texts = Prompts.messages(answer)
            texts.map { parser.parse(it) }.also { shapes.take(texts) }
        } catch (e: Exception) {
            refused(answer, replay, inThread, e.message.orEmpty(), retry)
            return false
        } catch (e: StackOverflowError) {
            refused(answer, replay, inThread, "The components are nested too deep", retry)
            return false
        }
        val shown = items.filterIsInstance<Item.Drawn>().map { it.surfaceId }.toSet()
        var added = false
        val active = processor.activeSurfaces.value.map { it.id }.toMutableSet()
        try {
            for (m in messages) {
                if (m is A2uiCreateSurfaceMessage) {
                    if (!active.add(m.surfaceId)) processor.processMessage(A2uiDeleteSurfaceMessage(m.surfaceId))
                    if (inThread && m.surfaceId !in shown) {
                        items += Item.Drawn(m.surfaceId)
                        added = true
                    }
                }
                processor.processMessage(m)
            }
        } catch (e: Exception) {
            if (inThread) items += Item.Failed("The answer isn't one the app can draw\n${e.message.orEmpty()}", answer, null, retry)
            return false
        }
        // A question answered by changing what is above says so; a tap's change shows where it is.
        if (inThread && !added && messages.isNotEmpty() && items.lastOrNull() is Item.Asked) items += Item.Changed
        return true
    }

    private fun refused(answer: String, replay: Boolean, inThread: Boolean, message: String, retry: Retry?) {
        if (!replay) talk.note(JSONObject().put("error", JSONObject().put("message", message)).toString())
        if (inThread) items += Item.Failed("The answer isn't one the app can draw\n$message", answer, null, retry)
    }

    companion object {
        val catalogId: String get() = androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1.CatalogId

        /** The problems that may pass when the question goes again: Try again shows for these. */
        val RETRIED = setOf(Problem.RATE_LIMIT, Problem.BUSY, Problem.OFFLINE, Problem.EMPTY, Problem.CUT_OFF, Problem.OTHER)

        /** The protocol's client-to-server `action` message, with the data model as its metadata. */
        fun actionJson(e: A2uiClientEventMessage): String {
            val time = java.time.Instant.ofEpochMilli(e.timestamp).toString()
            val json = JSONObject().put(
                "action", JSONObject()
                    .put("name", e.type)
                    .put("surfaceId", e.surfaceId)
                    .put("sourceComponentId", e.componentId)
                    .put("timestamp", time)
                    .put("context", JSONObject(e.context)),
            )
            e.clientDataModel?.let { json.put("metadata", JSONObject(it.toPayloadMap())) }
            return json.toString()
        }

        /** What [e], a question or a tap after the entries [before], asked, in the thread's words: what a report says the answer was to. */
        private fun questionOf(e: Entry, before: List<Entry>): String =
            if (e.kind == Kind.ACTION) tapQuestion(tapName(e.text, labelsAfter(before))) else e.text

        /** What a tap called [name] ([tapName]) asked, in the thread's words. */
        private fun tapQuestion(name: String): String = "You tapped ${name.ifEmpty { "a button" }}"

        /** The labels of buttons as the rich answers among [entries] left them. */
        private fun labelsAfter(entries: List<Entry>): AnswerTexts.Labels {
            val labels = AnswerTexts.Labels()
            for (e in entries) if (e.kind == Kind.RICH) labels.add(e.text)
            return labels
        }

        /**
         * What a tap is called, from its action's JSON: the label of the button tapped, as the rich answers
         * before it left it ([labels]), or the event's name when it has none.
         */
        private fun tapName(json: String, labels: AnswerTexts.Labels): String {
            val action = runCatching { JSONObject(json).getJSONObject("action") }.getOrNull() ?: return ""
            return labels.of(action.optString("surfaceId"), action.optString("sourceComponentId")) ?: action.optString("name")
        }
    }
}

/**
 * The page's session, kept while the app runs: leaving the page (for Settings, another screen, or home's
 * other page) and coming back finds the conversation as it was. One at a time, for the [Asker] it was
 * made with (null: the real one); another asker (a test's) gets a new one, and the old one is closed.
 * Main thread only.
 */
internal object AssistantSessions {
    private var kept: AssistantSession? = null
    private var keptFor: Asker? = null

    fun get(app: Context, asker: Asker?): AssistantSession {
        kept?.takeIf { keptFor === asker }?.let {
            it.reattach()
            return it
        }
        kept?.close()
        val session = AssistantSession(app, asker ?: HttpAsker(AssistantKeys(app)), ConversationStore(KvShelf(app)))
        kept = session
        keptFor = asker
        return session
    }

    /** Every conversation was deleted: the session's, if it was kept, isn't kept again. */
    fun deletedAll() {
        kept?.deletedAll()
    }
}
