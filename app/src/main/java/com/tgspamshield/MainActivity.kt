package com.tgspamshield

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tgspamshield.ui.navigation.ShieldApp
import com.tgspamshield.ui.theme.TgSpamShieldTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ShieldApplication).container
        setContent {
            TgSpamShieldTheme {
                ShieldApp(container = container)
            }
        }
    }
}
