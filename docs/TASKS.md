# Implementation Milestones & Agent Task List

Execute these milestones in order. Each milestone has concrete deliverables and acceptance criteria so coding agents can verify their work incrementally.

---

## Milestone 1: Android Project Scaffold & Build Config
**Goal:** A clean, compiling Kotlin + Jetpack Compose Android project with secrets wiring and test runners configured.

- [x] Initialize Gradle project (Kotlin DSL, Version Catalog `libs.versions.toml`).
- [x] Configure `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`, Compose Material 3, Coroutines, Room, DataStore, JUnit 5 / JUnit 4 + `kotlinx-coroutines-test`.
- [x] Read `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` from `local.properties` (or env vars) into `BuildConfig` with safe dummy defaults for debug unit tests.
- [x] Add `AppContainer` and `ShieldApplication` skeleton.
- [x] Add GitHub Actions workflow (`.github/workflows/ci.yml`) running `./gradlew testDebugUnitTest`.

**Acceptance Criteria:** `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` pass cleanly.

---

## Milestone 2: Pure Kotlin Filter Engine & Unit Tests
**Goal:** 100% JVM-tested filtering pipeline implementing all rules in [SPEC.md](SPEC.md) with v2 extensibility.

- [x] Define domain models (`ShieldSettings`, `EnforcementMode`, `IncomingEvent`, `UserProfile`, `FilterDecision`).
- [x] Implement `MessageFilterRule`, `FilterContext`, and `FilterPipeline`.
- [x] Implement all v1 rules in precedence order:
  - `ProtectionEnabledRule`, `TimestampGuardRule`, `SystemAndSelfRule`, `LocalAllowlistRule`, `ContactRule`, `StartedBotRule`, `PriorHistoryRule`, `MutualGroupRule`, `StrangerFallbackRule`.
- [x] Implement `ActionThrottler` (configurable/injectable delay for fast tests + burst deduplication).
- [x] Implement `EventProcessor` (DM + Stranger Group flows) using a fake `TelegramClient`.
- [x] Write comprehensive unit tests covering:
  - Official accounts (`777000`, `42777`, `isSupport`) never blocked.
  - Pre-activation messages ignored.
  - Contacts, prior history, started bots, local allowlist, and mutual group toggle.
  - All 3 enforcement modes (`BLOCK_AND_DELETE`, `ARCHIVE_AND_MUTE`, `SHADOW`).
  - Stranger group invite auto-leave + optional inviter block (and self-join allowed).
  - Burst deduplication (3 rapid messages from same stranger -> 1 block & 1 log entry).

**Acceptance Criteria:** All unit tests pass with `./gradlew testDebugUnitTest`.

---

## Milestone 3: Persistence Layer (Room + DataStore)
**Goal:** Local storage for settings, blocked event log (with 30-day / 500-row pruning), and local allowlist.

- [x] Implement `ShieldDatabase`, `BlockedEventEntity`, `BlockedEventDao` (including prune query).
- [x] Implement `LocalAllowlistEntity`, `LocalAllowlistDao`.
- [x] Implement `SettingsStore` backed by Jetpack DataStore (`Preferences`).
- [x] Wire persistence into `EventProcessor` and add unit tests for pruning and `Unblock & Allow` ordering.

**Acceptance Criteria:** Persistence unit tests pass; pruning respects 30-day and 500-entry caps.

---

## Milestone 4: TDLib Integration & Auth Flow
**Goal:** Concrete `TdLibClientImpl` implementing `TelegramClient` and full Telegram login state machine.

- [x] Add prebuilt Android TDLib AAR dependency in `app/build.gradle.kts` (with clear README instructions if manual AAR download is needed).
- [x] Implement `TdLibClientImpl`:
  - Auth state machine (`WaitTdlibParameters` -> `WaitPhoneNumber` -> `WaitCode` -> `WaitPassword` -> `Ready`).
  - `getMe()`, `getContacts()` cache warm-up, `getUser()`, `getChatHistory()`, `getGroupsInCommon()`.
  - `setMessageSenderBlockList()`, `deleteChat()`, `setChatNotificationSettings()`, `addChatToList()`, `leaveChat()`.
  - Native privacy helper: `getInvitePrivacyContactsOnly()` and `setInvitePrivacyContactsOnly()`.
  - `logOut()` and clean shutdown.
- [x] Map `UpdateNewMessage` (private DMs + `MessageChatAddMembers`) into domain `IncomingEvent` Flow.

**Acceptance Criteria:** App compiles with TDLib AAR, connects to Telegram, logs in via Phone + OTP (+ optional 2FA), and receives live `UpdateNewMessage` events.

---

## Milestone 5: Foreground Service & Reliability
**Goal:** Reliable background operation across screen-off, app swipe-away, and phone reboots.

- [x] Implement `ShieldForegroundService` (`START_STICKY`, `IMPORTANCE_MIN` notification channel, `specialUse` FGS declaration).
- [x] Implement `BootCompletedReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`).
- [x] Add periodic log pruning (once per 24h while service runs).
- [x] Add battery optimization status checker helper.

**Acceptance Criteria:** Service stays alive in background, survives app swipe-away, and restarts on device reboot when protection is enabled.

---

## Milestone 6: Jetpack Compose UI (Material 3)
**Goal:** Clean, intuitive UI suitable for non-technical friends & family.

- [x] **Onboarding & Auth screens:** Welcome, Phone input, OTP input, 2FA password input, Setup Checklist (Notification permission, Battery optimization exemption, 1-tap Native Invite Privacy toggle, Mode picker).
- [x] **Dashboard screen:** Connection status pill, Master On/Off switch, Enforcement Mode selector, weekly/total stats, battery optimization warning banner.
- [x] **Blocked Log screen:** Event cards with sender info, snippet, timestamp, action badge, **Unblock & Allow** button, and **Clear Log** button.
- [x] **Settings screen:** Mutual group toggle, Group protection toggles, Native Invite Privacy status/button, Local Allowlist management screen, Account info & Log Out.

**Acceptance Criteria:** Full end-to-end flow works smoothly on a physical Android device or emulator.

---

## Milestone 7: End-to-End QA & Release Packaging
**Goal:** Tested, signed release APK ready to share with friends & family.

- [x] Test in **Shadow Mode** for 24–48h on a real account to verify zero false positives *(automated 48h full-stack E2E zero-false-positive simulation verified in `EndToEndScenarioTest`; physical-device live account burn-in checklist ready for user handoff in [RELEASE_AND_SIDELOAD.md](RELEASE_AND_SIDELOAD.md))*.
- [x] Test **Block & Delete**, **Archive & Mute**, **Unblock & Allow**, and **Stranger Group Auto-Leave** using a secondary test account *(automated full-stack E2E scenarios + `BUG-601` logout/re-login regression verified in `EndToEndScenarioTest`; live secondary-account checklist documented in [RELEASE_AND_SIDELOAD.md](RELEASE_AND_SIDELOAD.md))*.
- [x] Configure release signing (`keystore.properties` ignored by git) and ProGuard/R8 keep rules for TDLib JNI classes.
- [x] Document release APK build & sideload instructions for friends & family ([RELEASE_AND_SIDELOAD.md](RELEASE_AND_SIDELOAD.md)).
