package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle

@Composable
internal fun SearchConsole(value: String, update: (String) -> Unit, submit: () -> Unit,
    picker: @Composable () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val compact = LocalConfiguration.current.screenHeightDp < 540 || LocalDensity.current.fontScale > 1.45f
    val row = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 5.dp)
    val field: @Composable (Modifier, String, Color, TextStyle) -> Unit = { bounds, prompt, ink, style ->
        BasicTextField(
            value, update, modifier = bounds.heightIn(min = 48.dp).semantics { contentDescription = "Buscar no YouTube Music" },
            textStyle = style.copy(color = ink), singleLine = true, cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            decorationBox = { editor ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (value.isEmpty()) Text(prompt, style = style, color = ink.copy(.75f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        editor()
                    }
                    if (value.isNotEmpty()) IconButton({ update("") }) { IdentityIcon(Icons.Rounded.Close, "Limpar", tint = ink) }
                }
            }
        )
    }
    val key: @Composable () -> Unit = {
        IconButton(submit) { IdentityIcon(Icons.Rounded.Search, "Pesquisar", tint = c.primary) }
    }
    when (ui) {
        LUMEN -> {
            if (!compact && value.isEmpty()) Text("O que combina com hoje?", row, style = type.headlineSmall)
            Row(row.background(c.surfaceContainerHigh, RoundedCornerShape(28.dp)).padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Bloom(Modifier.size(23.dp))
                field(Modifier.weight(1f), "Música, álbum ou artista", c.onSurface, type.bodyLarge)
                key()
            }
            picker()
        }
        DISC -> {
            picker()
            Row(row.housing().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Foil(Modifier.size(28.dp))
                field(Modifier.weight(1f), "Consultar catálogo", c.onSurface, type.titleMedium)
                key()
            }
        }
        AURORA -> {
            if (!compact && value.isEmpty()) Text("O que você quer ouvir?", row, style = type.headlineSmall,
                fontFamily = FontFamily.Serif)
            Row(row.background(c.surfaceContainer), verticalAlignment = Alignment.CenterVertically) {
                key()
                field(Modifier.weight(1f), "Música, álbum ou artista", c.onSurface, type.titleLarge)
            }
            picker()
        }
        MONOLITH -> {
            Row(row, verticalAlignment = Alignment.CenterVertically) {
                field(Modifier.weight(1f), "Buscar", c.onSurface, type.titleLarge)
                key()
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = c.onSurface)
            picker()
        }
        MOSAIC -> {
            Row(row, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                field(Modifier.weight(1f).background(c.surfaceContainerHigh, MaterialTheme.shapes.medium),
                    "Buscar no catálogo", c.onSurface, type.titleMedium)
                Box(Modifier.size(54.dp).clip(MaterialTheme.shapes.large).background(c.primary).clickable(onClick = submit),
                    Alignment.Center) { Icon(Icons.Rounded.Search, "Pesquisar", tint = c.onPrimary) }
            }
            picker()
        }
        CASSETTE -> {
            Row(row.fascia(false).padding(6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                field(Modifier.weight(1f).paperStrip().padding(start = 10.dp, end = 8.dp),
                    "Procurar fita", Carbon, type.titleMedium)
                DeckSwitch(Modifier.size(54.dp), false, true, submit) { Icon(Icons.Rounded.Search, "Pesquisar") }
            }
            picker()
        }
        PIXEL -> {
            Row(row.lcdFrame(), verticalAlignment = Alignment.CenterVertically) {
                DotSymbol(Sprite.RIGHT, null, Modifier.padding(start = 5.dp), LcdInk)
                field(Modifier.weight(1f), "BUSCAR", LcdInk, type.titleMedium)
                IconButton(submit) { DotSymbol(Sprite.LENS, "Pesquisar", color = LcdInk) }
            }
            picker()
        }
        HIFI -> {
            picker()
            Row(row.rack().padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                field(Modifier.weight(1f).inspectionGlass(), "Sintonizar", Phosphor, type.titleMedium)
                SelectorButton(false, submit, Modifier.width(52.dp)) { Icon(Icons.Rounded.Search, "Pesquisar") }
            }
        }
        VAPOR -> {
            picker()
            if (compact) Row(row.windowFrame(), verticalAlignment = Alignment.CenterVertically) {
                field(Modifier.weight(1f), "Buscar", Lagoon, type.titleMedium)
                key()
            } else VaporWindow("Localizar música", row) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    field(Modifier.weight(1f), "Faixa, artista, álbum", Lagoon, type.titleMedium)
                    key()
                }
            }
        }
        NEBULA -> Unit
    }
}

@Composable
internal fun SectionPicker(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    if (labels.isEmpty()) return
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    val compact = LocalConfiguration.current.screenHeightDp < 520 || LocalDensity.current.fontScale > 1.45f
    val type = MaterialTheme.typography
    val tick = playerTick()
    if (selected in labels.indices && (ui == PIXEL || ui == HIFI || compact)) {
        var menu by remember { mutableStateOf(false) }
        val band = Modifier.fillMaxWidth().padding(horizontal = gutter)
        Box(band) {
            Row(Modifier.fillMaxWidth().then(if (ui == HIFI) Modifier.inspectionGlass() else Modifier)
                .clickable { menu = true }.heightIn(min = 48.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val prev = selected > 0
                val next = selected < labels.lastIndex
                IconButton({ select(selected - 1) }, enabled = prev) {
                    IdentityIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Anterior")
                }
                if (ui == PIXEL) DotLabel(labels[selected], Modifier.weight(1f))
                else Text(labels[selected], Modifier.weight(1f), style = type.labelLarge, color = c.primary)
                IdentityIcon(Icons.Rounded.ExpandMore, "Selecionar seção")
                IconButton({ select(selected + 1) }, enabled = next) {
                    IdentityIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Próxima")
                }
            }
            DropdownMenu(menu, { menu = false }) {
                labels.forEachIndexed { i, title ->
                    DropdownMenuItem(text = { Text(title) }, onClick = { menu = false; select(i) }, leadingIcon = {
                        if (ui == HIFI) Pilot(i == selected)
                        else if (i == selected) DigitalMark(Mark.PLAY, c.primary, Modifier.size(15.dp))
                    })
                }
            }
        }
        return
    }
    val state = rememberLazyListState()
    LaunchedEffect(selected, labels.size) {
        if (selected !in labels.indices) return@LaunchedEffect
        withFrameNanos { }
        val item = state.layoutInfo.visibleItemsInfo.find { it.index == selected }
        if (item == null || item.offset < 0 || item.offset + item.size > state.layoutInfo.viewportEndOffset)
            state.scrollToItem(selected)
    }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(labels) { i, label ->
            val active = selected == i
            val toggle = Modifier.selectable(active, role = Role.Tab) { select(i) }
            val tab = Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp)
            when (ui) {
                CASSETTE -> DeckSwitch(Modifier.heightIn(min = 52.dp).semantics { this.selected = active },
                    active, true, { tick(); select(i) }, Role.Tab) {
                    Text(label, Modifier.padding(10.dp), style = type.labelLarge,
                        color = if (active) Carbon else Color.White)
                }
                VAPOR -> Box(toggle.windowFrame().background(if (active) Lagoon else Midnight)
                    .then(tab), Alignment.Center) {
                    Text(label, style = type.titleMedium, color = if (active) Midnight else Lagoon)
                }
                MOSAIC -> Row(toggle.background(if (active) c.secondary else c.surfaceContainerHigh, MaterialTheme.shapes.large)
                    .then(tab), verticalAlignment = Alignment.CenterVertically) {
                    if (active) Icon(Icons.Rounded.Check, null, Modifier.padding(end = 5.dp).size(16.dp), c.background)
                    Text(label, color = if (active) c.background else c.onSurface)
                }
                MONOLITH -> Box(toggle.background(if (active) c.onSurface else c.background).then(tab), Alignment.Center) {
                    Text(label, color = if (active) c.background else c.onSurface, style = type.labelLarge)
                }
                else -> Column(toggle.then(tab), verticalArrangement = Arrangement.Center) {
                    Text(label, style = type.titleLarge, color = if (active) c.primary else c.onSurfaceVariant)
                    if (active) Spacer(Modifier.size(30.dp, 2.dp).background(c.primary))
                }
            }
        }
    }
}


@Composable
internal fun CollectionFilter(
    value: String, update: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, tools: (@Composable () -> Unit)? = null
) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) {
        OutlinedTextField(value, update, modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(label) }, shape = MaterialTheme.shapes.large, trailingIcon = tools)
        return
    }
    val c = MaterialTheme.colorScheme
    val ink = when (ui) {
        CASSETTE -> Carbon
        PIXEL -> LcdInk
        HIFI -> Phosphor
        else -> c.onSurface
    }
    val surface = when (ui) {
        CASSETTE -> Modifier.paperStrip(2).padding(horizontal = 12.dp)
        PIXEL -> Modifier.lcdFrame()
        HIFI -> Modifier.rack().padding(10.dp).inspectionGlass()
        VAPOR -> Modifier.windowFrame()
        MONOLITH -> Modifier.border(1.dp, c.outlineVariant)
        AURORA -> Modifier.background(c.surfaceContainer)
        MOSAIC -> Modifier.clip(MaterialTheme.shapes.medium).background(c.surfaceContainerHigh)
        else -> Modifier
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(modifier.fillMaxWidth().then(surface).heightIn(min = 52.dp)
            .padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IdentityIcon(Icons.Rounded.Search, null, Modifier.size(20.dp), ink)
            BasicTextField(value, update, Modifier.weight(1f).padding(horizontal = 8.dp)
                .heightIn(min = 48.dp).semantics { contentDescription = label },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                cursorBrush = SolidColor(ink), singleLine = true,
                decorationBox = { input ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(label, color = ink.copy(.76f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                })
            tools?.invoke()
        }
    }
}

// An editable caption for personal sleeves, song lists and saved curves. Keep
// one real text input for IME selection, cursor movement and assistive services.
@Composable
internal fun CaptionField(label: String, value: String, lines: Int = 1, invalid: Boolean = false,
    change: (String) -> Unit) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) {
        OutlinedTextField(value, change, singleLine = lines == 1, maxLines = lines, isError = invalid,
            label = { Text(label) })
        return
    }
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val ink = when (ui) {
        CASSETTE -> Carbon
        HIFI -> Phosphor
        PIXEL -> LcdInk
        VAPOR -> Lagoon
        else -> c.onSurface
    }
    val stock = when (ui) {
        AURORA -> Modifier.background(c.surfaceContainer).padding(horizontal = 8.dp)
        MOSAIC -> Modifier.background(c.surfaceContainerHighest, MaterialTheme.shapes.medium).padding(horizontal = 10.dp)
        PIXEL -> Modifier.lcdFrame().padding(horizontal = 5.dp)
        CASSETTE -> Modifier.paperStrip(if (lines == 1) 0 else 1).padding(start = 18.dp, end = 12.dp)
        HIFI -> Modifier.inspectionGlass().padding(horizontal = 9.dp)
        VAPOR -> Modifier.windowFrame().padding(horizontal = 8.dp)
        else -> Modifier
    }
    val face = when (ui) {
        AURORA, VAPOR -> if (lines == 1) type.titleLarge else type.bodyMedium
        HIFI, MONOLITH -> type.labelLarge
        PIXEL -> type.bodyMedium
        else -> type.titleMedium
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        if (ui == PIXEL) DotLabel(label, color = if (invalid) c.error else Lcd, scale = 1.4.sp)
        else Text(label, color = if (invalid) c.error else c.onSurfaceVariant, style = type.labelMedium)
        BasicTextField(value, change, Modifier.fillMaxWidth().then(stock).semantics {
            contentDescription = label
            if (invalid) error(label)
        }.heightIn(min = if (lines == 1) 48.dp else 72.dp).padding(vertical = 10.dp),
            singleLine = lines == 1, maxLines = lines, cursorBrush = SolidColor(ink),
            textStyle = face.copy(color = ink))
        if (ui == MONOLITH || invalid) HorizontalDivider(color = if (invalid) c.error else c.onSurface)
    }
}
