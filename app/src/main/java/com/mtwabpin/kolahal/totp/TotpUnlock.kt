// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Asks for the phone's screen lock before the 2FA screen shows codes, with Android's own prompt: a
 * fingerprint or face (strong biometrics), or the PIN, pattern or password.
 * - Android 11 and newer: BiometricPrompt with strong biometrics or the screen lock.
 * - Android 10: BiometricPrompt with the screen lock allowed.
 * - Android 9: its BiometricPrompt can't take the screen lock, so Android's screen-lock confirmation
 *   opens instead (PIN, pattern or password only).
 *
 * Right after [Result.Unlocked], the screen calls [TotpStore.open] once: the Keystore key that opens
 * the accounts works only within 30 seconds of the unlock.
 *
 * [unlock] does all of it and calls back. On Android 9 it registers for the confirmation's result
 * while it runs, so a result that comes back to a new Activity (after a rotation) is lost, and the
 * screen stays locked until asked again. A screen that wants to keep it registers its own launcher in
 * onCreate instead: [usesCredentialScreen], [credentialIntent], [credentialResult].
 *
 * BiometricPrompt needs the USE_BIOMETRIC permission in the manifest.
 */
object TotpUnlock {

    /** How a prompt ended. */
    sealed interface Result {
        /** The screen lock was confirmed. */
        data object Unlocked : Result

        /** The user closed the prompt, or Android did (the screen went away). */
        data object Cancelled : Result

        /** The prompt can't be used now: too many tries, no screen lock, no hardware. [message] is Android's. */
        data class Failed(val code: Int, val message: String) : Result
    }

    /**
     * Whether the phone has a screen lock (PIN, pattern or password). Without one the screen shows no
     * codes and says that 2FA codes need a screen lock.
     */
    fun isDeviceSecure(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /**
     * Shows the prompt over [activity], and calls [done] once, on the main thread, with how it ended.
     * Returns what cancels it: call it when the screen stops.
     */
    fun unlock(activity: ComponentActivity, title: String, subtitle: String? = null, done: (Result) -> Unit): () -> Unit =
        if (usesCredentialScreen) confirmCredential(activity, title, subtitle, done)
        else prompt(activity, title, subtitle, done)

    /** True on Android 9, where the unlock is Android's screen-lock confirmation, an Activity result. */
    val usesCredentialScreen get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    /**
     * Android 9: the screen-lock confirmation to launch for a result. Null when there is no screen lock.
     * Hand the result's code to [credentialResult].
     */
    fun credentialIntent(context: Context, title: String, subtitle: String? = null): Intent? {
        @Suppress("DEPRECATION")
        return context.getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(title, subtitle)
    }

    /** How the screen-lock confirmation ended, from its result code. */
    fun credentialResult(resultCode: Int): Result =
        if (resultCode == Activity.RESULT_OK) Result.Unlocked else Result.Cancelled

    /**
     * Android 10 and newer: shows BiometricPrompt over [activity], and calls [done] once, on the main
     * thread. Returns what cancels it.
     */
    fun prompt(activity: Activity, title: String, subtitle: String? = null, done: (Result) -> Unit): () -> Unit {
        // Android 9's BiometricPrompt can't take the screen lock: [credentialIntent] is its way.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            done(Result.Failed(0, "Android 9 unlocks with credentialIntent"))
            return {}
        }
        val builder = BiometricPrompt.Builder(activity).setTitle(title)
        if (subtitle != null) builder.setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        val cancel = CancellationSignal()
        var ended = false
        val end = { result: Result ->
            if (!ended) {
                ended = true
                done(result)
            }
        }
        builder.build().authenticate(cancel, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = end(Result.Unlocked)

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = end(
                when (errorCode) {
                    BiometricPrompt.BIOMETRIC_ERROR_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> Result.Cancelled
                    else -> Result.Failed(errorCode, errString?.toString().orEmpty())
                }
            )

            // A finger that didn't match: the prompt says so and stays open.
            override fun onAuthenticationFailed() = Unit
        })
        return { if (!ended) cancel.cancel() }
    }

    /** Android 9: the screen-lock confirmation, through the Activity's result registry. */
    private fun confirmCredential(activity: ComponentActivity, title: String, subtitle: String?, done: (Result) -> Unit): () -> Unit {
        val intent = credentialIntent(activity, title, subtitle)
        if (intent == null) {
            done(Result.Failed(BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL, "No screen lock is set"))
            return {}
        }
        lateinit var launcher: ActivityResultLauncher<Intent>
        launcher = activity.activityResultRegistry.register(
            "kolahal-totp-unlock-${requests++}",
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            launcher.unregister()
            done(credentialResult(result.resultCode))
        }
        launcher.launch(intent)
        // The confirmation is another app's screen: it can't be closed from here. Going back closes it.
        return {}
    }

    /** Makes each request's key in the registry its own. */
    private var requests = 0
}
