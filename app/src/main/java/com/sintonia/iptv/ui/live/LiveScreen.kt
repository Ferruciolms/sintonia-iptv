package com.sintonia.iptv.ui.live

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.repository.PlayableStream
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.player.PlayerFactory
import com.sintonia.iptv.ui.components.CategorySidebar
import com.sintonia.iptv.ui.components.FocusableCard
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.MobileCategoryDropdown
import com.sintonia.iptv.ui.components.OnValueChanged
import com.sintonia.iptv.ui.components.PinDialog
import com.sintonia.iptv.ui.components.SidebarCategoryItem
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.epg.ManualEpgMapperDialog
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.LocalLowPerfDevice
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun LiveScreen(
    onPlayChannel: (Long) -> Unit,
    viewModel: LiveViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val lowPerf = LocalLowPerfDevice.current
    val isPhoneLandscape = !isTv && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Release any mini-preview player immediately on pause/stop so hardware decoder is free for PlayerScreen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.stopPreview()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPreview()
        }
    }

    OnValueChanged("${state.selectedCategoryId}") {
        listState.scrollToItem(0)
    }

    // TV: first Back returns the cursor to the categories, the next one opens the sidebar
    var contentHasFocus by remember { mutableStateOf(false) }
    var categoryFocusRequest by remember { mutableIntStateOf(0) }
    BackHandler(enabled = isTv && contentHasFocus) { categoryFocusRequest++ }

    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }

    fun requestProtected(locked: Boolean, action: () -> Unit) {
        if (!locked) {
            action()
        } else {
            pinError = null
            pendingPinAction = action
        }
    }

    val sidebarItems = remember(
        state.categories,
        state.categoryCounts,
        state.totalChannelCount,
        state.favoriteIds,
        state.historyCount,
        state.lockedCategoryIds
    ) {
        buildList {
            add(
                SidebarCategoryItem(
                    id = LiveSpecialCategory.FAVORITES,
                    label = "Favoritos",
                    count = state.favoriteIds.size,
                    icon = Icons.Rounded.Favorite
                )
            )
            add(
                SidebarCategoryItem(
                    id = LiveSpecialCategory.HISTORY,
                    label = "Histórico",
                    count = state.historyCount,
                    icon = Icons.Rounded.History
                )
            )
            add(
                SidebarCategoryItem(
                    id = null,
                    label = "Todos os canais",
                    count = state.totalChannelCount
                )
            )
            state.categories.forEach { cat ->
                add(
                    SidebarCategoryItem(
                        id = cat.categoryId,
                        label = cat.name,
                        count = state.categoryCounts[cat.categoryId],
                        isLocked = cat.categoryId in state.lockedCategoryIds
                    )
                )
            }
        }
    }

    // On low-RAM devices (Fire Stick), skip auto-playing mini video preview while scrolling to avoid MediaCodec crashes
    val allowAutoPreview = state.previewEnabled && !lowPerf

    if (isTv) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            CategorySidebar(
                title = "TV ao vivo",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = { catId ->
                    requestProtected(viewModel.isCategoryLocked(catId)) {
                        viewModel.selectCategory(catId)
                    }
                },
                focusSelectedRequest = categoryFocusRequest
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .onFocusChanged { contentHasFocus = it.hasFocus }
                    .focusGroup()
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                } else if (state.groupedChannels.isEmpty()) {
                    Text(
                        "Nenhum canal nesta categoria.",
                        color = SintoniaColors.TextSecondary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Clean single-focus-stop channel list (no nested icon buttons trapping D-pad)
                        GroupedChannelList(
                            groups = state.groupedChannels,
                            programs = state.currentPrograms,
                            favoriteIds = state.favoriteIds,
                            isLocked = viewModel::isChannelLocked,
                            showInlineActions = false,
                            listState = listState,
                            onPlayChannel = { ch ->
                                viewModel.stopPreview()
                                requestProtected(viewModel.isChannelLocked(ch)) { onPlayChannel(ch.streamId) }
                            },
                            onFocusGroup = { grp -> viewModel.onFocusChannel(grp, allowAutoPreview) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMapEpg = viewModel::openManualEpgMapper,
                            modifier = Modifier.weight(1.15f)
                        )

                        // Right Channel Info & Optional Safe Preview Pane (isolated focus observation!)
                        IsolatedTvChannelDetailPane(
                            focusedGroupFlow = viewModel.focusedGroup,
                            fallbackGroup = state.groupedChannels.firstOrNull(),
                            programs = state.currentPrograms,
                            favoriteIds = state.favoriteIds,
                            isLocked = viewModel::isChannelLocked,
                            isHistoryCategory = state.selectedCategoryId == LiveSpecialCategory.HISTORY,
                            previewStreamFlow = viewModel.previewStream,
                            allowAutoPreview = allowAutoPreview,
                            playerFactory = viewModel.playerFactory,
                            onPlay = { ch ->
                                viewModel.stopPreview()
                                requestProtected(viewModel.isChannelLocked(ch)) {
                                    onPlayChannel(ch.streamId)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMapEpg = viewModel::openManualEpgMapper,
                            onRemoveFromHistory = viewModel::removeFromHistory,
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    } else if (isPhoneLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            CategorySidebar(
                title = "TV ao vivo",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = { catId ->
                    requestProtected(viewModel.isCategoryLocked(catId)) {
                        viewModel.selectCategory(catId)
                    }
                },
                compact = true
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                } else if (state.groupedChannels.isEmpty()) {
                    Text(
                        text = if (state.selectedCategoryId == LiveSpecialCategory.HISTORY) {
                            "Nenhum canal assistido fora dos Favoritos ainda."
                        } else {
                            "Nenhum canal nesta categoria."
                        },
                        color = SintoniaColors.TextSecondary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    GroupedChannelList(
                        groups = state.groupedChannels,
                        programs = state.currentPrograms,
                        favoriteIds = state.favoriteIds,
                        isLocked = viewModel::isChannelLocked,
                        showInlineActions = true,
                        isHistoryCategory = state.selectedCategoryId == LiveSpecialCategory.HISTORY,
                        listState = listState,
                        onPlayChannel = { ch ->
                            requestProtected(viewModel.isChannelLocked(ch)) { onPlayChannel(ch.streamId) }
                        },
                        onFocusGroup = { grp -> viewModel.onFocusChannel(grp, allowAutoPreview = false) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onMapEpg = viewModel::openManualEpgMapper,
                        onRemoveFromHistory = viewModel::removeFromHistory,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            MobileCategoryDropdown(
                title = "TV ao vivo",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = { catId ->
                    requestProtected(viewModel.isCategoryLocked(catId)) {
                        viewModel.selectCategory(catId)
                    }
                }
            )
            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else if (state.groupedChannels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (state.selectedCategoryId == LiveSpecialCategory.HISTORY) {
                            "Nenhum canal assistido fora dos Favoritos ainda."
                        } else {
                            "Nenhum canal nesta categoria."
                        },
                        color = SintoniaColors.TextSecondary
                    )
                }
            } else {
                GroupedChannelList(
                    groups = state.groupedChannels,
                    programs = state.currentPrograms,
                    favoriteIds = state.favoriteIds,
                    isLocked = viewModel::isChannelLocked,
                    showInlineActions = true,
                    listState = listState,
                    onPlayChannel = { ch ->
                        requestProtected(viewModel.isChannelLocked(ch)) { onPlayChannel(ch.streamId) }
                    },
                    onFocusGroup = { grp -> viewModel.onFocusChannel(grp, allowAutoPreview = false) },
                    isHistoryCategory = state.selectedCategoryId == LiveSpecialCategory.HISTORY,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onMapEpg = viewModel::openManualEpgMapper,
                    onRemoveFromHistory = viewModel::removeFromHistory,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                )
            }
        }
    }

    pendingPinAction?.let { action ->
        PinDialog(
            title = "Conteúdo protegido",
            subtitle = "Digite o PIN parental para desbloquear",
            errorMessage = pinError,
            onPinEntered = { entered ->
                scope.launch {
                    val ok = viewModel.verifyPin(entered)
                    if (ok) {
                        pendingPinAction = null
                        pinError = null
                        action()
                    } else {
                        pinError = "PIN incorreto."
                    }
                }
            },
            onDismiss = {
                pendingPinAction = null
                pinError = null
            }
        )
    }

    state.mappingChannel?.let { target ->
        ManualEpgMapperDialog(
            channel = target,
            availableEpgIds = state.availableEpgIds,
            onSelectEpgId = { epgId -> viewModel.assignManualEpg(target, epgId) },
            onClearMapping = { viewModel.assignManualEpg(target, "") },
            onDismiss = viewModel::dismissManualEpgMapper
        )
    }
}

@Composable
private fun IsolatedTvChannelDetailPane(
    focusedGroupFlow: StateFlow<GroupedChannel?>,
    fallbackGroup: GroupedChannel?,
    programs: Map<String, ProgramEntity>,
    favoriteIds: Set<Long>,
    isLocked: (ChannelEntity) -> Boolean,
    isHistoryCategory: Boolean,
    previewStreamFlow: StateFlow<PlayableStream?>,
    allowAutoPreview: Boolean,
    playerFactory: PlayerFactory,
    onPlay: (ChannelEntity) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onMapEpg: (ChannelEntity) -> Unit,
    onRemoveFromHistory: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val focused by focusedGroupFlow.collectAsStateWithLifecycle()
    val previewStream by previewStreamFlow.collectAsStateWithLifecycle()
    val group = focused ?: fallbackGroup ?: return
    TvChannelDetailPane(
        group = group,
        program = programs[group.primary.epgChannelId],
        isFavorite = group.variants.any { it.channel.streamId in favoriteIds },
        isLocked = isLocked(group.primary),
        isHistoryCategory = isHistoryCategory,
        previewStream = previewStream?.takeIf { allowAutoPreview && it.contentId == group.primary.streamId },
        playerFactory = playerFactory,
        onPlay = { onPlay(group.primary) },
        onToggleFavorite = { onToggleFavorite(group.favoriteTarget(favoriteIds)) },
        onMapEpg = { onMapEpg(group.primary) },
        onRemoveFromHistory = { onRemoveFromHistory(group.primary.streamId) },
        modifier = modifier
    )
}

@Composable
private fun TvChannelDetailPane(
    group: GroupedChannel,
    program: ProgramEntity?,
    isFavorite: Boolean,
    isLocked: Boolean,
    isHistoryCategory: Boolean,
    previewStream: PlayableStream?,
    playerFactory: PlayerFactory,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMapEpg: () -> Unit,
    onRemoveFromHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ch = group.primary
    val nowMs = System.currentTimeMillis()
    val progress = program?.let {
        val dur = (it.endEpochMs - it.startEpochMs).coerceAtLeast(1L)
        ((nowMs - it.startEpochMs).toFloat() / dur).coerceIn(0f, 1f)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SintoniaColors.SurfaceElevated,
        border = BorderStroke(1.dp, SintoniaColors.Border),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            if (previewStream != null && !isLocked) {
                LiveMiniPreviewBox(
                    stream = previewStream,
                    playerFactory = playerFactory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                )
            } else {
                // Fast, zero-decoder-cost channel artwork header for Fire Stick
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0A0D))
                ) {
                    if (ch.logoUrl.isNotBlank()) {
                        val req = remember(ch.logoUrl) { SintoniaImages.logo(context, ch.logoUrl) }
                        AsyncImage(
                            model = req,
                            contentDescription = group.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(96.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = SintoniaColors.TextMuted, modifier = Modifier.size(48.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SintoniaColors.LiveRed,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "CH ${ch.channelNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = group.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (group.variants.size > 1) {
                Text(
                    text = "Fontes disponíveis: ${group.variants.joinToString(" • ") { it.qualityLabel }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SintoniaColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = if (isLocked) "Bloqueado por controle parental"
                else program?.let { "${it.title} (${Formatters.formatTime(it.startEpochMs)} – ${Formatters.formatTime(it.endEpochMs)})" }
                    ?: "Sem programação no guia",
                style = MaterialTheme.typography.bodyMedium,
                color = SintoniaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (progress != null && !isLocked) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = Color.White,
                    trackColor = SintoniaColors.SurfaceHighlight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }

            if (!isLocked && !program?.description.isNullOrBlank()) {
                Text(
                    text = program?.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SintoniaColors.TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.weight(1f))

            TvPrimaryButton(
                label = "Assistir em tela cheia",
                icon = Icons.Rounded.PlayArrow,
                onClick = onPlay,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TvSecondaryButton(
                    label = if (isFavorite) "Favorito" else "Favoritar",
                    icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    iconTint = if (isFavorite) SintoniaColors.LiveRed else Color.White,
                    onClick = onToggleFavorite,
                    modifier = Modifier.weight(1f)
                )
                if (isHistoryCategory) {
                    TvSecondaryButton(
                        label = "Remover",
                        icon = Icons.Rounded.DeleteOutline,
                        iconTint = SintoniaColors.LiveRed,
                        onClick = onRemoveFromHistory
                    )
                } else {
                    TvSecondaryButton(
                        label = "EPG",
                        icon = Icons.Rounded.CalendarMonth,
                        onClick = onMapEpg
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedChannelList(
    groups: List<GroupedChannel>,
    programs: Map<String, ProgramEntity>,
    favoriteIds: Set<Long>,
    isLocked: (ChannelEntity) -> Boolean,
    showInlineActions: Boolean,
    modifier: Modifier = Modifier,
    isHistoryCategory: Boolean = false,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onPlayChannel: (ChannelEntity) -> Unit,
    onFocusGroup: (GroupedChannel) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onMapEpg: (ChannelEntity) -> Unit,
    onRemoveFromHistory: ((Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val nowMs = System.currentTimeMillis()
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.canonicalKey }) { group ->
            val ch = group.primary
            val prog = programs[ch.epgChannelId]
            val isFav = group.variants.any { it.channel.streamId in favoriteIds }
            val locked = isLocked(ch)
            val progress = prog?.let {
                val dur = (it.endEpochMs - it.startEpochMs).coerceAtLeast(1L)
                ((nowMs - it.startEpochMs).toFloat() / dur).coerceIn(0f, 1f)
            }
            val logoReq = remember(ch.logoUrl) {
                if (ch.logoUrl.isNotBlank()) SintoniaImages.logo(context, ch.logoUrl) else null
            }

            FocusableCard(
                onClick = { onPlayChannel(ch) },
                onFocused = { onFocusGroup(group) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = ch.channelNumber.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = SintoniaColors.TextSecondary,
                        modifier = Modifier.width(38.dp)
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SintoniaColors.SurfaceHighlight)
                    ) {
                        if (logoReq != null) {
                            AsyncImage(
                                model = logoReq,
                                contentDescription = group.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp)
                            )
                        } else {
                            Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = SintoniaColors.TextMuted)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = group.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (group.variants.size > 1) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "${group.variants.first().qualityLabel} • ${group.variants.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SintoniaColors.Secondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (isFav && !showInlineActions) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = SintoniaColors.LiveRed,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            if (locked) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Bloqueado",
                                    tint = SintoniaColors.Warning,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = if (locked) "Bloqueado por PIN" else (prog?.title ?: "Sem programação"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (progress != null && !locked) {
                            Spacer(Modifier.height(5.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = Color.White,
                                trackColor = SintoniaColors.SurfaceHighlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                    if (showInlineActions) {
                        if (isHistoryCategory && onRemoveFromHistory != null) {
                            IconButton(onClick = { onRemoveFromHistory(ch.streamId) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remover do histórico",
                                    tint = SintoniaColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(onClick = { onMapEpg(ch) }) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = "Vincular EPG",
                                    tint = SintoniaColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(onClick = { onToggleFavorite(group.favoriteTarget(favoriteIds)) }) {
                            Icon(
                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorito",
                                tint = if (isFav) SintoniaColors.LiveRed else SintoniaColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun LiveMiniPreviewBox(
    stream: PlayableStream,
    playerFactory: PlayerFactory,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    // Reuse a single ExoPlayer instance so switching preview channels never holds 2 hardware decoders on TV sticks
    val player = remember(stream.userAgent, stream.referrer) {
        playerFactory.createPlayer(
            isLive = true,
            userAgent = stream.userAgent,
            referrer = stream.referrer
        ).apply {
            volume = 0.5f
        }
    }
    LaunchedEffect(player, stream.url) {
        player.stop()
        player.setMediaItem(playerFactory.buildMediaItem(stream.url, stream.title))
        player.playWhenReady = true
        player.prepare()
    }
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.stop()
                player.clearMediaItems()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                this.player = player
            }
        },
        update = { if (it.player != player) it.player = player },
        modifier = modifier
    )
}
