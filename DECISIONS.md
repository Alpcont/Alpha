# Decisions log

Choices made while building Alpha overnight without being able to ask. Each one is
easy to change later — tell Claude which one you'd like different.

## Repository & build
1. **Repo.** The session started with no Alpha repo. `Alpcont/alpha` was created (by you, empty and public; GitHub now shows it as `Alpcont/Alpha`).
   `main` was seeded with an exact copy of `android-template` (commit marked `[skip ci]` so it didn't
   publish a "MyApp" release); all Alpha work is on `claude/alpha-v1` and comes in through the PR.
2. **Package / id:** `com.alp.alpha` — the template pattern `com.alp.<appname>` (WalkBreak, Summit and
   Compound all use `com.alp.*`). Versions: `versionCode 1`, `versionName "1.0"`.
3. **Compose instead of XML Views.** CLAUDE.md says Views unless asked; the spec asks for Compose,
   Room, DataStore, WorkManager and Glance, so those win.
4. **Dark-only.** CLAUDE.md says light + dark; the spec says dark-only for now. All colours live in
   `ui/theme/Theme.kt`, so a light theme is a one-file change later.
5. **Toolchain kept** at AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 / SDK 35 (CLAUDE.md: don't upgrade).
   Libraries are pinned to late-2024 releases built for that toolchain (Compose BOM 2024.12.01,
   Room 2.6.1, Lifecycle 2.8.7, WorkManager 2.9.1, Glance 1.1.1, DataStore 1.1.1) rather than the
   newest ones, which need Kotlin 2.1+/AGP 8.9+.
6. **More files than CLAUDE.md's "2–4 Kotlin files".** The spec asks for a data / domain / ui split and
   unit-tested pure calculators, so related code is grouped into ~25 files.
7. **Local builds.** This sandbox can't install the Android SDK (it would have had to accept the SDK
   licence on your behalf), so the pure-Kotlin domain tests were run locally on a plain JVM and the
   full Android build (tests + lint + APK) was verified on GitHub Actions.
8. **CI.** The workflow now runs `testDebugUnitTest lintDebug assembleDebug` on every push to any branch
   and on manual dispatch, uploads an artifact called `Alpha-apk`, and — exactly like the template —
   publishes a GitHub Release marked *latest* for pushes to `main`. Feature-branch pushes upload the
   artifact only (so half-finished builds never become "latest"). One addition: the first `main` build
   of each version also creates a plain release named after the version (`v1.0`), as the spec asked;
   the "latest" link keeps pointing at the newest build.
9. **Font.** JetBrains Mono (SIL Open Font License, licence file included) is bundled for figures to
   get the "calm trading terminal" look with true tabular numerals. ~0.6 MB.

## Privacy & data
10. **No INTERNET permission, no backup.** `allowBackup="false"` so your usage history never leaves the
    phone through Google backup either; CSV export via the share sheet is the only way data goes out.
    (The APK also lists `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE`, added
    automatically by WorkManager; none of them allows network access.)
11. **Package visibility.** Uses `<queries>` for launcher (and home-screen) intents — not
    `QUERY_ALL_PACKAGES`. Apps without a launcher icon are still measured but don't show in the list.
12. **Storage.** Room for per-app, per-hour usage, app classes, budget history, friction events and
    policy decisions; DataStore for settings and the sync bookmark. Schema version 1.

## Usage engine
13. **Source of truth = `UsageStatsManager.queryEvents`**, turned into sessions by pure-Kotlin code
    (`domain/Sessions.kt`) that is unit-tested. Rules: an app is in front from RESUMED until its last
    activity PAUSED/STOPPED; screen off and shutdown close everything; a PAUSED with no RESUMED (app
    was already open when the window started) counts from the window start; an app still open counts
    up to "now"; sessions are cut at every hour and midnight.
14. **Idempotent sync.** Each run re-reads events from the last full hour (with 12 h of lookback so
    open sessions are paired) and *replaces* those hours in the database in one transaction. Running
    it twice never double-counts. First run asks Android for 45 days of history; most phones only keep
    about 7–10 days of detailed events, so expect roughly a week of history on day one.
15. **Why numbers can differ a little from Digital Wellbeing:** DW hides some system apps, counts
    picture-in-picture and split-screen differently, and rounds per app. Alpha counts the app in front,
    by the minute, from raw events. Expect differences of a few minutes per day.
16. **Sync timing.** Every 15 min via WorkManager (Android's minimum) + every time you open Alpha. When
    a spending app is open and the next margin-call level is less than 15 min away, a one-off check is
    scheduled exactly for that moment.
17. **Alpha itself is Neutral** (and so are Settings, the launcher, dialer etc. unless you change them).
    Unknown apps default to Neutral; games (Play category GAME) default to Spending.

## Metrics
18. **After-hours** = Spending + Investing minutes inside the window (default 00:00–06:00, whole hours).
    It's shown separately and still counts toward the daily budget.
19. **Streak** = consecutive finished days under budget, ending yesterday. If today is already over
    budget the streak shows 0 (it's broken, not paused).
20. **Budget history.** Budget changes apply from today and are stored with their start day, so past
    days, candles and reports keep the budget that was in force then.
21. **Budget suggestion** = real 7-day average × 0.9, rounded to the nearest 5 min (5–720). No history → 60.
22. **Time Capital** starts on your install day (no back-dated windfall from history), is recalculated
    from scratch with the *current* rate whenever you change it, and never goes below 0.
23. **Opportunity cost** shows one decimal under 10 units, whole numbers above ("1.9 Pomodoros · 31 book pages").
24. **Candle colours** follow your rule: a candle is GREEN when spending *fell* during the period
    (close < open), RED when it rose. A week opens with Monday's spending and closes with Sunday's.

## Weekly report
25. **Partial weeks hold.** If the week has fewer than 7 days of data (e.g. your first week), the
    report is still written but policy is HOLD and there are no buttons.
26. **Accepted changes start next Monday** (or today if that's later), so a decision never rewrites a
    week that's already been judged.
27. **Statements** are generated from fixed templates (no internet, no AI) and are deterministic for the
    same numbers.

## Notifications
28. **Three channels** (Margin calls = high importance; Closing bell; Policy report) so you can mute
    each in Android settings. Margin calls fire once per level per day; if you jump from 40 % to 85 %
    in one sync you get one notification for 80 %, not two.
29. **Inexact alarms** (`setAndAllowWhileIdle`) for the closing bell and Sunday report — no exact-alarm
    permission needed; One UI may deliver them a few minutes late. The 15-min sync also sends them if
    an alarm was dropped. Alarms are re-armed after reboot, app update and time-zone changes.

## Friction mode
30. **Only window-change events** are received (`typeWindowStateChanged`), with no access to screen
    content (`canRetrieveWindowContent=false`). Battery cost is one map lookup per app switch.
31. **Never blocked:** Alpha, every launcher, phone/dialer and in-call screens, System UI, Settings,
    permission dialogs and keyboards — whatever class you give them.
32. **No loops:** the same app can't trigger twice within 2 s, "Close app" goes home and marks the app,
    and "Open anyway" gives a pass (default 10 min). Passes live in memory: if Android restarts Alpha
    the pass simply ends and the next open pauses again.
33. **When a pass runs out while you're still in the app**, the pause comes back once.
34. **Pause lengths:** normal = your setting (default 5 s); over budget at least 15 s with "Accept
    margin call"; after-hours at least 20 s with "Market closed — go to sleep". "Close app" is always
    available immediately; back button = Close app.
35. **Habit lines** are 32 short original lines written for Alpha (in `domain/Friction.kt`) — none
    are quoted from any book.

## UI & widgets
36. **Navigation:** bottom bar on phones; navigation rail on tablets/unfolded (≥600 dp) with two-pane
    layouts from 720 dp (the Tab S9 FE+ in landscape and portrait).
37. **Time Capital** lives in a bottom sheet opened from its ticker on the Market screen, rather than a
    fifth tab — the spec's bottom nav has four tabs.
38. **Widgets** (Glance): small 2×1 (ring + alpha) and medium 4×2 (ring, alpha, streak, top app,
    opportunity cost). The ring is drawn into a bitmap because widgets can't draw arcs. They refresh
    after every sync (≈15 min) and when you open Alpha.
39. **Settings → app classes** shows launchable apps sorted by last-7-day use, with search.
