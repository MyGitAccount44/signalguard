package com.tgspamshield.di

import android.content.Context
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.NoOpTelegramClient
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

interface AppContainer {
    val appContext: Context
    val applicationScope: CoroutineScope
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
    override val settingsRepository: SettingsRepository = InMemorySettingsRepository(),
    override val allowlistRepository: AllowlistRepository = InMemoryAllowlistRepository(),
    override val blockedEventRepository: BlockedEventRepository = InMemoryBlockedEventRepository(),
    override val telegramClient: TelegramClient = NoOpTelegramClient(),
    override val filterPipeline: FilterPipeline = FilterPipeline(),
    override val actionThrottler: ActionThrottler = ActionThrottler(),
    eventProcessorOverride: EventProcessor? = null,
) : AppContainer {
    override val appContext: Context = context.applicationContext
    override val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + mainDispatcher)
    override val eventProcessor: EventProcessor = eventProcessorOverride ?: EventProcessor(
        telegramClient = telegramClient,
        settingsRepository = settingsRepository,
        allowlistRepository = allowlistRepository,
        blockedEventRepository = blockedEventRepository,
        filterPipeline = filterPipeline,
        actionThrottler = actionThrottler,
    )

    override fun close() {
        applicationScope.cancel()
    }
}

