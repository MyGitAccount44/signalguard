package com.tgspamshield.sms

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.MainActivity
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.di.AppContainer
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.sms.IncomingSms
import com.tgspamshield.domain.sms.IncomingSmsNotifier
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmsDeliverReceiverTest {

    private lateinit var app: ShieldApplication
    private lateinit var originalContainer: AppContainer
    private var testContainer: DefaultAppContainer? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        originalContainer = app.container
    }

    @After
    fun tearDown() {
        testContainer?.close()
        testContainer = null
        app.container = originalContainer
    }

    @Test
    fun assembleMessagesConcatenatesMultipartPdusPerSenderAndKeepsEarliestTimestamp() {
        val part1 = build3gppDeliverPdu(
            digits = "15550100",
            body = "Cash offer for ",
            minute = 10,
        )
        val part2 = build3gppDeliverPdu(
            digits = "15550100",
            body = "123 Oak St!",
            minute = 11,
        )
        val otherSender = build3gppDeliverPdu(
            digits = "15550101",
            body = "See you at 5pm",
            minute = 12,
        )

        val msg1 = SmsMessage.createFromPdu(part1, SmsMessage.FORMAT_3GPP)
        val msg2 = SmsMessage.createFromPdu(part2, SmsMessage.FORMAT_3GPP)
        val msg3 = SmsMessage.createFromPdu(otherSender, SmsMessage.FORMAT_3GPP)

        // Pass part2 before part1 to verify min timestamp selection regardless of part order,
        // and verify string concatenation in PDU array order.
        val assembled = SmsDeliverReceiver.assembleMessages(arrayOf(msg1, msg2, msg3))
        assertEquals(2, assembled.size)

        val first = assembled[0]
        assertEquals("+15550100", first.address)
        assertEquals("Cash offer for 123 Oak St!", first.body)
        assertEquals(minOf(msg1.timestampMillis, msg2.timestampMillis), first.timestampEpochMs)

        val second = assembled[1]
        assertEquals("+15550101", second.address)
        assertEquals("See you at 5pm", second.body)
        assertEquals(msg3.timestampMillis, second.timestampEpochMs)

        assertTrue(SmsDeliverReceiver.assembleMessages(emptyArray()).isEmpty())
    }

    @Test
    fun onReceiveAssemblesMultipartIntentAndProcessesThroughSmsProcessor() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val ruleRepo = InMemorySmsRuleRepository(
            initialRules = listOf(
                SmsFilterRule(
                    id = 1L,
                    pattern = "cash offer",
                    matchType = SmsMatchType.CONTAINS,
                    action = SmsAction.DELETE,
                    enabled = true,
                    createdAtEpochMs = 1_700_000_000_000L,
                ),
            ),
        )
        val fakeSmsStore = RecordingSmsStore()
        val fakeNotifier = RecordingIncomingSmsNotifier()

        val container = DefaultAppContainer(
            context = app,
            mainDispatcher = dispatcher,
            settingsRepository = InMemorySettingsRepository(
                ShieldSettings(
                    smsProtectionEnabled = true,
                    smsSkipSavedContacts = true,
                ),
            ),
            allowlistRepository = InMemoryAllowlistRepository(),
            blockedEventRepository = blockedEventRepo,
            telegramClient = FakeTelegramClient(),
            smsRuleRepositoryOverride = ruleRepo,
            smsStoreOverride = fakeSmsStore,
            incomingSmsNotifierOverride = fakeNotifier,
        )
        testContainer = container
        app.container = container

        val pdu1 = build3gppDeliverPdu(digits = "15550100", body = "Instant cash ", minute = 20)
        val pdu2 = build3gppDeliverPdu(digits = "15550100", body = "offer for 123 Oak St", minute = 21)
        val intent = Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION).apply {
            putExtra("pdus", arrayOf<Any>(pdu1, pdu2))
            putExtra("format", SmsMessage.FORMAT_3GPP)
        }

        SmsDeliverReceiver().onReceive(app, intent)
        testScheduler.advanceUntilIdle()

        val logged = blockedEventRepo.getAll()
        assertEquals(1, logged.size)
        assertEquals(EventType.SMS_SPAM, logged.single().eventType)
        assertEquals(ActionTaken.SMS_DELETED, logged.single().actionTaken)
        assertEquals("+15550100", logged.single().senderDisplayName)
        assertEquals("Instant cash offer for 123 Oak St", logged.single().messageSnippet)
        assertTrue(fakeSmsStore.insertedIncoming.isEmpty())
        assertTrue(fakeNotifier.calls.isEmpty())
    }

    @Test
    fun onReceiveIgnoresNullWrongActionAndMissingPdusCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val fakeSmsStore = RecordingSmsStore()
        val fakeNotifier = RecordingIncomingSmsNotifier()

        val container = DefaultAppContainer(
            context = app,
            mainDispatcher = dispatcher,
            settingsRepository = InMemorySettingsRepository(ShieldSettings(smsProtectionEnabled = true)),
            allowlistRepository = InMemoryAllowlistRepository(),
            blockedEventRepository = blockedEventRepo,
            telegramClient = FakeTelegramClient(),
            smsRuleRepositoryOverride = InMemorySmsRuleRepository(),
            smsStoreOverride = fakeSmsStore,
            incomingSmsNotifierOverride = fakeNotifier,
        )
        testContainer = container
        app.container = container

        val receiver = SmsDeliverReceiver()
        receiver.onReceive(null, Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION))
        receiver.onReceive(app, null)
        receiver.onReceive(app, Intent("com.example.WRONG_ACTION"))
        receiver.onReceive(app, Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION))
        testScheduler.advanceUntilIdle()

        assertTrue(blockedEventRepo.getAll().isEmpty())
        assertTrue(fakeSmsStore.insertedIncoming.isEmpty())
        assertTrue(fakeNotifier.calls.isEmpty())
    }

    @Test
    fun manifestCompliesWithRoleSmsRequirements() {
        val pm = app.packageManager

        val smsReceivers = pm.queryBroadcastReceivers(
            Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION),
            0,
        )
        val smsDeliverInfo = smsReceivers
            .mapNotNull { it.activityInfo }
            .firstOrNull { it.name == SmsDeliverReceiver::class.java.name }
        assertNotNull("SmsDeliverReceiver must resolve SMS_DELIVER_ACTION", smsDeliverInfo)
        assertTrue(smsDeliverInfo!!.exported)
        assertEquals("android.permission.BROADCAST_SMS", smsDeliverInfo.permission)

        val wapIntent = Intent(Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION).apply {
            type = "application/vnd.wap.mms-message"
        }
        val mmsReceivers = pm.queryBroadcastReceivers(wapIntent, 0)
        val mmsInfo = mmsReceivers
            .mapNotNull { it.activityInfo }
            .firstOrNull { it.name == MmsWapPushReceiver::class.java.name }
        assertNotNull("MmsWapPushReceiver must resolve WAP_PUSH_DELIVER_ACTION", mmsInfo)
        assertTrue(mmsInfo!!.exported)
        assertEquals("android.permission.BROADCAST_WAP_PUSH", mmsInfo.permission)

        for (scheme in listOf("sms", "smsto", "mms", "mmsto")) {
            val respondIntent = Intent(
                TelephonyManager.ACTION_RESPOND_VIA_MESSAGE,
                Uri.parse("$scheme:15550100"),
            )
            val services = pm.queryIntentServices(respondIntent, 0)
            val respondInfo = services
                .mapNotNull { it.serviceInfo }
                .firstOrNull { it.name == RespondViaMessageService::class.java.name }
            assertNotNull("RespondViaMessageService must resolve $scheme:", respondInfo)
            assertTrue(respondInfo!!.exported)
            assertEquals("android.permission.SEND_RESPOND_VIA_MESSAGE", respondInfo.permission)
        }

        for (scheme in listOf("sms", "smsto")) {
            val sendToIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("$scheme:15550100"))
            val activities = pm.queryIntentActivities(sendToIntent, 0)
            val mainInfo = activities
                .mapNotNull { it.activityInfo }
                .firstOrNull { it.name == MainActivity::class.java.name }
            assertNotNull("MainActivity must resolve ACTION_SENDTO for $scheme:", mainInfo)
            assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, mainInfo!!.launchMode)
        }

        val sendSmsIntent = Intent(Intent.ACTION_SEND).apply {
            data = Uri.parse("sms:15550100")
        }
        val sendActivities = pm.queryIntentActivities(sendSmsIntent, 0)
        val mainSendInfo = sendActivities
            .mapNotNull { it.activityInfo }
            .firstOrNull { it.name == MainActivity::class.java.name }
        assertNotNull("MainActivity must resolve ACTION_SEND for sms:", mainSendInfo)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, mainSendInfo!!.launchMode)
    }

    @Test
    fun shieldApplicationCreatesAllowedSmsNotificationChannel() {
        val notificationManager = app.getSystemService(NotificationManager::class.java)
        assertNotNull(notificationManager)

        val smsChannel = notificationManager!!.getNotificationChannel(
            ShieldApplication.ALLOWED_SMS_CHANNEL_ID,
        )
        assertNotNull(smsChannel)
        assertEquals("allowed_sms_notifications", smsChannel!!.id)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, smsChannel.importance)
        assertTrue(smsChannel.canShowBadge())
    }

    private fun build3gppDeliverPdu(
        digits: String,
        body: String,
        minute: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // SMSC length = 0
        out.write(0x00)
        // First octet: SMS-DELIVER (TP-MTI = 00, TP-MMS = 1)
        out.write(0x04)
        // TP-OA: semi-octet count, TOA 0x91 (international), BCD swapped digits
        out.write(digits.length)
        out.write(0x91)
        var i = 0
        while (i < digits.length) {
            val d0 = digits[i].digitToInt()
            val d1 = if (i + 1 < digits.length) digits[i + 1].digitToInt() else 0x0F
            out.write((d1 shl 4) or d0)
            i += 2
        }
        // TP-PID = 0x00, TP-DCS = 0x08 (UCS-2)
        out.write(0x00)
        out.write(0x08)
        // TP-SCTS (7 bytes BCD swapped: 2024-11-15 10:<minute>:00 +00)
        out.write(toBcdByte(24))
        out.write(toBcdByte(11))
        out.write(toBcdByte(15))
        out.write(toBcdByte(10))
        out.write(toBcdByte(minute))
        out.write(toBcdByte(0))
        out.write(0x00)
        // TP-UDL and TP-UD (UTF-16BE)
        val ucs2Bytes = body.toByteArray(StandardCharsets.UTF_16BE)
        out.write(ucs2Bytes.size)
        out.write(ucs2Bytes)
        return out.toByteArray()
    }

    private fun toBcdByte(value: Int): Int {
        val tens = (value / 10) and 0x0F
        val ones = (value % 10) and 0x0F
        return (ones shl 4) or tens
    }

    private class RecordingSmsStore : SmsStore {
        val insertedIncoming = mutableListOf<IncomingSms>()

        override suspend fun insertIncoming(sms: IncomingSms, markSeen: Boolean): Long {
            insertedIncoming += sms
            return 1L
        }

        override suspend fun insertOutgoing(address: String, body: String, timestampEpochMs: Long): Long? = null
        override suspend fun getThreads(): List<SmsThreadSummary> = emptyList()
        override suspend fun getMessagesForThread(threadId: Long): List<SmsMessageRecord> = emptyList()
        override suspend fun markThreadRead(threadId: Long) = Unit
        override suspend fun deleteThread(threadId: Long) = Unit
        override suspend fun deleteMessage(messageId: Long): Boolean = false
        override suspend fun isSavedContact(address: String): Boolean = false
        override suspend fun resolveDisplayName(address: String): String? = null
        override suspend fun addSystemBlockedNumber(address: String): Boolean = true
        override suspend fun removeSystemBlockedNumber(address: String): Boolean = true
        override suspend fun sendSms(address: String, body: String): Boolean = true
    }

    private class RecordingIncomingSmsNotifier : IncomingSmsNotifier {
        val calls = mutableListOf<String>()

        override fun notifyIncomingSms(
            threadId: Long,
            address: String,
            displayName: String?,
            body: String,
            timestampEpochMs: Long,
        ) {
            calls += "$address:$body"
        }
    }
}
