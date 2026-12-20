package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.StudioDesign
import com.andrewdebug.astraly.data.StudioPreset
import com.andrewdebug.astraly.data.StudioShelf

// Changes to named editions and to the current look are a single draft.
// Closing the desk without applying leaves the complete shelf untouched.
@Composable
internal fun RecipeCollection(ui: Identity, shelf: StudioShelf, change: (StudioShelf) -> Unit) {
    val art = ui.direction
    val c = MaterialTheme.colorScheme
    val custom = shelf.presets
    var name by rememberSaveable { mutableStateOf("") }
    var operation by rememberSaveable { mutableStateOf("") }
    var index by rememberSaveable { mutableIntStateOf(-1) }
    var menu by remember { mutableIntStateOf(-1) }
    val target = custom.getOrNull(index)
    fun start(action: String, at: Int = -1) {
        index = at
        val old = custom.getOrNull(at)?.name.orEmpty()
        name = when (action) {
            "Renomear" -> old
            "Duplicar" -> old.take(40) + " · cópia"
            else -> ""
        }
        operation = action
        menu = -1
    }
    Text("Edições de ${ui.title}", style = MaterialTheme.typography.titleLarge)
    art.presets.forEachIndexed { order, preset ->
        val look = preset.design
        val selected = look == shelf.design
        val seed = look.accent?.let { Color(it or 0xff000000.toInt()) } ?: ui.accent
        val ink = remember(seed) { tonalScheme(seed, false, false).primary }
        val paper = lerp(c.background, ink, if (selected) .18f else .07f)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(paper).border(1.dp, if (selected) ink else ink.copy(.16f), RoundedCornerShape(18.dp))
            .clickable { change(shelf.copy(design = look)) }.semantics { this.selected = selected }
            .padding(13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(63.dp).background(c.background, RoundedCornerShape(10.dp)), Alignment.Center) {
                StudioMark(Modifier.size(54.dp), ink, order + ui.ordinal)
                Box(Modifier.align(Alignment.BottomEnd).background(ink, RoundedCornerShape(3.dp)).padding(3.dp)) {
                    Text("0${order + 1}", color = Color.Black, style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(preset.name, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(listOf(art.surface.options[look.finish], art.detail.options[look.detail],
                    art.layout.options[look.arrangement]).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall)
            }
            if (selected) Icon(Icons.Rounded.Check, "Na prévia", tint = ink)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Minhas edições", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        FilledTonalButton({ start("Salvar") }) {
            Icon(Icons.Rounded.Add, null)
            Text("Salvar atual")
        }
    }
    Text("Toque em uma edição para experimentar. Use Aplicar para gravar o visual e as mudanças na coleção.",
        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    custom.forEachIndexed { i, preset ->
        val selected = shelf.design == preset.design
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { change(shelf.copy(design = preset.design)) }
                .heightIn(min = 52.dp).semantics { this.selected = selected }, Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically) {
                StudioMark(Modifier.size(32.dp), preset.design.accent?.let { Color(it or 0xff000000.toInt()) } ?: ui.accent, i % 10)
                Text(preset.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (selected) Icon(Icons.Rounded.Check, "Na prévia", tint = c.primary)
            }
            Box {
                IconButton({ menu = i }) { Icon(Icons.Rounded.MoreVert, "Opções de ${preset.name}") }
                DropdownMenu(menu == i, { menu = -1 }) {
                    DropdownMenuItem(text = { Text("Restaurar esta edição") },
                        onClick = { menu = -1; change(shelf.copy(design = preset.design)) })
                    DropdownMenuItem(text = { Text("Atualizar com a prévia") },
                        onClick = { start("Atualizar", i) }, enabled = !selected)
                    for (action in listOf("Renomear", "Duplicar", "Excluir")) {
                        DropdownMenuItem(text = { Text(action) }, onClick = { start(action, i) })
                    }
                }
            }
        }
        HorizontalDivider(color = c.outlineVariant)
    }
    if (operation.isEmpty()) return
    val editName = operation != "Atualizar" && operation != "Excluir"
    val input = name.trim()
    val clash = custom.indices.any { (operation != "Renomear" || it != index) && custom[it].name.equals(input, true) } ||
        art.presets.any { it.name.equals(input, true) }
    AlertDialog(
        onDismissRequest = { operation = "" },
        title = { Text("$operation edição") },
        text = {
            if (editName) OutlinedTextField(name, { name = it.take(48) }, label = { Text("Nome da edição") },
                singleLine = true, isError = clash, supportingText = { if (clash) Text("Escolha um nome diferente.") })
            else Text(if (operation == "Excluir") "Excluir “${target?.name}” da coleção de ${ui.title}?"
                else "Substituir “${target?.name}” pelas escolhas da edição atual?")
        },
        confirmButton = { TextButton({
            val items = custom.toMutableList()
            when (operation) {
                "Salvar" -> items.add(StudioPreset(input, shelf.design))
                "Duplicar" -> if (target != null) items.add(target.copy(name = input))
                "Renomear" -> if (target != null) items[index] = target.copy(name = input)
                "Atualizar" -> if (target != null) items[index] = target.copy(design = shelf.design)
                "Excluir" -> if (target != null) items.removeAt(index)
            }
            change(shelf.copy(presets = items))
            operation = ""
        }, enabled = !editName || input.isNotBlank() && !clash) { Text(operation) } },
        dismissButton = { TextButton({ operation = "" }) { Text("Cancelar") } }
    )
}
