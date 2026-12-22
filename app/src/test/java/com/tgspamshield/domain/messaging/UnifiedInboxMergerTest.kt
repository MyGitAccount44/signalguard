package com.tgspamshield.domain.messaging

import com.tgspamshield.domain.sms.SmsThreadSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnifiedInboxMergerTest {

    @Test
    fun mergeAllCombinesAllTelegramChatKindsAndSmsChronologically() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 101L,
                title = "Alice",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey there",
                lastMessageEpochMs = 5_000L,
                unreadCount = 2,
                isArchived = false,
            ),
            TelegramChatSummary(
                chatId = 102L,
                title = "Family Group",
                kind = TelegramChatKind.BASIC_GROUP,
                peerUserId = null,
                lastMessageText = "Dinner at 7",
                lastMessageEpochMs = 2_000L,
                unreadCount = 0,
                isArchived = false,
            ),
            TelegramChatSummary(
                chatId = 103L,
                title = "Kotlin Devs",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
                lastMessageText = "New release",
                lastMessageEpochMs = 7_000L,
                unreadCount = 5,
                isArchived = false,
            ),
            TelegramChatSummary(
                chatId = 104L,
                title = "Tech News",
                kind = TelegramChatKind.CHANNEL,
                peerUserId = null,
                lastMessageText = "Daily digest",
                lastMessageEpochMs = 1_000L,
                unreadCount = 1,
                isArchived = false,
            ),
        )

        val smsThreads = listOf(
            SmsThreadSummary(
                threadId = 201L,
                address = "+15550101",
                displayName = "Bob",
                snippet = "On my way",
                dateEpochMs = 6_000L,
                unreadCount = 1,
            ),
            SmsThreadSummary(
                threadId = 202L,
                address = "+15550102",
                displayName = null,
                snippet = "Verification code: 1234",
                dateEpochMs = 3_000L,
                unreadCount = 0,
            ),
        )

        val merged = UnifiedInboxMerger.merge(
            telegramChats = telegramChats,
            smsThreads = smsThreads,
        )

        assertEquals(
            listOf("tg:103", "sms:201", "tg:101", "sms:202", "tg:102", "tg:104"),
            merged.map { it.key },
        )

        val supergroup = merged[0]
        assertEquals(MessageSource.TELEGRAM, supergroup.source)
        assertEquals(103L, supergroup.id)
        assertEquals("Kotlin Devs", supergroup.title)
        assertNull(supergroup.subtitle)
        assertEquals("New release", supergroup.snippet)
        assertEquals(7_000L, supergroup.timestampEpochMs)
        assertEquals(5, supergroup.unreadCount)
        assertEquals(TelegramChatKind.SUPERGROUP, supergroup.telegramChatKind)
        assertNull(supergroup.peerUserId)
        assertNull(supergroup.smsAddress)

        val privateChat = merged[2]
        assertEquals(TelegramChatKind.PRIVATE, privateChat.telegramChatKind)
        assertEquals(9001L, privateChat.peerUserId)

        val smsWithContact = merged[1]
        assertEquals(MessageSource.SMS, smsWithContact.source)
        assertEquals(201L, smsWithContact.id)
        assertEquals("Bob", smsWithContact.title)
        assertEquals("+15550101", smsWithContact.subtitle)
        assertEquals("On my way", smsWithContact.snippet)
        assertEquals(6_000L, smsWithContact.timestampEpochMs)
        assertEquals(1, smsWithContact.unreadCount)
        assertNull(smsWithContact.telegramChatKind)
        assertNull(smsWithContact.peerUserId)
        assertEquals("+15550101", smsWithContact.smsAddress)
    }

    @Test
    fun archivedTelegramChatsExcludedByDefaultAndIncludedWhenEnabled() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 1L,
                title = "Active Chat",
                kind = TelegramChatKind.PRIVATE,
                lastMessageText = "Active",
                lastMessageEpochMs = 1_000L,
                isArchived = false,
            ),
            TelegramChatSummary(
                chatId = 2L,
                title = "Archived Chat",
                kind = TelegramChatKind.PRIVATE,
                lastMessageText = "Archived",
                lastMessageEpochMs = 2_000L,
                isArchived = true,
            ),
        )

        val defaultMerged = UnifiedInboxMerger.merge(
            telegramChats = telegramChats,
            smsThreads = emptyList(),
        )
        assertEquals(listOf("tg:1"), defaultMerged.map { it.key })

        val withArchived = UnifiedInboxMerger.merge(
            telegramChats = telegramChats,
            smsThreads = emptyList(),
            includeArchivedTelegram = true,
        )
        assertEquals(listOf("tg:2", "tg:1"), withArchived.map { it.key })
    }

    @Test
    fun sourceFilterRestrictsReturnedConversations() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 10L,
                title = "TG Peer",
                kind = TelegramChatKind.PRIVATE,
                lastMessageText = "Hi",
                lastMessageEpochMs = 2_000L,
            ),
        )
        val smsThreads = listOf(
            SmsThreadSummary(
                threadId = 20L,
                address = "+15550103",
                displayName = "SMS Peer",
                snippet = "Yo",
                dateEpochMs = 1_000L,
                unreadCount = 0,
            ),
        )

        val all = UnifiedInboxMerger.merge(telegramChats, smsThreads, filter = InboxSourceFilter.ALL)
        assertEquals(listOf("tg:10", "sms:20"), all.map { it.key })

        val onlyTg = UnifiedInboxMerger.merge(telegramChats, smsThreads, filter = InboxSourceFilter.TELEGRAM)
        assertEquals(listOf("tg:10"), onlyTg.map { it.key })

        val onlySms = UnifiedInboxMerger.merge(telegramChats, smsThreads, filter = InboxSourceFilter.SMS)
        assertEquals(listOf("sms:20"), onlySms.map { it.key })
    }

    @Test
    fun equalTimestampsBreakTiesAscendingByKey() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 2L,
                title = "Second TG",
                kind = TelegramChatKind.PRIVATE,
                lastMessageEpochMs = 5_000L,
            ),
            TelegramChatSummary(
                chatId = 1L,
                title = "First TG",
                kind = TelegramChatKind.PRIVATE,
                lastMessageEpochMs = 5_000L,
            ),
        )
        val smsThreads = listOf(
            SmsThreadSummary(
                threadId = 9L,
                address = "+15550104",
                displayName = "SMS Nine",
                snippet = "Msg",
                dateEpochMs = 5_000L,
                unreadCount = 0,
            ),
            SmsThreadSummary(
                threadId = 10L,
                address = "+15550105",
                displayName = "SMS Ten",
                snippet = "Msg",
                dateEpochMs = 5_000L,
                unreadCount = 0,
            ),
        )

        val merged = UnifiedInboxMerger.merge(telegramChats, smsThreads)

        // Lexicographical ascending order of key: "sms:10" < "sms:9" < "tg:1" < "tg:2"
        assertEquals(listOf("sms:10", "sms:9", "tg:1", "tg:2"), merged.map { it.key })
    }

    @Test
    fun smsFallbackKeyAndDisplayNameResolution() {
        val smsThreads = listOf(
            SmsThreadSummary(
                threadId = 0L,
                address = "+15550101",
                displayName = null,
                snippet = "No thread id, no name",
                dateEpochMs = 3_000L,
                unreadCount = 0,
            ),
            SmsThreadSummary(
                threadId = -1L,
                address = "+15550102",
                displayName = "   ",
                snippet = "Negative thread id, blank name",
                dateEpochMs = 2_000L,
                unreadCount = 1,
            ),
            SmsThreadSummary(
                threadId = 42L,
                address = "+15550103",
                displayName = "Carol",
                snippet = "Valid thread id and name",
                dateEpochMs = 1_000L,
                unreadCount = 0,
            ),
        )

        val merged = UnifiedInboxMerger.merge(
            telegramChats = emptyList(),
            smsThreads = smsThreads,
        )

        assertEquals(3, merged.size)

        val zeroThread = merged[0]
        assertEquals("sms:+15550101", zeroThread.key)
        assertEquals(0L, zeroThread.id)
        assertEquals("+15550101", zeroThread.title)
        assertNull(zeroThread.subtitle)
        assertEquals("+15550101", zeroThread.smsAddress)

        val negativeThreadBlankName = merged[1]
        assertEquals("sms:+15550102", negativeThreadBlankName.key)
        assertEquals(-1L, negativeThreadBlankName.id)
        assertEquals("+15550102", negativeThreadBlankName.title)
        assertNull(negativeThreadBlankName.subtitle)
        assertEquals("+15550102", negativeThreadBlankName.smsAddress)

        val namedThread = merged[2]
        assertEquals("sms:42", namedThread.key)
        assertEquals(42L, namedThread.id)
        assertEquals("Carol", namedThread.title)
        assertEquals("+15550103", namedThread.subtitle)
        assertEquals("+15550103", namedThread.smsAddress)
    }

    @Test
    fun mutedAndAvatarFieldsPassThroughForTelegramAndMutedSmsThreadIdsForSms() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 11L,
                title = "Muted With Avatar",
                kind = TelegramChatKind.PRIVATE,
                lastMessageText = "Shh",
                lastMessageEpochMs = 4_000L,
                isMuted = true,
                avatarFileId = 42,
                avatarLocalPath = "/cache/tg_42.jpg",
            ),
            TelegramChatSummary(
                chatId = 12L,
                title = "Unmuted No Avatar",
                kind = TelegramChatKind.BASIC_GROUP,
                lastMessageText = "Hello",
                lastMessageEpochMs = 3_000L,
                isMuted = false,
                avatarFileId = null,
                avatarLocalPath = null,
            ),
        )
        val smsThreads = listOf(
            SmsThreadSummary(
                threadId = 500L,
                address = "+1555010500",
                displayName = "Muted SMS",
                snippet = "Promo",
                dateEpochMs = 2_000L,
                unreadCount = 0,
            ),
            SmsThreadSummary(
                threadId = 501L,
                address = "+1555010501",
                displayName = "Unmuted SMS",
                snippet = "Hey",
                dateEpochMs = 1_000L,
                unreadCount = 1,
            ),
            SmsThreadSummary(
                threadId = 0L,
                address = "+1555010502",
                displayName = null,
                snippet = "Fallback Key SMS",
                dateEpochMs = 500L,
                unreadCount = 0,
            ),
        )

        val merged = UnifiedInboxMerger.merge(
            telegramChats = telegramChats,
            smsThreads = smsThreads,
            mutedSmsThreadIds = setOf(0L, 500L),
        )

        assertEquals(listOf("tg:11", "tg:12", "sms:500", "sms:501", "sms:+1555010502"), merged.map { it.key })

        val tgMuted = merged[0]
        assertEquals(true, tgMuted.isMuted)
        assertEquals(42, tgMuted.avatarFileId)
        assertEquals("/cache/tg_42.jpg", tgMuted.avatarLocalPath)

        val tgUnmuted = merged[1]
        assertEquals(false, tgUnmuted.isMuted)
        assertNull(tgUnmuted.avatarFileId)
        assertNull(tgUnmuted.avatarLocalPath)

        val smsMuted = merged[2]
        assertEquals(true, smsMuted.isMuted)
        assertNull(smsMuted.avatarFileId)
        assertNull(smsMuted.avatarLocalPath)

        val smsUnmuted = merged[3]
        assertEquals(false, smsUnmuted.isMuted)

        // Non-positive threadId (0L) must never match mutedSmsThreadIds
        val smsZeroId = merged[4]
        assertEquals(false, smsZeroId.isMuted)
    }

    @Test
    fun richMediaThumbnailAndSenderNamePassThroughForTelegramChats() {
        val telegramChats = listOf(
            TelegramChatSummary(
                chatId = 99L,
                title = "Design Group",
                kind = TelegramChatKind.SUPERGROUP,
                lastMessageText = "GIF · Look!",
                lastMessageEpochMs = 8_000L,
                lastMessageSenderName = "Victor",
                lastMessageThumbnailPath = "/cache/gif_thumb.jpg",
                lastMessageThumbnailFileId = 404,
                lastMessageIsMedia = true,
            ),
        )
        val merged = UnifiedInboxMerger.merge(
            telegramChats = telegramChats,
            smsThreads = emptyList(),
        )

        assertEquals(1, merged.size)
        val item = merged.single()
        assertEquals("Victor", item.lastMessageSenderName)
        assertEquals("/cache/gif_thumb.jpg", item.lastMessageThumbnailPath)
        assertEquals(404, item.lastMessageThumbnailFileId)
        assertEquals(true, item.lastMessageIsMedia)
        assertEquals("GIF · Look!", item.snippet)
    }
}
