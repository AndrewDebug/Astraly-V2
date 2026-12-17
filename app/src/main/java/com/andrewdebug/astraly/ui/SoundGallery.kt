package com.andrewdebug.astraly.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import java.util.UUID
import kotlinx.coroutines.*

internal fun SoundLibrary.selected(options: EchoSettings): SoundPreset? {
    val curve = options.curve
    return find(options.presetId)?.takeIf { it.curve == curve }
        ?: stockPresets.find { it.curve == curve }
        ?: stockPresets.first().takeIf { curve.preamp == 0 && curve.bass == 0 && curve.gains.all { it == 0 } }
}

@Composable
internal fun QuickPresets(model: MusicViewModel, sounds: SoundLibrary, audio: EchoSettings, open: () -> Unit) {
    val current = sounds.selected(audio)
    val picks = (listOfNotNull(current?.id) + sounds.recent + sounds.favorites +
        listOf("Flat", "Metal", "Rock", "Balanced")).distinct().mapNotNull(sounds::find).take(10)
    val gutter = LocalSpacing.current.gutter
    Row(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
        Text(current?.name ?: "Curva manual", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(open) { Text("Galeria de presets") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        picks.forEach { preset ->
            FilterChip(preset == current, { model.save { choosePreset(preset) } }, { Text(preset.name) })
        }
    }
    if (!audio.equalizer) AudioNote("A escolha será ouvida ao ligar o equalizador.")
}

private enum class Shelf(val label: String) {
    ALL("Todos"), GENRES("Gêneros"), SOUND("Sonoridade"), SAVED("Meus presets"),
    STARS("Favoritos"), RECENT("Recentes")
}

@Composable
private fun SmallCurve(curve: EqCurve) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(68.dp, 42.dp).background(color.copy(.08f), MaterialTheme.shapes.small).padding(6.dp)) {
        drawLine(color.copy(.25f), Offset(0f, center.y), Offset(size.width, center.y))
        val path = Path()
        bandHz.forEachIndexed { i, hz ->
            val x = size.width * i / bandHz.lastIndex
            val y = center.y - curve.level(hz) * size.height / 26f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(1.8.dp.toPx()))
    }
}

private data class Draft(val id: String?, val name: String, val curve: EqCurve)

@Composable
internal fun PresetGallery(model: MusicViewModel, audio: EchoSettings, library: SoundLibrary, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gutter = LocalSpacing.current.gutter
    val current = library.selected(audio)
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableStateOf(Shelf.ALL) }
    var edit by remember { mutableStateOf<Draft?>(null) }
    var deleting by remember { mutableStateOf<SoundPreset?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = exporting
        exporting = null
        if (uri != null && json != null) scope.launch {
            notice = try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(json.toByteArray()) }
                }
                "Curva exportada."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { "Não foi possível gravar o arquivo." }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val curve = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { EqCurve.read(it) }
                }
                edit = Draft(null, "Importado", curve)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Arquivo ilegível ou incompatível. Use JSON do Astraly, versão 1, até 16 KiB." }
        }
    }
    val presets = remember(shelf, query, library) {
        val list = when (shelf) {
            Shelf.ALL -> library.custom + stockPresets
            Shelf.GENRES -> stockPresets.filter { it.genre }
            Shelf.SOUND -> stockPresets.filterNot { it.genre }
            Shelf.SAVED -> library.custom
            Shelf.STARS -> library.favorites.mapNotNull(library::find)
            Shelf.RECENT -> library.recent.mapNotNull(library::find)
        }
        list.filter { it.name.contains(query.trim(), true) || it.description.contains(query.trim(), true) }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            GalleryHeading("Presets", back)
            AudioNote("Selecionado · ${current?.name ?: "Curva manual"}" +
                if (audio.equalizer) "" else " · equalizador desligado")
            AudioNote("Curvas estimadas dos presets antes da adaptação à saída.")
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = gutter),
                singleLine = true, label = { Text("Pesquisar presets") }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Shelf.entries.forEach { filter ->
                    FilterChip(shelf == filter, { shelf = filter }, { Text(filter.label) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = gutter)) {
                TextButton({ edit = Draft(null, "", audio.curve) }) { Text("Salvar ajuste atual") }
                TextButton({ importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                    Text("Importar JSON")
                }
            }
            notice?.let { AudioNote(it) }
            if (presets.isEmpty()) AudioNote("Nenhum preset nesta seleção.")
        }
        items(presets, key = { it.id }) { preset ->
            val custom = preset in library.custom
            val favorite = preset.id in library.favorites
            val active = current == preset
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().background(if (active) MaterialTheme.colorScheme.primaryContainer
                else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { model.save { choosePreset(preset) } }.padding(start = gutter, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                SmallCurve(preset.curve)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(preset.name, style = MaterialTheme.typography.titleSmall,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(preset.description, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ model.save { editSounds {
                    copy(favorites = if (preset.id in favorites) favorites - preset.id else favorites + preset.id)
                } } }) {
                    Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (favorite) "Remover dos favoritos" else "Favoritar",
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Opções de ${preset.name}") }
                    DropdownMenu(menu, { menu = false }) {
                        if (custom) DropdownMenuItem({ Text("Editar ou renomear") }, {
                            menu = false
                            edit = Draft(preset.id, preset.name, preset.curve)
                        })
                        DropdownMenuItem({ Text("Duplicar") }, {
                            menu = false
                            edit = Draft(null, preset.name.take(48) + " · cópia", preset.curve)
                        })
                        DropdownMenuItem({ Text("Exportar JSON") }, {
                            menu = false
                            exporting = preset.curve.export()
                            export.launch("Astraly-preset.json")
                        })
                        if (custom) DropdownMenuItem({ Text("Excluir") }, { menu = false; deleting = preset })
                    }
                }
            }
        }
    }
    edit?.let { draft ->
        var name by remember { mutableStateOf(draft.name) }
        var curve by remember { mutableStateOf(draft.curve) }
        val duplicate = (stockPresets + library.custom).any { it.id != draft.id && it.name.equals(name.trim(), true) }
        GlassDialog({ edit = null }, { Text(if (draft.id == null) "Criar preset" else "Editar preset") }, {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NameField(name, duplicate) { name = it }
                AudioNote("Pontos da curva salva. O som será adaptado à saída ao aplicar o preset.")
                CurveEditor(curve, curve.frequencies) { curve = it(curve) }
            }
        }, {
            TextButton({
                val saved = SoundPreset(draft.id ?: UUID.randomUUID().toString(), name.trim(), curve)
                model.save {
                    editSounds { copy(custom = listOf(saved) + custom.filterNot { it.id == saved.id }) }
                    if (current?.id == saved.id) choosePreset(saved)
                }
                edit = null
                query = ""
                shelf = Shelf.SAVED
            }, enabled = name.isNotBlank() && !duplicate) { Text("Salvar") }
        }, { TextButton({ edit = null }) { Text("Cancelar") } })
    }
    deleting?.let { target ->
        GlassDialog({ deleting = null }, { Text("Excluir preset?") },
            { Text("Excluir ${target.name}? Os perfis mantêm a curva salva.") },
            { TextButton({ model.save { editSounds { remove(target.id) } }; deleting = null }) { Text("Excluir") } },
            { TextButton({ deleting = null }) { Text("Cancelar") } })
    }
}

@Composable
private fun NameField(name: String, duplicate: Boolean, change: (String) -> Unit) {
    OutlinedTextField(name, { change(it.take(60)) }, singleLine = true, isError = duplicate,
        label = { Text(if (duplicate) "Nome já usado" else "Nome") })
}

@Composable
private fun GalleryHeading(title: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Áudio e efeitos") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
internal fun SoundProfiles(model: MusicViewModel, audio: EchoSettings, library: SoundLibrary, back: () -> Unit) {
    val output by model.outputRoute.collectAsStateWithLifecycle()
    val active = library.active(output)
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SoundProfile?>(null) }
    val gutter = LocalSpacing.current.gutter
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        GalleryHeading("Perfis de áudio", back)
        AudioNote("Cada perfil guarda a curva, os ganhos, a normalização e as transições. Aplicar manualmente desliga a troca automática.")
        TextButton({ naming = true }, Modifier.padding(horizontal = gutter)) { Text("Salvar configuração atual") }
        if (library.profiles.isEmpty()) AudioNote("Salve um perfil para associá-lo a uma saída.")
        library.profiles.forEach { profile ->
            val sound = profile.audio
            val preset = library.selected(sound)?.name ?: "Curva manual"
            val summary = listOfNotNull(
                if (sound.equalizer) preset else "EQ desligado",
                if (sound.normalize) sound.mode.label else null,
                "Crossfade ${sound.seconds} s".takeIf { sound.crossfade }, "Gapless".takeIf { sound.gapless }
            ).joinToString(" · ")
            Setting(Icons.Rounded.GraphicEq, profile.name, summary,
                Modifier.clickable { model.save { manualAudio(sound) } }) {
                IconButton({ deleting = profile }) { Icon(Icons.Rounded.Delete, "Excluir ${profile.name}") }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            Toggle(Icons.Rounded.Headphones, "Troca automática", "Usar o perfil associado à saída de mídia.",
                library.automatic) { enabled -> model.save { editSounds { copy(automatic = enabled) } } }
            if (library.automatic) {
                AudioNote(active?.let { "${output?.label} · ${it.name}. Alterações são salvas neste perfil." }
                    ?: "Sem saída associada ou rota indefinida. Ajustes manuais em uso.")
                SoundRoute.entries.forEach { type ->
                    val choices = listOf(null) + library.profiles
                    SettingsSection(type.label)
                    Choices(choices, library.profiles.find { it.id == library.assignments[type.name] },
                        { it?.name ?: "Manual" }) { selected ->
                        model.save { editSounds {
                            copy(assignments = if (selected == null) assignments - type.name
                                else assignments + (type.name to selected.id))
                        } }
                    }
                }
            }
        } else AudioNote("A identificação automática de saídas requer Android 13 ou superior. Use os perfis manualmente.")
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        val duplicate = library.profiles.any { it.name.equals(name.trim(), true) }
        GlassDialog({ naming = false }, { Text("Salvar perfil") }, { NameField(name, duplicate) { name = it } },
            { TextButton({
                model.save { editSounds { copy(profiles = profiles + SoundProfile(name.trim(), audio)) } }
                naming = false
            }, enabled = name.isNotBlank() && !duplicate) { Text("Salvar") } },
            { TextButton({ naming = false }) { Text("Cancelar") } })
    }
    deleting?.let { profile ->
        GlassDialog({ deleting = null }, { Text("Excluir ${profile.name}?") }, { Text("As associações deste perfil serão removidas.") },
            { TextButton({
                model.save { editSounds { copy(profiles = profiles - profile, assignments = assignments.filterValues { it != profile.id }) } }
                deleting = null
            }) { Text("Excluir") } },
            { TextButton({ deleting = null }) { Text("Cancelar") } })
    }
}
