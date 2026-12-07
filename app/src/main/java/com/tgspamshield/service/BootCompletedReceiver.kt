package com.tgspamshield.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tgspamshield.ShieldApplication
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action !in SUPPORTED_ACTIONS) {
            return
        }
        val container = (context.applicationContext as? ShieldApplication)?.container ?: return
        val pendingResult: PendingResult? = goAsync()
        container.applicationScope.launch {
            try {
                val settings = container.settingsRepository.getSettings()
                if (settings.protectionEnabled && settings.activatedAtEpochSec > 0L) {
                    container.serviceController.startProtectionService()
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
