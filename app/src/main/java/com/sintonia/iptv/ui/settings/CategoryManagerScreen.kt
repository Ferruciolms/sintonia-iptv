package com.sintonia.iptv.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CuratedCategory
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.theme.SintoniaColors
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

data class CategoryManagerUiState(
    val selectedType: String = ContentType.LIVE,
    val categories: List<CuratedCategory> = emptyList(),
    val statusMessage: String? = null,
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CategoryManagerViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val curationRepository: CurationRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    private val selectedType = MutableStateFlow(ContentType.LIVE)
    private val statusMsg = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CategoryManagerUiState> = combine(
        preferences.settings,
        selectedType,
        statusMsg
    ) { settings, type, msg -> Triple(settings, type, msg) }
        .flatMapLatest { (settings, type, msg) ->
            val provider = providerRepository.getActiveProvider()
            if (provider == null) {
                flowOf(CategoryManagerUiState(selectedType = type, isLoading = false))
            } else {
                curationRepository.observeCuratedCategories(
                    providerId = provider.id,
                    profileId = settings.activeProfileId,
                    contentType = type,
                    includeHidden = true
                ).combine(flowOf(msg)) { list, m ->
                    CategoryManagerUiState(
                        selectedType = type,
                        categories = list,
                        statusMessage = m,
                        isLoading = false
                    )
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoryManagerUiState())

    fun selectType(type: String) {
        selectedType.value = type
        statusMsg.value = null
    }

    fun toggleHidden(item: CuratedCategory) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            curationRepository.updateCategoryPreference(
                providerId = provider.id,
                profileId = profileId,
                contentType = item.category.contentType,
                categoryId = item.category.categoryId
            ) { it.copy(isHidden = !item.isHidden) }
        }
    }

    fun togglePinned(item: CuratedCategory) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            curationRepository.updateCategoryPreference(
                providerId = provider.id,
                profileId = profileId,
                contentType = item.category.contentType,
                categoryId = item.category.categoryId
            ) { it.copy(isPinned = !item.isPinned) }
        }
    }

    fun toggleLocked(item: CuratedCategory) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            curationRepository.updateCategoryPreference(
                providerId = provider.id,
                profileId = profileId,
                contentType = item.category.contentType,
                categoryId = item.category.categoryId
            ) { it.copy(isLocked = !item.isLocked) }
        }
    }

    fun move(index: Int, delta: Int) {
        val current = uiState.value.categories
        val target = index + delta
        if (target !in current.indices) return
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            curationRepository.swapCategoryOrder(
                providerId = provider.id,
                profileId = profileId,
                contentType = selectedType.value,
                orderedCategories = current,
                indexA = index,
                indexB = target
            )
        }
    }

    fun autoLockAdult() {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val count = curationRepository.autoLockAdultCategories(provider.id, profileId)
            statusMsg.value = if (count > 0) "$count categoria(s) +18 bloqueada(s) com PIN."
            else "Nenhuma categoria +18 detectada automaticamente."
        }
    }
}

@Composable
fun CategoryManagerScreen(
    onBack: () -> Unit,
    viewModel: CategoryManagerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Text("Gerenciar categorias", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            }
            OutlinedButton(
                onClick = viewModel::autoLockAdult,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, SintoniaColors.Border)
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = SintoniaColors.Warning)
                Spacer(Modifier.width(6.dp))
                Text("Bloquear +18", color = Color.White)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp)
        ) {
            CategoryPill("Ao vivo", state.selectedType == ContentType.LIVE, onClick = { viewModel.selectType(ContentType.LIVE) })
            CategoryPill("Filmes", state.selectedType == ContentType.MOVIE, onClick = { viewModel.selectType(ContentType.MOVIE) })
            CategoryPill("Séries", state.selectedType == ContentType.SERIES, onClick = { viewModel.selectType(ContentType.SERIES) })
        }

        state.statusMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodyMedium,
                color = SintoniaColors.Success,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        } else if (state.categories.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhuma categoria sincronizada.", color = SintoniaColors.TextSecondary)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(state.categories, key = { _, item -> item.category.categoryId }) { idx, item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (item.isHidden) SintoniaColors.Surface else SintoniaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, SintoniaColors.Border)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.category.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (item.isHidden) SintoniaColors.TextMuted else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val badges = buildList {
                                    if (item.isPinned) add("Fixada")
                                    if (item.isLocked) add("Bloqueada (PIN)")
                                    if (item.isHidden) add("Oculta")
                                }
                                if (badges.isNotEmpty()) {
                                    Text(
                                        text = badges.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SintoniaColors.Secondary
                                    )
                                }
                            }
                            IconButton(onClick = { viewModel.move(idx, -1) }, enabled = idx > 0) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir", tint = SintoniaColors.TextSecondary)
                            }
                            IconButton(onClick = { viewModel.move(idx, 1) }, enabled = idx < state.categories.lastIndex) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Descer", tint = SintoniaColors.TextSecondary)
                            }
                            IconButton(onClick = { viewModel.togglePinned(item) }) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = "Fixar",
                                    tint = if (item.isPinned) SintoniaColors.Secondary else SintoniaColors.TextMuted
                                )
                            }
                            IconButton(onClick = { viewModel.toggleLocked(item) }) {
                                Icon(
                                    imageVector = if (item.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = "Bloquear com PIN",
                                    tint = if (item.isLocked) SintoniaColors.Warning else SintoniaColors.TextMuted
                                )
                            }
                            IconButton(onClick = { viewModel.toggleHidden(item) }) {
                                Icon(
                                    imageVector = if (item.isHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Ocultar",
                                    tint = if (item.isHidden) SintoniaColors.LiveRed else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
