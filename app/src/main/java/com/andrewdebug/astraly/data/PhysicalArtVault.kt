package com.andrewdebug.astraly.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

// DiscStore owns catalogue associations and manifests. Only public CAA scans
// belong here. Never resolve a user path, content URI or redirect into this tree.
internal object PhysicalArtVault {
    private const val VERSION = 1 // ScanNormalizer v1
    private val source = Regex("""https://coverartarchive\.org/release/([0-9a-f-]{36})/([0-9]+)(?:[-.?#].*)?""")
    private val lanes = Array(64) { Mutex() }
    private val writes = Mutex()
    @Volatile var generation = 0L
        private set

    fun key(url: String): String? = source.matchEntire(url)?.let { "${it.groupValues[1]}_${it.groupValues[2]}" }
    private fun root(context: Context) = File(context.noBackupFilesDir,"physical-art")
    private fun folder(context: Context, id: String) = File(root(context),id)
    // A hint for scheduling only. access() checks integrity before use.
    fun present(context: Context, scan: PrintScan): Boolean = key(scan.original)?.let { id ->
        folder(context,id).listFiles()?.any { it.extension == "scan" } == true
    } == true

    private fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer,0,count)
            }
        }
        return android.util.Base64.encodeToString(hash.digest(),android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE)
    }
    private fun valid(file: File): Boolean {
        if (!file.isFile || file.length() == 0L || file.nameWithoutExtension != digest(file)) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path,bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    // Serialize variants of the same image, including concurrent gallery/GL reads.
    suspend fun <T> access(context: Context, id: String, trace: ArtTrace?, face: String,
        block: suspend (File?,Long) -> T): T = withContext(Dispatchers.IO) {
        val epoch = generation
        lanes[id.hashCode() and 63].withLock {
            val start = SystemClock.elapsedRealtime()
            val files = folder(context,id).listFiles().orEmpty().filter { it.extension == "scan" }
            val local = files.firstOrNull {
                try { valid(it) } catch (_: IOException) { false }
            }
            val status = when {
                local != null -> "arquivo local válido"
                files.isEmpty() -> "ausente"
                else -> "corrompido"
            }
            trace?.note("Arquivo · $face","$id · $status · ${SystemClock.elapsedRealtime()-start} ms")
            block(local,epoch)
        }
    }

    private suspend fun atomic(dir: File, epoch: Long, name: (File) -> String, write: (FileOutputStream) -> Unit) {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Diretório indisponível")
        val tmp = File.createTempFile("art",".part",dir)
        try {
            tmp.outputStream().use { output -> write(output); output.fd.sync() }
            val target = File(dir,name(tmp))
            currentCoroutineContext().ensureActive()
            writes.withLock {
                if (generation != epoch || !tmp.renameTo(target)) throw IOException("Gravação interrompida")
                if (target.extension == "scan") dir.listFiles()?.filter {
                    it.extension == "scan" && it != target
                }?.forEach { it.delete() }
            }
        } finally { tmp.delete() }
    }

    // Prefer the received bytes (including EXIF). A memory-only response has
    // already been oriented by Coil, so save it without further lossy encoding.
    suspend fun save(context: Context, id: String, epoch: Long, bitmap: Bitmap, raw: File?,
        trace: ArtTrace?, face: String) {
        try {
            atomic(folder(context,id),epoch,{ file ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path,bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Imagem inválida")
                digest(file)+".scan"
            }) { output ->
                if (raw != null) raw.inputStream().use { it.copyTo(output) }
                else if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,output)) throw IOException("Codificação")
            }
            trace?.note("Persistência · $face","$id · gravado")
        } catch (cancel: CancellationException) { throw cancel }
        catch (e: Exception) { trace?.note("Persistência · $face","somente em memória · ${e.javaClass.simpleName}") }
    }

    suspend fun fit(context: Context, scan: PrintScan, role: String, bitmap: Bitmap,
        trace: ArtTrace?, force: Boolean): ScanFit = withContext(Dispatchers.IO) {
        val id = key(scan.original) ?: return@withContext ScanNormalizer.analyze(context,scan,role,bitmap,trace,force)
        val epoch = generation
        val dir = folder(context,id)
        val token = UUID.nameUUIDFromBytes("$role|${scan.tagsForAnalysis}|${scan.caption}".toByteArray())
        val file = File(dir,"v$VERSION-$token.fit")
        val old = if (force) null else try {
            if (file.length() in 1..8192) Json.decodeFromString<ScanFit>(file.readText()) else null
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
        if (old != null && old.role == role && old.width > 0 && old.height > 0 &&
            old.x in 0 until old.width && old.y in 0 until old.height &&
            old.w in 1..old.width-old.x && old.h in 1..old.height-old.y &&
            kotlin.math.abs(old.width.toDouble()*bitmap.height/(old.height.toDouble()*bitmap.width)-1)<.012 &&
            (old.accepted || maxOf(old.width,old.height) >= maxOf(bitmap.width,bitmap.height))) {
            trace?.note("Análise · $role","v$VERSION · local · ${old.describe()}")
            return@withContext old
        }
        val result = ScanNormalizer.analyze(context,scan,role,bitmap,trace,force)
        if (dir.listFiles()?.any { it.extension == "scan" } == true) try {
            atomic(dir,epoch,{ file.name }) { it.write(Json.encodeToString(result).toByteArray()) }
        } catch (_: IOException) { trace?.note("Ajuste · $role","Sem espaço para persistir recorte") }
        result
    }

    data class Album(val id: String, val label: String, val keys: Set<String>)
    data class Inventory(val bytes: Long, val albums: List<Album>)
    private fun albums(vault: DiscVault) = vault.selections.map { (id,edition) ->
        val scans = edition.archive.scans + vault.additions["$id|${edition.pressing.id}"].orEmpty()
        val title = edition.album.ifBlank { edition.pressing.name }
        Album(id,listOf(edition.artist,title).filter { it.isNotBlank() }.joinToString(" · "),
            scans.filterNot { it.personal || it.designed }.mapNotNull { key(it.original) }.toSet())
    }
    suspend fun inventory(context: Context, vault: DiscVault) = withContext(Dispatchers.IO) {
        val dirs = root(context).listFiles().orEmpty()
        val sizes = dirs.associate { dir -> dir.name to dir.listFiles().orEmpty().sumOf { it.length() } }
        val stored = dirs.filter { it.listFiles()?.any { file -> file.extension == "scan" } == true }.map { it.name }.toSet()
        Inventory(sizes.values.sum(),albums(vault).filter { it.keys.any(stored::contains) }.sortedBy { it.label })
    }

    // Only release downloaded files. Preserve selections, custom projects,
    // photos and references shared with another album or used as a design source.
    suspend fun clear(context: Context, vault: DiscVault, album: String?) = withContext(Dispatchers.IO) {
        val entries = albums(vault)
        val selected = entries.firstOrNull { it.id == album }?.keys.orEmpty()
        val keep = vault.jackets.values.flatMap { it.pieces }.mapNotNull { it.image?.let(::key) }.toMutableSet()
        if (album != null) entries.filter { it.id != album }.forEach { keep.addAll(it.keys) }
        writes.withLock {
            generation++
            var complete = true
            for (dir in root(context).listFiles().orEmpty()) {
                if (dir.name in keep || album != null && dir.name !in selected) continue
                for (file in dir.listFiles().orEmpty()) {
                    if (file.extension in setOf("scan","fit","part") && !file.delete() && file.exists()) complete = false
                }
                dir.delete()
            }
            complete
        }
    }
}
