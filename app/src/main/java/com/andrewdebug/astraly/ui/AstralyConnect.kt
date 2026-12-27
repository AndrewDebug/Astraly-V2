package com.andrewdebug.astraly.ui

import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformState
import android.provider.Settings
import androidx.compose.foundation.clickable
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
    val state by player.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var issue by remember { mutableStateOf<String?>(null) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(bridge) { bridge.refresh() }
    fun launch(intent: Intent) {
        try { context.startActivity(intent); issue=null }
        catch (_: android.content.ActivityNotFoundException) { issue="Não foi possível abrir a tela neste dispositivo." }
        catch (_: SecurityException) { issue="Acesso indisponível neste dispositivo." }
    }
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal=22.dp).navigationBarsPadding().padding(bottom=18.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Astraly Connect",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
                Switch(status.enabled,bridge::enable)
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
            if (status.enabled && status.granted) {
                status.sources.forEach { source ->
                    val multiple = status.sources.count { it.pkg == source.pkg } > 1
                    val checked = source.pkg == status.selected &&
                        (source.identity == state.remote?.identity || !multiple)
                    val subtitle = when {
                        checked -> status.reason
                        source.identity == null -> "Aguardando reprodução"
                        else -> "Reprodução externa"
                    }
                    SourceRow(source.label, if (multiple) "$subtitle · sessão ${source.identity}" else subtitle,checked) {
                        bridge.choose(source)
                        if (source.identity != null) close()
                    }
                    if (source.identity == null) bridge.launch(source.pkg)?.let { intent ->
                        TextButton({ launch(intent) }) { Text("Abrir ${source.label}") }
                    }
                }
                if (!status.listener) Text("Serviço desconectado")
                if (status.sources.none { it.identity != null })
                    Text("Inicie uma música no TIDAL ou em outro player compatível e volte ao Astraly.",
                        style=MaterialTheme.typography.bodySmall)
                state.remote?.let { Text("Áudio gerenciado pelo ${it.label}",style=MaterialTheme.typography.labelMedium) }
                TextButton(bridge::refresh) { Text("Atualizar fontes") }
            }
            issue?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            TextButton({ diagnostics=!diagnostics }) { Text(if (diagnostics) "Ocultar diagnóstico" else "Diagnóstico do Connect") }
            if (diagnostics) ConnectReport(player,status,state)
        }
    }
}

@Composable
private fun SourceRow(label: String, subtitle: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=choose).heightIn(min=56.dp),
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
        if (session.packageName == ExternalPlaybackBridge.TIDAL &&
            session.actions.direct and PlatformState.ACTION_PLAY_FROM_URI != 0L && !session.actions.hasUri) {
            OutlinedTextField(link,{ link=it.trim().take(500) },singleLine=true,
                label={ Text("Link oficial da faixa no TIDAL") },modifier=Modifier.fillMaxWidth())
        }
        DirectMethod.entries.forEach { method ->
            val supported = session.actions.direct and method.action != 0L && when (method) {
                DirectMethod.ID -> session.actions.hasId
                DirectMethod.URI -> session.actions.hasUri || player.connect.direct.validTrackLink(link)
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
                    if (source.selected == ExternalPlaybackBridge.TIDAL) {
                        OutlinedTextField(link,{ link=it.trim().take(500) },singleLine=true,
                            label={ Text("Link oficial do TIDAL") },modifier=Modifier.fillMaxWidth())
                        if (link.isNotEmpty()) TextButton({ bridge.tryLink(id,link) }) { Text("Usar link do conteúdo") }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}
