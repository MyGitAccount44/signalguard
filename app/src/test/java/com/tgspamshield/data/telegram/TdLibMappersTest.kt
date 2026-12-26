package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramChatKind
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TdLibMappersTest {

    private fun tdFile(
        id: Int,
        localPath: String? = null,
        completed: Boolean = localPath != null,
    ): TdApi.File = TdApi.File().apply {
        this.id = id
        this.local = TdApi.LocalFile().apply {
            this.path = localPath.orEmpty()
            this.isDownloadingCompleted = completed
        }
    }

    private fun tdThumbnail(fileId: Int, localPath: String? = null): TdApi.Thumbnail =
        TdApi.Thumbnail().apply {
            this.file = tdFile(id = fileId, localPath = localPath)
        }

    @Test
    fun extractInboxPreviewLabelMapsEveryTdLibMessageContentWithoutGenericMedia() {
        val photoNoCaption = TdApi.MessagePhoto()
        val photoWithCaption = TdApi.MessagePhoto().apply {
            caption = TdApi.FormattedText("Beach sunset", null)
        }
        val gifNoCaption = TdApi.MessageAnimation()
        val gifWithCaption = TdApi.MessageAnimation().apply {
            caption = TdApi.FormattedText("Wait for it", null)
        }
        val videoNoCaption = TdApi.MessageVideo()
        val videoWithCaption = TdApi.MessageVideo().apply {
            caption = TdApi.FormattedText("Demo", null)
        }
        val stickerWithEmoji = TdApi.MessageSticker().apply {
            sticker = TdApi.Sticker().apply { emoji = "🔥" }
        }
        val stickerWithoutEmoji = TdApi.MessageSticker().apply {
            sticker = TdApi.Sticker().apply { emoji = "" }
        }
        val animatedEmoji = TdApi.MessageAnimatedEmoji().apply {
            emoji = "👍"
        }
        val docWithName = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply { fileName = "Q4_Report.pdf" }
        }
        val docBlankName = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply { fileName = "   " }
        }
        val voiceNote = TdApi.MessageVoiceNote()
        val audio = TdApi.MessageAudio()
        val videoNote = TdApi.MessageVideoNote()
        val location = TdApi.MessageLocation()
        val contact = TdApi.MessageContact()
        val poll = TdApi.MessagePoll().apply {
            poll = TdApi.Poll().apply { question = TdApi.FormattedText("Pizza or sushi?", null) }
        }
        val plainText = TdApi.MessageText(TdApi.FormattedText("Hello world", null), null, null)

        assertEquals("Photo", photoNoCaption.extractInboxPreviewLabel())
        assertEquals("Photo · Beach sunset", photoWithCaption.extractInboxPreviewLabel())
        assertEquals("GIF", gifNoCaption.extractInboxPreviewLabel())
        assertEquals("GIF · Wait for it", gifWithCaption.extractInboxPreviewLabel())
        assertEquals("Video", videoNoCaption.extractInboxPreviewLabel())
        assertEquals("Video · Demo", videoWithCaption.extractInboxPreviewLabel())
        assertEquals("Sticker 🔥", stickerWithEmoji.extractInboxPreviewLabel())
        assertEquals("Sticker", stickerWithoutEmoji.extractInboxPreviewLabel())
        assertEquals("👍", animatedEmoji.extractInboxPreviewLabel())
        assertEquals("Q4_Report.pdf", docWithName.extractInboxPreviewLabel())
        assertEquals("Document", docBlankName.extractInboxPreviewLabel())
        assertEquals("Voice message", voiceNote.extractInboxPreviewLabel())
        assertEquals("Audio", audio.extractInboxPreviewLabel())
        assertEquals("Video message", videoNote.extractInboxPreviewLabel())
        assertEquals("Location", location.extractInboxPreviewLabel())
        assertEquals("Contact", contact.extractInboxPreviewLabel())
        assertEquals("Poll · Pizza or sushi?", poll.extractInboxPreviewLabel())
        assertEquals("Hello world", plainText.extractInboxPreviewLabel())
        assertEquals("", (null as TdApi.MessageContent?).extractInboxPreviewLabel())
    }

    @Test
    fun extractNotificationMessageTextProducesEmojiDescriptiveStrings() {
        val photo = TdApi.MessagePhoto().apply {
            caption = TdApi.FormattedText("Vacation", null)
        }
        val gif = TdApi.MessageAnimation()
        val video = TdApi.MessageVideo().apply {
            caption = TdApi.FormattedText("Launch", null)
        }
        val sticker = TdApi.MessageSticker().apply {
            sticker = TdApi.Sticker().apply { emoji = "🎉" }
        }
        val document = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply { fileName = "notes.txt" }
            caption = TdApi.FormattedText("Read first", null)
        }
        val voice = TdApi.MessageVoiceNote()
        val audio = TdApi.MessageAudio()

        assertEquals("📷 Photo · Vacation", photo.extractNotificationMessageText())
        assertEquals("🎬 GIF", gif.extractNotificationMessageText())
        assertEquals("🎥 Video · Launch", video.extractNotificationMessageText())
        assertEquals("✨ Sticker 🎉", sticker.extractNotificationMessageText())
        assertEquals("📄 notes.txt · Read first", document.extractNotificationMessageText())
        assertEquals("🎤 Voice message", voice.extractNotificationMessageText())
        assertEquals("🎵 Audio", audio.extractNotificationMessageText())
    }

    @Test
    fun extractPreviewThumbnailResolvesPhotoAnimationVideoAndStickerThumbnails() {
        val photo = TdApi.MessagePhoto().apply {
            this.photo = TdApi.Photo().apply {
                sizes = arrayOf(
                    TdApi.PhotoSize().apply {
                        type = "s"
                        width = 100
                        height = 100
                        photo = tdFile(101, "/cache/photo_s.jpg")
                    },
                    TdApi.PhotoSize().apply {
                        type = "m"
                        width = 320
                        height = 320
                        photo = tdFile(102, "/cache/photo_m.jpg")
                    },
                    TdApi.PhotoSize().apply {
                        type = "x"
                        width = 1280
                        height = 1280
                        photo = tdFile(103, null)
                    },
                )
            }
        }
        assertEquals(102 to "/cache/photo_m.jpg", photo.extractPreviewThumbnail())

        val gif = TdApi.MessageAnimation().apply {
            animation = TdApi.Animation().apply {
                thumbnail = tdThumbnail(201, "/cache/gif_thumb.jpg")
            }
        }
        assertEquals(201 to "/cache/gif_thumb.jpg", gif.extractPreviewThumbnail())

        val video = TdApi.MessageVideo().apply {
            this.video = TdApi.Video().apply {
                thumbnail = tdThumbnail(301, null)
            }
        }
        assertEquals(301 to null, video.extractPreviewThumbnail())

        val webpSticker = TdApi.MessageSticker().apply {
            sticker = TdApi.Sticker().apply {
                format = TdApi.StickerFormatWebp()
                thumbnail = null
                sticker = tdFile(401, "/cache/sticker.webp")
            }
        }
        assertEquals(401 to "/cache/sticker.webp", webpSticker.extractPreviewThumbnail())

        val tgsStickerNoThumb = TdApi.MessageSticker().apply {
            sticker = TdApi.Sticker().apply {
                format = TdApi.StickerFormatTgs()
                thumbnail = null
                sticker = tdFile(402, "/cache/sticker.tgs")
            }
        }
        assertEquals(null to null, tgsStickerNoThumb.extractPreviewThumbnail())
    }

    @Test
    fun toTelegramChatSummaryPopulatesSenderNameForGroupsOnlyAndResolvesCachedThumbnails() {
        val groupChat = TdApi.Chat().apply {
            id = -1001L
            title = "Weekend Crew"
            type = TdApi.ChatTypeSupergroup(10L, false)
            lastMessage = TdApi.Message().apply {
                id = 55L
                chatId = -1001L
                date = 1_700_000_100
                senderId = TdApi.MessageSenderUser(77L)
                content = TdApi.MessageVideo().apply {
                    video = TdApi.Video().apply {
                        thumbnail = tdThumbnail(901, null)
                    }
                }
            }
        }
        val groupSummary = groupChat.toTelegramChatSummary(
            resolveSenderName = { "Victor" },
            resolveDownloadedFilePath = { id -> if (id == 901) "/cache/vid_901.jpg" else null },
        )

        assertEquals(TelegramChatKind.SUPERGROUP, groupSummary.kind)
        assertEquals("Video", groupSummary.lastMessageText)
        assertEquals("Victor", groupSummary.lastMessageSenderName)
        assertEquals(901, groupSummary.lastMessageThumbnailFileId)
        assertEquals("/cache/vid_901.jpg", groupSummary.lastMessageThumbnailPath)
        assertTrue(groupSummary.lastMessageIsMedia)

        val dmChat = TdApi.Chat().apply {
            id = 500L
            title = "Alice"
            type = TdApi.ChatTypePrivate(500L)
            lastMessage = TdApi.Message().apply {
                id = 56L
                chatId = 500L
                date = 1_700_000_200
                senderId = TdApi.MessageSenderUser(500L)
                content = TdApi.MessageText(TdApi.FormattedText("Hi", null), null, null)
            }
        }
        val dmSummary = dmChat.toTelegramChatSummary(
            resolveSenderName = { "Alice" },
        )
        assertNull(dmSummary.lastMessageSenderName)
        assertEquals("Hi", dmSummary.lastMessageText)
        assertFalse(dmSummary.lastMessageIsMedia)
    }

    @Test
    fun isEditedMessageReflectsPositiveEditDate() {
        val unedited = TdApi.Message().apply { editDate = 0 }
        val edited = TdApi.Message().apply { editDate = 1_700_000_123 }

        assertFalse(unedited.isEditedMessage())
        assertTrue(edited.isEditedMessage())
    }

    @Test
    fun extractReplySnippetMapsAllTdLibMediaContentsWithoutGenericMedia() {
        assertEquals("Photo", TdApi.MessagePhoto().extractReplySnippet())
        assertEquals(
            "Photo · Sunset",
            TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Sunset", null)
            }.extractReplySnippet(),
        )
        assertEquals("GIF", TdApi.MessageAnimation().extractReplySnippet())
        assertEquals(
            "GIF · LOL",
            TdApi.MessageAnimation().apply {
                caption = TdApi.FormattedText("LOL", null)
            }.extractReplySnippet(),
        )
        assertEquals("Video", TdApi.MessageVideo().extractReplySnippet())
        assertEquals(
            "Video · Clip",
            TdApi.MessageVideo().apply {
                caption = TdApi.FormattedText("Clip", null)
            }.extractReplySnippet(),
        )
        assertEquals(
            "🔥 Sticker",
            TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply { emoji = "🔥" }
            }.extractReplySnippet(),
        )
        assertEquals(
            "Sticker",
            TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply { emoji = "" }
            }.extractReplySnippet(),
        )
        assertEquals(
            "Document · Q4_Report.pdf",
            TdApi.MessageDocument().apply {
                document = TdApi.Document().apply { fileName = "Q4_Report.pdf" }
            }.extractReplySnippet(),
        )
        assertEquals("Document", TdApi.MessageDocument().extractReplySnippet())
        assertEquals("Voice message", TdApi.MessageVoiceNote().extractReplySnippet())
        assertEquals("Audio", TdApi.MessageAudio().extractReplySnippet())
        assertEquals("Video message", TdApi.MessageVideoNote().extractReplySnippet())
        assertEquals("Location", TdApi.MessageLocation().extractReplySnippet())
        assertEquals("Contact", TdApi.MessageContact().extractReplySnippet())
        assertEquals(
            "Hello",
            TdApi.MessageText(TdApi.FormattedText("Hello", null), null, null).extractReplySnippet(),
        )
    }
}
