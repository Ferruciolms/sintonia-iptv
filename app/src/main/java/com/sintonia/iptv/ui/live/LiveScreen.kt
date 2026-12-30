package com.sintonia.iptv.ui.live

import android.Manifest
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.sync.EpgReminderScheduler
import com.sintonia.iptv.ui.components.CategorySidebar
import com.sintonia.iptv.ui.components.LocalTvFocusMemory
import com.sintonia.iptv.ui.components.MobileCategoryDropdown
import com.sintonia.iptv.ui.components.OnValueChanged
import com.sintonia.iptv.ui.components.PinDialog
import com.sintonia.iptv.ui.components.SidebarCategoryItem
import com.sintonia.iptv.ui.epg.ManualEpgMapperDialog
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Channel and program whose options are open. */
private data class OptionsTarget(val group: GroupedChannel, val program: ProgramEntity?)

/**
 * Live TV as a flow to the right: categories, then one row per channel with its guide going on
 * (now, next, later). Holding OK, or a long touch, opens the channel options.
 */
@Composable
fun LiveScreen(
    onPlayChannel: (Long) -> Unit,
    onPlayCatchup: (channelId: Long, startMs: Long, durationMin: Int, title: String) -> Unit,
    viewModel: LiveViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reminderKeys by viewModel.reminderKeys.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val isPhoneLandscape = !isTv && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    OnValueChanged("${state.selectedCategoryId}") {
        listState.scrollToItem(0)
    }

    // Redraws the rows every minute so "now" follows the clock
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }

    // TV: Back goes from the programs to the channel (handled by the row), then to the
    // categories, and the next one opens the sidebar
    var contentHasFocus by remember { mutableStateOf(false) }
    var categoryFocusRequest by remember { mutableIntStateOf(0) }
    BackHandler(enabled = isTv && contentHasFocus) { categoryFocusRequest++ }

    var options by remember { mutableStateOf<OptionsTarget?>(null) }

    // An option can take the focused row off the list; put the cursor on a neighbour
    val focusMemory = LocalTvFocusMemory.current
    var rowRemovalNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(rowRemovalNonce) {
        if (rowRemovalNonce == 0) return@LaunchedEffect
        delay(300L)
        focusMemory?.restore()
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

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

    fun play(channel: ChannelEntity) {
        requestProtected(viewModel.isChannelLocked(channel)) {
            viewModel.prepareZapList()
            onPlayChannel(channel.streamId)
        }
    }

    fun remind(channel: ChannelEntity, program: ProgramEntity) {
        if (!isTv && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !EpgReminderScheduler.canPostNotifications(context)
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.toggleReminder(channel, program)
    }

    val actions = LiveRowActions(
        onPlay = ::play,
        onRemind = ::remind,
        onOptions = { group, program -> options = OptionsTarget(group, program) },
        onLeaveLeft = { categoryFocusRequest++ }
    )

    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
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
                LiveChannelList(
                    groups = state.groupedChannels,
                    guides = viewModel.guides,
                    favoriteIds = state.favoriteIds,
                    reminderKeys = reminderKeys,
                    isLocked = viewModel::isChannelLocked,
                    nowMs = nowMs,
                    isTv = isTv,
                    isPortrait = !isTv && !isPhoneLandscape,
                    listState = listState,
                    actions = actions,
                    modifier = Modifier.fillMaxSize()
                )
            }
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

    val selectCategory: (String?) -> Unit = { categoryId ->
        requestProtected(viewModel.isCategoryLocked(categoryId)) {
            viewModel.selectCategory(categoryId)
        }
    }

    if (isTv || isPhoneLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            CategorySidebar(
                title = "TV ao vivo",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = selectCategory,
                compact = !isTv,
                focusSelectedRequest = categoryFocusRequest
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = if (isTv) 12.dp else 10.dp, vertical = if (isTv) 10.dp else 6.dp)
                    .then(
                        if (isTv) Modifier.onFocusChanged { contentHasFocus = it.hasFocus }.focusGroup()
                        else Modifier
                    )
            ) {
                content()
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
                onSelect = selectCategory
            )
            Box(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                content()
            }
        }
    }

    options?.let { target ->
        val channel = target.group.primary
        val program = target.program
        val isFavorite = target.group.variants.any { it.channel.streamId in state.favoriteIds }
        val inHistory = state.selectedCategoryId == LiveSpecialCategory.HISTORY
        val catchupWindowMs = channel.catchupDays.coerceAtLeast(1) * 24L * 3_600_000L
        val canRestart = program != null && channel.hasCatchup && program.startEpochMs <= nowMs &&
            nowMs - program.startEpochMs <= catchupWindowMs

        val choices = buildList {
            add(ChannelOption("Assistir", Icons.Rounded.PlayArrow) { play(channel) })
            if (program != null && canRestart) {
                add(ChannelOption("Ver desde o início", Icons.Rounded.Replay) {
                    requestProtected(viewModel.isChannelLocked(channel)) {
                        val minutes = ((program.endEpochMs - program.startEpochMs) / 60_000L)
                            .toInt()
                            .coerceAtLeast(1)
                        viewModel.prepareZapList()
                        onPlayCatchup(channel.streamId, program.startEpochMs, minutes, program.title)
                    }
                })
            }
            if (program != null && program.startEpochMs > nowMs) {
                val reminded = (channel.streamId to program.startEpochMs) in reminderKeys
                add(
                    ChannelOption(
                        label = if (reminded) "Cancelar lembrete" else "Lembrar (2 min antes)",
                        icon = Icons.Rounded.NotificationsActive
                    ) { remind(channel, program) }
                )
            }
            add(
                ChannelOption(
                    label = if (isFavorite) "Remover dos favoritos" else "Favoritar",
                    icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    iconTint = if (isFavorite) SintoniaColors.LiveRed else Color.White
                ) {
                    viewModel.toggleFavorite(target.group.favoriteTarget(state.favoriteIds))
                    rowRemovalNonce++
                }
            )
            if (inHistory) {
                add(
                    ChannelOption("Remover do histórico", Icons.Rounded.DeleteOutline, SintoniaColors.LiveRed) {
                        viewModel.removeFromHistory(channel.streamId)
                        rowRemovalNonce++
                    }
                )
            }
            add(ChannelOption("Vincular guia (EPG)", Icons.Rounded.CalendarMonth) {
                viewModel.openManualEpgMapper(channel)
            })
        }

        ChannelOptionsDialog(
            title = target.group.displayName,
            subtitle = program?.title,
            options = choices,
            onDismiss = { options = null }
        )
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
