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
| M9: Optional Notify for Allowed DMs | `milestone-9-allowed-dm-notify` | Merged to `main` | PASS (`153/153` tests, `lintDebug`, `<queries>` verified) | `PR #103` |
| M10: Telegram-Shield App & Notification Icons (`v0.1.2`) | `milestone-10-app-icons` | PR Open | Pending Lead | `PR #107` |
| M11: Default SMS App (`ROLE_SMS`) Core, Room v2 & Receivers | `milestone-11-sms-core` | Merged to `main` | PASS (`176/176` tests) | `PR #124` |
| M12: SMS Inbox/Composer UI & SMS Filter Rules Settings (`v0.2.0`) | `milestone-12-sms-ui` | Merged to `main` | PASS (`190/190` tests) | `PR #136` |
| M13: TDLib Messaging Core & Unified Inbox Engine | `milestone-13-unified-core` | Merged to `main` | PASS (`203/203` tests) | `PR #149` |
| M14: SignalGuard Rebrand, Option 3 Icon, Telegram Chat UI & Separate/Combined Inbox (`v0.3.0`) | `milestone-14-signalguard-ui` | Merged to `main` | PASS (`217/217` tests) | `PR #161` |
| M15: TDLib Rich Media, Replies & Reactions Core | `milestone-15-media-core` | Merged to `main` | PASS (`225/225` tests) | `PR #172` |
| M16: Inline Telegram Photo Viewing/Sending, Replies & Quick Reactions (`v0.4.0`) | `milestone-16-media-ui` | Merged to `main` | PASS (`230/230` tests) | `PR #182` |
| M17: Dashboard & Blocked Log Telegram/SMS Clarity + Sectional Settings | `milestone-17-ux-clarity` | PR Open | Pending Lead | Pending |
| M18: Modernized Messaging UI & Midnight Cyber Theme Polish (v0.5.0) | `milestone-18-modern-ui` | PR Open | Pending Lead | Pending |
| M19: Phase 4A Core — Caching, Full History Pagination, Avatars, Link Previews & Mutations | `milestone-19-p4-core` | PR Open | Pending Lead | Pending |
| M20: Phase 4B UI — Channel Icons, Real Avatars, Instant Cached Inbox, Multi-Select & Compose FABs | `milestone-20-p4-inbox` | PR Open | Pending Lead | Pending |
| M21: Phase 4C Final — Rich Chat Actions, Multi-Select, Double-Tap Reaction & Link Previews (v0.6.0) | `milestone-21-p4-chat` | PR Open | Pending Lead | Pending |
| M22: Phase 5 Fixes & Mentions — Dynamic Reactions, BackHandler/Insets & `@` Mentions/Inline Bots | `milestone-22-p5-fixes-mentions` | PR Open | Pending Lead (`300/300` tests, `0` lint errors) | Pending |
| M23: Phase 5B Final — Telegram-Style Themes & Chat Appearance, `v0.7.0`, `versionCode = 9` | `milestone-23-themes-appearance` | PR Open | Pending Lead (`313/313` tests, `0` lint errors) | Pending |
| M24: Phase 6 — GIF Playback, Compact Reaction Picker, Full Telegram Notifications & Messages-First Launch (`v0.8.0`, `versionCode = 10`) | `milestone-24-p6-gifs-ux` | PR Open | Pending Lead (`334/334` tests, `0` lint errors) | Pending |
| M25: Phase 7 — Gradient Bubble Themes, Read Receipts & Chat TopAppBar Avatars (`v0.9.0`, `versionCode = 11`) | `milestone-25-p7-gradients-receipts` | PR Open | Pending Lead (`359/359` tests, `0` lint errors) | Pending |
| M26: Hotfix `v0.9.1` — Vibrant Gradients on Incoming & Outgoing Bubbles + Carousel Order (`versionCode = 12`) | `milestone-26-gradient-all-bubbles` | PR Open | Pending Lead (`363/363` tests, `0` lint errors) | Pending |
| M27: Inline Stickers (WebP/WebM/TGS) & Reaction Reactor Inspector (`v0.9.2`, `versionCode = 13`) | `milestone-27-stickers-reactors` | PR Open | Pending Lead (`374/374` tests, `0` lint errors) | Pending |
| M28: Phase 8A — Animated Emoji, Older-Message Pagination & Real-Time Reactions/Online Status | `milestone-28-p8-engine-pagination` | PR Open | Pending Lead (`389/389` tests, `0` lint errors) | Pending |
| M29: Phase 8B — Telegram Polish, Compact Bubbles, Auto-Scroll/Jump & Reactor Avatars (`v1.0.0`, `versionCode = 14`) | `milestone-29-p8-telegram-polish` | PR Open | Pending Lead (`403/403` tests, `0` lint errors) | Pending |
| M30: Phase 9A — GIF Clipping Fix, Video Playback, Downloadable Documents & Reaction Sync/Avatars | `milestone-30-p9-media-reactions-docs` | Completed | PASS (`422/422` tests, `0` lint errors) | `local/git` |
| M31: Phase 9B Final — Edited Message Indicator, Clickable `@username` Mentions, Bubble Wrapping/Timestamp Alignment & Rich Media Inbox/Notification Previews (`SignalGuard v1.1.0`, `versionCode = 15`) | `milestone-31-p9-bubbles-edited-previews` | Completed | PASS (`449/449` tests, `0` lint errors) | `local/git` |
| M32: Reactions Server Sync, Strict Bounded GIF/Video Sizing & Inline Video Playback (`SignalGuard v1.1.1`, `versionCode = 16`) | `milestone-32-reactions-media-fixes` | Completed | PASS (`457/457` tests, `0` lint errors) | `local/git` |
| M33: UI Polish — Bottom-Aligned Group Avatars, Online Ring & Scroll-to-Bottom Button (`SignalGuard v1.2.0`, `versionCode = 17`) | `milestone-33-ui-polish` | Completed | PASS (`461/461` tests, `0` lint errors) | `local/git` |
| M34: Fetch Older/Out-of-Page Replied-To Messages via TDLib `GetRepliedMessage` (`SignalGuard v1.2.1`, `versionCode = 18`) | `milestone-34-older-reply-preview` | Completed | PASS (`466/466` tests, `0` lint errors) | `local/git` |
| M35: Telegram Visual Parity Upgrade (`SignalGuard v1.3.0`, `versionCode = 19`) | `milestone-35-telegram-visuals` | Completed | PASS (`481/481` tests, `0` lint errors) | `local/git` |
| M36: SMS/MMS GIF & Photo Messaging (`SignalGuard v1.4.0`, `versionCode = 20`) | `milestone-36-sms-mms-gifs` | Completed | PASS (`494/494` tests, `0` lint errors) | `local/git` |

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
| `M8-ALL` | `#80..#85` / `PR #82..#87` | M8 | `flash_lite` / `flash` | `dev` + `qa` | `T-801..T-803`: 1-click GitHub Actions signed R8 APK + keystore bootstrap, `-Xmx4096m`, secret-safe `ScaffoldInitializationTest` (`BUG-801` #84 fixed) | Merged (`PR #83`, `PR #87`) |
| `M9-ALL` | `#94..#104` / `PR #98..#103` | M9 | `flash` | `dev` + `qa` | `T-910..T-913`: Optional `notifyAllowedDms` flag, dual `ALLOWED_DM_CHANNEL_ID`, `AndroidAllowedMessageNotifier` (`tg://` `<queries>`), Smart Notifications UI, `v0.1.1`, 153 tests (`BUG-901` #101, `BUG-902` #104 fixed) | Merged (`PR #103`) |
| `M10-ALL` | `#105..#106` / `PR #107` | M10 | `flash` | `dev` + `qa` | `T-1001..T-1002`: Adaptive Telegram-shield launcher icons (v26 + 5-density PNGs + monochrome), blue circular notification large icon + cutout small icon + `#2AABEE` accent, `v0.1.2` (`versionCode=3`), 153 tests + `lintDebug` + `aapt2` verified | PR Open |
| `T-1101` | `#111` / `PR #117` | M11 | `flash_lite` | `dev_worker` | Pure Kotlin SMS domain models, `SmsAddressNormalizer`, & repository/store interfaces | Merged (`PR #117`) |
| `T-1102` | `#112` / `PR #118` | M11 | `flash` | `dev_worker` | Extend `BlockedEvent`, `ShieldSettings`, `SettingsRepository`/`SettingsStore`/`InMemorySettingsRepository`, `EventProcessor`, `BlockedLogScreen` | Merged (`PR #118`) |
| `T-1103` | `#113` / `PR #120` | M11 | `flash` | `dev_worker` | Pure Kotlin `SmsFilterEngine`, `SmsProcessor` & JVM unit tests | Merged (`PR #120`) |
| `T-1104` | `#114` / `PR #119` | M11 | `flash` | `dev_worker` | Room `ShieldDatabase` v1->v2 migration (`MIGRATION_1_2`) & SMS rule repositories | Merged (`PR #119`) |
| `T-1105` | `#115` / `PR #121` | M11 | `flash` | `dev_worker` | Android `ROLE_SMS` manifest, receivers, store, notifier, SMS channel & `AppContainer` wiring | Merged (`PR #121`) |
| `T-1106` | `#116` / `PR #123` | M11 | `flash` | `qa_worker` | QA audit, migration/receiver Robolectric tests, `BUG-1101` fix & Gradle verification (176/176 tests, 0 lint errors) | Merged (`PR #123`) |
| `T-1201` | `#125` / `PR #131` | M12 | `flash` | `dev_worker` | SMS Inbox & Thread Composer UI (`SmsInbox*`, `SmsThread*`) | Merged (`PR #131`) |
| `T-1202` | `#126` / `PR #132` | M12 | `flash` | `dev_worker` | SMS Filter Rules, Blocked SMS Senders & Settings UI (`SmsRules*`, `BlockedSmsSendersScreen`, `Settings*`) | Merged (`PR #132`) |
| `T-1203` | `#127` / `PR #130` | M12 | `flash` | `dev_worker` | `BlockedLogViewModel` SMS spam unblock routing & version bump (`v0.2.0`, `versionCode=4`) | Merged (`PR #130`) |
| `T-1204` | `#128` / `PR #133` | M12 | `flash` | `dev_worker` | 4-tab `ShieldApp` navigation shell (`Messages`), nested SMS routes & `MainActivity` SMS deep-links | Merged (`PR #133`) |
| `T-1205` | `#129` / `PR #135` | M12 | `flash` | `qa_worker` | Robolectric Compose UI tests, `BUG-1201` fix & Gradle verification (190/190 tests, 0 lint errors) | Merged (`PR #135`) |
| `T-1301` | `#137` / `PR #142` | M13 | `flash_lite` | `dev_worker` | Pure Kotlin messaging & unified inbox domain models (`MessagingModels.kt`) | Merged (`PR #142`) |
| `T-1302` | `#138` / `PR #144` | M13 | `flash` | `dev_worker` | Pure Kotlin `UnifiedInboxMerger` & `UnifiedInboxMergerTest` | Merged (`PR #144`) |
| `T-1303` | `#139` / `PR #143` | M13 | `flash` | `dev_worker` | `unifiedInboxEnabled` settings flag (`false` default, preserved on logout) & `SettingsStoreTest` | Merged (`PR #143`) |
| `T-1304` | `#140` / `PR #145` | M13 | `flash` | `dev_worker` | Extend `TelegramClient`, `TdLibClientImpl`, `TdLibMappers`, `NoOpTelegramClient` & `FakeTelegramClient` | Merged (`PR #145`) |
| `T-1305` | `#141` / `PR #148` | M13 | `flash` | `qa_worker` | `TdLibClientImplTest` (7 new tests), `BUG-1301` verification, domain import/privacy audit & Gradle QA (203/203 tests, 0 lint errors) | Merged (`PR #148`) |
| `T-1401` | `#150` / `PR #157` | M14 | `flash` | `dev_worker` | SignalGuard rebrand, Option 3 Midnight Cyber launcher/notification icons, `#38BDF8` accent & in-app deep-link extras, `v0.3.0` (`versionCode=5`) | Merged (`PR #157`) |
| `T-1402` | `#151` / `PR #156` | M14 | `flash` | `dev_worker` | Telegram Inbox & Chat UI (`TelegramInbox*`, `TelegramChat*`) with filter chips, live updates, Open in Telegram & channel read-only footer | Merged (`PR #156`) |
| `T-1403` | `#152` / `PR #155` | M14 | `flash` | `dev_worker` | Unified Combined Inbox UI (`UnifiedInbox*`) merging Telegram & SMS via `UnifiedInboxMerger` with source badges & graceful SMS fallback | Merged (`PR #155`) |
| `T-1404` | `#153` / `PR #158` | M14 | `flash` | `dev_worker` | Dynamic 5-tab Separate (default) vs. 4-tab Combined `ShieldApp` navigation, `switch_unified_inbox` Settings toggle & `MainActivity` Telegram deep-link | Merged (`PR #158`) |
| `T-1405` | `#154` / `PR #159` | M14 | `flash` | `qa_worker` | Robolectric Compose UI tests (`TelegramInbox*`, `TelegramChat*`, `UnifiedInbox*`, `Settings*`, `ShieldApp*`), `BUG-1401` fix & Gradle QA (217/217 tests, 0 lint errors) | Merged (`PR #159`) |
| `T-1501` | `#166` / `PR #169` | M15 | `flash_lite` | `dev_worker` | Pure Kotlin rich messaging domain models (`TelegramMediaKind`, `TelegramMediaInfo`, `TelegramReplyPreview`, `TelegramReactionCount`, defaulted `TelegramChatMessage` fields) | Merged (`PR #169`) |
| `T-1502` | `#167` / `PR #170` | M15 | `flash` | `dev_worker` | Enable `useFileDatabase=true`, extend `TelegramClient`/`TdLibClientImpl`/`TdLibMappers`/`NoOpTelegramClient`/`FakeTelegramClient` for media, replies, reactions & `UpdateMessageInteractionInfo` | Merged (`PR #170`) |
| `T-1503` | `#168` / `PR #171` | M15 | `flash` | `qa_worker` | `TdLibClientImplTest` (+8 tests, 32/32), domain import/PII audit & Gradle QA (`225/225` tests, `assembleDebug` & `lintDebug` PASS) | Merged (`PR #171`) |
| `T-1601` | `#173` / `PR #177` | M16 | `flash` | `dev_worker` | Zero-dependency `LocalMediaHelper` (`LocalBitmapCache`, `loadDownsampledBitmap`, `stageUriToCacheFile`) & `v0.4.0` (`versionCode=6`) bump | Merged (`PR #177`) |
| `T-1602` | `#174` / `PR #178` | M16 | `flash` | `dev_worker` | Upgrade `TelegramChatViewModel` for deduplicated media downloads, replies, quick reactions, lightbox, pending photo & `sendMessage` | Merged (`PR #178`) |
| `T-1603` | `#175` / `PR #179` | M16 | `flash` | `dev_worker` | Upgrade `TelegramChatScreen` for inline photos, lightbox dialog, rich media cards, quoted replies, reaction chips, action menu & composer banners | Merged (`PR #179`) |
| `T-1604` | `#176` / `PR #181` | M16 | `flash` | `qa_worker` | Expanded `TelegramChatScreenTest` (+5 Compose UI tests), `BUG-1601` fix, domain/PII audit & Gradle QA (`230/230` tests, `assembleDebug` & `lintDebug` PASS) | Merged (`PR #181`) |
| `T-1701` | `#183` / `PR #189` | M17 | `flash` | `dev_worker` | Dashboard Telegram vs. SMS protection cards, per-channel stats, active SMS rule count, Default SMS CTA & `ShieldApp` wiring (`#163`) | Merged (`PR #189`) |
| `T-1702` | `#184` / `PR #187` | M17 | `flash` | `dev_worker` | Blocked Log `All`/`Telegram`/`SMS` filter chips, filtered empty states & per-card channel source badges (`#163`) | Merged (`PR #187`) |
| `T-1703` | `#185` / `PR #188` | M17 | `flash` | `dev_worker` | Sectional Settings (`Global` / `Telegram` / `SMS`) with section headers & Battery Optimization diagnostics row (`#164`) | Merged (`PR #188`) |
| `T-1704` | `#186` / `PR #190` | M17 | `flash` | `qa_worker` | Expanded `DashboardScreenTest`, `BlockedLogScreenTest`, `SettingsScreenTest` (+7 tests), domain/PII audit & Gradle QA (`237/237` tests, `assembleDebug` & `lintDebug` PASS) | Merged (`PR #190`) |
| `T-1801` | `#192` / `PR #196` | M18 | `flash` | `dev_worker` | Midnight Cyber theme polish, shared messaging components (`ConversationAvatar`, `InboxSearchBar`, `ChatDateDivider`, `FloatingComposerBar`, relative/divider formatters) & `v0.5.0` (`versionCode=7`) bump | Merged (`PR #196`) |
| `T-1802` | `#193` / `PR #198` | M18 | `flash` | `dev_worker` | Modernize Telegram, SMS & Unified inbox screens with `InboxSearchBar`, `ConversationAvatar` & relative timestamps | Merged (`PR #198`) |
| `T-1803` | `#194` / `PR #197` | M18 | `flash` | `dev_worker` | Modernize Telegram chat & SMS thread screens with `ChatDateDivider`, grouped bubbles & `FloatingComposerBar` | Merged (`PR #197`) |
| `T-1804` | `#195` / `Pending` | M18 | `flash` | `qa_worker` | `MessagingComponentsTest` (+5 JVM tests), expanded Compose UI search/date-divider tests (+5 UI tests), `BUG-1801` verified, `TICKETS.md`, domain/PII audit & Gradle QA (`247/247` tests, `assembleDebug` & `lintDebug` PASS) | Pending |
| `T-1901` | `#203` / `PR #208` | M19 | `flash_lite` | `dev_worker` | Add `TelegramLinkPreview`, avatar/mute fields on messaging models, and `defaultReactionEmoji` / `mutedSmsThreadIds` settings | Merged (`PR #208`) |
| `T-1902` | `#204` / `PR #207` | M19 | `flash` | `dev_worker` | Add SMS `cachedThreads` StateFlow, TTL contact/display-name caches, and `deleteMessage` | Merged (`PR #207`) |
| `T-1903` | `#205` / `PR #209` | M19 | `flash` | `dev_worker` | Add TDLib pagination, `cachedChats`, avatars, link previews, chat/message mutations & muted SMS silence | Merged (`PR #209`) |
| `T-1904` | `#206` / `Pending` | M19 | `flash` | `qa_worker` | Fix `BUG-1901` (`SettingsStore` keys), expand M19 unit tests, update `TICKETS.md`, domain/PII audit & Gradle QA | Pending |
| `T-2001` | `#213` / `PR #217` | M20 | `flash` | `dev_worker` | Channel vector icons (`ic_channel_telegram`, `ic_channel_sms`), `ChannelIconBadge`, photo `ConversationAvatar` & `NewTelegramChatDialog` | Merged (`PR #217`) |
| `T-2002` | `#214` / `PR #218` | M20 | `flash` | `dev_worker` | Telegram instant cached inbox, avatars, multi-select, compose FAB & group sender avatars | Merged (`PR #218`) |
| `T-2003` | `#215` / `PR #219` | M20 | `flash` | `dev_worker` | SMS & Unified instant cached inboxes, multi-select, compose FAB & `ShieldApp` nav icons | Merged (`PR #219`) |
| `T-2004` | `#216` / `Pending` | M20 | `flash` | `qa_worker` | Expand M20 Robolectric Compose UI tests, update `ChannelIconBadge` assertions, update `TICKETS.md`, domain/PII audit & Gradle QA | Pending |
| `T-2101` | `#222` / `PR #226` | M21 | `flash` | `dev_worker` | `LinkifiedMessageText`, `TelegramLinkPreviewCard`, `MessagingComponentsTest` & `v0.6.0` (`versionCode=8`) bump | Merged (`PR #226`) |
| `T-2102` | `#223` / `PR #228` | M21 | `flash` | `dev_worker` | Telegram chat single-tap actions, edit/delete/forward, multi-select, double-tap reaction & link previews | Merged (`PR #228`) |
| `T-2103` | `#224` / `PR #227` | M21 | `flash` | `dev_worker` | SMS message actions, multi-select, double-tap reaction, linkified URLs & Global double-tap emoji setting | Merged (`PR #227`) |
| `T-2104` | `#225` / `Pending` | M21 | `flash` | `qa_worker` | Expand M21 Robolectric Compose UI tests (+7 UI tests), fix `BUG-2101` (`SmsMessageBubble` `Surface+clip` long-press), update `TICKETS.md`, domain/PII audit & full Gradle QA | Pending |
| `T-2201` | `#232` / `PR #237` | M22 | `flash` | `dev_worker` | Fix Telegram Reactions 400 Error + Dynamic Available Reactions | DONE (Merged `PR #237`) |
| `T-2202` | `#233` / `PR #236` | M22 | `flash` | `dev_worker` | Fix Android Back Button in Telegram Chat + Double-Keyboard Inset Gap | DONE (Merged `PR #236`) |
| `T-2203` | `#234` / `PR #238` | M22 | `flash` | `dev_worker` | Telegram `@` Mentions & Inline Bots (`@gif`, `@pic`, `@vid`, `@<bot>`) | DONE (Merged `PR #238`) |
| `T-2204` | `#235` / `Pending` | M22 | `flash` | `qa_worker` | Mandatory QA & Audit: M22 edge-case tests (`+4`), `TICKETS.md`, invariant audit & Gradle QA (`300/300` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2301` | `#243` / `PR #247` | M23 | `flash` | `dev_worker` | Chat Appearance Domain Models, DataStore Persistence & `v0.7.0` Version Bump (`versionCode = 9`) | DONE (Merged `PR #247`) |
| `T-2302` | `#244` / `PR #248` | M23 | `flash` | `dev_worker` | Dynamic `TgSpamShieldTheme`, `LocalChatAppearance`, `ChatWallpaperBackground` & Chat Wiring | DONE (Merged `PR #248`) |
| `T-2303` | `#245` / `PR #249` | M23 | `flash` | `dev_worker` | Telegram-Style `AppearanceSettingsScreen` & Settings Navigation | DONE (Merged `PR #249`) |
| `T-2304` | `#246` / `Pending` | M23 | `flash` | `qa_worker` | Mandatory QA & Audit: `TICKETS.md`, invariant audit & Gradle QA (`313/313` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2401` | `#252` / `PR #257` | M24 | `flash` | `dev_worker` | Notification Auto-Dismiss on Chat Open, Full Telegram Notifications (DMs + Groups), and Messages-First Launch | DONE (Merged `PR #257`) |
| `T-2402` | `#253` / `PR #256` | M24 | `flash` | `dev_worker` | Compact Top-5 + Expandable Telegram Reaction Picker | DONE (Merged `PR #256`) |
| `T-2403` | `#254` / `PR #258` | M24 | `flash` | `dev_worker` | Animated GIF Playback in Telegram Messages + Animated `@gif` Inline Previews & `v0.8.0` Bump | DONE (Merged `PR #258`) |
| `BUG-2401` | `#259` / `PR #260` | M24 | `flash_lite` | `dev_worker` | Override `activeThreadId` in `FakeIncomingSmsNotifier` | DONE (Merged `PR #260`) |
| `T-2404` | `#255` / `Pending` | M24 | `flash` | `qa_worker` | Mandatory QA & Audit: `TICKETS.md`, invariant audit & Gradle QA (`334/334` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2501` | `#263` / `PR #268` | M25 | `flash` | `dev_worker` | Gradient Bubble Themes (`NEON_VAPOR`, `CYBER_PULSE`, `SUNSET_GLOW`), `gradientBubblesEnabled`, Viewport-Interpolated Outgoing Bubbles & Appearance UI | DONE (Merged `PR #268`) |
| `T-2502` | `#264` / `PR #267` | M25 | `flash` | `dev_worker` | Sent (`✓`) & Read (`✓✓`) Delivery Checkmarks for Telegram (`lastReadOutboxMessageId` + `UpdateChatReadOutbox`) and SMS + Appearance Preview | DONE (Merged `PR #267`) |
| `T-2503` | `#265` / `PR #269` | M25 | `flash` | `dev_worker` | Chat `TopAppBar` Avatars (`chat_topbar_avatar` 38.dp + subtitle, `sms_topbar_avatar` 36.dp), `cachedChats` Seeding + `downloadFile` Fallback & `v0.9.0` (`versionCode = 11`) Bump | DONE (Merged `PR #269`) |
| `T-2504` | `#266` / `Pending` | M25 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-2501` fix (`ChatBubbleBox`), `TICKETS.md`, invariant audit & Gradle QA (`359/359` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2601` | `#273` / `PR #275` | M26 | `flash` | `dev_worker` | Vibrant Gradients on BOTH Incoming & Outgoing Bubbles + Carousel Order + `v0.9.1` (`versionCode = 12`) Bump | DONE (Merged `PR #275`) |
| `T-2602` | `#274` / `Pending` | M26 | `flash` | `qa_worker` | Mandatory QA, Lint, Build & Invariant Audit (`363/363` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2701` | `#278` / `PR #281` | M27 | `flash` | `dev_worker` | Inline Telegram Sticker Rendering (WebP, WebM Video & TGS Thumbnail) | DONE (Merged `PR #281`) |
| `T-2702` | `#279` / `PR #282` | M27 | `flash` | `dev_worker` | Long-Press Reaction Pill Reactor Inspector & `v0.9.2` (`versionCode = 13`) Bump | DONE (Merged `PR #282`) |
| `BUG-2701` | `#283` / `PR #284` | M27 | `flash` | `dev_worker` | Use unmerged semantics tree for non-clickable sticker fallback assertions in `TelegramChatScreenTest` | DONE (Merged `PR #284`) |
| `T-2703` | `#280` / `Pending` | M27 | `flash` | `qa_worker` | Mandatory QA, Lint, Build & Invariant Audit (`374/374` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2801` | `#289` / `PR #293` | M28 | `flash` | `dev_worker` | Map & Render `TdApi.MessageAnimatedEmoji` | DONE (Merged `PR #293`) |
| `T-2802` | `#290` / `PR #294` | M28 | `flash` | `dev_worker` | Infinite Scroll Older-Message Pagination (`fromMessageId` + `loadOlderMessages`) | DONE (Merged `PR #294`) |
| `T-2803` | `#291` / `PR #295` | M28 | `flash` | `dev_worker` | Real-Time Reaction Sync (`UpdateMessageInteractionInfo`) + Recent Reactor Avatars + Online Green Dot (`UpdateUserStatus`) | DONE (Merged `PR #295`) |
| `T-2804` | `#292` / `Pending` | M28 | `flash` | `qa_worker` | Mandatory QA, Audit & `docs/TICKETS.md` update (`389/389` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-2901` | `#297` / `PR #302` | M29 | `flash` | `dev_worker` | Auto-Scroll on Send + Tap Quoted Reply to Jump & Highlight | DONE (Merged `PR #302`) |
| `T-2902` | `#298` / `PR #301` | M29 | `flash` | `dev_worker` | Mini Overlapping Reactor Avatars Inside Reaction Pills | DONE (Merged `PR #301`) |
| `T-2903` | `#299` / `PR #303` | M29 | `flash` | `dev_worker` | Compact Telegram-Style Message Bubbles + `v1.0.0` Bump | DONE (Merged `PR #303`) |
| `BUG-2901` | `#304` / `PR #305` | M29 | `flash_lite` | `dev_worker` | Fix smart cast on delegated `previousLastTimestampMs` | DONE (Merged `PR #305`) |
| `BUG-2902` | `#306` / `PR #307` | M29 | `flash` | `dev_worker` | Fix `FakeTelegramClient` property names in `TelegramChatScreenTest` | DONE (Merged `PR #307`) |
| `BUG-2903` | `#308` / `PR #309` | M29 | `flash` | `dev_worker` | Fix `pendingJumpMessageId` cancellation, bubble semantics, and scroll tests | DONE (Merged `PR #309`) |
| `T-2904` | `#300` / `Pending` | M29 | `flash` | `qa_worker` | Mandatory QA & Audit (`403/403` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS, all invariants PASS) | DONE |
| `T-3001` | `local/git` | M30 | `flash` | `dev_worker` | Fix GIF `TextureView` clipping and add inline video thumbnail & full-screen player | DONE (Merged `a10f704`) |
| `T-3002` | `local/git` | M30 | `flash` | `dev_worker` | Add downloadable and openable document cards with `FileProvider` | DONE (Merged `dd6f334`) |
| `T-3003` | `local/git` | M30 | `flash` | `dev_worker` | Fix reactions on older/paginated messages and multi-reactor mini avatars | DONE (Merged `1b58617`) |
| `T-3004` | `local/git` | M30 | `flash` | `qa_worker` | Mandatory QA & Audit: `TICKETS.md`, invariant audit (all PASS) & Gradle QA (`422/422` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS; `BUG-3001` fixed & re-verified) | PASS |
| `T-3101` | `local/git` | M31 | `flash` | `dev_worker` | Edited message indicator (`edited` badge + `UpdateMessageEdited`) and blue clickable `@username` mentions | DONE (Merged `0cbed4a` into `milestone-31-p9-bubbles-edited-previews`) |
| `T-3102` | `local/git` | M31 | `flash` | `dev_worker` | Fix quoted-reply bubble width wrapping (`IntrinsicSize.Max`) and bottom-right timestamp alignment | DONE (Merged `7b29915` into `milestone-31-p9-bubbles-edited-previews`) |
| `T-3103` | `local/git` | M31 | `flash` | `dev_worker` | Rich media thumbnails & descriptive labels in inbox previews and notifications + `v1.1.0` (`versionCode = 15`) bump | DONE (Merged `72ce268` into `milestone-31-p9-bubbles-edited-previews`) |
| `T-3104` | `local/git` | M31 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-3101` fixed, `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`449/449` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |
| `T-3201` | `local/git` | M32 | `flash` | `dev_worker` | TDLib `OpenChat`/`CloseChat`/`ViewMessages` lifecycle for server reaction sync (`gh` CLI unauthenticated; tracked in `docs/TICKETS.md`) | DONE (Merged `1afc9ff` via `--no-ff` into `milestone-32-reactions-media-fixes`) |
| `T-3202` | `local/git` | M32 | `flash` | `dev_worker` | Strict bounded sizing for GIFs and videos (`gh` CLI unauthenticated; tracked in `docs/TICKETS.md`) | DONE (Merged `c660126` via `--no-ff` into `milestone-32-reactions-media-fixes`) |
| `T-3203` | `local/git` | M32 | `flash` | `dev_worker` | Inline video playback with fullscreen toggle and `v1.1.1` (`versionCode = 16`) bump (`gh` CLI unauthenticated; tracked in `docs/TICKETS.md`) | DONE (Merged `693ba08` via `--no-ff` into `milestone-32-reactions-media-fixes`) |
| `T-3204` | `local/git` | M32 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-3201` fixed, `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`457/457` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |
| `T-3301` | `local/git` | M33 | `flash` | `dev_worker` | Bottom-aligned group sender avatars on last consecutive bubble & circular green online ring (`ConversationAvatar`) | DONE (Merged `d0e8e05` via `--no-ff` into `milestone-33-ui-polish`) |
| `T-3302` | `local/git` | M33 | `flash` | `dev_worker` | Floating scroll-to-bottom button in Telegram & SMS chats + `v1.2.0` (`versionCode = 17`) bump | DONE (Merged `9635bbe` via `--no-ff` into `milestone-33-ui-polish`) |
| `BUG-3301` | `local/git` | M33 | `flash_lite` | `dev_worker` | Qualify `androidx.compose.animation.AnimatedVisibility` inside `Box` within `Column` in `SmsThreadScreen.kt` and `TelegramChatScreen.kt` | DONE (Merged `63423d6` via `--no-ff` into `milestone-33-ui-polish`) |
| `T-3303` | `local/git` | M33 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-3301` verified, `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`461/461` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |
| `T-3401` | `local/git` | M34 | `flash` | `dev_worker` | Resolve out-of-page & quoted replies via TDLib `GetRepliedMessage` + `replyPreviewCache`, ViewModel cross-page fallback & `v1.2.1` (`versionCode = 18`) bump | DONE (Merged `d5ca62f` via `--no-ff` into `milestone-34-older-reply-preview`) |
| `T-3402` | `local/git` | M34 | `flash` | `qa_worker` | Mandatory QA & Audit: `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`466/466` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |
| `T-3501` | `local/git` | M35 | `flash` | `dev_worker` | Real group member count (`TdLibClientImpl`/`MessagingModels`) and locale-aware 12h/24h message timestamps (`formatChatTime`) | DONE (Merged `be34f25` into `milestone-35-telegram-visuals`) |
| `T-3502` | `local/git` | M35 | `flash` | `dev_worker` | In-bubble group sender names, deterministic sender colors, and color-matched reply bars | DONE (Merged `1d0e3be` into `milestone-35-telegram-visuals`) |
| `T-3503` | `local/git` | M35 | `flash` | `dev_worker` | Floating pill top bar, bubble tail & link preview polish, and `v1.3.0` (`versionCode = 19`) bump | DONE (Merged `49d19f3` into `milestone-35-telegram-visuals`) |
| `BUG-3501` | `local/git` | M35 | `flash` | `qa_worker` | Set `Settings.System.TIME_12_24 = "24"` and `Locale.US` (restored in `finally`) in `TelegramChatScreenTest.editedMessagesRenderEditedTimestampInInlineAndBottomMetaWhileUneditedOmitEdited` | DONE (Fixed in `T-3504`) |
| `T-3504` | `local/git` | M35 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-3501` fixed, `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`481/481` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |
| `T-3601` | `local/git` | M36 | `flash` | `dev_worker` | Pure-Kotlin MMS `SendReq` PDU encoder (`MmsPduEncoder`) & `SmsMessageRecord` media fields | DONE (Merged `9601c5d` into `milestone-36-sms-mms-gifs`) |
| `T-3602` | `local/git` | M36 | `flash` | `dev_worker` | Android MMS sending (`sendMms`) and MMS media part reading in `AndroidSmsStore` | DONE (Merged `1729ac3` into `milestone-36-sms-mms-gifs`) |
| `T-3603` | `local/git` | M36 | `flash` | `dev_worker` | SMS/MMS GIF picker, Gboard `contentReceiver`, inline `AnimatedGifImage`, media lightbox & `v1.4.0` (`versionCode = 20`) bump | DONE (Merged `bbde628` into `milestone-36-sms-mms-gifs`) |
| `BUG-3601` | `N/A` | M36 | `flash` | `qa_worker` | Remove `onDoubleClick` from `sms_media_bubble` `combinedClickable` in `SmsThreadScreen.kt` so single tap opens lightbox immediately without 300ms delay (fixed `SmsScreensTest.smsThreadRendersInlineMmsGifBubbleAndOpensLightboxOnTap`) | DONE (Fixed in `T-3604`) |
| `BUG-3602` | `N/A` | M36 | `flash` | `qa_worker` | Replace API 29/30-only `Telephony.Mms.Part.CONTENT_URI`, `Part.getPartUriForMessage`, and `Addr.getAddrUriForMessage` in `AndroidSmsStore.kt` with API 26-safe `content://mms/...` URIs (fixed 5 `NewApi` `lintDebug` errors) | DONE (Fixed in `T-3604`) |
| `T-3604` | `local/git` | M36 | `flash` | `qa_worker` | Mandatory QA & Audit: `BUG-3601` & `BUG-3602` fixed, `TICKETS.md` updated, invariant audit (all PASS) & Gradle QA (`494/494` tests, `0` lint errors, `assembleDebug`/`lintDebug` PASS) | DONE |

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
| `BUG-902` | `#104` | M9 | `Lead` (`PR #103` audit) | Missing Android 11+ `<queries>` declaration for `tg://` scheme in `AndroidManifest.xml` preventing Telegram chat deep-link resolution | Closed (`PR #103`) |
| `BUG-1101` | `#122` | M11 | `qa_worker` (`T-1106`) | Missing optional `<uses-feature android:name="android.hardware.telephony" android:required="false" />` caused 5 `PermissionImpliesUnsupportedChromeOsHardware` `lintDebug` errors | Closed (`PR #123`) |
| `BUG-1201` | `#134` | M12 | `qa_worker` (`T-1205`) | `MainShell` `LaunchedEffect(pendingSmsDeepLink)` fired before `NavHost` graph attached, throwing `IllegalArgumentException` on cold-start SMS deep links; guarded on `navBackStackEntry != null` | Closed (`PR #135`) |
| `BUG-1301` | `#146` | M13 | `qa_worker` (`T-1305`) | `TdLibClientImpl.getChats` called `mapNotNull` on `LongArray` (`TdApi.Chats.chatIds`), failing `:app:compileDebugKotlin`; replaced with `buildList` iteration | Closed (`PR #147`) |
| `BUG-1401` | `#160` | M14 | `qa_worker` (`T-1405`) | `TelegramChatViewModel.refresh()` called `markChatRead` unconditionally triggering `chatUpdates` infinite loop/OOM, plus `ShieldAppTest`/`ShieldForegroundServiceTest` regressions | Closed (`PR #159`) |
| `BUG-1601` | `#180` | M16 | `qa_worker` (`T-1604`) | 3 `produceState` bitmap loaders in `TelegramChatScreen.kt` triggered `ProduceStateDoesNotAssignValue` lint & risked stale state on key change; replaced with `remember(path) { mutableStateOf(...) }` + `LaunchedEffect(path)` | Closed (`PR #181`) |
| `BUG-1801` | `#199` | M18 | `qa_worker` (`T-1804`) | `Surface(shape=modernBubbleShape)+clip` in `TelegramMessageBubble` dropped pointer hit-testing on inline photo after resize; replaced with `Box+background+CompositionLocalProvider` | Closed (`PR #200`) |
| `BUG-1901` | `#210` | M19 | `dev_worker` (`T-1903`) | `SettingsStore.kt` missing `KEY_DEFAULT_REACTION_EMOJI` and `KEY_MUTED_SMS_THREAD_IDS` companion keys | Fixed in `T-1904` |
| `BUG-2101` | `—` | M21 | `qa_worker` (`T-2104`) | `Surface(shape=bubbleShape)+clip` in `SmsMessageBubble` (`SmsThreadScreen.kt`) dropped `combinedClickable` long-press hit-testing; replaced with `Box+background+CompositionLocalProvider` | Fixed in `T-2104` |
| `BUG-2201` | `#239` | M22 | `qa_worker` (`T-2204`) | `SmsScreensTest.smsThreadBackHandlerDismissesActionDialogForwardDialogAndMultiSelectBeforeNavigatingBack` hangs with `AppNotIdleException` at `SmsScreensTest.kt:760` (`AlertDialog` missing `usePlatformDefaultWidth = false` in `SmsThreadScreen.kt`) | Closed (`PR #240`) |
| `BUG-2401` | `#259` | M24 | `dev_worker` | `FakeIncomingSmsNotifier` in `SmsProcessorTest.kt` missing `override val activeThreadId` after `IncomingSmsNotifier` interface update | Closed (`PR #260`) |
| `BUG-2501` | `—` | M25 | `qa_worker` (`T-2504`) | `@Composable fun Modifier.chatBubbleBackground` in `MessagingComponents.kt` triggered `ModifierDeclarationDetector` `NoClassDefFoundError: androidx/compose/lint/Names$Ui$Layout` crash in `:app:lintAnalyzeDebug`; refactored to `ChatBubbleBox` composable | Fixed in `T-2504` |
| `BUG-2701` | `#283` | M27 | `qa_worker` (`T-2703`) | `TelegramChatScreenTest.downloadingOrUnavailableStickerShowsEmojiFallbackAndProgressIndicator` failed because non-clickable `media_sticker_*` merged into `ChatBubbleBox` semantics; fixed with `useUnmergedTree = true` | Closed (`PR #284`) |
| `BUG-2901` | `#304` | M29 | `qa_worker` (`T-2904`) | Smart cast impossible on delegated `previousLastTimestampMs` in `SmsThreadScreen.kt:224` and `TelegramChatScreen.kt:335`; captured local `val` | Closed (`PR #305`) |
| `BUG-2902` | `#306` | M29 | `qa_worker` (`T-2904`) | Unresolved `reactorsByMessage` and `lastReadOutboxByChat` in `TelegramChatScreenTest.kt`; updated to `addedReactionsByMessage` and `lastReadOutboxMessageIds` | Closed (`PR #307`) |
| `BUG-2903` | `#308` | M29 | `qa_worker` (`T-2904`) | `pendingJumpMessageId` `LaunchedEffect` self-cancellation on jump, bubble semantics, and `50`-message `refresh()` cap in scroll tests | Closed (`PR #309`) |
| `BUG-3001` | `N/A` | M30 | `qa_worker` (`T-3004`) | `DocumentOpenerTest.openDownloadedDocumentShowsFriendlyToastWhenNoViewerInstalled` fails at `DocumentOpenerTest.kt:105` when run after `openDownloadedDocumentLaunchesActionViewWithFileProviderUriAndReadGrant` due to static `FileProvider.sCache` holding the prior test's Robolectric temp root | Fixed (`281d484`, verified in `T-3004`) |
| `BUG-3101` | `N/A` | M31 | `qa_worker` (`T-3104`) | `AndroidAllowedMessageNotifierTest.notifyAllowedMessageFallsBackToBigTextStyleWhenMediaThumbnailPathIsMissingOrInvalid` failed (`BigPictureStyle` instead of `BigTextStyle`) because Robolectric legacy `ShadowBitmapFactory` decodes arbitrary non-image bytes unless `ShadowBitmapFactory.setAllowInvalidImageData(false)` is enabled | Fixed in `T-3104` |
| `BUG-3201` | `N/A` | M32 | `qa_worker` (`T-3204`) | `TdLibClientImplTest.openChatCloseChatAndViewMessagesSendExpectedTdApiFunctionsAndSkipEmptyViewMessages` failed with `TdLibException (404): No fake handler for OpenChat` due to missing `OpenChat`/`CloseChat`/`ViewMessages` handlers on `FakeTdRawClient` | Fixed in `T-3204` |
| `BUG-3301` | `N/A` | M33 | `qa_worker` (`T-3303`) | Unqualified `AnimatedVisibility(...)` inside `Box` within `Column` in `SmsThreadScreen.kt:553` and `TelegramChatScreen.kt:985` resolved to `ColumnScope.AnimatedVisibility`, failing `:app:compileDebugKotlin`; qualified with `androidx.compose.animation.AnimatedVisibility` | Fixed (`63423d6`) |
| `BUG-3501` | `N/A` | M35 | `qa_worker` (`T-3504`) | `TelegramChatScreenTest.editedMessagesRenderEditedTimestampInInlineAndBottomMetaWhileUneditedOmitEdited` failed (`edited 13:18` not found under Robolectric 12h default) after `T-3501` switched `TelegramMessageMeta` to locale-aware `formatChatTime(context, ...)`; configured `Settings.System.TIME_12_24 = "24"` and `Locale.US` with `finally` restore | Fixed in `T-3504` |
| `BUG-3601` | `N/A` | M36 | `qa_worker` (`T-3604`) | `SmsScreensTest.smsThreadRendersInlineMmsGifBubbleAndOpensLightboxOnTap` failed (`sms_media_lightbox` not displayed) because `sms_media_bubble` `combinedClickable` had `onDoubleClick` delaying single-tap `onClick`; removed `onDoubleClick` from media box in `SmsThreadScreen.kt` | Fixed in `T-3604` |
| `BUG-3602` | `N/A` | M36 | `qa_worker` (`T-3604`) | 5 `NewApi` `lintDebug` errors in `AndroidSmsStore.kt` from API 29/30-only `Telephony.Mms.Part.CONTENT_URI`, `Part.getPartUriForMessage`, and `Addr.getAddrUriForMessage` (`minSdk = 26`); replaced with API 26-safe `content://mms/...` URIs | Fixed in `T-3604` |
