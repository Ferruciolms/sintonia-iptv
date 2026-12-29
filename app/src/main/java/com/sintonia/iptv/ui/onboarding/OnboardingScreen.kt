package com.sintonia.iptv.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.sintonia.iptv.ui.components.TvPrimaryButton
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SyncRepository
import com.sintonia.iptv.sync.SyncScheduler
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val isBusy: Boolean = false,
    val stageMessage: String = "",
    val progressPercent: Int = 0,
    val accountSummary: String? = null,
    val errorMessage: String? = null,
    val completed: Boolean = false
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val syncRepository: SyncRepository,
    private val syncScheduler: SyncScheduler,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun connectXtream(
        profileName: String,
        serverUrl: String,
        username: String,
        password: String,
        onFinished: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState(isBusy = true, stageMessage = "Validando conta…", progressPercent = 5)
            val result = providerRepository.validateAndAddXtreamProvider(profileName, serverUrl, username, password)
            result.onFailure {
                _uiState.value = OnboardingUiState(errorMessage = "Não foi possível conectar. Verifique o servidor e as credenciais.")
                return@launch
            }
            val info = result.getOrThrow()
            val summary = "Conta ${info.status} • Validade: ${Formatters.formatDate(info.expDateEpochSec)} • Conexões: ${info.activeConnections}/${info.maxConnections}"
            _uiState.update { it.copy(accountSummary = summary, stageMessage = "Sincronizando catálogo…", progressPercent = 12) }

            runInitialSync(info.providerId, onFinished)
        }
    }

    fun connectM3u(
        profileName: String,
        m3uUrl: String,
        epgUrl: String,
        onFinished: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState(isBusy = true, stageMessage = "Salvando lista M3U…", progressPercent = 8)
            val result = providerRepository.addM3uProvider(profileName, m3uUrl, epgUrl)
            result.onFailure {
                _uiState.value = OnboardingUiState(errorMessage = "Não foi possível salvar a lista. Confira as URLs da lista e do guia.")
                return@launch
            }
            runInitialSync(result.getOrThrow(), onFinished)
        }
    }

    private suspend fun runInitialSync(providerId: Long, onFinished: () -> Unit) {
        val syncRes = syncRepository.syncProvider(providerId, includeEpg = true) { progress ->
            _uiState.update { it.copy(stageMessage = progress.stage, progressPercent = progress.percent) }
        }
        val settings = preferences.settings.first()
        syncScheduler.schedulePeriodic(settings.syncIntervalHours, settings.syncWifiOnly)

        syncRes.onSuccess {
            _uiState.update { it.copy(isBusy = false, completed = true) }
            onFinished()
        }.onFailure {
            _uiState.update { it.copy(isBusy = false, errorMessage = "Provedor salvo, mas a sincronização falhou. Verifique o acesso e tente novamente nas configurações.") }
        }
    }
}

@Composable
fun OnboardingScreen(
    canCancel: Boolean,
    onCompleted: () -> Unit,
    onCancel: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    var profileName by rememberSaveable { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    var m3uName by rememberSaveable { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
            .padding(20.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SintoniaColors.Surface,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sintonia", style = MaterialTheme.typography.headlineMedium, color = SintoniaColors.Secondary)
                        Text(
                            "Adicione seu provedor Xtream Codes ou lista M3U.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary
                        )
                    }
                    if (canCancel && !state.isBusy) {
                        TextButton(onClick = onCancel) { Text("Cancelar") }
                    }
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = SintoniaColors.SurfaceElevated,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                ) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Xtream Codes") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Lista M3U") })
                }

                if (selectedTab == 0) {
                    SintoniaTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Nome do perfil (opcional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SintoniaTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("URL do servidor (ex: http://servidor:8080)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SintoniaTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Usuário") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SintoniaTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Senha") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    SintoniaTextField(
                        value = m3uName,
                        onValueChange = { m3uName = it },
                        label = { Text("Nome do perfil") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SintoniaTextField(
                        value = m3uUrl,
                        onValueChange = { m3uUrl = it },
                        label = { Text("URL da lista M3U") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SintoniaTextField(
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = { Text("URL do EPG XMLTV (opcional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                state.accountSummary?.let {
                    Surface(shape = RoundedCornerShape(12.dp), color = SintoniaColors.PrimarySoft) {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (state.isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(state.stageMessage, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Secondary)
                        LinearProgressIndicator(
                            progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = SintoniaColors.Primary,
                            trackColor = SintoniaColors.SurfaceHighlight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }

                state.errorMessage?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.LiveRed)
                }

                TvPrimaryButton(
                    label = "Conectar e sincronizar",
                    enabled = !state.isBusy,
                    onClick = {
                        if (selectedTab == 0) {
                            viewModel.connectXtream(profileName, serverUrl, username, password, onCompleted)
                        } else {
                            viewModel.connectM3u(m3uName, m3uUrl, epgUrl, onCompleted)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "O Sintonia é apenas um reprodutor e não fornece listas nem conteúdo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SintoniaColors.TextMuted
                )
            }
        }
    }
}
