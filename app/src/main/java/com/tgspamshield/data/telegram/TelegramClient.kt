package com.tgspamshield.data.telegram

import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface TelegramClient {
    val authState: StateFlow<AuthState>
    val connectionState: StateFlow<ConnectionState>
    val incomingEvents: Flow<IncomingEvent>

    suspend fun initialize()
    suspend fun submitPhoneNumber(phoneNumber: String)
    suspend fun submitAuthCode(code: String)
    suspend fun submitPassword(password: String)
    suspend fun logOut()
    suspend fun close()

    suspend fun getCurrentUser(): UserProfile
    suspend fun getContacts(): List<UserProfile>
    suspend fun getUser(userId: Long): UserProfile?
    suspend fun hasPriorOutgoingMessage(chatId: Long): Boolean
    suspend fun getGroupsInCommonCount(userId: Long): Int
    suspend fun getInvitePrivacyContactsOnly(): Boolean

    suspend fun blockSender(userId: Long)
    suspend fun unblockSender(userId: Long)
    suspend fun deleteChatLocal(chatId: Long)
    suspend fun muteAndArchiveChat(chatId: Long)
    suspend fun unmuteAndUnarchiveChat(chatId: Long)
    suspend fun leaveChat(chatId: Long)
    suspend fun setInvitePrivacyContactsOnly()
}
