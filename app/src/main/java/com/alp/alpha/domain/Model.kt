package com.alp.alpha.domain

/**
 * Pure-Kotlin domain model. Nothing in the `domain` package may import `android.*`,
 * so every calculator here runs (and is unit-tested) on a plain JVM.
 */

/** How an app's minutes count. Glossary: consumption = spending, investment = investing. */
enum class AppClass {
    SPENDING, INVESTING, NEUTRAL;

    /** One tap cycles Neutral → Spending → Investing → Neutral. */
    fun next(): AppClass = when (this) {
        NEUTRAL -> SPENDING
        SPENDING -> INVESTING
        INVESTING -> NEUTRAL
    }

    val label: String
        get() = when (this) {
            SPENDING -> "Spending"
            INVESTING -> "Investing"
            NEUTRAL -> "Neutral"
        }

    companion object {
        fun parse(s: String?): AppClass = entries.firstOrNull { it.name == s } ?: NEUTRAL
    }
}

/** Platform-independent view of a `UsageEvents.Event`. */
enum class EventKind {
    /** ACTIVITY_RESUMED (API 29+) / MOVE_TO_FOREGROUND (same constant, 1). */
    RESUMED,

    /** ACTIVITY_PAUSED (API 29+) / MOVE_TO_BACKGROUND (same constant, 2). */
    PAUSED,

    /** ACTIVITY_STOPPED (API 29+). Treated like a pause of that activity. */
    STOPPED,

    /** SCREEN_NON_INTERACTIVE: closes every open session. */
    SCREEN_OFF,

    /** DEVICE_SHUTDOWN: closes every open session. */
    SHUTDOWN,

    /** DEVICE_STARTUP: anything still "open" is stale; closed at the last event before boot. */
    STARTUP,

    OTHER,
}

data class UsageEvent(
    val time: Long,
    val kind: EventKind,
    val packageName: String? = null,
    val className: String? = null,
)

/** A continuous foreground interval of one app, [start, end) in epoch millis. */
data class Session(val packageName: String, val start: Long, val end: Long) {
    val durationMs: Long get() = end - start
}

/** Foreground time of one app inside one local clock hour. */
data class HourBucket(
    val hourStart: Long,
    val packageName: String,
    val epochDay: Long,
    val hour: Int,
    val ms: Long,
)

/** Aggregated foreground time of one class in one local hour (all apps summed). */
data class ClassHour(val epochDay: Long, val hour: Int, val appClass: AppClass, val ms: Long)

/** One "thing I care about" used to translate minutes, e.g. Pomodoro = 25 min. */
data class OppUnit(val name: String, val minutes: Double)

object Defaults {
    const val BUDGET_MIN = 60
    const val MIN_BUDGET = 5
    const val MAX_BUDGET = 720
    const val AFTER_HOURS_START = 0
    const val AFTER_HOURS_END = 6
    const val CLOSING_BELL_MINUTE = 23 * 60
    const val PAUSE_SECONDS = 5
    const val PASS_MINUTES = 10
    const val CAPITAL_RATE_PCT = 1.0

    val OPP_UNITS = listOf(
        OppUnit("Pomodoros", 25.0),
        OppUnit("book pages", 1.5),
        OppUnit("gym sessions", 60.0),
        OppUnit("ECON lectures", 75.0),
    )
}
