package com.andrewdebug.astraly.ui

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import coil.request.ImageRequest
import coil.size.Scale
import android.graphics.drawable.BitmapDrawable
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.*

internal val stocks = listOf(
    0xFF74211B.toInt() to 0xFFFF9556.toInt(), 0xFF153C2E.toInt() to 0xFFB8E7AC.toInt(),
    0xFF482038.toInt() to 0xFFFFA9BF.toInt(), 0xFF211F20.toInt() to 0xFFDEBD8A.toInt(),
    0xFFEFE2C5.toInt() to 0xFFF4834D.toInt(), 0xFF26214F.toInt() to 0xFFAD98FA.toInt(),
    0xFF1A191A.toInt() to 0xFFE7E6DB.toInt()
)

internal fun newJacket(record: DiscRecord, box: Int, finish: Int, edition: DiscEdition? = null) =
    Jacket(record.title,record.artist,box,finish,listOf(
        PrintLayout("Front",title=true), PrintLayout("Back",title=true,tracks=true,motif=2),
        PrintLayout("Left",title=true,motif=2), PrintLayout("Right",title=true,motif=2),
        PrintLayout("Medium",title=true,motif=3,top=.18f), PrintLayout("Liner",title=true,motif=3),
        PrintLayout("Tray",motif=3), PrintLayout("Booklet",title=true, text=record.note)
    ).plus(digitalLeaves(record,edition).drop(1)).map { it.copy(palette=6, motif=if(it.motif==0) 3 else it.motif) })

// Virtual liner notes use the same editable text layers as Disc Creator.
internal fun digitalLeaves(record: DiscRecord, edition: DiscEdition?): List<PrintLayout> {
    val archive = edition?.archive
    val tracks = archive?.media.orEmpty().flatMap { m -> m.tracks.map { "${it.number}   ${it.title}" } }
        .ifEmpty { record.songs.mapIndexed { i,t -> "${i+1}   ${t.title}   /   ${t.artist}" } }
    return buildList {
        add(PrintLayout("Booklet",title=true,text=record.note,palette=6,motif=3))
        tracks.chunked(9).forEach {
            add(PrintLayout("Booklet",text=it.joinToString("\n"),size=.66f,palette=6,motif=3))
        }
        (archive?.labels.orEmpty()+archive?.credits.orEmpty()).distinct().chunked(7).forEach {
            add(PrintLayout("Booklet",text=it.joinToString("\n"),size=.65f,palette=6,motif=3))
        }
    }
}

internal fun digitalPrint(record: DiscRecord, edition: DiscEdition?, form: CaseGeometry,
    face: String, cover: Bitmap?, page: Int = 0, limit: Int = 512): Bitmap {
    val title = edition?.pressing?.name ?: record.title
    val box = when (form) { KeepCase -> 1; Digi -> 3; BoxSet -> 4; JewelBox -> 0; else -> 2 }
    val layout = if (face=="Booklet") digitalLeaves(record,edition).getOrNull(page)
        ?: PrintLayout(face,title=true,motif=3,palette=6)
        else PrintLayout(face,title=true,motif=3,palette=6,top=if(face=="Medium") .18f else .11f)
    val jacket = Jacket(title,record.artist,box,0,listOf(layout))
    val print = cover?.takeUnless { it.isRecycled }
    if (face=="Front" && print!=null) return print
    val output = jacket.composePrint(layout,record,null,limit)
    if (face!="Medium" && face!="Booklet" && face!="Front" && face!="Liner") return output
    val c = Canvas(output)
    val w = output.width.toFloat()
    val h = output.height.toFloat()
    val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (face=="Medium") {
        // A narrow panoramic crop under the hub, with a separate typographic
        // area. Never stretch the square sleeve to the diameter of the CD.
        val tint = print?.getPixel(print.width/3,print.height/3) ?:
            Color.HSVToColor(floatArrayOf(title.hashCode().mod(360).toFloat(),.36f,.62f))
        ink.color=tint
        c.drawRect(0f,h*.65f,w,h*.80f,ink)
        if (print!=null) {
            val scale = max(w/print.width,h*.15f/print.height)
            val half = print.height*scale/2f
            c.save()
            c.clipRect(0f,h*.65f,w,h*.80f)
            c.drawBitmap(print,null,RectF(0f,h*.725f-half,print.width*scale,h*.725f+half),ink)
            c.restore()
        }
    } else if (page==0 && print!=null && record.note.isBlank()) {
        val rect = RectF(0f,0f,print.width.toFloat(),print.height.toFloat())
        Matrix().apply {
            setRectToRect(rect,RectF(w*.085f,h*.40f,w*.58f,h*.89f),Matrix.ScaleToFit.START)
            mapRect(rect)
        }
        c.drawBitmap(print,null,rect,ink)
    }
    ink.color=0xFFE7E6DB.toInt()
    ink.textSize=w*.023f
    ink.textAlign=Paint.Align.CENTER
    c.drawText(if(face=="Booklet") "ENCARTE DIGITAL    /    ${page+1}" else "ASTRALY    /    ILUSTRAÇÃO",
        w*.5f,h*(if(face=="Medium") .87f else .962f),ink)
    return output
}

internal data class Trim(val w: Int, val h: Int, val spine: Boolean) {
    val ratio get() = w.toFloat()/h
    val width get() = if (spine) h else w
    val height get() = if (spine) w else h
}

internal fun Jacket.trim(face: String): Trim {
    val form = caseForm(box)
    val spine = face == "Left" || face == "Right"
    val square = face == "Medium" || face == "Booklet"
    val height = if (square) 120f else form.height - 3f
    val width = when {
        spine -> form.thickness*.78f
        square -> height
        face == "Front" || face == "Liner" -> form.width - form.hinge - 3f
        else -> form.width - 3f
    }
    return Trim((width*300/25.4).roundToInt(),(height*300/25.4).roundToInt(),spine)
}

internal fun PrintLayout.project(t: Trim, w: Int, h: Int, iw: Int, ih: Int): Float {
    if (iw <= 0 || ih <= 0) return 0f
    val r = Math.toRadians(turn.toDouble())
    val a = abs(cos(r)).toFloat()
    val b = abs(sin(r)).toFloat()
    val width = if (t.spine) h else w
    val height = if (t.spine) w else h
    val region = crop ?: return max((width*a+height*b)/iw,(height*a+width*b)/ih)*zoom
    val u = iw*region.width
    val v = ih*region.height
    return min(width/(a*u+b*v),height/(b*u+a*v))*zoom
}

internal suspend fun printPhoto(context: Context, uri: String, size: Int): Bitmap? = withContext(Dispatchers.IO) {
    if (uri.startsWith("https://coverartarchive.org/"))
        return@withContext loadPrint(context,uri,size,Panel.FRONT,null,false,kotlinx.coroutines.sync.Semaphore(1)) {}
    val request = ImageRequest.Builder(context).data(uri).size(size).scale(Scale.FIT)
        .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888).build()
    (printLoader(context,uri).execute(request).drawable as? BitmapDrawable)?.bitmap
}

// The template, GL proof and saved JPEG all use the same matrix and text layout.
internal fun Jacket.composePrint(piece: PrintLayout, record: DiscRecord, photo: Bitmap?, maxEdge: Int): Bitmap {
    val t = trim(piece.face)
    val factor = min(1f,maxEdge.toFloat()/max(t.w,t.h))
    val w = (t.w*factor).roundToInt().coerceAtLeast(1)
    val h = (t.h*factor).roundToInt().coerceAtLeast(1)
    val output = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val c = Canvas(output)
    val swatch = stocks[piece.palette]
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    c.drawColor(swatch.first)
    if (t.spine) {
        c.translate(w*.5f,h*.5f)
        c.rotate(if (piece.face=="Left") -90f else 90f)
        c.translate(-h*.5f,-w*.5f)
    }
    val width = (if (t.spine) h else w).toFloat()
    val height = (if (t.spine) w else h).toFloat()
    val unit = min(width,height)
    if (photo != null) {
        val s = piece.project(t,w,h,photo.width,photo.height)
        c.save()
        c.translate(width*(.5f+piece.x),height*(.5f+piece.y))
        c.rotate(piece.turn); c.scale(s,s)
        val region = piece.crop ?: PrintCrop()
        val dx = photo.width*region.width*.5f
        val dy = photo.height*region.height*.5f
        c.clipRect(-dx,-dy,dx,dy)
        c.drawBitmap(photo,-dx-region.left*photo.width,-dy-region.top*photo.height,paint)
        c.restore()
        c.drawColor(Color.argb((piece.shade*255).roundToInt(),0,0,0))
    }
    paint.color = swatch.second
    if (photo != null) paint.alpha = 105
    when (piece.motif) {
        0 -> {
            c.save(); c.rotate(-24f,width*.65f,height*.76f)
            for (i in 0..18) {
                val rad = unit*(.42f-i*.022f)
                c.drawOval(width*.72f-rad,height*.78f-rad*.64f,width*.72f+rad,height*.78f+rad*.64f,paint)
                paint.color = if (i%2==0) swatch.first else swatch.second
                if (photo != null) paint.alpha = 100
            }
            c.restore()
        }
        1 -> {
            paint.style = Paint.Style.STROKE
            for (i in 0..14) {
                paint.strokeWidth = unit*(.005f+.001f*i)
                c.drawCircle(width*(.5f+.12f*cos(i*.36f)),height*.5f,unit*(.12f+i*.023f),paint)
            }
        }
        2 -> c.drawRect(0f,0f,width,unit*.025f,paint)
    }
    val label = if (piece.title) listOf(title,artist).filter { it.isNotBlank() }.joinToString(if (t.spine) "   /   " else "\n") else ""
    val list = if (piece.tracks) record.songs.mapIndexed { i,v -> "${(i+1).toString().padStart(2,'0')}   ${v.title}" + if (piece.palette==6 && v.durationMs>0) "    ${time(v.durationMs)}" else "" }.joinToString("\n") else ""
    val copy = listOf(label,piece.text,list).filter { it.isNotBlank() }.joinToString(if (t.spine) "   ·   " else "\n\n")
    if (copy.isNotEmpty()) {
        val txt = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (piece.lightInk) if (piece.palette==6) 0xFFF6F5F1.toInt() else 0xFFFFF5D9.toInt() else 0xFF200F0B.toInt()
            typeface = when(piece.type) { 1 -> Typeface.DEFAULT_BOLD; 2 -> Typeface.MONOSPACE; else -> Typeface.SERIF }
            textSize = unit*piece.size*when { t.spine -> .57f; piece.tracks -> .032f; piece.face=="Medium" -> .041f; else -> .074f }
        }
        val margin = width * when { t.spine -> .04f; piece.face=="Medium" -> .23f; else -> .085f }
        val top = if (t.spine) height*.06f else height*piece.top
        fun layout() = StaticLayout.Builder.obtain(copy,0,copy.length,txt,(width-2*margin).toInt().coerceAtLeast(1))
            .setIncludePad(false).setAlignment(if (piece.face=="Medium") Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .build()
        var text = layout()
        val maxHeight = height*(if (t.spine) .92f else .945f)-top
        while (text.height > maxHeight && txt.textSize>2f) {
            txt.textSize *= .91f
            text = layout()
        }
        c.translate(margin,if(t.spine) (height-text.height)/2 else top)
        text.draw(c)
    }
    return output
}

internal suspend fun savePrints(context: Context, model: MusicViewModel, record: DiscRecord, design: Jacket) =
    withContext(Dispatchers.IO) {
        val root = File(context.filesDir,"disc-prints")
        val folder = File(root,UUID.randomUUID().toString())
        if (!folder.mkdirs()) throw IOException()
        val scans = try {
            design.pieces.mapIndexed { i, piece ->
                ensureActive()
                val source = piece.image?.let { printPhoto(context,it,2600) ?: throw IOException() }
                val sheet = design.composePrint(piece,record,source,2400)
                val output = File(folder,"$i.jpg")
                try {
                    output.outputStream().buffered().use {
                        if (!sheet.compress(Bitmap.CompressFormat.JPEG,95,it)) throw IOException()
                    }
                } finally { sheet.recycle() }
                PrintScan(listOf(piece.face),Uri.fromFile(output).toString(),caption = "Disc Creator",personal=true,
                    designed=true,box=design.box,material=design.finish)
            }
        } catch (error: Exception) {
            folder.listFiles()?.forEach { it.delete() }
            folder.delete()
            throw error
        }
        // Only retire our own numbered renders after DataStore commits the replacement.
        // Personal source photographs and archive scans never enter this directory.
        val retired = model.storeJacket(record, design.copy(scans=scans))
        retired.forEach { url ->
            val uri = Uri.parse(url)
            if (uri.scheme != "file") return@forEach
            val file = File(uri.path ?: return@forEach)
            val parent = file.parentFile ?: return@forEach
            if (parent.parentFile == root && parent != folder && file.name.matches(Regex("[0-9]+[.]jpg")) &&
                runCatching { UUID.fromString(parent.name) }.isSuccess) {
                file.delete()
                parent.delete() // succeeds only when empty
            }
        }
    }

// Local reading copy. Never stored in the archive or substituted for an original.
internal fun readingCopy(record: DiscRecord, edition: DiscEdition?, form: CaseGeometry, cover: Bitmap?,
    compact: Boolean): Bitmap {
    val w = if (compact) 448 else 896
    val h = (w/form.ratio).roundToInt()
    val sheet = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val c = Canvas(sheet)
    val brush = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val print = cover?.takeUnless { it.isRecycled }
    val shade = print?.let { image ->
        (1..7).map { image.getPixel(image.width*it/8,image.height*((it*5)%8)/8) }
            .maxBy { max(Color.red(it),max(Color.blue(it),Color.green(it)))-min(Color.green(it),min(Color.red(it),Color.blue(it))) }
    } ?: Color.HSVToColor(floatArrayOf((record.title.hashCode().mod(360)).toFloat(),.29f,.75f))
    fun channel(component: Int) = 18+component/6
    c.drawColor(Color.rgb(channel(Color.red(shade)),channel(Color.green(shade)),channel(Color.blue(shade))))
    val unit = min(w,h).toFloat()
    val pad = unit*.071f
    fun line(value: String, x: Float, y: Float, size: Float, span: Float, serif: Boolean = false) {
        brush.color = if(serif) 0xFFF9F7F1.toInt() else 0xFFE6E4DF.toInt()
        brush.typeface = if(serif) Typeface.SERIF else Typeface.SANS_SERIF
        brush.textSize = size
        c.drawText(android.text.TextUtils.ellipsize(value,brush,span,android.text.TextUtils.TruncateAt.END).toString(),x,y,brush)
    }
    val gutter = if (print == null) 0f else unit*.175f
    if (print != null) {
        val area = RectF()
        Matrix().apply {
            setRectToRect(RectF(0f,0f,print.width.toFloat(),print.height.toFloat()),
                RectF(pad,pad,pad+unit*.148f,pad+unit*.148f),Matrix.ScaleToFit.CENTER)
            mapRect(area,RectF(0f,0f,print.width.toFloat(),print.height.toFloat()))
        }
        c.drawBitmap(print,null,area,brush)
    }
    val span = w-2*pad
    line(edition?.pressing?.name ?: record.title,pad+gutter,pad+.076f*unit,.068f*unit,span-gutter,true)
    line(record.artist,pad+gutter,pad+.135f*unit,.032f*unit,span-gutter)
    brush.strokeWidth = unit*.0016f
    brush.alpha = 110
    c.drawLine(pad,unit*.26f,w-pad,unit*.26f,brush)
    val original = edition?.archive?.media.orEmpty().flatMap { it.tracks }
    val rows = if (original.isEmpty()) record.songs.map { it.title to it.durationMs }
        else original.map { song -> song.title to (record.songs.firstOrNull { it.id == song.playableId }?.durationMs ?: 0L) }
    val cols = if (rows.size>14) 2 else 1
    val count = min(20,(rows.size+cols-1)/cols).coerceAtLeast(1)
    val step = min(unit*.068f,(h-unit*.45f)/count)
    val col = span/cols
    rows.take(count*cols).forEachIndexed { i,song ->
        val x = pad + i/count*col
        val y = unit*.28f+step*(1+i%count)
        val size = min(unit*.032f,step*.67f)
        val length = if (song.second > 0) time(song.second) else ""
        line((i+1).toString().padStart(2,'0'),x,y,size*.78f,unit*.051f)
        line(song.first,x+unit*.055f,y,size,col-unit*(if (length.isEmpty()) .081f else .184f))
        line(length,x+col-unit*.107f,y,size*.81f,unit*.1f)
    }
    val facts = listOfNotNull(edition?.pressing?.year,edition?.pressing?.country,
        edition?.archive?.labels?.firstOrNull()).filter(String::isNotBlank)
    line((listOf("Verso ilustrativo") + facts).joinToString("    /    "),pad,h-pad,.024f*unit,span)
    return sheet
}
