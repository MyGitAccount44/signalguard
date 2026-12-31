package com.tgspamshield.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.domain.model.clampMessageCornerRadiusDp
import com.tgspamshield.domain.model.clampMessageTextSizeSp
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.matchesSmsSenderKey
import com.tgspamshield.domain.sms.normalizeSmsSenderKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
) : SettingsRepository {

    private val _settings = MutableStateFlow(ShieldSettings())
    override val settings: StateFlow<ShieldSettings> = _settings.asStateFlow()

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    init {
        scope.launch {
            safePreferencesFlow
                .map { prefs -> prefs.toShieldSettings() }
                .collect { mapped ->
                    _settings.value = mapped
                }
        }
    }

    override suspend fun getSettings(): ShieldSettings {
        val current = safePreferencesFlow.first().toShieldSettings()
        _settings.value = current
        return current
    }

    override suspend fun setProtectionEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_PROTECTION_ENABLED] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setEnforcementMode(mode: EnforcementMode) {
        dataStore.edit { prefs ->
            prefs[KEY_ENFORCEMENT_MODE] = mode.name
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setAllowMutualGroupMembers(allow: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ALLOW_MUTUAL_GROUP_MEMBERS] = allow
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setAutoLeaveStrangerGroups(autoLeave: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_LEAVE_STRANGER_GROUPS] = autoLeave
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setBlockStrangerGroupInviter(blockInviter: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BLOCK_STRANGER_GROUP_INVITER] = blockInviter
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setActivatedAtEpochSec(epochSec: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVATED_AT_EPOCH_SEC] = epochSec
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun updateLastProcessedMessageEpochSec(epochSec: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_LAST_PROCESSED_MESSAGE_EPOCH_SEC] ?: 0L
            if (epochSec > current) {
                prefs[KEY_LAST_PROCESSED_MESSAGE_EPOCH_SEC] = epochSec
            }
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setNotifyAllowedDms(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_NOTIFY_ALLOWED_DMS] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSmsProtectionEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SMS_PROTECTION_ENABLED] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSmsSkipSavedContacts(skip: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SMS_SKIP_SAVED_CONTACTS] = skip
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setUnifiedInboxEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_UNIFIED_INBOX_ENABLED] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setDefaultReactionEmoji(emoji: String) {
        dataStore.edit { prefs ->
            val sanitized = emoji.trim().ifEmpty { "❤️" }
            prefs[KEY_DEFAULT_REACTION_EMOJI] = sanitized
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSmsThreadMuted(threadId: Long, muted: Boolean) {
        if (threadId <= 0L) return
        dataStore.edit { prefs ->
            val currentSet = prefs[KEY_MUTED_SMS_THREAD_IDS] ?: emptySet()
            val updatedSet = if (muted) {
                currentSet + threadId.toString()
            } else {
                currentSet - threadId.toString()
            }
            prefs[KEY_MUTED_SMS_THREAD_IDS] = updatedSet
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSmsAllowedSenders(senders: Set<String>) {
        val normalized = senders.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }.toSet()
        dataStore.edit { prefs ->
            prefs[KEY_SMS_ALLOWED_SENDERS] = normalized
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun addSmsAllowedSender(sender: String) {
        val key = normalizeSmsSenderKey(sender)
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SMS_ALLOWED_SENDERS] ?: emptySet()
            prefs[KEY_SMS_ALLOWED_SENDERS] = current + key
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun removeSmsAllowedSender(sender: String) {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SMS_ALLOWED_SENDERS] ?: emptySet()
            prefs[KEY_SMS_ALLOWED_SENDERS] = current.filterNot { entry ->
                entry == trimmed || matchesSmsSenderKey(entry, trimmed)
            }.toSet()
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSmsBlockedSenders(senders: Set<String>) {
        val normalized = senders.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }.toSet()
        dataStore.edit { prefs ->
            prefs[KEY_SMS_BLOCKED_SENDERS] = normalized
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun addSmsBlockedSender(sender: String) {
        val key = normalizeSmsSenderKey(sender)
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SMS_BLOCKED_SENDERS] ?: emptySet()
            prefs[KEY_SMS_BLOCKED_SENDERS] = current + key
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun removeSmsBlockedSender(sender: String) {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SMS_BLOCKED_SENDERS] ?: emptySet()
            prefs[KEY_SMS_BLOCKED_SENDERS] = current.filterNot { entry ->
                entry == trimmed || matchesSmsSenderKey(entry, trimmed)
            }.toSet()
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setColorTheme(theme: AppColorTheme) {
        dataStore.edit { prefs ->
            prefs[KEY_COLOR_THEME] = theme.name
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setMessageTextSizeSp(sizeSp: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_MESSAGE_TEXT_SIZE_SP] = clampMessageTextSizeSp(sizeSp)
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setMessageCornerRadiusDp(radiusDp: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_MESSAGE_CORNER_RADIUS_DP] = clampMessageCornerRadiusDp(radiusDp)
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setChatBackgroundPattern(pattern: ChatBackgroundPattern) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_BACKGROUND_PATTERN] = pattern.name
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setCustomWallpaperPath(path: String) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_WALLPAPER_PATH] = path.trim()
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setGradientBubblesEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_GRADIENT_BUBBLES_ENABLED] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_CHECK_UPDATES_ENABLED] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setIncludeBetaUpdates(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_INCLUDE_BETA_UPDATES] = enabled
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_UPDATE_CHECK_EPOCH_MS] = epochMs.coerceAtLeast(0L)
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun setSkippedUpdateVersion(versionName: String) {
        dataStore.edit { prefs ->
            prefs[KEY_SKIPPED_UPDATE_VERSION] = versionName.trim()
            _settings.value = prefs.toShieldSettings()
        }
    }

    override suspend fun updateSettings(transform: (ShieldSettings) -> ShieldSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toShieldSettings()
            val updated = transform(current)
            prefs.writeShieldSettings(updated)
            _settings.value = prefs.toShieldSettings()
        }
    }

    private fun Preferences.toShieldSettings(): ShieldSettings {
        val raw = this[KEY_ENFORCEMENT_MODE]
        val enforcementMode = EnforcementMode.entries.firstOrNull { it.name == raw }
            ?: EnforcementMode.BLOCK_AND_DELETE

        return ShieldSettings(
            protectionEnabled = this[KEY_PROTECTION_ENABLED] ?: true,
            enforcementMode = enforcementMode,
            allowMutualGroupMembers = this[KEY_ALLOW_MUTUAL_GROUP_MEMBERS] ?: false,
            autoLeaveStrangerGroups = this[KEY_AUTO_LEAVE_STRANGER_GROUPS] ?: true,
            blockStrangerGroupInviter = this[KEY_BLOCK_STRANGER_GROUP_INVITER] ?: false,
            activatedAtEpochSec = this[KEY_ACTIVATED_AT_EPOCH_SEC] ?: 0L,
            lastProcessedMessageEpochSec = this[KEY_LAST_PROCESSED_MESSAGE_EPOCH_SEC] ?: 0L,
            onboardingCompleted = this[KEY_ONBOARDING_COMPLETED] ?: false,
            notifyAllowedDms = this[KEY_NOTIFY_ALLOWED_DMS] ?: true,
            smsProtectionEnabled = this[KEY_SMS_PROTECTION_ENABLED] ?: true,
            smsSkipSavedContacts = this[KEY_SMS_SKIP_SAVED_CONTACTS] ?: true,
            unifiedInboxEnabled = this[KEY_UNIFIED_INBOX_ENABLED] ?: false,
            defaultReactionEmoji = this[KEY_DEFAULT_REACTION_EMOJI]?.takeIf { it.isNotBlank() } ?: "❤️",
            mutedSmsThreadIds = this[KEY_MUTED_SMS_THREAD_IDS]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet(),
            smsAllowedSenders = this[KEY_SMS_ALLOWED_SENDERS]
                ?.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }
                ?.toSet() ?: emptySet(),
            smsBlockedSenders = this[KEY_SMS_BLOCKED_SENDERS]
                ?.mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }
                ?.toSet() ?: emptySet(),
            colorTheme = AppColorTheme.fromName(this[KEY_COLOR_THEME]),
            themeMode = ThemeMode.fromName(this[KEY_THEME_MODE]),
            messageTextSizeSp = clampMessageTextSizeSp(
                this[KEY_MESSAGE_TEXT_SIZE_SP] ?: DEFAULT_MESSAGE_TEXT_SIZE_SP,
            ),
            messageCornerRadiusDp = clampMessageCornerRadiusDp(
                this[KEY_MESSAGE_CORNER_RADIUS_DP] ?: DEFAULT_MESSAGE_CORNER_DP,
            ),
            chatBackgroundPattern = ChatBackgroundPattern.fromName(this[KEY_CHAT_BACKGROUND_PATTERN]),
            customWallpaperPath = this[KEY_CUSTOM_WALLPAPER_PATH]?.trim().orEmpty(),
            gradientBubblesEnabled = this[KEY_GRADIENT_BUBBLES_ENABLED] ?: false,
            autoCheckUpdatesEnabled = this[KEY_AUTO_CHECK_UPDATES_ENABLED] ?: true,
            includeBetaUpdates = this[KEY_INCLUDE_BETA_UPDATES] ?: false,
            lastUpdateCheckEpochMs = (this[KEY_LAST_UPDATE_CHECK_EPOCH_MS] ?: 0L).coerceAtLeast(0L),
            skippedUpdateVersion = this[KEY_SKIPPED_UPDATE_VERSION]?.trim().orEmpty(),
        )
    }

    private fun MutablePreferences.writeShieldSettings(settings: ShieldSettings) {
        this[KEY_PROTECTION_ENABLED] = settings.protectionEnabled
        this[KEY_ENFORCEMENT_MODE] = settings.enforcementMode.name
        this[KEY_ALLOW_MUTUAL_GROUP_MEMBERS] = settings.allowMutualGroupMembers
        this[KEY_AUTO_LEAVE_STRANGER_GROUPS] = settings.autoLeaveStrangerGroups
        this[KEY_BLOCK_STRANGER_GROUP_INVITER] = settings.blockStrangerGroupInviter
        this[KEY_ACTIVATED_AT_EPOCH_SEC] = settings.activatedAtEpochSec
        this[KEY_LAST_PROCESSED_MESSAGE_EPOCH_SEC] = settings.lastProcessedMessageEpochSec
        this[KEY_ONBOARDING_COMPLETED] = settings.onboardingCompleted
        this[KEY_NOTIFY_ALLOWED_DMS] = settings.notifyAllowedDms
        this[KEY_SMS_PROTECTION_ENABLED] = settings.smsProtectionEnabled
        this[KEY_SMS_SKIP_SAVED_CONTACTS] = settings.smsSkipSavedContacts
        this[KEY_UNIFIED_INBOX_ENABLED] = settings.unifiedInboxEnabled
        this[KEY_DEFAULT_REACTION_EMOJI] = settings.defaultReactionEmoji.ifBlank { "❤️" }
        this[KEY_MUTED_SMS_THREAD_IDS] = settings.mutedSmsThreadIds.map { it.toString() }.toSet()
        this[KEY_SMS_ALLOWED_SENDERS] = settings.smsAllowedSenders
            .mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }
            .toSet()
        this[KEY_SMS_BLOCKED_SENDERS] = settings.smsBlockedSenders
            .mapNotNull { normalizeSmsSenderKey(it).takeIf(String::isNotEmpty) }
            .toSet()
        this[KEY_COLOR_THEME] = settings.colorTheme.name
        this[KEY_THEME_MODE] = settings.themeMode.name
        this[KEY_MESSAGE_TEXT_SIZE_SP] = clampMessageTextSizeSp(settings.messageTextSizeSp)
        this[KEY_MESSAGE_CORNER_RADIUS_DP] = clampMessageCornerRadiusDp(settings.messageCornerRadiusDp)
        this[KEY_CHAT_BACKGROUND_PATTERN] = settings.chatBackgroundPattern.name
        this[KEY_CUSTOM_WALLPAPER_PATH] = settings.customWallpaperPath.trim()
        this[KEY_GRADIENT_BUBBLES_ENABLED] = settings.gradientBubblesEnabled
        this[KEY_AUTO_CHECK_UPDATES_ENABLED] = settings.autoCheckUpdatesEnabled
        this[KEY_INCLUDE_BETA_UPDATES] = settings.includeBetaUpdates
        this[KEY_LAST_UPDATE_CHECK_EPOCH_MS] = settings.lastUpdateCheckEpochMs.coerceAtLeast(0L)
        this[KEY_SKIPPED_UPDATE_VERSION] = settings.skippedUpdateVersion.trim()
    }


    companion object {
        const val DEFAULT_FILE_NAME = "shield_settings.preferences_pb"

        private val KEY_PROTECTION_ENABLED = booleanPreferencesKey("protection_enabled")
        private val KEY_ENFORCEMENT_MODE = stringPreferencesKey("enforcement_mode")
        private val KEY_ALLOW_MUTUAL_GROUP_MEMBERS = booleanPreferencesKey("allow_mutual_group_members")
        private val KEY_AUTO_LEAVE_STRANGER_GROUPS = booleanPreferencesKey("auto_leave_stranger_groups")
        private val KEY_BLOCK_STRANGER_GROUP_INVITER = booleanPreferencesKey("block_stranger_group_inviter")
        private val KEY_ACTIVATED_AT_EPOCH_SEC = longPreferencesKey("activated_at_epoch_sec")
        private val KEY_LAST_PROCESSED_MESSAGE_EPOCH_SEC = longPreferencesKey("last_processed_message_epoch_sec")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_NOTIFY_ALLOWED_DMS = booleanPreferencesKey("notify_allowed_dms")
        private val KEY_SMS_PROTECTION_ENABLED = booleanPreferencesKey("sms_protection_enabled")
        private val KEY_SMS_SKIP_SAVED_CONTACTS = booleanPreferencesKey("sms_skip_saved_contacts")
        private val KEY_UNIFIED_INBOX_ENABLED = booleanPreferencesKey("unified_inbox_enabled")
        private val KEY_DEFAULT_REACTION_EMOJI = stringPreferencesKey("default_reaction_emoji")
        private val KEY_MUTED_SMS_THREAD_IDS = stringSetPreferencesKey("muted_sms_thread_ids")
        private val KEY_SMS_ALLOWED_SENDERS = stringSetPreferencesKey("sms_allowed_senders")
        private val KEY_SMS_BLOCKED_SENDERS = stringSetPreferencesKey("sms_blocked_senders")
        private val KEY_COLOR_THEME = stringPreferencesKey("color_theme")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_MESSAGE_TEXT_SIZE_SP = intPreferencesKey("message_text_size_sp")
        private val KEY_MESSAGE_CORNER_RADIUS_DP = intPreferencesKey("message_corner_radius_dp")
        private val KEY_CHAT_BACKGROUND_PATTERN = stringPreferencesKey("chat_background_pattern")
        private val KEY_CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        private val KEY_GRADIENT_BUBBLES_ENABLED = booleanPreferencesKey("gradient_bubbles_enabled")
        private val KEY_AUTO_CHECK_UPDATES_ENABLED = booleanPreferencesKey("auto_check_updates_enabled")
        private val KEY_INCLUDE_BETA_UPDATES = booleanPreferencesKey("include_beta_updates")
        private val KEY_LAST_UPDATE_CHECK_EPOCH_MS = longPreferencesKey("last_update_check_epoch_ms")
        private val KEY_SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")

        private val dataStoreCache = ConcurrentHashMap<String, DataStore<Preferences>>()

        fun getOrCreateDefault(
            context: Context,
            collectorScope: CoroutineScope,
            fileName: String = DEFAULT_FILE_NAME,
        ): SettingsStore {
            val file = File(context.applicationContext.filesDir, "datastore/$fileName")
                .canonicalFile
                .also { it.parentFile?.mkdirs() }
            val dataStore = dataStoreCache.computeIfAbsent(file.path) {
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                ) { file }
            }
            return SettingsStore(dataStore = dataStore, scope = collectorScope)
        }

        fun create(
            context: Context,
            scope: CoroutineScope,
            fileName: String = DEFAULT_FILE_NAME,
        ): SettingsStore {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
                File(context.applicationContext.filesDir, "datastore/$fileName")
                    .canonicalFile
                    .also { it.parentFile?.mkdirs() }
            }
            return SettingsStore(dataStore = dataStore, scope = scope)
        }
    }
}
