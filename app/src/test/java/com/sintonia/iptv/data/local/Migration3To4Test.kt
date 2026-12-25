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
class Migration3To4Test {

    @Test
    fun `migration 3 to 4 creates epg_reminders table and indexes cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_3_4_test_${System.nanoTime()}.db"

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `providers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
                    db.execSQL("INSERT INTO `providers` (`id`, `name`) VALUES (1, 'Test')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        MIGRATION_3_4.migrate(db)

        val tables = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            while (c.moveToNext()) tables += c.getString(0)
        }
        assertTrue("epg_reminders" in tables)

        val indexes = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
            while (c.moveToNext()) indexes += c.getString(0)
        }
        assertTrue("index_epg_reminders_providerId_channelStreamId_startEpochMs" in indexes)
        assertTrue("index_epg_reminders_triggerAtEpochMs" in indexes)

        // Existing data preserved
        db.query("SELECT name FROM providers WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Test", c.getString(0))
        }

        // Insert & read back a reminder row
        db.execSQL(
            """
            INSERT INTO `epg_reminders` (`providerId`, `channelStreamId`, `channelName`, `programTitle`, `startEpochMs`, `triggerAtEpochMs`, `isTriggered`, `createdAt`)
            VALUES (1, 100, 'Globo', 'Jornal', 1700001000000, 1700000880000, 0, 1700000000000)
            """.trimIndent()
        )
        db.query("SELECT programTitle, isTriggered FROM epg_reminders WHERE channelStreamId = 100").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Jornal", c.getString(0))
            assertEquals(0, c.getInt(1))
        }

        db.close()
        helper.close()
        context.deleteDatabase(dbName)
    }
}
