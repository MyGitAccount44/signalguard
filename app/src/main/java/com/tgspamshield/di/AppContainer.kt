package com.tgspamshield.di

import android.content.Context
import com.tgspamshield.data.local.DraftStore
import com.tgspamshield.data.local.SettingsStore
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.repository.RoomAllowlistRepository
import com.tgspamshield.data.repository.RoomBlockedEventRepository
import com.tgspamshield.data.repository.RoomSmsRuleRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.TdLibClientImpl
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.data.update.AndroidApkInstaller
import com.tgspamshield.data.update.ApkInstaller
import com.tgspamshield.data.update.GitHubUpdateRepository
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.IncomingSmsNotifier
import com.tgspamshield.domain.sms.SmsProcessor
import com.tgspamshield.domain.sms.SmsRuleRepository
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.update.UpdateRepository
import com.tgspamshield.service.AndroidAllowedMessageNotifier
import com.tgspamshield.service.AndroidShieldServiceController
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.sms.AndroidIncomingSmsNotifier
import com.tgspamshield.sms.AndroidSmsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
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
    val allowedMessageNotifier: AllowedMessageNotifier
    val eventProcessor: EventProcessor
    val serviceController: ShieldServiceController
    val smsRuleRepository: SmsRuleRepository
    val smsStore: SmsStore
    val incomingSmsNotifier: IncomingSmsNotifier
    val smsProcessor: SmsProcessor
    val updateRepository: UpdateRepository
    val apkInstaller: ApkInstaller
    val draftRepository: DraftRepository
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
    serviceControllerOverride: ShieldServiceController? = null,
    allowedMessageNotifierOverride: AllowedMessageNotifier? = null,
    smsRuleRepositoryOverride: SmsRuleRepository? = null,
    smsStoreOverride: SmsStore? = null,
    incomingSmsNotifierOverride: IncomingSmsNotifier? = null,
    smsProcessorOverride: SmsProcessor? = null,
    updateRepositoryOverride: UpdateRepository? = null,
    apkInstallerOverride: ApkInstaller? = null,
    draftRepositoryOverride: DraftRepository? = null,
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

    override val allowedMessageNotifier: AllowedMessageNotifier =
        allowedMessageNotifierOverride ?: AndroidAllowedMessageNotifier(appContext)

    override val eventProcessor: EventProcessor = eventProcessorOverride ?: EventProcessor(
        telegramClient = this.telegramClient,
        settingsRepository = this.settingsRepository,
        allowlistRepository = this.allowlistRepository,
        blockedEventRepository = this.blockedEventRepository,
        filterPipeline = filterPipeline,
        actionThrottler = actionThrottler,
        allowedMessageNotifier = allowedMessageNotifier,
    )

    override val serviceController: ShieldServiceController =
        serviceControllerOverride ?: AndroidShieldServiceController(appContext)

    override val smsRuleRepository: SmsRuleRepository =
        smsRuleRepositoryOverride ?: RoomSmsRuleRepository(this.database.smsRuleDao())

    override val smsStore: SmsStore =
        smsStoreOverride ?: AndroidSmsStore(appContext)

    override val incomingSmsNotifier: IncomingSmsNotifier =
        incomingSmsNotifierOverride ?: AndroidIncomingSmsNotifier(appContext)

    override val smsProcessor: SmsProcessor = smsProcessorOverride ?: SmsProcessor(
        smsRuleRepository = this.smsRuleRepository,
        smsStore = this.smsStore,
        blockedEventRepository = this.blockedEventRepository,
        settingsRepository = this.settingsRepository,
        incomingSmsNotifier = this.incomingSmsNotifier,
    )

    override val updateRepository: UpdateRepository =
        updateRepositoryOverride ?: GitHubUpdateRepository(appContext)

    override val apkInstaller: ApkInstaller =
        apkInstallerOverride ?: AndroidApkInstaller(appContext)

    override val draftRepository: DraftRepository =
        draftRepositoryOverride ?: DraftStore.getOrCreateDefault(appContext, applicationScope)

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
        applicationScope.launch {
            var wasAutoStarted = false
            combine(
                this@DefaultAppContainer.telegramClient.authState,
                this@DefaultAppContainer.settingsRepository.settings,
            ) { authState, settings ->
                authState to settings
            }.collect { (authState, settings) ->
                if (authState is AuthState.Ready && settings.protectionEnabled) {
                    if (!wasAutoStarted && serviceController.startProtectionService()) {
                        wasAutoStarted = true
                    }
                } else if (
                    wasAutoStarted &&
                    (!settings.protectionEnabled || authState is AuthState.LoggingOut || authState is AuthState.Closed)
                ) {
                    wasAutoStarted = false
                    serviceController.stopProtectionService()
                }
            }
        }
    }

    override fun close() {
        applicationScope.cancel()
        createdDatabase?.close()
    }
}
