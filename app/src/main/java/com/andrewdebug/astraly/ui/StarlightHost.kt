package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlin.math.cos
import kotlin.math.sin

// Keep setup above nested Studio and Settings windows, including a WheelDialog.
// Nothing here takes ownership of the active session or its navigation stack.
@Composable
internal fun StarlightTour(model: MusicViewModel, update: Boolean, openDownloads: () -> Unit) {
    var page by rememberSaveable(update) { mutableIntStateOf(if (update) -1 else 0) }
    var offline by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val status by model.playback.connect.status.collectAsStateWithLifecycle()
    LaunchedEffect(status.selected) { if (status.selected != null) offline = false }
    fun finish() {
        model.finishWelcome()
        if (offline && !model.playback.external) openDownloads()
    }
    fun back() {
        when {
            reviewing -> { reviewing = false; page = 5 }
            page > 0 || (update && page == 0) -> page--
            else -> finish()
        }
    }
    fun next() {
        when {
            page == -1 || page == 5 -> finish()
            reviewing -> back()
            else -> page++
        }
    }
    Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        dismissOnClickOutside = false)) {
        val view = LocalView.current
        val look = LocalAppearance.current
        val colors = appearanceScheme(look.copy(theme = ThemeMode.AMOLED, palette = Palette.NEBULA))
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides null, LocalCatalog provides {}, LocalVersions provides {},
            LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) }) {
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = colors.onBackground) {
                    Box(Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xff140c23), Color.Black, Color(0xff090511)))))
                    val moving = nostalgiaMotion()
                    val gutter = LocalSpacing.current.gutter
                    val header: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (page > 0) IconButton(::back) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar")
                            } else Box(Modifier.size(48.dp), Alignment.Center) { AstralyStar(Modifier.size(25.dp)) }
                            Text(if (page <= 0) "STARLIGHT" else "Etapa $page de 5", Modifier.weight(1f),
                                color = colors.primary, letterSpacing = 1.sp, style = MaterialTheme.typography.labelLarge)
                            if (page in 0..4) TextButton(::finish) { Text(if (page == 0) "Pular" else "Finalizar") }
                        }
                        if (page > 0) Row(Modifier.padding(horizontal = gutter).semantics {
                            contentDescription = "Configuração inicial"
                            stateDescription = "Etapa $page de 5"
                            progressBarRangeInfo = ProgressBarRangeInfo(page / 5f, 0f..1f)
                        }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(5) { index ->
                                Spacer(Modifier.weight(1f).height(3.dp)
                                    .background(colors.primary.copy(if (index < page) 1f else .2f), CircleShape))
                            }
                        }
                    }
                    val body: @Composable (Int) -> Unit = { step ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                            if (step <= 0) {
                                StarlightMark(moving, step < 0)
                                if (step < 0) {
                                    Text("Boas-vindas à Starlight", Modifier.padding(horizontal = gutter).semantics { heading() },
                                        style = MaterialTheme.typography.headlineMedium)
                                    AudioNote("Sua biblioteca, suas interfaces e seus ajustes continuam aqui. Agora você pode experimentar aparelhos, escolher a fonte e rever o som em um só guia.")
                                    TextButton({ page = 1 }, Modifier.padding(horizontal = gutter)) { Text("Conhecer as novidades") }
                                } else {
                                    TextButton({ page = 2 }, Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp)) {
                                        Text("Ir direto à fonte musical")
                                    }
                                }
                            } else {
                                val title = when (step) {
                                    1 -> "Escolha sua interface"
                                    2 -> "De onde vem a música?"
                                    3 -> "Ajuste o som"
                                    4 -> "Deixe do seu jeito"
                                    else -> "Tudo pronto"
                                }
                                Text(title, Modifier.padding(horizontal = gutter).semantics { heading() },
                                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(8.dp))
                                when (step) {
                                    1 -> FirstDevices(model)
                                    2 -> FirstSource(model, offline) { offline = it }
                                    3 -> FirstSound(model)
                                    4 -> FirstLook(model, look)
                                    5 -> FirstSummary(model, look, offline) { reviewing = true; page = it }
                                }
                            }
                        }
                    }
                    val footer: @Composable () -> Unit = {
                        GlassPanel(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 8.dp),
                            MaterialTheme.shapes.extraLarge, raised = true) {
                            Button(::next, Modifier.fillMaxWidth().padding(6.dp).heightIn(min = 52.dp)) {
                                Text(when {
                                    reviewing -> "Voltar à revisão"
                                    page == -1 -> "Continuar com meus ajustes"
                                    page == 0 -> "Começar"
                                    page == 5 && offline -> "Finalizar e ver baixadas"
                                    page == 5 -> "Finalizar"
                                    page == 4 -> "Rever escolhas"
                                    else -> "Continuar"
                                }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    // One union for cutouts, gesture/three-button bars and IME. In a
                    // short window the entire wizard can scroll, including its actions.
                    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(discInsets()), Alignment.Center) {
                        val bounds = Modifier.widthIn(max = 560.dp).fillMaxSize()
                        if (maxHeight < 285.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)) {
                            Column(bounds.verticalScroll(key(page) { rememberScrollState() })) {
                                header()
                                key(page) { body(page) }
                                footer()
                            }
                        } else {
                            Scaffold(modifier = bounds, containerColor = Color.Transparent, contentColor = colors.onBackground,
                                contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = { footer() }) { padding ->
                                Column(Modifier.fillMaxSize().padding(padding)) {
                                    header()
                                    // Do not keep two live previews or permission dialogs during transitions.
                                    key(page) {
                                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.Center) { body(page) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StarlightMark(moving: Boolean, compact: Boolean) {
    // A single short arrival. No timer, looping background or delayed input.
    val reveal = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(moving) {
        if (moving) reveal.animateTo(1f, tween(690, easing = FastOutSlowInEasing)) else reveal.snapTo(1f)
    }
    val ink = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(if (compact) 2.3f else 1.32f), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                if (size.minDimension <= 0f) return@Canvas
                val r = size.minDimension * .48f
                val t = reveal.value
                drawCircle(Brush.radialGradient(listOf(Color(0x504c2588),Color.Transparent),center,r), r)
                rotate(-26f + (1f-t)*14f) {
                    val a = r * 1.02f
                    val b = r * .52f
                    drawOval(ink.copy(.26f), Offset(center.x-a,center.y-b),
                        androidx.compose.ui.geometry.Size(2*a,2*b), style=Stroke(1.dp.toPx()))
                    for (phase in listOf(.2f, 2.04f, 3.48f, 5.11f)) {
                        val angle = phase + t*.45f
                        val p = center + Offset(a*cos(angle), b*sin(angle))
                        drawCircle(ink.copy(.15f), 6.dp.toPx(), p)
                        drawCircle(ink, 2.dp.toPx(), p)
                    }
                }
            }
            AstralyStar(Modifier.fillMaxHeight(.38f).aspectRatio(1f).graphicsLayer {
                scaleX = .86f + .14f * reveal.value
                scaleY = scaleX
                alpha = .7f + .3f * reveal.value
            })
        }
        if (!compact) {
            Text("Astraly", Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Medium, letterSpacing = (-1).sp, textAlign = TextAlign.Center)
            Text("Your music, your universe.", Modifier.padding(top = 8.dp), color = ink,
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text("A star for everyone.", Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("0.1.0   ·   STARLIGHT", Modifier.padding(vertical = 20.dp), color = ink,
            letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge)
    }
}
