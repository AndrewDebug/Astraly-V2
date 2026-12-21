package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.launch

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.util.UUID
import kotlinx.coroutines.CancellationException

@Composable
internal fun DiscBurn(desk: DiscDesk, source: DiscRecord?) {
    val model = desk.model
    val library by model.library.collectAsStateWithLifecycle()
    val original = source?.print?.takeUnless { desk.duplicate }
    val id = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    val editing = if (original != null) source?.title else null
    var title by rememberSaveable { mutableStateOf(when {
        source == null -> ""
        editing != null -> editing
        else -> "${source.title} · CD"
    }) }
    var note by rememberSaveable { mutableStateOf(source?.note.orEmpty()) }
    var caption by rememberSaveable { mutableStateOf(source?.print?.inscription.orEmpty()) }
    var finish by rememberSaveable { mutableIntStateOf(source?.print?.finish ?: 0) }
    var cover by rememberSaveable { mutableStateOf(source?.cover) }
    var print by rememberSaveable { mutableStateOf(source?.print?.image) }
    var forDisc by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val tracks = remember { mutableStateListOf<Track>().apply { addAll(source?.songs.orEmpty().distinctBy { it.id }) } }
    val context = LocalContext.current
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (forDisc) print = uri.toString() else cover = uri.toString()
            } catch (_: SecurityException) { message = "Escolha uma imagem com acesso permanente." }
        }
    }
    val label = DiscPrint(id, caption.trim(), finish, print, original?.created ?: 0L)
    val draft = DiscRecord("cd:$id", title.trim(), caption.ifBlank { "Coletânea pessoal" }, cover ?: tracks.firstOrNull()?.cover,
        tracks.toList(), print = label, note = note.trim())
    val active by model.playback.state.collectAsStateWithLifecycle()
    val available = remember(library, query, draft.songs, active.current) {
        val chosen = draft.songs.mapTo(hashSetOf()) { it.id }
        (listOfNotNull(active.current) + library.favorites + library.downloads + library.playlists.values.flatten() + library.history)
            .distinctBy { it.id }.filter { it.id !in chosen && (it.title.contains(query, true) || it.artist.contains(query, true)) }
    }
    val scope = rememberCoroutineScope()
    val tick = mechanicalClick()
    val burn = remember { Animatable(0f) }
    val duration = discTime(1550)
    val list = rememberLazyListState()
    LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().height(168.dp), Alignment.Center) {
                    Sleeve(draft, null, Modifier.width(152.dp).offset(x = (-51).dp))
                    Box(Modifier.size(150.dp).offset(x = 53.dp)) {
                        Optical(draft, null, Modifier.fillMaxSize(), busy)
                        if (busy) Canvas(Modifier.fillMaxSize()) {
                            val spot = center + Offset(size.width * (.13f + burn.value * .34f), 0f)
                            drawCircle(Color.Red.copy(.25f), 10.dp.toPx(), spot)
                            drawCircle(Color.White, 2.dp.toPx(), spot)
                            drawArc(Color(0xffA5F1E3), -90f, burn.value * 360f, false, style = Stroke(3.dp.toPx()))
                        }
                    }
                }
                Text("${tracks.size} faixas  /  CD virtual", style = MaterialTheme.typography.titleLarge)
                if (tracks.isNotEmpty() && tracks.all { it.durationMs > 0L }) {
                    Text("Duração da coletânea  ·  ${time(tracks.sumOf { it.durationMs })}")
                }
                Text(if (editing != null) "Ao salvar, a playlist $editing será atualizada." else
                    "Crie uma playlist na estante sem copiar arquivos de áudio.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(title, { title = it.take(96) }, Modifier.fillMaxWidth(), label = { Text("Nome do CD") }, singleLine = true)
                OutlinedTextField(caption, { caption = it.take(96) }, Modifier.fillMaxWidth(), label = { Text("Inscrição") })
                OutlinedTextField(note, { note = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Texto do encarte") })
                Strip {
                    TextButton({ forDisc = false; opener.launch(arrayOf("image/*")) }) { Text("Capa") }
                    TextButton({ forDisc = true; opener.launch(arrayOf("image/*")) }) { Text("Arte do disco") }
                    TextButton({ cover = null; print = null }) { Text("Usar capa da faixa") }
                }
                Strip {
                    listOf("Prata", "Ouro", "Dicroico").forEachIndexed { i, name ->
                        FilterChip(finish == i, { finish = i }, { Text(name) })
                    }
                }
                if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                Button({
                    val created = original?.created ?: System.currentTimeMillis()
                    val snapshot = draft.copy(print = label.copy(created = created), added = created)
                    busy = true
                    tick()
                    scope.launch {
                        try {
                            if (model.pressDisc(editing, original, snapshot)) {
                                list.scrollToItem(0)
                                burn.animateTo(1f, tween(duration, easing = LinearEasing))
                                desk.visitAfterBurn(snapshot)
                            } else message = "Nome ocupado ou playlist modificada. Confira os dados."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { message = "Não foi possível salvar o CD." }
                        finally { busy = false }
                    }
                }, enabled = !busy && title.isNotBlank() && tracks.isNotEmpty()) {
                    Text(if (busy) "Finalizando…" else if (editing == null) "Gravar CD virtual" else "Salvar edição")
                }
                Text("Ordem da coletânea", style = MaterialTheme.typography.titleMedium)
            }
        }
        itemsIndexed(tracks, key = { _, t -> "side-${t.id}" }) { i, track ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}   ${track.title}", Modifier.weight(1f))
                IconButton({ tracks.add(i - 1, tracks.removeAt(i)) }, enabled = !busy && i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir") }
                IconButton({ tracks.add(i + 1, tracks.removeAt(i)) }, enabled = !busy && i < tracks.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Descer") }
                IconButton({ tracks.remove(track) }, enabled = !busy) { Icon(Icons.Rounded.Remove, "Retirar") }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Adicionar da biblioteca") }, singleLine = true)
            if (available.isEmpty()) Text("Use uma playlist da biblioteca ou adicione músicas aos favoritos.")
        }
        items(available, key = { "pool-${it.id}" }) { song ->
            Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { tracks.add(song) }.padding(vertical = 6.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Cover(song, Modifier.size(42.dp))
                Text("${song.title}  ·  ${song.artist}", Modifier.weight(1f))
                Icon(Icons.Rounded.Add, "Adicionar")
            }
        }
    }
}

@Composable
internal fun DiscChanger(desk: DiscDesk, shelf: List<DiscRecord>, vault: DiscVault, state: PlaybackState) {
    val model = desk.model
    val bank = remember(shelf) { shelf.associateBy { it.key } }
    val tick = mechanicalClick()
    val selected = desk.mounted?.key?.takeIf { id -> bank[id]?.songs?.any { it.id == state.current?.id } == true }
    var name by rememberSaveable { mutableStateOf("") }
    val duration = discTime(480)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth().height(104.dp), Arrangement.SpaceEvenly, Alignment.Bottom) {
                repeat(5) { i ->
                    val id = vault.slots.getOrNull(i)
                    val record = bank[id]
                    val raised = animateFloatAsState(if (id == selected && id != null) 1f else 0f, tween(duration), label = "Carro")
                    Box(Modifier.weight(1f).padding(4.dp).aspectRatio(.88f).graphicsLayer {
                        translationY = -raised.value * 18.dp.toPx()
                        rotationY = (1f - raised.value) * 38f
                        cameraDistance = 14 * density
                    }.background(Color.Black, RoundedCornerShape(3.dp)), Alignment.Center) {
                        if (record == null) Text("0${i+1}", color = Color.Gray)
                        else Sleeve(record, vault.edition(record.key), Modifier.fillMaxWidth().clickable { tick(); desk.play(record, journey = true) })
                    }
                }
            }
            Text("Toque em uma posição para tocar em ordem. Restaurar um conjunto mantém a música atual.",
                style = MaterialTheme.typography.bodySmall)
        }
        itemsIndexed(vault.slots, key = { _, id -> id }) { i, id ->
            val record = bank[id]
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ if (record != null) { tick(); desk.play(record, journey = true) } }, Modifier.weight(1f),
                    enabled = record?.songs?.isNotEmpty() == true) {
                    Text("${i+1}  /  ${record?.title ?: "Indisponível"}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ model.collectDisc {
                    val j = slots.indexOf(id)
                    if (j < 1) this else copy(slots = slots.toMutableList().apply { add(j - 1, removeAt(j)) })
                } }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, "Subir") }
                IconButton({ model.collectDisc { copy(slots = slots - id) } }) { Icon(Icons.Rounded.Eject, "Descarregar") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { name = it.take(48) }, Modifier.weight(1f), singleLine = true, label = { Text("Conjunto") })
                TextButton({
                    val title = name.trim()
                    model.collectDisc { copy(sets = sets + (title to slots)) }
                    name = ""
                }, enabled = name.isNotBlank() && vault.slots.isNotEmpty()) {
                    Text(if (name.trim() in vault.sets) "Atualizar" else "Salvar")
                }
            }
        }
        items(vault.sets.keys.toList()) { title ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ tick(); model.collectDisc { copy(slots = sets[title].orEmpty().take(5)) } },
                    Modifier.weight(1f)) { Text("Restaurar · $title") }
                IconButton({ model.collectDisc { copy(sets = sets - title) } }) { Icon(Icons.Rounded.Delete, "Excluir conjunto") }
            }
        }
        if (vault.slots.size < 5) {
            item { Text("Carregar da estante  ·  ${vault.slots.size}/5") }
            items(shelf.filter { it.key !in vault.slots && it.songs.isNotEmpty() }) { item ->
                PrintedSpine(item) { tick(); model.collectDisc { load(item) } }
            }
        }
    }
}
