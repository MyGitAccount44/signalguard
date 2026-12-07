package com.tgspamshield.service

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class BatteryOptimizationHelperTest {

    private lateinit var app: ShieldApplication

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun isIgnoringBatteryOptimizationsReflectsPowerManagerState() {
        val powerManager = app.getSystemService(PowerManager::class.java)
        assertNotNull(powerManager)
        val shadowPowerManager = Shadows.shadowOf(powerManager!!)

        shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, false)
        assertFalse(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(app))

        shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, true)
        assertTrue(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(app))
    }

    @Test
    fun createExemptionIntentHasExpectedActionAndPackageDataUri() {
        val intent = BatteryOptimizationHelper.createExemptionIntent(app)

        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent.action)
        assertEquals(Uri.parse("package:${app.packageName}"), intent.data)
        assertEquals("package:${app.packageName}", intent.dataString)
    }

    @Test
    fun createFallbackSettingsIntentHasExpectedAction() {
        val intent = BatteryOptimizationHelper.createFallbackSettingsIntent()

        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.action)
    }

    @Test
    fun requestExemptionLaunchesDirectIntentWithNewTaskFlagForAppContext() {
        val launched = BatteryOptimizationHelper.requestExemption(app)
        assertTrue(launched)

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, startedIntent!!.action)
        assertEquals("package:${app.packageName}", startedIntent.dataString)
        assertTrue((startedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun requestExemptionFallsBackToSettingsIntentWhenDirectIntentThrowsActivityNotFound() {
        val attemptedIntents = mutableListOf<Intent>()
        val fallbackContext = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                attemptedIntents.add(intent)
                if (intent.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) {
                    throw ActivityNotFoundException("Direct battery exemption activity unavailable")
                }
                super.startActivity(intent)
            }
        }

        val launched = BatteryOptimizationHelper.requestExemption(fallbackContext)
        assertTrue(launched)
        assertEquals(2, attemptedIntents.size)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, attemptedIntents[0].action)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, attemptedIntents[1].action)
        assertTrue((attemptedIntents[1].flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val startedFallback = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(startedFallback)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, startedFallback!!.action)
        assertTrue((startedFallback.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }
}
