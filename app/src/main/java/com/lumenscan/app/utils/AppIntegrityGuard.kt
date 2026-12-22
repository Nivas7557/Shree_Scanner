package com.lumenscan.app.utils

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.lumenscan.app.R
import com.lumenscan.app.nativebridge.NativeScannerEngine
import java.security.MessageDigest
import java.util.Locale

data class AppIntegrityReport(
    val isTampered: Boolean,
    val isOfficialSealed: Boolean,
    val adSdkDetected: Boolean,
    val reasons: List<String>,
    val liveCertSha256: String,
    val expectedCertSha256: String
)

/**
 * Runtime integrity verification against APK re-signing, unsealed release forks,
 * package repackaging, and unauthorized advertising SDK injection.
 * Local `.debug` / debuggable developer builds still run normally while blocking ad SDKs.
 */
object AppIntegrityGuard {

    private const val OFFICIAL_PACKAGE_NAME = "com.lumenscan.app"

    private val KNOWN_AD_SDK_CLASSES = listOf(
        "com.google.android.gms.ads.MobileAds",
        "com.unity3d.ads.UnityAds",
        "com.facebook.ads.AdSettings",
        "com.applovin.sdk.AppLovinSdk",
        "com.ironsource.mediationsdk.IronSource",
        "com.vungle.warren.VungleApiClient",
        "com.bytedance.sdk.openadsdk.TTAdSdk",
        "com.startapp.sdk.adsbase.StartAppSDK",
        "com.mbridge.msdk.MBridgeSDK",
        "com.yandex.mobile.ads.common.MobileAds"
    )

    private val AD_MANIFEST_META_KEYS = listOf(
        "com.google.android.gms.ads.APPLICATION_ID",
        "applovin.sdk.key",
        "com.bytedance.sdk.openadsdk.APP_ID",
        "com.facebook.sdk.ApplicationId"
    )

    @Volatile
    var lastReport: AppIntegrityReport? = null
        private set

    fun verify(context: Context): AppIntegrityReport {
        val pkg = context.packageName
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val isDebugBuild = isDebuggable || pkg.endsWith(".debug", ignoreCase = true)
        val expectedSha = runCatching {
            context.getString(R.string.official_cert_sha256)
                .replace(":", "")
                .trim()
                .uppercase(Locale.US)
        }.getOrDefault("")

        val liveSha = readSigningCertSha256(context)
        val reasons = mutableListOf<String>()

        // 1. Always reject injected ad networks (classes or manifest metadata) in any build
        val injectedAd = detectInjectedAdSdk(context)
        if (injectedAd != null) {
            reasons.add("Unauthorized advertising module detected ($injectedAd)")
        }

        // 2. Every non-debug Release APK MUST carry the creator's official 64-char SHA-256 build seal
        //    and match both package ID and native C++ seal (blocks cloned/rebuilt release APKs).
        var isSealedRelease = false
        if (!isDebugBuild) {
            if (!pkg.equals(OFFICIAL_PACKAGE_NAME, ignoreCase = false)) {
                reasons.add("Modified package identifier ($pkg)")
            }
            if (expectedSha.length != 64) {
                reasons.add("Unverified release build (missing creator certificate seal)")
            } else {
                isSealedRelease = true
                if (liveSha.isBlank() || !liveSha.equals(expectedSha, ignoreCase = true)) {
                    reasons.add("Signing certificate mismatch (re-signed or cloned APK)")
                }
                if (NativeScannerEngine.isLoaded) {
                    val nativeOk = runCatching {
                        NativeScannerEngine.nativeCheckBuildSeal(liveSha, pkg)
                    }.getOrDefault(false)
                    if (!nativeOk) {
                        reasons.add("Native C++ engine integrity seal mismatch")
                    }
                }
            }
        } else if (NativeScannerEngine.isLoaded) {
            runCatching { NativeScannerEngine.nativeCheckBuildSeal("", pkg) }
        }

        val tampered = reasons.isNotEmpty()
        NativeScannerEngine.isSealBroken = tampered

        val report = AppIntegrityReport(
            isTampered = tampered,
            isOfficialSealed = isSealedRelease && !tampered,
            adSdkDetected = injectedAd != null,
            reasons = reasons,
            liveCertSha256 = liveSha,
            expectedCertSha256 = expectedSha
        )
        lastReport = report
        return report
    }

    @Suppress("DEPRECATION")
    private fun detectInjectedAdSdk(context: Context): String? {
        for (cls in KNOWN_AD_SDK_CLASSES) {
            val present = runCatching {
                Class.forName(cls, false, AppIntegrityGuard::class.java.classLoader)
                true
            }.getOrDefault(false)
            if (present) return cls.substringAfterLast('.')
        }
        val meta = runCatching {
            context.packageManager.getApplicationInfo(
                context.packageName,
                PackageManager.GET_META_DATA
            ).metaData
        }.getOrNull()
        if (meta != null) {
            for (key in AD_MANIFEST_META_KEYS) {
                if (meta.containsKey(key) && !meta.getString(key).isNullOrBlank()) {
                    return key
                }
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun readSigningCertSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info: PackageInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                    ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
            } else {
                val info: PackageInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                )
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return@runCatching ""
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString("") { "%02X".format(it) }
        }.getOrDefault("")
    }
}
