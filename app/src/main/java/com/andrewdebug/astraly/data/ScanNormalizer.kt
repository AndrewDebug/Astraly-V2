package com.andrewdebug.astraly.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// A CAA record may describe everything in a group photo. A second use of
// that image is permitted only for two separately verified regions.
internal val PrintScan.tagsForAnalysis get() = reported.ifEmpty { faces }

internal fun PrintScan.roles(): List<String> {
    if (personal || designed) return faces
    val sides = faces.map { if (it=="Inside") "Liner" else it }
    val paper = if ("Booklet" in sides) "Booklet" else "Liner"
    return when {
        "Medium" in sides -> listOfNotNull("Medium",paper.takeIf { it in sides })
        "Front" in sides && "Back" in sides -> emptyList()
        "Back" in sides -> listOf("Back")
        "Front" in sides -> listOf("Front")
        paper in sides -> listOf(paper)
        "Tray" in sides -> listOf("Tray")
        "Left" in sides -> listOf("Left")
        "Right" in sides -> listOf("Right")
        else -> emptyList()
    }
}

internal object ScanNormalizer {
    private const val VERSION = 1
    private val workers = Semaphore(2)
    private val bitmaps = object : LruCache<String,Bitmap>(5*1024*1024) {
        override fun sizeOf(key: String,value: Bitmap) = value.allocationByteCount
    }
    private fun key(scan: PrintScan, role: String): String {
        // Archive originals include /release/<MBID>/<image ID>, independent
        // of which of the 500/1200/full renditions could be retrieved.
        val source = scan.sourceEdition.ifBlank { scan.original.substringBeforeLast('/').substringAfterLast('/') }
        val id = "$VERSION|$source|$role|${scan.original}|${scan.tagsForAnalysis}|${scan.caption}"
        return UUID.nameUUIDFromBytes(id.toByteArray()).toString()
    }
    private fun file(context: Context,id: String) = File(context.cacheDir,"disc-fits/v$VERSION/$id")
    private fun read(file: File): ScanFit? = try {
        if (file.isFile && file.length() in 1..8192) Json.decodeFromString<ScanFit>(file.readText()) else null
    } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }

    private fun save(file: File,fit: ScanFit) {
        try {
            val dir = file.parentFile ?: return
            dir.mkdirs()
            val tmp=File.createTempFile("scan",".part",dir)
            try {
                tmp.writeText(Json.encodeToString(fit))
                tmp.renameTo(file)
            } finally { tmp.delete() }
            val files=dir.listFiles() ?: return
            if (files.size>512) files.filterNot { it.name.endsWith(".part") }
                .sortedBy { it.lastModified() }.take(48).forEach { it.delete() }
        } catch (_: IOException) { /* memory-only if the cache is full */ }
    }

    // Called on IO during ranking. Unknown is neither a success nor an error.
    fun known(context: Context,scan: PrintScan,role: String) = read(file(context,key(scan,role)))

    suspend fun analyze(context: Context,scan: PrintScan,role: String,source: Bitmap,
        trace: ArtTrace?,force: Boolean=false): ScanFit = workers.withPermit {
        val id=key(scan,role)
        val path=file(context,id)
        val old=if(force || scan.personal) null else withContext(Dispatchers.IO) { read(path) }
        val hit=old!=null && abs(old.width.toDouble()*source.height/(old.height.toDouble()*source.width)-1)<.012 &&
            (old.accepted || max(old.width,old.height)>=max(source.width,source.height))
        val fit=if (hit) checkNotNull(old) else withContext(Dispatchers.Default) {
            val scale=min(1.0,224.0/max(source.width,source.height))
            val w=max(1,(source.width*scale).roundToInt())
            val h=max(1,(source.height*scale).roundToInt())
            val image=Bitmap.createScaledBitmap(source,w,h,true)
            val pixels=IntArray(w*h)
            image.getPixels(pixels,0,w,0,0,w,h)
            if (image!==source) image.recycle()
            ensureActive()
            ScanAnalysis(pixels,w,h,source.width,source.height).inspect(role,scan.tagsForAnalysis,scan.caption)
        }
        currentCoroutineContext().ensureActive()
        if (!hit && !scan.personal) withContext(Dispatchers.IO) { save(path,fit) }
        trace?.note("Análise · $role · ${id.take(6)}", "v$VERSION · ${if(hit) "cache" else "calculada"} · CAA ${scan.tagsForAnalysis.joinToString()} → ${fit.describe()}")
        fit
    }

    // Reapply a stored crop to any rendition of the same oriented original.
    // Coil owns the source. No in-place edits or recompression of the scans.
    suspend fun apply(source: Bitmap,fit: ScanFit,limit: Int): Bitmap = withContext(Dispatchers.Default) {
        require(fit.accepted)
        val region=fit.changed
        val token="${source.generationId}:${source.width}:${source.height}:$limit:$fit"
        if (region) bitmaps.get(token)?.takeUnless { it.isRecycled }?.let { return@withContext it }
        val sx=source.width.toDouble()/fit.width
        val sy=source.height.toDouble()/fit.height
        val x=(fit.x*sx).roundToInt().coerceIn(0,source.width-1)
        val y=(fit.y*sy).roundToInt().coerceIn(0,source.height-1)
        val w=(fit.w*sx).roundToInt().coerceIn(1,source.width-x)
        val h=(fit.h*sy).roundToInt().coerceIn(1,source.height-y)
        val k=min(1f,limit.toFloat()/max(w,h))
        val transform=Matrix().apply { setRotate(fit.rotation.toFloat()); postScale(k,k) }
        val out=Bitmap.createBitmap(source,x,y,w,h,transform,true)
        val soft=if (out.config==Bitmap.Config.ARGB_8888) out else checkNotNull(out.copy(Bitmap.Config.ARGB_8888,false))
        if (region && soft!==source && soft.allocationByteCount<=bitmaps.maxSize()/2) bitmaps.put(token,soft)
        soft
    }
}
