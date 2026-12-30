package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.ui.WheelKind.*
import kotlin.math.*

private data class SleeveLabel(val title: String, val credit: String?, val url: String?, val trackId: String?) {
    val id get() = url ?: trackId ?: title
}
private fun Track.label() = SleeveLabel(title,artist,cover,id)

private fun Option.label(): SleeveLabel {
    val album = symbol==11
    val credit = if(album) song?.artist ?: note else note ?: song?.artist
    return SleeveLabel(title,credit,art ?: song?.cover,song?.id)
}

// Only the selected entry and its two immediate neighbours use the existing
// cover loader. Track IDs keep local overrides and Connect artwork intact.
@Composable
internal fun SleevePanel(screen: Display, options: List<Option>, index: Int,
                         directory: Boolean, context: List<Track>, modifier: Modifier) {
    val f = screen.face
    val k = f.kind
    val choice = options[index]
    val browsing = !directory && (choice.art!=null || choice.song!=null || choice.symbol==11 || choice.symbol==12)
    val playing = screen.song
    val recent = remember(playing,context) {
        (listOfNotNull(playing)+context).map { it.label() }.distinctBy { it.id }.take(5)
    }
    // Swiping the menu preview browses only existing artwork. In catalog
    // lists it moves the same cursor as the wheel without confirming playback.
    var peek by remember(playing?.id,screen.owner) { mutableIntStateOf(0) }
    val position = if(browsing) index else peek.coerceIn(0,recent.lastIndex.coerceAtLeast(0))
    // Keep the current song centred with context on both sides even on entry.
    val cycle = !browsing && recent.size>2
    val selected = if(browsing) choice.label() else recent.getOrNull(position)
    val previous = if(browsing) options.getOrNull(index-1)?.label() else if(cycle) recent[(position+recent.size-1)%recent.size] else recent.getOrNull(position-1)
    val next = if(browsing) options.getOrNull(index+1)?.label() else if(cycle) recent[(position+1)%recent.size] else recent.getOrNull(position+1)
    val move by rememberUpdatedState<(Int)->Boolean> { step ->
        if(browsing) screen.selector[screen.owner]?.turn?.invoke(step) ?: false
        else {
            val old=peek
            peek=if(cycle) (position+step+recent.size)%recent.size
                else (position+step).coerceIn(0,recent.lastIndex.coerceAtLeast(0))
            old!=peek
        }
    }
    val offset = remember(browsing,playing?.id.takeUnless { browsing }) { Animatable(position.toFloat()) }
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(playing?.id,browsing,f.speed) {
        if(!browsing && f.speed>0) {
            reveal.snapTo(.35f)
            reveal.animateTo(1f,tween(f.speed))
        } else reveal.snapTo(1f)
    }
    LaunchedEffect(position,f.speed) {
        val delta = position-offset.value
        if(f.speed==0) offset.snapTo(position.toFloat()) else {
            if(abs(delta)>1f) {
                val direction = if(cycle && abs(delta)>recent.size/2f) -delta.sign else delta.sign
                offset.snapTo(position-direction)
            }
            offset.animateTo(position.toFloat(),tween(f.speed))
        }
    }
    val fill = when (k) {
        PRISM, MOD -> lerp(f.glass,f.accent,.09f)
        SILVER -> lerp(f.glass,f.text,.046f)
        MINIMAL, TERMINAL -> f.glass
        else -> lerp(f.glass,f.text,.055f)
    }
    val surface = if(k==SILVER && f.style.glass==0 && !f.graphite)
        Modifier.background(Brush.verticalGradient(listOf(Color(0xfff4f4f5),Color(0xffeaeaec))))
        else Modifier.background(fill)
    val gesture = if((browsing && options.size>1) || (!browsing && recent.size>1))
        Modifier.pointerInput(screen.owner,browsing) {
            var pixels=0f
            detectHorizontalDragGestures(onDragStart={ pixels=0f }) { change,dx ->
                change.consume()
                pixels+=dx
                val threshold=(size.width*.35f).coerceAtLeast(1f)
                if(abs(pixels)>=threshold) {
                    move(if(pixels<0) 1 else -1)
                    pixels%=threshold
                }
            }
        }.semantics {
            contentDescription="Prévia de capas"
            customActions=listOf(CustomAccessibilityAction("Capa anterior"){ move(-1) },
                CustomAccessibilityAction("Próxima capa"){ move(1) })
        }.instrumentKeys(step = { move(it) }) else Modifier
    BoxWithConstraints(modifier.clipToBounds().then(surface).then(gesture)) {
        val edge = minOf(maxWidth*(if(k==SILVER) .61f else .66f),(maxHeight-51.dp).coerceAtLeast(40.dp))
        val radius = when(k) { PRISM -> 12; CLEAR, MOD -> 7; SILVER -> 6; else -> 1 }.dp
        val entries = listOf(-1 to previous,1 to next,0 to selected)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically)) {
            if(k==MINIMAL) Letter(f,selected?.credit ?: choice.title,size=11,ink=f.quiet,center=true)
            Box(Modifier.fillMaxWidth().height(edge+6.dp).clipToBounds(),Alignment.Center) {
                if(selected==null || (selected.trackId==null && selected.url==null)) {
                    WheelIcon(f,choice.symbol,f.signal)
                } else for((slot,sleeve) in entries) {
                    if(sleeve==null || slot!=0 && (sleeve.id==selected.id || sleeve.url==null && sleeve.trackId==null)) continue
                    key(position+slot,sleeve.id) {
                        val distance = { (position+slot-offset.value).coerceIn(-2f,2f) }
                        val slab = Modifier.size(edge).graphicsLayer {
                            val d = distance()
                            val depth = abs(d).coerceIn(0f,1f)
                            translationX = edge.toPx()*d*.608f
                            scaleX = 1f-.64f*depth
                            scaleY = 1f-.235f*depth
                            alpha = reveal.value*(1f-.35f*depth)*(2f-abs(d)).coerceIn(0f,1f)
                        }.perspectiveCut(distance).border(1.dp,f.text.copy(.13f),RoundedCornerShape(radius))
                        Cover(sleeve.url,if(k==LCD || k==EINK) slab.grayAlbum() else slab,sleeve.trackId,RoundedCornerShape(radius))
                    }
                }
            }
            val caption = Modifier.padding(horizontal=7.dp)
            Letter(f,selected?.title ?: choice.title,if(f.speed>0) caption.basicMarquee(iterations=1,
                initialDelayMillis=1350) else caption,if(k==MINIMAL) 15 else if(k==SILVER) 11 else 12,
                strong=true,center=true)
            if(k!=MINIMAL) (selected?.credit ?: choice.note)?.let {
                Letter(f,it,Modifier.padding(horizontal=5.dp),11,f.quiet,center=true)
            }
        }
    }
}

// Project the whole bitmap into a quadrilateral on the 2D canvas.
// All four corners stay in the original layer bounds. No camera or 3D surface.
private fun Modifier.perspectiveCut(distance: ()->Float) = drawWithCache {
    val transform = android.graphics.Matrix()
    val w=size.width
    val h=size.height
    val rectangle=floatArrayOf(0f,0f,w,0f,w,h,0f,h)
    val trapezoid=rectangle.copyOf()
    onDrawWithContent {
        val inset = distance().coerceIn(-1f,1f)*h*.135f
        val left = max(0f,-inset)
        val right = max(0f,inset)
        trapezoid[1]=left
        trapezoid[3]=right
        trapezoid[5]=h-right
        trapezoid[7]=h-left
        if(inset==0f || !transform.setPolyToPoly(rectangle,0,trapezoid,0,4)) {
            drawContent()
        } else {
            val canvas=drawContext.canvas.nativeCanvas
            val save=canvas.save()
            try {
                canvas.concat(transform)
                drawContent()
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }
}
