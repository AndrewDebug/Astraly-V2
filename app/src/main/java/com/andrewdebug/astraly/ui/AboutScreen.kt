package com.andrewdebug.astraly.ui

import android.content.ActivityNotFoundException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

private val credits = listOf(
    "Kotlin e kotlinx" to "https://github.com/Kotlin",
    "Jetpack Compose e Material 3" to "https://developer.android.com/compose",
    "Media3 e ExoPlayer" to "https://github.com/androidx/media",
    "Navigation, Lifecycle, DataStore e WorkManager" to "https://github.com/androidx/androidx",
    "NewPipe Extractor" to "https://github.com/TeamNewPipe/NewPipeExtractor",
    "Coil" to "https://github.com/coil-kt/coil",
    "OkHttp" to "https://github.com/square/okhttp"
)

@Composable
internal fun AboutScreen(back: () -> Unit) {
    val uri = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    val space = LocalSpacing.current
    val colors = MaterialTheme.colorScheme
    fun open(link: String) {
        try { uri.openUri(link) }
        catch (_: ActivityNotFoundException) { failed = true }
        catch (_: IllegalArgumentException) { failed = true }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current + space.section)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
                Heading("Sobre o Astraly")
            }
            Column(Modifier.fillMaxWidth().padding(vertical = space.section),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space.small)) {
                AstralyStar(Modifier.size(72.dp))
                Text("Astraly", style = MaterialTheme.typography.headlineMedium)
                Text("0.0.5 Eclipse", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Text("Your music, your universe.", color = colors.onSurfaceVariant)
            }
            SettingsSection("Eclipse")
            Text("Oito interfaces para a mesma biblioteca e o mesmo player. Escolha a sua em Ajustes → Interfaces.",
                Modifier.padding(horizontal = space.gutter, vertical = space.small), style = MaterialTheme.typography.bodyMedium)
            SettingsSection("Echo")
            Text("Feel every frequency. Equalizador nativo, normalização de volume e transições entre faixas.",
                Modifier.padding(horizontal = space.gutter, vertical = space.small), style = MaterialTheme.typography.bodyMedium)
            SettingsSection("Orbit")
            Text("Letras sincronizadas e importação de LRC e TTML, mixes personalizados, rádio, playlists inteligentes e Astraly Recap.",
                Modifier.padding(horizontal = space.gutter, vertical = space.small), style = MaterialTheme.typography.bodyMedium)
            Text("As estatísticas são locais. O ajuste por palavra do LRCLIB é identificado como estimado quando não há marcações por palavra.",
                Modifier.padding(horizontal = space.gutter, vertical = space.small),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Setting(Icons.AutoMirrored.Rounded.OpenInNew, "GitHub", "AndrewDebug/Astraly-V2",
                Modifier.clickable { open("https://github.com/AndrewDebug/Astraly-V2") })
            Setting(Icons.Rounded.Lyrics, "Letras • LRCLIB", "Fonte das letras e termos de uso",
                Modifier.clickable { open("https://lrclib.net/terms") })
            Setting(Icons.Rounded.Lyrics, "Letras • AMLL TTML DB", "Banco de sincronizações e colaboradores",
                Modifier.clickable { open("https://github.com/amll-dev/amll-ttml-db") })
            Text("O repositório não declara uma licença para o aplicativo.",
                Modifier.padding(horizontal = space.gutter, vertical = space.small),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            SettingsSection("Bibliotecas de código aberto")
        }
        items(credits) { (title, link) ->
            ListItem(headlineContent = { Text(title) },
                trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Abrir projeto") },
                modifier = Modifier.clickable { open(link) })
        }
    }
    if (failed) GlassDialog({ failed = false }, { Text("Link indisponível") },
        { Text("Não foi possível abrir o navegador.") }, { TextButton({ failed = false }) { Text("Fechar") } })
}
