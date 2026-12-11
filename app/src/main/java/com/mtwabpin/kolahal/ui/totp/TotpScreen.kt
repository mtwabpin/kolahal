// LAST_UPDATED: [2026-12-11 Fri 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.totp.Totp
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpListStyle
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.rememberPageMotion
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the 2FA window shows, in the order it checks them on opening ([TotpActivity]). */
internal sealed interface TotpPhase {
    /** The beta notice, until it is accepted. */
    data object Beta : TotpPhase

    /** The phone has no screen lock: the codes can't be kept safe, so nothing opens. */
    data object NoScreenLock : TotpPhase

    /**
     * Locked: the title and, at the bottom, [unlock] (a button that asks for the unlock again, or
     * none) and Start over when [startOver]. [message] says why the codes don't show, in the log's
     * form; null while it simply waits for the unlock.
     */
    data class Locked(val message: String? = null, val unlock: String? = TotpPhase.UNLOCK, val startOver: Boolean = false) : TotpPhase

    /** Unlocked: the list ([TotpUi.accounts]) and the 2FA settings. */
    data object Open : TotpPhase

    companion object {
        const val UNLOCK = "Unlock"
    }
}

/** Work on a file from the 2FA settings, shown over the page. */
internal sealed interface TotpTask {
    /**
     * An encrypted Aegis file waits for its password. [checking]: the one given is being tried;
     * [error]: the last one was wrong. One dialog shows all three, changing in place.
     */
    data class ImportPassword(val error: String? = null, val checking: Boolean = false) : TotpTask

    /** A file is being read or written: [what] says which. Cancel or Back stops it ([TotpActions.cancelTask]). */
    data class Working(val what: String) : TotpTask

    /** It ended: [title] and [text], with OK; after an import, [skipped] lists what was left out and why, one row each. */
    data class Done(val title: String, val text: String, val skipped: List<Pair<String, String>> = emptyList()) : TotpTask
}

/** A snackbar the window asks for. [seq] makes the same words show again. */
internal data class TotpNotice(val text: String, val seq: Long)

/**
 * The 2FA window's state: plain values the screen draws, so a test can show it with made-up
 * accounts. The window ([TotpActivity]) sets them; locking empties [accounts].
 */
@Stable
internal class TotpUi {
    var phase by mutableStateOf<TotpPhase>(TotpPhase.Locked(unlock = null))

    /** The accounts, in order, while [phase] is [TotpPhase.Open]; null while they are read. */
    var accounts by mutableStateOf<List<TotpAccount>?>(null)

    var style by mutableStateOf(TotpListStyle.ROWS)

    /** Codes show as dots until tapped, in either [style]. */
    var hideCodes by mutableStateOf(true)

    var task by mutableStateOf<TotpTask?>(null)

    /**
     * The last snackbar asked for. It shows once, on the list or the settings page: one asked for
     * while locked shows after the unlock.
     */
    var notice by mutableStateOf<TotpNotice?>(null)
    private var seq = 0L

    /** The [TotpNotice.seq] of the last notice shown. */
    internal var shown = 0L

    fun notify(text: String) {
        notice = TotpNotice(text, ++seq)
    }
}

/**
 * What the screen asks the window to do. Each has a default that does nothing, so a test fakes
 * only what it watches.
 */
internal interface TotpActions {
    /** The beta notice's "I understand". */
    fun acceptBeta() {}

    /** Closes the window: Back on the list, the beta notice's Close. */
    fun close() {}

    /** Android's security settings, to set a screen lock. */
    fun openSecuritySettings() {}

    /** Asks for the unlock, then opens the codes. */
    fun unlock() {}

    /** Deletes every 2FA account (after the screen asked). */
    fun startOver() {}

    /** Copies [code], [account]'s. False when the clipboard refused it. */
    fun copy(account: TotpAccount, code: String): Boolean = true

    /** Adds [account]. Null when it was added, or what is wrong, in the log's form. */
    suspend fun add(account: TotpAccount): String? = null

    fun rename(account: TotpAccount, issuer: String, name: String) {}

    /** Moves [account] [by] places: -1 up, 1 down. */
    fun move(account: TotpAccount, by: Int) {}

    fun remove(account: TotpAccount) {}

    /** Puts back [account], removed a moment ago, at [index]. */
    fun restore(account: TotpAccount, index: Int) {}

    fun setStyle(style: TotpListStyle) {}

    fun setHideCodes(hide: Boolean) {}

    /** Picks an Aegis file and imports it. */
    fun importAegis() {}

    /** The password for the encrypted file [TotpTask.ImportPassword] asked for. The window clears it. */
    fun importPassword(password: CharArray) {}

    /** Asks for the unlock, then saves every account to a file: encrypted with [password], or plain when it is null. */
    fun export(password: CharArray?) {}

    /** Closes the [TotpTask] shown. */
    fun dismissTask() {}

    /** Stops the [TotpTask.Working] shown, and closes it. */
    fun cancelTask() {}
}

/**
 * The 2FA window's content, for each [TotpPhase]: the beta notice, the screen-lock screen, the
 * locked screen, and the list with its settings. [clock] gives the time the codes are made for.
 */
@Composable
internal fun TotpScreen(ui: TotpUi, actions: TotpActions, clock: () -> Long = System::currentTimeMillis) {
    // One page fades through to the next, as the list after the unlock. The beta notice is over the locked page.
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(
        targetState = ui.phase,
        contentKey = { if (it is TotpPhase.Locked) TotpPhase.Beta else it },
        transitionSpec = { (fadeIn(fade) togetherWith fadeOut(fade)).using(null) },
        label = "2FA phase",
    ) { phase ->
        when (phase) {
            TotpPhase.Beta -> {
                LockedPage(TotpPhase.Locked(unlock = null), actions)
                BetaDialog(onClose = actions::close, onAccept = actions::acceptBeta)
            }
            TotpPhase.NoScreenLock -> NoScreenLockPage(actions)
            is TotpPhase.Locked -> LockedPage(phase, actions)
            // A lock takes the list, its codes and an open Add sheet away at once: they don't fade out.
            TotpPhase.Open -> if (ui.phase == TotpPhase.Open) OpenPages(ui, actions, clock)
        }
    }
}

/** The title of every page of the window. */
private const val TITLE = "2FA codes"

/** A page with nothing but its words in the middle: the locked and screen-lock pages. */
@Composable
private fun CenteredWords(padding: PaddingValues, title: String?, text: String?) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp).testTag("totp-message"),
        )
    }
}

/**
 * Locked: the title, [TotpPhase.Locked.message] when there is one, and its buttons at the bottom.
 * A message's first line is its title, the lines under it the text.
 */
@Composable
private fun LockedPage(phase: TotpPhase.Locked, actions: TotpActions) {
    var confirm by remember { mutableStateOf(false) }
    val hasBar = phase.unlock != null || phase.startOver
    CommandScreen(
        title = { Text(TITLE) },
        onBack = actions::close,
        actions = if (!hasBar) null else {
            {
                if (phase.startOver) StartOverButton { confirm = true }
                Spacer(Modifier.weight(1f))
                val unlock = phase.unlock
                if (unlock != null) Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = actions::unlock,
                    modifier = Modifier.testTag("totp-unlock"),
                ) { Text(unlock) }
            }
        },
    ) { padding ->
        val message = phase.message
        CenteredWords(
            padding,
            message?.substringBefore('\n'),
            message?.substringAfter('\n', "")?.takeIf { it.isNotBlank() },
        )
    }
    if (confirm) StartOverDialog(onDismiss = { confirm = false }) {
        confirm = false
        actions.startOver()
    }
}

/** "Set a screen lock first", with its reason, and the phone's security settings at the bottom. */
@Composable
private fun NoScreenLockPage(actions: TotpActions) {
    CommandScreen(
        title = { Text(TITLE) },
        onBack = actions::close,
        actions = {
            Spacer(Modifier.weight(1f))
            Button(shapes = ButtonDefaults.shapes(), onClick = actions::openSecuritySettings) { Text("Open security settings") }
        },
    ) { padding ->
        CenteredWords(padding, NO_LOCK_TITLE, NO_LOCK_TEXT)
    }
}

internal const val NO_LOCK_TITLE = "Set a screen lock first"
internal const val NO_LOCK_TEXT = "2FA codes need a screen lock, so only you can open them."

/** The list and the 2FA settings, one at a time, with the snackbar and the file work over both. */
@Composable
private fun OpenPages(ui: TotpUi, actions: TotpActions, clock: () -> Long) {
    var settings by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val notice = ui.notice
    LaunchedEffect(notice) {
        if (notice != null && notice.seq > ui.shown) {
            ui.shown = notice.seq
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(notice.text)
        }
    }
    // Settings comes in from the side as Settings' pages do, and Back takes it out.
    val motion = rememberPageMotion()
    AnimatedContent(
        targetState = settings,
        transitionSpec = { motion.transform(if (targetState) PageWay.FORWARD else PageWay.BACK) },
        label = "2FA page",
    ) { open ->
        if (open) TotpSettingsPage(ui.style, ui.hideCodes, actions, snackbar, onBack = { settings = false })
        else CodesPage(ui.accounts, ui.style, ui.hideCodes, actions, snackbar, clock, onSettings = { settings = true })
    }
    ui.task?.let { TaskDialog(it, actions) }
}

/** The time now, from [clock], new each second while the window is started. Only the list asks for it. */
@Composable
private fun rememberNow(clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock()
                // On the second, so every code changes as its period ends.
                delay(1000 - Math.floorMod(now, 1000L))
            }
        }
    }
    return now
}

/**
 * The list of codes, in the chosen [style], with the bar at the bottom: Search, Settings and Add.
 * - A tap copies the code; with [hideCodes] it also shows it until its period ends.
 * - A long-press opens Rename, Move up, Move down and Remove. Remove has Undo in its snackbar,
 *   which keeps the account here until the snackbar goes.
 * - Search puts a field in the bar's place, focused; it keeps the accounts whose issuer or name has
 *   every word typed. Back or its ✕ closes it.
 */
@Composable
private fun CodesPage(
    accounts: List<TotpAccount>?,
    style: TotpListStyle,
    hideCodes: Boolean,
    actions: TotpActions,
    snackbar: SnackbarHostState,
    clock: () -> Long,
    onSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<TotpAccount?>(null) }
    // Hidden codes shown by a tap, by account, until the time each shows to.
    val revealed = remember { mutableStateMapOf<String, Long>() }
    val now = rememberNow(clock)
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searching) {
        if (searching) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }
    val closeSearch = {
        searching = false
        query = ""
    }

    fun tap(account: TotpAccount, code: String) {
        if (hideCodes) revealed[account.id] = TotpText.revealUntil(clock(), account.period)
        if (actions.copy(account, code)) scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(TotpText.copied(account))
        }
    }

    fun remove(account: TotpAccount) {
        val index = accounts.orEmpty().indexOfFirst { it.id == account.id }
        actions.remove(account)
        revealed.remove(account.id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                "Removed ${TotpText.title(account)}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) actions.restore(account, index)
        }
    }

    CommandScreen(
        title = { Text(TITLE) },
        onBack = { if (searching) closeSearch() else actions.close() },
        snackbar = snackbar,
        field = if (!searching) null else {
            {
                SearchField(
                    query = query,
                    onQuery = { query = it },
                    placeholder = "Search accounts",
                    clear = "Close the search",
                    onClear = closeSearch,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocus)
                        .testTag("totp-search"),
                )
            }
        },
        actions = if (searching) null else {
            {
                LabeledIconButton(R.drawable.ic_search, "Search", onClick = { searching = true })
                LabeledIconButton(R.drawable.ic_settings, "Settings", onClick = onSettings)
            }
        },
        floatingActionButton = if (searching) null else {
            {
                SmallExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(painterResource(R.drawable.ic_add), "Add") },
                    text = { Text("Add") },
                    modifier = Modifier.testTag("totp-add"),
                )
            }
        },
    ) { padding ->
        val all = accounts
        val shown = if (all == null) null else TotpText.filter(all, query)
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(
                if (style == TotpListStyle.CARDS) 8.dp else ListItemDefaults.SegmentedGap,
            ),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("totp-list"),
        ) {
            when {
                all == null || shown == null -> Unit // read in a moment
                all.isEmpty() -> item(key = "empty") {
                    Column {
                        EmptyNote("No accounts yet", bottom = 8.dp)
                        Text(
                            "Add one with a link or the secret key from the site's 2FA setup.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                shown.isEmpty() -> item(key = "none") { NoMatchNote("No accounts match “$query”") }
                else -> itemsIndexed(shown, key = { _, a -> a.id }) { i, account ->
                    val position = all.indexOfFirst { it.id == account.id }
                    AccountItem(
                        account = account,
                        style = style,
                        hideCodes = hideCodes,
                        index = i,
                        count = shown.size,
                        canMoveUp = position > 0,
                        canMoveDown = position in 0 until all.lastIndex,
                        now = now,
                        revealedUntil = revealed[account.id],
                        onTap = { code -> tap(account, code) },
                        onRename = { renaming = account },
                        onMove = { by -> actions.move(account, by) },
                        onRemove = { remove(account) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
    if (adding) AddSheet(onDismiss = { adding = false }, add = actions::add)
    renaming?.let { account ->
        RenameDialog(account, onDismiss = { renaming = null }) { issuer, name ->
            renaming = null
            actions.rename(account, issuer, name)
        }
    }
}

/**
 * How the time left and the last seconds' color move to each second's value: eased, over half the
 * second, so each second still shows as a step.
 */
private fun <T> tick(): TweenSpec<T> = tween(durationMillis = 500, easing = FastOutSlowInEasing)

/** The codes' figures: each as wide as the others, so a code doesn't move as it changes. */
private fun codeStyle(base: TextStyle): TextStyle = base.copy(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

/**
 * One account: its row (rows style) or card (cards style), and its long-press menu. With
 * [hideCodes] its code shows as dots until a tap reveals it ([revealedUntil]). [onTap] gets the code
 * shown now.
 * - The time left moves smoothly to each second's value ([tick]), and back up to full as a new
 *   period starts; the last seconds' color fades in. The code itself changes at once.
 */
@Composable
private fun AccountItem(
    account: TotpAccount,
    style: TotpListStyle,
    hideCodes: Boolean,
    index: Int,
    count: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    now: Long,
    revealedUntil: Long?,
    onTap: (String) -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val counter = Totp.counter(now, account.period)
    val code = remember(account, counter) { Totp.code(account, counter * account.period * 1000L) }
    val urgent = TotpText.urgent(now, account.period)
    val color by animateColorAsState(
        if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        tick(),
        label = "totp-urgent",
    )
    val hidden = hideCodes && !TotpText.revealed(revealedUntil, now)
    val shownCode = ShownCode(hidden, TotpText.spaced(code), TotpText.dots(account.digits))
    // Read only where it is drawn, so its frames redraw the ring or bar and nothing else.
    val fraction by animateFloatAsState(TotpText.leftFraction(now, account.period), tick(), label = "totp-left")
    val title = TotpText.title(account)
    val subtitle = TotpText.subtitle(account)
    Box(modifier) {
        if (style == TotpListStyle.CARDS) CodeCard(account, title, subtitle, shownCode, color, { fraction }, { onTap(code) }, { menu = true })
        else SegmentedListItem(
            onClick = { onTap(code) },
            onLongClick = { menu = true },
            onLongClickLabel = "Rename, move or remove",
            shapes = segShapes(index, count),
            colors = segColors(),
            supportingContent = if (subtitle.isEmpty()) null else {
                { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CodeText(shownCode, color, codeStyle(MaterialTheme.typography.titleLarge), "totp-code-${account.id}")
                    Spacer(Modifier.width(12.dp))
                    CountdownRing({ fraction }, color, Modifier.testTag("totp-ring-${account.id}"))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("totp-${account.id}"),
        ) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        AccountMenu(
            expanded = menu,
            canMoveUp = canMoveUp,
            canMoveDown = canMoveDown,
            onDismiss = { menu = false },
            onRename = { menu = false; onRename() },
            onMove = { by -> menu = false; onMove(by) },
            onRemove = { menu = false; onRemove() },
        )
    }
}

/**
 * The cards style: the names, a bigger code (or its dots, [ShownCode]), and a thin bar along the
 * bottom for the time left, in [color].
 */
@Composable
private fun CodeCard(
    account: TotpAccount,
    title: String,
    subtitle: String,
    shownCode: ShownCode,
    color: Color,
    fraction: () -> Float,
    onTap: () -> Unit,
    onMenu: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(
                onClickLabel = "Copy",
                onLongClickLabel = "Rename, move or remove",
                onLongClick = onMenu,
                onClick = onTap,
            )
            .testTag("totp-${account.id}"),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CodeText(
                shownCode,
                color,
                codeStyle(MaterialTheme.typography.displaySmall),
                "totp-code-${account.id}",
                Modifier.padding(top = 8.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .drawBehind { drawRect(color, size = size.copy(width = size.width * fraction())) }
                .testTag("totp-bar-${account.id}"),
        )
    }
}

/** An account's [code] as shown, or its [dots] while it is [hidden] (Hide codes). */
private class ShownCode(val hidden: Boolean, val code: String, val dots: String)

/**
 * The code in [color], or its dots, dimmer: a tap that shows a hidden code cross-fades the two. When its
 * period ends, the code goes at once and the dots fade in. A new code at the end of a period shows at
 * once. [tag] is the words' test tag.
 */
@Composable
private fun CodeText(shown: ShownCode, color: Color, style: TextStyle, tag: String, modifier: Modifier = Modifier) {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(
        targetState = shown.hidden,
        transitionSpec = { (fadeIn(fade) togetherWith fadeOut(fade)).using(null) },
        label = "totp-hidden",
        modifier = modifier,
    ) { hidden ->
        // The code on its way out would be the next period's, which stays hidden: nothing of it shows.
        if (hidden || !shown.hidden) Text(
            if (hidden) shown.dots else shown.code,
            style = style,
            color = if (hidden) MaterialTheme.colorScheme.onSurfaceVariant else color,
            maxLines = 1,
            modifier = Modifier.testTag(tag),
        )
    }
}

/** A small ring that empties as the code's period runs out, as a pie. Not read out: the code changes on its own. */
@Composable
private fun CountdownRing(fraction: () -> Float, color: Color, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        drawCircle(track)
        drawArc(color, startAngle = -90f, sweepAngle = 360f * fraction(), useCenter = true)
    }
}

/** An account's long-press menu: Rename, Move up, Move down, and Remove in the error color. */
@Composable
private fun AccountMenu(
    expanded: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                shape = MenuDefaults.itemShape(0, 4).shape,
                onClick = onRename,
            )
            DropdownMenuItem(
                text = { Text("Move up") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_arrow_up), null) },
                shape = MenuDefaults.itemShape(1, 4).shape,
                enabled = canMoveUp,
                onClick = { onMove(-1) },
            )
            DropdownMenuItem(
                text = { Text("Move down") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_arrow_down), null) },
                shape = MenuDefaults.itemShape(2, 4).shape,
                enabled = canMoveDown,
                onClick = { onMove(1) },
            )
            DropdownMenuItem(
                text = { Text("Remove") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                shape = MenuDefaults.itemShape(3, 4).shape,
                colors = MenuDefaults.itemColors(
                    textColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error,
                ),
                onClick = onRemove,
            )
        }
    }
}
