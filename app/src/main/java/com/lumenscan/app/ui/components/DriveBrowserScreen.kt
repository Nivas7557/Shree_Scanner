package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.drive.DriveAccountInfo
import com.lumenscan.app.drive.GoogleDriveService
import com.lumenscan.app.drive.MegaCloudService
import com.lumenscan.app.drive.MegaFileNode
import com.lumenscan.app.drive.MegaQuotaInfo
import com.lumenscan.app.drive.MegaSession
import com.lumenscan.app.model.CloudProvider
import com.lumenscan.app.model.DriveFileItem
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class DriveAuthMode {
    AUTOMATIC,
    MANUAL
}

private val MegaCrimson = Color(0xFFD9272E)

/**
 * Direct Google Drive sign-in panel (Primary 1-tap Play Services sign-in using free public-ready `drive.file` scope,
 * optional manual email/token sign-in, and automatic SHA-1 diagnostics when Error 8 / 10 / 28444 occurs).
 */
@Composable
fun DriveConnectPanel(
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    onConnectAutomatic: () -> Unit,
    onConnectManualEmail: (String) -> Unit,
    onConnectManualToken: (String) -> Unit,
    onAddDeviceAccount: () -> Unit,
    onOpenSystemDrivePicker: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPickDeviceAccount: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(DriveAuthMode.AUTOMATIC) }
    var manualEmail by remember { mutableStateOf("") }
    var manualToken by remember { mutableStateOf("") }
    var showManualSetupGuide by remember { mutableStateOf(false) }
    val appSha1 = remember { GoogleDriveService.getAppSigningSha1(context) ?: "0A:81:39:5F:2A:57:C3:98:C1:5C:BB:F5:87:FB:92:44:7B:1C:B7:FC" }

    val isConfigErrorDetected = remember(authError) {
        val msg = authError.orEmpty()
        msg.contains("unregistered", ignoreCase = true) ||
            msg.contains("api_console", ignoreCase = true) ||
            msg.contains("apiconsole", ignoreCase = true) ||
            msg.contains("Error 8", ignoreCase = true) ||
            msg.contains("Error 10", ignoreCase = true) ||
            msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            msg.contains("28444") ||
            msg.contains("SHA-1", ignoreCase = true) ||
            msg.contains("Google Cloud Setup", ignoreCase = true) ||
            msg.contains("Setup Required", ignoreCase = true)
    }
    val needsOAuthRegistrationHelp = showManualSetupGuide || isConfigErrorDetected

    GlossPanel(darkTheme = darkTheme, modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(LumenSky.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Cloud,
                    contentDescription = null,
                    tint = LumenSky,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "Direct Google Drive",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = "Connect your Google account directly to sync your private LumenScan folder with silent auto-refresh.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            ) {
                FilterChip(
                    selected = mode == DriveAuthMode.AUTOMATIC,
                    onClick = { mode = DriveAuthMode.AUTOMATIC },
                    label = { Text("1-Tap Sign In") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
                FilterChip(
                    selected = mode == DriveAuthMode.MANUAL,
                    onClick = { mode = DriveAuthMode.MANUAL },
                    label = { Text("Email / Token") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
            }

            if (mode == DriveAuthMode.AUTOMATIC) {
                Button(
                    enabled = !authBusy,
                    onClick = onConnectAutomatic,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (authBusy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(" Connect Google Drive", color = Color.White)
                    }
                }
                if (onPickDeviceAccount != null) {
                    OutlinedButton(
                        enabled = !authBusy,
                        onClick = onPickDeviceAccount,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Text("  Choose Google Account on Phone")
                    }
                }
            } else {
                OutlinedTextField(
                    value = manualEmail,
                    onValueChange = { manualEmail = it },
                    label = { Text("Google Account Email") },
                    placeholder = { Text("name@gmail.com") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!authBusy && manualEmail.trim().contains("@")) {
                                onConnectManualEmail(manualEmail.trim())
                            }
                        }
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !authBusy && manualEmail.trim().contains("@"),
                        onClick = { onConnectManualEmail(manualEmail.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Connect Email", color = Color.White, maxLines = 1)
                    }
                    OutlinedButton(
                        enabled = !authBusy,
                        onClick = onAddDeviceAccount
                    ) {
                        Icon(
                            Icons.Default.PersonAdd,
                            contentDescription = "Add Google account to phone",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                OutlinedTextField(
                    value = manualToken,
                    onValueChange = { manualToken = it },
                    label = { Text("OAuth 2.0 Access Token (Optional)") },
                    placeholder = { Text("ya29.a0...") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!authBusy && manualToken.trim().length > 12) {
                                onConnectManualToken(manualToken.trim())
                            }
                        }
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    enabled = !authBusy && manualToken.trim().length > 12,
                    onClick = { onConnectManualToken(manualToken.trim()) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (authBusy) "Verifying token…" else "Connect with Access Token")
                }
            }

            if (!authError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LumenRose.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LumenRose.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = LumenRose,
                            modifier = Modifier.size(18.dp).padding(top = 1.dp)
                        )
                        Text(
                            text = authError,
                            color = LumenRose,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (needsOAuthRegistrationHelp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (darkTheme) Color(0xFF0F172A) else Color(0xFFF1F5F9)
                        )
                        .border(1.dp, LumenSky.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Google Cloud Console 1-Time Setup (Android OAuth Client):",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = LumenSky
                    )
                    Text(
                        text = "1. Enable 'Google Drive API' in Google Cloud Console.\n" +
                            "2. OAuth Consent Screen → Add scope 'drive.file' (Free).\n" +
                            "3. Credentials → Create 'OAuth client ID' → Application type 'Android'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Package Name Row with Copy
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Package Name:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = context.packageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = LumenSky
                            )
                        }
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Package Name", context.packageName))
                            onCopyFeedback("Copied package name: ${context.packageName}")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Package Name", tint = LumenSky, modifier = Modifier.size(18.dp))
                        }
                    }

                    // SHA-1 Fingerprint Row with Copy
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Installed APK SHA-1 Fingerprint:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = appSha1,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = LumenSky,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("LumenScan SHA-1", appSha1))
                            onCopyFeedback("Copied APK SHA-1 fingerprint")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy SHA-1", tint = LumenSky, modifier = Modifier.size(18.dp))
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/apis/credentials"))
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }.onFailure {
                                onCopyFeedback("Open console.cloud.google.com in browser")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Open Google Cloud Console Credentials")
                    }

                    Text(
                        text = "Tip: Don't want to set up Google Cloud? Switch to MEGA Cloud below (20 GB Free with zero setup) or share scans to Google Drive via Phone File Picker!",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                TextButton(
                    onClick = { showManualSetupGuide = true }
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = LumenSky)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Google Cloud Setup Guide & SHA-1 Keys", color = LumenSky, fontSize = 12.sp)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 2.dp))

            TextButton(onClick = onOpenSystemDrivePicker) {
                Icon(
                    Icons.Default.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text("  Or import once via Phone File Picker")
            }
        }
    }
}

/**
 * Direct End-to-End Encrypted MEGA Cloud sign-in panel (Zero Console / Zero SHA-1 setup — works immediately for every user).
 */
@Composable
fun MegaConnectPanel(
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    mfaRequired: Boolean,
    onConnectMega: (email: String, password: String, mfaCode: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var mfaCode by remember { mutableStateOf("") }

    GlossPanel(darkTheme = darkTheme, modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MegaCrimson.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "M",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = MegaCrimson
                )
            }
            Text(
                text = "Direct MEGA Cloud",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = "20 GB free end-to-end encrypted storage. Works directly for every user with zero external setup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val canConnect = !authBusy && email.trim().contains("@") && password.isNotEmpty() &&
                (!mfaRequired || mfaCode.length >= 6)

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("MEGA Account Email") },
                placeholder = { Text("you@example.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("MEGA Password") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password"
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (mfaRequired) ImeAction.Next else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canConnect) {
                            onConnectMega(email.trim(), password, mfaCode.takeIf { it.isNotBlank() })
                        }
                    }
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (mfaRequired) {
                OutlinedTextField(
                    value = mfaCode,
                    onValueChange = { raw -> mfaCode = raw.filter { it.isDigit() }.take(8) },
                    label = { Text("2FA Authenticator Code") },
                    placeholder = { Text("6-digit code") },
                    leadingIcon = { Icon(Icons.Default.Security, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canConnect) {
                                onConnectMega(email.trim(), password, mfaCode.takeIf { it.isNotBlank() })
                            }
                        }
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                enabled = canConnect,
                onClick = {
                    onConnectMega(email.trim(), password, mfaCode.takeIf { it.isNotBlank() })
                },
                colors = ButtonDefaults.buttonColors(containerColor = MegaCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (authBusy) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("  Decrypting Vault…", color = Color.White)
                } else {
                    Text(if (mfaRequired) "Verify 2FA & Connect MEGA" else "Connect MEGA Drive", color = Color.White)
                }
            }

            if (!authError.isNullOrBlank()) {
                Text(
                    text = authError,
                    color = LumenRose,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Your password is never stored — only an Android Keystore AES-256 encrypted session key is saved on device.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Unified Multi-Cloud Hub screen supporting Direct Google Drive and Direct MEGA Cloud side by side.
 */
@Composable
fun DriveBrowserScreen(
    accessToken: String?,
    accountInfo: DriveAccountInfo?,
    megaSession: MegaSession?,
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    megaAuthBusy: Boolean,
    megaAuthError: String?,
    megaMfaRequired: Boolean,
    initialProvider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    onConnectAutomatic: () -> Unit,
    onConnectManualEmail: (String) -> Unit,
    onConnectManualToken: (String) -> Unit,
    onAddDeviceAccount: () -> Unit,
    onConnectMega: (String, String, String?) -> Unit,
    onSignOutMega: () -> Unit,
    onMegaSessionExpired: () -> Unit,
    onOpenSystemDrivePicker: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onSignOut: () -> Unit,
    onTokenExpired: () -> Unit,
    onImportBitmaps: (String, List<Bitmap>) -> Unit,
    onRestoreBackupZipFile: (File, String) -> Unit = { _, _ -> },
    onPickDeviceAccount: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gloss = LocalGlossPalette.current

    var selectedProvider by remember(initialProvider) { mutableStateOf(initialProvider) }

    // Google Drive browser state
    var gFolderOnly by remember { mutableStateOf(true) }
    var gFolderId by remember { mutableStateOf<String?>(null) }
    var gSearchQuery by remember { mutableStateOf("") }
    var gFiles by remember { mutableStateOf<List<DriveFileItem>>(emptyList()) }
    var gLoading by remember { mutableStateOf(false) }
    var gErrorMsg by remember { mutableStateOf<String?>(null) }

    // MEGA Cloud browser state
    var mFolderOnly by remember { mutableStateOf(true) }
    var mSearchQuery by remember { mutableStateOf("") }
    var mNodes by remember { mutableStateOf<List<MegaFileNode>>(emptyList()) }
    var mQuota by remember { mutableStateOf<MegaQuotaInfo?>(null) }
    var mLoading by remember { mutableStateOf(false) }
    var shreddingCloudFile by remember { mutableStateOf<Pair<Bitmap, () -> Unit>?>(null) }
    var mErrorMsg by remember { mutableStateOf<String?>(null) }

    // Shared in-app preview, restore backup, & delete dialogs
    var previewFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var previewBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewLoading by remember { mutableStateOf(false) }
    var deletingFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var restoringDriveBackup by remember { mutableStateOf<DriveFileItem?>(null) }
    var restoringMegaBackup by remember { mutableStateOf<MegaFileNode?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }

    fun refreshGoogleDrive() {
        val token = accessToken ?: return
        scope.launch {
            gLoading = true
            gErrorMsg = null
            try {
                if (gFolderOnly && gFolderId == null) {
                    gFolderId = GoogleDriveService.ensureLumenScanFolder(token)
                }
                gFiles = GoogleDriveService.listFiles(token, gFolderOnly, gFolderId, gSearchQuery)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: GoogleDriveService.AuthExpiredException) {
                onTokenExpired()
            } catch (e: Exception) {
                gErrorMsg = e.message ?: "Failed to load Google Drive files."
            } finally {
                gLoading = false
            }
        }
    }

    fun refreshMegaCloud() {
        val session = megaSession ?: return
        scope.launch {
            mLoading = true
            mErrorMsg = null
            try {
                val snap = MegaCloudService.fetchCloudSnapshot(session, mFolderOnly, mSearchQuery)
                mNodes = snap.files
                if (mQuota == null) {
                    mQuota = MegaCloudService.fetchQuota(session)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: MegaCloudService.MegaSessionExpiredException) {
                onMegaSessionExpired()
            } catch (e: Exception) {
                mErrorMsg = e.message ?: "Failed to load MEGA Cloud files."
            } finally {
                mLoading = false
            }
        }
    }

    LaunchedEffect(accessToken, gFolderOnly) {
        if (accessToken != null) {
            refreshGoogleDrive()
        } else {
            gFiles = emptyList()
            gFolderId = null
        }
    }

    LaunchedEffect(megaSession, mFolderOnly) {
        if (megaSession != null) {
            refreshMegaCloud()
        } else {
            mNodes = emptyList()
            mQuota = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (selectedProvider == CloudProvider.GOOGLE_DRIVE) {
            if (accessToken == null) {
                // Centered, keyboard-aware Sign-In card
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    DriveConnectPanel(
                        darkTheme = darkTheme,
                        authBusy = authBusy,
                        authError = authError,
                        onConnectAutomatic = onConnectAutomatic,
                        onConnectManualEmail = onConnectManualEmail,
                        onConnectManualToken = onConnectManualToken,
                        onAddDeviceAccount = onAddDeviceAccount,
                        onOpenSystemDrivePicker = onOpenSystemDrivePicker,
                        onCopyFeedback = onCopyFeedback,
                        onPickDeviceAccount = onPickDeviceAccount
                    )
                }
            } else {
                // Compact passive account status header at top
                GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = LumenEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = accountInfo?.email ?: "Google Drive Connected",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = LumenSky,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = onSignOut) {
                            Text("Sign out")
                        }
                    }
                }

                val activeGError = gErrorMsg
                if (activeGError != null) {
                    Text(activeGError, color = LumenRose, style = MaterialTheme.typography.bodySmall)
                }

                if (gLoading && gFiles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = LumenSky)
                    }
                } else if (gFiles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No uploaded scans or backups in Google Drive yet.\nUpload any PDF or Backup ZIP to see it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(gFiles, key = { it.id }) { file ->
                            CloudFileRowCard(
                                file = file,
                                darkTheme = darkTheme,
                                accent = LumenSky,
                                restoreBusy = restoreBusy,
                                onView = {
                                    previewFile = file
                                    previewBitmaps = emptyList()
                                    previewLoading = true
                                    scope.launch {
                                        try {
                                            val safeId = file.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                            val tmp = File(context.cacheDir, "gdrive_view_$safeId")
                                            GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                            val isPdf = file.mimeType == "application/pdf"
                                            val bmps = withContext(Dispatchers.IO) {
                                                if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 8)
                                                else listOfNotNull(
                                                    com.lumenscan.app.utils.ScanStorage.decodeSampledBitmapWithExif(tmp.absolutePath, 2200)
                                                )
                                            }
                                            tmp.delete()
                                            previewBitmaps = bmps
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: GoogleDriveService.AuthExpiredException) {
                                            previewFile = null
                                            onTokenExpired()
                                        } catch (e: Exception) {
                                            gErrorMsg = e.message
                                            previewFile = null
                                        } finally {
                                            previewLoading = false
                                        }
                                    }
                                },
                                onImport = {
                                    scope.launch {
                                        gLoading = true
                                        try {
                                            val safeId = file.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                            val tmp = File(context.cacheDir, "gdrive_imp_$safeId")
                                            GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                            val isPdf = file.mimeType == "application/pdf"
                                            val bmps = withContext(Dispatchers.IO) {
                                                if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 10)
                                                else listOfNotNull(
                                                    com.lumenscan.app.utils.ScanStorage.decodeSampledBitmapWithExif(tmp.absolutePath, 2600)
                                                )
                                            }
                                            tmp.delete()
                                            if (bmps.isNotEmpty()) {
                                                onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                                            }
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: GoogleDriveService.AuthExpiredException) {
                                            onTokenExpired()
                                        } catch (e: Exception) {
                                            gErrorMsg = e.message
                                        } finally {
                                            gLoading = false
                                        }
                                    }
                                },
                                onRestoreBackup = { restoringDriveBackup = file },
                                onDelete = { deletingFile = file }
                            )
                        }
                    }
                }

                // Thumb-zone controls dock (Filter chips + Refresh + Search) right above Provider Switcher
                GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = gFolderOnly,
                                    onClick = { gFolderOnly = true },
                                    label = { Text("LumenScan Folder") }
                                )
                                FilterChip(
                                    selected = !gFolderOnly,
                                    onClick = { gFolderOnly = false },
                                    label = { Text("All App Files") }
                                )
                            }
                            IconButton(onClick = { refreshGoogleDrive() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh Google Drive")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = gSearchQuery,
                                onValueChange = { gSearchQuery = it },
                                placeholder = { Text("Search Google Drive PDFs & backups…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { refreshGoogleDrive() }) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }
                        }
                    }
                }
            }
        } else {
            // MEGA Cloud Tab
            if (megaSession == null) {
                // Centered, keyboard-aware MEGA Connect card
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    MegaConnectPanel(
                        darkTheme = darkTheme,
                        authBusy = megaAuthBusy,
                        authError = megaAuthError,
                        mfaRequired = megaMfaRequired,
                        onConnectMega = onConnectMega
                    )
                }
            } else {
                // Compact passive MEGA account & quota header at top
                GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.CloudDone,
                                    contentDescription = null,
                                    tint = MegaCrimson,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = megaSession.email,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MegaCrimson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = onSignOutMega) {
                                Text("Sign out")
                            }
                        }

                        // Live MEGA Storage Quota Bar
                        mQuota?.let { quota ->
                            val frac = (quota.usedBytes.toFloat() / quota.totalBytes.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "MEGA Encrypted Storage",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${PdfUtils.formatBytes(quota.usedBytes)} / ${PdfUtils.formatBytes(quota.totalBytes)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = gloss.accent
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = MegaCrimson,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }

                val activeMError = mErrorMsg
                if (activeMError != null) {
                    Text(activeMError, color = LumenRose, style = MaterialTheme.typography.bodySmall)
                }

                if (mLoading && mNodes.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MegaCrimson)
                    }
                } else if (mNodes.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (mFolderOnly) {
                                "No PDFs or backups in MEGA /LumenScan yet.\nSwitch to \"All MEGA\" or upload a scan/backup."
                            } else {
                                "No PDF, image, or backup ZIP files found in your MEGA Cloud."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(mNodes, key = { it.item.id }) { node ->
                            val file = node.item
                            CloudFileRowCard(
                                file = file,
                                darkTheme = darkTheme,
                                accent = MegaCrimson,
                                restoreBusy = restoreBusy,
                                onView = {
                                    previewFile = file
                                    previewBitmaps = emptyList()
                                    previewLoading = true
                                    scope.launch {
                                        try {
                                            val safeId = file.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                            val tmp = File(context.cacheDir, "mega_view_$safeId")
                                            MegaCloudService.downloadFile(megaSession, node, tmp)
                                            val isPdf = file.mimeType == "application/pdf"
                                            val bmps = withContext(Dispatchers.IO) {
                                                if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 8)
                                                else listOfNotNull(com.lumenscan.app.utils.ScanStorage.decodeSampledBitmapWithExif(tmp.absolutePath, 2200))
                                            }
                                            tmp.delete()
                                            previewBitmaps = bmps
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                            previewFile = null
                                            onMegaSessionExpired()
                                        } catch (e: Exception) {
                                            mErrorMsg = e.message
                                            previewFile = null
                                        } finally {
                                            previewLoading = false
                                        }
                                    }
                                },
                                onImport = {
                                    scope.launch {
                                        mLoading = true
                                        try {
                                            val safeId = file.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                            val tmp = File(context.cacheDir, "mega_imp_$safeId")
                                            MegaCloudService.downloadFile(megaSession, node, tmp)
                                            val isPdf = file.mimeType == "application/pdf"
                                            val bmps = withContext(Dispatchers.IO) {
                                                if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 10)
                                                else listOfNotNull(com.lumenscan.app.utils.ScanStorage.decodeSampledBitmapWithExif(tmp.absolutePath, 2600))
                                            }
                                            tmp.delete()
                                            if (bmps.isNotEmpty()) {
                                                onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                                            }
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                            onMegaSessionExpired()
                                        } catch (e: Exception) {
                                            mErrorMsg = e.message
                                        } finally {
                                            mLoading = false
                                        }
                                    }
                                },
                                onRestoreBackup = { restoringMegaBackup = node },
                                onDelete = { deletingFile = file }
                            )
                        }
                    }
                }

                // Thumb-zone MEGA filter + search dock right above Provider Switcher
                GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = mFolderOnly,
                                    onClick = { mFolderOnly = true },
                                    label = { Text("LumenScan Folder") }
                                )
                                FilterChip(
                                    selected = !mFolderOnly,
                                    onClick = { mFolderOnly = false },
                                    label = { Text("All MEGA") }
                                )
                            }
                            IconButton(onClick = { refreshMegaCloud() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh MEGA")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = mSearchQuery,
                                onValueChange = { mSearchQuery = it },
                                placeholder = { Text("Search MEGA PDFs & backups…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { refreshMegaCloud() }) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }
                        }
                    }
                }
            }
        }

        // Bottom Thumb-Zone Multi-Cloud Provider Switcher (Direct Google Drive <-> Direct MEGA Cloud)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CloudProviderTabCard(
                title = "Google Drive",
                subtitle = if (accessToken != null) "Connected" else "Direct Sync",
                connected = accessToken != null,
                selected = selectedProvider == CloudProvider.GOOGLE_DRIVE,
                accent = LumenSky,
                darkTheme = darkTheme,
                onClick = { selectedProvider = CloudProvider.GOOGLE_DRIVE },
                modifier = Modifier.weight(1f)
            )
            CloudProviderTabCard(
                title = "MEGA Cloud",
                subtitle = if (megaSession != null) "Connected" else "20 GB Free",
                connected = megaSession != null,
                selected = selectedProvider == CloudProvider.MEGA,
                accent = MegaCrimson,
                darkTheme = darkTheme,
                onClick = { selectedProvider = CloudProvider.MEGA },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // 1-Tap Cloud Backup ZIP Restore Confirmation (Google Drive)
    val driveZipToRestore = restoringDriveBackup
    if (driveZipToRestore != null) {
        AlertDialog(
            onDismissRequest = { if (!restoreBusy) restoringDriveBackup = null },
            title = { Text("Restore Cloud Backup?") },
            text = {
                Text(
                    "Download and restore \"${driveZipToRestore.name}\" (${PdfUtils.formatBytes(driveZipToRestore.sizeBytes)}) from Google Drive into your Library?"
                )
            },
            confirmButton = {
                Button(
                    enabled = !restoreBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                    onClick = {
                        val target = driveZipToRestore
                        val token = accessToken ?: return@Button
                        scope.launch {
                            restoreBusy = true
                            try {
                                val safeId = target.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                val tmpZip = File(context.cacheDir, "gdrive_restore_${safeId}.zip")
                                GoogleDriveService.downloadFile(token, target.id, tmpZip)
                                restoringDriveBackup = null
                                onRestoreBackupZipFile(tmpZip, target.name)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                restoringDriveBackup = null
                                onTokenExpired()
                            } catch (e: Exception) {
                                gErrorMsg = e.message ?: "Failed to download backup ZIP from Google Drive."
                                restoringDriveBackup = null
                            } finally {
                                restoreBusy = false
                            }
                        }
                    }
                ) {
                    if (restoreBusy) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Text("Restore Now", color = Color.White)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !restoreBusy, onClick = { restoringDriveBackup = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // 1-Tap Cloud Backup ZIP Restore Confirmation (MEGA Cloud)
    val megaZipToRestore = restoringMegaBackup
    if (megaZipToRestore != null) {
        val item = megaZipToRestore.item
        AlertDialog(
            onDismissRequest = { if (!restoreBusy) restoringMegaBackup = null },
            title = { Text("Restore MEGA Backup?") },
            text = {
                Text(
                    "Download and restore \"${item.name}\" (${PdfUtils.formatBytes(item.sizeBytes)}) from MEGA Cloud into your Library?"
                )
            },
            confirmButton = {
                Button(
                    enabled = !restoreBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                    onClick = {
                        val targetNode = megaZipToRestore
                        val session = megaSession ?: return@Button
                        scope.launch {
                            restoreBusy = true
                            try {
                                val safeId = item.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
                                val tmpZip = File(context.cacheDir, "mega_restore_${safeId}.zip")
                                MegaCloudService.downloadFile(session, targetNode, tmpZip)
                                restoringMegaBackup = null
                                onRestoreBackupZipFile(tmpZip, item.name)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                restoringMegaBackup = null
                                onMegaSessionExpired()
                            } catch (e: Exception) {
                                mErrorMsg = e.message ?: "Failed to download backup ZIP from MEGA Cloud."
                                restoringMegaBackup = null
                            } finally {
                                restoreBusy = false
                            }
                        }
                    }
                ) {
                    if (restoreBusy) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Text("Restore Now", color = Color.White)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !restoreBusy, onClick = { restoringMegaBackup = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Shared In-App Preview Modal
    val viewing = previewFile
    if (viewing != null) {
        AlertDialog(
            onDismissRequest = { previewFile = null },
            title = { Text(viewing.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                if (previewLoading) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = if (viewing.provider == CloudProvider.MEGA) MegaCrimson else LumenSky
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        previewBitmaps.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = previewBitmaps.isNotEmpty(),
                    onClick = {
                        val bmps = previewBitmaps
                        val title = viewing.name.substringBeforeLast('.')
                        previewFile = null
                        onImportBitmaps(title, bmps)
                    }
                ) {
                    Text("Import to Scanner")
                }
            },
            dismissButton = {
                TextButton(onClick = { previewFile = null }) {
                    Text("Close")
                }
            }
        )
    }

    // Shared Explicit Delete Confirmation Dialog + Paper Shredder & Dissolve animation
    val toDelete = deletingFile
    if (toDelete != null) {
        ShredDeleteConfirmDialog(
            title = "Delete from ${toDelete.provider.label}?",
            message = "Permanently shred & delete \"${toDelete.name}\" from ${toDelete.provider.label}? This cannot be undone.",
            darkTheme = darkTheme,
            onConfirmShred = {
                val target = toDelete
                deletingFile = null
                val paperBmp = createSyntheticPaperBitmap(
                    title = target.name,
                    subtitle = "Cloud File · ${target.provider.label}",
                    badge = target.provider.label.uppercase()
                )
                shreddingCloudFile = paperBmp to {
                    scope.launch {
                        if (target.provider == CloudProvider.MEGA) {
                            val session = megaSession ?: return@launch
                            try {
                                MegaCloudService.deleteFile(session, target.id)
                                mNodes = mNodes.filterNot { it.item.id == target.id }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                onMegaSessionExpired()
                            } catch (e: Exception) {
                                mErrorMsg = e.message
                            }
                        } else {
                            val token = accessToken ?: return@launch
                            try {
                                GoogleDriveService.deleteFile(token, target.id)
                                gFiles = gFiles.filterNot { it.id == target.id }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                onTokenExpired()
                            } catch (e: Exception) {
                                gErrorMsg = e.message
                            }
                        }
                    }
                }
            },
            onDismiss = { deletingFile = null }
        )
    }

    val activeCloudShred = shreddingCloudFile
    if (activeCloudShred != null) {
        FullscreenShredderModal(
            bitmap = activeCloudShred.first,
            onFinished = {
                val action = activeCloudShred.second
                shreddingCloudFile = null
                action()
            }
        )
    }
}

@Composable
private fun CloudProviderTabCard(
    title: String,
    subtitle: String,
    connected: Boolean,
    selected: Boolean,
    accent: Color,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gloss = LocalGlossPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.copy(alpha = if (darkTheme) 0.22f else 0.14f)
                else gloss.panelTop
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else gloss.rimTop,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (connected) LumenEmerald else accent.copy(alpha = 0.55f))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = if (connected) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CloudFileRowCard(
    file: DriveFileItem,
    darkTheme: Boolean,
    accent: Color,
    restoreBusy: Boolean = false,
    onView: () -> Unit,
    onImport: () -> Unit,
    onRestoreBackup: () -> Unit = {},
    onDelete: () -> Unit
) {
    val isZip = file.mimeType == "application/zip" ||
        file.mimeType == "application/x-zip-compressed" ||
        file.name.endsWith(".zip", ignoreCase = true)
    val isPdf = file.mimeType == "application/pdf"
    GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when {
                    isZip -> Icons.Default.Archive
                    isPdf -> Icons.Default.PictureAsPdf
                    else -> Icons.Default.Image
                },
                contentDescription = null,
                tint = when {
                    isZip -> LumenEmerald
                    isPdf -> LumenRose
                    else -> accent
                },
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${
                        when {
                            isZip -> "Backup ZIP"
                            isPdf -> "PDF"
                            else -> "Image"
                        }
                    } · ${PdfUtils.formatBytes(file.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isZip) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isZip) {
                IconButton(enabled = !restoreBusy, onClick = onRestoreBackup) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Restore Backup ZIP",
                        tint = LumenEmerald
                    )
                }
            } else {
                IconButton(onClick = onView) {
                    Icon(Icons.Default.Visibility, contentDescription = "View")
                }
                IconButton(onClick = onImport) {
                    Icon(Icons.Default.FileUpload, contentDescription = "Import", tint = accent)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose)
            }
        }
    }
}
