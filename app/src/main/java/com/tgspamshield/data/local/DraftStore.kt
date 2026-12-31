package com.tgspamshield.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tgspamshield.domain.repository.DraftRepository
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

class DraftStore(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
) : DraftRepository {

    constructor(context: Context) : this(
        dataStore = getOrCreateDataStore(context.applicationContext),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    override val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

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
                .map { prefs -> prefs.toDraftMap() }
                .collect { mapped ->
                    _drafts.value = mapped
                }
        }
    }

    suspend fun getDrafts(): Map<String, String> {
        val current = safePreferencesFlow.first().toDraftMap()
        _drafts.value = current
        return current
    }

    override suspend fun saveDraft(conversationKey: String, text: String) {
        val key = conversationKey.trim()
        if (key.isEmpty()) return
        if (text.isBlank()) {
            clearDraft(key)
            return
        }
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey(key)] = text
            _drafts.value = prefs.toDraftMap()
        }
    }

    override suspend fun clearDraft(conversationKey: String) {
        val key = conversationKey.trim()
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            prefs.remove(stringPreferencesKey(key))
            _drafts.value = prefs.toDraftMap()
        }
    }

    private fun Preferences.toDraftMap(): Map<String, String> =
        asMap().entries.mapNotNull { (prefKey, value) ->
            val text = value as? String
            if (prefKey.name.isNotBlank() && !text.isNullOrBlank()) {
                prefKey.name to text
            } else {
                null
            }
        }.toMap()

    companion object {
        const val DEFAULT_FILE_NAME = "signalguard_drafts.preferences_pb"

        private val dataStoreCache = ConcurrentHashMap<String, DataStore<Preferences>>()

        private fun getOrCreateDataStore(
            context: Context,
            fileName: String = DEFAULT_FILE_NAME,
        ): DataStore<Preferences> {
            val file = File(context.applicationContext.filesDir, "datastore/$fileName")
                .canonicalFile
                .also { it.parentFile?.mkdirs() }
            return dataStoreCache.computeIfAbsent(file.path) {
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                ) { file }
            }
        }

        fun getOrCreateDefault(
            context: Context,
            collectorScope: CoroutineScope,
            fileName: String = DEFAULT_FILE_NAME,
        ): DraftStore {
            return DraftStore(
                dataStore = getOrCreateDataStore(context.applicationContext, fileName),
                scope = collectorScope,
            )
        }
    }
}
