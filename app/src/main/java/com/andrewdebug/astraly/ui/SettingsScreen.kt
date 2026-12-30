package com.andrewdebug.astraly.ui

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(model: MusicViewModel, gallery: () -> Unit, about: () -> Unit, statistics: () -> Unit, appearance: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    val connect by model.playback.connect.status.collectAsStateWithLifecycle()
    val external = connect.selected != null
    val source = if (external) "${connect.label} · ${connect.reason}" else "Astraly · Reprodução nativa"
    var showConnect by rememberSaveable { mutableStateOf(false) }
    if (showConnect) ConnectSheet(model.playback) { showConnect = false }
    val rates = remember { AudioQuality.entries.associate { it.kbps to it.label } }
    var classicStudio by rememberSaveable { mutableStateOf(false) }
    if (classicStudio) ClassicStudio(model, model.playback.state.value.current) { classicStudio = false }
    val classic = model.interfaceId == CLASSIC_ID
    var studio by rememberSaveable { mutableStateOf(false) }
    if (studio) DeviceStudio(model,model.interfaceId,model.playback.state.value.current) { studio = false }
    var effects by remember { mutableStateOf(false) }
    if (!external && effects) AudioCenter(model) { effects = false }
    var providers by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    if (LocalTabVisible.current) LaunchedEffect(Unit) { model.storage() }

    val directory = androidx.compose.foundation.lazy.rememberLazyListState()
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = key(page) { rememberScrollState() }
    val ui = LocalIdentity.current
    val look = LocalAppearance.current
    val original = ui == Identity.NEBULA
    val playbackTitle = "Reprodução"
    val storageTitle = "Armazenamento"
    OnReselect {
        if (original) scroll.scrollTo(0) else {
            if (page == null) directory.scrollToItem(0)
            page = null
        }
    }
    BackHandler(!original && page != null && LocalTabVisible.current) { page = null }
    if (!original && page == null) {
        val sections = listOf(
            Destination("Interfaces", Icons.Rounded.Dashboard, if (classic) "Classic OS" else ui.title, enter = gallery),
            Destination("Áudio e efeitos", Icons.Rounded.Tune, "Equalizador e transições") { effects = true },
            Destination("Aparência", Icons.Rounded.Palette, look.palette.label, enter = appearance),
            Destination(playbackTitle, Icons.Rounded.GraphicEq, "Qualidade, sequência e timer") { page = playbackTitle },
            Destination("Letras", Icons.Rounded.Lyrics, "Fontes e prioridade") { providers = true },
            Destination("Seu universo musical", Icons.Rounded.Equalizer, "Estatísticas e Recap", enter = statistics),
            Destination(storageTitle, Icons.Rounded.Download, "Downloads e capas") { page = storageTitle },
            Destination("Conhecer a Starlight", Icons.Rounded.AutoAwesome, "Rever configuração") { model.reviewingWelcome = true },
            Destination("Sobre o Astraly", Icons.Rounded.Info, "$version Starlight", enter = about)
        )
        val order = when (ui) {
            Identity.LUMEN -> listOf(0,2,4,5,3,1,6,7,8)
            Identity.DISC -> listOf(3,1,6,4,5,0,2,7,8)
            Identity.AURORA -> listOf(5,2,4,1,0,3,6,7,8)
            Identity.HIFI -> listOf(1,3,0,2,4,5,6,7,8)
            Identity.CASSETTE -> listOf(3,6,1,4,0,2,5,7,8)
            Identity.MONOLITH -> listOf(0,2,1,3,4,5,6,7,8)
            else -> sections.indices.toList()
        }
        val studioEntry = Destination(if (ui == Identity.DISC) "Disc Studio" else "Custom Studio", Icons.Rounded.AutoAwesome,
            "Criar, comparar e salvar estilos") { studio = true }
        val sourceEntry = Destination("Astraly Connect", Icons.Rounded.Devices, source) { showConnect = true }
        val available = order.filterNot { external && it in listOf(1, 3) }
        val studios = buildList {
            if (ui == Identity.DISC) add(Destination("Classic Studio", Icons.Rounded.GraphicEq,
                if (classic) "Personalizar Classic OS" else "Alternar para Classic OS") { classicStudio = true })
            add(studioEntry)
            add(sourceEntry)
        }
        DestinationIndex("Ajustes", studios + available.map { sections[it] }, directory) { YouTubeAccountSetting() }
    } else Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = LocalBottomSpace.current)) {
        if (!original) ReturnStrip(page.orEmpty(), { page = null })
        if (original) {
            Heading("Ajustes", page = true)
            if (classic) ClassicRow("Classic Studio", highlighted = true) { classicStudio = true }
            else StudioEntry { studio = true }
            Setting(Icons.Rounded.Devices, "Astraly Connect", source, Modifier.clickable { showConnect = true }) {
                IdentityIcon(Icons.Rounded.ChevronRight, null)
            }
            Setting(Icons.Rounded.Dashboard, "Interfaces", if (classic) "Classic OS" else ui.title, Modifier.clickable(onClick = gallery)) {
                IdentityIcon(Icons.Rounded.ChevronRight, null)
            }
            YouTubeAccountSetting()
            if (!external) Setting(Icons.Rounded.Tune, "Áudio e efeitos", "Equalizador, transições e volume",
                Modifier.clickable { effects = true }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            Setting(
                Icons.Rounded.Palette, "Aparência", "${look.theme.label} • ${look.palette.label}",
                Modifier.clickable(onClick = appearance)
            ) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            Setting(Icons.Rounded.Lyrics, "Fornecedores de letras", "Fontes e ordem de preferência",
            Modifier.clickable { providers = true }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            Setting(Icons.Rounded.Equalizer, "Seu universo musical", "Estatísticas, Astraly Recap e privacidade",
            Modifier.clickable(onClick = statistics)) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
        }
        if (!external && (original || page == playbackTitle)) {
            if (original) SettingsSection("Reprodução")
            Setting(
                Icons.Rounded.GraphicEq, "Qualidade de áudio",
                "${settings.quality.label} • Streaming e novos downloads",
                Modifier.clickable { showQuality = true }
            ) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            Setting(
                Icons.Rounded.AllInclusive, "Reprodução contínua", "Ao fim da fila, tocar faixas relacionadas ao que você ouve",
                Modifier.toggleable(settings.autoplay, role = Role.Switch) { enabled -> model.save { autoplay(enabled) } }
            ) { StudioSwitch(settings.autoplay, onCheckedChange = null) }
            SleepTimerSetting(settings.sleepUntil, LocalTabVisible.current && !studio && !effects && !model.reviewingWelcome) {
                timer = true
            }
        }
        if (original || page == storageTitle) {
            if (original) SettingsSection("Armazenamento")
            Setting(Icons.Rounded.Download, "Músicas baixadas", Formatter.formatFileSize(context, model.audioBytes))
            DownloadNotices()
            Setting(Icons.Rounded.Image, "Cache de capas", Formatter.formatFileSize(context, model.cacheBytes)) {
                TextButton({ model.storage(clear = true) }) { Text("Limpar cache") }
            }
        }
        if (original) {
            Setting(Icons.Rounded.AutoAwesome, "Conhecer a Starlight", "Rever a configuração e as novidades",
            Modifier.clickable { model.reviewingWelcome = true }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            Setting(Icons.Rounded.Info, "Sobre o Astraly", "$version Starlight", Modifier.clickable(onClick = about)) {
                IdentityIcon(Icons.Rounded.ChevronRight, null)
            }
        }
    }
    if (providers) GlassSheet({ providers = false }) {
        val sources by model.sources.collectAsStateWithLifecycle(LyricSources())
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Heading("Fornecedores de letras")
            Text("Entre gravações compatíveis, a sincronização mais detalhada vem primeiro. A ordem desempata.",
                Modifier.padding(horizontal = LocalSpacing.current.gutter), style = MaterialTheme.typography.bodyMedium)
            sources.order.forEachIndexed { index, source ->
                fun move(delta: Int) {
                    val order = sources.order.toMutableList()
                    order.add(index + delta, order.removeAt(index))
                    model.save { setSources(sources.copy(order = order)) }
                }
                val enabled = source in sources.enabled
                val change: (Boolean) -> Unit = { on ->
                    model.save { setSources(sources.copy(enabled = if (on) sources.enabled + source else sources.enabled - source)) }
                }
                val orderKeys: @Composable () -> Unit = {
                    Row {
                        IconButton({ move(-1) }, enabled = index > 0) { IdentityIcon(Icons.Rounded.ArrowUpward, "Subir ${source.title}") }
                        IconButton({ move(1) }, enabled = index < sources.order.lastIndex) {
                            IdentityIcon(Icons.Rounded.ArrowDownward, "Descer ${source.title}")
                        }
                    }
                }
                if (original) ListItem(headlineContent = { Text(source.title) },
                    leadingContent = { Checkbox(enabled, change) }, trailingContent = orderKeys)
                else Column(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 4.dp)
                    .housing().padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (ui == Identity.PIXEL) DotLabel(source.title, Modifier.weight(1f))
                        else Text(source.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        StudioSwitch(enabled, null)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Prioridade ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        orderKeys()
                    }
                }
            }
        }
    }
    if (showQuality) {
        ChoiceDialog("Qualidade de áudio", rates, settings.quality.kbps, { showQuality = false }) {
            model.save { quality(AudioQuality.fromPreference(it)) }
        }
    }
    if (timer) {
        ChoiceDialog(
            "Pausar reprodução", mapOf(0 to "Desativar", 15 to "15 minutos", 30 to "30 minutos",
                45 to "45 minutos", 60 to "1 hora", 90 to "1 h 30 min"),
            if (settings.sleepUntil <= System.currentTimeMillis()) 0 else null, { timer = false }
        ) { minutes ->
            model.save { sleepUntil(if (minutes == 0) 0 else System.currentTimeMillis() + minutes * 60000L) }
        }
    }
}

@Composable
private fun SleepTimerSetting(until: Long, visible: Boolean, open: () -> Unit) {
    val remaining by produceState(0L, until, visible) {
        if (!visible) return@produceState
        do {
            value = (until - System.currentTimeMillis()).coerceAtLeast(0)
            if (value > 0) delay(1000)
        } while (value > 0)
    }
    Setting(
        Icons.Rounded.Bedtime, "Temporizador para dormir",
        if (remaining == 0L) "Desativado" else "Pausar em ${time(remaining)}",
        Modifier.clickable(onClick = open)
    ) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
}

@Composable
internal fun SettingsSection(title: String) {
    if (LocalIdentity.current != Identity.NEBULA) {
        EditionHeading(title, false) {}
        return
    }
    val spacing = LocalSpacing.current
    Text(
        title, Modifier.padding(start = spacing.gutter, top = spacing.large, bottom = spacing.tiny)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
    )
}

@Composable
internal fun Setting(
    icon: ImageVector, title: String, value: String, modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val ui = LocalIdentity.current
    if (ui != Identity.NEBULA) {
        EditionSetting(icon, title, value, modifier, action)
        return
    }
    ListItem(
        modifier = modifier,
        leadingContent = { IdentityIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        trailingContent = action
    )
}

@Composable
private fun ChoiceDialog(
    title: String, choices: Map<Int, String>, selected: Int?, dismiss: () -> Unit, select: (Int) -> Unit,
) {
    GlassDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (LocalIdentity.current != Identity.NEBULA) {
                    val keys = choices.keys.toList()
                    StudioChoices(choices.values.toList(), keys.indexOfFirst { it == selected }, dialog = true) { i ->
                        select(keys[i])
                        dismiss()
                    }
                } else choices.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { select(value); dismiss() }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(value == selected, onClick = null)
                        Text(label, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Cancelar") } }
    )
}
