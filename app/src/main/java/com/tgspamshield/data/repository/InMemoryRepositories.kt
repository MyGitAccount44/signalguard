package com.tgspamshield.data.repository

import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.domain.model.clampMessageCornerRadiusDp
import com.tgspamshield.domain.model.clampMessageTextSizeSp
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.matchesSmsSenderKey
import com.tgspamshield.domain.sms.normalizeSmsSenderKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class InMemorySettingsRepository(initial: ShieldSettings = ShieldSettings()) : SettingsRepository {
    private val stateFlow = MutableStateFlow(initial)

    override val settings: StateFlow<ShieldSettings> = stateFlow.asStateFlow()

    override suspend fun getSettings(): ShieldSettings = stateFlow.value

    override suspend fun setProtectionEnabled(enabled: Boolean) {
        stateFlow.update { it.copy(protectionEnabled = enabled) }
    }

    override suspend fun setEnforcementMode(mode: EnforcementMode) {
        stateFlow.update { it.copy(enforcementMode = mode) }
    }

    override suspend fun setAllowMutualGroupMembers(allow: Boolean) {
        stateFlow.update { it.copy(allowMutualGroupMembers = allow) }
    }

    override suspend fun setAutoLeaveStrangerGroups(autoLeave: Boolean) {
        stateFlow.update { it.copy(autoLeaveStrangerGroups = autoLeave) }
    }

    override suspend fun setBlockStrangerGroupInviter(blockInviter: Boolean) {
        stateFlow.update { it.copy(blockStrangerGroupInviter = blockInviter) }
    }

    override suspend fun setActivatedAtEpochSec(epochSec: Long) {
        stateFlow.update { it.copy(activatedAtEpochSec = epochSec) }
    }

    override suspend fun updateLastProcessedMessageEpochSec(epochSec: Long) {
        stateFlow.update { current ->
            if (epochSec > current.lastProcessedMessageEpochSec) {
                current.copy(lastProcessedMessageEpochSec = epochSec)
            } else {
                current
            }
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        stateFlow.update { it.copy(onboardingCompleted = completed) }
    }

    override suspend fun setNotifyAllowedDms(enabled: Boolean) {
        stateFlow.update { it.copy(notifyAllowedDms = enabled) }
    }

    override suspend fun setSmsProtectionEnabled(enabled: Boolean) {
        stateFlow.update { it.copy(smsProtectionEnabled = enabled) }
    }

    override suspend fun setSmsSkipSavedContacts(skip: Boolean) {
        stateFlow.update { it.copy(smsSkipSavedContacts = skip) }
    }

    override suspend fun setUnifiedInboxEnabled(enabled: Boolean) {
        stateFlow.update { it.copy(unifiedInboxEnabled = enabled) }
    }

    override suspend fun setDefaultReactionEmoji(emoji: String) {
        val sanitized = emoji.trim().ifEmpty { "❤️" }
        stateFlow.update { it.copy(defaultReactionEmoji = sanitized) }
    }

    override suspend fun setSmsThreadMuted(threadId: Long, muted: Boolean) {
        if (threadId <= 0L) return
        stateFlow.update { current ->
            val updatedMuted = if (muted) {
                current.mutedSmsThreadIds + threadId
            } else {
                current.mutedSmsThreadIds - threadId
            }
            current.copy(mutedSmsThreadIds = updatedMuted)
        }
    }

    override suspend fun setSmsAllowedSenders(senders: Set<String>) {
        val normalized = senders.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }.toSet()
        stateFlow.update { it.copy(smsAllowedSenders = normalized) }
    }

    override suspend fun addSmsAllowedSender(sender: String) {
        val key = normalizeSmsSenderKey(sender)
        if (key.isEmpty()) return
        stateFlow.update { current ->
            current.copy(smsAllowedSenders = current.smsAllowedSenders + key)
        }
    }

    override suspend fun removeSmsAllowedSender(sender: String) {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return
        stateFlow.update { current ->
            current.copy(
                smsAllowedSenders = current.smsAllowedSenders.filterNot { entry ->
                    entry == trimmed || matchesSmsSenderKey(entry, trimmed)
                }.toSet(),
            )
        }
    }

    override suspend fun setSmsBlockedSenders(senders: Set<String>) {
        val normalized = senders.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }.toSet()
        stateFlow.update { it.copy(smsBlockedSenders = normalized) }
    }

    override suspend fun addSmsBlockedSender(sender: String) {
        val key = normalizeSmsSenderKey(sender)
        if (key.isEmpty()) return
        stateFlow.update { current ->
            current.copy(smsBlockedSenders = current.smsBlockedSenders + key)
        }
    }

    override suspend fun removeSmsBlockedSender(sender: String) {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return
        stateFlow.update { current ->
            current.copy(
                smsBlockedSenders = current.smsBlockedSenders.filterNot { entry ->
                    entry == trimmed || matchesSmsSenderKey(entry, trimmed)
                }.toSet(),
            )
        }
    }

    override suspend fun setColorTheme(theme: AppColorTheme) {
        stateFlow.update { it.copy(colorTheme = theme) }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        stateFlow.update { it.copy(themeMode = mode) }
    }

    override suspend fun setMessageTextSizeSp(sizeSp: Int) {
        stateFlow.update { it.copy(messageTextSizeSp = clampMessageTextSizeSp(sizeSp)) }
    }

    override suspend fun setMessageCornerRadiusDp(radiusDp: Int) {
        stateFlow.update { it.copy(messageCornerRadiusDp = clampMessageCornerRadiusDp(radiusDp)) }
    }

    override suspend fun setChatBackgroundPattern(pattern: ChatBackgroundPattern) {
        stateFlow.update { it.copy(chatBackgroundPattern = pattern) }
    }

    override suspend fun setCustomWallpaperPath(path: String) {
        stateFlow.update { it.copy(customWallpaperPath = path.trim()) }
    }

    override suspend fun setGradientBubblesEnabled(enabled: Boolean) {
        stateFlow.update { it.copy(gradientBubblesEnabled = enabled) }
    }

    override suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        stateFlow.update { it.copy(autoCheckUpdatesEnabled = enabled) }
    }

    override suspend fun setIncludeBetaUpdates(enabled: Boolean) {
        stateFlow.update { it.copy(includeBetaUpdates = enabled) }
    }

    override suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        stateFlow.update { it.copy(lastUpdateCheckEpochMs = epochMs.coerceAtLeast(0L)) }
    }

    override suspend fun setSkippedUpdateVersion(versionName: String) {
        stateFlow.update { it.copy(skippedUpdateVersion = versionName.trim()) }
    }

    override suspend fun updateSettings(transform: (ShieldSettings) -> ShieldSettings) {
        stateFlow.update { current ->
            val updated = transform(current)
            updated.copy(
                messageTextSizeSp = clampMessageTextSizeSp(updated.messageTextSizeSp),
                messageCornerRadiusDp = clampMessageCornerRadiusDp(updated.messageCornerRadiusDp),
            )
        }
    }
}


class InMemoryAllowlistRepository(initial: List<AllowedUser> = emptyList()) : AllowlistRepository {
    private val usersMap = MutableStateFlow<Map<Long, AllowedUser>>(
        initial.associateBy { it.userId }
    )

    override fun observeAll(): Flow<List<AllowedUser>> {
        return usersMap.map { map ->
            map.values.sortedByDescending { it.addedAtEpochMs }
        }
    }

    override suspend fun isAllowed(userId: Long): Boolean {
        return usersMap.value.containsKey(userId)
    }

    override suspend fun add(user: AllowedUser) {
        usersMap.update { current ->
            current + (user.userId to user)
        }
    }

    override suspend fun remove(userId: Long) {
        usersMap.update { current ->
            current - userId
        }
    }
}

class InMemoryBlockedEventRepository : BlockedEventRepository {
    private val mutex = Mutex()
    private val nextId = AtomicLong(1L)
    private val eventsFlow = MutableStateFlow<List<BlockedEvent>>(emptyList())

    override fun observeAll(): Flow<List<BlockedEvent>> = eventsFlow.asStateFlow()

    override suspend fun getAll(): List<BlockedEvent> = eventsFlow.value

    override fun observeCountSince(sinceEpochMs: Long): Flow<Int> =
        eventsFlow.map { events -> events.count { it.createdAtEpochMs >= sinceEpochMs } }

    override fun observeTotalCount(): Flow<Int> =
        eventsFlow.map { it.size }

    override suspend fun insert(event: BlockedEvent): Long {
        return mutex.withLock {
            val assignedId = if (event.id > 0L) event.id else nextId.getAndIncrement()
            if (assignedId >= nextId.get()) {
                nextId.set(assignedId + 1L)
            }
            val eventToInsert = if (event.id == assignedId) event else event.copy(id = assignedId)

            val updated = (eventsFlow.value + eventToInsert).sortedWith(
                compareByDescending<BlockedEvent> { it.createdAtEpochMs }
                    .thenByDescending { it.id }
            )
            eventsFlow.value = updated
            assignedId
        }
    }

    override suspend fun markUnblocked(eventId: Long) {
        mutex.withLock {
            eventsFlow.value = eventsFlow.value.map { event ->
                if (event.id == eventId) event.copy(unblocked = true) else event
            }
        }
    }

    override suspend fun clearAll() {
        mutex.withLock {
            eventsFlow.value = emptyList()
        }
    }

    override suspend fun prune(olderThanEpochMs: Long, maxRows: Int) {
        mutex.withLock {
            eventsFlow.value = eventsFlow.value
                .filter { it.createdAtEpochMs >= olderThanEpochMs }
                .take(maxRows.coerceAtLeast(0))
        }
    }
}
