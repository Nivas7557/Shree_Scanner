package com.lumenscan.app

import com.lumenscan.app.model.UpdateChannel
import com.lumenscan.app.utils.AppUpdateManager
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
}
