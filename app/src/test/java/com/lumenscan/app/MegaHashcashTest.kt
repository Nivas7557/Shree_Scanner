package com.lumenscan.app

import com.lumenscan.app.drive.MegaCloudService
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit test validating MEGA proof-of-work Hashcash challenge resolution for HTTP 402 anti-bot bypass.
 */
class MegaHashcashTest {

    @Test
    fun solveHashcashChallenge_validChallenge_returnsFormattedHeader() {
        // Sample challenge structure returned by MEGA API
        val sampleChallenge = "1:192:1797928275:nXJ5f686ClAsaQnX_2y1mLoR4BECij56QfJlg7_DjG25A5c8VnYCy4vsApCoq50t"
        val solution = MegaCloudService.solveHashcashChallenge(sampleChallenge)

        assertNotNull("Hashcash solution should not be null", solution)
        assertTrue("Solution header must start with '1:'", solution!!.startsWith("1:nXJ5f686ClAsaQnX_2y1mLoR4BECij56QfJlg7_DjG25A5c8VnYCy4vsApCoq50t:"))
        val parts = solution.split(":")
        assertTrue("Solution must have 3 colon-delimited components", parts.size == 3)
        assertTrue("Cash token should not be empty", parts[2].isNotEmpty())
    }
}
