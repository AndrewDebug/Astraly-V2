package com.andrewdebug.astraly

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.andrewdebug.astraly.ui.AstralyApp
import com.andrewdebug.astraly.ui.MusicViewModel

class MainActivity : ComponentActivity() {
    private val model by viewModels<MusicViewModel>()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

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
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean("notifications_requested", false)
        ) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_requested", true).apply()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
