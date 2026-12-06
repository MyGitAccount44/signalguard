# TDLib Event Flow & Edge Cases

This document defines the exact TDLib calls, state transitions, and edge-case handling required for `TdLibClientImpl` and `EventProcessor`.

---

## 1. Initialization & Auth State Machine

TDLib communicates asynchronously via updates. Map `UpdateAuthorizationState` to a sealed Kotlin `AuthState`:

1. **`AuthorizationStateWaitTdlibParameters`** → immediately send `SetTdlibParameters`:
   - `databaseDirectory = "${context.filesDir}/tdlib"`
   - `filesDirectory = "${context.cacheDir}/tdlib_files"`
   - `useFileDatabase = false` (we don't download media)
   - `useChatInfoDatabase = true`
   - `useMessageDatabase = true`
   - `useSecretChats = false`
   - `apiId = BuildConfig.TELEGRAM_API_ID`
   - `apiHash = BuildConfig.TELEGRAM_API_HASH`
   - `systemLanguageCode = Locale.getDefault().language`
   - `deviceModel = Build.MODEL`
   - `systemVersion = Build.VERSION.RELEASE`
   - `applicationVersion = BuildConfig.VERSION_NAME`
2. **`AuthorizationStateWaitPhoneNumber`** → expose `AuthState.WaitPhoneNumber` to UI; UI calls `setAuthenticationPhoneNumber(phone)`.
3. **`AuthorizationStateWaitCode`** → expose `AuthState.WaitCode`; UI calls `checkAuthenticationCode(code)`.
4. **`AuthorizationStateWaitPassword`** → expose `AuthState.WaitPassword(hint)`; UI calls `checkAuthenticationPassword(password)`.
5. **`AuthorizationStateReady`** →
   - Fetch `getMe()` to cache `currentUserId`.
   - Fetch `getContacts()` to warm TDLib's local contact cache.
   - If `activatedAtEpochSec == 0`, set `activatedAtEpochSec = nowEpochSec()`.
   - Start `ShieldForegroundService` if `protection_enabled == true`.
6. **`AuthorizationStateLoggingOut` / `Closed`** → stop `ShieldForegroundService`, clear session state, return UI to Onboarding.

---

## 2. Incoming DM Evaluation Flow

Trigger: `UpdateNewMessage(message)` where `chat.type` is `ChatTypePrivate`.

```text
UpdateNewMessage (ChatTypePrivate)
  │
  ├─ 1. Dedup check: Have we already processed (chatId, senderUserId) in the last 30s?
  │     └─ Yes -> ignore duplicate burst from same stranger
  │
  ├─ 2. Run FilterPipeline:
  │     ├─ ProtectionEnabledRule
  │     ├─ TimestampGuardRule (message.date >= activatedAtEpochSec)
  │     ├─ SystemAndSelfRule (outgoing, self, 777000, 42777, isSupport)
  │     ├─ LocalAllowlistRule (Room lookup)
  │     ├─ ContactRule (getUser(senderUserId) -> isContact || isMutualContact)
  │     ├─ StartedBotRule (if bot && hasPriorOutgoingMessage -> Allow)
  │     ├─ PriorHistoryRule (check chat history for any prior outgoing message)
  │     ├─ MutualGroupRule (if enabled -> getGroupsInCommon(senderUserId, limit=1))
  │     └─ StrangerFallbackRule -> Enforce("stranger_dm")
  │
  └─ 3. If Enforce:
        ├─ Extract snippet (text / caption / "[Media]") truncated to 200 chars
        ├─ Wait via ActionThrottler (1–3s random jitter)
        ├─ Execute mode action:
        │   ├─ BLOCK_AND_DELETE:
        │   │     1. setMessageSenderBlockList(MessageSenderUser(senderUserId), BlockListMain())
        │   │     2. deleteChat(chatId) // local delete only
        │   ├─ ARCHIVE_AND_MUTE:
        │   │     1. setChatNotificationSettings(chatId, muteFor = Int.MAX_VALUE)
        │   │     2. addChatToList(chatId, ChatListArchive())
        │   └─ SHADOW:
        │         (no Telegram API calls)
        └─ Persist BlockedEvent to Room DB
```

### Checking Prior Outgoing History (Important Edge Case)
How to reliably check if the current user has ever messaged this person before:
- Call `getChatHistory(chatId, fromMessageId = 0, offset = 0, limit = 20, onlyLocal = false)`.
- If any returned message has `isOutgoing == true` → `hasPriorOutgoingMessage = true`.
- Also check `chat.lastReadOutboxMessageId > 0` as a fast-path signal (if the other user has read an outgoing message from us, we definitely messaged them before!).

---

## 3. Stranger Group Invite Flow

Trigger: `UpdateNewMessage(message)` in a `ChatTypeBasicGroup` or `ChatTypeSupergroup` (non-channel) where:
- `message.date >= settings.activatedAtEpochSec`
- `message.content` is `MessageChatAddMembers` and `memberUserIds` contains `currentUserId`

Steps:
1. Extract `inviterUserId` from `message.senderId` (`MessageSenderUser`).
2. If `inviterUserId == currentUserId` (user joined via invite link themselves) → `ALLOW`.
3. Look up `inviter = getUser(inviterUserId)`.
4. If `inviter.isContact || inviter.isMutualContact || isLocallyAllowed(inviterUserId)` → `ALLOW`.
5. If `settings.autoLeaveStrangerGroups == false` → `ALLOW`.
6. Otherwise, wait via `ActionThrottler` (1–3s jitter):
   - If `SHADOW`: log `SHADOW_LOGGED` (`STRANGER_GROUP`).
   - Else:
     1. `leaveChat(chatId)`
     2. `deleteChat(chatId)`
     3. If `settings.blockStrangerGroupInviter`: `setMessageSenderBlockList(MessageSenderUser(inviterUserId), BlockListMain())`
     4. Log `LEFT_GROUP` in `blocked_events`.

---

## 4. Native Privacy Helper (1-Tap Contacts-Only Invites)

- **Read current state:**
  - Call `getUserPrivacySettingRules(UserPrivacySettingAllowChatInvites())`.
  - Consider "Contacts Only" enabled if rules contain `UserPrivacySettingRuleAllowContacts` and do NOT contain `UserPrivacySettingRuleAllowAll`.
- **Enable Contacts Only:**
  - Call `setUserPrivacySettingRules(UserPrivacySettingAllowChatInvites(), UserPrivacySettingRules(arrayOf(UserPrivacySettingRuleAllowContacts())))`.

---

## 5. Offline Gaps, Reconnect & Concurrency Edge Cases

1. **Brief Offline / Reboot Gaps:**
   - TDLib automatically replays missed `UpdateNewMessage` events when reconnecting to Telegram servers.
   - Because `TimestampGuardRule` checks `message.date >= settings.activatedAtEpochSec`, missed messages from while the phone was offline are caught automatically, while pre-install unread messages are safely ignored.
2. **Burst Messages from One Stranger:**
   - A scammer often sends `"Hey"` + `"How are you?"` + a link in 3 rapid messages.
   - Maintain an in-memory `ConcurrentHashMap<Long, Long>` (`inFlightSenders`: `senderUserId -> expiryMs`) so the first message triggers evaluation/enforcement and subsequent messages in the same burst don't trigger duplicate API calls or duplicate Blocked Log rows.
3. **Contact Cache Race on First Boot:**
   - Wait for `getContacts()` to complete on `AuthorizationStateReady` before processing queued incoming events so a real contact isn't misclassified before their user profile loads.
4. **Network Failure During Enforcement:**
   - If `setMessageSenderBlockList` or `deleteChat` fails due to transient network loss, do **not** mark as blocked in the log; allow retry on next message or reconnect.
5. **Unblock & Allow Flow:**
   - Insert `senderUserId` into `local_allowlist` **before** calling `setMessageSenderBlockList(sender, null)` so that if they message immediately after being unblocked, they are already allowlisted.
