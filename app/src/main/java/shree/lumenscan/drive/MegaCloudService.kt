package shree.lumenscan.drive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import shree.lumenscan.model.CloudProvider
import shree.lumenscan.model.DriveFileItem
import shree.lumenscan.utils.AppConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class MegaSession(
    val email: String,
    val sid: String,
    val masterKey: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MegaSession) return false
        return email == other.email && sid == other.sid && masterKey.contentEquals(other.masterKey)
    }

    override fun hashCode(): Int {
        var result = email.hashCode()
        result = 31 * result + sid.hashCode()
        result = 31 * result + masterKey.contentHashCode()
        return result
    }
}

data class MegaFileNode(
    val item: DriveFileItem,
    val parentId: String,
    val aesKey: ByteArray,
    val nonce: ByteArray
)

data class MegaQuotaInfo(
    val usedBytes: Long,
    val totalBytes: Long
)

data class MegaFolderNode(
    val id: String,
    val name: String,
    val parentId: String,
    val modifiedTime: String,
    val childFolderCount: Int = 0,
    val childFileCount: Int = 0
)

data class MegaCloudSnapshot(
    val rootHandle: String?,
    val lumenFolderHandle: String?,
    val files: List<MegaFileNode>,
    val folders: List<MegaFolderNode> = emptyList()
)

/**
 * Pure-Kotlin, zero-bloat End-to-End Encrypted MEGA Cloud client (supports v1 & v2 accounts + TOTP 2FA).
 * Session tokens & master keys are persisted encrypted via Android Keystore AES-256-GCM; plaintext passwords are never stored.
 */
object MegaCloudService {
    private const val MEGA_API_BASE = "https://g.api.mega.co.nz/cs"
    private const val FOLDER_NAME = AppConstants.DEFAULT_FALLBACK_NAME
    private const val MAX_UPLOAD_BYTES = 64L * 1024L * 1024L
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "lumenscan_mega_session_aes_gcm_v1"
    private const val VAULT_PREFS = "lumenscan_mega_vault"
    private const val VAULT_KEY = "enc_session"

    private val seqCounter = AtomicInteger(100_000 + SecureRandom().nextInt(800_000))
    private val secureRandom = SecureRandom()

    class MegaMfaRequiredException :
        RuntimeException("2FA verification code required for this MEGA account.")

    class MegaSessionExpiredException :
        RuntimeException("MEGA session expired. Please sign in again.")

    // --- Secure Android Keystore Session Persistence (No plaintext password stored) ---

    fun saveSession(context: Context, session: MegaSession) {
        runCatching {
            val payload = JSONObject().apply {
                put("email", session.email)
                put("sid", session.sid)
                put("mk", b64UrlEncode(session.masterKey))
            }.toString().toByteArray(Charsets.UTF_8)

            val secretKey = getOrCreateVaultKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val enc = cipher.doFinal(payload)

            val combined = ByteArray(1 + iv.size + enc.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(enc, 0, combined, 1 + iv.size, enc.size)

            context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(VAULT_KEY, Base64.encodeToString(combined, Base64.NO_WRAP))
                .apply()
        }
    }

    fun loadSavedSession(context: Context): MegaSession? = runCatching {
        val raw = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
            .getString(VAULT_KEY, null) ?: return null
        val combined = Base64.decode(raw, Base64.NO_WRAP)
        if (combined.size < 16) return null
        val ivLen = combined[0].toInt() and 0xFF
        if (ivLen < 12 || combined.size <= 1 + ivLen) return null
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val enc = combined.copyOfRange(1 + ivLen, combined.size)

        val secretKey = getOrCreateVaultKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val plain = String(cipher.doFinal(enc), Charsets.UTF_8)
        val obj = JSONObject(plain)
        val email = obj.optString("email").trim()
        val sid = obj.optString("sid").trim()
        val mk = b64UrlDecode(obj.optString("mk"))
        if (email.isBlank() || sid.isBlank() || mk.size != 16) return null
        MegaSession(email = email, sid = sid, masterKey = mk)
    }.getOrNull()

    fun clearSavedSession(context: Context) {
        context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(VAULT_KEY)
            .apply()
    }

    private fun getOrCreateVaultKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    // --- Direct MEGA End-to-End Encrypted Login (v2 PBKDF2-HMAC-SHA512 + v1 fallback + 2FA) ---

    suspend fun login(
        email: String,
        password: String,
        mfaCode: String? = null
    ): MegaSession = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase(Locale.US)
        if (!cleanEmail.contains("@") || password.isEmpty()) {
            throw IllegalArgumentException("Enter your MEGA email and password.")
        }

        // Step 1: Pre-login account version & salt check (us0)
        val preReq = JSONArray().put(
            JSONObject().apply {
                put("a", "us0")
                put("user", cleanEmail)
            }
        )
        val preArr = postMegaApi(preReq, sid = null)
        val preRes = preArr.optJSONObject(0)
            ?: throw RuntimeException("MEGA account lookup failed. Please check your email and internet.")
        val version = preRes.optInt("v", 1)

        val passwordKey: ByteArray
        val userHash: String
        if (version >= 2) {
            val saltStr = preRes.optString("s")
            if (saltStr.isBlank()) {
                throw RuntimeException("MEGA account not found. Please check your email.")
            }
            val salt = b64UrlDecode(saltStr)
            val derived = derivePbkdf2HmacSha512(password, salt, iterations = 100_000, keyLengthBytes = 32)
            passwordKey = derived.copyOfRange(0, 16)
            userHash = b64UrlEncode(derived.copyOfRange(16, 32))
        } else {
            passwordKey = prepareKeyV1(password.toByteArray(Charsets.UTF_8))
            userHash = stringHashV1(cleanEmail.toByteArray(Charsets.UTF_8), passwordKey)
        }

        // Step 2: Authenticate (us) with optional 6-digit TOTP 2FA code
        val loginObj = JSONObject().apply {
            put("a", "us")
            put("user", cleanEmail)
            put("uh", userHash)
            val cleanMfa = mfaCode?.filter { it.isDigit() }.orEmpty()
            if (cleanMfa.isNotEmpty()) {
                put("mfa", cleanMfa)
            }
        }
        val loginArr = postMegaApi(JSONArray().put(loginObj), sid = null)
        val loginRes = loginArr.optJSONObject(0)
            ?: throw RuntimeException("Unexpected MEGA login response. Please try again.")

        val encMasterKeyStr = loginRes.optString("k")
        if (encMasterKeyStr.isBlank()) {
            throw RuntimeException("MEGA login did not return an account key.")
        }
        val encMasterKeyRaw = b64UrlDecode(encMasterKeyStr)
        if (encMasterKeyRaw.size < 16) {
            throw RuntimeException("Invalid MEGA master key format.")
        }
        val masterKey = aesEcbDecrypt(encMasterKeyRaw.copyOfRange(0, 16), passwordKey)

        // Support both RSA-encrypted csid (standard) and direct tsid fallback
        val tsidStr = loginRes.optString("tsid")
        val csidStr = loginRes.optString("csid")
        val encPrivkStr = loginRes.optString("privk")

        val verifiedSid: String = if (csidStr.isNotBlank() && encPrivkStr.isNotBlank()) {
            val encPrivkRaw = b64UrlDecode(encPrivkStr)
            val alignedPrivkLen = encPrivkRaw.size - (encPrivkRaw.size % 16)
            if (alignedPrivkLen < 32) {
                throw RuntimeException("Invalid MEGA private key payload.")
            }
            val privkPlain = aesEcbDecrypt(encPrivkRaw.copyOfRange(0, alignedPrivkLen), masterKey)

            // Parse RSA private key MPIs: p, q, d, u
            var offset = 0
            val (p, next1) = readMpi(privkPlain, offset)
            offset = next1
            val (q, next2) = readMpi(privkPlain, offset)
            offset = next2
            val (d, _) = readMpi(privkPlain, offset)

            // Decrypt RSA-encrypted session ID (csid).
            // In MEGA's protocol, the 43-byte raw SID starts at byte 0 of the unsigned decrypted BigInteger
            // (not left-padded to modulus length unless the SID itself began with 0x00).
            val csidBytes = b64UrlDecode(csidStr)
            val (cipherInt, _) = readMpi(csidBytes, 0)
            val modulus = p.multiply(q)
            val plainInt = cipherInt.modPow(d, modulus)
            val rawUnsigned = bigIntToUnsignedBytes(plainInt)
            val modByteLen = (modulus.bitLength() + 7) / 8

            val candidates = linkedSetOf<String>()
            if (rawUnsigned.size >= 43) {
                // Candidate 1 (standard MegaApiClient / megajs / go-mega format — 99.6% of logins)
                candidates.add(b64UrlEncode(rawUnsigned.copyOfRange(0, 43)))
            }
            // Candidate 2 (if real SID started with a single 0x00 byte)
            if (rawUnsigned.size >= 42) {
                val leadOne = ByteArray(43)
                System.arraycopy(rawUnsigned, 0, leadOne, 1, 42)
                candidates.add(b64UrlEncode(leadOne))
            }
            // Candidate 3 (modulus-length padded fallback)
            val plainPadded = bigIntToFixedUnsignedBytes(plainInt, modByteLen)
            if (plainPadded.size >= 43) {
                candidates.add(b64UrlEncode(plainPadded.copyOfRange(0, 43)))
            }
            if (candidates.isEmpty()) {
                throw RuntimeException("Could not decode MEGA session key.")
            }

            // Live-verify candidate SIDs via "ug" without swallowing network, 402, or rate-limit errors.
            val chosenSid = verifyCandidateSessionIds(candidates)
                ?: throw RuntimeException("Could not verify MEGA session token. Please try signing in again.")
            chosenSid
        } else if (tsidStr.isNotBlank()) {
            tsidStr
        } else {
            throw RuntimeException("Unexpected MEGA login response (missing session token).")
        }

        MegaSession(email = cleanEmail, sid = verifiedSid, masterKey = masterKey)
    }

    private suspend fun verifyCandidateSessionIds(candidates: Set<String>): String? {
        for (cand in candidates) {
            currentCoroutineContext().ensureActive()
            try {
                val ugRes = postMegaApi(JSONArray().put(JSONObject().put("a", "ug")), sid = cand)
                if (ugRes.optJSONObject(0) != null) return cand
            } catch (_: MegaSessionExpiredException) {
                // Wrong leading-zero alignment candidate; try next candidate SID
            } catch (ce: CancellationException) {
                throw ce
            }
        }
        return null
    }

    suspend fun fetchQuota(session: MegaSession): MegaQuotaInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONArray().put(
                JSONObject().apply {
                    put("a", "uq")
                    put("strg", 1)
                }
            )
            val res = postMegaApi(req, session.sid).getJSONObject(0)
            val used = res.optLong("cstrg", 0L).coerceAtLeast(0L)
            val total = res.optLong("mstrg", 0L).coerceAtLeast(0L)
            if (total > 0L) MegaQuotaInfo(usedBytes = used, totalBytes = total) else null
        }.getOrNull()
    }

    suspend fun fetchFullCloudTree(session: MegaSession): MegaCloudSnapshot =
        fetchCloudSnapshot(session = session, folderOnly = false, searchQuery = "")

    suspend fun fetchCloudSnapshot(
        session: MegaSession,
        folderOnly: Boolean,
        searchQuery: String
    ): MegaCloudSnapshot = withContext(Dispatchers.IO) {
        val req = JSONArray().put(
            JSONObject().apply {
                put("a", "f")
                put("c", 1)
            }
        )
        val res = postMegaApi(req, session.sid).getJSONObject(0)
        val nodes = res.optJSONArray("f") ?: return@withContext MegaCloudSnapshot(null, null, emptyList(), emptyList())

        var rootHandle: String? = null
        var lumenFolderHandle: String? = null
        val trashHandles = HashSet<String>()
        val parentMap = HashMap<String, String>()

        // Pass 1: Locate Cloud Drive root (t=2), Rubbish Bin (t=4), and parent map
        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: continue
            val handle = n.optString("h")
            val parent = n.optString("p")
            val type = n.optInt("t", -1)
            if (handle.isNotEmpty() && parent.isNotEmpty()) {
                parentMap[handle] = parent
            }
            if (type == 2) {
                rootHandle = handle
            } else if (type == 4) {
                trashHandles.add(handle)
            }
        }

        fun isInsideTrash(handle: String): Boolean {
            var cur: String? = handle
            var hops = 0
            while (cur != null && hops < 32) {
                if (trashHandles.contains(cur)) return true
                cur = parentMap[cur]
                hops++
            }
            return false
        }

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        // Pass 2: Decrypt all non-trashed folder nodes (t=1)
        val rawFolders = mutableListOf<MegaFolderNode>()
        val folderChildCounts = HashMap<String, Int>()
        val fileChildCounts = HashMap<String, Int>()

        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: continue
            if (n.optInt("t", -1) != 1) continue
            val handle = n.optString("h")
            val parent = n.optString("p")
            if (handle.isBlank() || isInsideTrash(handle)) continue
            val keyPart = n.optString("k").substringAfter(':', "")
            val attrStr = n.optString("a")
            if (keyPart.isBlank() || attrStr.isBlank()) continue
            val folderName = runCatching {
                val encKey = b64UrlDecode(keyPart)
                if (encKey.size != 16) return@runCatching null
                val folderKey = aesEcbDecrypt(encKey, session.masterKey)
                decryptAttributesName(attrStr, folderKey)
            }.getOrNull() ?: continue
            if (parent == rootHandle && folderName.equals(FOLDER_NAME, ignoreCase = true)) {
                lumenFolderHandle = handle
            }
            val tsSec = n.optLong("ts", 0L)
            val modified = if (tsSec > 0L) isoFmt.format(Date(tsSec * 1000L)) else ""
            rawFolders.add(
                MegaFolderNode(
                    id = handle,
                    name = folderName,
                    parentId = parent,
                    modifiedTime = modified
                )
            )
            folderChildCounts[parent] = (folderChildCounts[parent] ?: 0) + 1
        }

        // Pass 3: Decrypt matching PDF, Image & Backup ZIP file nodes (t=0)
        val queryLower = searchQuery.trim().lowercase(Locale.US)
        val fileNodes = mutableListOf<MegaFileNode>()

        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: continue
            if (n.optInt("t", -1) != 0) continue // files only
            val handle = n.optString("h")
            val parent = n.optString("p")
            if (handle.isBlank() || isInsideTrash(handle)) continue
            if (folderOnly && lumenFolderHandle != null && parent != lumenFolderHandle) continue
            if (folderOnly && lumenFolderHandle == null) continue

            val keyPart = n.optString("k").substringAfter(':', "")
            val attrStr = n.optString("a")
            if (keyPart.isBlank() || attrStr.isBlank()) continue

            val parsed = runCatching {
                val encKey = b64UrlDecode(keyPart)
                if (encKey.size != 32) return@runCatching null
                val rawKey = aesEcbDecrypt(encKey, session.masterKey)
                val aesKey = ByteArray(16) { idx ->
                    (rawKey[idx].toInt() xor rawKey[idx + 16].toInt()).toByte()
                }
                val nonce = rawKey.copyOfRange(16, 24)
                val name = decryptAttributesName(attrStr, aesKey) ?: return@runCatching null
                val mime = SupportedCloudFiles.inferSupportedMimeType(name) ?: return@runCatching null
                if (queryLower.isNotEmpty() && !name.lowercase(Locale.US).contains(queryLower)) {
                    return@runCatching null
                }
                val sizeBytes = n.optLong("s", 0L).coerceAtLeast(0L)
                val tsSec = n.optLong("ts", 0L)
                val modified = if (tsSec > 0L) isoFmt.format(Date(tsSec * 1000L)) else ""
                MegaFileNode(
                    item = DriveFileItem(
                        id = handle,
                        name = name,
                        mimeType = mime,
                        sizeBytes = sizeBytes,
                        modifiedTime = modified,
                        webViewLink = null,
                        provider = CloudProvider.MEGA
                    ),
                    parentId = parent,
                    aesKey = aesKey,
                    nonce = nonce
                )
            }.getOrNull()

            if (parsed != null) {
                fileNodes.add(parsed)
                fileChildCounts[parent] = (fileChildCounts[parent] ?: 0) + 1
            }
        }

        // Normalize parentId for any valid non-trashed shared/inbox node so the tree never orphans items
        val knownFolderIds = rawFolders.mapTo(HashSet()) { it.id }
        val normalizedFolders = rawFolders.map { folder ->
            val resolvedParent = if (rootHandle != null &&
                folder.parentId != rootHandle &&
                folder.parentId !in knownFolderIds
            ) {
                rootHandle
            } else {
                folder.parentId
            }
            if (resolvedParent == folder.parentId) folder else folder.copy(parentId = resolvedParent)
        }
        val normalizedFiles = fileNodes.map { node ->
            val resolvedParent = if (rootHandle != null &&
                node.parentId != rootHandle &&
                node.parentId !in knownFolderIds
            ) {
                rootHandle
            } else {
                node.parentId
            }
            if (resolvedParent == node.parentId) node else node.copy(parentId = resolvedParent)
        }

        val normFolderCounts = HashMap<String, Int>()
        normalizedFolders.forEach { f ->
            normFolderCounts[f.parentId] = (normFolderCounts[f.parentId] ?: 0) + 1
        }
        val normFileCounts = HashMap<String, Int>()
        normalizedFiles.forEach { f ->
            normFileCounts[f.parentId] = (normFileCounts[f.parentId] ?: 0) + 1
        }

        val enrichedFolders = normalizedFolders
            .map { folder ->
                folder.copy(
                    childFolderCount = normFolderCounts[folder.id] ?: 0,
                    childFileCount = normFileCounts[folder.id] ?: 0
                )
            }
            .sortedBy { it.name.lowercase(Locale.US) }

        val sortedFiles = normalizedFiles.sortedByDescending { it.item.modifiedTime }
        MegaCloudSnapshot(
            rootHandle = rootHandle,
            lumenFolderHandle = lumenFolderHandle,
            files = sortedFiles,
            folders = enrichedFolders
        )
    }

    suspend fun ensureLumenScanFolder(session: MegaSession): String = withContext(Dispatchers.IO) {
        val snap = fetchCloudSnapshot(session, folderOnly = true, searchQuery = "")
        if (!snap.lumenFolderHandle.isNullOrBlank()) {
            return@withContext snap.lumenFolderHandle
        }
        val rootId = snap.rootHandle ?: throw RuntimeException("Could not locate MEGA Cloud Drive root.")
        val folderKey = ByteArray(16).also { secureRandom.nextBytes(it) }
        val encAttr = encryptAttributes(FOLDER_NAME, folderKey)
        val encKey = aesEcbEncrypt(folderKey, session.masterKey)

        val nodeObj = JSONObject().apply {
            put("h", "xxxxxxxx")
            put("t", 1)
            put("a", encAttr)
            put("k", b64UrlEncode(encKey))
        }
        val req = JSONArray().put(
            JSONObject().apply {
                put("a", "p")
                put("t", rootId)
                put("n", JSONArray().put(nodeObj))
            }
        )
        val res = postMegaApi(req, session.sid).getJSONObject(0)
        val createdArr = res.optJSONArray("f")
        if (createdArr != null && createdArr.length() > 0) {
            return@withContext createdArr.getJSONObject(0).getString("h")
        }
        throw RuntimeException("Failed to create LumenScan folder on MEGA.")
    }

    const val BACKUPS_FOLDER_NAME = "Backups"

    suspend fun ensureBackupsFolder(session: MegaSession): String = withContext(Dispatchers.IO) {
        val snap = fetchCloudSnapshot(session, folderOnly = false, searchQuery = "")
        val lumenHandle = snap.lumenFolderHandle ?: ensureLumenScanFolder(session)
        val existing = snap.folders.firstOrNull {
            it.parentId == lumenHandle && it.name.equals(BACKUPS_FOLDER_NAME, ignoreCase = true)
        }
        if (existing != null) return@withContext existing.id

        val folderKey = ByteArray(16).also { secureRandom.nextBytes(it) }
        val encAttr = encryptAttributes(BACKUPS_FOLDER_NAME, folderKey)
        val encKey = aesEcbEncrypt(folderKey, session.masterKey)
        val nodeObj = JSONObject().apply {
            put("h", "xxxxxxxx")
            put("t", 1)
            put("a", encAttr)
            put("k", b64UrlEncode(encKey))
        }
        val req = JSONArray().put(
            JSONObject().apply {
                put("a", "p")
                put("t", lumenHandle)
                put("n", JSONArray().put(nodeObj))
            }
        )
        val res = postMegaApi(req, session.sid).getJSONObject(0)
        val createdArr = res.optJSONArray("f")
        if (createdArr != null && createdArr.length() > 0) {
            return@withContext createdArr.getJSONObject(0).getString("h")
        }
        throw RuntimeException("Failed to create Backups folder inside $FOLDER_NAME on MEGA.")
    }

    suspend fun listBackupZips(session: MegaSession): List<MegaFileNode> = withContext(Dispatchers.IO) {
        val snap = fetchCloudSnapshot(session, folderOnly = false, searchQuery = "")
        val lumenHandle = snap.lumenFolderHandle ?: return@withContext emptyList()
        val backupsHandle = snap.folders.firstOrNull {
            it.parentId == lumenHandle && it.name.equals(BACKUPS_FOLDER_NAME, ignoreCase = true)
        }?.id
        snap.files
            .filter { node ->
                val inTarget = node.parentId == lumenHandle || (backupsHandle != null && node.parentId == backupsHandle)
                inTarget && node.item.name.lowercase(Locale.US).endsWith(".zip")
            }
            .sortedByDescending { it.item.modifiedTime }
    }

    suspend fun uploadPdf(
        session: MegaSession,
        file: File,
        displayName: String,
        targetFolderHandle: String? = null,
        mimeType: String = "application/pdf",
        onProgress: ((bytesSent: Long, totalBytes: Long) -> Unit)? = null
    ): DriveFileItem = withContext(Dispatchers.IO) {
        val folderHandle = targetFolderHandle ?: ensureLumenScanFolder(session)
        if (!file.exists() || !file.isFile) {
            throw IllegalArgumentException("Upload file does not exist.")
        }
        val fileLength = file.length()
        if (fileLength > MAX_UPLOAD_BYTES) {
            throw IllegalArgumentException("File exceeds 64 MB upload limit (${fileLength / (1024 * 1024)} MB).")
        }
        val plainBytes = file.readBytes()
        val fileSize = plainBytes.size.toLong()

        // 1. Request upload URL from MEGA
        val upReq = JSONArray().put(
            JSONObject().apply {
                put("a", "u")
                put("s", fileSize)
            }
        )
        val upRes = postMegaApi(upReq, session.sid).getJSONObject(0)
        val uploadBaseUrl = enforceTrustedMegaHttpsUrl(upRes.getString("p"))

        // 2. Generate random 16-byte AES key + 8-byte CTR nonce
        val aesKey = ByteArray(16).also { secureRandom.nextBytes(it) }
        val nonce = ByteArray(8).also { secureRandom.nextBytes(it) }

        // 3. Encrypt payload with AES-128-CTR and compute MEGA condensed chunked CBC-MAC
        val iv16 = ByteArray(16).apply { System.arraycopy(nonce, 0, this, 0, 8) }
        val ctrCipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv16))
        }
        val encryptedBytes = ctrCipher.doFinal(plainBytes)
        val metaMac = computeMegaMetaMac(plainBytes, aesKey, nonce)

        // 4. Upload encrypted stream to MEGA upload endpoint at offset 0 with live progress & cancel support
        val conn = (URL("$uploadBaseUrl/0").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 25_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/octet-stream")
            setFixedLengthStreamingMode(encryptedBytes.size)
        }
        val completionHandle = try {
            val totalEnc = encryptedBytes.size.toLong().coerceAtLeast(1L)
            val chunkSize = 32 * 1024
            var offset = 0
            var lastReported = -1L
            val step = (totalEnc / 100L).coerceAtLeast(64L * 1024L)
            conn.outputStream.use { out ->
                while (offset < encryptedBytes.size) {
                    currentCoroutineContext().ensureActive()
                    val len = minOf(chunkSize, encryptedBytes.size - offset)
                    out.write(encryptedBytes, offset, len)
                    offset += len
                    val sent = offset.toLong()
                    if (onProgress != null && (sent - lastReported >= step || sent >= totalEnc)) {
                        lastReported = sent
                        onProgress(sent.coerceAtMost(totalEnc), totalEnc)
                    }
                }
                out.flush()
            }
            currentCoroutineContext().ensureActive()
            val upCode = conn.responseCode
            val resp = readStream(if (upCode in 200..299) conn.inputStream else conn.errorStream).trim()
            if (upCode !in 200..299 || resp.isBlank() || resp.startsWith("-")) {
                if (upCode >= 500) {
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "MEGA Upload",
                        httpCode = upCode,
                        detail = "Upload failed (HTTP $upCode)"
                    )
                }
                throw RuntimeException("MEGA upload failed ($upCode)")
            }
            resp
        } finally {
            conn.disconnect()
        }

        // 5. Pack 32-byte key: [aesKey XOR (nonce||metaMac), nonce, metaMac] -> encrypt with masterKey
        val rawFileKey = ByteArray(32)
        for (i in 0 until 8) {
            rawFileKey[i] = (aesKey[i].toInt() xor nonce[i].toInt()).toByte()
            rawFileKey[8 + i] = (aesKey[8 + i].toInt() xor metaMac[i].toInt()).toByte()
            rawFileKey[16 + i] = nonce[i]
            rawFileKey[24 + i] = metaMac[i]
        }
        val encFileKey = aesEcbEncrypt(rawFileKey, session.masterKey)
        val safeDisplayName = displayName.trim().ifEmpty { "$FOLDER_NAME.pdf" }
        val encAttr = encryptAttributes(safeDisplayName, aesKey)

        // 6. Commit uploaded file node into LumenScan folder
        val commitReq = JSONArray().put(
            JSONObject().apply {
                put("a", "p")
                put("t", folderHandle)
                put(
                    "n",
                    JSONArray().put(
                        JSONObject().apply {
                            put("h", completionHandle)
                            put("t", 0)
                            put("a", encAttr)
                            put("k", b64UrlEncode(encFileKey))
                        }
                    )
                )
            }
        )
        val commitRes = postMegaApi(commitReq, session.sid).getJSONObject(0)
        val createdHandle = commitRes.optJSONArray("f")?.optJSONObject(0)?.optString("h")
            ?.ifBlank { completionHandle } ?: completionHandle

        DriveFileItem(
            id = createdHandle,
            name = safeDisplayName,
            mimeType = mimeType,
            sizeBytes = fileSize,
            modifiedTime = "",
            webViewLink = null,
            provider = CloudProvider.MEGA
        )
    }

    suspend fun downloadFile(
        session: MegaSession,
        node: MegaFileNode,
        targetFile: File,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        val req = JSONArray().put(
            JSONObject().apply {
                put("a", "g")
                put("g", 1)
                put("n", node.item.id)
            }
        )
        val res = postMegaApi(req, session.sid).getJSONObject(0)
        val downloadUrl = enforceTrustedMegaHttpsUrl(res.getString("g"))

        val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 25_000
            readTimeout = 90_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                    source = "MEGA Download",
                    httpCode = code,
                    detail = "Chunk download failed"
                )
                throw RuntimeException("MEGA download failed ($code)")
            }

            val totalBytes = node.item.sizeBytes.takeIf { it > 0L } ?: conn.contentLengthLong.takeIf { it > 0L } ?: 0L
            val iv16 = ByteArray(16).apply { System.arraycopy(node.nonce, 0, this, 0, 8) }
            val ctrCipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(node.aesKey, "AES"), IvParameterSpec(iv16))
            }
            targetFile.parentFile?.mkdirs()
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
            runCatching { if (tempFile.exists()) tempFile.delete() }
            var committed = false
            try {
                val buf = ByteArray(32 * 1024)
                var readTotal = 0L
                var lastReport = -1L
                val step = if (totalBytes > 0L) (totalBytes / 100L).coerceAtLeast(64L * 1024L) else 128L * 1024L
                CipherInputStream(conn.inputStream, ctrCipher).use { input ->
                    tempFile.outputStream().use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            if (onProgress != null && (readTotal - lastReport >= step || (totalBytes > 0L && readTotal >= totalBytes))) {
                                lastReport = readTotal
                                onProgress(readTotal, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }
                if (node.item.sizeBytes > 0L && tempFile.length() != node.item.sizeBytes) {
                    throw RuntimeException("Incomplete MEGA download (${tempFile.length()} / ${node.item.sizeBytes} bytes)")
                }
                if (targetFile.exists()) runCatching { targetFile.delete() }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                committed = true
                targetFile
            } finally {
                if (!committed) runCatching { tempFile.delete() }
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun deleteFile(session: MegaSession, nodeHandle: String) = withContext(Dispatchers.IO) {
        val req = JSONArray().put(
            JSONObject().apply {
                put("a", "d")
                put("n", nodeHandle)
            }
        )
        postMegaApi(req, session.sid)
    }

    // --- Internal MEGA RPC Transport & Crypto Primitives ---

    /**
     * Solves MEGA's X-Hashcash proof-of-work challenge (HTTP 402 anti-bot verification).
     * Supports both 4-part ("1:<easiness>:<timestamp>:<token>") and 3-part ("1:<easiness>:<token>") headers.
     * Shares one read-only 12 MB token buffer across up to 4 worker threads for fast mobile solving
     * while honoring cancellation immediately.
     */
    internal fun solveHashcashChallenge(
        challengeHeader: String,
        isCancelled: () -> Boolean = { false }
    ): String? {
        val parts = challengeHeader.trim().split(":")
        val easiness: Int
        val token: String
        when {
            parts.size >= 4 -> {
                easiness = parts[1].trim().toIntOrNull() ?: return null
                token = parts[3].trim()
            }
            parts.size == 3 -> {
                easiness = parts[1].trim().toIntOrNull() ?: return null
                token = parts[2].trim()
            }
            else -> return null
        }
        if (easiness !in 1..255 || token.isEmpty()) return null

        val exp = (easiness shr 6) * 7 + 3
        val mantissa = ((easiness and 63) shl 1) + 1
        val threshold = mantissa.toLong() shl exp

        val tokenBytes = runCatching { b64UrlDecode(token) }.getOrNull() ?: return null
        if (tokenBytes.isEmpty()) return null

        val slotLen = 48
        val slots = 262_144
        val tokenBuf = try {
            val slot = ByteArray(slotLen) { i -> tokenBytes[i % tokenBytes.size] }
            ByteArray(slots * slotLen).also { buf ->
                for (s in 0 until slots) {
                    System.arraycopy(slot, 0, buf, s * slotLen, slotLen)
                }
            }
        } catch (_: OutOfMemoryError) {
            return null
        }

        val maxIterations = 2_000_000
        val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        val solution = AtomicReference<String?>(null)
        val aborted = AtomicBoolean(false)

        fun searchWorker(workerId: Int) {
            val md = runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull() ?: return
            val nonce = ByteArray(4)
            var counter = workerId
            var localIter = 0
            while (counter < maxIterations && solution.get() == null && !aborted.get()) {
                if ((localIter and 0x3F) == 0 && (isCancelled() || Thread.currentThread().isInterrupted)) {
                    aborted.set(true)
                    return
                }
                nonce[0] = (counter ushr 24).toByte()
                nonce[1] = (counter ushr 16).toByte()
                nonce[2] = (counter ushr 8).toByte()
                nonce[3] = counter.toByte()

                md.reset()
                md.update(nonce)
                val digest = md.digest(tokenBuf)
                val val32 = ((digest[0].toLong() and 0xFF) shl 24) or
                    ((digest[1].toLong() and 0xFF) shl 16) or
                    ((digest[2].toLong() and 0xFF) shl 8) or
                    (digest[3].toLong() and 0xFF)

                if (val32 <= threshold) {
                    val cash = b64UrlEncode(nonce.copyOf())
                    solution.compareAndSet(null, "1:$token:$cash")
                    return
                }
                counter += workerCount
                localIter++
            }
        }

        if (workerCount == 1) {
            searchWorker(0)
        } else {
            val workers = List(workerCount) { id ->
                Thread({ searchWorker(id) }, "mega-hashcash-$id").apply {
                    isDaemon = true
                    priority = Thread.NORM_PRIORITY - 1
                    start()
                }
            }
            try {
                workers.forEach { it.join() }
            } catch (_: InterruptedException) {
                aborted.set(true)
                workers.forEach { it.interrupt() }
                Thread.currentThread().interrupt()
            }
        }
        return solution.get()
    }

    private suspend fun postMegaApi(commands: JSONArray, sid: String?): JSONArray {
        val callerJob = currentCoroutineContext()[Job]
        var attempt = 0
        var hashcashAttempts = 0
        var activeHashcash: String? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            attempt++
            val seq = seqCounter.incrementAndGet()
            val urlStr = if (sid.isNullOrBlank()) {
                "$MEGA_API_BASE?id=$seq"
            } else {
                "$MEGA_API_BASE?id=$seq&sid=$sid"
            }
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "$FOLDER_NAME-Android")
                if (!activeHashcash.isNullOrBlank()) {
                    setRequestProperty("X-Hashcash", activeHashcash)
                }
            }
            val code: Int
            val body: String
            val challengeHeader: String?
            try {
                conn.outputStream.use { out ->
                    out.write(commands.toString().toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                code = conn.responseCode
                challengeHeader = conn.getHeaderField("X-Hashcash")
                body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream).trim()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: UnknownHostException) {
                throw RuntimeException("No internet connection. Connect to Wi-Fi or mobile data and try again.")
            } catch (_: SocketTimeoutException) {
                if (attempt < 3) {
                    delay(450L * attempt)
                    continue
                }
                throw RuntimeException("MEGA server timed out. Check your connection and try again.")
            } catch (_: SSLException) {
                throw RuntimeException("Secure connection to MEGA failed. Check your device date/time and network.")
            } finally {
                conn.disconnect()
            }

            // Automatic bypass for MEGA HTTP 402 anti-bot challenge (always solves the latest challenge)
            if (code == 402 && !challengeHeader.isNullOrBlank() && hashcashAttempts < 3) {
                hashcashAttempts++
                val solution = withContext(Dispatchers.Default) {
                    solveHashcashChallenge(
                        challengeHeader = challengeHeader,
                        isCancelled = { callerJob?.isActive == false }
                    )
                }
                currentCoroutineContext().ensureActive()
                if (solution != null) {
                    activeHashcash = solution
                    continue
                }
            }

            if (code !in 200..299) {
                if (code == 402) {
                    val detail = if (challengeHeader.isNullOrBlank()) {
                        "HTTP 402 without X-Hashcash challenge header"
                    } else {
                        "HTTP 402 X-Hashcash challenge unresolved after $hashcashAttempts attempt(s)"
                    }
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "MEGA Security Check",
                        httpCode = 402,
                        detail = detail
                    )
                    throw RuntimeException("MEGA security check did not complete. Please sign in once at mega.nz in your browser, then retry.")
                }
                if (code >= 500) {
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "MEGA API",
                        httpCode = code,
                        detail = "MEGA API error (HTTP $code)"
                    )
                }
                throw RuntimeException("MEGA network error (HTTP $code). Check your internet connection.")
            }
            if (body.isEmpty()) {
                if (attempt < 3) {
                    delay(450L * attempt)
                    continue
                }
                throw RuntimeException("Empty response from MEGA server. Please try again.")
            }

            // MEGA returns a single negative integer for top-level errors (e.g. -3 EAGAIN, -15 ESID)
            val topInt = body.toIntOrNull()
            if (topInt != null && topInt < 0) {
                if (topInt == -3 && attempt < 3) {
                    delay(450L * attempt)
                    continue
                }
                throw mapMegaError(topInt)
            }

            val arr = try {
                JSONArray(body)
            } catch (_: Throwable) {
                throw RuntimeException("Unexpected response from MEGA server. Please try again.")
            }
            if (arr.length() > 0) {
                val first = arr.get(0)
                if (first is Number && first.toInt() < 0) {
                    val errCode = first.toInt()
                    if (errCode == -3 && attempt < 3) {
                        delay(450L * attempt)
                        continue
                    }
                    throw mapMegaError(errCode)
                }
            }
            return arr
        }
    }

    private fun mapMegaError(code: Int): RuntimeException = when (code) {
        -26 -> MegaMfaRequiredException()
        -15, -24 -> MegaSessionExpiredException()
        -9 -> RuntimeException("Invalid MEGA email or password. Double-check your credentials.")
        -2 -> RuntimeException("Invalid MEGA request parameters. Check your email format.")
        -11 -> RuntimeException("Access denied by MEGA.")
        -16 -> RuntimeException("This MEGA account is currently blocked or suspended.")
        -17 -> RuntimeException("MEGA storage or transfer quota exceeded.")
        -4 -> RuntimeException("Too many MEGA requests. Please wait a few seconds and try again.")
        -3 -> RuntimeException("MEGA server is busy. Please try again.")
        else -> RuntimeException("MEGA error (code $code).")
    }

    private fun enforceTrustedMegaHttpsUrl(rawUrl: String): String {
        val httpsUrl = rawUrl.trim().replaceFirst("http://", "https://", ignoreCase = true)
        val parsed = URL(httpsUrl)
        val host = parsed.host.lowercase(Locale.US)
        val trusted = host == "mega.co.nz" || host == "mega.nz" ||
            host.endsWith(".mega.co.nz") || host.endsWith(".mega.nz") || host.endsWith(".mega.io")
        if (!parsed.protocol.equals("https", ignoreCase = true) || !trusted) {
            throw SecurityException("Refused untrusted MEGA transfer host: $host")
        }
        return httpsUrl
    }

    private fun computeMegaMetaMac(plain: ByteArray, aesKey: ByteArray, nonce: ByteArray): ByteArray {
        val ecb = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"))
        }
        val masterMac = ByteArray(16)
        var offset = 0
        var chunkIdx = 0

        if (plain.isEmpty()) {
            val chunkMac = ByteArray(16).apply {
                System.arraycopy(nonce, 0, this, 0, 8)
                System.arraycopy(nonce, 0, this, 8, 8)
            }
            for (i in 0 until 16) {
                masterMac[i] = (masterMac[i].toInt() xor chunkMac[i].toInt()).toByte()
            }
            val out = ecb.doFinal(masterMac)
            return condenseMac(out)
        }

        while (offset < plain.size) {
            val chunkSize = if (chunkIdx < 8) (chunkIdx + 1) * 131_072 else 1_048_576
            val end = minOf(offset + chunkSize, plain.size)

            var chunkMac = ByteArray(16).apply {
                System.arraycopy(nonce, 0, this, 0, 8)
                System.arraycopy(nonce, 0, this, 8, 8)
            }
            var pos = offset
            while (pos < end) {
                val blockLen = minOf(16, end - pos)
                for (b in 0 until blockLen) {
                    chunkMac[b] = (chunkMac[b].toInt() xor plain[pos + b].toInt()).toByte()
                }
                chunkMac = ecb.doFinal(chunkMac)
                pos += 16
            }

            for (i in 0 until 16) {
                masterMac[i] = (masterMac[i].toInt() xor chunkMac[i].toInt()).toByte()
            }
            val nextMaster = ecb.doFinal(masterMac)
            System.arraycopy(nextMaster, 0, masterMac, 0, 16)

            offset = end
            chunkIdx++
        }
        return condenseMac(masterMac)
    }

    private fun condenseMac(mac16: ByteArray): ByteArray = ByteArray(8).apply {
        for (i in 0 until 4) {
            this[i] = (mac16[i].toInt() xor mac16[4 + i].toInt()).toByte()
            this[4 + i] = (mac16[8 + i].toInt() xor mac16[12 + i].toInt()).toByte()
        }
    }

    private fun decryptAttributesName(attrB64: String, aesKey: ByteArray): String? {
        val enc = b64UrlDecode(attrB64)
        if (enc.isEmpty() || enc.size % 16 != 0) return null
        val cipher = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(ByteArray(16)))
        }
        val plain = cipher.doFinal(enc)
        var end = plain.size
        while (end > 0 && plain[end - 1].toInt() == 0) end--
        val text = String(plain, 0, end, Charsets.UTF_8)
        if (!text.startsWith("MEGA")) return null
        val json = JSONObject(text.substring(4))
        return json.optString("n").takeIf { it.isNotBlank() }
    }

    private fun encryptAttributes(name: String, aesKey: ByteArray): String {
        val raw = ("MEGA" + JSONObject().put("n", name).toString()).toByteArray(Charsets.UTF_8)
        val paddedLen = if (raw.size % 16 == 0) raw.size else raw.size + (16 - raw.size % 16)
        val padded = raw.copyOf(paddedLen)
        val cipher = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(ByteArray(16)))
        }
        return b64UrlEncode(cipher.doFinal(padded))
    }

    private fun aesEcbDecrypt(data: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        }
        return cipher.doFinal(data)
    }

    private fun aesEcbEncrypt(data: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        }
        return cipher.doFinal(data)
    }

    private fun readMpi(buf: ByteArray, offset: Int): Pair<BigInteger, Int> {
        if (offset + 2 > buf.size) throw RuntimeException("Malformed MEGA RSA key")
        val bitLen = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
        val byteLen = (bitLen + 7) / 8
        val start = offset + 2
        val end = start + byteLen
        if (end > buf.size) throw RuntimeException("Truncated MEGA RSA key")
        val value = BigInteger(1, buf.copyOfRange(start, end))
        return value to end
    }

    private fun bigIntToUnsignedBytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0].toInt() == 0) {
            raw.copyOfRange(1, raw.size)
        } else {
            raw
        }
    }

    private fun bigIntToFixedUnsignedBytes(value: BigInteger, length: Int): ByteArray {
        val raw = value.toByteArray()
        val start = if (raw.size > 1 && raw[0].toInt() == 0) 1 else 0
        val cleanLen = raw.size - start
        val out = ByteArray(length)
        if (cleanLen >= length) {
            System.arraycopy(raw, raw.size - length, out, 0, length)
        } else {
            System.arraycopy(raw, start, out, length - cleanLen, cleanLen)
        }
        return out
    }

    // PBKDF2-HMAC-SHA512 with guaranteed UTF-8 password encoding (avoids Android PBEKeySpec ASCII truncation)
    private fun derivePbkdf2HmacSha512(
        password: String,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val isPureAscii = password.all { it.code in 0..0x7F }
        if (isPureAscii) {
            val fast = runCatching {
                val spec = PBEKeySpec(password.toCharArray(), salt, iterations, keyLengthBytes * 8)
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).encoded
            }.getOrNull()
            if (fast != null && fast.size == keyLengthBytes) return fast
        }

        val mac = Mac.getInstance("HmacSHA512").apply {
            init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA512"))
        }
        val hLen = mac.macLength
        val blocks = (keyLengthBytes + hLen - 1) / hLen
        val out = ByteArray(blocks * hLen)
        val blockIdx = ByteArray(4)
        for (b in 1..blocks) {
            blockIdx[0] = (b ushr 24).toByte()
            blockIdx[1] = (b ushr 16).toByte()
            blockIdx[2] = (b ushr 8).toByte()
            blockIdx[3] = b.toByte()
            mac.reset()
            mac.update(salt)
            mac.update(blockIdx)
            var u = mac.doFinal()
            val t = u.copyOf()
            for (iter in 1 until iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (j in t.indices) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            System.arraycopy(t, 0, out, (b - 1) * hLen, hLen)
        }
        return out.copyOf(keyLengthBytes)
    }

    // Legacy MEGA v1 password key derivation
    private fun prepareKeyV1(pwBytes: ByteArray): ByteArray {
        val pkey = byteArrayOf(
            0x93.toByte(), 0xC4.toByte(), 0x67, 0xE3.toByte(),
            0x7D, 0xB0.toByte(), 0xC7.toByte(), 0xA4.toByte(),
            0xD1.toByte(), 0xBE.toByte(), 0x3F, 0x81.toByte(),
            0x01, 0x52, 0xCB.toByte(), 0x56
        )
        val blocks = ((pwBytes.size + 15) / 16).coerceAtLeast(1)
        val keys = Array(blocks) { b ->
            ByteArray(16) { j ->
                val idx = b * 16 + j
                if (idx < pwBytes.size) pwBytes[idx] else 0
            }
        }
        val ciphers = keys.map { k ->
            Cipher.getInstance("AES/ECB/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"))
            }
        }
        var cur = pkey
        repeat(65_536) {
            for (c in ciphers) {
                cur = c.doFinal(cur)
            }
        }
        return cur
    }

    private fun stringHashV1(emailBytes: ByteArray, aesKey: ByteArray): String {
        val s = ByteArray(16)
        for (i in emailBytes.indices) {
            s[i and 15] = (s[i and 15].toInt() xor emailBytes[i].toInt()).toByte()
        }
        val c = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"))
        }
        var cur = s
        repeat(16_384) {
            cur = c.doFinal(cur)
        }
        val hash = ByteArray(8)
        System.arraycopy(cur, 0, hash, 0, 4)
        System.arraycopy(cur, 8, hash, 4, 4)
        return b64UrlEncode(hash)
    }

    private fun b64UrlEncode(bytes: ByteArray): String =
        try {
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

    private fun b64UrlDecode(str: String): ByteArray {
        val clean = str.trim().replace("=", "")
        val pad = (4 - (clean.length % 4)) % 4
        val padded = if (pad > 0) clean + "=".repeat(pad) else clean
        return try {
            Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getUrlDecoder().decode(padded)
        }
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }
}
