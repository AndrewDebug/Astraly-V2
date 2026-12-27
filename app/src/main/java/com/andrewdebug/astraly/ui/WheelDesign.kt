package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.WheelStyle
import com.andrewdebug.astraly.ui.WheelKind.*
import kotlin.math.*

internal enum class WheelKind(
    val title: String, val brand: String, val shell: Long, val ring: Long, val panel: Long,
    val keyColor: Long, val curve: Float, val bezel: Int, val diameter: Float,
    val heightRatio: Float, val hub: Float, val tempo: Int
) {
    // Shell, dial, screen, accent, corner radius, screen radius, dial width,
    // portrait height, hub radius and transition time. All ratios are local to the instrument.
    SILVER("Classic Silver","Astraly",0xffc6cbd2,0xfffafbfc,0xfff7f9fc,0xff135fcc,.104f,9,.606f,.699f,.352f,175),
    CARBON("Stealth Carbon","CARBON.OS",0xff15161b,0xffde0015,0xff030305,0xffde0015,.098f,8,.612f,.682f,.351f,90),
    LCD("Retro LCD","ASTRALY",0xffded6b9,0xff39473e,0xffc7d1a7,0xff223628,.065f,4,.574f,.659f,.397f,45),
    PRISM("Astraly Prism","Prism",0xff483a68,0xff21192f,0xff140f22,0xffc8a9ff,.135f,17,.632f,.715f,.375f,240),
    CLEAR("Clear Edition","Clear",0xffa4cde1,0xffe3f5ff,0xff112d41,0xff91e3fc,.086f,13,.595f,.691f,.362f,190),
    HIFI("Hi-Fi Reference","REFERENCE",0xff383d40,0xff101316,0xff0a1113,0xffffc478,.042f,5,.568f,.667f,.343f,120),
    TERMINAL("Terminal OS","astraly",0xff21352f,0xff091914,0xff05100e,0xff90eab7,.068f,3,.581f,.656f,.385f,45),
    PIXEL("Pixel OS","PIXEL",0xff8780ba,0xff302a4b,0xff211e39,0xffffdb7d,.077f,2,.588f,.674f,.367f,95),
    MOD("Mod OS","Mod",0xff2c3542,0xff101a24,0xff0e1620,0xff8fe4ce,.055f,10,.592f,.702f,.394f,155),
    MINIMAL("Minimal OS","Astraly.",0xffedeae2,0xff222220,0xfffaf9f5,0xff20201f,.116f,12,.603f,.693f,.329f,225);

    val id get() = "wheel-" + name.lowercase()
    val defaults get() = if (this == CARBON) WheelStyle(pattern = 1, intensity = 42) else WheelStyle()
}

internal fun contrast(c: Color) = if (c.luminance() > .179f) Color.Black else Color.White
private fun Int.resolve(fallback: Long) = if (this == 0) Color(fallback) else Color(this)
internal class Face(val kind: WheelKind, val style: WheelStyle, val motion: Boolean) {
    val body = style.body.resolve(kind.shell)
    val glass = style.glass.resolve(kind.panel)
    val accent = style.accent.resolve(kind.keyColor)
    val ring = if (kind == CARBON && style.dial == 0) accent else style.dial.resolve(kind.ring)
    val text = contrast(glass)
    val quiet = lerp(glass, text, .72f)
    val edge = lerp(glass, text, .19f)
    val signal = if ((max(accent.luminance(), glass.luminance()) + .05f) /
        (min(accent.luminance(), glass.luminance()) + .05f) >= 4.5f) accent else text
    val line = lerp(body, contrast(body), .29f)
    val patternInk = if (style.ink == 0) contrast(body) else Color(style.ink)
    val speed = if (motion && style.animate) kind.tempo else 0
    val type = when (style.type) {
        1 -> FontFamily.SansSerif
        2 -> FontFamily.Monospace
        3 -> FontFamily.Serif
        else -> when (kind) {
            CARBON, TERMINAL, LCD, PIXEL -> FontFamily.Monospace
            MINIMAL -> FontFamily.Serif
            else -> FontFamily.SansSerif
        }
    }
}

// Layout in dp, before drawing. The bezel and dial share a centreline. On short
// screens, retain the width and let the control deck yield space to the display.
@Composable
internal fun WheelFace(
    f: Face, actions: DialActions, playing: Boolean, preview: Boolean = false,
    studio: () -> Unit = {}, collection: () -> Unit = {}, screen: @Composable () -> Unit
) {
    val k = f.kind
    val s = f.style
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val widthLimit = maxWidth
        val heightLimit = maxHeight
        val typing = !preview && WindowInsets.ime.getBottom(LocalDensity.current)>0
        val side = !preview && !typing && widthLimit > heightLimit * 1.16f && widthLimit >= 460.dp
        val displayOnly = typing || (!side && heightLimit < (if (preview) 272.dp else 370.dp)) || heightLimit < 210.dp
        val toolbar = !preview && !typing && heightLimit > 280.dp
        val bar = if (toolbar) 54.dp else 0.dp
        val width = when {
            side && !displayOnly -> minOf(widthLimit * .9f, (heightLimit-bar)*2.18f)
            displayOnly -> minOf(widthLimit*.92f,heightLimit*1.9f)
            preview -> minOf(widthLimit*.96f,heightLimit*.67f)
            else -> minOf(widthLimit*.91f,heightLimit*.61f,494.dp)
        }
        val height = when {
            side && !displayOnly -> minOf(heightLimit*.77f,heightLimit-bar-8.dp,width*.60f)
            displayOnly -> (heightLimit-bar-6.dp).coerceAtLeast(1.dp)
            preview -> width*1.46f
            else -> (heightLimit*k.heightRatio).coerceIn(width*1.285f,width*1.49f)
        }
        val rim = width * when {
            side || displayOnly -> .031f
            k==LCD || k==HIFI -> .07f
            k==MOD || k==TERMINAL -> .049f
            else -> .059f
        }
        val dial = when {
            displayOnly -> 0.dp
            side -> minOf(height-rim*2,width*.385f)
            else -> minOf(width*k.diameter,height*.446f)
        }
        val gutter = if(displayOnly) 0.dp else rim * (if(k==MINIMAL) 1.23f else 1.06f)
        val bezel = when (k) { PIXEL, LCD -> 4.dp; CLEAR, HIFI, SILVER -> 3.dp; else -> 2.dp }
        val radius = minOf(k.bezel.dp, width*.045f)
        val dark = Color(0xff0c0e14)
        val contour = if (k==CARBON) Color(0xff393a41) else lerp(f.body,contrast(f.body),.25f)
        val customCarbon = k==CARBON && s.pattern==1
        val shell = vectorShell(f.body,contour,f.patternInk,if(customCarbon) 0 else s.pattern,s.intensity,s.pitch,k.curve)
        Column(Modifier.width(width), horizontalAlignment=Alignment.CenterHorizontally) {
            if(toolbar) WheelRail(f,studio,collection)
            Box(Modifier.fillMaxWidth().height(height).then(shell)
                .then(remember(f,customCarbon) { Modifier.housingInlay(f,customCarbon) }).padding(rim)) {
                val cut = if(side) Modifier.padding(end=dial+gutter) else Modifier.padding(bottom=dial+gutter)
                val frame = RoundedCornerShape(radius)
                Box(cut.fillMaxSize().background(dark,frame)
                    .border(1.dp,if(k==CLEAR) f.line else lerp(dark,f.body,.27f),frame)
                    .padding(bezel).clip(RoundedCornerShape((radius-bezel).coerceAtLeast(0.dp)))
                    .background(f.glass)) { screen() }
                if(!displayOnly) DialSurface(f,actions,playing,
                    Modifier.align(if(side) Alignment.CenterEnd else Alignment.BottomCenter).size(dial))
            }
        }
    }
}

// The controls live in the reserved space above the case, outside the screen navigation.
@Composable
private fun WheelRail(f: Face,studio: ()->Unit,collection: ()->Unit) {
    val k = f.kind
    val backdrop = Color(0xff0c0d11)
    val bright = if(f.accent.luminance()<.33f) lerp(f.accent,Color.White,.39f) else f.accent
    val chip = when(k) {
        MINIMAL,SILVER -> Color(0xffefeff2)
        LCD -> f.glass
        else -> f.accent
    }
    Row(Modifier.fillMaxWidth().height(54.dp).padding(bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(if(k==CARBON || k==HIFI) k.title.uppercase() else k.title,Modifier.weight(1f),
            fontFamily=f.type,fontSize=if(k==CARBON) 13.sp else 15.sp,lineHeight=17.sp,
            fontWeight=FontWeight.SemiBold,letterSpacing=if(k==CARBON) 1.2.sp else .1.sp,
            color=if(k==CARBON && f.style.accent==0) Color(0xffff4454) else if(k==CARBON || k==TERMINAL) bright else Color(0xffededf1),
            maxLines=2,overflow=TextOverflow.Ellipsis)
        Box(Modifier.size(48.dp).clickable(role=androidx.compose.ui.semantics.Role.Button,
            onClickLabel="Click Wheel Studio",onClick=studio)
            .padding(6.dp).border(1.dp,Color(0xff3a3b44),RoundedCornerShape(9.dp)),
            Alignment.Center) {
            Canvas(Modifier.size(18.dp).semantics { contentDescription="Click Wheel Studio" }) {
                val u = size.width/18
                repeat(3) { i ->
                    val y=(3+i*6)*u
                    val x=(if(i==1) 12 else 6)*u
                    drawLine(bright,Offset(u,y),Offset(17*u,y),1.35f*u,StrokeCap.Round)
                    drawCircle(backdrop,2.6f*u,Offset(x,y))
                    drawCircle(bright,2*u,Offset(x,y),style=Stroke(1.25f*u))
                }
            }
        }
        Row(Modifier.height(48.dp).clickable(role=androidx.compose.ui.semantics.Role.Button,
            onClickLabel="Escolher interface",onClick=collection).padding(vertical=6.dp)
            .background(chip,RoundedCornerShape(9.dp)).padding(horizontal=10.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.size(16.dp)) {
                val u = size.width/16
                val line = Stroke(u*1.4f,cap=StrokeCap.Round,join=StrokeJoin.Round)
                drawPath(Path().apply {
                    moveTo(8*u,u); lineTo(15*u,4.6f*u); lineTo(8*u,8.2f*u); lineTo(u,4.6f*u); close()
                    for(y in listOf(8f,11.4f)) {
                        moveTo(u,y*u); lineTo(8*u,(y+3.5f)*u); lineTo(15*u,y*u)
                    }
                },contrast(chip),style=line)
            }
            Text("10 UIs",fontSize=13.sp,lineHeight=16.sp,color=contrast(chip),fontWeight=FontWeight.Bold,maxLines=1)
        }
    }
}

private fun Modifier.housingInlay(f: Face, weave: Boolean) = drawWithCache {
    val w = size.width
    val h = size.height
    val u = min(w,h)/100
    val radius = minOf(w*f.kind.curve,h*.115f,48.dp.toPx())
    val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero,size),CornerRadius(radius))) }
    val rails = Path()
    val mesh = Path()
    val pitch = (10.dp.toPx()*f.style.pitch/100).coerceAtLeast(3f)
    if (weave && f.style.intensity>0) {
        for(j in -2..ceil(h/pitch).toInt()*2 step 2) for(i in -1..ceil(w/pitch).toInt()) {
            val x = i*pitch
            val y = j*pitch*.5f
            mesh.moveTo(x,y-.47f*pitch)
            mesh.relativeLineTo(.46f*pitch,.47f*pitch)
            mesh.relativeLineTo(-.46f*pitch,.47f*pitch)
            mesh.relativeLineTo(-.46f*pitch,-.47f*pitch)
            mesh.close()
        }
    }
    if(f.kind==CLEAR) repeat(4) { i ->
        val x = (2.4f + i*2.2f)*u
        val y = h-(36-i*4)*u
        rails.moveTo(x,h*.42f)
        rails.lineTo(x,y)
        rails.relativeLineTo(8*u,8*u)
        rails.lineTo(x+8*u,h-8*u)
        rails.addOval(Rect(Offset(x+8*u,h-7*u),u))
    }
    val stroke = Stroke(.9.dp.toPx())
    onDrawBehind {
        clipPath(outline) {
            if(weave) drawPath(mesh,f.patternInk.copy(f.style.intensity*.0011f))
            val seam = lerp(f.body,contrast(f.body),.17f)
            when(f.kind) {
                CLEAR -> {
                    drawPath(rails,seam,style=stroke)
                    scale(-1f,1f) { drawPath(rails,seam,style=stroke) }
                    drawRoundRect(Color.White.copy(.52f),Offset(u,u),Size(w-2*u,h-2*u),CornerRadius(radius-u),style=stroke)
                }
                SILVER, HIFI, PIXEL -> {
                    val margin = if(f.kind==HIFI) u*1.55f else u*.85f
                    drawRoundRect(seam,Offset(margin,margin),Size(w-2*margin,h-2*margin),
                        CornerRadius((radius-margin).coerceAtLeast(0f)),style=stroke)
                }
                PRISM -> drawRect(Brush.verticalGradient(listOf(Color.White.copy(.055f),Color.Transparent,
                    f.accent.copy(.075f))))
                LCD -> repeat(5) { i ->
                    drawLine(seam,Offset((6+i*2)*u,h-10*u),Offset((6+i*2)*u,h-6*u),u*.75f,StrokeCap.Round)
                }
                else -> Unit
            }
        }
    }
}

@Composable
internal fun DialArt(f: Face, actions: DialActions, playing: Boolean, pressed: DialKey?) {
    val k = f.kind
    val ink = contrast(f.ring)
    val hub = when(k) {
        CARBON -> Color(0xff090a0d)
        SILVER -> lerp(f.body,Color.White,.38f)
        LCD -> f.glass
        CLEAR -> f.body
        HIFI -> lerp(f.body,f.ring,.32f)
        PIXEL,PRISM,MOD -> f.accent
        MINIMAL -> f.ring
        TERMINAL -> f.body
    }
    val focus by animateFloatAsState(if(pressed!=null) 1f else 0f,tween(min(f.speed,78)),label="Pressão")
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val axis = (1f+k.hub)/2
        val font = (maxWidth.value*.063f).coerceIn(10f,16f).sp
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width/2
            val c = r*k.hub
            val thin = max(1f,r*.009f)
            val edge = lerp(f.ring,ink,.20f)
            val accent = if(f.accent==f.ring) ink else f.accent
            fun rim(radius: Float, color: Color, width: Float=thin) {
                drawCircle(color,radius,style=Stroke(width))
            }
            fun sector(start: Float, sweep: Float, radius: Float, weight: Float, color: Color) {
                drawArc(color,start,sweep,false,center-Offset(radius,radius),Size(2*radius,2*radius),
                    style=Stroke(weight,cap=StrokeCap.Round))
            }
            drawCircle(f.ring,r)
            rim(r-thin,edge,thin*1.5f)
            when(k) {
                SILVER -> {
                    rim(r*.966f,lerp(f.ring,ink,.07f))
                    rim(c+r*.02f,lerp(f.ring,f.body,.72f),r*.032f)
                }
                CARBON -> rim(r*.985f,lerp(f.ring,Color.White,.14f),thin*1.3f)
                LCD -> repeat(4) { i ->
                    rotate(45f+90*i) { drawLine(f.body,center+Offset(0f,c),center+Offset(0f,r),r*.025f) }
                }
                PRISM -> repeat(4) { i ->
                    sector(90f*i-35,70f,r*.927f,r*.033f,lerp(f.ring,accent,.66f))
                    rotate(45f+i*90) {
                        drawPath(Path().apply {
                            moveTo(r,r*.066f); lineTo(.951f*r,r*.147f); lineTo(1.049f*r,r*.147f); close()
                        },accent)
                    }
                }
                CLEAR -> {
                    rim(.935f*r,lerp(f.body,ink,.25f))
                    rim(c+r*.072f,f.body,thin*1.5f)
                    repeat(4) { i -> rotate(45f+i*90) {
                        val p = center+Offset(0f,.67f*r)
                        drawCircle(f.body,r*.046f,p)
                        drawCircle(edge,r*.026f,p,style=Stroke(thin))
                    } }
                }
                HIFI -> repeat(60) { i -> rotate(i*6f) {
                    val major = i%5==0
                    drawLine(if(major) accent else edge, Offset(r,.035f*r), Offset(r,(if(major) .115f else .075f)*r),
                        if(major) thin*1.8f else thin)
                } }
                TERMINAL -> repeat(4) { i ->
                    sector(90f*i-23,46f,.92f*r,thin,accent)
                    sector(90f*i+29,32f,c+r*.055f,thin*2,edge)
                }
                PIXEL -> repeat(4) { i -> rotate(i*90f) {
                    val px = r*.058f
                    repeat(3) { d -> drawRect(f.body,Offset((6+d)*px,(8-d)*px),Size(px,px)) }
                } }
                MOD -> repeat(4) { i ->
                    sector(i*90f-40f,80f,r*.691f,r*.138f,lerp(f.ring,f.body,.44f))
                    sector(i*90f-4f,8f,r*.922f,thin*2,accent)
                }
                MINIMAL -> rim(c+r*.021f,lerp(f.ring,ink,.55f),thin*.83f)
            }
            val direction = when(pressed) {
                DialKey.MENU -> -90f
                DialKey.PLAY -> 90f
                DialKey.PREVIOUS -> 180f
                DialKey.NEXT -> 0f
                else -> null
            }
            if(direction!=null) sector(direction-20,40f,r*axis,r*.32f,ink.copy(focus*.12f))
            drawCircle(if(pressed==DialKey.CENTER) lerp(hub,contrast(hub),.22f*focus) else hub,c)
            rim(c,if(k==CARBON) Color(0xff403339) else edge,thin*1.35f)
            val core = contrast(hub)
            when(k) {
                TERMINAL -> {
                    drawLine(core,center-Offset(c*.24f,0f),center+Offset(c*.21f,0f),thin*2)
                    drawLine(core,center+Offset(c*.21f,0f),center+Offset(c*.21f,-c*.26f),thin*2)
                    for(i in listOf(-1,1)) drawLine(core,center-Offset(c*.24f,0f),
                        center-Offset(c*.06f,i*c*.18f),thin*2)
                }
                HIFI -> rim(c*.82f,edge)
                PRISM -> rotate(45f) {
                    drawRect(core,center-Offset(c*.204f,c*.204f),Size(c*.408f,c*.408f),style=Stroke(thin*1.6f))
                }
                MOD -> drawRoundRect(core,center-Offset(c*.22f,c*.22f),Size(c*.44f,c*.44f),CornerRadius(c*.08f),
                    style=Stroke(thin*2))
                else -> Unit
            }
            fun transport(key: DialKey, dx: Float, dy: Float, sign: Int) {
                val color = ink.copy(if(actions.enabled(key)) .94f else .48f)
                val a = r*(if(k==MINIMAL) .07f else .083f)
                translate(r+dx,r+dy) {
                    if(key==DialKey.PLAY && playing) {
                        for(i in listOf(-.73f,.21f)) drawRoundRect(color,Offset(a*i,-a),Size(a*.52f,2*a),CornerRadius(a*.12f))
                    } else {
                        val d=a*sign
                        val triangle=Path().apply {
                            moveTo(-d*.68f,-a*.78f)
                            quadraticBezierTo(-d*.68f,-a*1.07f,-d*.41f,-a*.91f)
                            lineTo(d*.78f,-a*.16f)
                            quadraticBezierTo(d*1.01f,0f,d*.78f,a*.16f)
                            lineTo(-d*.41f,a*.91f)
                            quadraticBezierTo(-d*.68f,a*1.07f,-d*.68f,a*.78f)
                            close()
                        }
                        drawPath(triangle,color)
                        if(key!=DialKey.PLAY) drawLine(color,Offset(1.03f*d,-a*.87f),
                            Offset(1.03f*d,a*.87f),a*.24f,StrokeCap.Round)
                    }
                }
            }
            transport(DialKey.PREVIOUS,-r*axis,0f,-1)
            transport(DialKey.NEXT,r*axis,0f,1)
            transport(DialKey.PLAY,0f,r*axis,1)
        }
        Box(Modifier.align(Alignment.TopCenter).height(maxHeight*(1-axis)),Alignment.Center) {
            Text(if(k==TERMINAL) "[menu]" else "MENU",color=ink.copy(.93f),fontFamily=f.type,
                fontSize=font,lineHeight=font,letterSpacing=if(k==MINIMAL) 1.5.sp else .45.sp,
                fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}
