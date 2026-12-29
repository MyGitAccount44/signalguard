package com.tgspamshield.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.MAX_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MAX_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.MIN_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MIN_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {

    private val createdFiles = mutableListOf<File>()

    private fun newTempPrefsFile(): File {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "datastore-tests").apply { mkdirs() }
        return File(dir, "settings_${UUID.randomUUID()}.preferences_pb").canonicalFile.also {
            createdFiles.add(it)
        }
    }

    @After
    fun tearDown() {
        createdFiles.forEach { file ->
            file.delete()
            File("${file.absolutePath}.tmp").delete()
        }
        createdFiles.clear()
    }

    @Test
    fun defaultsMatchArchitectureSpec() = runTest {
        val prefsFile = newTempPrefsFile()
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val store = SettingsStore(dataStore = dataStore, scope = backgroundScope)

        val settings = store.getSettings()
        advanceUntilIdle()

        assertTrue(settings.protectionEnabled)
        assertEquals(EnforcementMode.BLOCK_AND_DELETE, settings.enforcementMode)
        assertFalse(settings.allowMutualGroupMembers)
        assertTrue(settings.autoLeaveStrangerGroups)
        assertFalse(settings.blockStrangerGroupInviter)
        assertEquals(0L, settings.activatedAtEpochSec)
        assertEquals(0L, settings.lastProcessedMessageEpochSec)
        assertFalse(settings.onboardingCompleted)
        assertTrue(settings.notifyAllowedDms)
        assertFalse(settings.unifiedInboxEnabled)
        assertEquals("❤️", settings.defaultReactionEmoji)
        assertTrue(settings.mutedSmsThreadIds.isEmpty())
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, settings.colorTheme)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(DEFAULT_MESSAGE_TEXT_SIZE_SP, settings.messageTextSizeSp)
        assertEquals(DEFAULT_MESSAGE_CORNER_DP, settings.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.NONE, settings.chatBackgroundPattern)
        assertFalse(settings.gradientBubblesEnabled)
        assertEquals(settings, store.settings.value)
        assertEquals(ShieldSettings(), settings)
    }

    @Test
    fun onboardingCompletedPersistsCorrectly() = runTest {
        val prefsFile = newTempPrefsFile()
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val store = SettingsStore(dataStore = dataStore, scope = backgroundScope)

        assertFalse(store.getSettings().onboardingCompleted)
        store.setOnboardingCompleted(true)
        assertTrue(store.getSettings().onboardingCompleted)
        assertTrue(store.settings.value.onboardingCompleted)
    }

    @Test
    fun notifyAllowedDmsDefaultsTrueAndPersistsViaSetterAndUpdateSettings() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        assertTrue(store1.getSettings().notifyAllowedDms)
        store1.setNotifyAllowedDms(false)
        assertFalse(store1.getSettings().notifyAllowedDms)
        assertFalse(store1.settings.value.notifyAllowedDms)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        assertFalse(store2.getSettings().notifyAllowedDms)

        store2.updateSettings { it.copy(notifyAllowedDms = true) }
        assertTrue(store2.getSettings().notifyAllowedDms)
        assertTrue(store2.settings.value.notifyAllowedDms)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        assertTrue(store3.getSettings().notifyAllowedDms)
    }

    @Test
    fun unifiedInboxEnabledDefaultsFalseAndPersistsRoundTrip() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        assertFalse(store1.getSettings().unifiedInboxEnabled)
        store1.setUnifiedInboxEnabled(true)
        assertTrue(store1.getSettings().unifiedInboxEnabled)
        assertTrue(store1.settings.value.unifiedInboxEnabled)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        assertTrue(store2.getSettings().unifiedInboxEnabled)

        // Logout-style reset preserves unifiedInboxEnabled = true
        store2.updateSettings { current ->
            current.copy(
                onboardingCompleted = false,
                activatedAtEpochSec = 0L,
                lastProcessedMessageEpochSec = 0L,
            )
        }
        assertTrue(store2.getSettings().unifiedInboxEnabled)
        assertTrue(store2.settings.value.unifiedInboxEnabled)

        store2.updateSettings { it.copy(unifiedInboxEnabled = false) }
        assertFalse(store2.getSettings().unifiedInboxEnabled)
        assertFalse(store2.settings.value.unifiedInboxEnabled)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        assertFalse(store3.getSettings().unifiedInboxEnabled)
    }

    @Test
    fun allSettersAndUpdateSettingsPersistAcrossSecondSettingsStoreAndReopenedFile() = runTest {
        val prefsFile = newTempPrefsFile()

        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        store1.setProtectionEnabled(false)
        store1.setEnforcementMode(EnforcementMode.ARCHIVE_AND_MUTE)
        store1.setAllowMutualGroupMembers(true)
        store1.setAutoLeaveStrangerGroups(false)
        store1.setBlockStrangerGroupInviter(true)
        store1.setActivatedAtEpochSec(1_700_000_123L)

        val expectedAfterSetters = ShieldSettings(
            protectionEnabled = false,
            enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE,
            allowMutualGroupMembers = true,
            autoLeaveStrangerGroups = false,
            blockStrangerGroupInviter = true,
            activatedAtEpochSec = 1_700_000_123L,
            lastProcessedMessageEpochSec = 0L,
        )
        assertEquals(expectedAfterSetters, store1.settings.value)
        assertEquals(expectedAfterSetters, store1.getSettings())

        // Second SettingsStore backed by the same DataStore instance observes persisted state
        val sameDataStoreScope = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val storeBackedBySameDataStore = SettingsStore(
            dataStore = dataStore1,
            scope = sameDataStoreScope,
        )
        assertEquals(expectedAfterSetters, storeBackedBySameDataStore.getSettings())

        // Close first DataStore and reopen the same .preferences_pb file with a new DataStore
        sameDataStoreScope.coroutineContext.job.cancelAndJoin()
        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        assertEquals(expectedAfterSetters, store2.getSettings())

        // updateSettings persists across another reopen
        store2.updateSettings { current ->
            current.copy(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.SHADOW,
                allowMutualGroupMembers = false,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = false,
                activatedAtEpochSec = 1_700_000_999L,
                lastProcessedMessageEpochSec = 1_700_001_500L,
            )
        }
        val expectedAfterUpdate = ShieldSettings(
            protectionEnabled = true,
            enforcementMode = EnforcementMode.SHADOW,
            allowMutualGroupMembers = false,
            autoLeaveStrangerGroups = true,
            blockStrangerGroupInviter = false,
            activatedAtEpochSec = 1_700_000_999L,
            lastProcessedMessageEpochSec = 1_700_001_500L,
        )
        assertEquals(expectedAfterUpdate, store2.settings.value)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        assertEquals(expectedAfterUpdate, store3.getSettings())
        assertEquals(expectedAfterUpdate, store3.settings.first { it == expectedAfterUpdate })
    }

    @Test
    fun lastProcessedMessageEpochSecIsStrictlyMonotonic() = runTest {
        val prefsFile = newTempPrefsFile()
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }
        val store = SettingsStore(dataStore = dataStore, scope = backgroundScope)

        store.updateLastProcessedMessageEpochSec(1_700_000_100L)
        assertEquals(1_700_000_100L, store.getSettings().lastProcessedMessageEpochSec)

        // Lower value ignored
        store.updateLastProcessedMessageEpochSec(1_700_000_050L)
        assertEquals(1_700_000_100L, store.getSettings().lastProcessedMessageEpochSec)
        assertEquals(1_700_000_100L, store.settings.value.lastProcessedMessageEpochSec)

        // Equal value ignored
        store.updateLastProcessedMessageEpochSec(1_700_000_100L)
        assertEquals(1_700_000_100L, store.getSettings().lastProcessedMessageEpochSec)

        // Higher value persisted
        store.updateLastProcessedMessageEpochSec(1_700_000_250L)
        assertEquals(1_700_000_250L, store.getSettings().lastProcessedMessageEpochSec)
        assertEquals(1_700_000_250L, store.settings.value.lastProcessedMessageEpochSec)
    }

    @Test
    fun corruptedEnforcementModeFallsBackToBlockAndDelete() = runTest {
        val prefsFile = newTempPrefsFile()
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }

        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("enforcement_mode")] = "CORRUPTED_UNKNOWN_MODE"
        }

        val store = SettingsStore(dataStore = dataStore, scope = backgroundScope)
        val settings = store.getSettings()
        advanceUntilIdle()

        assertEquals(EnforcementMode.BLOCK_AND_DELETE, settings.enforcementMode)
        assertEquals(EnforcementMode.BLOCK_AND_DELETE, store.settings.value.enforcementMode)
    }

    @Test
    fun defaultReactionEmojiDefaultsHeartPersistsAcrossReopenAndPreservedOnLogoutReset() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        assertEquals("❤️", store1.getSettings().defaultReactionEmoji)

        store1.setDefaultReactionEmoji("🔥")
        assertEquals("🔥", store1.getSettings().defaultReactionEmoji)
        assertEquals("🔥", store1.settings.value.defaultReactionEmoji)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        assertEquals("🔥", store2.getSettings().defaultReactionEmoji)

        // Logout-style reset preserves defaultReactionEmoji
        store2.updateSettings { current ->
            current.copy(
                onboardingCompleted = false,
                activatedAtEpochSec = 0L,
                lastProcessedMessageEpochSec = 0L,
            )
        }
        assertEquals("🔥", store2.getSettings().defaultReactionEmoji)
        assertEquals("🔥", store2.settings.value.defaultReactionEmoji)

        // Blank emoji falls back to default heart
        store2.setDefaultReactionEmoji("   ")
        assertEquals("❤️", store2.getSettings().defaultReactionEmoji)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        assertEquals("❤️", store3.getSettings().defaultReactionEmoji)
    }

    @Test
    fun mutedSmsThreadIdsTogglePersistsAcrossReopenAndIgnoresNonPositive() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        assertTrue(store1.getSettings().mutedSmsThreadIds.isEmpty())

        store1.setSmsThreadMuted(0L, true)
        store1.setSmsThreadMuted(-10L, true)
        assertTrue(store1.getSettings().mutedSmsThreadIds.isEmpty())

        store1.setSmsThreadMuted(101L, true)
        store1.setSmsThreadMuted(202L, true)
        assertEquals(setOf(101L, 202L), store1.getSettings().mutedSmsThreadIds)
        assertEquals(setOf(101L, 202L), store1.settings.value.mutedSmsThreadIds)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        assertEquals(setOf(101L, 202L), store2.getSettings().mutedSmsThreadIds)

        store2.setSmsThreadMuted(101L, false)
        assertEquals(setOf(202L), store2.getSettings().mutedSmsThreadIds)
        assertEquals(setOf(202L), store2.settings.value.mutedSmsThreadIds)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        assertEquals(setOf(202L), store3.getSettings().mutedSmsThreadIds)
    }

    @Test
    fun chatAppearanceFieldsPersistRoundTripAndClamp() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        store1.setColorTheme(AppColorTheme.SUNSET_VIOLET)
        store1.setThemeMode(ThemeMode.DARK)
        store1.setMessageTextSizeSp(19)
        store1.setMessageCornerRadiusDp(10)
        store1.setChatBackgroundPattern(ChatBackgroundPattern.CYBER_GRID)

        val updated1 = store1.getSettings()
        assertEquals(AppColorTheme.SUNSET_VIOLET, updated1.colorTheme)
        assertEquals(ThemeMode.DARK, updated1.themeMode)
        assertEquals(19, updated1.messageTextSizeSp)
        assertEquals(10, updated1.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.CYBER_GRID, updated1.chatBackgroundPattern)
        assertEquals(updated1, store1.settings.value)

        // Clamping below min
        store1.setMessageTextSizeSp(4)
        store1.setMessageCornerRadiusDp(1)
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, store1.getSettings().messageTextSizeSp)
        assertEquals(MIN_MESSAGE_CORNER_DP, store1.getSettings().messageCornerRadiusDp)

        // Clamping above max
        store1.setMessageTextSizeSp(40)
        store1.setMessageCornerRadiusDp(50)
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, store1.getSettings().messageTextSizeSp)
        assertEquals(MAX_MESSAGE_CORNER_DP, store1.getSettings().messageCornerRadiusDp)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getSettings()

        assertEquals(AppColorTheme.SUNSET_VIOLET, reopened.colorTheme)
        assertEquals(ThemeMode.DARK, reopened.themeMode)
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, reopened.messageTextSizeSp)
        assertEquals(MAX_MESSAGE_CORNER_DP, reopened.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.CYBER_GRID, reopened.chatBackgroundPattern)

        // updateSettings also clamps & persists
        store2.updateSettings { current ->
            current.copy(
                colorTheme = AppColorTheme.AMOLED_BLACK,
                themeMode = ThemeMode.LIGHT,
                messageTextSizeSp = 1,
                messageCornerRadiusDp = 99,
                chatBackgroundPattern = ChatBackgroundPattern.TELEGRAM_DOODLES,
            )
        }
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, store2.settings.value.messageTextSizeSp)
        assertEquals(MAX_MESSAGE_CORNER_DP, store2.settings.value.messageCornerRadiusDp)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        val reopened3 = store3.getSettings()
        assertEquals(AppColorTheme.AMOLED_BLACK, reopened3.colorTheme)
        assertEquals(ThemeMode.LIGHT, reopened3.themeMode)
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, reopened3.messageTextSizeSp)
        assertEquals(MAX_MESSAGE_CORNER_DP, reopened3.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.TELEGRAM_DOODLES, reopened3.chatBackgroundPattern)
    }

    @Test
    fun corruptedAppearanceValuesFallBackAndClampOnRead() = runTest {
        val prefsFile = newTempPrefsFile()
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { prefsFile }

        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("color_theme")] = "NON_EXISTENT_THEME"
            prefs[stringPreferencesKey("theme_mode")] = "BROKEN_MODE"
            prefs[intPreferencesKey("message_text_size_sp")] = 99
            prefs[intPreferencesKey("message_corner_radius_dp")] = -3
            prefs[stringPreferencesKey("chat_background_pattern")] = "INVALID_PATTERN"
        }

        val store = SettingsStore(dataStore = dataStore, scope = backgroundScope)
        val settings = store.getSettings()
        advanceUntilIdle()

        assertEquals(AppColorTheme.MIDNIGHT_CYBER, settings.colorTheme)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, settings.messageTextSizeSp)
        assertEquals(MIN_MESSAGE_CORNER_DP, settings.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.NONE, settings.chatBackgroundPattern)
        assertFalse(settings.gradientBubblesEnabled)
        assertEquals(settings, store.settings.value)
    }

    @Test
    fun gradientBubblesEnabledAndGradientThemesPersistRoundTrip() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        assertFalse(store1.getSettings().gradientBubblesEnabled)

        store1.setGradientBubblesEnabled(true)
        store1.setColorTheme(AppColorTheme.NEON_VAPOR)
        assertTrue(store1.getSettings().gradientBubblesEnabled)
        assertEquals(AppColorTheme.NEON_VAPOR, store1.getSettings().colorTheme)
        assertTrue(store1.settings.value.gradientBubblesEnabled)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getSettings()
        assertTrue(reopened.gradientBubblesEnabled)
        assertEquals(AppColorTheme.NEON_VAPOR, reopened.colorTheme)

        store2.updateSettings { current ->
            current.copy(
                gradientBubblesEnabled = false,
                colorTheme = AppColorTheme.CYBER_PULSE,
            )
        }
        assertFalse(store2.settings.value.gradientBubblesEnabled)
        assertEquals(AppColorTheme.CYBER_PULSE, store2.settings.value.colorTheme)

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = SettingsStore(dataStore = dataStore3, scope = scope3)
        val reopened3 = store3.getSettings()
        assertFalse(reopened3.gradientBubblesEnabled)
        assertEquals(AppColorTheme.CYBER_PULSE, reopened3.colorTheme)
    }

    @Test
    fun updateSettingsPersistRoundTrip() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        val defaults = store1.getSettings()
        assertTrue(defaults.autoCheckUpdatesEnabled)
        assertFalse(defaults.includeBetaUpdates)
        assertEquals(0L, defaults.lastUpdateCheckEpochMs)
        assertEquals("", defaults.skippedUpdateVersion)

        store1.setAutoCheckUpdatesEnabled(false)
        store1.setIncludeBetaUpdates(true)
        store1.setLastUpdateCheckEpochMs(1_750_000_000_000L)
        store1.setSkippedUpdateVersion("1.8.0")

        val updated1 = store1.getSettings()
        assertFalse(updated1.autoCheckUpdatesEnabled)
        assertTrue(updated1.includeBetaUpdates)
        assertEquals(1_750_000_000_000L, updated1.lastUpdateCheckEpochMs)
        assertEquals("1.8.0", updated1.skippedUpdateVersion)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getSettings()
        assertFalse(reopened.autoCheckUpdatesEnabled)
        assertTrue(reopened.includeBetaUpdates)
        assertEquals(1_750_000_000_000L, reopened.lastUpdateCheckEpochMs)
        assertEquals("1.8.0", reopened.skippedUpdateVersion)
    }

    @Test
    fun aiGifHuggingFaceAndCloudflareSettingsPersistRoundTrip() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        store1.setAiGifProvider(AiGifProvider.CLOUDFLARE_FLUX)
        store1.setAiGifHuggingFaceApiKey("  hf_test_token_123  ")
        store1.setAiGifCloudflareAccountId("  cf_acct_abc123  ")
        store1.setAiGifCloudflareApiKey("  cf_api_token_xyz  ")
        store1.setAiGifCount(4)

        val saved = store1.getSettings()
        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, saved.aiGifProvider)
        assertEquals("hf_test_token_123", saved.aiGifHuggingFaceApiKey)
        assertEquals("cf_acct_abc123", saved.aiGifCloudflareAccountId)
        assertEquals("cf_api_token_xyz", saved.aiGifCloudflareApiKey)
        assertEquals(4, saved.aiGifCount)

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getSettings()
        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, reopened.aiGifProvider)
        assertEquals("hf_test_token_123", reopened.aiGifHuggingFaceApiKey)
        assertEquals("cf_acct_abc123", reopened.aiGifCloudflareAccountId)
        assertEquals("cf_api_token_xyz", reopened.aiGifCloudflareApiKey)
        assertEquals(4, reopened.aiGifCount)

        store2.setAiGifProvider(AiGifProvider.HUGGINGFACE_FLUX)
        assertEquals(AiGifProvider.HUGGINGFACE_FLUX, store2.settings.value.aiGifProvider)
    }

    @Test
    fun aiGifNewFreeProvidersPersistRoundTrip() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = SettingsStore(dataStore = dataStore1, scope = scope1)

        store1.setAiGifProvider(AiGifProvider.NVIDIA_FLUX)
        store1.setAiGifNvidiaApiKey("  nvapi-test-001  ")
        store1.setAiGifPollinationsApiKey("  pol-test-002  ")
        store1.setAiGifAiHordeApiKey("  horde-test-003  ")

        val saved = store1.getSettings()
        assertEquals(AiGifProvider.NVIDIA_FLUX, saved.aiGifProvider)
        assertEquals("nvapi-test-001", saved.aiGifNvidiaApiKey)
        assertEquals("pol-test-002", saved.aiGifPollinationsApiKey)
        assertEquals("horde-test-003", saved.aiGifAiHordeApiKey)
        assertEquals("nvapi-test-001", saved.activeAiGifApiKey())
        assertTrue(saved.hasAiGifCredentials())

        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = SettingsStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getSettings()
        assertEquals(AiGifProvider.NVIDIA_FLUX, reopened.aiGifProvider)
        assertEquals("nvapi-test-001", reopened.aiGifNvidiaApiKey)
        assertEquals("pol-test-002", reopened.aiGifPollinationsApiKey)
        assertEquals("horde-test-003", reopened.aiGifAiHordeApiKey)

        store2.setAiGifProvider(AiGifProvider.POLLINATIONS_FREE)
        store2.setAiGifPollinationsApiKey("")
        assertTrue(store2.getSettings().hasAiGifCredentials())

        store2.setAiGifProvider(AiGifProvider.AI_HORDE_FREE)
        store2.setAiGifAiHordeApiKey("")
        assertTrue(store2.getSettings().hasAiGifCredentials())
    }
}
