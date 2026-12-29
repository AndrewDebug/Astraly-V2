package com.andrewdebug.astraly.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.andrewdebug.astraly.ui.pack.*
import kotlinx.coroutines.*
import java.io.*
import java.util.zip.CRC32

internal class UiPackages(private val context: Context) {
    val library=UiLibrary(File(context.filesDir,"astraly-ui-v1"))

    // Only the PNG pixel stream is needed. Drop metadata, color profiles and
    // compressed text before the bitmap decoder sees the file.
    private fun pixels(bytes: ByteArray): ByteArray {
        val input=DataInputStream(bytes.inputStream())
        val out=ByteArrayOutputStream()
        require(input.readLong()==-8552249625308161526L)
        out.write(bytes,0,8)
        var ended=false
        var count=0
        while(!ended) {
            val offset=bytes.size-input.available()
            val n=input.readInt()
            require(n>=0 && n<=input.available()-8 && ++count<=512)
            val type=input.readInt()
            if(count==1) require(type==0x49484452 && n==13)
            require(input.skipBytes(n)==n)
            val crc=CRC32().apply { update(bytes,offset+4,n+4) }
            require(crc.value.toInt()==input.readInt())
            when(type) {
                0x49484452 -> require(count==1)
                0x49454e44 -> { require(n==0 && input.available()==0); ended=true }
                0x504c5445,0x74524e53,0x49444154 -> Unit
                else -> { require(type and 0x20000000!=0); continue }
            }
            out.write(bytes,offset,n+12)
        }
        return out.toByteArray()
    }

    private fun decode(pack: UiPack): UiDocument {
        var remaining=2_097_152
        val clean=mutableMapOf<String,ByteArray>()
        val images=pack.images.mapValues { (name,raw) ->
            val png=pixels(raw)
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(png,0,png.size,bounds)
            require(bounds.outWidth in 1..1024 && bounds.outHeight in 1..1024)
            remaining-=bounds.outWidth*bounds.outHeight
            require(remaining>=0)
            val bitmap=requireNotNull(BitmapFactory.decodeByteArray(png,0,png.size))
            val out=ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
            clean[name]=out.toByteArray()
            bitmap.asImageBitmap()
        }
        val safe=pack.copy(images=clean)
        if(images.isNotEmpty()) UiFormat.read(UiFormat.encode(safe).inputStream())
        return UiDocument(safe,images)
    }

    fun load(id: String)=decode(library.load(id))
    fun previous(id:String)=decode(library.previous(id))
    fun demo(name: String)=context.assets.open("interfaces/$name.astralyui").use { decode(UiFormat.read(it)) }
    fun readUri(uri: Uri): UiDocument {
        require(uri.scheme=="content")
        return requireNotNull(context.contentResolver.openInputStream(uri)).use { decode(UiFormat.read(it)) }
    }
    fun export(uri: Uri,doc: UiDocument) {
        require(uri.scheme=="content")
        val bytes=UiFormat.encode(doc.pack)
        UiFormat.read(bytes.inputStream())
        requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }
    }
}

internal fun packId(key: String) = if(key.startsWith("pack:")) key.removePrefix("pack:").substringBefore(':') else ""

@Composable
internal fun ImportedInterface(model: MusicViewModel,selection: String) {
    val context=LocalContext.current.applicationContext
    var doc by remember(selection) { mutableStateOf<UiDocument?>(null) }
    LaunchedEffect(selection) {
        try {
            doc=withContext(Dispatchers.IO) { UiPackages(context).load(packId(selection)) }
        } catch(e: CancellationException) { throw e }
        catch(_: Exception) {
            model.selectInterface(Identity.NEBULA.id)
            android.widget.Toast.makeText(context,"Interface indisponível. Restaure a versão anterior em Interfaces.",android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val ready=doc
    if(ready!=null) {
        WheelExperience(model,ready.kind,ready)
        LaunchedEffect(ready) {
            repeat(3) { withFrameNanos { } }
            model.save { confirmInterface(selection) }
        }
    } else Box(Modifier.fillMaxSize().safeDrawingPadding(),Alignment.Center) {
        TextButton({ model.selectInterface(Identity.NEBULA.id) }) { Text("Restaurar Nebula") }
    }
}
