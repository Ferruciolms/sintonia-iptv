package com.sintonia.iptv.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration2To3Test {

    @Test
    fun `migration 2 to 3 adds all performance composite indexes cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_3_test_${System.nanoTime()}.db"

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `channels` (`providerId` INTEGER NOT NULL, `streamId` INTEGER NOT NULL, `channelNumber` INTEGER NOT NULL, `name` TEXT NOT NULL, `logoUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `epgChannelId` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, `hasCatchup` INTEGER NOT NULL, `catchupDays` INTEGER NOT NULL, `directUrl` TEXT NOT NULL, `userAgent` TEXT, `referrer` TEXT, `addedEpochSec` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `streamId`))")
                    db.execSQL("CREATE TABLE `movies` (`providerId` INTEGER NOT NULL, `streamId` INTEGER NOT NULL, `name` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `containerExtension` TEXT NOT NULL, `directUrl` TEXT NOT NULL, `rating` REAL NOT NULL, `addedEpochSec` INTEGER NOT NULL, `plot` TEXT NOT NULL, `cast` TEXT NOT NULL, `director` TEXT NOT NULL, `genre` TEXT NOT NULL, `releaseDate` TEXT NOT NULL, `durationSecs` INTEGER NOT NULL, `youtubeTrailer` TEXT NOT NULL, `detailsLoaded` INTEGER NOT NULL, `cleanTitle` TEXT NOT NULL, `detectedYear` INTEGER NOT NULL, `audioTag` TEXT NOT NULL, `qualityTag` TEXT NOT NULL, PRIMARY KEY(`providerId`, `streamId`))")
                    db.execSQL("CREATE TABLE `series` (`providerId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `name` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `rating` REAL NOT NULL, `lastModifiedEpochSec` INTEGER NOT NULL, `plot` TEXT NOT NULL, `cast` TEXT NOT NULL, `director` TEXT NOT NULL, `genre` TEXT NOT NULL, `releaseDate` TEXT NOT NULL, `youtubeTrailer` TEXT NOT NULL, `episodeRunTimeMin` INTEGER NOT NULL, `cleanTitle` TEXT NOT NULL, `detectedYear` INTEGER NOT NULL, `audioTag` TEXT NOT NULL, `qualityTag` TEXT NOT NULL, PRIMARY KEY(`providerId`, `seriesId`))")
                    db.execSQL("CREATE TABLE `programs` (`providerId` INTEGER NOT NULL, `channelEpgId` TEXT NOT NULL, `startEpochMs` INTEGER NOT NULL, `endEpochMs` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`providerId`, `channelEpgId`, `startEpochMs`))")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        MIGRATION_2_3.migrate(db)

        val indexes = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
            while (c.moveToNext()) {
                indexes += c.getString(0)
            }
        }

        val expected = listOf(
            "index_channels_providerId_channelNumber_name",
            "index_channels_providerId_categoryId_channelNumber_name",
            "index_movies_providerId_categoryId_addedEpochSec",
            "index_movies_providerId_rating",
            "index_movies_providerId_detectedYear",
            "index_series_providerId_categoryId_lastModifiedEpochSec",
            "index_series_providerId_rating",
            "index_series_providerId_detectedYear",
            "index_programs_providerId_startEpochMs_endEpochMs"
        )
        for (idx in expected) {
            assertTrue("Missing index $idx in $indexes", idx in indexes)
        }

        db.close()
        helper.close()
        context.deleteDatabase(dbName)
    }
}
