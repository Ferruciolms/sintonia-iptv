package com.sintonia.iptv.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun `parses valid version strings with or without v prefix`() {
        assertEquals(AppVersion(listOf(1, 0)), AppVersion.parse("v1.0"))
        assertEquals(AppVersion(listOf(1, 0)), AppVersion.parse("1.0"))
        assertEquals(AppVersion(listOf(2, 1, 3)), AppVersion.parse("V2.1.3"))
        assertEquals(AppVersion(listOf(1, 2, 0), "beta.1"), AppVersion.parse("v1.2.0-beta.1"))
    }

    @Test
    fun `returns null for invalid version strings`() {
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("v"))
        assertNull(AppVersion.parse("release-latest"))
        assertNull(AppVersion.parse("1.a.0"))
    }

    @Test
    fun `compares semantic versions with differing segment counts`() {
        assertEquals(0, AppVersion.parse("1.0")!!.compareTo(AppVersion.parse("1.0.0")!!))
        assertTrue(AppVersion.parse("1.1")!! > AppVersion.parse("1.0")!!)
        assertTrue(AppVersion.parse("1.0.1")!! > AppVersion.parse("1.0")!!)
        assertTrue(AppVersion.parse("1.10")!! > AppVersion.parse("1.2")!!)
        assertTrue(AppVersion.parse("2.0")!! > AppVersion.parse("1.9.9")!!)
    }

    @Test
    fun `stable release is newer than pre-release of same version`() {
        assertTrue(AppVersion.parse("1.1")!! > AppVersion.parse("1.1-beta.1")!!)
        assertTrue(AppVersion.parse("1.1-rc.1")!! > AppVersion.parse("1.1-beta.2")!!)
        assertTrue(AppVersion.parse("1.1-beta.10")!! > AppVersion.parse("1.1-beta.2")!!)
    }

    @Test
    fun `extracts build code from release apk naming convention`() {
        assertEquals(1, AppVersion.extractBuildCode("Sintonia-v1.0-b1-release.apk"))
        assertEquals(12, AppVersion.extractBuildCode("Sintonia-v2.1.0-b12-release.apk"))
        assertNull(AppVersion.extractBuildCode("Sintonia-v1.0.apk"))
    }

    @Test
    fun `isRemoteNewer handles version bump, equal version, and build code tie breaker`() {
        assertTrue(AppVersion.isRemoteNewer("v1.1", "1.0", 1, "Sintonia-v1.1-b2-release.apk"))
        assertFalse(AppVersion.isRemoteNewer("v1.0", "1.0", 1, "Sintonia-v1.0-b1-release.apk"))
        assertFalse(AppVersion.isRemoteNewer("v0.9", "1.0", 1, "Sintonia-v0.9-b1-release.apk"))
        // Same versionName, higher build number in APK filename -> treated as newer
        assertTrue(AppVersion.isRemoteNewer("v1.0", "1.0", 1, "Sintonia-v1.0-b2-release.apk"))
    }
}
