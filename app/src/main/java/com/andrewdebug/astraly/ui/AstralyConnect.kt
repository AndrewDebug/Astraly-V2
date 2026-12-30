package com.andrewdebug.astraly.ui

import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformState
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.playback.*
import com.andrewdebug.astraly.data.identity
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun ConnectButton(player: PlaybackRouter, text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open=true },modifier,contentPadding=PaddingValues(horizontal=8.dp)) {
        Icon(Icons.Rounded.Devices,"Astraly Connect",Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(text,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium)
    }
    if (open) ConnectSheet(player) { open=false }
}

@Composable
internal fun ConnectSheet(player: PlaybackRouter, close: () -> Unit) {
    val bridge = player.connect
    val status by bridge.status.collectAsStateWithLifecycle()
    val visual by player.state.collectAsStateWithLifecycle()
    // The router may add local sequencing controls. Advertise only the real session here.
    val external by bridge.remote.collectAsStateWithLifecycle()
    val state = external ?: visual
    val context = LocalContext.current
    var issue by remember { mutableStateOf<String?>(null) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val favorite by bridge.preferred.collectAsStateWithLifecycle()
    LaunchedEffect(bridge) { bridge.refresh() }
    fun launch(intent: Intent) {
        try { context.startActivity(intent); issue=null }
        catch (_: android.content.ActivityNotFoundException) { issue="Não foi possível abrir a tela neste dispositivo." }
        catch (_: SecurityException) { issue="Acesso indisponível neste dispositivo." }
    }
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal=18.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Astraly Connect",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
                Switch(status.enabled,bridge::enable,Modifier.semantics { contentDescription="Ativar Astraly Connect" })
            }
            Text("O Astraly Connect utiliza o acesso às notificações do Android para identificar e controlar aplicativos de música compatíveis. O Astraly não coleta suas mensagens ou notificações pessoais.",
                style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if (!status.enabled || !status.granted) {
                Text(if (status.enabled) "Permissão necessária" else "Desativado",color=MaterialTheme.colorScheme.primary)
                if (status.enabled) FilledTonalButton({ launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                    Text("Abrir acesso às notificações")
                }
            }
            HorizontalDivider()
            SourceRow("Astraly","Reprodução nativa",status.selected==null) { bridge.choose(null); close() }
            Text("A estrela coloca o serviço em primeiro lugar. A fonte só muda quando você conecta.",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            ConnectProvider.entries.sortedBy { it != favorite }.forEach { provider ->
                key(provider) {
                    ProviderCard(provider, bridge, status, state, favorite==provider, revision)
                }
            }
            if (status.enabled && status.granted) {
                val others=status.sources.filter { ProviderRegistry[it.pkg]==null }
                if(others.isNotEmpty()) Text("Outros players",style=MaterialTheme.typography.titleMedium)
                others.forEachIndexed { index, source ->
                    val selected=source.pkg==status.selected && source.identity==state.remote?.identity
                    val suffix=if(others.count { it.pkg==source.pkg }>1) " · sessão ${index+1}" else ""
                    SourceRow(source.label+suffix,if(selected) status.reason else "Reprodução externa",selected) {
                        if(!selected && source.identity!=null) bridge.choose(source)
                    }
                }
                if (!status.listener) Text("Serviço desconectado")
                TextButton({ bridge.refresh(); revision++ }) { Text("Atualizar sessões") }
            }
            issue?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            TextButton({ diagnostics=!diagnostics }) { Text(if (diagnostics) "Ocultar diagnóstico" else "Diagnóstico do Connect") }
            if (diagnostics) ConnectReport(player,status,state)
        }
    }
}

@Composable
private fun SourceRow(label: String, subtitle: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role=Role.RadioButton,onClick=choose).semantics { this.selected=selected }.heightIn(min=56.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RadioButton(selected,null)
    }
}

@Composable
private fun ConnectReport(player: PlaybackRouter, status: ConnectStatus, state: PlaybackState) {
    val direct by player.connect.direct.report.collectAsStateWithLifecycle()
    val managed by player.connect.order.view.collectAsStateWithLifecycle()
    val actual by player.connect.remote.collectAsStateWithLifecycle()
    val clock by player.connect.clock.collectAsStateWithLifecycle()
    val estimated by produceState(clock.estimate(),clock) {
        value=clock.estimate()
        while (isActive && clock.moving && clock.position != null) {
            delay(500)
            value=clock.estimate()
        }
    }
    fun yes(value: Boolean) = if (value) "sim" else "não"
    fun ms(value: Long?) = value?.let { "$it ms" } ?: "—"
    val session = actual?.remote
    val track = state.current
    val report = buildList {
        managed.plan?.let { p ->
            add("Sequência Astraly · ${managed.phase.label} · ${p.cursor+1}/${p.order.size}")
            add("Próxima · "+(managed.next?.title ?: "—"))
        }
        add("Permissão concedida · ${yes(status.granted)}")
        add("Serviço conectado · ${yes(status.listener)}")
        add("Fonte · ${status.label} · ${status.reason}")
        add("Sessão · ${session?.identity ?: "—"} · callbacks ativos · ${yes(status.callbacks)}")
        if (session != null) {
            val mode = when (session.mode) {
                PlatformState.STATE_PLAYING -> "Reproduzindo"
                PlatformState.STATE_BUFFERING -> "Carregando"
                PlatformState.STATE_PAUSED -> "Em pausa"
                PlatformState.STATE_STOPPED -> "Parada"
                PlatformState.STATE_ERROR -> "Erro"
                else -> session.mode?.toString() ?: "—"
            }
            add("Estado · $mode · velocidade ${session.speed ?: "—"}")
            add("Duração · ${ms(state.duration.takeIf { it>0 })}")
            add("Posição informada · ${ms(clock.position)}")
            add("Posição estimada · ${ms(estimated)}")
            add("Título · ${track?.title?.ifBlank { null } ?: "—"}")
            add("Artista · ${track?.artist?.ifBlank { null } ?: "—"}")
            add("Álbum · ${track?.album ?: "—"} · ${session.albumArtist ?: "—"}")
            add("Faixa · ${session.trackNumber ?: "—"} · capa · ${yes(track?.cover!=null)}")
            add("Fila · ${session.queue?.size ?: "indisponível"}")
            with(session.actions) {
                add("Ações · "+listOfNotNull("play".takeIf { play },"pausa".takeIf { pause },
                    "anterior".takeIf { previous },"próxima".takeIf { next },"seleção".takeIf { queue },
                    "aleatório".takeIf { shuffle },"repetição".takeIf { repeat }).joinToString().ifEmpty { "—" })
                add("Busca na faixa · ${yes(seek)}")
                add("ACTION_PLAY_FROM_SEARCH · ${yes(this.direct and PlatformState.ACTION_PLAY_FROM_SEARCH != 0L)}")
                add("ACTION_PLAY_FROM_MEDIA_ID · ${yes(this.direct and PlatformState.ACTION_PLAY_FROM_MEDIA_ID != 0L)}")
                add("ACTION_PLAY_FROM_URI · ${yes(this.direct and PlatformState.ACTION_PLAY_FROM_URI != 0L)}")
                add("ID da faixa · ${yes(hasId)} · link oficial · ${yes(hasUri)}")
            }
        }
    }
    Text(report.joinToString("\n"),style=MaterialTheme.typography.bodySmall)
    if (session == null) return
    if (direct.requested != null) {
        Text(listOf("Pedido · ${direct.requested}", "Confirmado · ${direct.confirmed ?: "—"}",
            "Versão · ${direct.version ?: "—"} · Álbum · ${direct.album ?: "—"}",
            "Candidato · ${direct.candidate ?: "—"}",
            "Evidência · ${direct.evidence?.label ?: "—"} · ${direct.identifiers.orEmpty()}",
            "Método · ${direct.method ?: "—"}", "Identificação · ${direct.origin ?: "—"}",
            "Resposta · ${ms(direct.elapsed)}", "Alternativa · ${direct.fallback ?: "—"}",
            direct.reason.orEmpty()).joinToString("\n"),style=MaterialTheme.typography.bodySmall)
    }
    if (track != null) {
        Text("Testar reprodução da faixa atual",style=MaterialTheme.typography.titleSmall)
        Text("O teste envia um comando real e pode reiniciar a faixa. Uma sessão já em reprodução pode não confirmar a mudança.",
            style=MaterialTheme.typography.bodySmall)
        var link by remember(session.identity,track.id) { mutableStateOf("") }
        if (ProviderRegistry[session.packageName]!=null &&
            session.actions.direct and PlatformState.ACTION_PLAY_FROM_URI != 0L && !session.actions.hasUri) {
            OutlinedTextField(link,{ link=it.trim().take(500) },singleLine=true,
                label={ Text("Link oficial da faixa · ${session.label}") },modifier=Modifier.fillMaxWidth())
        }
        DirectMethod.entries.forEach { method ->
            val supported = session.actions.direct and method.action != 0L && when (method) {
                DirectMethod.ID -> session.actions.hasId
                DirectMethod.URI -> session.actions.hasUri || player.connect.direct.validTrackLink(session.packageName,link)
                DirectMethod.SEARCH -> true
            }
            TextButton({
                val uri = link.takeIf { method == DirectMethod.URI && !session.actions.hasUri && it.isNotBlank() }
                player.connect.request(track.identity(),method,uri)
            }, enabled=supported && !direct.pending && track.identity().valid) { Text("Testar · ${method.label}") }
        }
    }
}

@Composable
internal fun ExternalAudioNotice(state: PlaybackState, close: () -> Unit) {
    AlertDialog(onDismissRequest=close,title={ Text("Reprodução externa") },
        text={ Text("Áudio gerenciado pelo ${state.remote?.label}. Os efeitos do Astraly ficam disponíveis na reprodução nativa.") },
        confirmButton={ TextButton(close) { Text("Fechar") } })
}

@Composable
internal fun ExternalQueue(player: PlaybackRouter, state: PlaybackState, session: RemoteSession) {
    val managed by player.connect.order.view.collectAsStateWithLifecycle()
    val queue = session.queue.orEmpty()
    val ids = remember(queue) { queue.groupingBy { it.id }.eachCount() }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=18.dp,end=18.dp,bottom=LocalBottomSpace.current+24.dp)) {
        item { Heading("Fila",page=true) { ConnectButton(player,session.via) } }
        item {
            state.current?.let { song ->
                Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Cover(song,Modifier.size(56.dp))
                    SongLabel(song.title,song.artist,Modifier.weight(1f).padding(horizontal=12.dp))
                    PlayButton(player,state)
                }
            }
            if (queue.isEmpty()) Text("A fila não foi disponibilizada por ${session.label}.",style=MaterialTheme.typography.bodyMedium)
        }
        managed.plan?.takeIf { it.source==session.packageName }?.let { p ->
            item {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Sequência Astraly · "+managed.phase.label,Modifier.weight(1f))
                    TextButton({ player.connect.order.clear() }) { Text("Encerrar") }
                }
            }
            items(p.order.size) { i ->
                val track=p.tracks[p.order[i]]
                Row(Modifier.fillMaxWidth().clickable { player.connect.order.select(i) }.heightIn(min=54.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text(if(i==p.cursor) "●  " else "${i+1}  ",color=MaterialTheme.colorScheme.primary)
                    SongLabel(track.title,track.artist,Modifier.weight(1f))
                }
            }
            item { Text("Fila de "+session.label,style=MaterialTheme.typography.titleMedium) }
        }
        items(queue) { entry ->
            val current = entry.id == session.activeItem
            val allowed = session.actions.queue && entry.id != MediaSession.QueueItem.UNKNOWN_ID.toLong() && ids[entry.id] == 1
            Row(Modifier.fillMaxWidth().clickable(enabled=allowed && !current) { player.select(entry,session) }
                .heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically) {
                SongLabel(entry.title ?: "—",entry.artist.orEmpty(),Modifier.weight(1f))
                if (current) Text("Atual",color=MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun ConnectNotice(player: PlaybackRouter) {
    val bridge = player.connect
    val result by bridge.direct.report.collectAsStateWithLifecycle()
    if (!result.pending && !result.offer) return
    val source by bridge.status.collectAsStateWithLifecycle()
    val id = result.requestId
    var expanded by remember(id) { mutableStateOf(false) }
    var link by remember(id) { mutableStateOf("") }
    Surface(
        modifier = Modifier.padding(horizontal=12.dp,vertical=6.dp).widthIn(max=440.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp
    ) {
        if (result.pending) {
            Row(Modifier.padding(horizontal=16.dp,vertical=9.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=1.5.dp)
                Text("Aguardando ${source.label}…",style=MaterialTheme.typography.labelMedium,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        } else {
            Column(Modifier.heightIn(max=240.dp).verticalScroll(rememberScrollState()).padding(horizontal=12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(result.alternative) "Outra versão em "+source.label else "Sem confirmação de ${source.label}",Modifier.weight(1f),
                        style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                    TextButton({ expanded = !expanded }) { Text(if (expanded) "Recolher" else "Opções") }
                    IconButton({ bridge.direct.dismiss(id) }) { Icon(Icons.Rounded.Close,"Dispensar") }
                }
                if (expanded) {
                    Text(result.requested.orEmpty(),maxLines=2,overflow=TextOverflow.Ellipsis,
                        style=MaterialTheme.typography.labelMedium)
                    result.album?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                    if(result.alternative) {
                        Text("Em reprodução · "+result.candidate.orEmpty())
                        fun accept(save: Boolean) {
                            bridge.direct.accept(id,save)?.let { bridge.order.substitute(it) }
                        }
                        TextButton({ accept(false) }) { Text("Aceitar esta versão agora") }
                        if(bridge.direct.canRemember) TextButton({ accept(true) }) {
                            Text("Usar esta versão e lembrar a escolha")
                        }
                    }
                    val action = result.fallback
                    if (action != null) TextButton({ bridge.openFallback(id) }) { Text(action) }
                    else Text("Escolha a música no aplicativo.",style=MaterialTheme.typography.bodySmall)
                    if (ProviderRegistry[source.selected]!=null) {
                        OutlinedTextField(link,{ link=it.trim().take(500) },singleLine=true,
                            label={ Text("Link oficial · ${source.label}") },modifier=Modifier.fillMaxWidth())
                        if (link.isNotEmpty()) TextButton({ bridge.tryLink(id,link) }) { Text("Usar link do conteúdo") }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

private fun controlsFor(actions: RemoteActions, queue: Boolean): String = listOfNotNull(
    "Reproduzir".takeIf { actions.play }, "Pausar".takeIf { actions.pause },
    "Anterior".takeIf { actions.previous }, "Próxima".takeIf { actions.next },
    "Posição".takeIf { actions.seek }, "Aleatório".takeIf { actions.shuffle },
    "Repetição".takeIf { actions.repeat }, "Fila".takeIf { queue },
    "Escolher na fila".takeIf { queue && actions.queue },
    "Pesquisa".takeIf { actions.direct and PlatformState.ACTION_PLAY_FROM_SEARCH != 0L },
    "Por ID".takeIf { actions.direct and PlatformState.ACTION_PLAY_FROM_MEDIA_ID != 0L },
    "Por link".takeIf { actions.direct and PlatformState.ACTION_PLAY_FROM_URI != 0L }
).joinToString("  ·  ").ifBlank { "Nenhum controle anunciado" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderCard(provider: ConnectProvider, bridge: ExternalPlaybackBridge,
                         status: ConnectStatus, state: com.andrewdebug.astraly.playback.PlaybackState,
                         favorite: Boolean, revision: Int) {
    val context=LocalContext.current
    val colors=MaterialTheme.colorScheme
    val pkg=provider.pkg
    val tint=Color(provider.accent)
    val selected=status.selected==pkg
    val ready=status.enabled && status.granted && status.listener
    val choices=status.sources.filter { it.pkg==pkg && it.identity!=null }
    val installed=remember(provider,revision,status) {
        choices.isNotEmpty() || provider.installed(context.packageManager)
    }
    val app=remember(provider,revision,status) { bridge.launch(pkg) }
    var issue by remember { mutableStateOf<String?>(null) }
    val subtitle=when {
        !installed -> "Não instalado ou desativado"
        !status.enabled -> "Instalado · Connect desativado"
        !status.granted -> "Instalado · permissão necessária"
        !status.listener -> "Instalado · aguardando serviço"
        selected -> "Instalado · ${status.reason}"
        choices.isEmpty() -> "Instalado · sem sessão"
        else -> "Instalado · sessão disponível"
    }
    val shape=RoundedCornerShape(21.dp)
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainer,shape)
        .border(1.dp,if(selected) tint else colors.outlineVariant,shape).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(tint,CircleShape),Alignment.Center) {
                Text(provider.label.split(" ").joinToString("") { it.take(1) },color=contrast(tint),
                    style=MaterialTheme.typography.titleMedium,letterSpacing=1.sp)
            }
            Column(Modifier.weight(1f)) {
                Text(provider.label,Modifier.semantics { heading() },style=MaterialTheme.typography.titleMedium)
                Text(subtitle,Modifier.semantics { if(status.selected==pkg) liveRegion=LiveRegionMode.Polite },style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            IconToggleButton(favorite,{ bridge.prefer(if(it) provider else null) }) {
                Icon(if(favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    "Serviço preferido · "+provider.label,tint=colors.primary)
            }
        }
        if (ready) choices.forEachIndexed { index,choice ->
            key(choice.identity) {
                val session=state.remote?.takeIf { selected && it.packageName==pkg && it.identity==choice.identity }
                val summary by produceState<SessionSummary?>(null,choice,revision,session==null) {
                    value=if(session==null) bridge.describe(choice) else null
                }
                val info=summary
                val title=if(session!=null) state.current?.title else info?.title
                val prefix=if(choices.size>1) "Sessão ${index+1} · " else ""
                Text(prefix+(title?.takeIf { it.isNotBlank() } ?: "Sem título informado"),maxLines=2,
                    overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
                if(session!=null) {
                    state.current?.artist?.takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                    Text(controlsFor(session.actions,session.queue!=null),style=MaterialTheme.typography.bodySmall,
                        color=colors.onSurfaceVariant)
                    if (session.actions.direct==0L) Text("Para escolher faixas específicas, use o aplicativo de origem ou a fila disponível.",
                        style=MaterialTheme.typography.bodySmall)
                } else {
                    if(info!=null) {
                        fun has(bit:Long)=info.actions and bit!=0L
                        val toggle=has(PlatformState.ACTION_PLAY_PAUSE)
                        val advertised=RemoteActions(play=toggle || has(PlatformState.ACTION_PLAY),
                            pause=toggle || has(PlatformState.ACTION_PAUSE),
                            previous=has(PlatformState.ACTION_SKIP_TO_PREVIOUS),next=has(PlatformState.ACTION_SKIP_TO_NEXT),
                            seek=info.duration>0 && has(PlatformState.ACTION_SEEK_TO),direct=info.actions)
                        Text("Anunciados · "+controlsFor(advertised,false),style=MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton({ bridge.choose(choice) }) {
                        Text(if(choices.size>1) "Conectar sessão ${index+1}" else "Conectar "+provider.label)
                    }
                }
            }
        }
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if (selected) TextButton({ bridge.choose(null) }) { Text("Desconectar") }
            else if(ready && choices.isEmpty() && app!=null) TextButton({
                bridge.choose(SourceChoice(pkg,provider.label,null))
            }) { Text("Conectar e aguardar") }
            if (app!=null || !installed) TextButton({
                val intent=app ?: Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                try { context.startActivity(intent); issue=null }
                catch (_: android.content.ActivityNotFoundException) { issue="Não foi possível abrir "+provider.label }
                catch (_: SecurityException) { issue="O Android bloqueou a abertura." }
            }) { Text(if(app==null) "Ver na Play Store" else "Abrir "+provider.label) }
        }
        issue?.let { Text(it,Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=colors.error) }
    }
}
