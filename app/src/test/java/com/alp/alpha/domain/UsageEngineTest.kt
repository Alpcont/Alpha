package com.alp.alpha.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val Z: ZoneId = ZoneId.of("Europe/Istanbul")
private const val MIN = 60_000L

private fun t(date: String, time: String): Long =
    LocalDateTime.parse("${date}T$time").atZone(Z).toInstant().toEpochMilli()

private fun day(date: String) = LocalDate.parse(date).toEpochDay()

private fun res(at: Long, pkg: String, cls: String = "Main") = UsageEvent(at, EventKind.RESUMED, pkg, cls)
private fun pau(at: Long, pkg: String, cls: String = "Main") = UsageEvent(at, EventKind.PAUSED, pkg, cls)
private fun stop(at: Long, pkg: String, cls: String = "Main") = UsageEvent(at, EventKind.STOPPED, pkg, cls)
private fun screenOff(at: Long) = UsageEvent(at, EventKind.SCREEN_OFF)

private const val IG = "com.instagram.android"
private const val YT = "com.google.android.youtube"

class SessionBuilderTest {

    private val d = "2026-12-01"

    @Test
    fun simpleResumePause() {
        val r = SessionBuilder.build(listOf(res(t(d, "10:00"), IG), pau(t(d, "10:20"), IG)), t(d, "00:00"), t(d, "23:00"))
        assertEquals(listOf(Session(IG, t(d, "10:00"), t(d, "10:20"))), r.sessions)
        assertTrue(r.openAtEnd.isEmpty())
    }

    @Test
    fun unpairedLeadingPauseStartsAtWindowStart() {
        // Instagram was already open when the window began.
        val r = SessionBuilder.build(listOf(pau(t(d, "08:15"), IG)), t(d, "08:00"), t(d, "09:00"))
        assertEquals(listOf(Session(IG, t(d, "08:00"), t(d, "08:15"))), r.sessions)
    }

    @Test
    fun unpairedPauseAfterScreenOffIsIgnored() {
        val events = listOf(screenOff(t(d, "08:05")), pau(t(d, "08:05:01"), IG))
        val r = SessionBuilder.build(events, t(d, "08:00"), t(d, "09:00"))
        assertTrue(r.sessions.isEmpty())
    }

    @Test
    fun secondUnpairedPauseIsIgnored() {
        val events = listOf(res(t(d, "08:10"), IG), pau(t(d, "08:20"), IG), pau(t(d, "08:30"), IG))
        val r = SessionBuilder.build(events, t(d, "08:00"), t(d, "09:00"))
        assertEquals(listOf(Session(IG, t(d, "08:10"), t(d, "08:20"))), r.sessions)
    }

    @Test
    fun unpairedResumeIsClosedByScreenOff() {
        val events = listOf(res(t(d, "22:00"), YT), screenOff(t(d, "22:40")), res(t(d, "22:50"), IG), pau(t(d, "22:55"), IG))
        val r = SessionBuilder.build(events, t(d, "21:00"), t(d, "23:00"))
        assertEquals(
            listOf(Session(YT, t(d, "22:00"), t(d, "22:40")), Session(IG, t(d, "22:50"), t(d, "22:55"))),
            r.sessions,
        )
    }

    @Test
    fun currentlyOpenAppCountsUpToNow() {
        val now = t(d, "14:37")
        val r = SessionBuilder.build(listOf(res(t(d, "14:30"), IG)), t(d, "14:00"), now)
        assertEquals(listOf(Session(IG, t(d, "14:30"), now)), r.sessions)
        assertEquals(setOf(IG), r.openAtEnd)
    }

    @Test
    fun multipleActivitiesOfOneAppFormOneSession() {
        // A resumes, B resumes on top before A pauses, then both pause.
        val events = listOf(
            res(t(d, "10:00"), IG, "Feed"),
            res(t(d, "10:05"), IG, "Story"),
            pau(t(d, "10:05:01"), IG, "Feed"),
            stop(t(d, "10:05:02"), IG, "Feed"),
            pau(t(d, "10:12"), IG, "Story"),
        )
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(listOf(Session(IG, t(d, "10:00"), t(d, "10:12"))), r.sessions)
    }

    @Test
    fun activityHandOverInsideAppLosesNoTime() {
        // A pauses, B resumes 200 ms later: two sessions, total time is still ~10 minutes.
        val events = listOf(
            res(t(d, "10:00"), IG, "Feed"),
            pau(t(d, "10:04"), IG, "Feed"),
            res(t(d, "10:04") + 200, IG, "Reels"),
            pau(t(d, "10:10"), IG, "Reels"),
        )
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(10 * MIN - 200, r.sessions.sumOf { it.durationMs })
    }

    @Test
    fun duplicateResumeIsIgnored() {
        val events = listOf(res(t(d, "10:00"), IG), res(t(d, "10:03"), IG), pau(t(d, "10:10"), IG))
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(listOf(Session(IG, t(d, "10:00"), t(d, "10:10"))), r.sessions)
    }

    @Test
    fun stoppedClosesLikePause() {
        val events = listOf(res(t(d, "10:00"), IG), stop(t(d, "10:06"), IG))
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(6 * MIN, r.sessions.single().durationMs)
    }

    @Test
    fun shutdownClosesAndStartupClosesAtLastEventBeforeBoot() {
        val events = listOf(
            res(t(d, "10:00"), IG),
            UsageEvent(t(d, "10:30"), EventKind.SHUTDOWN),
            res(t(d, "11:00"), YT),
            // battery died: no shutdown event; last event is the resume at 11:00 + a pause of another app
            pau(t(d, "11:05"), "com.other", "X"),
            UsageEvent(t(d, "13:00"), EventKind.STARTUP),
        )
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "14:00"))
        assertEquals(
            listOf(Session(IG, t(d, "10:00"), t(d, "10:30")), Session(YT, t(d, "11:00"), t(d, "11:05"))),
            r.sessions,
        )
    }

    @Test
    fun eventsAfterWindowEndAreIgnored() {
        val events = listOf(res(t(d, "10:00"), IG), pau(t(d, "12:00"), IG))
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(listOf(Session(IG, t(d, "10:00"), t(d, "11:00"))), r.sessions)
        assertEquals(setOf(IG), r.openAtEnd)
    }

    @Test
    fun splitScreenCountsBothApps() {
        val events = listOf(res(t(d, "10:00"), IG), res(t(d, "10:00"), YT), pau(t(d, "10:10"), IG), pau(t(d, "10:20"), YT))
        val r = SessionBuilder.build(events, t(d, "09:00"), t(d, "11:00"))
        assertEquals(10 * MIN, r.sessions.first { it.packageName == IG }.durationMs)
        assertEquals(20 * MIN, r.sessions.first { it.packageName == YT }.durationMs)
    }
}

class BucketingTest {

    @Test
    fun splitsAtHourBoundaries() {
        val s = Session(IG, t("2026-12-01", "10:50"), t("2026-12-01", "11:10"))
        val b = Bucketing.bucket(listOf(s), 0, Long.MAX_VALUE, Z)
        assertEquals(listOf(10, 11), b.map { it.hour })
        assertEquals(listOf(10 * MIN, 10 * MIN), b.map { it.ms })
    }

    @Test
    fun sessionCrossingMidnightIsSplitByDay() {
        val s = Session(YT, t("2026-12-01", "23:30"), t("2026-12-02", "00:45"))
        val b = Bucketing.bucket(listOf(s), 0, Long.MAX_VALUE, Z)
        assertEquals(2, b.size)
        assertEquals(day("2026-12-01"), b[0].epochDay)
        assertEquals(23, b[0].hour)
        assertEquals(30 * MIN, b[0].ms)
        assertEquals(day("2026-12-02"), b[1].epochDay)
        assertEquals(0, b[1].hour)
        assertEquals(45 * MIN, b[1].ms)
    }

    @Test
    fun clipsToRangeAndSumsSameHour() {
        val s1 = Session(IG, t("2026-12-01", "09:30"), t("2026-12-01", "10:20"))
        val s2 = Session(IG, t("2026-12-01", "10:40"), t("2026-12-01", "10:50"))
        val b = Bucketing.bucket(listOf(s1, s2), t("2026-12-01", "10:00"), t("2026-12-01", "11:00"), Z)
        assertEquals(1, b.size)
        assertEquals(30 * MIN, b.single().ms)
    }
}

/** In-memory BucketStore with the same replace semantics as the Room implementation. */
class FakeStore : BucketStore {
    val rows = java.util.TreeMap<Pair<Long, String>, Long>(compareBy<Pair<Long, String>>({ it.first }, { it.second }))
    var replaceCalls = 0

    override fun replaceRange(from: Long, to: Long, buckets: List<HourBucket>) {
        replaceCalls++
        rows.keys.removeAll { it.first in from until to }
        for (b in buckets) rows[b.hourStart to b.packageName] = b.ms
    }

    fun total(pkg: String) = rows.filterKeys { it.second == pkg }.values.sum()
    fun snapshot() = rows.toMap()
}

class SyncEngineTest {

    private val d1 = "2026-12-01"
    private val d2 = "2026-12-02"
    private val events = listOf(
        res(t(d1, "09:00"), IG), pau(t(d1, "09:25"), IG),
        res(t(d1, "13:50"), YT), pau(t(d1, "14:20"), YT), // crosses the 14:00 sync point
        res(t(d1, "23:40"), YT), screenOff(t(d2, "00:30")), // crosses midnight
        res(t(d2, "10:00"), IG), pau(t(d2, "10:10"), IG),
    )
    private val source = EventSource { from, to -> events.filter { it.time in from until to } }

    private fun engine(store: BucketStore) = SyncEngine(source, store, { Z })

    @Test
    fun backfillThenResyncIsIdempotent() {
        val store = FakeStore()
        val now = t(d2, "12:00")
        val r1 = engine(store).sync(null, now)
        val first = store.snapshot()
        assertEquals(35 * MIN, store.total(IG))
        assertEquals(30 * MIN + 50 * MIN, store.total(YT))
        // Re-process everything again from the very beginning: nothing may be counted twice.
        engine(store).sync(null, now)
        assertEquals(first, store.snapshot())
        // And again from the watermark.
        engine(store).sync(r1.newWatermark, now)
        assertEquals(first, store.snapshot())
    }

    @Test
    fun incrementalSyncsMatchOneBigSync() {
        val big = FakeStore()
        engine(big).sync(null, t(d2, "12:00"))

        val inc = FakeStore()
        var wm: Long? = null
        for (now in listOf(t(d1, "09:10"), t(d1, "14:05"), t(d1, "14:07"), t(d1, "23:59"), t(d2, "00:10"), t(d2, "10:05"), t(d2, "12:00"))) {
            wm = engine(inc).sync(wm, now).newWatermark
        }
        assertEquals(big.snapshot(), inc.snapshot())
    }

    @Test
    fun openSessionIsCountedUpToNowAndReported() {
        val store = FakeStore()
        val r = engine(store).sync(null, t(d1, "14:05"))
        assertEquals(setOf(YT), r.openAtEnd)
        assertEquals(15 * MIN, store.total(YT))
    }

    @Test
    fun watermarkIsStartOfCurrentHour() {
        val r = engine(FakeStore()).sync(null, t(d1, "14:37"))
        assertEquals(t(d1, "14:00"), r.newWatermark)
    }

    @Test
    fun midnightSessionLandsOnBothDays() {
        val store = FakeStore()
        engine(store).sync(null, t(d2, "12:00"))
        val ytD1 = store.rows.filterKeys { it.second == YT && it.first == t(d1, "23:00") }.values.sum()
        val ytD2 = store.rows.filterKeys { it.second == YT && it.first == t(d2, "00:00") }.values.sum()
        assertEquals(20 * MIN, ytD1)
        assertEquals(30 * MIN, ytD2)
    }
}
