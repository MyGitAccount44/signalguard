package com.tgspamshield.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.domain.repository.DraftRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DraftStoreTest {

    private val createdFiles = mutableListOf<File>()

    private fun newTempPrefsFile(): File {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "datastore-draft-tests").apply { mkdirs() }
        return File(dir, "drafts_${UUID.randomUUID()}.preferences_pb").canonicalFile.also {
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
    fun conversationKeyHelpersFormatExpectedKeys() {
        assertEquals("tg_12345", DraftRepository.telegramKey(12345L))
        assertEquals("tg_-100999", DraftRepository.telegramKey(-100999L))
        assertEquals("sms_42", DraftRepository.smsKey(42L))
    }

    @Test
    fun saveUpdateBlankClearsAndClearDraftPersistAcrossReopenedFile() = runTest {
        val prefsFile = newTempPrefsFile()
        val scope1 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val store1 = DraftStore(dataStore = dataStore1, scope = scope1)

        assertTrue(store1.getDrafts().isEmpty())

        val tgKey = DraftRepository.telegramKey(101L)
        val smsKey = DraftRepository.smsKey(55L)

        store1.saveDraft(tgKey, "Hello Telegram")
        store1.saveDraft(smsKey, "Hello SMS")
        assertEquals("Hello Telegram", store1.drafts.value[tgKey])
        assertEquals("Hello SMS", store1.drafts.value[smsKey])

        // Update existing draft
        store1.saveDraft(tgKey, "Updated Telegram draft")
        assertEquals("Updated Telegram draft", store1.drafts.value[tgKey])

        // Blank text clears the entry
        store1.saveDraft(smsKey, "   ")
        assertNull(store1.drafts.value[smsKey])
        assertFalseOrNull(store1.getDrafts().containsKey(smsKey))

        scope1.coroutineContext.job.cancelAndJoin()

        // Reopen file with new DataStore & scope
        val scope2 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val store2 = DraftStore(dataStore = dataStore2, scope = scope2)
        val reopened = store2.getDrafts()
        advanceUntilIdle()

        assertEquals("Updated Telegram draft", reopened[tgKey])
        assertNull(reopened[smsKey])
        assertEquals("Updated Telegram draft", store2.drafts.value[tgKey])

        // Explicit clearDraft removes entry and persists
        store2.clearDraft(tgKey)
        assertTrue(store2.drafts.value.isEmpty())

        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(
            backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext.job),
        )
        val dataStore3 = PreferenceDataStoreFactory.create(scope = scope3) { prefsFile }
        val store3 = DraftStore(dataStore = dataStore3, scope = scope3)
        assertTrue(store3.getDrafts().isEmpty())
    }

    @Test
    fun contextConstructorReadsAndWritesDrafts() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = DraftStore(context)
        val key = DraftRepository.telegramKey(99999L)
        store.saveDraft(key, "Context draft")
        assertEquals("Context draft", store.drafts.value[key])
        store.clearDraft(key)
        assertNull(store.drafts.value[key])
    }

    private fun assertFalseOrNull(condition: Boolean) {
        assertEquals(false, condition)
    }
}
