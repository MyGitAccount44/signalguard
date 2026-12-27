package com.tgspamshield.domain.messaging

import com.tgspamshield.domain.sms.SmsThreadSummary

object UnifiedInboxMerger {

    fun merge(
        telegramChats: List<TelegramChatSummary>,
        smsThreads: List<SmsThreadSummary>,
        filter: InboxSourceFilter = InboxSourceFilter.ALL,
        includeArchivedTelegram: Boolean = false,
        mutedSmsThreadIds: Set<Long> = emptySet(),
        onlineUserIds: Set<Long> = emptySet(),
    ): List<UnifiedConversation> {
        val includeTelegram = filter == InboxSourceFilter.ALL || filter == InboxSourceFilter.TELEGRAM
        val includeSms = filter == InboxSourceFilter.ALL || filter == InboxSourceFilter.SMS

        val items = buildList {
            if (includeTelegram) {
                for (chat in telegramChats) {
                    if (chat.isArchived && !includeArchivedTelegram) continue
                    val isOnline = !chat.isBot &&
                        chat.kind == TelegramChatKind.PRIVATE &&
                        (chat.isOnline || (chat.peerUserId != null && chat.peerUserId in onlineUserIds))
                    add(
                        UnifiedConversation(
                            key = "tg:${chat.chatId}",
                            source = MessageSource.TELEGRAM,
                            id = chat.chatId,
                            title = chat.title,
                            subtitle = null,
                            snippet = chat.lastMessageText,
                            timestampEpochMs = chat.lastMessageEpochMs,
                            unreadCount = chat.unreadCount,
                            telegramChatKind = chat.kind,
                            peerUserId = chat.peerUserId,
                            smsAddress = null,
                            isMuted = chat.isMuted,
                            avatarFileId = chat.avatarFileId,
                            avatarLocalPath = chat.avatarLocalPath,
                            isOnline = isOnline,
                            lastMessageSenderName = chat.lastMessageSenderName,
                            lastMessageThumbnailPath = chat.lastMessageThumbnailPath,
                            lastMessageThumbnailFileId = chat.lastMessageThumbnailFileId,
                            lastMessageIsMedia = chat.lastMessageIsMedia,
                        )
                    )
                }
            }

            if (includeSms) {
                for (thread in smsThreads) {
                    val hasDisplayName = !thread.displayName.isNullOrBlank()
                    val resolvedTitle = thread.displayName?.takeIf { it.isNotBlank() } ?: thread.address
                    val resolvedSubtitle = if (hasDisplayName) thread.address else null
                    val key = if (thread.threadId > 0L) "sms:${thread.threadId}" else "sms:${thread.address}"
                    val isMuted = thread.threadId > 0L && thread.threadId in mutedSmsThreadIds

                    add(
                        UnifiedConversation(
                            key = key,
                            source = MessageSource.SMS,
                            id = thread.threadId,
                            title = resolvedTitle,
                            subtitle = resolvedSubtitle,
                            snippet = thread.snippet,
                            timestampEpochMs = thread.dateEpochMs,
                            unreadCount = thread.unreadCount,
                            telegramChatKind = null,
                            peerUserId = null,
                            smsAddress = thread.address,
                            isMuted = isMuted,
                            avatarFileId = null,
                            avatarLocalPath = null,
                        )
                    )
                }
            }
        }

        return items.sortedWith(
            compareByDescending<UnifiedConversation> { it.timestampEpochMs }.thenBy { it.key }
        )
    }
}

