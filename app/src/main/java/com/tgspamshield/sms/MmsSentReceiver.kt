package com.tgspamshield.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

data class MmsSentOutcome(
    val resultCode: Int,
    val httpStatus: Int,
)

class MmsSentReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        onReceiveWithResult(intent, resultCode)
    }

    internal fun onReceiveWithResult(intent: Intent, resultCode: Int) {
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID) ?: return
        val httpStatus = intent.getIntExtra(SmsManager.EXTRA_MMS_HTTP_STATUS, 0)
        complete(requestId, MmsSentOutcome(resultCode = resultCode, httpStatus = httpStatus))
    }

    companion object {
        const val EXTRA_REQUEST_ID = "mms_request_id"

        private val pending = ConcurrentHashMap<String, CompletableDeferred<MmsSentOutcome>>()

        fun register(requestId: String): CompletableDeferred<MmsSentOutcome> {
            val deferred = CompletableDeferred<MmsSentOutcome>()
            pending[requestId] = deferred
            return deferred
        }

        fun unregister(requestId: String) {
            pending.remove(requestId)
        }

        fun complete(requestId: String, outcome: MmsSentOutcome) {
            pending.remove(requestId)?.complete(outcome)
        }

        fun clearForTest() {
            pending.values.forEach { it.cancel() }
            pending.clear()
        }
    }
}
