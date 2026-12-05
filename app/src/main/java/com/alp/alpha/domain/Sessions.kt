package com.alp.alpha.domain

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Result of turning a stream of usage events into foreground sessions. */
data class SessionResult(
    val sessions: List<Session>,
    /** Packages still in the foreground at the end of the window (counted up to `windowEnd`). */
    val openAtEnd: Set<String>,
)

/**
 * Converts raw usage events into foreground sessions.
 *
 * Rules (each one is unit-tested):
 * - An app is in the foreground while at least one of its activities is resumed. Several
 *   activities of one app (A pauses, B resumes) therefore form one continuous session even if
 *   the events arrive in either order.
 * - PAUSED / STOPPED close that activity. A repeated RESUMED of an already-resumed activity is ignored.
 * - An *unpaired* PAUSED for an app we haven't seen yet in this window means the app was already
 *   in the foreground when the window started: the session runs from `windowStart` — unless the
 *   screen already went off / the device restarted earlier in the window (then it's a late,
 *   meaningless pause and is ignored). Other unpaired pauses are ignored.
 * - SCREEN_OFF and SHUTDOWN close everything at their timestamp. STARTUP closes anything still
 *   open at the time of the last event before boot (the shutdown event may be missing).
 * - Sessions still open at the end are counted up to `windowEnd` (the currently open app counts
 *   up to "now") and reported in [SessionResult.openAtEnd].
 */
object SessionBuilder {

    fun build(events: List<UsageEvent>, windowStart: Long, windowEnd: Long): SessionResult {
        // Stable sort: events with equal timestamps keep the order Android delivered them in.
        val sorted = events.sortedBy { it.time }
        val resumed = HashMap<String, MutableSet<String>>()
        val openSince = HashMap<String, Long>()
        val seen = HashSet<String>()
        var resetSeen = false
        var lastEventTime = windowStart
        val out = ArrayList<Session>()

        fun close(pkg: String, at: Long) {
            val start = openSince.remove(pkg) ?: return
            resumed.remove(pkg)
            if (at > start) out += Session(pkg, start, at)
        }

        fun closeAll(at: Long) {
            for (pkg in openSince.keys.toList()) close(pkg, at)
        }

        for (e in sorted) {
            if (e.time > windowEnd) break
            val t = e.time.coerceAtLeast(windowStart)
            when (e.kind) {
                EventKind.RESUMED -> {
                    val pkg = e.packageName ?: continue
                    seen += pkg
                    val set = resumed.getOrPut(pkg) { HashSet() }
                    if (set.isEmpty()) openSince[pkg] = t
                    set += e.className.orEmpty()
                }

                EventKind.PAUSED, EventKind.STOPPED -> {
                    val pkg = e.packageName ?: continue
                    val set = resumed[pkg]
                    if (!set.isNullOrEmpty()) {
                        set.remove(e.className.orEmpty())
                        if (set.isEmpty()) close(pkg, t)
                    } else if (e.kind == EventKind.PAUSED && pkg !in seen && !resetSeen && t > windowStart) {
                        // Already in the foreground when the window opened.
                        out += Session(pkg, windowStart, t)
                    }
                    seen += pkg
                }

                EventKind.SCREEN_OFF, EventKind.SHUTDOWN -> {
                    closeAll(t)
                    resetSeen = true
                }

                EventKind.STARTUP -> {
                    closeAll(lastEventTime)
                    resetSeen = true
                }

                EventKind.OTHER -> Unit
            }
            lastEventTime = t
        }
        val stillOpen = openSince.keys.toSet()
        closeAll(windowEnd)
        return SessionResult(out.sortedBy { it.start }, stillOpen)
    }
}

/** Splits sessions into per-app, per-local-hour buckets. Midnight is just another hour boundary. */
object Bucketing {

    fun startOfHour(time: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(time).atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli()

    /** Sessions clipped to [from, to), summed per (hour, package). */
    fun bucket(sessions: List<Session>, from: Long, to: Long, zone: ZoneId): List<HourBucket> {
        val acc = LinkedHashMap<Pair<Long, String>, Long>()
        for (s in sessions) {
            var cursor = maxOf(s.start, from)
            val end = minOf(s.end, to)
            while (cursor < end) {
                val hourZdt = Instant.ofEpochMilli(cursor).atZone(zone).truncatedTo(ChronoUnit.HOURS)
                val nextHour = hourZdt.plusHours(1).toInstant().toEpochMilli()
                val segEnd = minOf(end, nextHour)
                val key = hourZdt.toInstant().toEpochMilli() to s.packageName
                acc[key] = (acc[key] ?: 0L) + (segEnd - cursor)
                cursor = segEnd
            }
        }
        return acc.map { (key, ms) ->
            val zdt = Instant.ofEpochMilli(key.first).atZone(zone)
            HourBucket(key.first, key.second, zdt.toLocalDate().toEpochDay(), zdt.hour, ms)
        }.sortedWith(compareBy({ it.hourStart }, { it.packageName }))
    }
}

/** Where raw events come from (UsageStatsManager on a phone, a list in tests). */
fun interface EventSource {
    fun events(from: Long, to: Long): List<UsageEvent>
}

/** Where buckets go. `replaceRange` must delete every bucket with hourStart in [from, to) and insert `buckets`, atomically. */
fun interface BucketStore {
    fun replaceRange(from: Long, to: Long, buckets: List<HourBucket>)
}

data class SyncResult(
    val newWatermark: Long,
    val openAtEnd: Set<String>,
    val windowsProcessed: Int,
    val packagesSeen: Set<String>,
)

/**
 * Incremental, idempotent sync.
 *
 * The watermark is always the start of an hour. Each run recomputes every hour from the
 * watermark up to "now" from raw events and *replaces* those hours in the store, then moves the
 * watermark to the start of the current hour (which is incomplete and recomputed next time).
 * Re-processing any window therefore overwrites rather than adds: it can never double-count.
 *
 * Events are read with a [lookbackMs] margin before each window so sessions that started earlier
 * (e.g. a video opened before the last sync) are seen with their real start and clipped.
 * The first run (no watermark) backfills [backfillDays] in day-sized chunks — as much history
 * as Android still has.
 */
class SyncEngine(
    private val source: EventSource,
    private val store: BucketStore,
    private val zone: () -> ZoneId,
    private val lookbackMs: Long = 12 * HOUR_MS,
    private val backfillDays: Int = 45,
    private val chunkMs: Long = 24 * HOUR_MS,
) {
    fun sync(watermark: Long?, now: Long): SyncResult {
        val z = zone()
        val start = Bucketing.startOfHour(watermark ?: (now - backfillDays * 24 * HOUR_MS), z)
        var from = minOf(start, Bucketing.startOfHour(now, z))
        var openAtEnd = emptySet<String>()
        var windows = 0
        val seen = HashSet<String>()
        while (from < now) {
            val to = minOf(from + chunkMs, now)
            val events = source.events(from - lookbackMs, to)
            val result = SessionBuilder.build(events, from - lookbackMs, to)
            val buckets = Bucketing.bucket(result.sessions, from, to, z)
            store.replaceRange(from, to, buckets)
            buckets.mapTo(seen) { it.packageName }
            openAtEnd = result.openAtEnd
            windows++
            from = to
        }
        return SyncResult(Bucketing.startOfHour(now, z), openAtEnd, windows, seen)
    }

    companion object {
        const val HOUR_MS = 3_600_000L
    }
}
