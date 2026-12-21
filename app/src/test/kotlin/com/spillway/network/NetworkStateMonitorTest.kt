package com.spillway.network

import com.spillway.model.NetworkCondition
import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkStateMonitorTest {

    @Test
    fun `no active network classifies as NO_INTERNET`() {
        assertEquals(
            NetworkCondition.NO_INTERNET,
            NetworkStateMonitor.classify(
                hasActiveNetwork = false,
                hasInternet = false,
                isValidated = false,
                hasWifi = false,
                hasCellular = false
            )
        )
    }

    @Test
    fun `active network without NET_CAPABILITY_INTERNET classifies as NO_INTERNET`() {
        assertEquals(
            NetworkCondition.NO_INTERNET,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = false,
                isValidated = true,
                hasWifi = true,
                hasCellular = false
            )
        )
    }

    @Test
    fun `captive portal or offline wifi classifies as NO_INTERNET`() {
        assertEquals(
            NetworkCondition.NO_INTERNET,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = true,
                isValidated = false,
                hasWifi = true,
                hasCellular = false
            )
        )
    }

    @Test
    fun `validated wifi classifies as WIFI`() {
        assertEquals(
            NetworkCondition.WIFI,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = true,
                isValidated = true,
                hasWifi = true,
                hasCellular = false
            )
        )
    }

    @Test
    fun `validated wifi plus cellular classifies as WIFI`() {
        assertEquals(
            NetworkCondition.WIFI,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = true,
                isValidated = true,
                hasWifi = true,
                hasCellular = true
            )
        )
    }

    @Test
    fun `validated cellular only classifies as MOBILE_DATA`() {
        assertEquals(
            NetworkCondition.MOBILE_DATA,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = true,
                isValidated = true,
                hasWifi = false,
                hasCellular = true
            )
        )
    }

    @Test
    fun `validated ethernet or other non-cellular transport classifies as WIFI`() {
        assertEquals(
            NetworkCondition.WIFI,
            NetworkStateMonitor.classify(
                hasActiveNetwork = true,
                hasInternet = true,
                isValidated = true,
                hasWifi = false,
                hasCellular = false
            )
        )
    }
}
