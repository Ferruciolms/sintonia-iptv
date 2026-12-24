package com.sintonia.iptv.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration1To2Test {

    @Test
    fun `migration 1 to 2 preserves favorites history and seeds default profile`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.nanoTime()}.db"

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `movies` (`providerId` INTEGER NOT NULL, `streamId` INTEGER NOT NULL, `name` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `containerExtension` TEXT NOT NULL, `directUrl` TEXT NOT NULL, `rating` REAL NOT NULL, `addedEpochSec` INTEGER NOT NULL, `plot` TEXT NOT NULL, `cast` TEXT NOT NULL, `director` TEXT NOT NULL, `genre` TEXT NOT NULL, `releaseDate` TEXT NOT NULL, `durationSecs` INTEGER NOT NULL, `youtubeTrailer` TEXT NOT NULL, `detailsLoaded` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `streamId`))")
                    db.execSQL("CREATE TABLE `series` (`providerId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `name` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `rating` REAL NOT NULL, `lastModifiedEpochSec` INTEGER NOT NULL, `plot` TEXT NOT NULL, `cast` TEXT NOT NULL, `director` TEXT NOT NULL, `genre` TEXT NOT NULL, `releaseDate` TEXT NOT NULL, `youtubeTrailer` TEXT NOT NULL, `episodeRunTimeMin` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `seriesId`))")
                    db.execSQL("CREATE TABLE `favorites` (`providerId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `contentId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `contentType`, `contentId`))")
                    db.execSQL("CREATE TABLE `watch_history` (`providerId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `contentId` INTEGER NOT NULL, `parentSeriesId` INTEGER NOT NULL, `title` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `genre` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `lastWatchedAt` INTEGER NOT NULL, `watchCount` INTEGER NOT NULL, `totalWatchMs` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `contentType`, `contentId`))")
                    db.execSQL("CREATE VIRTUAL TABLE `search_index_fts` USING FTS4(`providerId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `contentId` INTEGER NOT NULL, `title` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `posterUrl` TEXT NOT NULL)")

                    db.execSQL("INSERT INTO `favorites` VALUES (1, 'LIVE', 77, 1700000000000)")
                    db.execSQL("INSERT INTO `watch_history` VALUES (1, 'MOVIE', 500, 0, 'Interestelar', '', '10', 'Ficção', 12000, 60000, 1700000001000, 2, 12000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        MIGRATION_1_2.migrate(db)

        // Default profile seeded
        db.query("SELECT id, name FROM profiles WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Principal", c.getString(1))
        }

        // Favorite migrated with profileId = 1
        db.query("SELECT profileId, contentId, isDeleted FROM favorites").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(77L, c.getLong(1))
            assertEquals(0, c.getInt(2))
        }

        // Watch history migrated with profileId = 1 and isCompleted = 0
        db.query("SELECT profileId, contentId, positionMs, isCompleted FROM watch_history").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(500L, c.getLong(1))
            assertEquals(12000L, c.getLong(2))
            assertEquals(0, c.getInt(3))
        }

        db.close()
        helper.close()
        context.deleteDatabase(dbName)
    }
}
