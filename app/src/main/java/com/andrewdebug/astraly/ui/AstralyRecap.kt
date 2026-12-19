package com.andrewdebug.astraly.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.MusicReport
import com.andrewdebug.astraly.data.Ranked
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AstralyRecap(model: MusicViewModel, report: MusicReport, close: () -> Unit) {
    // Keep the same story while playback adds new measurements behind the dialog.
    val data = remember(report.period) { report }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val colors = MaterialTheme.colorScheme
        val ui = LocalIdentity.current
        val pager = rememberPagerState { 10 }
        val scope = rememberCoroutineScope()
        val motion = playerMotionEnabled() && LocalMotion.current == Motion.NORMAL
        fun move(delta: Int) {
            val page = pager.currentPage + delta
            if (page !in 0 until pager.pageCount) return
            scope.launch { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
        }
        Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ui == Identity.PIXEL) DotSymbol(Sprite.STAR) else AstralyStar(Modifier.size(24.dp))
                Text("Astraly Recap", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium)
                IconButton(close) { IdentityIcon(Icons.Rounded.Close, "Fechar retrospectiva") }
            }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(pager.pageCount) { i ->
                    if (ui == Identity.HIFI) Box(Modifier.weight(1f), Alignment.Center) {
                        Pilot(i == pager.currentPage)
                    } else Box(Modifier.weight(if (ui == Identity.MOSAIC && i == pager.currentPage) 3f else 1f)
                        .height(if (ui == Identity.PIXEL || ui == Identity.CASSETTE) 7.dp else 3.dp)
                        .clip(if (ui == Identity.NEBULA) CircleShape else MaterialTheme.shapes.extraSmall)
                        .background(if (i <= pager.currentPage) colors.primary else colors.outlineVariant))
                }
            }
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
                val x = listOf(.20f, .72f, .54f, .08f, .65f, .9f, .32f, .15f, .75f, .5f)[page]
                val accent = if (page % 3 == 1) colors.tertiary else colors.primary
                BoxWithConstraints(Modifier.fillMaxSize().pointerInput(motion) {
                    detectTapGestures { move(if (it.x < size.width * .36f) -1 else 1) }
                }, contentAlignment = Alignment.Center) {
                    Box(Modifier.matchParentSize().recapScene(page, accent,
                        Offset(constraints.maxWidth * x, constraints.maxHeight * (.25f + .05f * page)),
                        constraints.maxWidth.coerceAtLeast(1) * .94f))
                    Column(Modifier.widthIn(max = 550.dp).fillMaxWidth().graphicsLayer {
                        if (motion) {
                            val distance = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceAtMost(1f)
                            scaleX = 1f - .065f * distance
                            scaleY = scaleX
                            alpha = 1f - .5f * distance
                        }
                    }.verticalScroll(rememberScrollState()).padding(horizontal = 23.dp, vertical = 18.dp)
                        .then(if (ui == Identity.VAPOR) Modifier.background(Midnight.copy(.87f)).padding(10.dp) else Modifier),
                        horizontalAlignment = if (ui == Identity.MONOLITH || ui == Identity.AURORA) Alignment.Start
                            else Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (ui == Identity.MONOLITH) 10.dp else 16.dp)) {
                        RecapPage(page, data, model)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconButton({ move(-1) }, enabled = pager.currentPage > 0) { IdentityIcon(Icons.Rounded.ChevronLeft, "Anterior") }
                Text("${pager.currentPage + 1} / ${pager.pageCount}", style = MaterialTheme.typography.labelLarge)
                if (pager.currentPage == 9) TextButton(close) { Text("Concluir") }
                else IconButton({ move(1) }) { IdentityIcon(Icons.Rounded.ChevronRight, "Seguinte") }
            }
        }
    }
}

@Composable
private fun RecapPage(page: Int, data: MusicReport, model: MusicViewModel) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val duration = if (data.ms > 0) listeningTime(data.ms) else "Sem medição"
    val category = when (page) { 4, 5 -> 1; 6 -> 2; else -> 0 }
    val ranking = when (category) { 1 -> data.topArtists; 2 -> data.topAlbums; else -> data.topSongs }
    val best = ranking.firstOrNull()
    val labels = listOf("Sua música, seu universo.", "Tempo em música", "A sua mais ouvida",
        "Seu top 5", "Artista em destaque", "Os seus artistas", "Seu álbum favorito",
        "O dia mais musical", "Primeiras escutas", "Sua jornada")
    val ui = LocalIdentity.current
    RecapTitle(data.period.label, labels[page], page)
    when (page) {
        0 -> {
            if (ui == Identity.NEBULA) CoverFan(ranking) else HighlightSleeves(ranking)
            Text("${data.songs} músicas · ${data.plays} reproduções", style = type.titleLarge, textAlign = TextAlign.Center)
            Text("Toque ou deslize para explorar", color = colors.onSurfaceVariant)
        }
        1 -> {
            when (ui) {
                Identity.NEBULA -> AstralyStar(Modifier.size(80.dp))
                Identity.PIXEL -> DotSymbol(Sprite.CLOCK, modifier = Modifier.size(72.dp))
                else -> if (data.ms > 0L) HourPrint(data.hourly)
            }
            RecapNumber(duration)
            if (data.ms > 0L) Text("${listeningTime(data.average)} por dia, em média", textAlign = TextAlign.Center)
        }
        2, 4, 6 -> if (best != null) {
            val song = best.track
            val details: @Composable ColumnScope.() -> Unit = {
                Text(best.title(category), style = type.headlineMedium, color = colors.primary)
                Text(if (page == 4) "Com ${song.title}" else song.artist)
                Text("${best.plays} reproduções" + if (best.ms > 0) " · ${listeningTime(best.ms)}" else "")
            }
            if (ui == Identity.NEBULA) {
                val shape = when (page) { 4 -> CircleShape; 2 -> MaterialTheme.shapes.extraLarge; else -> MaterialTheme.shapes.small }
                Cover(song.cover, Modifier.fillMaxWidth(if (page == 6) .72f else .82f).aspectRatio(1f)
                    .rotate(if (page == 6) -4f else 0f), song.id, shape)
                Column(horizontalAlignment = Alignment.CenterHorizontally, content = details)
            } else RecordLayout(art = { Cover(song, it) }, info = details)
        } else Text("Sem identificação no histórico deste período.", textAlign = TextAlign.Center)
        3, 5 -> {
            if (ranking.isEmpty()) Text("Sem artistas identificados.")
            ranking.take(5).forEachIndexed { i, rank ->
                RankedEntry(i, rank, category)
            }
        }
        7 -> data.busiest?.let { peak ->
            RecapNumber(peak.key.displayDay())
            Text(listeningTime(peak.value), style = type.headlineMedium)
            Text("${data.streak} dias seguidos ao final do período", textAlign = TextAlign.Center)
        } ?: Text("Ainda não há tempo medido neste período.")
        8 -> {
            RecapNumber("${data.discoveries}")
            Text("músicas", style = type.titleLarge)
            RecapNumber("${data.newArtists}")
            Text("artistas", style = type.titleLarge)
            Text("Primeira aparição no histórico estatístico disponível, com data conhecida.", textAlign = TextAlign.Center)
        }
        9 -> {
            if (ui == Identity.NEBULA) CoverFan(ranking) else HighlightSleeves(ranking)
            Text(duration, style = type.headlineMedium, color = colors.primary)
            Text("${data.songs} músicas · ${data.artists} artistas · ${data.albums} álbuns", textAlign = TextAlign.Center)
            data.topArtists.firstOrNull()?.let { Text(it.track.artist, style = type.titleLarge, textAlign = TextAlign.Center) }
            Button({ model.saveRanking(data, 50) }) { Text("Salvar ${ranking.size} músicas como playlist") }
            ShareSummary(data)
        }
    }
    if (data.legacy > 0) Text("Histórico parcial · ${data.legacy} reproduções sem tempo medido",
        style = type.bodySmall, textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
}

@Composable
private fun CoverFan(rows: List<Ranked>) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.38f), contentAlignment = Alignment.Center) {
        rows.take(3).reversed().forEachIndexed { i, row ->
            val side = when (minOf(rows.size, 3) - i) { 3 -> -1; 2 -> 1; else -> 0 }
            Cover(row.track, Modifier.fillMaxWidth(.57f).aspectRatio(1f).offset((side * 42).dp).rotate(side * 12f))
        }
    }
}

@Composable
private fun ShareSummary(data: MusicReport) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    OutlinedButton({
        busy = true
        failure = false
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) { summaryCard(context, data, colors) }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(context.contentResolver, "Astraly Recap", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Compartilhar Astraly Recap"))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failure = true }
            finally { busy = false }
        }
    }, enabled = !busy) {
        IdentityIcon(Icons.Rounded.Share, null)
        Text("Compartilhar resumo", Modifier.padding(start = 8.dp))
    }
    if (failure) Text("Não foi possível compartilhar.", color = colors.error)
}

private fun summaryCard(context: Context, data: MusicReport, colors: ColorScheme): android.net.Uri {
    val file = File(context.cacheDir, "recap/resumo.png")
    file.parentFile?.mkdirs()
    val bitmap = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
    try {
        val canvas = android.graphics.Canvas(bitmap)
        val ink = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        ink.shader = LinearGradient(0f, 0f, 1080f, 1350f, colors.surfaceContainerHigh.toArgb(),
            colors.background.toArgb(), Shader.TileMode.CLAMP)
        canvas.drawPaint(ink)
        ink.shader = null
        fun line(text: String, y: Int, size: Int, accent: Boolean = false) {
            ink.typeface = if (size > 45) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            ink.textSize = size.toFloat()
            ink.color = (if (accent) colors.primary else colors.onSurface).toArgb()
            val clean = text.replace('\n', ' ')
            canvas.drawText(TextUtils.ellipsize(clean, ink, 920f, TextUtils.TruncateAt.END).toString(), 80f, y.toFloat(), ink)
        }
        line("✦   Astraly Recap", 140, 60, true)
        line(data.period.label, 215, 40)
        line(if (data.ms == 0L) "Sem medição" else listeningTime(data.ms), 405, 98, true)
        line(if (data.legacy > 0) "Tempo parcial · histórico sem medição" else "Tempo ouvido", 485, 38)
        line("${data.songs} músicas   ·   ${data.artists} artistas", 635, 50)
        data.topSongs.firstOrNull()?.let { line("Música mais ouvida", 785, 38, true); line(it.track.title, 860, 62) }
        data.topArtists.firstOrNull()?.let { line("Artista em destaque", 985, 38, true); line(it.track.artist, 1060, 62) }
        line("Your music, your universe.", 1250, 40, true)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally { bitmap.recycle() }
    return FileProvider.getUriForFile(context, "${context.packageName}.recap", file)
}
