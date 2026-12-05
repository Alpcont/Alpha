# Alpha v1.0 — build plan

## What the app does (restated)
- Measures foreground time per app from Android's usage events, splits it into
  **spending** (consumption), **investing** and **neutral**, and stores hourly buckets
  in a local database so history outlives Android's retention window.
- Frames the day like a market: a daily **budget** for spending, **alpha** = budget − spending,
  after-hours tracking (00:00–06:00), margin-call / closing-bell / weekly-report notifications.
- Visualises history as TradingView-style **candles** (weekly/monthly OHLC, daily bars + 7-day MA).
- Optional **friction mode** (Accessibility service) puts a breathing pause screen in front of
  spending apps, with timed passes.
- Weekly **Monetary Policy Report** proposes tightening/loosening the budget;
  **Time Capital** compounds saved minutes. Glance widgets show the ring and alpha.
  100% offline: no INTERNET permission.

## Assumptions
- Single user, single device; no sync, no accounts.
- Day boundary = local midnight; weeks start Monday; 24-hour clock.
- Android keeps roughly 7–10 days of raw usage events; that's what backfill can import.
- The phone runs One UI (Android 14/15) with targetSdk 35 behaviour.

## Phases & checklist

### Phase 0 — Orient
- [x] Read CLAUDE.md, inspect template (AGP 8.7.3, Kotlin 2.0.21, Gradle 8.9, compile/target 35, min 26)
- [x] Repo `Alpcont/alpha` seeded with the template on `main`; work on `claude/alpha-v1`
- [x] PLAN.md, DECISIONS.md

### Phase 1 — Domain (pure Kotlin, unit-tested)
- [ ] Event → session conversion (midnight split, unpaired events, screen-off, open app)
- [ ] Hourly bucketing (idempotent replace-window sync)
- [ ] Default classifier (package names + game category + own `com.alp.*` apps)
- [ ] Alpha, streak, week-to-date alpha, top movers, after-hours minutes
- [ ] Opportunity-cost math + formatting
- [ ] Weekly / monthly candles (OHLC), 7-day moving average
- [ ] Time Capital (deposits, withdrawals, floor 0, compounding, milestones)
- [ ] Policy rule + weekly report + central-bank statement templates
- [ ] Friction pass expiry + pause length rules + habit lines
- [ ] CSV export builder

### Phase 2 — Build & CI
- [ ] Rename to Alpha / `com.alp.alpha`, adaptive α-candlestick icon
- [ ] Compose, Material 3, Room (KSP), DataStore, WorkManager, Glance — pinned versions
- [ ] Workflow: tests + lint + assemble on every branch & workflow_dispatch; artifact `Alpha-apk`;
      release on `main` kept from the template

### Phase 3 — Data
- [ ] Room schema: hourly buckets, app classes, budget history, friction log, policy decisions
- [ ] DataStore settings
- [ ] UsageStats reader (queryEvents), launchable apps via `<queries>` (no QUERY_ALL_PACKAGES)
- [ ] Sync engine: incremental + backfill, Mutex, watermark, WorkManager every 15 min + on open
- [ ] Notifications: margin calls 50/80/100 % (once/day each), closing bell, Sunday report; separate channels
- [ ] Inexact alarms for closing bell & Sunday report, re-armed on boot; worker fallback

### Phase 4 — UI
- [ ] Theme (dark only, one file), JetBrains Mono for figures
- [ ] Onboarding: usage access, notifications, battery, friction (+ restricted-setting guide),
      classification, budget suggestion
- [ ] Market: ring, alpha, status chip, tickers, opportunity cost, top movers, hourly chart
- [ ] Candles: weekly / monthly / daily+MA, budget line, pinch-zoom, pan, crosshair, legend
- [ ] Report: weekly report, policy buttons, statement, archive
- [ ] Time Capital sheet: line chart, explainer, milestones + celebration
- [ ] Settings: all knobs, searchable app classes, units editor, CSV export, reset
- [ ] Adaptive: navigation rail + two panes on the tablet

### Phase 5 — Friction mode & widgets
- [ ] AccessibilityService (window-state events only), never-block list, debounce, pass timer
- [ ] Pause activity: breathing countdown 5 / 15 / 20 s, margin-call & after-hours variants
- [ ] Glance widgets: small 2×1, medium 4×2; refreshed by sync + app open

### Phase 6 — Verify & deliver
- [ ] Robolectric / Compose UI tests for main screens
- [ ] CI green: testDebugUnitTest lintDebug assembleDebug
- [ ] README, WAKE_UP.md
- [ ] PR "Alpha v1.0" → merge → release
- [ ] Final line-by-line spec review
