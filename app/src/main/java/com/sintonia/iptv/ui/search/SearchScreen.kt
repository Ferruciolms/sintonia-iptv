package com.sintonia.iptv.ui.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.SearchHistoryEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.LibraryRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SearchRepository
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.FocusableCard
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TYPING_DEBOUNCE_MS = 200L

data class UniversalSearchHit(
    val uniqueKey: String,
    val contentType: String, // LIVE, MOVIE, SERIES, PROGRAM
    val contentId: Long,
    val title: String,
    val subtitle: String,
    val posterUrl: String,
    val badge: String
)

data class SearchUiState(
    val query: String = "",
    val selectedType: String? = null,
    val results: List<UniversalSearchHit> = emptyList(),
    val history: List<SearchHistoryEntity> = emptyList(),
    val hasSearched: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val searchRepository: SearchRepository,
    private val libraryRepository: LibraryRepository,
    private val epgDao: EpgDao,
    private val preferences: AppPreferences
) : ViewModel() {

    private val internalState = MutableStateFlow(SearchUiState())
    private var searchJob: Job? = null

    private val historyFlow = preferences.settings.flatMapLatest { settings ->
        libraryRepository.observeSearchHistory(settings.activeProfileId)
    }

    val uiState: StateFlow<SearchUiState> = combine(internalState, historyFlow) { st, hist ->
        st.copy(history = hist)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun selectTypeFilter(type: String?) {
        internalState.update { it.copy(selectedType = type) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            val profileId = preferences.settings.first().activeProfileId
            libraryRepository.clearSearchHistory(profileId)
        }
    }

    /** Only a search that led somewhere enters the history; half-typed words stay out. */
    fun onResultOpened() {
        val query = internalState.value.query
        viewModelScope.launch {
            val profileId = preferences.settings.first().activeProfileId
            libraryRepository.recordSearch(profileId, query)
        }
    }

    fun onQueryChange(newQuery: String, immediate: Boolean = false) {
        internalState.update { it.copy(query = newQuery) }
        searchJob?.cancel()
        if (newQuery.isBlank()) {
            internalState.update { it.copy(results = emptyList(), hasSearched = false) }
            return
        }
        searchJob = viewModelScope.launch {
            if (!immediate) delay(TYPING_DEBOUNCE_MS)
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val settings = preferences.settings.first()
            val catalogHits = searchRepository.search(provider.id, newQuery, limit = 80)
                .distinctBy { "${it.contentType}_${it.contentId}" }
                .map { hit ->
                    val badge = when (hit.contentType) {
                        ContentType.LIVE -> "Canal"
                        ContentType.MOVIE -> "Filme"
                        else -> "Série"
                    }
                    val sub = listOf(hit.categoryName, hit.genre).filter { it.isNotBlank() }.joinToString(" • ")
                    UniversalSearchHit(
                        uniqueKey = "cat_${hit.contentType}_${hit.contentId}",
                        contentType = hit.contentType,
                        contentId = hit.contentId,
                        title = hit.title,
                        subtitle = sub,
                        posterUrl = hit.posterUrl,
                        badge = badge
                    )
                }

            // Search EPG programs (current + upcoming)
            val nowMs = System.currentTimeMillis()
            val shiftMs = settings.epgOffsetHours * 3_600_000L
            val programs = runCatching {
                epgDao.searchPrograms(provider.id, newQuery.trim(), nowMs - shiftMs, limit = 30)
            }.getOrDefault(emptyList())
            // Load only the channels of the matched programmes, not the whole lineup on every keystroke
            val channelsByEpg = catalogRepository
                .getChannelsByEpgIds(provider.id, programs.map { it.channelEpgId })
                .associateBy { it.epgChannelId }
            val programHits = programs.mapNotNull { prog ->
                val ch = channelsByEpg[prog.channelEpgId] ?: return@mapNotNull null
                val start = prog.startEpochMs + shiftMs
                val end = prog.endEpochMs + shiftMs
                UniversalSearchHit(
                    uniqueKey = "epg_${ch.streamId}_${prog.startEpochMs}",
                    contentType = ContentType.PROGRAM,
                    contentId = ch.streamId,
                    title = prog.title,
                    subtitle = "${ch.name} • ${Formatters.formatTime(start)}–${Formatters.formatTime(end)}",
                    posterUrl = ch.logoUrl,
                    badge = "Guia EPG"
                )
            }.distinctBy { it.uniqueKey }

            internalState.update {
                it.copy(
                    results = catalogHits + programHits,
                    hasSearched = true
                )
            }
        }
    }
}

@Composable
fun SearchScreen(
    onPlayLive: (Long) -> Unit,
    onOpenMovie: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale o canal, filme, série, programa ou ator")
        }
    }
    val voiceAvailable = remember(context) {
        voiceIntent.resolveActivity(context.packageManager) != null
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spoken.isNotBlank()) {
                viewModel.onQueryChange(spoken, immediate = true)
            }
        }
    }

    fun startVoiceSearch() {
        if (voiceAvailable) runCatching { voiceLauncher.launch(voiceIntent) }
    }

    val filtered = if (state.selectedType == null) state.results
    else state.results.filter { it.contentType == state.selectedType }

    // TV: first Back returns the cursor to the search field, the next one opens the sidebar
    val isTv = LocalIsTv.current
    val searchFieldFocus = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }
    BackHandler(enabled = isTv && contentHasFocus) {
        runCatching { searchFieldFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
            .padding(20.dp)
    ) {
        Text("Busca universal", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Spacer(Modifier.height(12.dp))
        SintoniaTextField(
            value = state.query,
            onValueChange = { viewModel.onQueryChange(it) },
            placeholder = { Text("Canais, filmes, séries, programação EPG, elenco…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpar")
                        }
                    }
                    if (voiceAvailable) {
                        IconButton(onClick = ::startVoiceSearch) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Busca por voz", tint = Color.White)
                        }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(searchFieldFocus)
        )
        Spacer(Modifier.height(12.dp))

        // Type Filter Row
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { CategoryPill("Todos", state.selectedType == null, onClick = { viewModel.selectTypeFilter(null) }) }
            item { CategoryPill("Canais", state.selectedType == ContentType.LIVE, onClick = { viewModel.selectTypeFilter(ContentType.LIVE) }) }
            item { CategoryPill("Programação", state.selectedType == ContentType.PROGRAM, onClick = { viewModel.selectTypeFilter(ContentType.PROGRAM) }) }
            item { CategoryPill("Filmes", state.selectedType == ContentType.MOVIE, onClick = { viewModel.selectTypeFilter(ContentType.MOVIE) }) }
            item { CategoryPill("Séries", state.selectedType == ContentType.SERIES, onClick = { viewModel.selectTypeFilter(ContentType.SERIES) }) }
        }
        Spacer(Modifier.height(14.dp))

        if (!state.hasSearched && state.query.isBlank() && state.history.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = SintoniaColors.TextSecondary, modifier = Modifier.size(18.dp))
                    Text("Buscas recentes", style = MaterialTheme.typography.titleMedium, color = SintoniaColors.TextSecondary)
                }
                TextButton(onClick = viewModel::clearHistory) {
                    Text("Limpar", color = SintoniaColors.TextMuted)
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.history, key = { it.query }) { item ->
                    CategoryPill(
                        label = item.query,
                        selected = false,
                        onClick = { viewModel.onQueryChange(item.query, immediate = true) }
                    )
                }
            }
        } else if (state.hasSearched && filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhum resultado encontrado.", color = SintoniaColors.TextSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .onFocusChanged { contentHasFocus = it.hasFocus }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.uniqueKey }) { hit ->
                    FocusableCard(
                        onClick = {
                            viewModel.onResultOpened()
                            when (hit.contentType) {
                                ContentType.LIVE, ContentType.PROGRAM -> onPlayLive(hit.contentId)
                                ContentType.MOVIE -> onOpenMovie(hit.contentId)
                                ContentType.SERIES -> onOpenSeries(hit.contentId)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SintoniaColors.SurfaceHighlight)
                            ) {
                                if (hit.posterUrl.isNotBlank()) {
                                    val req = remember(hit.posterUrl) { SintoniaImages.logo(context, hit.posterUrl) }
                                    AsyncImage(
                                        model = req,
                                        contentDescription = hit.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    val icon = when (hit.contentType) {
                                        ContentType.LIVE -> Icons.Rounded.LiveTv
                                        ContentType.PROGRAM -> Icons.Rounded.CalendarMonth
                                        ContentType.MOVIE -> Icons.Rounded.Movie
                                        else -> Icons.Rounded.Tv
                                    }
                                    Icon(icon, contentDescription = null, tint = SintoniaColors.TextMuted)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = hit.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (hit.subtitle.isNotBlank()) {
                                    Text(
                                        text = hit.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SintoniaColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = hit.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SintoniaColors.Secondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
