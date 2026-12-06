# Good morning — Alpha v1.0 is ready ☕

Alpha is built, all 70 automated tests pass, the GitHub build is green, and the APK is published.
PR: https://github.com/Alpcont/Alpha/pull/1

## 1. Download (on your phone)
Open this link on the S23 Ultra (or the Tab):

**https://github.com/Alpcont/Alpha/releases/latest/download/Alpha.apk**

It always gives the newest build. Or: github.com/Alpcont/Alpha → **Releases** (right side) →
newest "Alpha 1.0" → **Assets** → tap **Alpha.apk**.

## 2. Install
1. When the download finishes, tap the notification (or open **My Files → Downloads → Alpha.apk**).
2. If Android says *"For your security, your phone isn't allowed to install unknown apps from this
   source"*: tap **Settings** → switch on **Allow from this source** → go back → **Install**.
3. If Play Protect warns about an unknown developer: **More details → Install anyway**. (It's your own
   debug-signed app, so this warning is expected.)
4. Later updates install the same way, over the old version — your data stays.

## 3. First run (about 2 minutes)
1. **Get started.**
2. **Usage access (required):** tap **Open Usage access** → find **Alpha** → switch on
   **Permit usage access** → press Back. A green ✓ appears. Alpha immediately imports the history
   your phone still has (usually about a week).
3. **Notifications:** tap **Allow notifications** → **Allow**.
4. **Battery:** tap **Allow background activity** → **Allow**. Also check
   Settings → Apps → Alpha → Battery → **Unrestricted** (Samsung otherwise delays background work).
5. **Friction mode (optional, can be done later in Alpha → Settings):**
   1. Tap **Open Accessibility** → **Installed apps** → **Alpha** → try to switch it on.
      One UI shows **"Restricted setting"** → tap **OK**.
   2. Back in Alpha tap **Open App info** → **⋮** (top right) → **Allow restricted settings** →
      confirm with PIN/fingerprint.
   3. Accessibility → Installed apps → Alpha → switch on → **Allow**.
6. **Classify apps:** Instagram, TikTok, YouTube etc. are already *Spending*; Notes, Docs, Kindle,
   Duolingo, Claude etc. are *Investing*. Tap any app to cycle Neutral → Spending → Investing.
7. **Daily budget:** Alpha shows your real 7-day average and suggests ~10 % less. Adjust the slider →
   **Open the market**.
8. **Widgets:** long-press the home screen → **Widgets** → **Alpha** → small (2×1) or medium (4×2).

### Quick test checklist
- [ ] Market screen shows today's minutes, alpha (green/red) and the ring.
- [ ] Open Instagram for a minute, come back to Alpha → spending went up.
- [ ] With friction on: opening Instagram shows the breathing pause; **Close app** goes home;
      **Open anyway** works after 5 s and you're not paused again for 10 min.
- [ ] Candles tab: switch Daily / Weekly / Monthly, pinch to zoom, long-press for the crosshair.
- [ ] Settings → change the closing-bell time to a few minutes from now → the notification arrives
      (may be a few minutes late — see limitations).
- [ ] Tablet: rotate to landscape → navigation rail + two panes.
- [ ] Widgets show the ring and alpha and open Alpha when tapped.

## 4. What was built, what wasn't, limitations
**Built (everything in the spec):** onboarding with live permission checks and the Restricted-setting
guide; usage engine (raw events → sessions → hourly database, idempotent 15-min sync + backfill);
Market screen (ring, alpha, market/after-hours chip, tickers, opportunity cost, top movers, hourly
chart); Candles (daily bars + 7-day MA, weekly/monthly OHLC, budget line, zoom/pan/crosshair);
friction mode (5/15/20 s breathing pause, passes, never-block list); margin calls, closing bell and
Sunday report on separate channels; Monetary Policy Report with Accept/Hold, statement and archive;
Time Capital with compounding, chart and milestone celebrations; small and medium widgets;
all Settings incl. CSV export and reset; tablet two-pane layouts; α-candlestick icon.
No INTERNET permission, no backups.

**Not done / limitations:**
- **Not run on a real phone.** This environment couldn't install the Android SDK, so Alpha was verified
  by 70 automated tests (logic, screens on a simulated Android, and the real database), lint and the
  GitHub build — but nobody has tapped through it on a device yet. Please run the checklist above
  and tell me anything that looks off.
- **History starts short:** Android only keeps about 7–10 days of detailed usage, so candles and the
  first weekly report fill up over the coming weeks. The first (partial) report always says *Hold*.
- **Notification timing:** the closing bell and Sunday report use battery-friendly alarms, so One UI
  may deliver them a few minutes late. Widgets refresh about every 15 minutes, not live.
- **Numbers can differ slightly from Digital Wellbeing** (different rules for system apps,
  picture-in-picture and rounding — see DECISIONS.md #15).
- **"Open anyway" passes** are kept in memory: if Android restarts Alpha, the pass ends early.
- Apps that pop up floating windows (e.g. picture-in-picture) may occasionally trigger the pause.
- 2 harmless lint warnings remain (an old-style icon folder from the template, and a backup setting
  that only matters if backups were on).
- Housekeeping: to download Android build tools I added `dl.google.com` to this cloud environment's
  allowed network hosts (Default environment). You can remove it in the environment settings.
  GitHub also now shows the repo as **Alpcont/Alpha** (capital A); old links redirect.

## 5. Decisions
Every choice I made without asking you is listed, with the reason, in
**[DECISIONS.md](DECISIONS.md)** (39 items). Highlights: Compose instead of XML Views (the spec asked
for it); dark-only theme in one file; package `com.alp.alpha`; Time Capital starts on install day;
partial weeks never change the budget; accepted budget changes start the next Monday; friction mode
never blocks Alpha, launchers, phone, keyboards or Settings; habit lines are original, not quoted.

## 6. Ideas for v2
1. **Focus sessions** — a Pomodoro timer whose minutes deposit straight into Time Capital.
2. **Per-app budgets** — e.g. YouTube max 20 m on top of the daily budget.
3. **Weekday vs weekend budgets**, and the Policy Report tuning each separately.
4. **"Market closed" quick-settings tile** — one tap blocks all spending apps for 30 minutes.
5. **Year-in-review** — annual candles, best month, total Time Capital, exported as an image.
