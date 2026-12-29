package com.sintonia.iptv.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sintonia.iptv.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var preferences: AppPreferences
    private lateinit var testScope: CoroutineScope
    private var nowMs: Long = 1_700_000_000_000L
    private var canInstall: Boolean = true

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()
        preferences = AppPreferences(context)
        runBlocking {
            preferences.setAutoCheckAppUpdates(true)
            preferences.setSkippedUpdateTag("")
            preferences.recordUpdateCheck(0L, "")
        }
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        testScope.cancel()
        server.shutdown()
        File(context.cacheDir, "updates").deleteRecursively()
    }

    private fun createManager(
        currentVersionName: String = "1.0",
        currentVersionCode: Int = 1
    ): AppUpdateManager = AppUpdateManager(
        context = context,
        okHttpClient = OkHttpClient(),
        json = json,
        preferences = preferences,
        apiBaseUrl = server.url("/").toString().trimEnd('/'),
        repoOwner = "Lucosec",
        repoName = "sintonia-iptv",
        currentVersionName = currentVersionName,
        currentVersionCode = currentVersionCode,
        clockMs = { nowMs },
        canInstallPackagesProvider = { canInstall },
        scope = testScope
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `detects newer signed release, ignores unsigned apk, and shows dialog`() = runTest {
        val apkUrl = server.url("/download/Sintonia-v1.1-b2-release.apk").toString()
        val shaUrl = server.url("/download/Sintonia-v1.1-b2-release.apk.sha256").toString()
        val fakeHash = "a".repeat(64)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("ETag", "\"etag-v1.1\"")
                .setBody(
                    """
                    {
                      "tag_name": "v1.1",
                      "name": "Sintonia v1.1",
                      "body": "Melhorias no player",
                      "draft": false,
                      "prerelease": false,
                      "html_url": "https://github.com/Lucosec/sintonia-iptv/releases/tag/v1.1",
                      "assets": [
                        {
                          "name": "Sintonia-v1.1-b2-release-unsigned.apk",
                          "size": 1000,
                          "browser_download_url": "https://example.com/unsigned.apk"
                        },
                        {
                          "name": "Sintonia-v1.1-b2-release.apk",
                          "size": 3744322,
                          "browser_download_url": "$apkUrl",
                          "digest": "sha256:$fakeHash"
                        },
                        {
                          "name": "Sintonia-v1.1-b2-release.apk.sha256",
                          "size": 95,
                          "browser_download_url": "$shaUrl"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )

        val manager = createManager(currentVersionName = "1.0", currentVersionCode = 1)
        manager.performCheck(manual = true)

        val uiState = manager.state.value
        assertTrue(uiState.dialogVisible)
        val available = uiState.phase as? AppUpdatePhase.Available
        assertNotNull(available)
        assertEquals("v1.1", available!!.info.tagName)
        assertEquals("Sintonia-v1.1-b2-release.apk", available.info.apkName)
        assertEquals(fakeHash, available.info.expectedSha256)
    }

    @Test
    fun `respects 24h auto-check cooldown and allows manual bypass`() = runTest {
        val releaseJson = """
            {
              "tag_name": "v1.0",
              "name": "Sintonia v1.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "Sintonia-v1.0-b1-release.apk",
                  "size": 1000,
                  "browser_download_url": "https://example.com/v1.0.apk"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setHeader("ETag", "\"etag-1\"").setBody(releaseJson))
        server.enqueue(MockResponse().setResponseCode(200).setHeader("ETag", "\"etag-1\"").setBody(releaseJson))

        val manager = createManager(currentVersionName = "1.0", currentVersionCode = 1)

        // 1st automatic check runs
        manager.performCheck(manual = false)
        assertEquals(1, server.requestCount)

        // 2nd automatic check 12 hours later is skipped due to 24h cooldown
        nowMs += 12L * 60 * 60 * 1000
        manager.performCheck(manual = false)
        assertEquals(1, server.requestCount)

        // Manual check bypasses cooldown immediately
        manager.performCheck(manual = true)
        assertEquals(2, server.requestCount)
        assertTrue(manager.state.value.phase is AppUpdatePhase.UpToDate)
    }

    @Test
    fun `respects skipped version on automatic check but surfaces on manual check`() = runTest {
        val apkUrl = server.url("/download/Sintonia-v1.2-b3-release.apk").toString()
        val body = """
            {
              "tag_name": "v1.2",
              "name": "Sintonia v1.2",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "Sintonia-v1.2-b3-release.apk",
                  "size": 2048,
                  "browser_download_url": "$apkUrl"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        preferences.setSkippedUpdateTag("v1.2")
        val manager = createManager(currentVersionName = "1.0", currentVersionCode = 1)

        // Automatic check detects update in background state but does NOT pop dialog
        manager.performCheck(manual = false)
        assertFalse(manager.state.value.dialogVisible)
        assertNotNull(manager.state.value.availableUpdate)

        // Manual check opens dialog even if previously skipped
        manager.performCheck(manual = true)
        assertTrue(manager.state.value.dialogVisible)
    }

    @Test
    fun `downloads apk, verifies sha256 via checksum asset, and transitions to ReadyToInstall`() = runTest {
        val apkBytes = "FAKE_SIGNED_APK_PAYLOAD_FOR_TEST".toByteArray()
        val expectedHash = sha256(apkBytes)
        val apkUrl = server.url("/download/Sintonia-v1.1-b2-release.apk").toString()
        val shaUrl = server.url("/download/Sintonia-v1.1-b2-release.apk.sha256").toString()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "tag_name": "v1.1",
                      "name": "Sintonia v1.1",
                      "draft": false,
                      "prerelease": false,
                      "assets": [
                        {
                          "name": "Sintonia-v1.1-b2-release.apk",
                          "size": ${apkBytes.size},
                          "browser_download_url": "$apkUrl"
                        },
                        {
                          "name": "Sintonia-v1.1-b2-release.apk.sha256",
                          "size": 95,
                          "browser_download_url": "$shaUrl"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(apkBytes)))
        server.enqueue(MockResponse().setResponseCode(200).setBody("$expectedHash  Sintonia-v1.1-b2-release.apk\n"))

        canInstall = true
        val manager = createManager()
        manager.performCheck(manual = true)
        val info = (manager.state.value.phase as AppUpdatePhase.Available).info

        manager.performDownload(info)

        val ready = manager.state.value.phase as? AppUpdatePhase.ReadyToInstall
        assertNotNull(ready)
        assertTrue(ready!!.apkFile.exists())
        assertEquals(apkBytes.size.toLong(), ready.apkFile.length())
    }

    @Test
    fun missingChecksumStopsInstallation() = runTest {
        server.enqueue(MockResponse().setBody("test"))
        val info = com.sintonia.iptv.data.remote.update.AppUpdateInfo(
            tagName = "v2", versionName = "2", title = "Test", releaseNotes = "",
            apkName = "test.apk", apkDownloadUrl = server.url("/test.apk").toString(), apkSizeBytes = 4L
        )
        val manager = createManager()
        manager.performDownload(info)
        assertTrue(manager.state.value.phase is AppUpdatePhase.Error)
        assertTrue(File(context.cacheDir, "updates").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `rejects corrupted download when sha256 mismatches and removes temp file`() = runTest {
        val apkBytes = "CORRUPTED_APK_BYTES".toByteArray()
        val wrongHash = "0".repeat(64)
        val apkUrl = server.url("/download/Sintonia-v1.1-b2-release.apk").toString()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "tag_name": "v1.1",
                      "name": "Sintonia v1.1",
                      "draft": false,
                      "prerelease": false,
                      "assets": [
                        {
                          "name": "Sintonia-v1.1-b2-release.apk",
                          "size": ${apkBytes.size},
                          "browser_download_url": "$apkUrl",
                          "digest": "sha256:$wrongHash"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(apkBytes)))

        val manager = createManager()
        manager.performCheck(manual = true)
        val info = (manager.state.value.phase as AppUpdatePhase.Available).info

        manager.performDownload(info)

        val err = manager.state.value.phase as? AppUpdatePhase.Error
        assertNotNull(err)
        assertTrue(err!!.message.contains("SHA-256"))
        val leftover = File(context.cacheDir, "updates").listFiles().orEmpty()
        assertEquals(0, leftover.size)
    }

    @Test
    fun `transitions to NeedsInstallPermission when package install permission is missing`() = runTest {
        val apkBytes = "VALID_APK_NEEDS_PERMISSION".toByteArray()
        val expectedHash = sha256(apkBytes)
        val apkUrl = server.url("/download/Sintonia-v1.1-b2-release.apk").toString()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "tag_name": "v1.1",
                      "name": "Sintonia v1.1",
                      "draft": false,
                      "prerelease": false,
                      "assets": [
                        {
                          "name": "Sintonia-v1.1-b2-release.apk",
                          "size": ${apkBytes.size},
                          "browser_download_url": "$apkUrl",
                          "digest": "sha256:$expectedHash"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(apkBytes)))

        canInstall = false
        val manager = createManager()
        manager.performCheck(manual = true)
        val info = (manager.state.value.phase as AppUpdatePhase.Available).info

        manager.performDownload(info)

        assertTrue(manager.state.value.phase is AppUpdatePhase.NeedsInstallPermission)

        // Simulate user granting permission in Android settings and returning to app
        canInstall = true
        manager.recheckInstallPermission()
        assertTrue(manager.state.value.phase is AppUpdatePhase.ReadyToInstall)
    }
}
