// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpException
import com.mtwabpin.kolahal.totp.TotpInput
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogBody
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.FieldLabel
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.ui.wordsAtStart
import kotlinx.coroutines.launch

internal const val BETA_TITLE = "2FA codes are in beta"
internal const val BETA_TEXT = "This is a new feature and it may change. Your 2FA accounts are your responsibility: " +
    "keep each site's recovery codes, and an export of your accounts somewhere safe. The codes kept here are lost " +
    "if Kolahal is uninstalled, its data is cleared, or the phone's screen lock is removed."

internal const val PLAIN_WARNING = "Anyone with this file can make your codes. Keep it somewhere safe, and delete it when you're done."

/** The password step of an encrypted import: one dialog, whatever the answer. */
internal const val IMPORT_PASSWORD_TITLE = "Encrypted Aegis vault"
internal const val IMPORT_PASSWORD_TEXT = "Enter the password it was exported with."

/** Under the password, when it didn't open the vault. */
internal const val WRONG_PASSWORD = "Wrong password"

/**
 * The beta notice, before anything else the first time. A tap outside doesn't close it: Close
 * ([onClose], and Back) closes the window, "I understand" ([onAccept]) records it.
 */
@Composable
internal fun BetaDialog(onClose: () -> Unit, onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnClickOutside = false),
        modifier = Modifier.testTag("totp-beta"),
        title = { DialogBars(); Text(BETA_TITLE) },
        text = { DialogBody { Text(BETA_TEXT) } },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onAccept) { Text("I understand") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onClose) { Text("Close") } },
    )
}

/** Start over, in the error color: a button in a bar. */
@Composable
internal fun StartOverButton(onClick: () -> Unit) = ErrorTextButton(onClick = onClick) { Text("Start over") }

/** Asks before every 2FA account is deleted. */
@Composable
internal fun StartOverDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) = ConfirmDialog(
    title = "Start over?",
    text = "This deletes every 2FA account on this phone, and can't be undone. The settings stay.",
    confirm = "Delete all",
    icon = R.drawable.ic_delete,
    onDismiss = onDismiss,
    onConfirm = onConfirm,
)

/**
 * A text field of the 2FA screen, in the app's shape and colors, with [error] under it when there is
 * one. Like every text field in the app, it is never offered to an autofill service
 * ([com.mtwabpin.kolahal.ui.NoAutofill]).
 */
@Composable
private fun TotpField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    tag: String,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    readOnly: Boolean = false,
    errorLine: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        readOnly = readOnly,
        isError = error != null,
        // With [errorLine] the line under the field is always there, so an error appearing moves nothing.
        supportingText = if (error == null && !errorLine) null else {
            { Text(error.orEmpty()) }
        },
        keyboardOptions = keyboardOptions,
        keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        modifier = Modifier.noAutofill()
            .fillMaxWidth()
            .semantics { contentDescription = label }
            .testTag(tag),
    )
}

/**
 * A secret: a password keyboard with no suggestions and no autocorrect, hidden as typed, with a
 * button that shows it.
 */
@Composable
private fun SecretField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    tag: String,
    error: String? = null,
    done: ImeAction = ImeAction.Done,
    readOnly: Boolean = false,
    errorLine: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    var shown by remember { mutableStateOf(false) }
    TotpField(
        value = value,
        onValue = onValue,
        label = label,
        tag = tag,
        error = error,
        readOnly = readOnly,
        errorLine = errorLine,
        onDone = onDone,
        keyboardOptions = secretKeyboard(done),
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            LabeledIconButton(
                if (shown) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                if (shown) "Hide" else "Show",
                onClick = { shown = !shown },
            )
        },
    )
}

/** The keyboard for what holds a secret: a password keyboard, which keyboards don't learn from. */
private fun secretKeyboard(ime: ImeAction) = KeyboardOptions(
    keyboardType = KeyboardType.Password,
    autoCorrectEnabled = false,
    capitalization = KeyboardCapitalization.None,
    imeAction = ime,
)

/**
 * The Add sheet: paste an `otpauth://` link, or type the issuer (optional), the name and the
 * secret key, with the algorithm, digits and period folded away. A link wins when both are filled.
 * What is wrong shows under the field it is about ([TotpText.fieldOf]). [add] adds the account:
 * null when it did, or what is wrong.
 */
@Composable
internal fun AddSheet(onDismiss: () -> Unit, add: suspend (TotpAccount) -> String?) {
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var issuer by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(false) }
    var algorithm by remember { mutableStateOf("SHA1") }
    var digits by remember { mutableStateOf("6") }
    var period by remember { mutableStateOf("30") }
    var error by remember { mutableStateOf<Pair<TotpText.AddField, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    // A good add and Cancel slide the sheet down, as Back does.
    val closer = rememberSheetCloser(onDismiss)
    fun errorFor(field: TotpText.AddField) = error?.takeIf { it.first == field }?.second
    fun edit(set: () -> Unit) {
        set()
        error = null
    }

    fun submit() {
        val fromLink = link.isNotBlank()
        val account = try {
            if (fromLink) TotpInput.fromLink(link)
            else TotpInput.fromFields(name, secret, issuer, algorithm, digits, period)
        } catch (e: TotpException) {
            val field = TotpText.fieldOf(e.message.orEmpty(), fromLink)
            if (field == TotpText.AddField.OPTIONS) options = true
            error = field to e.message.orEmpty()
            return
        }
        busy = true
        scope.launch {
            val problem = add(account)
            busy = false
            if (problem == null) closer.close()
            else error = (if (fromLink) TotpText.AddField.LINK else TotpText.AddField.OTHER) to problem
        }
    }

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            errorFor(TotpText.AddField.OTHER)?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .announced()
                        .testTag("totp-add-error"),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { closer.close() }) { Text("Cancel") }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = !busy,
                    onClick = ::submit,
                    modifier = Modifier.testTag("totp-add-confirm"),
                ) { Text("Add") }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle("Add account")
            SectionTitle("Paste a link")
            // A password keyboard, not hidden: the link holds the secret, so no keyboard learns it.
            TotpField(
                value = link,
                onValue = { edit { link = it } },
                label = "otpauth://totp/…",
                tag = "totp-add-link",
                error = errorFor(TotpText.AddField.LINK),
                keyboardOptions = secretKeyboard(ImeAction.Done),
            )
            SectionTitle("Or type it in")
            TotpField(
                value = issuer,
                onValue = { edit { issuer = it } },
                label = "Issuer (optional)",
                tag = "totp-add-issuer",
                error = errorFor(TotpText.AddField.ISSUER),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            )
            TotpField(
                value = name,
                onValue = { edit { name = it } },
                label = "Name",
                tag = "totp-add-name",
                error = errorFor(TotpText.AddField.NAME),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            SecretField(
                value = secret,
                onValue = { edit { secret = it } },
                label = "Secret key",
                tag = "totp-add-secret",
                error = errorFor(TotpText.AddField.SECRET),
            )
            // The arrow turns as the options open or close. Read while drawing: its frames redraw the arrow alone.
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { options = !options },
                modifier = Modifier.wordsAtStart().testTag("totp-add-options"),
            ) {
                Text("Options: $algorithm, $digits digits, $period s")
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    null,
                    Modifier
                        .size(ButtonDefaults.IconSize)
                        .turned(options),
                )
            }
            // The options open under their button, and close back into it.
            AnimatedVisibility(visible = options, enter = openIn(), exit = closeOut(), label = "totp options") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        FieldLabel("Algorithm")
                        ConnectedChoices(listOf("SHA1", "SHA256", "SHA512"), algorithm, tagPrefix = "totp-algorithm-") { edit { algorithm = it } }
                    }
                    Column {
                        FieldLabel("Digits")
                        ConnectedChoices(listOf("6", "7", "8"), digits, tagPrefix = "totp-digits-") { edit { digits = it } }
                    }
                    TotpField(
                        value = period,
                        onValue = { edit { period = it.filter(Char::isDigit) } },
                        label = "Period (seconds)",
                        tag = "totp-add-period",
                        error = errorFor(TotpText.AddField.OPTIONS),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    )
                }
            }
            if (!options) errorFor(TotpText.AddField.OPTIONS)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announced()) }
            Text(
                "QR codes aren't scanned. On the site, pick “Can't scan?” and paste the link or the key it shows.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    // As far in as the fields' own text.
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

/** Rename: the issuer and the name. Save needs one of them. */
@Composable
internal fun RenameDialog(account: TotpAccount, onDismiss: () -> Unit, onSave: (issuer: String, name: String) -> Unit) {
    var issuer by remember { mutableStateOf(account.issuer) }
    var name by remember { mutableStateOf(account.name) }
    val ok = (issuer.isNotBlank() || name.isNotBlank()) &&
        issuer.length <= TotpAccount.MAX_NAME && name.length <= TotpAccount.MAX_NAME
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("totp-rename"),
        title = { DialogBars(); Text("Rename") },
        text = {
            DialogBody(12.dp) {
                TotpField(issuer, { issuer = it }, "Issuer", "totp-rename-issuer",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
                TotpField(name, { name = it }, "Name", "totp-rename-name",
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done))
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = ok, onClick = { onSave(issuer.trim(), name.trim()) }) { Text("Save") }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * An export's password, twice: at least [TotpText.MIN_PASSWORD] characters, the same both times.
 * [onExport] gets it as characters, for the window to clear after use.
 */
@Composable
internal fun ExportPasswordDialog(onDismiss: () -> Unit, onExport: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val problem = if (password.isEmpty()) null else TotpText.passwordProblem(password, again)
    val ready = TotpText.passwordReady(password, again)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        modifier = Modifier.testTag("totp-export-password"),
        title = { DialogBars(); Text("Encrypted export") },
        text = {
            DialogBody(12.dp) {
                Text("Only this password opens the file. Aegis and Kolahal can import it.")
                SecretField(password, { password = it }, "Password", "totp-export-pw", done = ImeAction.Next)
                SecretField(again, { again = it }, "Password again", "totp-export-pw-again", error = problem)
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = {
                val chars = password.toCharArray()
                password = ""
                again = ""
                onExport(chars)
            }) { Text("Export") }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Before a plain export: what anyone with the file can do. */
@Composable
internal fun PlainExportDialog(onDismiss: () -> Unit, onExport: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("totp-export-plain"),
        icon = { Icon(painterResource(R.drawable.ic_lock_open), null) },
        title = { DialogBars(); Text("Export without a password?") },
        text = { DialogBody { Text(PLAIN_WARNING) } },
        confirmButton = { ErrorTextButton(onClick = onExport) { Text("Export") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The file work in progress or done ([TotpTask]), over the page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TaskDialog(task: TotpTask, actions: TotpActions) {
    when (task) {
        is TotpTask.ImportPassword -> {
            // One dialog from the first ask to the answer: checking and a wrong password change it in
            // place, so nothing jumps and the keyboard stays up. Not keyed by the task, so it lives on.
            var password by remember { mutableStateOf("") }
            val submit = {
                if (password.isNotEmpty() && !task.checking) {
                    val chars = password.toCharArray()
                    password = ""
                    actions.importPassword(chars)
                }
            }
            AlertDialog(
                onDismissRequest = actions::cancelTask,
                properties = DialogProperties(dismissOnClickOutside = false),
                modifier = Modifier.testTag("totp-import-password"),
                title = { DialogBars(); Text(IMPORT_PASSWORD_TITLE) },
                text = {
                    DialogBody(12.dp) {
                        Text(IMPORT_PASSWORD_TEXT)
                        SecretField(
                            password,
                            { password = it },
                            "Password",
                            "totp-import-pw",
                            error = task.error,
                            readOnly = task.checking,
                            errorLine = true,
                            onDone = submit,
                        )
                    }
                },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), enabled = password.isNotEmpty() && !task.checking, onClick = submit) {
                        // The words keep their room while the indicator turns, so the button keeps its size.
                        Box(contentAlignment = Alignment.Center) {
                            Text("Import", Modifier.alpha(if (task.checking) 0f else 1f))
                            if (task.checking) LoadingIndicator(Modifier.size(24.dp).testTag("totp-import-checking"))
                        }
                    }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = actions::cancelTask) { Text("Cancel") } },
            )
        }
        // One dialog from the work to its end, so it changes in place rather than closing and opening again.
        is TotpTask.Working, is TotpTask.Done -> WorkDialog(task, actions)
    }
}

/** A file's work ([TotpTask.Working]) and then how it ended ([TotpTask.Done]), in one dialog: its words cross-fade. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkDialog(task: TotpTask, actions: TotpActions) {
    val done = task as? TotpTask.Done
    AlertDialog(
        onDismissRequest = if (done != null) actions::dismissTask else actions::cancelTask,
        properties = DialogProperties(dismissOnClickOutside = done != null),
        modifier = Modifier.testTag(if (done != null) "totp-done" else "totp-working"),
        title = done?.let { { DialogBars(); Text(it.title) } },
        text = {
            AnimatedContent(targetState = task, contentKey = { it is TotpTask.Done }, transitionSpec = fadeSwap(), label = "totp work") { shown ->
                when (shown) {
                    is TotpTask.Done -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(shown.text)
                        if (shown.skipped.isNotEmpty()) {
                            Text("Skipped ${shown.skipped.size}", style = MaterialTheme.typography.titleSmall)
                            // One account a row: who on its own line, why under it, dimmer.
                            shown.skipped.take(TotpText.SKIPPED_SHOWN).forEach { (who, why) ->
                                Column(Modifier.testTag("totp-skipped")) {
                                    Text(who, style = MaterialTheme.typography.bodyLarge)
                                    Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TotpText.moreSkipped(shown.skipped.size)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    is TotpTask.Working -> Column {
                        DialogBars()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            LoadingIndicator(Modifier.size(40.dp))
                            Text(shown.what)
                        }
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            if (done != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = actions::dismissTask) { Text("OK") }
        },
        dismissButton = if (done != null) null else {
            { TextButton(shapes = ButtonDefaults.shapes(), onClick = actions::cancelTask) { Text("Cancel") } }
        },
    )
}
