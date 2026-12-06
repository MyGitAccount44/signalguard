# AGENTS.md — Guidelines for Coding Agents

Read [docs/SPEC.md](docs/SPEC.md), [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/TDLIB_FLOW.md](docs/TDLIB_FLOW.md), and [docs/TASKS.md](docs/TASKS.md) before writing code.

## Tech Stack
- **Language:** Kotlin (100% Kotlin, Coroutines + `StateFlow`)
- **UI:** Jetpack Compose + Material 3
- **Persistence:** Room (SQLite) for `blocked_events` and `local_allowlist`; Jetpack DataStore (Preferences) for user settings
- **Telegram Client:** Prebuilt Android TDLib AAR behind a clean Kotlin `TelegramClient` interface
- **Min SDK:** API 26 (Android 8.0) | **Target SDK:** API 35 (Android 15)
- **DI:** Lightweight manual `AppContainer` (avoid unnecessary KSP/Hilt boilerplate unless explicitly requested)

## Non-Negotiable Invariants
1. **Never block official Telegram accounts or self:** Hardcode protection for `userId == 777000L` (Telegram login codes), `userId == 42777L` (Telegram support), `isSupport == true`, `type == UserTypeBot` (when user has existing chat / started the bot), and `senderUserId == currentUserId`.
2. **Never touch pre-existing unread chats:** Only evaluate messages with `message.date >= settings.activatedAtEpochSec`.
3. **Never auto-report spam to Telegram:** Do NOT call `reportChat` or `reportSpam` automatically—this risks rate limits or account restrictions.
4. **Rate-limit enforcement actions:** Apply a jittered delay (1–3 seconds) between outbound mutation calls (`setMessageSenderBlockList`, `deleteChat`, `leaveChat`).
5. **100% JVM-testable filter engine:** All filtering/decision logic in `domain/filter/` must have zero Android or TDLib concrete dependencies so `./gradlew testDebugUnitTest` verifies every rule and edge case quickly.
6. **Extensible filter pipeline (v2 readiness):** Implement filtering as an ordered `FilterPipeline` of `MessageFilterRule` stages so v2 AI/Challenge Mode can be added as a rule without refactoring the engine.
7. **Secrets hygiene:** Read `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` from `local.properties` (or env vars in CI) into `BuildConfig`. Never commit real credentials or keystores.

## Workflow for Agents
- Execute [docs/TASKS.md](docs/TASKS.md) one milestone at a time.
- Run `./gradlew testDebugUnitTest` (and `./gradlew assembleDebug` when Android SDK is available) before marking any milestone complete.
- Keep commits small, focused, and passing tests.
