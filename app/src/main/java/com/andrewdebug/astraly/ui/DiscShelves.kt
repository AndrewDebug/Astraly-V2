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

import androidx.compose.ui.platform.LocalConfiguration
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Strip(content: @Composable RowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalArrangement=Arrangement.spacedBy(2.dp)) { content() }
}

@Composable
internal fun StoreCounter(desk: DiscoveryDesk, gutter: Dp) {
    val find = LocalVersions.current
    val records = desk.chapters.firstOrNull { it.id == "albums" }?.entries.orEmpty()
    val year = java.time.Year.now().value
    Column(Modifier.padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Outras descobertas", style = MaterialTheme.typography.titleMedium)
        Strip {
            if (records.isNotEmpty()) Button({ records.random().open() }) { Text("Álbum surpresa") }
            listOf("Lançamentos" to "álbuns lançamentos $year", "Edições" to "deluxe edition album",
                "Ao vivo" to "live concert album", "Jazz" to "jazz albums", "Rock" to "classic rock album",
                "Anos 80" to "1980s albums", "Anos 90" to "1990s albums", "Séries de shows" to "unplugged album")
                .forEach { (label, query) ->
                    OutlinedButton({ find(query) }) { Text("Buscar · $label") }
                }
        }
    }
}

internal val shelfViews = listOf("Estante", "Lombadas", "Miniaturas", "Capas", "Cover Flow", "Lista compacta")
internal val shelfGroups = listOf("Data de adição", "Artista", "Gênero", "Década", "Ano", "Formato", "Favoritos", "Edição física")

private fun DiscRecord.section(vault: DiscVault, group: Int): String {
    val edition = vault.edition(key)
    val date = edition?.pressing?.year?.takeIf { it.isNotBlank() } ?: year
    return when (group) {
        1 -> artist
        2 -> edition?.archive?.genres?.firstOrNull().orEmpty()
        3 -> date.take(4).toIntOrNull()?.let { "Anos ${it / 10 * 10}" }.orEmpty()
        4 -> date
        5 -> if (print != null) "CD virtual" else edition?.pressing?.format.orEmpty()
        7 -> when {
            key in vault.personal -> "Personalizada"
            print != null -> "CD virtual"
            edition == null -> "Sem edição identificada"
            else -> edition.pressing.description.ifBlank { edition.pressing.name }
        }
        else -> if (added == 0L) "Da biblioteca" else "Adicionados à estante"
    }.ifBlank { "Sem informação" }
}

@Composable
internal fun DiscShelves(desk: DiscDesk, shelf: List<DiscRecord>, vault: DiscVault) {
    val recipe = LocalDesign.current.disc
    var group by rememberSaveable(recipe.group) { mutableIntStateOf(recipe.group) }
    var rack by rememberSaveable(recipe.rack) { mutableIntStateOf(recipe.rack) }
    var query by rememberSaveable { mutableStateOf("") }
    var tools by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(0) }
    var custom by rememberSaveable { mutableStateOf<String?>(null) }
    val library by desk.model.library.collectAsStateWithLifecycle()
    val rows = remember(shelf, vault, query, group, filter, custom, library.favorites) {
        val names = vault.groups[custom].orEmpty().toSet()
        val likes = library.favorites.mapTo(hashSetOf()) { it.id }
        val available = shelf.filter { item ->
            (if (custom != null) item.key in names else when (filter) {
                1 -> item.key in vault.stars || item.songs.any { it.id in likes }
                2 -> item.key in vault.wishes
                3 -> item.print != null
                4 -> item.key in vault.selections || !vault.pressings[item.key].isNullOrEmpty()
                else -> true
            }) && (item.title.contains(query, true) || item.artist.contains(query, true) ||
                vault.edition(item.key)?.pressing?.description?.contains(query, true) == true ||
                item.songs.any { it.title.contains(query, true) })
        }
        when(group) {
            0 -> available.sortedByDescending { it.added }.groupBy { it.section(vault,group) }
            6 -> available.groupBy {
                if(it.key in vault.stars || it.songs.any { song -> song.id in likes }) "Favoritos" else "Outros discos"
            }.toSortedMap()
            else -> available.groupBy { it.section(vault, group) }.toSortedMap()
        }
    }
    val n = (LocalConfiguration.current.screenWidthDp / if (rack == 2) 110 else 160).coerceIn(2, 6)
    val flow by rememberFlowStyle()
    val list = rememberLazyListState()
    LaunchedEffect(filter, custom, rack, group, query) { list.scrollToItem(0) }
    LazyColumn(state = list, contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                AlbumLine("${shelf.size} discos   ·   ${custom ?: shelfGroups[group]}",tools) { tools = !tools }
                Strip {
                    shelfViews.forEachIndexed { i,label ->
                        FilterChip(rack==i,{ rack=i },{ Text(label) })
                    }
                }
                if (tools) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Artista, disco, edição ou faixa") })
                Strip {
                    listOf("Todos", "Favoritos", "Desejos", "Meus CDs", "Edições").forEachIndexed { i, s ->
                        FilterChip(custom == null && i == filter, { custom = null; filter = i }, { Text(s) })
                    }
                    vault.groups.keys.forEach { name ->
                        FilterChip(custom == name, { custom = name }, { Text("• $name") })
                    }
                }
                Strip {
                    shelfGroups.forEachIndexed { i, s ->
                        FilterChip(group == i, { group = i }, { Text(s) })
                    }
                }
                Strip {
                    if (rows.isNotEmpty()) FilledTonalButton({
                        desk.go(DiscPage.BOX, rows.values.flatten().random())
                    }) { Text("Mystery Disc") }
                    TextButton({ desk.go(DiscPage.PASSPORT, null) }) { Text("Disc Passport") }
                }
                }
                if (!tools && (query.isNotBlank() || custom != null || filter != 0)) TextButton({ query = ""; custom = null; filter = 0 }) { Text("Mostrar coleção completa") }
                if (filter == 2 && custom == null) vault.wanted.values.filter {
                    it.name.contains(query, true) || it.description.contains(query, true)
                }.forEach { WishEntry(desk, it) }
                if (rows.isEmpty()) {
                    Text(if (shelf.isEmpty()) "Abra um álbum na loja ou crie um CD com suas músicas."
                        else "Nenhum disco neste recorte. Use o estojo para marcar ou agrupar discos.")
                    DiscLinks()
                }
            }
        }
        rows.forEach { (section, entries) ->
            item { Text(section, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            if (rack == 4) item(key="flow:"+section) {
                var selected by rememberSaveable(section) { mutableStateOf("") }
                val index=remember(selected,entries) { entries.indexOfFirst { it.key==selected }.coerceAtLeast(0) }
                val current=entries[index]
                FlowStage(entries,vault,flow,index,{ selected=entries[it].key },{ desk.go(DiscPage.BOX,it) },
                    Modifier.fillMaxWidth().heightIn(max=360.dp).aspectRatio(1.42f))
                TextButton({ desk.go(DiscPage.BOX,current) },Modifier.fillMaxWidth()) {
                    Text(current.title+" · "+current.artist+"   ›",maxLines=2,overflow=TextOverflow.Ellipsis)
                }
            } else if (rack == 5) items(entries, key = { it.key }) { record ->
                Row(Modifier.fillMaxWidth().clickable { desk.go(DiscPage.BOX,record) }.heightIn(min=56.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(46.dp)) { FlowSleeve(record,vault,false) }
                    Column(Modifier.weight(1f)) {
                        Text(record.title,style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                        val press=vault.edition(record.key)?.pressing
                        Text(listOf(record.artist,press?.year ?: record.year,press?.format.orEmpty()).filter(String::isNotBlank).joinToString(" · "),
                            color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.ChevronRight,"Abrir estojo")
                }
            } else if (rack == 1) items(entries, key = { it.key }) { record ->
                PrintedSpine(record,vault) { desk.go(DiscPage.BOX, record) }
            } else items(entries.chunked(n), key = { it.first().key }) { groupRow ->
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (record in groupRow) Column(Modifier.weight(1f).clickable { desk.go(DiscPage.BOX, record) }) {
                            val chosen = vault.edition(record.key)
                            Box(Modifier.fillMaxWidth().aspectRatio(.97f), Alignment.BottomCenter) {
                                if(rack==3) FlowSleeve(record,vault,false) else Sleeve(record, chosen, Modifier.fillMaxWidth()
                                    .graphicsLayer { rotationY = -6f; cameraDistance = 15f * density })
                            }
                            Text(record.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(record.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(chosen?.pressing?.format ?: record.subtitle, color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall)
                        }
                        repeat(n - groupRow.size) { Spacer(Modifier.weight(1f)) }
                    }
                    if(rack!=3) Spacer(Modifier.padding(top = 7.dp).fillMaxWidth().height(7.dp).background(Brush.verticalGradient(
                        listOf(Color(0xff514F4C), Color(0xff212120), Color.Black))))
                }
            }
        }
    }
}

@Composable
internal fun PrintedSpine(record: DiscRecord, vault:DiscVault?=null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(
        Brush.verticalGradient(listOf(Color(0xff959590), Color(0xff363633), Color(0xff171716), Color.Black)))
        .clickable(onClick = click).padding(5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if(vault!=null) Box(Modifier.size(42.dp)) { FlowSleeve(record,vault,false) }
        else Cover(record.cover, Modifier.size(42.dp), record.coverTrack, RectangleShape)
        Text(record.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
        Text(record.artist, Modifier.weight(.62f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = Color(0xffD6D4CF), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun CollectionActions(desk: DiscDesk, record: DiscRecord, vault: DiscVault) {
    val id = record.key
    val model = desk.model
    val print = record.print
    var delete by remember { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf("") }
    val open = LocalCatalog.current
    val search = LocalVersions.current
    Strip {
        if (print == null && id !in vault.records) Button({ model.collectDisc { keep(record) } }) { Text("Guardar") }
        FilterChip(id in vault.stars, { model.collectDisc {
            keep(record).copy(stars = if (id in stars) stars - id else stars + id)
        } }, { Text("Favorito") })
        FilterChip(id in vault.wishes, { model.collectDisc {
            keep(record).copy(wishes = if (id in wishes) wishes - id else wishes + id)
        } }, { Text("Lista de desejos") })
        FilledTonalButton({ model.collectDisc { load(record) }; desk.go(DiscPage.CHANGER, null) },
            enabled = id !in vault.slots && vault.slots.size < 5 && record.songs.isNotEmpty()) { Text("Carregar no Changer") }
        TextButton({ desk.go(DiscPage.PASSPORT, record) }) { Text("Passaporte") }
        if (id in vault.records || print != null) TextButton({ delete = true }) { Text("Retirar da estante") }
    }
    if (!record.ordered && print == null) TextButton({
        val album = record.route
        if (album == null) search("${record.artist} ${record.title}")
        else open(CatalogRoute(album, record.title, true, record.cover, record.artist))
    }) { Text("Consultar álbum completo no catálogo") }
    if (print != null) Strip {
        TextButton({ desk.burn(record) }) { Text("Editar CD") }
        TextButton({ desk.burn(record, true) }) { Text("Duplicar") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(group, { group = it.take(48) }, Modifier.weight(1f), singleLine = true,
            label = { Text("Nova coleção") })
        TextButton({
            val name = group.trim()
            model.collectDisc { keep(record).copy(groups = groups + (name to (groups[name].orEmpty() + id).distinct())) }
            group = ""
        }, enabled = group.isNotBlank()) { Text("Incluir") }
    }
    Strip {
        vault.groups.forEach { (name, members) ->
            FilterChip(id in members, {
                model.collectDisc {
                    val old = groups[name].orEmpty()
                    val next = if (id in old) old - id else old + id
                    keep(record).copy(groups = if (next.isEmpty()) groups - name else groups + (name to next))
                }
            }, { Text(name) })
        }
    }
    if (delete) AlertDialog(onDismissRequest = { delete = false }, title = { Text("Retirar da estante?") },
        text = { Text("Remove o registro virtual, suas marcações e a arte pessoal. As playlists e músicas permanecem na biblioteca.") },
        confirmButton = { TextButton({
            if (print != null) model.save { detachDisc(record.title, print.id) }
            model.collectDisc { remove(id) }
            desk.go(DiscPage.SHELF, null)
        }) { Text("Retirar") } }, dismissButton = { TextButton({ delete = false }) { Text("Cancelar") } })
}

@Composable
internal fun Passport(desk: DiscDesk, shelf: List<DiscRecord>, single: DiscRecord?) {
    val albums = if (single != null) listOf(single) else shelf
    val ids = remember(albums) { albums.flatMap { it.songs }.map { it.id }.distinct() }
    val revision by desk.model.historyRevision.collectAsStateWithLifecycle()
    var visits by remember { mutableStateOf<Map<String, DiscVisit>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(ids, revision) {
        try { visits = desk.model.passport(ids) }
        catch (_: java.io.IOException) { failed = true }
    }
    val rows = visits
    val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("${albums.size} itens  ·  ${ids.size} faixas distintas")
            Text("${albums.count { it.ordered }} álbuns completos  ·  ${albums.count { it.print != null }} CDs pessoais")
            val vault by desk.model.vault.collectAsStateWithLifecycle()
            val count = albums.sumOf { vault.pressings[it.key].orEmpty().size }
            Text("$count edições catalogadas")
            if (rows != null) Text("${rows.values.sumOf { it.count }} reproduções de faixas", style = MaterialTheme.typography.titleLarge)
            else if (failed) Text("Histórico indisponível.") else LinearProgressIndicator()
            Text("Primeira e última audições identificadas no histórico disponível. Uma faixa pode integrar mais de uma seleção.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (rows != null) items(albums, key = { it.key }) { item ->
            val data = item.songs.mapNotNull { rows[it.id] }
            val first = data.mapNotNull { it.first }.minOrNull()
            val last = data.mapNotNull { it.last }.maxOrNull()
            PrintedSpine(item) { desk.go(DiscPage.BOX, item) }
            Text("${data.sumOf { it.count }} reproduções  ·  ${data.size}/${item.songs.size} faixas")
            if (first != null && last != null) Text("Primeira · ${fmt.format(Date(first))}    Última · ${fmt.format(Date(last))}",
                style = MaterialTheme.typography.labelMedium)
            if (data.any { it.undated }) Text("Inclui registros sem data.")
        }
    }
}
