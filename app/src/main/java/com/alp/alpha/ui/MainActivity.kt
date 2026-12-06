package com.alp.alpha.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.Settings
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.AlphaTheme
import com.alp.alpha.ui.theme.Figures

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent { AlphaTheme { AlphaRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    private fun handle(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_TAB)) {
            "report" -> vm.tab.value = Tab.REPORT
            "market" -> vm.tab.value = Tab.MARKET
        }
    }

    companion object {
        const val EXTRA_TAB = "com.alp.alpha.extra.TAB"
    }
}

@Composable
fun AlphaRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings
    when {
        s == null -> Box(Modifier.fillMaxSize().background(AlphaColors.Bg))
        !s.onboardingDone -> OnboardingScreen(vm)
        else -> MainScaffold(vm, s)
    }
}

@Composable
private fun MainScaffold(vm: AppViewModel, settings: Settings) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize().background(AlphaColors.Bg)) {
        val wide = maxWidth >= 600.dp
        val twoPane = maxWidth >= 720.dp
        if (wide) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                NavigationRail(containerColor = AlphaColors.Bg) {
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = t == tab,
                            onClick = { vm.tab.value = t },
                            icon = { Icon(painterResource(t.icon), contentDescription = t.label) },
                            label = { Text(t.label.uppercase(), style = Figures.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = AlphaColors.Green,
                                selectedTextColor = AlphaColors.Green,
                                indicatorColor = AlphaColors.SurfaceHigh,
                                unselectedIconColor = AlphaColors.TextDim,
                                unselectedTextColor = AlphaColors.TextDim,
                            ),
                        )
                    }
                }
                Box(Modifier.weight(1f)) { TabContent(vm, tab, settings, twoPane) }
            }
        } else {
            Scaffold(
                containerColor = AlphaColors.Bg,
                bottomBar = {
                    NavigationBar(containerColor = AlphaColors.Bg, tonalElevation = 0.dp) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = t == tab,
                                onClick = { vm.tab.value = t },
                                icon = { Icon(painterResource(t.icon), contentDescription = t.label) },
                                label = { Text(t.label.uppercase(), style = Figures.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AlphaColors.Green,
                                    selectedTextColor = AlphaColors.Green,
                                    indicatorColor = AlphaColors.SurfaceHigh,
                                    unselectedIconColor = AlphaColors.TextDim,
                                    unselectedTextColor = AlphaColors.TextDim,
                                ),
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.padding(padding)) { TabContent(vm, tab, settings, twoPane = false) }
            }
        }
    }
}

@Composable
private fun TabContent(vm: AppViewModel, tab: Tab, settings: Settings, twoPane: Boolean) {
    when (tab) {
        Tab.MARKET -> MarketRoute(vm, twoPane)
        Tab.CANDLES -> CandlesRoute(vm, twoPane)
        Tab.REPORT -> ReportRoute(vm, twoPane)
        Tab.SETTINGS -> SettingsRoute(vm, settings, twoPane)
    }
}
