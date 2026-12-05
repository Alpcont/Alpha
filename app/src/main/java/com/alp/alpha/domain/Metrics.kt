package com.alp.alpha.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Milliseconds → whole minutes, rounded to the nearest minute. */
fun msToMinutes(ms: Long): Int = ((ms + 30_000L) / 60_000L).toInt()

fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun Long.toDate(): LocalDate = LocalDate.ofEpochDay(this)

/** After-hours window in whole local hours, [startHour, endHour); wraps past midnight if start > end. */
data class AfterHoursWindow(val startHour: Int, val endHour: Int) {
    fun contains(hour: Int): Boolean = when {
        startHour == endHour -> false
        startHour < endHour -> hour in startHour until endHour
        else -> hour >= startHour || hour < endHour
    }

    val label: String get() = "${Fmt.hm(startHour * 60)}–${Fmt.hm(endHour * 60)}"
}

data class BudgetEntry(val effectiveDay: Long, val minutes: Int)

/** Budget in force on a given day: the latest change effective on/before it (the first one for older days). */
class BudgetHistory(entries: List<BudgetEntry>) {
    private val sorted = entries.sortedBy { it.effectiveDay }

    fun budgetFor(day: Long): Int {
        if (sorted.isEmpty()) return Defaults.BUDGET_MIN
        var result = sorted.first().minutes
        for (e in sorted) {
            if (e.effectiveDay <= day) result = e.minutes else break
        }
        return result
    }
}

/** One day's totals per class. After-hours = counted usage (spending + investing) inside the after-hours window. */
data class DayTotals(
    val epochDay: Long,
    val spendingMs: Long = 0,
    val investingMs: Long = 0,
    val neutralMs: Long = 0,
    val afterHoursMs: Long = 0,
) {
    val spentMin: Int get() = msToMinutes(spendingMs)
    val investedMin: Int get() = msToMinutes(investingMs)
    val afterHoursMin: Int get() = msToMinutes(afterHoursMs)
}

data class Mover(
    val packageName: String,
    val todayMin: Int,
    val avgMin: Double,
    /** % change of today vs the 7-day average; null when there is no history ("new"). */
    val changePct: Double?,
)

object Metrics {

    /** Starting budget: ~10 % below the recent average, rounded to 5 minutes, within the allowed range. */
    fun suggestBudget(avgSpentMin: Double): Int {
        if (avgSpentMin <= 0.0) return Defaults.BUDGET_MIN
        val raw = ((avgSpentMin * 0.9) / 5.0).roundToInt() * 5
        return raw.coerceIn(Defaults.MIN_BUDGET, Defaults.MAX_BUDGET)
    }

    /** Average daily consumption over the last [n] closed days that have data (0 if none). */
    fun averageSpent(totals: Map<Long, DayTotals>, today: Long, firstDataDay: Long?, n: Int = 7): Double {
        if (firstDataDay == null) return 0.0
        val days = ((today - n)..(today - 1)).filter { it >= firstDataDay }
        if (days.isEmpty()) return 0.0
        return days.sumOf { totals[it]?.spentMin ?: 0 }.toDouble() / days.size
    }

    fun dayTotals(rows: List<ClassHour>, window: AfterHoursWindow): Map<Long, DayTotals> {
        val map = HashMap<Long, DayTotals>()
        for (r in rows) {
            val d = map[r.epochDay] ?: DayTotals(r.epochDay)
            val ah = if (r.appClass != AppClass.NEUTRAL && window.contains(r.hour)) r.ms else 0L
            map[r.epochDay] = when (r.appClass) {
                AppClass.SPENDING -> d.copy(spendingMs = d.spendingMs + r.ms, afterHoursMs = d.afterHoursMs + ah)
                AppClass.INVESTING -> d.copy(investingMs = d.investingMs + r.ms, afterHoursMs = d.afterHoursMs + ah)
                AppClass.NEUTRAL -> d.copy(neutralMs = d.neutralMs + r.ms)
            }
        }
        return map
    }

    /** Alpha = budget − consumption, in minutes. Positive is good. */
    fun alpha(spentMin: Int, budget: Int): Int = budget - spentMin

    fun alphaFor(day: Long, totals: Map<Long, DayTotals>, budgets: BudgetHistory): Int =
        alpha(totals[day]?.spentMin ?: 0, budgets.budgetFor(day))

    /**
     * Under-budget streak in days: consecutive closed days (yesterday backwards) with
     * consumption ≤ budget. Today is "in progress" and doesn't add a day, but going over budget
     * today breaks the streak immediately (0).
     */
    fun streak(totals: Map<Long, DayTotals>, budgets: BudgetHistory, today: Long, firstDataDay: Long?): Int {
        if (firstDataDay == null) return 0
        if ((totals[today]?.spentMin ?: 0) > budgets.budgetFor(today)) return 0
        var n = 0
        var d = today - 1
        while (d >= firstDataDay) {
            if ((totals[d]?.spentMin ?: 0) <= budgets.budgetFor(d)) n++ else break
            d--
        }
        return n
    }

    /** Sum of daily alpha from Monday through today (days before the first data day are skipped). */
    fun weekToDateAlpha(totals: Map<Long, DayTotals>, budgets: BudgetHistory, today: Long, firstDataDay: Long?): Int {
        if (firstDataDay == null) return 0
        val monday = today.toDate().monday().toEpochDay()
        return (maxOf(monday, firstDataDay)..today).sumOf { alphaFor(it, totals, budgets) }
    }

    /**
     * Today's top consumption apps with ↑/↓ % vs their own average of the previous 7 days
     * (fewer days if history is shorter).
     * @param history package → (epochDay → ms) for spending apps.
     */
    fun topMovers(
        todayMs: Map<String, Long>,
        history: Map<String, Map<Long, Long>>,
        today: Long,
        firstDataDay: Long?,
        limit: Int = 5,
    ): List<Mover> {
        val first = firstDataDay ?: today
        val days = ((today - 7)..(today - 1)).filter { it >= first }
        return todayMs.filter { msToMinutes(it.value) >= 1 }
            .map { (pkg, ms) ->
                val todayMin = msToMinutes(ms)
                val avg = if (days.isEmpty()) 0.0 else {
                    val perDay = history[pkg].orEmpty()
                    days.sumOf { perDay[it] ?: 0L } / 60_000.0 / days.size
                }
                val change = if (avg < 0.5) null else (todayMin - avg) / avg * 100.0
                Mover(pkg, todayMin, avg, change)
            }
            .sortedByDescending { it.todayMin }
            .take(limit)
    }
}

/** "47m = 1.9 Pomodoros · 31 book pages · 0.8 gym sessions" */
object OpportunityCost {
    fun value(minutes: Int, unit: OppUnit): Double = if (unit.minutes <= 0) 0.0 else minutes / unit.minutes

    /** One decimal under 10, whole numbers from 10 up. */
    fun format(value: Double): String =
        if (value < 9.95) String.format(Locale.US, "%.1f", value) else value.roundToInt().toString()

    fun parts(minutes: Int, units: List<OppUnit>, max: Int = 3): List<String> =
        units.filter { it.minutes > 0 }.take(max).map { "${format(value(minutes, it))} ${it.name}" }

    fun line(minutes: Int, units: List<OppUnit>, max: Int = 3): String {
        val p = parts(minutes, units, max)
        return if (p.isEmpty()) Fmt.minutes(minutes) else "${Fmt.minutes(minutes)} = ${p.joinToString(" · ")}"
    }
}

/** Formatting shared by UI, notifications and widgets (24-hour clock, English). */
object Fmt {
    const val MINUS = "−"

    fun minutes(m: Int): String {
        val v = abs(m)
        val sign = if (m < 0) MINUS else ""
        return if (v < 60) "$sign${v}m" else "$sign${v / 60}h ${(v % 60).toString().padStart(2, '0')}m"
    }

    fun minutes(m: Double): String = minutes(m.roundToInt())

    /** "+18m" / "−7m" */
    fun signed(m: Int): String = if (m >= 0) "+${minutes(m)}" else "$MINUS${minutes(-m)}"

    fun hm(minuteOfDay: Int): String =
        "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"

    fun pct(p: Double): String {
        val r = p.roundToInt()
        return when {
            r > 0 -> "+$r%"
            r < 0 -> "$MINUS${-r}%"
            else -> "0%"
        }
    }

    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val shortFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val monthFmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

    fun day(epochDay: Long): String = dayFmt.format(epochDay.toDate())
    fun shortDay(epochDay: Long): String = shortFmt.format(epochDay.toDate())
    fun month(epochDay: Long): String = monthFmt.format(epochDay.toDate())
    fun weekRange(monday: Long): String = "${shortDay(monday)} – ${shortDay(monday + 6)}"
}
