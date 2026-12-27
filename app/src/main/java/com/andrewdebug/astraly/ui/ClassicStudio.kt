package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.andrewdebug.astraly.data.ClassicStyle
import com.andrewdebug.astraly.data.StudioShelf
import com.andrewdebug.astraly.data.Track

private val draftSaver = listSaver<ClassicStyle, Int>(
    save = { listOf(it.finish, it.accent, it.keys, it.display, if (it.haptics) 1 else 0) },
    restore = { ClassicStyle(it[0], it[1], it[2], it[3], it[4] == 1).bounded() }
)

@Composable
private fun Preview(style: ClassicStyle, track: Track?, modifier: Modifier) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(15.dp)).clearAndSetSemantics {}) {
        val scale = maxWidth / 360.dp
        if (scale > 0f) CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * scale, 1f)) {
            ClassicFace(style, track)
        }
    }
}

@Composable
internal fun ClassicTile(track: Track?, active: Boolean, open: () -> Unit) {
    val style = LocalShelves.current[CLASSIC_ID]?.classic ?: ClassicStyle()
    val c = MaterialTheme.colorScheme
    Box(Modifier.clip(MaterialTheme.shapes.medium)) {
        Column {
            val rim = if (active) Modifier.border(2.dp, c.primary, MaterialTheme.shapes.medium).padding(4.dp) else Modifier
            Preview(style, track, Modifier.fillMaxWidth().then(rim).aspectRatio(.49f))
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Classic Player", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (active) IdentityIcon(Icons.Rounded.CheckCircle, "Em uso", tint = c.primary)
                else IdentityIcon(Icons.Rounded.ChevronRight, null)
            }
        }
        Box(Modifier.matchParentSize().clickable(role = Role.Button, onClick = open)
            .semantics { contentDescription = "Abrir Classic Studio"; selected = active })
    }
}

@Composable
internal fun ClassicStudio(model: MusicViewModel, track: Track?, close: () -> Unit) {
    val shelf = LocalShelves.current[CLASSIC_ID] ?: StudioShelf()
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(shelf.classic ?: ClassicStyle()) }
    val active = model.interfaceId == CLASSIC_ID
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Heading("Acabamento")
            StudioChoices(listOf("Graphite", "Silver", "Obsidian", "Ivory"), draft.finish) {
                draft = draft.copy(finish = it)
            }
            Heading("Destaque")
            val labels = listOf("Lavanda", "Menta", "Âmbar", "Rosa", "Azul")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                .padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                classicAccents.forEachIndexed { i, color ->
                    val on = draft.accent == i
                    Box(Modifier.size(52.dp).selectable(on, role = Role.RadioButton) {
                        draft = draft.copy(accent = i)
                    }.semantics { contentDescription = labels[i] }, Alignment.Center) {
                        Box(Modifier.size(32.dp).background(color, CircleShape), Alignment.Center) {
                            if (on) Icon(Icons.Rounded.Check, null, tint = Color.Black)
                        }
                    }
                }
            }
            Heading("Botões")
            StudioChoices(listOf("Suaves", "Retos", "Cápsula"), draft.keys) { draft = draft.copy(keys = it) }
            Heading("Display")
            StudioChoices(listOf("Colorido", "Monocromático", "Compacto", "Letras"), draft.display) {
                draft = draft.copy(display = it)
            }
            Row(Modifier.fillMaxWidth().toggleable(draft.haptics, role = Role.Switch) {
                draft = draft.copy(haptics = it)
            }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Feedback háptico", Modifier.weight(1f))
                Switch(draft.haptics, onCheckedChange = null)
            }
            if (!LocalFoundation.current.haptics) Text("Vibração desativada nos ajustes gerais.",
                Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.bodySmall)
            Button({
                val revised = shelf.copy(classic = draft)
                model.save {
                    saveStudio(CLASSIC_ID, revised)
                    if (!active) model.selectInterface(CLASSIC_ID)
                }
                close()
            }, Modifier.padding(16.dp).fillMaxWidth()) {
                Text(if (active) "Salvar Classic" else "Aplicar Classic Player")
            }
        }
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                ReturnStrip("Classic Studio", close)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    if (maxWidth >= 600.dp && maxWidth > maxHeight) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(.8f), Alignment.Center) {
                                Preview(draft, track, Modifier.fillMaxHeight().aspectRatio(.49f, matchHeightConstraintsFirst = true))
                            }
                            Box(Modifier.weight(1.2f)) { controls() }
                        }
                    } else {
                        val previewHeight = maxHeight * .42f
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Preview(draft, track, Modifier.height(previewHeight).aspectRatio(.49f, matchHeightConstraintsFirst = true))
                            Box(Modifier.weight(1f)) { controls() }
                        }
                    }
                }
            }
        }
    }
}
