package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

// A studio is a set of related work areas. Keep the actual editors in the caller,
// so an interface can unfold a page inline or swap a panel without losing its state.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioBook(labels: List<String>, body: @Composable (Int) -> Unit) {
    val ui = LocalIdentity.current
    if (labels.isEmpty()) return
    if (ui == NEBULA) {
        labels.indices.forEach { i -> key(i) { body(i) } }
        return
    }
    val saved = rememberSaveableStateHolder()
    val expandable = ui == MONOLITH || ui == CASSETTE
    var section by rememberSaveable(ui.id) { mutableIntStateOf(0) }
    val page = if (expandable && section == -1) -1 else section.coerceIn(labels.indices)
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val panel: @Composable (Int) -> Unit = { i ->
        saved.SaveableStateProvider(i) { body(i) }
    }
    val select: (Int) -> Unit = { section = if (expandable && it == page) -1 else it }
    val gap = Arrangement.spacedBy(6.dp)
    val margin = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
    when (ui) {
        MONOLITH, CASSETTE -> labels.forEachIndexed { i, title ->
            val open = page == i
            val press = Modifier.fillMaxWidth().selectable(open, role = Role.Tab) { select(i) }
            if (ui == CASSETTE) {
                TapeSpine(title, null, i, press.padding(horizontal = 6.dp), selected = open) {
                    Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown, null,
                        tint = Carbon, modifier = Modifier.size(21.dp))
                }
            } else {
                Row(press.heightIn(min = 52.dp).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = type.titleLarge,
                        fontWeight = if (open) FontWeight.Bold else FontWeight.Light)
                    Icon(if (open) Icons.Rounded.Remove else Icons.Rounded.Add, null)
                }
                HorizontalDivider(color = if (open) c.onSurface else c.outlineVariant)
            }
            if (open) Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) { panel(i) }
        }
        LUMEN, DISC -> {
            Row(margin.horizontalScroll(rememberScrollState()).selectableGroup(), gap) {
                labels.forEachIndexed { i, title ->
                    Row(Modifier.clip(MaterialTheme.shapes.large)
                        .background(if (i == page) c.primaryContainer else c.surfaceContainer)
                        .selectable(i == page, role = Role.Tab) { select(i) }
                        .heightIn(min = 48.dp).padding(horizontal = 11.dp), gap, Alignment.CenterVertically) {
                        if (ui == DISC) Text((i+1).toString().padStart(2, '0'), color = c.primary)
                        else if (page == i) Bloom(Modifier.size(18.dp))
                        Text(title, color = if (i == page) c.onPrimaryContainer else c.onSurface)
                    }
                }
            }
            panel(page)
        }
        AURORA -> {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { i, title ->
                    val open = page == i
                    Column(Modifier.selectable(open, role = Role.Tab) { select(i) }
                        .heightIn(min = 58.dp).padding(horizontal = 10.dp), Arrangement.Center) {
                        Text(title, style = type.titleLarge, fontFamily = FontFamily.Serif,
                            color = if (open) c.onSurface else c.onSurfaceVariant)
                        Spacer(Modifier.size(32.dp, 2.dp).background(if (open) c.primary else Color.Transparent))
                    }
                }
            }
            panel(page)
        }
        MOSAIC -> {
            BoxWithConstraints(margin) {
                val pairs = maxWidth >= 266.dp * LocalDensity.current.fontScale.coerceAtMost(1.6f)
                val n = if (pairs) 2 else 1
                Column(Modifier.fillMaxWidth(), gap) {
                    for (i in labels.indices step n) Row(Modifier.fillMaxWidth(), gap) {
                        for (j in i until minOf(i + n, labels.size)) {
                            val open = j == page
                            val shape = RoundedCornerShape(14.dp, 26.dp, 14.dp, 14.dp)
                            Row(Modifier.weight(if (open) 1.25f else 1f).clip(shape)
                                .background(if (open) c.primary else c.surfaceContainerHighest)
                                .selectable(open, role = Role.Tab) { select(j) }.heightIn(min = 64.dp).padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(labels[j], Modifier.weight(1f), color = if (open) c.onPrimary else c.onSurface,
                                    style = type.titleMedium)
                                if (open) Icon(Icons.Rounded.Check, null, tint = c.onPrimary)
                            }
                        }
                    }
                }
            }
            panel(page)
        }
        PIXEL -> {
            SectionPicker(labels, page, select)
            Column(margin.border(1.dp, Lcd.copy(.53f)).padding(vertical = 6.dp)) { panel(page) }
        }
        HIFI -> {
            Column(margin) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    labels.forEachIndexed { i, title ->
                        SelectorButton(i == page, { select(i) }, Modifier.widthIn(min = 72.dp, max = 124.dp), Role.Tab) {
                            Text(title, textAlign = TextAlign.Center, style = type.labelMedium)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(top = 8.dp).inspectionGlass().padding(vertical = 8.dp)) {
                    panel(page)
                }
            }
        }
        VAPOR -> {
            FlowRow(margin, horizontalArrangement = gap, verticalArrangement = gap) {
                labels.forEachIndexed { i, title ->
                    if (i != page) Text(title, Modifier.windowFrame().clickable(role = Role.Button) { select(i) }
                        .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 9.dp), style = type.titleMedium,
                        color = if (i % 2 == 0) Lagoon else Coral)
                }
            }
            VaporWindow(labels[page], Modifier.padding(horizontal = 5.dp)) { panel(page) }
        }
        NEBULA -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioChoices(labels: List<String>, selected: Int, dialog: Boolean = false, select: (Int) -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val small = Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 6.dp)
    if (!dialog && labels.size >= 6 && selected in labels.indices && (ui == PIXEL || ui == HIFI)) {
        SectionPicker(labels, selected, select)
        return
    }
    FlowRow(Modifier.fillMaxWidth().then(small).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        labels.forEachIndexed { i, label ->
            val on = selected == i
            val action = { if (dialog || !on) select(i) }
            val field = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
            val tap = Modifier.selectable(on, role = Role.RadioButton, onClick = action)
            when (ui) {
                CASSETTE -> DeckSwitch(field, on, true, action, Role.RadioButton) {
                    Text(label, Modifier.padding(9.dp), style = type.labelMedium, color = if (on) Carbon else Manila)
                }
                PIXEL -> Box(field.then(tap).background(if (on) Lcd else LcdInk)
                    .border(1.dp, Lcd).padding(8.dp), Alignment.Center) {
                    DotLabel(label, color = if (on) LcdInk else Lcd, scale = 1.55.sp)
                }
                HIFI -> SelectorButton(on, action, Modifier.widthIn(min = 66.dp, max = 144.dp), Role.RadioButton) {
                    Text(label, style = type.labelMedium, textAlign = TextAlign.Center)
                }
                MONOLITH -> Box(field.then(tap).background(if (on) c.onSurface else Color.Transparent)
                    .padding(9.dp), Alignment.Center) {
                    Text(label, style = type.labelLarge, color = if (on) c.background else c.onSurface)
                }
                VAPOR -> Box(field.then(tap).border(1.dp, if (on) Lagoon else Coral)
                    .background(if (on) Lagoon else Midnight).padding(10.dp), Alignment.Center) {
                    Text(label, color = if (on) Midnight else Coral, style = type.titleMedium)
                }
                MOSAIC -> Box(field.clip(MaterialTheme.shapes.medium).then(tap)
                    .background(if (on) c.primary else c.surfaceContainerHighest).padding(11.dp), Alignment.Center) {
                    Text(label, color = if (on) c.onPrimary else c.onSurface, style = type.titleMedium)
                }
                else -> Column(field.then(tap).padding(horizontal = 8.dp), Arrangement.Center) {
                    Text(label, fontFamily = FontFamily.Serif, style = type.titleMedium,
                        fontStyle = if (on) FontStyle.Italic else FontStyle.Normal,
                        color = if (on) c.primary else c.onSurface)
                    Spacer(Modifier.size(25.dp, 2.dp).background(if (on) c.primary else Color.Transparent))
                }
            }
        }
    }
}

@Composable
internal fun ChoiceSheet(title: String, labels: List<String>, active: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    val pick: (Int) -> Unit = { choose(it); dismiss() }
    GlassSheet(dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Heading(title)
            if (LocalIdentity.current == NEBULA) labels.forEachIndexed { i, label ->
                DropdownMenuItem({ Text(label) }, { pick(i) }, leadingIcon = { RadioButton(i == active, null) })
            } else StudioChoices(labels, active, dialog = true, select = pick)
        }
    }
}
