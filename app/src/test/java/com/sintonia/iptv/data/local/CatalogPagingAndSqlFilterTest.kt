package com.sintonia.iptv.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sintonia.iptv.domain.catalog.AudioTag
import com.sintonia.iptv.domain.catalog.VodSortOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogPagingAndSqlFilterTest {

    private lateinit var db: SintoniaDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SintoniaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `sql paging sorts filters by category audio and returns accurate category counts`() = runTest {
        val pid = 1L
        val movies = (1..250).map { i ->
            MovieEntity(
                providerId = pid,
                streamId = i.toLong(),
                name = "Filme %03d".format(i),
                posterUrl = "",
                categoryId = if (i <= 150) "acao" else "drama",
                rating = (i % 10).toDouble() + 0.5,
                addedEpochSec = i.toLong() * 100L,
                cleanTitle = "Filme %03d".format(i),
                detectedYear = 2000 + (i % 25),
                audioTag = if (i % 2 == 0) AudioTag.DUBLADO else AudioTag.LEGENDADO
            )
        }
        db.catalogDao().upsertMovies(movies)

        // Category counts
        val counts = db.catalogDao().observeMovieCountsByCategory(pid).first().associate { it.categoryId to it.count }
        assertEquals(150, counts["acao"])
        assertEquals(100, counts["drama"])

        // Paging (page 1 = 120, page 2 = 120, page 3 = 10)
        val page1 = db.catalogDao().queryMoviesPaged(pid, null, null, VodSortOrder.RECENT.name, 120, 0)
        val page2 = db.catalogDao().queryMoviesPaged(pid, null, null, VodSortOrder.RECENT.name, 120, 120)
        val page3 = db.catalogDao().queryMoviesPaged(pid, null, null, VodSortOrder.RECENT.name, 120, 240)
        assertEquals(120, page1.size)
        assertEquals(120, page2.size)
        assertEquals(10, page3.size)
        assertEquals(250L, page1.first().streamId) // most recently added first

        // Filter by category + audio + title A-Z
        val dramaDub = db.catalogDao().queryMoviesPaged(pid, "drama", AudioTag.DUBLADO, VodSortOrder.TITLE_AZ.name, 120, 0)
        assertEquals(50, dramaDub.size)
        assertEquals(152L, dramaDub.first().streamId)

        // Targeted ID lookup
        val picked = db.catalogDao().getMoviesByIds(pid, listOf(5L, 200L))
        assertEquals(setOf(5L, 200L), picked.map { it.streamId }.toSet())
    }
}
