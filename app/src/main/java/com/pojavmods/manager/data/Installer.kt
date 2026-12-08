package com.pojavmods.manager.data

class Installer(
    private val folder: GameFolder,
    private val prefs: Prefs,
    private val curseForge: CurseForgeApi?,
) {
    /** [keys]: installed file name → "SOURCE:projectId". */
    data class Result(val installed: List<String>, val warnings: List<String>, val keys: Map<String, String> = emptyMap())

    /**
     * Installs a project and, recursively, its required dependencies. [present] holds
     * "SOURCE:projectId" keys already in the mods folder, so dependencies are not duplicated.
     */
    fun install(
        source: Source,
        projectId: String,
        title: String,
        path: List<String>,
        mc: String?,
        loader: Loader?,
        present: Set<String>,
        progress: (String) -> Unit,
    ): Result {
        val installed = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val keys = linkedMapOf<String, String>()
        val visited = present.toMutableSet()

        fun installProject(id: String, name: String?) {
            if (!visited.add("${source.name}:$id") && name == null) return
            val displayName = name ?: titleOf(source, id).first
            progress("Buscando $displayName…")
            val file = bestFile(source, id, mc, loader) ?: throw NoCompatibleFileException(displayName)
            installFile(file, displayName, path, enabled = true, progress)?.let {
                installed += it
                keys[it] = "${file.source.name}:${file.projectId}"
            }
            for (dep in file.requiredProjectIds) {
                try {
                    installProject(dep, null)
                } catch (e: Exception) {
                    warnings += "dependencia de $displayName: ${e.message}"
                }
            }
        }

        installProject(projectId, title)
        return Result(installed, warnings, keys)
    }

    /** Replaces an installed mod with its update, keeping it enabled or disabled, and adds missing deps. */
    fun update(mod: InstalledMod, path: List<String>, mc: String?, loader: Loader?, present: Set<String>, progress: (String) -> Unit): Result =
        replace(mod, mod.update ?: error("${mod.name} no tiene actualización"), path, mc, loader, present, progress)

    /** Puts [file] in place of [mod] (update or a chosen older version), keeping it enabled or disabled. */
    fun replace(mod: InstalledMod, file: ModFile, path: List<String>, mc: String?, loader: Loader?, present: Set<String>, progress: (String) -> Unit): Result {
        installFile(file, mod.name, path, mod.enabled, progress)
        if (!file.fileName.equals(mod.fileName.removeSuffix(".disabled"), ignoreCase = false)) {
            folder.findMod(path, mod.fileName)?.delete()
            prefs.forget(path, mod.fileName)
        }
        val warnings = mutableListOf<String>()
        val installed = mutableListOf(file.fileName)
        for (dep in file.requiredProjectIds) {
            if ("${file.source.name}:$dep" in present) continue
            try {
                installed += install(file.source, dep, titleOf(file.source, dep).first, path, mc, loader, present, progress).installed
            } catch (e: Exception) {
                warnings += "dependencia de ${mod.name}: ${e.message}"
            }
        }
        return Result(installed, warnings)
    }

    private fun installFile(file: ModFile, displayName: String, path: List<String>, enabled: Boolean, progress: (String) -> Unit): String? {
        val url = file.url ?: throw ManualDownloadException(displayName, titleOf(file.source, file.projectId).second)
        val name = if (enabled) file.fileName else file.fileName + ".disabled"
        if (folder.findMod(path, name) != null) {
            prefs.recordInstall(path, name, "${file.source.name}:${file.projectId}")
            return null
        }
        progress("Descargando $displayName…")
        val tmp = folder.tempFile(file.fileName)
        val wrote = try {
            Http.downloadTo(url, tmp) { done, total ->
                val mb = done / 1_048_576.0
                progress(
                    if (total > 0) "Descargando $displayName… " + "%d%% (%.1f de %.1f MB)".format(done * 100 / total, mb, total / 1_048_576.0)
                    else "Descargando $displayName… " + "%.1f MB".format(mb),
                )
            }
            progress("Guardando $displayName…")
            folder.writeMod(path, name) { out -> tmp.inputStream().use { it.copyTo(out) } }
        } finally {
            tmp.delete()
        }
        prefs.recordInstall(path, name, "${file.source.name}:${file.projectId}")
        return if (wrote) name else null
    }

    private fun bestFile(source: Source, id: String, mc: String?, loader: Loader?): ModFile? = when (source) {
        Source.MODRINTH -> ModrinthApi.bestFile(id, mc, loader)
        Source.CURSEFORGE -> requireCf().bestFile(id, mc, loader)
    }

    private fun titleOf(source: Source, id: String): Pair<String, String> = runCatching {
        when (source) {
            Source.MODRINTH -> ModrinthApi.projectTitle(id)
            Source.CURSEFORGE -> requireCf().projectTitle(id)
        }
    }.getOrDefault(id to "")

    private fun requireCf() = curseForge ?: error("Falta la API key de CurseForge (Ajustes)")
}
