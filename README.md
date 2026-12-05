# Alpha — beat your own benchmark

Alpha is a private, 100 % offline screen-time app that treats your attention like capital. You
sort your apps into **spending** (feeds, videos, games), **investing** (notes, reading, courses) and
neutral, and set a daily **budget** for spending. Your **alpha** is how far you beat that budget.
Alpha shows today like a calm trading terminal (budget ring, tickers, opportunity cost, top movers,
hourly chart), your history as weekly/monthly **candles**, warns you with **margin calls** at
50/80/100 %, rings the **closing bell** every evening, and publishes a **Monetary Policy Report**
every Sunday that proposes tightening or loosening your budget. Saved minutes compound into
**Time Capital**. An optional **friction mode** puts a short breathing pause in front of spending
apps. Two home-screen widgets show the ring and alpha. No internet permission, no accounts —
your data never leaves the phone.

## Download

**https://github.com/Alpcont/Alpha/releases/latest/download/Alpha.apk**

(Open the link on your phone, tap the downloaded file, allow installs from your browser if asked.)

## Phone setup
1. **Usage access** (required) — Alpha opens the right Settings page; switch Alpha on.
2. **Notifications** — for margin calls, the closing bell and the Sunday report.
3. **Battery → Unrestricted** — Samsung otherwise delays background syncs.
4. **Friction mode** (optional) — Settings → Accessibility → Installed apps → Alpha.
   If it's greyed out ("Restricted setting"): Settings → Apps → Alpha → ⋮ (top right) →
   **Allow restricted settings**, then try again.
5. Widgets: long-press the home screen → Widgets → Alpha.

## Glossary
| Term | Meaning |
| --- | --- |
| Spending | Time in consumption apps (counts against the budget) |
| Investing | Time in learning/creating apps |
| Budget | Max spending minutes per day (default 60) |
| Alpha | Budget − spending (green = under budget) |
| Margin call | Notification at 50 / 80 / 100 % of the budget |
| After-hours | 00:00–06:00 by default, tracked separately |
| Closing bell | Daily one-line summary (23:00 by default) |
| Monetary Policy Report | Sunday weekly review with a budget proposal |
| Time Capital | Saved minutes, compounding daily (motivational) |

## For developers
Kotlin · Jetpack Compose · Material 3 · Room · DataStore · WorkManager · Glance.
`domain/` is pure Kotlin with unit tests; `data/` talks to Android; `ui/`, `friction/`, `widget/`.
Every push builds on GitHub Actions (`testDebugUnitTest lintDebug assembleDebug`) and uploads the
`Alpha-apk` artifact; pushes to `main` also publish the release above.
See [DECISIONS.md](DECISIONS.md) for every design choice and [PLAN.md](PLAN.md) for the build plan.

## Ideas for later
- Focus sessions (Pomodoro) that deposit straight into Time Capital
- Per-app budgets ("YouTube max 20 m") on top of the daily one
- Light theme and Material You colours
- On-device backup/restore file (still no internet)
- Weekday vs weekend budgets
- Quick-settings tile to start a 30-minute "market closed" block
