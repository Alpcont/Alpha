package com.alp.alpha.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** Margin calls at 50 %, 80 % and 100 % of the budget, each at most once per day. */
object MarginCalls {
    val LEVELS = listOf(50, 80, 100)

    fun percent(spentMin: Int, budget: Int): Int = if (budget <= 0) 100 else spentMin * 100 / budget

    /**
     * The level to notify now (the highest newly crossed one; skipped lower levels are not sent
     * separately) and every level that should be marked as handled. Null when nothing is due.
     */
    fun due(spentMin: Int, budget: Int, alreadySent: Set<Int>): Pair<Int, Set<Int>>? {
        val pct = percent(spentMin, budget)
        val crossed = LEVELS.filter { pct >= it }
        val fresh = crossed - alreadySent
        if (fresh.isEmpty()) return null
        return fresh.max() to crossed.toSet()
    }

    /** Minutes of further consumption until the next unsent level, or null if all are sent. */
    fun minutesUntilNext(spentMin: Int, budget: Int, alreadySent: Set<Int>): Int? {
        val next = LEVELS.firstOrNull { it !in alreadySent && percent(spentMin, budget) < it } ?: return null
        val threshold = (budget * next + 99) / 100 // ceil
        return (threshold - spentMin).coerceAtLeast(1)
    }
}

object Schedule {

    /** Next occurrence of [minuteOfDay] strictly after [now]. */
    fun nextDaily(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
        val today = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(minuteOfDay.toLong())
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** Next Sunday [minuteOfDay] strictly after [now]. */
    fun nextSunday(now: ZonedDateTime, minuteOfDay: Int = 20 * 60): ZonedDateTime {
        val sunday = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val candidate = sunday.atStartOfDay(now.zone).plusMinutes(minuteOfDay.toLong())
        return if (candidate.isAfter(now)) candidate else candidate.plusWeeks(1)
    }

    /**
     * Monday of the most recent week whose report is "ready": this week once it's Sunday 20:00
     * or later, otherwise last week.
     */
    fun latestReadyWeek(now: ZonedDateTime, readyMinute: Int = 20 * 60): LocalDate {
        val monday = now.toLocalDate().monday()
        val isReady = now.dayOfWeek == DayOfWeek.SUNDAY && now.hour * 60 + now.minute >= readyMinute
        return if (isReady) monday else monday.minusWeeks(1)
    }
}

object Csv {
    fun escape(cell: Any?): String {
        val s = cell?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    fun table(header: List<String>, rows: List<List<Any?>>): String = buildString {
        append(header.joinToString(",") { escape(it) }).append('\n')
        for (r in rows) append(r.joinToString(",") { escape(it) }).append('\n')
    }
}
