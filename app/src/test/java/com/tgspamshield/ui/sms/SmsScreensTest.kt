package com.tgspamshield.ui.sms

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Telephony
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.messaging.MessageDeliveryStatus
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeIncomingSmsNotifier
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.sms.mapSmsDeliveryStatus
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SmsScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxRendersThreadRowsUnreadBadgeAndHandlesRowClick() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 10L,
                    address = "+15550101",
                    displayName = "Alex Neighbor",
                    snippet = "See you at 5pm",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 3,
                ),
                SmsThreadSummary(
                    threadId = 11L,
                    address = "+15550199",
                    displayName = null,
                    snippet = "Package delivery update",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsInboxViewModel(smsStore = fakeStore)
        val opened = mutableListOf<Pair<Long, String>>()

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsInboxRoute(
                    viewModel = viewModel,
                    onOpenThread = { threadId, address -> opened += threadId to address },
                )
            }
        }

        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("See you at 5pm").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()

        composeRule.onNodeWithText("+15550199").assertIsDisplayed()
        composeRule.onNodeWithText("Package delivery update").assertIsDisplayed()

        composeRule.onNodeWithTag("sms_thread_row_10").performClick()
        assertEquals(listOf(10L to "+15550101"), opened)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxShowsBannersWhenNotDefaultAndMissingPermissionsAndHidesWhenGranted() {
        var defaultClicked = 0
        var permissionsClicked = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsInboxContent(
                    uiState = SmsInboxUiState(),
                    isDefaultSmsApp = false,
                    hasSmsPermissions = false,
                    onRequestDefaultSmsApp = { defaultClicked += 1 },
                    onRequestSmsPermissions = { permissionsClicked += 1 },
                    onRefresh = {},
                    onOpenThread = { _, _ -> },
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_set_default_sms").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("btn_grant_sms_permissions").assertIsDisplayed().performClick()
        assertEquals(1, defaultClicked)
        assertEquals(1, permissionsClicked)
        composeRule.onNodeWithText("No messages yet").assertIsDisplayed()
    }

    @Test
    fun smsInboxHidesBannersWhenDefaultAndPermissionsGrantedAndOpensNewMessageDialog() {
        val opened = mutableListOf<Pair<Long, String>>()

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsInboxContent(
                    uiState = SmsInboxUiState(),
                    isDefaultSmsApp = true,
                    hasSmsPermissions = true,
                    onRequestDefaultSmsApp = {},
                    onRequestSmsPermissions = {},
                    onRefresh = {},
                    onOpenThread = { threadId, address -> opened += threadId to address },
                    onDismissError = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("btn_set_default_sms").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("btn_grant_sms_permissions").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("No messages yet").assertIsDisplayed()

        composeRule.onNodeWithTag("fab_new_sms").performClick()
        composeRule.onNodeWithText("New Message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_start_new_sms").assertIsNotEnabled()

        composeRule.onNodeWithTag("input_new_sms_address").performTextInput("+15550100")
        composeRule.onNodeWithTag("btn_start_new_sms").assertIsEnabled().performClick()

        assertEquals(listOf(0L to "+15550100"), opened)
    }

    @Test
    fun smsThreadDisplaysChronologicalBubblesMarksReadAndSendsMessage() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hello there",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 1,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Second reply",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                    ),
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "First incoming",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = false,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )

        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
            nowEpochMs = { 1_735_000_300_000L },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(listOf(42L), fakeStore.markedReadThreadIds)
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()

        val firstBounds = composeRule.onNodeWithText("First incoming").fetchSemanticsNode().boundsInRoot
        val secondBounds = composeRule.onNodeWithText("Second reply").fetchSemanticsNode().boundsInRoot
        assertTrue(firstBounds.top < secondBounds.top)

        composeRule.onNodeWithTag("input_sms_composer").performTextInput("On my way!")
        composeRule.onNodeWithTag("btn_send_sms").assertIsEnabled().performClick()

        assertEquals(listOf("+15550100" to "On my way!"), fakeStore.sentMessages)
        assertEquals(
            listOf(Triple("+15550100", "On my way!", 1_735_000_300_000L)),
            fakeStore.insertedOutgoing,
        )
        composeRule.onNodeWithText("On my way!").assertIsDisplayed()
    }

    @Test
    fun smsThreadShowsInlineErrorWhenMissingPermissionOrSendFails() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)

        val fakeStore = FakeSmsStore()
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 0L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertTrue(fakeStore.markedReadThreadIds.isEmpty())

        composeRule.onNodeWithTag("input_sms_composer").performTextInput("Test without permission")
        composeRule.onNodeWithTag("btn_send_sms").performClick()

        composeRule.onNodeWithText("Grant SEND_SMS permission to send messages.").assertIsDisplayed()
        assertTrue(fakeStore.sentMessages.isEmpty())

        // Now test sendSms failure directly via granted permission
        fakeStore.sendSmsResult = false
        viewModel.sendMessage(isDefaultSmsApp = true, hasSendPermission = true)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Failed to send SMS. Check signal and SMS permissions.")
            .assertIsDisplayed()
        assertEquals(1, fakeStore.sentMessages.size)
        assertTrue(fakeStore.insertedOutgoing.isEmpty())
    }

    @Test
    fun smsThreadDeletesThreadViaConfirmationDialog() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 77L,
                    address = "+15550100",
                    displayName = null,
                    snippet = "Spam text",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                77L to listOf(
                    SmsMessageRecord(
                        id = 10L,
                        threadId = 77L,
                        address = "+15550100",
                        body = "Spam text",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 77L,
            initialAddress = "+15550100",
        )
        var backCalls = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = { backCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("btn_sms_chat_more").performClick()
        composeRule.onNodeWithTag("menu_sms_chat_overflow").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_sms_delete_thread").performClick()
        composeRule.onNodeWithText("Delete Conversation?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(0, composeRule.onAllNodesWithText("Delete Conversation?").fetchSemanticsNodes().size)
        assertTrue(fakeStore.deletedThreadIds.isEmpty())

        composeRule.onNodeWithTag("btn_sms_chat_more").performClick()
        composeRule.onNodeWithTag("menu_sms_delete_thread").performClick()
        composeRule.onNodeWithTag("btn_confirm_delete_sms_thread").performClick()

        assertEquals(listOf(77L), fakeStore.deletedThreadIds)
        assertEquals(1, backCalls)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxSearchFiltersByDisplayNameAddressAndSnippetAndShowsEmptyState() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 10L,
                    address = "+15550101",
                    displayName = "Alex Neighbor",
                    snippet = "See you at 5pm",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
                SmsThreadSummary(
                    threadId = 11L,
                    address = "+15550199",
                    displayName = null,
                    snippet = "Package delivery update",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsInboxViewModel(smsStore = fakeStore)

        var backDispatcher: OnBackPressedDispatcher? = null
        var outerBackCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) { outerBackCalls += 1 }
                SmsInboxRoute(
                    viewModel = viewModel,
                    onOpenThread = { _, _ -> },
                )
            }
        }

        // Hidden by default; Search FAB visible
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_sms").assertIsDisplayed()

        // Tap Search FAB -> expands search and hides Search FAB
        composeRule.onNodeWithTag("fab_search_sms").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_sms").fetchSemanticsNodes().size)

        // Filter by displayName
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("alex")
        composeRule.onNodeWithTag("sms_thread_row_10").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_11").fetchSemanticsNodes().size)

        // Filter by address
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("0199")
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_10").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("sms_thread_row_11").assertIsDisplayed()

        // Filter by snippet
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("5PM")
        composeRule.onNodeWithTag("sms_thread_row_10").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_11").fetchSemanticsNodes().size)

        // Empty search state
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("nomatch")
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_10").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_11").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("No conversations match \"nomatch\"").assertIsDisplayed()

        // Close button collapses search and restores all rows + FAB
        composeRule.onNodeWithTag("btn_close_inbox_search").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_sms").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_thread_row_10").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_thread_row_11").assertIsDisplayed()

        // BackHandler collapses search and clears query without leaving screen
        composeRule.onNodeWithTag("fab_search_sms").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("alex")
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_11").fetchSemanticsNodes().size)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, outerBackCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_sms").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_thread_row_10").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_thread_row_11").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadRendersTwoDateDividersWhenMessagesSpanTwoCalendarDays() {
        val dayTwoMs = 1_735_000_000_000L
        val dayOneMs = dayTwoMs - 2 * 86_400_000L

        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Second day message",
                    dateEpochMs = dayTwoMs,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "First day message",
                        dateEpochMs = dayOneMs,
                        isIncoming = true,
                        isRead = true,
                    ),
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Same first day follow-up",
                        dateEpochMs = dayOneMs + 60_000L,
                        isIncoming = false,
                        isRead = true,
                    ),
                    SmsMessageRecord(
                        id = 3L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Second day message",
                        dateEpochMs = dayTwoMs,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )

        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("chat_date_divider").assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxDisplaysCachedThreadsImmediatelyWhileRefreshIsPending() {
        val gate = CompletableDeferred<Unit>()
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 10L,
                    address = "+15550101",
                    displayName = "Cached Neighbor",
                    snippet = "Instant cached SMS",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 1,
                ),
            ),
        ).apply {
            getThreadsGate = gate
        }
        val viewModel = SmsInboxViewModel(smsStore = fakeStore)

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsInboxRoute(
                    viewModel = viewModel,
                    onOpenThread = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("sms_thread_row_10").assertIsDisplayed()
        composeRule.onNodeWithText("Cached Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("Instant cached SMS").assertIsDisplayed()

        gate.complete(Unit)
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxLongPressMultiSelectMutesAndDeletesViaConfirmationDialog() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 10L,
                    address = "+15550101",
                    displayName = "Alex Neighbor",
                    snippet = "See you at 5pm",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepository = InMemorySettingsRepository()
        val viewModel = SmsInboxViewModel(
            smsStore = fakeStore,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsInboxRoute(
                    viewModel = viewModel,
                    onOpenThread = { _, _ -> },
                )
            }
        }

        // Long-press row -> multi-select bar appears with Mute & Delete, FABs hidden
        composeRule.onNodeWithTag("sms_thread_row_10").performTouchInput { longClick() }
        composeRule.onNodeWithTag("inbox_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_delete").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_sms").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("fab_new_sms").fetchSemanticsNodes().size)

        // Mute thread
        composeRule.onNodeWithTag("btn_multiselect_mute").performClick()
        composeRule.waitForIdle()
        assertTrue(10L in settingsRepository.settings.value.mutedSmsThreadIds)
        composeRule.onAllNodesWithContentDescription("Muted").assertCountEquals(1)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_multiselect_bar").fetchSemanticsNodes().size)

        // Long-press again -> Delete via confirm dialog
        composeRule.onNodeWithTag("sms_thread_row_10").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_multiselect_delete").performClick()
        composeRule.onNodeWithText("Delete 1 conversation?").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_confirm_multiselect_delete").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(10L), fakeStore.deletedThreadIds)
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_10").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadLongPressOpensActionDialogDeletesMessageAndEntersMultiSelect() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Second SMS",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "First SMS to delete",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Second SMS to select",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        // Long-press first bubble -> opens sms_message_action_dialog
        composeRule.onNodeWithTag("sms_message_1").performTouchInput { longClick() }
        composeRule.onNodeWithTag("sms_message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_quick_react_👍").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_forward_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_copy_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_delete_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_select_more").assertIsDisplayed()

        composeRule.onNodeWithText("Forward").assertIsDisplayed()
        composeRule.onNodeWithText("Copy").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        composeRule.onNodeWithText("Select more").assertIsDisplayed()

        // Tap Delete -> deletes message 1
        composeRule.onNodeWithTag("btn_sms_delete_message").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1L), fakeStore.deletedMessageIds)
        assertEquals(0, composeRule.onAllNodesWithTag("sms_message_1").fetchSemanticsNodes().size)

        // Long-press second bubble -> tap Select more -> enters multi-select mode
        composeRule.onNodeWithTag("sms_message_2").performTouchInput { longClick() }
        composeRule.onNodeWithTag("sms_message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_select_more").performClick()

        composeRule.onNodeWithTag("sms_thread_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_multiselect_copy").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_multiselect_forward").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_multiselect_delete").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadDoubleTapSendsDefaultReactionSms() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "See you soon!",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "See you soon!",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val settingsRepository = InMemorySettingsRepository(
            ShieldSettings(defaultReactionEmoji = "🔥"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
            nowEpochMs = { 1_735_000_200_000L },
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_message_1").performTouchInput { doubleClick() }
        composeRule.waitForIdle()

        val expectedReaction = "🔥 \"See you soon!\""
        assertEquals(listOf("+15550100" to expectedReaction), fakeStore.sentMessages)
        assertEquals(
            listOf(Triple("+15550100", expectedReaction, 1_735_000_200_000L)),
            fakeStore.insertedOutgoing,
        )
        composeRule.onNodeWithText(expectedReaction).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadBackHandlerDismissesActionDialogForwardDialogAndMultiSelectBeforeNavigatingBack() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hello SMS",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Hello SMS",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        var backDispatcher: OnBackPressedDispatcher? = null
        var backCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) {
                    backCalls += 1
                }
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = { backCalls += 1 },
                )
            }
        }

        // 1. Action dialog dismissed on Back
        composeRule.onNodeWithTag("sms_message_1").performTouchInput { longClick() }
        composeRule.onNodeWithTag("sms_message_action_dialog").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_message_action_dialog").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 2. Multi-select + Forward dialog: Back closes dialog first, then clears selection
        composeRule.onNodeWithTag("sms_message_1").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_sms_select_more").performClick()
        composeRule.onNodeWithTag("sms_thread_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_multiselect_forward").performClick()
        composeRule.onNodeWithTag("sms_forward_dialog").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_forward_dialog").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("sms_thread_multiselect_bar").assertIsDisplayed()
        assertEquals(0, backCalls)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_multiselect_bar").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 3. No active overlay or mode: normal back navigation fires
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, backCalls)
    }

    @Test
    fun smsThreadViewModelCancelsThreadNotificationSetsActiveThreadIdAndClearsOnCleared() {
        val fakeStore = FakeSmsStore(
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Hi",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = false,
                    ),
                ),
            ),
        )
        val fakeNotifier = FakeIncomingSmsNotifier()
        val viewModelStore = ViewModelStore()
        val factory = SmsThreadViewModel.factory(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
            incomingSmsNotifier = fakeNotifier,
        )

        ViewModelProvider(viewModelStore, factory)[SmsThreadViewModel::class.java]
        composeRule.waitForIdle()

        assertEquals(42L, fakeNotifier.activeThreadId)
        assertTrue(42L in fakeNotifier.cancelledThreadIds)

        viewModelStore.clear()
        assertNull(fakeNotifier.activeThreadId)
    }

    @Test
    fun mapSmsDeliveryStatusMapsCompleteOutboxQueuedAndSent() {
        assertEquals(
            MessageDeliveryStatus.READ,
            mapSmsDeliveryStatus(
                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                status = Telephony.Sms.STATUS_COMPLETE,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENDING,
            mapSmsDeliveryStatus(
                type = Telephony.Sms.MESSAGE_TYPE_OUTBOX,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENDING,
            mapSmsDeliveryStatus(
                type = Telephony.Sms.MESSAGE_TYPE_QUEUED,
                status = Telephony.Sms.STATUS_PENDING,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENT,
            mapSmsDeliveryStatus(
                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadRendersDeliveryStatusCheckmarksOnOutgoingBubblesOnly() {
        val fakeStore = FakeSmsStore(
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Incoming message",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.SENT,
                    ),
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Queued SMS",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.SENDING,
                    ),
                    SmsMessageRecord(
                        id = 3L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Sent SMS",
                        dateEpochMs = 1_735_000_300_000L,
                        isIncoming = false,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.SENT,
                    ),
                    SmsMessageRecord(
                        id = 4L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Delivered SMS",
                        dateEpochMs = 1_735_000_400_000L,
                        isIncoming = false,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.READ,
                    ),
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("receipt_sent_1", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_read_1", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_sending_1", useUnmergedTree = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("receipt_sending_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_sent_3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_read_4", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadTopBarRendersAvatar() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hello",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("AN", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadIncomingAndOutgoingBubblesRenderWithGradientsEnabled() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Outgoing gradient SMS",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Incoming gradient SMS",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Outgoing gradient SMS",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme(
                colorTheme = AppColorTheme.CYBER_PULSE,
                gradientBubblesEnabled = true,
            ) {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_message_1").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming gradient SMS").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_message_2").assertIsDisplayed()
        composeRule.onNodeWithText("Outgoing gradient SMS").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadSendingMessageIncrementsScrollToBottomNonceAndScrollsToBottomFromTop() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val initialList = (1L..40L).map { id ->
            SmsMessageRecord(
                id = id,
                threadId = 42L,
                address = "+15550100",
                body = "SMS history $id",
                dateEpochMs = 1_735_000_000_000L + id * 1_000L,
                isIncoming = id % 2L == 1L,
                isRead = true,
            )
        }
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "SMS history 40",
                    dateEpochMs = 1_735_000_040_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(42L to initialList),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
            nowEpochMs = { 1_735_000_050_000L },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 40
        }
        assertEquals(0, viewModel.uiState.value.scrollToBottomNonce)
        composeRule.onNodeWithText("SMS history 40").assertIsDisplayed()

        // Scroll to top (reversed index 39) -> old message visible, bottom off-screen
        composeRule.onNodeWithTag("sms_thread_message_list").performScrollToIndex(39)
        composeRule.onNodeWithText("SMS history 1").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("SMS history 40").fetchSemanticsNodes().size)

        // Send message -> scrollToBottomNonce increments & scrolls smoothly to bottom
        composeRule.onNodeWithTag("input_sms_composer").performTextInput("Reply from top")
        composeRule.onNodeWithTag("btn_send_sms").assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.scrollToBottomNonce == 1 &&
                composeRule.onAllNodesWithText("Reply from top").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Reply from top").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("SMS history 1").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadNewMessageAutoScrollsOnlyWhenNearBottomAndNotWhenScrolledUp() {
        val initialList = (1L..40L).map { id ->
            SmsMessageRecord(
                id = id,
                threadId = 42L,
                address = "+15550100",
                body = "SMS thread $id",
                dateEpochMs = 1_735_000_000_000L + id * 1_000L,
                isIncoming = true,
                isRead = true,
            )
        }
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "SMS thread 40",
                    dateEpochMs = 1_735_000_040_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(42L to initialList),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 40
        }

        // Scroll to top (reversed index 39) -> incoming message should NOT yank user away from top
        composeRule.onNodeWithTag("sms_thread_message_list").performScrollToIndex(39)
        composeRule.onNodeWithText("SMS thread 1").assertIsDisplayed()

        fakeStore.messagesByThread[42L]?.add(
            SmsMessageRecord(
                id = 41L,
                threadId = 42L,
                address = "+15550100",
                body = "Incoming SMS while at top",
                dateEpochMs = 1_735_000_041_000L,
                isIncoming = true,
                isRead = false,
            ),
        )
        composeRule.runOnUiThread {
            viewModel.refresh()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 41
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SMS thread 1").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Incoming SMS while at top").fetchSemanticsNodes().size)

        // Scroll to bottom (reversed index 0) -> next incoming message SHOULD auto-scroll into view
        composeRule.onNodeWithTag("sms_thread_message_list").performScrollToIndex(0)
        composeRule.onNodeWithText("Incoming SMS while at top").assertIsDisplayed()

        fakeStore.messagesByThread[42L]?.add(
            SmsMessageRecord(
                id = 42L,
                threadId = 42L,
                address = "+15550100",
                body = "Incoming SMS near bottom",
                dateEpochMs = 1_735_000_042_000L,
                isIncoming = true,
                isRead = false,
            ),
        )
        composeRule.runOnUiThread {
            viewModel.refresh()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Incoming SMS near bottom").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Incoming SMS near bottom").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadRendersInlineTimestampForShortBubbleAndStackedForMultilineBubble() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Got em",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "Got em",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = false,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.READ,
                    ),
                    SmsMessageRecord(
                        id = 2L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "First line\nSecond line",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                        deliveryStatus = MessageDeliveryStatus.SENT,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        val shortTextBounds = composeRule
            .onNodeWithText("Got em", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val shortReceiptBounds = composeRule
            .onNodeWithTag("receipt_read_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(shortReceiptBounds.left >= shortTextBounds.right)
        assertTrue(shortReceiptBounds.top < shortTextBounds.bottom)

        val multiTextBounds = composeRule
            .onNodeWithText("First line\nSecond line", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val multiReceiptBounds = composeRule
            .onNodeWithTag("receipt_sent_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(multiReceiptBounds.top >= multiTextBounds.bottom)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadFloatingScrollToBottomButtonAppearsWhenScrolledUpAndScrollsToNewest() {
        val initialList = (1L..40L).map { id ->
            SmsMessageRecord(
                id = id,
                threadId = 42L,
                address = "+15550100",
                body = "Scrollable SMS $id",
                dateEpochMs = 1_735_000_000_000L + id * 1_000L,
                isIncoming = id % 2L == 1L,
                isRead = true,
            )
        }
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Scrollable SMS 40",
                    dateEpochMs = 1_735_000_040_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(42L to initialList),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 40
        }
        composeRule.onNodeWithText("Scrollable SMS 40").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_scroll_to_bottom").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("sms_thread_message_list").performScrollToIndex(39)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scrollable SMS 1").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Scrollable SMS 40").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("btn_scroll_to_bottom").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Scrollable SMS 40").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Scrollable SMS 40").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("btn_scroll_to_bottom").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadShowsFloatingTopBarInNormalModeAndContextualTopBarInMultiSelect() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hello",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 1L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "First SMS below floating bar",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("floating_sms_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_chat_more").assertIsDisplayed()
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_multiselect_bar").fetchSemanticsNodes().size)

        val floatingBarBounds = composeRule.onNodeWithTag("floating_sms_top_bar").fetchSemanticsNode().boundsInRoot
        val firstMessageBounds = composeRule.onNodeWithTag("sms_message_1").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected first SMS bubble top (${firstMessageBounds.top}) to clear floating bar bottom (${floatingBarBounds.bottom})",
            firstMessageBounds.top >= floatingBarBounds.bottom,
        )

        // Enter multi-select mode -> solid contextual TopAppBar replaces floating bar
        composeRule.onNodeWithTag("sms_message_1").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_sms_select_more").performClick()

        composeRule.onNodeWithTag("sms_thread_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("floating_sms_top_bar").fetchSemanticsNodes().size)

        // Clear selection -> floating pill bar returns
        composeRule.onNodeWithTag("btn_sms_multiselect_close").performClick()
        composeRule.onNodeWithTag("floating_sms_top_bar").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_multiselect_bar").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadDisplaysAttachMediaButtonAndMenuWithTakePhotoOption() {
        val fakeStore = FakeSmsStore()
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )
        var takePhotoCalls = 0
        var pickMediaCalls = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                    onPickMediaOverride = { pickMediaCalls++ },
                    onTakePhotoOverride = { takePhotoCalls++ },
                )
            }
        }

        composeRule.onNodeWithTag("btn_attach_media").assertIsDisplayed().assertIsEnabled().performClick()
        composeRule.onNodeWithTag("attach_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("attach_option_camera").assertIsDisplayed()
        composeRule.onNodeWithText("Take Photo").assertIsDisplayed()
        composeRule.onNodeWithTag("attach_menu_photo").assertIsDisplayed()

        composeRule.onNodeWithTag("attach_option_camera").performClick()
        assertEquals(1, takePhotoCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("btn_attach_media").performClick()
        composeRule.onNodeWithTag("attach_menu_photo").performClick()
        assertEquals(1, pickMediaCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadStagingGifShowsPreviewStripAndClearButtonRemovesIt() {
        val fakeStore = FakeSmsStore()
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("sms_staged_media_preview").fetchSemanticsNodes().size)

        composeRule.runOnIdle {
            viewModel.stageMedia(path = "/tmp/funny.gif", mimeType = "image/gif")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sms_staged_media_preview").assertIsDisplayed()
        composeRule.onNodeWithText("GIF").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_clear_staged_media").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("sms_staged_media_preview").fetchSemanticsNodes().size)
        assertNull(viewModel.uiState.value.stagedMediaPath)
        assertNull(viewModel.uiState.value.stagedMediaMimeType)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadSendingWithStagedGifAndEmptyTextCallsSendMmsAndClearsStagedMedia() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hi",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_send_sms").assertIsNotEnabled()

        composeRule.runOnIdle {
            viewModel.stageMedia(path = "/tmp/party.gif", mimeType = "image/gif")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sms_staged_media_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_send_sms").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                FakeSmsStore.SentMmsRecord(
                    address = "+15550100",
                    mediaPath = "/tmp/party.gif",
                    mimeType = "image/gif",
                    caption = "",
                ),
            ),
            fakeStore.sentMms,
        )
        assertTrue(fakeStore.sentMessages.isEmpty())
        assertNull(viewModel.uiState.value.stagedMediaPath)
        assertNull(viewModel.uiState.value.stagedMediaMimeType)
        assertEquals(0, composeRule.onAllNodesWithTag("sms_staged_media_preview").fetchSemanticsNodes().size)

        val sentMsgId = fakeStore.messagesByThread[42L]?.lastOrNull()?.id
        assertTrue(sentMsgId != null)
        composeRule.onNodeWithTag("sms_media_bubble_$sentMsgId", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadRendersInlineMmsGifBubbleAndOpensLightboxOnTap() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "[GIF]",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 77L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = true,
                        isRead = true,
                        mediaUri = "/tmp/dance.gif",
                        mediaMimeType = "image/gif",
                        isMms = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_media_bubble_77", useUnmergedTree = true).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sms_media_lightbox").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_lightbox_gif", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("btn_close_sms_lightbox").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_media_lightbox").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadRendersContentUriMmsImageBubbleAndLightboxWithoutFallbackEmoji() {
        LocalBitmapCache.clear()
        val tempPng = File.createTempFile("mms_part_42_", ".png")
        try {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            bitmap.recycle()

            val mmsProvider = object : ContentProvider() {
                override fun onCreate(): Boolean = true
                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?,
                ): Cursor? = null
                override fun getType(uri: Uri): String = "image/png"
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
                override fun update(
                    uri: Uri,
                    values: ContentValues?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                ): Int = 0
                override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                    return ParcelFileDescriptor.open(tempPng, ParcelFileDescriptor.MODE_READ_ONLY)
                }
            }.apply {
                attachInfo(
                    ApplicationProvider.getApplicationContext(),
                    ProviderInfo().apply { authority = "mms" },
                )
            }
            ShadowContentResolver.registerProviderInternal("mms", mmsProvider)

            val fakeStore = FakeSmsStore(
                initialThreads = listOf(
                    SmsThreadSummary(
                        threadId = 42L,
                        address = "+15550100",
                        displayName = "Alex Neighbor",
                        snippet = "[Photo]",
                        dateEpochMs = 1_735_000_200_000L,
                        unreadCount = 0,
                    ),
                ),
                initialMessages = mapOf(
                    42L to listOf(
                        SmsMessageRecord(
                            id = 78L,
                            threadId = 42L,
                            address = "+15550100",
                            body = "",
                            dateEpochMs = 1_735_000_200_000L,
                            isIncoming = true,
                            isRead = true,
                            mediaUri = "content://mms/part/42",
                            mediaMimeType = "image/png",
                            isMms = true,
                        ),
                    ),
                ),
                initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
            )
            val viewModel = SmsThreadViewModel(
                smsStore = fakeStore,
                initialThreadId = 42L,
                initialAddress = "+15550100",
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    SmsThreadRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithContentDescription("Photo attachment", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithContentDescription("Photo attachment", useUnmergedTree = true)
                .assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithText("📷", useUnmergedTree = true).fetchSemanticsNodes().size,
            )

            composeRule.onNodeWithTag("sms_media_bubble_78", useUnmergedTree = true).performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithContentDescription("Photo preview", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("sms_media_lightbox").assertIsDisplayed()
            composeRule.onNodeWithTag("sms_lightbox_image", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithText("📷", useUnmergedTree = true).fetchSemanticsNodes().size,
            )
        } finally {
            LocalBitmapCache.clear()
            tempPng.delete()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadDeletesMmsGifMessageViaActionDialogAndMultiSelect() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "GIF",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 77L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = false,
                        isRead = true,
                        mediaUri = "/tmp/dance.gif",
                        mediaMimeType = "image/gif",
                        isMms = true,
                    ),
                    SmsMessageRecord(
                        id = 78L,
                        threadId = 42L,
                        address = "+15550100",
                        body = "",
                        dateEpochMs = 1_735_000_200_000L,
                        isIncoming = false,
                        isRead = true,
                        mediaUri = "/tmp/wave.gif",
                        mediaMimeType = "image/gif",
                        isMms = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_media_bubble_77", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sms_media_bubble_78", useUnmergedTree = true).assertIsDisplayed()

        // Delete first GIF via long-press action dialog
        composeRule.onNodeWithTag("sms_media_bubble_77", useUnmergedTree = true).performTouchInput { longClick() }
        composeRule.onNodeWithTag("sms_message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_sms_delete_message").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(77L), fakeStore.deletedMessageIds)
        assertEquals(0, composeRule.onAllNodesWithTag("sms_media_bubble_77", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(listOf(78L), viewModel.uiState.value.messages.map { it.id })

        // Delete second GIF via multi-select
        composeRule.onNodeWithTag("sms_media_bubble_78", useUnmergedTree = true).performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_sms_select_more").performClick()
        composeRule.onNodeWithTag("btn_sms_multiselect_delete").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(77L, 78L), fakeStore.deletedMessageIds)
        assertTrue(viewModel.uiState.value.messages.isEmpty())
        assertEquals(0, composeRule.onAllNodesWithTag("sms_media_bubble_78", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadShowsCarrierErrorMessageFromMmsSendResultWhenMmsFails() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val expectedError =
            "GIF is 2.1 MB, exceeding your carrier's 0.6 MB MMS limit. Try a smaller GIF."
        val fakeStore = FakeSmsStore().apply {
            nextMmsSendResult = MmsSendResult(
                success = false,
                errorMessage = expectedError,
            )
        }
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.stageMedia(path = "/tmp/huge.gif", mimeType = "image/gif")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_send_sms").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(expectedError).assertIsDisplayed()
        assertEquals("/tmp/huge.gif", viewModel.uiState.value.stagedMediaPath)
        assertEquals(expectedError, viewModel.uiState.value.errorMessage)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadEmojiButtonOpensQuickEmojiStripAndInsertsEmojiIntoDraft() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val fakeStore = FakeSmsStore()
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("composer_emoji_strip").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("btn_composer_emoji").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("composer_emoji_strip").assertIsDisplayed()

        composeRule.onNodeWithTag("composer_emoji_👍").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("👍", viewModel.uiState.value.draft)

        composeRule.onNodeWithTag("btn_send_sms").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("+15550100" to "👍"), fakeStore.sentMessages)

        composeRule.onNodeWithTag("btn_composer_emoji").performClick()
        assertEquals(0, composeRule.onAllNodesWithTag("composer_emoji_strip").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadFloatingBottomComposerOverlayHidesStaticNoticeAndKeepsNewestMessageAbovePill() {
        val initialList = (1L..40L).map { id ->
            SmsMessageRecord(
                id = id,
                threadId = 42L,
                address = "+15550100",
                body = "Overlay SMS $id",
                dateEpochMs = 1_735_000_000_000L + id * 1_000L,
                isIncoming = id % 2L == 1L,
                isRead = true,
            )
        }
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Overlay SMS 40",
                    dateEpochMs = 1_735_000_040_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(42L to initialList),
            initialDisplayNames = mapOf("+15550100" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 40
        }
        composeRule.waitForIdle()

        assertEquals(
            0,
            composeRule.onAllNodesWithText("SMS & MMS (photos and GIFs) are supported.", substring = true)
                .fetchSemanticsNodes().size,
        )

        val listBounds = composeRule.onNodeWithTag("sms_thread_message_list").fetchSemanticsNode().boundsInRoot
        val composerBounds = composeRule.onNodeWithTag("input_sms_composer").fetchSemanticsNode().boundsInRoot
        val newestBubbleBounds = composeRule.onNodeWithTag("sms_message_40").fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected full-bleed SMS LazyColumn bottom (${listBounds.bottom}) to extend behind composer top (${composerBounds.top})",
            listBounds.bottom > composerBounds.top,
        )
        assertTrue(
            "Expected newest SMS message bottom (${newestBubbleBounds.bottom}) to clear composer top (${composerBounds.top})",
            newestBubbleBounds.bottom <= composerBounds.top,
        )

        composeRule.onNodeWithTag("sms_thread_message_list").performScrollToIndex(39)
        composeRule.waitForIdle()

        val scrollButtonBounds = composeRule.onNodeWithTag("btn_scroll_to_bottom").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected scroll-to-bottom button bottom (${scrollButtonBounds.bottom}) to clear composer top (${composerBounds.top})",
            scrollButtonBounds.bottom <= composerBounds.top,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadReverseLayoutAnchorsShortChatToBottomAndOrdersNewestBelowOldest() {
        val uiState = SmsThreadUiState(
            threadId = 42L,
            address = "+15550100",
            displayName = "Alex Neighbor",
            messages = listOf(
                SmsMessageRecord(
                    id = 1L,
                    threadId = 42L,
                    address = "+15550100",
                    body = "Older SMS",
                    dateEpochMs = 1_735_000_100_000L,
                    isIncoming = true,
                    isRead = true,
                ),
                SmsMessageRecord(
                    id = 2L,
                    threadId = 42L,
                    address = "+15550100",
                    body = "Newer SMS",
                    dateEpochMs = 1_735_000_200_000L,
                    isIncoming = false,
                    isRead = true,
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadContent(
                    uiState = uiState,
                    onBack = {},
                    onDraftChange = {},
                    onSend = {},
                    onDeleteThread = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        val olderBounds = composeRule.onNodeWithTag("sms_message_1").fetchSemanticsNode().boundsInRoot
        val newerBounds = composeRule.onNodeWithTag("sms_message_2").fetchSemanticsNode().boundsInRoot
        val listBounds = composeRule.onNodeWithTag("sms_thread_message_list").fetchSemanticsNode().boundsInRoot
        val composerBounds = composeRule.onNodeWithTag("input_sms_composer").fetchSemanticsNode().boundsInRoot

        // Chronological visual order: older message above newer message
        assertTrue(newerBounds.top >= olderBounds.bottom)
        // Short chat anchored to the bottom of the viewport (well below vertical midpoint)
        val viewportMidY = (listBounds.top + listBounds.bottom) * 0.5f
        assertTrue(
            "Expected short chat older bubble (${olderBounds.top}) to be anchored in bottom half (mid=$viewportMidY)",
            olderBounds.top >= viewportMidY,
        )
        assertTrue(newerBounds.bottom <= composerBounds.top)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadTopBarShowsDialButtonForPhoneNumberAndHidesForAlphanumericSender() {
        var activityHost: android.app.Activity? = null
        val dialableState = SmsThreadUiState(
            threadId = 42L,
            address = "+15550101",
            displayName = "Alex Neighbor",
        )

        composeRule.setContent {
            activityHost = LocalContext.current as? android.app.Activity
            TgSpamShieldTheme {
                SmsThreadContent(
                    uiState = dialableState,
                    onBack = {},
                    onDraftChange = {},
                    onSend = {},
                    onDeleteThread = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_sms_chat_more").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_sms_dial").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        val launched = Shadows.shadowOf(activityHost!!).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, launched?.action)
        assertEquals("tel:%2B15550101", launched?.data?.toString())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadTopBarHidesDialButtonForAlphanumericSender() {
        val alphaState = SmsThreadUiState(
            threadId = 43L,
            address = "AMEX",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadContent(
                    uiState = alphaState,
                    onBack = {},
                    onDraftChange = {},
                    onSend = {},
                    onDeleteThread = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_sms_chat_more").assertIsDisplayed().performClick()
        assertEquals(0, composeRule.onAllNodesWithTag("menu_sms_dial").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadSwipeToReplyShowsBannerCancelsAndPrependsQuoteOnSend() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
        )
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550101",
                    displayName = "Alex Neighbor",
                    snippet = "Lunch at noon?",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                42L to listOf(
                    SmsMessageRecord(
                        id = 10L,
                        threadId = 42L,
                        address = "+15550101",
                        body = "Lunch at noon?",
                        dateEpochMs = 1_735_000_100_000L,
                        isIncoming = true,
                        isRead = true,
                    ),
                ),
            ),
            initialDisplayNames = mapOf("+15550101" to "Alex Neighbor"),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550101",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        // Swipe left on message 10 to start reply
        composeRule.onNodeWithTag("sms_message_10").performTouchInput {
            down(centerRight - Offset(12.dp.toPx(), 0f))
            moveBy(Offset(-80.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sms_reply_composer_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Replying to Alex Neighbor").assertIsDisplayed()

        // Cancel clears banner
        composeRule.onNodeWithTag("btn_sms_cancel_reply").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_reply_composer_banner").fetchSemanticsNodes().size)

        // Swipe again, type text, and send
        composeRule.onNodeWithTag("sms_message_10").performTouchInput {
            down(centerRight - Offset(12.dp.toPx(), 0f))
            moveBy(Offset(-80.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sms_reply_composer_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("input_sms_composer").performTextInput("Sounds great!")
        composeRule.onNodeWithTag("btn_send_sms").performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("sms_reply_composer_banner").fetchSemanticsNodes().size)
        assertEquals(
            listOf("+15550101" to "> Lunch at noon?\nSounds great!"),
            fakeStore.sentMessages,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsInboxSwipeRightLaunchesDialerAndRendersDraftIndicator() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 10L,
                    address = "+15550101",
                    displayName = "Alex Neighbor",
                    snippet = "See you at 5pm",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsInboxViewModel(smsStore = fakeStore)
        val drafts = mapOf(DraftRepository.smsKey(10L) to "Draft SMS reply")
        var activityHost: android.app.Activity? = null

        composeRule.setContent {
            activityHost = LocalContext.current as? android.app.Activity
            TgSpamShieldTheme {
                SmsInboxRoute(
                    viewModel = viewModel,
                    drafts = drafts,
                    onOpenThread = { _, _ -> },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_draft_sms_10", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Draft: Draft SMS reply", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("sms_thread_row_10").performTouchInput {
            down(centerLeft + Offset(12.dp.toPx(), 0f))
            moveBy(Offset(90.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        val launched = Shadows.shadowOf(activityHost!!).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, launched?.action)
        assertEquals("tel:%2B15550101", launched?.data?.toString())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadInChatSearchOpensSearchesNavigatesAndCloses() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 90L,
                    address = "+15550900",
                    displayName = "Courier",
                    snippet = "Package arrived",
                    dateEpochMs = 1_735_000_300_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                90L to listOf(
                    SmsMessageRecord(1L, 90L, "+15550900", "Package dispatched", 1_735_000_100_000L, isIncoming = true, isRead = true),
                    SmsMessageRecord(2L, 90L, "+15550900", "Thanks!", 1_735_000_200_000L, isIncoming = false, isRead = true),
                    SmsMessageRecord(3L, 90L, "+15550900", "Package arrived", 1_735_000_300_000L, isIncoming = true, isRead = true),
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 90L,
            initialAddress = "+15550900",
        )
        var backCalls = 0
        lateinit var backDispatcher: OnBackPressedDispatcher

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = { backCalls++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_sms_chat_more").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_sms_chat_search").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_chat_search_bar").assertIsDisplayed()

        composeRule.onNodeWithTag("input_in_chat_search").performTextInput("package")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("text_search_match_count").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_search_next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_search_close").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("in_chat_search_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("floating_sms_top_bar").assertIsDisplayed()

        // Re-open search and test BackHandler
        composeRule.onNodeWithTag("btn_sms_chat_more").performClick()
        composeRule.onNodeWithTag("menu_sms_chat_search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_chat_search_bar").assertIsDisplayed()
        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("in_chat_search_bar").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun smsThreadTopBarMuteAndBlockAllowSenderUpdateSettingsAndShowSnackbar() {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 95L,
                    address = "+1 (555) 123-4567",
                    displayName = "Alex",
                    snippet = "Hello",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepository = InMemorySettingsRepository(ShieldSettings())
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 95L,
            initialAddress = "+1 (555) 123-4567",
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsThreadRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_sms_chat_more").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_sms_toggle_mute").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(95L in settingsRepository.settings.value.mutedSmsThreadIds)
        composeRule.onNodeWithText("Notifications muted").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_sms_chat_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_sms_block_sender").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("+15551234567"), settingsRepository.settings.value.smsBlockedSenders)
        composeRule.onNodeWithText("Sender blocked").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_sms_chat_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_sms_allow_sender").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("+15551234567"), settingsRepository.settings.value.smsAllowedSenders)
        assertTrue(settingsRepository.settings.value.smsBlockedSenders.isEmpty())
        composeRule.onNodeWithText("Sender added to Always Allow").assertIsDisplayed()
    }
}

