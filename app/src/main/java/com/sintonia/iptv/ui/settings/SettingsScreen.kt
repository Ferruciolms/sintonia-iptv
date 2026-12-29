package com.sintonia.iptv.ui.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.sintonia.iptv.BuildConfig
import com.sintonia.iptv.data.local.ExtraEpgSourceEntity
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.SyncStateEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.prefs.BufferProfile
import com.sintonia.iptv.data.prefs.UserSettings
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.security.ParentalLockManager
import com.sintonia.iptv.sync.ActiveSyncStatus
import com.sintonia.iptv.sync.SyncScheduler
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.PinDialog
import com.sintonia.iptv.ui.components.VerifyPinDialog
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.TvToggleRow
import com.sintonia.iptv.ui.theme.LocalLowPerfDevice
import com.sintonia.iptv.ui.theme.SintoniaColors
import com.sintonia.iptv.update.AppUpdateManager
import com.sintonia.iptv.update.AppUpdatePhase
import com.sintonia.iptv.update.AppUpdateUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val providers: List<ProviderEntity> = emptyList(),
    val activeProviderId: Long? = null,
    val syncState: SyncStateEntity? = null,
    val syncStatus: ActiveSyncStatus = ActiveSyncStatus(),
    val extraEpgSources: List<ExtraEpgSourceEntity> = emptyList(),
    val updateState: AppUpdateUiState = AppUpdateUiState(),
    val toastMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: AppPreferences,
    private val providerRepository: ProviderRepository,
    private val userStateRepository: UserStateRepository,
    private val curationRepository: CurationRepository,
    private val epgRepository: EpgRepository,
    private val parentalLockManager: ParentalLockManager,
    private val syncScheduler: SyncScheduler,
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    private val toast = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settings,
        providerRepository.observeProviders(),
        syncScheduler.observeGlobalSyncStatus(),
        appUpdateManager.state,
        toast
    ) { settings, providers, syncStatus, updateState, msg ->
        val activeId = settings.activeProviderId ?: providers.firstOrNull()?.id
        SettingsUiState(
            settings = settings,
            providers = providers,
            activeProviderId = activeId,
            syncStatus = syncStatus,
            updateState = updateState,
            toastMessage = msg
        )
    }.flatMapLatest { base ->
        val pid = base.activeProviderId
        if (pid == null) flowOf(base)
        else combine(
            userStateRepository.observeSyncState(pid),
            curationRepository.observeExtraEpgSources(pid)
        ) { syncState, extraEpgs ->
            base.copy(syncState = syncState, extraEpgSources = extraEpgs)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun selectProvider(id: Long) {
        viewModelScope.launch { providerRepository.setActiveProvider(id) }
    }

    fun deleteProvider(id: Long) {
        viewModelScope.launch { providerRepository.deleteProvider(id) }
    }

    fun setSyncInterval(hours: Int) {
        viewModelScope.launch {
            preferences.setSyncIntervalHours(hours)
            val wifiOnly = preferences.settings.first().syncWifiOnly
            syncScheduler.schedulePeriodic(hours, wifiOnly)
        }
    }

    fun setSyncWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            preferences.setSyncWifiOnly(wifiOnly)
            val interval = preferences.settings.first().syncIntervalHours
            syncScheduler.schedulePeriodic(interval, wifiOnly)
        }
    }

    fun syncNow() {
        val pid = uiState.value.activeProviderId ?: return
        syncScheduler.enqueueImmediateSync(providerId = pid, userInitiated = true)
    }

    fun setStreamFormat(format: String) {
        viewModelScope.launch { preferences.setLiveStreamFormat(format) }
    }

    fun setUserAgent(ua: String) {
        viewModelScope.launch {
            preferences.setUserAgent(ua)
            toast.value = "User-Agent atualizado."
        }
    }

    fun adjustEpgOffset(delta: Int) {
        viewModelScope.launch {
            val cur = preferences.settings.first().epgOffsetHours
            preferences.setEpgOffsetHours(cur + delta)
        }
    }

    fun setLivePreviewEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setLivePreviewEnabled(enabled) }
    }

    fun setLaunchLastChannel(enabled: Boolean) {
        viewModelScope.launch { preferences.setLaunchLastChannel(enabled) }
    }

    fun setBufferProfile(profile: BufferProfile) {
        viewModelScope.launch { preferences.setBufferProfile(profile) }
    }

    fun setAutoFallbackFormat(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoFallbackFormat(enabled) }
    }

    fun setGroupDuplicateChannels(enabled: Boolean) {
        viewModelScope.launch { preferences.setGroupDuplicateChannels(enabled) }
    }

    fun setAutoCheckAppUpdates(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoCheckAppUpdates(enabled) }
    }

    fun checkForAppUpdates() {
        appUpdateManager.checkForUpdates(manual = true)
    }

    fun openAvailableAppUpdate() {
        appUpdateManager.openUpdateDialog()
    }

    suspend fun verifyCurrentPin(pin: String) = parentalLockManager.verifyCurrentPin(pin)

    suspend fun hasPin() = parentalLockManager.hasPinConfigured()

    suspend fun setParentalPin(pin: String): Boolean {
        val ok = parentalLockManager.setPin(pin)
        if (ok) toast.value = "PIN parental configurado."
        return ok
    }

    fun clearParentalPin() {
        viewModelScope.launch {
            parentalLockManager.clearPin()
            toast.value = "PIN parental removido."
        }
    }

    fun addExtraEpgSource(
        name: String,
        url: String,
        onResult: (message: String, isError: Boolean) -> Unit = { _, _ -> }
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            val msg = "Informe a URL XMLTV (.xml ou .xml.gz)."
            toast.value = msg
            onResult(msg, true)
            return
        }
        val pid = uiState.value.activeProviderId
        if (pid == null) {
            val msg = "Nenhum provedor ativo encontrado."
            toast.value = msg
            onResult(msg, true)
            return
        }
        viewModelScope.launch {
            runCatching { curationRepository.addExtraEpgSource(pid, name, cleanUrl) }
                .onSuccess {
                    val msg = "Fonte XMLTV adicionada. Atualize para importar."
                    toast.value = msg
                    onResult(msg, false)
                }
                .onFailure {
                    val msg = it.message ?: "URL inválida."
                    toast.value = msg
                    onResult(msg, true)
                }
        }
    }

    fun toggleExtraEpgSource(id: Long, enabled: Boolean) {
        viewModelScope.launch { curationRepository.setExtraEpgSourceEnabled(id, enabled) }
    }

    fun deleteExtraEpgSource(id: Long) {
        viewModelScope.launch { curationRepository.deleteExtraEpgSource(id) }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearCache(context: Context) {
        viewModelScope.launch {
            val pid = uiState.value.activeProviderId
            if (pid != null) epgRepository.clearEpg(pid)
            runCatching {
                context.imageLoader.memoryCache?.clear()
                context.imageLoader.diskCache?.clear()
            }
            toast.value = "Cache de imagens e guia limpo."
        }
    }
}

@Composable
fun SettingsScreen(
    onAddProvider: () -> Unit,
    onManageProfiles: () -> Unit = {},
    onManageCategories: () -> Unit = {},
    onOpenLanSync: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lowPerf = LocalLowPerfDevice.current
    val scope = rememberCoroutineScope()

    var uaInput by remember(state.settings.userAgent) { mutableStateOf(state.settings.userAgent) }
    var extraEpgName by remember { mutableStateOf("") }
    var extraEpgUrl by remember { mutableStateOf("") }
    var extraEpgFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showPinSetupDialog by remember { mutableStateOf(false) }

    val hasPin = state.settings.parentalPinHash.isNotBlank()
    var protectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun authorize(action: () -> Unit) {
        scope.launch {
            if (viewModel.hasPin()) protectedAction = action else action()
        }
    }

    protectedAction?.let { action ->
        VerifyPinDialog(
            verify = viewModel::verifyCurrentPin,
            onVerified = {
                protectedAction = null
                action()
            },
            onDismiss = { protectedAction = null }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Text("Ajustes", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        }

        // Perfis, Curadoria & Família
        item {
            SettingsCard(title = "Perfis, Curadoria e Família") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TvSecondaryButton(
                        label = "Perfis",
                        icon = Icons.Rounded.Person,
                        onClick = onManageProfiles,
                        modifier = Modifier.weight(1f)
                    )
                    TvSecondaryButton(
                        label = "Categorias",
                        icon = Icons.Rounded.Category,
                        onClick = { authorize(onManageCategories) },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = SintoniaColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Controle parental (PIN)", color = SintoniaColors.TextPrimary)
                        Text(
                            text = if (hasPin) "Ativo (PIN de 4 dígitos configurado)" else "Desativado",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvSecondaryButton(
                            label = if (hasPin) "Alterar" else "Definir",
                            icon = Icons.Rounded.Lock,
                            onClick = { authorize { showPinSetupDialog = true } }
                        )
                        if (hasPin) {
                            TvSecondaryButton(
                                label = "Remover",
                                onClick = { authorize(viewModel::clearParentalPin) }
                            )
                        }
                    }
                }

                TvToggleRow(
                    title = "Agrupar canais duplicados (SD/HD/FHD/4K)",
                    subtitle = "Unifica variantes e permite escolher fonte dentro do player",
                    checked = state.settings.groupDuplicateChannels,
                    onCheckedChange = viewModel::setGroupDuplicateChannels
                )

                TvSecondaryButton(
                    label = "Sincronização na rede local (TV ↔ Celular)",
                    icon = Icons.Rounded.Sync,
                    iconTint = SintoniaColors.Secondary,
                    onClick = onOpenLanSync,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Provedores
        item {
            SettingsCard(title = "Provedores") {
                state.providers.forEach { p ->
                    val isActive = p.id == state.activeProviderId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) Color.White.copy(alpha = 0.08f) else SintoniaColors.SurfaceHighlight,
                        border = BorderStroke(1.dp, if (isActive) Color.White.copy(alpha = 0.4f) else SintoniaColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    if (isActive) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Ativo", tint = SintoniaColors.Secondary)
                                    }
                                }
                                Text(
                                    text = "${p.type} • Validade: ${Formatters.formatDate(p.expDateEpochSec)} • Conexões: ${p.activeConnections}/${p.maxConnections}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SintoniaColors.TextSecondary
                                )
                            }
                            if (!isActive) {
                                TvSecondaryButton(label = "Ativar", onClick = { viewModel.selectProvider(p.id) })
                            }
                            TvSecondaryButton(
                                label = "Remover",
                                icon = Icons.Rounded.Delete,
                                iconTint = SintoniaColors.LiveRed,
                                onClick = { viewModel.deleteProvider(p.id) }
                            )
                        }
                    }
                }
                TvSecondaryButton(
                    label = "Adicionar provedor",
                    icon = Icons.Rounded.Add,
                    onClick = onAddProvider,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Atualização automática
        item {
            SettingsCard(title = "Atualização automática") {
                val sync = state.syncState
                Text(
                    text = "Última atualização: ${Formatters.formatRelativeTime(sync?.lastCatalogSyncMs ?: 0L)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SintoniaColors.TextPrimary
                )
                if (sync != null && sync.lastCatalogSyncMs > 0L) {
                    Text(
                        text = "${sync.liveCount} canais • ${sync.movieCount} filmes • ${sync.seriesCount} séries • ${sync.programCount} programas no guia",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary
                    )
                }
                if (!sync?.lastError.isNullOrBlank()) {
                    Text("Avisos: ${sync?.lastError}", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Warning)
                }

                Text("Intervalo de sincronização", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "Desligado", 6 to "6 h", 12 to "12 h", 24 to "24 h")) { (h, label) ->
                        CategoryPill(
                            label = label,
                            selected = state.settings.syncIntervalHours == h,
                            onClick = { viewModel.setSyncInterval(h) }
                        )
                    }
                }

                TvToggleRow(
                    title = "Sincronizar apenas no Wi-Fi",
                    checked = state.settings.syncWifiOnly,
                    onCheckedChange = viewModel::setSyncWifiOnly
                )

                if (state.syncStatus.isRunning) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(state.syncStatus.stage, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Secondary)
                        LinearProgressIndicator(
                            progress = { (state.syncStatus.percent / 100f).coerceIn(0f, 1f) },
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }

                TvPrimaryButton(
                    label = "Atualizar agora",
                    icon = Icons.Rounded.Sync,
                    enabled = !state.syncStatus.isRunning && state.activeProviderId != null,
                    onClick = viewModel::syncNow,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Reprodução e EPG
        item {
            SettingsCard(title = "Reprodução e Guia") {
                Text("Formato de stream ao vivo", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        CategoryPill("MPEG-TS (.ts)", state.settings.liveStreamFormat == "ts", onClick = { viewModel.setStreamFormat("ts") })
                    }
                    item {
                        CategoryPill("HLS (.m3u8)", state.settings.liveStreamFormat == "m3u8", onClick = { viewModel.setStreamFormat("m3u8") })
                    }
                }

                TvToggleRow(
                    title = "Fallback automático TS ↔ HLS",
                    subtitle = "Alterna o formato automaticamente em caso de erro de stream",
                    checked = state.settings.autoFallbackFormat,
                    onCheckedChange = viewModel::setAutoFallbackFormat
                )

                Text("Perfil de buffer", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BufferProfile.entries) { profile ->
                        CategoryPill(
                            label = profile.label,
                            selected = state.settings.bufferProfile == profile,
                            onClick = { viewModel.setBufferProfile(profile) }
                        )
                    }
                }

                TvToggleRow(
                    title = "Abrir no último canal ao iniciar",
                    checked = state.settings.launchLastChannel,
                    onCheckedChange = viewModel::setLaunchLastChannel
                )

                HorizontalDivider(color = SintoniaColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Ajuste de horário do EPG", color = SintoniaColors.TextPrimary)
                        val off = state.settings.epgOffsetHours
                        Text(
                            text = if (off >= 0) "+${off} h" else "$off h",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.Secondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvSecondaryButton(label = "-1 h", onClick = { viewModel.adjustEpgOffset(-1) })
                        TvSecondaryButton(label = "+1 h", onClick = { viewModel.adjustEpgOffset(1) })
                    }
                }

                TvToggleRow(
                    title = "Pré-visualização de vídeo na lista ao vivo",
                    subtitle = if (lowPerf) "Otimizado: desativado automaticamente em Fire Stick / baixa RAM para evitar crashes" else null,
                    checked = state.settings.livePreviewEnabled && !lowPerf,
                    onCheckedChange = viewModel::setLivePreviewEnabled
                )

                HorizontalDivider(color = SintoniaColors.Border)

                Text("Fontes XMLTV extras (EPG avançado)", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                state.extraEpgSources.forEach { src ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TvToggleRow(
                            title = src.name,
                            subtitle = if (src.enabled) "Fonte ativa" else "Fonte desativada",
                            checked = src.enabled,
                            onCheckedChange = { viewModel.toggleExtraEpgSource(src.id, it) }
                        )
                        TvSecondaryButton(
                            label = "Remover ${src.name}",
                            icon = Icons.Rounded.Delete,
                            iconTint = SintoniaColors.LiveRed,
                            onClick = { viewModel.deleteExtraEpgSource(src.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                SintoniaTextField(
                    value = extraEpgName,
                    onValueChange = {
                        extraEpgName = it
                        extraEpgFeedback = null
                    },
                    label = { Text("Nome da fonte EPG (ex: Brasil XMLTV)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SintoniaTextField(
                    value = extraEpgUrl,
                    onValueChange = {
                        extraEpgUrl = it
                        extraEpgFeedback = null
                    },
                    label = { Text("URL XMLTV (.xml ou .xml.gz)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TvSecondaryButton(
                    label = "Adicionar fonte EPG",
                    icon = Icons.Rounded.Add,
                    onClick = {
                        viewModel.addExtraEpgSource(extraEpgName, extraEpgUrl) { msg, isError ->
                            extraEpgFeedback = msg to isError
                            if (!isError) {
                                extraEpgName = ""
                                extraEpgUrl = ""
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                extraEpgFeedback?.let { (message, isError) ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) SintoniaColors.LiveRed else SintoniaColors.Success
                    )
                }

                HorizontalDivider(color = SintoniaColors.Border)

                SintoniaTextField(
                    value = uaInput,
                    onValueChange = { uaInput = it },
                    label = { Text("User-Agent") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TvSecondaryButton(
                    label = "Salvar User-Agent",
                    onClick = { viewModel.setUserAgent(uaInput) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Atualização do aplicativo (GitHub Releases)
        item {
            SettingsCard(title = "Atualização do aplicativo") {
                val updateState = state.updateState
                val phase = updateState.phase
                val available = updateState.availableUpdate
                val isChecking = phase is AppUpdatePhase.Checking && phase.manual

                Text(
                    text = "Versão instalada: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SintoniaColors.TextPrimary
                )

                TvToggleRow(
                    title = "Procurar atualizações automaticamente",
                    subtitle = "Verifica novas versões estáveis 1 vez por dia ao abrir o app",
                    checked = state.settings.autoCheckAppUpdates,
                    onCheckedChange = viewModel::setAutoCheckAppUpdates
                )

                when {
                    isChecking -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Procurando atualizações…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SintoniaColors.Secondary
                            )
                            LinearProgressIndicator(
                                color = SintoniaColors.Secondary,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }

                    available != null -> {
                        Text(
                            text = "Nova versão disponível: ${available.tagName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.Secondary
                        )
                    }

                    phase is AppUpdatePhase.UpToDate && phase.manual -> {
                        Text(
                            text = "Você já está na versão mais recente (v${phase.currentVersion}).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.Success
                        )
                    }

                    phase is AppUpdatePhase.Error && phase.manual -> {
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.Warning
                        )
                    }
                }

                if (available != null) {
                    TvPrimaryButton(
                        label = "Atualizar para ${available.tagName}",
                        icon = Icons.Rounded.SystemUpdate,
                        onClick = viewModel::openAvailableAppUpdate,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                TvSecondaryButton(
                    label = if (isChecking) "Procurando…" else "Procurar atualizações",
                    icon = Icons.Rounded.SystemUpdate,
                    iconTint = SintoniaColors.Secondary,
                    enabled = !isChecking,
                    onClick = viewModel::checkForAppUpdates,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Cache e Sobre
        item {
            SettingsCard(title = "Armazenamento e Sobre") {
                TvSecondaryButton(
                    label = "Limpar cache de imagens e guia",
                    onClick = { viewModel.clearCache(context) },
                    modifier = Modifier.fillMaxWidth()
                )
                state.toastMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Success)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Sintonia ${BuildConfig.VERSION_NAME} — Reprodutor IPTV otimizado para Fire Stick, Android TV e Android.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SintoniaColors.TextSecondary
                )
                Text(
                    text = "Este aplicativo não fornece nem hospeda listas ou conteúdo multimídia.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SintoniaColors.TextMuted
                )
            }
        }
    }

    if (showPinSetupDialog) {
        PinDialog(
            title = if (hasPin) "Alterar PIN parental" else "Definir PIN parental",
            subtitle = "Escolha um código numérico de 4 dígitos",
            onPinEntered = { pin ->
                scope.launch {
                    viewModel.setParentalPin(pin)
                    showPinSetupDialog = false
                }
            },
            onDismiss = { showPinSetupDialog = false }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SintoniaColors.SurfaceElevated,
        border = BorderStroke(1.dp, SintoniaColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
            content()
        }
    }
}
