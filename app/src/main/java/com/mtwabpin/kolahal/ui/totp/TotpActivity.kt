// LAST_UPDATED: [2026-12-09 Wed 12:44]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.totp.CodeClipboard
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpException
import com.mtwabpin.kolahal.totp.TotpListStyle
import com.mtwabpin.kolahal.totp.TotpLock
import com.mtwabpin.kolahal.totp.TotpStore
import com.mtwabpin.kolahal.totp.TotpUnlock
import com.mtwabpin.kolahal.totp.TotpVault
import com.mtwabpin.kolahal.totp.aegis.AegisEntry
import com.mtwabpin.kolahal.totp.aegis.AegisReadResult
import com.mtwabpin.kolahal.totp.aegis.AegisVault
import com.mtwabpin.kolahal.ui.WindowActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * 2FA codes (`gui totp`, `gui 2fa`) in a window of their own ([com.mtwabpin.kolahal.ui.GuiWindows]),
 * drawn by [TotpScreen] from [TotpUi]. The window is secure (FLAG_SECURE, set before anything shows):
 * no screenshots, and its card in Recents is blank. Autofill services see none of it.
 *
 * On opening, in this order:
 * 1. The beta notice, until it is accepted.
 * 2. Without a screen lock on the phone, "Set a screen lock first".
 * 3. Locked, and the unlock prompt at once ([TotpUnlock]). Right after the unlock it opens the
 *    accounts once ([TotpStore.open]); what went wrong shows on the locked page.
 *
 * It locks again ([TotpLock]) a minute after it is left, even before it comes back ([awayJob]), at
 * once when the phone's screen turns off, and when the window closes. Locking wipes the vault key and
 * drops every account, code and file in memory; the window asks for the unlock again when it is in
 * front.
 *
 * The accounts and the settings are read and written one at a time, in order, on a thread of their
 * own ([disk]); the Aegis files' scrypt runs on [Dispatchers.Default], and Cancel or a lock stops it
 * ([taskJob]). Nothing here logs an account, a code, a secret or a password, and none of it goes in
 * Kolahal's log.
 */
class TotpActivity : WindowActivity() {
    private val ui = TotpUi()
    private val store by lazy { TotpStore.open(applicationContext) }

    /** One thread for the store's files, so writes keep the order they were asked in. */
    private val diskThread = Executors.newSingleThreadExecutor()
    private val disk = diskThread.asCoroutineDispatcher()

    private var lock = TotpLock()

    /**
     * While the window is left unlocked: locks it when the time away runs out ([TotpLock.locksIn]),
     * so the key and the accounts don't stay in memory until it comes back. [onStart] cancels it.
     * Its delay doesn't count deep sleep, but the screen is off then, which locks at once.
     */
    private var awayJob: Job? = null

    /** The opened accounts, while unlocked. */
    private var vault: TotpVault? = null

    /** Counts the locks: work begun before one is dropped when it ends after it. */
    private var epoch = 0

    private var settingsRead = false
    private var betaAccepted = false

    /** [TotpStore.open] runs, after an unlock. */
    private var opening = false

    /** The unlock prompt shows. */
    private var prompting = false
    private var cancelPrompt: () -> Unit = {}

    /** Ask for the unlock as soon as the window is in front. */
    private var promptWhenShown = true

    /** What the prompt that shows is for. */
    private var unlockFor = Purpose.OPEN

    /** In a row, the times the Keystore said the unlock was too old: the second stops asking by itself. */
    private var notUnlocked = 0

    private enum class Purpose { OPEN, EXPORT }

    /** The export's password (null: a plain export) until the export is made; then wiped. */
    private var exportPassword: CharArray? = null

    /** The export, made after the unlock, until it is written where the user picked. Wiped either way. */
    private var exportBytes: ByteArray? = null
    private var exportCount = 0

    /** The Aegis file picked, until the import ends. */
    private var importBytes: ByteArray? = null

    /** The work behind [TotpTask.Working]: reading, opening or making an Aegis file. Cancel and a lock cancel it. */
    private var taskJob: Job? = null

    /** The code last copied, until it is cleared from the clipboard, and when that is due ([SystemClock.elapsedRealtime]). */
    private var clipCode: String? = null
    private var clipDueAt = 0L
    private val main = Handler(Looper.getMainLooper())
    private val clearClip = Runnable { tryClearClip() }

    /** Android 9's screen-lock confirmation, registered here so a result after a rotation isn't lost. */
    private val credential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        unlocked(TotpUnlock.credentialResult(it.resultCode))
    }
    private val pickImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readImport(uri)
    }
    private val createExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        writeExport(uri)
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) applyLock(lock.screenOff())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before anything shows: no screenshots, and a blank card in Recents.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        setWindowContent { TotpScreen(ui, actions) }
        // Autofill services are never offered what is typed here: a secret, a link, a password.
        // The sheets and dialogs are windows of their own, and their fields exclude them too.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        lifecycleScope.launch {
            val (accepted, style, hide) = withContext(disk) {
                val settings = store.settings
                Triple(settings.betaAcceptedAt != null, settings.style, settings.hideCodes)
            }
            betaAccepted = accepted
            ui.style = style
            ui.hideCodes = hide
            settingsRead = true
            decide()
        }
    }

    override fun onStart() {
        super.onStart()
        awayJob?.cancel()
        awayJob = null
        applyLock(lock.start(SystemClock.elapsedRealtime()))
    }

    override fun onResume() {
        super.onResume()
        decide()
    }

    override fun onStop() {
        super.onStop()
        lock = lock.stop(SystemClock.elapsedRealtime())
        lockWhenAway()
        // Locked and left without a prompt: ask again on coming back.
        if (!prompting && vault == null) promptWhenShown = true
    }

    override fun onDestroy() {
        lockNow()
        cancelPrompt()
        runCatching { unregisterReceiver(screenOff) }
        // The copied code is cleared after the window, if the app can still see it then.
        main.removeCallbacks(clearClip)
        val code = clipCode
        if (code != null) {
            val app = applicationContext
            main.postDelayed({ CodeClipboard.clearIfSame(app, code) }, (clipDueAt - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        }
        diskThread.shutdown()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10 and newer let only the app in front read the clipboard: a clear that was due tries again.
        if (hasFocus && clipCode != null && SystemClock.elapsedRealtime() >= clipDueAt) tryClearClip()
    }

    /** The beta notice, the screen-lock screen, or locked: what shows while the accounts aren't open. */
    private fun decide() {
        if (!settingsRead || vault != null || opening) return
        val phase = ui.phase
        when {
            !betaAccepted -> ui.phase = TotpPhase.Beta
            !TotpUnlock.isDeviceSecure(this) -> ui.phase = TotpPhase.NoScreenLock
            phase !is TotpPhase.Locked -> {
                ui.phase = TotpPhase.Locked()
                promptWhenShown = true
            }
            // The blank page while the settings were read.
            phase.message == null && phase.unlock == null && !phase.startOver -> ui.phase = TotpPhase.Locked()
        }
        maybePrompt()
    }

    /** Asks for the unlock when the window is in front, locked, and nothing stopped it from asking. */
    private fun maybePrompt() {
        val phase = ui.phase
        if (phase is TotpPhase.Locked && phase.unlock != null && promptWhenShown && !prompting && !opening &&
            vault == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) prompt(Purpose.OPEN)
    }

    private fun prompt(purpose: Purpose) {
        if (prompting) return
        prompting = true
        promptWhenShown = false
        unlockFor = purpose
        val title = if (purpose == Purpose.OPEN) "Unlock 2FA codes" else "Unlock to export"
        if (TotpUnlock.usesCredentialScreen) {
            val intent = TotpUnlock.credentialIntent(this, title, "Use your screen lock")
            if (intent == null || runCatching { credential.launch(intent) }.isFailure) {
                unlocked(TotpUnlock.Result.Failed(0, "No screen lock is set"))
            }
        } else {
            cancelPrompt = TotpUnlock.prompt(this, title, "Use your fingerprint or screen lock") { unlocked(it) }
        }
    }

    /** How the prompt ended. */
    private fun unlocked(result: TotpUnlock.Result) {
        prompting = false
        cancelPrompt = {}
        val purpose = unlockFor
        if (purpose == Purpose.EXPORT) {
            if (result == TotpUnlock.Result.Unlocked) makeExport() else dropExport()
            return
        }
        when (result) {
            TotpUnlock.Result.Unlocked -> open()
            TotpUnlock.Result.Cancelled -> ui.phase = TotpPhase.Locked()
            is TotpUnlock.Result.Failed -> {
                // No screen lock any more: say so, as on opening.
                if (!TotpUnlock.isDeviceSecure(this)) ui.phase = TotpPhase.NoScreenLock
                else ui.phase = TotpPhase.Locked(
                    "The unlock didn't work" + result.message.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty(),
                )
            }
        }
    }

    /** Opens the accounts, right after the unlock. */
    private fun open() {
        if (vault != null || opening) return
        opening = true
        ui.phase = TotpPhase.Locked(unlock = null)
        val at = epoch
        lifecycleScope.launch {
            val opened = withContext(disk) { store.open() }
            opening = false
            if (at != epoch) {
                // Locked while it opened: the key goes at once.
                (opened as? TotpStore.Opening.Open)?.vault?.lock()
                return@launch
            }
            when (opened) {
                is TotpStore.Opening.Open -> {
                    val next = lock.opened(SystemClock.elapsedRealtime(), lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), screenOn())
                    if (next.locked) {
                        // The phone's screen turned off while it opened.
                        opened.vault.lock()
                        lockNow()
                        ui.phase = TotpPhase.Locked()
                        return@launch
                    }
                    notUnlocked = 0
                    vault = opened.vault
                    lock = next
                    // Left while it opened: the time away runs from now.
                    lockWhenAway()
                    ui.accounts = null
                    ui.phase = TotpPhase.Open
                    reload()
                }
                TotpStore.Opening.KeyLost -> ui.phase = TotpPhase.Locked(opened.message, unlock = null, startOver = true)
                TotpStore.Opening.NotUnlocked -> {
                    // Asks again once by itself; a second time, it says so and waits for Unlock.
                    notUnlocked++
                    if (notUnlocked < 2) {
                        ui.phase = TotpPhase.Locked()
                        promptWhenShown = true
                        maybePrompt()
                    } else ui.phase = TotpPhase.Locked(opened.message)
                }
                TotpStore.Opening.Failed -> ui.phase = TotpPhase.Locked(opened.message, unlock = "Try again", startOver = true)
            }
        }
    }

    /** While left unlocked, locks when the time away runs out ([awayJob]). */
    private fun lockWhenAway() {
        val wait = lock.locksIn(SystemClock.elapsedRealtime()) ?: return
        awayJob?.cancel()
        awayJob = lifecycleScope.launch {
            delay(wait)
            applyLock(lock.at(SystemClock.elapsedRealtime()))
            // Woken a little early: wait for the rest.
            lockWhenAway()
        }
    }

    /** Whether the phone's screen is on. */
    private fun screenOn() = getSystemService(PowerManager::class.java)?.isInteractive != false

    /** [next] is the lock's state now: when it is locked and the accounts are open, they lock. */
    private fun applyLock(next: TotpLock) {
        lock = next
        if (next.locked && (vault != null || opening)) {
            lockNow()
            promptWhenShown = true
        }
    }

    /**
     * Locks: wipes the vault key, and drops the accounts, the codes on screen, a file read or made and
     * a password. Leaving the list's page drops the codes shown and the account kept for Undo with it.
     */
    private fun lockNow() {
        epoch++
        taskJob?.cancel()
        taskJob = null
        vault?.lock()
        vault = null
        lock = TotpLock()
        ui.accounts = null
        ui.task = null
        exportPassword?.fill('\u0000')
        exportPassword = null
        exportBytes?.fill(0)
        exportBytes = null
        importBytes?.fill(0)
        importBytes = null
        if (ui.phase is TotpPhase.Open || opening) ui.phase = TotpPhase.Locked()
        opening = false
        promptWhenShown = true
    }

    /** Reads the accounts again, after a change. */
    private fun reload() {
        val v = vault ?: return
        val at = epoch
        lifecycleScope.launch {
            val list = withContext(disk) { runCatching { v.list() }.getOrNull() }
            if (at != epoch) return@launch
            if (list == null) ui.notify("The accounts can't be read\nClose the window and open it again")
            else ui.accounts = list
        }
    }

    /** Runs [change] on the accounts, then reads them again. A refusal shows as a snackbar. */
    private fun change(change: (TotpVault) -> Unit) {
        val v = vault ?: return
        val at = epoch
        lifecycleScope.launch {
            val failed = withContext(disk) { runCatching { change(v) }.exceptionOrNull() }
            if (at != epoch) return@launch
            if (failed is TotpException) ui.notify(failed.message.orEmpty())
            else if (failed != null) ui.notify("The change wasn't saved\nTry again")
            reload()
        }
    }

    private fun tryClearClip() {
        val code = clipCode ?: return
        when (CodeClipboard.clearIfSame(applicationContext, code)) {
            CodeClipboard.Clear.CLEARED, CodeClipboard.Clear.OTHER -> clipCode = null
            // With the focus, nothing to read means nothing of ours is there.
            CodeClipboard.Clear.UNSEEN -> if (hasWindowFocus()) clipCode = null
        }
    }

    // ---- Aegis files --------------------------------------------------------------------------

    private fun readImport(uri: Uri) {
        if (vault == null) {
            ui.notify(LOCKED_DURING_PICK)
            return
        }
        val at = epoch
        ui.task = TotpTask.Working("Reading the file")
        taskJob = lifecycleScope.launch {
            val bytes = withContext(disk) { runCatching { readLimited(uri) }.getOrNull() }
            if (at != epoch) {
                bytes?.fill(0)
                return@launch
            }
            if (bytes == null) {
                ui.task = TotpTask.Done(IMPORT_TITLE, "The file can't be read\nPick an Aegis export, a .json file")
                return@launch
            }
            importBytes = bytes
            readVault(null)
        }
    }

    /** The picked file, read in full, up to [MAX_IMPORT_BYTES]. */
    private fun readLimited(uri: Uri): ByteArray {
        val input = contentResolver.openInputStream(uri) ?: throw IOException("no stream")
        return input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_IMPORT_BYTES) throw IOException("too large")
            }
            out.toByteArray()
        }
    }

    /** Reads the picked file with [password] (cleared after), and adds its accounts. */
    private fun readVault(password: CharArray?) {
        val bytes = importBytes
        val v = vault
        if (bytes == null || v == null) {
            password?.fill('\u0000')
            return
        }
        val at = epoch
        // With a password the dialog that asked for it stays, checking; without one, a plain read.
        ui.task = if (password == null) TotpTask.Working("Reading the file") else TotpTask.ImportPassword(checking = true)
        taskJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                val work = coroutineContext
                try {
                    AegisVault.read(bytes, password) { work.ensureActive() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                } finally {
                    password?.fill('\u0000')
                }
            }
            if (at != epoch) return@launch
            when (result) {
                is AegisReadResult.NeedsPassword -> ui.task = TotpTask.ImportPassword()
                is AegisReadResult.WrongPassword -> ui.task = TotpTask.ImportPassword(error = WRONG_PASSWORD)
                is AegisReadResult.Unsupported -> endImport(TotpTask.Done(IMPORT_TITLE, result.message))
                is AegisReadResult.Damaged -> endImport(TotpTask.Done(IMPORT_TITLE, result.message))
                null -> endImport(TotpTask.Done(IMPORT_TITLE, "The file can't be read\nPick an Aegis export, a .json file"))
                is AegisReadResult.Success -> {
                    // One write, which a Cancel tapped meanwhile doesn't cut short: the summary says what it did.
                    val imported = withContext(NonCancellable) {
                        withContext(disk) {
                            try {
                                runCatching { TotpText.importEntries(result.entries, result.skipped) { v.addAll(it) } }
                            } finally {
                                result.entries.forEach { it.secret.fill(0) }
                            }
                        }
                    }
                    if (at != epoch) return@launch
                    endImport(
                        imported.fold(
                            onSuccess = { TotpTask.Done("Imported from Aegis", it.headline, it.skippedRows) },
                            onFailure = { TotpTask.Done(IMPORT_TITLE, "The import failed\nNo account was added\nTry again") },
                        ),
                    )
                    reload()
                }
            }
        }
    }

    private fun endImport(done: TotpTask.Done) {
        importBytes?.fill(0)
        importBytes = null
        ui.task = done
    }

    /** After the export's unlock: the file, made in memory, then where to save it. */
    private fun makeExport() {
        val v = vault ?: return dropExport()
        val password = exportPassword
        exportPassword = null
        val at = epoch
        ui.task = TotpTask.Working("Making the export")
        taskJob = lifecycleScope.launch {
            val made = withContext(Dispatchers.Default) {
                val work = coroutineContext
                var entries: List<AegisEntry> = emptyList()
                try {
                    entries = v.list().map(TotpText::entry)
                    entries.size to (
                        if (password == null) AegisVault.writePlain(entries)
                        else AegisVault.writeEncrypted(entries, password, check = { work.ensureActive() })
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                } finally {
                    entries.forEach { it.secret.fill(0) }
                    password?.fill('\u0000')
                }
            }
            if (at != epoch) {
                made?.second?.fill(0)
                return@launch
            }
            if (made == null) {
                ui.task = TotpTask.Done(EXPORT_TITLE, "The export can't be made\nTry again")
                return@launch
            }
            ui.task = null
            exportCount = made.first
            exportBytes = made.second
            if (runCatching { createExport.launch(TotpText.exportName(LocalDate.now())) }.isFailure) {
                dropExport()
                ui.task = TotpTask.Done(EXPORT_TITLE, "No app can save files on this phone")
            }
        }
    }

    private fun writeExport(uri: Uri?) {
        val bytes = exportBytes
        exportBytes = null
        if (bytes == null) {
            // Locked while the place was picked: lockNow wiped the file.
            if (uri != null) ui.notify(LOCKED_DURING_PICK)
            return
        }
        if (uri == null) {
            bytes.fill(0)
            return
        }
        val count = exportCount
        lifecycleScope.launch {
            val saved = withContext(disk) {
                runCatching { contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
            }
            bytes.fill(0)
            ui.notify(if (saved) "Exported $count ${if (count == 1) "account" else "accounts"}" else "The export can't be saved\nPick another place")
        }
    }

    private fun dropExport() {
        exportPassword?.fill('\u0000')
        exportPassword = null
        exportBytes?.fill(0)
        exportBytes = null
        if (ui.task is TotpTask.Working) ui.task = null
    }

    /** What the screen asks for. */
    private val actions = object : TotpActions {
        override fun acceptBeta() {
            betaAccepted = true
            val at = System.currentTimeMillis()
            lifecycleScope.launch { withContext(disk) { runCatching { store.settings.acceptBeta(at) } } }
            decide()
        }

        override fun close() = this@TotpActivity.close()

        override fun openSecuritySettings() {
            val opened = runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }.isSuccess
            if (!opened) runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        override fun unlock() {
            if (TotpUnlock.isDeviceSecure(this@TotpActivity)) prompt(Purpose.OPEN)
            else ui.phase = TotpPhase.NoScreenLock
        }

        override fun startOver() {
            lockNow()
            ui.phase = TotpPhase.Locked(unlock = null)
            lifecycleScope.launch {
                withContext(disk) { store.startOver() }
                notUnlocked = 0
                ui.phase = TotpPhase.Locked()
                promptWhenShown = true
                maybePrompt()
            }
        }

        override fun copy(account: TotpAccount, code: String): Boolean {
            val copied = CodeClipboard.copy(this@TotpActivity, code)
            if (copied) {
                clipCode = code
                clipDueAt = SystemClock.elapsedRealtime() + CodeClipboard.CLEAR_AFTER_MS
                main.removeCallbacks(clearClip)
                main.postDelayed(clearClip, CodeClipboard.CLEAR_AFTER_MS)
            }
            return copied
        }

        override suspend fun add(account: TotpAccount): String? {
            val v = vault ?: return "The 2FA codes are locked\nUnlock, then try again"
            val at = epoch
            val problem = withContext(disk) {
                try {
                    v.add(account)
                    null
                } catch (e: TotpException) {
                    e.message.orEmpty()
                } catch (_: Exception) {
                    "The account wasn't added\nTry again"
                }
            }
            if (at == epoch) reload()
            return problem
        }

        override fun rename(account: TotpAccount, issuer: String, name: String) =
            change { it.rename(account.id, issuer, name) }

        override fun move(account: TotpAccount, by: Int) {
            val list = ui.accounts ?: return
            val from = list.indexOfFirst { it.id == account.id }
            val to = from + by
            if (from < 0 || to !in list.indices) return
            // At once on screen; the file follows.
            ui.accounts = list.toMutableList().apply { add(to, removeAt(from)) }
            change { it.move(account.id, to) }
        }

        override fun remove(account: TotpAccount) {
            ui.accounts = ui.accounts?.filterNot { it.id == account.id }
            change { it.remove(account.id) }
        }

        override fun restore(account: TotpAccount, index: Int) = change {
            it.add(account)
            it.move(account.id, index)
        }

        override fun setStyle(style: TotpListStyle) {
            ui.style = style
            lifecycleScope.launch { withContext(disk) { runCatching { store.settings.style = style } } }
        }

        override fun setHideCodes(hide: Boolean) {
            ui.hideCodes = hide
            lifecycleScope.launch { withContext(disk) { runCatching { store.settings.hideCodes = hide } } }
        }

        override fun importAegis() {
            if (runCatching { pickImport.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }.isFailure) {
                ui.notify("No app can open files on this phone")
            }
        }

        override fun importPassword(password: CharArray) = readVault(password)

        override fun export(password: CharArray?) {
            exportPassword?.fill('\u0000')
            exportPassword = password
            prompt(Purpose.EXPORT)
        }

        override fun dismissTask() {
            importBytes?.fill(0)
            importBytes = null
            ui.task = null
        }

        override fun cancelTask() {
            taskJob?.cancel()
            taskJob = null
            dropExport()
            dismissTask()
        }
    }

    private companion object {
        const val IMPORT_TITLE = "Import from Aegis"
        const val EXPORT_TITLE = "Export"
        const val LOCKED_DURING_PICK = "The 2FA codes locked while the file was picked\nTry again"

        /** A file larger than this isn't an Aegis export of 2FA accounts. */
        const val MAX_IMPORT_BYTES = 8 * 1024 * 1024
    }
}
