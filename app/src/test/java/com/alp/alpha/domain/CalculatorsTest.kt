package com.alp.alpha.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private fun ed(date: String) = LocalDate.parse(date).toEpochDay()
private fun spend(day: Long, min: Int) = DayTotals(day, spendingMs = min * 60_000L)

class MetricsTest {

    private val budgets = BudgetHistory(listOf(BudgetEntry(ed("2026-11-01"), 60)))

    @Test
    fun alphaIsBudgetMinusConsumption() {
        assertEquals(18, Metrics.alpha(42, 60))
        assertEquals(-7, Metrics.alpha(67, 60))
        assertEquals("+18m", Fmt.signed(18))
        assertEquals("−7m", Fmt.signed(-7))
    }

    @Test
    fun budgetHistoryUsesBudgetInForceThatDay() {
        val h = BudgetHistory(listOf(BudgetEntry(ed("2026-11-10"), 60), BudgetEntry(ed("2026-11-20"), 55)))
        assertEquals(60, h.budgetFor(ed("2026-11-01"))) // before first entry → first entry
        assertEquals(60, h.budgetFor(ed("2026-11-19")))
        assertEquals(55, h.budgetFor(ed("2026-11-20")))
        assertEquals(Defaults.BUDGET_MIN, BudgetHistory(emptyList()).budgetFor(0))
    }

    @Test
    fun streakCountsClosedDaysUnderBudget() {
        val today = ed("2026-12-05")
        val totals = mapOf(
            today - 5 to spend(today - 5, 90), // over → stops here
            today - 4 to spend(today - 4, 40),
            today - 3 to spend(today - 3, 60), // exactly on budget counts as under
            today - 2 to spend(today - 2, 10),
            today - 1 to spend(today - 1, 59),
            today to spend(today, 20),
        )
        assertEquals(4, Metrics.streak(totals, budgets, today, today - 10))
    }

    @Test
    fun streakBreaksWhenTodayIsOverBudget() {
        val today = ed("2026-12-05")
        val totals = mapOf(today - 1 to spend(today - 1, 10), today to spend(today, 61))
        assertEquals(0, Metrics.streak(totals, budgets, today, today - 3))
    }

    @Test
    fun streakStopsAtFirstDataDayAndHandlesNoData() {
        val today = ed("2026-12-05")
        assertEquals(2, Metrics.streak(emptyMap(), budgets, today, today - 2))
        assertEquals(0, Metrics.streak(emptyMap(), budgets, today, null))
    }

    @Test
    fun weekToDateAlphaSumsMondayThroughToday() {
        val today = ed("2026-12-03") // Thursday
        assertEquals(DayOfWeek.THURSDAY, LocalDate.ofEpochDay(today).dayOfWeek)
        val monday = ed("2026-11-30")
        val totals = mapOf(
            monday - 1 to spend(monday - 1, 500), // Sunday of last week: ignored
            monday to spend(monday, 50), // +10
            monday + 1 to spend(monday + 1, 70), // −10
            monday + 2 to spend(monday + 2, 30), // +30
            today to spend(today, 45), // +15
        )
        assertEquals(45, Metrics.weekToDateAlpha(totals, budgets, today, monday - 30))
        // Data only from Wednesday: Mon/Tue are skipped.
        assertEquals(45, Metrics.weekToDateAlpha(totals, budgets, today, monday + 2))
    }

    @Test
    fun dayTotalsSplitClassesAndAfterHours() {
        val w = AfterHoursWindow(0, 6)
        val d = ed("2026-12-01")
        val rows = listOf(
            ClassHour(d, 1, AppClass.SPENDING, 20 * 60_000L),
            ClassHour(d, 2, AppClass.INVESTING, 10 * 60_000L),
            ClassHour(d, 3, AppClass.NEUTRAL, 15 * 60_000L), // neutral is never counted
            ClassHour(d, 14, AppClass.SPENDING, 30 * 60_000L),
        )
        val t = Metrics.dayTotals(rows, w).getValue(d)
        assertEquals(50, t.spentMin)
        assertEquals(10, t.investedMin)
        assertEquals(30, t.afterHoursMin)
    }

    @Test
    fun afterHoursWindowWrapsMidnight() {
        val w = AfterHoursWindow(22, 6)
        assertTrue(w.contains(23))
        assertTrue(w.contains(0))
        assertTrue(w.contains(5))
        assertFalse(w.contains(6))
        assertFalse(w.contains(12))
        assertTrue(AfterHoursWindow(0, 6).contains(0))
        assertFalse(AfterHoursWindow(0, 6).contains(6))
        assertFalse(AfterHoursWindow(3, 3).contains(3))
    }

    @Test
    fun topMoversCompareWithSevenDayAverage() {
        val today = ed("2026-12-05")
        val ig = "ig"
        val yt = "yt"
        val history = mapOf(
            ig to (1..7).associate { (today - it) to 20 * 60_000L }, // avg 20
            yt to mapOf(today - 1 to 70 * 60_000L), // avg 10
        )
        val movers = Metrics.topMovers(mapOf(ig to 30 * 60_000L, yt to 5 * 60_000L, "new" to 12 * 60_000L), history, today, today - 30)
        assertEquals(listOf(ig, "new", yt), movers.map { it.packageName })
        assertEquals(50.0, movers[0].changePct!!, 0.01)
        assertNull(movers[1].changePct) // no history → "new"
        assertEquals(-50.0, movers[2].changePct!!, 0.01)
    }

    @Test
    fun budgetSuggestionIsTenPercentBelowAverageRoundedToFive() {
        assertEquals(80, Metrics.suggestBudget(90.0)) // 81 → 80
        assertEquals(40, Metrics.suggestBudget(47.0)) // 42.3 → 40
        assertEquals(Defaults.MIN_BUDGET, Metrics.suggestBudget(2.0))
        assertEquals(Defaults.BUDGET_MIN, Metrics.suggestBudget(0.0))
        assertEquals(Defaults.MAX_BUDGET, Metrics.suggestBudget(5000.0))
    }

    @Test
    fun averageSpentUsesClosedDaysWithData() {
        val today = ed("2026-12-05")
        val totals = mapOf(today - 1 to spend(today - 1, 60), today - 2 to spend(today - 2, 30), today to spend(today, 500))
        assertEquals(45.0, Metrics.averageSpent(totals, today, today - 2), 1e-9)
        assertEquals(90.0 / 7, Metrics.averageSpent(totals, today, today - 30), 1e-9)
        assertEquals(0.0, Metrics.averageSpent(totals, today, null), 1e-9)
    }

    @Test
    fun formatting() {
        assertEquals("47m", Fmt.minutes(47))
        assertEquals("1h 05m", Fmt.minutes(65))
        assertEquals("−1h 05m", Fmt.minutes(-65))
        assertEquals("23:00", Fmt.hm(23 * 60))
        assertEquals("+12%", Fmt.pct(12.4))
        assertEquals("−8%", Fmt.pct(-8.0))
        assertEquals(0, msToMinutes(29_999))
        assertEquals(1, msToMinutes(30_000))
    }
}

class OpportunityCostTest {
    @Test
    fun specExample() {
        assertEquals(
            "47m = 1.9 Pomodoros · 31 book pages · 0.8 gym sessions",
            OpportunityCost.line(47, Defaults.OPP_UNITS),
        )
    }

    @Test
    fun valuesAndEdgeCases() {
        assertEquals(1.88, OpportunityCost.value(47, OppUnit("Pomodoros", 25.0)), 1e-9)
        assertEquals("10", OpportunityCost.format(9.96))
        assertEquals("9.9", OpportunityCost.format(9.94))
        assertEquals("0.0", OpportunityCost.format(0.0))
        assertEquals("120", OpportunityCost.format(120.4))
        // A broken unit (0 minutes) is skipped instead of dividing by zero.
        assertEquals("30m = 1.2 Pomodoros", OpportunityCost.line(30, listOf(OppUnit("bad", 0.0), OppUnit("Pomodoros", 25.0))))
        assertEquals("1h 15m = 1.0 ECON lectures", OpportunityCost.line(75, listOf(OppUnit("ECON lectures", 75.0))))
    }
}

class CandlesTest {

    private val monday = ed("2026-11-23")

    @Test
    fun weeklyCandleOhlc() {
        // Week 1 Mon..Sun: 60, 80, 30, 50, 90, 40, 45 → O 60, H 90, L 30, C 45 → falling (green)
        // Week 2 Mon..Wed (running week): 20, 70, 50 → O 20, H 70, L 20, C 50 → rising (red)
        val values = listOf(60, 80, 30, 50, 90, 40, 45, 20, 70, 50)
        val daily = values.mapIndexed { i, v -> (monday + i) to v.toDouble() }.toMap()
        val c = Candles.weekly(daily, monday, monday + 9)
        assertEquals(2, c.size)
        assertEquals(Candle(monday, monday + 6, 60.0, 90.0, 30.0, 45.0), c[0])
        assertEquals(CandleTrend.FALLING, c[0].trend)
        assertEquals(Candle(monday + 7, monday + 9, 20.0, 70.0, 20.0, 50.0), c[1])
        assertEquals(CandleTrend.RISING, c[1].trend)
    }

    @Test
    fun partialFirstWeekStartsAtFirstDataDay() {
        val thursday = monday + 3
        val daily = mapOf(thursday to 10.0, thursday + 1 to 30.0, thursday + 2 to 5.0, thursday + 3 to 10.0)
        val c = Candles.weekly(daily, thursday, thursday + 3)
        assertEquals(1, c.size)
        assertEquals(Candle(thursday, thursday + 3, 10.0, 30.0, 5.0, 10.0), c[0])
        assertEquals(CandleTrend.FLAT, c[0].trend)
    }

    @Test
    fun missingDaysCountAsZero() {
        val c = Candles.weekly(mapOf(monday to 40.0, monday + 6 to 30.0), monday, monday + 6)
        assertEquals(0.0, c.single().low, 0.0)
    }

    @Test
    fun monthlyCandles() {
        val first = ed("2026-10-30")
        val daily = mapOf(
            ed("2026-10-30") to 100.0, ed("2026-10-31") to 80.0,
            ed("2026-11-01") to 50.0, ed("2026-11-15") to 120.0, ed("2026-11-30") to 40.0,
            ed("2026-12-01") to 30.0,
        )
        val c = Candles.monthly(daily, first, ed("2026-12-01"))
        assertEquals(3, c.size)
        assertEquals(Candle(first, ed("2026-10-31"), 100.0, 100.0, 80.0, 80.0), c[0])
        assertEquals(50.0, c[1].open, 0.0)
        assertEquals(120.0, c[1].high, 0.0)
        assertEquals(0.0, c[1].low, 0.0) // days without data in November
        assertEquals(40.0, c[1].close, 0.0)
        assertEquals(ed("2026-12-01"), c[2].startDay)
    }

    @Test
    fun movingAverageNeedsSevenValues() {
        val ma = Candles.movingAverage(listOf(7.0, 7.0, 7.0, 7.0, 7.0, 7.0, 14.0, 0.0))
        assertNull(ma[5])
        assertEquals(8.0, ma[6]!!, 1e-9)
        assertEquals(7.0, ma[7]!!, 1e-9)
    }
}

class TimeCapitalTest {

    @Test
    fun depositsWithdrawalsAndFloor() {
        val l = TimeCapital.ledger(listOf(1L to 20, 2L to -5, 3L to -100, 4L to 10), 0.0)
        assertEquals(listOf(20.0, 15.0, 0.0, 10.0), l.map { it.balance })
    }

    @Test
    fun compoundsBeforeTodaysAlpha() {
        val l = TimeCapital.ledger(listOf(1L to 100, 2L to 0, 3L to 10), 1.0)
        assertEquals(100.0, l[0].balance, 1e-9)
        assertEquals(101.0, l[1].balance, 1e-9)
        assertEquals(112.01, l[2].balance, 1e-9)
    }

    @Test
    fun yearMultipleIsAbout37_8() {
        assertEquals(37.78, TimeCapital.yearMultiple(1.0), 0.01)
        assertEquals(1.0, TimeCapital.yearMultiple(0.0), 1e-9)
    }

    @Test
    fun milestones() {
        assertEquals(60, TimeCapital.newMilestone(75.0, 0))
        assertNull(TimeCapital.newMilestone(75.0, 60))
        assertEquals(1440, TimeCapital.newMilestone(1500.0, 60)) // jumps straight to the highest
        assertEquals(600, TimeCapital.nextMilestone(75.0))
        assertNull(TimeCapital.nextMilestone(7000.0))
        assertEquals("24h", TimeCapital.milestoneLabel(1440))
    }
}

class PolicyTest {

    @Test
    fun ruleBoundaries() {
        assertEquals(PolicyAction.TIGHTEN, Policy.propose(7, 60).action)
        assertEquals(55, Policy.propose(6, 60).proposedBudget)
        assertEquals(PolicyAction.HOLD, Policy.propose(5, 60).action)
        assertEquals(PolicyAction.HOLD, Policy.propose(4, 60).action)
        assertEquals(60, Policy.propose(4, 60).proposedBudget)
        assertEquals(PolicyAction.LOOSEN, Policy.propose(3, 60).action)
        assertEquals(65, Policy.propose(0, 60).proposedBudget)
        assertEquals(Defaults.MIN_BUDGET, Policy.propose(7, 5).proposedBudget) // never below the floor
    }

    @Test
    fun acceptedPolicyTakesEffectAfterTheReportWeek() {
        val monday = ed("2026-11-30")
        assertEquals(monday + 7, Policy.effectiveDay(monday, monday + 6)) // accepted on Sunday → Monday
        assertEquals(monday + 9, Policy.effectiveDay(monday, monday + 9)) // accepted later → today
    }

    @Test
    fun weeklyReport() {
        val monday = ed("2026-11-30")
        val budgets = BudgetHistory(listOf(BudgetEntry(monday - 30, 60)))
        val spent = listOf(50, 40, 70, 30, 20, 60, 55) // 6 of 7 under (70 is over)
        val totals = HashMap<Long, DayTotals>()
        spent.forEachIndexed { i, m -> totals[monday + i] = DayTotals(monday + i, spendingMs = m * 60_000L, investingMs = 10 * 60_000L, afterHoursMs = 5 * 60_000L) }
        (1..7).forEach { totals[monday - it] = spend(monday - it, 50) } // last week 350
        val r = WeeklyReports.build(
            monday, totals, budgets, monday - 30, monday + 6,
            listOf(AppMinutes("a", 10), AppMinutes("b", 200), AppMinutes("c", 30), AppMinutes("d", 5)), 3, 9,
        )
        assertEquals(325, r.totalMin)
        assertEquals(350, r.prevTotalMin)
        assertEquals(-7.14, r.changePct!!, 0.01)
        assertEquals(6, r.daysUnder)
        assertEquals(monday + 4, r.best!!.epochDay)
        assertEquals(monday + 2, r.worst!!.epochDay)
        assertEquals(listOf("b", "c", "a"), r.topApps.map { it.packageName })
        assertEquals(35, r.afterHoursMin)
        assertEquals(70, r.investedMin)
        assertEquals(PolicyAction.TIGHTEN, r.proposal.action)
        assertEquals(55, r.proposal.proposedBudget)
        assertTrue(r.statement.contains("5h 25m"))
        assertTrue(r.statement.contains("6 of 7 days"))
        assertTrue(r.statement.contains("55m"))
        assertTrue(r.statement.split(". ").size in 2..4)
    }

    @Test
    fun daysWithoutDataNeverCountAsUnderBudget() {
        val monday = ed("2026-11-30")
        val budgets = BudgetHistory(listOf(BudgetEntry(monday, 60)))
        // Report built on Wednesday: Thu–Sun have no data yet.
        val r = WeeklyReports.build(monday, emptyMap(), budgets, monday, monday + 2, emptyList(), 0, 0)
        assertEquals(3, r.daysUnder)
        assertNull(r.prevTotalMin)
        assertFalse(r.isComplete)
        assertEquals(3, r.dataDays)
        // A partial week never moves policy.
        assertEquals(PolicyAction.HOLD, r.proposal.action)
        assertTrue(r.statement.contains("3 of 7 days observed"))
    }
}

class FrictionTest {

    @Test
    fun passExpires() {
        var now = 1_000_000L
        val passes = PassBook { now }
        passes.grant("ig", 10)
        assertTrue(passes.isActive("ig"))
        assertFalse(passes.isActive("yt"))
        now += 9 * 60_000L + 59_000L
        assertTrue(passes.isActive("ig"))
        now += 1_000L
        assertFalse(passes.isActive("ig"))
        assertNull(passes.expiresAt("ig"))
    }

    @Test
    fun gatekeeperNeverLoops() {
        var now = 0L
        val gate = Gatekeeper({ now })
        val never = setOf("launcher", "com.alp.alpha")
        assertFalse(gate.shouldPause("launcher", AppClass.SPENDING, never, false))
        assertFalse(gate.shouldPause("com.alp.alpha", AppClass.SPENDING, never, false))
        assertFalse(gate.shouldPause("maps", AppClass.NEUTRAL, never, false))
        assertFalse(gate.shouldPause("ig", AppClass.SPENDING, never, passActive = true))
        assertTrue(gate.shouldPause("ig", AppClass.SPENDING, never, false))
        now += 500 // a dialog inside Instagram right after: debounced
        assertFalse(gate.shouldPause("ig", AppClass.SPENDING, never, false))
        now += 5_000
        gate.touch("ig") // pause screen just closed with "Close app"
        now += 300
        assertFalse(gate.shouldPause("ig", AppClass.SPENDING, never, false))
        now += 5_000 // user really reopens Instagram later
        assertTrue(gate.shouldPause("ig", AppClass.SPENDING, never, false))
    }

    @Test
    fun pauseModesAndCountdowns() {
        assertEquals(PauseMode.NORMAL, Friction.mode(30, 60, false))
        assertEquals(PauseMode.MARGIN_CALL, Friction.mode(60, 60, false))
        assertEquals(PauseMode.AFTER_HOURS, Friction.mode(90, 60, true))
        assertEquals(5, Friction.countdownSeconds(PauseMode.NORMAL, 5))
        assertEquals(15, Friction.countdownSeconds(PauseMode.MARGIN_CALL, 5))
        assertEquals(20, Friction.countdownSeconds(PauseMode.AFTER_HOURS, 5))
        assertEquals(30, Friction.countdownSeconds(PauseMode.MARGIN_CALL, 30))
    }

    @Test
    fun habitLinesAreOriginalAndPlentiful() {
        assertTrue(HabitLines.LINES.size >= 30)
        assertEquals(HabitLines.LINES.size, HabitLines.LINES.toSet().size)
        assertTrue(HabitLines.pick(-3).isNotEmpty())
    }
}

class ScheduleTest {
    private val z = ZoneId.of("Europe/Istanbul")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(z)

    @Test
    fun nextDailyAndSunday() {
        assertEquals(at("2026-12-03T23:00"), Schedule.nextDaily(at("2026-12-03T22:59"), 23 * 60))
        assertEquals(at("2026-12-04T23:00"), Schedule.nextDaily(at("2026-12-03T23:00"), 23 * 60))
        assertEquals(at("2026-12-06T20:00"), Schedule.nextSunday(at("2026-12-03T10:00")))
        assertEquals(at("2026-12-13T20:00"), Schedule.nextSunday(at("2026-12-06T20:00")))
    }

    @Test
    fun latestReadyWeek() {
        assertEquals(LocalDate.parse("2026-11-23"), Schedule.latestReadyWeek(at("2026-12-06T19:59")))
        assertEquals(LocalDate.parse("2026-11-30"), Schedule.latestReadyWeek(at("2026-12-06T20:00")))
        assertEquals(LocalDate.parse("2026-11-30"), Schedule.latestReadyWeek(at("2026-12-07T08:00")))
    }

    @Test
    fun marginCallsOncePerLevel() {
        assertNull(MarginCalls.due(29, 60, emptySet()))
        assertEquals(50 to setOf(50), MarginCalls.due(30, 60, emptySet()))
        assertNull(MarginCalls.due(40, 60, setOf(50)))
        // Jumped from below 50 % straight past 80 %: only the 80 % call is sent, both are marked.
        assertEquals(80 to setOf(50, 80), MarginCalls.due(50, 60, emptySet()))
        assertEquals(100 to setOf(50, 80, 100), MarginCalls.due(75, 60, setOf(50, 80)))
        assertNull(MarginCalls.due(90, 60, setOf(50, 80, 100)))
        assertEquals(18, MarginCalls.minutesUntilNext(30, 60, setOf(50)))
        assertEquals(12, MarginCalls.minutesUntilNext(48, 60, setOf(50, 80)))
        assertNull(MarginCalls.minutesUntilNext(48, 60, setOf(50, 80, 100)))
    }

    @Test
    fun csvEscaping() {
        assertEquals("a,\"b,c\",\"say \"\"hi\"\"\"\n", Csv.table(listOf("a", "b,c", "say \"hi\""), emptyList()))
    }
}

class ClassifierTest {
    @Test
    fun defaults() {
        assertEquals(AppClass.SPENDING, Classifier.classify("com.instagram.android", false))
        assertEquals(AppClass.SPENDING, Classifier.classify("com.some.puzzle", isGame = true))
        assertEquals(AppClass.INVESTING, Classifier.classify("com.samsung.android.app.notes", false))
        assertEquals(AppClass.INVESTING, Classifier.classify("com.alp.walkbreak", false))
        assertEquals(AppClass.NEUTRAL, Classifier.classify("com.alp.alpha", false))
        assertEquals(AppClass.NEUTRAL, Classifier.classify("com.whatsapp", false))
        assertEquals(AppClass.SPENDING, AppClass.NEUTRAL.next())
        assertEquals(AppClass.INVESTING, AppClass.SPENDING.next())
        assertEquals(AppClass.NEUTRAL, AppClass.INVESTING.next())
    }
}
