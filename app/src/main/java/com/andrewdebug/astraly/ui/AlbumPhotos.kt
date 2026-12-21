package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.launch

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

internal val LocalAlbumPhotos = compositionLocalOf<Map<String,List<PrintScan>>> { emptyMap() }

internal fun DiscRecord.photoKey(edition: DiscEdition?) = "$key|${edition?.pressing?.id ?: "personal"}"

@Composable
internal fun localPrints(record: DiscRecord?, edition: DiscEdition?) =
    if (record == null) emptyList() else LocalAlbumPhotos.current[record.photoKey(edition)].orEmpty()

internal fun labelPhoto(record: DiscRecord?, edition: DiscEdition?, scans: List<PrintScan>): PrintScan? {
    val media = edition?.archive?.media.orEmpty()
    val labels = scans.filter { "Medium" in it.faces }
    if (media.size <= 1) return labels.firstOrNull()
    val id = record?.songs?.firstOrNull()?.id ?: return null
    val number = media.singleOrNull { m -> m.tracks.any { it.playableId == id } }?.number ?: return null
    return labels.firstOrNull { it.discNumber == number }
}

internal val faceLabels = linkedMapOf("Front" to "Frente", "Back" to "Contracapa", "Left" to "Lombada esquerda",
    "Right" to "Lombada direita", "Spine" to "Lombada", "Tray" to "Bandeja", "Liner" to "Interior",
    "Medium" to "Disco", "Booklet" to "Encarte", "Other" to "Fotografia", "Sticker" to "Adesivo",
    "Raw/Unedited" to "Original", "Obi" to "Obi", "Watermark" to "Marca", "Top" to "Topo", "Bottom" to "Base")

internal fun PrintScan.label() = faces.joinToString(" · ") { faceLabels[it] ?: it }.ifBlank { "Fotografia" }

@Composable
internal fun PhotoDrawer(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?) {
    val context = LocalContext.current
    val key = record.photoKey(edition)
    val own = localPrints(record, edition)
    var selected by rememberSaveable { mutableStateOf("Front") }
    var number by rememberSaveable { mutableIntStateOf(1) }
    var error by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val counts = edition?.archive?.media.orEmpty()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val face = selected
            val disc = number.takeIf { face == "Medium" }
            val prints = uris.mapNotNull { uri ->
                if (uri.scheme != "content") return@mapNotNull null
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    PrintScan(listOf(face),uri.toString(),personal=true,discNumber=disc)
                }.getOrNull()
            }
            error = prints.size < uris.size
            if (prints.isNotEmpty()) desk.model.collectDisc {
                val set = (prints + photographs[key].orEmpty()).distinctBy { Triple(it.url,it.faces,it.discNumber) }
                keep(record).copy(photographs = photographs + (key to set))
            }
        }
    }
    TextButton({ choosing = !choosing }) {
        Icon(Icons.Rounded.AddPhotoAlternate, null)
        Text("  Minhas fotos  ·  ${own.size}")
    }
    if (choosing) {
        Text(if (edition == null) "Fotos pessoais deste álbum. Ao escolher uma edição, as imagens ficam separadas."
            else "Fotos pessoais desta tiragem. Os arquivos permanecem no seu dispositivo.",
            style = MaterialTheme.typography.bodySmall)
        Strip {
            faceLabels.keys.take(10).forEach { side ->
                FilterChip(selected == side,{ selected = side },{ Text(faceLabels.getValue(side)) })
            }
        }
        if (selected == "Medium" && counts.size > 1) Strip {
            counts.forEach { medium -> FilterChip(number == medium.number, { number = medium.number },
                { Text("Disco ${medium.number}") }) }
        }
        OutlinedButton({ pick.launch(arrayOf("image/*")) }) { Text("Adicionar · ${faceLabels[selected]}") }
        if (error) Text("Não foi possível manter o acesso a uma ou mais fotos.", color = MaterialTheme.colorScheme.error)
        if (own.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(own) { scan ->
                Column(Modifier.width(118.dp)) {
                    ScanArt(scan,Modifier.fillMaxWidth().height(100.dp))
                    Text(scan.label(),style = MaterialTheme.typography.bodySmall)
                    TextButton({ desk.model.collectDisc {
                        copy(photographs = photographs + (key to (photographs[key].orEmpty() - scan)))
                    } }) { Text("Desvincular") }
                }
            }
        }
    }
}

// A full, uncropped view is always reachable even if the object renderer is disabled.
@Composable
internal fun ScanViewer(scans: List<PrintScan>, initial: Int, close: () -> Unit) {
    if (scans.isEmpty()) return
    var page by rememberSaveable(scans) { mutableIntStateOf(initial.coerceIn(scans.indices)) }
    val scan = scans.getOrNull(page) ?: scans.first()
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xff090B0D)).discSafeBounds()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(scan.label(),Modifier.weight(1f),color=Color.White)
                IconButton(close) { Icon(Icons.Rounded.Close,"Fechar", tint = Color.White) }
            }
            key(scan) {
                var zoom by remember { mutableFloatStateOf(1f) }
                var pan by remember { mutableStateOf(Offset.Zero) }
                var failed by remember { mutableIntStateOf(0) }
                val context = LocalContext.current
                val urls = remember(scan) { listOf(scan.original,scan.large,scan.url).distinct() }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(scan) {
                    detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2.6f; pan = Offset.Zero })
                }.pointerInput(scan) {
                    detectTransformGestures { _,delta,scale,_ ->
                        zoom = (zoom * scale).coerceIn(1f,6f)
                        val reach = (zoom-1f)*.5f
                        pan = Offset((pan.x+delta.x).coerceIn(-size.width*reach,size.width*reach),
                            (pan.y+delta.y).coerceIn(-size.height*reach,size.height*reach))
                    }
                },Alignment.Center) {
                    if (failed < urls.size) {
                        val model = remember(failed) { ImageRequest.Builder(context).data(urls[failed]).size(2048).scale(coil.size.Scale.FIT).build() }
                        SubcomposeAsyncImage(model,scan.label(),printLoader(context,urls[failed]),Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
                        },contentScale = ContentScale.Fit, loading = { Box(Modifier.fillMaxSize(),Alignment.Center) { CircularProgressIndicator() } },
                            onError = { failed++ })
                    } else TextButton({ failed = 0 }) { Text("Imagem indisponível · tentar novamente") }
                }
                Text(if (scan.designed) "Disc Creator · edição pessoal" else if (scan.personal) "Foto pessoal" else "Cover Art Archive   ·   ${scan.caption}",
                    Modifier.padding(horizontal=16.dp),color=Color.LightGray,style=MaterialTheme.typography.bodySmall,maxLines=3)
                Row(Modifier.fillMaxWidth(),Arrangement.SpaceEvenly,Alignment.CenterVertically) {
                    IconButton({ page-- },enabled = page>0) { Icon(Icons.Rounded.ChevronLeft,"Anterior",tint = Color.White) }
                    Text("${page+1} / ${scans.size}", color = Color.White)
                    IconButton({ zoom = if (zoom < 2f) 2.6f else 1f; pan = Offset.Zero }) {
                        Icon(Icons.Rounded.ZoomIn,"Alternar zoom",tint=Color.White)
                    }
                    IconButton({ page++ },enabled = page<scans.lastIndex) { Icon(Icons.Rounded.ChevronRight,"Próxima",tint=Color.White) }
                }
            }
        }
    }
}
