package com.tgspamshield.data.telegram

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.fakes.FakeTdRawClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
        assertFalse(params.useFileDatabase)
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

        assertEquals("Check this photo", ev2.messageText)
        assertEquals("[Media]", ev3.messageText)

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
        assertEquals("[Media]", superSummary.lastMessageText)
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

        val historyQuery = fakeRaw.queriesOfType<TdApi.GetChatHistory>().single()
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
}
