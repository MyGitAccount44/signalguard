# SignalGuard

A privacy-first, self-contained **Android messaging & anti-spam client** that handles both **Telegram** (via **TDLib**) and **SMS text messages** (as an optional Android Default SMS App)—keeping unsolicited stranger DMs, spam group invites, and keyword/regex SMS spam completely out of your inbox.

## Feature Summary

### Unified or Separate Messaging Client
- **Separate Tabs (Default):** Dedicated **Telegram** (`All | DMs | Groups | Channels`) and **SMS** tabs so users who haven't enabled SMS permissions yet still get a clean Telegram experience.
- **Combined Inbox (Optional):** Toggle **Settings → Inbox Layout → Combine Telegram & SMS in one inbox** to merge Telegram and SMS conversations chronologically in a single **Messages** tab with `All | Telegram | SMS` filter chips and color-coded source badges.
- **Built-In Telegram Client (Phase 1 — Text-First):** Browse DMs, Groups, and Channels, read history, send text replies, auto-mark read on open, and jump straight to the official Telegram app with 1 tap for media-heavy chats.

### Telegram Anti-Spam Shield
- **Allowlist-First DM Protection:** Automatically allows Telegram contacts, official Telegram service accounts (`777000`, `42777`, `isSupport`), bots you started, people you have previously messaged, and (optionally) mutual group members.
- **Configurable Actions:**
  - **Block & Delete (Local)** *(Default)*
  - **Archive & Mute** *(Softer mode)*
  - **Shadow / Dry-Run Mode** *(Log only, no Telegram mutations)*
- **Smart Notifications Flag (`Notify for Allowed DMs`):** Optional zero-buzz mode for free Telegram accounts—mute Private Chats in official Telegram and let SignalGuard alert you only for contacts & allowed senders on an independent `Allowed Messages` channel.
- **Stranger Group Protection:** Automatically leaves and deletes groups when added by a non-contact (with optional inviter block) + a **1-tap button** to set Telegram's native *Invites → My Contacts* privacy setting.

### Default SMS App & Keyword / Regex Filtering
- **Custom SMS Filter Rules:** Create case-insensitive **Contains text** or **Regex** rules (stored locally in Room DB) with live regex validation and a built-in **Test a sample message** tester.
- **3 Enforcement Actions:** **Delete** (dropped before inbox), **Mute** (saved silently, no vibration), or **Delete & Mute** (dropped + sender added to local & Android system blocked numbers).
- **Saved Contacts Safety Guard:** Enabled by default so texts from people in your phone contacts are never dropped by keyword rules.
- **Unified Blocked Log & Recovery:** Local log of caught Telegram & SMS spam (30-day / 500-row auto-prune) with 1-tap **Unblock & Allow**.

## Privacy & Architecture
- **100% On-Device:** All Telegram and SMS filtering runs locally on your Android device—no third-party servers or telemetry.
- **v2-Ready Filter Pipeline:** Modular filter interface designed to plug in AI / Challenge Mode or Phase 2 inline Telegram media without rewriting core logic.
- **Seamless Upgrades:** Keeps internal Android `applicationId = "com.tgspamshield"` for uninterrupted in-place upgrades across releases.

## Documentation
- [AGENTS.md](AGENTS.md) — Rules and conventions for AI coding agents working on this repo.
- [docs/SPEC.md](docs/SPEC.md) — Functional specification, filtering rules, and UX flows.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Package architecture, data models, DI, and Android lifecycle.
- [docs/TDLIB_FLOW.md](docs/TDLIB_FLOW.md) — TDLib auth state machine, event handling, and edge cases.
- [docs/TASKS.md](docs/TASKS.md) — Phased implementation milestones and acceptance criteria.
- [docs/RELEASE_AND_SIDELOAD.md](docs/RELEASE_AND_SIDELOAD.md) — Keystore setup, 1-click GitHub Actions APK builds, sideloading guide, and QA checklist.

## TDLib Dependency & Native Setup
- **Default Setup (JitPack):** Out-of-the-box, the app resolves prebuilt Android TDLib `com.github.tdlibx:td:1.8.56` via JitPack in `app/build.gradle.kts`, bundling `libtdjni.so` for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`.
- **Optional Local AAR Override:** Drop a custom `tdlib.aar` into `app/libs/` to override JitPack (`app/libs/*.aar` is git-ignored).

## Build Configuration (Secrets)
Copy `local.properties.example` to `local.properties` and provide your Telegram API credentials from [my.telegram.org](https://my.telegram.org):

```properties
TELEGRAM_API_ID=12345678
TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

Never commit `local.properties` or signing keystores to git.

## Release APK Build & Sideloading
You can build signed release APKs either via 1-click GitHub Actions (recommended for Windows / zero local setup) or locally via Gradle:

- **Option A (Recommended — Zero Local Install via GitHub Actions):**
  Configure repository secrets (`TELEGRAM_API_ID`, `TELEGRAM_API_HASH`, and optional `RELEASE_KEYSTORE_PASSWORD`/`RELEASE_KEYSTORE_BASE64`) in GitHub, then trigger **Actions → Build Signed Release APK → Run workflow**.
- **Option B (Local CLI Build):**
  Copy `keystore.properties.example` to `keystore.properties`, configure your signing keys, and run `./gradlew assembleRelease` to compile the optimized signed APK at `app/build/outputs/apk/release/app-release.apk`.

For full step-by-step instructions, see [docs/RELEASE_AND_SIDELOAD.md](docs/RELEASE_AND_SIDELOAD.md).
