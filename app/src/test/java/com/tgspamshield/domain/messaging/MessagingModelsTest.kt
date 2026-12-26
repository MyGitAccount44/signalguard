package com.tgspamshield.domain.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingModelsTest {

    @Test
    fun resolveTelegramDeliveryStatusReturnsSendingWhenPendingEvenIfOutboxAdvanced() {
        assertEquals(
            MessageDeliveryStatus.SENDING,
            resolveTelegramDeliveryStatus(
                isPending = true,
                messageId = 10L,
                lastReadOutboxMessageId = 0L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENDING,
            resolveTelegramDeliveryStatus(
                isPending = true,
                messageId = 10L,
                lastReadOutboxMessageId = 20L,
            ),
        )
    }

    @Test
    fun resolveTelegramDeliveryStatusReturnsReadWhenMessageIdUpToLastReadOutbox() {
        assertEquals(
            MessageDeliveryStatus.READ,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 10L,
                lastReadOutboxMessageId = 10L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.READ,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 9L,
                lastReadOutboxMessageId = 10L,
            ),
        )
    }

    @Test
    fun resolveTelegramDeliveryStatusReturnsSentWhenUnreadOrZeroOutbox() {
        assertEquals(
            MessageDeliveryStatus.SENT,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 11L,
                lastReadOutboxMessageId = 10L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENT,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 10L,
                lastReadOutboxMessageId = 0L,
            ),
        )
    }

    @Test
    fun formatInboxMediaLabelFormatsAllMediaKindsWithAndWithoutCaptions() {
        assertEquals("Photo", formatInboxMediaLabel(TelegramMediaKind.PHOTO))
        assertEquals("Photo · Sunset", formatInboxMediaLabel(TelegramMediaKind.PHOTO, caption = "  Sunset  "))
        assertEquals("GIF", formatInboxMediaLabel(TelegramMediaKind.ANIMATION))
        assertEquals("GIF · LOL", formatInboxMediaLabel(TelegramMediaKind.ANIMATION, caption = "LOL"))
        assertEquals("Video", formatInboxMediaLabel(TelegramMediaKind.VIDEO))
        assertEquals("Video · Demo clip", formatInboxMediaLabel(TelegramMediaKind.VIDEO, caption = "Demo clip"))
        assertEquals("Sticker 👍", formatInboxMediaLabel(TelegramMediaKind.STICKER, stickerEmoji = "👍"))
        assertEquals("Sticker", formatInboxMediaLabel(TelegramMediaKind.STICKER, stickerEmoji = "  "))
        assertEquals("invoice.pdf", formatInboxMediaLabel(TelegramMediaKind.DOCUMENT, fileName = "invoice.pdf"))
        assertEquals("Document", formatInboxMediaLabel(TelegramMediaKind.DOCUMENT, fileName = "  "))
        assertEquals("Voice message", formatInboxMediaLabel(TelegramMediaKind.VOICE_NOTE))
        assertEquals("Audio", formatInboxMediaLabel(TelegramMediaKind.AUDIO))
    }

    @Test
    fun formatNotificationMediaTextIncludesEmojiAndOptionalCaption() {
        assertEquals("📷 Photo", formatNotificationMediaText(TelegramMediaKind.PHOTO))
        assertEquals("📷 Photo · Look!", formatNotificationMediaText(TelegramMediaKind.PHOTO, caption = "Look!"))
        assertEquals("🎬 GIF", formatNotificationMediaText(TelegramMediaKind.ANIMATION))
        assertEquals("🎬 GIF · Reaction", formatNotificationMediaText(TelegramMediaKind.ANIMATION, caption = "Reaction"))
        assertEquals("🎥 Video", formatNotificationMediaText(TelegramMediaKind.VIDEO))
        assertEquals("🎥 Video · Tour", formatNotificationMediaText(TelegramMediaKind.VIDEO, caption = "Tour"))
        assertEquals("✨ Sticker 🎉", formatNotificationMediaText(TelegramMediaKind.STICKER, stickerEmoji = "🎉"))
        assertEquals("📄 report.pdf", formatNotificationMediaText(TelegramMediaKind.DOCUMENT, fileName = "report.pdf"))
        assertEquals("📄 Document · Sign me", formatNotificationMediaText(TelegramMediaKind.DOCUMENT, caption = "Sign me"))
        assertEquals("🎤 Voice message", formatNotificationMediaText(TelegramMediaKind.VOICE_NOTE))
        assertEquals("🎵 Audio", formatNotificationMediaText(TelegramMediaKind.AUDIO))
    }

    @Test
    fun isMediaPreviewLabelDistinguishesMediaFromPlainText() {
        assertTrue(isMediaPreviewLabel("Photo"))
        assertTrue(isMediaPreviewLabel("Photo · Vacation"))
        assertTrue(isMediaPreviewLabel("GIF"))
        assertTrue(isMediaPreviewLabel("Video · Clip"))
        assertTrue(isMediaPreviewLabel("Sticker 👍"))
        assertTrue(isMediaPreviewLabel("Voice message"))
        assertTrue(isMediaPreviewLabel("Audio"))
        assertTrue(isMediaPreviewLabel("Document"))
        assertTrue(isMediaPreviewLabel("budget.xlsx", isMediaFlag = true))
        assertTrue(isMediaPreviewLabel("custom", hasThumbnail = true))
        assertFalse(isMediaPreviewLabel("Hey, how are you?"))
        assertFalse(isMediaPreviewLabel(""))
    }

    @Test
    fun formatGroupMemberCountHandlesNullNonPositiveSingularAndPlural() {
        assertEquals("Group", formatGroupMemberCount(null))
        assertEquals("Group", formatGroupMemberCount(0))
        assertEquals("Group", formatGroupMemberCount(-5))
        assertEquals("1 member", formatGroupMemberCount(1))
        assertEquals("2 members", formatGroupMemberCount(2))
        assertEquals("4 members", formatGroupMemberCount(4))
        assertEquals("1500 members", formatGroupMemberCount(1500))
    }

    @Test
    fun isEditableByUserAllowsOutgoingTextAndCaptionableMediaOnlyWhenAllowedAndNotPending() {
        val base = TelegramChatMessage(
            id = 1L,
            chatId = 100L,
            senderName = "Self",
            senderUserId = 1001L,
            text = "Hello",
            timestampEpochMs = 1_735_000_100_000L,
            isOutgoing = true,
            canBeEdited = false,
        )

        assertTrue(base.isEditableByUser(allowReply = true))
        assertFalse(base.isEditableByUser(allowReply = false))
        assertFalse(base.copy(isOutgoing = false, canBeEdited = true).isEditableByUser(allowReply = true))
        assertFalse(base.copy(isPending = true, canBeEdited = true).isEditableByUser(allowReply = true))
        assertFalse(base.copy(isAnimatedEmoji = true, canBeEdited = true).isEditableByUser(allowReply = true))
        assertFalse(base.copy(isLargeEmoji = true, canBeEdited = true).isEditableByUser(allowReply = true))

        listOf(
            TelegramMediaKind.PHOTO,
            TelegramMediaKind.VIDEO,
            TelegramMediaKind.ANIMATION,
            TelegramMediaKind.DOCUMENT,
        ).forEach { kind ->
            val mediaMsg = base.copy(
                media = TelegramMediaInfo(kind = kind, fileId = 10),
            )
            assertTrue("Expected $kind to be editable", mediaMsg.isEditableByUser(allowReply = true))
        }

        listOf(
            TelegramMediaKind.STICKER,
            TelegramMediaKind.VOICE_NOTE,
            TelegramMediaKind.AUDIO,
        ).forEach { kind ->
            val mediaMsg = base.copy(
                media = TelegramMediaInfo(kind = kind, fileId = 11),
            )
            assertFalse("Expected $kind not to be editable", mediaMsg.isEditableByUser(allowReply = true))
        }
    }

    @Test
    fun formatReplyMediaSnippetProducesDescriptiveLabelsAndNeverRawMediaPlaceholder() {
        assertEquals(
            "Photo",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.PHOTO, fileId = 1)),
        )
        assertEquals(
            "Photo · Beach sunset",
            formatReplyMediaSnippet("Beach sunset", TelegramMediaInfo(TelegramMediaKind.PHOTO, fileId = 1)),
        )
        assertEquals(
            "GIF",
            formatReplyMediaSnippet("", TelegramMediaInfo(TelegramMediaKind.ANIMATION, fileId = 2)),
        )
        assertEquals(
            "GIF · Reaction",
            formatReplyMediaSnippet("Reaction", TelegramMediaInfo(TelegramMediaKind.ANIMATION, fileId = 2)),
        )
        assertEquals(
            "Video",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.VIDEO, fileId = 3)),
        )
        assertEquals(
            "Video · Demo clip",
            formatReplyMediaSnippet("Demo clip", TelegramMediaInfo(TelegramMediaKind.VIDEO, fileId = 3)),
        )
        assertEquals(
            "🔥 Sticker",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.STICKER, fileId = 4, stickerEmoji = "🔥")),
        )
        assertEquals(
            "Sticker",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.STICKER, fileId = 4, stickerEmoji = "  ")),
        )
        assertEquals(
            "Document · report.pdf",
            formatReplyMediaSnippet("[Document]", TelegramMediaInfo(TelegramMediaKind.DOCUMENT, fileId = 5, fileName = "report.pdf")),
        )
        assertEquals(
            "Document",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.DOCUMENT, fileId = 5, fileName = null)),
        )
        assertEquals(
            "Voice message",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.VOICE_NOTE, fileId = 6)),
        )
        assertEquals(
            "Audio",
            formatReplyMediaSnippet("[Media]", TelegramMediaInfo(TelegramMediaKind.AUDIO, fileId = 7)),
        )
        assertEquals(
            "Plain text",
            formatReplyMediaSnippet("Plain text", null),
        )
    }

    @Test
    fun extractReplyThumbnailAvoidsNonImageFilesForDocumentsAudioAndAnimatedStickers() {
        assertEquals(
            TelegramReplyThumbnail(path = "/cache/photo.jpg", fileId = 11),
            extractReplyThumbnail(TelegramMediaInfo(TelegramMediaKind.PHOTO, fileId = 11, localPath = "/cache/photo.jpg")),
        )
        assertEquals(
            TelegramReplyThumbnail(path = "/cache/vid_thumb.jpg", fileId = 22),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.VIDEO,
                    fileId = 21,
                    localPath = "/cache/vid.mp4",
                    thumbnailFileId = 22,
                    thumbnailLocalPath = "/cache/vid_thumb.jpg",
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = null, fileId = 32),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.ANIMATION,
                    fileId = 31,
                    localPath = "/cache/anim.mp4",
                    thumbnailFileId = 32,
                    thumbnailLocalPath = null,
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = "/cache/s.webp", fileId = 41),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.STICKER,
                    fileId = 41,
                    localPath = "/cache/s.webp",
                    stickerFormat = TelegramStickerFormat.WEBP,
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = null, fileId = null),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.STICKER,
                    fileId = 42,
                    localPath = "/cache/s.webm",
                    stickerFormat = TelegramStickerFormat.WEBM,
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = null, fileId = null),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.DOCUMENT,
                    fileId = 51,
                    localPath = "/cache/spec.pdf",
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = null, fileId = null),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.VOICE_NOTE,
                    fileId = 61,
                    localPath = "/cache/voice.ogg",
                ),
            ),
        )
        assertEquals(
            TelegramReplyThumbnail(path = null, fileId = null),
            extractReplyThumbnail(
                TelegramMediaInfo(
                    kind = TelegramMediaKind.AUDIO,
                    fileId = 71,
                    localPath = "/cache/song.mp3",
                ),
            ),
        )
    }

    @Test
    fun toReplyPreviewResolvesDescriptiveSnippetAndDownloadedThumbnailPath() {
        val photoMsg = TelegramChatMessage(
            id = 88L,
            chatId = 100L,
            senderName = "Alice",
            text = "[Media]",
            timestampEpochMs = 1_735_000_000_000L,
            isOutgoing = false,
            media = TelegramMediaInfo(
                kind = TelegramMediaKind.PHOTO,
                fileId = 901,
                localPath = null,
            ),
        )
        val preview = photoMsg.toReplyPreview(downloadedPaths = mapOf(901 to "/cache/901.jpg"))
        assertEquals(
            TelegramReplyPreview(
                messageId = 88L,
                senderName = "Alice",
                snippet = "Photo",
                thumbnailPath = "/cache/901.jpg",
                thumbnailFileId = 901,
            ),
            preview,
        )
    }
}
