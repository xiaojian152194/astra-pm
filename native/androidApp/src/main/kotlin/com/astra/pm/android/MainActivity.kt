package com.astra.pm.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.astra.pm.shared.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // 界面全部在 shared/commonMain，iOS 复用同一份
            AppRoot(apiBaseUrl = BuildConfig.API_BASE_URL)
        }
    }
}
