// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.widgets.WidgetForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * A form the user opened and has not saved yet: from an action on a widget (a card's tap, a row's,
 * a button's, an event's, the card's button, a menu entry) or from a button under a log line.
 * - [script]: the script's name; [args]: the action's arguments, as a tap without a form passes them.
 * - [label]: the action's label, the sheet's title when the form has none.
 * - [danger]: the action removes something: the form's button is red.
 * - [widget]: the widget's id ([com.mtwabpin.kolahal.widgets.WidgetRef]) when it came from a card, else
 *   null: a log line's button.
 * - [event]: the `event` the run gets, as a tap would give it (`name` "action", `label`, `widget`,
 *   `instance`; `name` "page" for a plugin page's); [FormRuns.run] adds `values`.
 * - [page]: the run may open the plugin's page ([ScriptScheduler.runNow]).
 * - [toPage]: the action has `page = "plugin"`. On a plugin's page, Save opens the run's page over
 *   that page, loading, as such a tap without a form opens it at once; on a card, Save opens the
 *   plugin's page, loading.
 * - [toLog]: the action has `page = "log"`. On a card, Save turns home to the log, as such a tap
 *   without a form does.
 */
data class FormRequest(
    val script: String,
    val args: String,
    val label: String?,
    val form: WidgetForm,
    val danger: Boolean = false,
    val widget: String? = null,
    val event: Map<String, Any?> = emptyMap(),
    val page: Boolean = false,
    val toPage: Boolean = false,
    val toLog: Boolean = false,
) {
    /** Asked on a plugin's page, in that plugin's window. */
    val onPage: Boolean get() = event["name"] == PluginPages.EVENT
}

/**
 * Runs a script for a form that was saved, and waits for the run's answer, so the open sheet can close
 * or say what was wrong. The run is a run like a tap's: interactive, in the script process, what it logs
 * in the log, its `widget.show` on the card. It isn't held by the 2-second tap gate: the sheet can't be
 * saved twice.
 *
 * In the run, `event.values` holds the values by field name ([com.mtwabpin.kolahal.widgets.FormChecks.values]),
 * and `form.error(message, field?)` refuses them: the sheet stays open with the message under that field
 * (or under its title), and the values. Outside a form's run, `form.error` adds the message to the log as
 * an error line, so code that a typed command shares with a form says the same thing either way.
 */
object FormRuns {
    /** What became of a form's run. */
    sealed interface Outcome {
        /** The run ended without refusing: the sheet closes. */
        data object Done : Outcome

        /** The run called `form.error`: the sheet stays, with [message] under the field named [field], or under its title. */
        data class Refused(val message: String, val field: String?) : Outcome

        /** The run failed: the sheet stays and says "Failed: [line]", the error's first line. */
        data class Failed(val line: String) : Outcome

        /**
         * The run took longer than the sheet waits ([TIMEOUT_MS]): the sheet closes, and the run goes
         * on. [work] is its work, whose answer [finished] waits for.
         */
        data class Late(val work: UUID) : Outcome

        /** The script is gone or switched off, or the phone can't read it: the sheet says [message] ("health is off"), and nothing ran. */
        data class NotRun(val message: String) : Outcome
    }

    /** How long a sheet waits for its run. */
    const val TIMEOUT_MS = 10_000L

    /** How long a run may take to be queued: longer than the sheet waits, so a slow one is late, not ended. */
    private const val ADDED_MS = 30_000L

    /** The field of `event` that holds the values. */
    const val VALUES = "values"

    /**
     * The keys of a form's run's answer in its work's output ([FormAnswer]): what `form.error` said and
     * the field it named, or the first line of the error that ended the run.
     */
    internal const val OUT_REFUSED = "form_refused"
    internal const val OUT_FIELD = "form_field"
    internal const val OUT_FAILED = "form_failed"

    /** What the sheet says when the run's work failed without an error of the script's: it named nothing that can run. */
    const val DID_NOT_RUN = "The plugin didn't run"

    /**
     * Runs [request]'s script with [values] ([com.mtwabpin.kolahal.widgets.FormChecks.values]) and waits for the outcome, up to [timeoutMs].
     * - The script is looked up by name now: without one, or with it switched off, nothing runs
     *   ([Outcome.NotRun]), in the words a tap on a card logs.
     * - The run is queued as a tap's is ([ScriptScheduler.runForm]): interactive, with the action's
     *   args split at spaces, and `event` with `values`. Its work's output is its answer ([FormAnswer]).
     * - A failure of the phone's ([Quietly.isPhones]) is an outcome too: [Outcome.NotRun] before the run is queued, and
     *   [Outcome.Failed] after, when its answer can't be read.
     * [pageRun]: what a page that waits for the run knows it by, as in [ScriptScheduler.runNow]. [byName] looks the script up.
     */
    suspend fun run(
        context: Context,
        request: FormRequest,
        values: Map<String, Any>,
        timeoutMs: Long = TIMEOUT_MS,
        pageRun: String? = null,
        byName: (String) -> Script? = { ScriptRepository.get(context).byName(it) },
    ): Outcome {
        var queued = false
        try {
            val script = withContext(Dispatchers.IO) { byName(request.script) }
                ?: return Outcome.NotRun("No plugin named '${request.script}'")
            if (!script.enabled) return Outcome.NotRun("${request.script} is off")
            val id = withContext(Dispatchers.IO) {
                ScriptScheduler.runForm(context, script, words(request.args), event(request, values), request.page, pageRun)
            }
            queued = true
            var ended = false
            val info = withTimeoutOrNull(timeoutMs) { end(context, id).also { ended = true } }
            if (!ended) return Outcome.Late(id)
            return answer(info)
        } catch (e: SQLiteException) {
            if (!Quietly.isPhones(e)) throw e
            val why = e.message ?: e.javaClass.simpleName
            return if (queued) Outcome.Failed(why) else Outcome.NotRun("Couldn't run ${request.script}: $why")
        }
    }

    /**
     * The answer of a form's run whose sheet stopped waiting ([Outcome.Late]), once its [work] has
     * ended, however long that takes.
     */
    suspend fun finished(context: Context, work: UUID): Outcome = answer(end(context, work))

    /** The work [id] once it has ended, or null when WorkManager has no such work. */
    private suspend fun end(context: Context, id: UUID): WorkInfo? =
        endOf(WorkManager.getInstance(context).getWorkInfoByIdFlow(id)) { it.state.isFinished }

    /**
     * The first of [states] that has [ended], or null when there is none any more. WorkManager adds a
     * work a moment after it was queued, so none there yet is no end: that is waited for, up to [addedMs].
     */
    internal suspend fun <T : Any> endOf(states: Flow<T?>, addedMs: Long = ADDED_MS, ended: (T) -> Boolean): T? {
        withTimeoutOrNull(addedMs) { states.first { it != null } } ?: return null
        return states.dropWhile { it == null }.first { it == null || ended(it) }
    }

    /** What the ended work [info] answered ([outcomeOf]). */
    private fun answer(info: WorkInfo?): Outcome {
        val out = info?.outputData
        return outcomeOf(
            refused = out?.getString(OUT_REFUSED),
            field = out?.getString(OUT_FIELD),
            failed = out?.getString(OUT_FAILED),
            workFailed = info?.state == WorkInfo.State.FAILED,
        )
    }

    /** The arguments of an action, split at spaces, as a tap's are. */
    internal fun words(args: String): List<String> = args.split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** The `event` of [request]'s run: "action" and its label, then the request's own, then [values] ([VALUES]). */
    internal fun event(request: FormRequest, values: Map<String, Any>): Map<String, Any?> =
        mapOf("name" to "action") + (request.label?.let { mapOf("label" to it) } ?: emptyMap()) +
                request.event + (VALUES to values)

    /**
     * What a finished run answered: an error that ended it wins over a refusal, as the values may be
     * half used. [workFailed]: its work failed with no error of the script's.
     */
    internal fun outcomeOf(refused: String?, field: String?, failed: String?, workFailed: Boolean): Outcome = when {
        failed != null -> Outcome.Failed(failed)
        refused != null -> Outcome.Refused(refused, field)
        workFailed -> Outcome.Failed(DID_NOT_RUN)
        else -> Outcome.Done
    }

    /** Whether a log line's button counts as done after [outcome]: only after a run that refused nothing. */
    fun counts(outcome: Outcome): Boolean = outcome == Outcome.Done

    /** The hint under a refusal that the log shows because its sheet had closed ([lost]). */
    const val NOT_SAVED = "The form's values weren't saved"

    /**
     * What the log says of a run's [outcome] when its sheet is no longer open to say it (closed by
     * Back or Home, or past the wait): a refusal, with [NOT_SAVED] under it, as the person would
     * otherwise never see it. Null for any other outcome: a failed run logs its own error line.
     */
    fun lost(outcome: Outcome): String? = (outcome as? Outcome.Refused)?.let { "${it.message}\n$NOT_SAVED" }

    /** The first line of the error line [text] of the script [name], without the name in front: "bad value". */
    internal fun failedLine(text: String, name: String): String {
        val first = text.lineSequence().first().trim()
        return first.removePrefix("$name:").trim().ifEmpty { first }
    }
}

/**
 * What a form's run answers its sheet ([FormRuns]), filled in the `:script` process when the run
 * ends ([ScriptRun]): the last `form.error` ([refused]), or the first line of the error that ended
 * the run ([failed]). [data] is the work's output.
 */
internal class FormAnswer {
    @Volatile
    var refused: FormRuns.Outcome.Refused? = null

    @Volatile
    var failed: String? = null

    fun data(): Data = Data.Builder().apply {
        refused?.let { r ->
            putString(FormRuns.OUT_REFUSED, r.message)
            r.field?.let { putString(FormRuns.OUT_FIELD, it) }
        }
        failed?.let { putString(FormRuns.OUT_FAILED, it) }
    }.build()
}
