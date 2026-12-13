package com.andrewdebug.astraly.ui

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Heading("Ajustes")
        ListItem(
            modifier = Modifier.clickable { showQuality = true },
            headlineContent = { Text("Qualidade de áudio") },
            supportingContent = { Text("${settings.quality.label} • Streaming e novos downloads") }
        )
        ListItem(
            headlineContent = { Text("Reprodução contínua") },
            supportingContent = { Text("Tocar recomendações ao terminar a fila") },
            trailingContent = {
                Switch(settings.autoplay, { enabled -> model.save { autoplay(enabled) } })
            }
        )
        ListItem(
            modifier = Modifier.clickable { timer = true },
            headlineContent = { Text("Temporizador para dormir") },
            supportingContent = { Text(if (remaining == 0L) "Desativado" else "Pausar em ${time(remaining)}") }
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text("Músicas baixadas") },
            supportingContent = { Text(Formatter.formatFileSize(context, model.audioBytes)) }
        )
        ListItem(
            headlineContent = { Text("Cache de capas") },
            supportingContent = { Text(Formatter.formatFileSize(context, model.cacheBytes)) },
            trailingContent = { TextButton({ model.storage(clear = true) }) { Text("Limpar cache") } }
        )
        ListItem(headlineContent = { Text("Astraly") }, supportingContent = { Text("Versão $version") })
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
private fun ChoiceDialog(
    title: String, choices: Map<Int, String>, selected: Int?, dismiss: () -> Unit, select: (Int) -> Unit,
) {
    AlertDialog(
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
