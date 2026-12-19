# Functional Specification — SignalGuard

## 1. Overview & Goals
SignalGuard (originally built as TG Spam Shield v1) is a self-contained Android messaging & anti-spam client that connects to the user's Telegram account via **TDLib** and optionally acts as an Android Default SMS App (`ROLE_SMS`) to block unsolicited stranger DMs, leave unwanted stranger-created group chats, and filter keyword/regex SMS spam.

### Primary Users
- The developer (strict anti-spam protection).
- Non-technical friends & family (simple install via APK, simple toggles, safe recovery if someone real is blocked).

### v1 Scope (In)
- Deterministic, rule-based DM filtering (Contacts + History + Official accounts + optional Mutual Groups).
- Configurable enforcement modes: **Block & Delete (Local)**, **Archive & Mute**, and **Shadow / Dry-Run**.
- Stranger group invite auto-leave + delete (with optional inviter block).
- 1-tap helper to configure Telegram's native `Invites -> My Contacts` privacy rule.
- Local Blocked Log with 30-day auto-prune and 1-tap **Unblock & Allow**.
- Clean filter pipeline abstraction ready for v2 AI / Challenge Mode.

### Non-Goals (Out of v1)
- Replacing the official Telegram UI (no chat list, composer, or media viewer).
- LLM / AI classification or Challenge Mode auto-replies (deferred to v2).
- Auto-reporting spam accounts to Telegram (omitted for account safety).
- iOS support (Android only in v1).
- Server-side hosting or cloud telemetry.

---

## 2. DM Filtering Rules & Precedence

When an incoming private (1:1) message arrives, evaluate rules strictly in this order. The **first matching rule** decides the outcome:

1. **Protection Enabled & Timestamp Guard:**
   - If protection is disabled → `ALLOW (protection_disabled)`.
   - If `message.date < settings.activatedAtEpochSec` → `ALLOW (pre_activation_message)`.
2. **Self & System Safety Guard (Hardcoded, cannot be disabled):**
   - If `isOutgoing == true` → `ALLOW (outgoing)`.
   - If `senderUserId == currentUserId` → `ALLOW (saved_messages)`.
   - If `senderUserId in {777000L, 42777L}` or `user.isSupport` → `ALLOW (telegram_official)`.
3. **Local Allowlist:**
   - If `senderUserId` is in local `local_allowlist` table (e.g., previously unblocked by user) → `ALLOW (local_allowlist)`.
4. **Telegram Contacts:**
   - If `user.isContact == true` or `user.isMutualContact == true` → `ALLOW (telegram_contact)`.
5. **Started Bots:**
   - If `user.type == BOT` and chat has prior outgoing message from current user (e.g., `/start`) → `ALLOW (started_bot)`.
   - Otherwise, unsolicited bot DMs are treated as strangers.
6. **Prior Conversation History:**
   - If the 1:1 chat contains at least one prior outgoing message sent by the current user → `ALLOW (prior_history)`.
7. **Mutual Groups (Optional, Default: OFF):**
   - If `settings.allowMutualGroupMembers == true` and `getGroupsInCommon(senderUserId)` returns `>= 1` shared group → `ALLOW (mutual_group)`.
8. **Fallback (Stranger DM):**
   - No allow rule matched → `ENFORCE (stranger_dm)` using the user's selected Enforcement Mode.

---

## 3. Enforcement Modes (Stranger DMs)

Users can switch modes at any time from the Dashboard:

| Mode | Default? | Telegram Actions Taken | Local Log |
| :--- | :--- | :--- | :--- |
| **Block & Delete (Local)** | **Yes** | 1. Block sender (`BlockListMain`)<br>2. Delete chat locally (`revoke = false`) | Logged as `BLOCKED_AND_DELETED` |
| **Archive & Mute** | No | 1. Mute chat notifications permanently<br>2. Move chat to `ChatListArchive` | Logged as `ARCHIVED_AND_MUTED` |
| **Shadow / Dry-Run** | No | None (read-only) | Logged as `SHADOW_WOULD_BLOCK` |

> **Safety Rule:** Never call `reportChat` / `reportSpam`. Apply a 1–3s jittered delay before executing mutation calls to stay well within Telegram rate limits.

---

## 4. Stranger Group Protection

### 4.1 Native Privacy Helper (Onboarding & Settings)
- Provide a 1-tap toggle/button: **"Restrict Group Invites to Contacts Only"**.
- Calls TDLib `setUserPrivacySettingRules` for `UserPrivacySettingAllowChatInvites` with rule `UserPrivacySettingRuleAllowContacts`.
- Displays current status by querying `getUserPrivacySettingRules`.

### 4.2 Auto-Leave on Stranger Group Add
When the user is added to a basic group or supergroup (`MessageChatAddMembers` containing `currentUserId`, or newly discovered group chat with `message.date >= activatedAtEpochSec`):
1. Identify the inviter (`message.senderId`).
2. If inviter is self, a Telegram contact, or in `local_allowlist` → `ALLOW`.
3. Otherwise (if `settings.autoLeaveStrangerGroups == true`, default **ON**):
   - In **Shadow Mode**: log as `SHADOW_WOULD_LEAVE_GROUP`.
   - In **Active Modes**:
     1. Leave the group (`leaveChat`).
     2. Delete the chat locally (`deleteChat`).
     3. If `settings.blockStrangerGroupInviter == true` (default **OFF**): block the inviter (`BlockListMain`).
     4. Record event in `blocked_events` (group title, inviter info, timestamp, action).

---

## 5. Blocked Log & Recovery ("Unblock & Allow")

- Every enforced or shadow-logged event is saved locally in Room (`blocked_events`):
  - `id`, `eventType` (`STRANGER_DM` | `STRANGER_GROUP`), `senderUserId`, `senderDisplayName`, `senderUsername`, `chatTitle` (for groups), `messageSnippet` (truncated to 200 chars), `actionTaken`, `reason`, `createdAtEpochMs`.
- **Auto-Prune Policy:** Automatically delete entries older than **30 days** or beyond the most recent **500 entries** (run on app start and periodically in the background service).
- **Clear Log:** Manual button in Blocked Log screen to wipe all log entries.
- **Unblock & Allow Action (on DM entries):**
  1. Calls TDLib to remove `senderUserId` from `BlockListMain` (if blocked) or unmute/unarchive (if archived).
  2. Inserts `senderUserId` into `local_allowlist` so future messages from them are never re-blocked.
  3. Marks the log entry as `unblocked = true` in the UI.

---

## 6. UI Screens & Flows

Keep the UI minimal, clean, and friendly for non-technical family members (Material 3):

1. **Onboarding & Login Flow**
   - Welcome screen explaining how the companion app works (stays linked alongside official Telegram).
   - Phone Number input (with country code).
   - Verification Code (OTP) input.
   - Optional 2FA Cloud Password input (shown only if Telegram requests `WaitPassword`).
   - Quick Setup checklist:
     - Grant Notification permission (Android 13+ `POST_NOTIFICATIONS`) for the silent service notification.
     - Request Battery Optimization Exemption (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) with plain-English explanation.
     - 1-tap **"Restrict Group Invites to Contacts Only"** toggle.
     - Choose initial mode (*Block & Delete* / *Archive & Mute* / *Shadow Mode*).

2. **Dashboard (Home Tab)**
   - Connection status pill (`Connected & Protecting` / `Reconnecting` / `Paused`).
   - Master Protection switch (On/Off).
   - Enforcement Mode selector (`Block & Delete`, `Archive & Mute`, `Shadow Mode`).
   - Quick stats card: *Blocked this week* / *Total blocked*.
   - Battery optimization warning banner if Android battery optimization is still enabled.

3. **Blocked Log Tab**
   - Chronological list of caught DMs and group invites.
   - Each card shows: sender name + `@username`, message snippet (or group title), timestamp, action badge, and **Unblock & Allow** button.
   - Top-bar action: **Clear Log**.

4. **Settings Tab**
   - **Allowlist Rules:**
     - Toggle: *Allow mutual group members* (Default: OFF).
     - Link to **Local Allowlist** screen (view & remove manually allowed users).
   - **Group Protection:**
     - Toggle: *Auto-leave stranger groups* (Default: ON).
     - Toggle: *Also block stranger who added me* (Default: OFF).
     - Button/status: *Telegram Native Invite Privacy (My Contacts)*.
   - **Account & Session:**
     - Logged-in user info (name, phone).
     - **Log Out** button (cleanly logs out TDLib session and stops Foreground Service).
   - **Diagnostics:**
     - App version, TDLib connection state, `activatedAt` timestamp.
