// REVIEWED: no
package com.mtwabpin.kolahal.totp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The 2FA store's logic, with the Keystore's part faked ([FakeWrapper]): the accounts are sealed
 * with the vault key by real AES-GCM, the vault key is wrapped by the fake.
 */
class TotpStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class MemoryFiles : TotpFiles {
        val map = LinkedHashMap<String, ByteArray>()
        override fun read(name: String) = map[name]?.copyOf()
        override fun write(name: String, bytes: ByteArray) {
            map[name] = bytes.copyOf()
        }
        override fun delete(name: String) {
            map.remove(name)
        }
    }

    /**
     * Wraps by putting a mark in front of the key, as long as [generation] is the one it was made
     * with. [reset] starts a new generation, so what the old one wrapped is lost. [fail] makes the next
     * unwrap throw it. The last key unwrapped is kept, to see that a lock wipes it.
     */
    private class FakeWrapper : KeyWrapper {
        var generation = 0
        var resets = 0
        var fail: Exception? = null
        var lastUnwrapped: ByteArray? = null

        override fun wrap(key: ByteArray) = byteArrayOf(generation.toByte()) + key

        override fun unwrap(wrapped: ByteArray): ByteArray {
            fail?.let { throw it }
            if (wrapped[0].toInt() != generation) throw KeyLostException()
            return wrapped.copyOfRange(1, wrapped.size).also { lastUnwrapped = it }
        }

        override fun reset() {
            generation++
            resets++
        }
    }

    private val files = MemoryFiles()
    private val wrapper = FakeWrapper()
    private val store = TotpStore(files, wrapper)

    private val secret = "12345678901234567890".toByteArray(Charsets.US_ASCII)
    private fun account(id: String, name: String = "user$id", issuer: String = "Site") =
        TotpAccount(id, issuer, name, secret + id.toByteArray())

    private fun vault(): TotpVault {
        val opening = store.open()
        assertTrue("$opening", opening is TotpStore.Opening.Open)
        return (opening as TotpStore.Opening.Open).vault
    }

    @Test
    fun theFirstOpenMakesAVaultKey() {
        assertFalse(store.hasAccounts())
        val v = vault()
        assertEquals(emptyList<TotpAccount>(), v.list())
        val wrapped = files.map[TotpStore.KEY_FILE]
        assertNotNull(wrapped)
        assertEquals(TotpStore.KEY_BYTES + 1, wrapped!!.size)
        // No accounts yet: no accounts file.
        assertNull(files.map[TotpStore.ACCOUNTS_FILE])
    }

    @Test
    fun addListAndOrder() {
        val v = vault()
        v.add(account("a"))
        v.add(account("b"))
        v.add(account("c"))
        assertEquals(listOf("a", "b", "c"), v.list().map { it.id })
        assertTrue(store.hasAccounts())
        // A second vault opened after the next unlock reads the same.
        assertEquals(v.list(), vault().list())
        assertArrayEquals(secret + "b".toByteArray(), vault().get("b")!!.secret)
    }

    @Test
    fun theFileIsSealed() {
        vault().add(account("a", name = "alice@example.com"))
        val sealed = files.map[TotpStore.ACCOUNTS_FILE]!!
        val asText = sealed.toString(Charsets.ISO_8859_1)
        assertFalse("alice@example.com" in asText)
        assertFalse("12345678901234567890" in asText)
        assertFalse("Site" in asText)
    }

    @Test
    fun theSameAccountTwiceIsRefused() {
        val v = vault()
        v.add(account("a"))
        val e = assertThrows(TotpException::class.java) { v.add(account("a")) }
        assertEquals("This account is already added", e.message)
        // Another id with the same issuer, name and secret is the same account.
        assertThrows(TotpException::class.java) { v.add(TotpAccount("z", "Site", "usera", secret + "a".toByteArray())) }
        assertEquals(1, v.list().size)
    }

    @Test
    fun renameRemoveMoveReorder() {
        val v = vault()
        listOf("a", "b", "c", "d").forEach { v.add(account(it)) }

        assertTrue(v.rename("b", " New ", " bob "))
        assertEquals("New", v.get("b")!!.issuer)
        assertEquals("bob", v.get("b")!!.name)
        assertFalse(v.rename("x", "New", "bob"))

        assertTrue(v.move("d", 0))
        assertEquals(listOf("d", "a", "b", "c"), v.list().map { it.id })
        assertTrue(v.move("d", 99))
        assertEquals(listOf("a", "b", "c", "d"), v.list().map { it.id })
        assertFalse(v.move("x", 0))

        v.reorder(listOf("c", "x", "a", "c"))
        assertEquals(listOf("c", "a", "b", "d"), v.list().map { it.id })

        assertTrue(v.remove("a"))
        assertFalse(v.remove("a"))
        assertEquals(listOf("c", "b", "d"), v.list().map { it.id })
    }

    @Test
    fun removingTheLastAccountRemovesTheFile() {
        val v = vault()
        v.add(account("a"))
        v.remove("a")
        assertNull(files.map[TotpStore.ACCOUNTS_FILE])
        assertFalse(store.hasAccounts())
    }

    @Test
    fun aRenameIsCheckedLikeANewAccount() {
        val v = vault()
        v.add(account("a"))
        assertThrows(TotpException::class.java) { v.rename("a", "", "") }
        assertEquals("usera", v.get("a")!!.name)
    }

    @Test
    fun lockWipesTheKey() {
        val v = vault()
        v.add(account("a"))
        val key = wrapper.lastUnwrapped
        // The first open made the key, so it was never unwrapped. Open again to have one unwrapped.
        val second = vault()
        val unwrapped = wrapper.lastUnwrapped!!
        assertNull(key)
        assertTrue(unwrapped.any { it.toInt() != 0 })
        second.lock()
        assertTrue(second.isLocked)
        assertTrue(unwrapped.all { it.toInt() == 0 })
        assertThrows(IllegalStateException::class.java) { second.list() }
        assertThrows(IllegalStateException::class.java) { second.add(account("b")) }
        // The accounts are still there for the next unlock.
        assertEquals(listOf("a"), vault().list().map { it.id })
    }

    @Test
    fun aRemovedScreenLockIsItsOwnState() {
        vault().add(account("a"))
        // Removing the screen lock deletes or invalidates the Keystore key.
        wrapper.generation++
        val opening = store.open()
        assertEquals(TotpStore.Opening.KeyLost, opening)
        assertEquals(
            "These codes can't be opened any more\nThe phone's screen lock was removed\nStart over, then import an export if you have one",
            opening.message,
        )
        // Nothing was written over.
        assertTrue(store.hasAccounts())
    }

    /** With no accounts, never added or all removed, a removed screen lock loses nothing: the store opens, with a new key. */
    @Test
    fun aRemovedScreenLockWithNoAccountsMakesANewKey() {
        vault()
        wrapper.generation++
        assertEquals(emptyList<TotpAccount>(), vault().list())
        assertEquals(1, wrapper.resets)

        val v = vault()
        v.add(account("a"))
        v.remove("a")
        wrapper.generation++
        assertEquals(emptyList<TotpAccount>(), vault().list())
        // The new key keeps: an account added is there after the next unlock.
        vault().add(account("b"))
        assertEquals(listOf("b"), vault().list().map { it.id })
    }

    @Test
    fun startOverDeletesTheAccountsAndKeepsTheSettings() {
        vault().add(account("a"))
        store.settings.style = TotpListStyle.CARDS
        wrapper.generation++
        assertEquals(TotpStore.Opening.KeyLost, store.open())

        store.startOver()
        assertEquals(1, wrapper.resets)
        assertFalse(store.hasAccounts())
        assertNull(files.map[TotpStore.KEY_FILE])
        assertEquals(TotpListStyle.CARDS, store.settings.style)
        // A new start works.
        val v = vault()
        assertEquals(emptyList<TotpAccount>(), v.list())
        v.add(account("b"))
        assertEquals(listOf("b"), vault().list().map { it.id })
    }

    @Test
    fun anUnlockTooOldIsItsOwnState() {
        vault().add(account("a"))
        wrapper.fail = NotUnlockedException()
        assertEquals(TotpStore.Opening.NotUnlocked, store.open())
        assertEquals("The unlock timed out\nUnlock again to see the codes", store.open().message)
        wrapper.fail = null
        assertEquals(listOf("a"), vault().list().map { it.id })
    }

    @Test
    fun otherFailuresNeverThrow() {
        vault().add(account("a"))
        wrapper.fail = IllegalStateException("keystore")
        assertEquals(TotpStore.Opening.Failed, store.open())
        wrapper.fail = null

        // A damaged accounts file.
        files.map[TotpStore.ACCOUNTS_FILE] = ByteArray(40) { 7 }
        assertEquals(TotpStore.Opening.Failed, store.open())
        assertEquals("The 2FA codes can't be opened\nTry again, or start over", store.open().message)

        // Accounts without their vault key.
        files.map.remove(TotpStore.KEY_FILE)
        assertEquals(TotpStore.Opening.Failed, store.open())
        assertTrue(store.hasAccounts())
    }

    @Test
    fun theFormRoundTrips() {
        val accounts = listOf(
            TotpAccount("1", "", "only a name", secret),
            TotpAccount("2", "Café ☕", "", secret + secret, TotpAlgorithm.SHA512, 8, 60),
        )
        assertEquals(accounts, TotpVault.decode(TotpVault.encode(accounts)))
        assertEquals(emptyList<TotpAccount>(), TotpVault.decode(TotpVault.encode(emptyList())))
        assertThrows(Exception::class.java) { TotpVault.decode(byteArrayOf(0, 0, 0, 9)) }
    }

    /**
     * The accounts file as phones have it, byte for byte. The accounts are in no backup, so a version that can't read
     * this file loses them. A new form gets a number of its own, and its own bytes here, and these are read all the same.
     */
    @Test
    fun theStoredFileIsReadByEveryVersion() {
        val accounts = listOf(
            TotpAccount("1", "Site", "user@example.com", secret),
            TotpAccount("2", "Café ☕", "", secret, TotpAlgorithm.SHA256, 8, 60),
        )
        // Form 1 and two accounts; each is its id, issuer, name, algorithm, digits, period and secret.
        val form1 = "0000000100000002" +
            "000131000453697465001075736572406578616d706c652e636f6d000453484131000000060000001e000000143132333435363738393031323334353637383930" +
            "0001320009436166c3a920e2989500000006534841323536000000080000003c000000143132333435363738393031323334353637383930"
        assertEquals(accounts, TotpVault.decode(form1.hexToByteArray()))

        // The same bytes sealed, with the bytes 0 to 31 as the vault key: the IV, what it seals, the tag.
        val sealed = "a0a1a2a3a4a5a6a7a8a9aaab" +
            "e6187c2c45cb02bd6264b6d30329a9aa15ac4965e1d2302cf97647eb0fc7102fb1192affab711b7c6e9c04c80f7a83f9591b464876e1284d756b3d69" +
            "9c49b581868fb15a0692dcd9c4e2fe2a8fc78fdbabc8028427590c7aee7538c9f9db7fa1b9842bab0bae8f9ba2db065091b9df1b10655799e60cab0d" +
            "1dfcea918262ca74f5f2d0ce4a4da40a40009e65d104dfa848"
        files.map[TotpStore.ACCOUNTS_FILE] = sealed.hexToByteArray()
        assertEquals(accounts, TotpVault(ByteArray(TotpStore.KEY_BYTES) { it.toByte() }, files, java.security.SecureRandom()).list())
    }

    /** Whatever an account can hold is read back: the longest secret and names, and the most accounts. */
    @Test
    fun theLimitsMatchOnTheWayInAndOut() {
        val longest = TotpAccount(
            "x".repeat(36), "i".repeat(TotpAccount.MAX_NAME), "ü".repeat(TotpAccount.MAX_NAME),
            ByteArray(TotpAccount.MAX_SECRET_BYTES) { it.toByte() }, TotpAlgorithm.SHA512, 8, Int.MAX_VALUE,
        )
        assertEquals(listOf(longest), TotpVault.decode(TotpVault.encode(listOf(longest))))
        val v = vault()
        v.add(longest)
        assertEquals(listOf(longest), vault().list())

        val most = List(TotpVault.MAX_ACCOUNTS) { account("a") }
        assertEquals(TotpVault.MAX_ACCOUNTS, TotpVault.decode(TotpVault.encode(most)).size)
        // One more can't be written, so it is never written to fail on reading.
        assertThrows(IllegalArgumentException::class.java) { TotpVault.encode(most + longest) }
    }

    /** The vault refuses an account past [TotpVault.MAX_ACCOUNTS], and the file stays as it was. */
    @Test
    fun theAccountCap() {
        val v = vault()
        v.add(account("a"))
        val full = List(TotpVault.MAX_ACCOUNTS) { account("a") }
        files.map[TotpStore.ACCOUNTS_FILE] = seal(TotpVault.encode(full))
        val before = files.map[TotpStore.ACCOUNTS_FILE]!!.copyOf()
        val e = assertThrows(TotpException::class.java) { v.add(account("b")) }
        assertEquals("There are 100000 accounts already\nRemove one to add another", e.message)
        assertArrayEquals(before, files.map[TotpStore.ACCOUNTS_FILE])
        assertEquals(TotpVault.MAX_ACCOUNTS, v.list().size)
        // One fewer, and it is added.
        files.map[TotpStore.ACCOUNTS_FILE] = seal(TotpVault.encode(full.drop(1)))
        v.add(account("b"))
        assertEquals(TotpVault.MAX_ACCOUNTS, v.list().size)
    }

    /**
     * [TotpVault.addAll] adds in one write: what is new goes in, in order, and each account already
     * there, twice in the batch or past the cap is refused with its reason.
     */
    @Test
    fun addAllAddsInOneWrite() {
        val v = vault()
        v.add(account("a"))
        val writes = CountingFiles(files)
        val counted = TotpVault(files.map[TotpStore.KEY_FILE]!!.let { it.copyOfRange(1, it.size) }, writes, java.security.SecureRandom())
        val result = counted.addAll(listOf(account("b"), account("a"), account("c"), account("b"), TotpAccount("z", "Site", "userc", secret + "c".toByteArray())))
        assertEquals(1, writes.writes)
        assertEquals(listOf("b", "c"), result.added.map { it.id })
        assertEquals(listOf("a", "b", "z"), result.refused.map { it.account.id })
        assertEquals(List(3) { "This account is already added" }, result.refused.map { it.message })
        assertEquals(listOf("a", "b", "c"), v.list().map { it.id })

        // Nothing new: nothing is written.
        counted.addAll(listOf(account("a")))
        assertEquals(1, writes.writes)

        // Past the cap: the rest is refused, and what fits is added.
        files.map[TotpStore.ACCOUNTS_FILE] = seal(TotpVault.encode(List(TotpVault.MAX_ACCOUNTS - 1) { account("a") }))
        val last = v.addAll(listOf(account("d"), account("e")))
        assertEquals(listOf("d"), last.added.map { it.id })
        assertEquals(listOf("e"), last.refused.map { it.account.id })
        assertEquals(TotpVault.FULL, last.refused.single().message)
        assertEquals(TotpVault.MAX_ACCOUNTS, v.list().size)
    }

    private class CountingFiles(private val inner: TotpFiles) : TotpFiles by inner {
        var writes = 0
        override fun write(name: String, bytes: ByteArray) {
            writes++
            inner.write(name, bytes)
        }
    }

    /** [plain] sealed as the vault seals the accounts file, with the key the fake wrapped. */
    private fun seal(plain: ByteArray): ByteArray {
        val key = files.map[TotpStore.KEY_FILE]!!.let { it.copyOfRange(1, it.size) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.GCMParameterSpec(128, iv))
        cipher.updateAAD("kolahal-totp-accounts".toByteArray(Charsets.US_ASCII))
        return iv + cipher.doFinal(plain)
    }

    @Test
    fun settingsDefaultsAndChanges() {
        assertEquals(TotpListStyle.ROWS, store.settings.style)
        assertTrue(store.settings.hideCodes)
        assertNull(store.settings.betaAcceptedAt)
        store.settings.style = TotpListStyle.CARDS
        store.settings.hideCodes = false
        store.settings.acceptBeta(1_765_000_000_000L)
        // Another store over the same files reads them back.
        val again = TotpStore(files, wrapper).settings
        assertEquals(TotpListStyle.CARDS, again.style)
        assertFalse(again.hideCodes)
        assertEquals(1_765_000_000_000L, again.betaAcceptedAt)
        // A value it doesn't know gives the default.
        files.map[TotpStore.SETTINGS_FILE] = "style=grid\nhide_codes=maybe\nbeta=soon\n".toByteArray()
        assertEquals(TotpListStyle.ROWS, again.style)
        assertTrue(again.hideCodes)
        assertNull(again.betaAcceptedAt)
        assertEquals(listOf("rows", "cards"), TotpListStyle.entries.map { it.key })
    }

    /** The old hidden style reads as rows with the codes hidden, and either can then change on its own. */
    @Test
    fun theHiddenStyleReadsAsRowsWithCodesHidden() {
        files.map[TotpStore.SETTINGS_FILE] = "style=hidden\nbeta=1765000000000\n".toByteArray()
        val settings = store.settings
        assertEquals(TotpListStyle.ROWS, settings.style)
        assertTrue(settings.hideCodes)
        settings.style = TotpListStyle.CARDS
        assertTrue(settings.hideCodes)
        settings.hideCodes = false
        assertEquals(TotpListStyle.CARDS, settings.style)
        assertFalse(settings.hideCodes)
        assertEquals(1_765_000_000_000L, settings.betaAcceptedAt)
    }

    @Test
    fun folderFiles() {
        val dir = folder.newFolder("totp")
        val f = FolderFiles(dir)
        assertNull(f.read("x"))
        f.write("x", byteArrayOf(1, 2))
        f.write("x", byteArrayOf(3))
        assertArrayEquals(byteArrayOf(3), f.read("x"))
        assertFalse(java.io.File(dir, "x.new").exists())
        f.delete("x")
        assertNull(f.read("x"))
        // The folder is made when it isn't there.
        val inner = FolderFiles(java.io.File(dir, "inner"))
        inner.write("y", byteArrayOf(4))
        assertArrayEquals(byteArrayOf(4), inner.read("y"))
    }

    /**
     * A write goes through `name.new`, so the old file is whole until the new one takes its place.
     * What the JVM can show: a failed write leaves the old file, and a leftover `name.new` from a
     * write cut short is written over, not added to. The sync to the disk itself can't be seen here.
     */
    @Test
    fun folderFilesKeepTheOldFileUntilTheNewOneIsWhole() {
        val dir = folder.newFolder("durable")
        val f = FolderFiles(dir)
        f.write("x", byteArrayOf(1, 2, 3))

        // A write cut short left a longer temp file behind.
        java.io.File(dir, "x.new").writeBytes(ByteArray(100) { 9 })
        f.write("x", byteArrayOf(4))
        assertArrayEquals(byteArrayOf(4), f.read("x"))
        assertFalse(java.io.File(dir, "x.new").exists())

        // The temp file can't be written (a folder is in its place): the write throws, the old file stays.
        java.io.File(dir, "x.new").mkdir()
        assertThrows(java.io.IOException::class.java) { f.write("x", byteArrayOf(5, 6)) }
        assertArrayEquals(byteArrayOf(4), f.read("x"))
    }

    @Test
    fun aStoreOverRealFiles() {
        val store = TotpStore(FolderFiles(folder.newFolder("real")), FakeWrapper())
        val v = (store.open() as TotpStore.Opening.Open).vault
        v.add(account("a"))
        assertEquals(listOf("a"), (store.open() as TotpStore.Opening.Open).vault.list().map { it.id })
    }
}
