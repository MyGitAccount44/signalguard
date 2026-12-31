package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.VoiceWaveformCodec
import java.util.Base64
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

    @Test
    fun extractInlineKeyboardMapsAllButtonTypes() {
        val callbackBytes = byteArrayOf(1, 2, 3, 4)
        val expectedBase64 = Base64.getEncoder().encodeToString(callbackBytes)
        val markup = TdApi.ReplyMarkupInlineKeyboard(
            arrayOf(
                arrayOf(
                    TdApi.InlineKeyboardButton(
                        "Confirm",
                        TdApi.InlineKeyboardButtonTypeCallback(callbackBytes),
                    ),
                    TdApi.InlineKeyboardButton(
                        "Docs",
                        TdApi.InlineKeyboardButtonTypeUrl("https://example.com"),
                    ),
                ),
                arrayOf(
                    TdApi.InlineKeyboardButton(
                        "Copy Code",
                        TdApi.InlineKeyboardButtonTypeCopyText("ABC123"),
                    ),
                    TdApi.InlineKeyboardButton(
                        "Open App",
                        TdApi.InlineKeyboardButtonTypeWebApp("https://app.example.com"),
                    ),
                ),
                arrayOf(
                    TdApi.InlineKeyboardButton(
                        "Share Inline",
                        TdApi.InlineKeyboardButtonTypeSwitchInline("search", TdApi.TargetChatCurrent()),
                    ),
                    TdApi.InlineKeyboardButton(
                        "Buy",
                        TdApi.InlineKeyboardButtonTypeBuy(),
                    ),
                ),
            ),
        )

        val mapped = markup.extractInlineKeyboard()
        assertEquals(3, mapped.size)
        assertEquals(
            listOf(
                TelegramInlineKeyboardButton("Confirm", TelegramInlineButtonType.Callback(expectedBase64)),
                TelegramInlineKeyboardButton("Docs", TelegramInlineButtonType.Url("https://example.com")),
            ),
            mapped[0],
        )
        assertEquals(
            listOf(
                TelegramInlineKeyboardButton("Copy Code", TelegramInlineButtonType.CopyText("ABC123")),
                TelegramInlineKeyboardButton("Open App", TelegramInlineButtonType.WebApp("https://app.example.com")),
            ),
            mapped[1],
        )
        assertEquals(
            listOf(
                TelegramInlineKeyboardButton(
                    "Share Inline",
                    TelegramInlineButtonType.SwitchInline("search", inCurrentChat = true),
                ),
                TelegramInlineKeyboardButton("Buy", TelegramInlineButtonType.Unsupported),
            ),
            mapped[2],
        )
        assertTrue((null as TdApi.ReplyMarkup?).extractInlineKeyboard().isEmpty())
    }

    @Test
    fun extractReplyKeyboardAndRemoveKeyboardMapCorrectly() {
        val showMarkup = TdApi.ReplyMarkupShowKeyboard(
            arrayOf(
                arrayOf(
                    TdApi.KeyboardButton("Option A", TdApi.KeyboardButtonTypeText()),
                    TdApi.KeyboardButton("Option B", TdApi.KeyboardButtonTypeText()),
                ),
                arrayOf(
                    TdApi.KeyboardButton("Cancel", TdApi.KeyboardButtonTypeText()),
                ),
            ),
            false,
            true,
            true,
            false,
            "Choose an option",
        )
        assertEquals(
            TelegramReplyKeyboard(
                rows = listOf(listOf("Option A", "Option B"), listOf("Cancel")),
                isOneTime = true,
                placeholder = "Choose an option",
            ),
            showMarkup.extractReplyKeyboard(),
        )
        assertFalse(showMarkup.isRemoveReplyKeyboard())

        val removeMarkup = TdApi.ReplyMarkupRemoveKeyboard(false)
        assertNull(removeMarkup.extractReplyKeyboard())
        assertTrue(removeMarkup.isRemoveReplyKeyboard())
    }

    @Test
    fun callbackQueryAnswerAndBotChatSummaryMapCorrectly() {
        val answer = TdApi.CallbackQueryAnswer("Saved!", true, "https://example.com/ok")
        assertEquals(
            TelegramCallbackAnswer(text = "Saved!", showAlert = true, url = "https://example.com/ok"),
            answer.toTelegramCallbackAnswer(),
        )

        val botChat = TdApi.Chat().apply {
            id = 777001L
            title = "Helper Bot"
            type = TdApi.ChatTypePrivate(777001L)
        }
        val summary = botChat.toTelegramChatSummary(
            onlineUserIds = setOf(777001L),
            isBot = true,
        )
        assertTrue(summary.isBot)
        assertFalse(summary.isOnline)
    }

    @Test
    fun stickerAndStickerPackMappersHandleFormatsThumbnailsAndCovers() {
        val webpSticker = TdApi.Sticker().apply {
            setId = 100L
            width = 512
            height = 512
            emoji = "🐸"
            format = TdApi.StickerFormatWebp()
            thumbnail = tdThumbnail(1001, "/cache/pepe_thumb.webp")
            sticker = tdFile(1002, "/cache/pepe.webp")
        }
        val tgsSticker = TdApi.Sticker().apply {
            setId = 200L
            width = 512
            height = 512
            emoji = "🔥"
            format = TdApi.StickerFormatTgs()
            thumbnail = tdThumbnail(2001, "/cache/fire_thumb.webp")
            sticker = tdFile(2002, "/cache/fire.tgs")
        }
        val webmSticker = TdApi.Sticker().apply {
            setId = 300L
            width = 0
            height = 0
            emoji = ""
            format = TdApi.StickerFormatWebm()
            thumbnail = null
            sticker = tdFile(3002, null)
        }

        assertEquals(
            TelegramStickerItem(
                stickerFileId = 1002,
                thumbnailFileId = 1001,
                localPath = "/cache/pepe.webp",
                thumbnailLocalPath = "/cache/pepe_thumb.webp",
                emoji = "🐸",
                width = 512,
                height = 512,
                format = TelegramStickerFormat.WEBP,
                setId = 100L,
            ),
            webpSticker.toTelegramStickerItem(),
        )
        assertEquals(
            TelegramStickerFormat.TGS,
            tgsSticker.toTelegramStickerItem()?.format,
        )
        assertEquals(
            TelegramStickerItem(
                stickerFileId = 3002,
                thumbnailFileId = null,
                localPath = null,
                thumbnailLocalPath = null,
                emoji = "",
                width = 512,
                height = 512,
                format = TelegramStickerFormat.WEBM,
                setId = 300L,
            ),
            webmSticker.toTelegramStickerItem(),
        )

        val setInfo = TdApi.StickerSetInfo().apply {
            id = 555L
            title = "pepefrog"
            name = "pepefrog_pack"
            thumbnail = null
            covers = arrayOf(webpSticker)
        }
        val mappedSummary = setInfo.toTelegramStickerPackSummary()
        assertEquals(555L, mappedSummary.setId)
        assertEquals("pepefrog", mappedSummary.title)
        assertEquals("pepefrog_pack", mappedSummary.name)
        assertNull(mappedSummary.thumbnailFileId)
        assertEquals(1001, mappedSummary.coverStickerFileId)
        assertEquals("/cache/pepe_thumb.webp", mappedSummary.coverLocalPath)
        assertEquals(1, mappedSummary.stickers.size)

        val fullSet = TdApi.StickerSet().apply {
            id = 555L
            title = "pepefrog"
            name = "pepefrog_pack"
            thumbnail = tdThumbnail(9001, "/cache/pack_thumb.webp")
            stickers = arrayOf(webpSticker, tgsSticker)
        }
        val mappedFull = fullSet.toTelegramStickerPackSummary()
        assertEquals(9001, mappedFull.thumbnailFileId)
        assertEquals("/cache/pack_thumb.webp", mappedFull.thumbnailLocalPath)
        assertEquals(2, mappedFull.stickers.size)
        assertEquals(1002, mappedFull.stickers[0].stickerFileId)
        assertEquals(2002, mappedFull.stickers[1].stickerFileId)
    }

    @Test
    fun extractMediaInfoExtractsVoiceNoteDurationAndDecodedWaveformAndAudioDuration() {
        val rawWaveform = VoiceWaveformCodec.encodeTdLibWaveform(listOf(0.2f, 0.8f, 0.4f, 1.0f))
        val voiceMessage = TdApi.MessageVoiceNote().apply {
            voiceNote = TdApi.VoiceNote().apply {
                duration = 19
                waveform = rawWaveform
                mimeType = "audio/ogg"
                voice = tdFile(777, "/cache/voice_777.ogg")
            }
        }
        val mappedVoice = voiceMessage.extractMediaInfo()!!
        assertEquals(TelegramMediaKind.VOICE_NOTE, mappedVoice.kind)
        assertEquals(777, mappedVoice.fileId)
        assertEquals("/cache/voice_777.ogg", mappedVoice.localPath)
        assertEquals(19, mappedVoice.durationSec)
        assertEquals(32, mappedVoice.waveformBars.size)
        assertTrue(mappedVoice.waveformBars.all { it in 0f..1f })
        assertTrue(mappedVoice.waveformBars.max() > 0.7f)

        val audioMessage = TdApi.MessageAudio().apply {
            audio = TdApi.Audio().apply {
                duration = 142
                fileName = "podcast.mp3"
                mimeType = "audio/mpeg"
                audio = tdFile(888, "/cache/podcast.mp3")
            }
        }
        val mappedAudio = audioMessage.extractMediaInfo()!!
        assertEquals(TelegramMediaKind.AUDIO, mappedAudio.kind)
        assertEquals(888, mappedAudio.fileId)
        assertEquals(142, mappedAudio.durationSec)
        assertEquals("podcast.mp3", mappedAudio.fileName)
    }

    @Test
    fun serviceMessagesMapCleanlyWithoutGenericMediaFallback() {
        val pinMsg = TdApi.MessagePinMessage(42L)
        assertTrue(pinMsg.isServiceMessageContent())
        assertEquals("You pinned a message", pinMsg.extractMessageSnippet(isOutgoing = true, senderName = "Me"))
        assertEquals("Alice pinned a message", pinMsg.extractMessageSnippet(isOutgoing = false, senderName = "Alice"))
        assertEquals("Someone pinned a message", pinMsg.extractMessageSnippet(isOutgoing = false, senderName = ""))
        assertEquals("Pinned a message", pinMsg.extractInboxPreviewLabel())
        assertEquals("📌 Pinned a message", pinMsg.extractNotificationMessageText())
        assertFalse(pinMsg.isInboxMediaContent())

        val titleMsg = TdApi.MessageChatChangeTitle("Weekend Crew")
        assertTrue(titleMsg.isServiceMessageContent())
        assertEquals("Chat title changed to \"Weekend Crew\"", titleMsg.extractMessageSnippet())
        assertEquals("Chat title changed to \"Weekend Crew\"", titleMsg.extractInboxPreviewLabel())
        assertFalse(titleMsg.isInboxMediaContent())

        val addMsg = TdApi.MessageChatAddMembers(longArrayOf(101L))
        assertTrue(addMsg.isServiceMessageContent())
        assertEquals("Joined the chat", addMsg.extractMessageSnippet())
        assertFalse(addMsg.isInboxMediaContent())

        val leaveMsg = TdApi.MessageChatDeleteMember(101L)
        assertTrue(leaveMsg.isServiceMessageContent())
        assertEquals("Left the chat", leaveMsg.extractMessageSnippet())
        assertFalse(leaveMsg.isInboxMediaContent())

        val plainText = TdApi.MessageText(TdApi.FormattedText("Hello", null), null, null)
        assertFalse(plainText.isServiceMessageContent())
    }
}
