package com.tgspamshield.domain.processor

import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.FilterDecision
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.GroupMessageEvent
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.domain.notifier.NoOpAllowedMessageNotifier
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ProcessResult {
    data class Allowed(val reason: String) : ProcessResult
    data class Enforced(val blockedEvent: BlockedEvent) : ProcessResult
    data object Deduplicated : ProcessResult
    data class Failed(val error: Throwable) : ProcessResult
}

class EventProcessor(
    private val telegramClient: TelegramClient,
    private val settingsRepository: SettingsRepository,
    private val allowlistRepository: AllowlistRepository,
    private val blockedEventRepository: BlockedEventRepository,
    private val filterPipeline: FilterPipeline = FilterPipeline(),
    private val actionThrottler: ActionThrottler = ActionThrottler(),
    private val allowedMessageNotifier: AllowedMessageNotifier = NoOpAllowedMessageNotifier,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    fun start(scope: CoroutineScope): Job {
        return scope.launch {
            telegramClient.incomingEvents.collect { event ->
                process(event)
            }
        }
    }

    suspend fun process(event: IncomingEvent): ProcessResult {
        return when (event) {
            is PrivateMessageEvent -> processPrivateMessage(event)
            is GroupAddEvent -> processGroupAdd(event)
            is GroupMessageEvent -> processGroupMessage(event)
        }
    }

    private suspend fun processPrivateMessage(event: PrivateMessageEvent): ProcessResult {
        var burstKeyToRelease: BurstKey? = null
        try {
            val currentUserId = resolveCurrentUserId()
            val fastBypass = event.isOutgoing ||
                currentUserId <= 0L ||
                event.senderUserId == currentUserId ||
                event.senderUserId in OFFICIAL_TELEGRAM_USER_IDS
            val acquiredBurstKey: BurstKey? = if (fastBypass) {
                null
            } else {
                val key = BurstKey.PrivateDm(event.senderUserId)
                if (!actionThrottler.tryAcquireBurst(key)) {
                    return ProcessResult.Deduplicated
                }
                burstKeyToRelease = key
                key
            }

            val settings = settingsRepository.getSettings()
            val ctx = buildFilterContext(settings = settings, currentUserId = currentUserId)
            return when (val decision = filterPipeline.evaluate(event, ctx)) {
                is FilterDecision.Allow -> {
                    if (acquiredBurstKey != null) {
                        actionThrottler.releaseBurst(acquiredBurstKey)
                        burstKeyToRelease = null
                    }
                    if (settings.activatedAtEpochSec > 0L && event.messageEpochSec >= settings.activatedAtEpochSec) {
                        settingsRepository.updateLastProcessedMessageEpochSec(event.messageEpochSec)
                    }
                    val isChatMuted = event.isMuted ||
                        telegramClient.cachedChats.value.firstOrNull { it.chatId == event.chatId }?.isMuted == true
                    if (settings.notifyAllowedDms &&
                        !isChatMuted &&
                        decision.reason !in NON_NOTIFIABLE_ALLOW_REASONS &&
                        allowedMessageNotifier.activeChatId != event.chatId
                    ) {
                        val sender = ctx.senderProfile(event.senderUserId)
                        val displayName = sender?.displayName?.takeIf { it.isNotBlank() }
                            ?: if (event.senderUserId == 777000L) "Telegram" else "User ${event.senderUserId}"
                        val snippet = if (event.messageText.isBlank()) {
                            "[Media]"
                        } else {
                            event.messageText.take(MAX_SNIPPET_CHARS)
                        }
                        try {
                            allowedMessageNotifier.notifyAllowedMessage(
                                AllowedMessageNotification(
                                    chatId = event.chatId,
                                    senderUserId = event.senderUserId,
                                    senderDisplayName = displayName,
                                    senderUsername = sender?.username,
                                    messageSnippet = snippet,
                                    allowReason = decision.reason,
                                    timestampEpochSec = event.messageEpochSec,
                                    mediaThumbnailPath = event.mediaThumbnailPath,
                                ),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // non-fatal
                        }
                    }
                    ProcessResult.Allowed(decision.reason)
                }
                is FilterDecision.Enforce -> {
                    val sender = ctx.senderProfile(event.senderUserId)
                    val snippet = if (event.messageText.isBlank()) {
                        "[Media]"
                    } else {
                        event.messageText.take(MAX_SNIPPET_CHARS)
                    }
                    val actionTaken = when (decision.mode) {
                        EnforcementMode.BLOCK_AND_DELETE -> {
                            actionThrottler.runThrottledMutation {
                                telegramClient.blockSender(event.senderUserId)
                                telegramClient.deleteChatLocal(event.chatId)
                            }
                            ActionTaken.BLOCKED_AND_DELETED
                        }
                        EnforcementMode.ARCHIVE_AND_MUTE -> {
                            actionThrottler.runThrottledMutation {
                                telegramClient.muteAndArchiveChat(event.chatId)
                            }
                            ActionTaken.ARCHIVED_AND_MUTED
                        }
                        EnforcementMode.SHADOW -> ActionTaken.SHADOW_WOULD_BLOCK
                    }
                    if (acquiredBurstKey != null) {
                        actionThrottler.commitBurst(acquiredBurstKey)
                    }
                    val raw = BlockedEvent(
                        eventType = EventType.STRANGER_DM,
                        chatId = event.chatId,
                        senderUserId = event.senderUserId,
                        senderDisplayName = sender?.displayName ?: "User ${event.senderUserId}",
                        senderUsername = sender?.username,
                        chatTitle = null,
                        messageSnippet = snippet,
                        actionTaken = actionTaken,
                        reason = decision.reason,
                        unblocked = false,
                        createdAtEpochMs = nowEpochMs(),
                    )
                    val id = blockedEventRepository.insert(raw)
                    val saved = raw.copy(id = id)
                    settingsRepository.updateLastProcessedMessageEpochSec(event.messageEpochSec)
                    burstKeyToRelease = null
                    ProcessResult.Enforced(saved)
                }
            }
        } catch (e: CancellationException) {
            burstKeyToRelease?.let { key ->
                withContext(NonCancellable) {
                    actionThrottler.releaseBurst(key)
                }
            }
            throw e
        } catch (t: Throwable) {
            burstKeyToRelease?.let { key ->
                actionThrottler.releaseBurst(key)
            }
            return ProcessResult.Failed(t)
        }
    }

    private suspend fun processGroupAdd(event: GroupAddEvent): ProcessResult {
        var burstKeyToRelease: BurstKey? = null
        try {
            val settings = settingsRepository.getSettings()
            if (!settings.protectionEnabled) {
                return ProcessResult.Allowed("protection_disabled")
            }
            if (settings.activatedAtEpochSec <= 0L || event.messageEpochSec < settings.activatedAtEpochSec) {
                return ProcessResult.Allowed("pre_activation_message")
            }
            val currentUserId = resolveCurrentUserId()
            if (currentUserId <= 0L || !event.addedUserIds.contains(currentUserId)) {
                return ProcessResult.Allowed("current_user_not_added")
            }
            if (event.inviterUserId == currentUserId) {
                return ProcessResult.Allowed("self_joined")
            }
            if (event.inviterUserId in OFFICIAL_TELEGRAM_USER_IDS) {
                return ProcessResult.Allowed("telegram_official")
            }
            if (allowlistRepository.isAllowed(event.inviterUserId)) {
                return ProcessResult.Allowed("local_allowlist")
            }
            val inviter = telegramClient.getUser(event.inviterUserId)
            if (inviter?.isSupport == true) {
                return ProcessResult.Allowed("telegram_official")
            }
            if (inviter != null && (inviter.isContact || inviter.isMutualContact)) {
                return ProcessResult.Allowed("telegram_contact")
            }
            if (!settings.autoLeaveStrangerGroups) {
                return ProcessResult.Allowed("auto_leave_disabled")
            }

            val burstKey = BurstKey.GroupAdd(event.chatId)
            if (!actionThrottler.tryAcquireBurst(burstKey)) {
                return ProcessResult.Deduplicated
            }
            burstKeyToRelease = burstKey

            val actionTaken = if (settings.enforcementMode == EnforcementMode.SHADOW) {
                ActionTaken.SHADOW_WOULD_LEAVE_GROUP
            } else {
                actionThrottler.runThrottledMutation {
                    telegramClient.leaveChat(event.chatId)
                    telegramClient.deleteChatLocal(event.chatId)
                    if (settings.blockStrangerGroupInviter) {
                        telegramClient.blockSender(event.inviterUserId)
                    }
                }
                ActionTaken.LEFT_GROUP
            }
            actionThrottler.commitBurst(burstKey)
            val raw = BlockedEvent(
                eventType = EventType.STRANGER_GROUP,
                chatId = event.chatId,
                senderUserId = event.inviterUserId,
                senderDisplayName = inviter?.displayName ?: "User ${event.inviterUserId}",
                senderUsername = inviter?.username,
                chatTitle = event.chatTitle,
                messageSnippet = "",
                actionTaken = actionTaken,
                reason = "stranger_group_invite",
                unblocked = false,
                createdAtEpochMs = nowEpochMs(),
            )
            val id = blockedEventRepository.insert(raw)
            val saved = raw.copy(id = id)
            settingsRepository.updateLastProcessedMessageEpochSec(event.messageEpochSec)
            burstKeyToRelease = null
            return ProcessResult.Enforced(saved)
        } catch (e: CancellationException) {
            burstKeyToRelease?.let { key ->
                withContext(NonCancellable) {
                    actionThrottler.releaseBurst(key)
                }
            }
            throw e
        } catch (t: Throwable) {
            burstKeyToRelease?.let { key ->
                actionThrottler.releaseBurst(key)
            }
            return ProcessResult.Failed(t)
        }
    }

    private suspend fun processGroupMessage(event: GroupMessageEvent): ProcessResult {
        try {
            val settings = settingsRepository.getSettings()
            if (!settings.protectionEnabled) {
                return ProcessResult.Allowed("protection_disabled")
            }
            if (settings.activatedAtEpochSec <= 0L || event.messageEpochSec < settings.activatedAtEpochSec) {
                return ProcessResult.Allowed("pre_activation_message")
            }
            settingsRepository.updateLastProcessedMessageEpochSec(event.messageEpochSec)

            val currentUserId = resolveCurrentUserId()
            if (event.isOutgoing || (currentUserId > 0L && event.senderUserId == currentUserId)) {
                return ProcessResult.Allowed("outgoing")
            }

            val isChatMuted = event.isMuted ||
                telegramClient.cachedChats.value.firstOrNull { it.chatId == event.chatId }?.isMuted == true
            if (isChatMuted ||
                !settings.notifyAllowedDms ||
                allowedMessageNotifier.activeChatId == event.chatId
            ) {
                return ProcessResult.Allowed("group_message")
            }

            val sender = if (event.senderUserId > 0L) {
                telegramClient.getUser(event.senderUserId)
            } else {
                null
            }
            val senderName = sender?.let { profile ->
                listOf(profile.firstName.trim(), profile.lastName.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                    .ifEmpty { profile.username?.let { "@$it" }.orEmpty() }
            }?.takeIf { it.isNotBlank() }
                ?: event.senderName?.takeIf { it.isNotBlank() }
                ?: ""

            val snippet = if (event.messageText.isBlank()) {
                "[Media]"
            } else {
                event.messageText.take(MAX_SNIPPET_CHARS)
            }
            val groupTitle = event.chatTitle.trim().ifBlank { "Group Chat" }

            try {
                allowedMessageNotifier.notifyAllowedMessage(
                    AllowedMessageNotification(
                        chatId = event.chatId,
                        senderUserId = event.senderUserId,
                        senderDisplayName = senderName,
                        senderUsername = sender?.username,
                        messageSnippet = snippet,
                        allowReason = "group_message",
                        timestampEpochSec = event.messageEpochSec,
                        chatTitle = groupTitle,
                        isGroup = true,
                        isSupergroup = event.isSupergroup,
                        mediaThumbnailPath = event.mediaThumbnailPath,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // non-fatal
            }

            return ProcessResult.Allowed("group_message")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return ProcessResult.Failed(t)
        }
    }

    suspend fun unblockAndAllow(event: BlockedEvent) {
        if (event.eventType == EventType.SMS_SPAM) {
            if (event.id > 0L) {
                blockedEventRepository.markUnblocked(event.id)
            }
            return
        }
        allowlistRepository.add(
            AllowedUser(
                userId = event.senderUserId,
                displayName = event.senderDisplayName,
                username = event.senderUsername,
                addedAtEpochMs = nowEpochMs(),
            ),
        )
        actionThrottler.releaseBurst(BurstKey.PrivateDm(event.senderUserId))
        if (event.eventType == EventType.STRANGER_GROUP) {
            actionThrottler.releaseBurst(BurstKey.GroupAdd(event.chatId))
        }
        when (event.actionTaken) {
            ActionTaken.BLOCKED_AND_DELETED,
            ActionTaken.LEFT_GROUP,
            -> {
                actionThrottler.runThrottledMutation {
                    telegramClient.unblockSender(event.senderUserId)
                }
            }
            ActionTaken.ARCHIVED_AND_MUTED -> {
                actionThrottler.runThrottledMutation {
                    telegramClient.unmuteAndUnarchiveChat(event.chatId)
                }
            }
            ActionTaken.SHADOW_WOULD_BLOCK,
            ActionTaken.SHADOW_WOULD_LEAVE_GROUP,
            ActionTaken.SMS_DELETED,
            ActionTaken.SMS_MUTED,
            ActionTaken.SMS_DELETED_AND_MUTED,
            -> Unit
        }
        if (event.id > 0L) {
            blockedEventRepository.markUnblocked(event.id)
        }
    }

    private suspend fun resolveCurrentUserId(): Long {
        return (telegramClient.authState.value as? AuthState.Ready)
            ?.currentUser
            ?.id
            ?.takeIf { it != 0L }
            ?: telegramClient.getCurrentUser().id
    }

    private fun buildFilterContext(
        settings: ShieldSettings,
        currentUserId: Long,
    ): FilterContext {
        return FilterContext(
            settings = settings,
            currentUserId = currentUserId,
            userLookup = { telegramClient.getUser(it) },
            localAllowlistLookup = { allowlistRepository.isAllowed(it) },
            priorOutgoingLookup = { telegramClient.hasPriorOutgoingMessage(it) },
            mutualGroupsCountLookup = { telegramClient.getGroupsInCommonCount(it) },
        )
    }

    companion object {
        const val MAX_SNIPPET_CHARS = 200
        val OFFICIAL_TELEGRAM_USER_IDS = setOf(777000L, 42777L)
        val NON_NOTIFIABLE_ALLOW_REASONS = setOf(
            "outgoing",
            "saved_messages",
            "pre_activation_message",
            "protection_disabled",
        )
    }
}
