package com.alp.alpha.domain

/**
 * Candlestick maths for daily consumption minutes.
 * A weekly candle: open = first day of the week (Monday), close = last day (Sunday, or today for
 * the running week), high/low = max/min day. Monthly candles work the same way.
 * Colour convention is inverted on purpose: falling screen time (close < open) is GOOD (green).
 */
data class Candle(
    val startDay: Long,
    val endDay: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
) {
    val trend: CandleTrend
        get() = when {
            close < open -> CandleTrend.FALLING
            close > open -> CandleTrend.RISING
            else -> CandleTrend.FLAT
        }
}

/** FALLING = screen time went down over the period (green). RISING = up (red). */
enum class CandleTrend { FALLING, RISING, FLAT }

data class DailyPoint(val epochDay: Long, val value: Double, val ma7: Double?)

object Candles {

    /** Every day from [firstDay] to [lastDay] inclusive; days without data are 0 minutes. */
    fun series(daily: Map<Long, Double>, firstDay: Long, lastDay: Long): List<Pair<Long, Double>> =
        if (lastDay < firstDay) emptyList() else (firstDay..lastDay).map { it to (daily[it] ?: 0.0) }

    fun weekly(daily: Map<Long, Double>, firstDay: Long, lastDay: Long): List<Candle> =
        group(series(daily, firstDay, lastDay)) { it.toDate().monday().toEpochDay() }

    fun monthly(daily: Map<Long, Double>, firstDay: Long, lastDay: Long): List<Candle> =
        group(series(daily, firstDay, lastDay)) { it.toDate().withDayOfMonth(1).toEpochDay() }

    private fun group(points: List<Pair<Long, Double>>, key: (Long) -> Long): List<Candle> {
        val out = ArrayList<Candle>()
        var bucket = ArrayList<Pair<Long, Double>>()
        var currentKey: Long? = null
        fun flush() {
            if (bucket.isEmpty()) return
            out += Candle(
                startDay = bucket.first().first,
                endDay = bucket.last().first,
                open = bucket.first().second,
                high = bucket.maxOf { it.second },
                low = bucket.minOf { it.second },
                close = bucket.last().second,
            )
            bucket = ArrayList()
        }
        for (p in points) {
            val k = key(p.first)
            if (k != currentKey) {
                flush()
                currentKey = k
            }
            bucket += p
        }
        flush()
        return out
    }

    /** Simple moving average; null until [period] values exist. */
    fun movingAverage(values: List<Double>, period: Int = 7): List<Double?> {
        var sum = 0.0
        return values.mapIndexed { i, v ->
            sum += v
            if (i >= period) sum -= values[i - period]
            if (i >= period - 1) sum / period else null
        }
    }

    fun daily(daily: Map<Long, Double>, firstDay: Long, lastDay: Long): List<DailyPoint> {
        val s = series(daily, firstDay, lastDay)
        val ma = movingAverage(s.map { it.second })
        return s.mapIndexed { i, (day, v) -> DailyPoint(day, v, ma[i]) }
    }
}
