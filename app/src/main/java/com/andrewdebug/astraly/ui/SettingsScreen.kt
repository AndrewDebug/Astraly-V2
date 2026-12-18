package com.andrewdebug.astraly.ui

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    val rates = remember { AudioQuality.entries.associate { it.kbps to it.label } }
    var effects by remember { mutableStateOf(false) }
    if (effects) AudioCenter(model) { effects = false }
    var providers by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    val remaining by produceState(0L, settings.sleepUntil) {
        do {
            value = (settings.sleepUntil - System.currentTimeMillis()).coerceAtLeast(0)
            if (value > 0) delay(1000)
        } while (value > 0)
    }
    if (LocalTabVisible.current) LaunchedEffect(Unit) { model.storage() }

    val scroll = rememberScrollState()
    OnReselect { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = LocalBottomSpace.current)) {
        Heading("Ajustes", page = true)
        val ui = LocalIdentity.current
        val interfaces: @Composable () -> Unit = {
            Setting(Icons.Rounded.Dashboard, "Interfaces", ui.title,
                Modifier.clickable(onClick = gallery)) { Icon(Icons.Rounded.ChevronRight, null) }
        }
        val audio: @Composable () -> Unit = {
            Setting(Icons.Rounded.Tune, "Áudio e efeitos", "Equalizador, transições e volume",
                Modifier.clickable { effects = true }) { Icon(Icons.Rounded.ChevronRight, null) }
        }
        when (ui) {
            Identity.NEBULA -> { interfaces(); YouTubeAccountSetting(); audio() }
            Identity.HIFI, Identity.CASSETTE -> {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), onClick = { effects = true }) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null)
                        Text("Áudio e efeitos", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleLarge)
                        Icon(Icons.Rounded.Tune, null)
                    }
                }
                interfaces()
                YouTubeAccountSetting()
            }
            Identity.MOSAIC, Identity.VAPOR -> {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(gallery, Modifier.weight(1f)) { Text("Interfaces") }
                    Button({ effects = true }, Modifier.weight(1f)) { Text("Áudio e efeitos") }
                }
                YouTubeAccountSetting()
            }
            else -> { interfaces(); audio(); YouTubeAccountSetting() }
        }
        val look = LocalAppearance.current
        Setting(
            Icons.Rounded.Palette, "Aparência", "${look.theme.label} • ${look.palette.label}",
            Modifier.clickable(onClick = appearance)
        ) { Icon(Icons.Rounded.ChevronRight, null) }
        Setting(Icons.Rounded.Lyrics, "Fornecedores de letras", "Fontes e ordem de preferência",
            Modifier.clickable { providers = true }) { Icon(Icons.Rounded.ChevronRight, null) }
        Setting(Icons.Rounded.Equalizer, "Seu universo musical", "Estatísticas, Astraly Recap e privacidade",
            Modifier.clickable(onClick = statistics)) { Icon(Icons.Rounded.ChevronRight, null) }
        SettingsSection("Reprodução")
        Setting(
            Icons.Rounded.GraphicEq, "Qualidade de áudio",
            "${settings.quality.label} • Streaming e novos downloads",
            Modifier.clickable { showQuality = true }
        ) { Icon(Icons.Rounded.ChevronRight, null) }
        Setting(
            Icons.Rounded.AllInclusive, "Reprodução contínua", "Ao fim da fila, tocar faixas relacionadas ao que você ouve",
            Modifier.toggleable(settings.autoplay, role = Role.Switch) { enabled -> model.save { autoplay(enabled) } }
        ) { Switch(settings.autoplay, onCheckedChange = null) }
        Setting(
            Icons.Rounded.Bedtime, "Temporizador para dormir",
            if (remaining == 0L) "Desativado" else "Pausar em ${time(remaining)}",
            Modifier.clickable { timer = true }
        ) { Icon(Icons.Rounded.ChevronRight, null) }
        SettingsSection("Armazenamento")
        Setting(Icons.Rounded.Download, "Músicas baixadas", Formatter.formatFileSize(context, model.audioBytes))
        Setting(Icons.Rounded.Image, "Cache de capas", Formatter.formatFileSize(context, model.cacheBytes)) {
            TextButton({ model.storage(clear = true) }) { Text("Limpar cache") }
        }
        Setting(Icons.Rounded.AutoAwesome, "Conhecer o Echo", "Rever a configuração e as novidades",
            Modifier.clickable { model.reviewingWelcome = true }) { Icon(Icons.Rounded.ChevronRight, null) }
        Setting(Icons.Rounded.Info, "Sobre o Astraly", "$version Eclipse", Modifier.clickable(onClick = about)) {
            Icon(Icons.Rounded.ChevronRight, null)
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
                ListItem(headlineContent = { Text(source.title) },
                    leadingContent = { Checkbox(source in sources.enabled, { checked ->
                        model.save { setSources(sources.copy(enabled = if (checked) sources.enabled + source else sources.enabled - source)) }
                    }) },
                    trailingContent = {
                        Row {
                            IconButton({ move(-1) }, enabled = index > 0) { Icon(Icons.Rounded.ArrowUpward, "Subir") }
                            IconButton({ move(1) }, enabled = index < sources.order.lastIndex) { Icon(Icons.Rounded.ArrowDownward, "Descer") }
                        }
                    })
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
            if (remaining == 0L) 0 else null, { timer = false }
        ) { minutes ->
            model.save { sleepUntil(if (minutes == 0) 0 else System.currentTimeMillis() + minutes * 60000L) }
        }
    }
}

@Composable
internal fun SettingsSection(title: String) {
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
        val c = MaterialTheme.colorScheme
        val tile = ui == Identity.MOSAIC || ui == Identity.HIFI || ui == Identity.VAPOR
        Row(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 4.dp)
            .background(if (tile) c.surfaceContainer else c.background, MaterialTheme.shapes.medium)
            .then(modifier).heightIn(min = 52.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui == Identity.PIXEL) Text("> ", color = c.primary)
            else if (ui != Identity.MONOLITH && ui != Identity.AURORA) Icon(icon, null, tint = c.primary)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(title, style = if (ui == Identity.AURORA) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            action?.invoke()
        }
        if (ui == Identity.MONOLITH) HorizontalDivider()
        return
    }
    ListItem(
        modifier = modifier,
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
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
                choices.forEach { (value, label) ->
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
