package com.tgspamshield.service

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

interface ShieldServiceController {
    fun startProtectionService(): Boolean
    fun stopProtectionService()
}

class AndroidShieldServiceController(
    private val appContext: Context,
    private val serviceStarter: (Context, Intent) -> Unit = { ctx, intent ->
        ContextCompat.startForegroundService(ctx, intent)
    },
    private val serviceStopper: (Context, Intent) -> Boolean = { ctx, intent ->
        ctx.stopService(intent)
    },
) : ShieldServiceController {

    override fun startProtectionService(): Boolean {
        val intent = ShieldForegroundService.createStartIntent(appContext)
        return try {
            serviceStarter(appContext, intent)
            true
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                Log.w(TAG, "Foreground service start not allowed", e)
            } else {
                Log.w(TAG, "Failed to start protection foreground service", e)
            }
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error starting protection foreground service", e)
            false
        }
    }

    override fun stopProtectionService() {
        runCatching {
            serviceStopper(appContext, Intent(appContext, ShieldForegroundService::class.java))
        }.onFailure { error ->
            Log.w(TAG, "Failed to stop protection foreground service", error)
        }
    }

    private companion object {
        const val TAG = "ShieldServiceController"
    }
}
