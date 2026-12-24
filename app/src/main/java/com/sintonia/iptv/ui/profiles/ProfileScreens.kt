package com.sintonia.iptv.ui.profiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.ProfileEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.ProfileRepository
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfilesUiState(
    val profiles: List<ProfileEntity> = emptyList(),
    val activeProfileId: Long = DefaultIds.DEFAULT_PROFILE_ID,
    val showOnLaunch: Boolean = true
)

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    init {
        viewModelScope.launch { profileRepository.ensureDefaultProfile() }
    }

    val uiState: StateFlow<ProfilesUiState> = combine(
        profileRepository.observeProfiles(),
        preferences.settings
    ) { profiles, settings ->
        ProfilesUiState(
            profiles = profiles,
            activeProfileId = settings.activeProfileId,
            showOnLaunch = settings.showProfilePickerOnLaunch
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun selectProfile(id: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            profileRepository.selectProfile(id)
            onDone()
        }
    }

    fun createProfile(name: String, avatarKey: String, isKids: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            profileRepository.createProfile(name, avatarKey, isKids)
        }
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch {
            profileRepository.deleteProfile(id)
        }
    }

    fun setShowOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setShowProfilePickerOnLaunch(enabled)
        }
    }
}

private val AVATAR_PALETTE = mapOf(
    "default" to Color(0xFF0A84FF),
    "emerald" to Color(0xFF30D158),
    "amber" to Color(0xFFFF9F0A),
    "coral" to Color(0xFFFF453A),
    "violet" to Color(0xFFBF5AF2),
    "kids" to Color(0xFF64D2FF)
)

@Composable
fun ProfilePickerScreen(
    onProfileSelected: () -> Unit,
    onManageProfiles: () -> Unit,
    viewModel: ProfilesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
            .padding(32.dp)
    ) {
        Text(
            text = "Quem está assistindo?",
            style = MaterialTheme.typography.displaySmall,
            color = Color.White
        )
        Spacer(Modifier.height(36.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(horizontal = 24.dp)
        ) {
            items(state.profiles, key = { it.id }) { profile ->
                ProfileAvatarTile(
                    profile = profile,
                    isActive = profile.id == state.activeProfileId,
                    onClick = { viewModel.selectProfile(profile.id, onProfileSelected) }
                )
            }
        }

        Spacer(Modifier.height(40.dp))
        OutlinedButton(
            onClick = onManageProfiles,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Text("Gerenciar perfis", color = SintoniaColors.TextSecondary)
        }
    }
}

@Composable
private fun ProfileAvatarTile(
    profile: ProfileEntity,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val accent = AVATAR_PALETTE[profile.avatarKey] ?: Color(0xFF0A84FF)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .focusable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (focused) 1f else 0.78f))
                .then(
                    if (focused) Modifier.border(3.dp, Color.White, CircleShape)
                    else if (isActive) Modifier.border(2.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                    else Modifier
                )
        ) {
            if (profile.isKids) {
                Icon(Icons.Rounded.ChildCare, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
            } else {
                Text(
                    text = profile.name.take(1).uppercase(),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium,
            color = if (focused) Color.White else SintoniaColors.TextSecondary
        )
        if (profile.isKids) {
            Text("Infantil", style = MaterialTheme.typography.labelSmall, color = SintoniaColors.Secondary)
        }
    }
}

@Composable
fun ProfileManagerScreen(
    onBack: () -> Unit,
    viewModel: ProfilesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf("emerald") }
    var isKids by remember { mutableStateOf(false) }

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
            Text("Perfis de usuário", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SintoniaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, SintoniaColors.Border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Perguntar perfil ao abrir", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                "Exibe o seletor quando houver mais de 1 perfil",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SintoniaColors.TextSecondary
                            )
                        }
                        Switch(checked = state.showOnLaunch, onCheckedChange = viewModel::setShowOnLaunch)
                    }
                }
            }

            items(state.profiles, key = { it.id }) { profile ->
                val isActive = profile.id == state.activeProfileId
                val accent = AVATAR_PALETTE[profile.avatarKey] ?: Color(0xFF0A84FF)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SintoniaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (isActive) Color.White.copy(alpha = 0.45f) else SintoniaColors.Border)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(accent)
                        ) {
                            Icon(
                                imageVector = if (profile.isKids) Icons.Rounded.ChildCare else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = Color.White
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                text = buildString {
                                    if (isActive) append("Ativo") else append("Inativo")
                                    if (profile.isKids) append(" • Infantil")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = SintoniaColors.TextSecondary
                            )
                        }
                        if (!isActive) {
                            OutlinedButton(onClick = { viewModel.selectProfile(profile.id) }) {
                                Text("Usar", color = Color.White)
                            }
                        }
                        if (profile.id != DefaultIds.DEFAULT_PROFILE_ID) {
                            IconButton(onClick = { viewModel.deleteProfile(profile.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Excluir", tint = SintoniaColors.LiveRed)
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SintoniaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, SintoniaColors.Border)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Text("Novo perfil", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        SintoniaTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("Nome do perfil") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AVATAR_PALETTE.forEach { (key, color) ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .then(
                                            if (selectedColor == key) Modifier.border(2.5.dp, Color.White, CircleShape)
                                            else Modifier
                                        )
                                        .clickable { selectedColor = key }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Perfil infantil (oculta conteúdo bloqueado)", color = SintoniaColors.TextPrimary)
                            Switch(checked = isKids, onCheckedChange = { isKids = it })
                        }
                        Button(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    viewModel.createProfile(newName, if (isKids) "kids" else selectedColor, isKids)
                                    newName = ""
                                    isKids = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Criar perfil")
                        }
                    }
                }
            }
        }
    }
}
