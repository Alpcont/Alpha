package com.alp.alpha.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alp.alpha.AlphaApp
import com.alp.alpha.R
import com.alp.alpha.data.Alarms
import com.alp.alpha.data.AppRow
import com.alp.alpha.data.Dashboard
import com.alp.alpha.data.Device
import com.alp.alpha.data.Engine
import com.alp.alpha.data.History
import com.alp.alpha.data.ReportItem
import com.alp.alpha.data.Settings
import com.alp.alpha.domain.AppClass
import com.alp.alpha.domain.Schedule
import com.alp.alpha.domain.WeeklyReport
import com.alp.alpha.widget.Widgets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

enum class Tab(val label: String, val icon: Int) {
    MARKET("Market", R.drawable.ic_nav_market),
    CANDLES("Candles", R.drawable.ic_nav_candles),
    REPORT("Report", R.drawable.ic_nav_report),
    SETTINGS("Settings", R.drawable.ic_nav_settings),
}

data class Permissions(
    val usage: Boolean = false,
    val notifications: Boolean = false,
    val battery: Boolean = false,
    val friction: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val context: Context get() = getApplication()
    val repo = (app as AlphaApp).repo

    val settings: StateFlow<Settings?> = repo.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val dashboard: StateFlow<Dashboard?> = repo.dashboard.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val history: StateFlow<History?> = repo.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val reports: StateFlow<List<ReportItem>?> = combine(repo.history, repo.db.policy().all()) { h, d -> repo.reports(h, d) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val currentBudget: StateFlow<Int?> = repo.history.map { it.currentBudget }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tab = MutableStateFlow(Tab.MARKET)
    val permissions = MutableStateFlow(Permissions())
    val syncing = MutableStateFlow(false)

    /** Apps for the classification list (onboarding + settings), sorted by last-7-day use. */
    val apps = MutableStateFlow<List<AppRow>?>(null)

    fun refreshPermissions() {
        permissions.value = Permissions(
            usage = Device.hasUsageAccess(context),
            notifications = Device.hasNotificationPermission(context),
            battery = Device.isIgnoringBatteryOptimizations(context),
            friction = Device.isFrictionEnabled(context),
        )
    }

    /** App opened / returned to: re-check permissions, sync, refresh widgets. */
    fun onResume() {
        refreshPermissions()
        viewModelScope.launch {
            syncing.value = true
            try {
                if (settings.value?.onboardingDone == true) Engine.run(context) else repo.sync()
                Widgets.refresh(context)
            } catch (e: Exception) {
                android.util.Log.w("Alpha", "sync on resume failed", e)
            } finally {
                syncing.value = false
            }
        }
    }

    // ---- Onboarding & classification ---------------------------------------------------------

    /** Imports history (first sync = backfill) and loads the app list. */
    fun loadApps() {
        viewModelScope.launch {
            if (Device.hasUsageAccess(context)) {
                syncing.value = true
                try {
                    repo.sync()
                } finally {
                    syncing.value = false
                }
            }
            repo.refreshInstalledApps()
            apps.value = repo.appRows()
        }
    }

    fun cycleClass(packageName: String) {
        val list = apps.value ?: return
        val row = list.firstOrNull { it.packageName == packageName } ?: return
        val next = row.appClass.next()
        apps.value = list.map { if (it.packageName == packageName) it.copy(appClass = next) else it }
        viewModelScope.launch { repo.setAppClass(packageName, next) }
    }

    fun setClass(packageName: String, appClass: AppClass) {
        apps.value = apps.value?.map { if (it.packageName == packageName) it.copy(appClass = appClass) else it }
        viewModelScope.launch { repo.setAppClass(packageName, appClass) }
    }

    fun finishOnboarding(budget: Int) {
        viewModelScope.launch {
            val today = repo.today()
            repo.setBudget(budget, today)
            // Reports that are already "ready" from backfilled history don't trigger a notification.
            repo.settings.setReportWeek(Schedule.latestReadyWeek(ZonedDateTime.now(repo.zone())).toEpochDay())
            repo.settings.update { it.copy(onboardingDone = true, installDay = it.installDay ?: today) }
            Alarms.schedule(context, repo.settings.current())
            Engine.run(context)
        }
    }

    // ---- Settings ------------------------------------------------------------------------------

    fun setBudget(minutes: Int) = viewModelScope.launch {
        repo.setBudget(minutes)
        Widgets.refresh(context)
    }

    fun updateSettings(transform: (Settings) -> Settings) = viewModelScope.launch {
        repo.settings.update(transform)
        Alarms.schedule(context, repo.settings.current())
    }

    fun ackMilestone(minutes: Int) = viewModelScope.launch {
        repo.settings.update { it.copy(lastMilestone = maxOf(it.lastMilestone, minutes)) }
    }

    fun decide(report: WeeklyReport, accept: Boolean) = viewModelScope.launch {
        repo.decidePolicy(report, accept)
        Widgets.refresh(context)
    }

    fun exportCsv(onReady: (List<Uri>) -> Unit) = viewModelScope.launch {
        val files = repo.exportCsv()
        val authority = "${context.packageName}.files"
        onReady(files.map { FileProvider.getUriForFile(context, authority, it) })
    }

    fun resetAll() = viewModelScope.launch {
        repo.resetAll()
        (context.applicationContext as AlphaApp).passes.clear()
        apps.value = null
        tab.value = Tab.MARKET
        Widgets.refresh(context)
    }
}
