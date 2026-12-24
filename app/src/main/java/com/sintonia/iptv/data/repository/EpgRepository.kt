package com.sintonia.iptv.data.repository

import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.ProgramEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EpgRepository @Inject constructor(
    private val epgDao: EpgDao
) {
    fun observeCurrentProgramsMap(
        providerId: Long,
        nowEpochMs: Long,
        epgOffsetHours: Int = 0
    ): Flow<Map<String, ProgramEntity>> {
        val shiftMs = epgOffsetHours * 3_600_000L
        val queryNow = nowEpochMs - shiftMs
        return epgDao.observeCurrentPrograms(providerId, queryNow).map { list ->
            list.associate { p ->
                p.channelEpgId to p.withOffset(shiftMs)
            }
        }
    }

    suspend fun getProgramsInRange(
        providerId: Long,
        epgIds: List<String>,
        fromEpochMs: Long,
        toEpochMs: Long,
        epgOffsetHours: Int = 0
    ): Map<String, List<ProgramEntity>> {
        val validIds = epgIds.filter(String::isNotBlank).distinct()
        if (validIds.isEmpty()) return emptyMap()
        val shiftMs = epgOffsetHours * 3_600_000L
        val result = LinkedHashMap<String, MutableList<ProgramEntity>>()
        validIds.chunked(400).forEach { chunk ->
            val rows = epgDao.getProgramsInRange(
                providerId = providerId,
                epgIds = chunk,
                fromEpochMs = fromEpochMs - shiftMs,
                toEpochMs = toEpochMs - shiftMs
            )
            for (row in rows) {
                result.getOrPut(row.channelEpgId) { mutableListOf() }.add(row.withOffset(shiftMs))
            }
        }
        return result
    }

    suspend fun getUpcomingForChannel(
        providerId: Long,
        epgId: String,
        fromEpochMs: Long = System.currentTimeMillis(),
        epgOffsetHours: Int = 0,
        limit: Int = 4
    ): List<ProgramEntity> {
        if (epgId.isBlank()) return emptyList()
        val shiftMs = epgOffsetHours * 3_600_000L
        return epgDao.getUpcomingForChannel(providerId, epgId, fromEpochMs - shiftMs, limit)
            .map { it.withOffset(shiftMs) }
    }

    suspend fun clearEpg(providerId: Long) {
        epgDao.deleteAllForProvider(providerId)
    }

    private fun ProgramEntity.withOffset(shiftMs: Long): ProgramEntity =
        if (shiftMs == 0L) this
        else copy(startEpochMs = startEpochMs + shiftMs, endEpochMs = endEpochMs + shiftMs)
}
