# Project Governance & Ticket Tracker

## Lead State & Architecture Decisions
- **Hierarchy:** Lead (`Carbon Medium`, continuous) → Dev Manager (`Carbon Medium`, rotated fresh per milestone) → Dev & QA Workers (triaged per ticket + archived via `kill` immediately on completion).
- **Worker Model Triage Rubric:**
  - `flash_lite`: Simple configs, static docs, pure DTO/enum boilerplate.
  - `flash`: Standard coding & QA (~80% of tickets: filter rules, Room DAOs, DataStore, Service, Compose UI, unit/Robolectric tests).
  - `inherit` (`Carbon Medium`): Complex concurrency (`EventProcessor`/`ActionThrottler`), TDLib JNI/state machine (`TdLibClientImpl`), tricky merge/R8 issues, or 1-strike escalation from `flash`.
- **Workspace & Branch Isolation:**
  - Subagent tool calls MUST use `Workspace = "inherit"`.
  - Filesystem isolation uses `git worktree` under `/home/antigravity/worktrees/<ticket-id>` (branch `ticket/<ticket-id>`), capped at **2–3 concurrent workers per wave** on disjoint packages.
  - Dev Manager merges ticket branches into `milestone-<N>`, runs QA, cleans up worktrees/ticket branches, and archives all child subagents before reporting to Lead.
  - Lead runs independent prod-testing on `milestone-<N>`, merges to `main`, pushes to `origin`, and rotates a fresh Dev Manager for `milestone-<N+1>`.
- **Bug Policy (Hybrid):** Work tickets (`T-*`) live in this file; bugs (`BUG-*`) found in QA or Lead prod-testing are tracked BOTH here and as GitHub Issues via `gh issue`.
- **VM Build Facts:** `ANDROID_HOME=/opt/android-sdk` (`android-35`, `build-tools/35.0.0`), JDK 21, system `gradle` at `/usr/share/gradle/bin/gradle`. Redirect verbose Gradle logs to `/tmp/*.log` to conserve tokens.

## Milestone Status
| Milestone | Branch | Status | Lead Prod-Test | Commit |
| :--- | :--- | :--- | :--- | :--- |
| M1: Scaffold & Build Config | `milestone-1` | Ready for Lead Review | Pending | `73a80d0` |
| M2: Pure Kotlin Filter Engine | `milestone-2` | Pending | Pending | - |
| M3: Persistence (Room + DataStore) | `milestone-3` | Pending | Pending | - |
| M4: TDLib Integration & Auth Flow | `milestone-4` | Pending | Pending | - |
| M5: Foreground Service & Reliability | `milestone-5` | Pending | Pending | - |
| M6: Jetpack Compose UI (M3) | `milestone-6` | Pending | Pending | - |
| M7: E2E QA & Release Packaging | `milestone-7` | Pending | Pending | - |

## Ticket Board
| ID | Milestone | Tier | Role | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `T-101` | M1 | `flash_lite` | `dev_worker` | Gradle Wrapper 8.10.2, `settings.gradle.kts`, `gradle.properties`, and `.github/workflows/ci.yml` | Done (`3cb61c6`) |
| `T-102` | M1 | `flash` | `dev_worker` | Version catalog `libs.versions.toml`, root & `app/build.gradle.kts` with `BuildConfig` secrets + release guard | Done (`308c52c`) |
| `T-103` | M1 | `flash` | `dev_worker` | `ShieldApplication`, `AppContainer`, `MainActivity` M3 scaffold, `AndroidManifest.xml`, and unit tests | Done (`7461b7c`) |
| `T-104` | M1 | `flash` | `qa_worker` | Milestone 1 QA audit, secrets hygiene check, `testDebugUnitTest` & `assembleDebug` verification | Done (Filed `BUG-101`) |
| `T-105` | M1 | `flash_lite` | `dev_worker` | Fix `BUG-101`: use Java primitive `"int"` in `buildConfigField` for `TELEGRAM_API_ID` | Done (`fe2e8bd`) |
| `T-106` | M1 | `flash` | `qa_worker` | Re-verify Milestone 1 after `BUG-101` fix (`assembleDebug` & release guard PASS; filed `BUG-102`) | Done |
| `T-107` | M1 | `flash_lite` | `dev_worker` | Fix `BUG-102`: add Google Maven Central mirror to `settings.gradle.kts` & Robolectric repo URL | Done (`73a80d0`) |
| `T-108` | M1 | `flash` | `qa_worker` | Final Milestone 1 QA verification (`testDebugUnitTest`, `assembleDebug`, release guard) | Done (PASS) |

## Bug Tracker (`BUG-*` synced with GitHub Issues)
| Bug ID | GH Issue | Milestone | Found By | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `BUG-101` | `#1` | M1 | `qa_worker` (`T-104`) | `app/build.gradle.kts` uses `"Int"` instead of Java primitive `"int"` in `buildConfigField` | Closed (`fe2e8bd`) |
| `BUG-102` | `#2` | M1 | `qa_worker` (`T-106`) | Direct `repo.maven.apache.org` hits HTTP 429 during `testDebugUnitTest`; add Google Maven Central mirror | Closed (`73a80d0`) |
