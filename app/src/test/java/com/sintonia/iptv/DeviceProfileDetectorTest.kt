package com.sintonia.iptv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileDetectorTest {

    @Test
    fun `detects Android TV sticks with 1GB or 2GB RAM or quad-core CPU as low perf`() {
        // Xiaomi Mi TV Stick (1 GB RAM, 4 cores, non-FireTV, memoryClass=256)
        assertTrue(
            DeviceProfileDetector.isLowPerfHardware(
                isTv = true,
                isFireTv = false,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 1_000_000_000L,
                cpuCores = 4
            )
        )

        // Chromecast with Google TV / Onn 4K (2 GB RAM, 4 cores, non-FireTV)
        assertTrue(
            DeviceProfileDetector.isLowPerfHardware(
                isTv = true,
                isFireTv = false,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 2_000_000_000L,
                cpuCores = 4
            )
        )

        // Android TV box with 4GB RAM but weak 4-core CPU
        assertTrue(
            DeviceProfileDetector.isLowPerfHardware(
                isTv = true,
                isFireTv = false,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 4_000_000_000L,
                cpuCores = 4
            )
        )

        // Modern Android phone (8 GB RAM, 8 cores) stays full fidelity
        assertFalse(
            DeviceProfileDetector.isLowPerfHardware(
                isTv = false,
                isFireTv = false,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 8_000_000_000L,
                cpuCores = 8
            )
        )
    }
}
