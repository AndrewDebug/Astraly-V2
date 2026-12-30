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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.ClassicStyle
import com.andrewdebug.astraly.data.StudioShelf
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackState

private val draftSaver = listSaver<ClassicStyle, Int>(
    save = { listOf(it.finish, it.accent, it.keys, it.display, if (it.haptics) 1 else 0, it.pattern, it.intensity, it.pitch) },
    restore = { ClassicStyle(it[0], it[1], it[2], it[3], it[4] == 1, it[5], it[6], it[7]).bounded() }
)

@Composable
internal fun ClassicPreview(style: ClassicStyle, track: Track?, modifier: Modifier, snapshot: PlaybackState? = null,
                    position: Long? = null, favorite: Boolean = false) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(15.dp)).clearAndSetSemantics {}) {
        val scale = maxWidth / 384.dp
        if (scale > 0f) CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * scale, 1f)) {
            ClassicFace(style, track, snapshot = snapshot, samplePosition = position, sampleFavorite = favorite)
        }
    }
}

@Composable
internal fun ClassicTile(track: Track?, active: Boolean, open: () -> Unit) {
    val style = LocalShelves.current[CLASSIC_ID]?.classic ?: classicDefault
    val c = MaterialTheme.colorScheme
    Box(Modifier.clip(MaterialTheme.shapes.medium)) {
        Column {
            val rim = if (active) Modifier.border(2.dp, c.primary, MaterialTheme.shapes.medium).padding(4.dp) else Modifier
            ClassicPreview(style, track, Modifier.fillMaxWidth().then(rim).aspectRatio(.49f))
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Classic OS", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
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
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(shelf.classic ?: classicDefault) }
    val active = model.interfaceId == CLASSIC_ID
    val current by model.playback.state.collectAsStateWithLifecycle()
    val song = current.current ?: track
    val library by model.library.collectAsStateWithLifecycle()
    val favorite = !current.external && library.favorites.any { it.id == song?.id }
    val position = remember(current.current?.id, current.remote?.identity, current.playing, current.remote?.positionKnown) {
        if (current.current != null && current.remote?.positionKnown != false) model.playback.positionMs else null
    }
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Heading("Acabamento")
            StudioChoices(classicFinishes, draft.finish) {
                draft = if (it == 4 && draft.finish != 4) draft.copy(finish = it, pattern = 1,
                    intensity = 48, pitch = 100, accent = 5) else draft.copy(finish = it)
            }
            Heading("Textura da carcaça")
            StudioChoices(listOf("Lisa", "Fibra de carbono", "Microquadriculada", "Diagonal",
                "Microperfurada", "Losangos"), draft.pattern) { draft = draft.copy(pattern = it) }
            if (draft.pattern != 0) {
                PatternControl("Intensidade", draft.intensity, 0f..100f) { draft = draft.copy(intensity = it) }
                PatternControl("Escala", draft.pitch, 60f..180f) { draft = draft.copy(pitch = it) }
            }
            val labels = listOf("Lavanda", "Menta", "Âmbar", "Rosa", "Azul", "Original do acabamento")
            Heading("Destaque · " + labels[draft.accent])
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                .padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(5, 0, 1, 2, 3, 4).forEach { i ->
                    val option = draft.copy(accent = i)
                    val color = option.highlight()
                    val on = draft.accent == i
                    Box(Modifier.size(52.dp).selectable(on, role = Role.RadioButton) {
                        draft = draft.copy(accent = i)
                    }.semantics { contentDescription = labels[i] }, Alignment.Center) {
                        Box(Modifier.size(32.dp).background(color, CircleShape), Alignment.Center) {
                            if (on) Icon(Icons.Rounded.Check, null, tint = option.onHighlight())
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
        }
    }
    fun applyStyle() {
        val revised = shelf.copy(classic = draft)
        model.save {
            saveStudio(CLASSIC_ID, revised)
            if (!active) model.selectInterface(CLASSIC_ID)
        }
        close()
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            // Dialog decor can consume the navigation bar insets before Compose sees them.
            // Use the existing maximum of the activity and dialog bounds, once.
            Column(Modifier.fillMaxSize().discSafeBounds()) {
                ReturnStrip("Classic Studio", close)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    if (maxWidth >= 540.dp && maxWidth > maxHeight) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(.8f), Alignment.Center) {
                                ClassicPreview(draft, song, Modifier.aspectRatio(.49f, matchHeightConstraintsFirst = true),
                                    current, position, favorite)
                            }
                            Box(Modifier.weight(1.2f)) { controls() }
                        }
                    } else {
                        val previewHeight = (maxHeight * .48f).coerceAtMost(maxWidth * 1.6f)
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                            ClassicPreview(draft, song, Modifier.height(previewHeight).aspectRatio(.49f, matchHeightConstraintsFirst = true),
                                current, position, favorite)
                            Box(Modifier.weight(1f)) { controls() }
                        }
                    }
                }
                // Keep the action reachable while the choices scroll independently.
                Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), Alignment.Center) {
                    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(draft.highlight()).clickable(role = Role.Button, onClick = ::applyStyle)
                        .heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = draft.onHighlight())
                        Spacer(Modifier.width(9.dp))
                        Text(if (active) "Salvar Classic" else "Aplicar Classic OS",
                            color = draft.onHighlight(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternControl(label: String, value: Int, range: ClosedFloatingPointRange<Float>, change: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Text("$label · $value%", style = MaterialTheme.typography.labelLarge)
        Slider(value.toFloat(), { change(it.toInt()) }, valueRange = range,
            modifier = Modifier.semantics { contentDescription = label })
    }
}
