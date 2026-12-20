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

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import kotlinx.coroutines.isActive

internal fun DiscEdition?.scan(face: String) = this?.archive?.scans?.firstOrNull { face in it.faces }
internal fun DiscEdition?.geometry(box: Int) = caseForm(if (this?.pressing?.format?.startsWith("DVD") == true) 1 else box)

internal fun caseForm(box: Int): CaseGeometry = when {
    box == 1 -> KeepCase
    box == 2 -> CaseGeometry(125f, 125f, 5f, 4f)
    else -> JewelBox
}

@Composable
internal fun Sleeve(record: DiscRecord, edition: DiscEdition?, modifier: Modifier, reverse: Boolean = false,
    interior: Boolean = false) {
    val face = edition.scan(if (reverse) "Back" else "Front")
    Jewel(modifier, edition.geometry(LocalDesign.current.disc.box)) { bounds ->
        when {
            interior -> Box(bounds.background(Color(0xffE0DAC9)))
            face != null -> ScanArt(face, bounds)
            reverse -> Liner(record, bounds)
            else -> Cover(record.cover, bounds, record.coverTrack, RectangleShape)
        }
    }
}

@Composable
private fun Liner(record: DiscRecord, modifier: Modifier) {
    Column(modifier.background(Color(0xffF5EEDA)).padding(8.dp), Arrangement.spacedBy(4.dp)) {
        Text(record.title, maxLines = 2, color = Carbon, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider(color = Carbon)
        record.songs.take(8).forEachIndexed { index, track ->
            Text("${index + 1}   ${track.title}", maxLines = 1, color = Carbon,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun ScanArt(scan: PrintScan, modifier: Modifier) {
    coil.compose.SubcomposeAsyncImage(scan.url, scan.faces.joinToString(), modifier, contentScale = ContentScale.Fit,
        error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(Icons.Rounded.BrokenImage, "Imagem indisponível") } })
}

// Keep the label and hub in object space. The reflected light stays in room space.
@Composable
internal fun Optical(record: DiscRecord?, edition: DiscEdition?, modifier: Modifier, moving: Boolean = false,
    dataSide: Boolean = false) {
    val style = LocalDesign.current.disc
    val spin = remember { Animatable(0f) }
    val enabled = moving && discTime(100) > 0
    val scan = edition.scan("Medium")?.takeIf { edition?.archive?.media?.size == 1 }
    val disc = record?.print
    val ink = listOf(Color(0xffAFC6DC), Color(0xffFFD584), Color(0xffAE99E4))[disc?.finish ?: LocalDesign.current.detail]
    LaunchedEffect(enabled) {
        if (enabled) while (isActive) {
            spin.animateTo(360f, tween(((360f - spin.value) * 19f).toInt().coerceAtLeast(1), easing = LinearEasing))
            spin.snapTo(0f)
            withFrameNanos { }
        }
    }
    Box(modifier.aspectRatio(1f).clip(CircleShape).background(ink).drawWithCache {
        val r = size.minDimension / 2f
        val glint = Brush.sweepGradient(0f to Color.Transparent, .18f to Color.White,
            .24f to Color.Transparent, .62f to Color.Transparent, .68f to Color(0xffFAEACA), .76f to Color.Transparent,
            1f to Color.Transparent)
        onDrawWithContent {
            drawContent()
            drawCircle(glint, alpha = .08f + style.glare * .17f)
            drawCircle(ink, r * .99f, style = Stroke(r * .014f))
            drawCircle(Color.White.copy(.55f), r * .915f, style = Stroke(r * .005f))
            if (style.wear > 0) for (i in 1..style.wear * 3)
                drawArc(Color.White.copy(.25f), i * 53f, 21f, false, center - Offset(r,r) * (.6f + i * .05f),
                    Size(r,r) * (1.2f + i * .1f), style = Stroke(.9f))
            drawCircle(Color(0xffC7CBD2).copy(.85f), r * .22f)
            drawCircle(Color.White, r * .182f, style = Stroke(r * .013f))
            drawCircle(Color(0xff0F1218), r * .108f)
        }
    }, Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value }, Alignment.Center) {
            Foil(Modifier.fillMaxSize())
            if (!dataSide) {
                when {
                    scan != null -> ScanArt(scan, Modifier.fillMaxSize(.97f).clip(CircleShape))
                    disc?.image != null -> AsyncImage(disc.image, record.title, Modifier.fillMaxSize(.91f)
                        .clip(CircleShape), contentScale = ContentScale.Crop)
                    record != null -> {
                        Box(Modifier.fillMaxSize(.86f).background(ink.copy(.77f), CircleShape))
                        Cover(record.cover, Modifier.fillMaxSize(.60f), record.coverTrack, CircleShape)
                        Text(record.title, Modifier.align(Alignment.TopCenter).fillMaxWidth(.54f)
                            .padding(top = 18.dp).background(Carbon.copy(.82f)), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrayScene(record: DiscRecord?, edition: DiscEdition?, ejected: Boolean, playing: Boolean,
    modifier: Modifier, eject: () -> Unit) {
    val style = LocalDesign.current.disc
    val a = animateFloatAsState(if (ejected) 1f else 0f, tween(discTime(760)), label = "Bandeja")
    val housing = listOf(Color(0xff343B42), Color(0xff75503E), Color(0xff1F2751))[style.transport]
    val tint = MaterialTheme.colorScheme.primary
    val inserted = remember(record?.key) { Animatable(0f) }
    val speed = discTime(510)
    LaunchedEffect(inserted) { inserted.animateTo(1f, tween(speed)) }
    Box(modifier.aspectRatio(1.23f).clickable(onClickLabel = if (ejected) "Inserir CD" else "Ejetar CD", onClick = eject),
        Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(.86f).background(Brush.verticalGradient(
            listOf(lerp(housing, Color.White, .27f), housing, Color.Black)), RoundedCornerShape(12.dp))
            .padding(5.dp).background(Color(0xff0D1014), RoundedCornerShape(9.dp)))
        Box(Modifier.fillMaxWidth(.90f).fillMaxHeight(.79f).graphicsLayer {
            translationY = size.height * (.04f + .20f * a.value)
            rotationX = 26f * a.value
            cameraDistance = density * 12f
        }.background(housing, RoundedCornerShape(8.dp)).padding(4.dp), Alignment.Center) {
            Box(Modifier.fillMaxHeight().aspectRatio(1f).background(Color.Black, CircleShape))
            Optical(record, edition, Modifier.fillMaxHeight(.97f).graphicsLayer {
                translationX = size.width * (.18f * a.value + .28f * (1f - inserted.value))
                translationY = -size.height * .18f * a.value
                rotationZ = -24f * a.value + 48f * (1f - inserted.value)
                scaleX = 1f + .09f * a.value
                scaleY = scaleX
                alpha = inserted.value
            }, moving = !ejected && playing)
            Icon(Icons.Rounded.Eject, if (ejected) "Inserir" else "Ejetar",
                Modifier.align(Alignment.BottomStart).size(23.dp), tint)
        }
        Spacer(Modifier.fillMaxWidth(.51f).height(2.dp).background(tint.copy(if (playing) .9f else .27f)))
    }
}

@Composable
internal fun Unbox(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, vault: DiscVault) {
    var face by rememberSaveable { mutableIntStateOf(0) }
    var angle by remember { mutableFloatStateOf(0f) }
    var opened by rememberSaveable { mutableStateOf(false) }
    var out by rememberSaveable { mutableStateOf(false) }
    var flip by rememberSaveable { mutableStateOf(false) }
    var leaf by rememberSaveable { mutableStateOf(false) }
    val tick = mechanicalClick()
    val pivot = animateFloatAsState(if (opened) 1f else 0f, tween(discTime(800)), label = "Dobradiça")
    val tilt = animateFloatAsState(if (opened) 0f else face * 90f + angle, tween(discTime(if (angle == 0f) 560 else 65)), label = "Giro")
    val lift = animateFloatAsState(if (out) 1f else 0f, tween(discTime(660)), label = "Retirada")
    val pull = animateFloatAsState(if (leaf) 1f else 0f, tween(discTime(680)), label = "Papel")
    val side = animateFloatAsState(if (flip) 180f else 0f, tween(discTime(590)), label = "Face")
    val style = LocalDesign.current.disc
    val form = edition.geometry(style.box)
    val clicks = { tick(); opened = !opened; face = 0; out = false; flip = false; leaf = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Text(record.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(record.artist + "  ·  " + record.subtitle, color = MaterialTheme.colorScheme.primary)
        Box(Modifier.widthIn(max = 412.dp).fillMaxWidth().aspectRatio(1.13f).background(
            Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(.07f + style.light * .055f), Color.Transparent)))
            .pointerInput(opened) {
                detectHorizontalDragGestures(onDragCancel = { angle = 0f }, onDragEnd = {
                    if (kotlin.math.abs(angle) > 15f) {
                        tick()
                        if (opened) { out = angle > 0; if (!out) flip = false; leaf = false }
                        else face += if (angle > 0) 1 else -1
                    }
                    angle = 0f
                }) { change, dx -> change.consume(); angle = (angle + dx * 120f / size.width.coerceAtLeast(1)).coerceIn(-80f,80f) }
            }.clickable(onClickLabel = "Manusear estojo", onClick = clicks), Alignment.Center) {
            Box(Modifier.fillMaxWidth(if (form == KeepCase) .55f else .88f).aspectRatio(form.ratio)
                .graphicsLayer {
                    val f = pivot.value
                    scaleX = 1f - .47f * f; scaleY = scaleX
                    translationX = size.width * f * .225f
                    rotationY = tilt.value
                    cameraDistance = 18f * density
                }.shadow(8.dp, RoundedCornerShape(3.dp), clip = false).background(Color(0xff22262B)), Alignment.Center) {
                val deg = ((tilt.value % 360) + 360) % 360
                if (deg in 90f..270f && !opened) {
                    Sleeve(record, edition, Modifier.fillMaxSize().graphicsLayer { scaleX = -1f }, reverse = true)
                } else {
                    Optical(record, edition, Modifier.fillMaxWidth(if (form == JewelBox) .78f else .9f)
                        .graphicsLayer { alpha = if (lift.value > .01f) 0f else 1f })
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        transformOrigin = TransformOrigin(form.pivot, .5f)
                        rotationY = -169f * pivot.value
                        cameraDistance = 15f * density
                    }) {
                        Sleeve(record, edition, Modifier.fillMaxSize(), interior = pivot.value > .53f)
                        if (pivot.value < .53f && style.glare > 0) Canvas(Modifier.matchParentSize()) {
                            val pitch = (tilt.value + pivot.value * 114f) * .01745329f
                            val centerX = size.width * (.24f + .78f * kotlin.math.sin(pitch))
                            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(.095f * style.glare),
                                Color.Transparent), Offset(centerX - size.width * .21f, size.height * .45f),
                                Offset(centerX + size.width * .21f, size.height * .52f)))
                        }
                        if (pivot.value > .53f) Box(Modifier.fillMaxSize().padding(6.dp).graphicsLayer {
                            scaleX = -1f; alpha = if (pull.value > .01f) 0f else 1f
                        }) { Liner(record, Modifier.fillMaxSize()) }
                    }
                }
            }
            if (degSide(tilt.value) && pivot.value < .1f) {
                val edge = edition.scan("Spine")
                val fade = 1f - kotlin.math.abs(kotlin.math.abs(tilt.value % 180) - 90) / 16f
                Box(Modifier.fillMaxWidth(.78f).height(40.dp).graphicsLayer {
                    alpha = fade
                    rotationZ = -90f
                }.background(Brush.verticalGradient(listOf(Color.Gray, Color(0xff17242A), Color.Black))),
                    Alignment.Center) {
                    if (edge != null && "Back" !in edge.faces) ScanArt(edge, Modifier.fillMaxSize())
                    else Text("${record.artist}   /   ${record.title}", maxLines = 1, color = Color.White,
                        style = MaterialTheme.typography.labelMedium, overflow = TextOverflow.Ellipsis)
                }
            }
            if (lift.value > .01f) Optical(record, edition, Modifier.fillMaxWidth(.40f).graphicsLayer {
                val f = lift.value
                translationX = size.width * .50f * (1f - f)
                translationY = -size.height * .14f * f
                scaleX = 1f + f * .78f; scaleY = scaleX
                rotationZ = 35f * f; rotationY = side.value
                cameraDistance = 20 * density
            }, dataSide = side.value > 90f)
            if (pull.value > .01f) Box(Modifier.fillMaxWidth(.39f).aspectRatio(1f).graphicsLayer {
                val f = pull.value
                translationX = -size.width * .48f * (1f - f)
                scaleX = 1f + f * .87f; scaleY = scaleX; rotationZ = -6f * f
            }.shadow(9.dp)) {
                val page = edition.scan("Booklet")
                if (page == null) Liner(record, Modifier.fillMaxSize()) else ScanArt(page, Modifier.fillMaxSize())
            }
        }
        Text(edition?.let { "Referência · " + it.pressing.description } ?: "Representação ilustrativa  ·  ${record.songs.size} faixas",
            style = MaterialTheme.typography.labelMedium)
        if (edition != null) Text("Imagens disponíveis da edição. Partes ausentes são ilustrativas.", style = MaterialTheme.typography.bodySmall)
        Strip {
            Button(clicks) { Text(if (opened) "Fechar" else "Abrir caixa") }
            if (!opened) {
                TextButton({ face = if (face == 2) 0 else 2; tick() }) { Text("Virar") }
                TextButton({ face = 1; tick() }) { Text("Lombada") }
            } else {
                TextButton({ out = !out; leaf = false; flip = false; tick() }) { Text(if (out) "Recolocar" else "Retirar disco") }
                if (out) TextButton({ flip = !flip; tick() }) { Text("Virar disco") }
                TextButton({ leaf = !leaf; out = false; tick() }) { Text(if (leaf) "Guardar encarte" else "Retirar encarte") }
                if (leaf) TextButton({ desk.go(DiscPage.BOOK, record) }) { Text("Folhear") }
            }
        }
        Strip {
            FilledTonalButton({ tick(); desk.play(record, journey = true); desk.go(DiscPage.DECK, record) }, enabled = record.songs.isNotEmpty()) {
                Text(if (record.ordered) "Album Journey · Em ordem" else "Tocar seleção")
            }
            if (record.print == null) TextButton({ desk.go(DiscPage.EDITIONS, record) }) { Text("Collector’s Mode") }
            TextButton({ desk.go(DiscPage.DVD, record) }) { Text("Menu DVD") }
        }
        CollectionActions(desk, record, vault)
        DiscTracks(desk, record)
    }
}

private fun degSide(rotation: Float) = kotlin.math.abs(kotlin.math.abs(rotation % 180) - 90) < 16f

@Composable
internal fun CDPlayer(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, state: PlaybackState) {
    val audio = desk.model.playback
    val index = record.songs.indexOfFirst { it.id == state.current?.id }
    val active = index >= 0
    val tick = mechanicalClick()
    LaunchedEffect(state.playing) { if (active && state.playing) desk.ejected = false }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp),
        Alignment.CenterHorizontally) {
        TrayScene(record, edition, desk.ejected, active && state.advancing, Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
            tick()
            if (!desk.ejected && active && state.playing) audio.toggle()
            desk.ejected = !desk.ejected
        }
        Text(when {
            desk.ejected -> "Ejetado · toque na bandeja para inserir"
            !active -> "Escolha uma faixa de ${record.title}"
            else -> "${index + 1} / ${record.songs.size}   ·   ${state.current?.title}"
        }, style = MaterialTheme.typography.titleMedium)
        if (active && !desk.ejected) {
            SeekBar(desk.model, state, playerMotionEnabled())
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                IconToggleButton(state.shuffle, { audio.shuffle() }) { Icon(Icons.Rounded.Shuffle, "Aleatório") }
                IconButton({ audio.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                PlayButton(audio, state, 56.dp)
                IconButton({ audio.next() }) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                IconButton({ audio.repeat() }) {
                    Icon(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir",
                        tint = if (state.repeat == 0) LocalContentColor.current else MaterialTheme.colorScheme.primary)
                }
            }
        }
        FilledTonalButton({ desk.play(record, journey = true) }, enabled = record.songs.isNotEmpty()) {
            Text(if (record.ordered) "Tocar álbum em ordem" else "Tocar seleção em ordem")
        }
        if (edition != null) MediumSelector(desk, record, edition.archive)
        DiscTracks(desk, record)
    }
}
