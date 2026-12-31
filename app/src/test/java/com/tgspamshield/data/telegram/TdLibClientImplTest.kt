package com.tgspamshield.data.telegram

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.messaging.TelegramActiveChatAction
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatActionType
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReactionSender
import com.tgspamshield.domain.messaging.TelegramReactionUpdate
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramReplyPreview
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import java.util.Base64
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.GroupMessageEvent
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.fakes.FakeTdRawClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TdLibClientImplTest {

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun TestScope.createClient(
        fakeRaw: FakeTdRawClient = FakeTdRawClient(),
        settingsRepo: InMemorySettingsRepository = InMemorySettingsRepository(),
        scope: CoroutineScope = this,
        apiId: Int = 123456,
        apiHash: String = "test_api_hash",
        applicationVersion: String = "0.1.0-test",
        nowEpochSec: () -> Long = { 1_700_000_000L },
    ): TdLibClientImpl {
        return TdLibClientImpl(
            appContext = appContext,
            settingsRepository = settingsRepo,
            externalScope = scope,
            rawClientFactory = fakeRaw,
            apiId = apiId,
            apiHash = apiHash,
            applicationVersion = applicationVersion,
            nowEpochSec = nowEpochSec,
        )
    }

    private fun tdUser(
        id: Long,
        firstName: String = "User$id",
        lastName: String = "",
        activeUsernames: Array<String>? = null,
        editableUsername: String? = null,
        phoneNumber: String? = null,
        type: TdApi.UserType = TdApi.UserTypeRegular(),
        isContact: Boolean = false,
        isMutualContact: Boolean = false,
        isSupport: Boolean = false,
    ): TdApi.User = TdApi.User().apply {
        this.id = id
        this.firstName = firstName
        this.lastName = lastName
        if (activeUsernames != null || editableUsername != null) {
            this.usernames = TdApi.Usernames().apply {
                this.activeUsernames = activeUsernames
                this.editableUsername = editableUsername
            }
        }
        this.phoneNumber = phoneNumber
        this.type = type
        this.isContact = isContact
        this.isMutualContact = isMutualContact
        this.isSupport = isSupport
    }

    private fun tdChat(
        id: Long,
        type: TdApi.ChatType,
        title: String = "Chat $id",
        lastReadOutboxMessageId: Long = 0L,
        lastMessage: TdApi.Message? = null,
        unreadCount: Int = 0,
        positions: Array<TdApi.ChatPosition>? = null,
    ): TdApi.Chat = TdApi.Chat().apply {
        this.id = id
        this.type = type
        this.title = title
        this.lastReadOutboxMessageId = lastReadOutboxMessageId
        this.lastMessage = lastMessage
        this.unreadCount = unreadCount
        this.positions = positions
    }

    private fun tdMessage(
        id: Long,
        chatId: Long,
        senderUserId: Long,
        date: Int = 1_700_000_010,
        isOutgoing: Boolean = false,
        content: TdApi.MessageContent = TdApi.MessageText(
            TdApi.FormattedText("Hello", emptyArray()),
            null,
            null,
        ),
    ): TdApi.Message = TdApi.Message().apply {
        this.id = id
        this.chatId = chatId
        this.senderId = TdApi.MessageSenderUser(senderUserId)
        this.date = date
        this.isOutgoing = isOutgoing
        this.content = content
    }

    private suspend fun TestScope.bringClientToReady(
        client: TdLibClientImpl,
        fakeRaw: FakeTdRawClient,
        currentUser: TdApi.User = tdUser(id = 1001L, firstName = "Self", lastName = "User"),
        contacts: List<TdApi.User> = emptyList(),
    ) {
        val usersById = (contacts + currentUser).associateBy { it.id }
        fakeRaw.registerHandler<TdApi.GetMe> { currentUser }
        fakeRaw.registerHandler<TdApi.GetContacts> {
            TdApi.Users(contacts.size, contacts.map { it.id }.toLongArray())
        }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            usersById[query.userId] ?: TdApi.Error(404, "User not found")
        }

        client.initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()
    }

    // -------------------------------------------------------------------------
    // Auth State Machine & SetTdlibParameters
    // -------------------------------------------------------------------------

    @Test
    fun initialAuthStateIsUninitializedAndInitializeIsIdempotent() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)

        assertEquals(AuthState.Uninitialized, client.authState.value)

        client.initialize()
        client.initialize()

        assertEquals(1, fakeRaw.createCount)
    }

    @Test
    fun waitTdlibParametersAutomaticallySendsExpectedParameters() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(
            fakeRaw = fakeRaw,
            apiId = 987654,
            apiHash = "my_secret_hash",
            applicationVersion = "1.2.3",
        )
        client.initialize()

        fakeRaw.pushUpdate(
            TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitTdlibParameters()),
        )
        assertEquals(AuthState.WaitingTdlibParameters, client.authState.value)

        advanceUntilIdle()

        val sent = fakeRaw.queriesOfType<TdApi.SetTdlibParameters>()
        assertEquals(1, sent.size)
        val params = sent.single()
        assertTrue(params.databaseDirectory.endsWith("/tdlib"))
        assertTrue(params.filesDirectory.endsWith("/tdlib_files"))
        assertTrue(params.useFileDatabase)
        assertTrue(params.useChatInfoDatabase)
        assertTrue(params.useMessageDatabase)
        assertFalse(params.useSecretChats)
        assertEquals(987654, params.apiId)
        assertEquals("my_secret_hash", params.apiHash)
        assertEquals("1.2.3", params.applicationVersion)
    }

    @Test
    fun authStateTransitionsThroughPhoneCodeAndPasswordSubmissions() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        client.initialize()

        fakeRaw.pushUpdate(
            TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitPhoneNumber()),
        )
        assertEquals(AuthState.WaitPhoneNumber, client.authState.value)

        client.submitPhoneNumber("  +15551234567  ")
        val phoneQuery = fakeRaw.queriesOfType<TdApi.SetAuthenticationPhoneNumber>().single()
        assertEquals("+15551234567", phoneQuery.phoneNumber)

        val codeInfo = TdApi.AuthenticationCodeInfo().apply {
            phoneNumber = "+15551234567"
        }
        fakeRaw.pushUpdate(
            TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitCode(codeInfo)),
        )
        assertEquals(AuthState.WaitCode(phoneNumber = "+15551234567"), client.authState.value)

        client.submitAuthCode(" 54321 ")
        val codeQuery = fakeRaw.queriesOfType<TdApi.CheckAuthenticationCode>().single()
        assertEquals("54321", codeQuery.code)

        val waitPassword = TdApi.AuthorizationStateWaitPassword().apply {
            passwordHint = "first pet"
        }
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(waitPassword))
        assertEquals(AuthState.WaitPassword(passwordHint = "first pet"), client.authState.value)

        client.submitPassword("spot")
        val passQuery = fakeRaw.queriesOfType<TdApi.CheckAuthenticationPassword>().single()
        assertEquals("spot", passQuery.password)
    }

    @Test
    fun submitAuthCodeErrorThrowsTdLibExceptionAndSetParametersErrorSetsAuthStateError() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        client.initialize()

        fakeRaw.registerHandler<TdApi.CheckAuthenticationCode> {
            TdApi.Error(400, "PHONE_CODE_INVALID")
        }

        val thrown = runCatching { client.submitAuthCode("00000") }.exceptionOrNull()
        assertTrue(thrown is TdLibException)
        val tdError = thrown as TdLibException
        assertEquals(400, tdError.code)
        assertEquals("PHONE_CODE_INVALID", tdError.errorMessage)

        fakeRaw.registerHandler<TdApi.SetTdlibParameters> {
            TdApi.Error(401, "API_ID_INVALID")
        }
        fakeRaw.pushUpdate(
            TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitTdlibParameters()),
        )
        advanceUntilIdle()

        assertEquals(AuthState.Error(message = "API_ID_INVALID", code = 401), client.authState.value)
    }

    // -------------------------------------------------------------------------
    // AuthorizationStateReady, activatedAtEpochSec, & §5.3 Contact Cache Race
    // -------------------------------------------------------------------------

    @Test
    fun authorizationStateReadyBuffersMessagesUntilGetContactsCompletesAndFlushesInFifoOrder() = runTest {
        val fakeRaw = FakeTdRawClient()
        val settingsRepo = InMemorySettingsRepository(ShieldSettings(activatedAtEpochSec = 0L))
        val client = createClient(
            fakeRaw = fakeRaw,
            settingsRepo = settingsRepo,
            nowEpochSec = { 1_700_000_555L },
        )

        val currentUser = tdUser(id = 1001L, firstName = "Self", lastName = "Admin")
        val alice = tdUser(id = 200L, firstName = "Alice", isContact = true)
        val chat200 = tdChat(id = 200L, type = TdApi.ChatTypePrivate(200L))

        fakeRaw.registerHandler<TdApi.GetMe> { currentUser }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            if (query.userId == 200L) alice else TdApi.Error(404, "Not found")
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            if (query.chatId == 200L) chat200 else TdApi.Error(404, "Chat not found")
        }

        var pendingContactsQuery: FakeTdRawClient.PendingQuery? = null
        fakeRaw.registerAsyncHandler<TdApi.GetContacts> { _, pending ->
            pendingContactsQuery = pending
        }

        val collectedEvents = mutableListOf<IncomingEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.incomingEvents.toList(collectedEvents)
        }

        client.initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()

        assertTrue(pendingContactsQuery != null)
        assertTrue(client.authState.value !is AuthState.Ready)
        assertEquals(0L, settingsRepo.getSettings().activatedAtEpochSec)
        assertTrue(collectedEvents.isEmpty())

        // Push two messages while GetContacts() is still pending
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 11L,
                    chatId = 200L,
                    senderUserId = 200L,
                    date = 1_700_000_560,
                    content = TdApi.MessageText(TdApi.FormattedText("First", emptyArray()), null, null),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 12L,
                    chatId = 200L,
                    senderUserId = 200L,
                    date = 1_700_000_561,
                    content = TdApi.MessageText(TdApi.FormattedText("Second", emptyArray()), null, null),
                ),
            ),
        )
        advanceUntilIdle()

        // Must still emit NOTHING until GetContacts + GetUser(200L) finish
        assertTrue(collectedEvents.isEmpty())

        // Complete GetContacts()
        pendingContactsQuery!!.complete(TdApi.Users(1, longArrayOf(200L)))
        advanceUntilIdle()

        assertEquals(1_700_000_555L, settingsRepo.getSettings().activatedAtEpochSec)
        assertEquals(
            AuthState.Ready(
                UserProfile(
                    id = 1001L,
                    firstName = "Self",
                    lastName = "Admin",
                    type = UserType.REGULAR,
                ),
            ),
            client.authState.value,
        )

        assertEquals(2, collectedEvents.size)
        val first = collectedEvents[0] as PrivateMessageEvent
        val second = collectedEvents[1] as PrivateMessageEvent
        assertEquals(11L, first.messageId)
        assertEquals("First", first.messageText)
        assertEquals(12L, second.messageId)
        assertEquals("Second", second.messageText)

        // Contact 200L must now be warmed in userCache (no extra GetUser call)
        fakeRaw.clearSentQueries()
        val cachedAlice = client.getUser(200L)
        assertEquals(true, cachedAlice?.isContact)
        assertTrue(fakeRaw.queriesOfType<TdApi.GetUser>().isEmpty())

        collectJob.cancel()
    }

    @Test
    fun authorizationStateReadyDoesNotOverwriteExistingActivatedAtEpochSec() = runTest {
        val fakeRaw = FakeTdRawClient()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(activatedAtEpochSec = 1_650_000_000L),
        )
        val client = createClient(
            fakeRaw = fakeRaw,
            settingsRepo = settingsRepo,
            nowEpochSec = { 1_700_000_999L },
        )

        bringClientToReady(client = client, fakeRaw = fakeRaw)

        assertEquals(1_650_000_000L, settingsRepo.getSettings().activatedAtEpochSec)
    }

    // -------------------------------------------------------------------------
    // Connection State Mapping
    // -------------------------------------------------------------------------

    @Test
    fun connectionStateUpdatesMapToDomainValues() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        client.initialize()

        val expectedMappings = listOf(
            TdApi.ConnectionStateWaitingForNetwork() to ConnectionState.WAITING_FOR_NETWORK,
            TdApi.ConnectionStateConnectingToProxy() to ConnectionState.CONNECTING_TO_PROXY,
            TdApi.ConnectionStateConnecting() to ConnectionState.CONNECTING,
            TdApi.ConnectionStateUpdating() to ConnectionState.UPDATING,
            TdApi.ConnectionStateReady() to ConnectionState.CONNECTED,
        )

        for ((tdState, expected) in expectedMappings) {
            fakeRaw.pushUpdate(TdApi.UpdateConnectionState(tdState))
            assertEquals(expected, client.connectionState.value)
        }
    }

    // -------------------------------------------------------------------------
    // User & Message Mappers / UpdateNewMessage Filtering
    // -------------------------------------------------------------------------

    @Test
    fun userProfileMapperMapsTypesFlagsAndUsernames() {
        val regular = tdUser(
            id = 1L,
            firstName = "Ada",
            lastName = "Lovelace",
            activeUsernames = arrayOf("ada_primary", "ada_alt"),
            editableUsername = "ada_edit",
            phoneNumber = "+1000",
            type = TdApi.UserTypeRegular(),
            isContact = true,
            isMutualContact = true,
            isSupport = false,
        ).toUserProfile()
        assertEquals(UserType.REGULAR, regular.type)
        assertEquals("ada_primary", regular.username)
        assertEquals("+1000", regular.phoneNumber)
        assertTrue(regular.isContact)
        assertTrue(regular.isMutualContact)
        assertFalse(regular.isSupport)

        val bot = tdUser(
            id = 2L,
            activeUsernames = arrayOf("", "  "),
            editableUsername = "helper_bot",
            type = TdApi.UserTypeBot(),
        ).toUserProfile()
        assertEquals(UserType.BOT, bot.type)
        assertEquals("helper_bot", bot.username)

        val deleted = tdUser(id = 3L, type = TdApi.UserTypeDeleted()).toUserProfile()
        assertEquals(UserType.DELETED, deleted.type)
        assertNull(deleted.username)

        val supportUnknown = TdApi.User().apply {
            id = 42777L
            firstName = "Telegram"
            isSupport = true
            type = TdApi.UserTypeUnknown()
        }.toUserProfile()
        assertEquals(UserType.UNKNOWN, supportUnknown.type)
        assertTrue(supportUnknown.isSupport)
    }

    @Test
    fun updateNewMessageMapsPrivateTextMediaAndReadOutboxHistory() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val events = mutableListOf<IncomingEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.incomingEvents.toList(events)
        }

        // Seed chat 500 with lastReadOutboxMessageId = 0 via UpdateNewChat
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 500L, type = TdApi.ChatTypePrivate(500L), lastReadOutboxMessageId = 0L),
            ),
        )
        // Seed chat 501 with lastReadOutboxMessageId > 0
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 501L, type = TdApi.ChatTypePrivate(501L), lastReadOutboxMessageId = 77L),
            ),
        )

        val photoWithCaption = TdApi.MessagePhoto().apply {
            caption = TdApi.FormattedText("Check this photo", emptyArray())
        }
        val photoWithoutCaption = TdApi.MessagePhoto().apply {
            caption = null
        }

        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 1L,
                    chatId = 500L,
                    senderUserId = 500L,
                    content = TdApi.MessageText(TdApi.FormattedText("Plain text", emptyArray()), null, null),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 2L, chatId = 500L, senderUserId = 500L, content = photoWithCaption),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 3L, chatId = 500L, senderUserId = 500L, content = photoWithoutCaption),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 4L, chatId = 501L, senderUserId = 501L),
            ),
        )
        advanceUntilIdle()

        // Update chat 500 read outbox via UpdateChatReadOutbox
        fakeRaw.pushUpdate(TdApi.UpdateChatReadOutbox(500L, 88L))
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 5L, chatId = 500L, senderUserId = 500L),
            ),
        )
        advanceUntilIdle()

        assertEquals(5, events.size)
        val ev1 = events[0] as PrivateMessageEvent
        val ev2 = events[1] as PrivateMessageEvent
        val ev3 = events[2] as PrivateMessageEvent
        val ev4 = events[3] as PrivateMessageEvent
        val ev5 = events[4] as PrivateMessageEvent

        assertEquals("Plain text", ev1.messageText)
        assertFalse(ev1.hasReadOutboxHistory)

        assertEquals("📷 Photo · Check this photo", ev2.messageText)
        assertEquals("📷 Photo", ev3.messageText)

        assertTrue(ev4.hasReadOutboxHistory)
        assertTrue(ev5.hasReadOutboxHistory)

        collectJob.cancel()
    }

    @Test
    fun updateNewMessageEmitsGroupAddForBasicAndSupergroupAndIgnoresChannels() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val events = mutableListOf<IncomingEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.incomingEvents.toList(events)
        }

        val basicGroupChat = tdChat(
            id = -100L,
            type = TdApi.ChatTypeBasicGroup(100L),
            title = "Basic Spam Group",
        )
        val supergroupChat = tdChat(
            id = -100200L,
            type = TdApi.ChatTypeSupergroup(200L, false),
            title = "Super Spam Group",
        )
        val channelChat = tdChat(
            id = -100300L,
            type = TdApi.ChatTypeSupergroup(300L, true),
            title = "Broadcast Channel",
        )

        fakeRaw.pushUpdate(TdApi.UpdateNewChat(basicGroupChat))
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(supergroupChat))
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(channelChat))

        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 21L,
                    chatId = -100L,
                    senderUserId = 777L,
                    date = 1_700_000_021,
                    content = TdApi.MessageChatAddMembers(longArrayOf(1001L, 888L)),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 22L,
                    chatId = -100200L,
                    senderUserId = 778L,
                    date = 1_700_000_022,
                    content = TdApi.MessageChatAddMembers(longArrayOf(1001L)),
                ),
            ),
        )
        // Channel text message and MessageChatAddMembers must both be ignored
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 23L,
                    chatId = -100300L,
                    senderUserId = 779L,
                    content = TdApi.MessageText(TdApi.FormattedText("Channel post", emptyArray()), null, null),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 24L,
                    chatId = -100300L,
                    senderUserId = 779L,
                    content = TdApi.MessageChatAddMembers(longArrayOf(1001L)),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(2, events.size)
        val basicEvent = events[0] as GroupAddEvent
        assertEquals(-100L, basicEvent.chatId)
        assertEquals(21L, basicEvent.messageId)
        assertEquals(777L, basicEvent.inviterUserId)
        assertEquals(listOf(1001L, 888L), basicEvent.addedUserIds)
        assertEquals("Basic Spam Group", basicEvent.chatTitle)
        assertEquals(1_700_000_021L, basicEvent.messageEpochSec)

        val superEvent = events[1] as GroupAddEvent
        assertEquals(-100200L, superEvent.chatId)
        assertEquals(22L, superEvent.messageId)
        assertEquals(778L, superEvent.inviterUserId)
        assertEquals(listOf(1001L), superEvent.addedUserIds)
        assertEquals("Super Spam Group", superEvent.chatTitle)

        collectJob.cancel()
    }

    @Test
    fun updateNewMessageEmitsGroupMessageEventWithMuteStateAndIgnoresServiceMessages() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val events = mutableListOf<IncomingEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.incomingEvents.toList(events)
        }

        val unmutedGroup = tdChat(
            id = -100501L,
            type = TdApi.ChatTypeBasicGroup(501L),
            title = "Family Group",
        )
        val mutedSupergroup = tdChat(
            id = -100502L,
            type = TdApi.ChatTypeSupergroup(502L, false),
            title = "Muted Supergroup",
        ).apply {
            notificationSettings = TdApi.ChatNotificationSettings().apply {
                muteFor = Int.MAX_VALUE
            }
        }
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(unmutedGroup))
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(mutedSupergroup))

        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 31L,
                    chatId = -100501L,
                    senderUserId = 801L,
                    date = 1_700_000_031,
                    content = TdApi.MessageText(TdApi.FormattedText("Dinner at 7?", emptyArray()), null, null),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 32L,
                    chatId = -100502L,
                    senderUserId = 802L,
                    date = 1_700_000_032,
                    content = TdApi.MessageText(TdApi.FormattedText("Muted ping", emptyArray()), null, null),
                ),
            ),
        )
        // Group service message should not emit GroupMessageEvent
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 33L,
                    chatId = -100501L,
                    senderUserId = 801L,
                    date = 1_700_000_033,
                    content = TdApi.MessageChatChangeTitle("New Title"),
                ),
            ),
        )

        advanceUntilIdle()

        // UpdateChatNotificationSettings unmutes -100502L
        fakeRaw.pushUpdate(
            TdApi.UpdateChatNotificationSettings(
                -100502L,
                TdApi.ChatNotificationSettings().apply { muteFor = 0 },
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 34L,
                    chatId = -100502L,
                    senderUserId = 802L,
                    date = 1_700_000_034,
                    content = TdApi.MessageText(TdApi.FormattedText("Unmuted now", emptyArray()), null, null),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(3, events.size)
        val first = events[0] as GroupMessageEvent
        assertEquals(-100501L, first.chatId)
        assertEquals(801L, first.senderUserId)
        assertEquals("Family Group", first.chatTitle)
        assertEquals("Dinner at 7?", first.messageText)
        assertFalse(first.isMuted)
        assertFalse(first.isSupergroup)

        val second = events[1] as GroupMessageEvent
        assertEquals(-100502L, second.chatId)
        assertTrue(second.isMuted)
        assertTrue(second.isSupergroup)

        val third = events[2] as GroupMessageEvent
        assertEquals(-100502L, third.chatId)
        assertFalse(third.isMuted)
        assertTrue(third.isSupergroup)

        collectJob.cancel()
    }

    // -------------------------------------------------------------------------
    // Queries, Privacy Helper, & Enforcement Mutations
    // -------------------------------------------------------------------------

    @Test
    fun hasPriorOutgoingMessageUsesFastPathAndFallsBackToGetChatHistory() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        // Fast-path: lastReadOutboxMessageId > 0 avoids GetChatHistory
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 601L, type = TdApi.ChatTypePrivate(601L), lastReadOutboxMessageId = 10L),
            ),
        )
        fakeRaw.clearSentQueries()
        assertTrue(client.hasPriorOutgoingMessage(601L))
        assertTrue(fakeRaw.queriesOfType<TdApi.GetChatHistory>().isEmpty())

        // Non-fast-path: calls GetChatHistory(602L, 0, 0, 20, false)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 602L, type = TdApi.ChatTypePrivate(602L), lastReadOutboxMessageId = 0L),
            ),
        )
        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.chatId == 602L) {
                TdApi.Messages(
                    2,
                    arrayOf(
                        tdMessage(id = 1L, chatId = 602L, senderUserId = 602L, isOutgoing = false),
                        tdMessage(id = 2L, chatId = 602L, senderUserId = 1001L, isOutgoing = true),
                    ),
                )
            } else {
                TdApi.Messages(
                    1,
                    arrayOf(
                        tdMessage(id = 3L, chatId = query.chatId, senderUserId = query.chatId, isOutgoing = false),
                    ),
                )
            }
        }
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 603L, type = TdApi.ChatTypePrivate(603L), lastReadOutboxMessageId = 0L),
            ),
        )

        assertTrue(client.hasPriorOutgoingMessage(602L))
        val historyQuery = fakeRaw.queriesOfType<TdApi.GetChatHistory>().last()
        assertEquals(602L, historyQuery.chatId)
        assertEquals(0L, historyQuery.fromMessageId)
        assertEquals(0, historyQuery.offset)
        assertEquals(20, historyQuery.limit)
        assertFalse(historyQuery.onlyLocal)

        assertFalse(client.hasPriorOutgoingMessage(603L))
    }

    @Test
    fun getGroupsInCommonCountAndInvitePrivacyHelpersWork() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.GetGroupsInCommon> {
            TdApi.Chats(3, longArrayOf(-10L))
        }
        assertEquals(3, client.getGroupsInCommonCount(700L))
        val groupsQuery = fakeRaw.queriesOfType<TdApi.GetGroupsInCommon>().single()
        assertEquals(700L, groupsQuery.userId)
        assertEquals(0L, groupsQuery.offsetChatId)
        assertEquals(1, groupsQuery.limit)

        // Privacy: AllowContacts only -> true
        fakeRaw.registerHandler<TdApi.GetUserPrivacySettingRules> {
            TdApi.UserPrivacySettingRules(arrayOf(TdApi.UserPrivacySettingRuleAllowContacts()))
        }
        assertTrue(client.getInvitePrivacyContactsOnly())
        val getPrivacyQuery = fakeRaw.queriesOfType<TdApi.GetUserPrivacySettingRules>().last()
        assertTrue(getPrivacyQuery.setting is TdApi.UserPrivacySettingAllowChatInvites)

        // Privacy: AllowContacts + AllowAll -> false
        fakeRaw.registerHandler<TdApi.GetUserPrivacySettingRules> {
            TdApi.UserPrivacySettingRules(
                arrayOf(
                    TdApi.UserPrivacySettingRuleAllowContacts(),
                    TdApi.UserPrivacySettingRuleAllowAll(),
                ),
            )
        }
        assertFalse(client.getInvitePrivacyContactsOnly())

        // Privacy: empty -> false
        fakeRaw.registerHandler<TdApi.GetUserPrivacySettingRules> {
            TdApi.UserPrivacySettingRules(emptyArray())
        }
        assertFalse(client.getInvitePrivacyContactsOnly())

        // Set Contacts Only
        client.setInvitePrivacyContactsOnly()
        val setPrivacyQuery = fakeRaw.queriesOfType<TdApi.SetUserPrivacySettingRules>().single()
        assertTrue(setPrivacyQuery.setting is TdApi.UserPrivacySettingAllowChatInvites)
        val rules = setPrivacyQuery.rules.rules
        assertEquals(1, rules.size)
        assertTrue(rules[0] is TdApi.UserPrivacySettingRuleAllowContacts)
    }

    @Test
    fun enforcementMutationsAndSessionLifecycleSendExpectedTdQueries() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        // blockSender / unblockSender
        client.blockSender(801L)
        val blockQuery = fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().last()
        assertTrue(blockQuery.senderId is TdApi.MessageSenderUser)
        assertEquals(801L, (blockQuery.senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockQuery.blockList is TdApi.BlockListMain)

        client.unblockSender(801L)
        val unblockQuery = fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().last()
        assertTrue(unblockQuery.senderId is TdApi.MessageSenderUser)
        assertEquals(801L, (unblockQuery.senderId as TdApi.MessageSenderUser).userId)
        assertTrue(unblockQuery.blockList == null)

        // deleteChatLocal on private chat (succeeds with revoke = false)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(tdChat(id = 802L, type = TdApi.ChatTypePrivate(802L))),
        )
        client.deleteChatLocal(802L)
        val deleteHistory = fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().last()
        assertEquals(802L, deleteHistory.chatId)
        assertTrue(deleteHistory.removeFromChatList)
        assertFalse(deleteHistory.revoke)

        // deleteChatLocal on private chat failure propagates TdLibException without DeleteChat or revoke
        fakeRaw.registerHandler<TdApi.DeleteChatHistory> { query ->
            if (query.chatId == 802L) {
                TdApi.Error(500, "NETWORK_FAILURE")
            } else if (query.chatId == -100803L) {
                TdApi.Error(400, "CHAT_NOT_MODIFIED")
            } else {
                TdApi.Ok()
            }
        }
        val deleteFailure = runCatching { client.deleteChatLocal(802L) }.exceptionOrNull()
        assertTrue(deleteFailure is TdLibException)
        assertEquals(500, (deleteFailure as TdLibException).code)
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChat>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().none { it.revoke })

        // deleteChatLocal on supergroup falls back to DeleteChat when DeleteChatHistory errors
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(tdChat(id = -100803L, type = TdApi.ChatTypeSupergroup(803L, false))),
        )
        client.deleteChatLocal(-100803L)
        val fallbackDeleteChat = fakeRaw.queriesOfType<TdApi.DeleteChat>().single()
        assertEquals(-100803L, fallbackDeleteChat.chatId)

        // muteAndArchiveChat & unmuteAndUnarchiveChat
        client.muteAndArchiveChat(804L)
        val muteQuery = fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>().last()
        assertEquals(804L, muteQuery.chatId)
        assertFalse(muteQuery.notificationSettings.useDefaultMuteFor)
        assertEquals(Int.MAX_VALUE, muteQuery.notificationSettings.muteFor)
        val archiveQuery = fakeRaw.queriesOfType<TdApi.AddChatToList>().last()
        assertEquals(804L, archiveQuery.chatId)
        assertTrue(archiveQuery.chatList is TdApi.ChatListArchive)

        client.unmuteAndUnarchiveChat(804L)
        val unmuteQuery = fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>().last()
        assertEquals(804L, unmuteQuery.chatId)
        assertFalse(unmuteQuery.notificationSettings.useDefaultMuteFor)
        assertEquals(0, unmuteQuery.notificationSettings.muteFor)
        val unarchiveQuery = fakeRaw.queriesOfType<TdApi.AddChatToList>().last()
        assertEquals(804L, unarchiveQuery.chatId)
        assertTrue(unarchiveQuery.chatList is TdApi.ChatListMain)

        // leaveChat & logOut
        client.leaveChat(-100803L)
        assertEquals(-100803L, fakeRaw.queriesOfType<TdApi.LeaveChat>().single().chatId)

        client.logOut()
        assertEquals(1, fakeRaw.queriesOfType<TdApi.LogOut>().size)

        // close sets AuthState.Closed and resets caches
        client.close()
        assertEquals(1, fakeRaw.queriesOfType<TdApi.Close>().size)
        assertTrue(fakeRaw.isClosed)
        assertEquals(AuthState.Closed, client.authState.value)

        val afterClose = runCatching { client.getCurrentUser() }.exceptionOrNull()
        assertTrue(afterClose is TdLibException)
    }

    // -------------------------------------------------------------------------
    // End-to-End TdLibClientImpl + EventProcessor Integration Test
    // -------------------------------------------------------------------------

    @Test
    fun endToEndTdLibClientAndEventProcessorEnforcesStrangerAndAllowsContact() = runTest {
        val fakeRaw = FakeTdRawClient()
        val activatedAt = 1_700_000_000L
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                allowMutualGroupMembers = false,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val allowlistRepo = InMemoryAllowlistRepository()
        val blockedEventRepo = InMemoryBlockedEventRepository()

        val client = createClient(
            fakeRaw = fakeRaw,
            settingsRepo = settingsRepo,
            nowEpochSec = { activatedAt },
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val contactUser = tdUser(id = 200L, firstName = "Friend", isContact = true)
        val strangerUser = tdUser(
            id = 9001L,
            firstName = "Crypto",
            lastName = "Botnet",
            activeUsernames = arrayOf("free_airdrop"),
            isContact = false,
        )

        fakeRaw.registerHandler<TdApi.GetMe> { selfUser }
        fakeRaw.registerHandler<TdApi.GetContacts> {
            TdApi.Users(1, longArrayOf(200L))
        }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                1001L -> selfUser
                200L -> contactUser
                9001L -> strangerUser
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                200L -> tdChat(id = 200L, type = TdApi.ChatTypePrivate(200L))
                9001L -> tdChat(id = 9001L, type = TdApi.ChatTypePrivate(9001L))
                else -> TdApi.Error(404, "Chat not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(0, emptyArray())
        }

        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { 0L },
        )
        val processor = EventProcessor(
            telegramClient = client,
            settingsRepository = settingsRepo,
            allowlistRepository = allowlistRepo,
            blockedEventRepository = blockedEventRepo,
            filterPipeline = FilterPipeline(),
            actionThrottler = throttler,
            nowEpochMs = { 1_700_000_500_000L },
        )

        val processorJob = processor.start(this)
        advanceUntilIdle()

        client.initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()

        assertTrue(client.authState.value is AuthState.Ready)
        fakeRaw.clearSentQueries()

        // 1. Incoming stranger DM -> blocked + local deleted + persisted BlockedEvent
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 5001L,
                    chatId = 9001L,
                    senderUserId = 9001L,
                    date = (activatedAt + 10L).toInt(),
                    content = TdApi.MessageText(
                        TdApi.FormattedText("Free crypto airdrop!", emptyArray()),
                        null,
                        null,
                    ),
                ),
            ),
        )
        advanceUntilIdle()

        val blockQueries = fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>()
        assertEquals(1, blockQueries.size)
        assertEquals(9001L, (blockQueries.single().senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockQueries.single().blockList is TdApi.BlockListMain)

        val deleteQueries = fakeRaw.queriesOfType<TdApi.DeleteChatHistory>()
        assertEquals(1, deleteQueries.size)
        assertEquals(9001L, deleteQueries.single().chatId)
        assertTrue(deleteQueries.single().removeFromChatList)
        assertFalse(deleteQueries.single().revoke)

        val loggedEvents = blockedEventRepo.getAll()
        assertEquals(1, loggedEvents.size)
        val blocked = loggedEvents.single()
        assertEquals(9001L, blocked.senderUserId)
        assertEquals(ActionTaken.BLOCKED_AND_DELETED, blocked.actionTaken)
        assertEquals("Free crypto airdrop!", blocked.messageSnippet)
        assertEquals("free_airdrop", blocked.senderUsername)

        // 2. Incoming contact DM -> allowed with zero mutations
        fakeRaw.clearSentQueries()
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 5002L,
                    chatId = 200L,
                    senderUserId = 200L,
                    date = (activatedAt + 20L).toInt(),
                    content = TdApi.MessageText(
                        TdApi.FormattedText("Hey, lunch today?", emptyArray()),
                        null,
                        null,
                    ),
                ),
            ),
        )
        advanceUntilIdle()

        assertTrue(fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChat>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.AddChatToList>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.LeaveChat>().isEmpty())
        assertEquals(1, blockedEventRepo.getAll().size)

        processorJob.cancel()
    }

    @Test
    fun reinitializeAfterCloseAndAuthorizationStateClosedCreatesFreshSessionAndReachesReady() = runTest {
        val fakeRaw = FakeTdRawClient()
        val settingsRepo = InMemorySettingsRepository(ShieldSettings(activatedAtEpochSec = 1_700_000_000L))
        val client = createClient(fakeRaw = fakeRaw, settingsRepo = settingsRepo)

        val firstUser = tdUser(id = 1001L, firstName = "FirstSession")
        val secondUser = tdUser(id = 2002L, firstName = "SecondSession")
        val thirdUser = tdUser(id = 3003L, firstName = "ThirdSession")

        var activeUser = firstUser
        fakeRaw.registerHandler<TdApi.GetMe> { activeUser }
        fakeRaw.registerHandler<TdApi.GetContacts> { TdApi.Users(0, LongArray(0)) }

        client.initialize()
        assertEquals(1, fakeRaw.createCount)
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()
        assertEquals(1001L, (client.authState.value as AuthState.Ready).currentUser?.id)

        // 1. Explicit close() followed by initialize()
        client.close()
        assertEquals(AuthState.Closed, client.authState.value)

        activeUser = secondUser
        fakeRaw.clearSentQueries()
        client.initialize()
        assertEquals(2, fakeRaw.createCount)
        assertFalse(fakeRaw.isClosed)

        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitTdlibParameters()))
        advanceUntilIdle()
        assertEquals(1, fakeRaw.queriesOfType<TdApi.SetTdlibParameters>().size)

        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()
        assertEquals(2002L, (client.authState.value as AuthState.Ready).currentUser?.id)
        assertEquals(2002L, client.getCurrentUser().id)

        // 2. Asynchronous AuthorizationStateClosed from TDLib followed by initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateClosed()))
        assertEquals(AuthState.Closed, client.authState.value)

        activeUser = thirdUser
        fakeRaw.clearSentQueries()
        client.initialize()
        assertEquals(3, fakeRaw.createCount)

        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitTdlibParameters()))
        advanceUntilIdle()
        assertEquals(1, fakeRaw.queriesOfType<TdApi.SetTdlibParameters>().size)

        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()
        assertEquals(3003L, (client.authState.value as AuthState.Ready).currentUser?.id)
        assertEquals(3003L, client.getCurrentUser().id)
    }

    @Test
    fun endToEndOfficialAccountsSelfAndPreActivationBypassThroughTdLibClientAndEventProcessor() = runTest {
        val fakeRaw = FakeTdRawClient()
        val activatedAt = 1_700_000_000L
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                allowMutualGroupMembers = false,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val allowlistRepo = InMemoryAllowlistRepository()
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val client = createClient(
            fakeRaw = fakeRaw,
            settingsRepo = settingsRepo,
            nowEpochSec = { activatedAt },
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val tgCodesUser = tdUser(id = 777000L, firstName = "Telegram")
        val tgSupportIdUser = tdUser(id = 42777L, firstName = "Telegram Support", isSupport = true)
        val customSupportUser = tdUser(id = 9002L, firstName = "Support Agent", isSupport = true)
        val preActivationStranger = tdUser(id = 9003L, firstName = "Old Stranger")

        fakeRaw.registerHandler<TdApi.GetMe> { selfUser }
        fakeRaw.registerHandler<TdApi.GetContacts> { TdApi.Users(0, LongArray(0)) }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                1001L -> selfUser
                777000L -> tgCodesUser
                42777L -> tgSupportIdUser
                9002L -> customSupportUser
                9003L -> preActivationStranger
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            tdChat(id = query.chatId, type = TdApi.ChatTypePrivate(query.chatId))
        }
        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(0, emptyArray())
        }

        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { 0L },
        )
        val processor = EventProcessor(
            telegramClient = client,
            settingsRepository = settingsRepo,
            allowlistRepository = allowlistRepo,
            blockedEventRepository = blockedEventRepo,
            filterPipeline = FilterPipeline(),
            actionThrottler = throttler,
            nowEpochMs = { 1_700_000_500_000L },
        )

        val processorJob = processor.start(this)
        advanceUntilIdle()

        client.initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()
        fakeRaw.clearSentQueries()

        // 777000 (Telegram login codes)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 1L, chatId = 777000L, senderUserId = 777000L, date = (activatedAt + 10L).toInt()),
            ),
        )
        // 42777 (Telegram support)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 2L, chatId = 42777L, senderUserId = 42777L, date = (activatedAt + 11L).toInt()),
            ),
        )
        // Custom support account (isSupport == true)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 3L, chatId = 9002L, senderUserId = 9002L, date = (activatedAt + 12L).toInt()),
            ),
        )
        // Self (Saved Messages)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 4L, chatId = 1001L, senderUserId = 1001L, date = (activatedAt + 13L).toInt()),
            ),
        )
        // Pre-activation unread stranger message
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 5L, chatId = 9003L, senderUserId = 9003L, date = (activatedAt - 1L).toInt()),
            ),
        )
        advanceUntilIdle()

        assertTrue(fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChat>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.AddChatToList>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.LeaveChat>().isEmpty())
        assertTrue(blockedEventRepo.getAll().isEmpty())

        processorJob.cancel()
    }

    @Test
    fun endToEndStrangerGroupInviteAutoLeavesAndDeletesAndAllowsContactInviter() = runTest {
        val fakeRaw = FakeTdRawClient()
        val activatedAt = 1_700_000_000L
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = true,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val allowlistRepo = InMemoryAllowlistRepository()
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val client = createClient(
            fakeRaw = fakeRaw,
            settingsRepo = settingsRepo,
            nowEpochSec = { activatedAt },
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val contactInviter = tdUser(id = 200L, firstName = "Friend", isContact = true)
        val strangerInviter = tdUser(
            id = 9500L,
            firstName = "Spam",
            lastName = "Inviter",
            activeUsernames = arrayOf("group_spammer"),
            isContact = false,
        )

        fakeRaw.registerHandler<TdApi.GetMe> { selfUser }
        fakeRaw.registerHandler<TdApi.GetContacts> { TdApi.Users(1, longArrayOf(200L)) }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                1001L -> selfUser
                200L -> contactInviter
                9500L -> strangerInviter
                else -> TdApi.Error(404, "Not found")
            }
        }

        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { 0L },
        )
        val processor = EventProcessor(
            telegramClient = client,
            settingsRepository = settingsRepo,
            allowlistRepository = allowlistRepo,
            blockedEventRepository = blockedEventRepo,
            filterPipeline = FilterPipeline(),
            actionThrottler = throttler,
            nowEpochMs = { 1_700_000_600_000L },
        )

        val processorJob = processor.start(this)
        advanceUntilIdle()

        client.initialize()
        fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        advanceUntilIdle()

        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = -100555L, type = TdApi.ChatTypeSupergroup(555L, false), title = "Crypto Pump Group"),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = -100666L, type = TdApi.ChatTypeBasicGroup(666L), title = "Friends Trip"),
            ),
        )
        fakeRaw.clearSentQueries()

        // 1. Added by stranger -> leaveChat + deleteChatHistory(revoke = false) + block inviter + log LEFT_GROUP
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 701L,
                    chatId = -100555L,
                    senderUserId = 9500L,
                    date = (activatedAt + 15L).toInt(),
                    content = TdApi.MessageChatAddMembers(longArrayOf(1001L)),
                ),
            ),
        )
        advanceUntilIdle()

        val leaveQueries = fakeRaw.queriesOfType<TdApi.LeaveChat>()
        assertEquals(1, leaveQueries.size)
        assertEquals(-100555L, leaveQueries.single().chatId)

        val deleteQueries = fakeRaw.queriesOfType<TdApi.DeleteChatHistory>()
        assertEquals(1, deleteQueries.size)
        assertEquals(-100555L, deleteQueries.single().chatId)
        assertTrue(deleteQueries.single().removeFromChatList)
        assertFalse(deleteQueries.single().revoke)

        val blockQueries = fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>()
        assertEquals(1, blockQueries.size)
        assertEquals(9500L, (blockQueries.single().senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockQueries.single().blockList is TdApi.BlockListMain)

        val logged = blockedEventRepo.getAll()
        assertEquals(1, logged.size)
        assertEquals(ActionTaken.LEFT_GROUP, logged.single().actionTaken)
        assertEquals("Crypto Pump Group", logged.single().chatTitle)
        assertEquals(9500L, logged.single().senderUserId)

        // 2. Added by contact -> allowed with zero mutations
        fakeRaw.clearSentQueries()
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 702L,
                    chatId = -100666L,
                    senderUserId = 200L,
                    date = (activatedAt + 20L).toInt(),
                    content = TdApi.MessageChatAddMembers(longArrayOf(1001L)),
                ),
            ),
        )
        advanceUntilIdle()

        assertTrue(fakeRaw.queriesOfType<TdApi.LeaveChat>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteChat>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().isEmpty())
        assertEquals(1, blockedEventRepo.getAll().size)

        processorJob.cancel()
    }

    // -------------------------------------------------------------------------
    // Messaging Core (Milestone 13)
    // -------------------------------------------------------------------------

    @Test
    fun getChatsMapsAllChatKindsArchivedPositionsAndSortsByLastMessageDesc() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val privateChat = tdChat(
            id = 101L,
            type = TdApi.ChatTypePrivate(5001L),
            title = "Alice DM",
            unreadCount = 2,
            lastMessage = tdMessage(
                id = 1L,
                chatId = 101L,
                senderUserId = 5001L,
                date = 1_700_000_200,
                content = TdApi.MessageText(TdApi.FormattedText("Latest DM", emptyArray()), null, null),
            ),
            positions = arrayOf(TdApi.ChatPosition(TdApi.ChatListMain(), 10L, false, null)),
        )
        val basicGroupChat = tdChat(
            id = -102L,
            type = TdApi.ChatTypeBasicGroup(102L),
            title = "Family Group",
            unreadCount = 0,
            lastMessage = tdMessage(
                id = 2L,
                chatId = -102L,
                senderUserId = 5002L,
                date = 1_700_000_400,
                content = TdApi.MessageText(TdApi.FormattedText("Dinner at 7", emptyArray()), null, null),
            ),
        )
        val supergroupChat = tdChat(
            id = -100103L,
            type = TdApi.ChatTypeSupergroup(103L, false),
            title = "Kotlin Devs",
            unreadCount = 5,
            lastMessage = tdMessage(
                id = 3L,
                chatId = -100103L,
                senderUserId = 5003L,
                date = 1_700_000_300,
                content = TdApi.MessagePhoto().apply { caption = null },
            ),
        )
        val channelChat = tdChat(
            id = -100104L,
            type = TdApi.ChatTypeSupergroup(104L, true),
            title = "Release Announcements",
            unreadCount = 1,
            lastMessage = tdMessage(
                id = 4L,
                chatId = -100104L,
                senderUserId = 0L,
                date = 1_700_000_100,
                content = TdApi.MessageText(TdApi.FormattedText("v1.0 live", emptyArray()), null, null),
            ),
            positions = arrayOf(TdApi.ChatPosition(TdApi.ChatListArchive(), 5L, false, null)),
        )

        val chatsById = listOf(privateChat, basicGroupChat, supergroupChat, channelChat).associateBy { it.id }
        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(4, longArrayOf(101L, -100104L, -102L, -100103L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            chatsById[query.chatId] ?: TdApi.Error(404, "Chat not found")
        }

        val summaries = client.getChats(limit = 25)

        val getChatsQuery = fakeRaw.queriesOfType<TdApi.GetChats>().single()
        assertTrue(getChatsQuery.chatList is TdApi.ChatListMain)
        assertEquals(25, getChatsQuery.limit)

        assertEquals(4, summaries.size)
        // Sorted by lastMessageEpochMs DESC: -102 (400), -100103 (300), 101 (200), -100104 (100)
        assertEquals(listOf(-102L, -100103L, 101L, -100104L), summaries.map { it.chatId })

        val groupSummary = summaries[0]
        assertEquals(TelegramChatKind.BASIC_GROUP, groupSummary.kind)
        assertNull(groupSummary.peerUserId)
        assertEquals("Dinner at 7", groupSummary.lastMessageText)
        assertEquals(1_700_000_400_000L, groupSummary.lastMessageEpochMs)
        assertFalse(groupSummary.isArchived)

        val superSummary = summaries[1]
        assertEquals(TelegramChatKind.SUPERGROUP, superSummary.kind)
        assertNull(superSummary.peerUserId)
        assertEquals("Photo", superSummary.lastMessageText)
        assertEquals(5, superSummary.unreadCount)

        val dmSummary = summaries[2]
        assertEquals(TelegramChatKind.PRIVATE, dmSummary.kind)
        assertEquals(5001L, dmSummary.peerUserId)
        assertEquals("Latest DM", dmSummary.lastMessageText)
        assertEquals(2, dmSummary.unreadCount)
        assertFalse(dmSummary.isArchived)

        val channelSummary = summaries[3]
        assertEquals(TelegramChatKind.CHANNEL, channelSummary.kind)
        assertNull(channelSummary.peerUserId)
        assertTrue(channelSummary.isArchived)
    }

    @Test
    fun getChatsToleratesLoadChats404WhenInitialGetChatsIsEmptyAndRetryReturnsChats() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val dmChat = tdChat(
            id = 200L,
            type = TdApi.ChatTypePrivate(200L),
            title = "Bob",
            lastMessage = tdMessage(
                id = 10L,
                chatId = 200L,
                senderUserId = 200L,
                date = 1_700_000_500,
                content = TdApi.MessageText(TdApi.FormattedText("Hey there", emptyArray()), null, null),
            ),
        )

        var getChatsCalls = 0
        fakeRaw.registerHandler<TdApi.GetChats> {
            getChatsCalls++
            if (getChatsCalls == 1) {
                TdApi.Chats(0, LongArray(0))
            } else {
                TdApi.Chats(1, longArrayOf(200L))
            }
        }
        fakeRaw.registerHandler<TdApi.LoadChats> {
            TdApi.Error(404, "Not found")
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            if (query.chatId == 200L) dmChat else TdApi.Error(404, "Chat not found")
        }

        val summaries = client.getChats(limit = 50)

        assertEquals(2, fakeRaw.queriesOfType<TdApi.GetChats>().size)
        val loadQuery = fakeRaw.queriesOfType<TdApi.LoadChats>().single()
        assertTrue(loadQuery.chatList is TdApi.ChatListMain)
        assertEquals(50, loadQuery.limit)

        assertEquals(1, summaries.size)
        assertEquals(200L, summaries.single().chatId)
        assertEquals("Bob", summaries.single().title)
        assertEquals(200L, summaries.single().peerUserId)
    }

    @Test
    fun getChatsReturnsEmptyWhenRetryIsEmptyAndPropagatesNon404LoadChatsError() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.GetChats> { TdApi.Chats(0, LongArray(0)) }
        fakeRaw.registerHandler<TdApi.LoadChats> { TdApi.Error(404, "Not found") }

        assertTrue(client.getChats(limit = 10).isEmpty())

        fakeRaw.registerHandler<TdApi.LoadChats> { TdApi.Error(500, "INTERNAL_SERVER_ERROR") }
        val error = runCatching { client.getChats(limit = 10) }.exceptionOrNull()
        assertTrue(error is TdLibException)
        assertEquals(500, (error as TdLibException).code)
    }

    @Test
    fun getChatMessagesSortsOldestToNewestResolvesSendersAndFlagsMedia() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice", lastName = "Smith")
        val handleOnlyUser = tdUser(id = 302L, firstName = "", lastName = "", activeUsernames = arrayOf("anon_handle"))
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(
            client = client,
            fakeRaw = fakeRaw,
            contacts = listOf(alice, handleOnlyUser),
        )

        val channelChat = tdChat(
            id = -100777L,
            type = TdApi.ChatTypeSupergroup(777L, true),
            title = "News Wire",
        )
        val senderChannel = tdChat(
            id = -100888L,
            type = TdApi.ChatTypeSupergroup(888L, true),
            title = "Forwarded Desk",
        )
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(channelChat))
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(senderChannel))

        val msgNewestMedia = tdMessage(
            id = 40L,
            chatId = -100777L,
            senderUserId = 302L,
            date = 1_700_000_300,
            isOutgoing = false,
            content = TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Photo caption", emptyArray())
            },
        )
        val msgTieHigherId = tdMessage(
            id = 25L,
            chatId = -100777L,
            senderUserId = 9999L, // Unknown user -> 404 -> "User 9999"
            date = 1_700_000_200,
            isOutgoing = true,
            content = TdApi.MessageText(TdApi.FormattedText("Second at 200", emptyArray()), null, null),
        )
        val msgTieLowerId = tdMessage(
            id = 20L,
            chatId = -100777L,
            senderUserId = 301L,
            date = 1_700_000_200,
            isOutgoing = false,
            content = TdApi.MessageText(TdApi.FormattedText("First at 200", emptyArray()), null, null),
        )
        val msgChannelSender = TdApi.Message().apply {
            id = 10L
            chatId = -100777L
            senderId = TdApi.MessageSenderChat(-100888L)
            date = 1_700_000_100
            isOutgoing = false
            content = TdApi.MessageText(TdApi.FormattedText("Channel broadcast", emptyArray()), null, null)
        }
        val msgUncachedChatSender = TdApi.Message().apply {
            id = 15L
            chatId = -100777L
            senderId = TdApi.MessageSenderChat(-100999L)
            date = 1_700_000_150
            isOutgoing = false
            content = TdApi.MessageText(TdApi.FormattedText("Fallback title post", emptyArray()), null, null)
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(
                5,
                arrayOf(msgNewestMedia, msgTieHigherId, msgUncachedChatSender, msgTieLowerId, msgChannelSender),
            )
        }

        val mapped = client.getChatMessages(chatId = -100777L, limit = 30)

        val historyQuery = fakeRaw.queriesOfType<TdApi.GetChatHistory>().first()
        assertEquals(-100777L, historyQuery.chatId)
        assertEquals(0L, historyQuery.fromMessageId)
        assertEquals(0, historyQuery.offset)
        assertEquals(30, historyQuery.limit)
        assertFalse(historyQuery.onlyLocal)

        assertEquals(listOf(10L, 15L, 20L, 25L, 40L), mapped.map { it.id })

        // MessageSenderChat with cached sender chat
        assertNull(mapped[0].senderUserId)
        assertEquals("Forwarded Desk", mapped[0].senderName)
        assertEquals("Channel broadcast", mapped[0].text)
        assertEquals(1_700_000_100_000L, mapped[0].timestampEpochMs)
        assertFalse(mapped[0].isMediaPlaceholder)

        // MessageSenderChat falling back to current chat title when sender chat isn't cached
        assertNull(mapped[1].senderUserId)
        assertEquals("News Wire", mapped[1].senderName)
        assertFalse(mapped[1].isMediaPlaceholder)

        // MessageSenderUser with full name
        assertEquals(301L, mapped[2].senderUserId)
        assertEquals("Alice Smith", mapped[2].senderName)
        assertFalse(mapped[2].isOutgoing)
        assertFalse(mapped[2].isMediaPlaceholder)

        // MessageSenderUser unknown fallback
        assertEquals(9999L, mapped[3].senderUserId)
        assertEquals("User 9999", mapped[3].senderName)
        assertTrue(mapped[3].isOutgoing)
        assertFalse(mapped[3].isMediaPlaceholder)

        // Non-text MessagePhoto -> isMediaPlaceholder = true and @username fallback
        assertEquals(302L, mapped[4].senderUserId)
        assertEquals("@anon_handle", mapped[4].senderName)
        assertEquals("Photo caption", mapped[4].text)
        assertTrue(mapped[4].isMediaPlaceholder)
    }

    @Test
    fun sendTextMessageSendsInputMessageTextWithClearDraftAndReturnsMappedMessage() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputText = query.inputMessageContent as TdApi.InputMessageText
            tdMessage(
                id = 888L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_777,
                isOutgoing = true,
                content = TdApi.MessageText(inputText.text, null, null),
            )
        }

        val result = client.sendTextMessage(chatId = 200L, text = "Hello world")

        val sendQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().single()
        assertEquals(200L, sendQuery.chatId)
        assertNull(sendQuery.topicId)
        assertNull(sendQuery.replyTo)
        assertNull(sendQuery.options)
        assertNull(sendQuery.replyMarkup)
        assertTrue(sendQuery.inputMessageContent is TdApi.InputMessageText)
        val inputContent = sendQuery.inputMessageContent as TdApi.InputMessageText
        assertEquals("Hello world", inputContent.text.text)
        assertNull(inputContent.text.entities)
        assertTrue(inputContent.clearDraft)

        assertEquals(888L, result.id)
        assertEquals(200L, result.chatId)
        assertEquals(1001L, result.senderUserId)
        assertEquals("Self User", result.senderName)
        assertEquals("Hello world", result.text)
        assertEquals(1_700_000_777_000L, result.timestampEpochMs)
        assertTrue(result.isOutgoing)
        assertFalse(result.isMediaPlaceholder)
    }

    @Test
    fun markChatReadSendsViewMessagesWithForceReadAndSkipsWhenEmpty() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.ViewMessages> { TdApi.Ok() }

        client.markChatRead(chatId = 200L, messageIds = emptyList())
        assertTrue(fakeRaw.queriesOfType<TdApi.ViewMessages>().isEmpty())

        client.markChatRead(chatId = 200L, messageIds = listOf(101L, 102L, 103L))
        val viewQuery = fakeRaw.queriesOfType<TdApi.ViewMessages>().single()
        assertEquals(200L, viewQuery.chatId)
        assertTrue(viewQuery.forceRead)
        assertNull(viewQuery.source)
        assertEquals(listOf(101L, 102L, 103L), viewQuery.messageIds.toList())
    }

    @Test
    fun chatUpdatesEmitsChatIdsAndRefreshesChatCacheForLastMessageReadInboxNewMessageAndNewChat() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        val initialChat = tdChat(
            id = 300L,
            type = TdApi.ChatTypePrivate(300L),
            title = "Carol",
            unreadCount = 3,
            lastMessage = tdMessage(
                id = 1L,
                chatId = 300L,
                senderUserId = 300L,
                date = 1_700_000_100,
                content = TdApi.MessageText(TdApi.FormattedText("Initial", emptyArray()), null, null),
            ),
            positions = arrayOf(TdApi.ChatPosition(TdApi.ChatListMain(), 1L, false, null)),
        )

        // 1. UpdateNewChat
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(initialChat))

        // 2. UpdateChatLastMessage refreshes lastMessage and positions in chatCache
        val updatedLastMessage = tdMessage(
            id = 2L,
            chatId = 300L,
            senderUserId = 300L,
            date = 1_700_000_250,
            content = TdApi.MessageText(TdApi.FormattedText("Updated snippet", emptyArray()), null, null),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateChatLastMessage(
                300L,
                updatedLastMessage,
                arrayOf(TdApi.ChatPosition(TdApi.ChatListArchive(), 2L, false, null)),
            ),
        )

        // 3. UpdateChatReadInbox refreshes unreadCount in chatCache
        fakeRaw.pushUpdate(TdApi.UpdateChatReadInbox(300L, 2L, 0))

        // 4. UpdateNewMessage
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 3L,
                    chatId = 300L,
                    senderUserId = 300L,
                    date = 1_700_000_260,
                    content = TdApi.MessageText(TdApi.FormattedText("Ping", emptyArray()), null, null),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(listOf(300L, 300L, 300L, 300L), emittedChatIds)

        // Verify chatCache was updated in place without needing GetChat
        fakeRaw.registerHandler<TdApi.GetChats> { TdApi.Chats(1, longArrayOf(300L)) }
        fakeRaw.clearSentQueries()
        val summaries = client.getChats()
        assertTrue(fakeRaw.queriesOfType<TdApi.GetChat>().isEmpty())

        val summary = summaries.single()
        assertEquals("Updated snippet", summary.lastMessageText)
        assertEquals(1_700_000_250_000L, summary.lastMessageEpochMs)
        assertEquals(0, summary.unreadCount)
        assertTrue(summary.isArchived)

        collectJob.cancel()
    }

    // -------------------------------------------------------------------------
    // Rich Media, Replies, & Reactions (Milestone 15)
    // -------------------------------------------------------------------------

    private fun tdFile(
        id: Int,
        localPath: String = "",
        isDownloadingActive: Boolean = false,
        isDownloadingCompleted: Boolean = false,
    ): TdApi.File = TdApi.File().apply {
        this.id = id
        this.local = TdApi.LocalFile().apply {
            this.path = localPath
            this.isDownloadingActive = isDownloadingActive
            this.isDownloadingCompleted = isDownloadingCompleted
        }
    }

    private fun tdPhotoSize(
        type: String,
        file: TdApi.File,
        width: Int,
        height: Int,
    ): TdApi.PhotoSize = TdApi.PhotoSize().apply {
        this.type = type
        this.photo = file
        this.width = width
        this.height = height
    }

    @Test
    fun getChatMessagesExtractsMediaInfoForPhotoVoiceNoteAndDocument() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 401L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val photoContent = TdApi.MessagePhoto().apply {
            photo = TdApi.Photo().apply {
                sizes = arrayOf(
                    tdPhotoSize(
                        type = "s",
                        file = tdFile(id = 10, localPath = "/cache/small.jpg", isDownloadingCompleted = true),
                        width = 160,
                        height = 120,
                    ),
                    tdPhotoSize(
                        type = "x",
                        file = tdFile(id = 11, localPath = "/cache/medium.jpg", isDownloadingCompleted = true),
                        width = 800,
                        height = 600,
                    ),
                    // Exceeds 1280 * 1280 pixel cap -> should be skipped in favor of 800x600
                    tdPhotoSize(
                        type = "w",
                        file = tdFile(id = 12, localPath = "/cache/huge.jpg", isDownloadingCompleted = true),
                        width = 2560,
                        height = 1920,
                    ),
                )
            }
            caption = TdApi.FormattedText("Sunset", emptyArray())
        }

        val voiceContent = TdApi.MessageVoiceNote().apply {
            voiceNote = TdApi.VoiceNote().apply {
                duration = 14
                mimeType = "audio/ogg"
                voice = tdFile(
                    id = 20,
                    localPath = "/cache/voice_part.ogg",
                    isDownloadingActive = true,
                    isDownloadingCompleted = false,
                )
            }
        }

        val documentContent = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply {
                fileName = "invoice.pdf"
                mimeType = "application/pdf"
                document = tdFile(
                    id = 30,
                    localPath = "/cache/incomplete.pdf",
                    isDownloadingActive = false,
                    isDownloadingCompleted = false,
                )
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(
                3,
                arrayOf(
                    tdMessage(id = 1L, chatId = chatId, senderUserId = 301L, date = 1_700_000_100, content = photoContent),
                    tdMessage(id = 2L, chatId = chatId, senderUserId = 301L, date = 1_700_000_200, content = voiceContent),
                    tdMessage(id = 3L, chatId = chatId, senderUserId = 301L, date = 1_700_000_300, content = documentContent),
                ),
            )
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(3, messages.size)

        val photoMedia = messages[0].media!!
        assertEquals(TelegramMediaKind.PHOTO, photoMedia.kind)
        assertEquals(11, photoMedia.fileId)
        assertEquals("/cache/medium.jpg", photoMedia.localPath)
        assertFalse(photoMedia.isDownloading)
        assertEquals(800, photoMedia.width)
        assertEquals(600, photoMedia.height)

        val voiceMedia = messages[1].media!!
        assertEquals(TelegramMediaKind.VOICE_NOTE, voiceMedia.kind)
        assertEquals(20, voiceMedia.fileId)
        assertEquals(14, voiceMedia.durationSec)
        assertEquals("audio/ogg", voiceMedia.mimeType)
        assertTrue(voiceMedia.isDownloading)
        assertNull(voiceMedia.localPath)

        val docMedia = messages[2].media!!
        assertEquals(TelegramMediaKind.DOCUMENT, docMedia.kind)
        assertEquals(30, docMedia.fileId)
        assertEquals("invoice.pdf", docMedia.fileName)
        assertEquals("application/pdf", docMedia.mimeType)
        assertFalse(docMedia.isDownloading)
        assertNull(docMedia.localPath)
    }

    @Test
    fun getChatMessagesResolvesReplyPreviewFromSameBatchAndLeavesNullWhenTargetMissing() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice", lastName = "Smith")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val chatId = -100420L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(420L, false), title = "Team")))

        val originalMsg = tdMessage(
            id = 100L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageText(TdApi.FormattedText("Meet at 5pm", emptyArray()), null, null),
        )
        val replyInBatch = tdMessage(
            id = 101L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_200,
            content = TdApi.MessageText(TdApi.FormattedText("Sounds good!", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 100L
            }
        }
        val replyOutsideBatch = tdMessage(
            id = 102L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_300,
            content = TdApi.MessageText(TdApi.FormattedText("Following up", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 55L
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(3, arrayOf(replyOutsideBatch, replyInBatch, originalMsg))
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(listOf(100L, 101L, 102L), messages.map { it.id })

        assertNull(messages[0].replyToMessageId)
        assertNull(messages[0].replyPreview)

        assertEquals(100L, messages[1].replyToMessageId)
        assertEquals(
            TelegramReplyPreview(
                messageId = 100L,
                senderName = "Alice Smith",
                snippet = "Meet at 5pm",
            ),
            messages[1].replyPreview,
        )

        assertEquals(55L, messages[2].replyToMessageId)
        assertNull(messages[2].replyPreview)
    }

    @Test
    fun getChatMessagesResolvesOutOfPageReplyViaGetRepliedMessageAndFetchesUnseenSender() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice", lastName = "Smith")
        val bob = tdUser(id = 302L, firstName = "Bob", lastName = "Jones")
        val client = createClient(fakeRaw = fakeRaw)
        // Only alice is in contacts; bob must be resolved via GetUser during GetRepliedMessage handling
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = -100421L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(421L, false), title = "Team")))

        val olderRepliedMsg = tdMessage(
            id = 55L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_699_990_000,
            content = TdApi.MessageText(TdApi.FormattedText("Earlier discussion point", emptyArray()), null, null),
        )
        val replyOutsideBatch = tdMessage(
            id = 102L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_300,
            content = TdApi.MessageText(TdApi.FormattedText("Replying to earlier", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 55L
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(1, arrayOf(replyOutsideBatch))
        }
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                301L -> alice
                302L -> bob
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetRepliedMessage> { query ->
            if (query.chatId == chatId && query.messageId == 102L) {
                olderRepliedMsg
            } else {
                TdApi.Error(404, "Not found")
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(1, messages.size)
        assertEquals(55L, messages[0].replyToMessageId)
        assertEquals(
            TelegramReplyPreview(
                messageId = 55L,
                senderName = "Bob Jones",
                snippet = "Earlier discussion point",
            ),
            messages[0].replyPreview,
        )

        val repliedQueries = fakeRaw.queriesOfType<TdApi.GetRepliedMessage>()
        assertEquals(1, repliedQueries.size)
        assertEquals(chatId, repliedQueries.single().chatId)
        assertEquals(102L, repliedQueries.single().messageId)
    }

    @Test
    fun getChatMessagesHandlesDeletedOrErroredGetRepliedMessageGracefully() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val chatId = -100422L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(422L, false), title = "Team")))

        val msgReplyingToDeleted = tdMessage(
            id = 201L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageText(TdApi.FormattedText("Reply to deleted", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 10L
            }
        }
        val msgReplyingToExisting = tdMessage(
            id = 202L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_200,
            content = TdApi.MessageText(TdApi.FormattedText("Reply to existing", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 20L
            }
        }
        val existingOlderMsg = tdMessage(
            id = 20L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_699_990_000,
            content = TdApi.MessageText(TdApi.FormattedText("Still here", emptyArray()), null, null),
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(2, arrayOf(msgReplyingToExisting, msgReplyingToDeleted))
        }
        fakeRaw.registerHandler<TdApi.GetRepliedMessage> { query ->
            when (query.messageId) {
                201L -> TdApi.Error(404, "Message not found")
                202L -> existingOlderMsg
                else -> TdApi.Error(404, "Not found")
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(listOf(201L, 202L), messages.map { it.id })
        assertNull(messages[0].replyPreview)
        assertEquals(
            TelegramReplyPreview(
                messageId = 20L,
                senderName = "Alice",
                snippet = "Still here",
            ),
            messages[1].replyPreview,
        )
    }

    @Test
    fun getChatMessagesPreservesPartialTextQuoteForInPageAndOutOfPageReplies() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val chatId = -100423L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(423L, false), title = "Team")))

        val outOfPageTarget = tdMessage(
            id = 50L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_699_990_000,
            content = TdApi.MessageText(TdApi.FormattedText("Full older message with extra words", emptyArray()), null, null),
        )
        val inPageTarget = tdMessage(
            id = 100L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_100,
            content = TdApi.MessageText(TdApi.FormattedText("Full in-page message text here", emptyArray()), null, null),
        )
        val inPageQuoteReply = tdMessage(
            id = 101L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageText(TdApi.FormattedText("Agreed on that part", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 100L
                this.quote = TdApi.TextQuote(TdApi.FormattedText("in-page message", emptyArray()), 5, true)
            }
        }
        val outOfPageQuoteReply = tdMessage(
            id = 102L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_300,
            content = TdApi.MessageText(TdApi.FormattedText("Commenting on snippet", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 50L
                this.quote = TdApi.TextQuote(TdApi.FormattedText("older message", emptyArray()), 5, true)
            }
        }
        val outOfPageFullReply = tdMessage(
            id = 103L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_400,
            content = TdApi.MessageText(TdApi.FormattedText("Commenting on whole msg", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 50L
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(4, arrayOf(outOfPageFullReply, outOfPageQuoteReply, inPageQuoteReply, inPageTarget))
        }
        fakeRaw.registerHandler<TdApi.GetRepliedMessage> { query ->
            if (query.messageId == 102L || query.messageId == 103L) {
                outOfPageTarget
            } else {
                TdApi.Error(404, "Not found")
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(listOf(100L, 101L, 102L, 103L), messages.map { it.id })

        assertEquals(
            TelegramReplyPreview(
                messageId = 100L,
                senderName = "Bob",
                snippet = "in-page message",
            ),
            messages[1].replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(
                messageId = 50L,
                senderName = "Alice",
                snippet = "older message",
            ),
            messages[2].replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(
                messageId = 50L,
                senderName = "Alice",
                snippet = "Full older message with extra words",
            ),
            messages[3].replyPreview,
        )
        // Deduplicated by replyId=50L within the batch
        assertEquals(1, fakeRaw.queriesOfType<TdApi.GetRepliedMessage>().size)
    }

    @Test
    fun getChatMessagesCachesReplyPreviewsAcrossSubsequentCalls() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val chatId = -100424L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(424L, false), title = "Team")))

        val olderTarget = tdMessage(
            id = 55L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_699_990_000,
            content = TdApi.MessageText(TdApi.FormattedText("Cached base snippet", emptyArray()), null, null),
        )
        val replyMsg = tdMessage(
            id = 102L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_300,
            content = TdApi.MessageText(TdApi.FormattedText("First load", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = 55L
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(1, arrayOf(replyMsg))
        }
        fakeRaw.registerHandler<TdApi.GetRepliedMessage> { olderTarget }

        val firstLoad = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(1, fakeRaw.queriesOfType<TdApi.GetRepliedMessage>().size)
        assertEquals("Cached base snippet", firstLoad.single().replyPreview?.snippet)

        fakeRaw.clearSentQueries()
        val secondLoad = client.getChatMessages(chatId = chatId, limit = 20)
        assertTrue(fakeRaw.queriesOfType<TdApi.GetRepliedMessage>().isEmpty())
        assertEquals(
            TelegramReplyPreview(
                messageId = 55L,
                senderName = "Alice",
                snippet = "Cached base snippet",
            ),
            secondLoad.single().replyPreview,
        )
    }

    @Test
    fun getChatMessagesExtractsEmojiReactionsAndIgnoresNonEmojiOrZeroCount() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 403L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId))))

        val msgWithReactions = tdMessage(
            id = 200L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
        ).apply {
            interactionInfo = TdApi.MessageInteractionInfo().apply {
                reactions = TdApi.MessageReactions().apply {
                    reactions = arrayOf(
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("👍")
                            totalCount = 4
                            isChosen = true
                        },
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("🔥")
                            totalCount = 2
                            isChosen = false
                        },
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeCustomEmoji(999_888L)
                            totalCount = 5
                            isChosen = false
                        },
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("😂")
                            totalCount = 0
                            isChosen = false
                        },
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("")
                            totalCount = 1
                            isChosen = false
                        },
                    )
                }
            }
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(1, arrayOf(msgWithReactions))
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 10)
        assertEquals(1, messages.size)
        assertEquals(
            listOf(
                TelegramReactionCount(emoji = "👍", count = 4, isChosen = true),
                TelegramReactionCount(emoji = "🔥", count = 2, isChosen = false),
                TelegramReactionCount(emoji = "✨", count = 5, isChosen = false),
            ),
            messages.single().reactions,
        )
    }

    @Test
    fun downloadFileReturnsLocalPathOnSuccessAndNullOn404OrInvalidFileId() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        assertNull(client.downloadFile(0))
        assertNull(client.downloadFile(-5))
        assertTrue(fakeRaw.queriesOfType<TdApi.DownloadFile>().isEmpty())

        fakeRaw.registerHandler<TdApi.DownloadFile> { query ->
            when (query.fileId) {
                77 -> tdFile(id = 77, localPath = "/data/tdlib/photo_77.jpg", isDownloadingCompleted = true)
                404 -> TdApi.Error(404, "FILE_NOT_FOUND")
                else -> TdApi.Error(500, "IO_ERROR")
            }
        }

        val downloadedPath = client.downloadFile(77)
        assertEquals("/data/tdlib/photo_77.jpg", downloadedPath)
        val downloadQuery = fakeRaw.queriesOfType<TdApi.DownloadFile>().single()
        assertEquals(77, downloadQuery.fileId)
        assertEquals(16, downloadQuery.priority)
        assertEquals(0L, downloadQuery.offset)
        assertEquals(0L, downloadQuery.limit)
        assertTrue(downloadQuery.synchronous)

        assertNull(client.downloadFile(404))

        val error = runCatching { client.downloadFile(500) }.exceptionOrNull()
        assertTrue(error is TdLibException)
        assertEquals(500, (error as TdLibException).code)
    }

    @Test
    fun sendTextMessageSendsInputMessageReplyToMessageWhenProvidedAndNullWhenOmitted() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputText = query.inputMessageContent as TdApi.InputMessageText
            val replyId = (query.replyTo as? TdApi.InputMessageReplyToMessage)?.messageId ?: 0L
            tdMessage(
                id = 900L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_800,
                isOutgoing = true,
                content = TdApi.MessageText(inputText.text, null, null),
            ).apply {
                if (replyId > 0L) {
                    replyTo = TdApi.MessageReplyToMessage().apply {
                        this.chatId = query.chatId
                        this.messageId = replyId
                    }
                }
            }
        }

        val replyResult = client.sendTextMessage(chatId = 200L, text = "Replying now", replyToMessageId = 42L)
        val replyQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertTrue(replyQuery.replyTo is TdApi.InputMessageReplyToMessage)
        val replyTo = replyQuery.replyTo as TdApi.InputMessageReplyToMessage
        assertEquals(42L, replyTo.messageId)
        assertNull(replyTo.quote)
        assertEquals(0, replyTo.checklistTaskId)
        assertEquals(42L, replyResult.replyToMessageId)

        val plainResult = client.sendTextMessage(chatId = 200L, text = "No reply")
        val plainQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertNull(plainQuery.replyTo)
        assertNull(plainResult.replyToMessageId)
    }

    @Test
    fun sendPhotoMessageSendsInputMessagePhotoWithOptionalCaptionAndReplyTo() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputPhoto = query.inputMessageContent as TdApi.InputMessagePhoto
            tdMessage(
                id = 910L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_850,
                isOutgoing = true,
                content = TdApi.MessagePhoto().apply {
                    caption = inputPhoto.caption
                    photo = TdApi.Photo().apply {
                        sizes = arrayOf(
                            tdPhotoSize(
                                type = "x",
                                file = tdFile(
                                    id = 55,
                                    localPath = (inputPhoto.photo as TdApi.InputFileLocal).path,
                                    isDownloadingCompleted = true,
                                ),
                                width = 640,
                                height = 480,
                            ),
                        )
                    }
                },
            ).apply {
                val replyId = (query.replyTo as? TdApi.InputMessageReplyToMessage)?.messageId ?: 0L
                if (replyId > 0L) {
                    replyTo = TdApi.MessageReplyToMessage().apply {
                        this.chatId = query.chatId
                        this.messageId = replyId
                    }
                }
            }
        }

        val withCaptionAndReply = client.sendPhotoMessage(
            chatId = 200L,
            localFilePath = "/tmp/pic.jpg",
            caption = "Look at this",
            replyToMessageId = 77L,
        )

        val firstQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertEquals(200L, firstQuery.chatId)
        assertTrue(firstQuery.replyTo is TdApi.InputMessageReplyToMessage)
        assertEquals(77L, (firstQuery.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        assertTrue(firstQuery.inputMessageContent is TdApi.InputMessagePhoto)
        val firstPhoto = firstQuery.inputMessageContent as TdApi.InputMessagePhoto
        assertTrue(firstPhoto.photo is TdApi.InputFileLocal)
        assertEquals("/tmp/pic.jpg", (firstPhoto.photo as TdApi.InputFileLocal).path)
        assertEquals("Look at this", firstPhoto.caption.text)
        assertNull(firstPhoto.caption.entities)

        assertEquals("Look at this", withCaptionAndReply.text)
        assertEquals(77L, withCaptionAndReply.replyToMessageId)
        assertEquals(TelegramMediaKind.PHOTO, withCaptionAndReply.media?.kind)
        assertEquals("/tmp/pic.jpg", withCaptionAndReply.media?.localPath)

        val withoutCaptionOrReply = client.sendPhotoMessage(
            chatId = 200L,
            localFilePath = "/tmp/pic2.jpg",
        )
        val secondQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertNull(secondQuery.replyTo)
        val secondPhoto = secondQuery.inputMessageContent as TdApi.InputMessagePhoto
        assertEquals("/tmp/pic2.jpg", (secondPhoto.photo as TdApi.InputFileLocal).path)
        assertNull(secondPhoto.caption)
        assertEquals("[Media]", withoutCaptionOrReply.text)
        assertNull(withoutCaptionOrReply.replyToMessageId)
    }

    @Test
    fun sendPhotoAlbumSendsAlbumForMultiplePhotosDelegatesForSingleHandlesEmptyAndChunksOverTen() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessageAlbum> { query ->
            val msgs = Array(query.inputMessageContents.size) { idx ->
                val inputPhoto = query.inputMessageContents[idx] as TdApi.InputMessagePhoto
                tdMessage(
                    id = 920L + idx,
                    chatId = query.chatId,
                    senderUserId = 1001L,
                    date = 1_700_000_860 + idx,
                    isOutgoing = true,
                    content = TdApi.MessagePhoto().apply {
                        caption = inputPhoto.caption
                    },
                )
            }
            TdApi.Messages(msgs.size, msgs)
        }
        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputPhoto = query.inputMessageContent as TdApi.InputMessagePhoto
            tdMessage(
                id = 915L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_855,
                isOutgoing = true,
                content = TdApi.MessagePhoto().apply {
                    caption = inputPhoto.caption
                },
            )
        }

        // 1. Empty list returns failure without sending anything
        fakeRaw.clearSentQueries()
        val emptyResult = client.sendPhotoAlbum(chatId = 200L, filePaths = emptyList())
        assertTrue(emptyResult.isFailure)
        assertTrue(emptyResult.exceptionOrNull() is IllegalArgumentException)
        assertTrue(fakeRaw.queriesOfType<TdApi.SendMessageAlbum>().isEmpty())
        assertTrue(fakeRaw.queriesOfType<TdApi.SendMessage>().isEmpty())

        // 2. Single photo delegates to sendPhotoMessage (SendMessage, not SendMessageAlbum)
        fakeRaw.clearSentQueries()
        val singleResult = client.sendPhotoAlbum(
            chatId = 200L,
            filePaths = listOf("/tmp/single.jpg"),
            caption = "Solo shot",
            replyToMessageId = 44L,
        )
        assertTrue(singleResult.isSuccess)
        assertTrue(fakeRaw.queriesOfType<TdApi.SendMessageAlbum>().isEmpty())
        val singleQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().single()
        assertEquals(200L, singleQuery.chatId)
        assertEquals(44L, (singleQuery.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        val singlePhoto = singleQuery.inputMessageContent as TdApi.InputMessagePhoto
        assertEquals("/tmp/single.jpg", (singlePhoto.photo as TdApi.InputFileLocal).path)
        assertEquals("Solo shot", singlePhoto.caption.text)

        // 3. Multiple photos (3) sends single SendMessageAlbum with caption on first item only
        fakeRaw.clearSentQueries()
        val albumResult = client.sendPhotoAlbum(
            chatId = 200L,
            filePaths = listOf("/tmp/a.jpg", "/tmp/b.jpg", "/tmp/c.jpg"),
            caption = "Trip album",
            replyToMessageId = 88L,
        )
        assertTrue(albumResult.isSuccess)
        assertTrue(fakeRaw.queriesOfType<TdApi.SendMessage>().isEmpty())
        val albumQuery = fakeRaw.queriesOfType<TdApi.SendMessageAlbum>().single()
        assertEquals(200L, albumQuery.chatId)
        assertNull(albumQuery.topicId)
        assertEquals(88L, (albumQuery.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        assertNull(albumQuery.options)
        assertEquals(3, albumQuery.inputMessageContents.size)
        val item0 = albumQuery.inputMessageContents[0] as TdApi.InputMessagePhoto
        val item1 = albumQuery.inputMessageContents[1] as TdApi.InputMessagePhoto
        val item2 = albumQuery.inputMessageContents[2] as TdApi.InputMessagePhoto
        assertEquals("/tmp/a.jpg", (item0.photo as TdApi.InputFileLocal).path)
        assertEquals("/tmp/b.jpg", (item1.photo as TdApi.InputFileLocal).path)
        assertEquals("/tmp/c.jpg", (item2.photo as TdApi.InputFileLocal).path)
        assertEquals("Trip album", item0.caption.text)
        assertNull(item1.caption)
        assertNull(item2.caption)

        // 4. >10 photos (13) chunks into batches of 10 and 3, caption & replyTo only on first photo of first batch
        fakeRaw.clearSentQueries()
        val paths13 = (1..13).map { "/tmp/photo_$it.jpg" }
        val chunkedResult = client.sendPhotoAlbum(
            chatId = 200L,
            filePaths = paths13,
            caption = "Big album",
            replyToMessageId = 99L,
        )
        assertTrue(chunkedResult.isSuccess)
        val albumQueries = fakeRaw.queriesOfType<TdApi.SendMessageAlbum>()
        assertEquals(2, albumQueries.size)
        assertEquals(10, albumQueries[0].inputMessageContents.size)
        assertEquals(3, albumQueries[1].inputMessageContents.size)
        assertEquals(99L, (albumQueries[0].replyTo as TdApi.InputMessageReplyToMessage).messageId)
        assertNull(albumQueries[1].replyTo)
        assertEquals("Big album", (albumQueries[0].inputMessageContents[0] as TdApi.InputMessagePhoto).caption.text)
        for (i in 1 until 10) {
            assertNull((albumQueries[0].inputMessageContents[i] as TdApi.InputMessagePhoto).caption)
        }
        for (i in 0 until 3) {
            assertNull((albumQueries[1].inputMessageContents[i] as TdApi.InputMessagePhoto).caption)
        }

        // 5. Chunk failure returns failure and aborts remaining chunks
        fakeRaw.clearSentQueries()
        fakeRaw.registerHandler<TdApi.SendMessageAlbum> { TdApi.Error(400, "ALBUM_FAILED") }
        val failResult = client.sendPhotoAlbum(chatId = 200L, filePaths = paths13, caption = "Fail")
        assertTrue(failResult.isFailure)
        assertEquals(1, fakeRaw.queriesOfType<TdApi.SendMessageAlbum>().size)
    }

    @Test
    fun sendDocumentSendsInputMessageDocumentWithCaptionAndReplyTo() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputDoc = query.inputMessageContent as TdApi.InputMessageDocument
            tdMessage(
                id = 911L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_860,
                isOutgoing = true,
                content = TdApi.MessageDocument(
                    TdApi.Document(
                        "signalguard-v1.5.0.apk",
                        "application/vnd.android.package-archive",
                        null,
                        null,
                        tdFile(
                            id = 56,
                            localPath = (inputDoc.document as TdApi.InputFileLocal).path,
                            isDownloadingCompleted = true,
                        ),
                    ),
                    inputDoc.caption,
                ),
            )
        }

        val withCaptionAndReply = client.sendDocument(
            chatId = 200L,
            filePath = "/tmp/signalguard-v1.5.0.apk",
            caption = "New release build",
            replyToMessageId = 77L,
        )
        assertTrue(withCaptionAndReply)

        val firstQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertEquals(200L, firstQuery.chatId)
        assertNull(firstQuery.topicId)
        assertTrue(firstQuery.replyTo is TdApi.InputMessageReplyToMessage)
        assertEquals(77L, (firstQuery.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        assertTrue(firstQuery.inputMessageContent is TdApi.InputMessageDocument)
        val firstDoc = firstQuery.inputMessageContent as TdApi.InputMessageDocument
        assertTrue(firstDoc.document is TdApi.InputFileLocal)
        assertEquals("/tmp/signalguard-v1.5.0.apk", (firstDoc.document as TdApi.InputFileLocal).path)
        assertFalse(firstDoc.disableContentTypeDetection)
        assertEquals("New release build", firstDoc.caption.text)
        assertEquals(0, firstDoc.caption.entities.size)

        val withoutCaptionOrReply = client.sendDocument(
            chatId = 200L,
            filePath = "/tmp/report.pdf",
        )
        assertTrue(withoutCaptionOrReply)

        val secondQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().last()
        assertNull(secondQuery.replyTo)
        val secondDoc = secondQuery.inputMessageContent as TdApi.InputMessageDocument
        assertEquals("/tmp/report.pdf", (secondDoc.document as TdApi.InputFileLocal).path)
        assertEquals("", secondDoc.caption.text)

        fakeRaw.clearSentQueries()
        assertFalse(client.sendDocument(chatId = 200L, filePath = "  "))
        assertTrue(fakeRaw.queriesOfType<TdApi.SendMessage>().isEmpty())

        fakeRaw.registerHandler<TdApi.SendMessage> { TdApi.Error(400, "FILE_NOT_FOUND") }
        assertFalse(client.sendDocument(chatId = 200L, filePath = "/tmp/missing.apk"))
    }

    @Test
    fun toggleReactionSendsAddOrRemoveAndEmitsChatIdOnChatUpdates() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.AddMessageReaction> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.RemoveMessageReaction> { TdApi.Ok() }

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        client.toggleReaction(chatId = 555L, messageId = 10L, emoji = "❤️", currentlyChosen = false)
        val addQuery = fakeRaw.queriesOfType<TdApi.AddMessageReaction>().single()
        assertEquals(555L, addQuery.chatId)
        assertEquals(10L, addQuery.messageId)
        assertEquals("❤", (addQuery.reactionType as TdApi.ReactionTypeEmoji).emoji)
        assertFalse(addQuery.isBig)
        assertFalse(addQuery.updateRecentReactions)

        client.toggleReaction(chatId = 555L, messageId = 10L, emoji = "❤️", currentlyChosen = true)
        val removeQuery = fakeRaw.queriesOfType<TdApi.RemoveMessageReaction>().single()
        assertEquals(555L, removeQuery.chatId)
        assertEquals(10L, removeQuery.messageId)
        assertEquals("❤", (removeQuery.reactionType as TdApi.ReactionTypeEmoji).emoji)

        advanceUntilIdle()
        assertEquals(listOf(555L, 555L), emittedChatIds)

        collectJob.cancel()
    }

    @Test
    fun normalizeTelegramReactionEmojiStripsVariationSelectorAndTrims() {
        assertEquals("❤", normalizeTelegramReactionEmoji("❤️"))
        assertEquals("❤", normalizeTelegramReactionEmoji("❤"))
        assertEquals("👍", normalizeTelegramReactionEmoji("👍"))
        assertEquals("🔥", normalizeTelegramReactionEmoji("  🔥  "))
        assertEquals("❤‍🔥", normalizeTelegramReactionEmoji("❤️‍🔥"))
    }

    @Test
    fun getAvailableReactionsExtractsTopAndPopularFreeEmojiReactionsAndFallsBackOnEmptyOrError() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.GetMessageAvailableReactions> { query ->
            assertEquals(555L, query.chatId)
            assertEquals(10L, query.messageId)
            assertEquals(10, query.rowSize)
            TdApi.AvailableReactions().apply {
                topReactions = arrayOf(
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("❤"), false),
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("👍"), false),
                    TdApi.AvailableReaction(TdApi.ReactionTypeCustomEmoji(12345L), false),
                )
                popularReactions = arrayOf(
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("👍"), false), // duplicate
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("🔥"), false),
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("🦄"), true), // needsPremium
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji(""), false),
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("🎉"), false),
                )
            }
        }

        val extracted = client.getAvailableReactions(chatId = 555L, messageId = 10L)
        assertEquals(listOf("❤", "👍", "🔥", "🎉"), extracted)

        // Empty server response falls back to verified free defaults
        fakeRaw.registerHandler<TdApi.GetMessageAvailableReactions> {
            TdApi.AvailableReactions().apply {
                topReactions = emptyArray()
                popularReactions = arrayOf(
                    TdApi.AvailableReaction(TdApi.ReactionTypeEmoji("🦄"), true),
                )
            }
        }
        assertEquals(
            TelegramClient.DEFAULT_TELEGRAM_REACTIONS,
            client.getAvailableReactions(chatId = 555L, messageId = 11L),
        )

        // TDLib error falls back cleanly without throwing
        fakeRaw.registerHandler<TdApi.GetMessageAvailableReactions> {
            TdApi.Error(400, "MESSAGE_ID_INVALID")
        }
        assertEquals(
            TelegramClient.DEFAULT_TELEGRAM_REACTIONS,
            client.getAvailableReactions(chatId = 555L, messageId = 12L),
        )
    }

    @Test
    fun updateMessageInteractionInfoEmitsChatIdOnChatUpdates() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ 777L,
                /* messageId = */ 88L,
                /* interactionInfo = */ TdApi.MessageInteractionInfo(),
            ),
        )
        advanceUntilIdle()

        assertEquals(listOf(777L), emittedChatIds)
        collectJob.cancel()
    }

    @Test
    fun getMessageAddedReactionsResolvesUsersChatsDownloadsAvatarsAndSortsMostRecent() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(
            id = 201L,
            firstName = "Alice",
            lastName = "Smith",
            editableUsername = "alice_s",
        ).apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 701, localPath = "/cache/alice.jpg", isDownloadingCompleted = true)
            }
        }
        val bob = tdUser(
            id = 202L,
            firstName = "Bob",
            lastName = "",
            editableUsername = "bob_b",
        ).apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 702, localPath = "", isDownloadingCompleted = false)
            }
        }
        val channelChat = tdChat(
            id = -100999L,
            type = TdApi.ChatTypeSupergroup(999L, true),
            title = "News Channel",
        ).apply {
            photo = TdApi.ChatPhotoInfo().apply {
                small = tdFile(id = 703, localPath = "/cache/news.jpg", isDownloadingCompleted = true)
            }
        }

        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                201L -> alice
                202L -> bob
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            if (query.chatId == -100999L) channelChat else TdApi.Error(404, "Not found")
        }
        fakeRaw.registerHandler<TdApi.DownloadFile> { query ->
            if (query.fileId == 702) {
                tdFile(id = 702, localPath = "/cache/bob_downloaded.jpg", isDownloadingCompleted = true)
            } else {
                TdApi.Error(404, "File not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetMessageAddedReactions> { query ->
            assertEquals(-100555L, query.chatId)
            assertEquals(42L, query.messageId)
            assertNull(query.reactionType)
            assertEquals("", query.offset)
            assertEquals(50, query.limit)
            TdApi.AddedReactions(
                4,
                arrayOf(
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeEmoji("👍"),
                        TdApi.MessageSenderUser(201L),
                        false,
                        1_700_000_100,
                    ),
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeEmoji("🔥"),
                        TdApi.MessageSenderUser(202L),
                        false,
                        1_700_000_300,
                    ),
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeEmoji("❤"),
                        TdApi.MessageSenderChat(-100999L),
                        false,
                        1_700_000_200,
                    ),
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeCustomEmoji(99999L),
                        TdApi.MessageSenderUser(201L),
                        false,
                        1_700_000_400,
                    ),
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeEmoji("  "),
                        TdApi.MessageSenderUser(201L),
                        false,
                        1_700_000_500,
                    ),
                ),
                "",
            )
        }

        val reactors = client.getMessageAddedReactions(chatId = -100555L, messageId = 42L)
        assertEquals(
            listOf(
                TelegramMessageReactor(
                    userId = 202L,
                    displayName = "Bob",
                    username = "bob_b",
                    avatarLocalPath = "/cache/bob_downloaded.jpg",
                    emoji = "🔥",
                    reactedAtEpochSec = 1_700_000_300L,
                ),
                TelegramMessageReactor(
                    userId = -100999L,
                    displayName = "News Channel",
                    username = null,
                    avatarLocalPath = "/cache/news.jpg",
                    emoji = "❤",
                    reactedAtEpochSec = 1_700_000_200L,
                ),
                TelegramMessageReactor(
                    userId = 201L,
                    displayName = "Alice Smith",
                    username = "alice_s",
                    avatarLocalPath = "/cache/alice.jpg",
                    emoji = "👍",
                    reactedAtEpochSec = 1_700_000_100L,
                ),
            ),
            reactors,
        )
        assertEquals(listOf(702), fakeRaw.queriesOfType<TdApi.DownloadFile>().map { it.fileId })
    }

    @Test
    fun getMessageAddedReactionsNormalizesEmojiFilterAndPassesLimit() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 201L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetMessageAddedReactions> { query ->
            assertEquals(555L, query.chatId)
            assertEquals(99L, query.messageId)
            assertEquals("❤", (query.reactionType as TdApi.ReactionTypeEmoji).emoji)
            assertEquals("", query.offset)
            assertEquals(20, query.limit)
            TdApi.AddedReactions(
                1,
                arrayOf(
                    TdApi.AddedReaction(
                        TdApi.ReactionTypeEmoji("❤"),
                        TdApi.MessageSenderUser(201L),
                        false,
                        1_700_000_999,
                    ),
                ),
                "",
            )
        }

        val reactors = client.getMessageAddedReactions(
            chatId = 555L,
            messageId = 99L,
            emoji = "❤️",
            limit = 20,
        )
        assertEquals(1, reactors.size)
        assertEquals("Alice", reactors.single().displayName)
        assertEquals("❤", reactors.single().emoji)
    }

    // -------------------------------------------------------------------------
    // Pagination, Caching, Avatars, Link Previews, & Mutations (T-1903)
    // -------------------------------------------------------------------------

    @Test
    fun getChatsPopulatesCachedChatsWithMuteAndAvatarAndClearsOnClose() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val mutedChat = tdChat(
            id = 501L,
            type = TdApi.ChatTypePrivate(501L),
            title = "Muted Alice",
            lastMessage = tdMessage(id = 10L, chatId = 501L, senderUserId = 501L, date = 1_700_000_200),
        ).apply {
            notificationSettings = TdApi.ChatNotificationSettings().apply {
                muteFor = Int.MAX_VALUE
            }
            photo = TdApi.ChatPhotoInfo().apply {
                small = tdFile(id = 81, localPath = "/cache/alice.jpg", isDownloadingCompleted = true)
            }
        }
        val unmutedChat = tdChat(
            id = 502L,
            type = TdApi.ChatTypePrivate(502L),
            title = "Bob",
            lastMessage = tdMessage(id = 11L, chatId = 502L, senderUserId = 502L, date = 1_700_000_100),
        ).apply {
            notificationSettings = TdApi.ChatNotificationSettings().apply {
                muteFor = 0
            }
            photo = TdApi.ChatPhotoInfo().apply {
                small = tdFile(id = 82, localPath = "/cache/bob_part.jpg", isDownloadingCompleted = false)
            }
        }

        fakeRaw.registerHandler<TdApi.GetChats> { TdApi.Chats(2, longArrayOf(502L, 501L)) }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                501L -> mutedChat
                502L -> unmutedChat
                else -> TdApi.Error(404, "Not found")
            }
        }

        val chats = client.getChats(limit = 20)
        assertEquals(listOf(501L, 502L), chats.map { it.chatId })
        assertEquals(chats, client.cachedChats.value)

        assertTrue(chats[0].isMuted)
        assertEquals(81, chats[0].avatarFileId)
        assertEquals("/cache/alice.jpg", chats[0].avatarLocalPath)

        assertFalse(chats[1].isMuted)
        assertEquals(82, chats[1].avatarFileId)
        assertNull(chats[1].avatarLocalPath)

        fakeRaw.registerHandler<TdApi.Close> { TdApi.Ok() }
        client.close()
        assertTrue(client.cachedChats.value.isEmpty())
    }

    @Test
    fun getChatMessagesPaginatesMultiBatchPopulatesAvatarsLinkPreviewsAndPermissions() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 91, localPath = "/cache/alice_avatar.jpg", isDownloadingCompleted = true)
            }
        }
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 600L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val msg3 = tdMessage(
            id = 30L,
            chatId = chatId,
            senderUserId = 1001L,
            date = 1_700_000_300,
            isOutgoing = true,
            content = TdApi.MessageText(
                TdApi.FormattedText("Watch https://youtu.be/abc", emptyArray()),
                TdApi.LinkPreview().apply {
                    url = "https://youtu.be/abc"
                    siteName = "YouTube"
                    title = "Demo Video"
                    description = TdApi.FormattedText("Video desc", emptyArray())
                    type = TdApi.LinkPreviewTypeArticle().apply {
                        photo = TdApi.Photo().apply {
                            sizes = arrayOf(
                                tdPhotoSize(
                                    type = "x",
                                    file = tdFile(id = 701, localPath = "/cache/yt.jpg", isDownloadingCompleted = true),
                                    width = 640,
                                    height = 360,
                                ),
                            )
                        }
                    }
                },
                null,
            ),
        )
        val msg2 = tdMessage(
            id = 20L,
            chatId = chatId,
            senderUserId = 302L,
            date = 1_700_000_200,
            isOutgoing = false,
            content = TdApi.MessageText(TdApi.FormattedText("Middle", emptyArray()), null, null),
        )
        val msg1 = tdMessage(
            id = 10L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            isOutgoing = false,
            content = TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Oldest photo", emptyArray())
            },
        )

        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                301L -> alice
                302L -> bob
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                0L -> TdApi.Messages(1, arrayOf(msg3))
                30L -> TdApi.Messages(1, arrayOf(msg2))
                20L -> TdApi.Messages(1, arrayOf(msg1))
                else -> TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 10)
        assertEquals(listOf(10L, 20L, 30L), messages.map { it.id })

        // Oldest (incoming photo from Alice with cached avatar)
        assertEquals(91, messages[0].senderAvatarFileId)
        assertEquals("/cache/alice_avatar.jpg", messages[0].senderAvatarLocalPath)
        assertFalse(messages[0].canBeEdited)
        assertFalse(messages[0].canBeDeletedForAll)

        // Middle (incoming text from Bob, pre-fetched in parallel)
        assertEquals("Bob", messages[1].senderName)
        assertNull(messages[1].senderAvatarFileId)
        assertFalse(messages[1].canBeEdited)
        assertFalse(messages[1].canBeDeletedForAll)

        // Newest (outgoing text with YouTube link preview)
        assertTrue(messages[2].canBeEdited)
        assertTrue(messages[2].canBeDeletedForAll)
        val lp = messages[2].linkPreview!!
        assertEquals("https://youtu.be/abc", lp.url)
        assertEquals("YouTube", lp.siteName)
        assertEquals("Demo Video", lp.title)
        assertEquals("Video desc", lp.description)
        assertEquals(701, lp.thumbnailFileId)
        assertEquals("/cache/yt.jpg", lp.thumbnailLocalPath)
        assertTrue(lp.isVideo)
    }

    @Test
    fun messageAndChatMutationsSendExpectedTdQueriesAndUpdateState() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        fakeRaw.registerHandler<TdApi.DeleteMessages> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.EditMessageText> { query ->
            val inputText = query.inputMessageContent as TdApi.InputMessageText
            tdMessage(
                id = query.messageId,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_500,
                isOutgoing = true,
                content = TdApi.MessageText(inputText.text, null, null),
            )
        }
        fakeRaw.registerHandler<TdApi.ForwardMessages> { TdApi.Messages(0, emptyArray()) }
        fakeRaw.registerHandler<TdApi.SetChatNotificationSettings> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.AddChatToList> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.CreatePrivateChat> { query ->
            tdChat(id = query.userId, type = TdApi.ChatTypePrivate(query.userId), title = "Private ${query.userId}")
        }
        fakeRaw.registerHandler<TdApi.CreateNewBasicGroupChat> {
            TdApi.CreatedBasicGroupChat().apply { chatId = -999L }
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                200L -> tdChat(id = 200L, type = TdApi.ChatTypePrivate(200L), title = "Chat 200")
                -999L -> tdChat(id = -999L, type = TdApi.ChatTypeBasicGroup(999L), title = "New Group")
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChats> { TdApi.Chats(1, longArrayOf(200L)) }
        client.getChats()

        // deleteMessages empty no-op, revoke = false, and revoke = true
        client.deleteMessages(chatId = 200L, messageIds = emptyList(), revoke = true)
        assertTrue(fakeRaw.queriesOfType<TdApi.DeleteMessages>().isEmpty())
        client.deleteMessages(chatId = 200L, messageIds = listOf(10L), revoke = false)
        client.deleteMessages(chatId = 200L, messageIds = listOf(11L, 12L), revoke = true)
        val delQueries = fakeRaw.queriesOfType<TdApi.DeleteMessages>()
        assertEquals(2, delQueries.size)
        assertEquals(200L, delQueries[0].chatId)
        assertEquals(listOf(10L), delQueries[0].messageIds.toList())
        assertFalse(delQueries[0].revoke)
        assertEquals(200L, delQueries[1].chatId)
        assertEquals(listOf(11L, 12L), delQueries[1].messageIds.toList())
        assertTrue(delQueries[1].revoke)

        // editTextMessage
        val edited = client.editTextMessage(chatId = 200L, messageId = 15L, newText = "Updated text")
        val editQuery = fakeRaw.queriesOfType<TdApi.EditMessageText>().single()
        assertEquals(200L, editQuery.chatId)
        assertEquals(15L, editQuery.messageId)
        assertEquals("Updated text", (editQuery.inputMessageContent as TdApi.InputMessageText).text.text)
        assertEquals("Updated text", edited.text)
        assertTrue(edited.canBeEdited)

        // forwardMessages
        client.forwardMessages(fromChatId = 200L, toChatId = 300L, messageIds = emptyList())
        assertTrue(fakeRaw.queriesOfType<TdApi.ForwardMessages>().isEmpty())
        client.forwardMessages(fromChatId = 200L, toChatId = 300L, messageIds = listOf(15L))
        val fwdQuery = fakeRaw.queriesOfType<TdApi.ForwardMessages>().single()
        assertEquals(300L, fwdQuery.chatId)
        assertEquals(200L, fwdQuery.fromChatId)
        assertEquals(listOf(15L), fwdQuery.messageIds.toList())

        // setChatMuted updates cachedChats
        client.setChatMuted(chatId = 200L, muted = true)
        assertTrue(client.cachedChats.value.single().isMuted)
        client.setChatMuted(chatId = 200L, muted = false)
        assertFalse(client.cachedChats.value.single().isMuted)

        // setChatArchived
        client.setChatArchived(chatId = 200L, archived = true)
        client.setChatArchived(chatId = 200L, archived = false)
        val listQueries = fakeRaw.queriesOfType<TdApi.AddChatToList>()
        assertEquals(2, listQueries.size)
        assertTrue(listQueries[0].chatList is TdApi.ChatListArchive)
        assertTrue(listQueries[1].chatList is TdApi.ChatListMain)

        // createPrivateChat & createBasicGroupChat
        val priv = client.createPrivateChat(userId = 444L)
        assertEquals(444L, priv.chatId)
        assertEquals(TelegramChatKind.PRIVATE, priv.kind)
        assertEquals("Private 444", priv.title)

        val grp = client.createBasicGroupChat(userIds = listOf(444L, 555L), title = "New Group")
        assertEquals(-999L, grp.chatId)
        assertEquals(TelegramChatKind.BASIC_GROUP, grp.kind)
        assertEquals("New Group", grp.title)

        advanceUntilIdle()
        assertEquals(listOf(200L, 200L, 200L, 300L, 200L, 200L, 200L, 200L, 444L, -999L), emittedChatIds)
        collectJob.cancel()
    }

    @Test
    fun getChatMessagesReturnsAll16MessagesWhenFirstPageReturns1AndSecondPageReturns15() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 605L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val msg16 = tdMessage(
            id = 16L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_016,
            content = TdApi.MessageText(TdApi.FormattedText("Message 16", emptyArray()), null, null),
        )
        val page2Messages = (15L downTo 1L).map { idx ->
            tdMessage(
                id = idx,
                chatId = chatId,
                senderUserId = 301L,
                date = 1_700_000_000 + idx.toInt(),
                content = TdApi.MessageText(TdApi.FormattedText("Message $idx", emptyArray()), null, null),
            )
        }.toTypedArray()

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                0L -> TdApi.Messages(1, arrayOf(msg16))
                16L -> TdApi.Messages(15, page2Messages)
                else -> TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 30)

        assertEquals((1L..16L).toList(), messages.map { it.id })
        assertEquals("Message 1", messages.first().text)
        assertEquals("Message 16", messages.last().text)

        val queries = fakeRaw.queriesOfType<TdApi.GetChatHistory>()
        assertEquals(3, queries.size)
        assertEquals(0L, queries[0].fromMessageId)
        assertEquals(30, queries[0].limit)
        assertEquals(16L, queries[1].fromMessageId)
        assertEquals(29, queries[1].limit)
        assertEquals(1L, queries[2].fromMessageId)
        assertEquals(14, queries[2].limit)
    }

    @Test
    fun getChatMessagesExtractsNonVideoPhotoLinkPreviewAndIgnoresBlankUrl() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 606L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val photoLinkMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageText(
                TdApi.FormattedText("Look https://example.org/pic", emptyArray()),
                TdApi.LinkPreview().apply {
                    url = "https://example.org/pic"
                    siteName = "Example"
                    title = "Photo Page"
                    description = TdApi.FormattedText("Nice photo", emptyArray())
                    type = TdApi.LinkPreviewTypePhoto().apply {
                        photo = TdApi.Photo().apply {
                            sizes = arrayOf(
                                tdPhotoSize(
                                    type = "m",
                                    file = tdFile(id = 702, localPath = "/cache/pic_thumb.jpg", isDownloadingCompleted = true),
                                    width = 320,
                                    height = 240,
                                ),
                            )
                        }
                    }
                },
                null,
            ),
        )
        val blankUrlLinkMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageText(
                TdApi.FormattedText("Broken link", emptyArray()),
                TdApi.LinkPreview().apply {
                    url = "   "
                    title = "Ignored"
                },
                null,
            ),
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(2, arrayOf(blankUrlLinkMsg, photoLinkMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(2, messages.size)

        val preview = messages[0].linkPreview!!
        assertEquals("https://example.org/pic", preview.url)
        assertEquals("Example", preview.siteName)
        assertEquals("Photo Page", preview.title)
        assertEquals("Nice photo", preview.description)
        assertEquals(702, preview.thumbnailFileId)
        assertEquals("/cache/pic_thumb.jpg", preview.thumbnailLocalPath)
        assertFalse(preview.isVideo)

        assertNull(messages[1].linkPreview)
    }

    @Test
    fun searchChatMembersForMentionResolvesMembersFiltersByQueryAndFallsBackToPrivatePeer() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice", lastName = "Smith", editableUsername = "alice_tg")
        val noUsername = tdUser(id = 302L, firstName = "Bob", lastName = "NoHandle")
        val carol = tdUser(id = 303L, firstName = "Carol", lastName = "Dev", editableUsername = "carol_dev")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, noUsername, carol))

        fakeRaw.registerHandler<TdApi.SearchChatMembers> { query ->
            if (query.chatId == -100900L) {
                TdApi.ChatMembers(
                    3,
                    arrayOf(
                        TdApi.ChatMember().apply { memberId = TdApi.MessageSenderUser(301L) },
                        TdApi.ChatMember().apply { memberId = TdApi.MessageSenderUser(302L) },
                        TdApi.ChatMember().apply { memberId = TdApi.MessageSenderUser(303L) },
                    ),
                )
            } else {
                TdApi.Error(400, "CHAT_NOT_GROUP")
            }
        }

        val filtered = client.searchChatMembersForMention(chatId = -100900L, query = "@ali")
        assertEquals(
            listOf(
                TelegramMentionSuggestion(
                    userId = 301L,
                    username = "alice_tg",
                    displayName = "Alice Smith",
                    avatarLocalPath = null,
                ),
            ),
            filtered,
        )

        // Private chat fallback when SearchChatMembers returns error
        val privateChatId = 301L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(tdChat(id = privateChatId, type = TdApi.ChatTypePrivate(301L), title = "Alice Smith")),
        )
        val fallback = client.searchChatMembersForMention(chatId = privateChatId, query = "")
        assertEquals(1, fallback.size)
        assertEquals("alice_tg", fallback.single().username)
    }

    @Test
    fun queryInlineBotAndSendInlineQueryResultMapResultsAndHandleErrors() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SearchPublicChat> { query ->
            when (query.username) {
                "gif" -> tdChat(id = 888L, type = TdApi.ChatTypePrivate(888L), title = "GIF Bot")
                "channel_only" -> tdChat(id = -100889L, type = TdApi.ChatTypeSupergroup(889L, true), title = "Chan")
                else -> TdApi.Error(400, "USERNAME_NOT_OCCUPIED")
            }
        }
        fakeRaw.registerHandler<TdApi.GetInlineQueryResults> { query ->
            assertEquals(888L, query.botUserId)
            assertEquals(701L, query.chatId)
            assertEquals("cats", query.query)
            TdApi.InlineQueryResults(
                /* inlineQueryId = */ 55501L,
                /* button = */ null,
                /* results = */ arrayOf(
                    TdApi.InlineQueryResultAnimation().apply {
                        id = "anim_1"
                        title = "Happy Cat"
                        animation = TdApi.Animation().apply {
                            thumbnail = TdApi.Thumbnail().apply {
                                file = tdFile(id = 901, localPath = "/cache/cat.jpg", isDownloadingCompleted = true)
                            }
                        }
                    },
                    TdApi.InlineQueryResultArticle().apply {
                        id = "art_1"
                        title = "Cat Facts"
                        description = "Daily facts"
                    },
                    TdApi.InlineQueryResultArticle().apply {
                        id = "" // blank id ignored
                        title = "Ignored"
                    },
                ),
                /* nextOffset = */ "",
            )
        }

        val results = client.queryInlineBot(chatId = 701L, botUsername = "@gif", query = "cats")
        assertEquals(2, results.size)
        assertEquals("anim_1", results[0].id)
        assertEquals("animation", results[0].type)
        assertEquals(55501L, results[0].queryId)
        assertEquals(901, results[0].thumbnailFileId)
        assertEquals("/cache/cat.jpg", results[0].thumbnailLocalPath)
        assertEquals("art_1", results[1].id)
        assertEquals("article", results[1].type)
        assertEquals("Daily facts", results[1].description)

        // Blank username or non-private chat returns emptyList
        assertTrue(client.queryInlineBot(chatId = 701L, botUsername = "   ", query = "cats").isEmpty())
        assertTrue(client.queryInlineBot(chatId = 701L, botUsername = "channel_only", query = "cats").isEmpty())
        assertTrue(client.queryInlineBot(chatId = 701L, botUsername = "missing", query = "cats").isEmpty())

        // sendInlineQueryResult short-circuits blank resultId, sends query, and handles TDLib error
        assertFalse(client.sendInlineQueryResult(chatId = 701L, queryId = 55501L, resultId = " "))

        fakeRaw.registerHandler<TdApi.SendInlineQueryResultMessage> { query ->
            assertEquals(701L, query.chatId)
            assertEquals(55501L, query.queryId)
            assertEquals("anim_1", query.resultId)
            assertEquals(42L, (query.replyTo as TdApi.InputMessageReplyToMessage).messageId)
            tdMessage(id = 999L, chatId = 701L, senderUserId = 1001L, isOutgoing = true)
        }
        assertTrue(
            client.sendInlineQueryResult(
                chatId = 701L,
                queryId = 55501L,
                resultId = "anim_1",
                replyToMessageId = 42L,
            ),
        )

        fakeRaw.registerHandler<TdApi.SendInlineQueryResultMessage> {
            TdApi.Error(400, "QUERY_ID_INVALID")
        }
        assertFalse(client.sendInlineQueryResult(chatId = 701L, queryId = 55501L, resultId = "anim_1"))
    }

    @Test
    fun messageAnimationMapsDimensionsThumbnailFileAndCaption() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 607L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val downloadedGifMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageAnimation().apply {
                animation = TdApi.Animation().apply {
                    width = 480
                    height = 270
                    duration = 3
                    mimeType = "video/mp4"
                    fileName = "funny.mp4"
                    animation = tdFile(
                        id = 3001,
                        localPath = "/cache/funny.mp4",
                        isDownloadingCompleted = true,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        format = TdApi.ThumbnailFormatJpeg()
                        width = 320
                        height = 180
                        file = tdFile(
                            id = 3002,
                            localPath = "/cache/funny_thumb.jpg",
                            isDownloadingCompleted = true,
                        )
                    }
                }
                caption = TdApi.FormattedText("Look at this GIF", emptyArray())
            },
        )
        val pendingGifMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageAnimation().apply {
                animation = TdApi.Animation().apply {
                    width = 320
                    height = 320
                    animation = tdFile(
                        id = 3003,
                        localPath = "/cache/pending.mp4",
                        isDownloadingCompleted = false,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 3004,
                            localPath = "",
                            isDownloadingCompleted = false,
                        )
                    }
                }
                caption = null
            },
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(2, arrayOf(pendingGifMsg, downloadedGifMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(2, messages.size)

        val first = messages[0]
        assertEquals("Look at this GIF", first.text)
        val firstMedia = first.media!!
        assertEquals(TelegramMediaKind.ANIMATION, firstMedia.kind)
        assertEquals(3001, firstMedia.fileId)
        assertEquals("/cache/funny.mp4", firstMedia.localPath)
        assertEquals(3002, firstMedia.thumbnailFileId)
        assertEquals("/cache/funny_thumb.jpg", firstMedia.thumbnailLocalPath)
        assertEquals(480, firstMedia.width)
        assertEquals(270, firstMedia.height)
        assertEquals(3, firstMedia.durationSec)
        assertEquals("video/mp4", firstMedia.mimeType)
        assertEquals("funny.mp4", firstMedia.fileName)

        val second = messages[1]
        assertEquals("[Media]", second.text)
        val secondMedia = second.media!!
        assertEquals(TelegramMediaKind.ANIMATION, secondMedia.kind)
        assertEquals(3003, secondMedia.fileId)
        assertNull(secondMedia.localPath)
        assertEquals(3004, secondMedia.thumbnailFileId)
        assertNull(secondMedia.thumbnailLocalPath)
        assertEquals(320, secondMedia.width)
        assertEquals(320, secondMedia.height)
    }

    @Test
    fun inlineQueryResultAnimationMapsMpeg4StaticAndNullThumbnailFallback() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SearchPublicChat> {
            tdChat(id = 888L, type = TdApi.ChatTypePrivate(888L), title = "GIF Bot")
        }
        fakeRaw.registerHandler<TdApi.GetInlineQueryResults> {
            TdApi.InlineQueryResults(
                /* inlineQueryId = */ 99100L,
                /* button = */ null,
                /* results = */ arrayOf(
                    TdApi.InlineQueryResultAnimation().apply {
                        id = "mpeg4_thumb"
                        title = "MP4 Preview"
                        animation = TdApi.Animation().apply {
                            thumbnail = TdApi.Thumbnail().apply {
                                format = TdApi.ThumbnailFormatMpeg4()
                                file = tdFile(
                                    id = 4001,
                                    localPath = "/cache/thumb_preview.mp4",
                                    isDownloadingCompleted = true,
                                )
                            }
                            animation = tdFile(
                                id = 4002,
                                localPath = "/cache/full_anim.mp4",
                                isDownloadingCompleted = true,
                            )
                        }
                    },
                    TdApi.InlineQueryResultAnimation().apply {
                        id = "jpeg_thumb"
                        title = "JPEG Preview"
                        animation = TdApi.Animation().apply {
                            thumbnail = TdApi.Thumbnail().apply {
                                format = TdApi.ThumbnailFormatJpeg()
                                file = tdFile(
                                    id = 4003,
                                    localPath = "/cache/thumb.jpg",
                                    isDownloadingCompleted = true,
                                )
                            }
                            animation = tdFile(
                                id = 4004,
                                localPath = "",
                                isDownloadingCompleted = false,
                            )
                        }
                    },
                    TdApi.InlineQueryResultAnimation().apply {
                        id = "null_thumb"
                        title = "No Thumb"
                        animation = TdApi.Animation().apply {
                            thumbnail = null
                            animation = tdFile(
                                id = 4005,
                                localPath = "/cache/no_thumb.mp4",
                                isDownloadingCompleted = true,
                            )
                        }
                    },
                ),
                /* nextOffset = */ "",
            )
        }

        val results = client.queryInlineBot(chatId = 701L, botUsername = "gif", query = "dance")
        assertEquals(3, results.size)

        assertEquals("mpeg4_thumb", results[0].id)
        assertEquals(4001, results[0].thumbnailFileId)
        assertEquals("/cache/thumb_preview.mp4", results[0].thumbnailLocalPath)
        assertTrue(results[0].thumbnailIsMpeg4)
        assertEquals(4002, results[0].mediaFileId)
        assertEquals("/cache/full_anim.mp4", results[0].mediaLocalPath)

        assertEquals("jpeg_thumb", results[1].id)
        assertEquals(4003, results[1].thumbnailFileId)
        assertEquals("/cache/thumb.jpg", results[1].thumbnailLocalPath)
        assertFalse(results[1].thumbnailIsMpeg4)
        assertEquals(4004, results[1].mediaFileId)
        assertNull(results[1].mediaLocalPath)

        assertEquals("null_thumb", results[2].id)
        assertNull(results[2].thumbnailFileId)
        assertNull(results[2].thumbnailLocalPath)
        assertFalse(results[2].thumbnailIsMpeg4)
        assertEquals(4005, results[2].mediaFileId)
        assertEquals("/cache/no_thumb.mp4", results[2].mediaLocalPath)
    }

    @Test
    fun mappersExtractLastReadOutboxMessageIdAndPendingSendingState() = runTest {
        val summary = tdChat(
            id = 910L,
            type = TdApi.ChatTypePrivate(910L),
            title = "Bob",
            lastReadOutboxMessageId = 4321L,
        ).toTelegramChatSummary()
        assertEquals(4321L, summary.lastReadOutboxMessageId)

        val pendingTdMsg = tdMessage(
            id = 10L,
            chatId = 910L,
            senderUserId = 1001L,
            isOutgoing = true,
        ).apply {
            sendingState = TdApi.MessageSendingStatePending(1)
        }
        val failedTdMsg = tdMessage(
            id = 11L,
            chatId = 910L,
            senderUserId = 1001L,
            isOutgoing = true,
        ).apply {
            sendingState = TdApi.MessageSendingStateFailed()
        }
        val sentTdMsg = tdMessage(
            id = 12L,
            chatId = 910L,
            senderUserId = 1001L,
            isOutgoing = true,
        )

        assertTrue(pendingTdMsg.isSendingPending())
        assertFalse(failedTdMsg.isSendingPending())
        assertFalse(sentTdMsg.isSendingPending())

        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = 910L, type = TdApi.ChatTypePrivate(910L), lastReadOutboxMessageId = 11L),
            ),
        )
        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(3, arrayOf(sentTdMsg, failedTdMsg, pendingTdMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val mapped = client.getChatMessages(chatId = 910L, limit = 10)
        assertEquals(listOf(10L, 11L, 12L), mapped.map { it.id })
        assertTrue(mapped[0].isPending)
        assertFalse(mapped[1].isPending)
        assertFalse(mapped[2].isPending)
    }

    @Test
    fun updateChatReadOutboxUpdatesCacheCachedChatsAndEmitsReadOutboxUpdates() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val chatId = 712L
        val chat = tdChat(
            id = chatId,
            type = TdApi.ChatTypePrivate(chatId),
            title = "Recipient",
            lastReadOutboxMessageId = 100L,
        )
        fakeRaw.registerHandler<TdApi.GetChats> { TdApi.Chats(1, longArrayOf(chatId)) }
        fakeRaw.registerHandler<TdApi.GetChat> { chat }

        val initialChats = client.getChats()
        assertEquals(100L, initialChats.single().lastReadOutboxMessageId)
        assertEquals(100L, client.getChatLastReadOutboxMessageId(chatId))

        val outboxUpdates = mutableListOf<Pair<Long, Long>>()
        val collectOutboxJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatReadOutboxUpdates.toList(outboxUpdates)
        }
        val chatUpdates = mutableListOf<Long>()
        val collectChatJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(chatUpdates)
        }

        fakeRaw.pushUpdate(TdApi.UpdateChatReadOutbox(chatId, 250L))
        advanceUntilIdle()

        assertEquals(listOf(chatId to 250L), outboxUpdates)
        assertEquals(250L, client.getChatLastReadOutboxMessageId(chatId))
        assertEquals(250L, client.cachedChats.value.single().lastReadOutboxMessageId)

        fakeRaw.pushUpdate(
            TdApi.UpdateMessageSendSucceeded(
                tdMessage(id = 251L, chatId = chatId, senderUserId = 1001L, isOutgoing = true),
                999L,
            ),
        )
        advanceUntilIdle()
        assertTrue(chatId in chatUpdates)

        collectOutboxJob.cancel()
        collectChatJob.cancel()
    }

    @Test
    fun getChatSummaryReturnsMappedSummaryAndCachesChat() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val chatId = 815L
        val avatarFile = TdApi.File().apply {
            id = 505
            local = TdApi.LocalFile().apply {
                path = "/tmp/chat_815.jpg"
                isDownloadingCompleted = true
            }
        }
        val chat = tdChat(
            id = chatId,
            type = TdApi.ChatTypePrivate(9002L),
            title = "Bob Builder",
        ).apply {
            photo = TdApi.ChatPhotoInfo().apply {
                small = avatarFile
            }
        }
        var getChatCalls = 0
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            getChatCalls++
            assertEquals(chatId, query.chatId)
            chat
        }

        val summary = client.getChatSummary(chatId)
        assertEquals("Bob Builder", summary?.title)
        assertEquals(TelegramChatKind.PRIVATE, summary?.kind)
        assertEquals(9002L, summary?.peerUserId)
        assertEquals(505, summary?.avatarFileId)
        assertEquals("/tmp/chat_815.jpg", summary?.avatarLocalPath)
        assertEquals(1, getChatCalls)

        // Second call uses cached TdApi.Chat without issuing another GetChat query.
        val cached = client.getChatSummary(chatId)
        assertEquals(summary, cached)
        assertEquals(1, getChatCalls)
    }

    @Test
    fun getChatMessagesMapsWebpWebmAndTgsStickersWithFormatEmojiAndThumbnail() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 301L
        val webpMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply {
                    width = 512
                    height = 512
                    emoji = "😎"
                    format = TdApi.StickerFormatWebp()
                    sticker = tdFile(
                        id = 6001,
                        localPath = "/cache/sticker.webp",
                        isDownloadingCompleted = true,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 6002,
                            localPath = "/cache/sticker_thumb.webp",
                            isDownloadingCompleted = true,
                        )
                    }
                }
            },
        )
        val webmMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply {
                    width = 512
                    height = 384
                    emoji = "🕺"
                    format = TdApi.StickerFormatWebm()
                    sticker = tdFile(
                        id = 6003,
                        localPath = "/cache/part.webm",
                        isDownloadingActive = true,
                        isDownloadingCompleted = false,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 6004,
                            localPath = "/cache/webm_thumb.webp",
                            isDownloadingCompleted = true,
                        )
                    }
                }
            },
        )
        val tgsDownloadedMsg = tdMessage(
            id = 3L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_300,
            content = TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply {
                    width = 512
                    height = 512
                    emoji = "🚀"
                    format = TdApi.StickerFormatTgs()
                    sticker = tdFile(
                        id = 6005,
                        localPath = "/cache/anim.tgs",
                        isDownloadingCompleted = true,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 6006,
                            localPath = "/cache/tgs_thumb.webp",
                            isDownloadingCompleted = true,
                        )
                    }
                }
            },
        )
        val tgsPendingMsg = tdMessage(
            id = 4L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_400,
            content = TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply {
                    width = 512
                    height = 512
                    emoji = ""
                    format = TdApi.StickerFormatTgs()
                    sticker = tdFile(
                        id = 6007,
                        localPath = "",
                        isDownloadingCompleted = false,
                    )
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 6008,
                            localPath = "",
                            isDownloadingCompleted = false,
                        )
                    }
                }
            },
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(4, arrayOf(tgsPendingMsg, tgsDownloadedMsg, webmMsg, webpMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(4, messages.size)

        val webp = messages[0].media!!
        assertEquals(TelegramMediaKind.STICKER, webp.kind)
        assertEquals(TelegramStickerFormat.WEBP, webp.stickerFormat)
        assertEquals("😎", webp.stickerEmoji)
        assertEquals(6001, webp.fileId)
        assertEquals("/cache/sticker.webp", webp.localPath)
        assertEquals(6002, webp.thumbnailFileId)
        assertEquals("/cache/sticker_thumb.webp", webp.thumbnailLocalPath)
        assertEquals(512, webp.width)
        assertEquals(512, webp.height)

        val webm = messages[1].media!!
        assertEquals(TelegramMediaKind.STICKER, webm.kind)
        assertEquals(TelegramStickerFormat.WEBM, webm.stickerFormat)
        assertEquals("🕺", webm.stickerEmoji)
        assertEquals(6003, webm.fileId)
        assertNull(webm.localPath)
        assertTrue(webm.isDownloading)
        assertEquals(6004, webm.thumbnailFileId)
        assertEquals("/cache/webm_thumb.webp", webm.thumbnailLocalPath)
        assertEquals(512, webm.width)
        assertEquals(384, webm.height)

        val tgsReady = messages[2].media!!
        assertEquals(TelegramMediaKind.STICKER, tgsReady.kind)
        assertEquals(TelegramStickerFormat.TGS, tgsReady.stickerFormat)
        assertEquals("🚀", tgsReady.stickerEmoji)
        assertEquals(6006, tgsReady.fileId)
        assertEquals("/cache/tgs_thumb.webp", tgsReady.localPath)
        assertEquals(6006, tgsReady.thumbnailFileId)
        assertEquals("/cache/tgs_thumb.webp", tgsReady.thumbnailLocalPath)

        val tgsPending = messages[3].media!!
        assertEquals(TelegramMediaKind.STICKER, tgsPending.kind)
        assertEquals(TelegramStickerFormat.TGS, tgsPending.stickerFormat)
        assertNull(tgsPending.stickerEmoji)
        assertEquals(6008, tgsPending.fileId)
        assertNull(tgsPending.localPath)
        assertEquals(6008, tgsPending.thumbnailFileId)
        assertNull(tgsPending.thumbnailLocalPath)
    }

    @Test
    fun getChatMessagesWithFromMessageIdPaginatesOlderMessagesFromCursor() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 607L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val msg30 = tdMessage(
            id = 30L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_300,
            content = TdApi.MessageText(TdApi.FormattedText("Msg 30", emptyArray()), null, null),
        )
        val msg20 = tdMessage(
            id = 20L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageText(TdApi.FormattedText("Msg 20", emptyArray()), null, null),
        )
        val msg10 = tdMessage(
            id = 10L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageText(TdApi.FormattedText("Msg 10", emptyArray()), null, null),
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                50L -> TdApi.Messages(1, arrayOf(msg30))
                30L -> TdApi.Messages(2, arrayOf(msg20, msg10))
                else -> TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 10, fromMessageId = 50L)

        assertEquals(listOf(10L, 20L, 30L), messages.map { it.id })
        val queries = fakeRaw.queriesOfType<TdApi.GetChatHistory>()
        assertEquals(listOf(50L, 30L, 10L), queries.map { it.fromMessageId })
        assertEquals(listOf(10, 9, 7), queries.map { it.limit })
    }

    @Test
    fun getChatMessagesStopsCleanlyOnEmptyOrDuplicateCursor() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 608L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(0, emptyArray())
        }
        val emptyResult = client.getChatMessages(chatId = chatId, limit = 20, fromMessageId = 50L)
        assertTrue(emptyResult.isEmpty())
        assertEquals(listOf(50L), fakeRaw.queriesOfType<TdApi.GetChatHistory>().map { it.fromMessageId })

        val msg50 = tdMessage(
            id = 50L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_500,
            content = TdApi.MessageText(TdApi.FormattedText("Same cursor", emptyArray()), null, null),
        )
        val msg40 = tdMessage(
            id = 40L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_400,
            content = TdApi.MessageText(TdApi.FormattedText("Repeated older", emptyArray()), null, null),
        )
        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                50L -> TdApi.Messages(1, arrayOf(msg50))
                else -> TdApi.Messages(1, arrayOf(msg40))
            }
        }

        val sameCursorResult = client.getChatMessages(chatId = chatId, limit = 20, fromMessageId = 50L)
        assertEquals(listOf(50L), sameCursorResult.map { it.id })
        assertEquals(2, fakeRaw.queriesOfType<TdApi.GetChatHistory>().size)

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                60L -> TdApi.Messages(1, arrayOf(msg40))
                40L -> TdApi.Messages(1, arrayOf(msg40))
                else -> TdApi.Messages(0, emptyArray())
            }
        }
        val repeatedCursorResult = client.getChatMessages(chatId = chatId, limit = 20, fromMessageId = 60L)
        assertEquals(listOf(40L), repeatedCursorResult.map { it.id })
        assertEquals(listOf(50L, 50L, 60L, 40L), fakeRaw.queriesOfType<TdApi.GetChatHistory>().map { it.fromMessageId })
    }

    @Test
    fun getChatMessagesMapsMessageAnimatedEmojiWithAndWithoutStickerAsset() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 301L
        val tgsAnimatedEmojiMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageAnimatedEmoji().apply {
                emoji = "👍"
                animatedEmoji = TdApi.AnimatedEmoji().apply {
                    stickerWidth = 512
                    stickerHeight = 512
                    sticker = TdApi.Sticker().apply {
                        width = 512
                        height = 512
                        emoji = ""
                        format = TdApi.StickerFormatTgs()
                        sticker = tdFile(
                            id = 7001,
                            localPath = "/cache/thumbs_up.tgs",
                            isDownloadingCompleted = true,
                        )
                        thumbnail = TdApi.Thumbnail().apply {
                            file = tdFile(
                                id = 7002,
                                localPath = "/cache/thumbs_up_thumb.webp",
                                isDownloadingCompleted = true,
                            )
                        }
                    }
                }
            },
        )
        val webmAnimatedEmojiMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageAnimatedEmoji().apply {
                emoji = "🔥"
                animatedEmoji = TdApi.AnimatedEmoji().apply {
                    stickerWidth = 512
                    stickerHeight = 512
                    sticker = TdApi.Sticker().apply {
                        width = 512
                        height = 512
                        emoji = "🔥"
                        format = TdApi.StickerFormatWebm()
                        sticker = tdFile(
                            id = 7003,
                            localPath = "/cache/fire.webm",
                            isDownloadingCompleted = true,
                        )
                        thumbnail = TdApi.Thumbnail().apply {
                            file = tdFile(
                                id = 7004,
                                localPath = "/cache/fire_thumb.webp",
                                isDownloadingCompleted = true,
                            )
                        }
                    }
                }
            },
        )
        val nullAnimatedEmojiMsg = tdMessage(
            id = 3L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_300,
            content = TdApi.MessageAnimatedEmoji().apply {
                emoji = "🎉"
                animatedEmoji = null
            },
        )
        val nullStickerInsideAnimatedEmojiMsg = tdMessage(
            id = 4L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_400,
            content = TdApi.MessageAnimatedEmoji().apply {
                emoji = "❤️"
                animatedEmoji = TdApi.AnimatedEmoji().apply {
                    sticker = null
                }
            },
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(
                    4,
                    arrayOf(
                        nullStickerInsideAnimatedEmojiMsg,
                        nullAnimatedEmojiMsg,
                        webmAnimatedEmojiMsg,
                        tgsAnimatedEmojiMsg,
                    ),
                )
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(4, messages.size)

        val tgsMapped = messages[0]
        assertEquals("👍", tgsMapped.text)
        assertFalse(tgsMapped.isMediaPlaceholder)
        assertTrue(tgsMapped.isAnimatedEmoji)
        assertFalse(tgsMapped.isLargeEmoji)
        val tgsMedia = tgsMapped.media!!
        assertEquals(TelegramMediaKind.STICKER, tgsMedia.kind)
        assertEquals(TelegramStickerFormat.TGS, tgsMedia.stickerFormat)
        assertEquals("👍", tgsMedia.stickerEmoji)
        assertEquals(7002, tgsMedia.fileId)
        assertEquals("/cache/thumbs_up_thumb.webp", tgsMedia.localPath)
        assertEquals(7002, tgsMedia.thumbnailFileId)
        assertEquals("/cache/thumbs_up_thumb.webp", tgsMedia.thumbnailLocalPath)

        val webmMapped = messages[1]
        assertEquals("🔥", webmMapped.text)
        assertFalse(webmMapped.isMediaPlaceholder)
        assertTrue(webmMapped.isAnimatedEmoji)
        assertFalse(webmMapped.isLargeEmoji)
        val webmMedia = webmMapped.media!!
        assertEquals(TelegramMediaKind.STICKER, webmMedia.kind)
        assertEquals(TelegramStickerFormat.WEBM, webmMedia.stickerFormat)
        assertEquals("🔥", webmMedia.stickerEmoji)
        assertEquals(7003, webmMedia.fileId)
        assertEquals("/cache/fire.webm", webmMedia.localPath)
        assertEquals(7004, webmMedia.thumbnailFileId)
        assertEquals("/cache/fire_thumb.webp", webmMedia.thumbnailLocalPath)

        val noAnimatedEmojiMapped = messages[2]
        assertEquals("🎉", noAnimatedEmojiMapped.text)
        assertFalse(noAnimatedEmojiMapped.isMediaPlaceholder)
        assertTrue(noAnimatedEmojiMapped.isAnimatedEmoji)
        assertTrue(noAnimatedEmojiMapped.isLargeEmoji)
        assertNull(noAnimatedEmojiMapped.media)
        assertEquals("🎉", nullAnimatedEmojiMsg.content.extractMessageSnippet())

        val noStickerMapped = messages[3]
        assertEquals("❤️", noStickerMapped.text)
        assertFalse(noStickerMapped.isMediaPlaceholder)
        assertTrue(noStickerMapped.isAnimatedEmoji)
        assertTrue(noStickerMapped.isLargeEmoji)
        assertNull(noStickerMapped.media)
    }

    @Test
    fun getChatMessagesExtractsRecentReactorIdsAndTriggersBackgroundAvatarDownloads() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 801, localPath = "/cache/alice.jpg", isDownloadingCompleted = true)
            }
        }
        val bob = tdUser(id = 302L, firstName = "Bob").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 802, localPath = "", isDownloadingCompleted = false)
            }
        }
        val carol = tdUser(id = 303L, firstName = "Carol").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 803, localPath = "/cache/carol.jpg", isDownloadingCompleted = true)
            }
        }
        val dave = tdUser(id = 304L, firstName = "Dave").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 804, localPath = "/cache/dave.jpg", isDownloadingCompleted = true)
            }
        }

        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                301L -> alice
                302L -> bob
                303L -> carol
                304L -> dave
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.DownloadFile> { query ->
            if (query.fileId == 802) {
                tdFile(id = 802, localPath = "/cache/bob_downloaded.jpg", isDownloadingCompleted = true)
            } else {
                TdApi.Error(404, "Not found")
            }
        }

        val chatId = -100700L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(700L, false), title = "Team"),
            ),
        )

        val msg = tdMessage(
            id = 55L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
        ).apply {
            interactionInfo = TdApi.MessageInteractionInfo().apply {
                reactions = TdApi.MessageReactions().apply {
                    reactions = arrayOf(
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("🔥")
                            totalCount = 4
                            isChosen = true
                            recentSenderIds = arrayOf(
                                TdApi.MessageSenderChat(-100999L),
                                TdApi.MessageSenderUser(301L),
                                TdApi.MessageSenderUser(302L),
                                TdApi.MessageSenderUser(303L),
                                TdApi.MessageSenderUser(304L),
                            )
                        },
                    )
                }
            }
        }
        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) TdApi.Messages(1, arrayOf(msg)) else TdApi.Messages(0, emptyArray())
        }

        val emittedReactionUpdates = mutableListOf<TelegramReactionUpdate>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.reactionUpdates.toList(emittedReactionUpdates)
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 10)
        val initialReaction = messages.single().reactions.single()
        assertEquals("🔥", initialReaction.emoji)
        assertEquals(4, initialReaction.count)
        assertTrue(initialReaction.isChosen)
        assertEquals(listOf(301L, 302L, 303L), initialReaction.recentReactorUserIds)
        assertEquals(listOf("/cache/alice.jpg", "/cache/carol.jpg"), initialReaction.recentReactorAvatarPaths)
        assertEquals(
            listOf(
                TelegramReactionSender(
                    userId = 301L,
                    displayName = "Alice",
                    avatarLocalPath = "/cache/alice.jpg",
                    avatarFileId = 801,
                ),
                TelegramReactionSender(
                    userId = 302L,
                    displayName = "Bob",
                    avatarLocalPath = null,
                    avatarFileId = 802,
                ),
                TelegramReactionSender(
                    userId = 303L,
                    displayName = "Carol",
                    avatarLocalPath = "/cache/carol.jpg",
                    avatarFileId = 803,
                ),
            ),
            initialReaction.recentReactors,
        )

        advanceUntilIdle()

        val downloadedFileQueries = fakeRaw.queriesOfType<TdApi.DownloadFile>().map { it.fileId }
        assertTrue(802 in downloadedFileQueries)
        assertTrue(emittedReactionUpdates.isNotEmpty())
        val refreshedReaction = emittedReactionUpdates.last().reactions.single()
        assertEquals(
            listOf("/cache/alice.jpg", "/cache/bob_downloaded.jpg", "/cache/carol.jpg"),
            refreshedReaction.recentReactorAvatarPaths,
        )
        assertEquals(
            listOf(
                TelegramReactionSender(
                    userId = 301L,
                    displayName = "Alice",
                    avatarLocalPath = "/cache/alice.jpg",
                    avatarFileId = 801,
                ),
                TelegramReactionSender(
                    userId = 302L,
                    displayName = "Bob",
                    avatarLocalPath = "/cache/bob_downloaded.jpg",
                    avatarFileId = 802,
                ),
                TelegramReactionSender(
                    userId = 303L,
                    displayName = "Carol",
                    avatarLocalPath = "/cache/carol.jpg",
                    avatarFileId = 803,
                ),
            ),
            refreshedReaction.recentReactors,
        )

        collectJob.cancel()
    }

    @Test
    fun updateMessageInteractionInfoEmitsRealTimeReactionUpdateWithCustomEmojiAndAvatars() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 801, localPath = "/cache/alice.jpg", isDownloadingCompleted = true)
            }
        }
        val bob = tdUser(id = 302L, firstName = "Bob").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 802, localPath = "/cache/bob.jpg", isDownloadingCompleted = true)
            }
        }
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                302L -> bob
                else -> TdApi.Error(404, "Not found")
            }
        }

        val updates = mutableListOf<TelegramReactionUpdate>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.reactionUpdates.toList(updates)
        }

        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ 777L,
                /* messageId = */ 88L,
                /* interactionInfo = */ TdApi.MessageInteractionInfo().apply {
                    reactions = TdApi.MessageReactions().apply {
                        reactions = arrayOf(
                            TdApi.MessageReaction().apply {
                                type = TdApi.ReactionTypeEmoji("👍")
                                totalCount = 2
                                isChosen = false
                                recentSenderIds = arrayOf(
                                    TdApi.MessageSenderUser(301L),
                                    TdApi.MessageSenderUser(302L),
                                )
                            },
                            TdApi.MessageReaction().apply {
                                type = TdApi.ReactionTypeCustomEmoji(123456L)
                                totalCount = 1
                                isChosen = true
                                recentSenderIds = arrayOf(TdApi.MessageSenderUser(301L))
                            },
                        )
                    }
                },
            ),
        )
        advanceUntilIdle()

        assertEquals(1, updates.size)
        assertEquals(777L, updates[0].chatId)
        assertEquals(88L, updates[0].messageId)
        assertEquals(
            listOf(
                TelegramReactionCount(
                    emoji = "👍",
                    count = 2,
                    isChosen = false,
                    recentReactorAvatarPaths = listOf("/cache/alice.jpg", "/cache/bob.jpg"),
                    recentReactorUserIds = listOf(301L, 302L),
                    recentReactors = listOf(
                        TelegramReactionSender(
                            userId = 301L,
                            displayName = "Alice",
                            avatarLocalPath = "/cache/alice.jpg",
                            avatarFileId = 801,
                        ),
                        TelegramReactionSender(
                            userId = 302L,
                            displayName = "Bob",
                            avatarLocalPath = "/cache/bob.jpg",
                            avatarFileId = 802,
                        ),
                    ),
                ),
                TelegramReactionCount(
                    emoji = "✨",
                    count = 1,
                    isChosen = true,
                    recentReactorAvatarPaths = listOf("/cache/alice.jpg"),
                    recentReactorUserIds = listOf(301L),
                    recentReactors = listOf(
                        TelegramReactionSender(
                            userId = 301L,
                            displayName = "Alice",
                            avatarLocalPath = "/cache/alice.jpg",
                            avatarFileId = 801,
                        ),
                    ),
                ),
            ),
            updates[0].reactions,
        )

        // Clearing reactions (null interactionInfo) emits empty reaction list immediately
        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ 777L,
                /* messageId = */ 88L,
                /* interactionInfo = */ null,
            ),
        )
        advanceUntilIdle()

        assertEquals(2, updates.size)
        assertEquals(emptyList<TelegramReactionCount>(), updates[1].reactions)
        collectJob.cancel()
    }

    @Test
    fun getChatMessagesRefreshesOlderPaginatedReactionsViaGetMessagesAndPreservesLiveInteractionInfoAndUnresolvedReactors() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice", lastName = "Smith").apply {
            profilePhoto = TdApi.ProfilePhoto().apply {
                small = tdFile(id = 801, localPath = "/cache/alice.jpg", isDownloadingCompleted = true)
            }
        }
        val bob = tdUser(id = 302L, firstName = "Bob") // No profile photo at all
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                302L -> bob
                else -> TdApi.Error(404, "User not found")
            }
        }

        val chatId = -100710L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(710L, false), title = "History"),
            ),
        )

        // Stale cached older messages returned by GetChatHistory with null interactionInfo
        val staleOlder10 = tdMessage(id = 10L, chatId = chatId, senderUserId = 301L, date = 1_700_000_100)
        val staleOlder20 = tdMessage(id = 20L, chatId = chatId, senderUserId = 301L, date = 1_700_000_200)
        // Fresh server message returned by GetMessages for msg 20 (with 2 reactors, one without photo and one uncached user 399)
        val freshOlder20 = tdMessage(id = 20L, chatId = chatId, senderUserId = 301L, date = 1_700_000_200).apply {
            interactionInfo = TdApi.MessageInteractionInfo().apply {
                reactions = TdApi.MessageReactions().apply {
                    reactions = arrayOf(
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("🤣")
                            totalCount = 2
                            isChosen = false
                            recentSenderIds = arrayOf(
                                TdApi.MessageSenderUser(301L),
                                TdApi.MessageSenderUser(302L),
                            )
                        },
                        TdApi.MessageReaction().apply {
                            type = TdApi.ReactionTypeEmoji("👍")
                            totalCount = 1
                            isChosen = false
                            recentSenderIds = arrayOf(TdApi.MessageSenderUser(399L))
                        },
                    )
                }
            }
        }

        // Live UpdateMessageInteractionInfo arrives for older msg 10 BEFORE pagination loads it
        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ chatId,
                /* messageId = */ 10L,
                /* interactionInfo = */ TdApi.MessageInteractionInfo().apply {
                    reactions = TdApi.MessageReactions().apply {
                        reactions = arrayOf(
                            TdApi.MessageReaction().apply {
                                type = TdApi.ReactionTypeEmoji("🎉")
                                totalCount = 2
                                isChosen = true
                                recentSenderIds = arrayOf(
                                    TdApi.MessageSenderUser(301L),
                                    TdApi.MessageSenderUser(302L),
                                )
                            },
                        )
                    }
                },
            ),
        )
        advanceUntilIdle()

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            when (query.fromMessageId) {
                50L -> TdApi.Messages(2, arrayOf(staleOlder20, staleOlder10))
                else -> TdApi.Messages(0, emptyArray())
            }
        }
        fakeRaw.registerHandler<TdApi.GetMessages> { query ->
            assertEquals(chatId, query.chatId)
            // Returns fresh info for 20L, null interactionInfo for 10L (simulating local cache fallback)
            TdApi.Messages(2, arrayOf(freshOlder20, staleOlder10))
        }

        val paginated = client.getChatMessages(chatId = chatId, limit = 10, fromMessageId = 50L)
        assertEquals(listOf(10L, 20L), paginated.map { it.id })

        // Msg 10 kept its live UpdateMessageInteractionInfo reaction even though GetChatHistory/GetMessages returned null
        val msg10 = paginated[0]
        assertEquals(1, msg10.reactions.size)
        assertEquals("🎉", msg10.reactions[0].emoji)
        assertEquals(2, msg10.reactions[0].count)
        assertEquals(
            listOf(
                TelegramReactionSender(301L, "Alice Smith", "/cache/alice.jpg", 801),
                TelegramReactionSender(302L, "Bob", null, null),
            ),
            msg10.reactions[0].recentReactors,
        )

        // Msg 20 got refreshed via GetMessages and kept both reactors (even Bob without photo and uncached 399L)
        val msg20 = paginated[1]
        assertEquals(2, msg20.reactions.size)
        assertEquals("🤣", msg20.reactions[0].emoji)
        assertEquals(2, msg20.reactions[0].count)
        assertEquals(
            listOf(
                TelegramReactionSender(301L, "Alice Smith", "/cache/alice.jpg", 801),
                TelegramReactionSender(302L, "Bob", null, null),
            ),
            msg20.reactions[0].recentReactors,
        )
        assertEquals("👍", msg20.reactions[1].emoji)
        assertEquals(
            listOf(TelegramReactionSender(399L, "User 399", null, null)),
            msg20.reactions[1].recentReactors,
        )
    }

    @Test
    fun updateUserStatusAndUserStatusOnlineUpdateOnlineUserIdsAndChatSummary() = runTest {
        val fakeRaw = FakeTdRawClient()
        val aliceOnline = tdUser(id = 301L, firstName = "Alice").apply {
            status = TdApi.UserStatusOnline(1_700_000_300)
        }
        val bobOffline = tdUser(id = 302L, firstName = "Bob").apply {
            status = TdApi.UserStatusOffline(1_699_999_000)
        }
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(aliceOnline, bobOffline))

        assertTrue(301L in client.onlineUserIds.value)
        assertFalse(302L in client.onlineUserIds.value)

        val aliceChat = tdChat(id = 301L, type = TdApi.ChatTypePrivate(301L), title = "Alice")
        val bobChat = tdChat(id = 302L, type = TdApi.ChatTypePrivate(302L), title = "Bob")
        val groupChat = tdChat(id = -500L, type = TdApi.ChatTypeBasicGroup(500L), title = "Group")
        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(3, longArrayOf(301L, 302L, -500L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                301L -> aliceChat
                302L -> bobChat
                -500L -> groupChat
                else -> TdApi.Error(404, "Not found")
            }
        }

        val summaries = client.getChats(10).associateBy { it.chatId }
        assertTrue(summaries[301L]!!.isOnline)
        assertFalse(summaries[302L]!!.isOnline)
        assertFalse(summaries[-500L]!!.isOnline)

        // Alice goes offline, Bob comes online
        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(301L, TdApi.UserStatusOffline(1_700_000_100)))
        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(302L, TdApi.UserStatusOnline(1_700_000_500)))
        advanceUntilIdle()

        assertFalse(301L in client.onlineUserIds.value)
        assertTrue(302L in client.onlineUserIds.value)

        val cached = client.cachedChats.value.associateBy { it.chatId }
        assertFalse(cached[301L]!!.isOnline)
        assertTrue(cached[302L]!!.isOnline)
        assertFalse(cached[-500L]!!.isOnline)
        assertTrue(client.getChatSummary(302L)!!.isOnline)
        assertFalse(client.getChatSummary(301L)!!.isOnline)
    }

    @Test
    fun extractMediaInfoMapsMessageDocumentMetadataAndFileSize() {
        val completedDoc = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply {
                fileName = "inspection.pdf"
                mimeType = "application/pdf"
                document = tdFile(
                    id = 401,
                    localPath = "/cache/tdlib_files/documents/inspection.pdf",
                    isDownloadingCompleted = true,
                ).apply {
                    size = 2_516_582L
                }
            }
        }
        val mappedCompleted = completedDoc.extractMediaInfo()!!
        assertEquals(TelegramMediaKind.DOCUMENT, mappedCompleted.kind)
        assertEquals(401, mappedCompleted.fileId)
        assertEquals("/cache/tdlib_files/documents/inspection.pdf", mappedCompleted.localPath)
        assertEquals("inspection.pdf", mappedCompleted.fileName)
        assertEquals("application/pdf", mappedCompleted.mimeType)
        assertEquals(2_516_582L, mappedCompleted.fileSizeBytes)
        assertFalse(mappedCompleted.isDownloading)

        val pendingDocExpectedSize = TdApi.MessageDocument().apply {
            document = TdApi.Document().apply {
                fileName = "report.xlsx"
                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                document = tdFile(
                    id = 402,
                    localPath = "",
                    isDownloadingActive = true,
                    isDownloadingCompleted = false,
                ).apply {
                    size = 0L
                    expectedSize = 524_288L
                }
            }
        }
        val mappedPending = pendingDocExpectedSize.extractMediaInfo()!!
        assertEquals(TelegramMediaKind.DOCUMENT, mappedPending.kind)
        assertEquals(402, mappedPending.fileId)
        assertNull(mappedPending.localPath)
        assertEquals("report.xlsx", mappedPending.fileName)
        assertEquals(524_288L, mappedPending.fileSizeBytes)
        assertTrue(mappedPending.isDownloading)
    }

    @Test
    fun messageVideoMapsThumbnailDimensionsDurationFileSizeAndCaption() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 609L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val downloadedVideoMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageVideo().apply {
                video = TdApi.Video().apply {
                    width = 1280
                    height = 720
                    duration = 10
                    mimeType = "video/mp4"
                    fileName = "demo_clip.mp4"
                    video = tdFile(
                        id = 5001,
                        localPath = "/cache/demo_clip.mp4",
                        isDownloadingCompleted = true,
                    ).apply {
                        size = 1_234_567L
                    }
                    thumbnail = TdApi.Thumbnail().apply {
                        format = TdApi.ThumbnailFormatJpeg()
                        width = 320
                        height = 180
                        file = tdFile(
                            id = 5002,
                            localPath = "/cache/demo_clip_thumb.jpg",
                            isDownloadingCompleted = true,
                        )
                    }
                }
                caption = TdApi.FormattedText("Check out this video", emptyArray())
            },
        )
        val pendingVideoMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageVideo().apply {
                video = TdApi.Video().apply {
                    width = 720
                    height = 1280
                    duration = 45
                    mimeType = "video/mp4"
                    fileName = "portrait.mp4"
                    video = tdFile(
                        id = 5003,
                        localPath = "/cache/partial.mp4",
                        isDownloadingCompleted = false,
                    ).apply {
                        size = 0L
                        expectedSize = 9_876_543L
                    }
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(
                            id = 5004,
                            localPath = "",
                            isDownloadingCompleted = false,
                        )
                    }
                }
                caption = null
            },
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(2, arrayOf(pendingVideoMsg, downloadedVideoMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val messages = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(2, messages.size)

        val first = messages[0]
        assertEquals("Check out this video", first.text)
        val firstMedia = first.media!!
        assertEquals(TelegramMediaKind.VIDEO, firstMedia.kind)
        assertEquals(5001, firstMedia.fileId)
        assertEquals("/cache/demo_clip.mp4", firstMedia.localPath)
        assertEquals(5002, firstMedia.thumbnailFileId)
        assertEquals("/cache/demo_clip_thumb.jpg", firstMedia.thumbnailLocalPath)
        assertEquals(1280, firstMedia.width)
        assertEquals(720, firstMedia.height)
        assertEquals(10, firstMedia.durationSec)
        assertEquals("video/mp4", firstMedia.mimeType)
        assertEquals("demo_clip.mp4", firstMedia.fileName)
        assertEquals(1_234_567L, firstMedia.fileSizeBytes)

        val second = messages[1]
        assertEquals("[Media]", second.text)
        val secondMedia = second.media!!
        assertEquals(TelegramMediaKind.VIDEO, secondMedia.kind)
        assertEquals(5003, secondMedia.fileId)
        assertNull(secondMedia.localPath)
        assertEquals(5004, secondMedia.thumbnailFileId)
        assertNull(secondMedia.thumbnailLocalPath)
        assertEquals(720, secondMedia.width)
        assertEquals(1280, secondMedia.height)
        assertEquals(45, secondMedia.durationSec)
        assertEquals(9_876_543L, secondMedia.fileSizeBytes)
    }

    @Test
    fun getChatsPopulatesGroupSenderNameMediaLabelAndTriggersBackgroundThumbnailDownload() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val victorUser = tdUser(id = 6001L, firstName = "Victor", lastName = "Lee")
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            if (query.userId == 6001L) victorUser else TdApi.Error(404, "Not found")
        }
        fakeRaw.registerHandler<TdApi.DownloadFile> { query ->
            if (query.fileId == 8801) {
                tdFile(id = 8801, localPath = "/cache/gif_thumb_8801.jpg", isDownloadingCompleted = true)
            } else {
                TdApi.Error(404, "Not found")
            }
        }

        val groupChatWithRemoteThumb = tdChat(
            id = -100900L,
            type = TdApi.ChatTypeSupergroup(900L, false),
            title = "Memes Group",
            lastMessage = tdMessage(
                id = 10L,
                chatId = -100900L,
                senderUserId = 6001L,
                date = 1_700_000_500,
                content = TdApi.MessageAnimation().apply {
                    caption = TdApi.FormattedText("Friday mood", emptyArray())
                    animation = TdApi.Animation().apply {
                        thumbnail = TdApi.Thumbnail().apply {
                            file = tdFile(id = 8801, localPath = "", isDownloadingCompleted = false)
                        }
                    }
                },
            ),
        )
        val dmWithLocalPhotoThumb = tdChat(
            id = 505L,
            type = TdApi.ChatTypePrivate(505L),
            title = "Alice",
            lastMessage = tdMessage(
                id = 11L,
                chatId = 505L,
                senderUserId = 505L,
                date = 1_700_000_400,
                content = TdApi.MessagePhoto().apply {
                    photo = TdApi.Photo().apply {
                        sizes = arrayOf(
                            TdApi.PhotoSize().apply {
                                type = "m"
                                width = 320
                                height = 240
                                photo = tdFile(
                                    id = 8802,
                                    localPath = "/cache/photo_8802.jpg",
                                    isDownloadingCompleted = true,
                                )
                            },
                        )
                    }
                },
            ),
        )

        val chatsById = mapOf(-100900L to groupChatWithRemoteThumb, 505L to dmWithLocalPhotoThumb)
        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(2, longArrayOf(-100900L, 505L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            chatsById[query.chatId] ?: TdApi.Error(404, "Chat not found")
        }

        val initialSummaries = client.getChats(limit = 20)
        assertEquals(2, initialSummaries.size)

        val groupSummary = initialSummaries[0]
        assertEquals("Victor", groupSummary.lastMessageSenderName)
        assertEquals("GIF · Friday mood", groupSummary.lastMessageText)
        assertEquals(8801, groupSummary.lastMessageThumbnailFileId)
        assertNull(groupSummary.lastMessageThumbnailPath)
        assertTrue(groupSummary.lastMessageIsMedia)

        val dmSummary = initialSummaries[1]
        assertNull(dmSummary.lastMessageSenderName)
        assertEquals("Photo", dmSummary.lastMessageText)
        assertEquals(8802, dmSummary.lastMessageThumbnailFileId)
        assertEquals("/cache/photo_8802.jpg", dmSummary.lastMessageThumbnailPath)

        // Wait for lightweight background download of missing inbox thumbnail 8801
        advanceUntilIdle()

        val downloadQueries = fakeRaw.queriesOfType<TdApi.DownloadFile>().map { it.fileId }
        assertEquals(listOf(8801), downloadQueries)

        val updatedGroupSummary = client.cachedChats.value.first { it.chatId == -100900L }
        assertEquals("/cache/gif_thumb_8801.jpg", updatedGroupSummary.lastMessageThumbnailPath)
    }

    @Test
    fun updateNewMessagePopulatesRichMediaTextAndLocalThumbnailPathOnIncomingEvents() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val events = mutableListOf<IncomingEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.incomingEvents.toList(events)
        }

        val dmChat = tdChat(id = 700L, type = TdApi.ChatTypePrivate(700L), title = "Bob")
        val groupChat = tdChat(id = -100700L, type = TdApi.ChatTypeSupergroup(700L, false), title = "Team")
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                700L -> dmChat
                -100700L -> groupChat
                else -> TdApi.Error(404, "Not found")
            }
        }

        val photoContent = TdApi.MessagePhoto().apply {
            caption = TdApi.FormattedText("Sunset", emptyArray())
            photo = TdApi.Photo().apply {
                sizes = arrayOf(
                    TdApi.PhotoSize().apply {
                        type = "m"
                        width = 320
                        height = 240
                        photo = tdFile(
                            id = 9101,
                            localPath = "/cache/dm_photo.jpg",
                            isDownloadingCompleted = true,
                        )
                    },
                )
            }
        }
        val videoContent = TdApi.MessageVideo().apply {
            video = TdApi.Video().apply {
                thumbnail = TdApi.Thumbnail().apply {
                    file = tdFile(
                        id = 9102,
                        localPath = "/cache/group_video_thumb.jpg",
                        isDownloadingCompleted = true,
                    )
                }
            }
        }

        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 1L, chatId = 700L, senderUserId = 700L, content = photoContent),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(id = 2L, chatId = -100700L, senderUserId = 701L, content = videoContent),
            ),
        )
        advanceUntilIdle()

        assertEquals(2, events.size)
        val dmEvent = events[0] as PrivateMessageEvent
        assertEquals("📷 Photo · Sunset", dmEvent.messageText)
        assertEquals("/cache/dm_photo.jpg", dmEvent.mediaThumbnailPath)

        val groupEvent = events[1] as GroupMessageEvent
        assertEquals("🎥 Video", groupEvent.messageText)
        assertEquals("/cache/group_video_thumb.jpg", groupEvent.mediaThumbnailPath)

        collectJob.cancel()
    }

    @Test
    fun getChatMessagesMapsIsEditedFromEditDateAndHandlesUpdateMessageEdited() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        val chatId = 711L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "Alice")))

        val uneditedMsg = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_100,
            content = TdApi.MessageText(TdApi.FormattedText("Original", emptyArray()), null, null),
        ).apply {
            editDate = 0
        }
        val editedMsg = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_200,
            content = TdApi.MessageText(TdApi.FormattedText("Already edited", emptyArray()), null, null),
        ).apply {
            editDate = 1_700_000_250
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(2, arrayOf(editedMsg, uneditedMsg))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val initial = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(2, initial.size)
        assertFalse(initial[0].isEdited)
        assertTrue(initial[1].isEdited)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        // Push UpdateMessageEdited for message 1L
        fakeRaw.pushUpdate(
            TdApi.UpdateMessageEdited(
                /* chatId = */ chatId,
                /* messageId = */ 1L,
                /* editDate = */ 1_700_000_300,
                /* replyMarkup = */ null,
            ),
        )
        advanceUntilIdle()

        assertTrue(chatId in emittedChatIds)

        // Even if GetChatHistory still returns stale editDate = 0, UpdateMessageEdited sets isEdited immediately
        val afterUpdate = client.getChatMessages(chatId = chatId, limit = 20)
        assertTrue(afterUpdate[0].isEdited)
        assertTrue(afterUpdate[1].isEdited)

        collectJob.cancel()
    }

    @Test
    fun resolveChatByUsernameSearchesPublicChatAndHandlesErrors() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val aliceChat = tdChat(id = 888L, type = TdApi.ChatTypePrivate(888L), title = "Alice Wonder")
        fakeRaw.registerHandler<TdApi.SearchPublicChat> { query ->
            if (query.username == "alice_w") {
                aliceChat
            } else {
                TdApi.Error(400, "USERNAME_INVALID")
            }
        }

        val resolved = client.resolveChatByUsername("@alice_w")
        assertEquals(888L, resolved?.chatId)
        assertEquals("Alice Wonder", resolved?.title)
        assertEquals(TelegramChatKind.PRIVATE, resolved?.kind)
        assertEquals(888L, resolved?.peerUserId)

        assertNull(client.resolveChatByUsername("@nonexistent"))
        assertNull(client.resolveChatByUsername("   "))
    }

    @Test
    fun openChatCloseChatAndViewMessagesSendExpectedTdApiFunctionsAndSkipEmptyViewMessages() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.OpenChat> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.CloseChat> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.ViewMessages> { TdApi.Ok() }

        val chatId = -100777L
        client.openChat(chatId)
        val openQueries = fakeRaw.queriesOfType<TdApi.OpenChat>()
        assertEquals(1, openQueries.size)
        assertEquals(chatId, openQueries.single().chatId)

        // Empty messageIds list must be a no-op
        client.viewMessages(chatId, emptyList())
        assertTrue(fakeRaw.queriesOfType<TdApi.ViewMessages>().isEmpty())

        client.viewMessages(chatId, listOf(101L, 102L, 103L))
        val viewQueries = fakeRaw.queriesOfType<TdApi.ViewMessages>()
        assertEquals(1, viewQueries.size)
        val viewQuery = viewQueries.single()
        assertEquals(chatId, viewQuery.chatId)
        assertEquals(listOf(101L, 102L, 103L), viewQuery.messageIds.toList())
        assertTrue(viewQuery.source is TdApi.MessageSourceChatHistory)
        assertFalse(viewQuery.forceRead)

        client.closeChat(chatId)
        val closeQueries = fakeRaw.queriesOfType<TdApi.CloseChat>()
        assertEquals(1, closeQueries.size)
        assertEquals(chatId, closeQueries.single().chatId)
    }

    @Test
    fun updateMessageInteractionInfoEmitsMultiEmojiReactionsAndClearsOnNullInteractionInfo() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val updates = mutableListOf<TelegramReactionUpdate>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.reactionUpdates.toList(updates)
        }

        val chatId = -100888L
        val messageId = 42L
        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ chatId,
                /* messageId = */ messageId,
                /* interactionInfo = */ TdApi.MessageInteractionInfo().apply {
                    reactions = TdApi.MessageReactions().apply {
                        reactions = arrayOf(
                            TdApi.MessageReaction().apply {
                                type = TdApi.ReactionTypeEmoji("🌭")
                                totalCount = 1
                                isChosen = false
                                recentSenderIds = arrayOf(TdApi.MessageSenderUser(301L))
                            },
                            TdApi.MessageReaction().apply {
                                type = TdApi.ReactionTypeEmoji("🤣")
                                totalCount = 2
                                isChosen = true
                                recentSenderIds = arrayOf(
                                    TdApi.MessageSenderUser(301L),
                                    TdApi.MessageSenderUser(302L),
                                )
                            },
                        )
                    }
                },
            ),
        )
        advanceUntilIdle()

        assertEquals(1, updates.size)
        assertEquals(chatId, updates[0].chatId)
        assertEquals(messageId, updates[0].messageId)
        assertEquals(listOf("🌭", "🤣"), updates[0].reactions.map { it.emoji })
        assertEquals(listOf(1, 2), updates[0].reactions.map { it.count })
        assertEquals(listOf(false, true), updates[0].reactions.map { it.isChosen })

        fakeRaw.pushUpdate(
            TdApi.UpdateMessageInteractionInfo(
                /* chatId = */ chatId,
                /* messageId = */ messageId,
                /* interactionInfo = */ null,
            ),
        )
        advanceUntilIdle()

        assertEquals(2, updates.size)
        assertEquals(chatId, updates[1].chatId)
        assertEquals(messageId, updates[1].messageId)
        assertEquals(emptyList<TelegramReactionCount>(), updates[1].reactions)

        collectJob.cancel()
    }

    @Test
    fun getChatsAndGetChatSummaryPopulateMemberCountForBasicGroupsAndSupergroupsWithSafeFallback() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val privateChat = tdChat(id = 301L, type = TdApi.ChatTypePrivate(301L), title = "Alice")
        val basicGroupChat = tdChat(id = -501L, type = TdApi.ChatTypeBasicGroup(501L), title = "Squad")
        val supergroupChat = tdChat(id = -100502L, type = TdApi.ChatTypeSupergroup(502L, false), title = "Core Team")
        val failingGroupChat = tdChat(id = -503L, type = TdApi.ChatTypeBasicGroup(503L), title = "Broken Group")

        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(4, longArrayOf(301L, -501L, -100502L, -503L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                301L -> privateChat
                -501L -> basicGroupChat
                -100502L -> supergroupChat
                -503L -> failingGroupChat
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetBasicGroup> { query ->
            when (query.basicGroupId) {
                501L -> TdApi.BasicGroup().apply {
                    id = 501L
                    memberCount = 4
                }
                else -> TdApi.Error(500, "BASIC_GROUP_ERROR")
            }
        }
        fakeRaw.registerHandler<TdApi.GetSupergroup> { query ->
            when (query.supergroupId) {
                502L -> TdApi.Supergroup().apply {
                    id = 502L
                    memberCount = 42
                }
                else -> TdApi.Error(404, "SUPERGROUP_NOT_FOUND")
            }
        }

        val summaries = client.getChats(10).associateBy { it.chatId }
        assertNull(summaries[301L]?.memberCount)
        assertEquals(4, summaries[-501L]?.memberCount)
        assertEquals(42, summaries[-100502L]?.memberCount)
        assertNull(summaries[-503L]?.memberCount)

        assertEquals(4, client.getChatSummary(-501L)?.memberCount)
        assertEquals(42, client.getChatSummary(-100502L)?.memberCount)
        assertNull(client.getChatSummary(-503L)?.memberCount)
        assertNull(client.getChatSummary(301L)?.memberCount)
    }

    @Test
    fun editTextMessageFallsBackToEditMessageCaptionAndEditMessageCaptionDirectlyEditsCaption() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        val chatId = 200L
        val messageId = 55L
        fakeRaw.registerHandler<TdApi.EditMessageText> {
            TdApi.Error(400, "MESSAGE_EDIT_TYPE_INVALID")
        }
        fakeRaw.registerHandler<TdApi.EditMessageCaption> { query ->
            tdMessage(
                id = query.messageId,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_900,
                isOutgoing = true,
                content = TdApi.MessagePhoto().apply {
                    caption = query.caption
                    photo = TdApi.Photo().apply {
                        sizes = arrayOf(
                            tdPhotoSize(
                                type = "x",
                                file = tdFile(id = 99, localPath = "/tmp/photo.jpg", isDownloadingCompleted = true),
                                width = 640,
                                height = 480,
                            ),
                        )
                    }
                },
            ).apply {
                editDate = 1_700_000_950
            }
        }

        val fallbackEdited = client.editTextMessage(
            chatId = chatId,
            messageId = messageId,
            newText = "Updated caption via fallback",
        )
        assertEquals(1, fakeRaw.queriesOfType<TdApi.EditMessageText>().size)
        val captionQueriesAfterFallback = fakeRaw.queriesOfType<TdApi.EditMessageCaption>()
        assertEquals(1, captionQueriesAfterFallback.size)
        assertEquals(chatId, captionQueriesAfterFallback[0].chatId)
        assertEquals(messageId, captionQueriesAfterFallback[0].messageId)
        assertEquals("Updated caption via fallback", captionQueriesAfterFallback[0].caption.text)
        assertFalse(captionQueriesAfterFallback[0].showCaptionAboveMedia)
        assertEquals("Updated caption via fallback", fallbackEdited.text)
        assertTrue(fallbackEdited.isEdited)
        assertTrue(fallbackEdited.canBeEdited)
        assertTrue(fallbackEdited.isOutgoing)
        assertEquals(TelegramMediaKind.PHOTO, fallbackEdited.media?.kind)
        assertTrue(chatId in emittedChatIds)

        fakeRaw.clearSentQueries()
        val directEdited = client.editMessageCaption(
            chatId = chatId,
            messageId = messageId,
            newCaption = "Direct caption edit",
        )
        assertTrue(fakeRaw.queriesOfType<TdApi.EditMessageText>().isEmpty())
        val directCaptionQuery = fakeRaw.queriesOfType<TdApi.EditMessageCaption>().single()
        assertEquals("Direct caption edit", directCaptionQuery.caption.text)
        assertFalse(directCaptionQuery.showCaptionAboveMedia)
        assertEquals("Direct caption edit", directEdited.text)
        assertTrue(directEdited.canBeEdited)

        collectJob.cancel()
    }

    @Test
    fun getChatMessagesAndSendPhotoMessageSetCanBeEditedForOutgoingNonPendingMedia() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val chatId = -100333L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = chatId, type = TdApi.ChatTypeBasicGroup(333L), title = "Team"),
            ),
        )

        val outgoingPhoto = tdMessage(
            id = 10L,
            chatId = chatId,
            senderUserId = 1001L,
            date = 1_700_001_000,
            isOutgoing = true,
            content = TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Photo caption", emptyArray())
                photo = TdApi.Photo().apply {
                    sizes = arrayOf(
                        tdPhotoSize(
                            type = "x",
                            file = tdFile(id = 401, localPath = "/tmp/p.jpg", isDownloadingCompleted = true),
                            width = 320,
                            height = 240,
                        ),
                    )
                }
            },
        )
        val pendingPhoto = tdMessage(
            id = 11L,
            chatId = chatId,
            senderUserId = 1001L,
            date = 1_700_001_010,
            isOutgoing = true,
            content = TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Pending", emptyArray())
            },
        ).apply {
            sendingState = TdApi.MessageSendingStatePending()
        }
        val outgoingDoc = tdMessage(
            id = 12L,
            chatId = chatId,
            senderUserId = 1001L,
            date = 1_700_001_020,
            isOutgoing = true,
            content = TdApi.MessageDocument(
                TdApi.Document(
                    "spec.pdf",
                    "application/pdf",
                    null,
                    null,
                    tdFile(id = 402, localPath = "/tmp/spec.pdf", isDownloadingCompleted = true),
                ),
                TdApi.FormattedText("Spec doc", emptyArray()),
            ),
        )

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(3, arrayOf(outgoingDoc, pendingPhoto, outgoingPhoto))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val mapped = client.getChatMessages(chatId = chatId, limit = 10)
        assertEquals(3, mapped.size)
        assertTrue(mapped[0].canBeEdited)
        assertFalse(mapped[1].canBeEdited)
        assertTrue(mapped[1].isPending)
        assertTrue(mapped[2].canBeEdited)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val inputPhoto = query.inputMessageContent as TdApi.InputMessagePhoto
            tdMessage(
                id = 999L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_001_050,
                isOutgoing = false, // even if raw didn't populate, sendPhotoMessage normalizes
                content = TdApi.MessagePhoto().apply {
                    caption = inputPhoto.caption
                },
            )
        }
        val sentPhoto = client.sendPhotoMessage(
            chatId = chatId,
            localFilePath = "/tmp/upload.jpg",
            caption = "Fresh photo",
        )
        assertTrue(sentPhoto.isOutgoing)
        assertTrue(sentPhoto.canBeEdited)
    }

    @Test
    fun getChatMessagesPopulatesDescriptiveLabelsAndThumbnailsForInPageAndOutOfPageMediaReplies() = runTest {
        val fakeRaw = FakeTdRawClient()
        val alice = tdUser(id = 301L, firstName = "Alice")
        val bob = tdUser(id = 302L, firstName = "Bob")
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice, bob))

        val chatId = -100991L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = chatId, type = TdApi.ChatTypeSupergroup(991L, false), title = "Media Chat"),
            ),
        )

        // In-page media targets
        val photoTarget = tdMessage(
            id = 10L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_010,
            content = TdApi.MessagePhoto().apply {
                photo = TdApi.Photo().apply {
                    sizes = arrayOf(
                        tdPhotoSize(
                            "m",
                            tdFile(id = 1001, localPath = "/cache/photo_10.jpg", isDownloadingCompleted = true),
                            320,
                            320,
                        ),
                    )
                }
            },
        )
        val captionedPhotoTarget = tdMessage(
            id = 11L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_011,
            content = TdApi.MessagePhoto().apply {
                caption = TdApi.FormattedText("Beach sunset", null)
                photo = TdApi.Photo().apply {
                    sizes = arrayOf(
                        tdPhotoSize("s", tdFile(id = 1002), 160, 160),
                    )
                }
            },
        )
        val gifTarget = tdMessage(
            id = 12L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_012,
            content = TdApi.MessageAnimation().apply {
                animation = TdApi.Animation().apply {
                    animation = tdFile(id = 1003)
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(id = 1004, localPath = "/cache/gif_12.jpg", isDownloadingCompleted = true)
                    }
                }
            },
        )
        val videoTarget = tdMessage(
            id = 13L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_013,
            content = TdApi.MessageVideo().apply {
                video = TdApi.Video().apply {
                    video = tdFile(id = 1005)
                    thumbnail = TdApi.Thumbnail().apply {
                        file = tdFile(id = 1006)
                    }
                }
            },
        )
        val stickerTarget = tdMessage(
            id = 14L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_014,
            content = TdApi.MessageSticker().apply {
                sticker = TdApi.Sticker().apply {
                    emoji = "🔥"
                    format = TdApi.StickerFormatWebp()
                    sticker = tdFile(id = 1007, localPath = "/cache/sticker_14.webp", isDownloadingCompleted = true)
                }
            },
        )
        val docTarget = tdMessage(
            id = 15L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_015,
            content = TdApi.MessageDocument().apply {
                document = TdApi.Document().apply {
                    fileName = "report.pdf"
                    document = tdFile(id = 1008, localPath = "/cache/report.pdf", isDownloadingCompleted = true)
                }
            },
        )
        val voiceTarget = tdMessage(
            id = 16L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_700_000_016,
            content = TdApi.MessageVoiceNote().apply {
                voiceNote = TdApi.VoiceNote().apply {
                    voice = tdFile(id = 1009, localPath = "/cache/voice.ogg", isDownloadingCompleted = true)
                }
            },
        )

        // Out-of-page photo target resolved via GetRepliedMessage
        val outOfPagePhotoTarget = tdMessage(
            id = 5L,
            chatId = chatId,
            senderUserId = 301L,
            date = 1_699_999_005,
            content = TdApi.MessagePhoto().apply {
                photo = TdApi.Photo().apply {
                    sizes = arrayOf(
                        tdPhotoSize(
                            "m",
                            tdFile(id = 1050, localPath = "/cache/older_photo.jpg", isDownloadingCompleted = true),
                            320,
                            320,
                        ),
                    )
                }
            },
        )

        fun replyTo(id: Long, replyId: Long, date: Int): TdApi.Message = tdMessage(
            id = id,
            chatId = chatId,
            senderUserId = 302L,
            date = date,
            content = TdApi.MessageText(TdApi.FormattedText("Reply $id", emptyArray()), null, null),
        ).apply {
            replyTo = TdApi.MessageReplyToMessage().apply {
                this.chatId = chatId
                this.messageId = replyId
            }
        }

        val replies = listOf(
            replyTo(20L, 10L, 1_700_000_120),
            replyTo(21L, 11L, 1_700_000_121),
            replyTo(22L, 12L, 1_700_000_122),
            replyTo(23L, 13L, 1_700_000_123),
            replyTo(24L, 14L, 1_700_000_124),
            replyTo(25L, 15L, 1_700_000_125),
            replyTo(26L, 16L, 1_700_000_126),
            replyTo(27L, 5L, 1_700_000_127),
        )

        val allInPage = (
            replies + listOf(
                voiceTarget,
                docTarget,
                stickerTarget,
                videoTarget,
                gifTarget,
                captionedPhotoTarget,
                photoTarget,
            )
            ).toTypedArray()

        fakeRaw.registerHandler<TdApi.GetChatHistory> {
            TdApi.Messages(allInPage.size, allInPage)
        }
        fakeRaw.registerHandler<TdApi.GetRepliedMessage> { query ->
            if (query.messageId == 27L) outOfPagePhotoTarget else TdApi.Error(404, "Not found")
        }

        val loaded = client.getChatMessages(chatId = chatId, limit = 30)
        val byId = loaded.associateBy { it.id }

        assertEquals(
            TelegramReplyPreview(10L, "Alice", "Photo", "/cache/photo_10.jpg", 1001),
            byId[20L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(11L, "Alice", "Photo · Beach sunset", null, 1002),
            byId[21L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(12L, "Alice", "GIF", "/cache/gif_12.jpg", 1004),
            byId[22L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(13L, "Alice", "Video", null, 1006),
            byId[23L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(14L, "Alice", "🔥 Sticker", "/cache/sticker_14.webp", 1007),
            byId[24L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(15L, "Alice", "Document · report.pdf", null, null),
            byId[25L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(16L, "Alice", "Voice message", null, null),
            byId[26L]?.replyPreview,
        )
        assertEquals(
            TelegramReplyPreview(5L, "Alice", "Photo", "/cache/older_photo.jpg", 1050),
            byId[27L]?.replyPreview,
        )
    }

    @Test
    fun answerCallbackQueryHandlesToastAlertUrlAndErrors() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val payloadBytes = "action:vote".toByteArray(Charsets.UTF_8)
        val payloadBase64 = Base64.getEncoder().encodeToString(payloadBytes)

        fakeRaw.registerHandler<TdApi.GetCallbackQueryAnswer> { query ->
            assertEquals(777L, query.chatId)
            assertEquals(99L, query.messageId)
            val dataPayload = query.payload as TdApi.CallbackQueryPayloadData
            assertTrue(payloadBytes.contentEquals(dataPayload.data))
            TdApi.CallbackQueryAnswer("Voted!", false, "")
        }

        val toastResult = client.answerCallbackQuery(777L, 99L, payloadBase64)
        assertTrue(toastResult.isSuccess)
        assertEquals(
            TelegramCallbackAnswer(text = "Voted!", showAlert = false, url = ""),
            toastResult.getOrNull(),
        )

        fakeRaw.registerHandler<TdApi.GetCallbackQueryAnswer> {
            TdApi.CallbackQueryAnswer("Confirm purchase?", true, "https://example.com/pay")
        }
        val alertResult = client.answerCallbackQuery(777L, 99L, payloadBase64)
        assertTrue(alertResult.isSuccess)
        assertEquals(
            TelegramCallbackAnswer(
                text = "Confirm purchase?",
                showAlert = true,
                url = "https://example.com/pay",
            ),
            alertResult.getOrNull(),
        )

        fakeRaw.registerHandler<TdApi.GetCallbackQueryAnswer> {
            TdApi.Error(400, "QUERY_ID_INVALID")
        }
        val errorResult = client.answerCallbackQuery(777L, 99L, payloadBase64)
        assertTrue(errorResult.isFailure)
        assertEquals("QUERY_ID_INVALID", (errorResult.exceptionOrNull() as? TdLibException)?.errorMessage)
    }

    @Test
    fun getChatMessagesMapsInlineAndReplyKeyboardsAndUpdateMessageEditedRefreshesInlineKeyboard() = runTest {
        val fakeRaw = FakeTdRawClient()
        val botUser = tdUser(id = 8801L, firstName = "HelperBot", type = TdApi.UserTypeBot())
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(botUser))

        val chatId = 8801L
        fakeRaw.pushUpdate(TdApi.UpdateNewChat(tdChat(id = chatId, type = TdApi.ChatTypePrivate(chatId), title = "HelperBot")))

        val initialData = Base64.getEncoder().encodeToString(byteArrayOf(10, 20))
        val msg1 = tdMessage(
            id = 1L,
            chatId = chatId,
            senderUserId = 8801L,
            date = 1_700_000_100,
        ).apply {
            replyMarkup = TdApi.ReplyMarkupInlineKeyboard(
                arrayOf(
                    arrayOf(
                        TdApi.InlineKeyboardButton(
                            "Step 1",
                            TdApi.InlineKeyboardButtonTypeCallback(byteArrayOf(10, 20)),
                        ),
                    ),
                ),
            )
        }
        val msg2 = tdMessage(
            id = 2L,
            chatId = chatId,
            senderUserId = 8801L,
            date = 1_700_000_200,
        ).apply {
            replyMarkup = TdApi.ReplyMarkupShowKeyboard(
                arrayOf(arrayOf(TdApi.KeyboardButton("Help", TdApi.KeyboardButtonTypeText()))),
                false,
                true,
                true,
                false,
                "Pick command",
            )
        }
        val msg3 = tdMessage(
            id = 3L,
            chatId = chatId,
            senderUserId = 8801L,
            date = 1_700_000_300,
        ).apply {
            replyMarkup = TdApi.ReplyMarkupRemoveKeyboard(false)
        }

        fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
            if (query.fromMessageId == 0L) {
                TdApi.Messages(3, arrayOf(msg3, msg2, msg1))
            } else {
                TdApi.Messages(0, emptyArray())
            }
        }

        val initial = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(3, initial.size)
        assertEquals(
            listOf(
                listOf(
                    TelegramInlineKeyboardButton(
                        text = "Step 1",
                        type = TelegramInlineButtonType.Callback(initialData),
                    ),
                ),
            ),
            initial[0].inlineKeyboard,
        )
        assertEquals(
            TelegramReplyKeyboard(
                rows = listOf(listOf("Help")),
                isOneTime = true,
                placeholder = "Pick command",
            ),
            initial[1].replyKeyboard,
        )
        assertTrue(initial[2].removesReplyKeyboard)

        val emittedChatIds = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(emittedChatIds)
        }

        val updatedMarkup = TdApi.ReplyMarkupInlineKeyboard(
            arrayOf(
                arrayOf(
                    TdApi.InlineKeyboardButton(
                        "Updated Button",
                        TdApi.InlineKeyboardButtonTypeUrl("https://example.org"),
                    ),
                ),
            ),
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateMessageEdited(
                /* chatId = */ chatId,
                /* messageId = */ 1L,
                /* editDate = */ 1_700_000_400,
                /* replyMarkup = */ updatedMarkup,
            ),
        )
        advanceUntilIdle()

        assertTrue(chatId in emittedChatIds)

        val refreshed = client.getChatMessages(chatId = chatId, limit = 20)
        assertEquals(
            listOf(
                listOf(
                    TelegramInlineKeyboardButton(
                        text = "Updated Button",
                        type = TelegramInlineButtonType.Url("https://example.org"),
                    ),
                ),
            ),
            refreshed[0].inlineKeyboard,
        )
        collectJob.cancel()
    }

    @Test
    fun isBotPropagatesToChatSummariesAndSuppressesOnlineIndicator() = runTest {
        val fakeRaw = FakeTdRawClient()
        val botUser = tdUser(
            id = 5501L,
            firstName = "QuizBot",
            type = TdApi.UserTypeBot(),
        ).apply {
            status = TdApi.UserStatusOnline(1_700_000_999)
        }
        val humanUser = tdUser(
            id = 5502L,
            firstName = "Alice",
            type = TdApi.UserTypeRegular(),
        ).apply {
            status = TdApi.UserStatusOnline(1_700_000_999)
        }
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(humanUser))

        val botChat = tdChat(id = 5501L, type = TdApi.ChatTypePrivate(5501L), title = "QuizBot")
        val humanChat = tdChat(id = 5502L, type = TdApi.ChatTypePrivate(5502L), title = "Alice")
        fakeRaw.registerHandler<TdApi.GetUser> { query ->
            when (query.userId) {
                5501L -> botUser
                5502L -> humanUser
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(2, longArrayOf(5501L, 5502L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                5501L -> botChat
                5502L -> humanChat
                else -> TdApi.Error(404, "Not found")
            }
        }

        val summaries = client.getChats(10).associateBy { it.chatId }
        assertTrue(summaries[5501L]!!.isBot)
        assertFalse(summaries[5501L]!!.isOnline)
        assertFalse(summaries[5502L]!!.isBot)
        assertTrue(summaries[5502L]!!.isOnline)

        val singleBotSummary = client.getChatSummary(5501L)!!
        assertTrue(singleBotSummary.isBot)
        assertFalse(singleBotSummary.isOnline)

        // Even if UpdateUserStatus reports online for the bot, it stays offline
        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(5501L, TdApi.UserStatusOnline(1_700_001_500)))
        advanceUntilIdle()
        assertFalse(5501L in client.onlineUserIds.value)
        assertFalse(client.cachedChats.value.first { it.chatId == 5501L }.isOnline)
    }

    @Test
    fun getChatsDoesNotBlockOnSlowMissingUsersAndHydratesInBackground() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val chat901 = tdChat(
            id = 901L,
            type = TdApi.ChatTypePrivate(901L),
            title = "Slow User",
            lastMessage = tdMessage(
                id = 1L,
                chatId = 901L,
                senderUserId = 901L,
                date = 1_700_000_600,
            ),
        )
        val groupChat = tdChat(
            id = -902L,
            type = TdApi.ChatTypeBasicGroup(902L),
            title = "Cold Group",
            lastMessage = tdMessage(
                id = 2L,
                chatId = -902L,
                senderUserId = 903L,
                date = 1_700_000_500,
            ),
        )
        fakeRaw.registerHandler<TdApi.GetChats> {
            TdApi.Chats(2, longArrayOf(901L, -902L))
        }
        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            when (query.chatId) {
                901L -> chat901
                -902L -> groupChat
                else -> TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.GetBasicGroup> { query ->
            TdApi.BasicGroup().apply {
                id = query.basicGroupId
                memberCount = 5
            }
        }

        val pendingUsers = mutableListOf<Pair<Long, FakeTdRawClient.PendingQuery>>()
        fakeRaw.registerAsyncHandler<TdApi.GetUser> { query, pending ->
            pendingUsers += query.userId to pending
        }

        val chatUpdates = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(chatUpdates)
        }

        val chatsDeferred = async { client.getChats(limit = 50) }
        runCurrent()
        assertFalse(chatsDeferred.isCompleted)
        pendingUsers.clear()

        // Past the 1200ms inline hydration timeout, getChats must return immediately
        advanceTimeBy(1250L)
        runCurrent()
        assertTrue(chatsDeferred.isCompleted)

        val summaries = chatsDeferred.await()
        assertEquals(2, summaries.size)
        assertEquals(listOf(901L, -902L), summaries.map { it.chatId })
        assertTrue(chatUpdates.isEmpty())

        // Background hydration on externalScope resolves the uncached users and emits 1 notification
        assertEquals(setOf(901L, 903L), pendingUsers.map { it.first }.toSet())
        for ((uid, pending) in pendingUsers) {
            pending.complete(tdUser(id = uid, firstName = "Hydrated$uid"))
        }
        advanceUntilIdle()

        assertEquals(1, chatUpdates.size)
        fakeRaw.clearSentQueries()
        assertEquals("Hydrated901", client.getUser(901L)?.firstName)
        assertEquals("Hydrated903", client.getUser(903L)?.firstName)
        assertTrue(fakeRaw.queriesOfType<TdApi.GetUser>().isEmpty())

        collectJob.cancel()
    }

    @Test
    fun stickerQueriesAndSendStickerMessageDispatchExpectedTdApiRequests() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        val recentTdSticker = TdApi.Sticker().apply {
            setId = 801L
            width = 512
            height = 512
            emoji = "🐸"
            format = TdApi.StickerFormatWebp()
            thumbnail = TdApi.Thumbnail().apply {
                file = TdApi.File().apply {
                    id = 4001
                    local = TdApi.LocalFile().apply {
                        path = "/cache/thumb_4001.webp"
                        isDownloadingCompleted = true
                    }
                }
            }
            sticker = TdApi.File().apply {
                id = 4002
                local = TdApi.LocalFile().apply {
                    path = "/cache/sticker_4002.webp"
                    isDownloadingCompleted = true
                }
            }
        }
        fakeRaw.registerHandler<TdApi.GetRecentStickers> { query ->
            assertFalse(query.isAttached)
            TdApi.Stickers(arrayOf(recentTdSticker))
        }
        fakeRaw.registerHandler<TdApi.GetInstalledStickerSets> { query ->
            assertTrue(query.stickerType is TdApi.StickerTypeRegular)
            TdApi.StickerSets(
                1,
                arrayOf(
                    TdApi.StickerSetInfo().apply {
                        id = 801L
                        title = "pepefrog"
                        name = "pepefrog"
                        covers = arrayOf(recentTdSticker)
                    },
                ),
            )
        }
        fakeRaw.registerHandler<TdApi.GetStickerSet> { query ->
            assertEquals(801L, query.setId)
            TdApi.StickerSet().apply {
                id = 801L
                title = "pepefrog"
                name = "pepefrog"
                stickers = arrayOf(recentTdSticker)
            }
        }
        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            val stickerContent = query.inputMessageContent as TdApi.InputMessageSticker
            val inputId = stickerContent.sticker as TdApi.InputFileId
            assertEquals(4002, inputId.id)
            assertEquals(512, stickerContent.width)
            assertEquals(512, stickerContent.height)
            assertEquals("🐸", stickerContent.emoji)
            val reply = query.replyTo as TdApi.InputMessageReplyToMessage
            assertEquals(77L, reply.messageId)
            tdMessage(
                id = 999L,
                chatId = query.chatId,
                senderUserId = 1001L,
                isOutgoing = true,
                content = TdApi.MessageSticker(recentTdSticker, false),
            )
        }

        val recent = client.getRecentStickers()
        assertEquals(1, recent.size)
        assertEquals(4002, recent[0].stickerFileId)
        assertEquals("🐸", recent[0].emoji)

        val packs = client.getInstalledStickerSets()
        assertEquals(1, packs.size)
        assertEquals(801L, packs[0].setId)
        assertEquals("pepefrog", packs[0].title)

        val fullPack = client.getStickerSet(801L)!!
        assertEquals(801L, fullPack.setId)
        assertEquals(1, fullPack.stickers.size)

        val sendResult = client.sendStickerMessage(
            chatId = 555L,
            stickerFileId = 4002,
            width = 512,
            height = 512,
            emoji = "🐸",
            replyToMessageId = 77L,
        )
        assertTrue(sendResult.isSuccess)
        assertEquals(1, fakeRaw.queriesOfType<TdApi.SendMessage>().size)
    }

    @Test
    fun pinnedMessageGetPinUnpinAndUpdateMessageIsPinnedWorkCorrectly() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        val alice = tdUser(id = 2002L, firstName = "Alice", lastName = "Smith")
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        fakeRaw.registerHandler<TdApi.GetChat> { query ->
            tdChat(id = query.chatId, type = TdApi.ChatTypePrivate(2002L), title = "Alice Smith")
        }
        fakeRaw.registerHandler<TdApi.GetChatPinnedMessage> { query ->
            if (query.chatId == 555L) {
                tdMessage(
                    id = 44L,
                    chatId = 555L,
                    senderUserId = 2002L,
                    content = TdApi.MessageText(TdApi.FormattedText("Pinned announcement", emptyArray()), null, null),
                ).apply { isPinned = true }
            } else {
                TdApi.Error(404, "Not found")
            }
        }
        fakeRaw.registerHandler<TdApi.PinChatMessage> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.UnpinChatMessage> { TdApi.Ok() }

        val pinned = client.getPinnedMessage(555L)
        assertEquals(
            TelegramPinnedMessage(
                messageId = 44L,
                senderName = "Alice Smith",
                snippet = "Pinned announcement",
            ),
            pinned,
        )
        assertNull(client.getPinnedMessage(999L))

        val chatUpdates = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(chatUpdates)
        }

        val pinResult = client.pinChatMessage(
            chatId = 555L,
            messageId = 44L,
            disableNotification = true,
            onlyForSelf = true,
        )
        assertTrue(pinResult.isSuccess)
        val pinQuery = fakeRaw.queriesOfType<TdApi.PinChatMessage>().single()
        assertEquals(555L, pinQuery.chatId)
        assertEquals(44L, pinQuery.messageId)
        assertTrue(pinQuery.disableNotification)
        assertTrue(pinQuery.onlyForSelf)

        val unpinResult = client.unpinChatMessage(chatId = 555L, messageId = 44L)
        assertTrue(unpinResult.isSuccess)
        val unpinQuery = fakeRaw.queriesOfType<TdApi.UnpinChatMessage>().single()
        assertEquals(555L, unpinQuery.chatId)
        assertEquals(44L, unpinQuery.messageId)

        fakeRaw.pushUpdate(TdApi.UpdateMessageIsPinned(555L, 44L, true))
        advanceUntilIdle()
        assertEquals(listOf(555L, 555L, 555L), chatUpdates)
        collectJob.cancel()
    }

    @Test
    fun sendScheduledTextMessageSendsMessageSchedulingStateSendAtDate() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            tdMessage(
                id = 700L,
                chatId = query.chatId,
                senderUserId = 1001L,
                isOutgoing = true,
            )
        }

        val scheduledEpoch = 1_800_000_000
        val result = client.sendScheduledTextMessage(
            chatId = 555L,
            text = "Scheduled hello",
            sendDateEpochSec = scheduledEpoch,
            replyToMessageId = 12L,
        )
        assertTrue(result.isSuccess)

        val sentQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().single()
        assertEquals(555L, sentQuery.chatId)
        val reply = sentQuery.replyTo as TdApi.InputMessageReplyToMessage
        assertEquals(12L, reply.messageId)
        val scheduling = sentQuery.options.schedulingState as TdApi.MessageSchedulingStateSendAtDate
        assertEquals(scheduledEpoch, scheduling.sendDate)
        val content = sentQuery.inputMessageContent as TdApi.InputMessageText
        assertEquals("Scheduled hello", content.text.text)
    }

    @Test
    fun sendVoiceNoteMessageSendsInputMessageVoiceNoteWithWaveformAndReplyTo() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.SendMessage> { query ->
            tdMessage(
                id = 800L,
                chatId = query.chatId,
                senderUserId = 1001L,
                isOutgoing = true,
            )
        }

        val blankResult = client.sendVoiceNoteMessage(
            chatId = 555L,
            filePath = "   ",
            durationSec = 5,
        )
        assertTrue(blankResult.isFailure)

        val waveformBytes = byteArrayOf(0x1F, 0x2A, 0x05)
        val result = client.sendVoiceNoteMessage(
            chatId = 555L,
            filePath = "/cache/voice/voice_1.ogg",
            durationSec = 7,
            waveform = waveformBytes,
            replyToMessageId = 42L,
        )
        assertTrue(result.isSuccess)

        val sentQuery = fakeRaw.queriesOfType<TdApi.SendMessage>().single()
        assertEquals(555L, sentQuery.chatId)
        val reply = sentQuery.replyTo as TdApi.InputMessageReplyToMessage
        assertEquals(42L, reply.messageId)
        val content = sentQuery.inputMessageContent as TdApi.InputMessageVoiceNote
        val localFile = content.voiceNote as TdApi.InputFileLocal
        assertEquals("/cache/voice/voice_1.ogg", localFile.path)
        assertEquals(7, content.duration)
        assertTrue(content.waveform.contentEquals(waveformBytes))
    }

    @Test
    fun scheduledMessagesGetCancelAndSendNowDispatchCorrectTdLibQueries() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        bringClientToReady(client = client, fakeRaw = fakeRaw)

        fakeRaw.registerHandler<TdApi.GetChatScheduledMessages> { query ->
            val msgLater = tdMessage(
                id = 902L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_000,
                isOutgoing = true,
                content = TdApi.MessageText(TdApi.FormattedText("Later note", emptyArray()), null, null),
            ).apply {
                schedulingState = TdApi.MessageSchedulingStateSendAtDate(1_800_007_200)
            }
            val msgEarlier = tdMessage(
                id = 901L,
                chatId = query.chatId,
                senderUserId = 1001L,
                date = 1_700_000_000,
                isOutgoing = true,
                content = TdApi.MessageText(TdApi.FormattedText("Earlier note", emptyArray()), null, null),
            ).apply {
                schedulingState = TdApi.MessageSchedulingStateSendAtDate(1_800_003_600)
            }
            TdApi.Messages(2, arrayOf(msgLater, msgEarlier))
        }
        fakeRaw.registerHandler<TdApi.DeleteMessages> { TdApi.Ok() }
        fakeRaw.registerHandler<TdApi.EditMessageSchedulingState> { TdApi.Ok() }

        val scheduled = client.getScheduledMessages(555L)
        assertEquals(
            listOf(
                TelegramScheduledMessage(901L, "Earlier note", 1_800_003_600),
                TelegramScheduledMessage(902L, "Later note", 1_800_007_200),
            ),
            scheduled,
        )
        val getQuery = fakeRaw.queriesOfType<TdApi.GetChatScheduledMessages>().single()
        assertEquals(555L, getQuery.chatId)

        val chatUpdates = mutableListOf<Long>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            client.chatUpdates.toList(chatUpdates)
        }

        val cancelResult = client.cancelScheduledMessage(chatId = 555L, messageId = 901L)
        assertTrue(cancelResult.isSuccess)
        val deleteQuery = fakeRaw.queriesOfType<TdApi.DeleteMessages>().single()
        assertEquals(555L, deleteQuery.chatId)
        assertTrue(deleteQuery.messageIds.contentEquals(longArrayOf(901L)))
        assertTrue(deleteQuery.revoke)

        val sendNowResult = client.sendScheduledMessageNow(chatId = 555L, messageId = 902L)
        assertTrue(sendNowResult.isSuccess)
        val editQuery = fakeRaw.queriesOfType<TdApi.EditMessageSchedulingState>().single()
        assertEquals(555L, editQuery.chatId)
        assertEquals(902L, editQuery.messageId)
        assertNull(editQuery.schedulingState)

        advanceUntilIdle()
        assertEquals(listOf(555L, 555L), chatUpdates)
        collectJob.cancel()
    }

    @Test
    fun updateUserStatusUpdatesUserPresencesAndOnlineUserIds() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        val alice = tdUser(id = 201L, firstName = "Alice", isContact = true).apply {
            status = TdApi.UserStatusRecently(false)
        }
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(alice))

        assertEquals(TelegramUserPresence.Recently, client.userPresences.value[201L])
        assertFalse(201L in client.onlineUserIds.value)

        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(201L, TdApi.UserStatusOnline(1_700_000_300)))
        assertEquals(TelegramUserPresence.Online, client.userPresences.value[201L])
        assertTrue(201L in client.onlineUserIds.value)

        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(201L, TdApi.UserStatusOffline(1_700_000_120)))
        assertEquals(TelegramUserPresence.Offline(1_700_000_120), client.userPresences.value[201L])
        assertFalse(201L in client.onlineUserIds.value)

        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(201L, TdApi.UserStatusLastWeek(true)))
        assertEquals(TelegramUserPresence.LastWeek, client.userPresences.value[201L])

        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(201L, TdApi.UserStatusLastMonth(false)))
        assertEquals(TelegramUserPresence.LastMonth, client.userPresences.value[201L])

        fakeRaw.pushUpdate(TdApi.UpdateUserStatus(201L, TdApi.UserStatusEmpty()))
        assertEquals(TelegramUserPresence.Unknown, client.userPresences.value[201L])
    }

    @Test
    fun updateChatActionSetsAutoClearsCancelsAndClearsOnIncomingMessageAndSendTypingAction() = runTest {
        val fakeRaw = FakeTdRawClient()
        val client = createClient(fakeRaw = fakeRaw)
        val remy = tdUser(id = 301L, firstName = "Remy", lastName = "Martin", isContact = true)
        bringClientToReady(client = client, fakeRaw = fakeRaw, contacts = listOf(remy))
        fakeRaw.registerHandler<TdApi.SendChatAction> { TdApi.Ok() }

        val chatId = -100999L
        fakeRaw.pushUpdate(
            TdApi.UpdateNewChat(
                tdChat(id = chatId, type = TdApi.ChatTypeBasicGroup(999L), title = "Team"),
            ),
        )

        // Typing sets activeChatActions with resolved senderName and auto-clears after 6s
        fakeRaw.pushUpdate(
            TdApi.UpdateChatAction(
                chatId,
                null,
                TdApi.MessageSenderUser(301L),
                TdApi.ChatActionTyping(),
            ),
        )
        assertEquals(
            TelegramActiveChatAction(
                chatId = chatId,
                senderUserId = 301L,
                senderName = "Remy Martin",
                action = TelegramChatActionType.TYPING,
            ),
            client.activeChatActions.value[chatId],
        )

        advanceTimeBy(6_001L)
        runCurrent()
        assertNull(client.activeChatActions.value[chatId])

        // ChatActionCancel clears immediately
        fakeRaw.pushUpdate(
            TdApi.UpdateChatAction(
                chatId,
                null,
                TdApi.MessageSenderUser(999L),
                TdApi.ChatActionRecordingVoiceNote(),
            ),
        )
        assertEquals(
            TelegramActiveChatAction(
                chatId = chatId,
                senderUserId = 999L,
                senderName = "Someone",
                action = TelegramChatActionType.RECORDING_VOICE,
            ),
            client.activeChatActions.value[chatId],
        )
        fakeRaw.pushUpdate(
            TdApi.UpdateChatAction(
                chatId,
                null,
                TdApi.MessageSenderUser(999L),
                TdApi.ChatActionCancel(),
            ),
        )
        assertNull(client.activeChatActions.value[chatId])

        // UpdateNewMessage from the same sender clears activeChatActions[chatId]
        fakeRaw.pushUpdate(
            TdApi.UpdateChatAction(
                chatId,
                null,
                TdApi.MessageSenderUser(301L),
                TdApi.ChatActionUploadingPhoto(40),
            ),
        )
        assertEquals(TelegramChatActionType.UPLOADING_PHOTO, client.activeChatActions.value[chatId]?.action)
        fakeRaw.pushUpdate(
            TdApi.UpdateNewMessage(
                tdMessage(
                    id = 55L,
                    chatId = chatId,
                    senderUserId = 301L,
                    date = 1_700_000_055,
                ),
            ),
        )
        assertNull(client.activeChatActions.value[chatId])

        // sendTypingAction dispatches TdApi.SendChatAction with ChatActionTyping
        client.sendTypingAction(chatId)
        val sentAction = fakeRaw.queriesOfType<TdApi.SendChatAction>().single()
        assertEquals(chatId, sentAction.chatId)
        assertTrue(sentAction.action is TdApi.ChatActionTyping)
    }
}
