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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.WheelStyle
import com.andrewdebug.astraly.ui.WheelKind.*
import kotlin.math.*

internal enum class WheelKind(
    val title: String, val brand: String, val shell: Long, val ring: Long, val panel: Long,
    val keyColor: Long, val curve: Float, val bezel: Int, val diameter: Float,
    val share: Float, val hub: Float, val tempo: Int
) {
    SILVER("Classic Silver","Astraly",0xffd7dbdf,0xfffafafa,0xfff9fafc,0xff1666cd,.112f,10,.74f,.408f,.35f,180),
    CARBON("Stealth Carbon","CARBON.OS",0xff18191e,0xffcc0017,0xff070709,0xffe10822,.091f,7,.79f,.431f,.35f,85),
    LCD("Retro LCD","A • LCD",0xffdbd5bc,0xff464b44,0xffc1cca1,0xff263729,.056f,3,.69f,.39f,.41f,60),
    PRISM("Astraly Prism","Prism",0xff29243c,0xff383052,0xff130f22,0xffc3a4ff,.138f,20,.762f,.414f,.38f,265),
    CLEAR("Clear Edition","A / ICE",0xffa8d4e4,0xffc2e4ed,0xff102d42,0xff75e2fa,.083f,12,.73f,.396f,.33f,205),
    HIFI("Hi-Fi Reference","REFERENCE",0xff252829,0xff151818,0xff090f12,0xfff7ae56,.039f,4,.704f,.371f,.36f,125),
    TERMINAL("Terminal OS","astraly",0xff141f1c,0xff0c1613,0xff030e0a,0xff7aefa6,.067f,2,.666f,.35f,.42f,45),
    PIXEL("Pixel OS","PIXEL",0xff8178ab,0xff39344f,0xff211e39,0xffffdb7d,.075f,1,.72f,.398f,.385f,95),
    MOD("Mod OS","MOD / 10",0xff24272f,0xff393f49,0xff101419,0xff91e0ca,.05f,9,.68f,.364f,.39f,155),
    MINIMAL("Minimal OS","Astraly.",0xffeeece6,0xffeeece6,0xfffaf9f5,0xff171715,.123f,15,.755f,.407f,.312f,245);

    val id get() = "wheel-" + name.lowercase()
    val defaults get() = if (this == CARBON) WheelStyle(pattern = 1, intensity = 32) else WheelStyle()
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

@Composable
internal fun WheelFace(f: Face, actions: DialActions, playing: Boolean, preview: Boolean = false, screen: @Composable () -> Unit) {
    val k = f.kind
    val s = f.style
    val shell = vectorShell(f.body, f.line, f.patternInk, s.pattern, s.intensity, s.pitch, k.curve)
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val side = maxWidth > maxHeight * 1.14f || maxHeight < 390.dp && maxWidth >= 450.dp
        val threshold = if (preview) 290.dp else 390.dp
        val hidden = maxHeight < threshold && !side || maxHeight < 190.dp || maxWidth < 165.dp
        val aspect = when {
            side || hidden -> 2.75f
            preview -> .72f
            else -> 1.1f
        }
        val width = minOf(maxWidth * .948f, maxHeight * aspect)
        val height = maxHeight * .968f
        val inset = minOf(if (k == TERMINAL || k == HIFI) 12.dp else 17.dp, width * .045f, height * .06f)
        val space = if (side) minOf(height * .86f, width * .435f) else minOf(width * k.diameter, height * k.share)
        val size = if (hidden) 0.dp else space.coerceAtLeast(144.dp).coerceAtMost(minOf(width, height) - inset * 2)
        val frame = RoundedCornerShape(k.bezel.dp)
        val bezel = if (k == LCD || k == PIXEL) 4.dp else 2.dp
        Box(Modifier.size(width, height).then(shell).then(remember(f) { Modifier.engraving(f) }).padding(inset)) {
            val gap = if (hidden) 0.dp else inset
            val display = if (side) Modifier.padding(end = size + gap) else Modifier.padding(bottom = size + gap)
            Box(display.fillMaxSize().border(1.dp, f.line, frame).background(Color(0xff101114), frame)
                .padding(bezel).clip(RoundedCornerShape((k.bezel.dp - bezel).coerceAtLeast(0.dp)))
                .background(f.glass)) { screen() }
            if (!hidden) DialSurface(f, actions, playing,
                Modifier.align(if (side) Alignment.CenterEnd else Alignment.BottomCenter).size(size))
        }
    }
}

private fun Modifier.engraving(f: Face) = drawWithCache {
    val w = size.width
    val h = size.height
    val u = min(w, h) / 100
    val path = Path()
    val k = f.kind
    val bounds = Path().apply {
        addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(minOf(w*k.curve, h*.115f, 48.dp.toPx()))))
    }
    if (k == CLEAR) for (i in 0..6) {
        val x = u * (2 + i * 1.55f)
        path.moveTo(x, h*.3f)
        path.lineTo(x, h*.69f + i*u)
        path.relativeLineTo(9*u,9*u)
        path.lineTo(x+9*u,h-10*u)
        path.addOval(Rect(Offset(x+9*u,h-9*u),.82f*u))
    }
    val hair = Stroke(.85.dp.toPx())
    onDrawBehind {
        clipPath(bounds) {
            when (k) {
                CLEAR -> {
                    drawPath(path, f.line, style = hair)
                    scale(-1f, 1f) { drawPath(path, f.line, style = hair) }
                }
                PRISM -> {
                    val stripe = Brush.horizontalGradient(listOf(f.accent.copy(.06f), f.accent.copy(.48f)))
                    for (i in 0..2) drawLine(stripe, Offset(w*.55f+i*6*u,h), Offset(w,h-45*u+i*6*u), u*.65f)
                }
                HIFI -> for (i in 0..5) drawLine(f.line, Offset(6*u,h-(5+i*1.6f)*u),
                    Offset(11*u,h-(5+i*1.6f)*u), u*.48f)
                LCD -> for (i in 0..3) drawRoundRect(f.line, Offset(w-(7+i*2)*u,h-14*u),
                    Size(.85f*u,8*u),CornerRadius(.4f*u))
                PIXEL -> for (i in 0..2) drawRect(f.accent, Offset((5+i*2.5f)*u,h-8*u),Size(1.6f*u,1.6f*u))
                MOD -> drawRoundRect(f.accent, Offset(w*.88f,h-6*u), Size(7*u,u), CornerRadius(u/2))
                else -> Unit
            }
        }
    }
}

@Composable
internal fun DialArt(f: Face, actions: DialActions, playing: Boolean, pressed: DialKey?) {
    val k = f.kind
    val ink = contrast(f.ring)
    val hub = when (k) {
        CARBON, PIXEL -> f.glass
        LCD, PRISM, MOD -> f.accent
        else -> f.body
    }
    val depression by animateFloatAsState(if (pressed == null) 0f else 1f, tween(min(75,f.speed)), label="Tecla")
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val keyPosition = (1 + k.hub) / 4
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val hair = Stroke(1.dp.toPx())
            val outline = lerp(f.ring, ink, .24f)
            drawCircle(f.ring.copy(if (k == CLEAR) .79f else 1f), r)
            drawCircle(outline, r-hair.width/2, style=hair)
            when (k) {
                SILVER -> drawCircle(outline,r*(k.hub+.025f),style=hair)
                CARBON -> for (i in 0..3) drawArc(ink.copy(.34f),32f+i*90,26f,false,
                    Offset(r*.028f,r*.028f),size*.944f,style=Stroke(.012f*r))
                LCD -> repeat(4) { rotate(45f+90*it) { drawLine(f.body,center+Offset(0f,r*k.hub),center+Offset(0f,r),r*.035f) } }
                PRISM -> repeat(8) { rotate(22.5f+45*it) {
                    drawLine(f.accent,center+Offset(-r*.08f,-r*.89f),center+Offset(r*.08f,-r*.94f),r*.024f)
                } }
                CLEAR -> {
                    drawCircle(f.line,r*.93f,style=hair)
                    drawCircle(f.line,r*.46f,style=hair)
                    repeat(4) { rotate(45f+90*it) { drawCircle(ink.copy(.53f),r*.022f,center+Offset(0f,r*.72f)) } }
                }
                HIFI -> repeat(60) { rotate(it*6f) {
                    drawLine(if(it%5==0) f.accent else outline, center+Offset(0f,-r*.97f),
                        center+Offset(0f,-r*(if(it%5==0) .88f else .93f)),hair.width)
                } }
                TERMINAL -> repeat(4) { drawArc(f.accent, it*90f-17,34f,false,Offset(r*.05f,r*.05f),size*.9f,style=hair) }
                PIXEL -> repeat(4) { rotate(90f*it) { repeat(3) { j ->
                    drawRect(f.body,center+Offset((.43f+j*.07f)*r,(-.57f+j*.07f)*r),Size(r*.052f,r*.052f))
                } } }
                MOD -> repeat(4) { drawArc(outline, it*90f-42,84f,false,Offset(r*.05f,r*.05f),size*.9f,style=Stroke(r*.055f)) }
                MINIMAL -> drawCircle(outline,r*.955f,style=Stroke(.5.dp.toPx()))
            }
            drawCircle(lerp(hub, contrast(hub), depression*.12f),r*k.hub)
            drawCircle(outline,r*k.hub,style=hair)
            if (k == TERMINAL || k == CLEAR || k == HIFI) drawCircle(contrast(hub),r*.036f)
            if (k == PRISM) rotate(45f) { drawRect(contrast(hub),center-Offset(r*.085f,r*.085f), Size(.17f*r,.17f*r),style=hair) }
            fun glyph(key: DialKey, x: Float, y: Float, dir: Int) {
                val color = ink.copy(if(actions.enabled(key)) .93f else .31f)
                val a = r*.078f
                translate(center.x+x,center.y+y) {
                    if (pressed == key) drawCircle(ink.copy(.11f),r*.18f,Offset.Zero)
                    if (key == DialKey.PLAY && playing) {
                        for(i in listOf(-.75f,.22f)) drawRect(color,Offset(a*i,-a),Size(a*.53f,2*a))
                    } else {
                        val d = a*dir
                        val triangle = Path().apply { moveTo(-.79f*d,-a); lineTo(.84f*d,0f); lineTo(-.79f*d,a); close() }
                        drawPath(triangle, color)
                        if (key != DialKey.PLAY) drawLine(color,Offset(.95f*d,-a),Offset(.95f*d,a),a*.31f)
                    }
                }
            }
            val offset = keyPosition*r*2
            glyph(DialKey.PLAY,0f,offset,1)
            glyph(DialKey.PREVIOUS,-offset,0f,-1)
            glyph(DialKey.NEXT,offset,0f,1)
        }
        val labelSize = (maxWidth.value*.061f).coerceIn(10f,16f).sp
        Box(Modifier.align(Alignment.TopCenter).height(maxHeight*(1-2*keyPosition)), Alignment.Center) {
            Text(if (k==TERMINAL) "[menu]" else "MENU",color=ink.copy(if(pressed==DialKey.MENU) .54f else .92f),
                fontFamily=f.type,fontSize=labelSize,
                letterSpacing=if(k==MINIMAL) 2.sp else .6.sp, fontWeight=FontWeight.SemiBold,
                maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}
