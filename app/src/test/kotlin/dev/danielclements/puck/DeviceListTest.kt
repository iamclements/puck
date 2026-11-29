package dev.danielclements.puck

import dev.atvremote.protocol.discovery.AppleTvDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceListTest {

    private fun tv(key: String, address: String = "192.168.1.10") =
        AppleTvDevice(key, address, 49000, identifier = key)

    @Test
    fun `every saved TV stays listed when discovery cannot see it`() {
        val merged = mergeDevices(listOf(tv("den")), listOf(tv("office"), tv("bedroom"), tv("den")))
        assertEquals(listOf("den", "office", "bedroom"), merged.map { it.credentialKey })
    }

    @Test
    fun `what discovery found wins over the saved details`() {
        val merged = mergeDevices(listOf(tv("den", "192.168.1.20")), listOf(tv("den")))
        assertEquals(listOf("192.168.1.20"), merged.map { it.address })
    }

    @Test
    fun `a TV advertised twice is listed once`() {
        val merged = mergeDevices(listOf(tv("den"), tv("den", "192.168.1.30")), emptyList())
        assertEquals(1, merged.size)
    }
}
