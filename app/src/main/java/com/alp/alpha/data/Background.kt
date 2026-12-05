package com.alp.alpha.data

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.alp.alpha.AlphaApp
import com.alp.alpha.R
import com.alp.alpha.domain.AppClass
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.MarginCalls
import com.alp.alpha.domain.PolicyAction
import com.alp.alpha.domain.Schedule
import com.alp.alpha.domain.SyncResult
import com.alp.alpha.ui.MainActivity
import com.alp.alpha.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Notification channels (one per kind, so each can be muted in system settings) and messages. */
object Notifier {
    const val CH_MARGIN = "margin_calls"
    const val CH_BELL = "closing_bell"
    const val CH_REPORT = "policy_report"
    private const val ID_MARGIN = 1001
    private const val ID_BELL = 1002
    private const val ID_REPORT = 1003

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_MARGIN, "Margin calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "When today's spending reaches 50 %, 80 % and 100 % of your budget"
                },
                NotificationChannel(CH_BELL, "Closing bell", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Daily one-line summary"
                },
                NotificationChannel(CH_REPORT, "Monetary Policy Report", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Sunday evening weekly review"
                },
            ),
        )
    }

    @SuppressLint("MissingPermission") // checked just above via Device.hasNotificationPermission
    private fun post(context: Context, channel: String, id: Int, title: String, text: String, tab: String) {
        if (!Device.hasNotificationPermission(context)) return
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_TAB, tab)
        val pi = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_alpha)
            .setColor(0xFF3DDC97.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (e: SecurityException) {
            Log.w("Alpha", "notification blocked", e)
        }
    }

    /** Margin calls at 50 / 80 / 100 %, each at most once a day (levels are marked even if muted). */
    suspend fun checkMarginCalls(context: Context, repo: AlphaRepository, d: Dashboard, s: Settings) {
        val es = repo.settings.engineState()
        val sent = if (es.marginDay == d.today) es.marginLevels else emptySet()
        val (level, mark) = MarginCalls.due(d.spentMin, d.budget, sent) ?: return
        repo.settings.setMargin(d.today, mark)
        if (!s.notifyMarginCalls) return
        val spent = Fmt.minutes(d.spentMin)
        val budget = Fmt.minutes(d.budget)
        val (title, text) = when (level) {
            50 -> "Margin call · 50% of budget" to "$spent of $budget spent. Alpha ${Fmt.signed(d.alpha)} — pace yourself."
            80 -> "Margin call · 80% of budget" to "$spent of $budget spent. ${Fmt.minutes(d.budget - d.spentMin)} of buying power left."
            else -> "Margin call · budget hit" to "$spent of $budget spent. Every extra minute is negative alpha."
        }
        post(context, CH_MARGIN, ID_MARGIN, title, text, "market")
    }

    suspend fun closingBell(context: Context, repo: AlphaRepository, d: Dashboard, s: Settings) {
        repo.settings.setClosingBellDay(d.today)
        if (!s.notifyClosingBell) return
        val streak = if (d.alpha >= 0) "Streak ${d.streak + 1} ${if (d.streak + 1 == 1) "day" else "days"}" else "Streak reset"
        val text = "Spent ${Fmt.minutes(d.spentMin)} of ${Fmt.minutes(d.budget)} · Alpha ${Fmt.signed(d.alpha)} · $streak"
        post(context, CH_BELL, ID_BELL, "Closing bell", text, "market")
    }

    /** "Your Monetary Policy Report is ready." once per week (Sunday 20:00, or the next sync after it). */
    suspend fun checkReport(context: Context, repo: AlphaRepository, s: Settings) {
        val latest = Schedule.latestReadyWeek(ZonedDateTime.now(repo.zone())).toEpochDay()
        val es = repo.settings.engineState()
        if (es.reportWeek >= latest) return
        repo.settings.setReportWeek(latest)
        if (!s.notifyReport) return
        val item = repo.reports(repo.historyOnce(), repo.db.policy().allOnce()).firstOrNull { it.report.weekStart == latest }
        val r = item?.report
        val text = if (r == null) {
            "Open Alpha to read this week's review."
        } else {
            val change = r.changePct?.let { " (${Fmt.pct(it)})" } ?: ""
            val proposal = when {
                !r.isComplete -> "Policy on hold."
                r.proposal.action == PolicyAction.TIGHTEN -> "Proposal: tighten to ${Fmt.minutes(r.proposal.proposedBudget)}."
                r.proposal.action == PolicyAction.LOOSEN -> "Proposal: loosen to ${Fmt.minutes(r.proposal.proposedBudget)}."
                else -> "Proposal: hold at ${Fmt.minutes(r.proposal.currentBudget)}."
            }
            "Consumption ${Fmt.minutes(r.totalMin)}$change, budget met ${r.daysUnder}/7 days. $proposal"
        }
        post(context, CH_REPORT, ID_REPORT, "Your Monetary Policy Report is ready.", text, "report")
    }
}

/** What runs after every sync, whoever triggered it (worker, alarm, app open). */
object Engine {

    suspend fun run(context: Context) {
        val repo = AlphaApp.from(context).repo
        val result = repo.sync() ?: return
        val s = repo.settings.current()
        if (!s.onboardingDone) return
        val d = repo.dashboardOnce()
        Notifier.checkMarginCalls(context, repo, d, s)
        // Fallbacks in case Doze / One UI delayed or dropped an alarm.
        val now = ZonedDateTime.now(repo.zone())
        if (now.hour * 60 + now.minute >= s.closingBellMinute && repo.settings.engineState().closingBellDay != d.today) {
            Notifier.closingBell(context, repo, d, s)
        }
        Notifier.checkReport(context, repo, s)
        scheduleMarginCheck(context, repo, result, d)
        Widgets.refresh(context)
    }

    suspend fun closingBell(context: Context) {
        val repo = AlphaApp.from(context).repo
        repo.sync()
        val s = repo.settings.current()
        if (!s.onboardingDone) return
        val d = repo.dashboardOnce()
        if (repo.settings.engineState().closingBellDay != d.today) Notifier.closingBell(context, repo, d, s)
        Widgets.refresh(context)
    }

    suspend fun report(context: Context) {
        val repo = AlphaApp.from(context).repo
        repo.sync()
        val s = repo.settings.current()
        if (s.onboardingDone) Notifier.checkReport(context, repo, s)
    }

    /**
     * If a spending app is open right now, check again exactly when the next margin-call level
     * would be reached — instead of waiting up to 15 minutes for the periodic worker.
     */
    private suspend fun scheduleMarginCheck(context: Context, repo: AlphaRepository, result: SyncResult, d: Dashboard) {
        val classes = repo.appClasses()
        if (result.openAtEnd.none { classes[it] == AppClass.SPENDING }) return
        val es = repo.settings.engineState()
        val sent = if (es.marginDay == d.today) es.marginLevels else emptySet()
        val minutes = MarginCalls.minutesUntilNext(d.spentMin, d.budget, sent) ?: return
        if (minutes >= 15) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "alpha-margin-check",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(minutes.toLong(), TimeUnit.MINUTES).build(),
        )
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            Engine.run(applicationContext)
        } catch (e: Exception) {
            Log.w("Alpha", "sync failed", e)
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "alpha-sync",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build(),
            )
        }
    }
}

/**
 * Closing bell and Sunday report use inexact `setAndAllowWhileIdle` alarms (no exact-alarm
 * permission needed; they can drift a few minutes in Doze). The sync worker is a fallback.
 */
object Alarms {
    const val ACTION_BELL = "com.alp.alpha.action.CLOSING_BELL"
    const val ACTION_REPORT = "com.alp.alpha.action.REPORT"

    fun schedule(context: Context, s: Settings) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = ZonedDateTime.now()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Schedule.nextDaily(now, s.closingBellMinute).toInstant().toEpochMilli(), pending(context, ACTION_BELL, 1))
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Schedule.nextSunday(now).toInstant().toEpochMilli(), pending(context, ACTION_REPORT, 2))
    }

    private fun pending(context: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        receiverScope.launch {
            try {
                when (intent.action) {
                    Alarms.ACTION_BELL -> Engine.closingBell(app)
                    Alarms.ACTION_REPORT -> Engine.report(app)
                }
                Alarms.schedule(app, AlphaApp.from(app).repo.settings.current())
            } catch (e: Exception) {
                Log.w("Alpha", "alarm failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Re-arms alarms after reboot, app update and clock/time-zone changes (WorkManager re-arms itself). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        val app = context.applicationContext
        receiverScope.launch {
            try {
                Alarms.schedule(app, AlphaApp.from(app).repo.settings.current())
                SyncWorker.schedule(app)
            } catch (e: Exception) {
                Log.w("Alpha", "re-arm failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
