package com.sintonia.iptv.player

import javax.inject.Inject
import javax.inject.Singleton

/**
 * The channel list the next live player was opened from, so that left/right zapping stays inside it.
 * The screen sets it right before navigating and the player takes it once.
 */
@Singleton
class ZapPlaylist @Inject constructor() {
    private var channelIds: List<Long> = emptyList()

    fun set(ids: List<Long>) {
        channelIds = ids
    }

    /** Empty when the player was opened from somewhere without a list. */
    fun take(): List<Long> = channelIds.also { channelIds = emptyList() }

    companion object {
        /**
         * The channel [delta] steps away from [currentId] inside [list]. A quality variant that is not
         * listed itself is located by the other ids of its group. Null when none of them is in [list].
         */
        fun step(list: List<Long>, currentId: Long, groupIds: List<Long>, delta: Int): Long? {
            var index = list.indexOf(currentId)
            if (index < 0) index = groupIds.map(list::indexOf).firstOrNull { it >= 0 } ?: return null
            return list[Math.floorMod(index + delta, list.size)]
        }
    }
}
