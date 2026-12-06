package com.tgspamshield.domain.filter

import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.FilterDecision
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FilterPipelineTest {

    private val pipeline = FilterPipeline()
    private val currentUserId = 1001L
    private val activatedAt = 1_700_000_000L

    private fun baseSettings(
        protectionEnabled: Boolean = true,
        enforcementMode: EnforcementMode = EnforcementMode.BLOCK_AND_DELETE,
        allowMutualGroupMembers: Boolean = false,
        activatedAtEpochSec: Long = activatedAt,
    ) = ShieldSettings(
        protectionEnabled = protectionEnabled,
        enforcementMode = enforcementMode,
        allowMutualGroupMembers = allowMutualGroupMembers,
        activatedAtEpochSec = activatedAtEpochSec,
    )

    private fun dmEvent(
        chatId: Long = 5000L,
        messageId: Long = 10L,
        senderUserId: Long = 5000L,
        messageEpochSec: Long = activatedAt + 60L,
        isOutgoing: Boolean = false,
        messageText: String = "hello stranger",
        hasReadOutboxHistory: Boolean = false,
    ) = PrivateMessageEvent(
        chatId = chatId,
        messageId = messageId,
        senderUserId = senderUserId,
        messageEpochSec = messageEpochSec,
        isOutgoing = isOutgoing,
        messageText = messageText,
        hasReadOutboxHistory = hasReadOutboxHistory,
    )

    @Test
    fun protectionDisabledAllowsImmediately() = runTest {
        var userCalls = 0
        val ctx = FilterContext(
            settings = baseSettings(protectionEnabled = false),
            currentUserId = currentUserId,
            userLookup = {
                userCalls++
                null
            },
        )

        val decision = pipeline.evaluate(dmEvent(), ctx)

        assertEquals(FilterDecision.Allow("protection_disabled"), decision)
        assertEquals(0, userCalls)
    }

    @Test
    fun timestampGuardAllowsZeroActivationAndPreActivationAndEvaluatesExactBoundary() = runTest {
        val zeroActivationCtx = FilterContext(
            settings = baseSettings(activatedAtEpochSec = 0L),
            currentUserId = currentUserId,
        )
        assertEquals(
            FilterDecision.Allow("pre_activation_message"),
            pipeline.evaluate(dmEvent(messageEpochSec = activatedAt + 100L), zeroActivationCtx),
        )

        val preActivationCtx = FilterContext(
            settings = baseSettings(activatedAtEpochSec = activatedAt),
            currentUserId = currentUserId,
        )
        assertEquals(
            FilterDecision.Allow("pre_activation_message"),
            pipeline.evaluate(dmEvent(messageEpochSec = activatedAt - 1L), preActivationCtx),
        )

        val exactBoundaryCtx = FilterContext(
            settings = baseSettings(activatedAtEpochSec = activatedAt),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "Stranger") },
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.BLOCK_AND_DELETE, "stranger_dm"),
            pipeline.evaluate(dmEvent(messageEpochSec = activatedAt), exactBoundaryCtx),
        )
    }

    @Test
    fun systemAndSelfSafetyGuardsAllowAllProtectedAccounts() = runTest {
        val ctx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            userLookup = { userId ->
                when (userId) {
                    9999L -> UserProfile(id = 9999L, firstName = "Support", isSupport = true)
                    else -> UserProfile(id = userId, firstName = "Other")
                }
            },
        )

        assertEquals(
            FilterDecision.Allow("outgoing"),
            pipeline.evaluate(dmEvent(senderUserId = 8888L, isOutgoing = true), ctx),
        )
        assertEquals(
            FilterDecision.Allow("saved_messages"),
            pipeline.evaluate(dmEvent(senderUserId = currentUserId), ctx),
        )
        assertEquals(
            FilterDecision.Allow("telegram_official"),
            pipeline.evaluate(dmEvent(senderUserId = 777000L), ctx),
        )
        assertEquals(
            FilterDecision.Allow("telegram_official"),
            pipeline.evaluate(dmEvent(senderUserId = 42777L), ctx),
        )
        assertEquals(
            FilterDecision.Allow("telegram_official"),
            pipeline.evaluate(dmEvent(senderUserId = 9999L), ctx),
        )
    }

    @Test
    fun localAllowlistPrecedesContactAndOtherRules() = runTest {
        val ctx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            localAllowlistLookup = { it == 5000L },
            userLookup = {
                UserProfile(id = it, firstName = "Alice", isContact = true, isMutualContact = true)
            },
        )

        val decision = pipeline.evaluate(dmEvent(senderUserId = 5000L), ctx)
        assertEquals(FilterDecision.Allow("local_allowlist"), decision)
    }

    @Test
    fun contactRuleAllowsContactAndMutualContactAndPrecedesPriorHistory() = runTest {
        val oneWayContactCtx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "OneWay", isContact = true) },
            priorOutgoingLookup = { true },
        )
        assertEquals(
            FilterDecision.Allow("telegram_contact"),
            pipeline.evaluate(dmEvent(senderUserId = 5001L), oneWayContactCtx),
        )

        val mutualContactCtx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "Mutual", isMutualContact = true) },
        )
        assertEquals(
            FilterDecision.Allow("telegram_contact"),
            pipeline.evaluate(dmEvent(senderUserId = 5002L), mutualContactCtx),
        )
    }

    @Test
    fun startedBotRuleAllowsStartedBotAndEnforcesUnsolicitedBotEvenWithMutualGroups() = runTest {
        val startedBotCtx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "GoodBot", type = UserType.BOT) },
            priorOutgoingLookup = { true },
        )
        assertEquals(
            FilterDecision.Allow("started_bot"),
            pipeline.evaluate(dmEvent(senderUserId = 6001L), startedBotCtx),
        )

        val unsolicitedBotCtx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "SpamBot", type = UserType.BOT) },
            priorOutgoingLookup = { false },
            mutualGroupsCountLookup = { 5 },
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.BLOCK_AND_DELETE, "stranger_dm"),
            pipeline.evaluate(dmEvent(senderUserId = 6002L), unsolicitedBotCtx),
        )
    }

    @Test
    fun priorHistoryRuleAllowsRegularUserAndUsesHasReadOutboxHistoryFastPath() = runTest {
        var priorOutgoingCalls = 0
        val lookupCtx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "Prior") },
            priorOutgoingLookup = {
                priorOutgoingCalls++
                true
            },
        )
        assertEquals(
            FilterDecision.Allow("prior_history"),
            pipeline.evaluate(dmEvent(senderUserId = 7001L, hasReadOutboxHistory = false), lookupCtx),
        )
        assertEquals(1, priorOutgoingCalls)

        var fastPathLookupCalls = 0
        val fastPathCtx = FilterContext(
            settings = baseSettings(),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "FastPath") },
            priorOutgoingLookup = {
                fastPathLookupCalls++
                false
            },
        )
        assertEquals(
            FilterDecision.Allow("prior_history"),
            pipeline.evaluate(dmEvent(senderUserId = 7002L, hasReadOutboxHistory = true), fastPathCtx),
        )
        assertEquals(0, fastPathLookupCalls)
    }

    @Test
    fun mutualGroupRuleEnforcesOrAllowsAccordingToSettingAndSharedCount() = runTest {
        var mutualLookupCallsWhenDisabled = 0
        val disabledCtx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = false),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "GroupMember") },
            mutualGroupsCountLookup = {
                mutualLookupCallsWhenDisabled++
                3
            },
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.BLOCK_AND_DELETE, "stranger_dm"),
            pipeline.evaluate(dmEvent(senderUserId = 8001L), disabledCtx),
        )
        assertEquals(0, mutualLookupCallsWhenDisabled)

        val sharedGroupCtx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "GroupMember") },
            mutualGroupsCountLookup = { 1 },
        )
        assertEquals(
            FilterDecision.Allow("mutual_group"),
            pipeline.evaluate(dmEvent(senderUserId = 8002L), sharedGroupCtx),
        )

        val zeroSharedGroupsCtx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "NoMutualGroup") },
            mutualGroupsCountLookup = { 0 },
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.BLOCK_AND_DELETE, "stranger_dm"),
            pipeline.evaluate(dmEvent(senderUserId = 8003L), zeroSharedGroupsCtx),
        )
    }

    @Test
    fun priorHistoryPrecedesMutualGroupRule() = runTest {
        var mutualLookupCalls = 0
        val ctx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "Both") },
            priorOutgoingLookup = { true },
            mutualGroupsCountLookup = {
                mutualLookupCalls++
                2
            },
        )

        val decision = pipeline.evaluate(dmEvent(senderUserId = 8100L), ctx)
        assertEquals(FilterDecision.Allow("prior_history"), decision)
        assertEquals(0, mutualLookupCalls)
    }

    @Test
    fun filterContextShortCircuitsExpensiveLookupsWhenEarlyRuleAllows() = runTest {
        suspend fun assertShortCircuits(
            senderId: Long,
            allowlisted: Boolean = false,
            isContact: Boolean = false,
            expectedReason: String,
        ) {
            var priorOutgoingCalls = 0
            var mutualGroupCalls = 0
            val ctx = FilterContext(
                settings = baseSettings(allowMutualGroupMembers = true),
                currentUserId = currentUserId,
                localAllowlistLookup = { allowlisted },
                userLookup = { UserProfile(id = it, firstName = "User", isContact = isContact) },
                priorOutgoingLookup = {
                    priorOutgoingCalls++
                    false
                },
                mutualGroupsCountLookup = {
                    mutualGroupCalls++
                    0
                },
            )
            val decision = pipeline.evaluate(dmEvent(senderUserId = senderId), ctx)
            assertEquals(FilterDecision.Allow(expectedReason), decision)
            assertEquals(0, priorOutgoingCalls)
            assertEquals(0, mutualGroupCalls)
        }

        assertShortCircuits(senderId = 777000L, expectedReason = "telegram_official")
        assertShortCircuits(senderId = 5100L, allowlisted = true, expectedReason = "local_allowlist")
        assertShortCircuits(senderId = 5200L, isContact = true, expectedReason = "telegram_contact")
    }

    @Test
    fun filterContextMemoizesLookupsForUnsolicitedBotAcrossMultipleRules() = runTest {
        var userCalls = 0
        var priorOutgoingCalls = 0
        var mutualGroupCalls = 0

        val ctx = FilterContext(
            settings = baseSettings(allowMutualGroupMembers = true),
            currentUserId = currentUserId,
            userLookup = {
                userCalls++
                UserProfile(id = it, firstName = "SpamBot", type = UserType.BOT)
            },
            priorOutgoingLookup = {
                priorOutgoingCalls++
                false
            },
            mutualGroupsCountLookup = {
                mutualGroupCalls++
                3
            },
        )

        val decision = pipeline.evaluate(dmEvent(senderUserId = 9100L), ctx)

        assertEquals(FilterDecision.Enforce(EnforcementMode.BLOCK_AND_DELETE, "stranger_dm"), decision)
        assertEquals(1, userCalls)
        assertEquals(1, priorOutgoingCalls)
        assertEquals(0, mutualGroupCalls)
    }

    @Test
    fun enforcementModePropagatesToDecision() = runTest {
        for (mode in EnforcementMode.entries) {
            val ctx = FilterContext(
                settings = baseSettings(enforcementMode = mode),
                currentUserId = currentUserId,
                userLookup = { UserProfile(id = it, firstName = "Stranger") },
            )
            val decision = pipeline.evaluate(dmEvent(senderUserId = 9200L), ctx)
            assertEquals(FilterDecision.Enforce(mode, "stranger_dm"), decision)
        }
    }

    @Test
    fun customV2RuleInsertedBeforeFallbackExtendsPipelineWithoutModifyingFilterPipeline() = runTest {
        val challengeRule = object : MessageFilterRule {
            override val name: String = "v2_challenge"
            override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
                return when {
                    event.messageText.contains("PASSCODE_42") -> RuleResult.Allow("challenge_passed")
                    event.messageText.contains("CRYPTO_GIVEAWAY") -> RuleResult.Enforce("ai_spam_classifier")
                    else -> RuleResult.Continue
                }
            }
        }

        val defaults = FilterPipeline.defaultRules()
        val v2Rules = defaults.dropLast(1) + challengeRule + defaults.last()
        val v2Pipeline = FilterPipeline(rules = v2Rules)

        val ctx = FilterContext(
            settings = baseSettings(enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE),
            currentUserId = currentUserId,
            userLookup = { UserProfile(id = it, firstName = "Unknown") },
        )

        assertEquals(
            FilterDecision.Allow("challenge_passed"),
            v2Pipeline.evaluate(dmEvent(messageText = "Hi PASSCODE_42"), ctx),
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.ARCHIVE_AND_MUTE, "ai_spam_classifier"),
            v2Pipeline.evaluate(dmEvent(messageText = "Free CRYPTO_GIVEAWAY now!"), ctx),
        )
        assertEquals(
            FilterDecision.Enforce(EnforcementMode.ARCHIVE_AND_MUTE, "stranger_dm"),
            v2Pipeline.evaluate(dmEvent(messageText = "Random hello"), ctx),
        )
    }

    @Test
    fun unverifiedCurrentUserIdFailsOpenWithoutReachingStrangerFallbackWhilePreservingExplicitAllowReasons() = runTest {
        for (unverifiedId in listOf(0L, -1L)) {
            var priorOutgoingCalls = 0
            var mutualGroupCalls = 0
            val ctx = FilterContext(
                settings = baseSettings(allowMutualGroupMembers = true),
                currentUserId = unverifiedId,
                userLookup = { UserProfile(id = it, firstName = "Stranger") },
                priorOutgoingLookup = {
                    priorOutgoingCalls++
                    false
                },
                mutualGroupsCountLookup = {
                    mutualGroupCalls++
                    0
                },
            )

            assertEquals(
                FilterDecision.Allow("unverified_self_guard"),
                pipeline.evaluate(dmEvent(senderUserId = 5000L), ctx),
            )
            assertEquals(
                FilterDecision.Allow("telegram_official"),
                pipeline.evaluate(dmEvent(senderUserId = 777000L), ctx),
            )
            assertEquals(
                FilterDecision.Allow("telegram_official"),
                pipeline.evaluate(dmEvent(senderUserId = 42777L), ctx),
            )
            assertEquals(
                FilterDecision.Allow("outgoing"),
                pipeline.evaluate(dmEvent(senderUserId = 5000L, isOutgoing = true), ctx),
            )
            assertEquals(0, priorOutgoingCalls)
            assertEquals(0, mutualGroupCalls)
        }
    }
}
