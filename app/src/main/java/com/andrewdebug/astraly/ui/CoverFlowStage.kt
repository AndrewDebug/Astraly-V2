package com.andrewdebug.astraly.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable
internal data class FlowStyle(
    val size: Int=66, val angle: Int=56, val spacing: Int=55, val reflection: Int=13,
    val depth: Int=30, val background: Int=0, val speed: Int=260, val sensitivity: Int=100,
    val feedback: Boolean=true, val density: Int=3
) {
    fun safe()=copy(size=size.coerceIn(38,86),angle=angle.coerceIn(0,72),spacing=spacing.coerceIn(35,85),
        reflection=reflection.coerceIn(0,35),depth=depth.coerceIn(0,50),background=background.coerceIn(0,3),
        speed=speed.coerceIn(100,550),sensitivity=sensitivity.coerceIn(60,175),density=density.coerceIn(1,4))
    fun surface(f: Face?)=when(background) {
        1 -> Color(0xff08090c)
        2 -> Color(0xfff4f2ec)
        3 -> Color(0xff18152c)
        else -> f?.glass ?: Color(0xff101219)
    }
}

private fun Modifier.echo(amount: Int,ground: Color)=if(amount==0) this else drawWithContent {
    drawContent()
    val h=size.height
    val gap=3.dp.toPx()
    val bottom=h*1.21f+gap
    clipRect(0f,h+gap,size.width,bottom) {
        scale(1f,-1f,Offset(0f,h+gap/2)) { this@drawWithContent.drawContent() }
        drawRect(Brush.verticalGradient(listOf(ground.copy(1-amount/100f),ground),h+gap,bottom),
            topLeft=Offset(0f,h+gap),size=androidx.compose.ui.geometry.Size(size.width,h*.22f))
    }
}

@Composable
internal fun FlowSleeve(record: DiscRecord,vault: DiscVault,mono: Boolean) {
    val edition=vault.edition(record.key)
    val scan=(localPrints(record,edition)+edition?.archive?.scans.orEmpty()).firstOrNull { "Front" in it.faces }
    val mod=Modifier.fillMaxSize().then(if(mono) Modifier.grayAlbum() else Modifier)
    if(scan!=null) FlatPrint(scan,"Front",Panel.FRONT,mod) {
        Cover(record.cover,mod,record.coverTrack,RectangleShape)
    } else Cover(record.cover,mod,record.coverTrack,RectangleShape)
}

// Only the visible window is composed. Reuse the same draw pass for the reflection.
@Composable
internal fun FlowStage(
    albums: List<DiscRecord>, vault: DiscVault, style: FlowStyle, index: Int,
    select: (Int)->Unit, open: (DiscRecord)->Unit, modifier: Modifier, preview: Boolean=false
) {
    if(albums.isEmpty()) return
    val display=LocalDisplay.current
    val face=display?.face
    val colors=MaterialTheme.colorScheme
    val ground=style.surface(face)
    val motion=nostalgiaMotion() && face?.style?.animate!=false
    val feedback=style.feedback && LocalFoundation.current.haptics && face?.style?.feedback!=false
    val view=LocalView.current
    val scope=rememberCoroutineScope()
    val limit=albums.lastIndex
    var offset by remember(albums) { mutableFloatStateOf(index.coerceIn(0,limit).toFloat()) }
    var target by remember(albums) { mutableIntStateOf(index.coerceIn(0,limit)) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun focus(i: Int, tick: Boolean) {
        if(i!=target && feedback && tick && !preview) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        target=i
        select(i)
    }
    fun snap(i: Int, tick: Boolean=true): Boolean {
        val next=i.coerceIn(0,limit)
        val moved=next!=target
        job?.cancel()
        focus(next,tick)
        if(!motion) offset=next.toFloat()
        else job=scope.launch {
            animate(offset,next.toFloat(),animationSpec=tween(style.speed)) { value,_ -> offset=value }
        }
        return moved && feedback
    }
    if(!preview) BindWheel({ n -> snap(target+n,false) },{ open(albums[target.coerceIn(0,limit)]) })
    LaunchedEffect(motion) {
        if(!motion) {
            job?.cancel()
            offset=target.toFloat()
        }
    }
    DisposableEffect(albums) { onDispose { job?.cancel() } }
    val nearest by remember(albums) { derivedStateOf { offset.roundToInt().coerceIn(0,limit) } }
    BoxWithConstraints(modifier.clipToBounds().background(ground),Alignment.Center) {
        val edge=minOf(maxWidth*(style.size/100f),maxHeight*(if(style.reflection>0) .775f else .96f))
        val px=with(LocalDensity.current) { edge.toPx().coerceAtLeast(1f) }
        val stride=px*style.spacing/100
        val ratio=style.sensitivity/100f/stride
        val drag=rememberDraggableState { delta ->
            offset=(offset-delta*ratio).coerceIn(0f,limit.toFloat())
            val n=offset.roundToInt()
            if(n!=target) focus(n,true)
        }
        Box(Modifier.fillMaxSize().draggable(drag,Orientation.Horizontal,
            onDragStarted={ job?.cancel() },onDragStopped={ velocity ->
                val inertia=if(motion) (velocity*ratio*.14f).coerceIn(-4f,4f) else 0f
                snap((offset-inertia).roundToInt())
            }).semantics {
                contentDescription = albums[target].title + " · " + albums[target].artist
                stateDescription="${target+1} de ${albums.size}"
                if (!preview) onClick("Abrir álbum") { open(albums[target]); true }
                customActions=listOf(CustomAccessibilityAction("Álbum anterior") { snap(target-1); true },
                    CustomAccessibilityAction("Próximo álbum") { snap(target+1); true })
            }.instrumentKeys(step = { snap(target + it) },
                activate = if (preview) null else ({ open(albums[target]) })),Alignment.Center) {
            val radius=when(face?.kind) {
                WheelKind.CLOUD,WheelKind.BERRY,WheelKind.PRISM -> 9.dp
                WheelKind.PIXEL,WheelKind.EINK,WheelKind.LCD,WheelKind.TERMINAL -> 0.dp
                else -> 3.dp
            }
            val frame=RoundedCornerShape(radius)
            for(i in max(0,nearest-style.density)..min(limit,nearest+style.density)) key(albums[i].key) {
                val record=albums[i]
                val interaction=if(preview) Modifier else Modifier.clickable(role=Role.Button,
                    onClickLabel=if(i==target) "Abrir álbum" else "Selecionar álbum") {
                    if(i==target) open(record) else snap(i)
                }.semantics {
                    contentDescription=record.title+" · "+record.artist
                    selected=i==target
                }
                Box(Modifier.size(edge).zIndex(-abs(i-nearest).toFloat()).graphicsLayer {
                    val distance=i-offset
                    val depth=abs(distance).coerceAtMost(1f)
                    val spread=(abs(distance)-1).coerceAtLeast(0f)*(.46f-style.angle*.003f)
                    translationX=sign(distance)*stride*(depth+spread)
                    translationY=if(style.reflection>0) -px*.075f else 0f
                    rotationY=-distance.coerceIn(-1f,1f)*style.angle
                    cameraDistance=px*5.8f
                    scaleX=1-depth*style.depth/100f
                    scaleY=scaleX
                }.then(interaction)
                    .echo(style.reflection,ground).clip(frame).background(colors.surfaceContainer)
                    .border(1.dp,contrast(ground).copy(.14f),frame)) {
                    FlowSleeve(record,vault,face?.kind==WheelKind.EINK || face?.kind==WheelKind.LCD)
                    Spacer(Modifier.matchParentSize().drawBehind {
                        drawRect(ground.copy(.27f*abs(i-offset).coerceAtMost(1f)))
                    })
                }
            }
        }
    }
}
