package com.tgspamshield.service

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java)
        return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }

    fun createExemptionIntent(context: Context): Intent {
        val packageName = context.packageName
        return if (packageName.isNotBlank()) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        } else {
            createFallbackSettingsIntent()
        }
    }

    fun createFallbackSettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }

    fun requestExemption(context: Context): Boolean {
        return try {
            val intent = createExemptionIntent(context)
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            tryFallback(context)
        } catch (e: SecurityException) {
            tryFallback(context)
        }
    }

    private fun tryFallback(context: Context): Boolean {
        return try {
            val fallbackIntent = createFallbackSettingsIntent()
            if (context !is Activity) {
                fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
