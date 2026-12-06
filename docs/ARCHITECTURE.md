# Technical Architecture — TG Spam Shield

## 1. High-Level Architecture

The app follows a clean, layered architecture with strict separation between **pure Kotlin domain logic**, **TDLib networking**, **local persistence**, and **Android UI/Service plumbing**.

```
┌──────────────────────────────────────────────────────────┐
│                 Jetpack Compose UI (M3)                  │
│   Onboarding/Auth │ Dashboard │ Blocked Log │ Settings   │
└───────────────────────────┬──────────────────────────────┘
                            │ observes StateFlow / calls UseCases
┌───────────────────────────▼──────────────────────────────┐
│             AppContainer (Manual DI Singleton)           │
├──────────────────┬────────────────────┬──────────────────┤
│  ShieldService   │   FilterPipeline   │   Repositories   │
│  (ForegroundSvc) │  (Pure Kotlin JVM) │ (Room/DataStore) │
└────────┬─────────┴─────────┬──────────┴────────┬─────────┘
         │                   │                   │
         ▼                   ▼                   ▼
┌────────────────────────────────────┐  ┌──────────────────┐
│     TelegramClient (Interface)     │  │ Room DB +        │
│   └─ TdLibClientImpl (TDLib AAR)   │  │ DataStore Prefs  │
└────────────────────────────────────┘  └──────────────────┘
```

---

## 2. Package Layout (`com.tgspamshield`)

```text
app/src/main/java/com/tgspamshield/
├── ShieldApplication.kt          # Initializes AppContainer & NotificationChannels
├── di/
│   └── AppContainer.kt           # Manual DI wiring (DB, DataStore, TDLib, Pipeline)
├── domain/
│   ├── model/
│   │   ├── ShieldSettings.kt     # EnforcementMode, toggles, activatedAt
│   │   ├── IncomingEvent.kt      # PrivateMessageEvent, GroupAddEvent
│   │   ├── FilterDecision.kt     # Allow(reason) | Enforce(action, reason)
│   │   ├── UserProfile.kt        # Normalized user metadata (independent of TDLib)
│   │   └── BlockedEvent.kt       # Domain model for Blocked Log
│   ├── filter/
│   │   ├── MessageFilterRule.kt  # Interface for composable rules (v2 AI hook!)
│   │   ├── FilterContext.kt      # Lazy accessors (hasPriorHistory, mutualGroupsCount, etc.)
│   │   ├── FilterPipeline.kt     # Ordered rule runner
│   │   └── rules/
│   │       ├── ProtectionEnabledRule.kt
│   │       ├── TimestampGuardRule.kt
│   │       ├── SystemAndSelfRule.kt
│   │       ├── LocalAllowlistRule.kt
│   │       ├── ContactRule.kt
│   │       ├── StartedBotRule.kt
│   │       ├── PriorHistoryRule.kt
│   │       ├── MutualGroupRule.kt
│   │       └── StrangerFallbackRule.kt
│   └── processor/
│       ├── EventProcessor.kt     # Orchestrates pipeline -> throttled actions -> log
│       └── ActionThrottler.kt    # 1–3s jittered rate limiter + deduplication
├── data/
│   ├── telegram/
│   │   ├── TelegramClient.kt     # Mockable interface for all TDLib calls & event Flow
│   │   ├── AuthState.kt          # Sealed auth state machine
│   │   ├── ConnectionState.kt    # Connected / Connecting / WaitingForNetwork
│   │   └── TdLibClientImpl.kt    # Concrete TDLib AAR wrapper
│   ├── local/
│   │   ├── ShieldDatabase.kt     # Room database
│   │   ├── BlockedEventDao.kt    # Insert, observe, markUnblocked, prune
│   │   ├── LocalAllowlistDao.kt  # Insert, delete, exists, observeAll
│   │   └── SettingsStore.kt      # Jetpack DataStore<Preferences>
├── service/
│   ├── ShieldForegroundService.kt # Keeps TDLib session alive in background
│   └── BootCompletedReceiver.kt   # Restarts service after device reboot
└── ui/
    ├── navigation/
    ├── auth/                     # Onboarding, Phone, OTP, 2FA, Setup Checklist
    ├── dashboard/                # Status, Master toggle, Mode picker, Stats
    ├── log/                      # Blocked Log + Unblock & Allow
    └── settings/                 # Rules, Group protection, Local Allowlist, Logout
```

---

## 3. Extensible Filter Pipeline (v2 AI / Challenge Mode Hook)

Every rule implements a single suspend interface:

```kotlin
interface MessageFilterRule {
    val name: String
    suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult
}

sealed interface RuleResult {
    data object Continue : RuleResult
    data class Allow(val reason: String) : RuleResult
    data class Enforce(val reason: String) : RuleResult
    // v2 extension point:
    // data class Challenge(val prompt: String) : RuleResult
}
```

- `FilterContext` provides **lazy, cached lookups** (`hasPriorOutgoingMessage()`, `mutualGroupsCount()`, `isLocallyAllowed()`) so expensive TDLib calls like `getChatHistory` or `getGroupsInCommon` are **only executed if earlier fast rules (contacts, allowlist, system) didn't already allow the message**.
- In v2, an `AiChallengeRule` or `LocalClassifierRule` can be inserted right before `StrangerFallbackRule` without touching the service, DB, or existing rules.

---

## 4. Persistence Schemas

### 4.1 Room Database (`ShieldDatabase`, version 1)

**Table: `blocked_events`**
| Column | Type | Notes |
| :--- | :--- | :--- |
| `id` | `Long` (PK, auto) | |
| `eventType` | `String` | `STRANGER_DM` \| `STRANGER_GROUP` |
| `chatId` | `Long` | Telegram chat ID |
| `senderUserId` | `Long` | Sender or inviter user ID |
| `senderDisplayName` | `String` | First + last name at time of event |
| `senderUsername` | `String?` | `@username` if present |
| `chatTitle` | `String?` | Group title for `STRANGER_GROUP` |
| `messageSnippet` | `String` | First 200 chars of message (empty for group add) |
| `actionTaken` | `String` | `BLOCKED_AND_DELETED`, `ARCHIVED_AND_MUTED`, `LEFT_GROUP`, `SHADOW_LOGGED` |
| `reason` | `String` | Rule reason (e.g., `stranger_dm`) |
| `unblocked` | `Boolean` | Default `false` |
| `createdAtEpochMs` | `Long` | Indexed for sorting & 30-day pruning |

**Table: `local_allowlist`**
| Column | Type | Notes |
| :--- | :--- | :--- |
| `userId` | `Long` (PK) | Telegram user ID |
| `displayName` | `String` | For display in Allowlist settings screen |
| `username` | `String?` | Optional `@username` |
| `addedAtEpochMs` | `Long` | Timestamp |

### 4.2 DataStore Preferences (`SettingsStore`)
- `protection_enabled: Boolean` (default `true` after onboarding)
- `enforcement_mode: String` (`BLOCK_AND_DELETE` | `ARCHIVE_AND_MUTE` | `SHADOW`, default `BLOCK_AND_DELETE`)
- `allow_mutual_group_members: Boolean` (default `false`)
- `auto_leave_stranger_groups: Boolean` (default `true`)
- `block_stranger_group_inviter: Boolean` (default `false`)
- `activated_at_epoch_sec: Long` (set when user completes login & enables protection)
- `last_processed_message_epoch_sec: Long` (tracks watermark for reconnect catch-up)

---

## 5. Android Background Service & Reliability

- **Foreground Service (`ShieldForegroundService`):**
  - Declared in `AndroidManifest.xml` with `android:foregroundServiceType="specialUse"` (with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` documented in manifest for Android 14+ compliance).
  - Returns `START_STICKY` so Android restarts it if killed under memory pressure.
  - Uses a `NotificationManager.IMPORTANCE_MIN` channel (*"Spam Shield Protection"*) so the persistent notification is silent and collapsed.
  - Starts the `EventProcessor` coroutine loop inside a `SupervisorJob` scope.
- **Reboot Recovery (`BootCompletedReceiver`):**
  - Listens for `ACTION_BOOT_COMPLETED` and `ACTION_MY_PACKAGE_REPLACED`.
  - If the user has an active session and `protection_enabled == true`, starts `ShieldForegroundService`.
- **Battery Optimization Prompt:**
  - Onboarding checks `PowerManager.isIgnoringBatteryOptimizations(packageName)` and offers a 1-tap button to open `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

---

## 6. TDLib Packaging & Build Secrets

- **TDLib Dependency:** Use a prebuilt Android TDLib AAR (e.g., `com.github.tdlibx:td` via JitPack, or a pinned local `libs/tdlib.aar` documented in `app/build.gradle.kts`) supporting `arm64-v8a` and `armeabi-v7a`.
- **Build-Time Secrets:**
  - `app/build.gradle.kts` reads `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` from `local.properties` (falling back to environment variables for CI) and exposes them via `BuildConfig`.
  - Fails the build with a clear error message if missing on release builds.
- **Distribution:**
  - Signed release APK built locally or via GitHub Actions and distributed to friends & family via GitHub Releases / direct sideload.
