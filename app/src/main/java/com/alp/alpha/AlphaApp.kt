package com.alp.alpha

import android.app.Application
import android.content.Context
import android.util.Log
import com.alp.alpha.data.Alarms
import com.alp.alpha.data.AlphaDb
import com.alp.alpha.data.AlphaRepository
import com.alp.alpha.data.Notifier
import com.alp.alpha.data.SettingsStore
import com.alp.alpha.data.SyncWorker
import com.alp.alpha.domain.Gatekeeper
import com.alp.alpha.domain.PassBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Application = the app's tiny dependency container. */
class AlphaApp : Application() {

    lateinit var repo: AlphaRepository
        private set

    /** Friction-mode state shared by the accessibility service and the pause screen. */
    val passes = PassBook { System.currentTimeMillis() }
    val gate = Gatekeeper({ System.currentTimeMillis() })

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        repo = AlphaRepository(this, AlphaDb.create(this), SettingsStore(this))
        Notifier.createChannels(this)
        try {
            SyncWorker.schedule(this)
        } catch (e: IllegalStateException) {
            Log.w("Alpha", "WorkManager unavailable", e) // only happens in some test environments
        }
        scope.launch {
            try {
                Alarms.schedule(this@AlphaApp, repo.settings.current())
            } catch (e: Exception) {
                Log.w("Alpha", "alarm scheduling failed", e)
            }
        }
    }

    companion object {
        fun from(context: Context): AlphaApp = context.applicationContext as AlphaApp
    }
}
