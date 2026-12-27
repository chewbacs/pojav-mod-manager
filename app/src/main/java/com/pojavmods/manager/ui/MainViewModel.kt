package com.pojavmods.manager.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pojavmods.manager.data.AppUpdater
import com.pojavmods.manager.data.CurseForgeApi
import com.pojavmods.manager.data.GameFolder
import com.pojavmods.manager.data.HttpException
import com.pojavmods.manager.data.InstalledMod
import com.pojavmods.manager.data.Installation
import com.pojavmods.manager.data.Installer
import com.pojavmods.manager.data.Loader
import com.pojavmods.manager.data.ManualDownloadException
import com.pojavmods.manager.data.ModHit
import com.pojavmods.manager.data.ModScanner
import com.pojavmods.manager.data.ModrinthApi
import com.pojavmods.manager.data.OwnMods
import com.pojavmods.manager.data.Prefs
import com.pojavmods.manager.data.ProfileInfo
import com.pojavmods.manager.data.Problem
import com.pojavmods.manager.data.Repair
import com.pojavmods.manager.data.GameLogs
import com.pojavmods.manager.data.WorldInfo
import com.pojavmods.manager.data.NewWorld
import com.pojavmods.manager.data.WorldTemplate
import com.pojavmods.manager.data.WorldMaker
import com.pojavmods.manager.data.Worlds
import com.pojavmods.manager.data.LogReport
import com.pojavmods.manager.data.Source
import com.pojavmods.manager.data.RestorePlan
import com.pojavmods.manager.data.RestorePoint
import com.pojavmods.manager.data.Snapshots
import com.pojavmods.manager.data.WorldGuard
import com.pojavmods.manager.data.WorldRisk
import com.pojavmods.manager.data.ModFile
import com.pojavmods.manager.data.ServerPack
import com.pojavmods.manager.data.ServerPacks
import com.pojavmods.manager.data.LiteMode
import com.pojavmods.manager.data.LiteState
import com.pojavmods.manager.data.LiteTexturesWorker
import com.pojavmods.manager.data.PerfMod
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class UiState(
    val folderName: String? = null,
    val folderError: String? = null,
    val installations: List<Installation> = emptyList(),
    val loadingInstallations: Boolean = false,
    // Selected installation (null = list screen)
    val current: Installation? = null,
    val profile: ProfileInfo? = null,
    val mcVersion: String = "",
    val loader: Loader? = null,
    val mods: List<InstalledMod> = emptyList(),
    val scanning: Boolean = false,
    val scanStatus: String? = null,
    val scanWarning: String? = null,
    val busy: Map<String, String> = emptyMap(),
    // Search
    val source: Source = Source.MODRINTH,
    val curseForgeKey: String = "",
    val query: String = "",
    val results: List<ModHit> = emptyList(),
    val searching: Boolean = false,
    val endReached: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
    val manualUrl: String? = null,
    // Self-update
    val appUpdate: AppUpdater.Release? = null,
    val appUpdateProgress: Float? = null,
    // Repair
    val repairOpen: Boolean = false,
    val repairStatus: String? = null,
    val repairProblems: List<Problem>? = null,
    val repairFixed: Int = 0,
    val repairErrors: List<String> = emptyList(),
    // Game log
    val logOpen: Boolean = false,
    val logLoading: Boolean = false,
    val logReport: LogReport? = null,
    /** Undeclared dependencies the log revealed, now remembered: mod id → dependency id. */
    val logLearned: List<Pair<String, String>> = emptyList(),
    // Version picker
    val versionsFor: InstalledMod? = null,
    val versions: List<com.pojavmods.manager.data.ModFile>? = null,
    val versionsError: String? = null,
    // Worlds
    val worlds: List<WorldInfo>? = null,
    val worldBusy: String? = null,
    /** The «Crear mundo» form while it is open. */
    val newWorld: NewWorld? = null,
    // Restore points ("Volver a como estaba")
    val restorePoints: List<RestorePoint> = emptyList(),
    val restorePreview: Pair<RestorePoint, RestorePlan>? = null,
    val restoreBusy: String? = null,
    // Updates waiting for the person to accept a risk (a world saved with another version, a major jump)
    val updateConfirm: UpdateConfirm? = null,
    // Server (AutoModpack) installations
    val serverPacks: List<ServerPack> = emptyList(),
    /** A mod the server doesn't have, waiting for confirmation before going into the server's profile. */
    val installConfirm: ModHit? = null,
    val singlePlayerOpen: Boolean = false,
    val singlePlayerBusy: String? = null,
    /** «No mostrar más» on the single-player tip. */
    val singlePlayerTipHidden: Boolean = false,
    val singlePlayerCreatedFor: Set<String> = emptySet(),
    // Light mode («Modo liviano») of the current installation
    val lite: LiteState? = null,
    val liteBusy: String? = null,
    val liteProgress: Float? = null,
    /** The textures job is running for this installation (key). */
    val liteWorkFor: String? = null,
    val liteModsOpen: Boolean = false,
) {
    val liteTexturesRunning: Boolean get() = liteWorkFor != null && liteWorkFor == current?.key

    /** The current server installation already has a single-player profile next to it (made by this app: key «pojavmods-…»). */
    val singlePlayerExists: Boolean get() = current?.key in singlePlayerCreatedFor ||
        installations.any { i -> i.key != current?.key && i.profiles.any { it.key.startsWith("pojavmods-") } }

    val showSinglePlayerTip: Boolean get() = current?.server == true && !singlePlayerTipHidden && !singlePlayerExists

    val serverPackFiles: List<String> get() = serverPacks.flatMap { it.files }

    val presentKeys: Set<String> get() = mods.mapNotNull { it.key }.toSet()

    /** Installed mod names, normalized, to recognize the same mod across Modrinth and CurseForge. */
    val presentNames: Set<String> get() = mods.map { normalizeName(it.name) }.toSet()

    fun isInstalled(hit: ModHit): Boolean = hit.key in presentKeys || normalizeName(hit.title) in presentNames
    /** Safe updates, for «Actualizar todo»: major-version jumps are left for the person to decide one by one. */
    val updatable: List<InstalledMod> get() = mods.filter { it.update != null && !it.majorUpdate && !it.fromServer }
}

data class UpdateConfirm(
    val pairs: List<Pair<InstalledMod, ModFile>>,
    val label: String,
    val risks: List<WorldRisk>,
    /** A single mod jumping to another major version (no world involved, or on top of the risks). */
    val major: Boolean,
) {
    val safe: List<Pair<InstalledMod, ModFile>> get() = pairs.filter { p -> risks.none { it.mod.fileName == p.first.fileName } }
}

/** Key in [UiState.busy] while the person's own jars are being copied. */
const val IMPORT_KEY = "import"

fun normalizeName(name: String): String =
    name.lowercase().replace(Regex("""\(.*?\)|\[.*?]"""), "").replace(Regex("[^a-z0-9]"), "")

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private var folder: GameFolder? = null
    private var searchJob: Job? = null
    private var scanJob: Job? = null
    /** One change to a mods folder at a time, so each restore point sees the state before its own change. */
    private val modsLock = Mutex()

    private val _state = MutableStateFlow(UiState(source = prefs.source, curseForgeKey = prefs.curseForgeKey,
        singlePlayerTipHidden = prefs.singlePlayerTipHidden, singlePlayerCreatedFor = prefs.singlePlayerCreatedFor))
    val state: StateFlow<UiState> = _state

    init {
        prefs.treeUri?.let { uri ->
            val granted = app.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
            if (granted) openFolder(uri) else prefs.treeUri = null
        }
        checkAppUpdate(silent = true)
        watchLiteWork()
    }

    // ---- Self-update ------------------------------------------------------------------------

    fun checkAppUpdate(silent: Boolean) {
        if (!AppUpdater.enabled) {
            if (!silent) _state.update { it.copy(message = "Esta versión no tiene configurado dónde buscar actualizaciones.") }
            return
        }
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { AppUpdater.check() }
                prefs.lastUpdateCheck = System.currentTimeMillis()
                _state.update { it.copy(appUpdate = r, message = if (r == null && !silent) "Ya tienes la última versión (${AppUpdater.currentVersion})." else it.message) }
            } catch (e: Exception) {
                if (!silent) _state.update { it.copy(message = "No se pudo revisar actualizaciones: ${friendly(e)}") }
            }
        }
    }

    /** Called when the app comes back to the foreground: re-check if the last check is old. */
    fun onResume() {
        if (System.currentTimeMillis() - prefs.lastUpdateCheck > 6 * 60 * 60 * 1000L) checkAppUpdate(silent = true)
    }

    fun dismissAppUpdate() = _state.update { it.copy(appUpdate = null, appUpdateProgress = null) }

    fun installAppUpdate() {
        val r = _state.value.appUpdate ?: return
        if (_state.value.appUpdateProgress != null) return
        _state.update { it.copy(appUpdateProgress = 0f) }
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val apk = withContext(Dispatchers.IO) {
                    AppUpdater.download(app, r) { p -> _state.update { it.copy(appUpdateProgress = p) } }
                }
                if (!AppUpdater.install(app, apk)) {
                    _state.update { it.copy(message = "Permite «Instalar apps desconocidas» para esta app y toca Actualizar otra vez.") }
                }
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo descargar la actualización: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(appUpdateProgress = null) }
            }
        }
    }

    // ---- Folder & installations -------------------------------------------------------------

    fun onFolderPicked(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        getApplication<Application>().contentResolver.takePersistableUriPermission(uri, flags)
        prefs.treeUri = uri
        _state.update { it.copy(current = null) }
        openFolder(uri)
    }

    private fun openFolder(uri: Uri) = viewModelScope.launch {
        try {
            val f = withContext(Dispatchers.IO) { GameFolder(getApplication(), uri) }
            folder = f
            _state.update { it.copy(folderName = f.displayName, folderError = null) }
            refreshInstallations()
        } catch (e: Exception) {
            _state.update { it.copy(folderError = e.message ?: "No se pudo abrir la carpeta") }
        }
    }

    fun refreshInstallations() {
        val f = folder ?: return
        _state.update { it.copy(loadingInstallations = true) }
        viewModelScope.launch {
            val list = runCatching { withContext(Dispatchers.IO) { f.detectInstallations() } }
                .onFailure { e -> _state.update { it.copy(message = friendly(e)) } }
                .getOrDefault(emptyList())
            _state.update { it.copy(installations = list, loadingInstallations = false) }
        }
    }

    fun openInstallation(inst: Installation) {
        val (mcOverride, loaderOverride) = prefs.override(inst.path)
        val profile = inst.mainProfile
        _state.update {
            it.copy(
                current = inst, profile = profile,
                mcVersion = mcOverride ?: profile?.mcVersion ?: "",
                loader = loaderOverride ?: profile?.loader,
                mods = emptyList(), results = emptyList(), query = "", scanWarning = null, restorePoints = emptyList(), serverPacks = emptyList(),
                lite = null, liteModsOpen = false,
            )
        }
        scan()
        reloadLite()
    }

    fun closeInstallation() {
        scanJob?.cancel()
        searchJob?.cancel()
        _state.update { it.copy(current = null, mods = emptyList(), results = emptyList(), scanning = false, newWorld = null) }
        refreshInstallations()
    }

    fun selectProfile(p: ProfileInfo) {
        _state.update { it.copy(profile = p, mcVersion = p.mcVersion ?: it.mcVersion, loader = p.loader ?: it.loader) }
        saveOverride()
        scan()
    }

    fun setMcVersion(v: String) = _state.update { it.copy(mcVersion = v.trim()) }

    fun applyFilters() {
        saveOverride()
        scan()
        search(reset = true)
    }

    fun setLoader(l: Loader?) {
        _state.update { it.copy(loader = l) }
        applyFilters()
    }

    private fun saveOverride() {
        val s = _state.value
        s.current?.let { prefs.setOverride(it.path, s.mcVersion.ifBlank { null }, s.loader) }
    }

    // ---- Installed mods ---------------------------------------------------------------------

    private fun cfApi(): CurseForgeApi? = _state.value.curseForgeKey.takeIf { it.isNotBlank() }?.let(::CurseForgeApi)

    fun scan(): Job? {
        val f = folder ?: return null
        val s = _state.value
        val inst = s.current ?: return null
        scanJob?.cancel()
        _state.update { it.copy(scanning = true, scanStatus = "Leyendo mods…") }
        scanJob = viewModelScope.launch {
            try {
                val (mods, warning) = withContext(Dispatchers.IO) {
                    ModScanner(f, prefs, cfApi()).scan(inst, s.mcVersion.ifBlank { null }, s.loader) { msg ->
                        _state.update { it.copy(scanStatus = msg) }
                    }
                }
                val (points, packs) = withContext(Dispatchers.IO) {
                    runCatching { Snapshots.list(f, inst.path) }.getOrDefault(emptyList()) to
                        runCatching { ServerPacks.list(f, inst.path) }.getOrDefault(emptyList())
                }
                val lite = withContext(Dispatchers.IO) { runCatching { LiteMode.state(f, inst.path) }.getOrNull() }
                _state.update { it.copy(mods = mods, scanWarning = warning, scanning = false, scanStatus = null,
                    restorePoints = points, serverPacks = packs, lite = lite) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false, scanStatus = null, scanWarning = friendly(e)) }
            }
        }
        return scanJob
    }

    // ---- Repair -----------------------------------------------------------------------------

    private var repairFromLog: Map<String, String> = emptyMap()

    fun startRepair(fromLog: Map<String, String> = emptyMap()) {
        if (_state.value.current == null) return
        repairFromLog = fromLog
        _state.update { it.copy(repairOpen = true, repairProblems = null, repairFixed = 0, repairErrors = emptyList(), repairStatus = "Revisando mods…") }
        viewModelScope.launch { runCheck() }
    }

    // ---- Worlds -------------------------------------------------------------------------------

    fun loadWorlds() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        _state.update { it.copy(worlds = null) }
        viewModelScope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Worlds.list(f, inst) } }
            _state.update { it.copy(worlds = r.getOrDefault(emptyList()),
                message = r.exceptionOrNull()?.let { e -> "No se pudieron leer los mundos: ${friendly(e)}" } ?: it.message) }
        }
    }

    private fun worldOp(label: String, op: suspend (GameFolder, Installation) -> String) {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        if (_state.value.worldBusy != null) return
        _state.update { it.copy(worldBusy = label) }
        viewModelScope.launch {
            try {
                val msg = withContext(Dispatchers.IO) { op(f, inst) }
                _state.update { it.copy(message = msg) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(worldBusy = null) }
                loadWorlds()
            }
        }
    }

    fun backupWorld(w: WorldInfo) = worldOp("Respaldando ${w.levelName}…") { f, inst ->
        val name = Worlds.backup(f, inst, w) { p -> _state.update { it.copy(worldBusy = "Respaldando ${w.levelName}: $p") } }
        "Respaldo listo: $name"
    }

    fun restoreBackup(w: WorldInfo) = worldOp("Restaurando ${w.dirName}…") { f, inst ->
        val name = Worlds.restoreBackup(f, inst, w) { p -> _state.update { it.copy(worldBusy = "Restaurando: $p") } }
        "Restaurado como «$name» en tu lista de mundos"
    }

    fun openCreateWorld() = _state.update { it.copy(newWorld = NewWorld("Mundo plano", WorldTemplate.CLASSIC)) }
    fun closeCreateWorld() = _state.update { it.copy(newWorld = null) }
    fun editNewWorld(change: (NewWorld) -> NewWorld) = _state.update { s -> s.copy(newWorld = s.newWorld?.let(change)) }

    /** Template change: takes its layers, biome and decorations, keeps the rest of what the person chose. */
    fun pickTemplate(t: WorldTemplate) = editNewWorld { w ->
        val oldDefault = w.template.label
        w.copy(template = t, layers = if (t == WorldTemplate.CUSTOM) w.layers else t.layers, biome = t.biome, features = t.features,
            name = if (w.name.isBlank() || w.name == oldDefault || w.name == "Mundo plano") t.label else w.name)
    }

    fun createWorld() {
        val raw = _state.value.newWorld ?: return
        val w = raw.copy(name = raw.name.trim(), layers = raw.layers.map { it.copy(block = WorldMaker.blockId(it.block)) })
        val base = Worlds.baseFor(_state.value.worlds.orEmpty(), _state.value.mcVersion.ifBlank { null })
        worldOp("Creando ${w.name}…") { f, inst ->
            val (dir, usedBase) = Worlds.create(f, inst, w, base)
            _state.update { it.copy(newWorld = null) }
            "Listo: «${w.name}» (carpeta $dir" + (if (base != null && !usedBase) ", con la base ${WorldMaker.TEMPLATE_VERSION} de la app" else "") +
                "). En Minecraft aparece en Un jugador."
        }
    }

    fun restoreOldLevel(w: WorldInfo) = worldOp("Recuperando ${w.levelName}…") { f, inst ->
        Worlds.restoreOldLevel(f, inst, w)
        "Listo: ${w.levelName} usa ahora su level.dat anterior (el dañado quedó como level.dat_dañado)"
    }

    // ---- Game log ---------------------------------------------------------------------------

    fun openGameLog() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        _state.update { it.copy(logOpen = true, logLoading = true, logReport = null) }
        viewModelScope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { GameLogs.latest(f, inst) } }
            val learned = r.getOrNull()?.let { rep -> com.pojavmods.manager.data.LearnedDeps.fromFindings(rep.findings) }.orEmpty()
            if (learned.isNotEmpty()) prefs.learnDeps(learned)
            _state.update { it.copy(logLoading = false, logReport = r.getOrNull(), logLearned = learned,
                message = r.exceptionOrNull()?.let { e -> "No se pudo leer el log: ${friendly(e)}" } ?: it.message) }
        }
    }

    fun closeGameLog() = _state.update { it.copy(logOpen = false, logReport = null) }

    /** Repairs using what the log said was missing, on top of the normal checks. */
    fun repairFromLog() {
        val r = _state.value.logReport ?: return
        val missing = r.findings.mapNotNull { f -> f.missingModId?.let { it to (f.requester ?: "") } }.toMap()
        closeGameLog()
        startRepair(missing)
    }

    fun shareGameLog() {
        val r = _state.value.logReport ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    java.io.File(app.cacheDir, "logs").apply { mkdirs() }.resolve("log-minecraft.txt").apply { writeText(r.text) }
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, "Log de Minecraft").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                app.startActivity(Intent.createChooser(send, "Compartir log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo compartir: ${friendly(e)}") }
            }
        }
    }

    private suspend fun runCheck() {
        val f = folder ?: return
        scanJob?.takeIf { it.isActive }?.join()
        val s = _state.value
        try {
            val problems = withContext(Dispatchers.IO) {
                Repair(f, prefs, cfApi()).check(s.mods, s.mcVersion.ifBlank { null }, s.loader, repairFromLog,
                    Repair.loaderVersion(s.profile?.versionId)) { msg ->
                    _state.update { it.copy(repairStatus = msg) }
                }
            }
            _state.update { it.copy(repairProblems = problems, repairStatus = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(repairOpen = false, repairStatus = null, message = "No se pudo revisar: ${friendly(e)}") }
        }
    }

    fun applyRepair() {
        val f = folder ?: return
        val s = _state.value
        val inst = s.current ?: return
        val problems = s.repairProblems ?: return
        _state.update { it.copy(repairStatus = "Reparando…", repairErrors = emptyList()) }
        viewModelScope.launch {
            val (ok, failed) = withContext(Dispatchers.IO) {
                try {
                    checkpoint(f, inst.path, "Reparar")
                } catch (e: Exception) {
                    return@withContext 0 to listOf("No se pudo guardar el punto para volver atrás: ${friendly(e)}")
                }
                Repair(f, prefs, cfApi()).apply(problems, inst.path, s.mcVersion.ifBlank { null }, s.loader, s.presentKeys) { msg ->
                    _state.update { it.copy(repairStatus = msg) }
                }
            }
            _state.update { it.copy(repairFixed = it.repairFixed + ok, repairStatus = "Revisando otra vez…") }
            scan()?.join()
            // A fix can uncover another problem (an enabled mod that needs something else): check again.
            runCheck()
            _state.update { it.copy(repairErrors = failed) }
        }
    }

    fun closeRepair() = _state.update { it.copy(repairOpen = false, repairProblems = null, repairStatus = null) }

    /** Enabled mods that stop loading without [mod]. */
    fun dependentsOf(mod: InstalledMod): List<InstalledMod> = Repair.dependentsOf(mod, _state.value.mods, _state.value.loader)

    /** Disables [mod] and the mods that need it, so the game still loads (one restore point for all). */
    fun disableWithDependents(mod: InstalledMod) {
        val all = (listOf(mod) + dependentsOf(mod)).filter { it.enabled }
        modifyMod(mod) { path ->
            checkpoint(folder!!, path, "Desactivar ${all.joinToString { it.name }}", kind = "toggle")
            for (m in all) {
                val newName = Repair.setEnabled(folder!!, prefs, path, m.fileName, false)
                _state.update { s -> s.copy(mods = s.mods.map { if (it.fileName == m.fileName) it.copy(fileName = newName, enabled = false) else it }) }
            }
        }
    }

    fun update(mod: InstalledMod) = mod.update?.let { guardedUpdates(listOf(mod to it), "Actualizar ${mod.name}", mod.majorUpdate) }
    fun updateAll() = _state.value.updatable.let { l -> guardedUpdates(l.map { it to it.update!! }, "Actualizar todo (${l.size} mods)", false) }

    /** Checks the worlds before changing mod versions; asks first when one could break. */
    private fun guardedUpdates(pairs: List<Pair<InstalledMod, ModFile>>, label: String, major: Boolean) {
        val f = folder ?: return
        val s = _state.value
        val inst = s.current ?: return
        if (pairs.isEmpty()) return
        _state.update { it.copy(busy = it.busy + pairs.associate { p -> p.first.fileName to "Revisando tus mundos…" }) }
        viewModelScope.launch {
            val worlds = withContext(Dispatchers.IO) { runCatching { Worlds.list(f, inst) }.getOrDefault(emptyList()) }
            val risks = WorldGuard.check(pairs, worlds, s.mcVersion.ifBlank { null })
            _state.update { it.copy(busy = it.busy - pairs.map { p -> p.first.fileName }.toSet()) }
            if (risks.isEmpty() && !major) runUpdates(pairs, label)
            else _state.update { it.copy(updateConfirm = UpdateConfirm(pairs, label, risks, major)) }
        }
    }

    fun cancelUpdates() = _state.update { it.copy(updateConfirm = null) }

    /** [onlySafe]: leave out the mods that put a world at risk. */
    fun confirmUpdates(onlySafe: Boolean) {
        val c = _state.value.updateConfirm ?: return
        _state.update { it.copy(updateConfirm = null) }
        val pairs = if (onlySafe) c.safe else c.pairs
        if (pairs.isNotEmpty()) runUpdates(pairs, c.label)
    }

    fun openVersions(mod: InstalledMod) {
        val source = mod.source
        val pid = mod.projectId
        if (source == null || pid == null) {
            _state.update { it.copy(message = "No sé de dónde viene ${mod.name}: no puedo listar sus versiones.") }
            return
        }
        val s = _state.value
        _state.update { it.copy(versionsFor = mod, versions = null, versionsError = null) }
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    when (source) {
                        Source.MODRINTH -> ModrinthApi.versions(pid, s.mcVersion.ifBlank { null }, s.loader)
                        Source.CURSEFORGE -> cfApi()?.versions(pid, s.mcVersion.ifBlank { null }, s.loader)
                            ?: error("Falta la API key de CurseForge (Ajustes)")
                        Source.OWN -> OwnMods.versions(pid, s.mcVersion.ifBlank { null }, s.loader)
                    }
                }
                _state.update { it.copy(versions = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(versionsError = friendly(e)) }
            }
        }
    }

    fun closeVersions() = _state.update { it.copy(versionsFor = null, versions = null, versionsError = null) }

    fun chooseVersion(file: com.pojavmods.manager.data.ModFile) {
        val mod = _state.value.versionsFor ?: return
        closeVersions()
        guardedUpdates(listOf(mod to file), "Cambiar ${mod.name} a ${file.versionName}", false)
    }

    private fun runUpdates(pairs: List<Pair<InstalledMod, com.pojavmods.manager.data.ModFile>>, label: String) {
        val mods = pairs.map { it.first }
        val f = folder ?: return
        val s = _state.value
        val inst = s.current ?: return
        if (mods.isEmpty()) return
        _state.update { it.copy(busy = it.busy + mods.associate { m -> m.fileName to "En cola…" }) }
        viewModelScope.launch {
            val failed = mutableListOf<String>()
            var manualUrl: String? = null
            var deps = 0
            var ok = 0
            try {
                withContext(Dispatchers.IO) {
                    checkpoint(f, inst.path, label, mods.map { it.fileName }) { msg ->
                        _state.update { it.copy(busy = it.busy + mods.associate { m -> m.fileName to msg }) }
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = it.busy - mods.map { m -> m.fileName }.toSet(),
                    message = "No actualicé nada: no se pudo guardar el punto para volver atrás (${friendly(e)})") }
                return@launch
            }
            for ((mod, file) in pairs) {
                try {
                    val r = withContext(Dispatchers.IO) {
                        Installer(f, prefs, cfApi()).replace(mod, file, inst.path, s.mcVersion.ifBlank { null }, s.loader, s.presentKeys) { msg ->
                            _state.update { it.copy(busy = it.busy + (mod.fileName to msg)) }
                        }
                    }
                    deps += r.installed.size - 1
                    ok++
                    if (r.warnings.isNotEmpty()) failed += r.warnings
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ManualDownloadException) {
                    failed += "${mod.name} (descarga manual)"
                    manualUrl = e.pageUrl
                } catch (e: Exception) {
                    failed += "${mod.name}: ${friendly(e)}"
                } finally {
                    _state.update { it.copy(busy = it.busy - mod.fileName) }
                }
            }
            val msg = buildString {
                append(if (mods.size == 1) "${mods[0].name}: " else "")
                append(if (ok > 0) "$ok actualizado${if (ok != 1) "s" else ""}" else "Nada actualizado")
                if (deps > 0) append(" (+$deps dependencia${if (deps != 1) "s" else ""})")
                if (failed.isNotEmpty()) append(". Problemas: " + failed.joinToString("; "))
            }
            _state.update { it.copy(message = msg, manualUrl = manualUrl) }
            scan()
        }
    }

    fun deleteMod(mod: InstalledMod) = modifyMod(mod) { path ->
        checkpoint(folder!!, path, "Borrar ${mod.name}", listOf(mod.fileName))
        val doc = folder!!.findMod(path, mod.fileName) ?: error("${mod.fileName} ya no está")
        if (!doc.delete()) error("No se pudo borrar ${mod.fileName}")
        prefs.forget(path, mod.fileName)
    }

    fun toggleMod(mod: InstalledMod) = modifyMod(mod) { path ->
        checkpoint(folder!!, path, "${if (mod.enabled) "Desactivar" else "Activar"} ${mod.name}", kind = "toggle")
        val newName = Repair.setEnabled(folder!!, prefs, path, mod.fileName, !mod.enabled)
        _state.update { s ->
            s.copy(mods = s.mods.map { if (it.fileName == mod.fileName) it.copy(fileName = newName, enabled = !mod.enabled) else it })
        }
    }

    private fun modifyMod(mod: InstalledMod, op: (List<String>) -> Unit) {
        val inst = _state.value.current ?: return
        viewModelScope.launch {
            try {
                modsLock.withLock { withContext(Dispatchers.IO) { op(inst.path) } }
                refreshRestorePoints()
                if (_state.value.mods.any { it.fileName == mod.fileName }) {
                    _state.update { s -> s.copy(mods = s.mods.filterNot { it.fileName == mod.fileName }) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(message = friendly(e)) }
            }
        }
    }

    // ---- Restore points ---------------------------------------------------------------------

    /** Saves a restore point before changing mods/; throws if it can't, so the change is not made. */
    private fun checkpoint(f: GameFolder, path: List<String>, label: String, willRemove: Collection<String> = emptyList(),
                           kind: String = "change", progress: (String) -> Unit = {}) {
        Snapshots.create(f, prefs, path, label, willRemove, kind, progress)
    }

    private fun refreshRestorePoints() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        viewModelScope.launch {
            val points = withContext(Dispatchers.IO) { runCatching { Snapshots.list(f, inst.path) }.getOrDefault(emptyList()) }
            if (_state.value.current?.path == inst.path) _state.update { it.copy(restorePoints = points) }
        }
    }

    /** Shows what «Volver a como estaba» will do with the newest point. */
    fun previewRestore() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        val point = _state.value.restorePoints.firstOrNull() ?: return
        viewModelScope.launch {
            try {
                val plan = withContext(Dispatchers.IO) { Snapshots.plan(f, inst.path, point) }
                _state.update { it.copy(restorePreview = point to plan) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo leer el punto de restauración: ${friendly(e)}") }
            }
        }
    }

    fun closeRestore() = _state.update { it.copy(restorePreview = null) }

    fun restoreLast() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        val (point, _) = _state.value.restorePreview ?: return
        _state.update { it.copy(restorePreview = null, restoreBusy = "Volviendo atrás…") }
        viewModelScope.launch {
            try {
                val plan = modsLock.withLock {
                    withContext(Dispatchers.IO) {
                        Snapshots.restore(f, prefs, inst.path, point) { msg -> _state.update { it.copy(restoreBusy = msg) } }
                    }
                }
                val n = plan.rename.size + plan.copyBack.size + plan.delete.size
                _state.update { it.copy(message = "Listo: mods como antes de «${point.label}» ($n cambio${if (n != 1) "s" else ""})" +
                    if (plan.lost.isNotEmpty()) ". No pude recuperar: ${plan.lost.joinToString()}" else "") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo volver atrás: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(restoreBusy = null) }
                scan()
            }
        }
    }


    // ---- Light mode («Modo liviano») ----------------------------------------------------------

    private var liteWatchedId: java.util.UUID? = null

    /** Follows the textures job (it survives the app being closed) and reports when it ends. */
    private fun watchLiteWork() = viewModelScope.launch {
        WorkManager.getInstance(getApplication()).getWorkInfosForUniqueWorkFlow(LiteTexturesWorker.WORK).collect { infos ->
            val info = infos.firstOrNull() ?: return@collect
            val key = info.tags.firstOrNull { it.startsWith(LiteTexturesWorker.TAG) }?.removePrefix(LiteTexturesWorker.TAG) ?: ""
            if (!info.state.isFinished) {
                liteWatchedId = info.id
                val msg = info.progress.getString(LiteTexturesWorker.KEY_MSG) ?: "Preparando texturas…"
                val frac = info.progress.getFloat(LiteTexturesWorker.KEY_FRAC, 0f)
                _state.update { it.copy(liteWorkFor = key, liteBusy = msg, liteProgress = frac) }
            } else if (info.id == liteWatchedId) {
                liteWatchedId = null
                val msg = info.outputData.getString(LiteTexturesWorker.KEY_MSG)
                    ?: if (info.state == WorkInfo.State.CANCELLED) "Se canceló la creación de texturas." else null
                _state.update { it.copy(liteWorkFor = null, liteBusy = null, liteProgress = null, message = msg ?: it.message) }
                reloadLite()
            }
        }
    }

    private fun reloadLite() {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        viewModelScope.launch {
            val lite = withContext(Dispatchers.IO) { runCatching { LiteMode.state(f, inst.path) }.getOrNull() }
            if (_state.value.current?.path == inst.path) _state.update { it.copy(lite = lite) }
        }
    }

    private val forgeLike: Boolean get() = _state.value.loader.let { it == Loader.FORGE || it == Loader.NEOFORGE || it == null }

    /** One light-mode change: restore point first, then [op] (returns the message to show). */
    private fun liteOp(label: String, rescan: Boolean = false, op: (GameFolder, Installation) -> String?) {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        if (_state.value.liteBusy != null) return
        _state.update { it.copy(liteBusy = label, liteProgress = null) }
        viewModelScope.launch {
            try {
                val msg = modsLock.withLock {
                    withContext(Dispatchers.IO) {
                        try {
                            checkpoint(f, inst.path, "Modo liviano: $label")
                        } catch (e: Exception) {
                            error("no se pudo guardar el punto para volver atrás (${friendly(e)})")
                        }
                        op(f, inst)
                    }
                }
                _state.update { it.copy(message = msg ?: it.message) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Modo liviano: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(liteBusy = if (it.liteTexturesRunning) it.liteBusy else null) }
                if (rescan) scan() else {
                    refreshRestorePoints()
                    reloadLite()
                }
            }
        }
    }

    fun liteSettings(on: Boolean) = liteOp(if (on) "ajustes rápidos" else "quitar ajustes rápidos") { f, inst ->
        if (on) {
            LiteMode.settingsOn(f, inst.path)
            "Ajustes rápidos puestos (distancia 6, gráficos rápidos, sin nubes, 30 FPS). Tu options.txt quedó respaldado."
        } else {
            LiteMode.settingsOff(f, inst.path)
            "Ajustes de video como estaban antes."
        }
    }

    fun liteTextures(on: Boolean) {
        val app = getApplication<Application>()
        val s = _state.value
        val inst = s.current ?: return
        if (!on) {
            if (s.liteTexturesRunning) LiteTexturesWorker.cancel(app)
            liteOp("quitar texturas livianas") { f, i ->
                LiteMode.texturesSwitch(f, i.path, false, forgeLike)
                "Texturas normales otra vez. El paquete queda guardado para activarlo rápido."
            }
            return
        }
        val mc = s.mcVersion.ifBlank { null }
        liteOp("texturas livianas") { f, i ->
            val (jars, vanilla) = LiteMode.sourceJars(f, i.path, mc)
            val packReady = f.resolve(i.path + "resourcepacks", false)?.findFile(com.pojavmods.manager.data.TextureShrinker.PACK_FILE) != null
            if (packReady && LiteMode.state(f, i.path).packFrom == LiteMode.fingerprint(jars, vanilla)) {
                LiteMode.texturesSwitch(f, i.path, true, forgeLike)
                "Texturas livianas activadas."
            } else {
                LiteTexturesWorker.start(app, inst.path, mc, forgeLike)
                _state.update { it.copy(liteWorkFor = inst.key, liteBusy = "Preparando texturas…", liteProgress = 0f) }
                null
            }
        }
    }

    /** Makes the pack again (after adding or updating mods). */
    fun liteRebuild() {
        val s = _state.value
        val inst = s.current ?: return
        if (s.liteBusy != null) return
        LiteTexturesWorker.start(getApplication(), inst.path, s.mcVersion.ifBlank { null }, forgeLike)
        _state.update { it.copy(liteWorkFor = inst.key, liteBusy = "Preparando texturas…", liteProgress = 0f) }
    }

    fun cancelLiteTextures() = LiteTexturesWorker.cancel(getApplication())

    /** Textures and quick settings with one tap (the mods are asked separately); off turns everything off. */
    fun liteAll(on: Boolean) {
        val lite = _state.value.lite ?: LiteState()
        if (on) {
            if (!lite.settings) liteSettingsThen { if (!lite.textures) liteTextures(true) }
            else if (!lite.textures) liteTextures(true)
        } else {
            if (_state.value.liteTexturesRunning) LiteTexturesWorker.cancel(getApplication())
            liteOp("apagar todo", rescan = true) { f, inst ->
                LiteMode.settingsOff(f, inst.path)
                LiteMode.texturesSwitch(f, inst.path, false, forgeLike)
                val off = disableLiteMods(f, inst.path)
                "Modo liviano apagado: ajustes, texturas" + (if (off > 0) " y $off mod${if (off != 1) "s" else ""} de rendimiento" else "") + " como antes."
            }
        }
    }

    private fun liteSettingsThen(next: () -> Unit) {
        val f = folder ?: return
        val inst = _state.value.current ?: return
        _state.update { it.copy(liteBusy = "ajustes rápidos") }
        viewModelScope.launch {
            try {
                modsLock.withLock {
                    withContext(Dispatchers.IO) {
                        checkpoint(f, inst.path, "Modo liviano: encender")
                        LiteMode.settingsOn(f, inst.path)
                    }
                }
                _state.update { it.copy(liteBusy = null) }
                refreshRestorePoints()
                next()
            } catch (e: Exception) {
                _state.update { it.copy(liteBusy = null, message = "Modo liviano: ${friendly(e)}") }
            } finally {
                reloadLite()
            }
        }
    }

    fun openLiteMods() = _state.update { it.copy(liteModsOpen = true) }
    fun closeLiteMods() = _state.update { it.copy(liteModsOpen = false) }

    /** Whether [m] is already in the installation (installed by hand, or in the server's pack). */
    fun perfModPresent(m: PerfMod): Boolean {
        val s = _state.value
        return s.mods.any { it.enabled && (it.key == "MODRINTH:${m.id}" || normalizeName(it.name) == normalizeName(m.title)) } ||
            ServerPacks.serverHas(s.serverPackFiles, m.title, m.slug)
    }

    fun liteModsOn(chosen: List<PerfMod>) {
        val s = _state.value
        val mc = s.mcVersion.ifBlank { null }
        val loader = s.loader
        val present = s.presentKeys
        _state.update { it.copy(liteModsOpen = false) }
        liteOp("mods de rendimiento", rescan = true) { f, inst ->
            val lite = LiteMode.state(f, inst.path)
            val names = lite.mods.toMutableList()
            val done = mutableListOf<String>()
            val problems = mutableListOf<String>()
            for (m in chosen) {
                _state.update { it.copy(liteBusy = "Instalando ${m.title}…") }
                // Turned off earlier by the light mode: turn it back on instead of downloading it again.
                val manifest = prefs.manifest(inst.path)
                val old = names.firstOrNull { n -> n.endsWith(".disabled") && f.findMod(inst.path, n) != null &&
                    (manifest[n] == "MODRINTH:${m.id}" || ServerPacks.stem(n) == ServerPacks.stem(m.slug + ".jar")) }
                try {
                    if (old != null) {
                        val now = com.pojavmods.manager.data.Repair.setEnabled(f, prefs, inst.path, old, true)
                        names[names.indexOf(old)] = now
                    } else {
                        val r = Installer(f, prefs, cfApi()).install(Source.MODRINTH, m.id, m.title, inst.path, mc, loader, present) { msg ->
                            _state.update { it.copy(liteBusy = msg) }
                        }
                        names += r.installed
                        problems += r.warnings
                    }
                    done += m.title
                } catch (e: Exception) {
                    problems += "${m.title}: ${friendly(e)}"
                }
            }
            LiteMode.save(f, inst.path, lite.copy(mods = names.distinct(), modsOn = names.any { !it.endsWith(".disabled") }))
            (if (done.isNotEmpty()) "Listo: ${done.joinToString()}" else "No se instaló nada") +
                if (problems.isNotEmpty()) ". Problemas: " + problems.joinToString("; ") else ""
        }
    }

    fun liteModsOff() = liteOp("quitar mods de rendimiento", rescan = true) { f, inst ->
        val n = disableLiteMods(f, inst.path)
        if (n > 0) "Desactivé $n mod${if (n != 1) "s" else ""} de rendimiento (no se borran: quedan .disabled)." else "No había mods de rendimiento activos."
    }

    /** Disables (never deletes) the mods the light mode added; returns how many. */
    private fun disableLiteMods(f: GameFolder, path: List<String>): Int {
        val lite = LiteMode.state(f, path)
        var n = 0
        val names = lite.mods.map { name ->
            if (!name.endsWith(".disabled") && f.findMod(path, name) != null) {
                n++
                com.pojavmods.manager.data.Repair.setEnabled(f, prefs, path, name, false)
            } else name
        }
        LiteMode.save(f, path, lite.copy(mods = names, modsOn = false))
        return n
    }

    // ---- Search & install -------------------------------------------------------------------

    fun setSource(s: Source) {
        prefs.source = s
        _state.update { it.copy(source = s) }
        search(reset = true)
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }

    fun setCurseForgeKey(k: String) {
        prefs.curseForgeKey = k
        _state.update { it.copy(curseForgeKey = k.trim()) }
        if (_state.value.current != null) {
            scan()
            if (_state.value.source == Source.CURSEFORGE) search(reset = true)
        }
    }

    fun showMessage(msg: String) = _state.update { it.copy(message = msg, manualUrl = null) }

    fun consumeMessage() = _state.update { it.copy(message = null, manualUrl = null) }

    fun search(reset: Boolean) {
        val s = _state.value
        if (s.current == null) return
        if (!reset && (s.searching || s.endReached)) return
        searchJob?.cancel()
        if (s.source == Source.CURSEFORGE && s.curseForgeKey.isBlank()) {
            _state.update {
                it.copy(results = emptyList(), searching = false, endReached = true,
                    searchError = "Para buscar en CurseForge pon tu API key en Ajustes (⚙).")
            }
            return
        }
        val offset = if (reset) 0 else s.results.size
        _state.update {
            it.copy(searching = true, searchError = null,
                results = if (reset) emptyList() else it.results, endReached = if (reset) false else it.endReached)
        }
        searchJob = viewModelScope.launch {
            try {
                val mc = s.mcVersion.ifBlank { null }
                val page = withContext(Dispatchers.IO) {
                    when (s.source) {
                        Source.MODRINTH -> ModrinthApi.search(s.query, mc, s.loader, offset)
                        Source.CURSEFORGE -> cfApi()!!.search(s.query, mc, s.loader, offset)
                        Source.OWN -> OwnMods.search(s.query, mc, s.loader, offset)
                    }
                }
                _state.update {
                    val merged = (it.results + page).distinctBy { h -> h.key }
                    it.copy(results = merged, searching = false, endReached = page.size < 20)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = if (s.source == Source.CURSEFORGE && e is HttpException && e.code == 403)
                    "CurseForge todavía no permite buscar con tu API key (las keys nuevas a veces tardan en habilitar la búsqueda). " +
                        "Reconocer y actualizar tus mods de CurseForge sí funciona. Mientras tanto, busca en Modrinth."
                else friendly(e)
                _state.update { it.copy(searching = false, searchError = msg) }
            }
        }
    }

    /** Installing into a server's profile a mod the server doesn't have can keep you out of the server: ask first. */
    fun install(hit: ModHit) {
        val s = _state.value
        val inst = s.current ?: return
        if (inst.server && !ServerPacks.serverHas(s.serverPackFiles, hit.title, hit.pageUrl.substringAfterLast('/'))) {
            _state.update { it.copy(installConfirm = hit) }
            return
        }
        doInstall(hit)
    }

    fun cancelInstall() = _state.update { it.copy(installConfirm = null) }

    fun confirmInstall() {
        val hit = _state.value.installConfirm ?: return
        _state.update { it.copy(installConfirm = null) }
        doInstall(hit)
    }

    fun setSinglePlayerTipHidden(hidden: Boolean) {
        prefs.singlePlayerTipHidden = hidden
        _state.update { it.copy(singlePlayerTipHidden = hidden) }
    }

    fun dismissSinglePlayerTip() {
        setSinglePlayerTipHidden(true)
        showMessage("Listo, no se muestra más. Puedes volver a activarlo en Ajustes.")
    }

    fun openSinglePlayer() = _state.update { it.copy(singlePlayerOpen = true, installConfirm = null) }
    fun closeSinglePlayer() = _state.update { it.copy(singlePlayerOpen = false) }

    fun createSinglePlayer(name: String, copyMods: Boolean, copyPack: Boolean, copyWorlds: Boolean) {
        val f = folder ?: return
        val s = _state.value
        val inst = s.current ?: return
        _state.update { it.copy(singlePlayerBusy = "Creando el perfil…") }
        viewModelScope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    f.createSinglePlayer(inst, s.profile ?: inst.mainProfile, name, copyMods, copyPack, copyWorlds) { msg ->
                        _state.update { it.copy(singlePlayerBusy = msg) }
                    }
                }
                prefs.singlePlayerCreatedFor = prefs.singlePlayerCreatedFor + inst.key
                _state.update { it.copy(singlePlayerOpen = false, singlePlayerCreatedFor = prefs.singlePlayerCreatedFor,
                    message = "Listo: perfil «${name.trim().ifBlank { "Un jugador" }}» (carpeta ${path.last()}). " +
                        "Ábrelo en PojavLauncher eligiéndolo en la lista de perfiles; el del servidor queda igual.") }
                refreshInstallations()
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo crear el perfil: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(singlePlayerBusy = null) }
            }
        }
    }

    private fun doInstall(hit: ModHit) {
        val s = _state.value
        val f = folder ?: return
        val inst = s.current ?: return
        if (hit.key in s.busy) return
        _state.update { it.copy(busy = it.busy + (hit.key to "Preparando…")) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    checkpoint(f, inst.path, "Instalar ${hit.title}")
                    Installer(f, prefs, cfApi()).install(
                        hit.source, hit.id, hit.title, inst.path, s.mcVersion.ifBlank { null }, s.loader, s.presentKeys,
                    ) { msg -> _state.update { it.copy(busy = it.busy + (hit.key to msg)) } }
                }
                // Show it right away; the background scan fills in icons, versions and updates.
                val added = result.keys.mapNotNull { (file, key) ->
                    val (src, pid) = key.split(":", limit = 2).let { it[0] to it.getOrNull(1) }
                    val source = runCatching { Source.valueOf(src) }.getOrNull()
                    val isRoot = pid == hit.id && source == hit.source
                    InstalledMod(
                        fileName = file, size = 0, enabled = true,
                        name = if (isRoot) hit.title else file.removeSuffix(".jar"), version = null,
                        iconUrl = if (isRoot) hit.iconUrl else null, source = source, projectId = pid,
                        pageUrl = if (isRoot) hit.pageUrl else null,
                    )
                }
                _state.update { st ->
                    st.copy(mods = st.mods + added.filter { a -> st.mods.none { it.fileName == a.fileName } })
                }
                val msg = buildString {
                    append("${hit.title} instalado")
                    val deps = result.installed.size - 1
                    if (deps > 0) append(" (+$deps dependencia${if (deps > 1) "s" else ""})")
                    if (result.installed.isEmpty()) append(" (ya estaba en la carpeta)")
                    if (result.learned.isNotEmpty()) append(". Agregué " + result.learned.joinToString("; "))
                    if (result.warnings.isNotEmpty()) append(". Ojo: " + result.warnings.joinToString("; "))
                }
                _state.update { it.copy(message = msg) }
            } catch (e: ManualDownloadException) {
                _state.update { it.copy(message = "${e.title}: su autor no permite descargarlo desde otras apps. Bájalo desde la web.", manualUrl = e.pageUrl) }
            } catch (e: Exception) {
                _state.update { it.copy(message = friendly(e)) }
            } finally {
                _state.update { it.copy(busy = it.busy - hit.key) }
                scan()
            }
        }
    }

    /** Copies the person's own .jar files, picked from the phone, into the current installation. */
    fun importJars(uris: List<Uri>) {
        val s = _state.value
        val f = folder ?: return
        val inst = s.current ?: return
        if (uris.isEmpty() || IMPORT_KEY in s.busy) return
        fun status(msg: String) = _state.update { it.copy(busy = it.busy + (IMPORT_KEY to msg)) }
        status("Preparando…")
        viewModelScope.launch {
            try {
                val r = modsLock.withLock {
                    withContext(Dispatchers.IO) {
                        val docs = uris.mapNotNull { DocumentFile.fromSingleUri(getApplication(), it) }
                        Installer(f, prefs, cfApi()).importJars(
                            docs, inst.path, s.mcVersion.ifBlank { null }, s.loader, s.presentKeys,
                            checkpoint = { old -> checkpoint(f, inst.path, "Cargar mods propios", old, progress = ::status) },
                            progress = ::status,
                        )
                    }
                }
                val warnings = r.warnings + if (inst.server && r.installed.isNotEmpty())
                    listOf("este perfil es de un servidor: si el servidor no tiene el mod, puede no dejarte entrar") else emptyList()
                _state.update { it.copy(message = buildString {
                    append(if (r.installed.isEmpty()) "No cargué ningún mod" else "Listo: " + r.installed.joinToString())
                    if (r.replaced.isNotEmpty()) append(". Reemplacé " + r.replaced.joinToString())
                    if (warnings.isNotEmpty()) append(". Ojo: " + warnings.joinToString("; "))
                }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = "No se pudo cargar: ${friendly(e)}") }
            } finally {
                _state.update { it.copy(busy = it.busy - IMPORT_KEY) }
                scan()
            }
        }
    }

    private fun friendly(e: Throwable): String = when {
        e is HttpException && e.code == 401 -> "CurseForge rechazó la API key. Revísala en Ajustes."
        e is HttpException && e.code == 403 -> "CurseForge no permitió esta operación con tu API key (403)."
        e is HttpException -> "El servidor respondió ${e.code}. Prueba de nuevo."
        e is java.net.UnknownHostException -> "Sin conexión a internet."
        e is com.pojavmods.manager.data.DownloadFailedException ->
            "La descarga se cortó varias veces: la conexión está inestable. Prueba con Wi-Fi o más tarde."
        e is java.net.SocketTimeoutException -> "El servidor tardó demasiado en responder. Prueba de nuevo."
        e is java.io.IOException && e.message?.contains("ENOSPC", true) == true -> "No queda espacio en el teléfono."
        e is java.io.IOException -> "Error de descarga o de archivo: ${e.message ?: e.javaClass.simpleName}"
        else -> e.message ?: e.javaClass.simpleName
    }
}
