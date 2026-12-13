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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.AudioQuality
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(model: MusicViewModel) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    val rates = remember { AudioQuality.entries.associate { it.kbps to it.label } }
    var showQuality by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    val remaining by produceState(0L, settings.sleepUntil) {
        do {
            value = (settings.sleepUntil - System.currentTimeMillis()).coerceAtLeast(0)
            if (value > 0) delay(1000)
        } while (value > 0)
    }
    LaunchedEffect(Unit) { model.storage() }

    val spacing = LocalSpacing.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottomSpace.current)) {
        Heading("Ajustes", page = true)
        SettingsSection("Aparência")
        Setting(
            Icons.Rounded.DarkMode, "Preto AMOLED", "Usar preto puro no fundo",
            Modifier.toggleable(settings.amoled, role = Role.Switch) { enabled -> model.save { amoled(enabled) } }
        ) { Switch(settings.amoled, onCheckedChange = null) }
        SettingsSection("Reprodução")
        Setting(
            Icons.Rounded.GraphicEq, "Qualidade de áudio",
            "${settings.quality.label} • Streaming e novos downloads",
            Modifier.clickable { showQuality = true }
        ) { Icon(Icons.Rounded.ChevronRight, null) }
        Setting(
            Icons.Rounded.AllInclusive, "Reprodução contínua", "Tocar recomendações ao terminar a fila",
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
        Column(
            Modifier.fillMaxWidth().padding(vertical = spacing.section),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.tiny)
        ) {
            AstralyStar()
            Text("Astraly $version Nebula", style = MaterialTheme.typography.titleMedium)
            Text("Your music, your universe.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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
private fun SettingsSection(title: String) {
    val spacing = LocalSpacing.current
    Text(
        title, Modifier.padding(start = spacing.gutter, top = spacing.large, bottom = spacing.tiny)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun Setting(
    icon: ImageVector, title: String, value: String, modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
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
