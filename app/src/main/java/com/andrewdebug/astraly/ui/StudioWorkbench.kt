package com.andrewdebug.astraly.ui

import android.os.Build
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.ui.Identity.*

@Composable
internal fun StudioWorkbench(
    ui: Identity, tool: StudioTool, select: (StudioTool) -> Unit, shelf: StudioShelf,
    update: (StudioShelf) -> Unit, restore: () -> Unit, active: Boolean, hasTrack: Boolean, preview: (Sample) -> Unit
) {
    val c = MaterialTheme.colorScheme
    val tools = remember(ui) { StudioTool.entries.filter { (it != StudioTool.GLASS || ui == NEBULA) && (it != StudioTool.DISC || ui == DISC) } }
    val design = shelf.design
    val change: (StudioDesign) -> Unit = { update(shelf.copy(design = it)) }
    Column(Modifier.fillMaxSize()) {
        val tabs = rememberLazyListState()
        val animate = LocalMotion.current == Motion.NORMAL
        LaunchedEffect(tool) {
            val target = tools.indexOf(tool)
            if (animate) tabs.animateScrollToItem(target) else tabs.scrollToItem(target)
        }
        LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = tabs, contentPadding = PaddingValues(horizontal = 10.dp)) {
            items(tools) { item ->
                val selected = item == tool
                Column(Modifier.selectable(selected, role = Role.Tab) {
                    select(item)
                    when (item) {
                        StudioTool.SOUND -> if (hasTrack) preview(Sample.PLAYER)
                        StudioTool.ART, StudioTool.LAYOUT -> preview(Sample.HOME)
                        else -> Unit
                    }
                }.heightIn(min = 48.dp).padding(horizontal = 9.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(item.label, color = if (selected) c.primary else c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.padding(top = 5.dp).size(22.dp, 2.dp).background(if (selected) c.primary else Color.Transparent))
                }
            }
        }
        HorizontalDivider(color = c.outlineVariant)
        key(tool) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(13.dp)) {
                if (!active) Note("Aplicar salva a edição de ${ui.title}. A interface em uso continua a mesma.")
                when (tool) {
                    StudioTool.PRINTS -> RecipeCollection(ui, shelf, update)
                    StudioTool.ART -> ArtDesk(ui, design, change)
                    StudioTool.GLASS -> OpticsDesk(design, change)
                    StudioTool.DISC -> DiscArtDesk(design, change)
                    StudioTool.LAYOUT -> LayoutDesk(ui, design, change, preview)
                    StudioTool.SOUND -> {
                        if (!hasTrack) Note("O player e o miniplayer aparecem na prévia quando há uma faixa carregada.")
                        ScalePicker("Miniplayer", listOf("Original", "Recuado", "A seguir"), design.mini) {
                            change(design.copy(mini = it)); preview(Sample.HOME)
                        }
                        ScalePicker("Presença dos controles", listOf("Clássica", "Discreta", "Marcante"), design.transport) {
                            change(design.copy(transport = it)); if (hasTrack) preview(Sample.PLAYER)
                        }
                        ScalePicker("Progresso", listOf("Da interface", "Linha", "Onda", "Segmentos"), design.scale) {
                            change(design.copy(scale = it)); if (hasTrack) preview(Sample.PLAYER)
                        }
                        ScalePicker("Leitura das letras", listOf("De Aparência", "À esquerda", "Em destaque"), design.verse) {
                            change(design.copy(verse = it))
                        }
                        val style = design.applyTo(LocalFoundation.current, ui == NEBULA).lyrics
                        Text("Your music, your universe.", Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            fontSize = style.size.sp, lineHeight = (style.size * 1.18f).sp,
                            textAlign = if (style.centered) TextAlign.Center else TextAlign.Start,
                            fontWeight = FontWeight.Bold, color = c.primary)
                        Note("A leitura à esquerda reduz o corpo em 3 sp. Em destaque centraliza e amplia em 4 sp. A sincronização continua intacta.")
                    }
                    StudioTool.TYPE -> {
                        ScalePicker("Família tipográfica", listOf("Original", "Serifada", "Sem serifa", "Mono"), design.typography) {
                            change(design.copy(typography = it))
                        }
                        NebulaTheme(LocalFoundation.current) {
                            InterfaceTheme(ui, design) {
                                val colors = MaterialTheme.colorScheme
                                Column(Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.medium)
                                    .padding(16.dp)) {
                                    Text("Astraly", color = colors.onSurface, style = MaterialTheme.typography.headlineMedium)
                                    Text("Your music, your universe.", color = colors.primary, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                        ScalePicker("Movimento", listOf("De Aparência", "Reduzido", "Desligado"), design.movement) {
                            change(design.copy(movement = it))
                        }
                        ScalePicker("Resposta tátil", listOf("De Aparência", "Desligada"), if (design.silentTouch) 1 else 0) {
                            change(design.copy(silentTouch = it == 1))
                        }
                        Note("Os limites de movimento e vibração do sistema e de Aparência têm prioridade.")
                    }
                }
                HorizontalDivider(color = c.outlineVariant)
                TextButton(restore, enabled = design != StudioDesign()) {
                    Icon(Icons.Rounded.RestartAlt, null)
                    Text("Restaurar ${ui.title}", Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun Note(label: String) = Text(label, style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Caption(label: String) = Text(label, Modifier.semantics { heading() },
    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScalePicker(title: String, options: List<String>, index: Int, change: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column {
        Caption(title)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, label ->
                val selected = index == i
                Box(Modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton) { change(i) }
                    .padding(vertical = 4.dp).background(if (selected) c.primary else c.surfaceContainerHigh,
                        RoundedCornerShape(12.dp)).padding(horizontal = 13.dp, vertical = 9.dp), Alignment.Center) {
                    Text(label, color = if (selected) c.onPrimary else c.onSurface, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtDesk(ui: Identity, design: StudioDesign, change: (StudioDesign) -> Unit) {
    val art = ui.direction
    val colors = MaterialTheme.colorScheme
    var picker by rememberSaveable { mutableStateOf(false) }
    Caption("Tinta de destaque")
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
        val active = design.accent
        val fallback = LocalFoundation.current
        val original = if (ui == NEBULA) appearanceScheme(fallback).primary else ui.accent
        val tones = listOf<Int?>(null) + art.colors.drop(1) + listOfNotNull(active?.takeIf { it !in art.colors.drop(1) })
        tones.forEachIndexed { i, tone ->
            val selected = tone == active
            val ink = tone?.let { Color(it or 0xff000000.toInt()) } ?: original
            Box(Modifier.size(48.dp).selectable(selected, role = Role.RadioButton) { change(design.copy(accent = tone)) }
                .semantics { contentDescription = if (tone == null) "Cor original" else "Cor $i, %06X".format(tone) }
                .padding(3.dp).border(1.dp, if (selected) colors.onSurface else Color.Transparent, CircleShape)
                .padding(4.dp).background(ink, CircleShape), Alignment.Center) {
                if (selected) Icon(Icons.Rounded.Check, null, tint = if (ink.luminance() > .4f) Color.Black else Color.White)
                else if (tone == null) Icon(Icons.Rounded.RestartAlt, null, tint = if (ink.luminance() > .4f) Color.Black else Color.White)
            }
        }
        IconButton({ picker = true }) { Icon(Icons.Rounded.Palette, "Misturar uma cor") }
    }
    if (picker) ColorPicker(design.accent ?: art.colors.first(), { picker = false }) {
        change(design.copy(accent = it)); picker = false
    }
    // Small physical components are the ones used by the actual art directions.
    if (ui.group == InterfaceGroup.RETRO || ui == LUMEN) NebulaTheme(LocalFoundation.current) {
        InterfaceTheme(ui, design) {
            Box(Modifier.fillMaxWidth().height(132.dp), Alignment.Center) {
                when (ui) {
                    HIFI -> Box(Modifier.fillMaxSize().rack().padding(horizontal = 30.dp, vertical = 10.dp)) { AnalogMeter { null } }
                    CASSETTE -> Box(Modifier.widthIn(max = 220.dp)) {
                        TapeShell({ area -> AstralyStar(area.aspectRatio(1f)) }) { 0f }
                    }
                    PIXEL -> LcdPanel(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DotSymbol(Sprite.FACE); DotLabel("Astraly"); DotSymbol(Sprite.SOUND)
                        }
                        DotLabel("01 / ${art.layout.options[design.arrangement]} linhas", scale = 1.65.sp)
                    }
                    LUMEN -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Alignment.Center) {
                        Bloom(Modifier.size(108.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, petal()).padding(20.dp))
                    }
                    DISC -> Jewel(Modifier.width(131.dp)) { area -> PaperStock(area) }
                    VAPOR -> Spacer(Modifier.fillMaxSize().loggia(Room.ATRIUM))
                    else -> Unit
                }
            }
        }
    }
    fun label(axis: FinishSet) = axis.options
    ScalePicker(art.surface.title, label(art.surface), design.finish) { change(design.copy(finish = it)) }
    ScalePicker(art.detail.title, label(art.detail), design.detail) { change(design.copy(detail = it)) }
    ScalePicker(art.layout.title, label(art.layout), design.arrangement) { change(design.copy(arrangement = it)) }
    if (ui == NEBULA) Note("A atmosfera acompanha a capa quando o player usa fundo adaptativo.")
}

@Composable
private fun OpticsDesk(design: StudioDesign, change: (StudioDesign) -> Unit) {
    val capable = rememberLayerSupport()
    val glass = design.glass ?: LocalFoundation.current.glass
    val optics = design.optics
    val available = capable && Build.VERSION.SDK_INT >= 33
    Caption("Liquid Glass Studio")
    Note(when {
        !capable -> "Translucidez de baixo consumo. Desfoque e refração dependem do Android, da memória e da economia de bateria."
        !available -> "Desfoque do conteúdo disponível. A refração das bordas requer Android 13 ou superior."
        else -> "O vidro usa o conteúdo que passa por baixo da superfície. Arraste a imagem e observe a borda."
    })
    ScalePicker("Ponto de partida", GlassMode.entries.map { it.label }, GlassMode.entries.indexOf(glass.mode)) {
        change(design.copy(glass = Glass(GlassMode.entries[it])))
    }
    if (glass.mode == GlassMode.OFF) {
        TextButton({ change(design.copy(optics = Optics(), glass = null)) }) { Text("Usar o vidro de Aparência") }
        return
    }
    fun tune(value: Optics) = change(design.copy(optics = value))
    Adjust("Transparência", glass.transparency, 16..44, "", { change(design.copy(glass = glass.copy(transparency = it))) })
    if (capable) Adjust("Desfoque", glass.blur, 6..22, "", { change(design.copy(glass = glass.copy(blur = it))) })
    Adjust("Reflexos", optics.reflection, 0..100, "%", { tune(optics.copy(reflection = it)) })
    if (available) Adjust("Refração", optics.refraction, 0..100, "%", { tune(optics.copy(refraction = it)) })
    if (capable) Adjust("Profundidade", optics.depth, 0..100, "%", { tune(optics.copy(depth = it)) })
    if (appearanceScheme(LocalFoundation.current).background != Color.Black)
        Adjust("Tonalidade", optics.tint, 0..100, "%", { tune(optics.copy(tint = it)) })
    else Note("O AMOLED mantém a base preta sem tinta.")
    if (capable) Adjust("Cor do conteúdo", optics.chroma, 0..100, "%", { tune(optics.copy(chroma = it)) })
    TextButton({ change(design.copy(optics = Optics(), glass = null)) }) { Text("Usar o vidro de Aparência") }
}

private val chapterNames = mapOf("recent" to "Tocadas recentemente", "personal" to "Feito para você",
    "universe" to "Seu universo musical", "weekly" to "Descobertas da semana", "mixes" to "Seus mixes",
    "because" to "Porque você ouviu…", "brasil" to "Em alta no Brasil", "albums" to "Álbuns", "artists" to "Artistas")

@Composable
private fun LayoutDesk(ui: Identity, design: StudioDesign, change: (StudioDesign) -> Unit, preview: (Sample) -> Unit) {
    ScalePicker("Navegação", listOf("Original", "Topo", "Base"), design.navigation) {
        change(design.copy(navigation = it))
    }
    ScalePicker("Densidade", listOf("Natural", "Compacta", "Ampla"), design.density) {
        change(design.copy(density = it))
    }
    ScalePicker("Primeiro acesso da biblioteca", listOf("Original", "Baixadas", "Favoritas", "Playlists", "Histórico",
        "Álbuns", "Downloads"), design.firstLibrary + 1) {
        change(design.copy(firstLibrary = it - 1))
        preview(Sample.LIBRARY)
    }
    Caption("Sequência da Home")
    Note("As seções sem conteúdo aparecem quando disponíveis. O resumo semanal mantém seu lugar nas edições autorais.")
    val all = ui.homeOrder.filter { ui == NEBULA || it != "universe" }
    val order = design.chapters.filter { it in all } + all.filterNot { it in design.chapters }
    val c = MaterialTheme.colorScheme
    fun move(index: Int, delta: Int) {
        val sorted = order.toMutableList()
        sorted.add(index + delta, sorted.removeAt(index))
        change(design.copy(chapters = sorted))
        preview(Sample.HOME)
    }
    Column {
        order.forEachIndexed { index, id ->
            val name = chapterNames.getValue(id)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text((index + 1).toString().padStart(2, '0'), color = c.primary, style = MaterialTheme.typography.labelMedium)
                Text(name, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                IconButton({ move(index, -1) }, enabled = index > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir $name") }
                IconButton({ move(index, 1) }, enabled = index < order.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Descer $name") }
            }
            HorizontalDivider(color = c.outlineVariant)
        }
    }
}

@Composable
private fun DiscArtDesk(design: StudioDesign, change: (StudioDesign) -> Unit) {
    val d = design.disc
    fun set(value: DiscArt) = change(design.copy(disc = value))
    var tray by rememberSaveable { mutableStateOf(false) }
    var transport by rememberSaveable { mutableStateOf(false) }
    var proof by rememberSaveable { mutableStateOf(true) }
    ScalePicker("Examinar",listOf("Embalagem","Aparelho","Ambiente"),if (proof) 0 else if (transport) 1 else 2) {
        proof = it == 0; transport = it == 1
    }
    InterfaceTheme(Identity.DISC, design) {
        if (proof) NostalgiaProof()
        else Box(Modifier.fillMaxWidth().height(204.dp).clip(RoundedCornerShape(8.dp)), Alignment.Center) {
            ListeningSet(d.room, d.light, Modifier.fillMaxSize())
            if (transport) {
                val tick = mechanicalClick()
                TrayScene(DiscRecord("studio:proof","Astraly","Nostalgia",null,emptyList()), null, tray, !tray, Modifier.width(177.dp)) { tray = !tray; tick() }
            } else {
                if (d.exhibit != 1) Jewel(Modifier.width(128.dp).offset(x = if (d.exhibit == 0) (-26).dp else 0.dp),
                    geometry = caseForm(d.box)) { bounds ->
                    Box(bounds.background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                        StudioMark(Modifier.size(58.dp), MaterialTheme.colorScheme.primary)
                    }
                }
                if (d.exhibit != 2) Optical(null, null, Modifier.width(122.dp).offset(x = if (d.exhibit == 0) 44.dp else 0.dp))
            }
        }
    }
    ScalePicker("Representação",listOf("3D adaptativo","Leve"),d.rendering) { set(d.copy(rendering = it)) }
    ScalePicker("Iluminação do objeto",listOf("Janela","Tungstênio","Luar"),d.stage) { set(d.copy(stage=it)) }
    ScalePicker("Enquadramento",listOf("Natural","Amplo","Detalhe"),d.framing) { set(d.copy(framing=it)) }
    ScalePicker("Embalagem ilustrativa", listOf("Jewel", "DVD", "Slim", "Digipak", "Box"), d.box) {
        proof = true; set(d.copy(box = it))
    }
    Note("Gire o objeto com o dedo. A economia de energia reduz a resolução. Temperatura alta ou falha gráfica ativam a vista leve.")
    ScalePicker("Disc Care", listOf("Lacrado", "Manuseado", "Vintage"), d.wear) { set(d.copy(wear = it)) }
    ScalePicker("Acabamento", listOf("Cristal", "Fumê", "Jade"), design.finish) { change(design.copy(finish = it)) }
    ScalePicker("Disco", listOf("Prata", "Ouro", "Dicroico"), design.detail) { change(design.copy(detail = it)) }
    ScalePicker("Reflexos", listOf("Foscos", "Naturais", "Intensos"), d.glare) { set(d.copy(glare = it)) }
    ScalePicker("Sala", roomTitles, d.room) { set(d.copy(room = it)) }
    ScalePicker("Luz", listOf("Baixa", "Média", "Aberta"), d.light) { set(d.copy(light = it)) }
    ScalePicker("Exposição", listOf("Conjunto", "Disco", "Capa"), d.exhibit) { set(d.copy(exhibit = it)) }
    ScalePicker("Director’s Menu", directorTitles, d.director) { set(d.copy(director = it)) }
    ScalePicker("Leitor de CD", listOf("Grafite", "Acetinado", "Porcelana"), d.transport) { proof = false; transport = true; set(d.copy(transport = it)) }
    ScalePicker("Rotação visual · ${d.rpm} RPM", listOf("Suave", "Natural", "Rápida"), d.rotation) {
        tray = false; proof = false; transport = true; set(d.copy(rotation=it))
    }
    Note("A velocidade do disco é apenas visual. A economia reduz a frequência dos quadros. Movimento reduzido pausa o giro.")
    ScalePicker("Estante", listOf("Capas", "Lombadas", "Miniaturas"), d.rack) { set(d.copy(rack = it)) }
    ScalePicker("Organização", shelfGroups, d.group) { set(d.copy(group = it)) }
    ScalePicker("Mecanismos", listOf("Natural", "Rápido", "Cerimonial"), d.tempo) { set(d.copy(tempo = it)) }
    ScalePicker("Resposta tátil", listOf("Do player", "Desligada"), if (design.silentTouch) 1 else 0) {
        change(design.copy(silentTouch = it == 1))
    }
    ScalePicker("Sound Room", listOf("Silêncio", "Clique do sistema"), if (d.sounds) 1 else 0) {
        set(d.copy(sounds = it == 1))
    }
    Note("O clique depende dos sons de toque do Android. Abra o Disc Creator na estante para desenhar capas, discos e encartes.")
    StoredPhysicalArt()
}

@Composable
private fun StoredPhysicalArt() {
    val context = LocalContext.current.applicationContext
    var open by remember { mutableStateOf(false) }
    TextButton({ open = !open }) { Text("Artes físicas armazenadas") }
    if (!open) return
    val store = remember(context) { DiscStore(context) }
    var inventory by remember { mutableStateOf<PhysicalArtVault.Inventory?>(null) }
    var pending by remember { mutableStateOf<PhysicalArtVault.Album?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun refresh() {
        try {
            inventory = PhysicalArtVault.inventory(context,store.flow.first())
        } catch (_: java.io.IOException) { warning = "Não foi possível consultar as artes." }
    }
    LaunchedEffect(store) { refresh() }
    warning?.let { Note(it) }
    val data = inventory ?: return
    val size = android.text.format.Formatter.formatFileSize(context,data.bytes)
    Note("$size · ${data.albums.size} álbuns")
    if (data.bytes == 0L) return
    LazyColumn(Modifier.fillMaxWidth().heightIn(max=220.dp)) {
        items(data.albums,key={ it.id }) { album ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(album.label,Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                TextButton({ pending=album },enabled=!clearing) { Text("Remover") }
            }
        }
    }
    TextButton({ pending=PhysicalArtVault.Album("","",emptySet()) },enabled=!clearing) {
        Text("Limpar artes obtidas automaticamente")
    }
    val request = pending ?: return
    AlertDialog(onDismissRequest={ pending=null },
        title={ Text(if (request.id.isEmpty()) "Limpar artes automáticas?" else "Remover artes deste álbum?") },
        text={ Text(listOf(request.label,"Somente as cópias locais das artes serão removidas. As edições escolhidas, fotos pessoais, projetos e downloads de áudio serão mantidos. Ao abrir o álbum, as artes poderão ser baixadas novamente.")
            .filter { it.isNotBlank() }.joinToString("\n\n")) },
        dismissButton={ TextButton({ pending=null }) { Text("Cancelar") } },
        confirmButton={ TextButton({
            pending=null
            clearing=true
            warning=null
            scope.launch {
                try {
                    val ok = PhysicalArtVault.clear(context,store.flow.first(),request.id.takeIf { it.isNotEmpty() })
                    if (!ok) warning="Algumas artes não puderam ser removidas."
                    refresh()
                } catch (_: java.io.IOException) { warning="Não foi possível limpar as artes." }
                finally { clearing=false }
            }
        }) { Text("Remover") } })
}
