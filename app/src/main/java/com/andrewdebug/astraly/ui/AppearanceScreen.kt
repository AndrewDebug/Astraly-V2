package com.andrewdebug.astraly.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewdebug.astraly.data.*
import kotlin.math.roundToInt

@Composable
internal fun AppearanceScreen(model: MusicViewModel, back: () -> Unit) {
    val value = LocalFoundation.current
    val spacing = LocalSpacing.current
    var reset by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var draft by LocalGlassPreview.current
    val glass = draft ?: value.glass
    DisposableEffect(Unit) { onDispose { draft = null } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(bottom = LocalBottomSpace.current + spacing.section)) {
        ReturnStrip("Aparência", back)
        if (LocalDesign.current != StudioDesign()) {
            AudioNote("Estas são as preferências de base. O Custom Studio personaliza a apresentação de cada interface.")
        }
        StudioBook(listOf("Tema", "Player", "Letras", "Movimento")) { panel ->
            when (panel) {
                0 -> {
                    if (LocalIdentity.current != Identity.NEBULA) {
                        AudioNote("Tema, paleta e vidro personalizam a Nebula. As outras interfaces têm materiais próprios.")
                        NebulaTheme(value) { InterfaceTheme(Identity.NEBULA) { PlayerSample(value) } }
                    }
                    SettingsSection("Tema")
                    Choices(ThemeMode.entries, value.theme, { it.label }) { model.customize { copy(theme = it) } }
                    SettingsSection("Paleta de cores")
                    PaletteGrid(value) { selected ->
                        if (selected == Palette.CUSTOM) picker = true
                        else model.customize { copy(palette = selected) }
                    }

                    SettingsSection("Liquid Glass")
                    Choices(GlassMode.entries, glass.mode, { it.label }) { selected ->
                        draft = null
                        model.customize { copy(glass = Glass(selected)) }
                    }
                    if (glass.mode != GlassMode.OFF) {
                        if (LocalIdentity.current == Identity.NEBULA && LocalGlassSource.current == null) {
                            Text("A barra mantém a transparência sem desfoque neste dispositivo ou no modo de economia de bateria.",
                                Modifier.padding(horizontal = spacing.gutter), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.padding(horizontal = spacing.gutter)) {
                            // Preview on the real floating surfaces. Commit only at the end of the drag.
                            Adjust("Desfoque", glass.blur, 6..22, " dp",
                                { draft = glass.copy(blur = it) }) { amount ->
                                model.customize { copy(glass = this.glass.copy(blur = amount)) }
                                draft = null
                            }
                            Adjust("Nível de transparência", glass.transparency, 16..44, "",
                                { draft = glass.copy(transparency = it) }) { amount ->
                                model.customize { copy(glass = this.glass.copy(transparency = amount)) }
                                draft = null
                            }
                        }
                    }
                }
                1 -> {
                    SettingsSection("Player")
                    if (LocalIdentity.current == Identity.NEBULA) PlayerSample(value)
                    Text("Fundo", Modifier.padding(start = spacing.gutter, top = spacing.medium),
                        style = MaterialTheme.typography.titleSmall)
                    Choices(PlayerBackdrop.entries, value.backdrop, { it.label }) {
                        model.customize { copy(backdrop = it) }
                    }
                    if (value.theme == ThemeMode.AMOLED && value.backdrop == PlayerBackdrop.ART) {
                        Text("No modo AMOLED, o fundo permanece preto.", Modifier.padding(horizontal = spacing.gutter),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Toggle(Icons.Rounded.GraphicEq, "Barra de progresso", if (value.waves) "Ondulada" else "Tradicional",
                        value.waves) { model.customize { copy(waves = it) } }
                    Toggle(Icons.Rounded.Swipe, "Gestos na capa", "Trocar de faixa e minimizar", value.gestures) {
                        model.customize { copy(gestures = it) }
                    }
                    Toggle(Icons.Rounded.Vibration, "Feedback tátil", "Vibração nos controles", value.haptics) {
                        model.customize { copy(haptics = it) }
                    }
                    Toggle(Icons.Rounded.Info, "Codec e bitrate", "Mostrar a qualidade em reprodução", value.codec) {
                        model.customize { copy(codec = it) }
                    }
                }
                2 -> {
                    LyricsSettings(model, value.lyrics)
                }
                3 -> {
                    SettingsSection("Animações")
                    Choices(Motion.entries, value.motion, { it.label }) { model.customize { copy(motion = it) } }
                }
            }
        }
        TextButton({ reset = true }, Modifier.align(Alignment.CenterHorizontally).padding(top = spacing.large)) {
            IdentityIcon(Icons.Rounded.Restore, null)
            Spacer(Modifier.width(spacing.small))
            Text("Restaurar aparência original")
        }
    }
    if (picker) ColorPicker(value.custom, { picker = false }) { rgb ->
        model.customize { copy(palette = Palette.CUSTOM, custom = rgb) }
        picker = false
    }
    if (reset) GlassDialog(
        onDismissRequest = { reset = false },
        title = { Text("Restaurar aparência?") },
        text = { Text("Voltar ao Nebula Dark e aos padrões visuais do player. Sua biblioteca e seus ajustes de áudio serão mantidos.") },
        confirmButton = {
            TextButton({
                draft = null
                model.customize { Appearance() }
                reset = false
            }) { Text("Restaurar") }
        },
        dismissButton = { TextButton({ reset = false }) { Text("Cancelar") } }
    )
}

@Composable
private fun LyricsSettings(model: MusicViewModel, style: LyricsStyle) {
    fun update(change: LyricsStyle.() -> LyricsStyle) = model.customize { copy(lyrics = lyrics.change()) }
    var size by remember(style.size) { mutableIntStateOf(style.size) }
    var opacity by remember(style.opacity) { mutableIntStateOf(style.opacity) }
    SettingsSection("Letras")
    Choices(listOf(false, true), style.immersive, { if (it) "Imersivo" else "Clássico" }) {
        update { copy(immersive = it) }
    }
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
        val alignment = if (style.centered) TextAlign.Center else TextAlign.Start
        Text("Astraly", Modifier.fillMaxWidth(), textAlign = alignment,
            style = MaterialTheme.typography.headlineLarge, fontSize = size.sp, lineHeight = (size * 1.25f).sp,
            color = if (style.accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        Text("Your music, your universe.", Modifier.fillMaxWidth().padding(bottom = 12.dp),
            textAlign = alignment, fontSize = size.sp, lineHeight = (size * 1.25f).sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = opacity / 100f))
        Adjust("Tamanho da fonte", size, 18..42, " sp", { size = it }) { update { copy(size = it) } }
        Adjust("Opacidade dos demais versos", opacity, 35..85, "%", { opacity = it }) { update { copy(opacity = it) } }
        Text("Alinhamento", style = MaterialTheme.typography.titleSmall)
    }
    Choices(listOf(false, true), style.centered, { if (it) "Centro" else "Esquerda" }) {
        update { copy(centered = it) }
    }
    Text("Animações das letras", Modifier.padding(start = LocalSpacing.current.gutter, top = 8.dp),
        style = MaterialTheme.typography.titleSmall)
    Choices(Motion.entries, style.motion, { it.label }) { update { copy(motion = it) } }
    Toggle(Icons.Rounded.Highlight, "Destacar verso atual", "Usar a cor da paleta", style.accent) {
        update { copy(accent = it) }
    }
    if (Build.VERSION.SDK_INT >= 31) {
        Toggle(Icons.Rounded.BlurOn, "Desfoque suave", "Apenas nos versos inativos", style.blur) {
            update { copy(blur = it) }
        }
    }
    if (style.blur && Build.VERSION.SDK_INT >= 31) {
        var strength by remember(style.blurStrength) { mutableIntStateOf(style.blurStrength) }
        Column(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
            Adjust("Intensidade do desfoque", strength, 3..28, " / 10 dp", { strength = it }) { update { copy(blurStrength = it) } }
        }
    }
    Toggle(Icons.Rounded.Timer, "Sincronização estimada",
        "Estimar o tempo de cada palavra quando o LRCLIB fornecer apenas versos sincronizados",
        style.estimateWords) { update { copy(estimateWords = it) } }
    if (style.immersive || style.estimateWords) {
        Toggle(Icons.Rounded.GraphicEq, "Destaque progressivo", "Quando houver marcações detalhadas", style.progressive) { update { copy(progressive = it) } }
        Toggle(Icons.Rounded.Flare, "Brilho das palavras", "Realçar o trecho cantado", style.glow) { update { copy(glow = it) } }
        Toggle(Icons.Rounded.ArrowUpward, "Elevação animada", "Movimento leve das palavras", style.lift) { update { copy(lift = it) } }
    }
    Toggle(Icons.Rounded.MusicNote, "Vocais secundários", "Mostrar vozes de apoio", style.backing) { update { copy(backing = it) } }
    Toggle(Icons.Rounded.Translate, "Traduções", "Quando fornecidas", style.translations) { update { copy(translations = it) } }
    Toggle(Icons.Rounded.Language, "Transliterações", "Quando fornecidas", style.romanization) { update { copy(romanization = it) } }
    Toggle(Icons.Rounded.MoreHoriz, "Intervalos instrumentais", "Indicar pausas entre versos marcados", style.intervals) { update { copy(intervals = it) } }
    Toggle(Icons.Rounded.Gradient, "Fundo animado", "Movimento lento nas cores da capa", style.atmosphere) { update { copy(atmosphere = it) } }
    Toggle(Icons.Rounded.DarkMode, "Fundo AMOLED", "Preto no lugar das cores da capa", style.black) {
        update { copy(black = it) }
    }
    Toggle(Icons.Rounded.Sync, "Rolagem automática", "Acompanhar o verso atual", style.follow) {
        update { copy(follow = it) }
    }
}

@Composable
internal fun Toggle(icon: ImageVector, title: String, subtitle: String, checked: Boolean, change: (Boolean) -> Unit) {
    Setting(icon, title, subtitle, Modifier.toggleable(checked, role = Role.Switch, onValueChange = change)) {
        StudioSwitch(checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(options: List<T>, selected: T, name: (T) -> String, choose: (T) -> Unit) {
    if (LocalIdentity.current != Identity.NEBULA) {
        StudioChoices(options.map(name), options.indexOf(selected)) { choose(options[it]) }
        return
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            FilterChip(selected == option, { if (selected != option) choose(option) },
                label = { Text(name(option)) }, shape = CircleShape)
        }
    }
}

@Composable
internal fun PaletteGrid(value: Appearance, choose: (Palette) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val options = Palette.entries.filter { it != Palette.DYNAMIC }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter)) {
        val columns = (maxWidth / (76.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { palette ->
                        val selected = palette == value.palette
                        val color = palette.swatch(value.custom)
                        Column(
                            Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                                .background(if (selected) colors.secondaryContainer else Color.Transparent)
                                .selectable(selected, role = Role.RadioButton) { choose(palette) }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.size(36.dp).background(color, CircleShape), Alignment.Center) {
                                if (selected || palette == Palette.CUSTOM) {
                                    IdentityIcon(if (selected) Icons.Rounded.Check else Icons.Rounded.Edit, null,
                                        Modifier.size(20.dp), tint = if (color.luminance() > .18f) Color.Black else Color.White)
                                }
                            }
                            Text(if (palette == Palette.CUSTOM) "Personalizar" else palette.label,
                                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val selected = value.palette == Palette.DYNAMIC
                val accent = appearanceScheme(value.copy(palette = Palette.DYNAMIC)).primary
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .selectable(selected, role = Role.RadioButton) { choose(Palette.DYNAMIC) }
                        .heightIn(min = 52.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(24.dp).background(accent, CircleShape))
                    Text("Cores dinâmicas do Android", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    RadioButton(selected, onClick = null)
                }
            }
        }
    }
}

@Composable
internal fun PlayerSample(value: Appearance) {
    val colors = appearanceScheme(value, forceBlack = value.backdrop == PlayerBackdrop.BLACK)
    val background = when {
        colors.background == Color.Black -> Color.Black
        value.backdrop == PlayerBackdrop.ART -> colors.primaryContainer
        else -> colors.background
    }
    Surface(Modifier.padding(horizontal = LocalSpacing.current.gutter), shape = MaterialTheme.shapes.large,
        color = background, border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(colors.surfaceContainerHigh, MaterialTheme.shapes.small),
                Alignment.Center) { AstralyStar() }
            Canvas(Modifier.weight(1f).height(28.dp)) {
                val y = size.height / 2
                val end = size.width * .60f
                val stroke = 3.dp.toPx()
                val wave = Path().apply {
                    moveTo(0f, y)
                    val step = end / 5
                    val dy = if (value.waves) 6.dp.toPx() else 0f
                    repeat(5) { i ->
                        val x = i * step
                        cubicTo(x + step / 3, y - dy, x + step * 2 / 3, y + dy, x + step, y)
                    }
                }
                drawPath(wave, colors.primary, style = Stroke(width = stroke, cap = StrokeCap.Round))
                drawLine(colors.primary, Offset(end, y * .35f), Offset(end, y * 1.65f), stroke, StrokeCap.Round)
                drawLine(colors.outlineVariant, Offset(end + 6.dp.toPx(), y), Offset(size.width, y), stroke, StrokeCap.Round)
            }
            Box(Modifier.size(40.dp).background(colors.primary, CircleShape), Alignment.Center) {
                IdentityIcon(Icons.Rounded.PlayArrow, null, tint = colors.onPrimary)
            }
        }
    }
}

@Composable
internal fun Adjust(
    label: String, value: Int, range: IntRange, unit: String,
    change: (Int) -> Unit, finish: (Int) -> Unit = {}
) {
    var last by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Text("$value$unit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    InstrumentSlider(value.toFloat(), {
        val amount = it.roundToInt()
        last = amount
        change(amount)
    }, Modifier.semantics { contentDescription = label },
        valueRange = range.first.toFloat()..range.last.toFloat(), onValueChangeFinished = { last?.let(finish); last = null })
}

@Composable
internal fun ColorPicker(initial: Int, dismiss: () -> Unit, apply: (Int) -> Unit) {
    fun hex(rgb: Int) = rgb.toString(16).padStart(6, '0').uppercase()
    var input by rememberSaveable { mutableStateOf(hex(initial)) }
    val rgb = input.toIntOrNull(16) ?: 0
    GlassDialog(
        onDismissRequest = dismiss,
        title = { Text("Cor personalizada") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(input, { raw ->
                    val digits = raw.removePrefix("#")
                    if (digits.length <= 6 && digits.all { it.digitToIntOrNull(16) != null }) input = digits
                }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Hexadecimal") },
                    leadingIcon = { Box(Modifier.size(28.dp).background(Palette.CUSTOM.swatch(rgb), CircleShape)) })
                Spacer(Modifier.height(16.dp))
                listOf("Vermelho", "Verde", "Azul").forEachIndexed { index, name ->
                    val shift = 16 - index * 8
                    Adjust(name, (rgb shr shift) and 255, 0..255, "", { channel ->
                        input = hex((rgb and (255 shl shift).inv()) or (channel shl shift))
                    })
                }
            }
        },
        confirmButton = { TextButton({ apply(rgb) }, enabled = input.length == 6) { Text("Aplicar") } },
        dismissButton = { TextButton(dismiss) { Text("Cancelar") } }
    )
}
