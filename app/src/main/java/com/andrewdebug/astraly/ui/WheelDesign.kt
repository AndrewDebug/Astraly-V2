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
    val keyColor: Long, val hub: Float, val tempo: Int, val form: WheelForm
) {
    SILVER("Classic Silver","Astraly OS",0xffe4e4e7,0xffffffff,0xffffffff,0xff155dfc,.36f,155,
        WheelForm(395,36,22,24,224,0,12,4)),
    CARBON("Stealth Carbon","CARBON.OS",0xff111216,0xffe7000b,0xff000000,0xffe7000b,.36f,90,
        WheelForm(390,36,22,24,224,240,12,2)),
    LCD("Retro LCD","RETRO LCD",0xffded6b9,0xff39473e,0xffc7d1a7,0xff223628,.36f,45,
        WheelForm(368,19,22,24,218,232,4,3)),
    PRISM("Astraly Prism","Prism",0xff483a68,0xff21192f,0xff140f22,0xffc8a9ff,.36f,230,
        WheelForm(365,44,20,22,224,255,20,4)),
    CLEAR("Clear Edition","Atomic",0xffa4cde1,0xffe3f5ff,0xff112d41,0xff91e3fc,.36f,190,
        WheelForm(380,34,22,24,224,232,12,2)),
    HIFI("Hi-Fi Reference","REFERENCE",0xff383d40,0xff101316,0xff0a1113,0xffffc478,.36f,120,
        WheelForm(390,16,25,22,218,240,6,3)),
    TERMINAL("Terminal OS","astraly",0xff21352f,0xff091914,0xff05100e,0xff90eab7,.385f,40,
        WheelForm(374,15,17,21,210,250,4,2)),
    PIXEL("Pixel OS","PIXEL",0xff8780ba,0xff302a4b,0xff211e39,0xffffdb7d,.367f,95,
        WheelForm(356,30,20,20,204,252,6,4)),
    MOD("Mod OS","Mod",0xff2c3542,0xff101a24,0xff0e1620,0xff8fe4ce,.394f,155,
        WheelForm(382,25,18,23,216,260,13,3)),
    MINIMAL("Minimal OS","Astraly.",0xffedeae2,0xff222220,0xfffaf9f5,0xff20201f,.329f,225,
        WheelForm(389,42,23,26,219,236,12,2)),
    NANO("Nano Chroma","CHROMA",0xffea580c,0xff242225,0xff09090b,0xfff97316,.36f,130,
        WheelForm(308,42,17,20,192,304,16,2)),
    EINK("Mini E-Ink","Paper • Mini",0xffeae7df,0xffdfdbd0,0xfff4f1ea,0xff18181b,.36f,50,
        WheelForm(368,0,22,24,224,232,0,2)),
    ATOMIC("Atomic Clear","ATOMIC",0xff334155,0xff526176,0xff1b140a,0xfff59e0b,.36f,115,
        WheelForm(380,34,22,24,224,232,12,2)),
    GOLD("Gold Atelier","◆ Atelier",0xff2d1d12,0xffc99b2b,0xff21140d,0xffb45309,.36f,210,
        WheelForm(390,36,30,24,224,240,12,3)),
    BERRY("Kawaii Strawberry","♥ Strawberry",0xffffc8dd,0xfffffbfc,0xfffff1f5,0xffec4899,.36f,205,
        WheelForm(380,42,24,24,224,240,24,4)),
    CLOUD("Kawaii Cloud","☁ Cloud",0xffe0f2fe,0xffffffff,0xfff2f6ff,0xff0ea5e9,.36f,245,
        WheelForm(385,44,24,24,224,240,24,4));

    val heritage get() = ordinal >= NANO.ordinal
    val group get() = when {
        heritage -> "SonicPod Heritage Collection"
        ordinal < TERMINAL.ordinal -> "Classic Collection"
        else -> "Custom Firmware Collection"
    }

    val id get() = "wheel-" + name.lowercase()
    val defaults get() = when (this) {
        CARBON -> WheelStyle(pattern=1,intensity=42)
        else -> WheelStyle()
    }
}

// Design coordinates from SonicPod fa7ba95. A single measured unit relates the
// border box, gutter, screen and dial. A screen height of zero denotes 4:3.
internal data class WheelForm(
    val maxSpan: Int, val corner: Int, val inset: Int, val gap: Int, val dial: Int,
    val screen: Int, val screenCorner: Int, val bezel: Int
) {
    fun span(available: Dp, preview: Boolean): Float {
        // Narrow phones use the original fluid shell inside the page gutters.
        val target = if(preview) 360f else available.value*.91f
        return target.coerceIn(min(350,maxSpan).toFloat(),maxSpan.toFloat())
    }
    fun height(width: Float): Float {
        val panel = if(screen==0) (width-2*inset)*.75f else screen.toFloat()
        return inset*2 + panel + gap + dial
    }
}

internal fun contrast(c: Color) = if (c.luminance() > .179f) Color.Black else Color.White
private fun Int.resolve(fallback: Long) = if (this == 0) Color(fallback) else Color(this)
internal class Face(val kind: WheelKind, val style: WheelStyle, val motion: Boolean) {
    val graphite = kind==SILVER && style.spaceGray
    val label = when {
        graphite -> "Classic · Space Gray"
        kind==CARBON -> "STEALTH CARBON OS"
        else -> kind.title
    }
    val body = style.body.resolve(if(graphite) 0xff18181b else kind.shell)
    val glass = style.glass.resolve(if(graphite) 0xff09090b else kind.panel)
    val accent = style.accent.resolve(kind.keyColor)
    val ring = if (kind == CARBON && style.dial == 0) accent else style.dial.resolve(if(graphite) 0xff09090b else kind.ring)
    val text = contrast(glass)
    val quiet = lerp(glass, text, .72f)
    val edge = lerp(glass, text, .19f)
    val signal = if ((max(accent.luminance(), glass.luminance()) + .05f) /
        (min(accent.luminance(), glass.luminance()) + .05f) >= 4.5f) accent else text
    val line = when {
        style.body!=0 -> lerp(body,contrast(body),.29f)
        graphite || kind==CARBON -> Color(0xff3f3f46)
        kind==SILVER -> Color(0xffa1a1aa)
        kind==EINK || kind==LCD -> Color(0xff18181b)
        kind==HIFI -> Color(0xffbb9351)
        else -> lerp(body,contrast(body),.29f)
    }
    val patternInk = if (style.ink == 0) contrast(body) else Color(style.ink)
    val speed = if (motion && style.animate) kind.tempo else 0
    val type = when (style.type) {
        1 -> FontFamily.SansSerif
        2 -> FontFamily.Monospace
        3 -> FontFamily.Serif
        else -> when (kind) {
            ATOMIC, CARBON, TERMINAL, LCD, PIXEL -> FontFamily.Monospace
            EINK, GOLD, MINIMAL -> FontFamily.Serif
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
        val bar = if (toolbar) 54.dp * LocalDensity.current.fontScale.coerceIn(1f,1.45f) else 0.dp
        val form = k.form
        val span = form.span(widthLimit,preview)
        val rise = form.height(span)
        val unit = minOf(widthLimit*(if(preview) .97f else .91f)/span,
            (heightLimit-bar)*(if(preview) .98f else .807f)/rise,
            if(preview) 2.dp else 1.21.dp)
        val width = when {
            side && !displayOnly -> minOf(widthLimit * .9f, (heightLimit-bar)*2.18f, 860.dp)
            displayOnly -> minOf(widthLimit*.92f,heightLimit*1.9f)
            else -> unit*span
        }
        val height = when {
            side && !displayOnly -> minOf(heightLimit*.77f,heightLimit-bar-8.dp,width*.60f)
            displayOnly -> (heightLimit-bar-6.dp).coerceAtLeast(1.dp)
            else -> unit*rise
        }
        val rim = if(side || displayOnly) width*.031f else unit*form.inset
        val dial = when {
            displayOnly -> 0.dp
            side -> minOf(height-rim*2,width*.385f)
            else -> unit*form.dial
        }
        val gutter = if(displayOnly) 0.dp else if(side) rim else unit*form.gap
        val bezel = (unit*form.bezel).coerceAtLeast(1.dp)
        val radius = minOf(unit*form.screenCorner,width*.075f)
        val edge = when {
            f.graphite -> Color(0xff09090b)
            k==SILVER -> Color(0xff27272a)
            k==CARBON -> Color(0xff3f3f46)
            k==GOLD -> Color(0xffbf9435)
            k==NANO || k==ATOMIC || k==BERRY || k==CLOUD -> lerp(f.glass,f.accent,.52f)
            k==HIFI -> lerp(f.body,f.accent,.54f)
            k==PRISM -> lerp(f.body,f.accent,.43f)
            k==CLEAR -> lerp(f.glass,f.accent,.35f)
            else -> Color(0xff0c0e14)
        }
        val carbon = k==CARBON && s.pattern==1
        val rounding = form.corner/span
        val shell = vectorShell(f.body,f.line,f.patternInk,if(carbon) 0 else s.pattern,s.intensity,s.pitch,rounding)
        Column(Modifier.width(width), horizontalAlignment=Alignment.CenterHorizontally) {
            if(toolbar) WheelRail(f,studio,collection)
            val ears = k==BERRY && !displayOnly && !side
            if(ears) Spacer(Modifier.height(unit*20))
            Box(Modifier.fillMaxWidth().height(height)
                .then(if(ears) Modifier.drawBehind { berryEars(f) } else Modifier).then(shell)
                .then(remember(f,span,carbon) { Modifier.housingInlay(f,span,carbon) }).padding(rim)) {
                val cut = if(side) Modifier.padding(end=dial+gutter) else Modifier.padding(bottom=dial+gutter)
                val frame = RoundedCornerShape(radius)
                Box(cut.fillMaxSize().background(edge,frame)
                    .border(1.dp,if(k==CLEAR) f.line else edge,frame)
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
    val lightRail = k==SILVER && !f.graphite
    val backdrop = if(lightRail) Color(0xffe4e4e7) else Color(0xff0c0d11)
    val bright = if(lightRail) Color(0xff27272a) else if(f.accent.luminance()<.33f) lerp(f.accent,Color.White,.39f) else f.accent
    val chip = when(k) {
        MINIMAL -> Color(0xffefeff2)
        SILVER -> if(f.graphite) Color(0xfff4f4f5) else Color(0xff18181b)
        LCD -> f.glass
        else -> f.accent
    }
    Row(Modifier.fillMaxWidth().height(54.dp).padding(bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(if(k==HIFI) f.label.uppercase() else f.label,Modifier.weight(1f),
            fontFamily=f.type,fontSize=if(k==CARBON) 13.sp else 15.sp,lineHeight=17.sp,
            fontWeight=FontWeight.SemiBold,letterSpacing=if(k==CARBON) 1.2.sp else .1.sp,
            color=if(lightRail) Color(0xff3f3f46) else if(k==CARBON && f.style.accent==0) Color(0xffff4454) else if(k==CARBON || k==TERMINAL) bright else Color(0xffededf1),
            maxLines=2,overflow=TextOverflow.Ellipsis)
        Box(Modifier.size(48.dp).clickable(role=androidx.compose.ui.semantics.Role.Button,
            onClickLabel="Click Wheel Studio",onClick=studio)
            .padding(6.dp).border(1.dp,if(lightRail) Color(0xffa1a1aa) else Color(0xff3a3b44),RoundedCornerShape(9.dp)),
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
            Text("${WheelKind.entries.size} UIs",fontSize=13.sp,lineHeight=16.sp,color=contrast(chip),fontWeight=FontWeight.Bold,maxLines=1)
        }
    }
}

private fun Modifier.housingInlay(f: Face, span: Float, weave: Boolean) = drawWithCache {
    val w = size.width
    val h = size.height
    val u = min(w,h)/span
    val radius = minOf(w*f.kind.form.corner/span,h*.115f,48.dp.toPx())
    val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero,size),CornerRadius(radius))) }
    val rails = Path()
    val mesh = Path()
    val stride = (12*u*f.style.pitch/100).coerceAtLeast(3f)
    if(weave && f.style.intensity>0) {
        // The two +/-45 degree CSS ramps cover opposite corners of a tile
        // at 25% and 75%. Join adjacent half-tiles into a continuous mesh.
        for(j in 0..ceil(h/stride).toInt()) for(i in 0..ceil(w/stride).toInt()) {
            val x = i*stride
            val y = j*stride
            val half = stride/2
            mesh.moveTo(x,y-half)
            mesh.lineTo(x+half,y)
            mesh.lineTo(x,y+half)
            mesh.lineTo(x-half,y)
            mesh.close()
        }
    }
    if(f.kind==CLEAR) repeat(4) { i ->
        val x = (8+i*7)*u
        val y = h-(131-i*13)*u
        rails.moveTo(x,h*.38f)
        rails.lineTo(x,y)
        rails.relativeLineTo(29*u,29*u)
        rails.lineTo(x+29*u,h-31*u)
        rails.addOval(Rect(Offset(x+29*u,h-28*u),3*u))
    }
    val stroke = Stroke(max(1f,u))
    val seam = lerp(f.body,contrast(f.body),.17f)
    val zinc = when {
        f.style.body!=0 || f.style.pattern!=0 -> null
        f.graphite -> listOf(0xff27272a,0xff18181b,0xff09090b)
        f.kind==SILVER -> listOf(0xfff4f4f5,0xffe4e4e7,0xffd4d4d8)
        f.kind==NANO -> listOf(0xffff8904,0xffea580c,0xffb45309)
        f.kind==GOLD -> listOf(0xff3a2618,0xff24160d)
        f.kind==BERRY -> listOf(0xffffe4ee,0xffffc8dd,0xffffafcc)
        f.kind==CLOUD -> listOf(0xfff0f9ff,0xffe0f2fe,0xffddd6fe)
        f.kind==PRISM -> listOf(0xff55457b,0xff483a68,0xff382e5a)
        f.kind==CLEAR -> listOf(0xffc2e2ee,0xffa4cde1,0xff99bed4)
        else -> null
    }?.let { stops -> Brush.verticalGradient(stops.map { Color(it) }) }
    fun seamPath(distance: Float) = Path().apply {
        val d = min(distance*u,min(w,h)*.15f)
        addRoundRect(RoundRect(Rect(d,d,w-d,h-d),CornerRadius((radius-d).coerceAtLeast(0f))))
    }
    val edge = seamPath(1f)
    val inset = seamPath(if(f.kind==HIFI) 7f else 4f)
    onDrawBehind {
        clipPath(outline) {
            if(zinc!=null) drawPath(outline,zinc)
            if(weave) drawPath(mesh,f.patternInk.copy(.03f*f.style.intensity/42f))
            when(f.kind) {
                ATOMIC, GOLD, CLOUD, BERRY -> heritageInlay(f,edge,u)
                CLEAR -> {
                    drawPath(rails,seam,style=stroke)
                    scale(-1f,1f) { drawPath(rails,seam,style=stroke) }
                    drawPath(inset,Color.White.copy(.52f),style=stroke)
                    if(f.style.pattern!=0) {
                        drawCircle(f.accent,2.5f*u,Offset(w*.22f,h*.82f))
                        drawCircle(f.glass,2.5f*u,Offset(w*.78f,h*.76f))
                    }
                }
                HIFI -> drawPath(inset,lerp(f.body,f.accent,.42f),style=stroke)
                PIXEL -> drawPath(inset,seam,style=Stroke(u*2))
                MOD -> drawPath(inset,lerp(f.body,f.accent,.24f),style=stroke)
                TERMINAL -> drawPath(inset,lerp(f.body,f.accent,.17f),style=stroke)
                LCD -> repeat(5) { i ->
                    drawLine(seam,Offset((22+i*7)*u,h-36*u),Offset((22+i*7)*u,h-21*u),u*2.4f,StrokeCap.Round)
                }
                else -> Unit
            }
            drawPath(edge,f.line,style=Stroke(u*2))
        }
    }
}

@Composable
internal fun DialArt(f: Face, actions: DialActions, playing: Boolean, pressed: DialKey?) {
    val k = f.kind
    val ink = when {
        f.style.dial!=0 -> contrast(f.ring)
        k==SILVER -> if(f.graphite) Color(0xffa1a1aa) else Color(0xff656572)
        k==CARBON && f.style.accent==0 -> Color(0xffffe2e2)
        else -> contrast(f.ring)
    }
    val hub = when(k) {
        CARBON -> Color(0xff09090b)
        SILVER -> f.body
        LCD -> f.glass
        CLEAR -> f.body
        HIFI -> lerp(f.body,f.ring,.32f)
        PIXEL,PRISM,MOD -> f.accent
        MINIMAL -> f.ring
        TERMINAL, GOLD, EINK -> f.body
        ATOMIC -> lerp(f.ring,f.accent,.52f)
        CLOUD, BERRY, NANO -> f.accent
    }
    val focus by animateFloatAsState(if(pressed!=null) 1f else 0f,tween(min(f.speed,78)),label="Pressão")
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val direct = k.heritage || k==SILVER || k==CARBON
        val axis = if(direct) 1f-32f/112 else (1f+k.hub)/2
        val menuAxis = if(direct) 1f-29f/112 else axis
        val font = (maxWidth.value * (if(direct) 11f/224 else .061f)).coerceIn(10.5f,16f).sp
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width/2
            val c = r*k.hub*(if(pressed==DialKey.CENTER && f.speed>0) 1-.05f*focus else 1f)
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
            if(k==CARBON && f.style.dial==0 && f.style.accent==0)
                drawCircle(Brush.verticalGradient(listOf(f.ring,Color(0xffc10007))),r)
            else if(k==GOLD && f.style.dial==0)
                drawCircle(Brush.linearGradient(listOf(Color(0xffe5c158),f.ring,Color(0xff9a7116))),r)
            else drawCircle(f.ring,r)
            rim(r-thin,edge,thin*1.5f)
            when(k) {
                SILVER -> rim(r-thin*.6f,if(f.graphite) Color(0xff3f3f46) else Color(0xffd4d4d8))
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
                NANO -> rim(r-thin,f.body.copy(.65f))
                ATOMIC -> rim(r-thin,Color.White.copy(.38f),2*thin)
                EINK -> rim(r-thin,f.signal,2*thin)
                GOLD -> rim(r-thin,Color(0xffffdf87),2*thin)
                BERRY, CLOUD -> rim(r-2*thin,lerp(f.ring,f.accent,.32f),4*thin)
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
            if(k==SILVER && f.style.body==0) {
                val stops = if(f.graphite) listOf(Color(0xff27272a),Color(0xff18181b))
                    else listOf(Color(0xffe4e4e7),Color(0xffd4d4d8))
                drawCircle(Brush.verticalGradient(stops,r-c,r+c),c)
            } else if(k==CLOUD || k==BERRY || k==NANO) {
                val start=Offset(r-c,r-c)
                val end=Offset(r+c,r+c)
                val stops=if(k==CLOUD) listOf(hub,Color(0xffa78bfa)) else listOf(lerp(hub,Color.White,.27f),hub)
                drawCircle(Brush.linearGradient(stops,start,end),c)
            } else drawCircle(hub,c)
            if(pressed==DialKey.CENTER) drawCircle(contrast(hub).copy(.17f*focus),c)
            rim(c,when(k) {
                CARBON -> Color(0xff3f3f46)
                SILVER -> if(f.graphite) Color(0xff52525b) else Color(0xffa1a1aa)
                else -> edge
            },if(k==CARBON) thin*2 else thin)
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
                val a = r*(if(direct || k==MINIMAL) .07f else .083f)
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
        Box(Modifier.align(Alignment.TopCenter).height(maxHeight*(1-menuAxis)),Alignment.Center) {
            Text(if(k==TERMINAL) "[menu]" else "MENU",color=ink.copy(.93f),fontFamily=f.type,
                fontSize=font,lineHeight=font,letterSpacing=if(k==MINIMAL) 1.5.sp else .45.sp,
                fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}
