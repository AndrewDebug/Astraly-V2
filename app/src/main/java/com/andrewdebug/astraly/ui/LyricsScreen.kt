package com.andrewdebug.astraly.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

@Composable
internal fun LyricsScreen(
    model: MusicViewModel, state: PlaybackState, track: Track, artwork: PlayerArtworkState,
    close: () -> Unit
) {
    val appearance = LocalAppearance.current
    val style = appearance.lyrics
    var full by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (full) full = false else close() }
    val scheme = if (LocalIdentity.current == Identity.NEBULA) appearanceScheme(appearance, forceBlack = style.black)
        else if (style.black) MaterialTheme.colorScheme.copy(background = Color.Black) else MaterialTheme.colorScheme
    val motion = when {
        !playerMotionEnabled() || style.motion == Motion.OFF -> Motion.OFF
        LocalMotion.current == Motion.REDUCED || style.motion == Motion.REDUCED -> Motion.REDUCED
        else -> Motion.NORMAL
    }
    ImmersiveSystemBars(full, scheme.background.luminance() > .5f)
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalMotion provides motion, LocalGlassSource provides rememberGlassSource()) {
            key(track.id) {
                LyricsPage(model, state, track, artwork, style, full, { full = !full }, close)
            }
        }
    }
}

@Composable
internal fun ImmersiveSystemBars(full: Boolean, light: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, full, light) {
        val window = (view.context as? Activity)?.window ?: return@DisposableEffect onDispose {}
        val bars = WindowCompat.getInsetsController(window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        val behavior = bars.systemBarsBehavior
        bars.isAppearanceLightStatusBars = light
        bars.isAppearanceLightNavigationBars = light
        if (full) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (full) bars.show(WindowInsetsCompat.Type.systemBars())
            bars.systemBarsBehavior = behavior
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

@Composable
private fun LyricsPage(
    model: MusicViewModel, state: PlaybackState, track: Track, artwork: PlayerArtworkState,
    style: LyricsStyle, full: Boolean, toggleFull: () -> Unit, close: () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible = LocalTabVisible.current
    val selection by remember(track.id) { model.lyricChoice(track.id) }.collectAsStateWithLifecycle(initialValue = null)
    val sources by model.sources.collectAsStateWithLifecycle(initialValue = null)
    val query = remember(track, state.duration, selection) {
        LyricsQuery.from(track, state.duration.takeIf { it > 0 } ?: track.durationMs)?.copy(selection = selection ?: 0)
    }
    var result by remember(query, sources) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, sources, selection, retry, visible, lifecycle) {
        val policy = sources ?: return@LaunchedEffect
        if (!visible || selection == null) return@LaunchedEffect
        if (query == null) {
            result = LyricsState.Missing
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (result is LyricsState.Ready || result is LyricsState.Instrumental) return@repeatOnLifecycle
            result = LyricsState.Loading
            delay(250)
            result = model.lyricsFor(query, retry > 0, policy)
        }
    }
    val colors = MaterialTheme.colorScheme
    val black = colors.background == Color.Black
    val motion = LocalMotion.current != Motion.OFF
    val spacing = LocalSpacing.current
    val ready = result as? LyricsState.Ready
    val original = ready?.lyrics
    val duration = state.duration.takeIf { it > 0 } ?: track.durationMs
    val lyrics = remember(original, style.estimateWords, duration) {
        if (style.estimateWords) original?.estimateWords(duration) else original
    }
    val estimated = lyrics !== original
    val badge = remember(original, estimated) { original?.badge(estimated) }
    val wordEffects = style.immersive || estimated
    val revision = ready?.revision
    var offset by remember(track.id, revision) { mutableIntStateOf(0) }
    var calibrated by remember(track.id, revision) { mutableStateOf(false) }
    LaunchedEffect(track.id, revision) {
        if (revision != null && lyrics?.synced == true) {
            offset = model.calibration(track.id, revision)
            calibrated = true
        }
    }
    val list = key(query, revision) { rememberLazyListState() }
    var manual by rememberSaveable(style.follow, query, revision) { mutableStateOf(false) }
    var jump by remember { mutableIntStateOf(0) }
    var handled by remember { mutableIntStateOf(0) }
    val player = model.playback
    val tick = playerTick()
    val moving = LocalMotion.current == Motion.NORMAL && state.advancing
    var headerPx by remember { mutableIntStateOf(0) }
    var controlsPx by remember { mutableIntStateOf(0) }
    var screenBottom by remember { mutableFloatStateOf(0f) }
    var sheetTop by remember { mutableStateOf<Float?>(null) }
    val ui = LocalIdentity.current
    val transportFirst = ui == Identity.CASSETTE || ui == Identity.VAPOR || ui == Identity.HIFI
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().glassSource(LocalGlassSource.current, colors.background)
            .playerBackground(artwork, black, motion)
            .lyricAtmosphere(artwork, !black && moving && style.atmosphere)
            .windowInsetsPadding(safe), contentAlignment = Alignment.TopCenter) {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().zIndex(1f)
                .onGloballyPositioned { headerPx = it.size.height }
                .padding(horizontal = spacing.small, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar ao player") }
                val cover: @Composable () -> Unit = {
                    PlayerArtwork(track, artwork, black, motion,
                        Modifier.size(if (full) 34.dp else if (ui == Identity.NEBULA) 44.dp else minOf(56.dp, ui.artSize.dp)))
                }
                val leading = ui != Identity.MONOLITH && ui != Identity.PIXEL && ui != Identity.VAPOR
                if (leading) cover() else if (ui == Identity.PIXEL) PixelStar()
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    PlayerTitle(track.title, if (ui == Identity.AURORA) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, motion)
                    PlayerTitle(track.artist, MaterialTheme.typography.bodyMedium.copy(color = colors.onSurfaceVariant), motion)
                }
                if (!leading && ui != Identity.PIXEL) cover()
                IconButton(toggleFull) {
                    if (full) Icon(Icons.Rounded.FullscreenExit, "Sair da tela cheia")
                    else Icon(Icons.Rounded.Fullscreen, "Tela cheia")
                }
            }
            BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxSize().onGloballyPositioned {
                val bottom = it.localToScreen(Offset(0f, it.size.height.toFloat())).y
                if (bottom.isFinite()) screenBottom = bottom
            }, Alignment.Center) {
                val density = LocalDensity.current
                val top = with(density) { headerPx.toDp() }.coerceAtMost(maxHeight)
                val covered = sheetTop?.let { screenBottom - it } ?: 0f
                val bottom = with(density) { maxOf(controlsPx.toFloat(), covered).toDp() }
                    .coerceAtMost(maxHeight - top)
                val room = (maxHeight - top - bottom).coerceAtLeast(0.dp)
                val fade = minOf(32.dp, room * .09f)
                if (lyrics == null) {
                    Box(Modifier.fillMaxSize().padding(top = top, bottom = bottom), Alignment.Center) {
                        LyricsMessage(result) { retry++ }
                    }
                } else {
                    val active = remember(lyrics) { mutableIntStateOf(-1) }
                    val clock = remember(lyrics) { mutableLongStateOf(0L) }
                    val gap = remember(lyrics) { mutableIntStateOf(-1) }
                    if (lyrics.synced) {
                        LaunchedEffect(lyrics, lifecycle, visible, offset, jump, moving, style.intervals, wordEffects) {
                            if (!visible) return@LaunchedEffect
                            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                                player.positionChanges.collectLatest {
                                    while (isActive) {
                                        val ms = player.positionMs + offset
                                        val index = lyrics.indexAt(ms)
                                        val words = lyrics.lines.getOrNull(index)?.words.orEmpty()
                                        active.intValue = index
                                        clock.longValue = ms
                                        val previous = if (index == -1) lyrics.previousAt(ms) else -1
                                        val before = lyrics.lines.getOrNull(previous)
                                        val after = lyrics.lines.getOrNull(previous + 1)
                                        val stop = before?.end
                                        gap.intValue = if (style.intervals && stop != null && after?.at != null &&
                                            after.at - stop >= 2500 && before.backing.none { (it.end ?: stop) > ms }) previous else -1
                                        // Always sample the player again after a wake-up, never advance a local clock.
                                        if (!player.advancing) break
                                        val detailed = words.isNotEmpty() || lyrics.lines.getOrNull(index)?.backing?.isNotEmpty() == true ||
                                            before?.backing?.any { (it.end ?: 0L) > ms } == true
                                        var next = ms + when {
                                            moving && wordEffects && detailed -> 32L
                                            detailed -> 65L
                                            else -> 250L
                                        }
                                        words.firstOrNull { it.at > ms }?.let { next = minOf(next, it.at) }
                                        lyrics.lines.getOrNull(index)?.end?.let { next = minOf(next, it) }
                                        lyrics.lines.getOrNull(maxOf(index, previous) + 1)?.at?.let { if (it > ms) next = minOf(next, it) }
                                        delay((next - ms).coerceAtLeast(8L))
                                    }
                                }
                            }
                        }
                        LaunchedEffect(list) {
                            list.interactionSource.interactions.collect {
                                if (it is DragInteraction.Start) manual = true
                            }
                        }
                        val follow = style.follow && !manual
                        val target = if (follow) maxOf(active.intValue, gap.intValue) else -1
                        val animate = LocalMotion.current == Motion.NORMAL
                        LaunchedEffect(target, follow, jump, animate, visible, list) {
                            if (!visible) return@LaunchedEffect
                            val requested = handled != jump
                            handled = jump
                            if (!follow && !requested) return@LaunchedEffect
                            val index = if (requested || target < 0) lyrics.previousAt(player.positionMs + offset) else target
                            val destination = index.coerceAtLeast(0)
                            if (animate && kotlin.math.abs(destination - list.firstVisibleItemIndex) <= 5)
                                list.animateScrollToItem(destination)
                            else list.scrollToItem(destination)
                        }
                    }
                    val lead = if (lyrics.synced) room * .26f else fade
                    val tail = if (lyrics.synced) room * .55f else fade
                    LazyColumn(Modifier.fillMaxSize().lyricEdges(top, bottom, fade), state = list,
                        contentPadding = PaddingValues(
                        top = top + lead, bottom = bottom + tail,
                        start = spacing.gutter, end = spacing.gutter
                    )) {
                        itemsIndexed(lyrics.lines) { index, verse ->
                            fun seek(line: Verse) {
                                val at = line.at ?: return
                                if (player.state.value.current?.id == track.id) {
                                    tick()
                                    manual = false
                                    player.seek((at - offset).coerceIn(0L, state.duration.takeIf { it > 0 } ?: Long.MAX_VALUE))
                                    jump++
                                }
                            }
                            val overlap by remember(verse, clock) { derivedStateOf {
                                val end = verse.end
                                end != null && verse.at != null && clock.longValue in verse.at until end
                            } }
                            VerseText(verse, style, index == active.intValue || overlap, clock, manual, false, wordEffects) { seek(verse) }
                            if (style.backing) verse.backing.forEach { voice ->
                                val singing by remember(voice, clock) { derivedStateOf {
                                    val start = voice.at
                                    if (start == null) active.intValue == index
                                    else clock.longValue >= start && clock.longValue < (voice.end ?: verse.end
                                        ?: lyrics.lines.getOrNull(index + 1)?.at ?: Long.MAX_VALUE)
                                } }
                                VerseText(voice, style, singing, clock, manual, true, style.immersive) { seek(voice) }
                            }
                            if (gap.intValue == index) IntervalDots(moving)
                        }
                        item {
                            Text(remember(lyrics, badge) { (listOfNotNull(badge) + lyrics.credits).joinToString(" • ") },
                                Modifier.padding(vertical = 20.dp), color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        GlassPanel(Modifier.windowInsetsPadding(safe)
            .onGloballyPositioned { controlsPx = it.size.height }
            .padding(horizontal = spacing.medium, vertical = if (full) 8.dp else 12.dp)
            .widthIn(max = 360.dp).fillMaxWidth(), MaterialTheme.shapes.extraLarge, raised = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val controls: @Composable () -> Unit = {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ tick(); player.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                        PlayButton(player, state, motion = motion)
                        IconButton({ tick(); player.next() }, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                        if (lyrics?.synced == true && (manual || !style.follow)) {
                            FilledTonalIconButton({ manual = false; jump++ }) {
                                Icon(Icons.Rounded.CenterFocusStrong, "Voltar ao verso atual")
                            }
                        }
                    }
                }
                if (transportFirst) controls()
                if (query != null) key(query) {
                    LyricsTools(model, query, sources?.enabled.orEmpty(), revision.takeIf { calibrated }, offset,
                        badge, original?.sourceId, original?.source, { sheetTop = it }, { result = LyricsState.Loading; retry++ }) {
                        offset = it
                        manual = false
                    }
                }
                if (!transportFirst) controls()
            }
        }
    }
}

@Composable
private fun VerseText(verse: Verse, style: LyricsStyle, selected: Boolean, clock: LongState, manual: Boolean, backing: Boolean, wordEffects: Boolean, seek: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val inactive = verse.at != null && !selected
    val accent = if (style.accent) colors.primary else colors.onSurface
    val target = when {
        inactive -> colors.onSurface.copy(alpha = style.opacity / 100f)
        selected -> accent
        else -> colors.onSurface
    }
    val duration = when (LocalMotion.current) {
        Motion.OFF -> 0
        Motion.REDUCED -> 90
        Motion.NORMAL -> if (selected) 85 else 200
    }
    val color by animateColorAsState(target, tween(duration), label = "Verso")
    val soften = inactive && !manual && style.blur && Build.VERSION.SDK_INT >= 31 && LocalGlassSource.current != null
    val immersive = wordEffects && selected && verse.words.isNotEmpty()
    val layout = remember(verse) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val through by remember(verse, selected, immersive, clock) { derivedStateOf {
        if (immersive || !selected || verse.words.isEmpty()) 0
        else verse.words.lastOrNull { it.at <= clock.longValue }?.through ?: 0
    } }
    val align = when {
        verse.opposite -> TextAlign.End
        style.centered -> TextAlign.Center
        else -> TextAlign.Start
    }
    val font = if (backing) style.size * .72f else style.size.toFloat()
    val text = remember(verse, selected, through, accent, immersive) {
        buildAnnotatedString {
            append(verse.text)
            if (!immersive && selected && verse.words.isNotEmpty() && through < length)
                addStyle(SpanStyle(color = accent.copy(alpha = .57f)), through, length)
        }
    }
    val panel = when (LocalIdentity.current) {
        Identity.MOSAIC -> Modifier.background(if (selected) colors.primaryContainer else colors.surfaceContainerLow,
            MaterialTheme.shapes.medium).padding(horizontal = 12.dp)
        Identity.CASSETTE -> Modifier.background(if (selected) colors.surfaceContainerHigh else Color.Transparent)
            .padding(horizontal = 8.dp)
        Identity.PIXEL -> Modifier.border(2.dp, if (selected) colors.primary else Color.Transparent)
            .padding(horizontal = 10.dp)
        Identity.HIFI -> Modifier.background(Color.Black).padding(horizontal = 10.dp)
        Identity.VAPOR -> Modifier.background(if (selected) colors.primaryContainer else Color.Transparent,
            MaterialTheme.shapes.large).padding(horizontal = 12.dp)
        Identity.MONOLITH -> Modifier.padding(start = if (selected) 0.dp else 14.dp)
        Identity.AURORA -> Modifier.padding(vertical = 6.dp)
        Identity.NEBULA -> Modifier
    }
    Text(text, Modifier.fillMaxWidth().then(panel)
        .then(if (verse.at != null) Modifier.clickable(onClickLabel = "Tocar a partir deste verso", onClick = seek)
            else Modifier)
        .heightIn(min = 48.dp).padding(vertical = 10.dp)
        .then(if (soften) Modifier.blur((style.blurStrength / 10f).dp) else Modifier)
        .then(if (immersive) Modifier.sungText(verse, layout, clock, accent, style, LocalMotion.current == Motion.NORMAL) else Modifier),
        onTextLayout = { layout.value = it },
        style = MaterialTheme.typography.headlineMedium, fontSize = font.sp, lineHeight = (font * 1.27f).sp,
        fontWeight = FontWeight.Bold, textAlign = align,
        color = if (immersive) accent.copy(alpha = .52f) else color)
    listOfNotNull(verse.translation.takeIf { style.translations }, verse.romanization.takeIf { style.romanization }).forEach {
        Text(it, Modifier.fillMaxWidth().padding(bottom = 6.dp), color = color,
            style = MaterialTheme.typography.bodyLarge, textAlign = align)
    }
}

@Composable
private fun LyricsMessage(state: LyricsState, retry: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = LocalSpacing.current.gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state is LyricsState.Loading) {
            if (LocalMotion.current == Motion.NORMAL) CircularProgressIndicator(Modifier.size(28.dp))
            else Text("Buscando letra…")
        } else {
            AstralyStar(Modifier.size(36.dp))
            Text(when (state) {
                is LyricsState.Error -> state.message
                LyricsState.Instrumental -> "Faixa instrumental"
                else -> "Letra indisponível para esta gravação."
            }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (state is LyricsState.Error || state == LyricsState.Missing)
                TextButton(retry) { Text("Tentar novamente") }
        }
    }
}
