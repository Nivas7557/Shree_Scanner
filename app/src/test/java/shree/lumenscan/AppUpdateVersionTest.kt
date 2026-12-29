package shree.lumenscan

import shree.lumenscan.model.UpdateChannel
import shree.lumenscan.utils.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionTest {

    @Test
    fun parseStableAndBetaVersions() {
        val stable = AppUpdateManager.parseVersion("v2.0.105")
        assertNotNull(stable)
        assertEquals(2, stable!!.stableNo)
        assertFalse(stable.isBeta)
        assertEquals(0, stable.betaNo)
        assertEquals(105, stable.origBuildNo)

        val beta = AppUpdateManager.parseVersion("v1.b3.98")
        assertNotNull(beta)
        assertEquals(1, beta!!.stableNo)
        assertTrue(beta.isBeta)
        assertEquals(3, beta.betaNo)
        assertEquals(98, beta.origBuildNo)
    }

    @Test
    fun stableChannelOnlyTriggersOnStableIncrement() {
        val local = AppUpdateManager.parseVersion("v1.0.90")!!
        val newerBeta = AppUpdateManager.parseVersion("v1.b4.99")!!
        val sameStableDifferentBuild = AppUpdateManager.parseVersion("v1.0.99")!!
        val nextStable = AppUpdateManager.parseVersion("v2.0.95")!!

        assertFalse(AppUpdateManager.isUpdateAvailable(local, newerBeta, UpdateChannel.STABLE))
        assertFalse(AppUpdateManager.isUpdateAvailable(local, sameStableDifferentBuild, UpdateChannel.STABLE))
        assertTrue(AppUpdateManager.isUpdateAvailable(local, nextStable, UpdateChannel.STABLE))
    }

    @Test
    fun betaChannelReceivesBothBetaAndStableUpdates() {
        val localBeta = AppUpdateManager.parseVersion("v1.b2.95")!!
        val nextBeta = AppUpdateManager.parseVersion("v1.b3.97")!!
        val duplicateBeta = AppUpdateManager.parseVersion("v1.b2.95")!!
        val graduatedStable = AppUpdateManager.parseVersion("v2.0.98")!!

        assertFalse(AppUpdateManager.isUpdateAvailable(localBeta, duplicateBeta, UpdateChannel.BETA))
        assertTrue(AppUpdateManager.isUpdateAvailable(localBeta, nextBeta, UpdateChannel.BETA))
        assertTrue(AppUpdateManager.isUpdateAvailable(localBeta, graduatedStable, UpdateChannel.BETA))
    }

    @Test
    fun offChannelNeverTriggers() {
        val local = AppUpdateManager.parseVersion("v1.0.10")!!
        val nextStable = AppUpdateManager.parseVersion("v2.0.50")!!
        assertFalse(AppUpdateManager.isUpdateAvailable(local, nextStable, UpdateChannel.OFF))
    }

    @Test
    fun legacyCiBuildUpgradesToFirstFormalRelease() {
        val ciLocal = AppUpdateManager.parseVersion("0.9.1")!!
        val firstBeta = AppUpdateManager.parseVersion("v0.b1.95")!!
        val firstStable = AppUpdateManager.parseVersion("v1.0.96")!!

        assertFalse(AppUpdateManager.isUpdateAvailable(ciLocal, firstBeta, UpdateChannel.STABLE))
        assertTrue(AppUpdateManager.isUpdateAvailable(ciLocal, firstBeta, UpdateChannel.BETA))
        assertTrue(AppUpdateManager.isUpdateAvailable(ciLocal, firstStable, UpdateChannel.STABLE))
        assertTrue(AppUpdateManager.isUpdateAvailable(ciLocal, firstStable, UpdateChannel.BETA))
    }

    @Test
    fun parseBetaWordAndTestingTags() {
        val beta = AppUpdateManager.parseVersion("v1.beta1.100009", prereleaseHint = true)
        assertNotNull(beta)
        assertEquals(1, beta!!.stableNo)
        assertTrue(beta.isBeta)
        assertEquals(1, beta.betaNo)
        assertEquals(100009, beta.origBuildNo)

        val testing = AppUpdateManager.parseVersion("testing.100006")
        assertNotNull(testing)
        assertEquals(0, testing!!.stableNo)
        assertTrue(testing.isBeta)
        assertEquals(0, testing.betaNo)
        assertEquals(100006, testing.origBuildNo)

        val vTesting = AppUpdateManager.parseVersion("vtesting.100006")
        assertNotNull(vTesting)
        assertEquals(100006, vTesting!!.origBuildNo)
    }

    @Test
    fun preventsMonotonicBuildDowngrades() {
        val beta100009 = AppUpdateManager.parseVersion("v1.beta1.100009", prereleaseHint = true)!!
        val testing100006 = AppUpdateManager.parseVersion("testing.100006")!!
        val stable100004 = AppUpdateManager.parseVersion("v1.0.100004")!!
        val testing100010 = AppUpdateManager.parseVersion("testing.100010")!!
        val stable100012 = AppUpdateManager.parseVersion("v1.0.100012")!!

        // Older stable 100004 must never prompt over 100009 or 100006
        assertFalse(AppUpdateManager.isUpdateAvailable(beta100009, stable100004, UpdateChannel.STABLE))
        assertFalse(AppUpdateManager.isUpdateAvailable(beta100009, stable100004, UpdateChannel.BETA))
        assertFalse(AppUpdateManager.isUpdateAvailable(testing100006, stable100004, UpdateChannel.STABLE))
        assertFalse(AppUpdateManager.isUpdateAvailable(testing100006, stable100004, UpdateChannel.BETA))

        // Valid forward upgrades
        assertFalse(AppUpdateManager.isUpdateAvailable(testing100006, beta100009, UpdateChannel.STABLE))
        assertTrue(AppUpdateManager.isUpdateAvailable(testing100006, beta100009, UpdateChannel.BETA))
        assertTrue(AppUpdateManager.isUpdateAvailable(testing100006, testing100010, UpdateChannel.BETA))
        assertTrue(AppUpdateManager.isUpdateAvailable(beta100009, stable100012, UpdateChannel.STABLE))
        assertTrue(AppUpdateManager.isUpdateAvailable(beta100009, stable100012, UpdateChannel.BETA))
    }

    @Test
    fun selectsDeviceNativeAbiOverUniversalApk() {
        val arm64Abis = listOf("arm64-v8a", "armeabi-v7a")
        val arm64Score = AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-arm64-v8a.apk", arm64Abis)
        val arm32Score = AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-armeabi-v7a.apk", arm64Abis)
        val universalScore = AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-universal.apk", arm64Abis)
        val x86Score = AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-x86_64.apk", arm64Abis)

        assertTrue(arm64Score > arm32Score)
        assertTrue(arm32Score > universalScore)
        assertTrue(universalScore > 0)
        assertEquals(-1, x86Score)

        val arm64Only = listOf("arm64-v8a")
        assertEquals(-1, AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-armeabi-v7a.apk", arm64Only))
        assertTrue(AppUpdateManager.apkAssetScore("LumenScan-v1.0.100004-universal.apk", arm64Only) > 0)
    }

    @Test
    fun formatsReleaseNotesWithoutRawMarkdownOrApkTable() {
        val raw = """
            ### What's New (Stable)
            - Fixed `deskew` jitter
            Initial release

            ### APKs Included
            - `LumenScan-v1.0.100004-arm64-v8a.apk` (4.4M)
            - `LumenScan-v1.0.100004-universal.apk` (4.8M)
        """.trimIndent()
        val formatted = AppUpdateManager.formatReleaseNotesForDisplay(raw)
        assertFalse(formatted.contains("###"))
        assertFalse(formatted.contains("`"))
        assertFalse(formatted.contains("APKs Included"))
        assertTrue(formatted.contains("What's New (Stable)"))
        assertTrue(formatted.contains("• Fixed deskew jitter"))
        assertTrue(formatted.contains("Initial release"))
    }
}
