package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable
import kotlin.math.*

// Coordinates are relative to the oriented, decoded image. Keep the original
// scan untouched even when several disjoint regions can be used.
@Serializable
internal data class ScanFit(
    val width: Int, val height: Int, val role: String,
    val x: Int = 0, val y: Int = 0, val w: Int = width, val h: Int = height,
    val confidence: Int = 0, val fold: Float = 0f, val note: String = "",
    val rejection: String = "", val rotation: Int = 0
) {
    val accepted get() = rejection.isEmpty()
    val changed get() = w!=width || h!=height || rotation!=0 || fold>0f
    fun describe(): String = buildList {
        add("$width × $height px (entrada)")
        if (!accepted) add("Incompatível · $rejection")
        else {
            add("$role · ($x, $y) · $w × $h")
            if (role=="Medium") add("centro ${x+w/2f}, ${y+h/2f} · raio ${w/2f}")
            if (confidence>0) add("suporte do contorno $confidence%")
            if (rotation!=0) add("giro $rotation°")
        }
        if (note.isNotEmpty()) add(note)
    }.joinToString(" · ")
}

// Work on a bounded, aspect-preserving sample only. Edge votes propose
// centres; a separate radial check must support a circle in every quadrant.
internal class ScanAnalysis(private val pixels: IntArray, private val w: Int, private val h: Int,
    private val width: Int, private val height: Int) {
    private fun diff(a: Int,b: Int) = max(
        max(abs((a ushr 16 and 255)-(b ushr 16 and 255)),abs((a ushr 8 and 255)-(b ushr 8 and 255))),
        max(abs((a and 255)-(b and 255)),abs((a ushr 24)-(b ushr 24))))
    private fun at(x: Int,y: Int) = pixels[y*w+x]
    private fun gray(a: Int) = ((a ushr 16 and 255)*3+(a ushr 8 and 255)*6+(a and 255))/10
    private val dx = DoubleArray(64) { cos(it*PI/32) }
    private val dy = DoubleArray(64) { sin(it*PI/32) }
    private data class Ring(val x: Double,val y: Double,val r: Double,val support: Int,val score: Double)

    // Remove only a neutral, uniform scanner bed with a distinct boundary.
    // A dark design or a white page with no measurable boundary stays intact.
    private fun margin(vertical: Boolean, far: Boolean): Int {
        val length=if (vertical) w else h
        val across=if (vertical) h else w
        fun sample(d: Int,i: Int): Int {
            val k=if (far) length-1-d else d
            return if (vertical) at(k,i) else at(i,k)
        }
        val base=sample(0,across/2)
        if ((base ushr 24)>16 && gray(base) !in 225..255 && gray(base)>16) return 0
        for (d in 0..length/5) {
            var changed=0
            for (i in 0 until across) if (diff(sample(d,i),base)>21) changed++
            if (changed*100>across*4) {
                if (d<2) return 0
                val next=(d+2).coerceAtMost(length-1)
                var edge=0
                for (i in 0 until across) if (diff(sample(next,i),base)>30) edge++
                return if (edge*3>across) d-1 else 0
            }
        }
        return 0
    }

    private fun circle(x: Double,y: Double,r: Double, bore: Boolean=false): Ring? {
        val step=if (bore) .95 else 1.45
        var count=0
        var power=0
        var stable=0
        var quarter=0
        for (i in dx.indices) {
            fun sample(distance: Double): Int {
                val u=(x+dx[i]*distance).roundToInt().coerceIn(0,w-1)
                val v=(y+dy[i]*distance).roundToInt().coerceIn(0,h-1)
                return at(u,v)
            }
            val inner=sample(r-step)
            val outer=sample(r+step)
            val edge=diff(inner,outer)
            val adjacent=min(diff(inner,sample(r-2*step)),diff(outer,sample(r+2*step)))
            if (edge>=22 && edge>adjacent*1.6) {
                count++; quarter++
                power+=min(edge,110)
                if (adjacent<15) stable++
            }
            if (i%16==15) {
                if (quarter < (if (bore) 10 else 7)) return null
                quarter=0
            }
        }
        if (count < (if (bore) 48 else 40) || stable < 28) return null
        return Ring(x,y,r,count*100/64,count+power/110.0+stable*.4+r*.12)
    }

    private fun rings(left: Int, top: Int, right: Int, bottom: Int): List<Ring> {
        val size=min(w,h)
        val votes=IntArray(w*h)
        for (y in 2 until h-2) for (x in 2 until w-2) {
            val gx=gray(at(x+1,y))-gray(at(x-1,y))
            val gy=gray(at(x,y+1))-gray(at(x,y-1))
            val norm=sqrt((gx*gx+gy*gy).toDouble())
            if (norm<35) continue
            for (sign in -1..1 step 2) {
                val vx=gx*sign/norm
                val vy=gy*sign/norm
                for (r in size/4..size/2) {
                    val cx=(x+r*vx).roundToInt()
                    val cy=(y+r*vy).roundToInt()
                    if (cx !in 1 until w-1 || cy !in 1 until h-1) break
                    votes[cy*w+cx]++
                }
            }
        }
        val seeds = mutableListOf((left+right-1)/2 to (top+bottom-1)/2, (w-1)/2 to (h-1)/2)
        if (w>h*1.4) { seeds+=w/4 to h/2; seeds+=3*w/4 to h/2 }
        if (h>w*1.4) { seeds+=w/2 to h/4; seeds+=w/2 to 3*h/4 }
        repeat(7) {
            var best=0
            for (i in votes.indices) if (votes[i]>votes[best]) best=i
            val px=best%w
            val py=best/w
            seeds+=px to py
            for (v in max(0,py-6)..min(h-1,py+6))
                for (u in max(0,px-6)..min(w-1,px+6)) votes[v*w+u]=0
        }
        return seeds.distinct().mapNotNull { (x,y) ->
            var best: Ring?=null
            for (v in y-2..y+2) for (u in x-2..x+2) {
                val limit=minOf(u,v,w-1-u,h-1-v)+1
                for (radius in max(14,size*29/100)..limit) {
                    val hit=circle(u.toDouble(),v.toDouble(),radius.toDouble()) ?: continue
                    if (best==null || hit.score>best.score) best=hit
                }
            }
            best
        }.sortedByDescending { it.score }
    }

    // Estimate the gutter only very close to the centre. The scan remains
    // one spread (two UV regions), even when the binding is not visible.
    private fun gutter(l: Int,t: Int,r: Int,b: Int): Float {
        val mid=(l+r)/2
        if (r-l<10) return .5f
        var winner=mid
        var best=0
        for (x in mid-(r-l)/35..mid+(r-l)/35) {
            var votes=0
            for (y in t until b) {
                val m=gray(at(x,y))
                val a=gray(at(x-2,y))-m
                val c=gray(at(x+2,y))-m
                if (a*c>0 && min(abs(a),abs(c))>16) votes++
            }
            if (votes>best) { best=votes;winner=x }
        }
        return if (best*2>b-t) (winner-l+.5f)/(r-l) else .5f
    }

    fun inspect(role: String, tags: List<String>, caption: String): ScanFit {
        val original=ScanFit(width,height,role)
        fun reject(reason: String) = original.copy(rejection=reason)
        if (min(w,h)<10) return reject("Resolução insuficiente")
        var l=margin(true,false)
        var r=w-margin(true,true)
        val t=margin(false,false)
        val b=h-margin(false,true)
        val aspect=(r-l).toDouble()/(b-t)
        val page=role=="Booklet" || role=="Liner"
        val compound="Medium" in tags && tags.any { it in listOf("Booklet","Liner","Tray","Inside","Front","Back") }
        val general=Regex("""(?i)\b(open case|open jewel|packaging|estojo aberto|box contents|complete set|overview)\b""").containsMatchIn(caption)
        val examine=role=="Medium" || compound || general || (page && aspect>1.38)
        val hits=if (examine) rings(l,t,r,b) else emptyList()
        val outer=hits.firstOrNull()
        val multiple=outer!=null && hits.any { hypot(it.x-outer.x,it.y-outer.y) > .89*(it.r+outer.r) }
        if (multiple) return reject("Múltiplos discos sem identificação individual")
        if (role=="Medium") {
            val ring=outer ?: return reject("Contorno circular não confirmado")
            if (ring.support<72 && (compound || general || aspect !in .85..1.18))
                return reject("Contorno insuficiente para recorte composto")
            var bore: Ring?=null
            val radius=ring.r*.125
            if (radius>=4) for (y in -4..4) for (x in -4..4) for (dr in -1..1) {
                val hit=circle(ring.x+x*.5,ring.y+y*.5,radius+dr*.5,true) ?: continue
                if (bore==null || hit.score>bore.score) bore=hit
            }
            if ((compound || general || aspect !in .76..1.32) && bore==null)
                return reject("Foto composta sem furo verificável")
            val cx=((bore?.x ?: ring.x)+.5)*width/w
            val cy=((bore?.y ?: ring.y)+.5)*height/h
            val shift=if (bore!=null) hypot(bore.x-ring.x,bore.y-ring.y) else 0.0
            if (shift>ring.r*.04) return reject("Furo incompatível com a borda")
            val rad=minOf((ring.r-shift-.65)*min(width.toDouble()/w,height.toDouble()/h),cx,cy,width-cx,height-cy).toInt()
            if (rad<24) return reject("Raio insuficiente")
            val note=if (bore!=null) "Furo confirmado" else "Centro pela borda"
            return original.copy(x=cx.roundToInt()-rad,y=cy.roundToInt()-rad,w=rad*2,h=rad*2,
                confidence=ring.support,note=note+if(compound || aspect !in .76..1.32) " · região isolada" else "")
        }
        if (compound || general || outer!=null) {
            if (!page || aspect !in 1.67..2.34 || outer==null || outer.support<72 ||
                circle(outer.x,outer.y,outer.r*.125,true)==null) return reject("Conjunto sem separação segura")
            val mid=(l+r)/2
            val split=gutter(l,t,r,b)
            val seam=(l+(r-l)*split).roundToInt()
            if (outer.x-outer.r>=mid && outer.x-outer.r>=seam) r=seam
            else if (outer.x+outer.r<mid && outer.x+outer.r<seam) l=seam
            else return reject("Mídia atravessa a divisão")
        }
        if (page || role=="Tray") {
            // An open case can have a perfectly blank panel opposite a disc.
            // Do not promote the scanner bed or empty plastic to a booklet.
            val insetX=(r-l)/12
            val insetY=(b-t)/12
            val anchor=at(l+insetX,t+insetY)
            var ink=0
            for (j in t+insetY until b-insetY) for (i in l+insetX until r-insetX)
                if (diff(anchor,at(i,j))>22) ink++
            if (ink*100<(r-l)*(b-t)) return reject("Painel sem impressão identificável")
        }
        val ratio=(r-l).toDouble()/(b-t)
        val spine=role=="Left" || role=="Right"
        val rotated=spine && ratio>4
        val double=page && ratio in 1.38..2.42
        if (spine && !rotated && ratio>.26 || !spine && ratio<.52 ||
            !page && !spine && ratio>1.48 || page && ratio>2.42) return reject("Proporção incompatível")
        val fold=if (double) gutter(l,t,r,b) else 0f
        val x=(l.toFloat()*width/w).roundToInt()
        val y=(t.toFloat()*height/h).roundToInt()
        return original.copy(x=x,y=y,w=(r.toFloat()*width/w).roundToInt()-x,
            h=(b.toFloat()*height/h).roundToInt()-y,rotation=if (rotated) (if (role=="Left") -90 else 90) else 0,
            fold=fold,note=when {
                outer!=null -> "Região oposta à mídia"
                fold==.5f -> "Dupla integral · ordem não inferida"
                fold>0 -> "Dupla · dobra em ${(fold*100).roundToInt()}%"
                page -> "Página individual"
                else -> ""
            })
    }
}
