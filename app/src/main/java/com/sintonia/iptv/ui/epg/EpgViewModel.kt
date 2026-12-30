package com.sintonia.iptv.ui.epg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpgReminderEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.player.ZapPlaylist
import com.sintonia.iptv.sync.EpgReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

data class SelectedEpgProgram(
    val channel: ChannelEntity,
    val program: ProgramEntity
)

object EpgWindowHelper {
    private const val PROGRAM_ROW_BLOCK = 50

    /** Channel rows whose programmes stay in memory: the visible block plus one on each side. */
    fun programRowWindow(firstVisible: Int, total: Int): IntRange {
        if (total <= 0) return IntRange.EMPTY
        val blockStart = firstVisible.coerceIn(0, total - 1) / PROGRAM_ROW_BLOCK * PROGRAM_ROW_BLOCK
        return (blockStart - PROGRAM_ROW_BLOCK).coerceAtLeast(0) until
            (blockStart + 2 * PROGRAM_ROW_BLOCK).coerceAtMost(total)
    }

    const val WINDOW_HOURS = 4
    const val STEP_HOURS = 2
    const val MAX_START_HOUR = 24 - WINDOW_HOURS // 20:00..24:00

    fun currentAlignedStartHour(hourOfDay: Int = LocalTime.now().hour): Int =
        ((hourOfDay / STEP_HOURS) * STEP_HOURS).coerceIn(0, MAX_START_HOUR)

    fun shiftWindow(dayOffset: Int, startHour: Int, deltaHours: Int): Pair<Int, Int> {
        var d = dayOffset
        var h = startHour + deltaHours
        if (h < 0) {
            if (d <= -3) return -3 to 0
            d--
            h = MAX_START_HOUR
        } else if (h > MAX_START_HOUR) {
            if (d >= 7) return 7 to MAX_START_HOUR
            d++
            h = 0
        }
        return d.coerceIn(-3, 7) to h.coerceIn(0, MAX_START_HOUR)
    }

    fun windowRangeEpochMs(dayOffset: Int, startHour: Int): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val dayStart = LocalDate.now(zone).plusDays(dayOffset.toLong()).atStartOfDay(zone)
        val start = dayStart.plusHours(startHour.toLong()).toInstant().toEpochMilli()
        val end = dayStart.plusHours((startHour + WINDOW_HOURS).toLong()).toInstant().toEpochMilli()
        return start to end
    }
}

data class EpgUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: String? = null,
    val dayOffset: Int = 0, // -3..+7
    val windowStartHour: Int = EpgWindowHelper.currentAlignedStartHour(),
    val windowStartEpochMs: Long = EpgWindowHelper.windowRangeEpochMs(0, EpgWindowHelper.currentAlignedStartHour()).first,
    val windowEndEpochMs: Long = EpgWindowHelper.windowRangeEpochMs(0, EpgWindowHelper.currentAlignedStartHour()).second,
    val isContinuousMode: Boolean = false,
    val channels: List<ChannelEntity> = emptyList(),
    val programsByEpgId: Map<String, List<ProgramEntity>> = emptyMap(),
    val focusedProgram: SelectedEpgProgram? = null,
    val selectedProgram: SelectedEpgProgram? = null,
    val upcomingReminders: List<EpgReminderEntity> = emptyList(),
    val reminderFeedback: String? = null,
    val isLoading: Boolean = true
)

@HiltViewModel
class EpgViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val curationRepository: CurationRepository,
    private val epgRepository: EpgRepository,
    private val preferences: AppPreferences,
    private val reminderScheduler: EpgReminderScheduler,
    private val syncCoordinator: CatalogSyncCoordinator,
    private val zapPlaylist: ZapPlaylist
) : ViewModel() {

    private val _uiState = MutableStateFlow(EpgUiState())
    val uiState: StateFlow<EpgUiState> = _uiState.asStateFlow()

    // Isolated focused program flow so D-pad navigation NEVER recomposes the EPG channel grid!
    private val _focusedProgram = MutableStateFlow<SelectedEpgProgram?>(null)
    val focusedProgram: StateFlow<SelectedEpgProgram?> = _focusedProgram.asStateFlow()

    private var reloadJob: Job? = null
    private var programsJob: Job? = null
    private var firstVisibleRow = 0
    private var loadedRows: IntRange = IntRange.EMPTY
    private var remindersJob: Job? = null

    init {
        reload(showSpinner = true)
        viewModelScope.launch {
            observeRemindersForActiveProvider()
        }
        // Silently refresh EPG grid once when a catalog or EPG sync finishes
        viewModelScope.launch {
            combine(
                syncCoordinator.catalogVersion,
                syncCoordinator.epgVersion
            ) { catV, epgV -> catV to epgV }
                .drop(1)
                .collect {
                    reload(showSpinner = false)
                }
        }
    }

    fun enableContinuousTimeline() {
        if (_uiState.value.isContinuousMode) return
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.now(zone).plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli()
        _uiState.update {
            it.copy(
                isContinuousMode = true,
                dayOffset = 0,
                windowStartHour = 0,
                windowStartEpochMs = start,
                windowEndEpochMs = end
            )
        }
        reload(showSpinner = _uiState.value.channels.isEmpty())
    }

    fun selectCategory(categoryId: String?) {
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
        reload(showSpinner = false)
    }

    fun selectDay(dayOffset: Int) {
        val clamped = dayOffset.coerceIn(-3, 7)
        val startHour = if (clamped == 0) EpgWindowHelper.currentAlignedStartHour() else 18
        val (ws, we) = EpgWindowHelper.windowRangeEpochMs(clamped, startHour)
        _uiState.update {
            it.copy(
                dayOffset = clamped,
                windowStartHour = startHour,
                windowStartEpochMs = ws,
                windowEndEpochMs = we
            )
        }
        reload(showSpinner = false)
    }

    fun shiftHours(deltaHours: Int) {
        val st = _uiState.value
        val (nextDay, nextHour) = EpgWindowHelper.shiftWindow(st.dayOffset, st.windowStartHour, deltaHours)
        val (ws, we) = EpgWindowHelper.windowRangeEpochMs(nextDay, nextHour)
        _uiState.update {
            it.copy(
                dayOffset = nextDay,
                windowStartHour = nextHour,
                windowStartEpochMs = ws,
                windowEndEpochMs = we
            )
        }
        reload(showSpinner = false)
    }

    fun jumpToNow() {
        if (_uiState.value.isContinuousMode) {
            val zone = ZoneId.systemDefault()
            val start = LocalDate.now(zone).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = LocalDate.now(zone).plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli()
            _uiState.update {
                it.copy(
                    dayOffset = 0,
                    windowStartHour = 0,
                    windowStartEpochMs = start,
                    windowEndEpochMs = end
                )
            }
            return
        }
        val h = EpgWindowHelper.currentAlignedStartHour()
        val (ws, we) = EpgWindowHelper.windowRangeEpochMs(0, h)
        _uiState.update {
            it.copy(
                dayOffset = 0,
                windowStartHour = h,
                windowStartEpochMs = ws,
                windowEndEpochMs = we
            )
        }
        reload(showSpinner = false)
    }

    fun focusProgram(channel: ChannelEntity, program: ProgramEntity) {
        _focusedProgram.value = SelectedEpgProgram(channel, program)
    }

    fun selectProgram(channel: ChannelEntity, program: ProgramEntity) {
        _uiState.update { it.copy(selectedProgram = SelectedEpgProgram(channel, program), reminderFeedback = null) }
    }

    /** Call right before opening a channel, so zapping stays in the guide's category. */
    fun prepareZapList() {
        zapPlaylist.set(_uiState.value.channels.map { it.streamId })
    }

    fun dismissProgram() {
        _uiState.update { it.copy(selectedProgram = null, reminderFeedback = null) }
    }

    fun scheduleReminder(channel: ChannelEntity, program: ProgramEntity) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val alreadyHad = _uiState.value.upcomingReminders.any {
                it.channelStreamId == channel.streamId && it.startEpochMs == program.startEpochMs
            }
            val added = reminderScheduler.toggleReminder(
                providerId = provider.id,
                channelId = channel.streamId,
                channelName = channel.name,
                programTitle = program.title,
                startEpochMs = program.startEpochMs
            )
            _uiState.update {
                it.copy(
                    reminderFeedback = when {
                        added -> "Lembrete agendado para 2 min antes do início."
                        alreadyHad -> "Lembrete cancelado."
                        else -> "Este programa já começou ou começa em menos de 2 minutos."
                    }
                )
            }
        }
    }

    fun cancelReminder(reminderId: Long) {
        viewModelScope.launch {
            reminderScheduler.cancelReminder(reminderId)
        }
    }

    private suspend fun observeRemindersForActiveProvider() {
        providerRepository.observeProviders().combine(preferences.settings) { providers, settings ->
            settings.activeProviderId?.takeIf { id -> providers.any { it.id == id } }
                ?: providers.firstOrNull()?.id
        }.collect { pid ->
            remindersJob?.cancel()
            if (pid == null) {
                _uiState.update { it.copy(upcomingReminders = emptyList()) }
                return@collect
            }
            remindersJob = viewModelScope.launch {
                reminderScheduler.observeUpcoming(pid).collect { list ->
                    _uiState.update { it.copy(upcomingReminders = list) }
                }
            }
        }
    }

    fun reload(showSpinner: Boolean = _uiState.value.channels.isEmpty()) {
        reloadJob?.cancel()
        programsJob?.cancel()
        reloadJob = viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoading = true) }
            }
            var rows = IntRange.EMPTY
            val result = withContext(Dispatchers.IO) {
                val provider = providerRepository.getActiveProvider() ?: return@withContext null
                val settings = preferences.settings.first()
                val profileId = settings.activeProfileId
                val categories = curationRepository.observeVisibleCategories(provider.id, profileId, ContentType.LIVE).first()
                val hiddenCats = curationRepository.observeHiddenCategoryIds(provider.id, profileId, ContentType.LIVE).first()
                val catId = _uiState.value.selectedCategoryId
                val channels = catalogRepository.observeChannels(provider.id, catId).first()
                    .filter { it.categoryId !in hiddenCats }
                rows = EpgWindowHelper.programRowWindow(firstVisibleRow, channels.size)
                val programsMap = loadPrograms(provider.id, channels, rows)
                Triple(categories, channels, programsMap)
            }
            if (result == null) {
                _uiState.update { it.copy(isLoading = false, channels = emptyList()) }
            } else {
                val (categories, channels, programsMap) = result
                loadedRows = rows
                _uiState.update {
                    it.copy(
                        categories = categories,
                        channels = channels,
                        programsByEpgId = programsMap,
                        isLoading = false
                    )
                }
                // The grid may have scrolled while this was loading
                loadProgramsAround(firstVisibleRow)
            }
        }
    }

    /** Every channel is listed, but programmes are only kept for the rows around the visible ones. */
    fun onFirstVisibleRow(index: Int) {
        firstVisibleRow = index
        // A running reload replaces the channel list and calls back here when it finishes
        if (!_uiState.value.isLoading && reloadJob?.isActive != true) loadProgramsAround(index)
    }

    private fun loadProgramsAround(index: Int) {
        val channels = _uiState.value.channels
        val rows = EpgWindowHelper.programRowWindow(index, channels.size)
        if (rows == loadedRows) return
        programsJob?.cancel()
        programsJob = viewModelScope.launch {
            val programsMap = withContext(Dispatchers.IO) {
                val provider = providerRepository.getActiveProvider() ?: return@withContext null
                loadPrograms(provider.id, channels, rows)
            } ?: return@launch
            loadedRows = rows
            _uiState.update { it.copy(programsByEpgId = programsMap) }
        }
    }

    private suspend fun loadPrograms(
        providerId: Long,
        channels: List<ChannelEntity>,
        rows: IntRange
    ): Map<String, List<ProgramEntity>> = epgRepository.getProgramsInRange(
        providerId = providerId,
        epgIds = rows.map { channels[it].epgChannelId },
        fromEpochMs = _uiState.value.windowStartEpochMs,
        toEpochMs = _uiState.value.windowEndEpochMs,
        epgOffsetHours = preferences.settings.first().epgOffsetHours
    )
}
