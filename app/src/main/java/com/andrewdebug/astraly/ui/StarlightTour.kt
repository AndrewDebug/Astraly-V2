package com.andrewdebug.astraly.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.ConnectProvider

@Composable
private fun Feature(icon: ImageVector, title: String, detail: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).background(colors.primary.copy(.12f), CircleShape), Alignment.Center) {
            Icon(icon, null, tint = colors.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onBackground, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Experience(model: MusicViewModel, look: Appearance) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val recording by model.statisticsEnabled.collectAsStateWithLifecycle(true)
    val sources by model.sources.collectAsStateWithLifecycle(LyricSources())
    if (!model.playback.external) {
        SettingsSection("Qualidade de reprodução")
        Choices(AudioQuality.entries, settings.quality, { it.label }) { model.save { quality(it) } }
        Toggle(Icons.Rounded.AllInclusive, "Recomendações contínuas", "Sugerir músicas ao fim da fila.",
            settings.autoplay) { model.save { autoplay(it) } }
    }
    Toggle(Icons.Rounded.Equalizer, "Estatísticas locais", "Usadas no Astraly Recap.",
        recording) { model.save { recordStatistics(it) } }
    Toggle(Icons.Rounded.Lyrics, "Letras sincronizadas", "Usar as fontes de letras selecionadas.",
        sources.enabled.isNotEmpty()) { active -> model.setWelcomeLyrics(sources, active) }
    Toggle(Icons.Rounded.Timer, "Sincronização estimada",
        "Estimar palavras quando o LRCLIB só oferece tempos por linha.", look.lyrics.estimateWords) {
        model.customize { copy(lyrics = lyrics.copy(estimateWords = it)) }
    }
}

@Composable
internal fun FirstLook(model: MusicViewModel, look: Appearance) {
    var picker by rememberSaveable { mutableStateOf(false) }
    AudioNote("Tema, cor e vidro definem a base da Nebula. Os outros aparelhos mantêm os acabamentos de seus Studios.")
    PlayerSample(look)
    SettingsSection("Tema")
    Choices(ThemeMode.entries, look.theme, { it.label }) { model.customize { copy(theme = it) } }
    SettingsSection("Cor principal")
    PaletteGrid(look) { selected ->
        if (selected == Palette.CUSTOM) picker = true else model.customize { copy(palette = selected) }
    }
    if (picker) ColorPicker(look.custom, { picker = false }) { value ->
        model.customize { copy(palette = Palette.CUSTOM, custom = value) }
        picker = false
    }
    SettingsSection("Liquid Glass")
    Choices(GlassMode.entries, look.glass.mode, { it.label }) { selected ->
        model.customize { copy(glass = Glass(selected)) }
    }
    Toggle(Icons.Rounded.Vibration, "Feedback háptico", "Sentir os controles ao tocar.", look.haptics) {
        model.customize { copy(haptics=it) }
    }
    SettingsSection("Animações")
    Choices(Motion.entries, look.motion, { it.label }) { model.customize { copy(motion = it) } }
}

@Composable
private fun GuideRow(icon: ImageVector, title: String, detail: String, active: Boolean = false,
                     action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 5.dp)
        .clip(shape).background(if (active) colors.primary.copy(.15f) else colors.surfaceContainer)
        .border(1.dp, if (active) colors.primary else colors.outlineVariant, shape)
        .clickable(role = Role.Button, onClick = action).semantics { if (active) selected = true }
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(if (active) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight, null, tint = colors.primary)
    }
}

@Composable
internal fun FirstSource(model: MusicViewModel, offline: Boolean, chooseLocal: (Boolean) -> Unit) {
    val bridge = model.playback.connect
    val status by bridge.status.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val native = status.selected == null
    var guide by rememberSaveable { mutableStateOf(!native) }
    var open by rememberSaveable { mutableStateOf(false) }
    fun useNative(local: Boolean) {
        if (bridge.external) bridge.choose(null)
        chooseLocal(local)
        guide = false
    }
    AudioNote("Você pode trocar de fonte no player. Nenhuma música começa ao configurar.")
    GuideRow(Icons.Rounded.Headphones, "Reprodução nativa", "Busque e ouça no Astraly.", native && !offline) {
        useNative(false)
    }
    GuideRow(Icons.Rounded.OfflinePin, "Músicas locais",
        "Ver as faixas baixadas pelo Astraly ao finalizar. Disponíveis neste aparelho · ${library.downloads.size}",
        native && offline) { useNative(true) }
    GuideRow(Icons.Rounded.Devices, "Astraly Connect",
        if (native) "TIDAL, Spotify, Amazon Music, Apple Music e outros players compatíveis." else "${status.label} · ${status.reason}",
        !native) { guide = true }
    if (guide) {
        val preferred by bridge.preferred.collectAsStateWithLifecycle()
        val provider = ConnectProvider.entries.find { it.pkg == status.selected } ?: preferred ?: ConnectProvider.TIDAL
        val name = provider.label
        val pkg = provider.pkg
        SettingsSection("Conectar · $name")
        Feature(Icons.Rounded.Notifications, "1  ·  Autorize o acesso",
            "Em Configurar Connect, ative a integração e abra o acesso às notificações. Ele permite identificar sessões de música. O Astraly não coleta mensagens pessoais.")
        Feature(Icons.Rounded.PlayArrow, "2  ·  Escolha a música em $name",
            "Use sua conta em $name. O áudio continua nele. Se já estiver tocando, basta voltar ao Astraly.")
        Feature(Icons.Rounded.Devices, "3  ·  Selecione a sessão",
            "Em Configurar Connect, toque em $name. Só aparecem comandos que o aplicativo oferece.")
        val available = remember(status, open) { bridge.launch(pkg) != null }
        val session = status.sources.any { it.pkg == pkg && it.identity != null }
        val access = when {
            !status.enabled -> "Connect desativado"
            !status.granted -> "Acesso às notificações pendente"
            !status.listener -> "Aguardando o serviço de mídia"
            session && status.selected == pkg -> "$name · ${status.reason}"
            session -> "Sessão de $name disponível"
            else -> "Nenhuma sessão ativa de $name"
        }
        AudioNote(access)
        if (!available && !session) AudioNote("$name não foi encontrado neste aparelho. Você pode usar outro player compatível ou continuar no Astraly.")
        if (!status.granted) AudioNote("O acesso é opcional. Se recusar, a reprodução nativa continua disponível.")
        FilledTonalButton({ open = true }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
            Text("Configurar Connect")
        }
        if (open) ConnectSheet(model.playback) { open = false }
    }
}

@Composable
internal fun FirstSound(model: MusicViewModel) {
    val status by model.playback.connect.status.collectAsStateWithLifecycle()
    if (status.selected != null) {
        Feature(Icons.Rounded.Headphones, "Áudio gerenciado por ${status.label}",
            "Ajuste a qualidade e os efeitos no aplicativo de origem. Os ajustes do Astraly ficam guardados para a reprodução nativa.")
        return
    }
    val audio by model.audio.collectAsStateWithLifecycle()
    val sounds by model.sounds.collectAsStateWithLifecycle(SoundLibrary())
    var gallery by rememberSaveable { mutableStateOf(false) }
    AudioNote("Etapa opcional. Continue para manter os ajustes atuais. As mudanças feitas aqui entram em vigor ao tocar nos controles.")
    EchoControls(model, audio, expanded = false)
    SettingsSection("Presets")
    AudioNote("Escolha uma curva de equalização. Ela só atua com o equalizador ligado.")
    QuickPresets(model, sounds, audio) { gallery = true }
    if (gallery) GlassSheet({ gallery = false }) {
        PresetGallery(model, audio, sounds) { gallery = false }
    }
    Feature(Icons.Rounded.GraphicEq, "Audio Lab",
        "Abra no player para visualizar o áudio nativo. O visualizador só usa a sessão com sua permissão.")
}

// Only the explicit local choice opens this shelf. A separate tap is required to play.
@Composable
internal fun FirstDownloads(model: MusicViewModel, close: () -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val tracks = library.downloads
    WheelDialog(close) {
        Column(Modifier.fillMaxSize()) {
            ReturnStrip("Músicas locais", close)
            LazyColumn(Modifier.weight(1f)) {
                if (tracks.isEmpty()) item {
                    AudioNote("Ainda não há faixas baixadas pelo Astraly. Quando salvar uma música para ouvir offline, ela aparecerá aqui e na biblioteca.")
                    TextButton(close, Modifier.padding(horizontal = 16.dp)) { Text("Ir para o Astraly") }
                }
                itemsIndexed(tracks) { index, track ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Tocar") {
                        if (model.playback.nativeOnly() && model.library.value.downloads == tracks) {
                            model.playback.playAll(tracks, index)
                            close()
                        }
                    }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Cover(track, Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.PlayArrow, null)
                    }
                }
            }
        }
    }
}

@Composable
internal fun FirstSummary(model: MusicViewModel, look: Appearance, offline: Boolean, edit: (Int) -> Unit) {
    val source by model.playback.connect.status.collectAsStateWithLifecycle()
    val audio by model.audio.collectAsStateWithLifecycle()
    val active = model.interfaceId
    val name = officialDevices.find { it.id == active }?.title ?: "Importada · " + packId(active)
    val sound = if (source.selected != null) "Gerenciado por ${source.label}" else listOfNotNull(
        "Equalizador".takeIf { audio.equalizer }, "Crossfade".takeIf { audio.crossfade },
        "Gapless".takeIf { audio.gapless && !audio.crossfade }, "Normalização".takeIf { audio.leveling }
    ).joinToString(" · ").ifBlank { "Sem efeitos ativos" }
    AudioNote("Toque em uma escolha para revê-la. Você pode voltar a este guia em Ajustes → Conhecer a Starlight.")
    GuideRow(Icons.Rounded.Dashboard, "Interface", name) { edit(1) }
    GuideRow(Icons.Rounded.Devices, "Fonte", when {
        source.selected != null -> "${source.label} · ${source.reason}"
        offline -> "Músicas locais · Astraly"
        else -> "Astraly · Reprodução nativa"
    }) { edit(2) }
    GuideRow(Icons.Rounded.Headphones, "Som", sound) { edit(3) }
    GuideRow(Icons.Rounded.Palette, "Aparência", "${look.theme.label} · ${look.palette.label} · Animações ${look.motion.label}") { edit(4) }
    var more by rememberSaveable { mutableStateOf(false) }
    TextButton({ more = !more }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
        Text(if (more) "Ocultar preferências" else "Mais preferências de reprodução, letras e estatísticas")
    }
    if (more) {
        Experience(model, look)
        DownloadNotices()
    }
}

// Android's app notification permission is distinct from the media listener.
// Keep downloads usable even when the listener and these notices are disabled.
@Composable
internal fun DownloadNotices() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    Setting(Icons.Rounded.Notifications, "Avisos de downloads",
        if (unavailable) "Abra as configurações de notificações do Astraly no Android."
        else "Permitir ou silenciar avisos de progresso nas configurações do Android.",
        Modifier.clickable {
            try {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            } catch (_: android.content.ActivityNotFoundException) {
                unavailable = true
            } catch (_: SecurityException) {
                unavailable = true
            }
        }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
}
