package com.tgspamshield.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log

class MmsWapPushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) {
            return
        }
        val pendingResult: PendingResult? = goAsync()
        try {
            Log.i("MmsWapPushReceiver", "MMS WAP push received")
        } finally {
            pendingResult?.finish()
        }
    }
}
