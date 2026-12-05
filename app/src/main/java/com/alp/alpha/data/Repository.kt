package com.alp.alpha.data

import android.content.Context
import com.alp.alpha.domain.AfterHoursWindow
import com.alp.alpha.domain.AppClass
import com.alp.alpha.domain.AppMinutes
import com.alp.alpha.domain.BucketStore
import com.alp.alpha.domain.BudgetEntry
import com.alp.alpha.domain.BudgetHistory
import com.alp.alpha.domain.CapitalPoint
import com.alp.alpha.domain.ClassHour
import com.alp.alpha.domain.Classifier
import com.alp.alpha.domain.Csv
import com.alp.alpha.domain.DayTotals
import com.alp.alpha.domain.Defaults
import com.alp.alpha.domain.Metrics
import com.alp.alpha.domain.OppUnit
import com.alp.alpha.domain.OpportunityCost
import com.alp.alpha.domain.Policy
import com.alp.alpha.domain.PolicyAction
import com.alp.alpha.domain.Schedule
import com.alp.alpha.domain.SyncEngine
import com.alp.alpha.domain.SyncResult
import com.alp.alpha.domain.TimeCapital
import com.alp.alpha.domain.WeeklyReport
import com.alp.alpha.domain.WeeklyReports
import com.alp.alpha.domain.monday
import com.alp.alpha.domain.msToMinutes
import com.alp.alpha.domain.toDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HourBar(val hour: Int, val spendingMin: Float, val investingMin: Float, val afterHours: Boolean)

data class MoverRow(val packageName: String, val label: String, val todayMin: Int, val avgMin: Double, val changePct: Double?)

/** Everything the Market screen, widgets, notifications and the pause screen need. */
data class Dashboard(
    val today: Long,
    val now: Long,
    val budget: Int,
    val spentMin: Int,
    val investedMin: Int,
    val afterHoursMin: Int,
    val isAfterHours: Boolean,
    val streak: Int,
    val weekToDateAlpha: Int,
    val avoidedToday: Int,
    val intentionalToday: Int,
    val capital: List<CapitalPoint>,
    val capitalRatePct: Double,
    val lastMilestone: Int,
    val movers: List<MoverRow>,
    val hourly: List<HourBar>,
    val oppUnits: List<OppUnit>,
    val afterHoursWindow: AfterHoursWindow,
    val firstDataDay: Long?,
) {
    val alpha: Int get() = Metrics.alpha(spentMin, budget)
    val progress: Float get() = if (budget <= 0) 1f else spentMin.toFloat() / budget
    val capitalBalance: Double get() = capital.lastOrNull()?.balance ?: 0.0
    val oppLine: String get() = OpportunityCost.line(spentMin, oppUnits)
    val hasData: Boolean get() = firstDataDay != null
}

/** Daily history for candles and reports. */
data class History(
    val today: Long,
    val totals: Map<Long, DayTotals>,
    val budgets: BudgetHistory,
    val firstDataDay: Long?,
) {
    val currentBudget: Int get() = budgets.budgetFor(today)
    fun spentByDay(): Map<Long, Double> = totals.mapValues { it.value.spentMin.toDouble() }
}

data class ReportItem(
    val report: WeeklyReport,
    val decision: PolicyDecisionEntity?,
    val labels: Map<String, String>,
    /** Accept / Hold buttons are shown: latest ready week, full data, a change proposed, not yet decided. */
    val actionable: Boolean,
)

data class AppRow(val packageName: String, val label: String, val appClass: AppClass, val minutes7d: Int, val installed: Boolean)

class AlphaRepository(private val context: Context, val db: AlphaDb, val settings: SettingsStore) {

    private val syncMutex = Mutex()

    @Volatile
    var lastSyncAt: Long = 0L
        private set

    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(): Long = LocalDate.now(zone()).toEpochDay()

    // ---- Sync --------------------------------------------------------------------------------

    /**
     * Incremental sync (backfill on first run). Safe to call from anywhere, any number of times:
     * a mutex serialises runs and the engine replaces whole hours, so nothing is double-counted.
     * Returns null when usage access isn't granted.
     */
    suspend fun sync(): SyncResult? = withContext(Dispatchers.IO) {
        if (!Device.hasUsageAccess(context)) return@withContext null
        syncMutex.withLock {
            val store = BucketStore { from, to, buckets ->
                db.usage().replaceRange(from, to, buckets.map { BucketEntity(it.hourStart, it.packageName, it.epochDay, it.hour, it.ms) })
            }
            val engine = SyncEngine(Device.UsageEventReader(context), store, ::zone)
            val result = engine.sync(settings.engineState().watermark, System.currentTimeMillis())
            settings.setWatermark(result.newWatermark)
            ensureApps(result.packagesSeen + result.openAtEnd)
            lastSyncAt = System.currentTimeMillis()
            result
        }
    }

    /** Gives every newly seen package its default class (never overrides a known app). */
    private suspend fun ensureApps(packages: Set<String>) {
        if (packages.isEmpty()) return
        val known = db.apps().allOnce().mapTo(HashSet()) { it.packageName }
        val fresh = packages - known
        if (fresh.isEmpty()) return
        val launchable = Device.launchableApps(context).associateBy { it.packageName }
        db.apps().insertIgnore(
            fresh.map { pkg ->
                val info = launchable[pkg]
                val label = info?.label ?: Device.labelFor(context, pkg)
                val game = info?.isGame ?: false
                AppEntity(pkg, label, Classifier.classify(pkg, game).name, userSet = false, isGame = game)
            },
        )
    }

    /** Registers all launchable apps (labels refreshed, user classes kept). */
    suspend fun refreshInstalledApps() = withContext(Dispatchers.IO) {
        val installed = Device.launchableApps(context)
        val known = db.apps().allOnce().associateBy { it.packageName }
        db.apps().insertIgnore(
            installed.filter { it.packageName !in known }.map {
                AppEntity(it.packageName, it.label, Classifier.classify(it.packageName, it.isGame).name, false, it.isGame)
            },
        )
        installed.filter { it.packageName in known && known[it.packageName]?.label != it.label }
            .forEach { db.apps().updateLabel(it.packageName, it.label, it.isGame) }
    }

    /** Launchable apps plus anything with usage, sorted by the last 7 days of use. */
    suspend fun appRows(): List<AppRow> = withContext(Dispatchers.IO) {
        val today = today()
        val usage = db.usage().totalsSince(today - 7).associate { it.packageName to it.ms }
        val installed = Device.launchableApps(context).mapTo(HashSet()) { it.packageName }
        db.apps().allOnce()
            .filter { it.packageName in installed || (usage[it.packageName] ?: 0L) >= 60_000L }
            .map { AppRow(it.packageName, it.label, AppClass.parse(it.appClass), msToMinutes(usage[it.packageName] ?: 0L), it.packageName in installed) }
            .sortedWith(compareByDescending<AppRow> { it.minutes7d }.thenBy { it.label.lowercase() })
    }

    suspend fun setAppClass(packageName: String, appClass: AppClass) = db.apps().setClass(packageName, appClass.name)

    suspend fun appClasses(): Map<String, AppClass> =
        db.apps().allOnce().associate { it.packageName to AppClass.parse(it.appClass) }

    // ---- Budget & policy -----------------------------------------------------------------------

    suspend fun setBudget(minutes: Int, effectiveDay: Long = today()) {
        db.budgets().put(BudgetEntity(effectiveDay, minutes.coerceIn(Defaults.MIN_BUDGET, Defaults.MAX_BUDGET), System.currentTimeMillis()))
    }

    suspend fun decidePolicy(report: WeeklyReport, accept: Boolean) {
        val p = report.proposal
        val today = today()
        db.policy().put(
            PolicyDecisionEntity(
                weekStart = report.weekStart,
                decision = if (accept) "ACCEPTED" else "HELD",
                proposal = p.action.name,
                fromBudget = p.currentBudget,
                toBudget = if (accept) p.proposedBudget else p.currentBudget,
                decidedAt = System.currentTimeMillis(),
            ),
        )
        if (accept && p.action != PolicyAction.HOLD) setBudget(p.proposedBudget, Policy.effectiveDay(report.weekStart, today))
    }

    // ---- Friction ------------------------------------------------------------------------------

    suspend fun logFriction(packageName: String, intentional: Boolean) {
        val now = System.currentTimeMillis()
        db.friction().insert(
            FrictionEntity(time = now, epochDay = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate().toEpochDay(), packageName = packageName, action = if (intentional) INTENTIONAL else AVOIDED),
        )
    }

    // ---- Snapshots -----------------------------------------------------------------------------

    private fun ticker(periodMs: Long): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(periodMs)
        }
    }

    private fun classRows(rows: List<ClassHourRow>) = rows.map { ClassHour(it.epochDay, it.hour, AppClass.parse(it.appClass), it.ms) }

    val dashboard: Flow<Dashboard> = combine(
        db.usage().classHours(),
        db.budgets().all(),
        settings.settings,
        db.friction().changes(),
        ticker(60_000L),
    ) { rows, budgets, s, _, now -> buildDashboard(rows, budgets, s, now) }.flowOn(Dispatchers.IO)

    suspend fun dashboardOnce(): Dashboard = withContext(Dispatchers.IO) {
        buildDashboard(db.usage().classHoursOnce(), db.budgets().allOnce(), settings.current(), System.currentTimeMillis())
    }

    private suspend fun buildDashboard(rows: List<ClassHourRow>, budgets: List<BudgetEntity>, s: Settings, now: Long): Dashboard {
        val zone = zone()
        val nowZ = Instant.ofEpochMilli(now).atZone(zone)
        val today = nowZ.toLocalDate().toEpochDay()
        val hours = classRows(rows)
        val totals = Metrics.dayTotals(hours, s.afterHours)
        val first = totals.keys.minOrNull()
        val bh = BudgetHistory(budgets.map { BudgetEntry(it.effectiveDay, it.minutes) })
        val t = totals[today] ?: DayTotals(today)

        val labels = db.apps().allOnce().associate { it.packageName to it.label }
        val appDays = db.usage().appDaysOnce(AppClass.SPENDING.name, today - 7)
        val todayMs = appDays.filter { it.epochDay == today }.associate { it.packageName to it.ms }
        val history = appDays.filter { it.epochDay < today }.groupBy { it.packageName }
            .mapValues { e -> e.value.associate { it.epochDay to it.ms } }
        val movers = Metrics.topMovers(todayMs, history, today, first)
            .map { MoverRow(it.packageName, labels[it.packageName] ?: it.packageName, it.todayMin, it.avgMin, it.changePct) }

        val todayHours = hours.filter { it.epochDay == today }
        val hourly = (0..23).map { h ->
            val inHour = todayHours.filter { it.hour == h }
            HourBar(
                hour = h,
                spendingMin = inHour.filter { it.appClass == AppClass.SPENDING }.sumOf { it.ms } / 60_000f,
                investingMin = inHour.filter { it.appClass == AppClass.INVESTING }.sumOf { it.ms } / 60_000f,
                afterHours = s.afterHours.contains(h),
            )
        }

        val install = s.installDay ?: today
        val capital = TimeCapital.ledger((install until today).map { it to Metrics.alphaFor(it, totals, bh) }, s.capitalRatePct)

        return Dashboard(
            today = today,
            now = now,
            budget = bh.budgetFor(today),
            spentMin = t.spentMin,
            investedMin = t.investedMin,
            afterHoursMin = t.afterHoursMin,
            isAfterHours = s.afterHours.contains(nowZ.hour),
            streak = Metrics.streak(totals, bh, today, first),
            weekToDateAlpha = Metrics.weekToDateAlpha(totals, bh, today, first),
            avoidedToday = db.friction().countOnDay(today, AVOIDED),
            intentionalToday = db.friction().countOnDay(today, INTENTIONAL),
            capital = capital,
            capitalRatePct = s.capitalRatePct,
            lastMilestone = s.lastMilestone,
            movers = movers,
            hourly = hourly,
            oppUnits = s.oppUnits,
            afterHoursWindow = s.afterHours,
            firstDataDay = first,
        )
    }

    val history: Flow<History> = combine(
        db.usage().classHours(),
        db.budgets().all(),
        settings.settings.map { it.afterHours }.distinctUntilChanged(),
        ticker(15 * 60_000L).map { Instant.ofEpochMilli(it).atZone(zone()).toLocalDate().toEpochDay() }.distinctUntilChanged(),
    ) { rows, budgets, window, today ->
        val totals = Metrics.dayTotals(classRows(rows), window)
        History(today, totals, BudgetHistory(budgets.map { BudgetEntry(it.effectiveDay, it.minutes) }), totals.keys.minOrNull())
    }.flowOn(Dispatchers.IO)

    suspend fun historyOnce(): History = withContext(Dispatchers.IO) {
        val s = settings.current()
        val totals = Metrics.dayTotals(classRows(db.usage().classHoursOnce()), s.afterHours)
        History(today(), totals, BudgetHistory(db.budgets().allOnce().map { BudgetEntry(it.effectiveDay, it.minutes) }), totals.keys.minOrNull())
    }

    /** Ready weekly reports, newest first (this week becomes ready on Sunday 20:00). */
    suspend fun reports(h: History, decisions: List<PolicyDecisionEntity>): List<ReportItem> = withContext(Dispatchers.IO) {
        val first = h.firstDataDay ?: return@withContext emptyList()
        val latest = Schedule.latestReadyWeek(Instant.now().atZone(zone())).toEpochDay()
        val firstWeek = first.toDate().monday().toEpochDay()
        if (latest < firstWeek) return@withContext emptyList()
        val labels = db.apps().allOnce().associate { it.packageName to it.label }
        val appDays = db.usage().appDaysOnce(AppClass.SPENDING.name, firstWeek)
        val byDecision = decisions.associateBy { it.weekStart }
        (latest downTo firstWeek step 7).map { week ->
            val top = appDays.filter { it.epochDay in week..(week + 6) }
                .groupBy { it.packageName }
                .map { (pkg, list) -> AppMinutes(pkg, msToMinutes(list.sumOf { it.ms })) }
            val report = WeeklyReports.build(
                weekStart = week,
                totals = h.totals,
                budgets = h.budgets,
                firstDataDay = first,
                today = h.today,
                topApps = top,
                intentionalOpens = db.friction().countBetween(week, week + 6, INTENTIONAL),
                avoidedOpens = db.friction().countBetween(week, week + 6, AVOIDED),
            )
            val decision = byDecision[week]
            ReportItem(
                report = report,
                decision = decision,
                labels = labels,
                actionable = week == latest && report.isComplete && decision == null && report.proposal.action != PolicyAction.HOLD,
            )
        }
    }

    // ---- Export & reset ------------------------------------------------------------------------

    /** Writes CSV files of all data into the cache dir (shared through FileProvider). */
    suspend fun exportCsv(): List<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
        val zone = zone()
        val apps = db.apps().allOnce().associateBy { it.packageName }
        fun write(name: String, text: String) = File(dir, name).apply { writeText(text) }
        listOf(
            write(
                "alpha_usage_hourly.csv",
                Csv.table(
                    listOf("date", "hour", "package", "app", "class", "minutes"),
                    db.usage().all().map {
                        val a = apps[it.packageName]
                        listOf(LocalDate.ofEpochDay(it.epochDay), it.hour, it.packageName, a?.label ?: it.packageName, a?.appClass ?: "NEUTRAL", "%.2f".format(java.util.Locale.US, it.ms / 60_000.0))
                    },
                ),
            ),
            write(
                "alpha_apps.csv",
                Csv.table(listOf("package", "app", "class", "set_by_user"), apps.values.sortedBy { it.label.lowercase() }.map { listOf(it.packageName, it.label, it.appClass, it.userSet) }),
            ),
            write(
                "alpha_budget_history.csv",
                Csv.table(listOf("effective_date", "budget_minutes"), db.budgets().allOnce().map { listOf(LocalDate.ofEpochDay(it.effectiveDay), it.minutes) }),
            ),
            write(
                "alpha_friction_log.csv",
                Csv.table(
                    listOf("time", "package", "app", "action"),
                    db.friction().all().map { listOf(Instant.ofEpochMilli(it.time).atZone(zone).toLocalDateTime(), it.packageName, apps[it.packageName]?.label ?: it.packageName, it.action) },
                ),
            ),
            write(
                "alpha_policy_decisions.csv",
                Csv.table(
                    listOf("week_start", "proposal", "decision", "from_budget", "to_budget"),
                    db.policy().allOnce().map { listOf(LocalDate.ofEpochDay(it.weekStart), it.proposal, it.decision, it.fromBudget, it.toBudget) },
                ),
            ),
        )
    }

    /** Deletes all history and settings; the app returns to onboarding. */
    suspend fun resetAll() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            db.usage().clear()
            db.apps().clear()
            db.budgets().clear()
            db.friction().clear()
            db.policy().clear()
            settings.clearAll()
        }
    }

    companion object {
        const val AVOIDED = "AVOIDED"
        const val INTENTIONAL = "INTENTIONAL"
    }
}
