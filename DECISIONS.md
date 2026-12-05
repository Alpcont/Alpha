# Decisions log

Choices made while building Alpha overnight without being able to ask. Each one is
easy to change later — tell Claude which one you'd like different.

## Repository & build
1. **Repo.** The session started with no Alpha repo. `Alpcont/alpha` was created (by you, empty and public).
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
   artifact only (so half-finished builds never become "latest").
9. **Font.** JetBrains Mono (SIL Open Font License, licence file included) is bundled for figures to
   get the "calm trading terminal" look with true tabular numerals. ~0.6 MB.
