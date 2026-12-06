package com.alp.alpha.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alp.alpha.domain.AfterHoursWindow
import com.alp.alpha.domain.Defaults
import com.alp.alpha.domain.OppUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "alpha_settings")

/** Everything the user can change in Settings (budget lives in Room: it has history). */
data class Settings(
    val onboardingDone: Boolean = false,
    val installDay: Long? = null,
    val afterHoursStart: Int = Defaults.AFTER_HOURS_START,
    val afterHoursEnd: Int = Defaults.AFTER_HOURS_END,
    val closingBellMinute: Int = Defaults.CLOSING_BELL_MINUTE,
    val pauseSeconds: Int = Defaults.PAUSE_SECONDS,
    val passMinutes: Int = Defaults.PASS_MINUTES,
    val capitalRatePct: Double = Defaults.CAPITAL_RATE_PCT,
    val notifyMarginCalls: Boolean = true,
    val notifyClosingBell: Boolean = true,
    val notifyReport: Boolean = true,
    val oppUnits: List<OppUnit> = Defaults.OPP_UNITS,
    val lastMilestone: Int = 0,
) {
    val afterHours: AfterHoursWindow get() = AfterHoursWindow(afterHoursStart, afterHoursEnd)
}

/** Bookkeeping that isn't a user setting: sync watermark and "already notified" markers. */
data class EngineState(
    val watermark: Long? = null,
    val marginDay: Long = -1,
    val marginLevels: Set<Int> = emptySet(),
    val closingBellDay: Long = -1,
    val reportWeek: Long = -1,
)

class SettingsStore(private val context: Context) {

    private object K {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val installDay = longPreferencesKey("install_day")
        val ahStart = intPreferencesKey("after_hours_start")
        val ahEnd = intPreferencesKey("after_hours_end")
        val bell = intPreferencesKey("closing_bell_minute")
        val pause = intPreferencesKey("pause_seconds")
        val pass = intPreferencesKey("pass_minutes")
        val rate = doublePreferencesKey("capital_rate_pct")
        val nMargin = booleanPreferencesKey("notify_margin")
        val nBell = booleanPreferencesKey("notify_bell")
        val nReport = booleanPreferencesKey("notify_report")
        val units = stringPreferencesKey("opp_units")
        val milestone = intPreferencesKey("last_milestone")

        val watermark = longPreferencesKey("sync_watermark")
        val marginDay = longPreferencesKey("margin_day")
        val marginLevels = stringPreferencesKey("margin_levels")
        val bellDay = longPreferencesKey("closing_bell_day")
        val reportWeek = longPreferencesKey("report_week")
    }

    private fun read(p: Preferences) = Settings(
        onboardingDone = p[K.onboardingDone] ?: false,
        installDay = p[K.installDay],
        afterHoursStart = p[K.ahStart] ?: Defaults.AFTER_HOURS_START,
        afterHoursEnd = p[K.ahEnd] ?: Defaults.AFTER_HOURS_END,
        closingBellMinute = p[K.bell] ?: Defaults.CLOSING_BELL_MINUTE,
        pauseSeconds = p[K.pause] ?: Defaults.PAUSE_SECONDS,
        passMinutes = p[K.pass] ?: Defaults.PASS_MINUTES,
        capitalRatePct = p[K.rate] ?: Defaults.CAPITAL_RATE_PCT,
        notifyMarginCalls = p[K.nMargin] ?: true,
        notifyClosingBell = p[K.nBell] ?: true,
        notifyReport = p[K.nReport] ?: true,
        oppUnits = p[K.units]?.let(::decodeUnits) ?: Defaults.OPP_UNITS,
        lastMilestone = p[K.milestone] ?: 0,
    )

    val settings: Flow<Settings> = context.dataStore.data.map { read(it) }

    val engine: Flow<EngineState> = context.dataStore.data.map { p ->
        EngineState(
            watermark = p[K.watermark],
            marginDay = p[K.marginDay] ?: -1,
            marginLevels = p[K.marginLevels].orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet(),
            closingBellDay = p[K.bellDay] ?: -1,
            reportWeek = p[K.reportWeek] ?: -1,
        )
    }

    suspend fun current(): Settings = settings.first()
    suspend fun engineState(): EngineState = engine.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            val s = transform(read(p))
            p[K.onboardingDone] = s.onboardingDone
            s.installDay?.let { p[K.installDay] = it } ?: p.remove(K.installDay)
            p[K.ahStart] = s.afterHoursStart.coerceIn(0, 23)
            p[K.ahEnd] = s.afterHoursEnd.coerceIn(0, 23)
            p[K.bell] = s.closingBellMinute.coerceIn(0, 24 * 60 - 1)
            p[K.pause] = s.pauseSeconds.coerceIn(1, 60)
            p[K.pass] = s.passMinutes.coerceIn(1, 120)
            p[K.rate] = s.capitalRatePct.coerceIn(0.0, 2.0)
            p[K.nMargin] = s.notifyMarginCalls
            p[K.nBell] = s.notifyClosingBell
            p[K.nReport] = s.notifyReport
            p[K.units] = encodeUnits(s.oppUnits)
            p[K.milestone] = s.lastMilestone
        }
    }

    suspend fun setWatermark(value: Long) = context.dataStore.edit { it[K.watermark] = value }

    suspend fun setMargin(day: Long, levels: Set<Int>) = context.dataStore.edit {
        it[K.marginDay] = day
        it[K.marginLevels] = levels.sorted().joinToString(",")
    }

    suspend fun setClosingBellDay(day: Long) = context.dataStore.edit { it[K.bellDay] = day }

    suspend fun setReportWeek(weekStart: Long) = context.dataStore.edit { it[K.reportWeek] = weekStart }

    suspend fun clearAll() = context.dataStore.edit { it.clear() }

    companion object {
        fun sanitizeName(name: String): String = name.replace("|", "/").replace(";", ",").trim().take(40)

        fun encodeUnits(units: List<OppUnit>): String =
            units.joinToString(";") { "${sanitizeName(it.name)}|${it.minutes}" }

        fun decodeUnits(s: String): List<OppUnit> =
            if (s.isBlank()) emptyList() else s.split(';').mapNotNull { part ->
                val i = part.lastIndexOf('|')
                if (i <= 0) return@mapNotNull null
                val minutes = part.substring(i + 1).toDoubleOrNull() ?: return@mapNotNull null
                OppUnit(part.substring(0, i), minutes)
            }
    }
}
