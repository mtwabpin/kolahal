// LAST_UPDATED: [2026-12-09 Wed 02:44]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps the 2FA vault key with an AES-256-GCM key in the Android Keystore, under [alias]. The key
 * never leaves the Keystore, and works only within [VALID_SECONDS] of the user's unlock: a strong
 * biometric, or the PIN, pattern or password. A new fingerprint doesn't invalidate it; removing the
 * screen lock does, for good ([KeyLostException]).
 *
 * Any unlock counts, the phone's own lock screen included, not only the 2FA window's prompt: the
 * prompt is what keeps the codes behind the unlock ([TotpStore]).
 *
 * The wrapped bytes are the 12-byte IV, then the key with its tag.
 */
class KeystoreWrapper(private val alias: String) : KeyWrapper {

    override fun wrap(key: ByteArray): ByteArray = mapped {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, existing() ?: create())
        } catch (_: KeyPermanentlyInvalidatedException) {
            // A key left from before the screen lock was removed. A new vault key is being made, so
            // nothing sealed with it is lost: make a new one.
            reset()
            cipher.init(Cipher.ENCRYPT_MODE, create())
        }
        cipher.iv + cipher.doFinal(key)
    }

    override fun unwrap(wrapped: ByteArray): ByteArray = mapped {
        require(wrapped.size > IV_BYTES) { "too short" }
        // The wrapped key is there but its Keystore key isn't: the screen lock was removed.
        val key = existing() ?: throw KeyLostException()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, wrapped, 0, IV_BYTES))
        cipher.doFinal(wrapped, IV_BYTES, wrapped.size - IV_BYTES)
    }

    override fun reset() {
        synchronized(KeystoreWrapper::class.java) {
            keyStore().deleteEntry(alias)
        }
    }

    /** [block], with the Keystore's errors about the user's unlock turned into [KeyLostException] and [NotUnlockedException]. */
    private inline fun <T> mapped(block: () -> T): T = try {
        block()
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw KeyLostException(e)
    } catch (e: UserNotAuthenticatedException) {
        throw NotUnlockedException(e)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existing(): SecretKey? = synchronized(KeystoreWrapper::class.java) {
        keyStore().getKey(alias, null) as? SecretKey
    }

    /** Makes the key. It fails when the phone has no screen lock. */
    private fun create(): SecretKey = synchronized(KeystoreWrapper::class.java) {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(
                VALID_SECONDS,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            spec.setUserAuthenticationValidityDurationSeconds(VALID_SECONDS)
        }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec.build())
            generateKey()
        }
    }

    companion object {
        /** The 2FA vault's key: its own, not the scripts' secrets' (`kolahal-script-secrets`). */
        const val TOTP_ALIAS = "kolahal-totp"

        /** How long after the user's unlock the key works, in seconds. */
        const val VALID_SECONDS = 30

        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
