package com.alp.alpha.friction

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.alp.alpha.AlphaApp
import com.alp.alpha.data.Device
import com.alp.alpha.domain.AppClass
import com.alp.alpha.domain.Classifier
import kotlinx.coroutines.launch

/**
 * Friction mode. Listens ONLY to "a new window came to the front" events (no screen content is
 * read) and shows the pause screen when a Spending app opens. Battery cost: one cheap map lookup
 * per window change; app classes are cached and refreshed at most every 30 s.
 */
class FrictionService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    @Volatile private var classes: Map<String, AppClass> = emptyMap()
    @Volatile private var neverBlock: Set<String> = emptySet()
    private var classesAt = 0L
    private var neverBlockAt = 0L

    /** Last app that really took the screen (overlays like the notification shade or keyboard don't count). */
    private var foreground: String? = null

    private val app get() = AlphaApp.from(this)

    override fun onServiceConnected() {
        super.onServiceConnected()
        refreshNeverBlock(force = true)
        refreshClasses(force = true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        refreshNeverBlock(force = false)
        refreshClasses(force = false)
        if (pkg !in OVERLAYS) foreground = pkg
        consider(pkg)
    }

    private fun consider(pkg: String) {
        val cls = classes[pkg] ?: Classifier.classify(pkg, isGame = false)
        val passActive = app.passes.isActive(pkg)
        if (passActive) {
            schedulePassCheck(pkg)
            return
        }
        if (app.gate.shouldPause(pkg, cls, neverBlock, passActive = false)) {
            val intent = Intent(this, PauseActivity::class.java)
                .putExtra(PauseActivity.EXTRA_PACKAGE, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            try {
                startActivity(intent)
            } catch (_: Exception) {
                // The system refused (rare); never crash the service over it.
            }
        }
    }

    /** When an "Open anyway" pass runs out while the app is still in front, pause again. */
    private fun schedulePassCheck(pkg: String) {
        val expiry = app.passes.expiresAt(pkg) ?: return
        val delay = (expiry - System.currentTimeMillis()).coerceAtLeast(0L) + 500L
        handler.removeCallbacksAndMessages(TOKEN)
        handler.postAtTime({
            if (foreground == pkg && !app.passes.isActive(pkg)) consider(pkg)
        }, TOKEN, SystemClock.uptimeMillis() + delay)
    }

    private fun refreshClasses(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - classesAt < 30_000L) return
        classesAt = now
        app.scope.launch {
            try {
                classes = app.repo.appClasses()
            } catch (_: Exception) {
                // keep the previous cache
            }
        }
    }

    private fun refreshNeverBlock(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - neverBlockAt < 10 * 60_000L) return
        neverBlockAt = now
        neverBlock = try {
            Device.neverBlock(this)
        } catch (_: Exception) {
            neverBlock + packageName
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        val TOKEN = Any()
        /** Windows that float over the current app (shade, system dialogs, keyboards). */
        val OVERLAYS = setOf(
            "com.android.systemui", "android", "com.samsung.android.honeyboard", "com.google.android.inputmethod.latin",
        )
    }
}
