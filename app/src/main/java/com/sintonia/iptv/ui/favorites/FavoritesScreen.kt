package com.sintonia.iptv.ui.favorites

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.CollectionEntity
import com.sintonia.iptv.data.local.CollectionItemEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import com.sintonia.iptv.data.local.WatchlistEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.LibraryRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.displayTitle
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.HistoryItemOptionsDialog
import com.sintonia.iptv.ui.components.LandscapeMediaCard
import com.sintonia.iptv.ui.components.PosterCard
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.theme.SintoniaColors
import com.sintonia.iptv.player.ZapPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavoriteDisplayItem(
    val contentType: String,
    val contentId: Long,
    val title: String,
    val imageUrl: String,
    val rating: Double = 0.0
)

data class LibraryUiState(
    val favorites: List<FavoriteDisplayItem> = emptyList(),
    val watchlist: List<FavoriteDisplayItem> = emptyList(),
    val history: List<FavoriteDisplayItem> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val selectedCollectionUuid: String? = null,
    val collectionItems: List<FavoriteDisplayItem> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val userStateRepository: UserStateRepository,
    private val libraryRepository: LibraryRepository,
    private val preferences: AppPreferences,
    private val zapPlaylist: ZapPlaylist
) : ViewModel() {

    /** Call right before opening a channel, so zapping stays in the tab on screen. */
    fun prepareZapList(items: List<FavoriteDisplayItem>) {
        zapPlaylist.set(items.filter { it.contentType == ContentType.LIVE }.map { it.contentId })
    }

    private val selectedCollection = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> = preferences.settings.flatMapLatest { settings ->
        val provider = providerRepository.getActiveProvider()
        val profileId = settings.activeProfileId
        if (provider == null) {
            flowOf(LibraryUiState())
        } else {
            val collectionsFlow = libraryRepository.observeCollections(profileId)
            val activeCollectionItemsFlow = combine(collectionsFlow, selectedCollection) { cols, sel ->
                sel?.takeIf { uuid -> cols.any { it.uuid == uuid } } ?: cols.firstOrNull()?.uuid
            }.flatMapLatest { uuid ->
                if (uuid == null) flowOf(null to emptyList())
                else libraryRepository.observeCollectionItems(uuid).combine(flowOf(uuid)) { list, u -> u to list }
            }

            // Fire Stick safe: fetch ONLY the exact referenced IDs instead of loading 30k+ catalog rows!
            combine(
                userStateRepository.observeFavorites(provider.id, profileId),
                libraryRepository.observeWatchlist(provider.id, profileId),
                userStateRepository.observeHistory(provider.id, profileId),
                collectionsFlow,
                activeCollectionItemsFlow
            ) { favs, watch, hist, cols, (selUuid, colItems) ->
                UserLists(provider.id, favs, watch, hist, cols, selUuid, colItems)
            }.mapLatest { lists ->
                val chIds = buildList {
                    lists.favorites.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                    lists.watchlist.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                    lists.history.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                    lists.collectionItems.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                }
                val movIds = buildList {
                    lists.favorites.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                    lists.watchlist.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                    lists.history.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                    lists.collectionItems.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                }
                val serIds = buildList {
                    lists.favorites.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                    lists.watchlist.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                    lists.history.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                    lists.history.filter { it.contentType == ContentType.EPISODE && it.parentSeriesId != 0L }
                        .forEach { add(it.parentSeriesId) }
                    lists.collectionItems.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                }

                val chMap = catalogRepository.getChannelsByIds(lists.providerId, chIds).associateBy { it.streamId }
                val movMap = catalogRepository.getMoviesByIds(lists.providerId, movIds).associateBy { it.streamId }
                val serMap = catalogRepository.getSeriesByIds(lists.providerId, serIds).associateBy { it.seriesId }

                fun resolve(type: String, id: Long): FavoriteDisplayItem? = when (type) {
                    ContentType.LIVE -> chMap[id]?.let { FavoriteDisplayItem(ContentType.LIVE, it.streamId, it.name, it.logoUrl) }
                    ContentType.MOVIE -> movMap[id]?.let { FavoriteDisplayItem(ContentType.MOVIE, it.streamId, it.displayTitle(), it.posterUrl, it.rating) }
                    ContentType.SERIES -> serMap[id]?.let { FavoriteDisplayItem(ContentType.SERIES, it.seriesId, it.displayTitle(), it.posterUrl, it.rating) }
                    else -> null
                }

                val historyItems = lists.history.mapNotNull { h ->
                    when (h.contentType) {
                        ContentType.LIVE -> resolve(ContentType.LIVE, h.contentId)
                        ContentType.MOVIE -> resolve(ContentType.MOVIE, h.contentId)
                        ContentType.SERIES -> resolve(ContentType.SERIES, h.contentId)
                        ContentType.EPISODE -> if (h.parentSeriesId != 0L) resolve(ContentType.SERIES, h.parentSeriesId) else null
                        else -> null
                    }
                }.distinctBy { "${it.contentType}_${it.contentId}" }

                LibraryUiState(
                    favorites = lists.favorites.mapNotNull { resolve(it.contentType, it.contentId) },
                    watchlist = lists.watchlist.mapNotNull { resolve(it.contentType, it.contentId) },
                    history = historyItems,
                    collections = lists.collections,
                    selectedCollectionUuid = lists.selectedCollectionUuid,
                    collectionItems = lists.collectionItems.mapNotNull { resolve(it.contentType, it.contentId) }
                )
            }.flowOn(Dispatchers.IO)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun selectCollection(uuid: String) {
        selectedCollection.value = uuid
    }

    fun createCollection(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val profileId = preferences.settings.first().activeProfileId
            val uuid = libraryRepository.createCollection(profileId, name)
            selectedCollection.value = uuid
        }
    }

    fun deleteCollection(uuid: String) {
        viewModelScope.launch {
            libraryRepository.deleteCollection(uuid)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.clearHistory(provider.id, profileId)
        }
    }

    fun removeHistoryItem(item: FavoriteDisplayItem) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            if (item.contentType == ContentType.SERIES) {
                userStateRepository.removeSeriesFromHistory(provider.id, item.contentId, profileId)
            } else {
                userStateRepository.removeHistoryItem(provider.id, item.contentType, item.contentId, profileId)
            }
        }
    }

    private data class UserLists(
        val providerId: Long,
        val favorites: List<FavoriteEntity>,
        val watchlist: List<WatchlistEntity>,
        val history: List<WatchHistoryEntity>,
        val collections: List<CollectionEntity>,
        val selectedCollectionUuid: String?,
        val collectionItems: List<CollectionItemEntity>
    )
}

@Composable
fun FavoritesScreen(
    onPlayLive: (Long) -> Unit,
    onOpenMovie: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = com.sintonia.iptv.ui.theme.LocalIsTv.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var typeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var newCollectionName by remember { mutableStateOf("") }
    var historyOptionsItem by remember { mutableStateOf<FavoriteDisplayItem?>(null) }

    // TV: first Back returns the cursor to the selected tab, the next one opens the sidebar
    val selectedTabFocus = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }
    BackHandler(enabled = isTv && contentHasFocus) {
        runCatching { selectedTabFocus.requestFocus() }
    }
    fun tabModifier(tab: Int): Modifier =
        if (selectedTab == tab) Modifier.focusRequester(selectedTabFocus) else Modifier

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
    ) {
        Text(
            text = "Minha Biblioteca",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { CategoryPill("Favoritos (${state.favorites.size})", selectedTab == 0, onClick = { selectedTab = 0 }, modifier = tabModifier(0)) }
            item { CategoryPill("Minha Lista (${state.watchlist.size})", selectedTab == 1, onClick = { selectedTab = 1 }, modifier = tabModifier(1)) }
            item { CategoryPill("Histórico (${state.history.size})", selectedTab == 3, onClick = { selectedTab = 3 }, modifier = tabModifier(3)) }
            item { CategoryPill("Coleções (${state.collections.size})", selectedTab == 2, onClick = { selectedTab = 2 }, modifier = tabModifier(2)) }
        }
        Spacer(Modifier.height(10.dp))

        if (selectedTab == 2) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                SintoniaTextField(
                    value = newCollectionName,
                    onValueChange = { newCollectionName = it },
                    placeholder = { Text("Criar nova coleção…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                TvPrimaryButton(
                    label = "Criar",
                    icon = Icons.Rounded.Add,
                    enabled = newCollectionName.isNotBlank(),
                    onClick = {
                        if (newCollectionName.isNotBlank()) {
                            viewModel.createCollection(newCollectionName)
                            newCollectionName = ""
                        }
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            if (state.collections.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(state.collections, key = { it.uuid }) { col ->
                            CategoryPill(
                                label = col.name,
                                selected = col.uuid == state.selectedCollectionUuid,
                                onClick = { viewModel.selectCollection(col.uuid) }
                            )
                        }
                    }
                    state.selectedCollectionUuid?.let { activeUuid ->
                        TvSecondaryButton(
                            label = "Excluir",
                            icon = Icons.Rounded.Delete,
                            iconTint = SintoniaColors.LiveRed,
                            onClick = { viewModel.deleteCollection(activeUuid) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item { CategoryPill("Todos", typeFilter == null, onClick = { typeFilter = null }) }
                    item { CategoryPill("Canais", typeFilter == ContentType.LIVE, onClick = { typeFilter = ContentType.LIVE }) }
                    item { CategoryPill("Filmes", typeFilter == ContentType.MOVIE, onClick = { typeFilter = ContentType.MOVIE }) }
                    item { CategoryPill("Séries", typeFilter == ContentType.SERIES, onClick = { typeFilter = ContentType.SERIES }) }
                }
                if (selectedTab == 3 && state.history.isNotEmpty()) {
                    TvSecondaryButton(
                        label = "Limpar",
                        icon = Icons.Rounded.Delete,
                        iconTint = SintoniaColors.LiveRed,
                        onClick = viewModel::clearHistory
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        val itemsToDisplay = when (selectedTab) {
            0 -> if (typeFilter == null) state.favorites else state.favorites.filter { it.contentType == typeFilter }
            1 -> if (typeFilter == null) state.watchlist else state.watchlist.filter { it.contentType == typeFilter }
            3 -> if (typeFilter == null) state.history else state.history.filter { it.contentType == typeFilter }
            else -> state.collectionItems
        }

        if (itemsToDisplay.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val emptyText = when (selectedTab) {
                    0 -> "Nenhum favorito adicionado neste perfil."
                    1 -> "Sua Lista está vazia. Adicione filmes ou séries para assistir depois."
                    3 -> "Nenhum canal, filme ou série no histórico deste perfil ainda."
                    else -> if (state.collections.isEmpty()) "Crie sua primeira coleção personalizada acima."
                    else "Esta coleção ainda não tem títulos. Adicione a partir da tela de um filme ou série."
                }
                Text(emptyText, color = SintoniaColors.TextSecondary, modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyVerticalGrid(
                modifier = Modifier
                    .onFocusChanged { contentHasFocus = it.hasFocus }
                    .focusGroup(),
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(itemsToDisplay, key = { "${selectedTab}_${it.contentType}_${it.contentId}" }) { item ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (item.contentType == ContentType.LIVE) {
                            LandscapeMediaCard(
                                title = item.title,
                                subtitle = "Ao vivo",
                                imageUrl = item.imageUrl,
                                isLive = true,
                                onClick = {
                                    viewModel.prepareZapList(itemsToDisplay)
                                    onPlayLive(item.contentId)
                                },
                                onLongClick = if (selectedTab == 3) { { historyOptionsItem = item } } else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            PosterCard(
                                title = item.title,
                                posterUrl = item.imageUrl,
                                rating = item.rating,
                                onClick = {
                                    if (item.contentType == ContentType.MOVIE) onOpenMovie(item.contentId)
                                    else onOpenSeries(item.contentId)
                                },
                                onLongClick = if (selectedTab == 3) { { historyOptionsItem = item } } else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (selectedTab == 3 && !isTv) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xCC0E1118),
                                border = BorderStroke(1.dp, SintoniaColors.Border),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(30.dp)
                                    .clickable { viewModel.removeHistoryItem(item) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remover do histórico",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    historyOptionsItem?.let { item ->
        HistoryItemOptionsDialog(
            title = item.title,
            onOpen = {
                when (item.contentType) {
                    ContentType.LIVE -> {
                        viewModel.prepareZapList(state.history)
                        onPlayLive(item.contentId)
                    }
                    ContentType.MOVIE -> onOpenMovie(item.contentId)
                    else -> onOpenSeries(item.contentId)
                }
            },
            onRemove = { viewModel.removeHistoryItem(item) },
            onDismiss = { historyOptionsItem = null }
        )
    }
}
