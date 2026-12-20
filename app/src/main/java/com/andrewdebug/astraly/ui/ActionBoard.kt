package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

internal class Command(
    val icon: ImageVector, val text: String, val enabled: Boolean = true, val perform: () -> Unit
)

// Short actions become hardware keys, captions, or a row of text links. Longer
// actions always get a wrapping label. Layout is based on available width, not device class.
@Composable
internal fun ActionBoard(commands: List<Command>, modifier: Modifier = Modifier, transport: Boolean = false) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val columnGap = if (ui == MOSAIC) 7.dp else 3.dp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val span = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            transport && span >= (if (ui == AURORA || ui == VAPOR) 306.dp else 246.dp) -> 3
            ui == MOSAIC && span >= 234.dp || !transport && ui == CASSETTE && span > 270.dp -> 2
            ui == HIFI && span > 336.dp -> 2
            !transport && ui == VAPOR && span > 430.dp -> 2
            else -> 1
        }
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(columnGap)) {
            for (start in commands.indices step columns) {
                Row(horizontalArrangement = Arrangement.spacedBy(columnGap),
                    verticalAlignment = Alignment.CenterVertically) {
                    repeat(minOf(columns, commands.size - start)) { slot ->
                        val i = start + slot
                        val cmd = commands[i]
                        val main = i == 0 && transport
                        val cell = Modifier.weight(1f).heightIn(min = 48.dp)
                            .then(if (cmd.enabled) Modifier else Modifier.alpha(.5f).semantics { disabled() })
                        val press = Modifier.clickable(enabled = cmd.enabled, role = Role.Button, onClick = cmd.perform)
                        when (ui) {
                            NEBULA -> DropdownMenuItem({ Text(cmd.text) }, cmd.perform, cell, enabled = cmd.enabled)
                            LUMEN, DISC, AURORA -> Row(cell.then(press).padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp),
                                Alignment.CenterVertically) {
                                if (!transport || main) Icon(cmd.icon, null, Modifier.size(21.dp))
                                Text(cmd.text, style = if (main) type.titleLarge else type.bodyLarge,
                                    fontFamily = FontFamily.Serif, fontStyle = if (main) FontStyle.Italic else FontStyle.Normal)
                            }
                            MONOLITH -> Column(cell.then(press), Arrangement.Center) {
                                Text(cmd.text, Modifier.padding(horizontal = 6.dp, vertical = 10.dp), style = type.titleMedium,
                                    fontWeight = if (main) FontWeight.Bold else FontWeight.Normal)
                                HorizontalDivider(color = if (main) c.onSurface else c.outlineVariant)
                            }
                            MOSAIC -> Column(cell.clip(MaterialTheme.shapes.medium).background(
                                if (main || !transport && i % 3 == 0) c.primaryContainer else c.surfaceContainerHighest)
                                .then(press).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                                Icon(cmd.icon, null, tint = c.primary)
                                Text(cmd.text, style = type.labelLarge)
                            }
                            CASSETTE -> DeckSwitch(cell, main, cmd.enabled, cmd.perform) {
                                Column(Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(cmd.icon, null, Modifier.size(19.dp), tint = if (main) Carbon else Manila)
                                    Text(cmd.text, style = type.labelMedium, textAlign = TextAlign.Center,
                                        color = if (main) Carbon else Color.White)
                                }
                            }
                            PIXEL -> Row(cell.border(if (main) 2.dp else 1.dp, if (main) Lcd else Lcd.copy(.4f))
                                .then(press).padding(7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                if (!transport) IdentityIcon(cmd.icon, null, Modifier.size(18.dp), Lcd)
                                if (transport) DotLabel(cmd.text, scale = 1.52.sp)
                                else Text(cmd.text.uppercase(), color = Lcd, style = type.labelLarge)
                            }
                            HIFI -> SelectorButton(false, if (cmd.enabled) cmd.perform else null, cell) {
                                Text(cmd.text, color = Carbon, style = type.labelMedium, textAlign = TextAlign.Center)
                            }
                            VAPOR -> Row(cell.background(if (main) Lagoon else Midnight)
                                .border(1.dp, if (main) Lagoon else Coral.copy(.55f)).then(press)
                                .padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                if (!transport) Icon(cmd.icon, null, tint = Lagoon)
                                Text(cmd.text, style = type.titleMedium, fontFamily = FontFamily.Serif,
                                    color = if (main) Midnight else Coral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CollectionTransport(
    complete: Boolean, play: () -> Unit, mix: () -> Unit, radio: Boolean = false, more: () -> Unit
) {
    val tools = listOf(Command(Icons.Rounded.PlayArrow, "Tocar", complete, play),
        Command(Icons.Rounded.Shuffle, "Aleatório", complete, mix),
        if (radio) Command(Icons.Rounded.Radio, "Rádio", perform = more)
        else Command(Icons.AutoMirrored.Rounded.PlaylistAdd, "À fila", complete, more))
    if (LocalIdentity.current == NEBULA) {
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            Button(play, enabled = complete) {
                Icon(Icons.Rounded.PlayArrow, null)
                Text("Tocar")
            }
            for (cmd in tools.drop(1)) FilledTonalIconButton(cmd.perform, enabled = cmd.enabled) {
                Icon(cmd.icon, if (cmd.text == "À fila") "Adicionar à fila" else cmd.text)
            }
        }
    } else ActionBoard(tools, Modifier.padding(vertical = 7.dp), transport = true)
}
