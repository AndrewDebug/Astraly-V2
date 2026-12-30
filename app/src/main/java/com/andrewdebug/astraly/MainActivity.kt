package com.andrewdebug.astraly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.andrewdebug.astraly.ui.AstralyApp
import com.andrewdebug.astraly.ui.MusicViewModel

class MainActivity : ComponentActivity() {
    private val model by viewModels<MusicViewModel>()

    override fun onResume() {
        super.onResume()
        (application as Astraly).connect.foreground(true)
    }

    override fun onStop() {
        (application as Astraly).connect.foreground(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            AstralyApp(model)
        }
    }
}
