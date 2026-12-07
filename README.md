# TG Spam Shield

A lightweight, self-contained **Android companion app** for Telegram that runs quietly in the background using **TDLib** to automatically block unsolicited DMs from strangers and leave unwanted group invites—while you keep using the official Telegram app.

## Why a Companion App?
- **No custom Telegram client to maintain:** Friends and family keep using the official Telegram app.
- **No server hosting required:** Runs locally on the user's Android device via a Foreground Service.
- **Privacy-first:** All filtering happens on-device; no messages are sent to third-party servers in v1.
- **Built for sharing:** Distribute as a signed `.apk` (e.g., via GitHub Releases) with your `api_id`/`api_hash` injected at build time so friends and family just install and log in.

## v1 Feature Summary
- **Allowlist-First DM Protection:** Automatically allows Telegram contacts, official Telegram service accounts, bots you started, people you have previously messaged, and (optionally) mutual group members.
- **Configurable Actions:**
  - **Block & Delete (Local)** *(Default)*
  - **Archive & Mute** *(Softer mode)*
  - **Shadow / Dry-Run Mode** *(Log only, no Telegram mutations)*
- **Stranger Group Protection:** Automatically leaves and deletes groups when added by a non-contact (with optional inviter block) + a **1-tap button** to set Telegram's native *Invites → My Contacts* privacy setting.
- **Blocked Log & Recovery:** Local log of blocked messages (30-day auto-prune) with 1-tap **Unblock & Allow** that unblocks the user on Telegram and adds them to a local allowlist.
- **v2-Ready Filter Pipeline:** Modular filter interface designed to plug in AI / "Challenge Mode" later without rewriting core logic.

## Documentation
- [AGENTS.md](AGENTS.md) — Rules and conventions for AI coding agents working on this repo.
- [docs/SPEC.md](docs/SPEC.md) — Functional specification, filtering rules, and UX flows.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Package architecture, data models, DI, and Android lifecycle.
- [docs/TDLIB_FLOW.md](docs/TDLIB_FLOW.md) — TDLib auth state machine, event handling, and edge cases.
- [docs/TASKS.md](docs/TASKS.md) — Phased implementation milestones and acceptance criteria.
- [docs/RELEASE_AND_SIDELOAD.md](docs/RELEASE_AND_SIDELOAD.md) — Keystore template setup, CI R8 release verification, sideloading guide, and live burn-in / QA checklist.

## TDLib Dependency & Native Setup

- **Default Setup (JitPack):** Out-of-the-box, the app resolves prebuilt Android TDLib `com.github.tdlibx:td:1.8.56` via JitPack in `app/build.gradle.kts`. This packages precompiled native `libtdjni.so` binaries for all major architectures (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) automatically.
- **Optional Local AAR Override:** If you wish to use a custom or self-built TDLib version, drop your `tdlib.aar` (or any `.aar` file) into `app/libs/`. The build configuration automatically detects files matching `app/libs/*.aar` and gives them precedence over the JitPack dependency. (`app/libs/*.aar` is ignored by git via `.gitignore`).

## Build Configuration (Secrets)
Copy `local.properties.example` to `local.properties` and provide your Telegram API credentials from [my.telegram.org](https://my.telegram.org):

```properties
TELEGRAM_API_ID=12345678
TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

Never commit `local.properties` or signing keystores to git.

## Release APK Build & Sideloading
To build a signed R8 release APK for distribution and sideloading:
1. Copy `keystore.properties.example` to `keystore.properties` and configure your signing keys.
2. Run `./gradlew assembleRelease` to compile the optimized signed APK at `app/build/outputs/apk/release/app-release.apk`.
3. For comprehensive steps on keystore generation, signature verification, sideloading for friends & family, and physical-phone live burn-in / secondary-account QA, see [docs/RELEASE_AND_SIDELOAD.md](docs/RELEASE_AND_SIDELOAD.md).

