package com.tgspamshield

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tgspamshield.sms.AndroidIncomingSmsNotifier
import com.tgspamshield.ui.navigation.ShieldApp
import com.tgspamshield.ui.navigation.SmsDeepLink
import com.tgspamshield.ui.theme.TgSpamShieldTheme

class MainActivity : ComponentActivity() {

    private var pendingSmsDeepLink by mutableStateOf<SmsDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingSmsDeepLink = parseSmsDeepLink(intent)
        }
        val container = (application as ShieldApplication).container
        setContent {
            TgSpamShieldTheme {
                ShieldApp(
                    container = container,
                    pendingSmsDeepLink = pendingSmsDeepLink,
                    onConsumeSmsDeepLink = { pendingSmsDeepLink = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseSmsDeepLink(intent)?.let { deepLink ->
            pendingSmsDeepLink = deepLink
        }
    }
}

internal fun parseSmsDeepLink(intent: Intent?): SmsDeepLink? {
    if (intent == null) return null

    if (
        intent.hasExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_THREAD_ID) ||
        intent.hasExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_ADDRESS)
    ) {
        val threadId = intent.getLongExtra(
            AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_THREAD_ID,
            0L,
        )
        val address = intent.getStringExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_ADDRESS)
            .orEmpty()
            .trim()
        if (threadId > 0L || address.isNotEmpty()) {
            return SmsDeepLink(threadId = threadId, address = address)
        }
    }

    if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SENDTO) {
        val data = intent.data
        val scheme = data?.scheme?.lowercase()
        if (scheme in SMS_URI_SCHEMES) {
            val ssp = data?.schemeSpecificPart.orEmpty()
            val queryIndex = ssp.indexOf('?')
            val rawRecipient = if (queryIndex >= 0) ssp.substring(0, queryIndex) else ssp
            val address = Uri.decode(rawRecipient.removePrefix("//")).trim()

            val queryString = if (queryIndex >= 0) ssp.substring(queryIndex + 1) else ""
            val queryBody = extractQueryParam(queryString, "body").orEmpty()
            val draft = intent.getStringExtra("sms_body")?.takeIf { it.isNotEmpty() }
                ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotEmpty() }
                ?: queryBody

            return SmsDeepLink(
                threadId = 0L,
                address = address,
                draft = draft,
            )
        }
    }

    return null
}

private val SMS_URI_SCHEMES = setOf("sms", "smsto", "mms", "mmsto")

private fun extractQueryParam(queryString: String, targetKey: String): String? {
    if (queryString.isEmpty()) return null
    return queryString.split('&').firstNotNullOfOrNull { param ->
        val eqIndex = param.indexOf('=')
        if (eqIndex > 0) {
            val key = Uri.decode(param.substring(0, eqIndex))
            if (key.equals(targetKey, ignoreCase = true)) {
                Uri.decode(param.substring(eqIndex + 1))
            } else {
                null
            }
        } else {
            null
        }
    }
}

