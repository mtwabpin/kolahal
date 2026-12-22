// LAST_UPDATED: [2026-12-22 Tue 13:52]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Wraps the vault key with a key that only works just after the user unlocked. [KeystoreWrapper]
 * does it with the Android Keystore; tests use a fake.
 */
interface KeyWrapper {
    /** [key] wrapped. Makes the wrapping key first when there is none. */
    fun wrap(key: ByteArray): ByteArray

    /** The key [wrapped] holds. */
    fun unwrap(wrapped: ByteArray): ByteArray

    /** Deletes the wrapping key. */
    fun reset()
}

/** The wrapping key is gone for good: the phone's screen lock was removed, which deletes or invalidates it. */
class KeyLostException(cause: Throwable? = null) : Exception("key lost", cause)

/** The wrapping key can't be used yet: the user hasn't unlocked within its time. */
class NotUnlockedException(cause: Throwable? = null) : Exception("not unlocked", cause)

/** Named files of the 2FA store. [FolderFiles] keeps them in a folder; tests keep them in memory. */
interface TotpFiles {
    /** The bytes last written to [name], or null when there are none. */
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
}

/**
 * [TotpFiles] in [dir]. A write never touches the old file until the new one is whole on disk:
 * 1. The bytes go to a file beside it (`name.new`), which is flushed and synced to the disk.
 * 2. That file is renamed over the old one, which swaps them in one step.
 * 3. The folder is synced, so the rename is on disk too. Where the platform can't open a folder
 *    to sync it, this step is skipped.
 *
 * So a crash, a power loss or a forced reboot at any point leaves either the old file or the new
 * one, never an empty or a cut-short one. A write that fails throws and leaves the old file as it was.
 */
class FolderFiles(private val dir: File) : TotpFiles {
    override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.exists() }?.readBytes()

    override fun write(name: String, bytes: ByteArray) {
        dir.mkdirs()
        val file = File(dir, name)
        val temp = File(dir, "$name.new")
        try {
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
        } catch (e: IOException) {
            temp.delete()
            throw e
        }
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("can't write $name")
        }
        syncFolder()
    }

    /** Syncs the folder, so a rename in it is on disk. Some platforms refuse to open a folder: then it does nothing. */
    private fun syncFolder() {
        runCatching { FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) } }
    }

    override fun delete(name: String) {
        File(dir, name).delete()
    }
}

/**
 * The 2FA accounts and the 2FA screen's own settings.
 *
 * How the accounts are kept:
 * - They are sealed together with AES-GCM under a vault key: 256 random bits made here.
 * - The vault key is stored only wrapped by a key in the Android Keystore ([KeystoreWrapper]). That
 *   key never leaves the Keystore, is the accounts' own (not the scripts' secrets'), and works only
 *   within 30 seconds of the user's unlock (a strong biometric, or the PIN, pattern or password).
 * - So [open] is called once, right after the unlock prompt succeeds. It unwraps the vault key and
 *   returns a [TotpVault] that holds it in memory while the screen is unlocked. [TotpVault.lock] wipes it.
 * - Removing the phone's screen lock deletes or invalidates the Keystore key for good: [open] then
 *   gives [Opening.KeyLost], and [startOver] deletes the accounts. With no accounts it makes a new key.
 * - The Keystore key isn't tied to the 2FA window's own prompt: it works within 30 seconds of any
 *   unlock, the phone's own lock screen included. So the window's prompt is what keeps the codes
 *   behind the unlock, and the Keystore keeps the files from being opened off the phone. That holds
 *   while no other code runs as Kolahal's app. `setUnlockedDeviceRequired`, or from Android 11 a key
 *   for each use, unlocked through the prompt's CryptoObject, would tie it closer.
 *
 * Where: everything is in its own folder in noBackupFilesDir ([open]). Android's cloud backup and its
 * transfer to a new phone never copy that folder, and Kolahal's own backups
 * ([com.mtwabpin.kolahal.data.FullBackup]) copy only preferences and database tables. So a new phone
 * never has the accounts, and the user adds them again there. A copy couldn't be opened there anyway,
 * as the Keystore key stays on the old phone. The settings ([settings]) are kept there too, unsealed:
 * they aren't secret, but they stay out of Kolahal's settings, scripts and backups.
 *
 * Nothing here logs an account, a secret or a key.
 */
class TotpStore(
    private val files: TotpFiles,
    private val wrapper: KeyWrapper,
    private val random: SecureRandom = SecureRandom(),
) {
    /** How [open] went. Each state but [Open] has a [message] in the log's form, for the screen to show. */
    sealed interface Opening {
        /** The accounts can be read and changed through [vault]. */
        class Open(val vault: TotpVault) : Opening

        /** The Keystore key is gone, and the accounts with it: the phone's screen lock was removed. Only [startOver] helps. */
        data object KeyLost : Opening

        /** The unlock is too old for the Keystore key: ask for it again, then [open] again. */
        data object NotUnlocked : Opening

        /** The accounts can't be opened for another reason: a damaged file, or a Keystore error. */
        data object Failed : Opening

        val message: String
            get() = when (this) {
                is Open -> ""
                KeyLost -> TotpStore.KEY_LOST
                NotUnlocked -> "The unlock timed out\nUnlock again to see the codes"
                Failed -> "The 2FA codes can't be opened\nTry again, or start over"
            }
    }

    /** The 2FA screen's settings. */
    val settings = TotpSettings(files)

    /**
     * Opens the accounts, right after the user unlocked. The first time, it makes the vault key, and
     * again when that key is lost with no account behind it. It never throws: what went wrong is the
     * state it returns.
     */
    fun open(): Opening = synchronized(LOCK) {
        try {
            val wrapped = files.read(KEY_FILE)
            val key = when {
                wrapped != null -> try {
                    wrapper.unwrap(wrapped)
                } catch (lost: KeyLostException) {
                    // With no accounts, nothing is lost: start with a new key.
                    if (hasAccounts()) throw lost
                    wrapper.reset()
                    newKey()
                }
                // Accounts without their key: nothing can open them.
                hasAccounts() -> return@synchronized Opening.Failed
                else -> newKey()
            }
            val vault = TotpVault(key, files, random)
            // A file the key doesn't open fails here, not at the first code.
            if (!vault.canRead()) {
                vault.lock()
                Opening.Failed
            } else Opening.Open(vault)
        } catch (_: KeyLostException) {
            Opening.KeyLost
        } catch (_: NotUnlockedException) {
            Opening.NotUnlocked
        } catch (_: Exception) {
            Opening.Failed
        }
    }

    /** Makes a vault key and stores it wrapped, over the one there was. */
    private fun newKey(): ByteArray = ByteArray(KEY_BYTES).also { k ->
        random.nextBytes(k)
        files.write(KEY_FILE, wrapper.wrap(k))
    }

    /**
     * Deletes every account, the vault key and the Keystore key, so the next [open] starts empty. The
     * settings stay. It never throws: a part that can't be deleted is left.
     */
    fun startOver(): Unit = synchronized(LOCK) {
        runCatching { files.delete(ACCOUNTS_FILE) }
        runCatching { files.delete(KEY_FILE) }
        runCatching { wrapper.reset() }
    }

    /** Whether any account was added, without opening them. The screen may say so before the unlock. */
    fun hasAccounts(): Boolean = synchronized(LOCK) { files.read(ACCOUNTS_FILE) != null }

    companion object {
        /** One lock for every store and vault: they share the one folder. */
        internal val LOCK = Any()

        /** The folder in noBackupFilesDir. */
        const val FOLDER = "totp"
        internal const val KEY_FILE = "vault-key"
        internal const val ACCOUNTS_FILE = "accounts"
        internal const val SETTINGS_FILE = "settings"
        internal const val KEY_BYTES = 32

        const val KEY_LOST = "These codes can't be opened any more\nThe phone's screen lock was removed\nStart over, then import an export if you have one"

        /** This app's store. */
        fun open(context: Context) =
            TotpStore(FolderFiles(File(context.noBackupFilesDir, FOLDER)), KeystoreWrapper(KeystoreWrapper.TOTP_ALIAS))
    }
}

/**
 * The accounts, opened: they are read and changed here, in the order they show in. It holds the vault
 * key until [lock], which wipes it. The screen calls [lock] when it locks ([TotpLock]), and makes a new
 * one with [TotpStore.open] after the next unlock. Every call reads the file again; nothing else is
 * kept in memory.
 *
 * A call after [lock] throws IllegalStateException. A write that fails throws what failed and leaves
 * the accounts as they were.
 *
 * [lock] zeroes the key and each read zeroes its decrypted bytes, but not every copy can be: the
 * cipher's key spec, the accounts' secrets ([TotpAccount.secret]) in the screen's state and the
 * strings of an Aegis file are dropped, not zeroed, and stay in memory until they are collected.
 * That is how the JVM works.
 */
class TotpVault internal constructor(
    private var key: ByteArray?,
    private val files: TotpFiles,
    private val random: SecureRandom,
) {
    val isLocked get() = key == null

    /** Wipes the vault key. The vault can't be used after. */
    fun lock(): Unit = synchronized(TotpStore.LOCK) {
        key?.fill(0)
        key = null
    }

    /** Every account, in order. */
    fun list(): List<TotpAccount> = synchronized(TotpStore.LOCK) { load() }

    /** The account with [id], or null. */
    fun get(id: String): TotpAccount? = list().firstOrNull { it.id == id }

    /**
     * Adds [account] at the end and returns it. A second one with the same id, or with the same
     * issuer, name and secret, is refused with a [TotpException], and so is one past [MAX_ACCOUNTS].
     */
    fun add(account: TotpAccount): TotpAccount {
        addAll(listOf(account)).refused.firstOrNull()?.let { throw TotpException(it.message) }
        return account
    }

    /** An account [addAll] left out, and why, in the log's form: [ALREADY_ADDED] or [FULL]. */
    class Refused(val account: TotpAccount, val message: String)

    /** What [addAll] did: the accounts [added], in order, and the ones [refused]. */
    class Added(val added: List<TotpAccount>, val refused: List<Refused>)

    /**
     * Adds [accounts] at the end, in order, in one write. Each is refused as [add] refuses it: one
     * with the id, or the issuer, name and secret, of an account already there or earlier in
     * [accounts], and one past [MAX_ACCOUNTS]. A write that fails throws, and none is added.
     */
    fun addAll(accounts: List<TotpAccount>): Added = synchronized(TotpStore.LOCK) {
        val all = load().toMutableList()
        val ids = all.mapTo(HashSet()) { it.id }
        val same = all.mapTo(HashSet()) { Same(it) }
        val added = ArrayList<TotpAccount>()
        val refused = ArrayList<Refused>()
        for (account in accounts) {
            val key = Same(account)
            when {
                account.id in ids || key in same -> refused += Refused(account, ALREADY_ADDED)
                all.size >= MAX_ACCOUNTS -> refused += Refused(account, FULL)
                else -> {
                    all += account
                    ids += account.id
                    same += key
                    added += account
                }
            }
        }
        if (added.isNotEmpty()) save(all)
        Added(added, refused)
    }

    /** An account as far as being the same one goes: its issuer, name and secret. */
    private class Same(private val account: TotpAccount) {
        override fun equals(other: Any?) = other is Same && account.issuer == other.account.issuer &&
            account.name == other.account.name && account.secret.contentEquals(other.account.secret)

        override fun hashCode() = 31 * (31 * account.issuer.hashCode() + account.name.hashCode()) + account.secret.contentHashCode()
    }

    /** Gives the account with [id] new names. False when there is no such account. */
    fun rename(id: String, issuer: String, name: String): Boolean = synchronized(TotpStore.LOCK) {
        val all = load()
        val index = all.indexOfFirst { it.id == id }
        if (index >= 0) save(all.toMutableList().apply { set(index, all[index].renamed(issuer, name)) })
        index >= 0
    }

    /** Removes the account with [id]. False when there is no such account. */
    fun remove(id: String): Boolean = synchronized(TotpStore.LOCK) {
        val all = load()
        val rest = all.filterNot { it.id == id }
        if (rest.size < all.size) {
            if (rest.isEmpty()) files.delete(TotpStore.ACCOUNTS_FILE) else save(rest)
        }
        rest.size < all.size
    }

    /** Moves the account with [id] to [index] in the order (kept within the list). False when there is no such account. */
    fun move(id: String, index: Int): Boolean = synchronized(TotpStore.LOCK) {
        val all = load().toMutableList()
        val from = all.indexOfFirst { it.id == id }
        if (from >= 0) {
            val account = all.removeAt(from)
            all.add(index.coerceIn(0, all.size), account)
            save(all)
        }
        from >= 0
    }

    /**
     * Puts the accounts in the order of [ids]. An account [ids] leaves out keeps its place after the
     * ones it names, and an id of no account is skipped.
     */
    fun reorder(ids: List<String>): Unit = synchronized(TotpStore.LOCK) {
        val all = load()
        val byId = all.associateBy { it.id }
        val named = ids.distinct().mapNotNull { byId[it] }
        val namedIds = named.map { it.id }.toSet()
        save(named + all.filterNot { it.id in namedIds })
    }

    /** Whether the accounts file, if there is one, opens with this key. */
    internal fun canRead(): Boolean = runCatching { load() }.isSuccess

    private fun load(): List<TotpAccount> {
        check(key != null) { "locked" }
        val sealed = files.read(TotpStore.ACCOUNTS_FILE) ?: return emptyList()
        val plain = open(sealed)
        try {
            return decode(plain)
        } finally {
            plain.fill(0)
        }
    }

    private fun save(accounts: List<TotpAccount>) {
        val plain = encode(accounts)
        try {
            files.write(TotpStore.ACCOUNTS_FILE, seal(plain))
        } finally {
            plain.fill(0)
        }
    }

    private fun cipher(mode: Int, iv: ByteArray): Cipher {
        val k = checkNotNull(key) { "locked" }
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(mode, SecretKeySpec(k, "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(AAD)
        }
    }

    private fun seal(plain: ByteArray): ByteArray {
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        return iv + cipher(Cipher.ENCRYPT_MODE, iv).doFinal(plain)
    }

    private fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > IV_BYTES) { "too short" }
        return cipher(Cipher.DECRYPT_MODE, sealed.copyOfRange(0, IV_BYTES)).doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    internal companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128

        /** Ties the sealed bytes to what they are, so another file sealed with the same key can't pass for them. */
        private val AAD = "kolahal-totp-accounts".toByteArray(Charsets.US_ASCII)

        /** The form [encode] writes. A later form gets a higher number. */
        private const val FORM = 1

        /**
         * The most accounts there can be. [add] refuses one more, [encode] won't write more, and
         * [decode] refuses a file with more, so a damaged file fails to read instead of asking for a
         * huge array. A secret has the same kind of limit, [TotpAccount.MAX_SECRET_BYTES]: what is
         * written can always be read back.
         */
        const val MAX_ACCOUNTS = 100_000

        const val ALREADY_ADDED = "This account is already added"
        const val FULL = "There are $MAX_ACCOUNTS accounts already\nRemove one to add another"

        /** [accounts] as bytes, in order. Throws when [decode] would refuse them, before anything is written. */
        fun encode(accounts: List<TotpAccount>): ByteArray {
            require(accounts.size <= MAX_ACCOUNTS) { "too many accounts: ${accounts.size}" }
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORM)
                out.writeInt(accounts.size)
                for (a in accounts) {
                    require(a.secret.size <= TotpAccount.MAX_SECRET_BYTES) { "secret too long" }
                    out.writeUTF(a.id)
                    out.writeUTF(a.issuer)
                    out.writeUTF(a.name)
                    out.writeUTF(a.algorithm.name)
                    out.writeInt(a.digits)
                    out.writeInt(a.period)
                    out.writeInt(a.secret.size)
                    out.write(a.secret)
                }
            }
            return bytes.toByteArray()
        }

        /** The accounts [encode] wrote. Throws on bytes it didn't write. */
        fun decode(bytes: ByteArray): List<TotpAccount> =
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                val form = input.readInt()
                require(form == FORM) { "unknown form $form" }
                val count = input.readInt()
                require(count in 0..MAX_ACCOUNTS) { "bad count $count" }
                List(count) {
                    val id = input.readUTF()
                    val issuer = input.readUTF()
                    val name = input.readUTF()
                    val algorithm = TotpAlgorithm.valueOf(input.readUTF())
                    val digits = input.readInt()
                    val period = input.readInt()
                    val size = input.readInt()
                    require(size in 0..TotpAccount.MAX_SECRET_BYTES) { "bad secret size $size" }
                    val secret = ByteArray(size).also { input.readFully(it) }
                    TotpAccount(id, issuer, name, secret, algorithm, digits, period)
                }
            }
    }
}

/** How the 2FA screen lists the codes. Whether they are hidden is [TotpSettings.hideCodes]. */
enum class TotpListStyle(val key: String) {
    /** The default. */
    ROWS("rows"),
    CARDS("cards");

    companion object {
        /** The style stored as [key]; [ROWS] for anything else, the old "hidden" style included. */
        fun of(key: String?): TotpListStyle = entries.firstOrNull { it.key == key } ?: ROWS
    }
}

/**
 * The 2FA screen's own settings, in the 2FA store's folder: never in Kolahal's settings (`config`,
 * `set`, Settings search), scripts or backups. They aren't secret, so they aren't sealed, and they
 * can be read before the unlock. A file that can't be read gives the defaults.
 */
class TotpSettings internal constructor(private val files: TotpFiles) {
    /** How the codes are listed. [TotpListStyle.ROWS] until set. */
    var style: TotpListStyle
        get() = TotpListStyle.of(read()[STYLE])
        set(value) = write(STYLE, value.key)

    /**
     * Whether codes show as dots until tapped, in either style. True until set, so a stored
     * `style=hidden`, a style of its own in early builds, reads as rows with the codes hidden.
     */
    var hideCodes: Boolean
        get() = read()[HIDE_CODES]?.toBooleanStrictOrNull() ?: true
        set(value) = write(HIDE_CODES, value.toString())

    /** When the beta notice was accepted (milliseconds since 1970), or null while it wasn't. */
    val betaAcceptedAt: Long?
        get() = read()[BETA]?.toLongOrNull()

    /** The beta notice was accepted at [epochMillis]. */
    fun acceptBeta(epochMillis: Long) = write(BETA, epochMillis.toString())

    private fun read(): Map<String, String> = synchronized(TotpStore.LOCK) {
        runCatching { files.read(TotpStore.SETTINGS_FILE)?.toString(Charsets.UTF_8) }.getOrNull().orEmpty()
            .lines().filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
    }

    private fun write(name: String, value: String): Unit = synchronized(TotpStore.LOCK) {
        val all = read() + (name to value)
        files.write(TotpStore.SETTINGS_FILE, all.entries.joinToString("") { "${it.key}=${it.value}\n" }.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val STYLE = "style"
        const val HIDE_CODES = "hide_codes"
        const val BETA = "beta"
    }
}
