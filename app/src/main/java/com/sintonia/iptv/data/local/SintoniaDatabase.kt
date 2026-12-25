package com.sintonia.iptv.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProviderEntity::class,
        ProfileEntity::class,
        CategoryEntity::class,
        CategoryPreferenceEntity::class,
        ChannelLockEntity::class,
        ExtraEpgSourceEntity::class,
        ManualEpgMappingEntity::class,
        ChannelEntity::class,
        MovieEntity::class,
        SeriesEntity::class,
        EpisodeEntity::class,
        ProgramEntity::class,
        FavoriteEntity::class,
        WatchlistEntity::class,
        CollectionEntity::class,
        CollectionItemEntity::class,
        WatchHistoryEntity::class,
        SearchHistoryEntity::class,
        LanPairedPeerEntity::class,
        SyncStateEntity::class,
        SearchIndexFtsEntity::class,
        EpgReminderEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class SintoniaDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun profileDao(): ProfileDao
    abstract fun curationDao(): CurationDao
    abstract fun libraryDao(): LibraryDao
    abstract fun lanPeerDao(): LanPeerDao
    abstract fun catalogDao(): CatalogDao
    abstract fun epgDao(): EpgDao
    abstract fun userStateDao(): UserStateDao
    abstract fun searchDao(): SearchDao
    abstract fun epgReminderDao(): EpgReminderDao
}
