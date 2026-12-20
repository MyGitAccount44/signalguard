package com.tgspamshield.data.repository

import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.MAX_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MAX_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.MIN_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MIN_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryRepositoriesTest {

    private fun sampleBlockedEvent(
        id: Long = 0L,
        senderUserId: Long = 5000L,
        createdAtEpochMs: Long = 1_700_000_000_000L,
    ) = BlockedEvent(
        id = id,
        eventType = EventType.STRANGER_DM,
        chatId = senderUserId,
        senderUserId = senderUserId,
        senderDisplayName = "User $senderUserId",
        senderUsername = null,
        chatTitle = null,
        messageSnippet = "spam",
        actionTaken = ActionTaken.BLOCKED_AND_DELETED,
        reason = "stranger_dm",
        unblocked = false,
        createdAtEpochMs = createdAtEpochMs,
    )

    @Test
    fun settingsRepositoryWatermarkIsStrictlyMonotonic() = runTest {
        val repo = InMemorySettingsRepository(
            ShieldSettings(lastProcessedMessageEpochSec = 1_700_000_100L),
        )

        repo.updateLastProcessedMessageEpochSec(1_700_000_050L)
        assertEquals(1_700_000_100L, repo.getSettings().lastProcessedMessageEpochSec)

        repo.updateLastProcessedMessageEpochSec(1_700_000_100L)
        assertEquals(1_700_000_100L, repo.getSettings().lastProcessedMessageEpochSec)

        repo.updateLastProcessedMessageEpochSec(1_700_000_250L)
        assertEquals(1_700_000_250L, repo.settings.value.lastProcessedMessageEpochSec)
    }

    @Test
    fun settingsRepositoryUpdatesAllFlagsAndModes() = runTest {
        val repo = InMemorySettingsRepository()

        repo.setProtectionEnabled(false)
        repo.setEnforcementMode(EnforcementMode.ARCHIVE_AND_MUTE)
        repo.setAllowMutualGroupMembers(true)
        repo.setAutoLeaveStrangerGroups(false)
        repo.setBlockStrangerGroupInviter(true)
        repo.setActivatedAtEpochSec(1_700_000_999L)

        val current = repo.getSettings()
        assertFalse(current.protectionEnabled)
        assertEquals(EnforcementMode.ARCHIVE_AND_MUTE, current.enforcementMode)
        assertTrue(current.allowMutualGroupMembers)
        assertFalse(current.autoLeaveStrangerGroups)
        assertTrue(current.blockStrangerGroupInviter)
        assertEquals(1_700_000_999L, current.activatedAtEpochSec)
        assertFalse(current.onboardingCompleted)

        repo.setOnboardingCompleted(true)
        assertTrue(repo.getSettings().onboardingCompleted)

        repo.updateSettings { it.copy(enforcementMode = EnforcementMode.SHADOW, protectionEnabled = true) }
        assertTrue(repo.getSettings().protectionEnabled)
        assertEquals(EnforcementMode.SHADOW, repo.getSettings().enforcementMode)
    }

    @Test
    fun settingsRepositoryUpdatesAndClampsChatAppearance() = runTest {
        val repo = InMemorySettingsRepository()

        repo.setColorTheme(AppColorTheme.EMERALD_MATRIX)
        repo.setThemeMode(ThemeMode.DARK)
        repo.setMessageTextSizeSp(18)
        repo.setMessageCornerRadiusDp(12)
        repo.setChatBackgroundPattern(ChatBackgroundPattern.SUBTLE_DOTS)

        val current = repo.getSettings()
        assertEquals(AppColorTheme.EMERALD_MATRIX, current.colorTheme)
        assertEquals(ThemeMode.DARK, current.themeMode)
        assertEquals(18, current.messageTextSizeSp)
        assertEquals(12, current.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.SUBTLE_DOTS, current.chatBackgroundPattern)

        repo.setMessageTextSizeSp(2)
        repo.setMessageCornerRadiusDp(1)
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, repo.getSettings().messageTextSizeSp)
        assertEquals(MIN_MESSAGE_CORNER_DP, repo.getSettings().messageCornerRadiusDp)

        repo.setMessageTextSizeSp(99)
        repo.setMessageCornerRadiusDp(99)
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, repo.getSettings().messageTextSizeSp)
        assertEquals(MAX_MESSAGE_CORNER_DP, repo.getSettings().messageCornerRadiusDp)

        assertFalse(repo.getSettings().gradientBubblesEnabled)
        repo.setGradientBubblesEnabled(true)
        assertTrue(repo.getSettings().gradientBubblesEnabled)
        assertTrue(repo.settings.value.gradientBubblesEnabled)

        repo.setColorTheme(AppColorTheme.SUNSET_GLOW)
        assertEquals(AppColorTheme.SUNSET_GLOW, repo.getSettings().colorTheme)

        repo.setGradientBubblesEnabled(false)
        assertFalse(repo.getSettings().gradientBubblesEnabled)
    }

    @Test
    fun allowlistRepositorySupportsAddUpsertRemoveAndDescendingSort() = runTest {
        val repo = InMemoryAllowlistRepository()
        assertFalse(repo.isAllowed(10L))

        repo.add(AllowedUser(userId = 10L, displayName = "Older", addedAtEpochMs = 100L))
        repo.add(AllowedUser(userId = 20L, displayName = "Newer", addedAtEpochMs = 200L))
        repo.add(AllowedUser(userId = 10L, displayName = "UpdatedOlder", addedAtEpochMs = 300L))

        assertTrue(repo.isAllowed(10L))
        assertTrue(repo.isAllowed(20L))

        val observed = repo.observeAll().first()
        assertEquals(listOf(10L, 20L), observed.map { it.userId })
        assertEquals("UpdatedOlder", observed.first().displayName)

        repo.remove(10L)
        assertFalse(repo.isAllowed(10L))
        assertEquals(listOf(20L), repo.observeAll().first().map { it.userId })
    }

    @Test
    fun blockedEventRepositoryPrunesEntriesOlderThan30Days() = runTest {
        val nowMs = 1_700_000_000_000L
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1_000L
        val cutoffMs = nowMs - thirtyDaysMs

        val repo = InMemoryBlockedEventRepository()
        val expiredId = repo.insert(sampleBlockedEvent(senderUserId = 1L, createdAtEpochMs = cutoffMs - 1L))
        val exactCutoffId = repo.insert(sampleBlockedEvent(senderUserId = 2L, createdAtEpochMs = cutoffMs))
        val recentId = repo.insert(sampleBlockedEvent(senderUserId = 3L, createdAtEpochMs = nowMs))

        repo.prune(olderThanEpochMs = cutoffMs, maxRows = 500)

        val remaining = repo.getAll()
        assertEquals(listOf(recentId, exactCutoffId), remaining.map { it.id })
        assertFalse(remaining.any { it.id == expiredId })
    }

    @Test
    fun blockedEventRepositoryPrunesBeyond500RowsKeepingNewest() = runTest {
        val repo = InMemoryBlockedEventRepository()
        val baseMs = 1_700_000_000_000L

        for (i in 1..520) {
            repo.insert(
                sampleBlockedEvent(
                    senderUserId = 10_000L + i,
                    createdAtEpochMs = baseMs + i,
                ),
            )
        }

        assertEquals(520, repo.getAll().size)

        repo.prune(olderThanEpochMs = baseMs, maxRows = 500)

        val pruned = repo.getAll()
        assertEquals(500, pruned.size)
        assertEquals(baseMs + 520L, pruned.first().createdAtEpochMs)
        assertEquals(baseMs + 21L, pruned.last().createdAtEpochMs)
    }

    @Test
    fun blockedEventRepositorySupportsMarkUnblockedAndClearAll() = runTest {
        val repo = InMemoryBlockedEventRepository()
        val id1 = repo.insert(sampleBlockedEvent(senderUserId = 101L, createdAtEpochMs = 100L))
        val id2 = repo.insert(sampleBlockedEvent(senderUserId = 102L, createdAtEpochMs = 200L))

        repo.markUnblocked(id1)
        val all = repo.observeAll().first()
        assertEquals(listOf(id2, id1), all.map { it.id })
        assertTrue(all.first { it.id == id1 }.unblocked)
        assertFalse(all.first { it.id == id2 }.unblocked)

        repo.clearAll()
        assertTrue(repo.getAll().isEmpty())
        assertTrue(repo.observeAll().first().isEmpty())
    }

    @Test
    fun blockedEventRepositoryObserveTotalAndCountSinceAreAccurate() = runTest {
        val repo = InMemoryBlockedEventRepository()
        assertEquals(0, repo.observeTotalCount().first())
        assertEquals(0, repo.observeCountSince(0L).first())

        repo.insert(sampleBlockedEvent(senderUserId = 1L, createdAtEpochMs = 1_000L))
        repo.insert(sampleBlockedEvent(senderUserId = 2L, createdAtEpochMs = 2_000L))
        repo.insert(sampleBlockedEvent(senderUserId = 3L, createdAtEpochMs = 3_000L))

        assertEquals(3, repo.observeTotalCount().first())
        assertEquals(3, repo.observeCountSince(1_000L).first())
        assertEquals(2, repo.observeCountSince(2_000L).first())
        assertEquals(1, repo.observeCountSince(2_001L).first())
        assertEquals(0, repo.observeCountSince(3_001L).first())

        repo.clearAll()
        assertEquals(0, repo.observeTotalCount().first())
        assertEquals(0, repo.observeCountSince(0L).first())
    }
}
