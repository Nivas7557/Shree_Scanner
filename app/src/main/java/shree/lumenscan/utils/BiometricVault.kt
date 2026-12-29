package shree.lumenscan.utils

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Zero-dependency native Android biometric + device PIN/pattern authenticator
 * for optional protection of the ⭐ Important documents tab.
 */
object BiometricVault {

    fun isDeviceSecured(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isDeviceSecure == true
    }

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        if (!isDeviceSecured(context)) {
            onFailure("Set a phone PIN, pattern, or fingerprint in Android Settings first")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val builder = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }

            val prompt = builder.build()
            val cancelSignal = CancellationSignal()
            val executor = ContextCompat.getMainExecutor(context)

            prompt.authenticate(
                cancelSignal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onFailure(errString.toString().ifBlank { "Authentication failed" })
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // System prompt stays open for retry
                    }
                }
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            val fm = context.getSystemService(Context.FINGERPRINT_SERVICE) as? android.hardware.fingerprint.FingerprintManager
            @Suppress("DEPRECATION")
            val hasBiometrics = fm?.isHardwareDetected == true && fm.hasEnrolledFingerprints()
            if (!hasBiometrics) {
                onFailure("Android 9 vault requires an enrolled fingerprint. Enroll one in Android Settings or update to Android 10+.")
                return
            }
            val executor = ContextCompat.getMainExecutor(context)
            val cancelSignal = CancellationSignal()
            val prompt = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton("Cancel", executor) { _, _ -> }
                .build()
            prompt.authenticate(
                cancelSignal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onFailure(errString.toString().ifBlank { "Authentication failed" })
                        }
                    }
                }
            )
        } else {
            onFailure("Biometric vault requires Android 9 or newer")
        }
    }
}
