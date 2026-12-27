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
import androidx.compose.ui.graphics.drawscope.clipPath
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
        (listOfNotNull(playing)+context).map { it.label() }.distinctBy { it.id }.take(3)
    }
    val selected = if(browsing) choice.label() else recent.firstOrNull()
    val previous = if(browsing) options.getOrNull(index-1)?.label() else recent.getOrNull(1)
    val next = if(browsing) options.getOrNull(index+1)?.label() else recent.getOrNull(2)
    val position = if(browsing) index else 0
    val offset = remember(browsing) { Animatable(position.toFloat()) }
    LaunchedEffect(position,f.speed) {
        val delta = position-offset.value
        if(f.speed==0) offset.snapTo(position.toFloat()) else {
            if(abs(delta)>1f) offset.snapTo(position-delta.sign)
            offset.animateTo(position.toFloat(),tween(f.speed))
        }
    }
    val fill = when (k) {
        PRISM, MOD -> lerp(f.glass,f.accent,.09f)
        SILVER -> lerp(f.glass,f.text,.046f)
        MINIMAL, TERMINAL -> f.glass
        else -> lerp(f.glass,f.text,.055f)
    }
    BoxWithConstraints(modifier.clipToBounds().background(fill)) {
        val edge = minOf(maxWidth*.66f,(maxHeight-51.dp).coerceAtLeast(40.dp))
        val radius = when(k) { PRISM -> 12; CLEAR, MOD -> 7; SILVER -> 4; else -> 1 }.dp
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
                            alpha = (1f-.35f*depth)*(2f-abs(d)).coerceIn(0f,1f)
                        }.perspectiveCut(distance)
                        Cover(sleeve.url,if(k==LCD) slab.grayAlbum() else slab,sleeve.trackId,RoundedCornerShape(radius))
                    }
                }
            }
            Letter(f,selected?.title ?: choice.title,Modifier.padding(horizontal=5.dp),
                if(k==MINIMAL) 15 else 12,strong=true,center=true)
            if(k!=MINIMAL) (selected?.credit ?: choice.note)?.let {
                Letter(f,it,Modifier.padding(horizontal=5.dp),11,f.quiet,center=true)
            }
        }
    }
}

// Flat trapezoidal masks and horizontal compression, no camera or 3D transform.
private fun Modifier.perspectiveCut(distance: ()->Float) = drawWithCache {
    val mask = Path()
    onDrawWithContent {
        val inset = distance().coerceIn(-1f,1f)*size.height*.115f
        val left = max(0f,-inset)
        val right = max(0f,inset)
        mask.reset()
        mask.moveTo(0f,left)
        mask.lineTo(size.width,right)
        mask.lineTo(size.width,size.height-right)
        mask.lineTo(0f,size.height-left)
        mask.close()
        clipPath(mask) { this@onDrawWithContent.drawContent() }
    }
}
