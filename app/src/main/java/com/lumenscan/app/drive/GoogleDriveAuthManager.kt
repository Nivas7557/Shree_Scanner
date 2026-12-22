package com.lumenscan.app.drive

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.provider.Settings
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.AccountPicker
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Outcome of a Google Drive Play Services OAuth2 authentication or authorization step.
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
 * Handles Google Drive OAuth2 sign-in, native Account Picker fallback, consent resolution,
 * silent token refresh, and token cleanup using Google Play Services Auth.
 *
 * Uses the least-privilege, non-sensitive `drive.file` scope so users authorize access strictly
 * to files and folders created or opened by this app in their personal Google Drive storage.
 */
class GoogleDriveAuthManager(
    private val context: Context,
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

    /**
     * Checks whether Google Play Services is installed and up-to-date on this device.
     */
    fun checkPlayServicesError(): String? {
        val status = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        return when (status) {
            ConnectionResult.SUCCESS -> null
            ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED ->
                "Please update Google Play Services on your phone to sign in to Google Drive."
            ConnectionResult.SERVICE_DISABLED ->
                "Google Play Services is disabled on this device. Enable it in Settings to use Google Drive."
            ConnectionResult.SERVICE_MISSING ->
                "Google Play Services is not installed on this device. You can still sign in with an OAuth Access Token or use MEGA Cloud."
            else -> null
        }
    }

    /**
     * Builds the native Android Google Account Picker intent (zero dangerous permissions required).
     * Selecting an account through this picker grants Android 11+ account visibility so
     * [authorizeWithEmail] can fetch an OAuth token cleanly.
     */
    fun buildChooseGoogleAccountIntent(): Intent {
        val options = AccountPicker.AccountChooserOptions.Builder()
            .setAllowableAccountsTypes(listOf("com.google"))
            .setAlwaysShowAccountPicker(true)
            .build()
        return AccountPicker.newChooseAccountIntent(options)
    }

    /**
     * Initiates 1-tap Play Services OAuth2 authorization for Google Drive.
     * Returns [DriveAuthResult.Authorized] immediately if consent was previously granted,
     * or [DriveAuthResult.NeedsResolution] with an [IntentSender] to launch the system consent UI.
     */
    suspend fun requestAuthorization(activity: Activity): DriveAuthResult {
        checkPlayServicesError()?.let { return DriveAuthResult.Failed(it) }

        val authRes = try {
            suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(activity)
                    .authorize(buildAuthorizationRequest())
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(Result.success(result))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
                    .addOnCanceledListener {
                        if (cont.isActive) cont.cancel()
                    }
            }.getOrThrow()
        } catch (t: Throwable) {
            return failureResult(t)
        }

        val pendingIntent = authRes.pendingIntent
        if (authRes.hasResolution() && pendingIntent != null) {
            return DriveAuthResult.NeedsResolution(pendingIntent.intentSender)
        }

        val token = authRes.accessToken
        if (!token.isNullOrBlank()) {
            val info = runCatching { GoogleDriveService.fetchAccountInfo(token) }
                .getOrDefault(DriveAccountInfo(email = "Google Drive Account"))
            return DriveAuthResult.Authorized(accessToken = token, accountInfo = info)
        }

        return DriveAuthResult.Failed("Google Play Services did not return a sign-in prompt or access token.")
    }

    /**
     * Completes Play Services OAuth2 authorization after the [IntentSender] consent sheet finishes.
     */
    suspend fun handleAuthorizationIntent(
        activity: Activity,
        resultCode: Int,
        data: Intent?
    ): DriveAuthResult {
        if (resultCode == Activity.RESULT_CANCELED && data == null) {
            return DriveAuthResult.Cancelled
        }
        if (data == null) {
            return DriveAuthResult.Cancelled
        }
        return try {
            val authRes = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = authRes.accessToken
            if (!token.isNullOrBlank()) {
                val info = runCatching { GoogleDriveService.fetchAccountInfo(token) }
                    .getOrDefault(DriveAccountInfo(email = "Google Drive Account"))
                DriveAuthResult.Authorized(accessToken = token, accountInfo = info)
            } else if (resultCode != Activity.RESULT_OK) {
                DriveAuthResult.Cancelled
            } else {
                DriveAuthResult.Failed("No access token returned after authorization.")
            }
        } catch (t: Throwable) {
            if (resultCode == Activity.RESULT_CANCELED) {
                DriveAuthResult.Cancelled
            } else {
                failureResult(t)
            }
        }
    }

    /**
     * Authorizes a specific on-device Google account email via [GoogleAuthUtil.getToken].
     * Works best after choosing the account via [buildChooseGoogleAccountIntent] (which grants
     * Android 11+ account visibility automatically).
     */
    suspend fun authorizeWithEmail(email: String): DriveAuthResult = withContext(Dispatchers.IO) {
        checkPlayServicesError()?.let { return@withContext DriveAuthResult.Failed(it) }

        val trimmed = email.trim()
        if (!trimmed.contains("@") || trimmed.length < 5) {
            return@withContext DriveAuthResult.Failed("Enter a valid Google email address.")
        }
        try {
            val account = Account(trimmed, "com.google")
            val token = GoogleAuthUtil.getToken(appContext, account, OAUTH2_SCOPE_STRING)
            if (token.isNullOrBlank()) {
                return@withContext DriveAuthResult.Failed("Google did not return an access token for $trimmed.")
            }
            val info = runCatching { GoogleDriveService.fetchAccountInfo(token) }
                .getOrDefault(DriveAccountInfo(email = trimmed))
            DriveAuthResult.Authorized(accessToken = token, accountInfo = info)
        } catch (e: UserRecoverableAuthException) {
            val intent = e.intent
            if (intent != null) {
                DriveAuthResult.NeedsConsentIntent(consentIntent = intent, email = trimmed)
            } else {
                DriveAuthResult.Failed("Unable to open Google consent screen for $trimmed.")
            }
        } catch (t: Throwable) {
            val raw = t.localizedMessage.orEmpty()
            val isUnregistered = raw.contains("unregistered", ignoreCase = true) ||
                raw.contains("api_console", ignoreCase = true) ||
                raw.contains("apiconsole", ignoreCase = true) ||
                raw.contains("DEVELOPER_ERROR", ignoreCase = true)
            when {
                isUnregistered ->
                    DriveAuthResult.Failed(
                        message = "Google Cloud Setup Required: This APK's package (${appContext.packageName}) & SHA-1 must be added as an Android OAuth Client in Google Cloud Console. Copy the SHA-1 below or use MEGA Cloud.",
                        isOAuthConfigError = true
                    )
                raw.contains("Unknown", ignoreCase = true) ||
                    raw.contains("account", ignoreCase = true) ||
                    raw.contains("not found", ignoreCase = true) ->
                    DriveAuthResult.Failed(
                        "Android couldn't verify \"$trimmed\" directly. Tap \"Choose Account on Phone\" to select your Google account cleanly, or check that it is signed in under Android Settings → Accounts."
                    )
                else -> failureResult(t)
            }
        }
    }

    /**
     * Validates a manually supplied OAuth2 access token against the Google Drive `/about` endpoint.
     */
    suspend fun authorizeWithAccessToken(rawToken: String): DriveAuthResult = withContext(Dispatchers.IO) {
        val cleanToken = rawToken.trim().removePrefix("Bearer ").trim()
        if (cleanToken.isBlank()) {
            return@withContext DriveAuthResult.Failed("Paste a valid OAuth 2.0 access token.")
        }
        try {
            val info = GoogleDriveService.fetchAccountInfo(cleanToken)
            DriveAuthResult.Authorized(accessToken = cleanToken, accountInfo = info)
        } catch (_: GoogleDriveService.AuthExpiredException) {
            DriveAuthResult.Failed("Access token is invalid or expired. Generate a fresh OAuth 2.0 token with drive.file scope.")
        } catch (t: Throwable) {
            DriveAuthResult.Failed(t.localizedMessage ?: "Could not verify OAuth access token.")
        }
    }

    /**
     * Silently invalidates a stale token and requests a fresh OAuth2 access token for a previously
     * authorized account email without interrupting the user. Returns null if interactive consent is needed.
     */
    suspend fun silentRefresh(email: String, staleToken: String? = null): String? =
        GoogleDriveService.silentRefreshToken(
            context = appContext,
            email = email,
            staleToken = staleToken
        )

    /**
     * Clears any cached Play Services OAuth2 access token on sign-out.
     */
    suspend fun signOut(currentToken: String?) = withContext(Dispatchers.IO) {
        if (!currentToken.isNullOrBlank()) {
            runCatching { GoogleAuthUtil.clearToken(appContext, currentToken) }
        }
    }

    /**
     * Builds an Android Settings intent to add a Google account on the device.
     */
    fun buildAddGoogleAccountIntent(): Intent =
        Intent(Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
        }

    /**
     * Returns this installed APK's signing certificate SHA-1 fingerprint for OAuth console setup.
     */
    fun getSigningSha1(): String? = GoogleDriveService.getAppSigningSha1(appContext)

    /**
     * Maps Play Services [ApiException] and OAuth exceptions into actionable user-facing messages.
     */
    fun formatError(t: Throwable): Pair<String, Boolean> {
        val raw = t.localizedMessage.orEmpty()
        val isUnregistered = raw.contains("unregistered", ignoreCase = true) ||
            raw.contains("api_console", ignoreCase = true) ||
            raw.contains("apiconsole", ignoreCase = true) ||
            raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            raw.contains("10: ", ignoreCase = true)
        if (t is ApiException) {
            return when {
                t.statusCode == 8 || isUnregistered ->
                    "Google Drive Setup Required: Package ${appContext.packageName} & SHA-1 must be registered in Google Cloud Console (Error 8 / UnregisteredOnApiConsole). Copy details below." to true
                t.statusCode == 10 || t.statusCode == 28444 ->
                    "Google Drive Setup Required: Android OAuth Client ID is not registered for package ${appContext.packageName} + SHA-1 (Error ${t.statusCode}). Copy details below." to true
                t.statusCode == 16 ->
                    "Google Drive sign-in was cancelled." to false
                t.statusCode == 7 ->
                    "Network error while signing in to Google Drive. Check your internet connection." to false
                else ->
                    "Google Drive sign-in failed (Error ${t.statusCode}): ${raw.ifBlank { "Unknown error" }}" to false
            }
        }
        val isConfig = isUnregistered ||
            raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            raw.contains("SHA-1", ignoreCase = true)
        val msg = if (isUnregistered) {
            "Google Drive Setup Required: Package ${appContext.packageName} & SHA-1 must be added in Google Cloud Console as an Android OAuth Client. See guide below."
        } else {
            raw.ifBlank { "Google Drive sign-in failed." }
        }
        return msg to isConfig
    }

    private fun failureResult(t: Throwable): DriveAuthResult {
        if (t is ApiException && t.statusCode == 16) {
            return DriveAuthResult.Cancelled
        }
        val (message, isConfigErr) = formatError(t)
        return DriveAuthResult.Failed(message = message, isOAuthConfigError = isConfigErr)
    }
}
