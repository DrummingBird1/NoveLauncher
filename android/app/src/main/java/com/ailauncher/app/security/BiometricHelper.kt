package com.ailauncher.app.security

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ailauncher.app.R

/**
 * Wraps AndroidX Biometric for fingerprint, face and (v20) the phone's own PIN, pattern or
 * password, which is the way back in for someone who forgot a code set here.
 */
class BiometricHelper(
    private val context: Context,
) {
    /** A fingerprint or a face is set up and can be used now. */
    fun canUseBiometrics(): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG or BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    /** The phone has a PIN, pattern or password of its own. */
    fun hasPhoneLock(): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /**
     * Shows the system prompt. With [allowPhoneLock] it also takes the phone's own lock, and
     * then has no Cancel button of ours: Android allows one or the other. [onFailed] gets a
     * message to show, or null when the user just closed the prompt.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        allowPhoneLock: Boolean = false,
        onSuccess: () -> Unit,
        onFailed: (String?) -> Unit,
    ) {
        val callback =
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence,
                ) {
                    onFailed(errString.toString().takeUnless { errorCode in CLOSED_BY_USER })
                }

                // A finger that didn't match: the prompt says so itself and stays open.
                override fun onAuthenticationFailed() = Unit
            }

        val prompt =
            BiometricPrompt.PromptInfo
                .Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
        if (allowPhoneLock) {
            // Not BIOMETRIC_STRONG: together with the phone's lock it isn't supported on Android 9 and 10.
            prompt.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        } else {
            prompt
                .setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK)
                .setNegativeButtonText(activity.getString(R.string.action_cancel))
        }
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(prompt.build())
    }

    private companion object {
        val CLOSED_BY_USER =
            setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED)
    }
}
