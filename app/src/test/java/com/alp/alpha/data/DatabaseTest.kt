package com.alp.alpha.data

import androidx.test.core.app.ApplicationProvider
import com.alp.alpha.domain.AppClass
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs the real Room database (in memory) to prove the sync write is idempotent. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class DatabaseTest {

    private lateinit var db: AlphaDb
    private val hour = 3_600_000L

    @Before
    fun setUp() {
        db = AlphaDb.create(ApplicationProvider.getApplicationContext(), inMemory = true)
    }

    @After
    fun tearDown() = db.close()

    private fun bucket(h: Int, pkg: String, min: Int) =
        BucketEntity(hourStart = h * hour, packageName = pkg, epochDay = 0, hour = h, ms = min * 60_000L)

    @Test
    fun replaceRangeTwiceGivesSameTotals() = runBlocking {
        db.apps().insertIgnore(listOf(AppEntity("insta", "Insta", AppClass.SPENDING.name, userSet = false, isGame = false)))
        val rows = listOf(bucket(9, "insta", 20), bucket(10, "insta", 15), bucket(10, "notes", 30))
        db.usage().replaceRange(9 * hour, 11 * hour, rows)
        db.usage().replaceRange(9 * hour, 11 * hour, rows)
        val byClass = db.usage().classHoursOnce().groupBy { it.appClass }.mapValues { e -> e.value.sumOf { it.ms } / 60_000 }
        assertEquals(35L, byClass["SPENDING"])
        assertEquals(30L, byClass["NEUTRAL"])
    }

    @Test
    fun replaceRangeOnlyTouchesItsWindow() = runBlocking {
        db.usage().replaceRange(0, 24 * hour, listOf(bucket(8, "a", 10), bucket(12, "a", 10)))
        // Re-sync only the 12:00 hour with a corrected value.
        db.usage().replaceRange(12 * hour, 13 * hour, listOf(bucket(12, "a", 25)))
        val total = db.usage().classHoursOnce().sumOf { it.ms } / 60_000
        assertEquals(35L, total)
    }

    @Test
    fun userChosenClassSurvivesInsertIgnore() = runBlocking {
        db.apps().insertIgnore(listOf(AppEntity("yt", "YouTube", AppClass.SPENDING.name, userSet = false, isGame = false)))
        db.apps().setClass("yt", AppClass.INVESTING.name)
        db.apps().insertIgnore(listOf(AppEntity("yt", "YouTube", AppClass.SPENDING.name, userSet = false, isGame = false)))
        assertEquals(AppClass.INVESTING.name, db.apps().allOnce().single().appClass)
    }
}
