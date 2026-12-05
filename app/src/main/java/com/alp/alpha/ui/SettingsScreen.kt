package com.alp.alpha.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.AppRow
import com.alp.alpha.data.Device
import com.alp.alpha.data.Settings
import com.alp.alpha.domain.Defaults
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.OppUnit
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(vm: AppViewModel, settings: Settings, twoPane: Boolean) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val budget by vm.currentBudget.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.loadApps() }
    var confirmReset by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val actions = SettingsActions(
        setBudget = { vm.setBudget(it) },
        update = { vm.updateSettings(it) },
        cycle = { vm.cycleClass(it) },
        export = {
            vm.exportCsv { uris ->
                if (uris.isEmpty()) return@exportCsv
                val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "text/csv"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                    clipData = ClipData.newRawUri("Alpha export", uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Device.launch(context, Intent.createChooser(send, "Export Alpha data (CSV)"))
            }
        },
        reset = { confirmReset = true },
        openUsage = { Device.launch(context, Device.usageAccessIntent(context), Device.usageAccessFallbackIntent()) },
        openNotifications = { Device.launch(context, Device.notificationSettingsIntent(context)) },
        openBattery = { Device.launch(context, Device.batteryIntent(context), Device.appInfoIntent(context)) },
        openAccessibility = { Device.launch(context, Device.accessibilityIntent()) },
        openAppInfo = { Device.launch(context, Device.appInfoIntent(context)) },
    )
    SettingsScreen(settings, budget ?: Defaults.BUDGET_MIN, perms, apps, query, { query = it }, twoPane, actions)

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset all data?") },
            text = { Text("This deletes your usage history, budget, reports, Time Capital and settings. Alpha starts over with onboarding.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.resetAll()
                }) { Text("Reset", color = AlphaColors.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
            containerColor = AlphaColors.SurfaceHigh,
        )
    }
}

class SettingsActions(
    val setBudget: (Int) -> Unit,
    val update: ((Settings) -> Settings) -> Unit,
    val cycle: (String) -> Unit,
    val export: () -> Unit,
    val reset: () -> Unit,
    val openUsage: () -> Unit,
    val openNotifications: () -> Unit,
    val openBattery: () -> Unit,
    val openAccessibility: () -> Unit,
    val openAppInfo: () -> Unit,
)

@Composable
fun SettingsScreen(
    s: Settings,
    budget: Int,
    perms: Permissions,
    apps: List<AppRow>?,
    query: String,
    onQuery: (String) -> Unit,
    twoPane: Boolean,
    a: SettingsActions,
) {
    val filtered = apps?.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true) }
    if (twoPane) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp)) {
                settingsItems(s, budget, perms, a)
            }
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp)) {
                appItems(filtered, query, onQuery, a.cycle)
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize().testTag("settings_list"), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            settingsItems(s, budget, perms, a)
            appItems(filtered, query, onQuery, a.cycle)
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

private fun LazyListScope.settingsItems(s: Settings, budget: Int, perms: Permissions, a: SettingsActions) {
    item {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, color = AlphaColors.Text)
        Spacer(Modifier.height(14.dp))
    }
    item { Section("Budget") { BudgetSlider(budget, a.setBudget) } }
    item {
        Section("Permissions") {
            PermissionRow("Usage access", "Required to measure anything", perms.usage, a.openUsage)
            PermissionRow("Notifications", "Margin calls, closing bell, report", perms.notifications, a.openNotifications)
            PermissionRow("Battery unrestricted", "Keeps background sync on time", perms.battery, a.openBattery)
            PermissionRow("Friction mode", "Accessibility service (optional)", perms.friction, a.openAccessibility)
            if (!perms.friction) {
                Text(
                    "Blocked by “Restricted setting”? App info → ⋮ → Allow restricted settings, then Accessibility → Installed apps → Alpha.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlphaColors.TextDim,
                    modifier = Modifier.padding(top = 6.dp),
                )
                TextButton(onClick = a.openAppInfo) { Text("Open App info", color = AlphaColors.Amber) }
            }
        }
    }
    item {
        Section("Friction mode") {
            Stepper("Pause length", "${s.pauseSeconds} s", { a.update { it.copy(pauseSeconds = (it.pauseSeconds - 1).coerceAtLeast(3)) } }, { a.update { it.copy(pauseSeconds = (it.pauseSeconds + 1).coerceAtMost(30)) } })
            Stepper("Pass after “Open anyway”", "${s.passMinutes} min", { a.update { it.copy(passMinutes = (it.passMinutes - 1).coerceAtLeast(1)) } }, { a.update { it.copy(passMinutes = (it.passMinutes + 1).coerceAtMost(60)) } })
            Text("Over budget the pause is at least 15 s; after-hours at least 20 s.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
        }
    }
    item {
        Section("Notifications") {
            ToggleRow("Margin calls (50 / 80 / 100 %)", s.notifyMarginCalls) { v -> a.update { it.copy(notifyMarginCalls = v) } }
            ToggleRow("Closing bell", s.notifyClosingBell) { v -> a.update { it.copy(notifyClosingBell = v) } }
            ToggleRow("Monetary Policy Report (Sun 20:00)", s.notifyReport) { v -> a.update { it.copy(notifyReport = v) } }
            TextButton(onClick = a.openNotifications) { Text("System notification channels", color = AlphaColors.Green) }
        }
    }
    item {
        Section("Market hours") {
            Stepper("After-hours start", Fmt.hm(s.afterHoursStart * 60), { a.update { it.copy(afterHoursStart = (it.afterHoursStart + 23) % 24) } }, { a.update { it.copy(afterHoursStart = (it.afterHoursStart + 1) % 24) } })
            Stepper("After-hours end", Fmt.hm(s.afterHoursEnd * 60), { a.update { it.copy(afterHoursEnd = (it.afterHoursEnd + 23) % 24) } }, { a.update { it.copy(afterHoursEnd = (it.afterHoursEnd + 1) % 24) } })
            Stepper("Closing bell", Fmt.hm(s.closingBellMinute), { a.update { it.copy(closingBellMinute = (it.closingBellMinute - 15 + 1440) % 1440) } }, { a.update { it.copy(closingBellMinute = (it.closingBellMinute + 15) % 1440) } })
        }
    }
    item { Section("Opportunity cost") { UnitsEditor(s.oppUnits) { units -> a.update { it.copy(oppUnits = units) } } } }
    item {
        Section("Time capital") {
            var rate by remember(s.capitalRatePct) { mutableFloatStateOf(s.capitalRatePct.toFloat()) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily compounding", style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f))
                Text(String.format(Locale.US, "%.1f%%", rate), style = Figures.medium, color = AlphaColors.Green)
            }
            Slider(
                value = rate,
                onValueChange = { rate = (it * 10).roundToInt() / 10f },
                onValueChangeFinished = { a.update { it.copy(capitalRatePct = rate.toDouble()) } },
                valueRange = 0f..2f,
                steps = 19,
                colors = SliderDefaults.colors(thumbColor = AlphaColors.Green, activeTrackColor = AlphaColors.Green, inactiveTrackColor = AlphaColors.Outline),
            )
            Text("A motivational metric. 0% = plain savings, 1% = “1% better every day”.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
        }
    }
    item {
        Section("Data") {
            Text("Everything stays on this phone. Alpha has no internet permission.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = a.export) { Text("Export CSV", color = AlphaColors.Green) }
                OutlinedButton(onClick = a.reset) { Text("Reset data", color = AlphaColors.Red) }
            }
        }
    }
    item {
        Text("Alpha 1.0 · beat your own benchmark", style = Figures.tiny, color = AlphaColors.TextFaint, modifier = Modifier.padding(vertical = 8.dp))
    }
}

private fun LazyListScope.appItems(apps: List<AppRow>?, query: String, onQuery: (String) -> Unit, onCycle: (String) -> Unit) {
    item {
        Column(Modifier.padding(top = 6.dp, bottom = 6.dp)) {
            SectionLabel("App classes")
            Spacer(Modifier.height(4.dp))
            Text("Tap to cycle Neutral → Spending → Investing.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                placeholder = { Text("Search apps") },
                modifier = Modifier.fillMaxWidth().testTag("app_search"),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AlphaColors.Green, unfocusedBorderColor = AlphaColors.Outline),
            )
        }
    }
    if (apps == null) {
        item { Text("Loading apps…", style = Figures.small, color = AlphaColors.TextDim, modifier = Modifier.padding(vertical = 12.dp)) }
    } else {
        items(apps, key = { "app_" + it.packageName }) { row ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onCycle(row.packageName) }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(row.packageName, row.label, 30.dp)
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
private fun Section(title: String, content: @Composable () -> Unit) {
    Panel(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        SectionLabel(title)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun BudgetSlider(budget: Int, onSet: (Int) -> Unit) {
    var value by remember(budget) { mutableFloatStateOf(budget.toFloat()) }
    val max = maxOf(300, budget)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Max spending per day", style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f))
        Text(Fmt.minutes((value / 5f).roundToInt() * 5), style = Figures.large, color = AlphaColors.Green)
    }
    Slider(
        value = value,
        onValueChange = { value = it },
        onValueChangeFinished = { onSet((value / 5f).roundToInt() * 5) },
        valueRange = Defaults.MIN_BUDGET.toFloat()..max.toFloat(),
        steps = (max - Defaults.MIN_BUDGET) / 5 - 1,
        colors = SliderDefaults.colors(thumbColor = AlphaColors.Green, activeTrackColor = AlphaColors.Green, inactiveTrackColor = AlphaColors.Outline),
    )
    Text("Changes apply from today. The weekly report can also propose changes.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
        }
        Text(if (granted) "✓ ON" else "OFF ›", style = Figures.label, color = if (granted) AlphaColors.Green else AlphaColors.Amber)
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AlphaColors.Green, checkedThumbColor = AlphaColors.Bg),
        )
    }
}

@Composable
private fun Stepper(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f))
        StepButton("−", onMinus)
        Text(value, style = Figures.medium, color = AlphaColors.Text, modifier = Modifier.width(86.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton("+", onPlus)
    }
}

@Composable
private fun StepButton(symbol: String, onClick: () -> Unit) {
    Text(
        symbol,
        style = Figures.medium,
        color = AlphaColors.Green,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(AlphaColors.SurfaceHigh)
            .border(1.dp, AlphaColors.Outline, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(top = 6.dp),
    )
}

/** Editable list of opportunity-cost units (name + minutes each). Saved as you type when valid. */
@Composable
private fun UnitsEditor(initial: List<OppUnit>, onSave: (List<OppUnit>) -> Unit) {
    val names = remember { mutableStateListOf<String>().apply { addAll(initial.map { it.name }) } }
    val minutes = remember { mutableStateListOf<String>().apply { addAll(initial.map { trimNumber(it.minutes) }) } }
    fun save() {
        val units = names.indices.mapNotNull { i ->
            val m = minutes[i].replace(',', '.').toDoubleOrNull()
            if (names[i].isBlank() || m == null || m <= 0) null else OppUnit(names[i].trim(), m)
        }
        onSave(units)
    }
    names.indices.forEach { i ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = names[i],
                onValueChange = {
                    names[i] = it.take(40)
                    save()
                },
                singleLine = true,
                label = { Text("Unit") },
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AlphaColors.Green, unfocusedBorderColor = AlphaColors.Outline),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = minutes[i],
                onValueChange = {
                    minutes[i] = it.take(6)
                    save()
                },
                singleLine = true,
                label = { Text("min") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(88.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AlphaColors.Green, unfocusedBorderColor = AlphaColors.Outline),
            )
            TextButton(onClick = {
                names.removeAt(i)
                minutes.removeAt(i)
                save()
            }) { Text("✕", color = AlphaColors.TextDim) }
        }
    }
    Row {
        TextButton(onClick = {
            names.add("")
            minutes.add("")
        }) { Text("+ Add unit", color = AlphaColors.Green) }
        TextButton(onClick = {
            names.clear()
            minutes.clear()
            names.addAll(Defaults.OPP_UNITS.map { it.name })
            minutes.addAll(Defaults.OPP_UNITS.map { trimNumber(it.minutes) })
            save()
        }) { Text("Restore defaults", color = AlphaColors.TextDim) }
    }
}

private fun trimNumber(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
