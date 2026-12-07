package com.tgspamshield.service

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.di.AppContainer
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class BootCompletedReceiverTest {

    private lateinit var app: ShieldApplication
    private lateinit var originalContainer: AppContainer
    private var testContainer: DefaultAppContainer? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        originalContainer = app.container
        Shadows.shadowOf(app).clearStartedServices()
    }

    @After
    fun tearDown() {
        testContainer?.close()
        testContainer = null
        app.container = originalContainer
        Shadows.shadowOf(app).clearStartedServices()
    }

    private fun installContainer(
        settings: ShieldSettings,
        dispatcher: TestDispatcher,
    ): DefaultAppContainer {
        val container = DefaultAppContainer(
            context = app,
            mainDispatcher = dispatcher,
            settingsRepository = InMemorySettingsRepository(settings),
            allowlistRepository = InMemoryAllowlistRepository(),
            blockedEventRepository = InMemoryBlockedEventRepository(),
            telegramClient = FakeTelegramClient(),
        )
        testContainer = container
        app.container = container
        return container
    }

    @Test
    fun bootCompletedStartsForegroundServiceWhenActivatedAndEnabled() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        installContainer(
            settings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = 1_700_000_000L,
            ),
            dispatcher = dispatcher,
        )

        BootCompletedReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        testScheduler.advanceUntilIdle()

        val startedIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(startedIntent)
        assertEquals(ShieldForegroundService::class.java.name, startedIntent!!.component?.className)
        assertEquals(ShieldForegroundService.ACTION_START, startedIntent.action)
    }

    @Test
    fun myPackageReplacedStartsForegroundServiceWhenActivatedAndEnabled() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        installContainer(
            settings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = 1_700_000_000L,
            ),
            dispatcher = dispatcher,
        )

        BootCompletedReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        testScheduler.advanceUntilIdle()

        val startedIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(startedIntent)
        assertEquals(ShieldForegroundService::class.java.name, startedIntent!!.component?.className)
        assertEquals(ShieldForegroundService.ACTION_START, startedIntent.action)
    }

    @Test
    fun doesNotStartServiceWhenUnactivated() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        installContainer(
            settings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = 0L,
            ),
            dispatcher = dispatcher,
        )

        BootCompletedReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        testScheduler.advanceUntilIdle()

        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    fun doesNotStartServiceWhenProtectionDisabledEvenIfActivated() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        installContainer(
            settings = ShieldSettings(
                protectionEnabled = false,
                activatedAtEpochSec = 1_700_000_000L,
            ),
            dispatcher = dispatcher,
        )

        BootCompletedReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        testScheduler.advanceUntilIdle()

        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    fun ignoresUnrelatedAndSpoofedActionsEvenWhenActivatedAndEnabled() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        installContainer(
            settings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = 1_700_000_000L,
            ),
            dispatcher = dispatcher,
        )

        val receiver = BootCompletedReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        receiver.onReceive(app, Intent("com.example.SPOOF"))
        receiver.onReceive(app, Intent())
        receiver.onReceive(app, null)
        receiver.onReceive(null, Intent(Intent.ACTION_BOOT_COMPLETED))
        testScheduler.advanceUntilIdle()

        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    fun manifestRegistersBootCompletedReceiver() {
        val receivers = app.packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_BOOT_COMPLETED),
            0,
        )
        assertTrue(
            receivers.any { it.activityInfo?.name == BootCompletedReceiver::class.java.name },
        )

        val packageReplacedReceivers = app.packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_MY_PACKAGE_REPLACED),
            0,
        )
        assertTrue(
            packageReplacedReceivers.any { it.activityInfo?.name == BootCompletedReceiver::class.java.name },
        )
    }
}
