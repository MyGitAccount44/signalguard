# Release and Sideloading Guide — TG Spam Shield

This guide covers everything you need to know about obtaining Telegram API credentials, generating a release signing keystore, building and verifying the signed R8 release APK, sideloading for friends and family, and performing live burn-in / QA testing.

---

## Option A (Recommended for Windows / Zero Local Setup): 1-Click GitHub Actions Signed APK Build

If you are on Windows or do not have Android Studio, JDK 21, or Android SDK installed locally, you can build signed release APKs instantly using GitHub Actions with zero local setup:

1. **Get Telegram API Credentials:**
   - Go to [https://my.telegram.org](https://my.telegram.org) and log in with your Telegram phone number.
   - Navigate to **API development tools** and create an application to obtain your `api_id` (numeric) and `api_hash` (32-character hex string).
2. **Configure GitHub Repository Secrets:**
   - Open your fork or repository on GitHub.
   - Go to **Settings -> Secrets and variables -> Actions -> New repository secret**.
   - Add `TELEGRAM_API_ID` and `TELEGRAM_API_HASH`.
3. **Configure Persistent Keystore (Recommended for Seamless Upgrades):**
   - *Why?* To allow future APK updates to install over existing builds without uninstalling, you should sign releases with a persistent key.
   - **Step 1:** Create a secret named `RELEASE_KEYSTORE_PASSWORD` and set it to a secure password.
   - **Step 2:** Go to **Actions -> Build Signed Release APK -> Run workflow** and trigger it once.
   - **Step 3:** From the completed workflow run, download the 1-day retention artifact named **keystore-bootstrap-save-to-github-secret**.
   - **Step 4:** Open the downloaded `RELEASE_KEYSTORE_BASE64.txt` file and copy its contents.
   - **Step 5:** Create a new repository secret named `RELEASE_KEYSTORE_BASE64` and paste the base64 string.
   - *(Note: If `RELEASE_KEYSTORE_BASE64` is omitted, the workflow will automatically generate a secure one-time ephemeral signing key so you can still download and install the APK immediately).*
4. **Run the Workflow & Download APK:**
   - Go to **Actions -> Build Signed Release APK -> Run workflow**.
   - Optionally enter a `version_tag` (e.g. `v0.1.0`) to automatically publish a GitHub Release with release notes.
   - Once complete, download the `tg-spam-shield-release-apk` artifact (or find it on the GitHub Release page), verify its SHA-256 checksum from the workflow summary, and sideload to your Android device.

---

## Option B: Local CLI Build (Android SDK / JDK Required)

If you prefer building locally on your machine using Gradle and the Android SDK:

### 1. Prerequisites & Telegram API Credentials


TG Spam Shield connects to Telegram via TDLib. To compile the app, you must supply a valid Telegram API ID and API Hash.

1. Go to [https://my.telegram.org](https://my.telegram.org) and log in with your Telegram phone number.
2. Navigate to **API development tools**.
3. Create a new application (provide any app title and short name, e.g. `TG Spam Shield`).
4. Note your `api_id` (numeric) and `api_hash` (32-character hex string).
5. In the project root directory, create a `local.properties` file (which is git-ignored and never committed) and add your credentials:
   ```properties
   sdk.dir=/path/to/android/sdk
   TELEGRAM_API_ID=12345678
   TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
   ```

---

## 2. Generating a Release Keystore (`keytool`)

To produce a signed release APK suitable for distribution and sideloading, you must generate a release signing keystore.

1. Run the following command in your terminal to generate a secure 2048-bit RSA keystore:
   ```bash
   keytool -genkeypair -v -keystore release-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias tg-spam-shield
   ```
   *Note: Choose strong passwords for both the keystore and the key alias, and store them securely.*

2. Copy the example template `keystore.properties.example` to `keystore.properties`:
   ```bash
   cp keystore.properties.example keystore.properties
   ```

3. Edit `keystore.properties` and fill in your actual store password and key password:
   ```properties
   storeFile=release-keystore.jks
   storePassword=your_secure_store_password
   keyAlias=tg-spam-shield
   keyPassword=your_secure_key_password
   ```

   > [!IMPORTANT]
   > `keystore.properties`, `*.jks`, and `*.keystore` are strictly git-ignored. Never commit them to version control.

4. **CI Environment Variables Alternative:**
   For CI/CD pipelines (like GitHub Actions), release signing can be configured using environment variables:
   - `RELEASE_KEYSTORE_PATH` (or base64 encoded keystore decoded in workflow)
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS`
   - `RELEASE_KEY_PASSWORD`

---

## 3. Building & Verifying the Signed R8 Release APK

Once your `local.properties` and `keystore.properties` are configured, build the optimized R8 release APK:

```bash
./gradlew assembleRelease
```

The resulting signed APK will be located at:
`app/build/outputs/apk/release/app-release.apk`

### Verification Checks:
1. **Verify APK Signature:**
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
2. **Inspect Stripped Permissions:**
   Using Android SDK `aapt2`, verify that the app does not request unnecessary dangerous permissions (e.g., no external storage access):
   ```bash
   aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
   ```

---

## 4. Sideloading & Setup Guide for Friends & Family

If you are distributing the APK to friends, family members, or beta testers outside the Google Play Store, follow these steps:

1. **Transfer the APK:** Transfer `app-release.apk` to the target Android device (via USB, secure file sharing, or direct download).
2. **Allow Unknown Sources:** Tap on the APK file to install. When prompted by Android ("For your security, your phone is not allowed to install unknown apps from this source"), tap **Settings** and toggle **Allow from this source**.
3. **Log In:** Open **TG Spam Shield**, enter your phone number, receive the Telegram login code (delivered to your official Telegram app), and enter your OTP (plus 2FA cloud password if enabled).
4. **Run Alongside Official Telegram:** TG Spam Shield runs seamlessly alongside the official Telegram app, operating as an authorized TDLib client.
5. **Grant Notification Permission:** Allow Notification access so the shield can monitor incoming messages in the background silently.
6. **Battery Optimization Exemption:** When prompted, exempt TG Spam Shield from aggressive battery optimization so background spam filtering runs reliably 24/7.
7. **1-Tap Protection:** Tap the prominent 1-tap **"Restrict Group Invites to Contacts Only"** card to lock down your account against unwanted group/channel spam.

---

## 5. Physical-Phone Live Burn-In & Secondary-Account QA Checklist

Before enabling active blocking on your primary personal account, we recommend a rigorous two-phase QA and burn-in procedure:

### Phase 1: 24–48h Live Shadow Mode Burn-In (Primary Account)
1. **Enable Shadow / Dry-Run Mode:** In app settings, set Enforcement Mode to **Shadow / Dry-Run**.
2. **Observe Real Traffic:** Let the app run in the background on your daily primary account for 24 to 48 hours.
3. **Verify Zero False Positives:** Inspect the Blocked Log / Activity Feed to ensure:
   - Contacts, Saved Messages, official Telegram login codes (`777000`), official support (`42777`), started bots, prior outgoing conversations, and pre-activation unread messages are **never** blocked or affected.
   - Logs show `SHADOW_WOULD_BLOCK` or `SHADOW_WOULD_LEAVE_GROUP` entries when spam patterns are detected, with **zero actual Telegram mutations** performed.

### Phase 2: Secondary-Account Active Enforcement Test
1. **Test Account Setup:** Using a secondary test account with no prior message history, connect TG Spam Shield with Active Enforcement enabled.
2. **Verify Block & Delete:** Send a test spam message from an unknown external account; verify it is blocked and deleted instantly.
3. **Verify Archive & Mute:** Test non-contact direct message filtering rules (Archive & Mute).
4. **Verify 1-Tap Recovery:** Tap **"Unblock & Allow"** in the notification/blocked log; verify instant recovery and successful follow-up DM delivery.
5. **Verify Stranger Group Auto-Leave:** Have an unknown account add the test account to an unsolicited group; verify automatic group leave and optional inviter block.
