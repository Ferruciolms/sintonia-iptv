package com.sintonia.iptv.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.LanPairedPeerEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.sync.lan.DiscoveredLanPeer
import com.sintonia.iptv.sync.lan.LanSyncManager
import com.sintonia.iptv.sync.lan.LanSyncRuntimeState
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.TvToggleRow
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LanSyncUiState(
    val enabled: Boolean = false,
    val runtime: LanSyncRuntimeState = LanSyncRuntimeState(),
    val discoveredPeers: List<DiscoveredLanPeer> = emptyList(),
    val pairedPeers: List<LanPairedPeerEntity> = emptyList()
)

@HiltViewModel
class LanSyncViewModel @Inject constructor(
    private val preferences: AppPreferences,
    private val lanSyncManager: LanSyncManager
) : ViewModel() {

    val uiState: StateFlow<LanSyncUiState> = combine(
        preferences.settings,
        lanSyncManager.runtimeState,
        lanSyncManager.discoveredPeers,
        lanSyncManager.observePairedPeers()
    ) { settings, runtime, discovered, paired ->
        LanSyncUiState(
            enabled = settings.lanSyncEnabled,
            runtime = runtime,
            discoveredPeers = discovered,
            pairedPeers = paired
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LanSyncUiState())

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { lanSyncManager.setEnabled(enabled) }
    }

    fun generatePin() {
        lanSyncManager.generatePairingPin()
    }

    fun pair(peer: DiscoveredLanPeer, pin: String) {
        viewModelScope.launch { lanSyncManager.pairWithDiscoveredPeer(peer, pin) }
    }

    fun syncPeer(deviceId: String) {
        viewModelScope.launch { lanSyncManager.syncWithDeviceId(deviceId) }
    }

    fun syncAll() {
        viewModelScope.launch { lanSyncManager.syncAllPeers() }
    }

    fun unpair(deviceId: String) {
        viewModelScope.launch { lanSyncManager.unpairPeer(deviceId) }
    }
}

@Composable
fun LanSyncScreen(
    onBack: () -> Unit,
    viewModel: LanSyncViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pairingTarget by remember { mutableStateOf<DiscoveredLanPeer?>(null) }
    var pinInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Text("Sincronização LAN (Wi-Fi)", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        }

        LazyColumn(
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Enable toggle & status
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SintoniaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, SintoniaColors.Border)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        TvToggleRow(
                            title = "Sincronização P2P no Wi-Fi local",
                            subtitle = "Sincroniza perfis, Continuar Assistindo, favoritos, Minha Lista, coleções e categorias entre TV e celular sem nuvem.",
                            checked = state.enabled,
                            onCheckedChange = viewModel::setEnabled
                        )

                        state.runtime.statusMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Secondary)
                        }

                        if (state.enabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                TvPrimaryButton(
                                    label = "Gerar PIN de pareamento",
                                    icon = Icons.Rounded.Key,
                                    onClick = viewModel::generatePin,
                                    modifier = Modifier.weight(1f)
                                )
                                if (state.pairedPeers.isNotEmpty()) {
                                    TvSecondaryButton(
                                        label = "Sincronizar todos",
                                        icon = Icons.Rounded.Sync,
                                        enabled = !state.runtime.isSyncing,
                                        onClick = viewModel::syncAll
                                    )
                                }
                            }
                        }

                        state.runtime.activePairingPin?.let { pin ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    Text("Código de pareamento (digite no outro aparelho)", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                                    Text(
                                        text = "${pin.take(3)} ${pin.drop(3)}",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Discovered nearby devices on LAN
            if (state.enabled) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = SintoniaColors.Secondary)
                        Text("Encontrados no Wi-Fi (${state.discoveredPeers.size})", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                }
                if (state.discoveredPeers.isEmpty()) {
                    item {
                        Text(
                            "Abra o Sintonia na TV ou no celular conectado ao mesmo Wi-Fi com a sincronização ativada.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextMuted
                        )
                    }
                } else {
                    val pairedIds = state.pairedPeers.map { it.deviceId }.toSet()
                    items(state.discoveredPeers, key = { "disc_${it.deviceId}" }) { peer ->
                        val alreadyPaired = peer.deviceId in pairedIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SintoniaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, SintoniaColors.Border)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Icon(Icons.Rounded.Devices, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.deviceName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text("${peer.host}:${peer.port}", style = MaterialTheme.typography.labelSmall, color = SintoniaColors.TextSecondary)
                                }
                                if (alreadyPaired) {
                                    TvSecondaryButton(
                                        label = "Sincronizar",
                                        enabled = !state.runtime.isSyncing,
                                        onClick = { viewModel.syncPeer(peer.deviceId) }
                                    )
                                } else {
                                    TvPrimaryButton(
                                        label = "Parear",
                                        icon = Icons.Rounded.Link,
                                        onClick = {
                                            pinInput = ""
                                            pairingTarget = peer
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Paired devices
            item {
                Text("Dispositivos pareados (${state.pairedPeers.size})", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            if (state.pairedPeers.isEmpty()) {
                item {
                    Text("Nenhum dispositivo pareado ainda.", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextMuted)
                }
            } else {
                items(state.pairedPeers, key = { "paired_${it.deviceId}" }) { peer ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SintoniaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, SintoniaColors.Border)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(peer.deviceName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(
                                    text = "Última sincronização: ${Formatters.formatRelativeTime(peer.lastSyncedMs)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SintoniaColors.TextSecondary
                                )
                            }
                            TvSecondaryButton(
                                label = "Sincronizar",
                                enabled = !state.runtime.isSyncing,
                                onClick = { viewModel.syncPeer(peer.deviceId) }
                            )
                            TvSecondaryButton(
                                label = "Remover",
                                icon = Icons.Rounded.Delete,
                                iconTint = SintoniaColors.LiveRed,
                                onClick = { viewModel.unpair(peer.deviceId) }
                            )
                        }
                    }
                }
            }
        }
    }

    pairingTarget?.let { target ->
        Dialog(onDismissRequest = { pairingTarget = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, SintoniaColors.Border)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(22.dp)
                ) {
                    Text("Parear com ${target.deviceName}", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "Digite o código de 6 dígitos exibido no outro dispositivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary
                    )
                    SintoniaTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("Código de 6 dígitos") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { pairingTarget = null }) { Text("Cancelar", color = SintoniaColors.TextSecondary) }
                        Button(
                            onClick = {
                                viewModel.pair(target, pinInput)
                                pairingTarget = null
                            },
                            enabled = pinInput.length == 6,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                        ) {
                            Text("Conectar")
                        }
                    }
                }
            }
        }
    }
}
