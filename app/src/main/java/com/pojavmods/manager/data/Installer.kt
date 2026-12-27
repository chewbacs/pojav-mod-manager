package com.pojavmods.manager.data

import androidx.documentfile.provider.DocumentFile

class Installer(
    private val folder: GameFolder,
    private val prefs: Prefs,
    private val curseForge: CurseForgeApi?,
) {
    /** [keys]: installed file name → "SOURCE:projectId". */
    data class Result(
        val installed: List<String>, val warnings: List<String>, val keys: Map<String, String> = emptyMap(),
        /** Dependencies installed because the app learned them from a game log. */
        val learned: List<String> = emptyList(),
        /** Files that were in mods/ and an imported jar took the place of. */
        val replaced: List<String> = emptyList(),
    )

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
        val jars = mutableListOf<Pair<String, JarInfo>>()
        val learned = mutableListOf<String>()

        fun installProject(src: Source, id: String, name: String?) {
            if (!visited.add("${src.name}:$id") && name == null) return
            val displayName = name ?: titleOf(src, id).first
            progress("Buscando $displayName…")
            val file = bestFile(src, id, mc, loader) ?: throw NoCompatibleFileException(displayName)
            installFile(file, displayName, path, enabled = true, progress) { jars += displayName to it }?.let {
                installed += it
                keys[it] = "${file.source.name}:${file.projectId}"
            }
            for (dep in file.requiredProjectIds) {
                try {
                    installProject(src, dep, null)
                } catch (e: Exception) {
                    warnings += "dependencia de $displayName: ${e.message}"
                }
            }
        }

        installProject(source, projectId, title)
        resolveJarDeps(jars, path, mc, loader, visited, warnings, learned, progress) { src, id, name -> installProject(src, id, name) }
        return Result(installed, warnings, keys, learned)
    }

    /**
     * Dependencies the downloaded jars declare (mods.toml, fabric.mod.json…) that the site does not list:
     * finds each missing one on Modrinth/CurseForge and installs it with [installProject], until nothing is missing.
     */
    private fun resolveJarDeps(
        jars: MutableList<Pair<String, JarInfo>>, path: List<String>, mc: String?, loader: Loader?,
        visited: MutableSet<String>, warnings: MutableList<String>, learnedNotes: MutableList<String>, progress: (String) -> Unit,
        installProject: (Source, String, String) -> Unit,
    ) {
        if (jars.isEmpty()) return
        val tried = mutableSetOf<String>()
        var folderIds: Map<String, Boolean>? = null
        val learned = prefs.learnedDeps()
        while (true) {
            val provided = jars.flatMap { it.second.provided.keys }.toSet()
            val fromLogs = learnedMissing(jars, provided, learned)
            val missing = LearnedDeps.mergeWho(missingDeps(jars, provided, loader), fromLogs).filterKeys { it !in tried }
            if (missing.isEmpty()) return
            val inFolder = folderIds ?: run { progress("Revisando dependencias…"); installedIds(path) }.also { folderIds = it }
            for ((id, who) in missing) {
                tried += id
                val whoText = who.joinToString()
                if (inFolder[id] == true) continue
                if (inFolder[id] == false) {
                    warnings += "$whoText necesita «$id», que está desactivado: actívalo"
                    continue
                }
                progress("Buscando $id (lo pide $whoText)…")
                val found = runCatching { DepLookup.find(id, mc, loader, curseForge) }.getOrNull()
                if (found == null) {
                    warnings += "$whoText necesita «$id» y no lo encontré para esta versión" +
                        (if (curseForge == null) " en Modrinth" else "") + ": instálalo a mano o no va a cargar"
                    continue
                }
                if ("${found.source.name}:${found.projectId}" in visited) continue
                try {
                    if (id in fromLogs) progress("Instalando ${found.title} (dependencia aprendida de $whoText)…")
                    installProject(found.source, found.projectId, found.title)
                    if (id in fromLogs) learnedNotes += "${found.title} para $whoText (aprendida de un error anterior)"
                } catch (e: Exception) {
                    warnings += "${found.title} (lo pide $whoText): ${e.message}"
                }
            }
        }
    }

    /** Mod id → enabled, for every jar already in the mods folder. */
    private fun installedIds(path: List<String>): Map<String, Boolean> {
        val out = mutableMapOf<String, Boolean>()
        for (doc in folder.listJars(path)) {
            val enabled = doc.name?.endsWith(".jar") == true
            val info = ModScanner.jarInfo(folder, doc) ?: continue
            for (id in info.provided.keys) out[id] = (out[id] ?: false) || enabled
        }
        return out
    }

    /** Replaces an installed mod with its update, keeping it enabled or disabled, and adds missing deps. */
    fun update(mod: InstalledMod, path: List<String>, mc: String?, loader: Loader?, present: Set<String>, progress: (String) -> Unit): Result =
        replace(mod, mod.update ?: error("${mod.name} no tiene actualización"), path, mc, loader, present, progress)

    /** Puts [file] in place of [mod] (update or a chosen older version), keeping it enabled or disabled. */
    fun replace(mod: InstalledMod, file: ModFile, path: List<String>, mc: String?, loader: Loader?, present: Set<String>, progress: (String) -> Unit): Result {
        val jars = mutableListOf<Pair<String, JarInfo>>()
        installFile(file, mod.name, path, mod.enabled, progress) { jars += mod.name to it }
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
        if (mod.enabled) {
            val visited = present.toMutableSet()
            resolveJarDeps(jars, path, mc, loader, visited, warnings, mutableListOf(), progress) { src, id, name ->
                installed += install(src, id, name, path, mc, loader, visited, progress).also { r -> warnings += r.warnings }.installed
            }
        }
        return Result(installed, warnings)
    }

    /**
     * Copies jars picked from the phone into mods/, in place of any older copy of the same mod, and adds missing deps.
     * [checkpoint] gets the files about to be replaced, before anything changes.
     */
    fun importJars(
        docs: List<DocumentFile>, path: List<String>, mc: String?, loader: Loader?, present: Set<String>,
        checkpoint: (List<String>) -> Unit, progress: (String) -> Unit,
    ): Result {
        val warnings = mutableListOf<String>()
        val picked = docs.mapNotNull { doc ->
            val name = jarName(doc.name)
            if (name == null) {
                warnings += "${doc.name ?: "un archivo"} no es un .jar"
                return@mapNotNull null
            }
            progress("Leyendo $name…")
            val info = runCatching { JarInfo.of(folder.readBytes(doc)) }.getOrNull()
            if (info?.valid != true) {
                warnings += "$name está dañado o no se pudo leer"
                return@mapNotNull null
            }
            Triple(doc, name, info)
        }
        if (picked.isEmpty()) return Result(emptyList(), warnings)

        progress("Revisando los mods instalados…")
        val current = folder.listJars(path).associateTo(linkedMapOf()) { it.name!! to ModScanner.jarInfo(folder, it) }
        checkpoint(picked.flatMap { (_, name, info) -> replacedBy(name, info, current) }.distinct())

        val installed = mutableListOf<String>()
        val replaced = mutableListOf<String>()
        val jars = mutableListOf<Pair<String, JarInfo>>()
        for ((doc, name, info) in picked) {
            try {
                progress("Guardando $name…")
                val old = replacedBy(name, info, current)
                for (o in old) {
                    if (folder.findMod(path, o)?.delete() == false) error("no se pudo reemplazar $o")
                    prefs.forget(path, o)
                    current.remove(o)
                    if (!installed.remove(o)) replaced += o
                }
                if (!folder.writeMod(path, name) { out -> folder.openInput(doc).use { it.copyTo(out) } }) error("ya existe en la carpeta")
                prefs.forget(path, name)
                current[name] = info
                installed += name
                jars += (info.name ?: name) to info
                if (info.modIds.isEmpty()) warnings += "$name no dice qué mod es: puede que el juego no lo cargue"
                else if (loader != null && info.loaders.none { Repair.accepts(loader, it, false) }) {
                    warnings += "$name es para ${info.loaders.joinToString { it.label }}, no para ${loader.label}"
                }
            } catch (e: Exception) {
                warnings += "$name: ${e.message}"
            }
        }
        val visited = present.toMutableSet()
        val learned = mutableListOf<String>()
        resolveJarDeps(jars, path, mc, loader, visited, warnings, learned, progress) { src, id, name ->
            installed += install(src, id, name, path, mc, loader, visited, progress).also { r -> warnings += r.warnings }.installed
        }
        return Result(installed, warnings, learned = learned, replaced = replaced)
    }

    /** [read] gets the jar's metadata once it is downloaded (not called when the file was already there). */
    private fun installFile(
        file: ModFile, displayName: String, path: List<String>, enabled: Boolean, progress: (String) -> Unit,
        read: (JarInfo) -> Unit = {},
    ): String? {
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
            runCatching { JarInfo.of(tmp.readBytes()) }.getOrNull()?.takeIf { it.valid }?.let(read)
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
        Source.OWN -> OwnMods.versions(id, mc, loader).firstOrNull()
    }

    private fun titleOf(source: Source, id: String): Pair<String, String> = runCatching {
        when (source) {
            Source.MODRINTH -> ModrinthApi.projectTitle(id)
            Source.CURSEFORGE -> requireCf().projectTitle(id)
            Source.OWN -> OwnMods.entries().first { it.id == id }.let { OwnMods.title(it.fileName) to OwnMods.pageUrl(it) }
        }
    }.getOrDefault(id to "")

    companion object {
        /** A safe name for a picked file, ending in lowercase «.jar» (what the game looks for), or null if it isn't a jar. */
        fun jarName(displayName: String?): String? {
            val name = displayName?.substringAfterLast('/')?.trim() ?: return null
            if (!name.endsWith(".jar", ignoreCase = true) || name.length == 4) return null
            return name.dropLast(4) + ".jar"
        }

        /** Files in [current] that [name] takes the place of: same file name, or an enabled jar with the same mod id. */
        fun replacedBy(name: String, info: JarInfo, current: Map<String, JarInfo?>): List<String> =
            current.filter { (file, jar) ->
                file.removeSuffix(".disabled").equals(name, ignoreCase = true) ||
                    (file.endsWith(".jar") && info.mainId != null && jar?.mainId == info.mainId)
            }.keys.toList()

        /** Dependencies learned from game logs ([learned]: mod id → ids it needs) that neither the jars nor [provided] supply. */
        fun learnedMissing(jars: List<Pair<String, JarInfo>>, provided: Set<String>, learned: Map<String, Set<String>>): Map<String, List<String>> {
            val out = linkedMapOf<String, MutableList<String>>()
            for ((name, jar) in jars) for (id in jar.provided.keys) for (d in learned[id].orEmpty()) {
                if (d in Repair.BUILTIN || d in provided) continue
                out.getOrPut(d) { mutableListOf() }.let { if (name !in it) it += name }
            }
            return out
        }

        /** Required mod ids the [jars] declare that neither they nor [provided] supply → names of who needs them. */
        fun missingDeps(jars: List<Pair<String, JarInfo>>, provided: Set<String>, loader: Loader?): Map<String, List<String>> {
            val out = linkedMapOf<String, MutableList<String>>()
            for ((name, jar) in jars) for (d in Repair.relevantDeps(jar, loader)) {
                if (d.modId in Repair.BUILTIN || d.modId in provided) continue
                if (loader == Loader.QUILT && d.modId.startsWith("fabric")) continue
                out.getOrPut(d.modId) { mutableListOf() }.let { if (name !in it) it += name }
            }
            return out
        }
    }

    private fun requireCf() = curseForge ?: error("Falta la API key de CurseForge (Ajustes)")
}
