package com.tgspamshield.data.telegram

import android.content.Context
import android.os.Build
import com.tgspamshield.BuildConfig
import com.tgspamshield.domain.messaging.TelegramActiveChatAction
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionSender
import com.tgspamshield.domain.messaging.TelegramReactionUpdate
import com.tgspamshield.domain.messaging.TelegramReplyPreview
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.messaging.extractReplyThumbnail
import com.tgspamshield.domain.messaging.toReplyPreview
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.GroupMessageEvent
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.repository.SettingsRepository
import java.io.File
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi

class TdLibClientImpl(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository,
    private val externalScope: CoroutineScope,
    private val rawClientFactory: TdRawClientFactory = NativeTdRawClientFactory,
    private val apiId: Int = BuildConfig.TELEGRAM_API_ID,
    private val apiHash: String = BuildConfig.TELEGRAM_API_HASH,
    private val applicationVersion: String = BuildConfig.VERSION_NAME,
    private val nowEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) : TelegramClient {

    private val initMutex = Mutex()
    private val stateLock = Any()

    @Volatile
    private var rawClient: TdRawClient? = null

    @Volatile
    private var cachedCurrentUser: UserProfile? = null

    private data class CachedInteractionInfo(
        val info: TdApi.MessageInteractionInfo?,
        val fromLiveUpdate: Boolean,
        val seq: Long,
    )

    private data class CachedEditedReplyMarkup(
        val editDate: Int,
        val replyMarkup: TdApi.ReplyMarkup?,
    )

    private val userCache = ConcurrentHashMap<Long, UserProfile>()
    private val userAvatarCache = ConcurrentHashMap<Long, Pair<Int, String?>>()
    private val chatCache = ConcurrentHashMap<Long, TdApi.Chat>()
    private val replyPreviewCache = ConcurrentHashMap<Pair<Long, Long>, TelegramReplyPreview>()
    private val reactionUpdateSeq = AtomicLong(0L)
    private val latestReactionSeq = ConcurrentHashMap<Pair<Long, Long>, Long>()
    private val latestInteractionInfo = ConcurrentHashMap<Pair<Long, Long>, CachedInteractionInfo>()
    private val editedMessageDates = ConcurrentHashMap<Pair<Long, Long>, Int>()
    private val editedReplyMarkups = ConcurrentHashMap<Pair<Long, Long>, CachedEditedReplyMarkup>()
    private val inFlightAvatarDownloads = ConcurrentHashMap<Int, Deferred<String?>>()
    private val downloadedFilePathCache = ConcurrentHashMap<Int, String>()
    private val inFlightInboxThumbnailDownloads = ConcurrentHashMap.newKeySet<Int>()
    private val chatActionClearJobs = ConcurrentHashMap<Long, Job>()

    private var authGeneration: Long = 0L
    private var isReadyAndWarmed: Boolean = false
    private val pendingMessages = ArrayDeque<TdApi.UpdateNewMessage>()
    private var isDrainingMessages: Boolean = false
    private var drainingGeneration: Long = -1L

    private val _authState = MutableStateFlow<AuthState>(AuthState.Uninitialized)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.WAITING_FOR_NETWORK)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incomingEvents = MutableSharedFlow<IncomingEvent>(extraBufferCapacity = 256)
    override val incomingEvents: Flow<IncomingEvent> = _incomingEvents.asSharedFlow()

    private val _chatUpdates = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    override val chatUpdates: Flow<Long> = _chatUpdates.asSharedFlow()

    private val _chatReadOutboxUpdates = MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 64)
    override val chatReadOutboxUpdates: Flow<Pair<Long, Long>> = _chatReadOutboxUpdates.asSharedFlow()

    private val _reactionUpdates = MutableSharedFlow<TelegramReactionUpdate>(extraBufferCapacity = 512)
    override val reactionUpdates: Flow<TelegramReactionUpdate> = _reactionUpdates.asSharedFlow()

    private val _onlineUserIds = MutableStateFlow<Set<Long>>(emptySet())
    override val onlineUserIds: StateFlow<Set<Long>> = _onlineUserIds.asStateFlow()

    private val _userPresences = MutableStateFlow<Map<Long, TelegramUserPresence>>(emptyMap())
    override val userPresences: StateFlow<Map<Long, TelegramUserPresence>> = _userPresences.asStateFlow()

    private val _activeChatActions = MutableStateFlow<Map<Long, TelegramActiveChatAction>>(emptyMap())
    override val activeChatActions: StateFlow<Map<Long, TelegramActiveChatAction>> = _activeChatActions.asStateFlow()

    private val _cachedChats = MutableStateFlow<List<TelegramChatSummary>>(emptyList())
    override val cachedChats: StateFlow<List<TelegramChatSummary>> = _cachedChats.asStateFlow()

    override suspend fun initialize() {
        initMutex.withLock {
            val currentAuth = _authState.value
            if (rawClient != null && currentAuth !is AuthState.Closed && currentAuth !is AuthState.Error) {
                return
            }

            val earlyUpdates = mutableListOf<TdApi.Object>()
            var callbacksLive = false
            val callbackLock = Any()

            val createdClient = try {
                rawClientFactory.create(
                    updateHandler = { obj ->
                        val dispatchImmediately = synchronized(callbackLock) {
                            if (callbacksLive) {
                                true
                            } else {
                                earlyUpdates.add(obj)
                                false
                            }
                        }
                        if (dispatchImmediately) {
                            handleRawUpdate(obj)
                        }
                    },
                    exceptionHandler = ::handleRawException,
                )
            } catch (e: UnsatisfiedLinkError) {
                _authState.value = AuthState.Error("TDLib native library unavailable: ${e.message}")
                return
            } catch (e: NoClassDefFoundError) {
                _authState.value = AuthState.Error("TDLib native library unavailable: ${e.message}")
                return
            }

            rawClient = createdClient
            val bufferedUpdates = synchronized(callbackLock) {
                callbacksLive = true
                earlyUpdates.toList().also { earlyUpdates.clear() }
            }
            bufferedUpdates.forEach(::handleRawUpdate)
        }
    }

    override suspend fun submitPhoneNumber(phoneNumber: String) {
        sendUnitQuery(TdApi.SetAuthenticationPhoneNumber(phoneNumber.trim(), null))
    }

    override suspend fun submitAuthCode(code: String) {
        sendUnitQuery(TdApi.CheckAuthenticationCode(code.trim()))
    }

    override suspend fun submitPassword(password: String) {
        sendUnitQuery(TdApi.CheckAuthenticationPassword(password))
    }

    override suspend fun logOut() {
        sendUnitQuery(TdApi.LogOut())
    }

    override suspend fun close() {
        val client = rawClient
        if (client != null) {
            try {
                sendUnitQueryWithClient(client, TdApi.Close())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort Close()
            }
            runCatching { client.close() }
        }
        synchronized(stateLock) {
            resetReadyGateLocked(clearPendingMessages = true)
            cachedCurrentUser = null
            userCache.clear()
            userAvatarCache.clear()
            chatCache.clear()
            replyPreviewCache.clear()
            latestReactionSeq.clear()
            latestInteractionInfo.clear()
            editedMessageDates.clear()
            editedReplyMarkups.clear()
            inFlightAvatarDownloads.clear()
            downloadedFilePathCache.clear()
            inFlightInboxThumbnailDownloads.clear()
            chatActionClearJobs.values.forEach { it.cancel() }
            chatActionClearJobs.clear()
            _onlineUserIds.value = emptySet()
            _userPresences.value = emptyMap()
            _activeChatActions.value = emptyMap()
            _cachedChats.value = emptyList()
            rawClient = null
            _authState.value = AuthState.Closed
        }
    }

    override suspend fun getCurrentUser(): UserProfile {
        cachedCurrentUser?.let { return it }
        val me = cacheUser(sendQuery<TdApi.User>(TdApi.GetMe()))
        cachedCurrentUser = me
        return me
    }

    override suspend fun getContacts(): List<UserProfile> {
        val users = sendQuery<TdApi.Users>(TdApi.GetContacts())
        val userIds = users.userIds ?: return emptyList()
        return buildList {
            for (userId in userIds) {
                getUser(userId)?.let(::add)
            }
        }
    }

    override suspend fun getUser(userId: Long): UserProfile? {
        userCache[userId]?.let { return it }
        return try {
            cacheUser(sendQuery<TdApi.User>(TdApi.GetUser(userId)))
        } catch (e: TdLibException) {
            if (e.code == 400 || e.code == 404) {
                null
            } else {
                throw e
            }
        }
    }

    override suspend fun hasPriorOutgoingMessage(chatId: Long): Boolean {
        val chat = getOrFetchChat(chatId)
        if (chat != null && chat.lastReadOutboxMessageId > 0L) {
            return true
        }
        val history = sendQuery<TdApi.Messages>(
            TdApi.GetChatHistory(
                /* chatId = */ chatId,
                /* fromMessageId = */ 0L,
                /* offset = */ 0,
                /* limit = */ 20,
                /* onlyLocal = */ false,
            ),
        )
        return history.messages?.any { it?.isOutgoing == true } == true
    }

    override suspend fun getGroupsInCommonCount(userId: Long): Int {
        val chats = sendQuery<TdApi.Chats>(
            TdApi.GetGroupsInCommon(
                /* userId = */ userId,
                /* offsetChatId = */ 0L,
                /* limit = */ 1,
            ),
        )
        return maxOf(chats.totalCount, chats.chatIds?.size ?: 0)
    }

    override suspend fun getInvitePrivacyContactsOnly(): Boolean {
        val rules = sendQuery<TdApi.UserPrivacySettingRules>(
            TdApi.GetUserPrivacySettingRules(TdApi.UserPrivacySettingAllowChatInvites()),
        )
        return rules.isContactsOnlyInvitePrivacy()
    }

    override suspend fun setInvitePrivacyContactsOnly() {
        sendUnitQuery(
            TdApi.SetUserPrivacySettingRules(
                TdApi.UserPrivacySettingAllowChatInvites(),
                TdApi.UserPrivacySettingRules(
                    arrayOf(TdApi.UserPrivacySettingRuleAllowContacts()),
                ),
            ),
        )
    }

    override suspend fun getChats(limit: Int): List<TelegramChatSummary> {
        var chats = sendQuery<TdApi.Chats>(TdApi.GetChats(TdApi.ChatListMain(), limit))
        var chatIds = chats.chatIds
        if (chatIds == null || chatIds.isEmpty()) {
            try {
                sendUnitQuery(TdApi.LoadChats(TdApi.ChatListMain(), limit))
            } catch (e: TdLibException) {
                if (e.code != 404) {
                    throw e
                }
            }
            chats = sendQuery<TdApi.Chats>(TdApi.GetChats(TdApi.ChatListMain(), limit))
            chatIds = chats.chatIds
        }
        if (chatIds == null || chatIds.isEmpty()) {
            _cachedChats.value = emptyList()
            return emptyList()
        }
        val fetchedChats = coroutineScope {
            chatIds.map { chatId ->
                async { getOrFetchChat(chatId) }
            }.awaitAll()
        }
        val validChats = fetchedChats.filterNotNull()
        val missingGroupSenderIds = validChats
            .asSequence()
            .filter { chat ->
                chat.type is TdApi.ChatTypeBasicGroup ||
                    (chat.type as? TdApi.ChatTypeSupergroup)?.isChannel == false
            }
            .mapNotNull { (it.lastMessage?.senderId as? TdApi.MessageSenderUser)?.userId }
            .filter { it > 0L && !userCache.containsKey(it) }
        val missingPrivatePeerIds = validChats
            .asSequence()
            .mapNotNull { (it.type as? TdApi.ChatTypePrivate)?.userId }
            .filter { it > 0L && !userCache.containsKey(it) }
        val missingUserIds = (missingGroupSenderIds + missingPrivatePeerIds)
            .distinct()
            .toList()
        if (missingUserIds.isNotEmpty()) {
            val completedInTime = withTimeoutOrNull(1200L) {
                coroutineScope {
                    missingUserIds.map { uid ->
                        async {
                            try {
                                getUser(uid)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    }.awaitAll()
                }
                true
            } ?: false
            if (!completedInTime) {
                val stillMissing = missingUserIds.filter { !userCache.containsKey(it) }
                if (stillMissing.isNotEmpty()) {
                    externalScope.launch {
                        val hydratedAny = AtomicBoolean(false)
                        coroutineScope {
                            stillMissing.map { uid ->
                                async {
                                    try {
                                        if (getUser(uid) != null) {
                                            hydratedAny.set(true)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Throwable) {
                                        // Best-effort background user hydration
                                    }
                                }
                            }.awaitAll()
                        }
                        if (hydratedAny.get()) {
                            validChats.firstOrNull()?.id?.let { _chatUpdates.tryEmit(it) }
                        }
                    }
                }
            }
        }
        val onlineIds = _onlineUserIds.value
        val result = coroutineScope {
            validChats.map { chat ->
                async { mapChatSummary(chat, onlineIds) }
            }.awaitAll()
        }.sortedWith(
            compareByDescending<TelegramChatSummary> { it.lastMessageEpochMs }
                .thenBy { it.chatId },
        )
        _cachedChats.value = result
        enqueueMissingInboxThumbnails(result)
        return result
    }

    override suspend fun getChatSummary(chatId: Long): TelegramChatSummary? {
        val chat = getOrFetchChat(chatId) ?: return null
        val isGroup = chat.type is TdApi.ChatTypeBasicGroup ||
            (chat.type as? TdApi.ChatTypeSupergroup)?.isChannel == false
        val userIdToFetch = when {
            isGroup -> (chat.lastMessage?.senderId as? TdApi.MessageSenderUser)?.userId
            chat.type is TdApi.ChatTypePrivate -> (chat.type as TdApi.ChatTypePrivate).userId
            else -> null
        }
        if (userIdToFetch != null && userIdToFetch > 0L && !userCache.containsKey(userIdToFetch)) {
            try {
                getUser(userIdToFetch)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // best-effort user resolution
            }
        }
        return mapChatSummary(chat, _onlineUserIds.value)
    }

    override suspend fun getChatLastReadOutboxMessageId(chatId: Long): Long =
        getOrFetchChat(chatId)?.lastReadOutboxMessageId ?: 0L

    override suspend fun getChatMessages(
        chatId: Long,
        limit: Int,
        fromMessageId: Long,
    ): List<TelegramChatMessage> {
        val seqBeforeFetch = reactionUpdateSeq.get()
        val collectedById = LinkedHashMap<Long, TdApi.Message>()
        var cursor = fromMessageId
        val visitedCursors = mutableSetOf<Long>()
        if (cursor > 0L) {
            visitedCursors.add(cursor)
        }
        var iterations = 0
        while (iterations < 5 && collectedById.size < limit) {
            val pageLimit = (limit - collectedById.size).coerceAtLeast(1)
            val history = sendQuery<TdApi.Messages>(
                TdApi.GetChatHistory(
                    /* chatId = */ chatId,
                    /* fromMessageId = */ cursor,
                    /* offset = */ 0,
                    /* limit = */ pageLimit,
                    /* onlyLocal = */ false,
                ),
            )
            val batch = history.messages?.filterNotNull().orEmpty()
            if (batch.isEmpty()) break
            for (msg in batch) {
                collectedById[msg.id] = msg
            }
            val oldestId = batch.minOf { it.id }
            if (oldestId <= 0L || oldestId == cursor || !visitedCursors.add(oldestId)) break
            cursor = oldestId
            iterations++
        }

        val fallbackChatTitle = getOrFetchChat(chatId)?.title.orEmpty()
        if (collectedById.isEmpty()) return emptyList()

        // TDLib GetChatHistory can return locally cached messages with null/stale interactionInfo
        // (especially on older/paginated pages). Best-effort GetMessages refreshes server state.
        val refreshedByGetMessages = mutableSetOf<Long>()
        val refreshedMessages = try {
            sendQuery<TdApi.Messages>(
                TdApi.GetMessages(chatId, collectedById.keys.toLongArray()),
            ).messages?.filterNotNull().orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        for (freshMsg in refreshedMessages) {
            val existing = collectedById[freshMsg.id]
            if (existing == null || freshMsg.interactionInfo != null) {
                collectedById[freshMsg.id] = freshMsg
                refreshedByGetMessages.add(freshMsg.id)
            } else if (freshMsg.editDate > existing.editDate) {
                freshMsg.interactionInfo = existing.interactionInfo
                collectedById[freshMsg.id] = freshMsg
            }
        }

        val effectiveInteractionInfoById = HashMap<Long, TdApi.MessageInteractionInfo?>(collectedById.size)
        for (msg in collectedById.values) {
            val key = msg.chatId to msg.id
            val live = latestInteractionInfo[key]
            val effective = when {
                live != null && live.fromLiveUpdate && live.seq > seqBeforeFetch -> live.info
                msg.id in refreshedByGetMessages -> msg.interactionInfo
                live != null && live.fromLiveUpdate -> live.info
                else -> msg.interactionInfo
            }
            effectiveInteractionInfoById[msg.id] = effective
            if (effective != null && (live == null || !live.fromLiveUpdate)) {
                val seq = reactionUpdateSeq.incrementAndGet()
                latestReactionSeq[key] = seq
                latestInteractionInfo[key] = CachedInteractionInfo(
                    info = effective,
                    fromLiveUpdate = false,
                    seq = seq,
                )
            }
        }

        val senderUserIds = collectedById.values
            .mapNotNull { (it.senderId as? TdApi.MessageSenderUser)?.userId }
        val reactorUserIds = effectiveInteractionInfoById.values
            .flatMap { info -> collectReactorUserIds(info) }
        val missingUserIds = (senderUserIds + reactorUserIds)
            .distinct()
            .filter { it > 0L && !userCache.containsKey(it) }
        if (missingUserIds.isNotEmpty()) {
            coroutineScope {
                missingUserIds.map { uid ->
                    async {
                        try {
                            getUser(uid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }.awaitAll()
            }
        }

        val quoteTextByMessageId = HashMap<Long, String>()
        for (raw in collectedById.values) {
            val quoteText = (raw.replyTo as? TdApi.MessageReplyToMessage)
                ?.quote
                ?.text
                ?.text
                ?.takeIf { it.isNotBlank() }
            if (quoteText != null) {
                quoteTextByMessageId[raw.id] = quoteText
            }
        }

        val failedAvatarFileIds = mutableSetOf<Int>()
        val mapped = collectedById.values.map { message ->
            mapTdMessage(
                message = message,
                fallbackChatTitle = fallbackChatTitle,
                interactionInfoOverride = effectiveInteractionInfoById[message.id],
                failedAvatarFileIds = failedAvatarFileIds,
            )
        }
        val byId = mapped.associateBy { it.id }

        val missingRepliesByReplyId = LinkedHashMap<Long, Long>()
        for (message in mapped) {
            val replyId = message.replyToMessageId ?: continue
            if (byId[replyId] == null && !replyPreviewCache.containsKey(chatId to replyId)) {
                missingRepliesByReplyId.putIfAbsent(replyId, message.id)
            }
        }

        if (missingRepliesByReplyId.isNotEmpty()) {
            coroutineScope {
                missingRepliesByReplyId.entries.map { (replyId, representativeMessageId) ->
                    async {
                        val replied = try {
                            sendQuery<TdApi.Message>(
                                TdApi.GetRepliedMessage(chatId, representativeMessageId),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        } ?: return@async

                        val senderName = resolveSenderName(
                            senderId = replied.senderId,
                            fallbackChatTitle = fallbackChatTitle,
                        )
                        val baseSnippet = replied.content.extractReplySnippet()
                        val repliedMedia = replied.content.extractMediaInfo()
                        val (rawThumbFileId, rawThumbPath) = replied.content.extractPreviewThumbnail()
                        val mediaThumb = extractReplyThumbnail(repliedMedia)
                        val thumbFileId = rawThumbFileId ?: mediaThumb.fileId
                        val thumbPath = rawThumbPath
                            ?: mediaThumb.path
                            ?: thumbFileId?.let { downloadedFilePathCache[it] }
                        replyPreviewCache[chatId to replyId] = TelegramReplyPreview(
                            messageId = replied.id.takeIf { it > 0L } ?: replyId,
                            senderName = senderName,
                            snippet = baseSnippet,
                            thumbnailPath = thumbPath,
                            thumbnailFileId = thumbFileId,
                        )
                    }
                }.awaitAll()
            }
        }

        return mapped
            .map { message ->
                val replyId = message.replyToMessageId
                val quoteText = quoteTextByMessageId[message.id]
                val target = if (replyId != null) byId[replyId] else null
                val preview = when {
                    target != null -> {
                        val rawTarget = collectedById[replyId]
                        val basePreview = target.toReplyPreview(
                            quoteText = quoteText,
                            downloadedPaths = downloadedFilePathCache,
                        )
                        val resolvedSnippet = if (
                            quoteText == null &&
                            target.media == null &&
                            basePreview.snippet == "[Media]"
                        ) {
                            rawTarget?.content?.extractReplySnippet() ?: basePreview.snippet
                        } else {
                            basePreview.snippet
                        }
                        val (rawThumbFileId, rawThumbPath) =
                            rawTarget?.content?.extractPreviewThumbnail() ?: (null to null)
                        val resolvedThumbPath = basePreview.thumbnailPath
                            ?: rawThumbPath
                            ?: rawThumbFileId?.let { downloadedFilePathCache[it] }
                        val resolvedThumbFileId = when {
                            basePreview.thumbnailPath != null -> basePreview.thumbnailFileId
                            rawThumbPath != null -> rawThumbFileId ?: basePreview.thumbnailFileId
                            rawThumbFileId?.let { downloadedFilePathCache[it] } != null -> rawThumbFileId
                            else -> basePreview.thumbnailFileId ?: rawThumbFileId
                        }
                        basePreview.copy(
                            snippet = resolvedSnippet,
                            thumbnailPath = resolvedThumbPath,
                            thumbnailFileId = resolvedThumbFileId,
                        )
                    }
                    replyId != null -> replyPreviewCache[chatId to replyId]?.let { cached ->
                        val resolvedThumbPath = cached.thumbnailPath?.takeIf { it.isNotBlank() }
                            ?: cached.thumbnailFileId?.let { downloadedFilePathCache[it] }
                        TelegramReplyPreview(
                            messageId = cached.messageId,
                            senderName = cached.senderName,
                            snippet = quoteText ?: cached.snippet,
                            thumbnailPath = resolvedThumbPath,
                            thumbnailFileId = cached.thumbnailFileId,
                        )
                    }
                    else -> null
                }
                if (preview != null) {
                    message.copy(replyPreview = preview)
                } else {
                    message
                }
            }
            .sortedWith(
                compareBy<TelegramChatMessage> { it.timestampEpochMs }
                    .thenBy { it.id },
            )
    }

    override suspend fun sendTextMessage(
        chatId: Long,
        text: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage {
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        val sent = sendQuery<TdApi.Message>(
            TdApi.SendMessage(
                /* chatId = */ chatId,
                /* topicId = */ null,
                /* replyTo = */ replyTo,
                /* options = */ null,
                /* replyMarkup = */ null,
                /* inputMessageContent = */ TdApi.InputMessageText(
                    /* text = */ TdApi.FormattedText(text, null),
                    /* linkPreviewOptions = */ null,
                    /* clearDraft = */ true,
                ),
            ),
        )
        val mapped = mapTdMessage(sent, chatCache[chatId]?.title.orEmpty())
        return mapped.copy(
            isOutgoing = true,
            canBeEdited = mapped.canBeEdited || !mapped.isPending,
        )
    }

    override suspend fun sendPhotoMessage(
        chatId: Long,
        localFilePath: String,
        caption: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage {
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        val captionFormatted = caption.takeIf { it.isNotBlank() }?.let {
            TdApi.FormattedText(it, null)
        }
        val sent = sendQuery<TdApi.Message>(
            TdApi.SendMessage(
                /* chatId = */ chatId,
                /* topicId = */ null,
                /* replyTo = */ replyTo,
                /* options = */ null,
                /* replyMarkup = */ null,
                /* inputMessageContent = */ TdApi.InputMessagePhoto(
                    /* photo = */ TdApi.InputFileLocal(localFilePath),
                    /* thumbnail = */ null,
                    /* addedStickerFileIds = */ null,
                    /* width = */ 0,
                    /* height = */ 0,
                    /* caption = */ captionFormatted,
                    /* showCaptionAboveMedia = */ false,
                    /* selfDestructType = */ null,
                    /* hasSpoiler = */ false,
                ),
            ),
        )
        val mapped = mapTdMessage(sent, chatCache[chatId]?.title.orEmpty())
        return mapped.copy(
            isOutgoing = true,
            canBeEdited = mapped.canBeEdited || !mapped.isPending,
        )
    }

    override suspend fun sendPhotoAlbum(
        chatId: Long,
        filePaths: List<String>,
        caption: String,
        replyToMessageId: Long?,
    ): Result<Unit> {
        val cleanPaths = filePaths.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanPaths.isEmpty()) {
            return Result.failure(IllegalArgumentException("No photos provided"))
        }
        if (cleanPaths.size == 1) {
            return try {
                sendPhotoMessage(
                    chatId = chatId,
                    localFilePath = cleanPaths[0],
                    caption = caption,
                    replyToMessageId = replyToMessageId,
                )
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        val firstCaption = caption.takeIf { it.isNotBlank() }?.let {
            TdApi.FormattedText(it, emptyArray())
        }
        return try {
            cleanPaths.chunked(10).forEachIndexed { batchIndex, batch ->
                val contents = Array<TdApi.InputMessageContent>(batch.size) { index ->
                    val itemCaption = if (batchIndex == 0 && index == 0) firstCaption else null
                    TdApi.InputMessagePhoto(
                        /* photo = */ TdApi.InputFileLocal(batch[index]),
                        /* thumbnail = */ null,
                        /* addedStickerFileIds = */ null,
                        /* width = */ 0,
                        /* height = */ 0,
                        /* caption = */ itemCaption,
                        /* showCaptionAboveMedia = */ false,
                        /* selfDestructType = */ null,
                        /* hasSpoiler = */ false,
                    )
                }
                sendQuery<TdApi.Messages>(
                    TdApi.SendMessageAlbum(
                        /* chatId = */ chatId,
                        /* topicId = */ null,
                        /* replyTo = */ if (batchIndex == 0) replyTo else null,
                        /* options = */ null,
                        /* inputMessageContents = */ contents,
                    ),
                )
            }
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun sendDocument(
        chatId: Long,
        filePath: String,
        caption: String,
        replyToMessageId: Long,
    ): Boolean {
        if (filePath.isBlank()) return false
        val replyTo = replyToMessageId.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        return try {
            sendQuery<TdApi.Message>(
                TdApi.SendMessage(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* replyTo = */ replyTo,
                    /* options = */ null,
                    /* replyMarkup = */ null,
                    /* inputMessageContent = */ TdApi.InputMessageDocument(
                        /* document = */ TdApi.InputFileLocal(filePath),
                        /* thumbnail = */ null,
                        /* disableContentTypeDetection = */ false,
                        /* caption = */ TdApi.FormattedText(caption, emptyArray()),
                    ),
                ),
            )
            _chatUpdates.tryEmit(chatId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun sendVoiceNoteMessage(
        chatId: Long,
        filePath: String,
        durationSec: Int,
        waveform: ByteArray,
        replyToMessageId: Long?,
    ): Result<Unit> {
        val cleanPath = filePath.trim()
        if (cleanPath.isEmpty()) {
            return Result.failure(IllegalArgumentException("Voice note file path is empty"))
        }
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        return try {
            sendQuery<TdApi.Message>(
                TdApi.SendMessage(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* replyTo = */ replyTo,
                    /* options = */ null,
                    /* replyMarkup = */ null,
                    /* inputMessageContent = */ TdApi.InputMessageVoiceNote(
                        /* voiceNote = */ TdApi.InputFileLocal(cleanPath),
                        /* duration = */ durationSec.coerceAtLeast(1),
                        /* waveform = */ waveform,
                        /* caption = */ null,
                        /* selfDestructType = */ null,
                    ),
                ),
            )
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun downloadFile(fileId: Int): String? {
        if (fileId <= 0) return null
        val result = try {
            sendQuery<TdApi.File>(TdApi.DownloadFile(fileId, 16, 0L, 0L, true))
        } catch (e: TdLibException) {
            if (e.code == 400 || e.code == 404) {
                return null
            } else {
                throw e
            }
        }
        val path = result.local?.path?.takeIf { it.isNotBlank() }
        if (path != null) {
            downloadedFilePathCache[fileId] = path
        }
        return path
    }

    override suspend fun toggleReaction(
        chatId: Long,
        messageId: Long,
        emoji: String,
        currentlyChosen: Boolean,
    ) {
        val normalizedEmoji = normalizeTelegramReactionEmoji(emoji)
        if (normalizedEmoji.isEmpty()) return
        val reactionType = TdApi.ReactionTypeEmoji(normalizedEmoji)
        if (currentlyChosen) {
            sendUnitQuery(TdApi.RemoveMessageReaction(chatId, messageId, reactionType))
        } else {
            sendUnitQuery(TdApi.AddMessageReaction(chatId, messageId, reactionType, false, false))
        }
        _chatUpdates.tryEmit(chatId)
    }

    override suspend fun getAvailableReactions(chatId: Long, messageId: Long): List<String> {
        return try {
            val result = sendQuery<TdApi.AvailableReactions>(
                TdApi.GetMessageAvailableReactions(chatId, messageId, 10),
            )
            val combined = buildList {
                result.topReactions?.forEach { if (it != null) add(it) }
                result.popularReactions?.forEach { if (it != null) add(it) }
            }
            val emojis = combined
                .asSequence()
                .filter { !it.needsPremium }
                .mapNotNull { (it.type as? TdApi.ReactionTypeEmoji)?.emoji?.takeIf { e -> e.isNotBlank() } }
                .distinct()
                .toList()
            emojis.ifEmpty { TelegramClient.DEFAULT_TELEGRAM_REACTIONS }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            TelegramClient.DEFAULT_TELEGRAM_REACTIONS
        }
    }

    override suspend fun getMessageAddedReactions(
        chatId: Long,
        messageId: Long,
        emoji: String?,
        limit: Int,
    ): List<TelegramMessageReactor> {
        val reactionType = emoji
            ?.let(::normalizeTelegramReactionEmoji)
            ?.takeIf { it.isNotEmpty() }
            ?.let { TdApi.ReactionTypeEmoji(it) }
        val response = sendQuery<TdApi.AddedReactions>(
            TdApi.GetMessageAddedReactions(
                /* chatId = */ chatId,
                /* messageId = */ messageId,
                /* reactionType = */ reactionType,
                /* offset = */ "",
                /* limit = */ limit,
            ),
        )
        val addedEntries = response.reactions
            ?.filterNotNull()
            ?.mapNotNull { added ->
                val reactorEmoji = (added.type as? TdApi.ReactionTypeEmoji)
                    ?.emoji
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                added to reactorEmoji
            }
            .orEmpty()
        if (addedEntries.isEmpty()) return emptyList()

        val senderUserIds = addedEntries
            .mapNotNull { (added, _) -> (added.senderId as? TdApi.MessageSenderUser)?.userId }
            .distinct()
        val senderChatIds = addedEntries
            .mapNotNull { (added, _) -> (added.senderId as? TdApi.MessageSenderChat)?.chatId }
            .distinct()

        val missingUserIds = senderUserIds.filter { !userCache.containsKey(it) }
        if (missingUserIds.isNotEmpty()) {
            coroutineScope {
                missingUserIds.map { uid ->
                    async {
                        try {
                            getUser(uid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }.awaitAll()
            }
        }

        val missingChatIds = senderChatIds.filter { !chatCache.containsKey(it) }
        if (missingChatIds.isNotEmpty()) {
            coroutineScope {
                missingChatIds.map { cid ->
                    async {
                        try {
                            getOrFetchChat(cid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }.awaitAll()
            }
        }

        val userPendingAvatarFileIds = senderUserIds.mapNotNull { uid ->
            val entry = userAvatarCache[uid]
            if (entry != null && entry.first > 0 && entry.second.isNullOrBlank()) entry.first else null
        }
        val chatPendingAvatarFileIds = senderChatIds.mapNotNull { cid ->
            val small = chatCache[cid]?.photo?.small?.takeIf { it.id > 0 }
            if (small != null && small.toLocalPathOrNull().isNullOrBlank()) small.id else null
        }
        val downloadedAvatars = mutableMapOf<Int, String>()
        val pendingFileIds = (userPendingAvatarFileIds + chatPendingAvatarFileIds).distinct()
        if (pendingFileIds.isNotEmpty()) {
            coroutineScope {
                pendingFileIds.map { fileId ->
                    async {
                        val path = try {
                            downloadFile(fileId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                        if (!path.isNullOrBlank()) fileId to path else null
                    }
                }.awaitAll().filterNotNull().forEach { (fileId, path) ->
                    downloadedAvatars[fileId] = path
                }
            }
        }

        return addedEntries
            .mapNotNull { (added, reactorEmoji) ->
                val reactedAtEpochSec = added.date.toLong()
                when (val sender = added.senderId) {
                    is TdApi.MessageSenderUser -> {
                        val userId = sender.userId
                        val user = userCache[userId]
                        val displayName = if (user != null) {
                            listOf(user.firstName, user.lastName)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                                .ifBlank { user.username?.let { "@$it" } ?: "User $userId" }
                        } else {
                            "User $userId"
                        }
                        val avatarEntry = userAvatarCache[userId]
                        val avatarLocalPath = avatarEntry?.second?.takeIf { it.isNotBlank() }
                            ?: avatarEntry?.first?.let { fileId ->
                                downloadedAvatars[fileId]?.also { resolvedPath ->
                                    userAvatarCache[userId] = fileId to resolvedPath
                                }
                            }
                        TelegramMessageReactor(
                            userId = userId,
                            displayName = displayName,
                            username = user?.username,
                            avatarLocalPath = avatarLocalPath,
                            emoji = reactorEmoji,
                            reactedAtEpochSec = reactedAtEpochSec,
                        )
                    }
                    is TdApi.MessageSenderChat -> {
                        val senderChatId = sender.chatId
                        val chat = chatCache[senderChatId]
                        val displayName = chat?.title?.takeIf { it.isNotBlank() } ?: "Chat $senderChatId"
                        val smallPhoto = chat?.photo?.small?.takeIf { it.id > 0 }
                        val avatarLocalPath = smallPhoto?.toLocalPathOrNull()
                            ?: smallPhoto?.id?.let { downloadedAvatars[it] }
                        TelegramMessageReactor(
                            userId = senderChatId,
                            displayName = displayName,
                            username = null,
                            avatarLocalPath = avatarLocalPath,
                            emoji = reactorEmoji,
                            reactedAtEpochSec = reactedAtEpochSec,
                        )
                    }
                    else -> null
                }
            }
            .sortedByDescending { it.reactedAtEpochSec }
    }

    override suspend fun openChat(chatId: Long) {
        sendUnitQuery(TdApi.OpenChat(chatId))
    }

    override suspend fun closeChat(chatId: Long) {
        sendUnitQuery(TdApi.CloseChat(chatId))
    }

    override suspend fun sendTypingAction(chatId: Long) {
        if (chatId == 0L) return
        try {
            sendUnitQuery(
                TdApi.SendChatAction(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* businessConnectionId = */ null,
                    /* action = */ TdApi.ChatActionTyping(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort typing indicator
        }
    }

    override suspend fun viewMessages(chatId: Long, messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        sendUnitQuery(
            TdApi.ViewMessages(
                /* chatId = */ chatId,
                /* messageIds = */ messageIds.toLongArray(),
                /* source = */ TdApi.MessageSourceChatHistory(),
                /* forceRead = */ false,
            ),
        )
    }

    override suspend fun markChatRead(chatId: Long, messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        sendUnitQuery(
            TdApi.ViewMessages(
                /* chatId = */ chatId,
                /* messageIds = */ messageIds.toLongArray(),
                /* source = */ null,
                /* forceRead = */ true,
            ),
        )
    }

    override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>, revoke: Boolean) {
        if (messageIds.isEmpty()) return
        sendUnitQuery(TdApi.DeleteMessages(chatId, messageIds.toLongArray(), revoke))
        _chatUpdates.tryEmit(chatId)
    }

    override suspend fun editTextMessage(
        chatId: Long,
        messageId: Long,
        newText: String,
    ): TelegramChatMessage {
        val edited = try {
            sendQuery<TdApi.Message>(
                TdApi.EditMessageText(
                    /* chatId = */ chatId,
                    /* messageId = */ messageId,
                    /* replyMarkup = */ null,
                    /* inputMessageContent = */ TdApi.InputMessageText(
                        /* text = */ TdApi.FormattedText(newText, null),
                        /* linkPreviewOptions = */ null,
                        /* clearDraft = */ true,
                    ),
                ),
            )
        } catch (_: TdLibException) {
            sendQuery<TdApi.Message>(
                TdApi.EditMessageCaption(
                    /* chatId = */ chatId,
                    /* messageId = */ messageId,
                    /* replyMarkup = */ null,
                    /* caption = */ TdApi.FormattedText(newText, emptyArray()),
                    /* showCaptionAboveMedia = */ false,
                ),
            )
        }
        _chatUpdates.tryEmit(chatId)
        return mapTdMessage(edited, chatCache[chatId]?.title.orEmpty())
    }

    override suspend fun editMessageCaption(
        chatId: Long,
        messageId: Long,
        newCaption: String,
    ): TelegramChatMessage {
        val edited = sendQuery<TdApi.Message>(
            TdApi.EditMessageCaption(
                /* chatId = */ chatId,
                /* messageId = */ messageId,
                /* replyMarkup = */ null,
                /* caption = */ TdApi.FormattedText(newCaption, emptyArray()),
                /* showCaptionAboveMedia = */ false,
            ),
        )
        _chatUpdates.tryEmit(chatId)
        return mapTdMessage(edited, chatCache[chatId]?.title.orEmpty())
    }

    override suspend fun forwardMessages(
        fromChatId: Long,
        toChatId: Long,
        messageIds: List<Long>,
    ) {
        if (messageIds.isEmpty()) return
        sendQuery<TdApi.Messages>(
            TdApi.ForwardMessages(
                /* chatId = */ toChatId,
                /* topicId = */ null,
                /* fromChatId = */ fromChatId,
                /* messageIds = */ messageIds.toLongArray(),
                /* options = */ null,
                /* sendCopy = */ false,
                /* removeCaption = */ false,
            ),
        )
        _chatUpdates.tryEmit(toChatId)
    }

    override suspend fun setChatMuted(chatId: Long, muted: Boolean) {
        val settings = buildNotificationSettings(
            chatId = chatId,
            muteForSeconds = if (muted) Int.MAX_VALUE else 0,
        )
        sendUnitQuery(TdApi.SetChatNotificationSettings(chatId, settings))
        chatCache[chatId]?.notificationSettings = settings
        _cachedChats.update { list ->
            list.map { summary ->
                if (summary.chatId == chatId) summary.copy(isMuted = muted) else summary
            }
        }
        _chatUpdates.tryEmit(chatId)
    }

    override suspend fun setChatArchived(chatId: Long, archived: Boolean) {
        sendUnitQuery(
            TdApi.AddChatToList(
                chatId,
                if (archived) TdApi.ChatListArchive() else TdApi.ChatListMain(),
            ),
        )
        _chatUpdates.tryEmit(chatId)
    }

    override suspend fun createPrivateChat(userId: Long): TelegramChatSummary {
        val chat = sendQuery<TdApi.Chat>(TdApi.CreatePrivateChat(userId, false))
        chatCache[chat.id] = chat
        if (userId > 0L && !userCache.containsKey(userId)) {
            try {
                getUser(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // best-effort peer resolution
            }
        }
        _chatUpdates.tryEmit(chat.id)
        return mapChatSummary(chat, _onlineUserIds.value)
    }

    override suspend fun createBasicGroupChat(
        userIds: List<Long>,
        title: String,
    ): TelegramChatSummary {
        val created = sendQuery<TdApi.CreatedBasicGroupChat>(
            TdApi.CreateNewBasicGroupChat(userIds.toLongArray(), title, 0),
        )
        val chat = getOrFetchChat(created.chatId)
        _chatUpdates.tryEmit(created.chatId)
        return chat?.let { mapChatSummary(it, _onlineUserIds.value) } ?: TelegramChatSummary(
            chatId = created.chatId,
            title = title,
            kind = TelegramChatKind.BASIC_GROUP,
        )
    }

    override suspend fun resolveChatByUsername(username: String): TelegramChatSummary? {
        val cleanUsername = username.trim().removePrefix("@")
        if (cleanUsername.isEmpty()) return null
        val chat = try {
            sendQuery<TdApi.Chat>(TdApi.SearchPublicChat(cleanUsername))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: return null
        chatCache[chat.id] = chat
        val privatePeerId = (chat.type as? TdApi.ChatTypePrivate)?.userId
        if (privatePeerId != null && privatePeerId > 0L && !userCache.containsKey(privatePeerId)) {
            try {
                getUser(privatePeerId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // best-effort peer resolution
            }
        }
        return mapChatSummary(chat, _onlineUserIds.value)
    }

    override suspend fun searchChatMembersForMention(
        chatId: Long,
        query: String,
    ): List<TelegramMentionSuggestion> {
        val trimmedQuery = query.trim().removePrefix("@")
        val memberUserIds = try {
            val chatMembers = sendQuery<TdApi.ChatMembers>(
                TdApi.SearchChatMembers(chatId, trimmedQuery, 15, null),
            )
            chatMembers.members
                ?.mapNotNull { (it?.memberId as? TdApi.MessageSenderUser)?.userId }
                ?.distinct()
                .orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }

        val resolvedUserIds = if (memberUserIds.isNotEmpty()) {
            memberUserIds
        } else {
            val chat = try {
                getOrFetchChat(chatId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val privatePeerId = (chat?.type as? TdApi.ChatTypePrivate)?.userId
            if (privatePeerId != null && privatePeerId > 0L) listOf(privatePeerId) else emptyList()
        }

        if (resolvedUserIds.isEmpty()) return emptyList()

        val profiles = coroutineScope {
            resolvedUserIds.map { userId ->
                async {
                    try {
                        getUser(userId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                }
            }.awaitAll()
        }

        return profiles.filterNotNull().mapNotNull { profile ->
            val username = profile.username?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val displayName = listOf(profile.firstName.trim(), profile.lastName.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .ifBlank { username }
            if (trimmedQuery.isNotEmpty() &&
                !username.contains(trimmedQuery, ignoreCase = true) &&
                !displayName.contains(trimmedQuery, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            val avatarPath = userAvatarCache[profile.id]?.second
            TelegramMentionSuggestion(
                userId = profile.id,
                username = username,
                displayName = displayName,
                avatarLocalPath = avatarPath,
            )
        }
    }

    override suspend fun queryInlineBot(
        chatId: Long,
        botUsername: String,
        query: String,
    ): List<TelegramInlineResult> {
        val cleanBotUsername = botUsername.trim().removePrefix("@")
        if (cleanBotUsername.isEmpty()) return emptyList()

        val botChat = try {
            sendQuery<TdApi.Chat>(TdApi.SearchPublicChat(cleanBotUsername))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return emptyList()
        }

        val botUserId = (botChat.type as? TdApi.ChatTypePrivate)?.userId ?: return emptyList()

        val inlineResults = try {
            sendQuery<TdApi.InlineQueryResults>(
                TdApi.GetInlineQueryResults(
                    /* botUserId = */ botUserId,
                    /* chatId = */ chatId,
                    /* userLocation = */ null,
                    /* query = */ query,
                    /* offset = */ "",
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return emptyList()
        }

        val queryId = inlineResults.inlineQueryId
        return inlineResults.results
            ?.filterNotNull()
            ?.mapNotNull { it.toTelegramInlineResult(queryId) }
            .orEmpty()
    }

    override suspend fun sendInlineQueryResult(
        chatId: Long,
        queryId: Long,
        resultId: String,
        replyToMessageId: Long,
    ): Boolean {
        if (resultId.isBlank()) return false
        val replyTo = replyToMessageId.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        return try {
            sendQuery<TdApi.Message>(
                TdApi.SendInlineQueryResultMessage(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* replyTo = */ replyTo,
                    /* options = */ null,
                    /* queryId = */ queryId,
                    /* resultId = */ resultId,
                    /* hideViaBot = */ false,
                ),
            )
            _chatUpdates.tryEmit(chatId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun answerCallbackQuery(
        chatId: Long,
        messageId: Long,
        dataBase64: String,
    ): Result<TelegramCallbackAnswer> {
        return try {
            val decoded = Base64.getDecoder().decode(dataBase64)
            val answer = sendQuery<TdApi.CallbackQueryAnswer>(
                TdApi.GetCallbackQueryAnswer(
                    /* chatId = */ chatId,
                    /* messageId = */ messageId,
                    /* payload = */ TdApi.CallbackQueryPayloadData(decoded),
                ),
            )
            Result.success(answer.toTelegramCallbackAnswer())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun getRecentStickers(): List<TelegramStickerItem> {
        return try {
            val result = sendQuery<TdApi.Stickers>(TdApi.GetRecentStickers(false))
            result.stickers
                ?.filterNotNull()
                ?.mapNotNull { it.toTelegramStickerItem() }
                .orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    override suspend fun getInstalledStickerSets(): List<TelegramStickerPackSummary> {
        return try {
            val result = sendQuery<TdApi.StickerSets>(
                TdApi.GetInstalledStickerSets(TdApi.StickerTypeRegular()),
            )
            result.sets
                ?.filterNotNull()
                ?.map { it.toTelegramStickerPackSummary() }
                .orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    override suspend fun getStickerSet(setId: Long): TelegramStickerPackSummary? {
        if (setId <= 0L) return null
        return try {
            val result = sendQuery<TdApi.StickerSet>(TdApi.GetStickerSet(setId))
            result.toTelegramStickerPackSummary()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun sendStickerMessage(
        chatId: Long,
        stickerFileId: Int,
        width: Int,
        height: Int,
        emoji: String,
        replyToMessageId: Long?,
    ): Result<Unit> {
        if (stickerFileId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid sticker file ID"))
        }
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        return try {
            sendQuery<TdApi.Message>(
                TdApi.SendMessage(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* replyTo = */ replyTo,
                    /* options = */ null,
                    /* replyMarkup = */ null,
                    /* inputMessageContent = */ TdApi.InputMessageSticker(
                        /* sticker = */ TdApi.InputFileId(stickerFileId),
                        /* thumbnail = */ null,
                        /* width = */ width.takeIf { it > 0 } ?: 512,
                        /* height = */ height.takeIf { it > 0 } ?: 512,
                        /* emoji = */ emoji,
                    ),
                ),
            )
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun getPinnedMessage(chatId: Long): TelegramPinnedMessage? {
        val pinned = try {
            sendQuery<TdApi.Message>(TdApi.GetChatPinnedMessage(chatId))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: return null
        val fallbackChatTitle = chatCache[chatId]?.title.orEmpty()
        val senderName = resolveSenderName(
            senderId = pinned.senderId,
            fallbackChatTitle = fallbackChatTitle,
        )
        val snippet = pinned.content.extractReplySnippet()
            .ifBlank { pinned.content.extractMessageSnippet() }
            .ifBlank { "Pinned message" }
        return TelegramPinnedMessage(
            messageId = pinned.id,
            senderName = senderName,
            snippet = snippet,
        )
    }

    override suspend fun pinChatMessage(
        chatId: Long,
        messageId: Long,
        disableNotification: Boolean,
        onlyForSelf: Boolean,
    ): Result<Unit> {
        return try {
            sendUnitQuery(
                TdApi.PinChatMessage(
                    /* chatId = */ chatId,
                    /* messageId = */ messageId,
                    /* disableNotification = */ disableNotification,
                    /* onlyForSelf = */ onlyForSelf,
                ),
            )
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun unpinChatMessage(
        chatId: Long,
        messageId: Long,
    ): Result<Unit> {
        return try {
            sendUnitQuery(
                TdApi.UnpinChatMessage(
                    /* chatId = */ chatId,
                    /* messageId = */ messageId,
                ),
            )
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun sendScheduledTextMessage(
        chatId: Long,
        text: String,
        sendDateEpochSec: Int,
        replyToMessageId: Long?,
    ): Result<Unit> {
        if (text.isBlank()) {
            return Result.failure(IllegalArgumentException("Message text is blank"))
        }
        val replyTo = replyToMessageId?.takeIf { it > 0L }?.let {
            TdApi.InputMessageReplyToMessage(it, null, 0)
        }
        val options = TdApi.MessageSendOptions().apply {
            schedulingState = TdApi.MessageSchedulingStateSendAtDate(sendDateEpochSec)
        }
        return try {
            sendQuery<TdApi.Message>(
                TdApi.SendMessage(
                    /* chatId = */ chatId,
                    /* topicId = */ null,
                    /* replyTo = */ replyTo,
                    /* options = */ options,
                    /* replyMarkup = */ null,
                    /* inputMessageContent = */ TdApi.InputMessageText(
                        /* text = */ TdApi.FormattedText(text, null),
                        /* linkPreviewOptions = */ null,
                        /* clearDraft = */ true,
                    ),
                ),
            )
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun getScheduledMessages(chatId: Long): List<TelegramScheduledMessage> {
        val result = try {
            sendQuery<TdApi.Messages>(TdApi.GetChatScheduledMessages(chatId))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return emptyList()
        }
        return result.messages
            ?.filterNotNull()
            ?.map { msg ->
                val sendDate = (msg.schedulingState as? TdApi.MessageSchedulingStateSendAtDate)?.sendDate
                    ?: msg.date
                val text = msg.content.extractReplySnippet()
                    .ifBlank { msg.content.extractMessageSnippet() }
                TelegramScheduledMessage(
                    messageId = msg.id,
                    text = text,
                    sendDateEpochSec = sendDate,
                )
            }
            ?.sortedBy { it.sendDateEpochSec }
            .orEmpty()
    }

    override suspend fun cancelScheduledMessage(chatId: Long, messageId: Long): Result<Unit> {
        return try {
            sendUnitQuery(TdApi.DeleteMessages(chatId, longArrayOf(messageId), true))
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun sendScheduledMessageNow(chatId: Long, messageId: Long): Result<Unit> {
        return try {
            sendUnitQuery(TdApi.EditMessageSchedulingState(chatId, messageId, null))
            _chatUpdates.tryEmit(chatId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun blockSender(userId: Long) {
        sendUnitQuery(
            TdApi.SetMessageSenderBlockList(
                TdApi.MessageSenderUser(userId),
                TdApi.BlockListMain(),
            ),
        )
    }

    override suspend fun unblockSender(userId: Long) {
        sendUnitQuery(
            TdApi.SetMessageSenderBlockList(
                TdApi.MessageSenderUser(userId),
                null,
            ),
        )
    }

    override suspend fun deleteChatLocal(chatId: Long) {
        try {
            sendUnitQuery(
                TdApi.DeleteChatHistory(
                    /* chatId = */ chatId,
                    /* removeFromChatList = */ true,
                    /* revoke = */ false,
                ),
            )
        } catch (e: TdLibException) {
            val chat = getOrFetchChat(chatId)
            val isNonPrivateGroup = if (chat != null) {
                chat.type !is TdApi.ChatTypePrivate
            } else {
                chatId < 0L
            }
            if (isNonPrivateGroup) {
                sendUnitQuery(TdApi.DeleteChat(chatId))
            } else {
                throw e
            }
        }
    }

    override suspend fun muteAndArchiveChat(chatId: Long) {
        val settings = buildNotificationSettings(chatId = chatId, muteForSeconds = Int.MAX_VALUE)
        sendUnitQuery(TdApi.SetChatNotificationSettings(chatId, settings))
        sendUnitQuery(TdApi.AddChatToList(chatId, TdApi.ChatListArchive()))
    }

    override suspend fun unmuteAndUnarchiveChat(chatId: Long) {
        val settings = buildNotificationSettings(chatId = chatId, muteForSeconds = 0)
        sendUnitQuery(TdApi.SetChatNotificationSettings(chatId, settings))
        sendUnitQuery(TdApi.AddChatToList(chatId, TdApi.ChatListMain()))
    }

    override suspend fun leaveChat(chatId: Long) {
        sendUnitQuery(TdApi.LeaveChat(chatId))
    }

    private fun handleRawUpdate(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> {
                val state = update.authorizationState ?: return
                handleAuthorizationState(state)
            }
            is TdApi.UpdateConnectionState -> {
                update.state?.toDomainConnectionState()?.let { mapped ->
                    _connectionState.value = mapped
                }
            }
            is TdApi.UpdateUser -> {
                val user = update.user ?: return
                val profile = cacheUser(user)
                if (cachedCurrentUser?.id == profile.id) {
                    cachedCurrentUser = profile
                }
                val userIsBot = profile.type == UserType.BOT
                _cachedChats.update { list ->
                    var changed = false
                    val updated = list.map { summary ->
                        if (summary.kind == TelegramChatKind.PRIVATE &&
                            summary.peerUserId == profile.id &&
                            summary.isBot != userIsBot
                        ) {
                            changed = true
                            summary.copy(
                                isBot = userIsBot,
                                isOnline = if (userIsBot) false else summary.isOnline,
                            )
                        } else {
                            summary
                        }
                    }
                    if (changed) updated else list
                }
            }
            is TdApi.UpdateUserStatus -> {
                updateUserStatus(
                    userId = update.userId,
                    status = update.status,
                )
            }
            is TdApi.UpdateChatAction -> {
                handleUpdateChatAction(update)
            }
            is TdApi.UpdateFile -> {
                val file = update.file ?: return
                val completedPath = file.toLocalPathOrNull() ?: return
                downloadedFilePathCache[file.id] = completedPath
                updateAvatarCacheForFile(file.id, completedPath)
            }
            is TdApi.UpdateNewChat -> {
                val chat = update.chat ?: return
                chatCache[chat.id] = chat
                _chatUpdates.tryEmit(chat.id)
            }
            is TdApi.UpdateChatLastMessage -> {
                chatCache.computeIfPresent(update.chatId) { _, existing ->
                    existing.apply {
                        lastMessage = update.lastMessage
                        if (update.positions != null) {
                            positions = update.positions
                        }
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
            is TdApi.UpdateChatReadInbox -> {
                chatCache.computeIfPresent(update.chatId) { _, existing ->
                    existing.apply {
                        lastReadInboxMessageId = update.lastReadInboxMessageId
                        unreadCount = update.unreadCount
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
            is TdApi.UpdateChatReadOutbox -> {
                chatCache.computeIfPresent(update.chatId) { _, existing ->
                    existing.apply { lastReadOutboxMessageId = update.lastReadOutboxMessageId }
                }
                _cachedChats.update { list ->
                    list.map { summary ->
                        if (summary.chatId == update.chatId) {
                            summary.copy(lastReadOutboxMessageId = update.lastReadOutboxMessageId)
                        } else {
                            summary
                        }
                    }
                }
                _chatReadOutboxUpdates.tryEmit(update.chatId to update.lastReadOutboxMessageId)
            }
            is TdApi.UpdateMessageSendSucceeded -> {
                update.message?.let { _chatUpdates.tryEmit(it.chatId) }
            }
            is TdApi.UpdateNewMessage -> {
                val incomingMsg = update.message
                if (incomingMsg != null) {
                    val senderUserId = (incomingMsg.senderId as? TdApi.MessageSenderUser)?.userId
                    if (senderUserId != null) {
                        val active = _activeChatActions.value[incomingMsg.chatId]
                        if (active != null && active.senderUserId == senderUserId) {
                            clearActiveChatAction(incomingMsg.chatId)
                        }
                    }
                    _chatUpdates.tryEmit(incomingMsg.chatId)
                }
                handleUpdateNewMessage(update)
            }
            is TdApi.UpdateMessageEdited -> {
                val key = update.chatId to update.messageId
                if (update.editDate > 0) {
                    editedMessageDates[key] = update.editDate
                }
                editedReplyMarkups[key] = CachedEditedReplyMarkup(
                    editDate = update.editDate,
                    replyMarkup = update.replyMarkup,
                )
                chatCache[update.chatId]?.lastMessage?.let { lastMsg ->
                    if (lastMsg.id == update.messageId) {
                        if (update.editDate > 0) {
                            lastMsg.editDate = update.editDate
                        }
                        lastMsg.replyMarkup = update.replyMarkup
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
            is TdApi.UpdateMessageContent -> {
                replyPreviewCache.remove(update.chatId to update.messageId)
                chatCache[update.chatId]?.lastMessage?.let { lastMsg ->
                    if (lastMsg.id == update.messageId && update.newContent != null) {
                        lastMsg.content = update.newContent
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
            is TdApi.UpdateMessageInteractionInfo -> {
                _chatUpdates.tryEmit(update.chatId)
                handleUpdateMessageInteractionInfo(update)
            }
            is TdApi.UpdateMessageIsPinned -> {
                chatCache[update.chatId]?.lastMessage?.let { lastMsg ->
                    if (lastMsg.id == update.messageId) {
                        lastMsg.isPinned = update.isPinned
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
            is TdApi.UpdateChatNotificationSettings -> {
                chatCache.computeIfPresent(update.chatId) { _, existing ->
                    existing.apply {
                        notificationSettings = update.notificationSettings
                    }
                }
                val muted = (update.notificationSettings?.muteFor ?: 0) > 0
                _cachedChats.update { list ->
                    list.map { summary ->
                        if (summary.chatId == update.chatId) summary.copy(isMuted = muted) else summary
                    }
                }
                _chatUpdates.tryEmit(update.chatId)
            }
        }
    }

    private fun handleRawException(throwable: Throwable) {
        val current = _authState.value
        if (current is AuthState.Uninitialized || current is AuthState.WaitingTdlibParameters) {
            val code = (throwable as? TdLibException)?.code
            val message = (throwable as? TdLibException)?.errorMessage
                ?: throwable.message
                ?: "TDLib client error"
            _authState.value = AuthState.Error(message = message, code = code)
        }
    }

    private fun handleAuthorizationState(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _authState.value = AuthState.WaitingTdlibParameters
                val generation = synchronized(stateLock) { authGeneration }
                externalScope.launch {
                    sendTdlibParameters(generation)
                }
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                synchronized(stateLock) {
                    resetReadyGateLocked(clearPendingMessages = false)
                }
                _authState.value = AuthState.WaitPhoneNumber
            }
            is TdApi.AuthorizationStateWaitCode -> {
                _authState.value = AuthState.WaitCode(
                    phoneNumber = state.codeInfo?.phoneNumber?.takeIf { it.isNotEmpty() },
                )
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = AuthState.WaitPassword(
                    passwordHint = state.passwordHint.orEmpty(),
                )
            }
            is TdApi.AuthorizationStateReady -> {
                val generation = synchronized(stateLock) {
                    isReadyAndWarmed = false
                    ++authGeneration
                }
                externalScope.launch {
                    warmUpAndOpenReadyGate(generation)
                }
            }
            is TdApi.AuthorizationStateLoggingOut -> {
                synchronized(stateLock) {
                    resetReadyGateLocked(clearPendingMessages = true)
                }
                _authState.value = AuthState.LoggingOut
            }
            is TdApi.AuthorizationStateClosing -> {
                synchronized(stateLock) {
                    resetReadyGateLocked(clearPendingMessages = true)
                }
            }
            is TdApi.AuthorizationStateClosed -> {
                synchronized(stateLock) {
                    resetReadyGateLocked(clearPendingMessages = true)
                    cachedCurrentUser = null
                    userCache.clear()
                    userAvatarCache.clear()
                    chatCache.clear()
                    replyPreviewCache.clear()
                    latestReactionSeq.clear()
                    latestInteractionInfo.clear()
                    editedMessageDates.clear()
                    editedReplyMarkups.clear()
                    inFlightAvatarDownloads.clear()
                    downloadedFilePathCache.clear()
                    inFlightInboxThumbnailDownloads.clear()
                    chatActionClearJobs.values.forEach { it.cancel() }
                    chatActionClearJobs.clear()
                    _onlineUserIds.value = emptySet()
                    _userPresences.value = emptyMap()
                    _activeChatActions.value = emptyMap()
                    _cachedChats.value = emptyList()
                    rawClient = null
                    _authState.value = AuthState.Closed
                }
            }
        }
    }

    private suspend fun sendTdlibParameters(expectedGeneration: Long) {
        if (!isCurrentGeneration(expectedGeneration)) return
        val dbDir = File(appContext.filesDir, "tdlib").apply { mkdirs() }.absolutePath
        val filesDir = File(appContext.cacheDir, "tdlib_files").apply { mkdirs() }.absolutePath
        val params = TdApi.SetTdlibParameters(
            /* useTestDc = */ false,
            /* databaseDirectory = */ dbDir,
            /* filesDirectory = */ filesDir,
            /* databaseEncryptionKey = */ ByteArray(0),
            /* useFileDatabase = */ true,
            /* useChatInfoDatabase = */ true,
            /* useMessageDatabase = */ true,
            /* useSecretChats = */ false,
            /* apiId = */ apiId,
            /* apiHash = */ apiHash,
            /* systemLanguageCode = */ Locale.getDefault().language.ifBlank { "en" },
            /* deviceModel = */ Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android",
            /* systemVersion = */ Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "Android",
            /* applicationVersion = */ applicationVersion,
        )
        try {
            sendUnitQuery(params)
        } catch (e: CancellationException) {
            throw e
        } catch (e: TdLibException) {
            if (isCurrentGeneration(expectedGeneration)) {
                _authState.value = AuthState.Error(message = e.errorMessage, code = e.code)
            }
        } catch (e: Throwable) {
            if (isCurrentGeneration(expectedGeneration)) {
                _authState.value = AuthState.Error(message = e.message ?: "Failed to set TDLib parameters")
            }
        }
    }

    private suspend fun warmUpAndOpenReadyGate(expectedGeneration: Long) {
        try {
            if (!isCurrentGeneration(expectedGeneration)) return

            val tdMe = sendQuery<TdApi.User>(TdApi.GetMe())
            if (!isCurrentGeneration(expectedGeneration)) return
            val me = cacheUser(tdMe)
            cachedCurrentUser = me

            val contacts = sendQuery<TdApi.Users>(TdApi.GetContacts())
            val contactIds = contacts.userIds ?: LongArray(0)
            for (userId in contactIds) {
                if (!isCurrentGeneration(expectedGeneration)) return
                if (!userCache.containsKey(userId)) {
                    try {
                        val tdUser = sendQuery<TdApi.User>(TdApi.GetUser(userId))
                        if (!isCurrentGeneration(expectedGeneration)) return
                        cacheUser(tdUser)
                    } catch (e: TdLibException) {
                        if (e.code != 400 && e.code != 404) {
                            throw e
                        }
                    }
                }
            }

            if (!isCurrentGeneration(expectedGeneration)) return
            if (settingsRepository.getSettings().activatedAtEpochSec == 0L) {
                settingsRepository.setActivatedAtEpochSec(nowEpochSec())
            }

            val shouldDrain = synchronized(stateLock) {
                if (authGeneration != expectedGeneration) {
                    return
                }
                _authState.value = AuthState.Ready(me)
                isReadyAndWarmed = true
                if (pendingMessages.isNotEmpty() && !isDrainingMessages) {
                    isDrainingMessages = true
                    drainingGeneration = expectedGeneration
                    true
                } else {
                    false
                }
            }

            if (shouldDrain) {
                drainPendingMessages(expectedGeneration)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TdLibException) {
            if (isCurrentGeneration(expectedGeneration)) {
                _authState.value = AuthState.Error(message = e.errorMessage, code = e.code)
            }
        } catch (e: Throwable) {
            if (isCurrentGeneration(expectedGeneration)) {
                _authState.value = AuthState.Error(message = e.message ?: "Failed to initialize ready session")
            }
        }
    }

    private fun handleUpdateNewMessage(update: TdApi.UpdateNewMessage) {
        val generationToDrain: Long? = synchronized(stateLock) {
            pendingMessages.addLast(update)
            if (!isReadyAndWarmed || isDrainingMessages) {
                null
            } else {
                isDrainingMessages = true
                drainingGeneration = authGeneration
                authGeneration
            }
        }
        if (generationToDrain != null) {
            externalScope.launch {
                drainPendingMessages(generationToDrain)
            }
        }
    }

    private suspend fun drainPendingMessages(expectedGeneration: Long) {
        try {
            while (true) {
                val nextUpdate = synchronized(stateLock) {
                    if (!isReadyAndWarmed || authGeneration != expectedGeneration || pendingMessages.isEmpty()) {
                        if (drainingGeneration == expectedGeneration) {
                            isDrainingMessages = false
                            drainingGeneration = -1L
                        }
                        return
                    }
                    pendingMessages.removeFirst()
                }

                try {
                    processMessageUpdate(nextUpdate, expectedGeneration)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Isolate individual message lookup failures so subsequent buffered messages continue.
                }
            }
        } finally {
            synchronized(stateLock) {
                if (drainingGeneration == expectedGeneration) {
                    isDrainingMessages = false
                    drainingGeneration = -1L
                }
            }
        }
    }

    private suspend fun processMessageUpdate(
        update: TdApi.UpdateNewMessage,
        expectedGeneration: Long,
    ) {
        if (!isCurrentGeneration(expectedGeneration)) return
        val message = update.message ?: return
        val chat = getOrFetchChat(message.chatId) ?: return
        if (!isCurrentGeneration(expectedGeneration)) return

        val isChatMuted = (chat.notificationSettings?.muteFor ?: 0) > 0

        when (val chatType = chat.type) {
            is TdApi.ChatTypePrivate -> {
                val senderUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: return
                val (thumbFileId, directThumbPath) = message.content.extractPreviewThumbnail()
                val resolvedThumbPath = directThumbPath
                    ?: thumbFileId?.let { downloadedFilePathCache[it] }
                val event = PrivateMessageEvent(
                    chatId = message.chatId,
                    messageId = message.id,
                    senderUserId = senderUserId,
                    messageEpochSec = message.date.toLong(),
                    isOutgoing = message.isOutgoing,
                    messageText = message.content.extractNotificationMessageText(),
                    hasReadOutboxHistory = chat.lastReadOutboxMessageId > 0L,
                    isMuted = isChatMuted,
                    mediaThumbnailPath = resolvedThumbPath,
                )
                _incomingEvents.emit(event)
            }
            is TdApi.ChatTypeBasicGroup -> {
                if (message.content is TdApi.MessageChatAddMembers) {
                    emitGroupAddIfApplicable(message = message, chat = chat)
                } else {
                    emitGroupMessageIfApplicable(
                        message = message,
                        chat = chat,
                        isMuted = isChatMuted,
                        isSupergroup = false,
                    )
                }
            }
            is TdApi.ChatTypeSupergroup -> {
                if (chatType.isChannel) return
                if (message.content is TdApi.MessageChatAddMembers) {
                    emitGroupAddIfApplicable(message = message, chat = chat)
                } else {
                    emitGroupMessageIfApplicable(
                        message = message,
                        chat = chat,
                        isMuted = isChatMuted,
                        isSupergroup = true,
                    )
                }
            }
            else -> Unit
        }
    }

    private suspend fun emitGroupAddIfApplicable(
        message: TdApi.Message,
        chat: TdApi.Chat,
    ) {
        val addMembers = message.content as? TdApi.MessageChatAddMembers ?: return
        val inviterUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: return
        val addedUserIds = addMembers.memberUserIds?.toList().orEmpty()
        if (addedUserIds.isEmpty()) return

        val event = GroupAddEvent(
            chatId = message.chatId,
            messageId = message.id,
            inviterUserId = inviterUserId,
            addedUserIds = addedUserIds,
            chatTitle = chat.title.orEmpty(),
            messageEpochSec = message.date.toLong(),
        )
        _incomingEvents.emit(event)
    }

    private suspend fun emitGroupMessageIfApplicable(
        message: TdApi.Message,
        chat: TdApi.Chat,
        isMuted: Boolean,
        isSupergroup: Boolean,
    ) {
        if (isGroupServiceMessage(message.content)) return
        val (senderUserId, senderName) = when (val sender = message.senderId) {
            is TdApi.MessageSenderUser -> sender.userId to null
            is TdApi.MessageSenderChat -> 0L to chatCache[sender.chatId]?.title?.takeIf { it.isNotBlank() }
            else -> 0L to null
        }
        val (thumbFileId, directThumbPath) = message.content.extractPreviewThumbnail()
        val resolvedThumbPath = directThumbPath
            ?: thumbFileId?.let { downloadedFilePathCache[it] }
        val event = GroupMessageEvent(
            chatId = message.chatId,
            messageId = message.id,
            senderUserId = senderUserId,
            chatTitle = chat.title.orEmpty(),
            messageEpochSec = message.date.toLong(),
            isOutgoing = message.isOutgoing,
            messageText = message.content.extractNotificationMessageText(),
            isMuted = isMuted,
            isSupergroup = isSupergroup,
            senderName = senderName,
            mediaThumbnailPath = resolvedThumbPath,
        )
        _incomingEvents.emit(event)
    }

    private fun isGroupServiceMessage(content: TdApi.MessageContent?): Boolean = when (content) {
        null,
        is TdApi.MessageChatAddMembers,
        is TdApi.MessageChatDeleteMember,
        is TdApi.MessageChatJoinByLink,
        is TdApi.MessageChatJoinByRequest,
        is TdApi.MessageBasicGroupChatCreate,
        is TdApi.MessageSupergroupChatCreate,
        is TdApi.MessageChatChangeTitle,
        is TdApi.MessageChatChangePhoto,
        is TdApi.MessageChatDeletePhoto,
        is TdApi.MessagePinMessage,
        is TdApi.MessageChatUpgradeTo,
        is TdApi.MessageChatUpgradeFrom,
        is TdApi.MessageChatSetMessageAutoDeleteTime,
        is TdApi.MessageChatSetTheme,
        is TdApi.MessageChatSetBackground,
        is TdApi.MessageCustomServiceAction,
        -> true
        else -> false
    }

    private fun cacheUser(user: TdApi.User): UserProfile {
        val profile = user.toUserProfile()
        userCache[profile.id] = profile
        val smallPhoto = user.profilePhoto?.small?.takeIf { it.id > 0 }
        if (smallPhoto != null) {
            userAvatarCache[profile.id] = smallPhoto.id to smallPhoto.toLocalPathOrNull()
        } else {
            userAvatarCache.remove(profile.id)
        }
        updateUserStatus(
            userId = profile.id,
            status = user.status,
        )
        return profile
    }

    private fun updateUserStatus(userId: Long, status: TdApi.UserStatus?) {
        if (userId <= 0L) return
        val presence = status.toTelegramUserPresence()
        _userPresences.update { current ->
            if (current[userId] == presence) current else current + (userId to presence)
        }
        updateOnlineStatus(
            userId = userId,
            isOnline = presence is TelegramUserPresence.Online,
        )
    }

    private fun handleUpdateChatAction(update: TdApi.UpdateChatAction) {
        val chatId = update.chatId
        val action = update.action
        if (action is TdApi.ChatActionCancel) {
            clearActiveChatAction(chatId)
            return
        }
        val mappedAction = action.toTelegramChatActionType() ?: return
        val senderUserId = (update.senderId as? TdApi.MessageSenderUser)?.userId ?: return
        val user = userCache[senderUserId]
        val senderName = if (user != null) {
            listOf(user.firstName, user.lastName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { user.username?.let { "@$it" } ?: "Someone" }
        } else {
            "Someone"
        }
        val activeAction = TelegramActiveChatAction(
            chatId = chatId,
            senderUserId = senderUserId,
            senderName = senderName,
            action = mappedAction,
        )
        chatActionClearJobs.remove(chatId)?.cancel()
        _activeChatActions.update { current -> current + (chatId to activeAction) }
        lateinit var clearJob: Job
        clearJob = externalScope.launch {
            delay(CHAT_ACTION_AUTO_CLEAR_MS)
            _activeChatActions.update { current ->
                if (current[chatId] == activeAction) current - chatId else current
            }
            chatActionClearJobs.remove(chatId, clearJob)
        }
        val previousJob = chatActionClearJobs.put(chatId, clearJob)
        if (previousJob != null && previousJob !== clearJob) {
            previousJob.cancel()
        }
    }

    private fun clearActiveChatAction(chatId: Long) {
        chatActionClearJobs.remove(chatId)?.cancel()
        _activeChatActions.update { current ->
            if (chatId in current) current - chatId else current
        }
    }

    private fun updateOnlineStatus(userId: Long, isOnline: Boolean) {
        if (userId <= 0L) return
        val effectiveOnline = isOnline && userCache[userId]?.type != UserType.BOT
        _onlineUserIds.update { current ->
            if (effectiveOnline) current + userId else current - userId
        }
        _cachedChats.update { list ->
            var changed = false
            val updated = list.map { summary ->
                val targetOnline = if (summary.isBot) false else effectiveOnline
                if (summary.kind == TelegramChatKind.PRIVATE &&
                    summary.peerUserId == userId &&
                    summary.isOnline != targetOnline
                ) {
                    changed = true
                    summary.copy(isOnline = targetOnline)
                } else {
                    summary
                }
            }
            if (changed) updated else list
        }
    }

    private fun updateAvatarCacheForFile(fileId: Int, localPath: String) {
        if (fileId <= 0 || localPath.isBlank()) return
        userAvatarCache.entries.forEach { (uid, entry) ->
            if (entry.first == fileId && entry.second != localPath) {
                userAvatarCache[uid] = fileId to localPath
            }
        }
    }

    private fun collectReactorUserIds(interactionInfo: TdApi.MessageInteractionInfo?): List<Long> =
        interactionInfo?.reactions?.reactions
            ?.filterNotNull()
            ?.flatMap { it.extractRecentReactorUserIds() }
            ?.distinct()
            .orEmpty()

    private fun pendingAvatarFileIdsForUsers(userIds: List<Long>): List<Int> =
        userIds.mapNotNull { uid ->
            val entry = userAvatarCache[uid]
            if (entry != null && entry.first > 0 && entry.second.isNullOrBlank()) entry.first else null
        }.distinct()

    private suspend fun downloadUserAvatarDeduped(fileId: Int): String? {
        if (fileId <= 0) return null
        val deferred = inFlightAvatarDownloads[fileId] ?: run {
            val created = externalScope.async {
                try {
                    downloadFile(fileId)?.takeIf { it.isNotBlank() }?.also { path ->
                        updateAvatarCacheForFile(fileId, path)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
            val existing = inFlightAvatarDownloads.putIfAbsent(fileId, created)
            if (existing != null) {
                created.cancel()
                existing
            } else {
                created
            }
        }
        return try {
            deferred.await()
        } finally {
            inFlightAvatarDownloads.remove(fileId, deferred)
        }
    }

    private fun resolveReactionSender(userId: Long): TelegramReactionSender {
        val user = userCache[userId]
        val displayName = if (user != null) {
            listOf(user.firstName, user.lastName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { user.username?.let { "@$it" } ?: "User $userId" }
        } else {
            "User $userId"
        }
        val avatarEntry = userAvatarCache[userId]
        val avatarFileId = avatarEntry?.first?.takeIf { it > 0 }
        val avatarLocalPath = avatarEntry?.second?.takeIf { it.isNotBlank() }
        return TelegramReactionSender(
            userId = userId,
            displayName = displayName,
            avatarLocalPath = avatarLocalPath,
            avatarFileId = avatarFileId,
        )
    }

    private fun emitReactionUpdate(update: TelegramReactionUpdate) {
        if (!_reactionUpdates.tryEmit(update)) {
            externalScope.launch {
                _reactionUpdates.emit(update)
            }
        }
    }

    private fun handleUpdateMessageInteractionInfo(update: TdApi.UpdateMessageInteractionInfo) {
        val key = update.chatId to update.messageId
        val seq = reactionUpdateSeq.incrementAndGet()
        latestReactionSeq[key] = seq
        latestInteractionInfo[key] = CachedInteractionInfo(
            info = update.interactionInfo,
            fromLiveUpdate = true,
            seq = seq,
        )

        val reactorUserIds = collectReactorUserIds(update.interactionInfo)
        val missingUserIds = reactorUserIds.filter { !userCache.containsKey(it) }

        if (missingUserIds.isEmpty()) {
            val mapped = update.interactionInfo.extractReactions(
                resolveReactionSender = ::resolveReactionSender,
            )
            emitReactionUpdate(
                TelegramReactionUpdate(
                    chatId = update.chatId,
                    messageId = update.messageId,
                    reactions = mapped,
                ),
            )
            val pendingFileIds = pendingAvatarFileIdsForUsers(reactorUserIds)
            if (pendingFileIds.isNotEmpty()) {
                externalScope.launch {
                    val anyDownloaded = coroutineScope {
                        pendingFileIds.map { fid -> async { downloadUserAvatarDeduped(fid) } }.awaitAll()
                    }.any { !it.isNullOrBlank() }
                    if (anyDownloaded && latestReactionSeq[key] == seq) {
                        val refreshed = latestInteractionInfo[key]?.info.extractReactions(
                            resolveReactionSender = ::resolveReactionSender,
                        )
                        _reactionUpdates.emit(
                            TelegramReactionUpdate(
                                chatId = update.chatId,
                                messageId = update.messageId,
                                reactions = refreshed,
                            ),
                        )
                    }
                }
            }
        } else {
            externalScope.launch {
                coroutineScope {
                    missingUserIds.map { uid ->
                        async {
                            try {
                                getUser(uid)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    }.awaitAll()
                }
                if (latestReactionSeq[key] != seq) return@launch
                val mapped = latestInteractionInfo[key]?.info.extractReactions(
                    resolveReactionSender = ::resolveReactionSender,
                )
                _reactionUpdates.emit(
                    TelegramReactionUpdate(
                        chatId = update.chatId,
                        messageId = update.messageId,
                        reactions = mapped,
                    ),
                )
                val pendingFileIds = pendingAvatarFileIdsForUsers(reactorUserIds)
                if (pendingFileIds.isNotEmpty()) {
                    val anyDownloaded = coroutineScope {
                        pendingFileIds.map { fid -> async { downloadUserAvatarDeduped(fid) } }.awaitAll()
                    }.any { !it.isNullOrBlank() }
                    if (anyDownloaded && latestReactionSeq[key] == seq) {
                        val refreshed = latestInteractionInfo[key]?.info.extractReactions(
                            resolveReactionSender = ::resolveReactionSender,
                        )
                        _reactionUpdates.emit(
                            TelegramReactionUpdate(
                                chatId = update.chatId,
                                messageId = update.messageId,
                                reactions = refreshed,
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun mapTdMessage(
        message: TdApi.Message,
        fallbackChatTitle: String,
        interactionInfoOverride: TdApi.MessageInteractionInfo? = message.interactionInfo,
        failedAvatarFileIds: MutableSet<Int> = mutableSetOf(),
    ): TelegramChatMessage {
        var senderAvatarFileId: Int? = null
        var senderAvatarLocalPath: String? = null
        val (senderUserId, senderName) = when (val sender = message.senderId) {
            is TdApi.MessageSenderUser -> {
                val userId = sender.userId
                val user = userCache[userId] ?: try {
                    getUser(userId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                val avatar = userAvatarCache[userId]
                senderAvatarFileId = avatar?.first
                senderAvatarLocalPath = avatar?.second
                val formattedName = if (user != null) {
                    listOf(user.firstName, user.lastName)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { user.username?.let { "@$it" } ?: "User $userId" }
                } else {
                    "User $userId"
                }
                userId to formattedName
            }
            is TdApi.MessageSenderChat -> {
                val name = chatCache[sender.chatId]?.title?.takeIf { it.isNotBlank() }
                    ?: fallbackChatTitle.ifBlank { "Channel" }
                null to name
            }
            else -> {
                null to fallbackChatTitle.ifBlank { "Unknown" }
            }
        }

        val reactorUserIds = collectReactorUserIds(interactionInfoOverride)
        val missingReactorIds = reactorUserIds.filter { !userCache.containsKey(it) }
        if (missingReactorIds.isNotEmpty()) {
            coroutineScope {
                missingReactorIds.map { uid ->
                    async {
                        try {
                            getUser(uid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }.awaitAll()
            }
        }

        val pendingReactorFileIds = pendingAvatarFileIdsForUsers(reactorUserIds)
            .filter { it !in failedAvatarFileIds }
        if (pendingReactorFileIds.isNotEmpty()) {
            val key = message.chatId to message.id
            val existingCached = latestInteractionInfo[key]
            val seq = if (existingCached != null && existingCached.fromLiveUpdate) {
                existingCached.seq
            } else {
                val nextSeq = reactionUpdateSeq.incrementAndGet()
                latestReactionSeq[key] = nextSeq
                latestInteractionInfo[key] = CachedInteractionInfo(
                    info = interactionInfoOverride,
                    fromLiveUpdate = false,
                    seq = nextSeq,
                )
                nextSeq
            }
            externalScope.launch {
                val results = coroutineScope {
                    pendingReactorFileIds.map { fid ->
                        async { fid to downloadUserAvatarDeduped(fid) }
                    }.awaitAll()
                }
                results.forEach { (fid, path) ->
                    if (path.isNullOrBlank()) {
                        failedAvatarFileIds.add(fid)
                    }
                }
                val anyDownloaded = results.any { (_, path) -> !path.isNullOrBlank() }
                if (anyDownloaded && latestReactionSeq[key] == seq) {
                    val refreshed = latestInteractionInfo[key]?.info.extractReactions(
                        resolveReactionSender = ::resolveReactionSender,
                    )
                    _reactionUpdates.emit(
                        TelegramReactionUpdate(
                            chatId = message.chatId,
                            messageId = message.id,
                            reactions = refreshed,
                        ),
                    )
                }
            }
        }

        val content = message.content
        val media = content.extractMediaInfo()
        val isAnimatedEmoji = content is TdApi.MessageAnimatedEmoji
        val isLargeEmoji = isAnimatedEmoji && (media == null || media.kind == TelegramMediaKind.NONE)
        val isServiceMessage = content.isServiceMessageContent()
        val cachedMarkup = editedReplyMarkups[message.chatId to message.id]
        val effectiveReplyMarkup = if (cachedMarkup != null && cachedMarkup.editDate >= message.editDate) {
            cachedMarkup.replyMarkup
        } else {
            message.replyMarkup
        }

        return TelegramChatMessage(
            id = message.id,
            chatId = message.chatId,
            senderName = senderName,
            senderUserId = senderUserId,
            text = content.extractMessageSnippet(
                isOutgoing = message.isOutgoing,
                senderName = senderName,
            ),
            timestampEpochMs = message.date.toLong() * 1000L,
            isOutgoing = message.isOutgoing,
            isMediaPlaceholder = content !is TdApi.MessageText && !isAnimatedEmoji && !isServiceMessage,
            media = media,
            replyToMessageId = (message.replyTo as? TdApi.MessageReplyToMessage)?.messageId?.takeIf { it > 0L },
            reactions = interactionInfoOverride.extractReactions(
                resolveReactionSender = ::resolveReactionSender,
            ),
            senderAvatarFileId = senderAvatarFileId,
            senderAvatarLocalPath = senderAvatarLocalPath,
            linkPreview = content.extractLinkPreview(),
            canBeEdited = !isServiceMessage && message.isOutgoing && !message.isSendingPending() && (
                content is TdApi.MessageText ||
                    content is TdApi.MessagePhoto ||
                    content is TdApi.MessageVideo ||
                    content is TdApi.MessageAnimation ||
                    content is TdApi.MessageDocument
                ),
            canBeDeletedForAll = message.isOutgoing,
            isPending = message.isSendingPending(),
            isEdited = message.isEditedMessage() || (editedMessageDates[message.chatId to message.id] ?: 0) > 0,
            isPinned = message.isPinned,
            isAnimatedEmoji = isAnimatedEmoji,
            isLargeEmoji = isLargeEmoji,
            inlineKeyboard = effectiveReplyMarkup.extractInlineKeyboard(),
            replyKeyboard = effectiveReplyMarkup.extractReplyKeyboard(),
            removesReplyKeyboard = effectiveReplyMarkup.isRemoveReplyKeyboard(),
            isServiceMessage = isServiceMessage,
        )
    }

    private suspend fun resolveSenderName(
        senderId: TdApi.MessageSender?,
        fallbackChatTitle: String,
    ): String = when (senderId) {
        is TdApi.MessageSenderUser -> {
            val userId = senderId.userId
            val user = userCache[userId] ?: try {
                getUser(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (user != null) {
                listOf(user.firstName, user.lastName)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { user.username?.let { "@$it" } ?: "User $userId" }
            } else {
                "User $userId"
            }
        }
        is TdApi.MessageSenderChat -> {
            val chat = chatCache[senderId.chatId] ?: try {
                getOrFetchChat(senderId.chatId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            chat?.title?.takeIf { it.isNotBlank() }
                ?: fallbackChatTitle.ifBlank { "Channel" }
        }
        else -> fallbackChatTitle.ifBlank { "Unknown" }
    }

    private suspend fun getOrFetchChat(chatId: Long): TdApi.Chat? {
        chatCache[chatId]?.let { return it }
        return try {
            sendQuery<TdApi.Chat>(TdApi.GetChat(chatId)).also { chat ->
                chatCache[chat.id] = chat
            }
        } catch (e: TdLibException) {
            if (e.code == 400 || e.code == 404) {
                null
            } else {
                throw e
            }
        }
    }

    private suspend fun mapChatSummary(
        chat: TdApi.Chat,
        onlineIds: Set<Long>,
    ): TelegramChatSummary {
        val peerUserId = (chat.type as? TdApi.ChatTypePrivate)?.userId
        val isBot = peerUserId != null && userCache[peerUserId]?.type == UserType.BOT
        return chat.toTelegramChatSummary(
            onlineUserIds = onlineIds,
            memberCount = fetchChatMemberCount(chat),
            isBot = isBot,
            resolveSenderName = { msg -> resolveChatLastMessageSenderName(chat, msg) },
            resolveDownloadedFilePath = { fileId -> downloadedFilePathCache[fileId] },
        )
    }

    private suspend fun fetchChatMemberCount(chat: TdApi.Chat): Int? = when (val chatType = chat.type) {
        is TdApi.ChatTypeBasicGroup -> {
            runCatching {
                sendQuery<TdApi.BasicGroup>(TdApi.GetBasicGroup(chatType.basicGroupId)).memberCount
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }?.takeIf { it > 0 }
        }
        is TdApi.ChatTypeSupergroup -> {
            runCatching {
                sendQuery<TdApi.Supergroup>(TdApi.GetSupergroup(chatType.supergroupId)).memberCount
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }?.takeIf { it > 0 }
        }
        else -> null
    }

    private fun resolveChatLastMessageSenderName(
        chat: TdApi.Chat,
        message: TdApi.Message,
    ): String? = when (val sender = message.senderId) {
        is TdApi.MessageSenderUser -> {
            val user = userCache[sender.userId] ?: return null
            user.firstName.trim()
                .ifBlank { user.lastName.trim() }
                .ifBlank { user.username?.trim()?.let { "@$it" }.orEmpty() }
                .takeIf { it.isNotBlank() }
        }
        is TdApi.MessageSenderChat -> {
            if (sender.chatId == chat.id) {
                null
            } else {
                chatCache[sender.chatId]?.title?.trim()?.takeIf { it.isNotBlank() }
            }
        }
        else -> null
    }

    private fun enqueueMissingInboxThumbnails(summaries: List<TelegramChatSummary>) {
        val missingFileIds = summaries
            .mapNotNull { summary ->
                val fileId = summary.lastMessageThumbnailFileId
                if (fileId != null && fileId > 0 && summary.lastMessageThumbnailPath.isNullOrBlank()) {
                    fileId
                } else {
                    null
                }
            }
            .distinct()
            .filter { fileId ->
                !downloadedFilePathCache.containsKey(fileId) &&
                    inFlightInboxThumbnailDownloads.add(fileId)
            }
        if (missingFileIds.isEmpty()) return

        externalScope.launch {
            var anyDownloaded = false
            try {
                coroutineScope {
                    missingFileIds.map { fileId ->
                        async {
                            try {
                                val path = downloadFile(fileId)
                                if (!path.isNullOrBlank()) {
                                    downloadedFilePathCache[fileId] = path
                                    anyDownloaded = true
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                // Best-effort lightweight background thumbnail download
                            } finally {
                                inFlightInboxThumbnailDownloads.remove(fileId)
                            }
                        }
                    }.awaitAll()
                }
                if (anyDownloaded) {
                    val updatedChatIds = mutableListOf<Long>()
                    _cachedChats.update { current ->
                        current.map { summary ->
                            val fileId = summary.lastMessageThumbnailFileId
                            val cachedPath = if (fileId != null) downloadedFilePathCache[fileId] else null
                            if (!cachedPath.isNullOrBlank() && summary.lastMessageThumbnailPath != cachedPath) {
                                updatedChatIds += summary.chatId
                                summary.copy(lastMessageThumbnailPath = cachedPath)
                            } else {
                                summary
                            }
                        }
                    }
                    updatedChatIds.forEach { _chatUpdates.tryEmit(it) }
                }
            } catch (e: CancellationException) {
                missingFileIds.forEach { inFlightInboxThumbnailDownloads.remove(it) }
                throw e
            }
        }
    }

    private fun buildNotificationSettings(
        chatId: Long,
        muteForSeconds: Int,
    ): TdApi.ChatNotificationSettings {
        val existing = chatCache[chatId]?.notificationSettings
        return TdApi.ChatNotificationSettings().apply {
            useDefaultMuteFor = false
            muteFor = muteForSeconds
            if (existing != null) {
                useDefaultSound = existing.useDefaultSound
                soundId = existing.soundId
                useDefaultShowPreview = existing.useDefaultShowPreview
                showPreview = existing.showPreview
                useDefaultMuteStories = existing.useDefaultMuteStories
                muteStories = existing.muteStories
                useDefaultStorySound = existing.useDefaultStorySound
                storySoundId = existing.storySoundId
                useDefaultShowStoryPoster = existing.useDefaultShowStoryPoster
                showStoryPoster = existing.showStoryPoster
                useDefaultDisablePinnedMessageNotifications = existing.useDefaultDisablePinnedMessageNotifications
                disablePinnedMessageNotifications = existing.disablePinnedMessageNotifications
                useDefaultDisableMentionNotifications = existing.useDefaultDisableMentionNotifications
                disableMentionNotifications = existing.disableMentionNotifications
            } else {
                useDefaultSound = true
                useDefaultShowPreview = true
                useDefaultMuteStories = true
                useDefaultStorySound = true
                useDefaultShowStoryPoster = true
                useDefaultDisablePinnedMessageNotifications = true
                useDefaultDisableMentionNotifications = true
            }
        }
    }

    private fun resetReadyGateLocked(clearPendingMessages: Boolean) {
        authGeneration++
        isReadyAndWarmed = false
        isDrainingMessages = false
        drainingGeneration = -1L
        if (clearPendingMessages) {
            pendingMessages.clear()
        }
    }

    private fun isCurrentGeneration(expectedGeneration: Long): Boolean =
        synchronized(stateLock) { authGeneration == expectedGeneration }

    private suspend inline fun <reified R : TdApi.Object> sendQuery(query: TdApi.Function<*>): R {
        val client = rawClient ?: throw TdLibException(-1, "TDLib client is not initialized")
        val result = sendRawObject(client, query)
        if (result is R) {
            return result
        }
        throw TdLibException(
            code = -1,
            errorMessage = "Unexpected TDLib response: ${result::class.java.simpleName}",
        )
    }

    private suspend fun sendUnitQuery(query: TdApi.Function<*>) {
        val client = rawClient ?: throw TdLibException(-1, "TDLib client is not initialized")
        sendUnitQueryWithClient(client, query)
    }

    private suspend fun sendUnitQueryWithClient(
        client: TdRawClient,
        query: TdApi.Function<*>,
    ) {
        sendRawObject(client, query)
    }

    private suspend fun sendRawObject(
        client: TdRawClient,
        query: TdApi.Function<*>,
    ): TdApi.Object = suspendCancellableCoroutine { continuation ->
        val completed = AtomicBoolean(false)
        try {
            client.send(
                query = query,
                onResult = { result ->
                    if (!completed.compareAndSet(false, true)) return@send
                    if (result is TdApi.Error) {
                        continuation.resumeWithException(
                            TdLibException(
                                code = result.code,
                                errorMessage = result.message.orEmpty(),
                            ),
                        )
                    } else {
                        continuation.resume(result)
                    }
                },
                onException = { ex ->
                    if (!completed.compareAndSet(false, true)) return@send
                    continuation.resumeWithException(ex)
                },
            )
        } catch (t: Throwable) {
            if (completed.compareAndSet(false, true)) {
                continuation.resumeWithException(t)
            }
        }
    }

    private companion object {
        const val CHAT_ACTION_AUTO_CLEAR_MS = 6_000L
    }
}
