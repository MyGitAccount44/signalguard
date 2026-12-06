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
| M1: Scaffold & Build Config | `milestone-1` | Merged to `main` | PASS (`9a77f39`) | `9a77f39` |
| M2: Pure Kotlin Filter Engine | `milestone-2` | QA PASS (48/48 tests) | Ready for Lead (`PR #15`) | `60a30f5` |
| M3: Persistence (Room + DataStore) | `milestone-3` | Pending | Pending | - |
| M4: TDLib Integration & Auth Flow | `milestone-4` | Pending | Pending | - |
| M5: Foreground Service & Reliability | `milestone-5` | Pending | Pending | - |
| M6: Jetpack Compose UI (M3) | `milestone-6` | Pending | Pending | - |
| M7: E2E QA & Release Packaging | `milestone-7` | Pending | Pending | - |

## Ticket Board
| ID | GH Issue / PR | Milestone | Tier | Role | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `M1-ALL` | - | M1 | `flash_lite` / `flash` | `dev` + `qa` | `T-101..T-108`: Gradle 8.10.2, catalog, BuildConfig secrets, AppContainer/Compose scaffold, CI, QA (`BUG-101`, `BUG-102` fixed) | Merged (`9a77f39`) |
| `T-201` | `#3` / `PR #9` | M2 | `flash_lite` | `dev_worker` | Pure Kotlin domain models (`domain/model/`) & repository interfaces (`domain/repository/`) | Merged (`b475e0b`) |
| `T-202` | `#4` / `PR #10` | M2 | `flash_lite` | `dev_worker` | `TelegramClient`, `AuthState`, `ConnectionState`, `NoOpTelegramClient` (`data/telegram/`) & in-memory repositories (`data/repository/`) | Merged (`e1656f6`) |
| `T-203` | `#5` / `PR #11` | M2 | `flash` | `dev_worker` | `MessageFilterRule`, lazy memoized `FilterContext`, `FilterPipeline`, and all 9 DM filter rules (`domain/filter/`) | Merged (`ab5d0af`) |
| `T-204` | `#6` / `PR #12` | M2 | `inherit` | `dev_worker` | `ActionThrottler`, `EventProcessor` (DM + GroupAdd + `unblockAndAllow`), and `AppContainer` DI wiring | Merged (`528784a`) |
| `T-205` | `#7` / `PR #13` | M2 | `flash` | `dev_worker` | Comprehensive JVM unit test suite (`FakeTelegramClient`, `FilterPipelineTest`, `ActionThrottlerTest`, `EventProcessorTest`) | Merged (`7d96cdb`) |
| `T-206` | `#8` / `PR #14` | M2 | `flash` | `qa_worker` | Milestone 2 QA invariant audit (`domain/` purity, safety guards), `InMemoryRepositoriesTest`, `testDebugUnitTest` & `assembleDebug` | Merged (`3a3bfc6`) |
| `T-207` | `#17` / `PR #18` | M2 | `flash` | `dev_worker` | Fix `BUG-201` (#16): fail-open `unverified_self_guard` when `currentUserId <= 0L`, official/unverified `fastBypass`, regression tests | Merged (`46c18e2`) |

## Bug Tracker (`BUG-*` synced with GitHub Issues)
| Bug ID | GH Issue | Milestone | Found By | Summary | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `BUG-101` | `#1` | M1 | `qa_worker` (`T-104`) | `app/build.gradle.kts` uses `"Int"` instead of Java primitive `"int"` in `buildConfigField` | Closed (`fe2e8bd`) |
| `BUG-102` | `#2` | M1 | `qa_worker` (`T-106`) | Direct `repo.maven.apache.org` hits HTTP 429 during `testDebugUnitTest`; add Google Maven Central mirror | Closed (`73a80d0`) |
| `BUG-201` | `#16` | M2 | `Lead` (`PR #15` audit) | `SystemAndSelfRule` & `EventProcessor` missing fail-open guard when `currentUserId <= 0L` and official burst `fastBypass` | Closed (`46c18e2`, `PR #18`) |
