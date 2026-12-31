package com.tgspamshield.domain.sms

import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository

class SmsProcessor(
    private val smsRuleRepository: SmsRuleRepository,
    private val smsStore: SmsStore,
    private val blockedEventRepository: BlockedEventRepository,
    private val settingsRepository: SettingsRepository,
    private val incomingSmsNotifier: IncomingSmsNotifier,
    private val filterEngine: SmsFilterEngine = SmsFilterEngine(),
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun process(sms: IncomingSms): SmsFilterDecision {
        val normalizedAddress = SmsAddressNormalizer.normalize(sms.address)
        val settings = settingsRepository.getSettings()
        val isSenderBlocked = normalizedAddress.isNotEmpty() && smsRuleRepository.isSenderBlocked(normalizedAddress)
        val isSavedContact = smsStore.isSavedContact(sms.address)
        val rules = smsRuleRepository.getRules()

        val decision = filterEngine.evaluate(
            sms = sms,
            rules = rules,
            isSenderBlocked = isSenderBlocked,
            isSavedContact = isSavedContact,
            smsProtectionEnabled = settings.smsProtectionEnabled,
            skipSavedContacts = settings.smsSkipSavedContacts,
            allowedSenders = settings.smsAllowedSenders,
            blockedSenders = settings.smsBlockedSenders,
        )

        when (decision) {
            is SmsFilterDecision.Allow -> {
                val existingThreadId = if (settings.mutedSmsThreadIds.isNotEmpty() && normalizedAddress.isNotEmpty()) {
                    val threads = smsStore.cachedThreads.value.ifEmpty { smsStore.getThreads() }
                    threads.firstOrNull { thread ->
                        SmsAddressNormalizer.normalize(thread.address) == normalizedAddress
                    }?.threadId
                } else {
                    null
                }
                val preMuted = existingThreadId != null && existingThreadId in settings.mutedSmsThreadIds
                val threadId = smsStore.insertIncoming(sms, markSeen = preMuted) ?: 0L
                val isMuted = preMuted || (threadId > 0L && threadId in settings.mutedSmsThreadIds)
                if (!isMuted && incomingSmsNotifier.activeThreadId != threadId) {
                    val displayName = smsStore.resolveDisplayName(sms.address)
                    incomingSmsNotifier.notifyIncomingSms(
                        threadId = threadId,
                        address = sms.address,
                        displayName = displayName,
                        body = sms.body,
                        timestampEpochMs = sms.timestampEpochMs,
                    )
                }
            }

            is SmsFilterDecision.Match -> {
                val reasonText = decision.matchedPattern?.let { "Rule: $it" } ?: decision.reason
                val now = nowEpochMs()
                val snippet = sms.body.take(MAX_SNIPPET_CHARS)

                when (decision.action) {
                    SmsAction.DELETE -> {
                        blockedEventRepository.insert(
                            BlockedEvent(
                                eventType = EventType.SMS_SPAM,
                                chatId = 0L,
                                senderUserId = 0L,
                                senderDisplayName = sms.address,
                                messageSnippet = snippet,
                                actionTaken = ActionTaken.SMS_DELETED,
                                reason = reasonText,
                                createdAtEpochMs = now,
                            ),
                        )
                    }

                    SmsAction.MUTE -> {
                        smsStore.insertIncoming(sms, markSeen = true)
                        blockedEventRepository.insert(
                            BlockedEvent(
                                eventType = EventType.SMS_SPAM,
                                chatId = 0L,
                                senderUserId = 0L,
                                senderDisplayName = sms.address,
                                messageSnippet = snippet,
                                actionTaken = ActionTaken.SMS_MUTED,
                                reason = reasonText,
                                createdAtEpochMs = now,
                            ),
                        )
                    }

                    SmsAction.DELETE_AND_MUTE -> {
                        if (normalizedAddress.isNotEmpty()) {
                            smsRuleRepository.blockSender(
                                SmsBlockedSender(
                                    normalizedAddress = normalizedAddress,
                                    displayAddress = sms.address,
                                    reason = reasonText,
                                    blockedAtEpochMs = now,
                                ),
                            )
                        }
                        smsStore.addSystemBlockedNumber(sms.address)
                        blockedEventRepository.insert(
                            BlockedEvent(
                                eventType = EventType.SMS_SPAM,
                                chatId = 0L,
                                senderUserId = 0L,
                                senderDisplayName = sms.address,
                                messageSnippet = snippet,
                                actionTaken = ActionTaken.SMS_DELETED_AND_MUTED,
                                reason = reasonText,
                                createdAtEpochMs = now,
                            ),
                        )
                    }
                }
            }
        }

        return decision
    }

    suspend fun unblockSmsSender(address: String) {
        val normalized = SmsAddressNormalizer.normalize(address)
        if (normalized.isNotEmpty()) {
            smsRuleRepository.unblockSender(normalized)
        }
        settingsRepository.removeSmsBlockedSender(address)
        smsStore.removeSystemBlockedNumber(address)
    }

    private companion object {
        const val MAX_SNIPPET_CHARS = 200
    }
}
