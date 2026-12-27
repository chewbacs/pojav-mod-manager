package com.pojavmods.manager.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import com.pojavmods.manager.R
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Build
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.pojavmods.manager.data.InstalledMod
import com.pojavmods.manager.data.Installation
import com.pojavmods.manager.data.Loader
import com.pojavmods.manager.data.ModHit
import com.pojavmods.manager.data.Source
import com.pojavmods.manager.data.Versions
import com.pojavmods.manager.data.WorldInfo
import com.pojavmods.manager.data.Worlds
import com.pojavmods.manager.data.ServerPacks

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.onFolderPicked(uri)
    }
    val openUrl = { url: String -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        val url = state.manualUrl
        val r = snackbar.showSnackbar(msg, actionLabel = if (url != null) "Abrir web" else null,
            withDismissAction = true, duration = SnackbarDuration.Long)
        if (r == SnackbarResult.ActionPerformed && url != null) openUrl(url)
        vm.consumeMessage()
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose {}
    }

    val current = state.current
    BackHandler(enabled = current != null) { vm.closeInstallation() }

    Scaffold(
        containerColor = Block.Deepslate,
        topBar = {
            Column {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Block.StoneDark, titleContentColor = Block.Text,
                    navigationIconContentColor = Block.Text, actionIconContentColor = Block.Text),
                title = {
                    Text(current?.name ?: "Mods para Pojav", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge)
                },
                navigationIcon = {
                    if (current != null) IconButton(onClick = vm::closeInstallation) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { if (current != null) vm.scan() else vm.refreshInstallations() }) {
                        Icon(Icons.Default.Refresh, "Recargar")
                    }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Ajustes") }
                },
            )
            GrassEdge()
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.folderName == null -> SetupScreen(state.folderError) { picker.launch(null) }
                current == null -> InstallationsScreen(state, vm)
                else -> InstallationScreen(state, vm, openUrl)
            }
        }
    }

    state.appUpdate?.let { r ->
        AlertDialog(
            onDismissRequest = { if (state.appUpdateProgress == null) vm.dismissAppUpdate() },
            containerColor = Block.Stone,
            shape = RectangleShape,
            icon = { Image(painterResource(R.drawable.block_grass), null, Modifier.size(48.dp)) },
            title = { Text("¡Nueva versión ${r.version}!", style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Default)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tienes la ${com.pojavmods.manager.data.AppUpdater.currentVersion}.", color = Block.TextDim)
                    if (r.notes.isNotBlank()) Text(r.notes, color = Block.Text, maxLines = 12, overflow = TextOverflow.Ellipsis)
                    state.appUpdateProgress?.let { p ->
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { p }, modifier = Modifier.fillMaxWidth().height(8.dp).border(1.dp, Color.Black, RectangleShape),
                            color = Block.Xp, trackColor = Block.StoneDark, strokeCap = androidx.compose.ui.graphics.StrokeCap.Butt, gapSize = 0.dp,
                            drawStopIndicator = {})
                    }
                }
            },
            confirmButton = {
                BlockButton(onClick = vm::installAppUpdate, enabled = state.appUpdateProgress == null) {
                    Icon(Icons.Default.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); ButtonLabel("Actualizar")
                }
            },
            dismissButton = { TextButton(onClick = vm::dismissAppUpdate, enabled = state.appUpdateProgress == null) { ButtonLabel("Después") } },
        )
    }

    if (showSettings) {
        SettingsDialog(
            state = state,
            onDismiss = { showSettings = false },
            onSaveKey = vm::setCurseForgeKey,
            onChangeFolder = { showSettings = false; picker.launch(null) },
            onCheckUpdate = { showSettings = false; vm.checkAppUpdate(silent = false) },
            onSinglePlayerTip = { vm.setSinglePlayerTipHidden(!it) },
            openUrl = openUrl,
        )
    }
}

@Composable
private fun SetupScreen(error: String?, onPick: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Conecta la carpeta de PojavLauncher", style = MaterialTheme.typography.headlineSmall)
        Text("Android no deja que una app escriba en la carpeta de otra, pero PojavLauncher la comparte. Hay que darle permiso una vez:")
        Text("1. Toca «Elegir carpeta».\n" +
            "2. En el selector, abre el menú lateral (☰) y elige PojavLauncher.\n" +
            "3. Quédate en la carpeta principal (la que contiene .minecraft) y toca «Usar esta carpeta» → «Permitir».")
        Text("Si PojavLauncher no aparece en el menú, ábrelo una vez y vuelve.",
            style = MaterialTheme.typography.bodySmall)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Image(painterResource(R.drawable.block_grass), null, Modifier.size(72.dp).align(Alignment.CenterHorizontally))
        BlockButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Folder, null)
            Spacer(Modifier.width(8.dp))
            ButtonLabel("Elegir carpeta")
        }
    }
}

// ---- Installations list ---------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstallationsScreen(state: UiState, vm: MainViewModel) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Instalaciones", style = MaterialTheme.typography.titleLarge, color = Block.Text)
            Text("Cada una tiene su propia carpeta de mods. Toca una para ver sus mods.", style = MaterialTheme.typography.bodySmall,
                color = Block.TextDim)
        }
        if (state.loadingInstallations && state.installations.isEmpty()) item { XpBar() }
        items(state.installations, key = { it.key }) { inst -> InstallationCard(inst) { vm.openInstallation(inst) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstallationCard(inst: Installation, onClick: () -> Unit) {
    BlockCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.block_grass), null, Modifier.size(52.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(inst.name, style = MaterialTheme.typography.titleMedium, color = Block.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (inst.profiles.isEmpty()) {
                    Text("Sin perfil asociado", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        inst.profiles.forEach { p -> Tag(p.label, p.loader.color()) }
                    }
                }
                Text(inst.path.joinToString("/").ifBlank { "." }, style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${inst.modCount}", style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Default), color = Block.Xp)
                Text("mods", style = MaterialTheme.typography.labelLarge, color = Block.TextDim)
            }
        }
    }
}

// ---- One installation -----------------------------------------------------------------------

@Composable
private fun InstallationScreen(state: UiState, vm: MainViewModel, openUrl: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        if (tab != 2 || state.newWorld == null) FiltersBar(state, vm)
        TabRow(selectedTabIndex = tab, containerColor = Block.StoneDark, contentColor = Block.Text,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), height = 4.dp, color = Block.Xp) }) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mods (${state.mods.size})", style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Default))
                    if (state.updatable.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Tag("${state.updatable.size}", Block.Gold)
                    }
                }
            })
            Tab(selected = tab == 1, onClick = {
                tab = 1
                if (state.results.isEmpty() && !state.searching) vm.search(true)
            }, text = { Text("Agregar", style = MaterialTheme.typography.labelLarge) })
            Tab(selected = tab == 2, onClick = { tab = 2; vm.loadWorlds() },
                text = { Text("Mundos", style = MaterialTheme.typography.labelLarge) })
        }
        when (tab) {
            0 -> ModsTab(state, vm, openUrl)
            1 -> SearchTab(state, vm, openUrl)
            else -> WorldsTab(state, vm)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersBar(state: UiState, vm: MainViewModel) {
    val focus = LocalFocusManager.current
    val inst = state.current ?: return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (inst.profiles.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(inst.profiles) { p ->
                    BlockButton(onClick = { vm.selectProfile(p) },
                        style = if (state.profile == p) BlockStyle.Grass else BlockStyle.Stone,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { ButtonLabel(p.label) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = state.mcVersion,
                onValueChange = vm::setMcVersion,
                label = { Text("Minecraft") },
                placeholder = { Text("1.20.1") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); vm.applyFilters() }),
                modifier = Modifier.weight(1f),
            )
            var open by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = state.loader?.label ?: "Cualquiera",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Loader") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                    singleLine = true,
                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    (listOf<Loader?>(null) + Loader.entries).forEach { l ->
                        DropdownMenuItem(text = { Text(l?.label ?: "Cualquiera") }, onClick = { open = false; vm.setLoader(l) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ModsTab(state: UiState, vm: MainViewModel, openUrl: (String) -> Unit) {
    var toDelete by remember { mutableStateOf<InstalledMod?>(null) }
    var toDisable by remember { mutableStateOf<Pair<InstalledMod, List<InstalledMod>>?>(null) }
    Column(Modifier.fillMaxSize()) {
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state.scanning) {
            XpBar()
            state.scanStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Block.Xp) }
        }
        state.scanWarning?.let { w -> Text(w, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (state.mods.isNotEmpty()) {
            val off = state.mods.count { !it.enabled }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Buttons are measured first and keep their width; the tags wrap below each other if space runs out.
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tag("${state.mods.size - off} activos", Block.Grass)
                    if (off > 0) Tag("$off desactivado${if (off != 1) "s" else ""}", Block.Redstone)
                }
                IconButton(onClick = vm::openGameLog, enabled = !state.scanning) {
                    Icon(Icons.Default.BugReport, "Ver error del juego", tint = Block.Gold)
                }
                BlockButton(onClick = { vm.startRepair() }, style = BlockStyle.Stone, enabled = !state.scanning && state.busy.isEmpty(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.Build, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    ButtonLabel("Reparar")
                }
            }
        }
        if (state.showSinglePlayerTip) SinglePlayerTip(state, vm)
        state.restoreBusy?.let { b -> XpBar(); Text(b, style = MaterialTheme.typography.bodySmall, color = Block.Xp) }
        state.restorePoints.firstOrNull()?.let { p ->
            if (state.restoreBusy == null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Último cambio: ${p.label} · ${ago(p.created)}", style = MaterialTheme.typography.bodySmall, color = Block.TextDim,
                    modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = vm::previewRestore, enabled = state.busy.isEmpty() && !state.scanning) {
                    Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    ButtonLabel("Volver a como estaba")
                }
            }
        }
        if (state.current != null) LiteModeCard(state, vm)
        if (state.updatable.isNotEmpty()) {
            BlockCard(Modifier.fillMaxWidth(), face = Block.DirtDark) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("★ ${state.updatable.size} con actualización", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Default), color = Block.Gold)
                    BlockButton(onClick = vm::updateAll, style = BlockStyle.Gold, enabled = state.busy.isEmpty()) { ButtonLabel("Actualizar todo") }
                }
            }
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!state.scanning && state.mods.isEmpty()) item {
            Text("Esta instalación no tiene mods. Ve a «Agregar».", color = Block.TextDim)
        }
        items(state.mods, key = { it.fileName }) { mod ->
            InstalledModCard(
                mod = mod,
                busy = state.busy[mod.fileName],
                onToggle = {
                    val deps = if (mod.enabled) vm.dependentsOf(mod) else emptyList()
                    if (deps.isEmpty()) vm.toggleMod(mod) else toDisable = mod to deps
                },
                onDelete = { toDelete = mod },
                onUpdate = { vm.update(mod) },
                onVersions = if (mod.source != null && mod.projectId != null && !mod.fromServer) ({ vm.openVersions(mod) }) else null,
                onOpen = mod.pageUrl?.let { url -> { openUrl(url) } },
            )
        }
    }
    }
    toDelete?.let { mod ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar ${mod.name}?") },
            text = {
                val deps = remember(mod) { vm.dependentsOf(mod) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(mod.fileName)
                    if (deps.isNotEmpty()) Text("⚠ Lo necesita${if (deps.size > 1) "n" else ""}: ${deps.joinToString { it.name }}. " +
                        "Sin él, el juego no va a cargar. Después usa «Reparar».", color = Block.Gold)
                }
            },
            confirmButton = { BlockButton(onClick = { vm.deleteMod(mod); toDelete = null }, style = BlockStyle.Redstone) { ButtonLabel("Borrar") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { ButtonLabel("Cancelar") } },
        )
    }
    toDisable?.let { (mod, deps) ->
        AlertDialog(
            onDismissRequest = { toDisable = null },
            title = { Text("${mod.name} es necesario") },
            text = {
                Text("Lo necesita${if (deps.size > 1) "n" else ""}: ${deps.joinToString { it.name }}.\n\n" +
                    "Si desactivas solo ${mod.name}, el juego no va a cargar.")
            },
            confirmButton = {
                BlockButton(onClick = { vm.disableWithDependents(mod); toDisable = null }, style = BlockStyle.Redstone) {
                    ButtonLabel("Desactivar ${if (deps.size > 1) "todos" else "ambos"}")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.toggleMod(mod); toDisable = null }) { ButtonLabel("Solo este") }
                    TextButton(onClick = { toDisable = null }) { ButtonLabel("Cancelar") }
                }
            },
        )
    }
    state.updateConfirm?.let { c -> UpdateConfirmDialog(c, vm) }
    if (state.singlePlayerOpen) SinglePlayerDialog(state, vm)
    if (state.liteModsOpen) LiteModsDialog(state, vm)
    state.restorePreview?.let { (point, plan) ->
        AlertDialog(
            onDismissRequest = vm::closeRestore,
            title = { Text("¿Volver a como estaba?") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Deja los mods como estaban antes de «${point.label}» (${ago(point.created)}).")
                    if (plan.isEmpty) Text("No hay diferencias con ese momento: solo se descarta el punto.", color = Block.TextDim)
                    plan.copyBack.forEach { Text("• Recupera $it", style = MaterialTheme.typography.bodySmall, color = Block.Xp) }
                    plan.rename.forEach { (_, to) ->
                        Text("• ${if (to.endsWith(".disabled")) "Desactiva" else "Activa"} ${to.removeSuffix(".disabled")}",
                            style = MaterialTheme.typography.bodySmall, color = Block.Text)
                    }
                    plan.delete.forEach { Text("• Quita $it", style = MaterialTheme.typography.bodySmall, color = Block.Redstone) }
                    plan.lost.forEach { Text("• No hay copia de $it", style = MaterialTheme.typography.bodySmall, color = Block.Gold) }
                    val more = state.restorePoints.size - 1
                    if (more > 0) Text("Después puedes seguir volviendo atrás ($more punto${if (more != 1) "s" else ""} más).",
                        style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                }
            },
            confirmButton = { BlockButton(onClick = vm::restoreLast) { ButtonLabel("Volver") } },
            dismissButton = { TextButton(onClick = vm::closeRestore) { ButtonLabel("Cancelar") } },
        )
    }
    state.versionsFor?.let { mod -> VersionsDialog(mod, state, vm) }
    if (state.repairOpen) RepairDialog(state, vm)
    if (state.logOpen) GameLogDialog(state, vm)
}

/** Compact, collapsible tip on server installations: create a single-player profile, or stop showing it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SinglePlayerTip(state: UiState, vm: MainViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    BlockCard(Modifier.fillMaxWidth(), face = Block.StoneDark) {
        Column(Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = if (open) 10.dp else 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { open = !open }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, null, Modifier.size(18.dp), tint = Block.Diamond)
                    Spacer(Modifier.width(6.dp))
                    Text("¿Jugar solo con otros mods?", style = MaterialTheme.typography.bodyMedium, color = Block.Diamond,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        if (open) "Ocultar" else "Ver más", tint = Block.Diamond)
                }
                IconButton(onClick = vm::dismissSinglePlayerTip) { Icon(Icons.Default.Close, "No mostrar más", tint = Block.TextDim) }
            }
            if (open) {
                val names = state.serverPacks.map { ServerPacks.serverName(it.name) }
                Text("Este es el perfil del servidor" + (if (names.isNotEmpty()) " (${names.joinToString()})" else "") +
                    ". AutoModpack y los mods del servidor no se tocan. Para jugar solo con otros mods sin romper la conexión, crea un perfil aparte.",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim, modifier = Modifier.padding(end = 8.dp))
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    BlockButton(onClick = vm::openSinglePlayer, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        ButtonLabel("Crear perfil para un jugador")
                    }
                    TextButton(onClick = vm::dismissSinglePlayerTip) { ButtonLabel("No mostrar más") }
                }
            }
        }
    }
}

@Composable
private fun SinglePlayerDialog(state: UiState, vm: MainViewModel) {
    var name by rememberSaveable { mutableStateOf("Un jugador") }
    var mods by rememberSaveable { mutableStateOf(true) }
    var pack by rememberSaveable { mutableStateOf(state.serverPacks.isNotEmpty()) }
    var worlds by rememberSaveable { mutableStateOf(false) }
    val busy = state.singlePlayerBusy
    AlertDialog(
        onDismissRequest = { if (busy == null) vm.closeSinglePlayer() },
        title = { Text("Perfil para un jugador") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Crea otro perfil en PojavLauncher, con su propia carpeta, para instalar mods de un jugador sin tocar el del servidor. " +
                    "Antes se guarda una copia de launcher_profiles.json.", style = MaterialTheme.typography.bodySmall)
                Text("Cierra PojavLauncher del todo antes (quítalo de recientes), o puede volver a escribir sus perfiles encima.",
                    style = MaterialTheme.typography.bodySmall, color = Block.Gold)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true,
                    enabled = busy == null, modifier = Modifier.fillMaxWidth())
                CheckRow("Copiar mis mods (sin AutoModpack)", mods, busy == null) { mods = it }
                if (state.serverPacks.isNotEmpty()) CheckRow("Copiar también los mods del servidor (${state.serverPackFiles.size})", pack, busy == null) { pack = it }
                CheckRow("Copiar mis mundos", worlds, busy == null) { worlds = it }
                busy?.let { XpBar(); Text(it, style = MaterialTheme.typography.bodySmall, color = Block.Xp) }
            }
        },
        confirmButton = {
            if (busy == null) BlockButton(onClick = { vm.createSinglePlayer(name, mods, pack, worlds) }, enabled = name.isNotBlank()) { ButtonLabel("Crear") }
        },
        dismissButton = { if (busy == null) TextButton(onClick = vm::closeSinglePlayer) { ButtonLabel("Cancelar") } },
    )
}

@Composable
private fun CheckRow(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun UpdateConfirmDialog(c: UpdateConfirm, vm: MainViewModel) {
    val single = c.pairs.size == 1
    AlertDialog(
        onDismissRequest = vm::cancelUpdates,
        title = { Text(if (c.risks.isNotEmpty()) "Ojo con tus mundos" else "¿Saltar a ${c.pairs[0].second.versionName}?") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.major) {
                    val (m, f) = c.pairs[0]
                    Text("Es una versión mayor de ${m.name} (${m.version ?: "?"} → ${f.versionName}). " +
                        "Los addons hechos para la versión anterior pueden dejar de funcionar.")
                }
                if (c.risks.isNotEmpty()) {
                    Text("Estos mundos se guardaron con otra versión y pueden no abrir (o perder bloques):")
                    c.risks.forEach { Text("• ${it.text}", style = MaterialTheme.typography.bodySmall, color = Block.Redstone) }
                }
                Text("Si sigues, respalda antes esos mundos (pestaña Mundos). Si algo sale mal, usa «Volver a como estaba».",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                BlockButton(onClick = { vm.confirmUpdates(false) }, style = BlockStyle.Redstone) {
                    ButtonLabel(if (single) "Cambiar igual" else "Actualizar todos igual")
                }
                val safe = c.safe.size
                if (!single && safe > 0) TextButton(onClick = { vm.confirmUpdates(true) }) { ButtonLabel("Solo los seguros ($safe)") }
                TextButton(onClick = vm::cancelUpdates) { ButtonLabel("Cancelar") }
            }
        },
    )
}

@Composable
private fun WorldsTab(state: UiState, vm: MainViewModel) {
    if (state.newWorld != null) { CreateWorldScreen(state, vm); return }
    var confirmOld by remember { mutableStateOf<WorldInfo?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.worldBusy?.let { b -> item { XpBar(); Text(b, style = MaterialTheme.typography.bodySmall, color = Block.Xp) } }
        val worlds = state.worlds
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when {
                    worlds == null -> "Leyendo mundos…"
                    worlds.none { !it.isBackup } -> "Sin mundos guardados"
                    else -> worlds.count { !it.isBackup }.let { n -> if (n == 1) "1 mundo" else "$n mundos" }
                }, style = MaterialTheme.typography.bodyMedium, color = Block.TextDim, modifier = Modifier.weight(1f))
                BlockButton(onClick = vm::openCreateWorld, enabled = state.worldBusy == null,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { ButtonLabel("+ Crear mundo") }
            }
        }
        if (worlds == null) item { XpBar() }
        val saves = worlds.orEmpty().filter { !it.isBackup }
        val backups = worlds.orEmpty().filter { it.isBackup }
        items(saves, key = { "w:" + it.dirName }) { w -> WorldCard(w, state, vm, onRestoreOld = { confirmOld = w }) }
        if (backups.isNotEmpty()) {
            item { Text("Respaldos", style = MaterialTheme.typography.titleMedium, color = Block.Text, modifier = Modifier.padding(top = 8.dp)) }
            items(backups, key = { "b:" + it.dirName }) { b ->
                BlockCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.dirName, color = Block.Text, style = MaterialTheme.typography.bodyMedium)
                            Text(b.levelName, color = Block.TextDim, style = MaterialTheme.typography.bodySmall)
                        }
                        BlockButton(onClick = { vm.restoreBackup(b) }, style = BlockStyle.Stone, enabled = state.worldBusy == null,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { ButtonLabel("Restaurar") }
                    }
                }
            }
        }
    }
    confirmOld?.let { w ->
        AlertDialog(
            onDismissRequest = { confirmOld = null },
            title = { Text("¿Usar el level.dat anterior?") },
            text = { Text("Minecraft guarda una copia del archivo principal del mundo de la vez anterior (level.dat_old). " +
                "Se pone en lugar del actual; el actual no se borra, queda como level.dat_dañado. Haz antes un respaldo.") },
            confirmButton = { BlockButton(onClick = { vm.restoreOldLevel(w); confirmOld = null }) { ButtonLabel("Usar el anterior") } },
            dismissButton = { TextButton(onClick = { confirmOld = null }) { ButtonLabel("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorldCard(w: WorldInfo, state: UiState, vm: MainViewModel, onRestoreOld: () -> Unit) {
    val diffs = remember(w, state.mods) { Worlds.diff(w, state.mods, state.mcVersion) }
    BlockCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(w.levelName, style = MaterialTheme.typography.titleMedium, color = Block.Text)
            Text("Jugado: " + java.text.SimpleDateFormat("dd-MM-yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(w.lastPlayed)) +
                " · carpeta ${w.dirName}", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            if (!w.levelOk) Text(
                if (w.oldOk) "⚠ Su level.dat está dañado, pero hay una copia anterior que sí se lee." else "⚠ Su level.dat está dañado y no hay copia anterior legible.",
                color = Block.Redstone, style = MaterialTheme.typography.bodySmall)
            if (w.mods.isEmpty()) Text("Este mundo no dice con qué mods se guardó (normal en Fabric o si aún no se abre).", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            else if (diffs.isEmpty()) Text("✔ Tus mods coinciden con los que usó este mundo.", style = MaterialTheme.typography.bodySmall, color = Block.Xp)
            else {
                Text("Se guardó con mods distintos a los que tienes ahora:", style = MaterialTheme.typography.bodySmall, color = Block.Gold)
                diffs.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                d.installed == null && d.mod != null -> "• ${d.modId}: se guardó con ${d.savedWith}, y lo tienes desactivado"
                                d.installed == null && ServerPacks.serverHas(state.serverPackFiles, d.modId) ->
                                    "• ${d.modId}: se guardó con ${d.savedWith}; está en los mods del servidor (AutoModpack), no en los tuyos"
                                d.installed == null -> "• ${d.modId}: se guardó con ${d.savedWith}, y no lo tienes"
                                else -> "• ${d.modId}: se guardó con ${d.savedWith}, tienes ${d.installed}" + if (d.major) " ⚠" else ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (d.major || d.installed == null) Block.Redstone else Block.TextDim, modifier = Modifier.weight(1f),
                        )
                        val m = d.mod
                        if (m != null && m.source != null && m.projectId != null && d.installed != null) {
                            TextButton(onClick = { vm.openVersions(m) }) { ButtonLabel("Cambiar") }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BlockButton(onClick = { vm.backupWorld(w) }, style = BlockStyle.Grass, enabled = state.worldBusy == null,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { ButtonLabel("Respaldar") }
                if (w.hasOld && w.oldOk) BlockButton(onClick = onRestoreOld, style = BlockStyle.Stone, enabled = state.worldBusy == null,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { ButtonLabel("Usar level.dat anterior") }
            }
        }
    }
}

@Composable
private fun VersionsDialog(mod: InstalledMod, state: UiState, vm: MainViewModel) {
    var pick by remember { mutableStateOf<com.pojavmods.manager.data.ModFile?>(null) }
    val current = mod.fileName.removeSuffix(".disabled")
    AlertDialog(
        onDismissRequest = vm::closeVersions,
        title = { Text("Versiones de ${mod.name}") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Para Minecraft ${state.mcVersion.ifBlank { "?" }} ${state.loader?.label ?: ""}. Toca una para instalarla en lugar de la actual.",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                when {
                    state.versionsError != null -> Text(state.versionsError, color = MaterialTheme.colorScheme.error)
                    state.versions == null -> XpBar()
                    state.versions.isEmpty() -> Text("No hay versiones para esta combinación.", color = Block.TextDim)
                    else -> state.versions.forEach { f ->
                        val installed = f.fileName == current
                        val major = Versions.isMajorJump(mod.version, f.versionName, state.mcVersion)
                        BlockCard(Modifier.fillMaxWidth().clickable(enabled = !installed) { pick = f }) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(f.versionName, color = if (installed) Block.Xp else Block.Text,
                                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(f.date.take(10) + if (major) " · otra versión mayor" else "", style = MaterialTheme.typography.bodySmall,
                                        color = if (major) Block.Gold else Block.TextDim)
                                }
                                if (installed) Tag("Instalada", Block.Grass)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = vm::closeVersions) { ButtonLabel("Cerrar") } },
    )
    pick?.let { f ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text("¿Instalar ${f.versionName}?") },
            text = { Text("Reemplaza a ${mod.fileName}. Si es otra versión mayor, haz antes una copia de tus mundos (carpeta saves).") },
            confirmButton = { BlockButton(onClick = { vm.chooseVersion(f); pick = null }) { ButtonLabel("Instalar") } },
            dismissButton = { TextButton(onClick = { pick = null }) { ButtonLabel("Cancelar") } },
        )
    }
}

@Composable
private fun GameLogDialog(state: UiState, vm: MainViewModel) {
    val r = state.logReport
    var showRaw by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::closeGameLog,
        title = { Text("Error del juego") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    state.logLoading -> { XpBar(); Text("Leyendo el log…", color = Block.Xp) }
                    r == null -> Text("No encontré logs del juego. Abre Minecraft en PojavLauncher una vez y vuelve aquí si falla.", color = Block.TextDim)
                    else -> {
                        val ago = (System.currentTimeMillis() - r.modified) / 60_000
                        Text("Del ${if (ago < 60) "hace $ago min" else if (ago < 1440) "hace ${ago / 60} h" else "hace ${ago / 1440} días"} · ${r.fileName}",
                            style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                        if (r.findings.isEmpty()) Text("No veo errores conocidos en el último log.", color = Block.Xp)
                        r.lag?.let { lag -> LagCard(lag, state) }
                        r.findings.forEach { f ->
                            BlockCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(f.title, style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Default), color = Block.Text)
                                    Text(f.detail, style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                                }
                            }
                        }
                        state.logLearned.forEach { (mod, dep) ->
                            Text("✎ Aprendido: «$mod» necesita «$dep». La próxima vez que instales o repares $mod, la app agrega $dep sola.",
                                style = MaterialTheme.typography.bodySmall, color = Block.Diamond)
                        }
                        TextButton(onClick = { showRaw = !showRaw }) { ButtonLabel(if (showRaw) "Ocultar detalle" else "Ver detalle técnico") }
                        if (showRaw) Text(r.excerpt, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                            color = Block.TextDim)
                    }
                }
            }
        },
        confirmButton = {
            if (r != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = vm::shareGameLog) { ButtonLabel("Compartir") }
                BlockButton(onClick = vm::repairFromLog) { ButtonLabel("Reparar") }
            }
        },
        dismissButton = { TextButton(onClick = vm::closeGameLog) { ButtonLabel("Cerrar") } },
    )
}

@Composable
private fun LagCard(lag: com.pojavmods.manager.data.LagReport, state: UiState) {
    val heavy = remember(state.mods) { com.pojavmods.manager.data.GameLogs.heaviest(state.mods) }
    BlockCard(Modifier.fillMaxWidth(), face = Block.DirtDark) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (lag.heavy) "El juego va muy lento" else "El juego va lento",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Default), color = Block.Gold)
            Text("${lag.count} avisos de «Can't keep up!»: llegó a ir %.1f s atrasado (%.0f s en total). ".format(lag.maxMs / 1000.0, lag.totalMs / 1000.0) +
                "El teléfono no alcanza a mover el mundo con estos mods: se traba, los mobs se congelan y puede cerrarse.",
                style = MaterialTheme.typography.bodySmall, color = Block.Text)
            Text("• Sube la RAM asignada en PojavLauncher (Ajustes → Memoria), sin pasar de la mitad de la RAM del teléfono.",
                style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            if (heavy.isNotEmpty()) Text("• O desactiva alguno de los más pesados: " +
                heavy.joinToString { "${it.name} (${formatSize(it.size)})" } + ".",
                style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
            Text("• Baja la distancia de renderizado en las opciones de video del juego.", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
        }
    }
}

@Composable
private fun RepairDialog(state: UiState, vm: MainViewModel) {
    val problems = state.repairProblems
    val working = state.repairStatus != null
    AlertDialog(
        onDismissRequest = { if (!working) vm.closeRepair() },
        title = { Text("Reparar") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!working && state.repairErrors.isNotEmpty()) {
                    Text("No se pudo:", color = MaterialTheme.colorScheme.error)
                    state.repairErrors.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Text("Puedes tocar «Reparar todo» otra vez para reintentar.", style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                }
                when {
                    working -> {
                        XpBar()
                        Text(state.repairStatus!!, style = MaterialTheme.typography.bodySmall, color = Block.Xp)
                    }
                    problems.isNullOrEmpty() -> Text(
                        if (state.repairFixed > 0) "✔ Listo: ${state.repairFixed} arreglo${if (state.repairFixed != 1) "s" else ""}. Los mods deberían cargar bien."
                        else "✔ Todo en orden: no encontré mods con problemas.",
                        color = Block.Xp,
                    )
                    else -> {
                        Text("Encontré ${problems.size} problema${if (problems.size != 1) "s" else ""}:", color = Block.TextDim)
                        problems.forEach { p ->
                            BlockCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(p.title, style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Default), color = Block.Text)
                                    Text(p.detail, style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                                    Text("→ ${p.fixLabel}", style = MaterialTheme.typography.bodySmall,
                                        color = if (p.fix == null) Block.Gold else Block.Xp)
                                }
                            }
                        }
                        Text("Lo que se desactiva no se borra: lo puedes volver a activar cuando quieras.",
                            style = MaterialTheme.typography.bodySmall, color = Block.TextDim)
                    }
                }
            }
        },
        confirmButton = {
            if (!working && !problems.isNullOrEmpty() && problems.any { it.fix != null }) {
                BlockButton(onClick = vm::applyRepair) { ButtonLabel("Reparar todo") }
            }
        },
        dismissButton = { if (!working) TextButton(onClick = vm::closeRepair) { ButtonLabel("Cerrar") } },
    )
}

@Composable
private fun InstalledModCard(
    mod: InstalledMod,
    busy: String?,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: () -> Unit,
    onOpen: (() -> Unit)?,
    onVersions: (() -> Unit)? = null,
) {
    BlockCard(Modifier.fillMaxWidth().alpha(if (mod.enabled) 1f else 0.6f)) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModIcon(mod.iconUrl)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(mod.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = Block.Text, modifier = if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (mod.fromServer) Tag("Del servidor", Block.Diamond)
                        else if (!mod.enabled) Tag("Desactivado", Block.Redstone) else SourceTag(mod.source)
                        Text(listOfNotNull(mod.version, formatSize(mod.size)).joinToString(" · ") + if (onVersions != null) " ▾" else "",
                            style = MaterialTheme.typography.bodySmall, color = if (onVersions != null) Block.Diamond else Block.TextDim,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = if (onVersions != null && busy == null && !mod.fromServer) Modifier.clickable(onClick = onVersions) else Modifier)
                    }
                }
                Switch(checked = mod.enabled, onCheckedChange = { onToggle() }, enabled = busy == null && !mod.fromServer,
                    colors = SwitchDefaults.colors(checkedTrackColor = Block.Grass, checkedThumbColor = Color.White,
                        uncheckedTrackColor = Block.StoneDark, uncheckedThumbColor = Block.TextDim, uncheckedBorderColor = Color.Black))
                IconButton(onClick = onDelete, enabled = busy == null && !mod.fromServer) { Icon(Icons.Default.Delete, "Borrar", tint = Block.Redstone) }
            }
            when {
                busy != null -> Column(Modifier.padding(top = 8.dp, end = 8.dp)) {
                    XpBar()
                    Text(busy, style = MaterialTheme.typography.bodySmall, color = Block.Xp)
                }
                mod.fromServer -> Text("Lo maneja el servidor (AutoModpack): la app no lo actualiza ni lo cambia.",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                mod.update != null -> Row(Modifier.padding(top = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (mod.majorUpdate) "⚠ Salto grande a ${mod.update.versionName}: puede romper addons y mundos" else "★ Nueva: ${mod.update.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (mod.majorUpdate) Block.Redstone else Block.Gold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    BlockButton(onClick = onUpdate, style = if (mod.majorUpdate) BlockStyle.Stone else BlockStyle.Gold, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        Icon(Icons.Default.SystemUpdateAlt, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        ButtonLabel("Actualizar")
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceTag(source: Source?) = when (source) {
    Source.MODRINTH -> Tag("Modrinth", Block.Grass)
    Source.CURSEFORGE -> Tag("CurseForge", Color(0xFFF16436))
    Source.OWN -> Tag("Mis mods", Block.Diamond)
    null -> Tag("Local", Block.StoneLight)
}

@Composable
private fun ModIcon(url: String?) {
    Box(
        Modifier.size(48.dp).border(2.dp, Color.Black, RectangleShape).background(Block.StoneDark).padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) AsyncImage(model = url, contentDescription = null, modifier = Modifier.fillMaxSize(),
            filterQuality = FilterQuality.None)
        else Icon(Icons.Default.Extension, null, tint = Block.TextDim)
    }
}

@Composable
private fun SearchTab(state: UiState, vm: MainViewModel, openUrl: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(listState, state.results.size) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (state.results.isNotEmpty() && last >= state.results.size - 4) vm.search(false) }
    }
    val jarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), vm::importJars)
    val importing = state.busy[IMPORT_KEY]
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Any type: many file managers don't report .jar as application/java-archive and would grey it out.
            BlockButton(onClick = { jarPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(),
                style = BlockStyle.Stone, enabled = state.busy.isEmpty() && !state.scanning) {
                Icon(Icons.Default.Folder, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                ButtonLabel("Cargar mis mods (.jar)")
            }
            importing?.let { XpBar(); Text(it, style = MaterialTheme.typography.bodySmall, color = Block.Xp) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Source.entries.forEach { s ->
                BlockButton(onClick = { vm.setSource(s) }, modifier = Modifier.weight(1f),
                    style = if (state.source == s) BlockStyle.Grass else BlockStyle.Stone,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)) {
                    Text(s.label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            placeholder = { Text("Buscar mods (vacío = más populares)") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.search(true) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        state.searchError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.results, key = { it.key }) { hit ->
                ModHitCard(
                    hit = hit,
                    installed = state.isInstalled(hit),
                    progress = state.busy[hit.key],
                    onInstall = { vm.install(hit) },
                    onOpen = { openUrl(hit.pageUrl) },
                )
            }
            if (state.searching) item { XpBar(Modifier.padding(vertical = 8.dp)) }
            if (!state.searching && state.results.isEmpty() && state.searchError == null) item {
                Text("Sin resultados para esta versión y loader.", color = Block.TextDim, modifier = Modifier.padding(8.dp))
            }
        }
    }
    state.installConfirm?.let { InstallConfirmDialog(it, state, vm) }
    if (state.singlePlayerOpen) SinglePlayerDialog(state, vm)
}

@Composable
private fun InstallConfirmDialog(hit: ModHit, state: UiState, vm: MainViewModel) {
    val names = state.serverPacks.map { ServerPacks.serverName(it.name) }.ifEmpty { listOf("el servidor") }
    AlertDialog(
        onDismissRequest = vm::cancelInstall,
        title = { Text("¿Instalar ${hit.title} en el perfil del servidor?") },
        text = {
            Text("Este perfil es para jugar en ${names.joinToString()}, y el servidor no tiene ${hit.title}. " +
                "Con un mod que el servidor no tiene, puede no dejarte entrar (o AutoModpack lo quita).\n\n" +
                "Para jugar solo con ${hit.title}, mejor crea un perfil para un jugador.")
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                BlockButton(onClick = vm::openSinglePlayer) { ButtonLabel("Crear perfil para un jugador") }
                TextButton(onClick = vm::confirmInstall) { ButtonLabel("Instalar igual aquí") }
                TextButton(onClick = vm::cancelInstall) { ButtonLabel("Cancelar") }
            }
        },
    )
}

@Composable
private fun ModHitCard(hit: ModHit, installed: Boolean, progress: String?, onInstall: () -> Unit, onOpen: () -> Unit) {
    BlockCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            ModIcon(hit.iconUrl)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(hit.title, style = MaterialTheme.typography.titleMedium, color = Block.Text, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onOpen))
                Text(if (hit.source == Source.OWN) hit.author else "${hit.author} · ⬇ ${formatCount(hit.downloads)}",
                    style = MaterialTheme.typography.bodySmall, color = Block.TextDim, maxLines = 1)
                Text(hit.description, style = MaterialTheme.typography.bodyMedium, color = Block.Text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                when {
                    progress != null -> Column {
                        XpBar()
                        Text(progress, style = MaterialTheme.typography.bodySmall, color = Block.Xp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    installed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = Block.Diamond)
                        Spacer(Modifier.width(6.dp))
                        Text("Instalado", style = MaterialTheme.typography.labelLarge, color = Block.Diamond)
                    }
                    else -> BlockButton(onClick = onInstall, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                        Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        ButtonLabel("Instalar")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    state: UiState,
    onDismiss: () -> Unit,
    onSaveKey: (String) -> Unit,
    onChangeFolder: () -> Unit,
    onCheckUpdate: () -> Unit,
    onSinglePlayerTip: (Boolean) -> Unit,
    openUrl: (String) -> Unit,
) {
    var key by remember { mutableStateOf(state.curseForgeKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Block.Stone,
        shape = RectangleShape,
        title = { Text("Ajustes", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Carpeta: ${state.folderName ?: "sin elegir"}", style = MaterialTheme.typography.bodyMedium)
                BlockButton(onClick = onChangeFolder, style = BlockStyle.Stone) { ButtonLabel("Cambiar carpeta") }
                Text("API key de CurseForge", fontWeight = FontWeight.SemiBold)
                Text("Sirve para buscar en CurseForge y reconocer y actualizar los mods que vienen de ahí. Es gratis: créala en la consola de CurseForge para desarrolladores. Se guarda solo en este teléfono.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { openUrl("https://console.curseforge.com/") }) { ButtonLabel("Abrir console.curseforge.com") }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Perfiles de servidor", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sugerir crear un perfil para un jugador", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = !state.singlePlayerTipHidden, onCheckedChange = onSinglePlayerTip)
                }
                Text("App", fontWeight = FontWeight.SemiBold)
                Text("Versión ${com.pojavmods.manager.data.AppUpdater.currentVersion}", style = MaterialTheme.typography.bodySmall)
                BlockButton(onClick = onCheckUpdate, style = BlockStyle.Stone) { ButtonLabel("Buscar actualizaciones") }
            }
        },
        confirmButton = { BlockButton(onClick = { onSaveKey(key); onDismiss() }) { ButtonLabel("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { ButtonLabel("Cerrar") } },
    )
}

private fun ago(t: Long): String {
    val min = (System.currentTimeMillis() - t) / 60_000
    return when {
        min < 1 -> "recién"
        min < 60 -> "hace $min min"
        min < 1440 -> "hace ${min / 60} h"
        else -> "hace ${min / 1440} días"
    }
}

private fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1f M".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1f k".format(n / 1_000.0)
    else -> n.toString()
}

private fun formatSize(b: Long): String = when {
    b >= 1_048_576 -> "%.1f MB".format(b / 1_048_576.0)
    else -> "%.0f KB".format(b / 1024.0)
}
