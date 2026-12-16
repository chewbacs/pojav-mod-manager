package com.pojavmods.manager.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pojavmods.manager.data.LiteMode
import com.pojavmods.manager.data.LiteState
import com.pojavmods.manager.data.PerfMod

/** «Modo liviano»: one compact row; opens to the three parts, each with its own switch. */
@Composable
fun LiteModeCard(state: UiState, vm: MainViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    val lite = state.lite ?: LiteState()
    val running = state.liteTexturesRunning
    val busy = state.liteBusy != null || state.scanning
    BlockCard(Modifier.fillMaxWidth(), face = Block.StoneDark) {
        Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 0.dp, bottom = if (open) 8.dp else 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { open = !open }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bolt, null, Modifier.size(18.dp), tint = Block.Gold)
                    Spacer(Modifier.width(6.dp))
                    Text("Modo liviano", style = MaterialTheme.typography.bodyMedium, color = Block.Gold, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                    when {
                        running -> Tag("haciendo", Block.Diamond)
                        state.lite == null -> {}
                        lite.anyOn -> Tag("${lite.count} de 3", Block.Grass)
                        else -> Tag("apagado", Block.TextDim)
                    }
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        if (open) "Ocultar" else "Ver más", tint = Block.Gold)
                }
                Switch(checked = lite.anyOn || running, onCheckedChange = { vm.liteAll(it) }, enabled = !busy || running,
                    modifier = Modifier.scale(0.8f))
            }
            state.liteBusy?.let { b ->
                val p = state.liteProgress
                if (p != null && running) LinearProgressIndicator(progress = { p },
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp).height(8.dp).border(1.dp, Color.Black, RectangleShape),
                    color = Block.Xp, trackColor = Block.Stone, strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {})
                else XpBar(Modifier.padding(end = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(b, style = MaterialTheme.typography.bodySmall, color = Block.Xp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    if (running) TextButton(onClick = vm::cancelLiteTextures) { ButtonLabel("Cancelar") }
                }
                if (running) Text("Puedes salir de la app: sigue en segundo plano y avisa al terminar.",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            }
            if (open) {
                LitePart("Texturas livianas", "A la mitad (16×16 → 8×8), hechas con tus archivos", lite.textures || running,
                    enabled = !busy || running) { vm.liteTextures(it) }
                if (lite.textures && !running) TextButton(onClick = vm::liteRebuild, enabled = !busy,
                    modifier = Modifier.padding(start = 0.dp).height(32.dp)) { ButtonLabel("Rehacer (si cambiaste mods)") }
                LitePart("Ajustes rápidos", "Distancia 6, gráficos rápidos, sin nubes ni sombras, 30 FPS", lite.settings, !busy) { vm.liteSettings(it) }
                LitePart("Mods de rendimiento", "FerriteCore, ModernFix, EntityCulling…", lite.modsOn, !busy) { on ->
                    if (on) vm.openLiteMods() else vm.liteModsOff()
                }
                Text("Cierra Minecraft antes: al salir guarda sus ajustes encima.", style = MaterialTheme.typography.bodySmall,
                    color = Block.TextDim, modifier = Modifier.padding(top = 2.dp, end = 6.dp))
            }
        }
    }
}

@Composable
private fun LitePart(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Block.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Block.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.scale(0.8f))
    }
}

@Composable
fun LiteModsDialog(state: UiState, vm: MainViewModel) {
    val present = remember(state.mods, state.serverPackFiles) { LiteMode.PERF_MODS.filter(vm::perfModPresent).map { it.id }.toSet() }
    var chosen by remember { mutableStateOf(LiteMode.PERF_MODS.filter { !it.experimental && it.id !in present }.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = vm::closeLiteMods,
        containerColor = Block.Stone,
        shape = RectangleShape,
        title = { Text("Mods de rendimiento") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Se bajan de Modrinth para ${state.loader?.label ?: ""} ${state.mcVersion}. Antes se guarda un punto para volver atrás; " +
                    "al apagarlos quedan desactivados (.disabled), no se borran.", style = MaterialTheme.typography.bodySmall)
                if (state.current?.server == true) Text("Este es el perfil del servidor (AutoModpack): un mod que el servidor no tiene puede " +
                    "chocar al conectarte o AutoModpack puede quitarlo. Mejor úsalos en un perfil para un jugador.",
                    style = MaterialTheme.typography.bodySmall, color = Block.Gold)
                LiteMode.PERF_MODS.forEach { m -> PerfModRow(m, m.id in present, m.id in chosen) { on ->
                    chosen = if (on) chosen + m.id else chosen - m.id
                } }
            }
        },
        confirmButton = {
            BlockButton(onClick = { vm.liteModsOn(LiteMode.PERF_MODS.filter { it.id in chosen }) }, enabled = chosen.isNotEmpty()) {
                ButtonLabel("Instalar ${chosen.size}")
            }
        },
        dismissButton = { TextButton(onClick = vm::closeLiteMods) { ButtonLabel("Cancelar") } },
    )
}

@Composable
private fun PerfModRow(m: PerfMod, present: Boolean, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = !present) { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked || present, onCheckedChange = onChange, enabled = !present)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (m.experimental) { Spacer(Modifier.width(6.dp)); Tag("experimental", Block.Gold, Modifier.padding(end = 2.dp)) }
                if (present) { Spacer(Modifier.width(6.dp)); Tag("ya está", Block.Grass) }
            }
            Text(m.what, style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
        }
    }
}
