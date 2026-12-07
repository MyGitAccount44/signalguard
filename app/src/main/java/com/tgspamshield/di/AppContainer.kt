package com.tgspamshield.di

import android.content.Context
import com.tgspamshield.data.local.SettingsStore
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.repository.RoomAllowlistRepository
import com.tgspamshield.data.repository.RoomBlockedEventRepository
import com.tgspamshield.data.telegram.TdLibClientImpl
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

interface AppContainer {
    val appContext: Context
    val applicationScope: CoroutineScope
    val database: ShieldDatabase
    val settingsRepository: SettingsRepository
    val allowlistRepository: AllowlistRepository
    val blockedEventRepository: BlockedEventRepository
    val telegramClient: TelegramClient
    val filterPipeline: FilterPipeline
    val actionThrottler: ActionThrottler
    val eventProcessor: EventProcessor
    fun close()
}

class DefaultAppContainer(
    context: Context,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Default,
    database: ShieldDatabase? = null,
    settingsRepository: SettingsRepository? = null,
    allowlistRepository: AllowlistRepository? = null,
    blockedEventRepository: BlockedEventRepository? = null,
    telegramClient: TelegramClient? = null,
    override val filterPipeline: FilterPipeline = FilterPipeline(),
    override val actionThrottler: ActionThrottler = ActionThrottler(),
    eventProcessorOverride: EventProcessor? = null,
) : AppContainer {
    override val appContext: Context = context.applicationContext
    override val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val providedDatabase: ShieldDatabase? = database
    private var createdDatabase: ShieldDatabase? = null

    override val database: ShieldDatabase by lazy {
        providedDatabase ?: ShieldDatabase.create(appContext).also { createdDatabase = it }
    }

    override val settingsRepository: SettingsRepository =
        settingsRepository ?: SettingsStore.getOrCreateDefault(appContext, applicationScope)

    override val allowlistRepository: AllowlistRepository =
        allowlistRepository ?: RoomAllowlistRepository(this.database.localAllowlistDao())

    override val blockedEventRepository: BlockedEventRepository =
        blockedEventRepository ?: RoomBlockedEventRepository(this.database.blockedEventDao())

    override val telegramClient: TelegramClient = telegramClient ?: TdLibClientImpl(
        appContext = appContext,
        settingsRepository = this.settingsRepository,
        externalScope = applicationScope,
    )

    override val eventProcessor: EventProcessor = eventProcessorOverride ?: EventProcessor(
        telegramClient = this.telegramClient,
        settingsRepository = this.settingsRepository,
        allowlistRepository = this.allowlistRepository,
        blockedEventRepository = this.blockedEventRepository,
        filterPipeline = filterPipeline,
        actionThrottler = actionThrottler,
    )

    init {
        applicationScope.launch {
            try {
                this@DefaultAppContainer.blockedEventRepository.pruneExpired()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Ignore close race if container is closed immediately during startup in tests
            }
        }
    }

    override fun close() {
        applicationScope.cancel()
        createdDatabase?.close()
    }
}
