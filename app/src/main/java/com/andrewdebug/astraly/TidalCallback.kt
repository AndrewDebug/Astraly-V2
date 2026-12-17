package com.andrewdebug.astraly

import android.app.Activity
import android.os.Bundle

class TidalCallback : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        intent.data = null
        if (uri != null) (application as Astraly).tidal.callback(uri)
        finish()
    }
}
