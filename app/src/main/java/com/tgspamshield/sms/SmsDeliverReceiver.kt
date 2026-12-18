package com.tgspamshield.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import com.tgspamshield.ShieldApplication
import com.tgspamshield.domain.sms.IncomingSms
import kotlinx.coroutines.launch

class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) {
            return
        }
        val container = (context.applicationContext as? ShieldApplication)?.container ?: return
        val pdus = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (pdus.isNullOrEmpty()) {
            return
        }
        val assembled = assembleMessages(pdus)
        if (assembled.isEmpty()) {
            return
        }
        val pendingResult: PendingResult? = goAsync()
        container.applicationScope.launch {
            try {
                for (sms in assembled) {
                    container.smsProcessor.process(sms)
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private data class MutableIncomingSms(
        val body: StringBuilder,
        var timestampEpochMs: Long,
    )

    companion object {
        internal fun assembleMessages(messages: Array<SmsMessage>): List<IncomingSms> {
            if (messages.isEmpty()) {
                return emptyList()
            }
            val grouped = LinkedHashMap<String, MutableIncomingSms>()
            val fallbackNow = System.currentTimeMillis()
            for (sms in messages) {
                val address = sms.displayOriginatingAddress ?: sms.originatingAddress ?: ""
                if (address.isBlank()) {
                    continue
                }
                val partBody = sms.displayMessageBody ?: sms.messageBody ?: ""
                val partTimestamp = sms.timestampMillis.takeIf { it > 0L } ?: fallbackNow
                val existing = grouped[address]
                if (existing == null) {
                    grouped[address] = MutableIncomingSms(
                        body = StringBuilder(partBody),
                        timestampEpochMs = partTimestamp,
                    )
                } else {
                    existing.body.append(partBody)
                    if (partTimestamp < existing.timestampEpochMs) {
                        existing.timestampEpochMs = partTimestamp
                    }
                }
            }
            return grouped.map { (address, acc) ->
                IncomingSms(
                    address = address,
                    body = acc.body.toString(),
                    timestampEpochMs = acc.timestampEpochMs,
                )
            }
        }
    }
}
