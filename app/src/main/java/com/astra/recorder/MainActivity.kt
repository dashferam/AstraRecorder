package com.astra.recorder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.ui.AppState
import com.astra.recorder.ui.AstraApp
import com.astra.recorder.ui.theme.AstraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SettingsStore(applicationContext)
        setContent { AstraTheme { AstraApp(store) } }
    }

    override fun onResume() {
        super.onResume()
        AppState.resumeTick++
    }
}
