package com.tgspamshield.sms

import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.telephony.TelephonyManager
import com.tgspamshield.ShieldApplication
import kotlinx.coroutines.launch

class RespondViaMessageService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val recipient = intent.data
            ?.schemeSpecificPart
            ?.substringBefore('?')
            ?.let(Uri::decode)
            ?.trim()
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        val container = (applicationContext as? ShieldApplication)?.container

        if (!recipient.isNullOrEmpty() && !text.isNullOrEmpty() && container != null) {
            container.applicationScope.launch {
                try {
                    if (container.smsStore.sendSms(recipient, text)) {
                        container.smsStore.insertOutgoing(
                            recipient,
                            text,
                            System.currentTimeMillis(),
                        )
                    }
                } finally {
                    stopSelf(startId)
                }
            }
        } else {
            stopSelf(startId)
        }

        return START_NOT_STICKY
    }
}
