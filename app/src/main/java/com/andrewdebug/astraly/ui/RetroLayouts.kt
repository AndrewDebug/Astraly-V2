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

import androidx.compose.runtime.saveable.rememberSaveable

// ThemedDock and UtilitySheet, adapted to the existing Astraly navigation stack.
// The five destinations never depend on which instrument happens to be open.
internal enum class DeckKey(val label:String,val icon:ImageVector) {
    HOME("Início",Icons.Rounded.Home), SEARCH("Buscar",Icons.Rounded.Search),
    MENU("Biblioteca",Icons.Rounded.LibraryMusic), SETTINGS("Ajustes",Icons.Rounded.Settings),
    GALLERY("Interfaces",Icons.Rounded.Layers), STUDIO("Studio",Icons.Rounded.Tune),
    PLAY("Tocar",Icons.Rounded.PlayArrow), PREV("Anterior",Icons.Rounded.SkipPrevious),
    NEXT("Próxima",Icons.Rounded.SkipNext), EJECT("Ejetar",Icons.Rounded.Eject),
    SIDE("Lado A",Icons.Rounded.SwapHoriz), LESS("Diminuir volume",Icons.Rounded.Remove),
    MORE("Aumentar volume",Icons.Rounded.Add), SOURCE("Astraly Connect",Icons.Rounded.Cast),
    QUEUE("Fila",Icons.AutoMirrored.Rounded.QueueMusic), LYRICS("Letras",Icons.Rounded.Lyrics),
    SONG("Opções da faixa",Icons.Rounded.MoreHoriz), LAB("Audio Lab",Icons.Rounded.Equalizer),
    SHUFFLE("Aleatório",Icons.Rounded.Shuffle), REPEAT("Repetir",Icons.Rounded.Repeat),
    DOWNLOAD("Baixar",Icons.Rounded.Download), ALBUMS("Álbuns",Icons.Rounded.Album),
    PLAYLISTS("Playlists",Icons.AutoMirrored.Rounded.PlaylistPlay), ARTISTS("Artistas",Icons.Rounded.Person),
    FLOW("Cover Flow",Icons.Rounded.Collections), FILES("Downloads",Icons.Rounded.Folder)
}

internal class DeckTrack(val title:String,val artist:String,val active:Boolean,val play:(()->Unit)?,
    val cover:@Composable (Modifier)->Unit)

internal class RetroDeck(
    val k:RetroKit,val preview:Boolean,val loaded:Boolean,val sideB:Boolean,
    val playing:Boolean,val hasTrack:Boolean,val running:Boolean,val title:String,val artist:String,
    val album:String,val source:String,val status:String,val info:String?,val level:String?,
    val shuffle:Boolean,val repeatMode:Int,val external:Boolean,val downloaded:Boolean,
    val enabled:(DeckKey)->Boolean,val press:(DeckKey)->Unit,val setLevel:(Float)->Unit,
    val art:@Composable (Modifier)->Unit,val clock:@Composable ()->Unit,
    val signal:@Composable (Modifier)->Unit,val equalizer:@Composable ()->Unit,
    val catalogue:@Composable ()->Unit,val queue:@Composable ()->List<DeckTrack>,
    val verses:@Composable ()->Unit,val position:@Composable ()->State<Float>,
    val playbackRate:Float=1f,val inRoom:Boolean=false
) {
    val kind=k.kind
    val font=when(kind) {
        VINYL,JUKE -> FontFamily.Serif
        CRT,RACK,REELS,MD -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    val ground=Color(k.palette.ground)
    val dock=Color(k.palette.dock)
    val accent=k.accent
    val screen=k.glass
    val ink=k.face.text
    val readout=if(kind==MD && k.style.screen==0) Color(0xff6ee7b7) else k.face.signal
    val square=kind==RACK || kind==CRT
    val capsule=kind==MD || kind==JUKE
    val radius=if(square) 0.dp else if(capsule) 30.dp else 9.dp
    fun label(key:DeckKey)=when {
        key==PLAY && playing -> "Pausar"
        key==EJECT && !loaded -> "Inserir"
        key==SIDE && sideB -> "Lado B"
        key==SONG && inRoom -> "Abrir estojo"
        key==SONG && !hasTrack -> "Buscar música"
        key==DOWNLOAD && downloaded -> "Downloads"
        key==REPEAT && repeatMode==1 -> "Repetir faixa"
        else -> key.label
    }
}

private val destinations=listOf(HOME,SEARCH,MENU,SETTINGS,GALLERY)
internal val deckMono=FontFamily.Monospace
internal val deckSilver=Color(0xffe4e4e7)
internal val deckBlack=Color(0xff09090b)

@Composable
internal fun Stamp(text:String,c:Color,pt:Int,m:Modifier=Modifier,font:FontFamily=FontFamily.SansSerif,
                   bold:Boolean=false,tracking:Float=0f,lines:Int=1,center:Boolean=false) {
    BasicText(text,m,style=TextStyle(color=c,fontFamily=font,fontSize=pt.sp,lineHeight=(pt*1.28f).sp,
        fontWeight=if(bold) FontWeight.Bold else FontWeight.Normal,letterSpacing=tracking.sp,
        textAlign=if(center) TextAlign.Center else TextAlign.Start),maxLines=lines,overflow=TextOverflow.Ellipsis)
}

internal fun RetroDeck.tap(key:DeckKey)=if(preview) Modifier else Modifier.clickable(
    enabled=enabled(key),role=Role.Button,onClickLabel=label(key)) { press(key) }

@Composable
internal fun RetroDeck.Key(key:DeckKey,m:Modifier,fill:Color=Color.Transparent,
                           text:String?=null,shape:Shape=RoundedCornerShape(5.dp),
                           tint:Color=if(fill.alpha==0f) accent else contrast(fill),
                           rim:Color=tint.copy(.19f),stack:Boolean=false,mechanical:Boolean=false,
                           tab:Boolean=false,selectedTab:Boolean=false) {
    val source=remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val depth by animateFloatAsState(if(down) 1f else 0f,tween(if(k.moving) 85 else 0),label="Tecla")
    val active=enabled(key)
    val fg=if(active || preview) tint else tint.copy(.45f)
    val actual=if(tab || fill.alpha==0f) shape else when(k.style.keys) {
        1 -> RoundedCornerShape(2.dp)
        2 -> CircleShape
        else -> shape
    }
    val icon=when {
        key==PLAY && playing -> Icons.Rounded.Pause
        key==REPEAT && repeatMode==1 -> Icons.Rounded.RepeatOne
        key==EJECT && !loaded -> Icons.Rounded.Add
        key==DOWNLOAD && downloaded -> Icons.Rounded.DownloadDone
        key==SONG && inRoom -> ALBUMS.icon
        key==SONG && !hasTrack -> SEARCH.icon
        else -> key.icon
    }
    val input=if(preview) Modifier else Modifier.semantics {
        if(tab) selected=selectedTab
        if(key==SHUFFLE || key==REPEAT) stateDescription=if(if(key==SHUFFLE) shuffle else repeatMode!=0) "Ativo" else "Desativado"
    }.clickable(source,null,active,role=if(tab) Role.Tab else Role.Button) { press(key) }
    Box(m.heightIn(min=48.dp).then(input).clip(actual).background(fill).border(1.dp,rim,actual)
        .drawWithContent {
            if(mechanical) {
                val lip=(3f-2f*depth).dp.toPx()
                drawRect(Color.Black.copy(.21f),Offset(0f,size.height-lip),Size(size.width,lip))
            }
            drawRect(tint.copy(.14f*depth))
            translate(0f,depth*1.5.dp.toPx()) { this@drawWithContent.drawContent() }
        }.padding(horizontal=2.dp,vertical=4.dp),Alignment.Center) {
        val symbol:@Composable ()->Unit={
            Icon(icon,if(text==null) label(key) else null,Modifier.size(
                if(tab || stack) 18.dp else if(key==PLAY) 26.dp else 21.dp),tint=fg)
        }
        if(text==null) symbol()
        else if(stack) Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp)) {
            symbol()
            Stamp(text,fg,if(tab) 11 else 10,font=if(square) deckMono else FontFamily.SansSerif,bold=true,center=true,lines=2)
        } else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            symbol()
            Stamp(text,fg,12,Modifier.weight(1f,false),if(square) deckMono else FontFamily.SansSerif,true,lines=2)
        }
    }
}

@Composable
private fun RetroDeck.Dock(active:DeckKey?) {
    val shape=RoundedCornerShape(radius)
    BoxWithConstraints(Modifier.widthIn(max=680.dp).fillMaxWidth().padding(horizontal=6.dp,vertical=5.dp)
        .background(dock,shape).border(1.dp,accent.copy(.47f),shape).padding(5.dp)) {
        // Use measured text widths, including non-linear accessibility scaling.
        val ruler=androidx.compose.ui.text.rememberTextMeasurer()
        val style=TextStyle(fontSize=11.sp,fontWeight=FontWeight.Bold,fontFamily=if(square) deckMono else FontFamily.SansSerif)
        val widths=destinations.map { key ->
            maxOf(48f,ruler.measure(key.label,style).size.width/LocalDensity.current.density+10f)
        }
        val rows=when {
            widths.sum()+16<=maxWidth.value -> listOf(destinations)
            widths.take(3).sum()+8<=maxWidth.value -> listOf(destinations.take(3),destinations.drop(3))
            else -> listOf(destinations.take(2),destinations.slice(2..3),destinations.takeLast(1))
        }
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            for(row in rows) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                for(key in row) {
                    val on=key==active
                    val fill=if(on) accent else lerp(dock,Color.White,.055f)
                    Key(key,Modifier.weight(widths[destinations.indexOf(key)]),fill,key.label,
                        RoundedCornerShape(radius),if(on) contrast(fill) else if(square) accent else Color(0xffe6eaf1),
                        if(on) Color.White.copy(.36f) else accent.copy(.25f),
                        stack=true,mechanical=!square && !capsule,tab=true,selectedTab=on)
                }
            }
        }
    }
}

@Composable
internal fun RetroDeck.Navigation(active:DeckKey?,caption:String,back:()->Unit,screenContent:@Composable ()->Unit) {
    val ime=!preview && WindowInsets.ime.getBottom(LocalDensity.current)>0
    val home=active==HOME
    BoxWithConstraints(Modifier.fillMaxSize().background(ground),Alignment.Center) {
        val tight=maxHeight<420.dp || maxHeight<550.dp && LocalDensity.current.fontScale>1.4f
        Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
            if(!home && !ime) Row(Modifier.widthIn(max=780.dp).fillMaxWidth().padding(horizontal=6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.heightIn(min=48.dp).clickable(role=Role.Button,onClick=back).padding(end=7.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ChevronLeft,null,tint=accent)
                    Stamp("Voltar",accent,13,bold=true)
                }
                Stamp(caption,Color.White,16,Modifier.weight(1f).padding(horizontal=4.dp),font,true,lines=2,center=true)
                Key(HOME,Modifier.widthIn(min=68.dp),dock,"Player",tint=Color.White)
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(),Alignment.Center) {
                Box(if(home) Modifier.fillMaxSize() else Modifier.widthIn(max=780.dp).fillMaxSize()
                    .padding(horizontal=8.dp).background(screen,RoundedCornerShape(if(square) 0.dp else 10.dp))
                    .clipToBounds().padding(horizontal=5.dp)) { screenContent() }
            }
            if(!home && !ime && !tight && hasTrack) {
                Row(Modifier.widthIn(max=740.dp).fillMaxWidth().padding(horizontal=10.dp,vertical=3.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).then(tap(HOME)).heightIn(min=48.dp),verticalArrangement=Arrangement.Center) {
                        Stamp(title,Color.White,14,bold=true)
                        Stamp(artist,Color.LightGray,12)
                    }
                    Key(PREV,Modifier.width(48.dp))
                    Key(PLAY,Modifier.width(52.dp),accent,shape=RoundedCornerShape(radius))
                    Key(NEXT,Modifier.width(48.dp))
                }
            }
            if(!ime) Dock(active)
        }
    }
}

@Composable
internal fun RetroDeck.Instrument() {
    when(kind) {
        TAPE -> Portable()
        MD -> MiniDisc()
        VINYL -> Plinth()
        REELS -> Recorder()
        BOOM -> Boombox()
        RACK -> Amplifier()
        CRT -> Terminal()
        JUKE -> Jukebox()
    }
}

@Composable
internal fun RetroDeck.Surface() {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(),Alignment.TopCenter) {
        val dual=maxWidth>=730.dp && LocalDensity.current.fontScale<1.6f
        val width=minOf(maxWidth,if(dual) 1056.dp else 522.dp)
        val scroll=rememberScrollState()
        Column(Modifier.width(width).fillMaxHeight().verticalScroll(scroll,enabled=!preview)
            .heightIn(min=maxHeight).padding(horizontal=12.dp,vertical=6.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp,Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).then(tap(SOURCE)).heightIn(min=48.dp),verticalArrangement=Arrangement.Center) {
                    val name=when(kind) {
                        TAPE -> "CASSETTE  •  M90"
                        MD -> "NET MD  //  Y2K"
                        VINYL -> "Walnut Turntable"
                        REELS -> "MASTER TAPE  //  RT"
                        BOOM -> "BLASTER 84"
                        RACK -> "ASTRALY  //  HI-FI RACK"
                        CRT -> ">_ VFD AUDIO TERMINAL"
                        JUKE -> "Jukebox Diner ’58"
                    }
                    Stamp(name,accent,if(kind==VINYL || kind==JUKE || kind==BOOM) 20 else 15,
                        Modifier.padding(end=6.dp),font,bold=true,tracking=.6f,lines=2)
                    Stamp("Fonte · "+source+"   ›",Color(0xffc7ccd4),12,lines=2)
                }
                Key(STUDIO,Modifier.widthIn(min=80.dp),dock,"Studio",RoundedCornerShape(radius),Color.White)
            }
            if(dual) Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                val fraction=when(kind) { MD -> .5f; JUKE -> .43f; else -> .58f }
                Column(Modifier.weight(fraction)) { Instrument() }
                Box(Modifier.weight(1-fraction)) { Index(large=true) }
            } else {
                Instrument()
                Index(large=false)
            }
            if(kind==JUKE && !preview) catalogue()
            if(kind in listOf(TAPE,MD,VINYL,REELS,JUKE) && !preview)
                Stamp("Mídia ilustrativa",Color(0xffabb4c2),11,Modifier.fillMaxWidth(),font,center=true)
        }
    }
}

@Composable
private fun RetroDeck.Index(large:Boolean) {
    val items=queue()
    var lyric by rememberSaveable(kind) { mutableStateOf(false) }
    val shape=RoundedCornerShape(when { square -> 0.dp; kind==TAPE -> 20.dp; else -> 12.dp })
    val name=when(kind) {
        TAPE -> "Fitas na fila"
        MD -> "Fila do MD"
        VINYL -> "Fila de faixas"
        REELS -> "Fila da sessão"
        JUKE -> "Fila da Jukebox"
        BOOM -> "Fila de reprodução"
        RACK -> "02  //  FILA"
        CRT -> "ÍNDICE DA FILA"
    }
    val module=kind==RACK || kind==CRT
    val columns=if(kind==JUKE && LocalDensity.current.fontScale<1.3f) 2 else 1
    val pane=if(kind==MD && k.style.screen==0) Color(0xff020617) else screen
    val edge=if(kind==JUKE) Color(0xffb74266) else lerp(pane,accent,.36f)
    Column(Modifier.fillMaxWidth().background(pane,shape).border(if(kind==JUKE) 2.dp else 1.dp,edge,shape)
        .padding(horizontal=10.dp,vertical=5.dp)) {
        if(module) {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).then(tap(QUEUE)),verticalAlignment=Alignment.CenterVertically) {
                Stamp(name,readout,13,Modifier.weight(1f).padding(end=6.dp),deckMono,true,lines=2)
                Stamp("Abrir fila  ›",ink,12,font=deckMono)
            }
        } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            for(tab in listOf(false,true)) {
                val on=tab==lyric
                val tabShape=RoundedCornerShape(if(kind==REELS) 3.dp else 8.dp)
                val bg=if(!on) Color.Transparent else if(kind==JUKE) Color(0xffbe123c) else accent
                val input=if(preview) Modifier else Modifier.clickable(role=Role.Tab) { lyric=tab }
                Box(Modifier.weight(if(tab) 1f else 1.6f).heightIn(min=48.dp).semantics { selected=on }
                    .then(input).padding(vertical=5.dp).background(bg,tabShape).padding(6.dp),Alignment.Center) {
                    Stamp(if(tab) "Letras" else name,if(on) contrast(bg) else ink,13,font=font,bold=true,lines=2,center=true)
                }
            }
        }
        DeckDivider(edge)
        if(!lyric || module) {
            if(items.isEmpty()) Key(SEARCH,Modifier.fillMaxWidth(),text="Buscar música",tint=ink)
            // One vertical gesture scrolls the whole player. Leave the full
            // queue to its dedicated page and never crop a half-visible row.
            else Column(Modifier.fillMaxWidth().padding(vertical=4.dp),
                verticalArrangement=Arrangement.spacedBy(4.dp)) {
                val count=when { kind==JUKE -> 12; large -> 6; else -> 2 }
                for(start in 0 until minOf(items.size,count) step columns) {
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        repeat(columns) { i ->
                            val n=start+i
                            val track=items.getOrNull(n)
                            if(track==null) Spacer(Modifier.weight(1f))
                            else QueueRow(track,n,Modifier.weight(1f))
                        }
                    }
                }
            }
            if(!module) Key(QUEUE,Modifier.fillMaxWidth(),text="Abrir fila",tint=ink,rim=Color.Transparent)
        }
        if(module || lyric) {
            if(module) DeckDivider(edge)
            if(!hasTrack) Stamp("Escolha uma música para ver a letra",ink,14,Modifier.fillMaxWidth().padding(8.dp),lines=3,center=true)
            else Key(LYRICS,Modifier.fillMaxWidth(),text=if(kind==RACK) "03  //  Letras sincronizadas" else "Abrir letras",
                tint=readout,rim=Color.Transparent)
            if(hasTrack && !preview) verses()
        }
    }
}

@Composable
private fun DeckDivider(color:Color) {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun RetroDeck.QueueRow(row:DeckTrack,index:Int,m:Modifier) {
    val juke=kind==JUKE
    val number=if(juke) (if(index<6) "A" else "B")+(index%6+1) else (index+1).toString().padStart(2,'0')
    val bright=kind==MD || square
    val fill=when {
        bright && row.active -> accent
        juke -> if(row.active) Color(0xff831034) else Color(0xff460e21)
        row.active -> lerp(screen,accent,.19f)
        else -> Color.Transparent
    }
    val fg=if(juke) Color.White else if(row.active && bright) contrast(accent) else ink
    val shape=RoundedCornerShape(if(square) 0.dp else 7.dp)
    val input=if(preview || row.play==null) Modifier else Modifier.clickable(role=Role.Button,
        onClickLabel=if(row.active) "Opções da faixa" else "Tocar",onClick=row.play)
    Row(m.clip(shape).background(fill).border(1.dp,if(row.active) accent else if(juke) Color(0xff9f1239) else Color.Transparent,shape)
        .then(input).heightIn(min=50.dp).padding(6.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        if(kind==VINYL) row.cover(Modifier.size(38.dp).clip(RoundedCornerShape(4.dp)))
        else Stamp(if(kind==CRT) "[$number]" else number,if(juke) Color.White else fg,
            11,if(juke) Modifier.background(Color(0xffbe123c),RoundedCornerShape(3.dp)).padding(4.dp) else Modifier,deckMono,true)
        Column(Modifier.weight(1f)) {
            Stamp(row.title,fg,13,font=font,bold=true)
            if(row.artist.isNotBlank()) Stamp(row.artist,fg.copy(.78f),11,font=font)
        }
        if(!juke && row.active) Icon(Icons.Rounded.MoreHoriz,"Opções da faixa",Modifier.size(20.dp),tint=fg)
        else if(!juke && row.play!=null) Icon(Icons.Rounded.PlayArrow,"Tocar",Modifier.size(18.dp),tint=fg)
    }
}
