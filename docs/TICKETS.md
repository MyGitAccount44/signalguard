# Project Governance & Ticket Tracker

## Lead State & Architecture Decisions
- **Hierarchy:** Lead (`Carbon Medium`, continuous) → Dev Manager (`Carbon Medium`, rotated fresh per milestone) → Dev & QA Workers (triaged per ticket + archived via `kill` immediately on completion).
- **Worker Model Triage Rubric:**
  - `flash_lite`: Simple configs, static docs, pure DTO/enum boilerplate.
  - `flash`: Standard coding & QA (~80% of tickets: filter rules, Room DAOs, DataStore, Service, Compose UI, unit/Robolectric tests).
  - `inherit` (`Carbon Medium`): Complex concurrency (`EventProcessor`/`ActionThrottler`), TDLib JNI/state machine (`TdLibClientImpl`), tricky merge/R8 issues, or 1-strike escalation from `flash`.
- **Workspace, GitHub Issues & PR Policy:**
  - Subagent tool calls MUST use `Workspace = "inherit"`.
  - Create a **GitHub Issue** (`gh issue create`) for EVERY work ticket (`T-*`, including QA) and EVERY bug (`BUG-*`).
  - Isolate concurrent workers (`max 2–3 per wave` on disjoint packages) via `git worktree` under `/home/antigravity/worktrees/<ticket-id>` (branch `ticket/<ticket-id>`).
  - Push each `ticket/<ticket-id>` branch, merge into `milestone-<N>` via **GitHub Pull Request** (`gh pr create` + `gh pr merge`), close the Issue, and immediately archive (`kill`) child subagents.
  - Open a Milestone PR (`milestone-<N>` -> `main`) for Lead prod-testing; Lead merges via `gh pr merge` and rotates a fresh Dev Manager for `milestone-<N+1>`.
- **VM Build Facts:** `ANDROID_HOME=/opt/android-sdk` (`android-35`, `build-tools/35.0.0`), JDK 21, system `gradle` at `/usr/share/gradle/bin/gradle`. Redirect verbose Gradle logs to `/tmp/*.log` to conserve tokens.

## Milestone Status
| Milestone | Branch | Status | Lead Prod-Test | Commit / PR |
| :--- | :--- | :--- | :--- | :--- |
| M1: Scaffold & Build Config | `milestone-1` | Merged to `main` | PASS (`9a77f39`) | `9a77f39` |
| M2: Pure Kotlin Filter Engine | `milestone-2` | Merged to `main` | PASS (`48/48` tests) | `PR #15` (`c0b4d7f`) |
| M3: Persistence (Room + DataStore) | `milestone-3` | Merged to `main` | PASS (`68/68` tests) | `PR #31` (`85dfbb2`) |
| M4: TDLib Integration & Auth Flow | `milestone-4` | Merged to `main` | PASS (`86/86` tests + 4 ABIs) | `PR #41` (`07a1e02`) |
| M5: Foreground Service & Reliability | `milestone-5` | Merged to `main` | PASS (`107/107` tests) | `PR #53` (`d6c67cb`) |
| M6: Jetpack Compose UI (M3) | `milestone-6` | Merged to `main` | PASS (`134/134` tests) | `PR #68` (`2420b9e`) |
| M7: E2E QA & Release Packaging | `milestone-7` | Merged to `main` | PASS (`139/139` tests + R8 Signed APK) | `PR #79` (`4179613`) |
| M8: Zero-Install GH Actions Release APK | `milestone-8-gh-release` / `milestone-8-hotfix` | Merged to `main` (`ef4bc8b`) | PASS (`139/139` QA with real & dummy secrets) | `PR #82`, `PR #83`, `PR #86`, `PR #87` |
| M9: Optional Notify for Allowed DMs | `milestone-9-allowed-dm-notify` | Ready for Lead PR Review | PASS (`153/153` tests, `assembleDebug`, `lintDebug`) | Pending Milestone PR |

## Ticket Board
| ID | GH Issue / PR | Milestone | Tier | Role | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `M1-ALL` | `#1..#2` | M1 | `flash_lite` / `flash` | `dev` + `qa` | `T-101..T-108`: Gradle 8.10.2, catalog, BuildConfig secrets, AppContainer/Compose scaffold, CI, QA (`BUG-101`, `BUG-102` fixed) | Merged (`9a77f39`) |
| `M2-ALL` | `#3..#18` / `PR #15` | M2 | `flash_lite` / `flash` / `inherit` | `dev` + `qa` | `T-201..T-207`: Pure Kotlin models, `TelegramClient` seam, `FilterPipeline` + 9 rules, `ActionThrottler`, `EventProcessor`, 48 JVM tests (`BUG-201` #16 fixed) | Merged (`PR #15`) |
| `M3-ALL` | `#19..#24` / `PR #25..#31` | M3 | `flash_lite` / `flash` | `dev` + `qa` | `T-301..T-306`: Room `ShieldDatabase` (`blocked_events` + 30d/500-cap prune, `local_allowlist`), DataStore `SettingsStore`, `AppContainer` DI, 68 JVM/Robolectric tests | Merged (`PR #31`) |
| `M4-ALL` | `#32..#40` / `PR #41` | M4 | `flash_lite` / `flash` / `inherit` | `dev` + `qa` | `T-401..T-404`: TDLib `1.8.56` AAR (`libtdjni.so` 4 ABIs), `TdRawClient` seam, `TdLibClientImpl` auth/warm-up/flow/mutations, 86 tests (`BUG-401` #37 fixed) | Merged (`PR #41`) |
| `M5-ALL` | `#42..#52` / `PR #53` | M5 | `flash_lite` / `flash` | `dev` + `qa` | `T-501..T-505`: `ShieldForegroundService` (API 34+ `specialUse`, `START_STICKY`, 24h prune), `BootCompletedReceiver`, `BatteryOptimizationHelper`, 107 tests (`BUG-501` #52 fixed) | Merged (`PR #53`) |
| `M6-ALL` | `#54..#60` / `PR #61..#68` | M6 | `flash_lite` / `flash` | `dev` + `qa` | `T-601..T-607`: M3 Compose Auth/Onboarding, Dashboard, Blocked Log, Settings/Allowlist, Nav shell, 134 tests | Merged (`PR #68`) |
| `M7-ALL` | `#69..#78` / `PR #79` | M7 | `flash_lite` / `flash` | `dev` + `qa` | `T-701..T-705`: `BUG-601` #69 logout/manifest hardening, R8 TDLib JNI keep rules + signing, full-stack `EndToEndScenarioTest`, sideload guide, 139 tests | Merged (`PR #79`) |
| `T-801` | `#80` / `PR #82` | M8 | `flash_lite` | `dev_worker` | `.github/workflows/release-apk.yml` (1-click signed APK + keystore bootstrap + GH Release) & Option A Windows docs | Merged (`PR #82`) |
| `T-802` | `#81` | M8 | `flash` | `qa_worker` | YAML validation, secret-masking/security audit, env-var cross-check, and `139/139` `testDebugUnitTest` check | Verified (`PASS`) |
| `T-803` | `#85` / `PR #86` | M8 | `flash` | `dev` + `qa` | `ScaffoldInitializationTest` secret tolerance, `-Xmx4096m` (`MaxMetaspaceSize=1024m`), isolated R8 release step (`run_tests` default `false`), and `139/139` QA pass with real secrets | Merged (`PR #86`) |
| `T-910` | `#94` / `PR #98` | M9 | `flash` | `dev_worker` | `notifyAllowedDms` domain flag, `SettingsStore`, pure-Kotlin `AllowedMessageNotifier`, `EventProcessor` wiring, `ALLOWED_DM_CHANNEL_ID`, `v0.1.1` (`versionCode=2`) | Merged (`PR #98`) |
| `T-911` | `#95` / `PR #100` | M9 | `flash` | `dev_worker` | `AndroidAllowedMessageNotifier` (permission-safe, ID >= 20000, `tg://` deep link + fallback), `AppContainer` DI wiring & Robolectric tests | Merged (`PR #100`) |
| `T-912` | `#96` / `PR #99` | M9 | `flash` | `dev_worker` | Smart Notifications Settings UI (`switch_notify_allowed_dms`, hint card, channel settings button), `SettingsViewModel` & Compose UI tests | Merged (`PR #99`) |
| `T-913` | `#97` | M9 | `flash` | `qa_worker` | M9 invariant audit (`0` `android.*` in `domain/`), `153/153` `testDebugUnitTest`, `assembleDebug`, `lintDebug` | Verified (`PASS`) |

## Bug Tracker (`BUG-*` synced with GitHub Issues)
| Bug ID | GH Issue | Milestone | Found By | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `BUG-101` | `#1` | M1 | `qa_worker` (`T-104`) | `app/build.gradle.kts` uses `"Int"` instead of Java primitive `"int"` in `buildConfigField` | Closed (`fe2e8bd`) |
| `BUG-102` | `#2` | M1 | `qa_worker` (`T-106`) | Direct `repo.maven.apache.org` hits HTTP 429 during `testDebugUnitTest`; add Google Maven Central mirror | Closed (`73a80d0`) |
| `BUG-201` | `#16` | M2 | `Lead` (`PR #15` audit) | `SystemAndSelfRule` & `EventProcessor` missing fail-open guard when `currentUserId <= 0L` and official burst `fastBypass` | Closed (`46c18e2`, `PR #18`) |
| `BUG-401` | `#37` | M4 | `Dev Manager` (`PR #36` diff) | Missing `tdlib = "1.8.56"` entry under `[versions]` in `gradle/libs.versions.toml` | Closed (`bf72a14`, `PR #38`) |
| `BUG-501` | `#52` | M5 | `qa_worker` (`T-505`) | `StandardTestDispatcher` factory function used as field type instead of `TestDispatcher` in M5 Robolectric tests | Closed (`3be714f`, `PR #51`) |
| `BUG-601` | `#69` | M6/M7 | `Lead` (`PR #68` audit) | Reset `activatedAtEpochSec` & `lastProcessedMessageEpochSec` on Log Out and strip TDLib AAR legacy storage permissions | Closed (`PR #76`, `PR #78`) |
| `BUG-801` | `#84` | M8 | `Lead (Run #47968545966)` | `release-apk.yml` `ScaffoldInitializationTest` secret failure & `-Xmx2048m` combined Gradle GC stall | Closed (`PR #86`) |
| `BUG-901` | `#101` | M9 | `qa_worker` (`T-913`) | `EventProcessorTest.notifyAllowedDmsFalseNeverNotifiesAndPreservesLazySenderLookup` asserted empty `getUserCalls` for allowlisted `5004L` (checked by `SystemAndSelfRule` `isSupport`) | Closed (`PR #102`) |
