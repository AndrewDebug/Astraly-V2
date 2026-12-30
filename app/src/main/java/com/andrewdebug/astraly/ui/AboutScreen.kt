package com.andrewdebug.astraly.ui

import android.content.ActivityNotFoundException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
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
            ReturnStrip("Sobre o Astraly", back)
            EditionSeal()
            StudioBook(listOf("Astraly", "Projeto", "Créditos")) { part ->
                when (part) {
                    0 -> {
                        SettingsSection("Starlight")
                        Text("A star for everyone. Escolha sua interface, conecte uma fonte e ajuste o som em Ajustes → Conhecer a Starlight.",
                            Modifier.padding(horizontal = space.gutter, vertical = space.small), style = MaterialTheme.typography.bodyMedium)
                        SettingsSection("Nostalgia")
                        Text("The past meets the future. Explore a coleção Disc, examine tiragens físicas e personalize seus estojos no Studio.",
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
                    }
                    1 -> {
                        Setting(Icons.AutoMirrored.Rounded.OpenInNew, "GitHub", "AndrewDebug/Astraly-V2",
                            Modifier.clickable { open("https://github.com/AndrewDebug/Astraly-V2") })
                        Setting(Icons.Rounded.Album, "Disc • MusicBrainz", "Metadados das edições", Modifier.clickable { open("https://musicbrainz.org/") })
                        Setting(Icons.Rounded.Photo, "Disc • Cover Art Archive", "Imagens das edições", Modifier.clickable { open("https://coverartarchive.org/") })
                        Setting(Icons.Rounded.Lyrics, "Letras • LRCLIB", "Fonte das letras e termos de uso",
                            Modifier.clickable { open("https://lrclib.net/terms") })
                        Setting(Icons.Rounded.Lyrics, "Letras • AMLL TTML DB", "Banco de sincronizações e colaboradores",
                            Modifier.clickable { open("https://github.com/amll-dev/amll-ttml-db") })
                        Text("O repositório não declara uma licença para o aplicativo.",
                            Modifier.padding(horizontal = space.gutter, vertical = space.small),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    2 -> {
                        SettingsSection("Bibliotecas de código aberto")
                        credits.forEach { (title, link) ->
                            val target = Modifier.clickable(onClickLabel = "Abrir projeto") { open(link) }
                            if (LocalIdentity.current == Identity.NEBULA) {
                                ListItem(headlineContent = { Text(title) }, modifier = target,
                                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Abrir projeto") })
                            } else Setting(Icons.AutoMirrored.Rounded.OpenInNew, title, link.substringAfter("https://"), target)
                        }
                    }
                }
            }
        }
    }
    if (failed) GlassDialog({ failed = false }, { Text("Link indisponível") },
        { Text("Não foi possível abrir o navegador.") }, { TextButton({ failed = false }) { Text("Fechar") } })
}

@Composable
private fun EditionSeal() {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val area = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 16.dp)
    val version = "0.1.0 Starlight"
    val slogan = "Your music, your universe."
    val brand: @Composable () -> Unit = {
        Text("Astraly", style = type.headlineMedium)
        Text(version, color = c.primary, style = type.labelLarge)
        Text(slogan, style = type.bodyMedium, color = c.onSurfaceVariant)
    }
    when (ui) {
        Identity.LUMEN, Identity.DISC, Identity.NEBULA -> Column(area, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            AstralyStar(Modifier.size(72.dp))
            brand()
        }
        Identity.AURORA -> Column(area.background(Brush.verticalGradient(
            listOf(c.primaryContainer, c.background))).padding(18.dp), Arrangement.spacedBy(7.dp)) {
            AstralyStar(Modifier.size(56.dp).align(Alignment.End))
            Text("Astraly", style = type.headlineMedium, fontSize = 42.sp, lineHeight = 50.sp)
            HorizontalDivider()
            Text(slogan, fontFamily = FontFamily.Serif, style = type.titleLarge)
            Text(version, color = c.primary)
        }
        Identity.MONOLITH -> Column(area, Arrangement.spacedBy(11.dp)) {
            HorizontalDivider(thickness = 2.dp, color = c.onSurface)
            Text("Astraly", style = type.displaySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(version, Modifier.weight(1f))
                AstralyStar(Modifier.size(22.dp))
            }
            Text(slogan, style = type.bodyMedium, color = c.onSurfaceVariant)
            HorizontalDivider()
        }
        Identity.MOSAIC -> Row(area, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            Box(Modifier.size(80.dp).background(c.primaryContainer, MaterialTheme.shapes.large), Alignment.Center) {
                AstralyStar(Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f).housing().padding(14.dp)) { brand() }
        }
        Identity.CASSETTE -> Column(area.fascia(false).padding(9.dp), Arrangement.spacedBy(9.dp)) {
            TapeShell({ mod -> AstralyStar(mod) }) { 0f }
            TapeSpine(version, slogan, 1, Modifier.fillMaxWidth(), true)
        }
        Identity.PIXEL -> LcdPanel(area) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                DotSymbol(Sprite.STAR, modifier = Modifier.size(40.dp))
                DotLabel("Astraly", color = LcdInk, scale = 3.sp)
            }
            DotLabel(version, color = LcdInk, scale = 1.7.sp)
            Text(slogan)
        }
        Identity.HIFI -> Column(area.rack().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A S T R A L Y", Modifier.weight(1f), style = type.titleMedium)
                AstralyStar(Modifier.size(28.dp))
            }
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).inspectionGlass().padding(12.dp)) {
                Text(version.uppercase(), color = Phosphor, style = type.titleLarge)
                Text(slogan)
            }
        }
        Identity.VAPOR -> Column(area.loggia(Room.ATRIUM).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            ReflectedSleeve(Modifier.width(112.dp)) { mod -> AstralyStar(mod) }
            VaporWindow(version) { Text(slogan, Modifier.padding(10.dp), style = type.titleLarge) }
        }
    }
}
