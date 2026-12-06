package com.alp.alpha.domain

import kotlin.math.pow

data class CapitalPoint(val epochDay: Long, val alpha: Int, val balance: Double)

/**
 * Time Capital — a motivational metric, not real time.
 * Each closed day: the balance first compounds at the daily rate, then that day's alpha is
 * deposited (positive) or withdrawn (negative). The balance never goes below 0.
 */
object TimeCapital {

    val MILESTONES = listOf(60, 600, 1440, 6000) // 1h, 10h, 24h, 100h

    fun step(balance: Double, alpha: Int, ratePct: Double): Double =
        maxOf(0.0, balance * (1.0 + ratePct / 100.0) + alpha)

    /** @param days closed days in order with their alpha. */
    fun ledger(days: List<Pair<Long, Int>>, ratePct: Double): List<CapitalPoint> {
        var balance = 0.0
        return days.map { (day, alpha) ->
            balance = step(balance, alpha, ratePct)
            CapitalPoint(day, alpha, balance)
        }
    }

    fun milestoneLabel(minutes: Int): String = "${minutes / 60}h"

    /** Highest milestone reached that is above the last one already celebrated, or null. */
    fun newMilestone(balance: Double, lastCelebrated: Int): Int? =
        MILESTONES.filter { it > lastCelebrated && balance >= it }.maxOrNull()

    fun nextMilestone(balance: Double): Int? = MILESTONES.firstOrNull { balance < it }

    /** "1% better every day → ~37.8× in a year." */
    fun yearMultiple(ratePct: Double): Double = (1.0 + ratePct / 100.0).pow(365)
}
