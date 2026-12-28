package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.RetroKind.*
import kotlin.math.*

private val graphite=Color(0xff14161c)
private val rubber=Color(0xff080a0e)
private val aluminium=Color(0xffd3d8dc)
private val paper=Color(0xffffeed2)

private fun DrawScope.plate(x: Float,y: Float,w: Float,h: Float,r: Float,fill: Color,line: Color=Color.Transparent) {
    drawRoundRect(fill,Offset(x,y),Size(w,h),CornerRadius(r))
    if(line.alpha>0f) drawRoundRect(line,Offset(x,y),Size(w,h),CornerRadius(r),style=Stroke(1.25f))
}
private fun DrawScope.ring(p: Offset,r: Float,c: Color,width: Float=1f) =
    drawCircle(c,r,p,style=Stroke(width))

private fun DrawScope.hub(p: Offset,r: Float,angle: Float) {
    drawCircle(aluminium,r,p)
    ring(p,r,graphite,1.5f)
    drawCircle(graphite,r*.68f,p)
    rotate(angle,p) {
        repeat(6) { i -> rotate(i*60f,p) {
            drawLine(aluminium,p-Offset(0f,r*.75f),p-Offset(0f,r*.48f),r*.19f)
        } }
    }
    drawCircle(rubber,r*.31f,p)
}

private fun DrawScope.cassette(tone: Color,t: Float,angle: Float,side: Boolean) {
    plate(23f,8f,314f,201f,13f,Color(0xff292d37),aluminium.copy(.58f))
    plate(35f,20f,290f,150f,9f,paper)
    plate(44f,60f,272f,91f,8f,graphite)
    val a=Offset(105f,105f)
    val b=Offset(255f,105f)
    val left=sqrt(450f+1120f*(1-t))
    val right=sqrt(450f+1120f*t)
    drawCircle(Color(0xff69453b),left,a)
    drawCircle(Color(0xff69453b),right,b)
    drawLine(Color(0xffb77d56),a+Offset(0f,left),b+Offset(0f,right),2.2f)
    hub(a,19f,angle)
    hub(b,19f,angle*1.19f)
    plate(142f,92f,76f,22f,8f,Color(0xff50545a))
    repeat(13) { i ->
        val x=149f+i*5.2f
        drawLine(paper,Offset(x,110f),Offset(x,if(i%3==0) 96f else 103f),1.3f)
    }
    drawCircle(tone,3.5f,Offset(149f+t*62.4f,101f))
    repeat(3) { i -> plate(42f,154f+i*4,276f,3f,0f,lerp(tone,graphite,i*.2f)) }
    drawLine(graphite.copy(.46f),Offset(55f,51f),Offset(306f,51f),1f)
    val lip=Path().apply {
        moveTo(64f,208f); lineTo(78f,177f); lineTo(282f,177f); lineTo(296f,208f); close()
    }
    drawPath(lip,graphite)
    for(x in listOf(97f,131f,229f,263f)) drawCircle(rubber,6f,Offset(x,194f))
    drawCircle(tone,4f,Offset(if(side) 317f else 43f,188f))
    plate(45f,61f,270f,89f,7f,Color(0x0cace9ff),Color(0x4cceefff))
}

private fun DrawScope.miniDisc(tone: Color,angle: Float) {
    val blue=Color(0xff4487ac)
    val rim=lerp(tone,aluminium,.48f)
    plate(67f,9f,226f,213f,16f,blue.copy(.55f),rim)
    plate(73f,15f,214f,201f,11f,Color(0x80235078),tone.copy(.56f))
    val p=Offset(180f,111f)
    drawCircle(Brush.linearGradient(listOf(rim,blue,Color(0xff958bd6),rim),
        Offset(88f,45f),Offset(250f,188f)),91f,p)
    repeat(10) { ring(p,55f+it*3.4f,Color.White.copy(.17f)) }
    rotate(angle,p) {
        for(d in listOf(40f,220f)) drawArc(Color.White.copy(.24f),d,48f,false,
            p-Offset(72f,72f),Size(144f,144f),style=Stroke(18f))
    }
    drawCircle(blue,29f,p); ring(p,25f,aluminium,2f); drawCircle(graphite,12f,p)
    plate(174f,12f,86f,124f,5f,Color(0xffb2c6d8),paper)
    plate(192f,23f,37f,73f,4f,Color(0xff1b415e))
    repeat(5) { i -> plate(193f+i*5,106f,2f,18f,1f,blue) }
    plate(81f,180f,198f,29f,5f,Color(0xff102b49),tone.copy(.6f))
    repeat(4) { i -> drawCircle(rim,2.7f,Offset(if(i%2==0) 78f else 282f,if(i<2) 21f else 211f)) }
}

private fun DrawScope.turntable(tone: Color,t: Float,angle: Float,arm: Float) {
    val p=Offset(146f,135f)
    drawCircle(graphite,132f,p)
    ring(p,129f,aluminium,2f)
    drawCircle(rubber,125f,p)
    repeat(32) { i -> ring(p,48f+2.25f*i,Color.White.copy(if(i%8==0) .19f else .078f),if(i%8==0) 1.2f else .65f) }
    rotate(angle,p) {
        repeat(2) { i -> drawArc(Color.White.copy(.07f),50f+i*180f,21f,false,
            p-Offset(82f,82f),Size(164f,164f),style=Stroke(76f)) }
        drawCircle(tone,42f,p)
        drawArc(graphite.copy(.72f),185f,170f,true,p-Offset(40f,40f),Size(80f,80f))
        repeat(5) { i ->
            translate(0f,i*3f) { drawLine(contrast(tone).copy(.65f),Offset(136f,155f),Offset(156f,155f),.7f) } }
        ring(p,37f,paper.copy(.45f))
    }
    drawCircle(aluminium,5f,p); drawCircle(graphite,2.4f,p)
    val pivot=Offset(314f,53f)
    drawCircle(graphite,25f,pivot); ring(pivot,19f,tone)
    plate(310f,127f,21f,10f,2f,rubber)
    rotate(arm*(18f+25f*t),pivot) {
        drawLine(graphite,Offset(314f,33f),Offset(314f,181f),9f,StrokeCap.Round)
        drawLine(aluminium,Offset(314f,33f),Offset(314f,181f),5f,StrokeCap.Round)
        drawLine(aluminium,Offset(314f,181f),Offset(301f,202f),5f,StrokeCap.Round)
        drawLine(tone,Offset(307f,195f),Offset(296f,213f),12f)
        drawCircle(aluminium,12f,pivot); drawCircle(graphite,6f,pivot)
    }
    drawCircle(graphite,12f,Offset(320f,244f)); ring(Offset(320f,244f),7f,tone)
}

private fun DrawScope.reels(tone: Color,t: Float,angle: Float,spoke: Path) {
    plate(1f,1f,358f,188f,12f,graphite,aluminium.copy(.44f))
    val tape=Color(0xffb46e41)
    repeat(2) { i ->
        val p=Offset(93f+174f*i,83f)
        val guide=Offset(62f+236f*i,161f)
        val radius=sqrt(21f*21f+(if(i==0) 1-t else t)*3550)
        drawLine(tape,p+Offset(if(i==0) -radius else radius,0f),guide,3f)
        drawLine(tape,guide,Offset(180f,177f),3f)
        drawCircle(aluminium,7f,guide); drawCircle(graphite,3f,guide)
        drawCircle(rubber,74f,p)
        drawCircle(Color(0xff854c33),radius,p)
        ring(p,72f,aluminium,5f); ring(p,66f,aluminium.copy(.6f))
        translate(p.x,p.y) {
            rotate(if(i==0) angle else angle*1.16f,Offset.Zero) {
                repeat(3) { n -> rotate(120f*n,Offset.Zero) {
                    drawPath(spoke,aluminium)
                    drawLine(graphite.copy(.5f),Offset(0f,-55f),Offset(0f,-34f),3f,StrokeCap.Round)
                } }
            }
        }
        drawCircle(aluminium,20f,p); drawCircle(graphite,13f,p); ring(p,9f,tone,2f)
    }
    plate(147f,156f,66f,20f,4f,aluminium)
    plate(152f,161f,56f,10f,2f,rubber)
}

private fun DrawScope.boxSpeakers(tone: Color,t: Float,angle: Float,body: Color) {
    plate(73f,4f,214f,39f,10f,graphite,aluminium)
    plate(84f,14f,192f,26f,5f,rubber)
    plate(64f,25f,28f,8f,2f,aluminium)
    plate(268f,25f,28f,8f,2f,aluminium)
    plate(2f,31f,356f,146f,9f,lerp(body,graphite,.4f),aluminium.copy(.52f))
    for(x in listOf(65f,295f)) {
        val p=Offset(x,110f)
        drawCircle(rubber,55f,p); ring(p,53f,aluminium,2f)
        drawCircle(Color(0xff303239),43f,p)
        repeat(8) { i -> ring(p,24f+i*2.5f,rubber.copy(.55f),1f) }
        ring(p,20f,tone,2f); drawCircle(graphite,17f,p)
        ring(p,12f,aluminium.copy(.48f))
        drawCircle(rubber,8f,Offset(x-38f,47f)); ring(Offset(x-38f,47f),8f,aluminium)
        repeat(6) { i -> plate(x-23f+i*9f,44f,6f,5f,1f,aluminium.copy(.68f)) }
    }
    plate(125f,53f,110f,92f,4f,rubber,aluminium)
    plate(131f,61f,98f,74f,3f,paper)
    plate(134f,81f,92f,32f,4f,graphite)
    hub(Offset(150f,97f),11f,angle); hub(Offset(210f,97f),11f,angle)
    plate(134f,119f,92f,7f,0f,tone)
    plate(128f,39f,104f,4f,2f,graphite)
    plate(128f,39f,104f*t,4f,2f,tone)
    plate(132f,152f,96f,6f,2f,rubber,aluminium.copy(.4f))
}

private fun DrawScope.console(kind: RetroKind,tone: Color,lit: Color) {
    when(kind) {
        JUKE -> {
            val arch=Path().apply {
                moveTo(12f,140f); cubicTo(12f,-34f,348f,-34f,348f,140f)
            }
            drawPath(arch,lit,style=Stroke(12f))
            drawPath(arch,paper,style=Stroke(2f))
            for(i in 0..20) {
                val a=PI*(1+i/20.0)
                drawCircle(if(i%2==0) lit else paper,3f,Offset(180f+146f*cos(a).toFloat(),137f+107f*sin(a).toFloat()))
            }
            drawArc(graphite,180f,180f,true,Offset(90f,47f),Size(180f,180f))
            repeat(7) { i ->
                drawArc(aluminium.copy(.4f),180f,180f,false,Offset(102f+i*6,59f+i*6),
                    Size(156f-i*12,156f-i*12),style=Stroke(1f))
            }
            drawArc(tone,180f,180f,true,Offset(152f,109f),Size(56f,56f))
            drawCircle(graphite,6f,Offset(180f,137f))
            plate(21f,135f,318f,6f,3f,lit)
            for(x in listOf(43f,317f)) {
                repeat(3) { i ->
                    val length=27f-i*5f
                    plate(x-length/2,103f+i*9, length,4f,2f,paper)
                }
            }
        }
        CRT -> {
            plate(5f,8f,350f,154f,25f,graphite,aluminium.copy(.6f))
            plate(15f,18f,330f,134f,19f,Color(0xff060e0c),tone.copy(.5f))
            repeat(15) { i -> drawLine(tone.copy(.13f),Offset(40f+i*20,25f),Offset(40f+i*20,145f)) }
            repeat(7) { i -> drawLine(tone.copy(.13f),Offset(24f,25f+i*20),Offset(336f,25f+i*20)) }
            drawLine(tone.copy(.55f),Offset(28f,85f),Offset(332f,85f),1.2f)
        }
        RACK -> {
            plate(1f,4f,358f,145f,6f,graphite,aluminium.copy(.55f))
            plate(20f,13f,320f,125f,3f,rubber,tone.copy(.55f))
            for(x in listOf(10f,350f)) for(y in listOf(16f,136f)) drawCircle(aluminium,2.3f,Offset(x,y))
            repeat(31) { i -> plate(30f+i*10,122f,1.5f,if(i%5==0) 9f else 4f,0f,lit) }
        }
        else -> Unit
    }
}

// Integrate deltas only while the mechanism is on-screen. No angle jump on
// foreground, seek or pause. Vinyl alone retains a short coast after pause.
@Composable
private fun rotation(kind: RetroKind,active: Boolean,allowed: Boolean,rate: Float): State<Float> {
    val angle=remember(kind) { mutableFloatStateOf(0f) }
    val vinyl=kind==VINYL
    val rpm=when(kind) { VINYL -> 33.333f; MD -> 26f; REELS -> 17f; else -> 21f }
    val speed by animateFloatAsState(if(active && allowed) rate else 0f,
        tween(if(vinyl && allowed) 620 else 0),label="Velocidade da mídia")
    val run=allowed && (active || vinyl && speed>0f)
    val current by rememberUpdatedState(if(vinyl) speed else rate)
    LaunchedEffect(run,kind) {
        if(!run) return@LaunchedEffect
        var last=withFrameNanos { it }
        while(true) withFrameNanos { now ->
            val elapsed=(now-last).coerceIn(0L,80_000_000L)/1e9f
            // Common period of both reel ratios.
            angle.floatValue=(angle.floatValue+elapsed*6f*rpm*current)%36000f
            last=now
        }
    }
    return angle
}

@Composable
internal fun RetroMechanism(kit: RetroKit,model: MusicViewModel?,state: PlaybackState,
                            modifier: Modifier,loaded: Boolean=true,sideB: Boolean=false) {
    val kind=kit.kind
    var visible by remember { mutableStateOf(false) }
    val motor=kind in setOf(TAPE,MD,VINYL,REELS,BOOM)
    val playing=state.advancing && !state.buffering && !state.failed && state.current!=null && loaded
    val angle=rotation(kind,playing,kit.moving && visible && motor,
        kit.style.speed/100f*(state.remote?.speed ?: 1f).coerceIn(0f,4f))
    val arm=animateFloatAsState(if(playing) 1f else 0f,tween(kit.duration),label="Braço")
    val door=animateFloatAsState(if(loaded) 0f else 1f,tween(kit.duration),label="Compartimento")
    val clock=if(visible && model!=null && motor && kind!=MD && state.remote?.positionKnown!=false && state.duration>0)
        model.playback.position.collectAsStateWithLifecycle(model.playback.positionMs) else null
    val tone=kit.accent
    val height=360f/kind.ratio
    Spacer(modifier.onGloballyPositioned { visible=!it.boundsInWindow().isEmpty }.semantics {
        contentDescription=kind.title+" · representação ilustrativa"
        stateDescription=if(!loaded) "Compartimento aberto" else if(playing) "Em reprodução" else "Em repouso"
    }.clipToBounds().drawWithCache {
        val factor=min(size.width/360f,size.height/height)
        val left=(size.width-360*factor)/2
        val top=(size.height-height*factor)/2
        val spoke=Path().apply {
            moveTo(-15f,-69f); lineTo(15f,-69f); lineTo(7f,-15f); lineTo(-7f,-15f); close()
        }
        onDrawBehind {
            val t=if(clock==null) .5f else (clock.value.toFloat()/state.duration.coerceAtLeast(1)).coerceIn(0f,1f)
            translate(left,top) {
                scale(factor,factor,Offset.Zero) {
                    clipRect(0f,0f,360f,height) {
                        when(kind) {
                            MD,TAPE -> {
                                plate(6f,2f,348f,height-4f,16f,rubber,kit.edge)
                                repeat(2) { hub(Offset(105f+150f*it,height/2),14f,0f) }
                                plate(90f,height-30f,180f,5f,2f,kit.light)
                                translate(0f,-height*door.value) {
                                    if(kind==MD) miniDisc(tone,angle.value)
                                    else cassette(tone,t,angle.value,sideB)
                                }
                            }
                            REELS -> reels(tone,t,angle.value,spoke)
                            BOOM -> boxSpeakers(tone,t,angle.value,kit.body)
                            VINYL -> turntable(tone,t,angle.value,arm.value)
                            else -> console(kind,tone,kit.light)
                        }
                    }
                }
            }
        }
    })
}
