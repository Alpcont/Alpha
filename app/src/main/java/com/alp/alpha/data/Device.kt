package com.alp.alpha.data

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings as AndroidSettings
import android.telecom.TelecomManager
import android.util.LruCache
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.alp.alpha.domain.EventKind
import com.alp.alpha.domain.EventSource
import com.alp.alpha.domain.UsageEvent
import com.alp.alpha.friction.FrictionService

data class InstalledApp(val packageName: String, val label: String, val isGame: Boolean)

/** Thin wrappers around Android APIs. Everything here is called off the main thread unless noted. */
object Device {

    // UsageEvents.Event type constants (raw values so older API levels compile without lint noise).
    private const val RESUMED = 1 // ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
    private const val PAUSED = 2 // ACTIVITY_PAUSED / MOVE_TO_BACKGROUND
    private const val SCREEN_NON_INTERACTIVE = 16
    private const val ACTIVITY_STOPPED = 23
    private const val DEVICE_SHUTDOWN = 26
    private const val DEVICE_STARTUP = 27

    fun kindOf(type: Int): EventKind = when (type) {
        RESUMED -> EventKind.RESUMED
        PAUSED -> EventKind.PAUSED
        ACTIVITY_STOPPED -> EventKind.STOPPED
        SCREEN_NON_INTERACTIVE -> EventKind.SCREEN_OFF
        DEVICE_SHUTDOWN -> EventKind.SHUTDOWN
        DEVICE_STARTUP -> EventKind.STARTUP
        else -> EventKind.OTHER
    }

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Reads raw usage events with UsageStatsManager.queryEvents (not the unreliable queryUsageStats totals). */
    class UsageEventReader(private val context: Context) : EventSource {
        override fun events(from: Long, to: Long): List<UsageEvent> {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
            val events = try {
                usm.queryEvents(from, to)
            } catch (e: SecurityException) {
                null
            } ?: return emptyList()
            val out = ArrayList<UsageEvent>()
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                val kind = kindOf(e.eventType)
                if (kind != EventKind.OTHER) out += UsageEvent(e.timeStamp, kind, e.packageName, e.className)
            }
            return out
        }
    }

    private fun PackageManager.queryActivities(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            queryIntentActivities(intent, 0)
        }

    /** Launchable apps, found through the MAIN/LAUNCHER `<queries>` entry (no QUERY_ALL_PACKAGES). */
    fun launchableApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryActivities(intent)
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val ai = ri.activityInfo.applicationInfo
                InstalledApp(ri.activityInfo.packageName, ri.loadLabel(pm).toString(), isGame(ai))
            }
    }

    @Suppress("DEPRECATION")
    private fun isGame(ai: ApplicationInfo): Boolean =
        ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0

    fun labelFor(context: Context, packageName: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }

    /**
     * Packages friction mode must never block, whatever their class: Alpha itself, every launcher,
     * the dialer, system UI, keyboards, Settings and permission dialogs.
     */
    fun neverBlock(context: Context): Set<String> {
        val set = HashSet<String>()
        set += context.packageName
        set += listOf(
            "android", "com.android.systemui", "com.android.settings", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.android.phone", "com.samsung.android.incallui",
            "com.android.server.telecom",
        )
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.queryActivities(home).mapTo(set) { it.activityInfo.packageName }
        try {
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { set += it }
        } catch (e: SecurityException) {
            // ignore: dialer stays protected by the fixed list above
        }
        context.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.mapTo(set) { it.packageName }
        return set
    }

    // ---- Permissions & deep links --------------------------------------------------------------

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    fun isFrictionEnabled(context: Context): Boolean {
        val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
        val mine = ComponentName(context, FrictionService::class.java)
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            val si = it.resolveInfo.serviceInfo
            si.packageName == mine.packageName && si.name == mine.className
        }
    }

    fun usageAccessIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            // Some builds (incl. recent One UI) jump straight to Alpha's toggle with the package URI.
            data = Uri.fromParts("package", context.packageName, null)
        }

    fun usageAccessFallbackIntent(): Intent = Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)

    @Suppress("BatteryLife") // Sideloaded personal app: asking for the exemption directly is the point.
    fun batteryIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    fun appInfoIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun accessibilityIntent(): Intent = Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)

    fun homeIntent(): Intent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Starts [intent]; falls back to [fallback] (or does nothing) if no activity handles it. */
    fun launch(context: Context, intent: Intent, fallback: Intent? = null) {
        val flagged = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(flagged)
        } catch (e: Exception) {
            if (fallback != null) {
                try {
                    context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    // nothing else to try
                }
            }
        }
    }
}

/** Small icon cache so lists don't re-decode drawables on every frame. */
object AppIcons {
    private val cache = LruCache<String, ImageBitmap>(120)

    fun load(context: Context, packageName: String, sizePx: Int): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return try {
            val d: Drawable? = context.packageManager.getApplicationIcon(packageName)
            d?.toBitmap(sizePx, sizePx)?.asImageBitmap()?.also { cache.put(packageName, it) }
        } catch (e: Exception) {
            null // uninstalled app or a broken icon: the UI shows the app's initial instead
        }
    }
}
