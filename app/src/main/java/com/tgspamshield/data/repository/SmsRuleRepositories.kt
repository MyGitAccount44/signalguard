package com.tgspamshield.data.repository

import com.tgspamshield.data.local.SmsRuleDao
import com.tgspamshield.data.local.toDomain
import com.tgspamshield.data.local.toEntity
import com.tgspamshield.domain.sms.SmsBlockedSender
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsRuleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class RoomSmsRuleRepository(
    private val dao: SmsRuleDao,
) : SmsRuleRepository {

    override fun observeRules(): Flow<List<SmsFilterRule>> =
        dao.observeRules().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getRules(): List<SmsFilterRule> =
        dao.getRules().map { it.toDomain() }

    override suspend fun upsert(rule: SmsFilterRule): Long {
        val entity = if (rule.id <= 0L) rule.copy(id = 0L).toEntity() else rule.toEntity()
        return dao.upsertRule(entity)
    }

    override suspend fun delete(ruleId: Long) {
        dao.deleteRule(ruleId)
    }

    override suspend fun setEnabled(ruleId: Long, enabled: Boolean) {
        dao.setRuleEnabled(ruleId, enabled)
    }

    override fun observeBlockedSenders(): Flow<List<SmsBlockedSender>> =
        dao.observeBlockedSenders().map { entities -> entities.map { it.toDomain() } }

    override suspend fun isSenderBlocked(normalizedAddress: String): Boolean =
        dao.isSenderBlocked(normalizedAddress)

    override suspend fun blockSender(sender: SmsBlockedSender) {
        dao.blockSender(sender.toEntity())
    }

    override suspend fun unblockSender(normalizedAddress: String) {
        dao.unblockSender(normalizedAddress)
    }
}

class InMemorySmsRuleRepository(
    initialRules: List<SmsFilterRule> = emptyList(),
    initialBlocked: List<SmsBlockedSender> = emptyList(),
) : SmsRuleRepository {

    private val mutex = Mutex()
    private val nextId = AtomicLong(1L)
    private val rulesFlow: MutableStateFlow<List<SmsFilterRule>>
    private val blockedFlow: MutableStateFlow<Map<String, SmsBlockedSender>>

    init {
        val maxPositiveId = initialRules.maxOfOrNull { it.id }?.takeIf { it > 0L } ?: 0L
        nextId.set(maxPositiveId + 1L)
        val normalizedInitialRules = initialRules
            .map { rule ->
                if (rule.id <= 0L) rule.copy(id = nextId.getAndIncrement()) else rule
            }
            .sortedBy { it.id }
        rulesFlow = MutableStateFlow(normalizedInitialRules)
        blockedFlow = MutableStateFlow(initialBlocked.associateBy { it.normalizedAddress })
    }

    override fun observeRules(): Flow<List<SmsFilterRule>> = rulesFlow.asStateFlow()

    override suspend fun getRules(): List<SmsFilterRule> = rulesFlow.value

    override suspend fun upsert(rule: SmsFilterRule): Long {
        return mutex.withLock {
            val assignedId = if (rule.id <= 0L) {
                nextId.getAndIncrement()
            } else {
                if (rule.id >= nextId.get()) {
                    nextId.set(rule.id + 1L)
                }
                rule.id
            }
            val stored = if (rule.id == assignedId) rule else rule.copy(id = assignedId)
            rulesFlow.value = (rulesFlow.value.filterNot { it.id == assignedId } + stored)
                .sortedBy { it.id }
            assignedId
        }
    }

    override suspend fun delete(ruleId: Long) {
        mutex.withLock {
            rulesFlow.value = rulesFlow.value.filterNot { it.id == ruleId }
        }
    }

    override suspend fun setEnabled(ruleId: Long, enabled: Boolean) {
        mutex.withLock {
            rulesFlow.value = rulesFlow.value.map { rule ->
                if (rule.id == ruleId) rule.copy(enabled = enabled) else rule
            }
        }
    }

    override fun observeBlockedSenders(): Flow<List<SmsBlockedSender>> =
        blockedFlow.map { map ->
            map.values.sortedByDescending { it.blockedAtEpochMs }
        }

    override suspend fun isSenderBlocked(normalizedAddress: String): Boolean =
        blockedFlow.value.containsKey(normalizedAddress)

    override suspend fun blockSender(sender: SmsBlockedSender) {
        blockedFlow.update { current ->
            current + (sender.normalizedAddress to sender)
        }
    }

    override suspend fun unblockSender(normalizedAddress: String) {
        blockedFlow.update { current ->
            current - normalizedAddress
        }
    }
}
