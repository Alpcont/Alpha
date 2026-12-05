package com.alp.alpha.friction

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.alp.alpha.AlphaApp
import com.alp.alpha.data.Dashboard
import com.alp.alpha.data.Device
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.Friction
import com.alp.alpha.domain.HabitLines
import com.alp.alpha.domain.OpportunityCost
import com.alp.alpha.domain.PauseMode
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.AlphaTheme
import com.alp.alpha.ui.theme.Figures
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the pause screen shows; built from the dashboard so it is testable without a device. */
data class PauseInfo(
    val appLabel: String,
    val mode: PauseMode,
    val seconds: Int,
    val spentMin: Int,
    val budget: Int,
    val oppLine: String,
    val habit: String,
) {
    companion object {
        fun from(appLabel: String, d: Dashboard?, pauseSeconds: Int, seed: Long): PauseInfo {
            val mode = if (d == null) PauseMode.NORMAL else Friction.mode(d.spentMin, d.budget, d.isAfterHours)
            return PauseInfo(
                appLabel = appLabel,
                mode = mode,
                seconds = Friction.countdownSeconds(mode, pauseSeconds),
                spentMin = d?.spentMin ?: 0,
                budget = d?.budget ?: 0,
                oppLine = d?.let { OpportunityCost.line(it.spentMin, it.oppUnits) }.orEmpty(),
                habit = HabitLines.pick(seed),
            )
        }
    }
}

class PauseActivity : ComponentActivity() {

    private var target by mutableStateOf("")
    private var label by mutableStateOf("")
    private var dashboard by mutableStateOf<Dashboard?>(null)
    private var pauseSeconds by mutableIntStateOf(5)
    private var startedAt by mutableLongStateOf(0L)
    private var finishedHere = false

    private val app get() = AlphaApp.from(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!accept(intent)) return
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = closeApp()
        })
        setContent {
            AlphaTheme {
                val info = PauseInfo.from(label, dashboard, pauseSeconds, startedAt / 1000)
                PauseScreen(info, startedAt, onClose = ::closeApp, onOpen = ::openAnyway)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        accept(intent)
    }

    /** Loads the target app; finishes at once if the intent is unusable (never leaves a blank screen up). */
    private fun accept(intent: Intent?): Boolean {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE)
        if (pkg.isNullOrBlank() || pkg == packageName) {
            finishAndRemoveTask()
            return false
        }
        target = pkg
        label = Device.labelFor(this, pkg)
        startedAt = System.currentTimeMillis()
        dashboard = null
        finishedHere = false
        lifecycleScope.launch {
            val repo = app.repo
            pauseSeconds = repo.settings.current().pauseSeconds
            dashboard = repo.dashboardOnce() // fast: database only
            if (repo.sync() != null) dashboard = repo.dashboardOnce() // then refresh with the latest minutes
        }
        return true
    }

    private fun closeApp() {
        if (finishedHere) return
        finishedHere = true
        val pkg = target
        app.gate.touch(pkg)
        app.scope.launch { app.repo.logFriction(pkg, intentional = false) }
        Device.launch(this, Device.homeIntent())
        finishAndRemoveTask()
    }

    private fun openAnyway() {
        if (finishedHere) return
        finishedHere = true
        val pkg = target
        lifecycleScope.launch {
            val minutes = app.repo.settings.current().passMinutes
            app.passes.grant(pkg, minutes)
            app.gate.touch(pkg)
            app.scope.launch { app.repo.logFriction(pkg, intentional = true) }
            finishAndRemoveTask() // the app underneath comes back exactly where it was
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "com.alp.alpha.extra.PACKAGE"
    }
}

@Composable
fun PauseScreen(info: PauseInfo, startedAt: Long, onClose: () -> Unit, onOpen: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }
    val remaining = (info.seconds - ((now - startedAt) / 1000).toInt()).coerceAtLeast(0)
    val ready = remaining == 0
    val accent = when (info.mode) {
        PauseMode.NORMAL -> AlphaColors.Green
        PauseMode.MARGIN_CALL -> AlphaColors.Red
        PauseMode.AFTER_HOURS -> AlphaColors.Indigo
    }
    val headline = when (info.mode) {
        PauseMode.NORMAL -> "Pause before you spend"
        PauseMode.MARGIN_CALL -> "Margin call"
        PauseMode.AFTER_HOURS -> "Market closed — go to sleep"
    }

    Box(Modifier.fillMaxSize().background(AlphaColors.Bg).safeDrawingPadding().testTag("pause_screen"), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(info.appLabel.uppercase(), style = Figures.label, color = AlphaColors.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(headline, style = MaterialTheme.typography.headlineSmall, color = accent, textAlign = TextAlign.Center, modifier = Modifier.testTag("pause_headline"))
            Spacer(Modifier.height(28.dp))
            Breathing(remaining, ready, accent)
            Spacer(Modifier.height(28.dp))
            if (info.budget > 0) {
                Text(
                    "Spent today ${Fmt.minutes(info.spentMin)} of ${Fmt.minutes(info.budget)}",
                    style = Figures.medium,
                    color = AlphaColors.Text,
                    textAlign = TextAlign.Center,
                )
                if (info.oppLine.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(info.oppLine, style = Figures.small, color = AlphaColors.TextDim, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("“${info.habit}”", style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("close_app"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AlphaColors.Green, contentColor = AlphaColors.Bg),
            ) { Text("Close app", style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpen,
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_anyway"),
                shape = RoundedCornerShape(14.dp),
            ) {
                val text = if (info.mode == PauseMode.MARGIN_CALL) "Accept margin call" else "Open anyway"
                Text(if (ready) text else "$text in ${remaining}s", color = if (ready) AlphaColors.TextDim else AlphaColors.TextFaint)
            }
        }
    }
}

@Composable
private fun Breathing(remaining: Int, ready: Boolean, accent: androidx.compose.ui.graphics.Color) {
    val t = rememberInfiniteTransition(label = "breath")
    val scale by t.animateFloat(
        initialValue = 0.62f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale",
    )
    Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(accent.copy(alpha = 0.10f), radius = r * scale, center = Offset(size.width / 2, size.height / 2))
            drawCircle(accent.copy(alpha = 0.55f), radius = r * scale, center = Offset(size.width / 2, size.height / 2), style = Stroke(width = 2.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (ready) "✓" else remaining.toString(), style = Figures.hero, color = AlphaColors.Text, modifier = Modifier.testTag("countdown"))
            Text(if (scale > 0.81f) "breathe out" else "breathe in", style = Figures.tiny, color = AlphaColors.TextDim)
        }
    }
}
