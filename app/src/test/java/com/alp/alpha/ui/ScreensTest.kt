package com.alp.alpha.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.alp.alpha.data.Dashboard
import com.alp.alpha.data.History
import com.alp.alpha.data.ReportItem
import com.alp.alpha.domain.AfterHoursWindow
import com.alp.alpha.domain.AppMinutes
import com.alp.alpha.domain.BudgetEntry
import com.alp.alpha.domain.BudgetHistory
import com.alp.alpha.domain.DayTotals
import com.alp.alpha.domain.Defaults
import com.alp.alpha.domain.PauseMode
import com.alp.alpha.domain.PolicyAction
import com.alp.alpha.domain.WeeklyReport
import com.alp.alpha.domain.WeeklyReports
import com.alp.alpha.domain.monday
import com.alp.alpha.friction.PauseInfo
import com.alp.alpha.friction.PauseScreen
import com.alp.alpha.ui.theme.AlphaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Compose UI tests on the JVM (Robolectric) with fake data: no usage access needed. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.now().toEpochDay()

    private fun dashboard(spent: Int, afterHours: Boolean = false) = Dashboard(
        today = today,
        now = System.currentTimeMillis(),
        budget = 60,
        spentMin = spent,
        investedMin = 25,
        afterHoursMin = 0,
        isAfterHours = afterHours,
        streak = 3,
        weekToDateAlpha = 40,
        avoidedToday = 2,
        intentionalToday = 1,
        capital = emptyList(),
        capitalRatePct = 1.0,
        lastMilestone = 0,
        movers = emptyList(),
        hourly = emptyList(),
        oppUnits = Defaults.OPP_UNITS,
        afterHoursWindow = AfterHoursWindow(0, 6),
        firstDataDay = today - 10,
    )

    @Test
    fun marketShowsAlphaAndMarketOpen() {
        rule.setContent { AlphaTheme { MarketScreen(dashboard(spent = 42), usageAccess = true, twoPane = false, onFixUsage = {}, onOpenCapital = {}) } }
        rule.onNodeWithTag("hero").assertIsDisplayed()
        rule.onAllNodesWithText("+18m").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("MARKET OPEN").onFirst().assertIsDisplayed()
    }

    @Test
    fun marketShowsNegativeAlphaAfterHours() {
        rule.setContent { AlphaTheme { MarketScreen(dashboard(spent = 67, afterHours = true), usageAccess = true, twoPane = false, onFixUsage = {}, onOpenCapital = {}) } }
        rule.onAllNodesWithText("−7m").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("AFTER-HOURS").onFirst().assertIsDisplayed()
    }

    @Test
    fun marketWarnsWithoutUsageAccess() {
        var fixed = false
        rule.setContent { AlphaTheme { MarketScreen(dashboard(spent = 0), usageAccess = false, twoPane = false, onFixUsage = { fixed = true }, onOpenCapital = {}) } }
        rule.onNodeWithText("Usage access is off", substring = true).assertIsDisplayed()
        rule.onNodeWithText("FIX").performClick()
        assertEquals(true, fixed)
    }

    @Test
    fun marketTwoPaneOnTablet() {
        rule.setContent { AlphaTheme { MarketScreen(dashboard(spent = 30), usageAccess = true, twoPane = true, onFixUsage = {}, onOpenCapital = {}) } }
        rule.onAllNodesWithText("+30m").onFirst().assertIsDisplayed()
    }

    @Test
    fun pauseCountsDownBeforeOpenAnyway() {
        val info = PauseInfo.from("Instagram", dashboard(spent = 70), pauseSeconds = 5, seed = 1)
        assertEquals(PauseMode.MARGIN_CALL, info.mode)
        assertEquals(15, info.seconds)
        rule.setContent { AlphaTheme { PauseScreen(info, startedAt = System.currentTimeMillis(), onClose = {}, onOpen = {}) } }
        rule.onNodeWithText("Margin call").assertIsDisplayed()
        rule.onNodeWithTag("open_anyway").assertIsNotEnabled()
        rule.onNodeWithTag("close_app").assertIsEnabled()
    }

    @Test
    fun pauseAllowsOpenAfterCountdown() {
        var opened = false
        val info = PauseInfo.from("Instagram", dashboard(spent = 10), pauseSeconds = 5, seed = 2)
        rule.setContent { AlphaTheme { PauseScreen(info, startedAt = System.currentTimeMillis() - 60_000, onClose = {}, onOpen = { opened = true }) } }
        rule.onNodeWithText("Pause before you spend").assertIsDisplayed()
        rule.onNodeWithTag("open_anyway").performScrollTo().assertIsEnabled().performClick()
        assertEquals(true, opened)
    }

    @Test
    fun pauseAfterHoursSaysMarketClosed() {
        val info = PauseInfo.from("TikTok", dashboard(spent = 10, afterHours = true), pauseSeconds = 5, seed = 3)
        assertEquals(20, info.seconds)
        rule.setContent { AlphaTheme { PauseScreen(info, startedAt = System.currentTimeMillis(), onClose = {}, onOpen = {}) } }
        rule.onNodeWithText("Market closed — go to sleep").assertIsDisplayed()
    }

    private fun history(): History {
        val first = today - 40
        val totals = (first..today).associateWith { d -> DayTotals(d, spendingMs = ((30 + (d % 7) * 8) * 60_000L)) }
        return History(today, totals, BudgetHistory(listOf(BudgetEntry(first, 60))), first)
    }

    @Test
    fun candlesRenderEveryMode() {
        val h = history()
        CandleMode.entries.forEach { assert(chartItems(h, it).isNotEmpty()) }
        rule.setContent { AlphaTheme { CandlesScreen(h, CandleMode.WEEKLY, {}, twoPane = false) } }
        rule.onNodeWithTag("candle_chart").assertIsDisplayed()
        rule.onNodeWithTag("candle_chart").performClick() // crosshair tap must not crash
    }

    private fun fullWeekReport(): WeeklyReport {
        val weekStart = LocalDate.ofEpochDay(today).monday().toEpochDay() - 7
        val totals = (weekStart - 7 until weekStart + 7).associateWith { DayTotals(it, spendingMs = 40 * 60_000L) }
        return WeeklyReports.build(
            weekStart, totals, BudgetHistory(listOf(BudgetEntry(weekStart - 7, 60))), weekStart - 7, today,
            listOf(AppMinutes("com.instagram.android", 120)), intentionalOpens = 3, avoidedOpens = 9,
        )
    }

    @Test
    fun reportAcceptsTightening() {
        val report = fullWeekReport()
        assertEquals(PolicyAction.TIGHTEN, report.proposal.action)
        var decided: Boolean? = null
        val item = ReportItem(report, decision = null, labels = mapOf("com.instagram.android" to "Instagram"), actionable = true)
        rule.setContent { AlphaTheme { ReportScreen(listOf(item), twoPane = false) { _, accept -> decided = accept } } }
        rule.onNodeWithText("Accept").performScrollTo().performClick()
        assertNotNull(decided)
        assertEquals(true, decided)
    }

    @Test
    fun reportEmptyState() {
        rule.setContent { AlphaTheme { ReportScreen(emptyList(), twoPane = false) { _, _ -> } } }
        rule.onNodeWithText("Sunday at 20:00", substring = true).assertIsDisplayed()
    }
}
