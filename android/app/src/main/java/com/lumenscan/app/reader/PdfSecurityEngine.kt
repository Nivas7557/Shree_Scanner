package com.lumenscan.app.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.util.Selector
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

enum class SignatureTrustStatus {
    VALID_TRUSTED,     // Cryptographic integrity PASS + CA or User Trusted -> Green Tick ✓
    VALID_UNTRUSTED,   // Cryptographic integrity PASS, needs "Trust Certificate" -> Yellow ?
    INVALID            // Cryptographic signature mismatch / modified PDF -> Red ✗
}

data class NormalizedWidgetRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class PdfDigitalSignatureInfo(
    val fieldName: String,
    val signerName: String,
    val signerOrganization: String,
    val issuerName: String,
    val reason: String,
    val location: String,
    val signedDateLabel: String,
    val validFromLabel: String,
    val validUntilLabel: String,
    val sha256Fingerprint: String,
    val digestAlgorithm: String,
    val integrityValid: Boolean,
    val trustedBySystem: Boolean,
    val trustedByUser: Boolean,
    val status: SignatureTrustStatus,
    val pageIndex: Int, // 0-based page index, or -1 if invisible signature
    val widgetRect: NormalizedWidgetRect?
)

data class TrustedCertificateEntry(
    val sha256Fingerprint: String,
    val signerName: String,
    val issuerName: String,
    val addedAt: Long
)

sealed class PdfUnlockResult {
    data class Ready(
        val renderFile: File,
        val wasPasswordProtected: Boolean,
        val isTempUnlockedCopy: Boolean,
        val signatures: List<PdfDigitalSignatureInfo>
    ) : PdfUnlockResult()

    data class PasswordRequired(val wrongPassword: Boolean = false) : PdfUnlockResult()
    data class Failed(val message: String) : PdfUnlockResult()
}

/**
 * Persists user-trusted X.509 certificate SHA-256 fingerprints locally (similar to Adobe/Foxit Trusted Identities).
 */
object TrustedCertificateStore {
    private const val PREFS = "lumenscan_trusted_pdf_certs"
    private const val KEY_CERTS = "trusted_entries"

    fun loadAll(context: Context): List<TrustedCertificateEntry> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CERTS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val fp = o.optString("fp").trim()
            if (fp.isEmpty()) null else TrustedCertificateEntry(
                sha256Fingerprint = fp,
                signerName = o.optString("signer", "Trusted Signer"),
                issuerName = o.optString("issuer", ""),
                addedAt = o.optLong("addedAt", 0L)
            )
        }
    }.getOrDefault(emptyList())

    fun isTrusted(context: Context, sha256Fingerprint: String): Boolean {
        val norm = sha256Fingerprint.trim().uppercase(Locale.US)
        if (norm.isEmpty()) return false
        return loadAll(context).any { it.sha256Fingerprint.equals(norm, ignoreCase = true) }
    }

    fun trustCertificate(context: Context, sig: PdfDigitalSignatureInfo) {
        val norm = sig.sha256Fingerprint.trim().uppercase(Locale.US)
        if (norm.isEmpty()) return
        val list = loadAll(context)
            .filterNot { it.sha256Fingerprint.equals(norm, ignoreCase = true) }
            .toMutableList()
        list.add(
            0,
            TrustedCertificateEntry(
                sha256Fingerprint = norm,
                signerName = sig.signerName,
                issuerName = sig.issuerName,
                addedAt = System.currentTimeMillis()
            )
        )
        saveAll(context, list)
    }

    fun removeCertificate(context: Context, sha256Fingerprint: String) {
        val list = loadAll(context).filterNot { it.sha256Fingerprint.equals(sha256Fingerprint, ignoreCase = true) }
        saveAll(context, list)
    }

    private fun saveAll(context: Context, list: List<TrustedCertificateEntry>) {
        val arr = JSONArray()
        list.take(100).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("fp", e.sha256Fingerprint)
                    put("signer", e.signerName)
                    put("issuer", e.issuerName)
                    put("addedAt", e.addedAt)
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CERTS, arr.toString())
            .apply()
    }
}

/**
 * Pure-JVM PDFBox + BouncyCastle CMS engine providing:
 * 1. Universal Password-Protected PDF unlock (RC4/AES-128/AES-256) across Android 7–15+
 * 2. Real PKCS#7 / CMS cryptographic digital signature verification over exact PDF /ByteRange bytes
 * 3. Adobe/Foxit-style Verified Green Tick ✓ rendering onto signature widgets & printouts
 */
object PdfSecurityEngine {
    private val pdfBoxReady = AtomicBoolean(false)
    private val bcProvider by lazy { BouncyCastleProvider() }

    private fun ensureInit(context: Context) {
        if (pdfBoxReady.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    /**
     * Phase 1 (Fast Open): Opens any PDF (unlocked or password-encrypted) and immediately prepares
     * a renderable file for native PdfRenderer WITHOUT blocking on cryptographic signature checks.
     */
    suspend fun unlockAndPreparePdf(
        context: Context,
        sourceFile: File,
        password: String? = null
    ): PdfUnlockResult = withContext(Dispatchers.IO) {
        ensureInit(context)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return@withContext PdfUnlockResult.Failed("PDF file is missing or empty.")
        }

        val doc: PDDocument = try {
            if (password.isNullOrEmpty()) {
                PDDocument.load(sourceFile)
            } else {
                PDDocument.load(sourceFile, password)
            }
        } catch (_: InvalidPasswordException) {
            return@withContext PdfUnlockResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
        } catch (t: Throwable) {
            val msg = t.localizedMessage.orEmpty()
            if (msg.contains("password", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true)) {
                return@withContext PdfUnlockResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
            }
            return@withContext PdfUnlockResult.Failed(msg.ifBlank { "Unable to open this PDF file." })
        }

        try {
            val wasEncrypted = doc.isEncrypted
            val renderFile: File
            val isTempUnlocked: Boolean
            if (wasEncrypted) {
                val outDir = File(context.cacheDir, "reader_unlocked").apply { mkdirs() }
                val unlocked = File(outDir, "unlocked_${System.currentTimeMillis()}.pdf")
                doc.setAllSecurityToBeRemoved(true)
                doc.save(unlocked)
                renderFile = unlocked
                isTempUnlocked = true
            } else {
                renderFile = sourceFile
                isTempUnlocked = false
            }

            PdfUnlockResult.Ready(
                renderFile = renderFile,
                wasPasswordProtected = wasEncrypted,
                isTempUnlockedCopy = isTempUnlocked,
                signatures = emptyList()
            )
        } catch (t: Throwable) {
            PdfUnlockResult.Failed(t.localizedMessage ?: "Failed to unlock PDF document.")
        } finally {
            runCatching { doc.close() }
        }
    }

    /**
     * Phase 2 (Non-Blocking Background Verification): Inspects and cryptographically verifies all
     * embedded PKCS#7/CMS digital signatures against the exact original PDF bytes after the page is visible.
     */
    suspend fun verifySignaturesInBackground(
        context: Context,
        sourceFile: File,
        password: String? = null
    ): List<PdfDigitalSignatureInfo> = withContext(Dispatchers.IO) {
        ensureInit(context)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext emptyList()
        val doc: PDDocument = runCatching {
            if (password.isNullOrEmpty()) PDDocument.load(sourceFile) else PDDocument.load(sourceFile, password)
        }.getOrNull() ?: return@withContext emptyList()

        try {
            extractAndVerifySignatures(context, doc, sourceFile)
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { doc.close() }
        }
    }

    /**
     * Convenience combined helper (unlocks + verifies signatures in one call).
     */
    suspend fun inspectAndPreparePdf(
        context: Context,
        sourceFile: File,
        password: String? = null
    ): PdfUnlockResult {
        val unlocked = unlockAndPreparePdf(context, sourceFile, password)
        if (unlocked !is PdfUnlockResult.Ready) return unlocked
        val sigs = verifySignaturesInBackground(context, sourceFile, password)
        return unlocked.copy(signatures = sigs)
    }

    /**
     * Re-evaluates trust status of already-verified signatures after the user adds or removes a trusted certificate.
     */
    fun refreshTrustStatus(
        context: Context,
        signatures: List<PdfDigitalSignatureInfo>
    ): List<PdfDigitalSignatureInfo> = signatures.map { sig ->
        val userTrusted = TrustedCertificateStore.isTrusted(context, sig.sha256Fingerprint)
        val status = when {
            !sig.integrityValid -> SignatureTrustStatus.INVALID
            sig.trustedBySystem || userTrusted -> SignatureTrustStatus.VALID_TRUSTED
            else -> SignatureTrustStatus.VALID_UNTRUSTED
        }
        sig.copy(trustedByUser = userTrusted, status = status)
    }

    /**
     * Renders an official-style Verified Green Tick ✓ stamp cleanly over the exact PDF signature widget
     * (replaces the default unknown '?' appearance on verified documents for screen overlay and printing).
     */
    fun drawVerifiedGreenTickOnCanvas(
        canvas: Canvas,
        pageWidthPx: Float,
        pageHeightPx: Float,
        sig: PdfDigitalSignatureInfo
    ) {
        if (sig.status != SignatureTrustStatus.VALID_TRUSTED) return
        val norm = sig.widgetRect ?: return
        if (norm.width < 0.02f || norm.height < 0.01f) return

        val rect = RectF(
            norm.left * pageWidthPx,
            norm.top * pageHeightPx,
            norm.right * pageWidthPx,
            norm.bottom * pageHeightPx
        )
        val w = rect.width()
        val h = rect.height()
        if (w < 24f || h < 16f) return

        val pad = min(w, h) * 0.06f

        // 1. Clean opaque white backing covers the static '?' inside the original PDF appearance stream
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val radius = min(w, h) * 0.08f
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        // Subtle emerald verification border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 158, 92)
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, min(w, h) * 0.022f)
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        // 2. Iconic crisp Green Checkmark ✓ centered in the left/background portion like Adobe Acrobat
        val checkSize = min(w * 0.42f, h * 0.78f)
        val cx = rect.left + pad + checkSize * 0.48f
        val cy = rect.centerY()

        val circleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(36, 16, 185, 129)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, checkSize * 0.46f, circleFill)

        val tickPath = Path().apply {
            moveTo(cx - checkSize * 0.28f, cy + checkSize * 0.02f)
            lineTo(cx - checkSize * 0.06f, cy + checkSize * 0.26f)
            lineTo(cx + checkSize * 0.34f, cy - checkSize * 0.28f)
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(14, 159, 86)
            style = Paint.Style.STROKE
            strokeWidth = max(2.2f, checkSize * 0.14f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(tickPath, tickPaint)

        // 3. Crisp verified metadata text alongside the green tick
        val textLeft = rect.left + pad + checkSize + pad * 0.9f
        val availW = (rect.right - pad - textLeft).coerceAtLeast(10f)
        if (availW < 28f) return

        val titleSize = (h * 0.22f).coerceIn(7f, 22f)
        val detailSize = (h * 0.145f).coerceIn(5.5f, 14f)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(12, 128, 70)
            textSize = titleSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = detailSize
            typeface = Typeface.SANS_SERIF
        }

        val lines = mutableListOf<Pair<String, Paint>>()
        lines.add("Signature Valid" to titlePaint)
        lines.add("Digitally signed by ${sig.signerName}" to bodyPaint)
        if (sig.signedDateLabel.isNotBlank()) {
            lines.add("Date: ${sig.signedDateLabel}" to bodyPaint)
        }
        if (sig.reason.isNotBlank() && h >= 44f) {
            lines.add("Reason: ${sig.reason}" to bodyPaint)
        }

        val totalTextH = titleSize * 1.25f + (lines.size - 1) * detailSize * 1.32f
        var y = rect.centerY() - totalTextH * 0.5f + titleSize

        lines.forEachIndexed { idx, (rawText, paint) ->
            val clipped = ellipsizeForWidth(rawText, paint, availW)
            canvas.drawText(clipped, textLeft, y, paint)
            y += if (idx == 0) detailSize * 1.38f else detailSize * 1.28f
        }
    }

    private fun ellipsizeForWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    private fun extractAndVerifySignatures(
        context: Context,
        doc: PDDocument,
        originalFile: File
    ): List<PdfDigitalSignatureInfo> {
        val result = mutableListOf<PdfDigitalSignatureInfo>()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        // 1. Collect all AcroForm signature fields with their visual widgets
        val sigFields: List<PDSignatureField> = runCatching {
            doc.signatureFields.orEmpty()
        }.getOrDefault(emptyList())

        val seenSigObjects = HashSet<Any>()

        for (field in sigFields) {
            val sig = field.signature ?: continue
            seenSigObjects.add(sig.cosObject)
            val (pageIdx, widgetRect) = resolveWidgetPosition(doc, field)
            val info = verifySingleSignature(
                context = context,
                originalFile = originalFile,
                fieldName = field.fullyQualifiedName ?: "Signature",
                sig = sig,
                pageIndex = pageIdx,
                widgetRect = widgetRect,
                dateFmt = dateFmt
            )
            result.add(info)
        }

        // 2. Also catch signature dictionaries not linked through doc.signatureFields (e.g., certain e-Aadhaar/Gov exports)
        val extraSigs = runCatching { doc.signatureDictionaries.orEmpty() }.getOrDefault(emptyList())
        extraSigs.forEachIndexed { idx, sig ->
            if (!seenSigObjects.contains(sig.cosObject)) {
                val (pageIdx, widgetRect) = resolveWidgetBySignatureObject(doc, sig)
                val info = verifySingleSignature(
                    context = context,
                    originalFile = originalFile,
                    fieldName = sig.name?.ifBlank { null } ?: "Signature ${idx + 1}",
                    sig = sig,
                    pageIndex = pageIdx,
                    widgetRect = widgetRect,
                    dateFmt = dateFmt
                )
                result.add(info)
            }
        }
        return result
    }

    private fun resolveWidgetBySignatureObject(
        doc: PDDocument,
        sig: com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
    ): Pair<Int, NormalizedWidgetRect?> {
        for (i in 0 until doc.numberOfPages) {
            val page = doc.getPage(i)
            val annots = runCatching { page.annotations }.getOrNull() ?: continue
            for (annot in annots) {
                val vObj = annot.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.V)
                val parentV = (annot.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.PARENT)
                    as? com.tom_roush.pdfbox.cos.COSDictionary)
                    ?.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.V)
                if (vObj == sig.cosObject || parentV == sig.cosObject) {
                    val rect = annot.rectangle ?: continue
                    if (rect.width > 2f && rect.height > 2f) {
                        return i to normalizePdfRect(page, rect)
                    }
                }
            }
        }
        return -1 to null
    }

    private fun resolveWidgetPosition(
        doc: PDDocument,
        field: PDSignatureField
    ): Pair<Int, NormalizedWidgetRect?> {
        val widget = field.widgets?.firstOrNull() ?: return -1 to null
        val rect: PDRectangle = widget.rectangle ?: return -1 to null
        if (rect.width <= 2f || rect.height <= 2f) return -1 to null

        var pageIndex = -1
        val widgetPage = widget.page
        if (widgetPage != null) {
            pageIndex = doc.pages.indexOf(widgetPage)
        }
        if (pageIndex < 0) {
            for (i in 0 until doc.numberOfPages) {
                val annots = runCatching { doc.getPage(i).annotations }.getOrNull() ?: continue
                if (annots.any { it.cosObject == widget.cosObject }) {
                    pageIndex = i
                    break
                }
            }
        }
        if (pageIndex < 0) return -1 to null
        val page = doc.getPage(pageIndex)
        return pageIndex to normalizePdfRect(page, rect)
    }

    private fun normalizePdfRect(
        page: com.tom_roush.pdfbox.pdmodel.PDPage,
        rect: PDRectangle
    ): NormalizedWidgetRect? {
        val box = page.cropBox ?: page.mediaBox ?: return null
        if (box.width <= 0f || box.height <= 0f) return null

        val nx0 = ((rect.lowerLeftX - box.lowerLeftX) / box.width).coerceIn(0f, 1f)
        val nx1 = ((rect.upperRightX - box.lowerLeftX) / box.width).coerceIn(0f, 1f)
        val nyTop = (1f - (rect.upperRightY - box.lowerLeftY) / box.height).coerceIn(0f, 1f)
        val nyBot = (1f - (rect.lowerLeftY - box.lowerLeftY) / box.height).coerceIn(0f, 1f)

        val rot = ((page.rotation % 360) + 360) % 360
        return when (rot) {
            90 -> NormalizedWidgetRect(
                left = (1f - nyBot).coerceIn(0f, 1f),
                top = nx0,
                right = (1f - nyTop).coerceIn(0f, 1f),
                bottom = nx1
            )
            180 -> NormalizedWidgetRect(
                left = (1f - nx1).coerceIn(0f, 1f),
                top = (1f - nyBot).coerceIn(0f, 1f),
                right = (1f - nx0).coerceIn(0f, 1f),
                bottom = (1f - nyTop).coerceIn(0f, 1f)
            )
            270 -> NormalizedWidgetRect(
                left = nyTop,
                top = (1f - nx1).coerceIn(0f, 1f),
                right = nyBot,
                bottom = (1f - nx0).coerceIn(0f, 1f)
            )
            else -> NormalizedWidgetRect(
                left = min(nx0, nx1),
                top = min(nyTop, nyBot),
                right = max(nx0, nx1),
                bottom = max(nyTop, nyBot)
            )
        }
    }

    /**
     * Reads exact /ByteRange signed bytes and hex-decoded /Contents directly via RandomAccessFile
     * so encrypted PDFs (e-Aadhaar, Bank Statements, e-PAN) never suffer FileInputStream.skip() bugs.
     */
    private fun readByteRangePayload(
        originalFile: File,
        sig: com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
    ): Pair<ByteArray, ByteArray> {
        val br = runCatching { sig.byteRange }.getOrNull()
        if (br != null && br.size >= 4 && br[1] >= 0 && br[3] >= 0) {
            val fileLen = originalFile.length()
            val start1 = br[0].toLong()
            val len1 = br[1]
            val start2 = br[2].toLong()
            val len2 = br[3]
            if (start1 >= 0 && start2 >= start1 + len1 && start2 + len2 <= fileLen) {
                java.io.RandomAccessFile(originalFile, "r").use { raf ->
                    val signed = ByteArray(len1 + len2)
                    raf.seek(start1)
                    raf.readFully(signed, 0, len1)
                    raf.seek(start2)
                    raf.readFully(signed, len1, len2)

                    val gapStart = start1 + len1
                    val gapLen = (start2 - gapStart).toInt().coerceAtLeast(0)
                    val contents = if (gapLen > 2) {
                        val rawGap = ByteArray(gapLen)
                        raf.seek(gapStart)
                        raf.readFully(rawGap)
                        decodePdfHexContents(rawGap)
                    } else {
                        ByteArray(0)
                    }
                    if (contents.isNotEmpty() && signed.isNotEmpty()) {
                        return contents to signed
                    }
                }
            }
        }
        // Fallback to PDFBox stream helpers
        val c = runCatching { FileInputStream(originalFile).use { sig.getContents(it) } }.getOrNull()
            ?: ByteArray(0)
        val s = runCatching { FileInputStream(originalFile).use { sig.getSignedContent(it) } }.getOrNull()
            ?: ByteArray(0)
        return c to s
    }

    private fun decodePdfHexContents(raw: ByteArray): ByteArray {
        val sb = StringBuilder(raw.size)
        var inside = false
        for (b in raw) {
            val c = b.toInt().toChar()
            if (c == '<') {
                inside = true
                continue
            }
            if (c == '>') break
            if (!inside && ((c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F'))) {
                inside = true
            }
            if (inside && ((c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F'))) {
                sb.append(c)
            }
        }
        val hex = sb.toString()
        val evenLen = (hex.length / 2) * 2
        if (evenLen <= 0) return ByteArray(0)
        val out = ByteArray(evenLen / 2)
        var i = 0
        while (i < evenLen) {
            val hi = Character.digit(hex[i], 16)
            val lo = Character.digit(hex[i + 1], 16)
            out[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        return out
    }

    private fun decodeX509CertificateNative(encoded: ByteArray): X509Certificate {
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(java.io.ByteArrayInputStream(encoded)) as X509Certificate
    }

    private fun verifySignerInfoCryptographically(
        signer: org.bouncycastle.cms.SignerInformation,
        signerCert: X509Certificate,
        signerHolder: X509CertificateHolder
    ): Boolean {
        // 1. Primary: Android native Conscrypt / default JCA provider (no BC provider collision!)
        val nativeOk = runCatching {
            val v = JcaSimpleSignerInfoVerifierBuilder().build(signerCert)
            signer.verify(v)
        }.getOrNull()
        if (nativeOk == true) return true

        // 2. Fallback: Explicit BouncyCastle provider instance
        val bcJcaOk = runCatching {
            val v = JcaSimpleSignerInfoVerifierBuilder()
                .setProvider(bcProvider)
                .build(signerCert)
            signer.verify(v)
        }.getOrNull()
        if (bcJcaOk == true) return true

        // 3. Fallback: Pure lightweight BouncyCastle verifier (zero JCA provider registry lookups)
        val bcLightOk = runCatching {
            val v = org.bouncycastle.cms.bc.BcRSASignerInfoVerifierBuilder(
                org.bouncycastle.cms.DefaultCMSSignatureAlgorithmNameGenerator(),
                org.bouncycastle.operator.DefaultSignatureAlgorithmIdentifierFinder(),
                org.bouncycastle.operator.DefaultDigestAlgorithmIdentifierFinder(),
                org.bouncycastle.operator.bc.BcDigestCalculatorProvider()
            ).build(signerHolder)
            signer.verify(v)
        }.getOrNull()
        return bcLightOk == true
    }

    /**
     * Real cryptographic verification for ISO 32000-1 §12.8.3.2 `adbe.x509.rsa_sha1` signatures
     * (used by UIDAI e-Aadhaar, Indian Gov portals, e-PAN, etc.):
     * - Certificates live in the `/Cert` entry of the PDF signature dictionary (COSString or COSArray)
     * - `/Contents` holds a DER-encoded ASN.1 OCTET STRING wrapping raw PKCS#1 RSA signature bytes
     * - Verified directly over exact `/ByteRange` `signedContent` using Android native JCA `Signature`
     */
    private fun verifyX509RsaSha1(
        context: Context,
        sig: com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature,
        contents: ByteArray,
        signedContent: ByteArray,
        fieldName: String,
        fallbackSigner: String,
        signedDateStr: String,
        pageIndex: Int,
        widgetRect: NormalizedWidgetRect?,
        dateFmt: SimpleDateFormat
    ): PdfDigitalSignatureInfo {
        val certEntry = sig.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.getPDFName("Cert"))
            ?: throw IllegalStateException("Missing /Cert entry in adbe.x509.rsa_sha1 signature")

        val cf = CertificateFactory.getInstance("X.509")
        val allCerts = mutableListOf<X509Certificate>()

        fun collectCertBytes(bytes: ByteArray) {
            if (bytes.isEmpty()) return
            runCatching {
                cf.generateCertificates(java.io.ByteArrayInputStream(bytes)).forEach { c ->
                    if (c is X509Certificate) allCerts.add(c)
                }
            }.onFailure {
                runCatching {
                    val single = cf.generateCertificate(java.io.ByteArrayInputStream(bytes)) as? X509Certificate
                    if (single != null) allCerts.add(single)
                }
            }
        }

        when (certEntry) {
            is com.tom_roush.pdfbox.cos.COSString -> collectCertBytes(certEntry.bytes)
            is com.tom_roush.pdfbox.cos.COSArray -> {
                for (i in 0 until certEntry.size()) {
                    val item = certEntry.getObject(i)
                    if (item is com.tom_roush.pdfbox.cos.COSString) {
                        collectCertBytes(item.bytes)
                    }
                }
            }
            else -> throw IllegalStateException("Unsupported /Cert format: ${certEntry.javaClass.simpleName}")
        }

        val signerCert = allCerts.firstOrNull()
            ?: throw IllegalStateException("Unable to decode X.509 certificate from /Cert")

        // Extract raw PKCS#1 signature bytes from DER ASN.1 OCTET STRING (or raw RSA modulus-sized fallback)
        val sigCandidates = mutableListOf<ByteArray>()
        runCatching {
            org.bouncycastle.asn1.ASN1InputStream(contents).use { asn1 ->
                val obj = asn1.readObject()
                if (obj is org.bouncycastle.asn1.ASN1OctetString && obj.octets.isNotEmpty()) {
                    sigCandidates.add(obj.octets)
                }
            }
        }
        val rsaKeyBytes = (signerCert.publicKey as? java.security.interfaces.RSAPublicKey)
            ?.modulus?.bitLength()?.let { (it + 7) / 8 }
        if (rsaKeyBytes != null && contents.size >= rsaKeyBytes) {
            val rawPrefix = contents.copyOfRange(0, rsaKeyBytes)
            if (sigCandidates.none { it.contentEquals(rawPrefix) }) {
                sigCandidates.add(rawPrefix)
            }
        }
        if (sigCandidates.isEmpty()) {
            sigCandidates.add(contents)
        }

        // Verify real cryptographic RSA/ECDSA/DSA signature over exact /ByteRange bytes
        val keyAlg = signerCert.publicKey?.algorithm.orEmpty().uppercase(Locale.US)
        val candidateAlgs = when {
            keyAlg.contains("EC") -> listOf("SHA256withECDSA", "SHA1withECDSA", "SHA384withECDSA", "SHA512withECDSA")
            keyAlg.contains("DSA") -> listOf("SHA256withDSA", "SHA1withDSA")
            else -> listOf("SHA1withRSA", "SHA256withRSA", "SHA384withRSA", "SHA512withRSA")
        }

        var matchedAlg: String? = null
        outer@ for (sigBytes in sigCandidates) {
            for (alg in candidateAlgs) {
                val ok = runCatching {
                    val verifier = java.security.Signature.getInstance(alg)
                    verifier.initVerify(signerCert.publicKey)
                    verifier.update(signedContent)
                    verifier.verify(sigBytes)
                }.getOrDefault(false)
                if (ok) {
                    matchedAlg = alg
                    break@outer
                }
            }
        }

        val integrityValid = matchedAlg != null
        val fp = sha256Hex(signerCert.encoded)
        val userTrusted = TrustedCertificateStore.isTrusted(context, fp) ||
            allCerts.any { cert -> TrustedCertificateStore.isTrusted(context, sha256Hex(cert.encoded)) }
        val systemTrusted = checkAndroidSystemTrust(signerCert, allCerts)

        val status = when {
            !integrityValid -> SignatureTrustStatus.INVALID
            systemTrusted || userTrusted -> SignatureTrustStatus.VALID_TRUSTED
            else -> SignatureTrustStatus.VALID_UNTRUSTED
        }

        val subj = signerCert.subjectX500Principal?.name.orEmpty()
        val iss = signerCert.issuerX500Principal?.name.orEmpty()
        val cn = extractDnPart(subj, "CN").ifBlank { fallbackSigner }
        val org = extractDnPart(subj, "O")
        val issuerCn = extractDnPart(iss, "CN").ifBlank { extractDnPart(iss, "O").ifBlank { iss } }

        val validFrom = signerCert.notBefore?.let { dateFmt.format(it) }.orEmpty()
        val validUntil = signerCert.notAfter?.let { dateFmt.format(it) }.orEmpty()

        return PdfDigitalSignatureInfo(
            fieldName = fieldName,
            signerName = cn,
            signerOrganization = org,
            issuerName = issuerCn,
            reason = sig.reason.orEmpty().trim(),
            location = sig.location.orEmpty().trim(),
            signedDateLabel = signedDateStr,
            validFromLabel = validFrom,
            validUntilLabel = validUntil,
            sha256Fingerprint = fp,
            digestAlgorithm = matchedAlg ?: "adbe.x509.rsa_sha1",
            integrityValid = integrityValid,
            trustedBySystem = systemTrusted,
            trustedByUser = userTrusted,
            status = status,
            pageIndex = pageIndex,
            widgetRect = widgetRect
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun verifySingleSignature(
        context: Context,
        originalFile: File,
        fieldName: String,
        sig: com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature,
        pageIndex: Int,
        widgetRect: NormalizedWidgetRect?,
        dateFmt: SimpleDateFormat
    ): PdfDigitalSignatureInfo {
        val fallbackSigner = sig.name.orEmpty().trim().ifBlank { fieldName.ifBlank { "Digital Signer" } }
        val signedDateStr = sig.signDate?.time?.let { dateFmt.format(it) }.orEmpty()
        val subFilter = sig.subFilter.orEmpty().trim()

        return runCatching {
            val (contents, signedContent) = readByteRangePayload(originalFile, sig)
            if (contents.isEmpty() || signedContent.isEmpty()) {
                return@runCatching PdfDigitalSignatureInfo(
                    fieldName = fieldName,
                    signerName = fallbackSigner,
                    signerOrganization = "",
                    issuerName = "Signature data incomplete",
                    reason = sig.reason.orEmpty().trim(),
                    location = sig.location.orEmpty().trim(),
                    signedDateLabel = signedDateStr,
                    validFromLabel = "",
                    validUntilLabel = "",
                    sha256Fingerprint = "",
                    digestAlgorithm = subFilter.ifBlank { "PKCS#7" },
                    integrityValid = false,
                    trustedBySystem = false,
                    trustedByUser = false,
                    status = SignatureTrustStatus.INVALID,
                    pageIndex = pageIndex,
                    widgetRect = widgetRect
                )
            }

            // Handle ISO 32000-1 `adbe.x509.rsa_sha1` (UIDAI e-Aadhaar / Indian Gov PKCS#1 + /Cert)
            if (subFilter.equals("adbe.x509.rsa_sha1", ignoreCase = true)) {
                return@runCatching verifyX509RsaSha1(
                    context = context,
                    sig = sig,
                    contents = contents,
                    signedContent = signedContent,
                    fieldName = fieldName,
                    fallbackSigner = fallbackSigner,
                    signedDateStr = signedDateStr,
                    pageIndex = pageIndex,
                    widgetRect = widgetRect,
                    dateFmt = dateFmt
                )
            }

            // Support both adbe.pkcs7.sha1 (encapsulated SHA-1 digest) and adbe.pkcs7.detached / ETSI.CAdES.detached
            val isSha1Encapsulated = subFilter.equals("adbe.pkcs7.sha1", ignoreCase = true)
            val cms: CMSSignedData = if (isSha1Encapsulated) {
                CMSSignedData(contents)
            } else {
                // If the CMS unexpectedly carries encapsulated content, fall back to 1-arg constructor
                runCatching { CMSSignedData(CMSProcessableByteArray(signedContent), contents) }
                    .getOrElse { CMSSignedData(contents) }
            }

            val certStore = cms.certificates
            val signer = cms.signerInfos.signers.firstOrNull()
                ?: throw IllegalStateException("No SignerInfo found in PKCS#7 payload")

            val selector = signer.sid as Selector<X509CertificateHolder>
            val matchedHolders = runCatching { certStore.getMatches(selector) }.getOrNull().orEmpty()
            val allHolders = runCatching { certStore.getMatches(null) }.getOrNull().orEmpty()
            val signerHolder = matchedHolders.firstOrNull()
                ?: allHolders.firstOrNull()
                ?: throw IllegalStateException("Signer X.509 certificate missing from signature")

            // Decode certificate via Android's built-in X.509 CertificateFactory (zero provider conflict)
            val signerCert: X509Certificate = decodeX509CertificateNative(signerHolder.encoded)

            // 1. REAL cryptographic verification of PKCS#7/CMS signature over PDF /ByteRange bytes
            var integrityValid = verifySignerInfoCryptographically(signer, signerCert, signerHolder)
            if (integrityValid && isSha1Encapsulated) {
                val encapsulatedHash = (cms.signedContent?.content as? ByteArray)
                val actualSha1 = MessageDigest.getInstance("SHA-1").digest(signedContent)
                integrityValid = encapsulatedHash != null && encapsulatedHash.contentEquals(actualSha1)
            }

            // Collect all certificates embedded in the signature chain
            val allCerts = allHolders.mapNotNull { h ->
                runCatching { decodeX509CertificateNative(h.encoded) }.getOrNull()
            }
            val fp = sha256Hex(signerCert.encoded)
            val userTrusted = TrustedCertificateStore.isTrusted(context, fp) ||
                allCerts.any { cert -> TrustedCertificateStore.isTrusted(context, sha256Hex(cert.encoded)) }

            val systemTrusted = checkAndroidSystemTrust(signerCert, allCerts)

            val status = when {
                !integrityValid -> SignatureTrustStatus.INVALID
                systemTrusted || userTrusted -> SignatureTrustStatus.VALID_TRUSTED
                else -> SignatureTrustStatus.VALID_UNTRUSTED
            }

            val subj = signerCert.subjectX500Principal?.name.orEmpty()
            val iss = signerCert.issuerX500Principal?.name.orEmpty()
            val cn = extractDnPart(subj, "CN").ifBlank { fallbackSigner }
            val org = extractDnPart(subj, "O")
            val issuerCn = extractDnPart(iss, "CN").ifBlank { extractDnPart(iss, "O").ifBlank { iss } }

            val validFrom = signerCert.notBefore?.let { dateFmt.format(it) }.orEmpty()
            val validUntil = signerCert.notAfter?.let { dateFmt.format(it) }.orEmpty()

            PdfDigitalSignatureInfo(
                fieldName = fieldName,
                signerName = cn,
                signerOrganization = org,
                issuerName = issuerCn,
                reason = sig.reason.orEmpty().trim(),
                location = sig.location.orEmpty().trim(),
                signedDateLabel = signedDateStr,
                validFromLabel = validFrom,
                validUntilLabel = validUntil,
                sha256Fingerprint = fp,
                digestAlgorithm = friendlyDigestName(signer.digestAlgOID),
                integrityValid = integrityValid,
                trustedBySystem = systemTrusted,
                trustedByUser = userTrusted,
                status = status,
                pageIndex = pageIndex,
                widgetRect = widgetRect
            )
        }.getOrElse { err ->
            // NEVER silently hide a detected signature field! Surface it with exact diagnostic details.
            PdfDigitalSignatureInfo(
                fieldName = fieldName,
                signerName = fallbackSigner,
                signerOrganization = "",
                issuerName = err.localizedMessage?.take(80) ?: "Unable to parse certificate",
                reason = sig.reason.orEmpty().trim(),
                location = sig.location.orEmpty().trim(),
                signedDateLabel = signedDateStr,
                validFromLabel = "",
                validUntilLabel = "",
                sha256Fingerprint = "",
                digestAlgorithm = subFilter.ifBlank { "PKCS#7" },
                integrityValid = false,
                trustedBySystem = false,
                trustedByUser = false,
                status = SignatureTrustStatus.INVALID,
                pageIndex = pageIndex,
                widgetRect = widgetRect
            )
        }
    }

    private fun checkAndroidSystemTrust(
        leaf: X509Certificate,
        chainPool: List<X509Certificate>
    ): Boolean = runCatching {
        val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val ordered = mutableListOf(leaf)
        var current = leaf
        repeat(6) {
            val issuerDn = current.issuerX500Principal
            if (issuerDn == current.subjectX500Principal) return@repeat
            val next = chainPool.firstOrNull {
                it != current && it.subjectX500Principal == issuerDn
            } ?: return@repeat
            ordered.add(next)
            current = next
        }
        val cf = CertificateFactory.getInstance("X.509")
        val certPath = cf.generateCertPath(ordered)
        val params = PKIXParameters(ks).apply {
            isRevocationEnabled = false
            date = Date()
        }
        CertPathValidator.getInstance("PKIX").validate(certPath, params)
        true
    }.getOrDefault(false)

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { b -> "%02X".format(b) }
    }

    private fun extractDnPart(dn: String, key: String): String {
        val regex = Regex("(?:^|,\\s*)$key=([^,]+)", RegexOption.IGNORE_CASE)
        return regex.find(dn)?.groupValues?.getOrNull(1)?.trim()?.removeSurrounding("\"") ?: ""
    }

    private fun friendlyDigestName(oid: String?): String = when (oid) {
        "2.16.840.1.101.3.4.2.1" -> "SHA-256"
        "2.16.840.1.101.3.4.2.2" -> "SHA-384"
        "2.16.840.1.101.3.4.2.3" -> "SHA-512"
        "1.3.14.3.2.26" -> "SHA-1"
        else -> oid.orEmpty().ifBlank { "PKCS#7" }
    }
}
