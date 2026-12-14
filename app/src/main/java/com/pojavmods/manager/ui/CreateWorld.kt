package com.pojavmods.manager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pojavmods.manager.data.Layer
import com.pojavmods.manager.data.WorldMaker
import com.pojavmods.manager.data.WorldTemplate
import com.pojavmods.manager.data.Worlds

private fun short(id: String) = id.removePrefix("minecraft:")

/** «Crear mundo»: a flat world from a template, written straight into saves/ of the open installation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateWorldScreen(state: UiState, vm: MainViewModel) {
    val w = state.newWorld ?: return
    BackHandler(onBack = vm::closeCreateWorld)
    val busy = state.worldBusy != null
    val layers = w.layers.map { it.copy(block = WorldMaker.blockId(it.block)) }
    val problem = WorldMaker.layersProblem(layers)
    val mc = state.mcVersion.ifBlank { null }
    val base = state.worlds?.let { Worlds.baseFor(it, mc) }
    val small = MaterialTheme.typography.bodySmall
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Crear mundo plano", style = MaterialTheme.typography.titleMedium, color = Block.Text, modifier = Modifier.weight(1f))
            IconButton(onClick = vm::closeCreateWorld, enabled = !busy, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Cerrar", tint = Block.TextDim) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorldTemplate.entries.forEach { t ->
                BlockButton(onClick = { vm.pickTemplate(t) }, style = if (t == w.template) BlockStyle.Grass else BlockStyle.Stone,
                    enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { ButtonLabel(t.chip) }
            }
        }
        if (w.template != WorldTemplate.CUSTOM) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.template.label + ". " + w.template.hint + ": " + w.layers.reversed().joinToString(" · ") { "${short(it.block)} ${it.height}" },
                    style = small, color = Block.TextDim, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.editNewWorld { it.copy(template = WorldTemplate.CUSTOM) } }, enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 8.dp)) { ButtonLabel("Editar") }
            }
        } else {
            LayersEditor(w.layers, !busy) { new -> vm.editNewWorld { it.copy(layers = new) } }
        }
        if (w.biome == "minecraft:the_void" && w.layers.all { it.block.endsWith("air") }) Text(
            if (w.features) "Apareces sobre una plataforma chica de piedra; si caes al vacío, mueres. Mejor en creativo (puedes volar)."
            else "Sin «Decoración» no se crea la plataforma: apareces en el aire y caes. Actívala o juega en creativo.",
            style = small, color = Block.Gold)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = w.name, onValueChange = { v -> vm.editNewWorld { it.copy(name = v) } }, label = { Text("Nombre") },
                singleLine = true, enabled = !busy, modifier = Modifier.weight(1.4f))
            OutlinedTextField(value = w.seed, onValueChange = { v -> vm.editNewWorld { it.copy(seed = v) } }, label = { Text("Semilla") },
                placeholder = { Text("Al azar") }, singleLine = true, enabled = !busy, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Picker("Bioma", WorldMaker.BIOMES.firstOrNull { it.first == w.biome }?.second ?: short(w.biome),
                WorldMaker.BIOMES.map { it.second }, !busy, Modifier.weight(1f)) { i -> vm.editNewWorld { it.copy(biome = WorldMaker.BIOMES[i].first) } }
            Picker("Modo", WorldMaker.GAME_MODES.firstOrNull { it.first == w.gameMode }?.second ?: "?",
                WorldMaker.GAME_MODES.map { it.second }, !busy, Modifier.weight(1f)) { i -> vm.editNewWorld { it.copy(gameMode = WorldMaker.GAME_MODES[i].first) } }
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
            SmallCheck("Aldeas y estructuras", w.structures, !busy) { v -> vm.editNewWorld { it.copy(structures = v) } }
            SmallCheck("Decoración (árboles, flores)", w.features, !busy) { v -> vm.editNewWorld { it.copy(features = v) } }
            SmallCheck("Trucos", w.cheats, !busy) { v -> vm.editNewWorld { it.copy(cheats = v) } }
        }

        val spawn = WorldMaker.spawnY(layers, w.biome)
        Text("Altura del suelo: $spawn. Se guarda en saves/ de esta instalación.", style = small, color = Block.TextDim)
        when {
            base != null -> Text("Toma la versión y los datapacks de tu mundo «${base.levelName}» (${base.version}).", style = small, color = Block.TextDim)
            mc == null || mc == WorldMaker.TEMPLATE_VERSION -> Text("Usa la base de Minecraft ${WorldMaker.TEMPLATE_VERSION} que trae la app.", style = small, color = Block.TextDim)
            else -> Text("La base que trae la app es de Minecraft ${WorldMaker.TEMPLATE_VERSION} y esta instalación es $mc: puede no abrir. " +
                "Juega una vez cualquier mundo aquí y vuelve: se usará ese de base.", style = small, color = Block.Gold)
        }
        problem?.let { Text(it, style = small, color = Block.Redstone) }
        state.worldBusy?.let { XpBar(); Text(it, style = small, color = Block.Xp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = vm::closeCreateWorld, enabled = !busy) { ButtonLabel("Cancelar") }
            BlockButton(onClick = vm::createWorld, enabled = !busy && problem == null && w.name.isNotBlank() && state.worlds != null) {
                ButtonLabel("Crear mundo")
            }
        }
    }
}

/** Layers from the surface down, like Minecraft shows them. [layers] goes from the bottom up. */
@Composable
private fun LayersEditor(layers: List<Layer>, enabled: Boolean, onChange: (List<Layer>) -> Unit) {
    val total = layers.sumOf { it.height }
    Text("Capas, de arriba abajo · $total de alto", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
    for (shown in layers.indices.reversed()) {
        val l = layers[shown]
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlockField(l.block, enabled, Modifier.weight(1f)) { b -> onChange(layers.toMutableList().also { it[shown] = l.copy(block = b) }) }
            OutlinedTextField(
                value = if (l.height == 0) "" else l.height.toString(),
                onValueChange = { v -> onChange(layers.toMutableList().also { it[shown] = l.copy(height = v.filter(Char::isDigit).take(3).toIntOrNull() ?: 0) }) },
                singleLine = true, enabled = enabled, textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.padding(start = 6.dp).width(64.dp),
            )
            Column {
                IconButton(onClick = { onChange(layers.swap(shown, shown + 1)) }, enabled = enabled && shown < layers.lastIndex, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, "Subir")
                }
                IconButton(onClick = { onChange(layers.swap(shown, shown - 1)) }, enabled = enabled && shown > 0, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, "Bajar")
                }
            }
            IconButton(onClick = { onChange(layers.filterIndexed { i, _ -> i != shown }) }, enabled = enabled && layers.size > 1, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, "Quitar", tint = Block.TextDim)
            }
        }
    }
    TextButton(onClick = { onChange(layers + Layer("minecraft:stone", 1)) }, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); ButtonLabel("Agregar capa arriba")
    }
}

private fun List<Layer>.swap(a: Int, b: Int) = toMutableList().also { val t = it[a]; it[a] = it[b]; it[b] = t }

/** A block id typed freely (mods' blocks too) with the common ones offered as you type. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlockField(value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val text = short(value)
    val options = WorldMaker.BLOCKS.map(::short).filter { text.isBlank() || it.contains(text.trim().lowercase()) && it != text }
    ExposedDropdownMenuBox(expanded = open && options.isNotEmpty(), onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = text, onValueChange = { onChange(it); open = true }, singleLine = true, enabled = enabled,
            textStyle = MaterialTheme.typography.bodyMedium,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open && options.isNotEmpty(), onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onChange("minecraft:$o") }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Picker(label: String, value: String, options: List<String>, enabled: Boolean, modifier: Modifier, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { if (enabled) open = it }, modifier = modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, singleLine = true, enabled = enabled, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(i) }) }
        }
    }
}

@Composable
private fun SmallCheck(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.clickable(enabled = enabled) { onChange(!checked) }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.size(36.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
