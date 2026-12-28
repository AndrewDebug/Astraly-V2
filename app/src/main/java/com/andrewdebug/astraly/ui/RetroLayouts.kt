package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.DeckKey.*
import com.andrewdebug.astraly.ui.RetroKind.*

// Mechanical controls are shared primitives. Each deck owns its chassis,
// instrument layout and transport. Slots keep the clock and meters independent.
internal enum class DeckKey(val label: String,val icon: ImageVector?=null) {
    PLAY("Tocar",Icons.Rounded.PlayArrow), PREV("Anterior",Icons.Rounded.SkipPrevious),
    NEXT("Próxima",Icons.Rounded.SkipNext), EJECT("Ejetar",Icons.Rounded.Eject), SIDE("Lado"),
    LESS("Diminuir volume",Icons.Rounded.Remove), MORE("Aumentar volume",Icons.Rounded.Add),
    STUDIO("Retro Studio",Icons.Rounded.Tune), GALLERY("Interfaces",Icons.Rounded.Layers),
    MENU("Menu",Icons.Rounded.Menu), SONG("Opções da faixa"), SOURCE("Astraly Connect"),
    QUEUE("Fila",Icons.AutoMirrored.Rounded.QueueMusic), LYRICS("Letras",Icons.Rounded.Lyrics),
    ALBUMS("Álbuns"), ARTISTS("Artistas"), PLAYLISTS("Playlists"), FLOW("Cover Flow"),
    FILES("Downloads",Icons.Rounded.Download), LAB("Audio Lab"), SEARCH("Buscar")
}

internal class RetroDeck(
    val k: RetroKit,val preview: Boolean,val loaded: Boolean,val sideB: Boolean,
    val playing: Boolean,val hasTrack: Boolean,val title: String,val artist: String,
    val album: String,val source: String,val status: String,val info: String?,val level: String?,
    val enabled: (DeckKey)->Boolean,val press: (DeckKey)->Unit,
    val mechanism: @Composable (Modifier)->Unit,val art: @Composable (Modifier)->Unit,
    val clock: @Composable ()->Unit,val signal: @Composable (Modifier)->Unit,
    val equalizer: @Composable ()->Unit,val catalogue: @Composable ()->Unit
) {
    val font=when(k.kind) {
        VINYL,JUKE -> FontFamily.Serif
        CRT,RACK,REELS -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    fun description(key: DeckKey)=when {
        key==PLAY && playing -> "Pausar"
        key==EJECT && !loaded -> "Inserir"
        key==SIDE -> if(sideB) "Lado B" else "Lado A"
        key==SONG && !hasTrack -> "Buscar música"
        else -> key.label
    }
}

private val ivory=Color(0xffffefd2)
private val coal=Color(0xff14171c)
private val silver=Color(0xffd5d9da)
private val LocalCompactKeys=staticCompositionLocalOf { false }
private val mono=FontFamily.Monospace
private val sans=FontFamily.SansSerif

@Composable
private fun Type(text: String,c: Color,pt: Int,m: Modifier=Modifier,font: FontFamily=sans,
                 bold: Boolean=false,tracking: Float=0f,lines: Int=1,center: Boolean=false) {
    BasicText(text,m,style=TextStyle(color=c,fontFamily=font,fontSize=pt.sp,
        lineHeight=(pt*1.24f).sp,fontWeight=if(bold) FontWeight.Bold else FontWeight.Normal,
        letterSpacing=tracking.sp,textAlign=if(center) TextAlign.Center else TextAlign.Start),
        maxLines=lines,overflow=TextOverflow.Ellipsis)
}

@Composable
internal fun RetroDeck.Surface() {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(),Alignment.Center) {
        val wide=k.kind==BOOM || k.kind==RACK || k.kind==REELS
        val width=minOf(maxWidth*(if(wide) .95f else .92f),if(wide) 480.dp else 414.dp)
        Column(Modifier.width(width).fillMaxHeight().verticalScroll(rememberScrollState(),enabled=!preview)
            .heightIn(min=maxHeight).padding(vertical=8.dp),
            verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalCompactKeys provides (width/LocalDensity.current.fontScale<286.dp)) {
                when(k.kind) {
                    TAPE -> Portable()
                    MD -> MiniDisc()
                    VINYL -> Vinyl()
                    REELS -> Recorder()
                    BOOM -> Boombox()
                    RACK -> Tower()
                    CRT -> Monitor()
                    JUKE -> Jukebox()
                }
            }
        }
    }
}

@Composable
private fun RetroDeck.case(shape: Shape,color: Color=k.body): Modifier =
    Modifier.fillMaxWidth().clip(shape)
        .then(vectorShell(color,Color.Transparent,contrast(color),k.style.pattern,32,105,0f))
        .border(1.dp,lerp(color,contrast(color),.32f),shape)

private fun RetroDeck.tap(key: DeckKey): Modifier = if(preview) Modifier else
    Modifier.clickable(enabled=enabled(key),role=Role.Button,onClickLabel=description(key)) { press(key) }

@Composable
private fun RetroDeck.Key(key: DeckKey,m: Modifier,fill: Color=Color.Transparent,
                          label: String?=null,shape: Shape=RoundedCornerShape(4.dp),
                          ink: Color=if(fill.alpha==0f) k.ink else contrast(fill),
                          mechanical: Boolean=false,pt: Int=12) {
    val target=remember { MutableInteractionSource() }
    val down by target.collectIsPressedAsState()
    val travel by animateFloatAsState(if(down) 1f else 0f,tween(if(k.moving) 78 else 0),label="Curso")
    val cut=if(fill.alpha==0f) shape else when(k.style.keys) {
        1 -> RoundedCornerShape(2.dp)
        2 -> CircleShape
        else -> shape
    }
    val compact=LocalCompactKeys.current
    val ok=enabled(key)
    val fg=ink.copy(alpha=if(ok || preview) .96f else .43f)
    val action=if(preview) Modifier else Modifier.clickable(target,null,ok,role=Role.Button) { press(key) }
    Box(m.heightIn(min=48.dp).then(action)
        .clip(cut).drawWithCache {
            val stroke=1.dp.toPx()
            onDrawBehind {
                drawRect(fill)
                if(mechanical) {
                    val lip=(5f-3f*travel).dp.toPx()
                    drawRect(Color.Black.copy(.25f),Offset(0f,size.height-lip),Size(size.width,lip))
                    drawLine(Color.White.copy(.34f),Offset.Zero,Offset(size.width,0f),2*stroke)
                }
                drawRect(ink.copy(.15f*travel))
            }
        }.padding(horizontal=2.dp,vertical=3.dp),Alignment.Center) {
        val face=Modifier.graphicsLayer { translationY=(travel*2f-(if(mechanical) 2f else 0f)).dp.toPx() }
        val symbol=when {
            key==PLAY && playing -> Icons.Rounded.Pause
            key==EJECT && !loaded -> Icons.Rounded.Add
            compact -> when(key) {
                ALBUMS -> Icons.Rounded.Album
                PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                ARTISTS -> Icons.Rounded.Person
                FLOW -> Icons.Rounded.Collections
                FILES -> Icons.Rounded.Download
                LAB -> Icons.Rounded.Equalizer
                else -> key.icon
            }
            else -> key.icon
        }
        if((label==null || compact) && symbol!=null) Icon(symbol,description(key),face.size(if(key==PLAY) 28.dp else 21.dp),tint=fg)
        else Type(if(key==SIDE && compact) (if(sideB) "B" else "A") else label ?: description(key),fg,pt,face.semantics { contentDescription=description(key) },
            if(k.kind==CRT || k.kind==RACK) mono else sans,true,lines=2,center=true)
    }
}

@Composable
private fun RetroDeck.Metadata(m: Modifier,pt: Int=17,cover: Dp=0.dp,center: Boolean=false,
                               primary: Color=k.phosphor,secondary: Color=k.face.signal,
                               prefix: String="",showAlbum: Boolean=false) {
    val moving=if(!preview && k.moving) Modifier.basicMarquee(iterations=2,initialDelayMillis=1700) else Modifier
    Row(m.heightIn(min=48.dp).then(tap(SONG)),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(cover>0.dp && hasTrack) art(Modifier.size(cover).clip(RoundedCornerShape(3.dp)))
        Column(Modifier.weight(1f),horizontalAlignment=if(center) Alignment.CenterHorizontally else Alignment.Start) {
            Type(prefix+title,primary,pt,moving,font,true)
            Type(artist,secondary,14,moving,font)
            if(showAlbum && album.isNotBlank()) Type(album,primary.copy(.76f),12,moving,font)
        }
    }
}

@Composable
private fun RetroDeck.Source(m: Modifier,ink: Color=k.phosphor) {
    Row(m.heightIn(min=48.dp).then(tap(SOURCE)),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        Spacer(Modifier.size(7.dp).background(if(playing) k.light else ink.copy(.5f),CircleShape))
        if(LocalCompactKeys.current || k.kind==REELS) {
            Column(Modifier.weight(1f).padding(vertical=4.dp)) {
                Type(source,ink,12,font=mono,bold=true)
                Type(status,ink.copy(.83f),11,font=mono,lines=2)
            }
        } else {
            Type(source,ink,12,Modifier.weight(1f),mono,true)
            Type(status,ink.copy(.83f),11,Modifier.weight(1f,false),mono)
        }
    }
}

@Composable
private fun RetroDeck.Legend() {
    Type(if(loaded) "Representação ilustrativa" else "Compartimento aberto · áudio independente",
        k.ink.copy(.82f),11,Modifier.fillMaxWidth().padding(vertical=6.dp),sans,lines=2,center=true)
}

@Composable
private fun RetroDeck.Cartridge(m: Modifier) {
    BoxWithConstraints(m.aspectRatio(k.kind.ratio),Alignment.Center) {
        mechanism(Modifier.fillMaxSize())
        val md=k.kind==MD
        // The printed strip belongs to the cassette, never to a surrounding display.
        if(loaded && maxHeight>=120.dp) {
            val side=if(md || !k.style.sides) "" else if(sideB) "B   /   " else "A   /   "
            // Keep the decorative printed copy inside the label. The accessible title in
            // the readout uses the user's full font scale.
            val imprint=album.ifBlank { if(hasTrack) title else "ASTRALY" }
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,1f)) {
                Type(side+imprint,
                    if(md) Color.White else Color(0xff152033),11,Modifier.clearAndSetSemantics {}
                        .width(maxWidth*(if(md) .49f else .66f)).offset(y=maxHeight*(if(md) .335f else -.334f)),
                    mono,true,center=true)
            }
        }
    }
}

@Composable
private fun RetroDeck.Portable() {
    val orange=k.accent
    val enamel=Color(0xffe4e3d9)
    Row(Modifier.fillMaxWidth(.95f).background(coal,RoundedCornerShape(6.dp,6.dp,0.dp,0.dp))
        .padding(4.dp,3.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        Key(EJECT,Modifier.weight(1f),silver,mechanical=true)
        Key(PREV,Modifier.weight(1f),enamel,mechanical=true)
        Key(PLAY,Modifier.weight(1.44f),orange,mechanical=true)
        Key(NEXT,Modifier.weight(1f),enamel,mechanical=true)
        if(k.style.sides) Key(SIDE,Modifier.weight(1f),if(sideB) orange else silver,mechanical=true)
    }
    Column(case(RoundedCornerShape(9.dp,9.dp,26.dp,10.dp)).padding(horizontal=12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(MENU,Modifier.width(48.dp))
            Type(if(LocalCompactKeys.current) "K7" else "CASSETTE",k.ink,16,Modifier.weight(1f),sans,true,1.8f)
            Key(STUDIO,Modifier.width(48.dp))
            Key(GALLERY,Modifier.width(48.dp))
        }
        Box(Modifier.fillMaxWidth().background(coal,RoundedCornerShape(9.dp)).padding(vertical=4.dp)) {
            Cartridge(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.fillMaxWidth().padding(top=9.dp).height(3.dp).background(orange))
        Column(Modifier.fillMaxWidth().background(k.glass).padding(horizontal=12.dp)) {
            Source(Modifier.fillMaxWidth(),k.face.signal)
            Metadata(Modifier.fillMaxWidth(),17,48.dp)
            clock()
        }
        Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            Key(ALBUMS,Modifier.weight(1.6f))
            Key(PLAYLISTS,Modifier.weight(1.6f))
            Key(QUEUE,Modifier.weight(1f))
            Key(LYRICS,Modifier.weight(1f))
        }
        Legend()
    }
}

@Composable
private fun RetroDeck.MiniDisc() {
    val bay=Color(0xff173854)
    val blue=Color(0xff366d91)
    val ring=RoundedCornerShape(38.dp,12.dp,38.dp,12.dp)
    Column(case(ring).padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(29.dp,6.dp,29.dp,8.dp))
            .background(Brush.linearGradient(listOf(lerp(k.body,blue,.63f),bay))).padding(6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.width(48.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Canvas(Modifier.size(24.dp,14.dp)) {
                    repeat(3) { i ->
                        val x=i*size.width*.30f
                        drawLine(k.accent,Offset(x,size.height),Offset(x+size.width*.27f,0f),3.dp.toPx())
                    }
                }
                Key(MENU,Modifier.width(48.dp),ink=Color.White)
                Key(STUDIO,Modifier.width(48.dp),ink=Color.White)
                Key(GALLERY,Modifier.width(48.dp),ink=Color.White)
            }
            // The clear shell extends into the empty margins of the cartridge drawing.
            BoxWithConstraints(Modifier.weight(1f).clipToBounds(),Alignment.Center) {
                Cartridge(Modifier.requiredWidth(maxWidth*1.42f))
            }
            Column(Modifier.width(48.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Key(PREV,Modifier.size(48.dp),blue,shape=CircleShape)
                Key(PLAY,Modifier.size(48.dp),k.accent,shape=CircleShape)
                Key(NEXT,Modifier.size(48.dp),blue,shape=CircleShape)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Key(EJECT,Modifier.width(48.dp),bay,shape=CircleShape)
            Type(if(LocalCompactKeys.current) "MD" else "MiniDisc",k.ink,19,Modifier.weight(1f),sans,true,-.6f)
            Key(QUEUE,Modifier.width(48.dp))
            Key(LYRICS,Modifier.width(48.dp))
        }
        Column(Modifier.fillMaxWidth().background(k.glass,RoundedCornerShape(10.dp,24.dp,10.dp,24.dp))
            .padding(horizontal=14.dp,vertical=5.dp)) {
            Source(Modifier.fillMaxWidth(),k.face.signal)
            Metadata(Modifier.fillMaxWidth(),16,55.dp,showAlbum=true)
            clock()
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Key(ALBUMS,Modifier.weight(1f),bay,shape=CircleShape)
            Key(PLAYLISTS,Modifier.weight(1f),bay,shape=CircleShape)
        }
        Legend()
    }
}

@Composable
private fun RetroDeck.Vinyl() {
    // Separate record sleeve and plinth. Brass toggle follows the session, not the tap.
    val brass=k.accent
    val timber=lerp(k.body,Color.Black,.28f)
    Column(Modifier.fillMaxWidth(.95f).background(k.glass,RoundedCornerShape(8.dp,8.dp,0.dp,0.dp))
        .padding(horizontal=13.dp,vertical=6.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Metadata(Modifier.weight(1f),20,if(LocalCompactKeys.current) 48.dp else 76.dp,showAlbum=true)
            Column {
                Key(STUDIO,Modifier.width(48.dp),ink=k.face.text)
                Key(GALLERY,Modifier.width(48.dp),ink=k.face.text)
            }
        }
        clock()
        Source(Modifier.fillMaxWidth(),k.face.signal)
    }
    Column(case(RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=5.dp)) {
        mechanism(Modifier.fillMaxWidth().aspectRatio(k.kind.ratio))
        Row(Modifier.fillMaxWidth().background(timber,RoundedCornerShape(5.dp)).padding(5.dp),
            horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
            Key(MENU,Modifier.width(48.dp),ink=contrast(timber))
            Key(PREV,Modifier.size(48.dp),coal,shape=CircleShape,ink=brass)
            Key(NEXT,Modifier.size(48.dp),coal,shape=CircleShape,ink=brass)
            val throwRatio by animateFloatAsState(if(playing) 1f else 0f,tween(k.duration/2),label="Chave")
            Row(Modifier.weight(1f).heightIn(min=48.dp).then(tap(PLAY))
                .semantics { contentDescription=description(PLAY) },
                horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                Canvas(Modifier.weight(1f,false).widthIn(max=62.dp).fillMaxWidth().height(30.dp)) {
                    val d=minOf(size.height,size.width)
                    drawRoundRect(coal,Offset(0f,center.y-d/2),Size(size.width,d),CornerRadius(d/2))
                    val p=Offset(d/2+(size.width-d)*throwRatio,center.y)
                    drawCircle(if(hasTrack) brass else silver,d*.39f,p)
                    drawLine(coal,p-Offset(0f,d*.19f),p+Offset(0f,d*.19f),1.6.dp.toPx())
                }
                Icon(if(playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,null,
                    Modifier.padding(start=4.dp).size(21.dp),tint=contrast(timber))
            }
        }
        Legend()
    }
    Row(Modifier.fillMaxWidth(.92f).background(coal,RoundedCornerShape(0.dp,0.dp,10.dp,10.dp)),
        verticalAlignment=Alignment.CenterVertically) {
        Key(QUEUE,Modifier.width(48.dp),ink=ivory)
        Key(ALBUMS,Modifier.weight(1f),ink=ivory)
        Key(FLOW,Modifier.weight(1.1f),label="Flow",ink=brass)
        Key(ARTISTS,Modifier.weight(1f),ink=ivory)
        Key(LYRICS,Modifier.width(48.dp),ink=ivory)
    }
}

@Composable
private fun RetroDeck.Recorder() {
    val walnut=Color(0xff653932)
    // The cheeks take the actual measured height, including scaled text.
    Column(Modifier.fillMaxWidth().background(walnut,RoundedCornerShape(6.dp))
        .padding(horizontal=10.dp).then(case(RoundedCornerShape(2.dp))).padding(8.dp)) {
        mechanism(Modifier.fillMaxWidth().aspectRatio(k.kind.ratio))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(MENU,Modifier.width(48.dp))
            Type(if(LocalCompactKeys.current) "RT" else "OPEN REEL",k.ink,14,Modifier.weight(1f),mono,true,1.4f)
            Key(GALLERY,Modifier.width(48.dp))
            Key(STUDIO,Modifier.width(48.dp))
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if(k.style.meters) signal(Modifier.weight(1f).height(82.dp))
            Column(Modifier.weight(if(k.style.meters) 1.15f else 1f).background(k.glass)
                .heightIn(min=82.dp).padding(horizontal=9.dp),verticalArrangement=Arrangement.Center) {
                Source(Modifier.fillMaxWidth(),k.face.signal)
                clock()
            }
        }
        Row(Modifier.padding(vertical=7.dp).background(coal,RoundedCornerShape(3.dp)).padding(4.dp),
            horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            Key(FILES,Modifier.weight(1f),silver,mechanical=true)
            Key(PREV,Modifier.weight(1f),silver,mechanical=true)
            Key(PLAY,Modifier.weight(1.28f),k.accent,mechanical=true)
            Key(NEXT,Modifier.weight(1f),silver,mechanical=true)
            Key(LAB,Modifier.weight(1f),silver,"LAB",mechanical=true)
        }
        Metadata(Modifier.fillMaxWidth().padding(horizontal=4.dp),16,48.dp,
            primary=k.ink,secondary=k.ink.copy(.78f))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(PLAYLISTS,Modifier.weight(1f))
            Key(QUEUE,Modifier.weight(1f))
            Key(LYRICS,Modifier.weight(1f))
        }
        Legend()
    }
}

@Composable
private fun RetroDeck.VolumeStrip(m: Modifier,base: Color,industrial: Boolean) {
    Row(m.background(base,RoundedCornerShape(if(industrial) 2.dp else 25.dp)),
        verticalAlignment=Alignment.CenterVertically) {
        Key(LESS,Modifier.width(48.dp),ink=contrast(base))
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
            Type((if(LocalCompactKeys.current) "" else if(industrial) "AMP   /   VOL   " else "VOL   ")+(level ?: "—"),contrast(base),12,font=mono,bold=true)
            val lit=level?.removeSuffix("%")?.toIntOrNull()
            Canvas(Modifier.fillMaxWidth(.9f).height(9.dp).padding(top=3.dp)) {
                val step=size.width/20
                repeat(20) { i ->
                    drawRect(if(lit!=null && i*5<lit) k.light else contrast(base).copy(.26f),
                        Offset(step*i,0f),Size(step*.68f,size.height))
                }
            }
        }
        Key(MORE,Modifier.width(48.dp),ink=contrast(base))
    }
}

@Composable
private fun RetroDeck.Boombox() {
    mechanism(Modifier.fillMaxWidth().aspectRatio(k.kind.ratio))
    Column(case(CutCornerShape(8.dp)).padding(horizontal=10.dp,vertical=8.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Key(MENU,Modifier.width(48.dp),coal,shape=CutCornerShape(7.dp))
            VolumeStrip(Modifier.weight(1f),coal,false)
            Key(STUDIO,Modifier.width(48.dp),coal,shape=CutCornerShape(7.dp))
        }
        equalizer()
        Row(Modifier.fillMaxWidth().background(k.glass).padding(start=11.dp,end=6.dp,top=7.dp,bottom=3.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Metadata(Modifier.fillMaxWidth(),17,50.dp)
                clock()
            }
            Column {
                Key(QUEUE,Modifier.width(48.dp),ink=k.face.signal)
                Key(LYRICS,Modifier.width(48.dp),ink=k.face.signal)
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Key(GALLERY,Modifier.weight(1f),coal)
            Key(PREV,Modifier.weight(1f),silver,mechanical=true)
            Key(PLAY,Modifier.weight(1.48f),k.accent,mechanical=true)
            Key(NEXT,Modifier.weight(1f),silver,mechanical=true)
            Key(LAB,Modifier.weight(1f),coal,"LAB")
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Type(if(LocalCompactKeys.current) "BX" else "BOOMBOX",k.ink,13,Modifier.padding(end=10.dp),sans,true,1.3f)
            Source(Modifier.weight(1f),k.ink)
        }
    }
    Type("Representação ilustrativa",silver,11,Modifier.padding(top=6.dp))
}

@Composable
private fun RetroDeck.Module(content: @Composable ColumnScope.()->Unit) {
    Column(case(RoundedCornerShape(4.dp)).drawWithCache {
        val gap=7.dp.toPx()
        onDrawBehind {
            for(x in listOf(gap,size.width-gap)) for(y in listOf(gap,size.height-gap)) {
                drawCircle(k.edge,2.1.dp.toPx(),Offset(x,y))
                drawLine(k.body,Offset(x-2f,y),Offset(x+2f,y))
            }
        }
    }.padding(horizontal=14.dp,vertical=8.dp),content=content)
}

@Composable
private fun RetroDeck.Tower() {
    val button=lerp(k.body,k.ink,.13f)
    val bezel=RoundedCornerShape(2.dp)
    Module {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(MENU,Modifier.width(48.dp))
            Type(if(LocalCompactKeys.current) "HI-FI" else "ASTRALY   /   HI-FI",k.ink,13,Modifier.weight(1f),mono,true,1f)
            Key(STUDIO,Modifier.width(48.dp))
            Key(GALLERY,Modifier.width(48.dp))
        }
        Column(Modifier.fillMaxWidth().background(k.glass,bezel).padding(horizontal=10.dp,vertical=6.dp)) {
            Metadata(Modifier.fillMaxWidth(),16,56.dp)
            info?.takeIf { it.isNotBlank() }?.let { Type(it,k.face.signal,11,font=mono,lines=2) }
            clock()
        }
        Row(Modifier.padding(top=7.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            Key(PREV,Modifier.weight(1f),button,shape=bezel)
            Key(PLAY,Modifier.weight(1.35f),k.accent,shape=bezel)
            Key(NEXT,Modifier.weight(1f),button,shape=bezel)
            Key(QUEUE,Modifier.weight(1f),button,shape=bezel)
            Key(LYRICS,Modifier.weight(1f),button,shape=bezel)
        }
    }
    Spacer(Modifier.height(5.dp))
    Module {
        if(k.style.meters) {
            Box(Modifier.fillMaxWidth().aspectRatio(k.kind.ratio),Alignment.Center) {
                mechanism(Modifier.fillMaxSize())
                signal(Modifier.fillMaxWidth(.82f).fillMaxHeight(.66f))
            }
        }
        equalizer()
    }
    Spacer(Modifier.height(5.dp))
    Module {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Source(Modifier.weight(1f),k.ink)
            Key(LAB,Modifier.width(88.dp))
        }
        VolumeStrip(Modifier.fillMaxWidth(),coal,true)
    }
}

@Composable
private fun RetroDeck.Monitor() {
    val cabinet=RoundedCornerShape(24.dp,24.dp,11.dp,11.dp)
    val rim=RoundedCornerShape(21.dp)
    val green=k.phosphor
    Column(case(cabinet).padding(start=13.dp,end=13.dp,top=13.dp)) {
        Column(Modifier.fillMaxWidth().clip(rim).background(k.glass)
            .border(4.dp,coal,rim).scanLines(k).padding(14.dp)) {
            Type(if(LocalCompactKeys.current) "ASTRALY  /  VFD" else "ASTRALY  /  VFD SYSTEM",green,12,font=mono,bold=true,tracking=1.4f)
            Source(Modifier.fillMaxWidth())
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(green.copy(.35f)))
            Metadata(Modifier.fillMaxWidth().padding(vertical=8.dp),17,prefix="> ",showAlbum=true)
            if(k.style.meters) Box(Modifier.fillMaxWidth().heightIn(min=100.dp).aspectRatio(2.35f).clipToBounds(),Alignment.Center) {
                signal(Modifier.fillMaxSize().drawWithCache {
                    val grid=Path()
                    for(i in 0..16) {
                        val x=size.width*i/16
                        grid.moveTo(x,0f); grid.lineTo(x,size.height)
                    }
                    for(i in 0..6) {
                        val y=size.height*i/6
                        grid.moveTo(0f,y); grid.lineTo(size.width,y)
                    }
                    onDrawBehind { drawPath(grid,green.copy(.14f),style=Stroke(.8.dp.toPx())) }
                })
            }
            clock()
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(GALLERY,Modifier.width(48.dp))
            Canvas(Modifier.weight(1f).height(14.dp)) {
                val n=(size.width/6.dp.toPx()).toInt().coerceAtLeast(1)
                repeat(n) { i ->
                    val x=(i+.5f)*size.width/n
                    drawLine(coal.copy(.65f),Offset(x,0f),Offset(x,size.height),2.dp.toPx(),StrokeCap.Round)
                }
            }
            Key(STUDIO,Modifier.width(48.dp))
        }
    }
    Spacer(Modifier.fillMaxWidth(.52f).height(14.dp).background(lerp(k.body,Color.Black,.42f)))
    Column(case(CutCornerShape(7.dp)).padding(7.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Key(MENU,Modifier.weight(1f),coal,"ÍNDICE",mechanical=true)
            Key(SEARCH,Modifier.weight(1f),coal,"BUSCAR",mechanical=true)
            Key(LAB,Modifier.weight(1f),coal,"SINAL",mechanical=true)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Key(QUEUE,Modifier.weight(1f),coal)
            Key(PREV,Modifier.weight(1f),coal,mechanical=true)
            Key(PLAY,Modifier.weight(1.55f),k.accent,mechanical=true)
            Key(NEXT,Modifier.weight(1f),coal,mechanical=true)
            Key(LYRICS,Modifier.weight(1f),coal)
        }
    }
}

@Composable
private fun RetroDeck.Jukebox() {
    val gold=Color(0xffedb965)
    val enamel=Color(0xff401524)
    val arch=remember {
        GenericShape { s,_ ->
            val rise=s.width/2.5f
            moveTo(0f,rise)
            cubicTo(0f,-rise*.33f,s.width,-rise*.33f,s.width,rise)
            lineTo(s.width,s.height-s.width*.04f)
            quadraticTo(s.width,s.height,s.width-s.width*.04f,s.height)
            lineTo(s.width*.04f,s.height)
            quadraticTo(0f,s.height,0f,s.height-s.width*.04f)
            close()
        }
    }
    Column(case(arch).border(1.dp,gold,arch).drawWithCache {
        val rail=size.width/32
        onDrawBehind {
            for(x in listOf(rail,size.width-rail)) {
                drawLine(k.light,Offset(x,size.width*.38f),Offset(x,size.height-rail*2),rail,StrokeCap.Round)
                drawLine(ivory,Offset(x,size.width*.38f),Offset(x,size.height-rail*2),1.dp.toPx())
                drawCircle(gold,rail*.58f,Offset(x,size.height-rail*2))
                drawCircle(enamel,rail*.25f,Offset(x,size.height-rail*2))
            }
        }
    },horizontalAlignment=Alignment.CenterHorizontally) {
        mechanism(Modifier.fillMaxWidth().aspectRatio(k.kind.ratio))
        Column(Modifier.fillMaxWidth(.875f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Key(MENU,Modifier.width(48.dp))
                Type("Jukebox",k.ink,if(LocalCompactKeys.current) 16 else 23,Modifier.weight(1f),FontFamily.Serif,true,1.2f,center=true)
                Key(STUDIO,Modifier.width(48.dp))
            }
            catalogue()
            Row(Modifier.padding(vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                Key(ARTISTS,Modifier.weight(1f),ivory,"A · Artistas",mechanical=true)
                Key(ALBUMS,Modifier.weight(1f),ivory,"B · Álbuns",mechanical=true)
                Key(QUEUE,Modifier.weight(1f),ivory,"C · Fila",mechanical=true)
            }
            Column(Modifier.fillMaxWidth().background(k.glass,RoundedCornerShape(10.dp))
                .border(1.dp,gold,RoundedCornerShape(10.dp)).padding(horizontal=10.dp,vertical=6.dp)) {
                Metadata(Modifier.fillMaxWidth(),18,52.dp)
                clock()
            }
            Row(Modifier.padding(vertical=8.dp).background(enamel,CircleShape).padding(vertical=4.dp),
                horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                Key(LYRICS,Modifier.weight(1f),ink=ivory)
                Key(PREV,Modifier.weight(1f),ink=gold)
                Box(Modifier.border(1.dp,gold,CircleShape).padding(4.dp)) {
                    Key(PLAY,Modifier.size(48.dp),k.accent,shape=CircleShape)
                }
                Key(NEXT,Modifier.weight(1f),ink=gold)
                Key(GALLERY,Modifier.weight(1f),ink=ivory)
            }
            Source(Modifier.fillMaxWidth().padding(horizontal=4.dp),k.ink)
        }
    }
}

// The same NavHost stays mounted as the home deck opens a full-height directory.
@Composable
internal fun RetroDeck.Navigation(home: Boolean,title: String,back: ()->Unit,player: ()->Unit,
                                  screen: @Composable ()->Unit) {
    val typing=WindowInsets.ime.getBottom(LocalDensity.current)>0
    BoxWithConstraints(Modifier.fillMaxSize(),Alignment.Center) {
        val shape=when(k.kind) {
            TAPE -> RoundedCornerShape(8.dp,8.dp,24.dp,8.dp)
            MD -> RoundedCornerShape(30.dp,10.dp,30.dp,10.dp)
            VINYL -> RoundedCornerShape(8.dp)
            REELS,RACK -> RoundedCornerShape(4.dp)
            BOOM -> CutCornerShape(10.dp)
            CRT -> RoundedCornerShape(22.dp,22.dp,8.dp,8.dp)
            JUKE -> RoundedCornerShape(38.dp,38.dp,12.dp,12.dp)
        }
        val showControls=!home && !typing && maxHeight>=390.dp
        val frame=if(home) Modifier.fillMaxSize() else Modifier
            .widthIn(max=540.dp).fillMaxWidth(.95f).fillMaxHeight(if(maxHeight<560.dp) 1f else .94f)
            .then(case(shape)).padding(if(typing) 6.dp else 11.dp)
        Column(frame,verticalArrangement=Arrangement.spacedBy(if(home || typing) 0.dp else 7.dp)) {
            if(!home && !typing) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick=back),Alignment.Center) {
                    Icon(Icons.Rounded.ChevronLeft,"Voltar",tint=k.ink)
                }
                Type(if(k.kind==CRT) "> "+title.uppercase() else title,k.ink,16,Modifier.weight(1f),font,true,center=true)
                Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick=player),Alignment.Center) {
                    Icon(Icons.Rounded.Home,"Player",tint=k.ink)
                }
            }
            val rim=RoundedCornerShape(when(k.kind) { CRT -> 18.dp; RACK,REELS -> 3.dp; else -> 10.dp })
            val display=if(home) Modifier else Modifier.clip(rim).background(k.glass).border(1.dp,k.edge,rim)
                .scanLines(k).padding(6.dp)
            Box(Modifier.weight(1f).fillMaxWidth().then(display)) { screen() }
            if(showControls) DirectoryKeys()
        }
    }
}

@Composable
private fun RetroDeck.DirectoryKeys() {
    val key=when(k.kind) {
        TAPE,REELS -> silver
        JUKE -> ivory
        MD -> Color(0xff173854)
        VINYL,CRT,BOOM -> coal
        RACK -> lerp(k.body,k.ink,.15f)
    }
    val spring=k.kind==TAPE || k.kind==REELS || k.kind==CRT || k.kind==JUKE
    val profile=when(k.kind) {
        VINYL,MD -> CircleShape
        BOOM -> CutCornerShape(6.dp)
        else -> RoundedCornerShape(3.dp)
    }
    val amp=k.kind==RACK || k.kind==BOOM
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(if(spring) 3.dp else 6.dp)) {
        Key(if(amp) LESS else QUEUE,Modifier.weight(1f))
        Key(PREV,Modifier.weight(1f),key,shape=profile,mechanical=spring)
        Key(PLAY,Modifier.weight(if(k.kind==MD) 1f else 1.35f),k.accent,shape=profile,mechanical=spring)
        Key(NEXT,Modifier.weight(1f),key,shape=profile,mechanical=spring)
        Key(if(amp) MORE else LYRICS,Modifier.weight(1f))
    }
}
