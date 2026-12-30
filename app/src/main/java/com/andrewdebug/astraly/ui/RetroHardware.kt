package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.DeckKey.*
import com.andrewdebug.astraly.ui.RetroKind.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.*

// Geometry and phase ratios ported from RetroAnimatedParts.tsx, fa7ba95.
// No timers run in the gallery, with reduced motion, or off the visible page.
@Composable
private fun RetroDeck.motor(modifier:Modifier,period:Float,draw: @Composable (Modifier,State<Float>)->Unit) {
    var visible by remember { mutableStateOf(false) }
    val run=running && loaded && k.moving && visible && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val rate=animateFloatAsState(if(run) playbackRate*k.style.speed/100f else 0f,
        tween(if(kind==VINYL && visible && k.moving) 540 else 0),label="Velocidade")
    val rotating=run || (kind==VINYL && visible && k.moving && rate.value>0f)
    val angle=remember(kind) { mutableFloatStateOf(0f) }
    LaunchedEffect(rotating,period) {
        if(!rotating) return@LaunchedEffect
        var stamp=withFrameNanos { it }
        while(true) withFrameNanos { now ->
            angle.floatValue=(angle.floatValue+(now-stamp).coerceIn(0L,80000000L)*.00000036f*rate.value/period)%360f
            stamp=now
        }
    }
    draw(modifier.onGloballyPositioned { visible=!it.boundsInWindow().isEmpty },angle)
}

@Composable
private fun RetroDeck.panel(radius:Int,bolts:Boolean=false,base:Color=k.body,end:Color=if(k.style.finish==0)
    Color(k.palette.bottom) else lerp(k.body,Color.Black,.12f)):Modifier {
    val shape=RoundedCornerShape(radius.dp)
    val edge=when(kind) {
        VINYL -> Color(0xff916338)
        CRT -> accent.copy(.5f)
        else -> lerp(base,contrast(base),.36f)
    }
    return Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(base,end)))
        .then(vectorShell(Color.Transparent,Color.Transparent,contrast(base),k.style.pattern,32,106,0f))
        .border(1.4.dp,edge,shape).drawWithCache {
            val s=10.dp.toPx()
            onDrawBehind {
                if(bolts) for(x in listOf(s,size.width-s)) for(y in listOf(s,size.height-s)) {
                    val p=Offset(x,y)
                    drawCircle(deckBlack.copy(.5f),s*.39f,p)
                    drawCircle(if(kind==VINYL) accent else Color(0xff94a3b8),s*.29f,p)
                    drawLine(deckBlack,p-Offset(s*.13f,s*.13f),p+Offset(s*.13f,s*.13f),s*.09f)
                }
            }
        }
}

@Composable
private fun RetroDeck.Song(m:Modifier,c:Color,pt:Int=17,sub:Color=c.copy(.78f),center:Boolean=false) {
    val slide=if(k.moving && !preview && playing) Modifier.basicMarquee(iterations=2,initialDelayMillis=1200) else Modifier
    Column(m.heightIn(min=48.dp).then(tap(SONG)),verticalArrangement=Arrangement.Center,
        horizontalAlignment=if(center) Alignment.CenterHorizontally else Alignment.Start) {
        Stamp(title,c,pt,slide,font,true)
        Stamp(artist+if(album.isNotBlank() && kind in listOf(VINYL,CRT)) " · $album" else "",sub,13,slide,font)
    }
}

@Composable
private fun RetroDeck.Level(m:Modifier,fg:Color) {
    val volume=(level?.removeSuffix("%")?.toFloatOrNull() ?: 0f)/100
    val change by rememberUpdatedState(setLevel)
    val control=if(preview || !enabled(MORE)) Modifier else Modifier.semantics {
        contentDescription="Volume de mídia"
        progressBarRangeInfo=ProgressBarRangeInfo(volume,0f..1f)
        setProgress { change(it); true }
    }.instrumentKeys(step = { change((volume + it * .05f).coerceIn(0f,1f)) })
        .pointerInput(Unit) { detectTapGestures { change(it.x/size.width.coerceAtLeast(1)) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures { p,_ -> p.consume(); change(p.position.x/size.width.coerceAtLeast(1)) }
        }
    Row(m.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp,"Volume",Modifier.size(17.dp),tint=fg)
        Canvas(Modifier.weight(1f).height(48.dp).then(control)) {
            val pitch=size.width/12
            repeat(12) { i ->
                val tone=when { i>9 -> Color(0xfffb7185); i>6 -> Color(0xfffbbf24); else -> Color(0xff34d399) }
                drawRoundRect(if(volume*12>i) tone.copy(.5f+.005f*k.style.light) else fg.copy(.18f),Offset(i*pitch,center.y-8.dp.toPx()),
                    Size(pitch*.78f,6.dp.toPx()),CornerRadius(1.dp.toPx()))
            }
            val y=center.y+6.dp.toPx()
            drawLine(fg.copy(.24f),Offset(0f,y),Offset(size.width,y),3.dp.toPx(),StrokeCap.Round)
            drawLine(accent,Offset(0f,y),Offset(size.width*volume,y),3.dp.toPx(),StrokeCap.Round)
            drawCircle(fg,4.dp.toPx(),Offset(size.width*volume,y))
        }
        Stamp(level ?: "—",fg,11,font=deckMono)
    }
}

@Composable
private fun RetroDeck.Counter() {
    Row(Modifier.fillMaxWidth().background(screen,RoundedCornerShape(if(square) 0.dp else 6.dp))
        .padding(start=9.dp,end=3.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if(hasTrack) clock() else Key(SEARCH,Modifier.fillMaxWidth(),text="Buscar música",tint=ink)
        }
        if(hasTrack && !external && !inRoom) Key(DOWNLOAD,Modifier.width(48.dp),tint=readout,rim=Color.Transparent)
        if(hasTrack) Key(SONG,Modifier.width(48.dp),tint=ink,rim=Color.Transparent)
    }
}

@Composable
private fun RetroDeck.DialRow() {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically) {
        val base=if(kind==VINYL) Color(0xff451f0b) else deckSilver
        val ring=if(kind==VINYL) accent.copy(.6f) else Color.White.copy(.7f)
        Key(PREV,Modifier.size(48.dp),base,shape=CircleShape,rim=ring)
        Key(PLAY,Modifier.size(if(kind==MD) 64.dp else 56.dp),accent,shape=CircleShape,rim=ring)
        Key(NEXT,Modifier.size(48.dp),base,shape=CircleShape,rim=ring)
    }
}

@Composable
private fun RetroDeck.Keys() {
    val base=if(kind==CRT) screen else deckSilver
    val fg=if(kind==CRT) readout else deckBlack
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        for(key in listOf(PREV,PLAY,NEXT)) {
            Key(key,Modifier.weight(if(key==PLAY) 1.8f else 1f),
                if(key==PLAY) accent else base,if(key==PLAY) label(key) else null,
                RoundedCornerShape(if(kind==CRT) 0.dp else 4.dp),if(key==PLAY) contrast(accent) else fg,
                mechanical=kind!=CRT)
        }
    }
}

@Composable
private fun RetroDeck.Bay(content:@Composable ()->Unit) {
    val slide=animateFloatAsState(if(loaded) 0f else -1f,tween(k.duration),label="Compartimento")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(deckBlack),Alignment.Center) {
        if(!loaded) Key(EJECT,Modifier.widthIn(min=116.dp),accent,"Inserir")
        Box(Modifier.graphicsLayer {
            translationY=size.height*slide.value
            alpha=1f+slide.value
        }.then(if(!loaded) Modifier.clearAndSetSemantics {} else Modifier)) { content() }
    }
}

@Composable
private fun TapeReel(m:Modifier,angle:State<Float>) {
    Canvas(m.aspectRatio(1f)) {
        val u=size.width/64
        rotate(angle.value) {
            drawCircle(Color(0xff18181b),29*u)
            drawCircle(Color(0xff52525b),29*u,style=Stroke(2*u))
            repeat(19) { i -> drawArc(Color(0xff71717a),i*360f/19,9f,false,
                center-Offset(18*u,18*u),Size(36*u,36*u),style=Stroke(u)) }
            drawCircle(deckSilver,10*u)
            repeat(6) { i -> rotate(i*60f) {
                drawRoundRect(deckSilver,center-Offset(1.5f*u,13*u),Size(3*u,6*u),CornerRadius(u))
            } }
        }
    }
}

@Composable
internal fun RetroDeck.Portable() {
    val largeText=LocalDensity.current.fontScale>1.25f
    Column(panel(24,true).padding(horizontal=16.dp,vertical=19.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            for(key in listOf(PREV,PLAY,NEXT,LYRICS)) {
                val fill=when { key==LYRICS -> Color(0xffc2410c); key==PLAY && playing -> accent; else -> Color(0xfff4f4f5) }
                val caption=if(largeText && key!=LYRICS) null else label(key)
                Key(key,Modifier.weight(1f),fill,caption,RoundedCornerShape(5.dp,5.dp,11.dp,11.dp),stack=true,mechanical=true)
            }
        }
        Bay {
            Column(Modifier.fillMaxWidth().background(Color(0xff18181b))
                .border(3.dp,Color(0xff71717a),RoundedCornerShape(12.dp)).padding(12.dp)
                .background(Color(0xfff4ebd9),RoundedCornerShape(9.dp)).padding(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Stamp(if(largeText) "IV • 90" else "IV • METAL 90",Color(0xfff4ebd9),10,Modifier.background(deckBlack,RoundedCornerShape(3.dp))
                        .padding(4.dp),deckMono,true)
                    Stamp(artist,deckBlack,12,Modifier.weight(1f).padding(horizontal=6.dp),deckMono)
                    if(k.style.sides) Stamp(if(sideB) "B" else "A",deckBlack,13,
                        Modifier.border(1.dp,deckBlack,RoundedCornerShape(3.dp)).padding(horizontal=6.dp),deckMono,true)
                }
                Spacer(Modifier.fillMaxWidth().padding(vertical=6.dp).height(1.dp).background(Color(0xffa1a1aa)))
                Stamp(title,deckBlack,16,Modifier.padding(bottom=8.dp),bold=true)
                motor(Modifier.fillMaxWidth(),2.2f) { mod,angle ->
                    Row(mod.clip(RoundedCornerShape(7.dp)).background(deckBlack).drawWithCache {
                        val pitch=24.dp.toPx()
                        onDrawBehind {
                            var x=(angle.value/360f*3%1-1)*pitch
                            while(x<size.width) {
                                drawLine(accent.copy(.64f),Offset(x,size.height-5.dp.toPx()),
                                    Offset(x+pitch/2,size.height-5.dp.toPx()),1.7.dp.toPx())
                                x+=pitch
                            }
                        }
                    }.padding(horizontal=12.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.SpaceEvenly) {
                        TapeReel(Modifier.weight(1f).widthIn(max=60.dp),angle)
                        Box(Modifier.weight(1.24f).padding(horizontal=8.dp).aspectRatio(1f)
                            .border(1.dp,Color.Gray,RoundedCornerShape(5.dp)),Alignment.Center) {
                            if(hasTrack) art(Modifier.fillMaxSize()) else Icon(SEARCH.icon,null,tint=accent)
                        }
                        TapeReel(Modifier.weight(1f).widthIn(max=60.dp),angle)
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(k.style.meters) signal(Modifier.weight(1f).height(76.dp))
            Column(Modifier.weight(1.3f)) {
                Stamp(status,k.ink,12,font=deckMono,bold=true)
                Level(Modifier.fillMaxWidth(),k.ink)
            }
        }
        Counter()
        Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            Key(EJECT,Modifier.weight(1f),dock,label(EJECT))
            if(k.style.sides) Key(SIDE,Modifier.weight(1f),dock,label(SIDE))
        }
    }
}

@Composable
internal fun RetroDeck.MiniDisc() {
    Column(panel(24).padding(13.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff1e3a5f),Color(0xff132944))),
            RoundedCornerShape(17.dp)).border(1.dp,Color(0x887dd3fc),RoundedCornerShape(17.dp)).padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(.39f)) {
                    Bay {
                        motor(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xff082f49))
                            .border(1.6.dp,Color(0xff7dd3fc),RoundedCornerShape(12.dp)),1.8f) { mod,angle ->
                            Box(mod,Alignment.Center) {
                                Canvas(Modifier.fillMaxSize(.81f)) {
                                    rotate(angle.value) {
                                        drawCircle(Brush.sweepGradient(listOf(Color(0xff38bdf8),Color(0xffe0f2fe),
                                            Color(0xff0284c7),Color(0xffbae6fd),Color(0xff38bdf8))))
                                    }
                                    drawCircle(deckSilver,size.width*.25f)
                                }
                                if(hasTrack) art(Modifier.fillMaxWidth(.36f).aspectRatio(1f).clip(CircleShape))
                            }
                        }
                    }
                }
                Column(Modifier.weight(.61f).background(screen,RoundedCornerShape(8.dp))
                    .border(2.dp,Color(0xff334155),RoundedCornerShape(8.dp)).padding(9.dp)) {
                    Stamp(status,readout,11,font=deckMono,lines=2)
                    Song(Modifier.fillMaxWidth(),readout,15)
                    if(k.style.meters) signal(Modifier.fillMaxWidth().height(48.dp))
                }
            }
            Counter()
            DialRow()
            Level(Modifier.fillMaxWidth(),Color(0xffe0f2fe))
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(EJECT,Modifier.weight(1f),dock,label(EJECT),CircleShape)
            Stamp("MiniDisc",k.ink,17,Modifier.weight(1f),bold=true,center=true)
        }
    }
}

@Composable
private fun RetroDeck.Platter(m:Modifier) {
    motor(m.aspectRatio(1f),if(kind==VINYL) 1.8f else 4f) { mod,angle ->
        Box(mod,Alignment.Center) {
            Spacer(Modifier.fillMaxSize().drawWithCache {
                val r=size.minDimension/2
                val grooves=Path()
                repeat(26) { i -> grooves.addOval(Rect(size.center,r*(.36f+i*.022f))) }
                val bands=Brush.radialGradient(0f to Color.Black,.24f to Color(0xff1c1c20),
                    .25f to deckBlack,.39f to Color(0xff18181b),.4f to deckBlack,
                    .56f to Color(0xff1a1a1f),.57f to deckBlack,.75f to Color(0xff18181b),
                    .76f to deckBlack,1f to Color(0xff121216),radius=r)
                val dots=Path()
                repeat(96) { i ->
                    val a=i*PI/48
                    dots.addOval(Rect(size.center+Offset(cos(a).toFloat(),sin(a).toFloat())*r*.947f,r*.007f))
                }
                onDrawBehind {
                    drawCircle(Color(0xff3f3f46),r)
                    drawCircle(deckBlack,r*.97f)
                    rotate(angle.value) {
                        drawPath(dots,deckSilver.copy(.6f))
                        drawCircle(bands,r*.92f)
                        drawPath(grooves,Color.White.copy(.075f),style=Stroke(r*.005f))
                        drawCircle(accent,r*.36f)
                    }
                }
            })
            if(hasTrack) art(Modifier.fillMaxWidth(.335f).aspectRatio(1f).graphicsLayer {
                rotationZ=angle.value
            }.clip(CircleShape))
            Spacer(Modifier.size(12.dp).background(deckSilver,CircleShape).border(1.dp,deckBlack,CircleShape))
        }
    }
}

@Composable
internal fun RetroDeck.Plinth() {
    Column(panel(17,true).padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row(Modifier.padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Stamp("33⅓ RPM",k.ink,11,Modifier.weight(1f),deckMono,true,1f,lines=2)
            Spacer(Modifier.size(7.dp).background(if(running) Color(0xffef4444) else Color.Gray,CircleShape))
            Stamp("  "+status,k.ink,11,font=deckMono)
        }
        val fraction=position()
        val arm=animateFloatAsState(if(running) 1f else 0f,tween(if(k.moving) 700 else 0),label="Agulha")
        Box(Modifier.fillMaxWidth().aspectRatio(1.27f),Alignment.CenterStart) {
            Platter(Modifier.fillMaxHeight())
            Canvas(Modifier.fillMaxSize()) {
                val u=size.width/320f
                val p=Offset(290*u,33*u)
                drawCircle(accent,23*u,p)
                drawCircle(Color(0xff92400e),20*u,p)
                rotate(arm.value*(16f+24f*fraction.value),p) {
                    val tip=p+Offset(0f,145*u)
                    drawLine(deckBlack,p-Offset(0f,25*u),tip,9*u,StrokeCap.Round)
                    drawLine(deckSilver,p-Offset(0f,25*u),tip,6*u,StrokeCap.Round)
                    drawLine(deckSilver,tip,tip+Offset(-11*u,16*u),6*u)
                    drawLine(accent,tip+Offset(-7*u,12*u),tip+Offset(-18*u,29*u),13*u)
                    drawCircle(deckBlack,9*u,p)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(k.ink.copy(.2f)))
        Song(Modifier.fillMaxWidth(),k.ink,21)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(k.style.meters) signal(Modifier.weight(.9f).height(70.dp))
            Level(Modifier.weight(1.2f),k.ink)
        }
        Counter()
        DialRow()
    }
}

@Composable
internal fun RetroDeck.Recorder() {
    Column(Modifier.fillMaxWidth().background(Color(0xff3d2719),RoundedCornerShape(14.dp))
        .border(1.dp,Color(0xff8c5228),RoundedCornerShape(14.dp)).padding(10.dp)
        .then(panel(10,true)).padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        val fraction=position()
        motor(Modifier.fillMaxWidth().aspectRatio(2.06f),2.2f) { mod,angle ->
            Spacer(mod.background(Color(0xff18181b),RoundedCornerShape(12.dp)).drawWithCache {
                val u=size.width/300f
                val spoke=Path().apply {
                    moveTo(-12*u,-44*u); lineTo(12*u,-44*u); lineTo(6*u,-16*u); lineTo(-6*u,-16*u);close()
                }
                val face=Brush.radialGradient(0f to deckSilver,.65f to Color(0xffa1a1aa),
                    1f to Color(0xff52525b),center=Offset.Zero,radius=57*u)
                onDrawBehind {
                    drawLine(Color(0xff92400e),Offset(59*u,135*u),Offset(241*u,135*u),3*u)
                    for(i in 0..1) {
                        val x=if(i==0) 73f else 227f
                        val t=if(i==0) 1-fraction.value else fraction.value
                        val r=(26+sqrt(t)*16)*u
                        drawLine(Color(0xffb45309),Offset(x*u-r,68*u),Offset(x*u,135*u),2*u)
                        translate(x*u,67*u) {
                            drawCircle(face,57*u,Offset.Zero)
                            drawCircle(Color(0xff27272a),57*u,Offset.Zero,style=Stroke(2.5f*u))
                            drawCircle(deckBlack.copy(.26f),40*u,Offset.Zero)
                            drawCircle(Color(0xff512f20).copy(.25f),r,Offset.Zero)
                            repeat(3) { n -> rotate(angle.value+n*120,Offset.Zero) { drawPath(spoke,deckBlack.copy(.8f)) } }
                            drawCircle(deckSilver,14*u,Offset.Zero)
                            drawCircle(deckBlack,14*u,Offset.Zero,style=Stroke(2*u))
                            drawCircle(deckBlack,5*u,Offset.Zero)
                        }
                    }
                    drawRoundRect(Color.Gray,Offset(143*u,39*u),Size(14*u,56*u),CornerRadius(3*u))
                    for(y in listOf(26f,108f)) drawCircle(deckSilver,5*u,Offset(150*u,y*u))
                }
            })
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            if(k.style.meters) signal(Modifier.weight(.85f).height(84.dp))
            Column(Modifier.weight(1.2f).background(screen,RoundedCornerShape(4.dp)).padding(9.dp)) {
                Song(Modifier.fillMaxWidth(),readout,14)
                Stamp(status,ink,10,font=deckMono)
            }
        }
        Counter()
        Keys()
        Level(Modifier.fillMaxWidth(),k.ink)
    }
}

@Composable
internal fun RetroDeck.Boombox() {
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth(.78f).height(24.dp)) {
            val p=Path().apply {
                moveTo(4.dp.toPx(),size.height);lineTo(4.dp.toPx(),12.dp.toPx())
                quadraticTo(4.dp.toPx(),4.dp.toPx(),14.dp.toPx(),4.dp.toPx())
                lineTo(size.width-14.dp.toPx(),4.dp.toPx())
                quadraticTo(size.width-4.dp.toPx(),4.dp.toPx(),size.width-4.dp.toPx(),12.dp.toPx())
                lineTo(size.width-4.dp.toPx(),size.height)
            }
            drawPath(p,Color(0xffa1a1aa),style=Stroke(8.dp.toPx()))
        }
        Column(panel(16).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            motor(Modifier.fillMaxWidth().aspectRatio(2.48f),2.2f) { mod,phase ->
                Box(mod,Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r=size.height*.48f
                        val pulse=1f+.013f*sin(phase.value*PI/30).toFloat()
                        for(x in listOf(r+2f,size.width-r-2f)) {
                            val p=Offset(x,center.y)
                            drawCircle(Color(0xff18181b),r,p)
                            drawCircle(Color(0xffa1a1aa),r*.975f,p,style=Stroke(r*.045f))
                            drawCircle(Brush.radialGradient(0f to Color(0xff3f3f46),.55f to Color(0xff18181b),
                                1f to deckBlack,center=p,radius=r),r*.84f*pulse,p)
                            drawCircle(Color(0xff52525b),r*.84f*pulse,p,style=Stroke(r*.018f))
                            drawCircle(Color(0xff27272a),r*.33f,p)
                            drawCircle(accent,r*.33f,p,style=Stroke(r*.03f))
                            drawCircle(Color.Gray,r*.082f,p)
                        }
                    }
                    Stamp("84",k.ink,18,font=deckMono,bold=true)
                }
            }
            Column(Modifier.fillMaxWidth().background(screen,RoundedCornerShape(10.dp))
                .border(1.dp,k.edge,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    if(hasTrack) art(Modifier.size(64.dp))
                    Song(Modifier.weight(1f),ink,19)
                }
                if(k.style.meters) signal(Modifier.fillMaxWidth().height(54.dp))
                Level(Modifier.fillMaxWidth(),ink)
                Counter()
                Keys()
            }
            equalizer()
        }
    }
}

@Composable
internal fun RetroDeck.Amplifier() {
    Column(panel(1).padding(10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().background(Color(0xff181c24)).padding(7.dp),verticalAlignment=Alignment.CenterVertically) {
            Spacer(Modifier.size(7.dp).background(if(running) accent else Color.Gray))
            Stamp("  01  //  MAIN DECK",Color(0xfffcd34d),12,Modifier.weight(1f),deckMono,true,lines=2)
            Stamp(status,deckSilver,10,font=deckMono)
        }
        Column(Modifier.fillMaxWidth().background(screen).padding(9.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                if(hasTrack) art(Modifier.size(64.dp))
                Column(Modifier.weight(1f)) {
                    Song(Modifier.fillMaxWidth(),readout,15)
                    if(k.style.meters) signal(Modifier.fillMaxWidth().height(50.dp))
                }
            }
            if(!info.isNullOrBlank()) Stamp(info,ink,11,font=deckMono,lines=2)
            Counter()
        }
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            for(button in listOf(PREV,PLAY,NEXT,SHUFFLE,REPEAT)) {
                val lit=button==PLAY || button==SHUFFLE && shuffle || button==REPEAT && repeatMode!=0
                Key(button,Modifier.weight(if(button==PLAY) 1.32f else 1f),if(lit) accent else Color(0xff3f3f46),shape=RectangleShape)
            }
        }
        Level(Modifier.fillMaxWidth(),k.ink)
        equalizer()
    }
}

@Composable
internal fun RetroDeck.Terminal() {
    Column(panel(0).scanLines(k).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Stamp("STATUS  /  "+status.uppercase(),k.ink,12,font=deckMono)
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            if(hasTrack) art(Modifier.size(76.dp).border(1.dp,accent))
            Song(Modifier.weight(1f),if(k.ink==Color.White) accent else k.ink,19)
        }
        if(k.style.meters) Box(Modifier.fillMaxWidth().border(1.dp,accent.copy(.45f)).padding(9.dp)) {
            Column {
                Stamp("AUDIO LAB   /   SINAL",k.ink,11,font=deckMono)
                signal(Modifier.fillMaxWidth().height(114.dp))
            }
        }
        Level(Modifier.fillMaxWidth(),k.ink)
        Counter()
        Keys()
    }
}

@Composable
internal fun RetroDeck.Jukebox() {
    val shape=RoundedCornerShape(100.dp,100.dp,22.dp,22.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.verticalGradient(listOf(k.body,if(k.style.finish==0) Color(0xff2b0d19) else k.body,
            if(k.style.finish==0) Color(0xff1a080f) else lerp(k.body,deckBlack,.16f))))
        .then(vectorShell(Color.Transparent,Color.Transparent,k.ink,k.style.pattern,32,106,0f))
        .border(3.dp,deckSilver.copy(.8f),shape).padding(18.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
        motor(Modifier.fillMaxWidth(.53f).height(36.dp),3f) { mod,phase ->
            Canvas(mod) {
                val bulb=Color(0xfffb7185)
                val u=size.width/190f
                drawRoundRect(Brush.horizontalGradient(listOf(accent,bulb,Color(0xff67e8f9))),
                    size=Size(size.width,10*u),cornerRadius=CornerRadius(5*u))
                repeat(7) { i ->
                    val pulse=if(!running || !k.moving) .68f else .78f+.22f*cos((phase.value-i*38)*PI/180).toFloat()
                    val brightness=pulse*(.25f+.0075f*k.style.light)
                    drawCircle((if(i%2==0) accent else bulb).copy(brightness),4*u,Offset((35+20*i)*u,size.height*.75f))
                }
            }
        }
        Platter(Modifier.fillMaxWidth(.63f))
        Song(Modifier.fillMaxWidth(),k.ink,21,center=true)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(k.style.meters) signal(Modifier.weight(.8f).height(66.dp))
            Level(Modifier.weight(1.2f),k.ink)
        }
        Counter()
        DialRow()
    }
}

// The unlit grid is the display substrate. Only LiveCanvas may illuminate
// signal bands, and only when the native session actually exposes samples.
@Composable
internal fun RestingDisplay(k:RetroKit) {
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val columns=when(k.kind) { MD -> 12; CRT -> 28; BOOM -> 22; else -> 18 }
        val rows=if(k.kind==CRT) 12 else 6
        val dx=size.width/columns
        val dy=size.height/rows
        val cells=Path()
        for(x in 0 until columns) for(y in 0 until rows) {
            cells.addRect(Rect((x+.12f)*dx,(y+.12f)*dy,(x+.88f)*dx,(y+.88f)*dy))
        }
        onDrawBehind { drawPath(cells,k.accent.copy(.045f+.001f*k.style.light)) }
    })
}
