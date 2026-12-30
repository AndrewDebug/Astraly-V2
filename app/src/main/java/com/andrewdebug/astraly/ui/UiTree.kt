package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.pack.UiNode

@Composable
private fun enter(session: UiSession, name: String?): Modifier {
    val motion=name?.let { session.doc.pack.animations[it] } ?: return Modifier
    if(session.face.speed==0) return Modifier
    val t=remember(motion) { Animatable(0f) }
    LaunchedEffect(motion) { t.animateTo(1f,tween(motion.ms)) }
    return Modifier.graphicsLayer {
        val remain=1f-t.value
        alpha=t.value
        when(motion.effect) {
            "slide" -> translationX=size.width*.14f*remain
            "rise" -> translationY=size.height*.12f*remain
            "pulse" -> { scaleX=1f-.08f*remain; scaleY=scaleX }
        }
    }
}

// Each subtree has finite bounds. In particular, lazy cells never pass infinity
// to another scrollable, even when the document nests containers.
@Composable
internal fun UiTree(session: UiSession,n: UiNode,modifier: Modifier=Modifier,transition: String?=null) {
    val doc=session.doc
    val action=n.action!=null
    val active=action && session.enabled(n)
    val ink=doc.color(n.color ?: "ink")
    val fill=n.background?.let(doc::color)
    val shape=RoundedCornerShape(n.radius.dp)
    val anchor=when(n.align) {
        "start" -> Alignment.CenterStart
        "end" -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    var m=modifier
    n.width?.let { m=m.fillMaxWidth(it/100f) }
    n.height?.let { m=m.fillMaxHeight(it/100f) }
    m=m.then(enter(session,n.animation ?: transition)).clip(shape)
    if(fill!=null) m=if(n.gradient==null) m.background(fill)
        else m.background(Brush.linearGradient(listOf(fill,doc.color(n.gradient))))
    if(action && !session.preview) {
        val label = when(n.action) {
            "playPause" -> "Reproduzir ou pausar"
            "nextTrack" -> "Próxima faixa"
            "previousTrack" -> "Faixa anterior"
            "seek" -> "Ir para ${n.value}%"
            "setVolume" -> "Volume em ${n.value}%"
            "toggleFavorite" -> "Alternar favorito"
            "toggleShuffle" -> "Alternar ordem aleatória"
            "toggleRepeat" -> "Alternar repetição"
            "navigate" -> "Abrir ${n.target}"
            "goBack" -> "Voltar"
            "search" -> "Buscar"
            "openAlbum" -> "Abrir álbum"
            "openArtist" -> "Abrir artista"
            "openQueue" -> "Abrir fila"
            "openLyrics" -> "Abrir letras"
            "openAudioLab" -> "Abrir Audio Lab"
            "openConnect" -> "Abrir Astraly Connect"
            else -> "Selecionar"
        }
        m=m.heightIn(min=48.dp).semantics {
            if (n.type !in setOf("text","button")) contentDescription=label
        }.clickable(enabled=active,role=Role.Button,onClickLabel=label) { session.dispatch(n) }
    }
    Box(m.padding(n.padding.dp),contentAlignment=anchor) {
        val spacing=Arrangement.spacedBy(n.gap.dp)
        if(session.preview && n.type in setOf("queue","favorites","visualizer","lyrics","progress","coverFlow")) {
            Letter(session.face,n.type,ink=ink)
        } else when(n.type) {
            "column" -> Column(verticalArrangement=spacing,horizontalAlignment=when(n.align) {
                "start" -> Alignment.Start; "end" -> Alignment.End; else -> Alignment.CenterHorizontally
            }) {
                n.children.forEach { child ->
                    UiTree(session,child,if(child.weight==0) Modifier else Modifier.weight(child.weight.toFloat()))
                }
            }
            "row" -> Row(horizontalArrangement=spacing,verticalAlignment=Alignment.CenterVertically) {
                n.children.forEach { child ->
                    UiTree(session,child,if(child.weight==0) Modifier else Modifier.weight(child.weight.toFloat()))
                }
            }
            "stack","container" -> n.children.forEach { UiTree(session,it) }
            "list","grid" -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val limit=maxHeight
                LazyVerticalGrid(GridCells.Fixed(if(n.type=="list") 1 else n.columns),Modifier.fillMaxSize(),
                    horizontalArrangement=spacing,verticalArrangement=spacing) {
                    items(n.children.size) { i -> UiTree(session,n.children[i],Modifier.heightIn(max=limit)) }
                }
            }
            "text","button" -> {
                val title=n.text+(n.binding?.let { session.read(it) } ?: "")
                Text(title,color=if(action && !active) ink.copy(.48f) else ink,
                    fontSize=n.size.sp,lineHeight=(n.size+4).sp,fontFamily=session.face.type,
                    fontWeight=if(n.bold) FontWeight.Bold else FontWeight.Normal,
                    textAlign=when(n.align) { "start" -> TextAlign.Start; "end" -> TextAlign.End; else -> TextAlign.Center },
                    overflow=TextOverflow.Ellipsis,maxLines=n.lines)
            }
            "image" -> Image(doc.images.getValue(requireNotNull(n.asset)),n.text.ifBlank { null },Modifier.fillMaxSize())
            "cover" -> session.state.current?.let { Cover(it.cover,Modifier.aspectRatio(1f),it.id,shape) }
                ?: Letter(session.face,"♫",size=32,ink=ink)
            "rectangle","ellipse","path" -> Spacer(Modifier.fillMaxSize().drawWithCache {
                val polygon=Path()
                if(n.type=="path") {
                    n.points.chunked(2).forEachIndexed { i,p ->
                        val x=size.width*p[0]/100
                        val y=size.height*p[1]/100
                        if(i==0) polygon.moveTo(x,y) else polygon.lineTo(x,y)
                    }
                    polygon.close()
                }
                onDrawBehind {
                    when(n.type) {
                        "ellipse" -> drawOval(ink)
                        "rectangle" -> drawRect(ink)
                        else -> drawPath(polygon,ink)
                    }
                }
            })
            "texture" -> Spacer(Modifier.fillMaxSize().then(vectorShell(fill ?: session.face.glass,
                Color.Transparent,ink,n.pattern,n.intensity,n.scale,0f)))
            "menu" -> WheelList(n.children.map { item ->
                Option(item.text,enabled=session.enabled(item)) { session.dispatch(item) }
            },directory=true)
            "wheel" -> DialSurface(session.face,session.dial,session.state.playing,Modifier.aspectRatio(1f))
            "progress" -> WheelClock(session.face,session.state,session.model,
                remember(session.state.current?.id,session.state.remote?.identity) { Scrub() })
            "lyrics" -> session.state.current?.let { song ->
                val room=ListeningRoom(session.model,session.state,song,{},session.face.speed>0,
                    0.dp,0.dp,{},session.back,{ session.routes.go(WheelPage.QUEUE) },
                    { session.routes.go(WheelPage.VERSES) },{},{},{ session.routes.go(WheelPage.LAB) })
                key(song.id) { ClassicClock(room,ink,ink,true,session.state.duration,null) }
            } ?: Letter(session.face,"Sem reprodução")
            "visualizer" -> RackMeter(session.model,session.state) { session.routes.go(WheelPage.LAB) }
            "retroDeck" -> {
                val kind=RetroKind.entries[requireNotNull(n.value)]
                val style=LocalShelves.current[kind.id]?.retro ?: com.andrewdebug.astraly.data.RetroStyle()
                val moving=!session.preview && session.face.motion && nostalgiaMotion()
                val kit=remember(kind,style,moving) { RetroKit(kind,style,moving) }
                RetroMechanism(kit,if(session.preview) null else session.model,session.state,Modifier.fillMaxSize())
            }
            "coverFlow" -> CoverFlowBrowser(session.model,embedded=true,back=session.back)
            "queue" -> WheelQueue(session.model,session.routes,session.state)
            "favorites" -> WheelLibrary(session.model,session.routes,WheelPage.LIKES,"","",{},{})
        }
    }
}
