package shree.lumenscan.ui.components

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import shree.lumenscan.drive.CloudAccessConfig
import shree.lumenscan.drive.CloudAccessPrefs
import shree.lumenscan.drive.CloudDocumentReader
import shree.lumenscan.drive.CloudFileCategory
import shree.lumenscan.drive.DriveAccountInfo
import shree.lumenscan.drive.GoogleDriveService
import shree.lumenscan.drive.MegaCloudService
import shree.lumenscan.drive.MegaCloudSnapshot
import shree.lumenscan.drive.MegaFileNode
import shree.lumenscan.drive.MegaFolderNode
import shree.lumenscan.drive.MegaQuotaInfo
import shree.lumenscan.drive.MegaSession
import shree.lumenscan.drive.ParsedCloudDocumentPreview
import shree.lumenscan.drive.SupportedCloudFiles
import shree.lumenscan.model.CloudProvider
import shree.lumenscan.model.DriveFileItem
import shree.lumenscan.ui.theme.EmbeddedGrooveDivider
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.raisedAccentButton
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class DriveAuthMode {
    AUTOMATIC,
    MANUAL
}

private val MegaCrimson = Color(0xFFD9272E)
private const val GOOGLE_FOLDER_MIME = "application/vnd.google-apps.folder"

/**
 * Clean, compact Google Drive sign-in panel (1-tap Play Services auth and manual email/token mode).
 * Developer OAuth keys & SHA-1 fingerprints stay strictly inside Settings → Diagnostics.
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
    var mode by remember { mutableStateOf(DriveAuthMode.AUTOMATIC) }
    var manualEmail by remember { mutableStateOf("") }
    var manualToken by remember { mutableStateOf("") }

    val heroTint = if (darkTheme) LumenSky.copy(alpha = 0.16f) else LumenSky.copy(alpha = 0.12f)
    val softFill = if (darkTheme) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.62f)
    val cardBorder = if (darkTheme) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Icon & Title
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(heroTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Cloud,
                contentDescription = null,
                tint = LumenSky,
                modifier = Modifier.size(32.dp)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Google Drive",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = "Cloud backup & PDF export directly to your Google account",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        // Mode Selector Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            FilterChip(
                selected = mode == DriveAuthMode.AUTOMATIC,
                onClick = { mode = DriveAuthMode.AUTOMATIC },
                shape = CircleShape,
                label = { Text("1-Tap Sign In") },
                leadingIcon = {
                    Icon(
                        Icons.Default.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
            FilterChip(
                selected = mode == DriveAuthMode.MANUAL,
                onClick = { mode = DriveAuthMode.MANUAL },
                shape = CircleShape,
                label = { Text("Email / Token") },
                leadingIcon = {
                    Icon(
                        Icons.Default.Email,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }

        if (mode == DriveAuthMode.AUTOMATIC) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .raisedAccentButton(
                        accentDeep = if (authBusy) LumenSkyDeep.copy(alpha = 0.55f) else LumenSkyDeep,
                        accentBright = if (authBusy) LumenSky.copy(alpha = 0.55f) else LumenSky,
                        cornerRadius = 25.dp
                    )
                    .let { mod ->
                        if (!authBusy) mod.clickable(onClick = onConnectAutomatic) else mod
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (authBusy) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connecting to Google…", color = Color.White, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connect Google Drive", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            if (onPickDeviceAccount != null) {
                Surface(
                    onClick = onPickDeviceAccount,
                    enabled = !authBusy,
                    shape = CircleShape,
                    color = softFill,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            tint = LumenSky,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Choose Account on Phone",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = manualEmail,
                onValueChange = { manualEmail = it },
                label = { Text("Google Account Email") },
                placeholder = { Text("name@gmail.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (!authBusy && manualEmail.trim().contains("@")) {
                            onConnectManualEmail(manualEmail.trim())
                        }
                    }
                ),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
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
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Connect Email", color = Color.White, maxLines = 1)
                }
                OutlinedButton(
                    enabled = !authBusy,
                    onClick = onAddDeviceAccount,
                    shape = CircleShape,
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(
                        Icons.Default.PersonAdd,
                        contentDescription = "Add Google account to phone",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            EmbeddedGrooveDivider(darkTheme = darkTheme)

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
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                enabled = !authBusy && manualToken.trim().length > 12,
                onClick = { onConnectManualToken(manualToken.trim()) },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(if (authBusy) "Verifying token…" else "Connect with Access Token")
            }
        }

        // Error message banner
        if (!authError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LumenRose.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, LumenRose.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = LumenRose,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(top = 1.dp)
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

        // Developer OAuth keys & SHA-1 fingerprints are never shown on the public sign-in screen.
        // Admins can unlock developer diagnostics via Settings → Diagnostics (7 taps on version).

        EmbeddedGrooveDivider(darkTheme = darkTheme)

        TextButton(
            onClick = onOpenSystemDrivePicker,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                Icons.Default.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Import / Browse via Phone File Picker")
        }
    }
}

/**
 * Clean, compact MEGA Cloud sign-in panel (zero heavy borders, keyboard-safe with Done action).
 */
@Composable
fun MegaConnectPanel(
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    mfaRequired: Boolean,
    onConnectMega: (email: String, password: String, mfaCode: String?) -> Unit,
    modifier: Modifier = Modifier,
    onResetMfa: (() -> Unit)? = null
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var mfaCode by remember { mutableStateOf("") }
    val heroTint = if (darkTheme) MegaCrimson.copy(alpha = 0.16f) else MegaCrimson.copy(alpha = 0.12f)

    val canConnect = !authBusy && email.trim().contains("@") && password.isNotEmpty() &&
        (!mfaRequired || mfaCode.length >= 6)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Icon & Title
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(heroTint),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "M",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MegaCrimson
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "MEGA Cloud",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = "End-to-end encrypted folders & document backups",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        // Clean privacy highlight card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (darkTheme) MegaCrimson.copy(alpha = 0.10f) else Color(0xFFFEF2F2),
            border = BorderStroke(1.dp, MegaCrimson.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MegaCrimson,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Private & Ready to Use",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (darkTheme) Color(0xFFFF8A80) else MegaCrimson
                    )
                    Text(
                        text = "Sign in with any free or Pro MEGA account to sync and browse encrypted backups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = email,
            onValueChange = { next ->
                if (mfaRequired && !next.equals(email, ignoreCase = true)) {
                    mfaCode = ""
                    onResetMfa?.invoke()
                }
                email = next
            },
            label = { Text("MEGA Account Email") },
            placeholder = { Text("you@example.com") },
            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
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
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (mfaRequired) {
            OutlinedTextField(
                value = mfaCode,
                onValueChange = { raw -> mfaCode = raw.filter { it.isDigit() }.take(8) },
                label = { Text("Two-Factor Authentication (2FA) Code") },
                placeholder = { Text("6-digit code from authenticator app") },
                leadingIcon = { Icon(Icons.Default.Security, contentDescription = null) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canConnect) {
                            onConnectMega(email.trim(), password, mfaCode.takeIf { it.isNotBlank() })
                        }
                    }
                ),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .raisedAccentButton(
                    accentDeep = if (canConnect) MegaCrimson else MegaCrimson.copy(alpha = 0.42f),
                    accentBright = if (canConnect) Color(0xFFEF4444) else MegaCrimson.copy(alpha = 0.35f),
                    cornerRadius = 25.dp
                )
                .let { mod ->
                    if (canConnect) {
                        mod.clickable {
                            onConnectMega(email.trim(), password, mfaCode.takeIf { it.isNotBlank() })
                        }
                    } else mod
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (authBusy) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Signing in to MEGA…", color = Color.White, fontWeight = FontWeight.SemiBold)
            } else {
                Text(
                    text = if (mfaRequired) "Verify 2FA & Sign In" else "Sign In to MEGA Cloud",
                    color = Color.White.copy(alpha = if (canConnect) 1f else 0.7f),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!authError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LumenRose.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, LumenRose.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Warning,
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

        Text(
            text = "Client-side encrypted with AES-128. Passwords and master encryption keys are never stored on any server.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Official, compact, folder-first Multi-Cloud Hub for Google Drive and MEGA Cloud.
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
    onPickDeviceAccount: (() -> Unit)? = null,
    onResetMegaMfa: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedProvider by remember(initialProvider) { mutableStateOf(initialProvider) }
    var isGridView by rememberSaveable { mutableStateOf(false) }

    // Access controls per provider (folder allowlist & supported extension categories)
    var gAccessConfig by remember { mutableStateOf(CloudAccessPrefs.load(context, CloudProvider.GOOGLE_DRIVE)) }
    var mAccessConfig by remember { mutableStateOf(CloudAccessPrefs.load(context, CloudProvider.MEGA)) }
    var accessDialogProvider by remember { mutableStateOf<CloudProvider?>(null) }
    var gTopFolders by remember { mutableStateOf<List<SelectableCloudFolder>>(emptyList()) }
    var gFoldersLoading by remember { mutableStateOf(false) }

    // Google Drive state
    var gFolderOnly by rememberSaveable { mutableStateOf(true) }
    var gLumenFolderId by remember { mutableStateOf<String?>(null) }
    var gBreadcrumbs by remember { mutableStateOf(listOf(CloudBreadcrumb(null, "Supported Docs"))) }
    var gSearchQuery by remember { mutableStateOf("") }
    var gItems by remember { mutableStateOf<List<DriveFileItem>>(emptyList()) }
    var gLoading by remember { mutableStateOf(false) }
    var gErrorMsg by remember { mutableStateOf<String?>(null) }

    // MEGA Cloud state (full tree cached locally for instant folder & breadcrumb navigation)
    var mFolderOnly by rememberSaveable { mutableStateOf(true) }
    var mSearchQuery by remember { mutableStateOf("") }
    var mSnapshot by remember { mutableStateOf<MegaCloudSnapshot?>(null) }
    var mBreadcrumbs by remember { mutableStateOf(listOf(CloudBreadcrumb(null, "Supported Docs"))) }
    var mQuota by remember { mutableStateOf<MegaQuotaInfo?>(null) }
    var mLoading by remember { mutableStateOf(false) }
    var mErrorMsg by remember { mutableStateOf<String?>(null) }

    // Shared modals & shredder
    var shreddingCloudFile by remember { mutableStateOf<Pair<Bitmap, () -> Unit>?>(null) }
    var previewFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var previewBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewLoading by remember { mutableStateOf(false) }
    var officePreviewFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var officePreviewData by remember { mutableStateOf<ParsedCloudDocumentPreview?>(null) }
    var officePreviewLocalFile by remember { mutableStateOf<File?>(null) }
    var officePreviewLoading by remember { mutableStateOf(false) }
    var deletingFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var restoringDriveBackup by remember { mutableStateOf<DriveFileItem?>(null) }
    var restoringMegaBackup by remember { mutableStateOf<MegaFileNode?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmaps = emptyList()
            officePreviewData = null
        }
    }

    fun loadGoogleTopFolders() {
        val token = accessToken ?: return
        scope.launch {
            gFoldersLoading = true
            try {
                val folders = GoogleDriveService.listTopLevelFolders(token)
                gTopFolders = folders.map {
                    SelectableCloudFolder(
                        id = it.id,
                        name = it.name,
                        depth = 0,
                        docCountLabel = if (it.id == gLumenFolderId) "App folder" else ""
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: GoogleDriveService.AuthExpiredException) {
                onTokenExpired()
            } catch (_: Exception) {
                // Keep existing list if any
            } finally {
                gFoldersLoading = false
            }
        }
    }

    fun refreshGoogleDrive() {
        val token = accessToken ?: return
        scope.launch {
            gLoading = true
            gErrorMsg = null
            try {
                if (gFolderOnly) {
                    if (gLumenFolderId == null) {
                        gLumenFolderId = GoogleDriveService.ensureLumenScanFolder(token)
                    }
                    gItems = GoogleDriveService.listFiles(token, true, gLumenFolderId, gSearchQuery)
                } else {
                    val parentId = gBreadcrumbs.lastOrNull()?.id
                    gItems = GoogleDriveService.listFolderContents(token, parentId, gSearchQuery)
                }
            } catch (ce: CancellationException) {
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
                val snap = MegaCloudService.fetchFullCloudTree(session)
                mSnapshot = snap
                if (mBreadcrumbs.firstOrNull()?.id == null && snap.rootHandle != null) {
                    mBreadcrumbs = listOf(CloudBreadcrumb(snap.rootHandle, "Supported Docs")) +
                        mBreadcrumbs.drop(1)
                }
                if (mQuota == null) {
                    mQuota = MegaCloudService.fetchQuota(session)
                }
            } catch (ce: CancellationException) {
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

    suspend fun handlePreviewDownloadedFile(file: DriveFileItem, localFile: File) {
        val category = SupportedCloudFiles.classify(file.name, file.mimeType)
        when (category) {
            CloudFileCategory.WORD, CloudFileCategory.SPREADSHEET -> {
                val parsed = withContext(Dispatchers.IO) {
                    CloudDocumentReader.readPreview(localFile, file.name, file.mimeType)
                }
                officePreviewLocalFile = localFile
                officePreviewData = parsed
            }
            CloudFileCategory.PDF -> {
                val bmps = withContext(Dispatchers.IO) {
                    PdfUtils.renderPdfFileToBitmaps(localFile, 8)
                }
                localFile.delete()
                previewBitmaps = bmps
            }
            else -> {
                val bmps = withContext(Dispatchers.IO) {
                    listOfNotNull(ScanStorage.decodeSampledBitmapWithExif(localFile.absolutePath, 2200))
                }
                localFile.delete()
                previewBitmaps = bmps
            }
        }
    }

    suspend fun handleImportDownloadedFile(file: DriveFileItem, localFile: File): Boolean {
        val category = SupportedCloudFiles.classify(file.name, file.mimeType)
        return when (category) {
            CloudFileCategory.WORD, CloudFileCategory.SPREADSHEET -> {
                val parsed = withContext(Dispatchers.IO) {
                    CloudDocumentReader.readPreview(localFile, file.name, file.mimeType)
                }
                if (parsed.lines.isNotEmpty()) {
                    val bmps = withContext(Dispatchers.IO) {
                        CloudDocumentReader.renderLinesToA4Bitmaps(
                            title = file.name.substringBeforeLast('.'),
                            lines = parsed.lines
                        )
                    }
                    localFile.delete()
                    if (bmps.isNotEmpty()) {
                        onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                        true
                    } else false
                } else {
                    officePreviewFile = file
                    officePreviewLocalFile = localFile
                    officePreviewData = parsed
                    officePreviewLoading = false
                    false
                }
            }
            CloudFileCategory.PDF -> {
                val bmps = withContext(Dispatchers.IO) {
                    PdfUtils.renderPdfFileToBitmaps(localFile, 10)
                }
                localFile.delete()
                if (bmps.isNotEmpty()) {
                    onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                    true
                } else false
            }
            else -> {
                val bmps = withContext(Dispatchers.IO) {
                    listOfNotNull(ScanStorage.decodeSampledBitmapWithExif(localFile.absolutePath, 2600))
                }
                localFile.delete()
                if (bmps.isNotEmpty()) {
                    onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                    true
                } else false
            }
        }
    }

    fun makeCloudTempFile(prefix: String, file: DriveFileItem, keepInExports: Boolean): File {
        val safeId = file.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
        val ext = SupportedCloudFiles.extensionOf(file.name).takeIf { it.isNotBlank() } ?: "bin"
        val dir = if (keepInExports) {
            File(context.cacheDir, "exports").apply { mkdirs() }
        } else {
            context.cacheDir
        }
        return File(dir, "${prefix}_${safeId}.$ext")
    }

    val activeGoogleFolderId = gBreadcrumbs.lastOrNull()?.id
    LaunchedEffect(accessToken, gFolderOnly, activeGoogleFolderId) {
        if (accessToken != null) {
            refreshGoogleDrive()
        } else {
            gItems = emptyList()
            gTopFolders = emptyList()
            gLumenFolderId = null
            if (gBreadcrumbs.size != 1 || gBreadcrumbs[0].id != null) {
                gBreadcrumbs = listOf(CloudBreadcrumb(null, "Supported Docs"))
            }
        }
    }

    val activeMegaSid = megaSession?.sid
    LaunchedEffect(activeMegaSid) {
        if (megaSession != null) {
            refreshMegaCloud()
        } else {
            mSnapshot = null
            mQuota = null
            if (mBreadcrumbs.size != 1 || mBreadcrumbs[0].id != null) {
                mBreadcrumbs = listOf(CloudBreadcrumb(null, "Supported Docs"))
            }
        }
    }

    // Hardware / Gesture back pops inside cloud subfolders first
    BackHandler(
        enabled = (selectedProvider == CloudProvider.GOOGLE_DRIVE && accessToken != null && !gFolderOnly && gBreadcrumbs.size > 1) ||
            (selectedProvider == CloudProvider.MEGA && megaSession != null && !mFolderOnly && mBreadcrumbs.size > 1)
    ) {
        if (selectedProvider == CloudProvider.GOOGLE_DRIVE && gBreadcrumbs.size > 1) {
            gBreadcrumbs = gBreadcrumbs.dropLast(1)
        } else if (selectedProvider == CloudProvider.MEGA && mBreadcrumbs.size > 1) {
            mBreadcrumbs = mBreadcrumbs.dropLast(1)
        }
    }

    // Organized MEGA tree index: recursive supported-doc counts, folder allowlist subtree, and DFS tree
    val megaNodeMap = remember(mSnapshot) {
        mSnapshot?.files?.associateBy { it.item.id }.orEmpty()
    }
    val megaTreeIndex = remember(mSnapshot, mAccessConfig) {
        buildMegaTreeIndex(mSnapshot, mAccessConfig)
    }

    val visibleMegaEntries = remember(mSnapshot, mFolderOnly, mBreadcrumbs, mSearchQuery, mAccessConfig, megaTreeIndex) {
        val snap = mSnapshot ?: return@remember emptyList()
        val query = mSearchQuery.trim().lowercase(Locale.US)
        if (query.isNotEmpty()) {
            val matchingFolders = if (mFolderOnly) emptyList() else {
                snap.folders
                    .filter { folder ->
                        folder.name.lowercase(Locale.US).contains(query) &&
                            (megaTreeIndex.allowedSubtreeIds == null || folder.id in megaTreeIndex.allowedSubtreeIds) &&
                            (!mAccessConfig.hideEmptyOrMediaFolders || (megaTreeIndex.recursiveDocCounts[folder.id] ?: 0) > 0)
                    }
                    .map { folder ->
                        CloudEntry.Folder(
                            id = folder.id,
                            name = folder.name,
                            childFolderCount = megaTreeIndex.visibleChildFolderCounts[folder.id] ?: 0,
                            childFileCount = megaTreeIndex.recursiveDocCounts[folder.id] ?: 0,
                            modifiedTime = folder.modifiedTime
                        )
                    }
            }
            val matchingFiles = snap.files
                .filter { node ->
                    node.item.name.lowercase(Locale.US).contains(query) &&
                        if (mFolderOnly) {
                            node.parentId == snap.lumenFolderHandle &&
                                SupportedCloudFiles.isAllowed(node.item, CloudFileCategory.entries.toSet())
                        } else {
                            SupportedCloudFiles.isAllowed(node.item, mAccessConfig.allowedCategories) &&
                                (megaTreeIndex.allowedSubtreeIds == null || node.parentId in megaTreeIndex.allowedSubtreeIds)
                        }
                }
                .map { CloudEntry.FileItem(it.item) }
            matchingFolders + matchingFiles
        } else if (mFolderOnly) {
            val lumenId = snap.lumenFolderHandle ?: return@remember emptyList()
            snap.files
                .filter { it.parentId == lumenId }
                .map { CloudEntry.FileItem(it.item) }
        } else {
            val isAtRoot = mBreadcrumbs.size <= 1
            if (isAtRoot && mAccessConfig.restrictToSelectedFolders && mAccessConfig.allowedFolderIds.isNotEmpty()) {
                snap.folders
                    .filter { folder ->
                        folder.id in mAccessConfig.allowedFolderIds &&
                            (!mAccessConfig.hideEmptyOrMediaFolders || (megaTreeIndex.recursiveDocCounts[folder.id] ?: 0) > 0)
                    }
                    .map { folder ->
                        CloudEntry.Folder(
                            id = folder.id,
                            name = folder.name,
                            childFolderCount = megaTreeIndex.visibleChildFolderCounts[folder.id] ?: 0,
                            childFileCount = megaTreeIndex.recursiveDocCounts[folder.id] ?: 0,
                            modifiedTime = folder.modifiedTime
                        )
                    }
            } else {
                val currentParent = mBreadcrumbs.lastOrNull()?.id ?: snap.rootHandle
                val childFolders = snap.folders
                    .filter { folder ->
                        folder.parentId == currentParent &&
                            (!mAccessConfig.hideEmptyOrMediaFolders || (megaTreeIndex.recursiveDocCounts[folder.id] ?: 0) > 0)
                    }
                    .map { folder ->
                        CloudEntry.Folder(
                            id = folder.id,
                            name = folder.name,
                            childFolderCount = megaTreeIndex.visibleChildFolderCounts[folder.id] ?: 0,
                            childFileCount = megaTreeIndex.recursiveDocCounts[folder.id] ?: 0,
                            modifiedTime = folder.modifiedTime
                        )
                    }
                val childFiles = snap.files
                    .filter { node ->
                        node.parentId == currentParent &&
                            SupportedCloudFiles.isAllowed(node.item, mAccessConfig.allowedCategories)
                    }
                    .map { CloudEntry.FileItem(it.item) }
                childFolders + childFiles
            }
        }
    }

    // Compute visible Google Drive entries (enforcing selected folders & allowed document categories in Supported Docs tab)
    val visibleDriveEntries = remember(gItems, gFolderOnly, gBreadcrumbs, gSearchQuery, gAccessConfig) {
        val isAtRoot = !gFolderOnly && gBreadcrumbs.size <= 1 && gSearchQuery.isBlank()
        val restrictRoot = isAtRoot && gAccessConfig.restrictToSelectedFolders && gAccessConfig.allowedFolderIds.isNotEmpty()
        val folders = if (gFolderOnly) {
            emptyList()
        } else {
            gItems
                .filter { it.mimeType == GOOGLE_FOLDER_MIME }
                .filter { !restrictRoot || it.id in gAccessConfig.allowedFolderIds }
                .sortedBy { it.name.lowercase(Locale.US) }
                .map { CloudEntry.Folder(id = it.id, name = it.name, modifiedTime = it.modifiedTime) }
        }
        val files = if (restrictRoot) {
            emptyList()
        } else {
            gItems
                .filter { it.mimeType != GOOGLE_FOLDER_MIME }
                .filter {
                    if (gFolderOnly) SupportedCloudFiles.isAllowed(it, CloudFileCategory.entries.toSet())
                    else SupportedCloudFiles.isAllowed(it, gAccessConfig.allowedCategories)
                }
                .map { CloudEntry.FileItem(it) }
        }
        folders + files
    }

    val glossPalette = LocalGlossPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selectedProvider == CloudProvider.GOOGLE_DRIVE) {
            if (accessToken == null) {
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
                // Passive status strip at top; all interactive controls live in the bottom thumb zone
                CloudAccountStrip(
                    email = accountInfo?.email ?: "Google Drive",
                    accent = LumenSky,
                    summaryText = formatEntrySummary(visibleDriveEntries),
                    onSignOut = onSignOut
                )
                if (gLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = LumenSky,
                        trackColor = Color.Transparent
                    )
                }
                if (!gErrorMsg.isNullOrBlank()) {
                    Text(
                        text = gErrorMsg.orEmpty(),
                        color = LumenRose,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                CloudBrowserContentList(
                    entries = visibleDriveEntries,
                    loading = gLoading,
                    isGridView = isGridView,
                    darkTheme = darkTheme,
                    accent = LumenSky,
                    restoreBusy = restoreBusy,
                    emptyTitle = when {
                        gSearchQuery.isNotBlank() -> "No matching documents"
                        gFolderOnly -> "LumenScan folder is empty"
                        else -> "No supported documents here"
                    },
                    emptySubtitle = when {
                        gSearchQuery.isNotBlank() -> "Try another name or adjust Allowed File Types in Access."
                        gFolderOnly -> "Upload a scan or switch to Supported Docs to browse selected folders."
                        else -> "Only PDF, Word, Excel/XLSM, Images & Backups are shown here."
                    },
                    emptyActionLabel = if (gFolderOnly && gSearchQuery.isBlank()) "Browse Supported Docs" else "Adjust Access",
                    onEmptyAction = {
                        if (gFolderOnly && gSearchQuery.isBlank()) {
                            gFolderOnly = false
                            gBreadcrumbs = listOf(CloudBreadcrumb(null, "Supported Docs"))
                        } else {
                            accessDialogProvider = CloudProvider.GOOGLE_DRIVE
                            if (gTopFolders.isEmpty() && !gFoldersLoading) loadGoogleTopFolders()
                        }
                    },
                    isSearch = gSearchQuery.isNotBlank(),
                    onOpenFolder = { folder ->
                        gFolderOnly = false
                        gSearchQuery = ""
                        gBreadcrumbs = gBreadcrumbs + CloudBreadcrumb(folder.id, folder.name)
                    },
                    onViewFile = { file ->
                        val cat = SupportedCloudFiles.classify(file.name, file.mimeType)
                        val isOffice = cat == CloudFileCategory.WORD || cat == CloudFileCategory.SPREADSHEET
                        if (isOffice) {
                            officePreviewFile = file
                            officePreviewData = null
                            officePreviewLocalFile = null
                            officePreviewLoading = true
                        } else {
                            previewFile = file
                            previewBitmaps = emptyList()
                            previewLoading = true
                        }
                        scope.launch {
                            try {
                                val tmp = makeCloudTempFile("gdrive_view", file, keepInExports = isOffice)
                                GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                handlePreviewDownloadedFile(file, tmp)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                previewFile = null
                                officePreviewFile = null
                                onTokenExpired()
                            } catch (e: Exception) {
                                gErrorMsg = e.message
                                previewFile = null
                                officePreviewFile = null
                            } finally {
                                previewLoading = false
                                officePreviewLoading = false
                            }
                        }
                    },
                    onImportFile = { file ->
                        scope.launch {
                            gLoading = true
                            try {
                                val tmp = makeCloudTempFile("gdrive_imp", file, keepInExports = true)
                                GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                handleImportDownloadedFile(file, tmp)
                            } catch (ce: CancellationException) {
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
                    onRestoreBackup = { file -> restoringDriveBackup = file },
                    onDeleteFile = { file -> deletingFile = file },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            // MEGA Cloud Tab
            if (megaSession == null) {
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
                        onConnectMega = onConnectMega,
                        onResetMfa = onResetMegaMfa
                    )
                }
            } else {
                // Passive status strip at top; all interactive controls live in the bottom thumb zone
                CloudAccountStrip(
                    email = megaSession.email,
                    accent = MegaCrimson,
                    summaryText = formatEntrySummary(visibleMegaEntries),
                    quota = mQuota,
                    onSignOut = onSignOutMega
                )
                if (mLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MegaCrimson,
                        trackColor = Color.Transparent
                    )
                }
                if (!mErrorMsg.isNullOrBlank()) {
                    Text(
                        text = mErrorMsg.orEmpty(),
                        color = LumenRose,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                CloudBrowserContentList(
                    entries = visibleMegaEntries,
                    loading = mLoading,
                    isGridView = isGridView,
                    darkTheme = darkTheme,
                    accent = MegaCrimson,
                    restoreBusy = restoreBusy,
                    emptyTitle = when {
                        mSearchQuery.isNotBlank() -> "No matching documents"
                        mFolderOnly -> "No LumenScan backups yet"
                        else -> "No supported documents here"
                    },
                    emptySubtitle = when {
                        mSearchQuery.isNotBlank() -> "Try another search term or adjust Allowed File Types in Access."
                        mFolderOnly -> "Open Supported Docs to browse your organized MEGA folder tree."
                        else -> "Only PDF, Word, Excel/XLSM, Images & Backups are shown here."
                    },
                    emptyActionLabel = if (mFolderOnly && mSearchQuery.isBlank()) "Browse Supported Docs" else "Adjust Access",
                    onEmptyAction = {
                        if (mFolderOnly && mSearchQuery.isBlank()) {
                            mFolderOnly = false
                            val rootId = mSnapshot?.rootHandle
                            mBreadcrumbs = listOf(CloudBreadcrumb(rootId, "Supported Docs"))
                        } else {
                            accessDialogProvider = CloudProvider.MEGA
                        }
                    },
                    isSearch = mSearchQuery.isNotBlank(),
                    onOpenFolder = { folder ->
                        mFolderOnly = false
                        mSearchQuery = ""
                        mBreadcrumbs = mBreadcrumbs + CloudBreadcrumb(folder.id, folder.name)
                    },
                    onViewFile = { file ->
                        val node = megaNodeMap[file.id] ?: return@CloudBrowserContentList
                        val cat = SupportedCloudFiles.classify(file.name, file.mimeType)
                        val isOffice = cat == CloudFileCategory.WORD || cat == CloudFileCategory.SPREADSHEET
                        if (isOffice) {
                            officePreviewFile = file
                            officePreviewData = null
                            officePreviewLocalFile = null
                            officePreviewLoading = true
                        } else {
                            previewFile = file
                            previewBitmaps = emptyList()
                            previewLoading = true
                        }
                        scope.launch {
                            try {
                                val tmp = makeCloudTempFile("mega_view", file, keepInExports = isOffice)
                                MegaCloudService.downloadFile(megaSession, node, tmp)
                                handlePreviewDownloadedFile(file, tmp)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                previewFile = null
                                officePreviewFile = null
                                onMegaSessionExpired()
                            } catch (e: Exception) {
                                mErrorMsg = e.message
                                previewFile = null
                                officePreviewFile = null
                            } finally {
                                previewLoading = false
                                officePreviewLoading = false
                            }
                        }
                    },
                    onImportFile = { file ->
                        val node = megaNodeMap[file.id] ?: return@CloudBrowserContentList
                        scope.launch {
                            mLoading = true
                            try {
                                val tmp = makeCloudTempFile("mega_imp", file, keepInExports = true)
                                MegaCloudService.downloadFile(megaSession, node, tmp)
                                handleImportDownloadedFile(file, tmp)
                            } catch (ce: CancellationException) {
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
                    onRestoreBackup = { file ->
                        restoringMegaBackup = megaNodeMap[file.id]
                    },
                    onDeleteFile = { file -> deletingFile = file },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Ultra-compact Bottom Thumb-Zone Dock (~90dp) — saves over 55% vertical height
        val isActiveSignedIn = (selectedProvider == CloudProvider.GOOGLE_DRIVE && accessToken != null) ||
            (selectedProvider == CloudProvider.MEGA && megaSession != null)
        if (isActiveSignedIn) {
            val isDrive = selectedProvider == CloudProvider.GOOGLE_DRIVE
            val activeAccent = if (isDrive) LumenSky else MegaCrimson
            val activeFolderOnly = if (isDrive) gFolderOnly else mFolderOnly
            val activeBreadcrumbs = if (isDrive) gBreadcrumbs else mBreadcrumbs
            val activeConfig = if (isDrive) gAccessConfig else mAccessConfig
            val hasCustomRules = activeConfig.restrictToSelectedFolders || !activeConfig.allTypesSelected

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Only show breadcrumb strip when browsing inside a subfolder (zero clutter at root)
                if (!activeFolderOnly && activeBreadcrumbs.size > 1) {
                    CloudSubfolderBreadcrumbStrip(
                        breadcrumbs = activeBreadcrumbs,
                        accent = activeAccent,
                        darkTheme = darkTheme,
                        accessSummary = activeConfig.typesSummaryLabel(),
                        onBreadcrumbClick = { idx ->
                            if (isDrive) gBreadcrumbs = gBreadcrumbs.take(idx + 1)
                            else mBreadcrumbs = mBreadcrumbs.take(idx + 1)
                        },
                        onOpenAccessControls = {
                            accessDialogProvider = selectedProvider
                            if (isDrive && gTopFolders.isEmpty() && !gFoldersLoading) {
                                loadGoogleTopFolders()
                            }
                        }
                    )
                }

                CloudCompactThumbDock(
                    selectedProvider = selectedProvider,
                    driveConnected = accessToken != null,
                    megaConnected = megaSession != null,
                    folderOnly = activeFolderOnly,
                    query = if (isDrive) gSearchQuery else mSearchQuery,
                    placeholder = if (isDrive) "Search Drive…" else "Search MEGA…",
                    isGridView = isGridView,
                    loading = if (isDrive) gLoading else mLoading,
                    hasCustomAccessRules = hasCustomRules,
                    accent = activeAccent,
                    megaAccent = MegaCrimson,
                    darkTheme = darkTheme,
                    onSelectProvider = { selectedProvider = it },
                    onSelectScope = { onlyLumen ->
                        if (isDrive) {
                            gFolderOnly = onlyLumen
                            if (!onlyLumen) gBreadcrumbs = listOf(CloudBreadcrumb(null, "Supported Docs"))
                        } else {
                            mFolderOnly = onlyLumen
                            if (!onlyLumen && mSnapshot?.rootHandle != null) {
                                mBreadcrumbs = listOf(CloudBreadcrumb(mSnapshot?.rootHandle, "Supported Docs"))
                            }
                        }
                    },
                    onQueryChange = { q ->
                        if (isDrive) gSearchQuery = q else mSearchQuery = q
                    },
                    onSearchSubmit = {
                        if (isDrive) refreshGoogleDrive()
                    },
                    onToggleView = { isGridView = !isGridView },
                    onRefresh = {
                        if (isDrive) refreshGoogleDrive() else refreshMegaCloud()
                    },
                    onOpenAccessControls = {
                        accessDialogProvider = selectedProvider
                        if (isDrive && gTopFolders.isEmpty() && !gFoldersLoading) {
                            loadGoogleTopFolders()
                        }
                    }
                )
            }
        } else {
            CloudProviderSegmentedBar(
                selectedProvider = selectedProvider,
                driveConnected = accessToken != null,
                megaConnected = megaSession != null,
                megaAccent = MegaCrimson,
                darkTheme = darkTheme,
                onSelect = { selectedProvider = it }
            )
        }
    }

    // Backup ZIP Restore Confirmation (Google Drive)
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
                            } catch (ce: CancellationException) {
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

    // Backup ZIP Restore Confirmation (MEGA Cloud)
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
                            } catch (ce: CancellationException) {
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
            onDismissRequest = {
                previewFile = null
                previewBitmaps = emptyList()
            },
            title = { Text(viewing.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                if (previewLoading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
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
                        previewBitmaps.forEachIndexed { pageIdx, bmp ->
                            if (!bmp.isRecycled) {
                                val pageImg = remember(pageIdx, bmp) { bmp.asImageBitmap() }
                                Image(
                                    bitmap = pageImg,
                                    contentDescription = viewing.name,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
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
                        previewBitmaps = emptyList()
                        onImportBitmaps(title, bmps)
                    }
                ) {
                    Text("Import to Scanner")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    previewFile = null
                    previewBitmaps = emptyList()
                }) {
                    Text("Close")
                }
            }
        )
    }

    // Delete Confirmation + Shred Animation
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
                                mSnapshot = mSnapshot?.let { snap ->
                                    snap.copy(files = snap.files.filterNot { it.item.id == target.id })
                                }
                            } catch (ce: CancellationException) {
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
                                gItems = gItems.filterNot { it.id == target.id }
                            } catch (ce: CancellationException) {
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

    // Office Document Preview & Open-in-App Modal (.doc, .docx, .xls, .xlsx, .xlsm, .csv, .txt)
    val activeOfficeFile = officePreviewFile
    if (activeOfficeFile != null) {
        val officeAccent = if (activeOfficeFile.provider == CloudProvider.MEGA) MegaCrimson else LumenSky
        CloudOfficePreviewDialog(
            loading = officePreviewLoading,
            preview = officePreviewData,
            accent = officeAccent,
            onOpenInExternalApp = {
                val localFile = officePreviewLocalFile
                if (localFile != null && localFile.exists()) {
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            localFile
                        )
                        val mime = SupportedCloudFiles.resolvedMimeType(activeOfficeFile)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(Intent.createChooser(intent, "Open ${activeOfficeFile.name}"))
                    }.onFailure {
                        onCopyFeedback("No installed app found for ${SupportedCloudFiles.extensionBadge(activeOfficeFile)} files")
                    }
                }
            },
            onImportAsPages = { parsed ->
                val title = activeOfficeFile.name.substringBeforeLast('.')
                scope.launch {
                    val bmps = withContext(Dispatchers.IO) {
                        CloudDocumentReader.renderLinesToA4Bitmaps(title, parsed.lines)
                    }
                    officePreviewFile = null
                    officePreviewData = null
                    officePreviewLocalFile?.delete()
                    officePreviewLocalFile = null
                    if (bmps.isNotEmpty()) {
                        onImportBitmaps(title, bmps)
                    }
                }
            },
            onDismiss = {
                officePreviewFile = null
                officePreviewData = null
                officePreviewLocalFile?.delete()
                officePreviewLocalFile = null
            }
        )
    }

    // Folder & File-Type Access Control Dialog
    val activeAccessProvider = accessDialogProvider
    if (activeAccessProvider != null) {
        val isMegaDialog = activeAccessProvider == CloudProvider.MEGA
        CloudAccessControlDialog(
            providerTitle = if (isMegaDialog) "MEGA Cloud" else "Google Drive",
            accent = if (isMegaDialog) MegaCrimson else LumenSky,
            initialConfig = if (isMegaDialog) mAccessConfig else gAccessConfig,
            availableFolders = if (isMegaDialog) megaTreeIndex.selectableFolders else gTopFolders,
            foldersLoading = if (isMegaDialog) mLoading else gFoldersLoading,
            onRefreshFolders = {
                if (isMegaDialog) refreshMegaCloud() else loadGoogleTopFolders()
            },
            onApply = { updated ->
                CloudAccessPrefs.save(context, activeAccessProvider, updated)
                if (isMegaDialog) {
                    mAccessConfig = updated
                    mFolderOnly = false
                    mBreadcrumbs = listOf(CloudBreadcrumb(mSnapshot?.rootHandle, "Supported Docs"))
                } else {
                    gAccessConfig = updated
                    gFolderOnly = false
                    gBreadcrumbs = listOf(CloudBreadcrumb(null, "Supported Docs"))
                    refreshGoogleDrive()
                }
                accessDialogProvider = null
            },
            onDismiss = { accessDialogProvider = null }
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

private data class MegaTreeIndex(
    val recursiveDocCounts: Map<String, Int>,
    val visibleChildFolderCounts: Map<String, Int>,
    val allowedSubtreeIds: Set<String>?,
    val selectableFolders: List<SelectableCloudFolder>
)

private fun buildMegaTreeIndex(
    snap: MegaCloudSnapshot?,
    config: CloudAccessConfig
): MegaTreeIndex {
    if (snap == null) {
        return MegaTreeIndex(emptyMap(), emptyMap(), null, emptyList())
    }
    val directDocCounts = HashMap<String, Int>()
    snap.files.forEach { node ->
        if (SupportedCloudFiles.isAllowed(node.item, config.allowedCategories)) {
            directDocCounts[node.parentId] = (directDocCounts[node.parentId] ?: 0) + 1
        }
    }

    val childrenByParent = HashMap<String, MutableList<MegaFolderNode>>()
    snap.folders.forEach { folder ->
        childrenByParent.getOrPut(folder.parentId) { mutableListOf() }.add(folder)
    }
    childrenByParent.values.forEach { list -> list.sortBy { it.name.lowercase(Locale.US) } }

    val recursiveCache = HashMap<String, Int>()
    val visiting = HashSet<String>()
    fun calcRecursiveCount(folderId: String): Int {
        recursiveCache[folderId]?.let { return it }
        if (!visiting.add(folderId)) return 0
        var total = directDocCounts[folderId] ?: 0
        childrenByParent[folderId].orEmpty().forEach { child ->
            total += calcRecursiveCount(child.id)
        }
        visiting.remove(folderId)
        recursiveCache[folderId] = total
        return total
    }
    snap.folders.forEach { calcRecursiveCount(it.id) }
    snap.rootHandle?.let { calcRecursiveCount(it) }

    val visibleChildFolderCounts = HashMap<String, Int>()
    snap.folders.forEach { folder ->
        val count = childrenByParent[folder.id].orEmpty().count { child ->
            !config.hideEmptyOrMediaFolders || (recursiveCache[child.id] ?: 0) > 0
        }
        visibleChildFolderCounts[folder.id] = count
    }

    val allowedSubtreeIds = if (config.restrictToSelectedFolders && config.allowedFolderIds.isNotEmpty()) {
        val allowed = HashSet<String>()
        val queue = ArrayDeque<String>()
        config.allowedFolderIds.forEach { id ->
            if (allowed.add(id)) queue.addLast(id)
        }
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            childrenByParent[cur].orEmpty().forEach { child ->
                if (allowed.add(child.id)) queue.addLast(child.id)
            }
        }
        allowed
    } else null

    val selectable = mutableListOf<SelectableCloudFolder>()
    val visitedTree = HashSet<String>()
    fun walkTree(parentId: String, depth: Int) {
        childrenByParent[parentId].orEmpty().forEach { folder ->
            if (visitedTree.add(folder.id)) {
                val docs = recursiveCache[folder.id] ?: 0
                if (!config.hideEmptyOrMediaFolders || docs > 0 || folder.id in config.allowedFolderIds) {
                    val label = when {
                        docs > 0 -> "$docs doc${if (docs == 1) "" else "s"}"
                        else -> "Empty"
                    }
                    selectable.add(
                        SelectableCloudFolder(
                            id = folder.id,
                            name = folder.name,
                            depth = depth.coerceAtMost(4),
                            docCountLabel = label
                        )
                    )
                    walkTree(folder.id, depth + 1)
                }
            }
        }
    }
    snap.rootHandle?.let { walkTree(it, 0) }
    // Ensure any top-level/shared folder not under rootHandle is also appended cleanly
    snap.folders.forEach { folder ->
        if (folder.id !in visitedTree) {
            val docs = recursiveCache[folder.id] ?: 0
            if (!config.hideEmptyOrMediaFolders || docs > 0 || folder.id in config.allowedFolderIds) {
                visitedTree.add(folder.id)
                selectable.add(
                    SelectableCloudFolder(
                        id = folder.id,
                        name = folder.name,
                        depth = 0,
                        docCountLabel = if (docs > 0) "$docs doc${if (docs == 1) "" else "s"}" else "Empty"
                    )
                )
                walkTree(folder.id, 1)
            }
        }
    }

    return MegaTreeIndex(
        recursiveDocCounts = recursiveCache,
        visibleChildFolderCounts = visibleChildFolderCounts,
        allowedSubtreeIds = allowedSubtreeIds,
        selectableFolders = selectable
    )
}

@Composable
private fun CloudBrowserContentList(
    entries: List<CloudEntry>,
    loading: Boolean,
    isGridView: Boolean,
    darkTheme: Boolean,
    accent: Color,
    restoreBusy: Boolean,
    emptyTitle: String,
    emptySubtitle: String,
    emptyActionLabel: String?,
    onEmptyAction: (() -> Unit)?,
    isSearch: Boolean,
    onOpenFolder: (CloudEntry.Folder) -> Unit,
    onViewFile: (DriveFileItem) -> Unit,
    onImportFile: (DriveFileItem) -> Unit,
    onRestoreBackup: (DriveFileItem) -> Unit,
    onDeleteFile: (DriveFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        loading && entries.isEmpty() -> {
            Box(
                modifier = modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        entries.isEmpty() -> {
            Box(
                modifier = modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CloudEmptyStateView(
                    title = emptyTitle,
                    subtitle = emptySubtitle,
                    accent = accent,
                    isSearch = isSearch,
                    actionLabel = emptyActionLabel,
                    onAction = onEmptyAction
                )
            }
        }
        isGridView -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is CloudEntry.Folder -> CompactCloudFolderGridTile(
                            folder = entry,
                            darkTheme = darkTheme,
                            onClick = { onOpenFolder(entry) }
                        )
                        is CloudEntry.FileItem -> CompactCloudFileGridTile(
                            file = entry.item,
                            accent = accent,
                            darkTheme = darkTheme,
                            restoreBusy = restoreBusy,
                            onView = { onViewFile(entry.item) },
                            onImport = { onImportFile(entry.item) },
                            onRestoreBackup = { onRestoreBackup(entry.item) },
                            onDelete = { onDeleteFile(entry.item) }
                        )
                    }
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp)
            ) {
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is CloudEntry.Folder -> CompactCloudFolderRow(
                            folder = entry,
                            darkTheme = darkTheme,
                            onClick = { onOpenFolder(entry) }
                        )
                        is CloudEntry.FileItem -> CompactCloudFileRow(
                            file = entry.item,
                            accent = accent,
                            darkTheme = darkTheme,
                            restoreBusy = restoreBusy,
                            onView = { onViewFile(entry.item) },
                            onImport = { onImportFile(entry.item) },
                            onRestoreBackup = { onRestoreBackup(entry.item) },
                            onDelete = { onDeleteFile(entry.item) }
                        )
                    }
                }
            }
        }
    }
}

private fun formatEntrySummary(entries: List<CloudEntry>): String {
    if (entries.isEmpty()) return ""
    val folders = entries.count { it is CloudEntry.Folder }
    val files = entries.count { it is CloudEntry.FileItem }
    return when {
        folders > 0 && files > 0 -> "$folders folder${if (folders == 1) "" else "s"} · $files file${if (files == 1) "" else "s"}"
        folders > 0 -> "$folders folder${if (folders == 1) "" else "s"}"
        else -> "$files file${if (files == 1) "" else "s"}"
    }
}
