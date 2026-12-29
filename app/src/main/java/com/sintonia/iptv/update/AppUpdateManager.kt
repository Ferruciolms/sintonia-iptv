package com.sintonia.iptv.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.sintonia.iptv.BuildConfig
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.remote.update.AppUpdateInfo
import com.sintonia.iptv.data.remote.update.GitHubAssetDto
import com.sintonia.iptv.data.remote.update.GitHubReleaseDto
import com.sintonia.iptv.domain.update.AppVersion
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AppUpdatePhase {
    data object Idle : AppUpdatePhase
    data class Checking(val manual: Boolean) : AppUpdatePhase
    data class UpToDate(val currentVersion: String, val manual: Boolean) : AppUpdatePhase
    data class Available(val info: AppUpdateInfo) : AppUpdatePhase
    data class Downloading(
        val info: AppUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdatePhase {
        val percent: Int
            get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
    }

    data class Verifying(val info: AppUpdateInfo) : AppUpdatePhase
    data class NeedsInstallPermission(val info: AppUpdateInfo, val apkFile: File) : AppUpdatePhase
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : AppUpdatePhase
    data class Error(
        val message: String,
        val info: AppUpdateInfo? = null,
        val manual: Boolean = true
    ) : AppUpdatePhase
}

data class AppUpdateUiState(
    val phase: AppUpdatePhase = AppUpdatePhase.Idle,
    val availableUpdate: AppUpdateInfo? = null,
    val dialogVisible: Boolean = false
)

object ApkInstaller {
    fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun createInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        val pkgUri = Uri.parse("package:${context.packageName}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val direct = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (direct.resolveActivity(context.packageManager) != null) {
                return direct
            }
        }
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

@Singleton
class AppUpdateManager internal constructor(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val preferences: AppPreferences,
    private val apiBaseUrl: String,
    private val repoOwner: String,
    private val repoName: String,
    private val currentVersionName: String,
    private val currentVersionCode: Int,
    private val clockMs: () -> Long,
    private val canInstallPackagesProvider: () -> Boolean,
    private val scope: CoroutineScope
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        json: Json,
        preferences: AppPreferences
    ) : this(
        context = context,
        okHttpClient = okHttpClient,
        json = json,
        preferences = preferences,
        apiBaseUrl = GITHUB_API_BASE_URL,
        repoOwner = BuildConfig.GITHUB_REPO_OWNER,
        repoName = BuildConfig.GITHUB_REPO_NAME,
        currentVersionName = BuildConfig.VERSION_NAME,
        currentVersionCode = BuildConfig.VERSION_CODE,
        clockMs = System::currentTimeMillis,
        canInstallPackagesProvider = { ApkInstaller.canInstallPackages(context) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    @Volatile
    private var checkJob: Job? = null

    @Volatile
    private var downloadJob: Job? = null

    private val updatesDir: File
        get() = File(context.cacheDir, UPDATES_DIR_NAME)

    fun cleanupCachedApks() {
        scope.launch {
            val currentPhase = _state.value.phase
            if (currentPhase is AppUpdatePhase.Downloading ||
                currentPhase is AppUpdatePhase.Verifying ||
                currentPhase is AppUpdatePhase.ReadyToInstall ||
                currentPhase is AppUpdatePhase.NeedsInstallPermission
            ) {
                return@launch
            }
            runCatching {
                updatesDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                        file.delete()
                    }
                }
            }
        }
    }

    fun checkForUpdates(manual: Boolean = false): Job {
        val currentPhase = _state.value.phase
        if (currentPhase is AppUpdatePhase.Downloading || currentPhase is AppUpdatePhase.Verifying) {
            if (manual) {
                _state.value = _state.value.copy(dialogVisible = true)
            }
            return downloadJob ?: scope.launch {}
        }
        checkJob?.takeIf { it.isActive }?.let { active ->
            return active
        }
        val job = scope.launch {
            performCheck(manual = manual)
        }
        checkJob = job
        return job
    }

    suspend fun performCheck(manual: Boolean = false) {
        val settings = preferences.settings.first()
        val now = clockMs()

        if (!manual) {
            if (!settings.autoCheckAppUpdates) return
            if (settings.lastUpdateCheckMs > 0L && (now - settings.lastUpdateCheckMs) < AUTO_CHECK_INTERVAL_MS) {
                return
            }
        }

        _state.value = _state.value.copy(
            phase = AppUpdatePhase.Checking(manual = manual)
        )

        val url = "${apiBaseUrl.trimEnd('/')}/repos/$repoOwner/$repoName/releases/latest"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")

        if (!manual && settings.lastReleaseEtag.isNotBlank()) {
            reqBuilder.header("If-None-Match", settings.lastReleaseEtag)
        }

        try {
            val responseResult = withContext(Dispatchers.IO) {
                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    val etag = response.header("ETag")
                    when {
                        response.code == 304 -> CheckResponse.NotModified(etag)
                        response.code == 404 -> CheckResponse.NoRelease(etag)
                        response.code == 403 && response.header("X-RateLimit-Remaining") == "0" ->
                            CheckResponse.Failure("Limite de consultas ao GitHub atingido. Tente novamente mais tarde.")
                        !response.isSuccessful ->
                            CheckResponse.Failure("Não foi possível verificar atualizações (HTTP ${response.code}).")
                        else -> {
                            val body = response.body?.string().orEmpty()
                            if (body.isBlank()) {
                                CheckResponse.Failure("Resposta vazia do GitHub.")
                            } else {
                                val dto = json.decodeFromString<GitHubReleaseDto>(body)
                                CheckResponse.Release(dto, etag)
                            }
                        }
                    }
                }
            }

            when (responseResult) {
                is CheckResponse.NotModified -> {
                    preferences.recordUpdateCheck(now, responseResult.etag)
                    val existing = _state.value.availableUpdate
                    if (existing != null) {
                        _state.value = _state.value.copy(
                            phase = AppUpdatePhase.Available(existing)
                        )
                    } else {
                        _state.value = AppUpdateUiState(
                            phase = AppUpdatePhase.UpToDate(currentVersionName, manual = false),
                            availableUpdate = null,
                            dialogVisible = false
                        )
                    }
                }

                is CheckResponse.NoRelease -> {
                    preferences.recordUpdateCheck(now, responseResult.etag)
                    _state.value = AppUpdateUiState(
                        phase = AppUpdatePhase.UpToDate(currentVersionName, manual = manual),
                        availableUpdate = null,
                        dialogVisible = false
                    )
                }

                is CheckResponse.Failure -> {
                    _state.value = _state.value.copy(
                        phase = if (manual) {
                            AppUpdatePhase.Error(
                                message = responseResult.message,
                                info = _state.value.availableUpdate,
                                manual = true
                            )
                        } else {
                            AppUpdatePhase.Idle
                        }
                    )
                }

                is CheckResponse.Release -> {
                    preferences.recordUpdateCheck(now, responseResult.etag)
                    val dto = responseResult.dto
                    if (dto.draft || dto.prerelease || dto.tagName.isBlank()) {
                        _state.value = AppUpdateUiState(
                            phase = AppUpdatePhase.UpToDate(currentVersionName, manual = manual),
                            availableUpdate = null,
                            dialogVisible = false
                        )
                        return
                    }

                    val apkAsset = selectSignedApkAsset(dto.assets)
                    val isNewer = AppVersion.isRemoteNewer(
                        remoteTagOrVersion = dto.tagName,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                        remoteApkName = apkAsset?.name
                    )

                    if (!isNewer) {
                        _state.value = AppUpdateUiState(
                            phase = AppUpdatePhase.UpToDate(currentVersionName, manual = manual),
                            availableUpdate = null,
                            dialogVisible = false
                        )
                        return
                    }

                    if (apkAsset == null) {
                        _state.value = if (manual) {
                            AppUpdateUiState(
                                phase = AppUpdatePhase.Error(
                                    message = "A versão ${dto.tagName} ainda não possui um APK assinado para instalação.",
                                    manual = true
                                ),
                                availableUpdate = null,
                                dialogVisible = false
                            )
                        } else {
                            AppUpdateUiState(phase = AppUpdatePhase.Idle)
                        }
                        return
                    }

                    val info = toAppUpdateInfo(dto, apkAsset)
                    val isSkipped = !manual && settings.skippedUpdateTag.equals(info.tagName, ignoreCase = true)
                    _state.value = AppUpdateUiState(
                        phase = AppUpdatePhase.Available(info),
                        availableUpdate = info,
                        dialogVisible = !isSkipped
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() }
                ?: "Erro de rede ao procurar atualizações."
            _state.value = _state.value.copy(
                phase = if (manual) {
                    AppUpdatePhase.Error(
                        message = msg,
                        info = _state.value.availableUpdate,
                        manual = true
                    )
                } else {
                    AppUpdatePhase.Idle
                }
            )
        }
    }

    fun openUpdateDialog() {
        val available = _state.value.availableUpdate ?: return
        val currentPhase = _state.value.phase
        val nextPhase = when (currentPhase) {
            is AppUpdatePhase.Downloading,
            is AppUpdatePhase.Verifying,
            is AppUpdatePhase.NeedsInstallPermission,
            is AppUpdatePhase.ReadyToInstall -> currentPhase
            else -> AppUpdatePhase.Available(available)
        }
        _state.value = _state.value.copy(
            phase = nextPhase,
            dialogVisible = true
        )
    }

    fun dismissDialog() {
        val currentPhase = _state.value.phase
        if (currentPhase is AppUpdatePhase.Downloading || currentPhase is AppUpdatePhase.Verifying) {
            // Keep running in background if dismissed, or close dialog cleanly
            _state.value = _state.value.copy(dialogVisible = false)
            return
        }
        val available = _state.value.availableUpdate
        _state.value = _state.value.copy(
            phase = if (available != null && currentPhase is AppUpdatePhase.Error) {
                AppUpdatePhase.Available(available)
            } else {
                currentPhase
            },
            dialogVisible = false
        )
    }

    fun skipVersion(tag: String) {
        scope.launch {
            preferences.setSkippedUpdateTag(tag)
        }
        _state.value = _state.value.copy(dialogVisible = false)
    }

    fun startDownload(info: AppUpdateInfo): Job {
        downloadJob?.cancel()
        val job = scope.launch {
            performDownload(info)
        }
        downloadJob = job
        return job
    }

    suspend fun performDownload(info: AppUpdateInfo) {
        _state.value = AppUpdateUiState(
            phase = AppUpdatePhase.Downloading(
                info = info,
                downloadedBytes = 0L,
                totalBytes = info.apkSizeBytes
            ),
            availableUpdate = info,
            dialogVisible = true
        )

        val dir = updatesDir
        if (!dir.exists()) dir.mkdirs()

        // Remove stale APK/part files before downloading
        dir.listFiles()?.forEach { existing ->
            if (existing.isFile && (existing.name.endsWith(".apk") || existing.name.endsWith(".part"))) {
                existing.delete()
            }
        }

        val safeName = sanitizeApkFileName(info.apkName, info.tagName)
        val partFile = File(dir, "$safeName.part")
        val finalFile = File(dir, safeName)

        try {
            val computedSha256 = withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(info.apkDownloadUrl)
                    .build()

                val call = okHttpClient.newCall(request)
                val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                    if (cause != null) call.cancel()
                }
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("Falha ao baixar o APK (HTTP ${response.code}).")
                        }
                        val body = response.body ?: throw IOException("Corpo vazio ao baixar o APK.")
                        val totalBytes = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes

                        val digest = MessageDigest.getInstance("SHA-256")
                        var downloaded = 0L
                        var lastEmittedMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(partFile).use { output ->
                                val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    downloaded += read

                                    val now = clockMs()
                                    if (now - lastEmittedMs >= PROGRESS_EMIT_INTERVAL_MS || downloaded == totalBytes) {
                                        lastEmittedMs = now
                                        _state.value = _state.value.copy(
                                            phase = AppUpdatePhase.Downloading(
                                                info = info,
                                                downloadedBytes = downloaded,
                                                totalBytes = totalBytes
                                            )
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }

                        digest.digest().joinToString("") { "%02x".format(it) }
                    }
                } finally {
                    cancelHandle.dispose()
                }
            }

            _state.value = _state.value.copy(phase = AppUpdatePhase.Verifying(info))

            val expectedSha = info.expectedSha256 ?: fetchChecksumFromAsset(info.checksumAssetUrl)
            if (expectedSha == null || !expectedSha.equals(computedSha256, ignoreCase = true)) {
                partFile.delete()
                _state.value = _state.value.copy(
                    phase = AppUpdatePhase.Error(
                        message = if (expectedSha == null) "SHA-256 indisponível. Instalação interrompida."
                            else "Falha na verificação de integridade (SHA-256). Tente baixar novamente.",
                        info = info,
                        manual = true
                    ),
                    dialogVisible = true
                )
                return
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            val nextPhase = if (canInstallPackagesProvider()) {
                AppUpdatePhase.ReadyToInstall(info = info, apkFile = finalFile)
            } else {
                AppUpdatePhase.NeedsInstallPermission(info = info, apkFile = finalFile)
            }
            _state.value = AppUpdateUiState(
                phase = nextPhase,
                availableUpdate = info,
                dialogVisible = true
            )
        } catch (ce: CancellationException) {
            partFile.delete()
            _state.value = AppUpdateUiState(
                phase = AppUpdatePhase.Available(info),
                availableUpdate = info,
                dialogVisible = true
            )
            throw ce
        } catch (t: Throwable) {
            partFile.delete()
            _state.value = AppUpdateUiState(
                phase = AppUpdatePhase.Error(
                    message = t.message?.takeIf { it.isNotBlank() } ?: "Erro ao baixar atualização.",
                    info = info,
                    manual = true
                ),
                availableUpdate = info,
                dialogVisible = true
            )
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun recheckInstallPermission() {
        val phase = _state.value.phase
        if (phase is AppUpdatePhase.NeedsInstallPermission && phase.apkFile.exists()) {
            if (canInstallPackagesProvider()) {
                _state.value = _state.value.copy(
                    phase = AppUpdatePhase.ReadyToInstall(phase.info, phase.apkFile),
                    dialogVisible = true
                )
            }
        }
    }

    private suspend fun fetchChecksumFromAsset(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            withContext(Dispatchers.IO) {
                val req = Request.Builder().url(url).build()
                okHttpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val text = res.peekBody(4_096L).string()
                    extractSha256Hex(text)
                }
            }
        }.getOrNull()
    }

    private fun selectSignedApkAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? =
        assets.firstOrNull { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) &&
                !asset.name.contains("unsigned", ignoreCase = true) &&
                asset.browserDownloadUrl.isNotBlank()
        }

    private fun toAppUpdateInfo(dto: GitHubReleaseDto, apkAsset: GitHubAssetDto): AppUpdateInfo {
        val checksumAsset = dto.assets.firstOrNull { asset ->
            asset.name.equals("${apkAsset.name}.sha256", ignoreCase = true)
        }
        val digestSha = dto.assets
            .firstOrNull { it.name == apkAsset.name }
            ?.digest
            ?.let(::extractSha256Hex)

        val cleanedNotes = dto.body.orEmpty()
            .replace("\r\n", "\n")
            .trim()

        return AppUpdateInfo(
            tagName = dto.tagName.trim(),
            versionName = dto.tagName.trim().removePrefix("v").removePrefix("V"),
            title = dto.name?.takeIf { it.isNotBlank() } ?: "Sintonia ${dto.tagName.trim()}",
            releaseNotes = cleanedNotes,
            apkName = apkAsset.name,
            apkDownloadUrl = apkAsset.browserDownloadUrl,
            apkSizeBytes = apkAsset.size,
            expectedSha256 = digestSha,
            checksumAssetUrl = checksumAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
            htmlUrl = dto.htmlUrl,
            publishedAt = dto.publishedAt
        )
    }

    private sealed interface CheckResponse {
        data class NotModified(val etag: String?) : CheckResponse
        data class NoRelease(val etag: String?) : CheckResponse
        data class Failure(val message: String) : CheckResponse
        data class Release(val dto: GitHubReleaseDto, val etag: String?) : CheckResponse
    }

    companion object {
        const val GITHUB_API_BASE_URL = "https://api.github.com"
        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L // 1x por dia
        private const val UPDATES_DIR_NAME = "updates"
        private const val DOWNLOAD_BUFFER_SIZE = 16 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private val SHA256_REGEX = Regex("""\b([0-9a-fA-F]{64})\b""")

        internal fun extractSha256Hex(raw: String): String? {
            val trimmed = raw.trim().removePrefix("sha256:").removePrefix("SHA256:")
            return SHA256_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase()
        }

        internal fun sanitizeApkFileName(apkName: String, tagName: String): String {
            val base = apkName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                .trim('_')
            return when {
                base.isBlank() -> "sintonia-${tagName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")}.apk"
                base.endsWith(".apk", ignoreCase = true) -> base
                else -> "$base.apk"
            }
        }
    }
}
