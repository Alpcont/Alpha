package com.alp.alpha.domain

import kotlin.math.abs
import kotlin.math.roundToInt

enum class PolicyAction { TIGHTEN, HOLD, LOOSEN }

data class PolicyProposal(val action: PolicyAction, val currentBudget: Int, val proposedBudget: Int)

data class ReportDay(val epochDay: Long, val spentMin: Int, val budget: Int, val hasData: Boolean) {
    val underBudget: Boolean get() = hasData && spentMin <= budget
}

data class AppMinutes(val packageName: String, val minutes: Int)

data class WeeklyReport(
    val weekStart: Long,
    val days: List<ReportDay>,
    val totalMin: Int,
    /** Previous week's total, or null when there's no data for it. */
    val prevTotalMin: Int?,
    val changePct: Double?,
    val daysUnder: Int,
    val best: ReportDay?,
    val worst: ReportDay?,
    val topApps: List<AppMinutes>,
    val afterHoursMin: Int,
    val investedMin: Int,
    val intentionalOpens: Int,
    val avoidedOpens: Int,
    val proposal: PolicyProposal,
    val statement: String,
    /** Days of the week that have data (days before the first data day or after today have none). */
    val dataDays: Int = 7,
) {
    /** Only a full week of data can move policy; partial weeks always hold. */
    val isComplete: Boolean get() = dataDays >= 7
}

/** The policy rule: ≥6/7 days under budget → tighten 5 min; ≤3/7 → loosen 5 min; otherwise hold. */
object Policy {
    const val STEP = 5

    /**
     * Day an accepted proposal takes effect: the Monday after the report's week if accepted on its
     * Sunday (so the closed week keeps its budget), otherwise today.
     */
    fun effectiveDay(weekStart: Long, today: Long): Long = maxOf(today, weekStart + 7)

    fun propose(daysUnder: Int, budget: Int): PolicyProposal = when {
        daysUnder >= 6 -> PolicyProposal(PolicyAction.TIGHTEN, budget, maxOf(Defaults.MIN_BUDGET, budget - STEP))
        daysUnder <= 3 -> PolicyProposal(PolicyAction.LOOSEN, budget, minOf(Defaults.MAX_BUDGET, budget + STEP))
        else -> PolicyProposal(PolicyAction.HOLD, budget, budget)
    }
}

object WeeklyReports {

    /**
     * Builds the report for the Monday-based week starting at [weekStart].
     * Days after [today] or before the first data day have no data and never count as "under budget".
     */
    fun build(
        weekStart: Long,
        totals: Map<Long, DayTotals>,
        budgets: BudgetHistory,
        firstDataDay: Long?,
        today: Long,
        topApps: List<AppMinutes>,
        intentionalOpens: Int,
        avoidedOpens: Int,
    ): WeeklyReport {
        fun hasData(d: Long) = firstDataDay != null && d >= firstDataDay && d <= today
        val days = (weekStart until weekStart + 7).map { d ->
            ReportDay(d, totals[d]?.spentMin ?: 0, budgets.budgetFor(d), hasData(d))
        }
        val withData = days.filter { it.hasData }
        val total = withData.sumOf { it.spentMin }
        val prevDays = (weekStart - 7 until weekStart).filter { hasData(it) }
        val prevTotal = if (prevDays.isEmpty()) null else prevDays.sumOf { totals[it]?.spentMin ?: 0 }
        val change = if (prevTotal == null || prevTotal == 0) null else (total - prevTotal) * 100.0 / prevTotal
        val daysUnder = days.count { it.underBudget }
        val budgetAtClose = budgets.budgetFor(minOf(weekStart + 6, today))
        val proposal = if (withData.size >= 7) {
            Policy.propose(daysUnder, budgetAtClose)
        } else {
            PolicyProposal(PolicyAction.HOLD, budgetAtClose, budgetAtClose)
        }
        val afterHours = withData.sumOf { totals[it.epochDay]?.afterHoursMin ?: 0 }
        val invested = withData.sumOf { totals[it.epochDay]?.investedMin ?: 0 }
        val draft = WeeklyReport(
            weekStart = weekStart,
            days = days,
            totalMin = total,
            prevTotalMin = prevTotal,
            changePct = change,
            daysUnder = daysUnder,
            best = withData.minByOrNull { it.spentMin },
            worst = withData.maxByOrNull { it.spentMin },
            topApps = topApps.sortedByDescending { it.minutes }.take(3),
            afterHoursMin = afterHours,
            investedMin = invested,
            intentionalOpens = intentionalOpens,
            avoidedOpens = avoidedOpens,
            proposal = proposal,
            statement = "",
            dataDays = withData.size,
        )
        return draft.copy(statement = Statement.write(draft))
    }
}

/**
 * Central-bank-style statement built from templates (no network, no AI). Deterministic:
 * the same week always reads the same.
 */
object Statement {

    fun write(r: WeeklyReport): String {
        val seed = abs(r.weekStart.toInt())
        fun pick(options: List<String>) = options[seed % options.size]
        val total = Fmt.minutes(r.totalMin)
        val change = r.changePct

        val s1 = when {
            change == null -> pick(
                listOf(
                    "The Committee's first full reading puts weekly consumption at $total.",
                    "Consumption totalled $total in the first week under observation.",
                ),
            )
            change <= -10 -> {
                val p = abs(change).roundToInt()
                pick(
                    listOf(
                        "Consumption contracted $p% to $total, a clear sign that screen-time disinflation is taking hold.",
                        "Weekly consumption fell $p% to $total, extending the downtrend the Committee had hoped for.",
                        "Spending on attention eased $p% to $total, a welcome cooling in activity.",
                    ),
                )
            }
            change >= 10 -> {
                val p = change.roundToInt()
                pick(
                    listOf(
                        "Consumption expanded $p% to $total, overshooting the Committee's comfort zone.",
                        "Weekly consumption ran $p% hotter at $total, signalling renewed pressure on attention.",
                        "Spending on attention accelerated $p% to $total, an unwelcome rebound.",
                    ),
                )
            }
            else -> pick(
                listOf(
                    "Consumption was broadly stable at $total (${Fmt.pct(change)} on the week).",
                    "Weekly consumption held near $total, little changed from the prior week (${Fmt.pct(change)}).",
                ),
            )
        }

        val ah = r.afterHoursMin
        val afterHours = when {
            ah == 0 -> "after-hours trading was nil"
            ah <= 30 -> "after-hours activity remained contained at ${Fmt.minutes(ah)}"
            else -> "after-hours activity ran elevated at ${Fmt.minutes(ah)}"
        }
        val s2 = "The budget was met on ${r.daysUnder} of 7 days, and $afterHours."

        val p = r.proposal
        val s3 = if (!r.isComplete) {
            "With only ${r.dataDays} of 7 days observed, the Committee holds policy until a full week of data is available."
        } else when (p.action) {
            PolicyAction.TIGHTEN -> pick(
                listOf(
                    "With conditions this firm, the Committee proposes tightening the daily budget by ${Policy.STEP} minutes to ${Fmt.minutes(p.proposedBudget)}.",
                    "Judging the discipline durable, the Committee proposes a ${Policy.STEP}-minute tightening to ${Fmt.minutes(p.proposedBudget)}.",
                ),
            )
            PolicyAction.LOOSEN -> pick(
                listOf(
                    "Given repeated overshoots, the Committee proposes a measured easing of ${Policy.STEP} minutes to ${Fmt.minutes(p.proposedBudget)} to restore credibility.",
                    "To keep the target credible, the Committee proposes loosening the budget by ${Policy.STEP} minutes to ${Fmt.minutes(p.proposedBudget)}.",
                ),
            )
            PolicyAction.HOLD -> pick(
                listOf(
                    "The Committee judges the current stance of ${Fmt.minutes(p.currentBudget)} appropriate and holds the budget steady.",
                    "Policy remains on hold at ${Fmt.minutes(p.currentBudget)} a day while the Committee awaits further data.",
                ),
            )
        }
        return "$s1 $s2 $s3"
    }
}
