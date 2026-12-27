package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.andrewdebug.astraly.ui.WheelKind.*

internal fun DrawScope.berryEars(f: Face) {
    val u=size.width/380
    for(side in listOf(-1,1)) {
        val pivot=Offset(center.x+side*122*u,4*u)
        rotate(12f*side,pivot) {
            val origin=pivot-Offset(28*u,24*u)
            val extent=Size(56*u,48*u)
            drawRoundRect(lerp(f.body,f.accent,.32f),origin,extent,CornerRadius(20*u))
            drawRoundRect(Color.White,origin,extent,CornerRadius(20*u),style=Stroke(4*u))
        }
    }
}

internal fun DrawScope.heritageInlay(f: Face,edge: Path,u: Float) {
    val w=size.width
    val h=size.height
    when(f.kind) {
        GOLD -> {
            drawPath(edge,Brush.linearGradient(listOf(Color(0xffd4af37),Color(0xffb8860b),Color(0xff8c6214))),
                style=Stroke(16*u))
            drawRoundRect(Color(0xffecd598),Offset(8*u,8*u),Size(w-16*u,h-16*u),CornerRadius(28*u),style=Stroke(u))
        }
        ATOMIC -> {
            repeat(16) { i ->
                val x=(10+24*i)*u
                drawLine(Color.White.copy(.065f),Offset(x,0f),Offset(x,h),1.3f*u)
                val y=h*(if(i%2==0) .74f else .83f)
                drawLine(Color.White.copy(.12f),Offset(x,y),Offset(x+24*u,y-24*u),u)
                drawCircle(if(i%2==0) f.accent else Color(0xff7dd3fc),2.4f*u,Offset(x,y))
            }
            drawPath(edge,Color.White.copy(.36f),style=Stroke(4*u))
        }
        CLOUD,BERRY -> drawPath(edge,Color.White,style=Stroke(6*u))
        else -> Unit
    }
}

// SonicPod's 80-unit buddy artwork. React to selection without a permanent animation loop.
@Composable
internal fun HeritageBuddy(f: Face,index: Int,modifier: Modifier,cat: Boolean=false) {
    val hop=remember { Animatable(0f) }
    LaunchedEffect(index,f.speed) {
        if(f.speed>0) {
            hop.snapTo(0f)
            hop.animateTo(1f,tween(125))
            hop.animateTo(0f,tween(210))
        } else hop.snapTo(0f)
    }
    Canvas(modifier) {
        val u=minOf(size.minDimension/94,density)
        val stroke=Stroke(2.5f)
        val pink=lerp(f.accent,Color.White,.21f)
        translate(center.x-40*u,center.y-(40+6*hop.value)*u) {
            scale(u,u,Offset.Zero) {
                if(f.kind==CLOUD) {
                    drawCircle(pink,20f,Offset(41f,35f))
                    drawRoundRect(pink,Offset(5f,32f),Size(70f,27f),CornerRadius(16f))
                    drawCircle(Color.White,17f,Offset(41f,35f))
                    drawRoundRect(Color.White,Offset(8f,35f),Size(64f,21f),CornerRadius(14f))
                } else {
                    for(x in listOf(28f,52f)) {
                        if(cat) {
                            val d=if(x<40) 1 else -1
                            val ear=Path().apply {
                                moveTo(x-10*d,32f); lineTo(x-4*d,10f); lineTo(x+10*d,24f); close()
                            }
                            drawPath(ear,Color.White)
                            drawPath(ear,pink,style=stroke)
                        } else {
                            val pos=Offset(x-7,3f)
                            drawOval(Color.White,pos,Size(14f,30f))
                            drawOval(pink,pos,Size(14f,30f),style=stroke)
                            drawOval(Color(0xfffbcfe8),Offset(x-3.5f,10f),Size(7f,18f))
                        }
                    }
                    drawCircle(Color.White,24f,Offset(40f,46f))
                    drawCircle(pink,24f,Offset(40f,46f),style=stroke)
                }
                for(d in listOf(-1,1)) {
                    drawOval(Color(0xbffda4af),Offset(35.5f+14*d,47f),Size(9f,5.6f))
                    drawCircle(Color(0xff482e41),2.25f,Offset(40f+9*d,42f))
                }
                drawArc(Color(0xff482e41),15f,150f,false,Offset(36f,45f),Size(8f,6f),style=Stroke(2f))
            }
        }
    }
}
