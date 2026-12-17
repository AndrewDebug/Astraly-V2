package com.andrewdebug.astraly.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.runtime.Composable

@Composable
internal fun YouTubeAccountSetting() {
    Setting(Icons.Rounded.AccountCircle, "Conta do YouTube",
        "Conexão opcional indisponível nesta versão. Você pode usar o Astraly sem conta.")
}

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun YouTubeLibrary(query: String) = Unit
