package com.alp.alpha.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.AppRow
import com.alp.alpha.data.Device
import com.alp.alpha.domain.AppClass
import com.alp.alpha.domain.Defaults
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.Metrics
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures
import kotlin.math.roundToInt

private enum class Step { WELCOME, USAGE, NOTIFICATIONS, BATTERY, FRICTION, CLASSIFY, BUDGET }

@Composable
fun OnboardingScreen(vm: AppViewModel) {
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val step = Step.entries[stepIndex]
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Backfill starts the moment usage access is granted.
    LaunchedEffect(perms.usage) {
        if (perms.usage && vm.apps.value == null) vm.loadApps()
    }

    val next = { stepIndex = (stepIndex + 1).coerceAtMost(Step.entries.size - 1) }
    val back = { stepIndex = (stepIndex - 1).coerceAtLeast(0) }

    Column(
        Modifier.fillMaxSize().background(AlphaColors.Bg).windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StepDots(stepIndex, Step.entries.size)
        Spacer(Modifier.height(12.dp))
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
            label = "onboarding",
        ) { s ->
            when (s) {
                Step.WELCOME -> WelcomeStep(next)
                Step.USAGE -> PermissionStep(
                    title = "Usage access",
                    tag = "Required",
                    sentence = "Alpha reads which app is on screen and for how long — on your phone only — to measure your spending and investing time.",
                    granted = perms.usage,
                    actionLabel = "Open Usage access",
                    onAction = { Device.launch(context, Device.usageAccessIntent(context), Device.usageAccessFallbackIntent()) },
                    hint = "Find Alpha in the list and switch on “Permit usage access”.",
                    canContinue = perms.usage,
                    onNext = next,
                    onBack = back,
                )
                Step.NOTIFICATIONS -> NotificationStep(perms.notifications, vm, next, back)
                Step.BATTERY -> PermissionStep(
                    title = "Battery",
                    tag = "Recommended",
                    sentence = "Samsung puts background apps to sleep; letting Alpha run unrestricted keeps margin calls, the closing bell and widgets on time.",
                    granted = perms.battery,
                    actionLabel = "Allow background activity",
                    onAction = { Device.launch(context, Device.batteryIntent(context), Device.appInfoIntent(context)) },
                    hint = "On One UI also check: Settings → Apps → Alpha → Battery → Unrestricted.",
                    canContinue = true,
                    onNext = next,
                    onBack = back,
                )
                Step.FRICTION -> FrictionStep(perms.friction, next, back)
                Step.CLASSIFY -> ClassifyStep(apps, syncing, vm::cycleClass, next, back)
                Step.BUDGET -> {
                    val h = history
                    val avg = if (h == null) 0.0 else Metrics.averageSpent(h.totals, h.today, h.firstDataDay)
                    BudgetStep(avg, onFinish = { vm.finishOnboarding(it) }, onBack = back)
                }
            }
        }
    }
}

@Composable
private fun StepDots(current: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.height(4.dp).width(if (i == current) 22.dp else 10.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i <= current) AlphaColors.Green else AlphaColors.Outline),
            )
        }
    }
}

@Composable
private fun StepScaffold(
    onBack: (() -> Unit)?,
    primary: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 24.dp), content = content)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onClick = onBack) { Text("Back", color = AlphaColors.TextDim) }
            Spacer(Modifier.weight(1f))
            primary()
        }
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = AlphaColors.Green, contentColor = AlphaColors.Bg),
    ) { Text(text) }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    StepScaffold(onBack = null, primary = { PrimaryButton("Get started", onClick = onNext) }) {
        Text("α", style = Figures.hero.copy(fontSize = Figures.hero.fontSize * 1.6f), color = AlphaColors.Green)
        Spacer(Modifier.height(8.dp))
        Text("Alpha", style = MaterialTheme.typography.headlineMedium, color = AlphaColors.Text)
        Text("Beat your own benchmark.", style = MaterialTheme.typography.titleMedium, color = AlphaColors.TextDim)
        Spacer(Modifier.height(24.dp))
        Text("Your attention is capital. Alpha tracks it like a portfolio:", style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text)
        Spacer(Modifier.height(14.dp))
        Glossary("Spending", "social media, short video, games", AlphaColors.Red)
        Glossary("Investing", "notes, reading, learning, your own apps", AlphaColors.Green)
        Glossary("Budget", "max spending minutes per day", AlphaColors.Amber)
        Glossary("Alpha", "budget − spending. Positive is good.", AlphaColors.Green)
        Glossary("After-hours", "00:00–06:00, tracked separately", AlphaColors.Indigo)
        Spacer(Modifier.height(16.dp))
        Text("100% offline. No internet permission. Nothing leaves your phone.", style = Figures.small, color = AlphaColors.TextDim)
    }
}

@Composable
private fun Glossary(term: String, meaning: String, color: Color) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(term.uppercase(), style = Figures.label, color = color, modifier = Modifier.width(104.dp))
        Text(meaning, style = MaterialTheme.typography.bodyMedium, color = AlphaColors.TextDim)
    }
}

@Composable
private fun GrantedBadge(granted: Boolean) {
    val color = if (granted) AlphaColors.Green else AlphaColors.TextFaint
    Row(
        Modifier.clip(RoundedCornerShape(50)).border(1.dp, color, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(if (granted) "granted" else "not_granted"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (granted) "✓ GRANTED" else "NOT YET", style = Figures.label, color = color)
    }
}

@Composable
private fun PermissionStep(
    title: String,
    tag: String,
    sentence: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    hint: String?,
    canContinue: Boolean,
    onNext: () -> Unit,
    onBack: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    StepScaffold(onBack = onBack, primary = { PrimaryButton(if (granted || !canContinue) "Next" else "Skip", enabled = canContinue, onClick = onNext) }) {
        SectionLabel(tag, color = if (tag == "Required") AlphaColors.Amber else AlphaColors.TextDim)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f))
            GrantedBadge(granted)
        }
        Spacer(Modifier.height(14.dp))
        Text(sentence, style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text)
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(actionLabel, color = AlphaColors.Green) }
        if (hint != null) {
            Spacer(Modifier.height(10.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
        }
        extra()
    }
}

@Composable
private fun NotificationStep(granted: Boolean, vm: AppViewModel, onNext: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPermissions() }
    PermissionStep(
        title = "Notifications",
        tag = "Recommended",
        sentence = "Margin calls at 50 / 80 / 100 % of your budget, the 23:00 closing bell and the Sunday report — each on its own channel you can mute.",
        granted = granted,
        actionLabel = "Allow notifications",
        onAction = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                Device.launch(context, Device.notificationSettingsIntent(context))
            }
        },
        hint = "If the dialog doesn't appear, Alpha opens its notification settings instead.",
        canContinue = true,
        onNext = onNext,
        onBack = onBack,
    )
}

@Composable
private fun FrictionStep(granted: Boolean, onNext: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    PermissionStep(
        title = "Friction mode",
        tag = "Optional",
        sentence = "A 5-second breathing pause before spending apps open. It uses an Accessibility service that only sees which app comes to the front — never what's on screen.",
        granted = granted,
        actionLabel = "Open Accessibility",
        onAction = { Device.launch(context, Device.accessibilityIntent()) },
        hint = null,
        canContinue = true,
        onNext = onNext,
        onBack = onBack,
    ) {
        Spacer(Modifier.height(18.dp))
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Samsung “Restricted setting” workaround", color = AlphaColors.Amber)
            Spacer(Modifier.height(8.dp))
            listOf(
                "Tap Open Accessibility → Installed apps → Alpha and try to switch it on. One UI shows “Restricted setting”. Tap OK.",
                "Tap Open App info below → ⋮ (top right) → Allow restricted settings → confirm with your PIN or fingerprint.",
                "Back in Accessibility → Installed apps → Alpha → turn it on → Allow.",
            ).forEachIndexed { i, text ->
                Row(Modifier.padding(vertical = 5.dp)) {
                    Text("${i + 1}", style = Figures.small, color = AlphaColors.Amber, modifier = Modifier.width(20.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { Device.launch(context, Device.appInfoIntent(context)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Open App info", color = AlphaColors.Amber)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("You can skip this — everything else works without it, and you can turn it on later in Settings.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
    }
}

@Composable
private fun ClassifyStep(apps: List<AppRow>?, syncing: Boolean, onCycle: (String) -> Unit, onNext: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
        SectionLabel("Your portfolio")
        Spacer(Modifier.height(6.dp))
        Text("Classify your apps", style = MaterialTheme.typography.headlineMedium, color = AlphaColors.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Sorted by the last 7 days. Tap an app to cycle Neutral → Spending → Investing. Only spending counts against your budget.",
            style = MaterialTheme.typography.bodyMedium,
            color = AlphaColors.TextDim,
        )
        Spacer(Modifier.height(12.dp))
        if (apps == null) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = AlphaColors.Green)
                Spacer(Modifier.height(12.dp))
                Text(if (syncing) "Importing your usage history…" else "Loading apps…", style = Figures.small, color = AlphaColors.TextDim)
            }
        } else {
            AppClassList(apps, onCycle, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back", color = AlphaColors.TextDim) }
            Spacer(Modifier.weight(1f))
            PrimaryButton("Next", enabled = apps != null, onClick = onNext)
        }
    }
}

@Composable
fun AppClassList(apps: List<AppRow>, onCycle: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxWidth().testTag("app_list")) {
        items(apps, key = { it.packageName }) { row ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onCycle(row.packageName) }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(row.packageName, row.label, 32.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.label, style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (row.minutes7d > 0) "7d · ${Fmt.minutes(row.minutes7d)}" else "7d · —", style = Figures.tiny, color = AlphaColors.TextFaint)
                }
                ClassChip(row.appClass)
            }
        }
    }
}

@Composable
fun ClassChip(appClass: AppClass) {
    val color = when (appClass) {
        AppClass.SPENDING -> AlphaColors.Red
        AppClass.INVESTING -> AlphaColors.Green
        AppClass.NEUTRAL -> AlphaColors.TextFaint
    }
    Text(
        appClass.label.uppercase(),
        style = Figures.label,
        color = color,
        modifier = Modifier.width(96.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(vertical = 6.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun BudgetStep(avgSpent: Double, onFinish: (Int) -> Unit, onBack: () -> Unit) {
    val suggested = Metrics.suggestBudget(avgSpent)
    val maxRange = maxOf(240, ((suggested + 60) / 5) * 5).coerceAtMost(Defaults.MAX_BUDGET)
    var value by rememberSaveable(suggested) { mutableFloatStateOf(suggested.toFloat()) }
    val budget = (value / 5f).roundToInt() * 5
    StepScaffold(onBack = onBack, primary = { PrimaryButton("Open the market", onClick = { onFinish(budget) }) }) {
        SectionLabel("Set your benchmark")
        Spacer(Modifier.height(6.dp))
        Text("Daily budget", style = MaterialTheme.typography.headlineMedium, color = AlphaColors.Text)
        Spacer(Modifier.height(14.dp))
        if (avgSpent > 0) {
            Text(
                "Your real 7-day average is ${Fmt.minutes(avgSpent.roundToInt())} of spending a day. A first target ~10% below it: ${Fmt.minutes(suggested)}.",
                style = MaterialTheme.typography.bodyLarge,
                color = AlphaColors.Text,
            )
        } else {
            Text("No spending history yet, so Alpha starts you at ${Fmt.minutes(suggested)} a day.", style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text)
        }
        Spacer(Modifier.height(28.dp))
        Text(Fmt.minutes(budget), style = Figures.hero, color = AlphaColors.Green, modifier = Modifier.align(Alignment.CenterHorizontally))
        Slider(
            value = value,
            onValueChange = { value = it },
            valueRange = Defaults.MIN_BUDGET.toFloat()..maxRange.toFloat(),
            steps = (maxRange - Defaults.MIN_BUDGET) / 5 - 1,
            colors = SliderDefaults.colors(thumbColor = AlphaColors.Green, activeTrackColor = AlphaColors.Green, inactiveTrackColor = AlphaColors.Outline),
            modifier = Modifier.testTag("budget_slider"),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(Fmt.minutes(Defaults.MIN_BUDGET), style = Figures.tiny, color = AlphaColors.TextFaint)
            Spacer(Modifier.weight(1f))
            Text(Fmt.minutes(maxRange), style = Figures.tiny, color = AlphaColors.TextFaint)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "The Sunday Monetary Policy Report proposes tightening or loosening by 5 minutes based on how many days you stayed under. You can also change it any time in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = AlphaColors.TextDim,
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(1.dp))
    }
}
