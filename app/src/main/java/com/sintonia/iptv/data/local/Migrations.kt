package com.sintonia.iptv.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()

        // 1. Profiles table + seed default profile id=1
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `uuid` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `avatarKey` TEXT NOT NULL,
                `isKids` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_uuid` ON `profiles` (`uuid`)")
        db.execSQL(
            """
            INSERT OR IGNORE INTO `profiles` (`id`, `uuid`, `name`, `avatarKey`, `isKids`, `createdAt`, `updatedAt`, `isDeleted`)
            VALUES (1, '${DefaultIds.DEFAULT_PROFILE_UUID}', 'Principal', 'default', 0, $now, $now, 0)
            """.trimIndent()
        )

        // 2. Category preferences (decoupled from provider sync)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `category_preferences` (
                `providerId` INTEGER NOT NULL,
                `profileId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `categoryId` TEXT NOT NULL,
                `isHidden` INTEGER NOT NULL,
                `isPinned` INTEGER NOT NULL,
                `customOrder` INTEGER NOT NULL,
                `isLocked` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `profileId`, `contentType`, `categoryId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_category_preferences_providerId_profileId_contentType` ON `category_preferences` (`providerId`, `profileId`, `contentType`)"
        )

        // 3. Individual channel locks
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `channel_locks` (
                `providerId` INTEGER NOT NULL,
                `streamId` INTEGER NOT NULL,
                `isLocked` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `streamId`)
            )
            """.trimIndent()
        )

        // 4. Extra EPG sources & manual EPG mappings
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `extra_epg_sources` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `providerId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `enabled` INTEGER NOT NULL,
                `lastSyncedMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_extra_epg_sources_providerId` ON `extra_epg_sources` (`providerId`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `manual_epg_mappings` (
                `providerId` INTEGER NOT NULL,
                `streamId` INTEGER NOT NULL,
                `epgChannelId` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `streamId`)
            )
            """.trimIndent()
        )

        // 5. Watchlist, Collections, Collection items, Search history, LAN peers
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `watchlist` (
                `providerId` INTEGER NOT NULL,
                `profileId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `contentId` INTEGER NOT NULL,
                `addedAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `profileId`, `contentType`, `contentId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watchlist_providerId_profileId_contentType` ON `watchlist` (`providerId`, `profileId`, `contentType`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `collections` (
                `uuid` TEXT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL,
                PRIMARY KEY(`uuid`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collections_profileId` ON `collections` (`profileId`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `collection_items` (
                `collectionUuid` TEXT NOT NULL,
                `providerId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `contentId` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL,
                PRIMARY KEY(`collectionUuid`, `providerId`, `contentType`, `contentId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_items_collectionUuid` ON `collection_items` (`collectionUuid`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `search_history` (
                `profileId` INTEGER NOT NULL,
                `query` TEXT NOT NULL,
                `searchedAt` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `query`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_search_history_profileId_searchedAt` ON `search_history` (`profileId`, `searchedAt`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `lan_paired_peers` (
                `deviceId` TEXT NOT NULL,
                `deviceName` TEXT NOT NULL,
                `sharedSecretEncrypted` TEXT NOT NULL,
                `lastHost` TEXT NOT NULL,
                `lastPort` INTEGER NOT NULL,
                `lastSyncedMs` INTEGER NOT NULL,
                `pairedAt` INTEGER NOT NULL,
                PRIMARY KEY(`deviceId`)
            )
            """.trimIndent()
        )

        // 6. Add local cleaned metadata columns to movies & series
        db.execSQL("ALTER TABLE `movies` ADD COLUMN `cleanTitle` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `movies` ADD COLUMN `detectedYear` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `movies` ADD COLUMN `audioTag` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `movies` ADD COLUMN `qualityTag` TEXT NOT NULL DEFAULT ''")

        db.execSQL("ALTER TABLE `series` ADD COLUMN `cleanTitle` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `series` ADD COLUMN `detectedYear` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `series` ADD COLUMN `audioTag` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `series` ADD COLUMN `qualityTag` TEXT NOT NULL DEFAULT ''")

        // 7. Recreate favorites with profileId + sync columns preserving all v1 rows
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `favorites_new` (
                `providerId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `contentId` INTEGER NOT NULL,
                `addedAt` INTEGER NOT NULL,
                `profileId` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `profileId`, `contentType`, `contentId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `favorites_new` (`providerId`, `contentType`, `contentId`, `addedAt`, `profileId`, `updatedAt`, `isDeleted`)
            SELECT `providerId`, `contentType`, `contentId`, `addedAt`, 1, `addedAt`, 0 FROM `favorites`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `favorites`")
        db.execSQL("ALTER TABLE `favorites_new` RENAME TO `favorites`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_providerId_profileId_contentType` ON `favorites` (`providerId`, `profileId`, `contentType`)")

        // 8. Recreate watch_history with profileId + isCompleted + sync columns preserving all v1 rows
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `watch_history_new` (
                `providerId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `contentId` INTEGER NOT NULL,
                `parentSeriesId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL,
                `categoryId` TEXT NOT NULL,
                `genre` TEXT NOT NULL,
                `positionMs` INTEGER NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `lastWatchedAt` INTEGER NOT NULL,
                `watchCount` INTEGER NOT NULL,
                `totalWatchMs` INTEGER NOT NULL,
                `profileId` INTEGER NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL,
                PRIMARY KEY(`providerId`, `profileId`, `contentType`, `contentId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `watch_history_new` (
                `providerId`, `contentType`, `contentId`, `parentSeriesId`, `title`, `posterUrl`,
                `categoryId`, `genre`, `positionMs`, `durationMs`, `lastWatchedAt`, `watchCount`,
                `totalWatchMs`, `profileId`, `isCompleted`, `updatedAt`, `isDeleted`
            )
            SELECT
                `providerId`, `contentType`, `contentId`, `parentSeriesId`, `title`, `posterUrl`,
                `categoryId`, `genre`, `positionMs`, `durationMs`, `lastWatchedAt`, `watchCount`,
                `totalWatchMs`, 1, 0, `lastWatchedAt`, 0
            FROM `watch_history`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `watch_history`")
        db.execSQL("ALTER TABLE `watch_history_new` RENAME TO `watch_history`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_providerId_profileId_lastWatchedAt` ON `watch_history` (`providerId`, `profileId`, `lastWatchedAt`)")

        // 9. Recreate FTS4 search index with cast/director/genre columns
        db.execSQL("DROP TABLE IF EXISTS `search_index_fts`")
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS `search_index_fts` USING FTS4(
                `providerId` INTEGER NOT NULL,
                `contentType` TEXT NOT NULL,
                `contentId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `categoryName` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL,
                `cast` TEXT NOT NULL,
                `director` TEXT NOT NULL,
                `genre` TEXT NOT NULL
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Composite indexes so TV stick queries & paged sorting use B-tree scans instead of full-table temp sorts
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_providerId_channelNumber_name` ON `channels` (`providerId`, `channelNumber`, `name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_providerId_categoryId_channelNumber_name` ON `channels` (`providerId`, `categoryId`, `channelNumber`, `name`)")

        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movies_providerId_categoryId_addedEpochSec` ON `movies` (`providerId`, `categoryId`, `addedEpochSec`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movies_providerId_rating` ON `movies` (`providerId`, `rating`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movies_providerId_detectedYear` ON `movies` (`providerId`, `detectedYear`)")

        db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_providerId_categoryId_lastModifiedEpochSec` ON `series` (`providerId`, `categoryId`, `lastModifiedEpochSec`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_providerId_rating` ON `series` (`providerId`, `rating`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_providerId_detectedYear` ON `series` (`providerId`, `detectedYear`)")

        db.execSQL("CREATE INDEX IF NOT EXISTS `index_programs_providerId_startEpochMs_endEpochMs` ON `programs` (`providerId`, `startEpochMs`, `endEpochMs`)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `epg_reminders` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `providerId` INTEGER NOT NULL,
                `channelStreamId` INTEGER NOT NULL,
                `channelName` TEXT NOT NULL,
                `programTitle` TEXT NOT NULL,
                `startEpochMs` INTEGER NOT NULL,
                `triggerAtEpochMs` INTEGER NOT NULL,
                `isTriggered` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_epg_reminders_providerId_channelStreamId_startEpochMs` ON `epg_reminders` (`providerId`, `channelStreamId`, `startEpochMs`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_epg_reminders_triggerAtEpochMs` ON `epg_reminders` (`triggerAtEpochMs`)"
        )
    }
}
