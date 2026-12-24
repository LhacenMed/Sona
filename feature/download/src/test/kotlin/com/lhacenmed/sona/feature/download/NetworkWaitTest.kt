package com.lhacenmed.sona.feature.download

import com.lhacenmed.sona.feature.download.work.NetworkWait
import com.lhacenmed.sona.feature.download.work.networkWaitOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkWaitTest {
    @Test
    fun `downloads wait only for a network the settings ask for`() {
        assertEquals(NetworkWait.CONNECTION, networkWaitOf(isOnline = false, isOffMobileData = false, wifiOnly = false))
        assertEquals(NetworkWait.WIFI, networkWaitOf(isOnline = true, isOffMobileData = false, wifiOnly = true))
        assertNull(networkWaitOf(isOnline = true, isOffMobileData = true, wifiOnly = true))
        assertNull(networkWaitOf(isOnline = true, isOffMobileData = false, wifiOnly = false))
    }
}
