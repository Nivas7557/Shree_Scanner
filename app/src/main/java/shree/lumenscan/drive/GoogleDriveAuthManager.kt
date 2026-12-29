package shree.lumenscan.drive

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.provider.Settings
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.AccountPicker
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.resume

/**
 * Outcome of a Google Drive OAuth2 authentication or authorization step.
 */
sealed class DriveAuthResult {
    data class Authorized(
        val accessToken: String,
        val accountInfo: DriveAccountInfo
    ) : DriveAuthResult()

    data class NeedsResolution(
        val intentSender: IntentSender
    ) : DriveAuthResult()

    data class NeedsConsentIntent(
        val consentIntent: Intent,
        val email: String
    ) : DriveAuthResult()

    data object Cancelled : DriveAuthResult()

    data class Failed(
        val message: String,
        val isOAuthConfigError: Boolean = false
    ) : DriveAuthResult()
}

/**
 * Clean Google Drive OAuth2 manager built on Play Services Identity Authorization API,
 * native Android Account Picker + [GoogleAuthUtil] fallback, and manual OAuth token validation.
 *
 * Uses only the least-privilege, non-sensitive `drive.file` scope so LumenScan accesses solely
 * the files and folders it creates or opens in the user's Google Drive.
 */
class GoogleDriveAuthManager(
    context: Context,
    private val scopes: List<Scope> = DEFAULT_SCOPES
) {
    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val OAUTH2_SCOPE_STRING = "oauth2:$SCOPE_DRIVE_FILE"
        val DEFAULT_SCOPES: List<Scope> = listOf(Scope(SCOPE_DRIVE_FILE))
    }

    private val appContext: Context = context.applicationContext

    fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(scopes)
            .build()

    fun checkPlayServicesError(): String? {
        val status = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)

        return when (status) {
            ConnectionResult.SUCCESS -> null
            ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED ->
                "Update Google Play Services on your phone to sign in to Google Drive."
            ConnectionResult.SERVICE_DISABLED ->
                "Google Play Services is disabled. Enable it in Android Settings to use Google Drive."
            ConnectionResult.SERVICE_MISSING ->
                "Google Play Services is not available on this device. Use an OAuth access token or MEGA Cloud."
            ConnectionResult.SERVICE_INVALID ->
                "Google Play Services verification failed on this device. Try MEGA Cloud or a manual token."
            else -> null
        }
    }

    fun buildChooseGoogleAccountIntent(): Intent {
        val options = AccountPicker.AccountChooserOptions.Builder()
            .setAllowableAccountsTypes(listOf("com.google"))
            .setAlwaysShowAccountPicker(true)
            .build()
        return AccountPicker.newChooseAccountIntent(options)
    }

    fun buildAddGoogleAccountIntent(): Intent =
        Intent(Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
        }

    /**
     * Initiates 1-tap Play Services OAuth2 authorization for Google Drive.
     */
    suspend fun requestAuthorization(activity: Activity): DriveAuthResult {
        checkPlayServicesError()?.let { return DriveAuthResult.Failed(it) }

        val authRes = try {
            suspendCancellableCoroutine<AuthorizationResult> { cont ->
                Identity.getAuthorizationClient(activity)
                    .authorize(buildAuthorizationRequest())
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resumeWith(Result.failure(err))
                    }
                    .addOnCanceledListener {
                        if (cont.isActive) cont.cancel()
                    }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            return failureResult(t)
        }

        val pendingIntent = authRes.pendingIntent
        if (authRes.hasResolution() && pendingIntent != null) {
            return DriveAuthResult.NeedsResolution(pendingIntent.intentSender)
        }

        val token = authRes.accessToken
        if (token.isNullOrBlank()) {
            return DriveAuthResult.Failed("Google Play Services did not return a sign-in prompt or access token.")
        }

        return verifyTokenAndBuildResult(token = token, fallbackEmail = "Google Drive Account")
    }

    /**
     * Completes Play Services OAuth2 authorization after the system consent [IntentSender] finishes.
     */
    suspend fun handleAuthorizationIntent(
        activity: Activity,
        resultCode: Int,
        data: Intent?
    ): DriveAuthResult {
        if (data == null) return DriveAuthResult.Cancelled

        val authRes = try {
            Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            return if (resultCode == Activity.RESULT_CANCELED) {
                DriveAuthResult.Cancelled
            } else {
                failureResult(t)
            }
        }

        val token = authRes.accessToken
        if (token.isNullOrBlank()) {
            return if (resultCode != Activity.RESULT_OK) {
                DriveAuthResult.Cancelled
            } else {
                DriveAuthResult.Failed("No access token returned after Google authorization.")
            }
        }

        return verifyTokenAndBuildResult(token = token, fallbackEmail = "Google Drive Account")
    }

    /**
     * Authorizes a specific on-device Google account via [GoogleAuthUtil.getToken].
     * Automatically clears and retries once if a cached token turns out to be expired (HTTP 401).
     */
    suspend fun authorizeWithEmail(email: String): DriveAuthResult = withContext<DriveAuthResult>(Dispatchers.IO) {
        checkPlayServicesError()?.let { return@withContext DriveAuthResult.Failed(it) }

        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@") || cleanEmail.length < 5) {
            return@withContext DriveAuthResult.Failed("Enter a valid Google email address.")
        }

        val account = Account(cleanEmail, "com.google")
        var retriedAfterClear = false
        var finalResult: DriveAuthResult? = null
        while (finalResult == null) {
            try {
                val token = GoogleAuthUtil.getToken(appContext, account, OAUTH2_SCOPE_STRING)
                if (token.isNullOrBlank()) {
                    finalResult = DriveAuthResult.Failed("Google did not return an access token for $cleanEmail.")
                    break
                }
                val verified = verifyTokenAndBuildResult(token = token, fallbackEmail = cleanEmail)
                if (verified is DriveAuthResult.Failed &&
                    !retriedAfterClear &&
                    verified.message.contains("expired", ignoreCase = true)
                ) {
                    retriedAfterClear = true
                    runCatching { GoogleAuthUtil.clearToken(appContext, token) }
                    continue
                }
                finalResult = verified
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: UserRecoverableAuthException) {
                val intent = e.intent
                finalResult = if (intent != null) {
                    DriveAuthResult.NeedsConsentIntent(consentIntent = intent, email = cleanEmail)
                } else {
                    DriveAuthResult.Failed("Unable to open Google consent screen for $cleanEmail.")
                }
            } catch (t: Throwable) {
                finalResult = failureResult(t, emailHint = cleanEmail)
            }
        }
        finalResult ?: DriveAuthResult.Failed("Google Drive sign-in failed. Please try again.")
    }

    /**
     * Validates a manually supplied OAuth 2.0 access token against Google Drive `/about`.
     */
    suspend fun authorizeWithAccessToken(rawToken: String): DriveAuthResult = withContext(Dispatchers.IO) {
        val cleanToken = rawToken.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
        if (cleanToken.isBlank()) {
            return@withContext DriveAuthResult.Failed("Paste a valid OAuth 2.0 access token.")
        }
        try {
            val info = GoogleDriveService.fetchAccountInfo(cleanToken)
            DriveAuthResult.Authorized(accessToken = cleanToken, accountInfo = info)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: GoogleDriveService.AuthExpiredException) {
            DriveAuthResult.Failed("Access token is invalid or expired. Generate a fresh token with drive.file scope.")
        } catch (e: GoogleDriveService.DriveApiException) {
            if (e.httpCode == 403) {
                DriveAuthResult.Failed(
                    "Google Drive API denied this token (HTTP 403). Confirm drive.file scope and that Drive API is enabled.",
                    isOAuthConfigError = true
                )
            } else {
                DriveAuthResult.Failed("Google Drive rejected this token (HTTP ${e.httpCode}).")
            }
        } catch (t: Throwable) {
            failureResult(t)
        }
    }

    suspend fun silentRefresh(email: String, staleToken: String? = null): String? =
        GoogleDriveService.silentRefreshToken(
            context = appContext,
            email = email,
            staleToken = staleToken
        )

    suspend fun signOut(currentToken: String?) = withContext(Dispatchers.IO) {
        if (!currentToken.isNullOrBlank()) {
            runCatching { GoogleAuthUtil.clearToken(appContext, currentToken) }
        }
    }

    fun formatError(t: Throwable, emailHint: String? = null): Pair<String, Boolean> {
        val raw = t.localizedMessage.orEmpty()
        val isOAuthConfig = raw.contains("unregistered", ignoreCase = true) ||
            raw.contains("api_console", ignoreCase = true) ||
            raw.contains("apiconsole", ignoreCase = true) ||
            raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            raw.contains("SHA-1", ignoreCase = true) ||
            raw.contains("10:", ignoreCase = false)

        if (t is UnknownHostException) {
            return "No internet connection. Connect to Wi-Fi or mobile data and try again." to false
        }
        if (t is SocketTimeoutException) {
            return "Google sign-in timed out. Check your connection and try again." to false
        }
        if (t is IOException) {
            return "Network error while contacting Google. Please check your internet connection." to false
        }

        if (t is ApiException) {
            return when (t.statusCode) {
                CommonStatusCodes.CANCELED, 12501 ->
                    "Google Drive sign-in was cancelled." to false
                12502 ->
                    "Google sign-in is already in progress. Wait a moment and try again." to false
                CommonStatusCodes.NETWORK_ERROR ->
                    "Network error while signing in to Google Drive. Check your internet connection." to false
                CommonStatusCodes.INVALID_ACCOUNT ->
                    "Selected Google account is unavailable. Choose another account or add it in Android Settings." to false
                CommonStatusCodes.DEVELOPER_ERROR, 28444, CommonStatusCodes.INTERNAL_ERROR ->
                    "Google Drive OAuth is not registered for this app's package name and signing key (error ${t.statusCode}). Use MEGA Cloud or a manual OAuth token." to true
                12500 ->
                    "Google sign-in failed (error 12500). Check that Google Drive API and OAuth consent screen are configured for this build." to true
                else ->
                    if (isOAuthConfig) {
                        "Google Drive OAuth is not configured for this build (error ${t.statusCode}). Use MEGA Cloud or a manual OAuth token." to true
                    } else {
                        "Google Drive sign-in failed (error ${t.statusCode}). Please try again." to false
                    }
            }
        }

        if (t is GoogleAuthException) {
            return when {
                isOAuthConfig ->
                    "Google Drive OAuth is not registered for this app's package name and signing key. Use MEGA Cloud or a manual OAuth token." to true
                raw.contains("Unknown", ignoreCase = true) ||
                    raw.contains("not found", ignoreCase = true) ||
                    raw.contains("account", ignoreCase = true) -> {
                    val acct = emailHint?.let { "\"$it\"" } ?: "that account"
                    "Android could not verify $acct directly. Tap \"Choose Account on Phone\" to select it cleanly." to false
                }
                else ->
                    "Google rejected the Drive authorization request. Check your Google account and try again." to false
            }
        }

        if (isOAuthConfig) {
            return "Google Drive OAuth is not registered for this app's package name and signing key. Use MEGA Cloud or a manual OAuth token." to true
        }
        return "Google Drive sign-in failed. Please try again." to false
    }

    private suspend fun verifyTokenAndBuildResult(
        token: String,
        fallbackEmail: String
    ): DriveAuthResult = try {
        val info = GoogleDriveService.fetchAccountInfo(token)
        DriveAuthResult.Authorized(accessToken = token, accountInfo = info)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: GoogleDriveService.AuthExpiredException) {
        DriveAuthResult.Failed("Google authorization token expired before connecting. Please sign in again.")
    } catch (e: GoogleDriveService.DriveApiException) {
        when (e.httpCode) {
            403 -> DriveAuthResult.Failed(
                "Google Drive API access was denied (HTTP 403). Make sure Drive API is enabled and your account is permitted on the OAuth consent screen.",
                isOAuthConfigError = true
            )
            else -> DriveAuthResult.Failed("Google Drive verification failed (HTTP ${e.httpCode}). Please try again.")
        }
    } catch (t: Throwable) {
        // Keep the valid token if only the optional /about metadata call hit a transient network hiccup
        if (t is IOException) {
            DriveAuthResult.Authorized(
                accessToken = token,
                accountInfo = DriveAccountInfo(email = fallbackEmail)
            )
        } else {
            failureResult(t, emailHint = fallbackEmail)
        }
    }

    private fun failureResult(t: Throwable, emailHint: String? = null): DriveAuthResult {
        if (t is ApiException && (t.statusCode == CommonStatusCodes.CANCELED || t.statusCode == 12501)) {
            return DriveAuthResult.Cancelled
        }
        val (message, isConfigErr) = formatError(t, emailHint = emailHint)
        return DriveAuthResult.Failed(message = message, isOAuthConfigError = isConfigErr)
    }
}
