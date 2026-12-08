package com.pojavmods.manager.data

/** One thing that would keep the game from loading, and what the repair will do about it. */
data class Problem(val title: String, val detail: String, val fix: Fix?, val who: List<String> = emptyList()) {
    val fixLabel: String
        get() = when (fix) {
            is Fix.Disable -> "Se desactivará ${fix.name}"
            is Fix.Enable -> "Se activará ${fix.name}"
            is Fix.Install -> "Se instalará ${fix.title} desde ${fix.source.label}"
            null -> "Hay que revisarlo a mano"
        }
}

sealed interface Fix {
    data class Disable(val fileName: String, val name: String) : Fix
    data class Enable(val fileName: String, val name: String) : Fix
    data class Install(val source: Source, val projectId: String, val title: String) : Fix
}

/** Checks an installation's mods offline (plus an online lookup for missing dependencies) and fixes them. */
class Repair(private val folder: GameFolder, private val prefs: Prefs, private val curseForge: CurseForgeApi?) {

    /** [fromLog]: mod ids the game log says are missing → who asked for them (a mod id or name). */
    fun check(
        mods: List<InstalledMod>, mc: String?, loader: Loader?,
        fromLog: Map<String, String> = emptyMap(), loaderVersion: String? = null, progress: (String) -> Unit,
    ): List<Problem> {
        progress("Revisando mods…")
        val problems = mutableListOf<Problem>()
        val off = mutableSetOf<String>()
        fun disable(m: InstalledMod, title: String, detail: String) {
            if (off.add(m.fileName)) problems += Problem(title, detail, Fix.Disable(m.fileName, m.name))
        }
        val enabled = mods.filter { it.enabled }

        // 1. Files that are not a readable jar.
        for (m in enabled) {
            val jar = m.jar
            if (jar != null && !jar.valid) disable(m, "${m.name} está dañado",
                "El archivo no se puede abrir (descarga cortada o archivo vacío). Vuelve a instalarlo después.")
        }

        // 2. Mods for another loader.
        val active0 = enabled.filter { it.fileName !in off }
        val connector = active0.any { it.jar?.provided?.containsKey("connector") == true }
        if (loader != null) for (m in active0) {
            val ls = m.jar?.loaders.orEmpty()
            if (ls.isNotEmpty() && ls.none { accepts(loader, it, connector) }) {
                disable(m, "${m.name} es para ${ls.joinToString(" / ") { it.label }}",
                    "Esta instalación usa ${loader.label}: ese mod no puede cargar aquí.")
            }
        }

        // 3. Mods for another Minecraft version.
        if (!mc.isNullOrBlank()) for (m in enabled.filter { it.fileName !in off }) {
            val dep = relevantDeps(m, loader).firstOrNull { it.modId == "minecraft" } ?: continue
            if (inRange(mc, dep) == false) disable(m, "${m.name} es para otra versión de Minecraft",
                "Pide Minecraft ${dep.range}, y esta instalación es $mc.")
        }

        // 3b. Mods that need a newer Forge/NeoForge/Fabric Loader than the profile has. Not fixable from here.
        val loaderIds = setOf("forge", "neoforge", "fabricloader", "fabric-loader")
        if (loaderVersion != null) for (m in enabled.filter { it.fileName !in off }) {
            val dep = relevantDeps(m, loader).firstOrNull { it.modId in loaderIds } ?: continue
            if (inRange(loaderVersion, dep) == false) problems += Problem(
                "${m.name} necesita ${loader?.label ?: dep.modId} ${dep.range}",
                "Tu perfil tiene ${loader?.label ?: dep.modId} $loaderVersion. Instala un ${loader?.label ?: "loader"} más nuevo en PojavLauncher, " +
                    "o elige otra versión de ${m.name} tocando su versión en la lista.",
                null, listOf(m.name),
            )
        }

        // 4. The same mod twice.
        enabled.filter { it.fileName !in off && it.jar?.mainId != null }
            .groupBy { it.jar!!.mainId!! }
            .filter { it.value.size > 1 }
            .forEach { (_, copies) ->
                val keep = copies.sortedWith { a, b ->
                    Versions.compare(a.jar?.version ?: "", b.jar?.version ?: "") ?: a.fileName.compareTo(b.fileName)
                }.last()
                for (m in copies) if (m !== keep) disable(m, "${m.name} está repetido",
                    "Hay ${copies.size} copias (${copies.joinToString { it.fileName }}). Se deja ${keep.fileName}.")
            }

        // 5. Missing required dependencies.
        val active = enabled.filter { it.fileName !in off }
        val provided = active.flatMap { m -> m.jar?.provided?.keys.orEmpty() }.toSet()
        val missing = linkedMapOf<String, MutableList<InstalledMod>>()
        val unresolved = mutableListOf<Pair<String, List<InstalledMod>>>()
        for (m in active) for (d in relevantDeps(m, loader)) {
            if (d.modId in BUILTIN || d.modId in provided) continue
            if (loader == Loader.QUILT && d.modId.startsWith("fabric")) continue
            missing.getOrPut(d.modId) { mutableListOf() }.let { if (m !in it) it += m }
        }
        val logWho = mutableMapOf<String, String>()
        for ((id, by) in fromLog) {
            if (id in BUILTIN || id in provided) continue
            val requester = active.firstOrNull { it.jar?.provided?.containsKey(by) == true }
            val list = missing.getOrPut(id) { mutableListOf() }
            if (requester != null && requester !in list) list += requester
            if (requester == null) logWho[id] = by
        }
        for ((id, dependents) in missing) {
            val whoNames = dependents.map { it.name }.ifEmpty { listOfNotNull(logWho[id]) }
            val disabled = mods.firstOrNull { m -> !m.enabled && m.jar?.let { it.valid && it.provided.containsKey(id) } == true }
            if (disabled != null) {
                addNeed(problems, whoNames, disabled.name, "${disabled.name} está desactivado.",
                    Fix.Enable(disabled.fileName, disabled.name))
                continue
            }
            progress("Buscando $id…")
            val found = runCatching { findOnline(id, mc, loader) }.getOrNull()
            if (found != null) {
                addNeed(problems, whoNames, found.title, "No está instalado.", found)
            } else if (dependents.isEmpty()) {
                problems += Problem("${whoNames.joinToString()} necesita «$id»".trim(),
                    "El juego lo pide, pero no lo encontré para esta versión. Desactiva el mod que lo pide.", null)
            } else {
                unresolved += id to dependents
            }
        }
        // 6. Required projects the catalog (Modrinth/CurseForge) lists but the jar does not declare.
        val activeKeys = active.mapNotNull { it.key }.toSet()
        val activeNames = active.map { norm(it.name) }.toSet()
        val wanted = linkedMapOf<Pair<Source, String>, MutableList<InstalledMod>>()
        for (m in active) {
            val src = m.source ?: continue
            for (pid in m.requires) if ("${src.name}:$pid" !in activeKeys) {
                wanted.getOrPut(src to pid) { mutableListOf() }.let { if (m !in it) it += m }
            }
        }
        if (wanted.isNotEmpty()) {
            progress("Revisando dependencias…")
            val titles = mutableMapOf<Pair<Source, String>, Pair<String, String>>() // → title, slug
            runCatching {
                ModrinthApi.projects(wanted.keys.filter { it.first == Source.MODRINTH }.map { it.second })
                    .forEach { (id, p) -> titles[Source.MODRINTH to id] = p.title to p.pageUrl.substringAfterLast('/') }
            }
            curseForge?.let { cf ->
                runCatching {
                    cf.mods(wanted.keys.filter { it.first == Source.CURSEFORGE }.map { it.second })
                        .forEach { (id, p) -> titles[Source.CURSEFORGE to id] = p.name to p.pageUrl.trimEnd('/').substringAfterLast('/') }
                }
            }
            for ((key, dependents) in wanted) {
                val (src, pid) = key
                val (title, slug) = titles[key] ?: continue // unknown project: do not guess
                val ids = setOf(norm(slug), norm(title))
                // Already there under another source or file (e.g. same mod from CurseForge).
                if (norm(title) in activeNames || active.any { a -> a.jar?.provided?.keys?.any { norm(it) in ids } == true }) continue
                val who = dependents.joinToString { it.name }
                val disabled = mods.firstOrNull { d ->
                    !d.enabled && (d.key == "${src.name}:$pid" || norm(d.name) == norm(title) ||
                        d.jar?.provided?.keys?.any { norm(it) in ids } == true)
                }
                val fix: Fix? = when {
                    disabled != null -> Fix.Enable(disabled.fileName, disabled.name)
                    else -> runCatching {
                        val file = when (src) {
                            Source.MODRINTH -> ModrinthApi.bestFile(pid, mc, loader)
                            Source.CURSEFORGE -> curseForge?.bestFile(pid, mc, loader)
                        }
                        if (file != null) Fix.Install(src, pid, title) else null
                    }.getOrNull()
                }
                if (fix == null) {
                    for (m in dependents) disable(m, "${m.name} necesita $title", "No hay versión de $title para esta instalación.")
                } else {
                    addNeed(problems, dependents.map { it.name }, title,
                        if (fix is Fix.Enable) "$title está desactivado." else "No está instalado.", fix)
                }
            }
        }
        // Only give up on a dependency (and disable who needs it) when no other fix will bring it in:
        // the catalog step may install it under a different name ("alexscaves" → Alex's Caves).
        for ((id, dependents) in unresolved) {
            val covered = problems.any { p -> (p.fix is Fix.Install || p.fix is Fix.Enable) && dependents.all { it.name in p.who } }
            if (covered) continue
            for (m in dependents) disable(m, "${m.name} necesita «$id»",
                "No lo encontré para esta versión en Modrinth${if (curseForge != null) " ni CurseForge" else ""}.")
        }
        return problems
    }

    /** Adds a "who needs what" problem, or adds [who] to the one that already has the same fix. */
    private fun addNeed(problems: MutableList<Problem>, who: List<String>, what: String, detail: String, fix: Fix) {
        val i = problems.indexOfFirst { it.fix == fix }
        val names = if (i >= 0) (problems[i].who + who).distinct() else who.distinct()
        val p = Problem("${names.joinToString()} necesita${if (names.size > 1) "n" else ""} $what", detail, fix, names)
        if (i >= 0) problems[i] = p else problems += p
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("""\(.*?\)|\[.*?]"""), "").replace(Regex("[^a-z0-9]"), "")

    /** Applies the fixes; returns how many were applied and the ones that failed. */
    fun apply(
        problems: List<Problem>, path: List<String>, mc: String?, loader: Loader?, present: Set<String>,
        progress: (String) -> Unit,
    ): Pair<Int, List<String>> {
        var ok = 0
        val failed = mutableListOf<String>()
        val done = mutableSetOf<Fix>()
        for (p in problems) {
            val fix = p.fix ?: continue
            if (!done.add(fix)) continue
            try {
                when (fix) {
                    is Fix.Disable -> { progress("Desactivando ${fix.name}…"); setEnabled(folder, prefs, path, fix.fileName, false) }
                    is Fix.Enable -> { progress("Activando ${fix.name}…"); setEnabled(folder, prefs, path, fix.fileName, true) }
                    is Fix.Install -> Installer(folder, prefs, curseForge)
                        .install(fix.source, fix.projectId, fix.title, path, mc, loader, present, progress)
                }
                ok++
            } catch (e: Exception) {
                val why = when (e) {
                    is ManualDownloadException -> "su autor no permite descargarlo desde otras apps; bájalo desde su página"
                    is DownloadFailedException -> "la descarga se cortó varias veces (conexión inestable). Prueba con Wi-Fi"
                    is java.net.UnknownHostException -> "sin conexión a internet"
                    else -> e.message ?: e.javaClass.simpleName
                }
                failed += "${(p.fix as? Fix.Install)?.title ?: p.title}: $why"
            }
        }
        return ok to failed
    }

    private fun findOnline(id: String, mc: String?, loader: Loader?): Fix.Install? {
        val slugs = listOf(id, id.replace('_', '-'), id.replace("_", "")).distinct()
        for (s in slugs) {
            val (pid, title) = ModrinthApi.lookup(s) ?: continue
            if (ModrinthApi.bestFile(pid, mc, loader) != null) return Fix.Install(Source.MODRINTH, pid, title)
        }
        // Mod ids rarely match slugs exactly ("alexscaves" vs "alexs-caves"): search and compare loosely.
        val key = norm(id)
        val hit = runCatching { ModrinthApi.search(id.replace('_', ' '), mc, loader, 0, 10) }.getOrDefault(emptyList())
            .firstOrNull { norm(it.pageUrl.substringAfterLast('/')) == key || norm(it.title) == key }
        if (hit != null && ModrinthApi.bestFile(hit.id, mc, loader) != null) return Fix.Install(Source.MODRINTH, hit.id, hit.title)
        val cf = curseForge ?: return null
        for (s in slugs) {
            val (pid, title) = runCatching { cf.bySlug(s) }.getOrNull() ?: continue
            if (cf.bestFile(pid, mc, loader) != null) return Fix.Install(Source.CURSEFORGE, pid, title)
        }
        return null
    }

    companion object {
        /** Provided by the game or the loader itself. */
        val BUILTIN = setOf(
            "minecraft", "java", "forge", "neoforge", "fabricloader", "fabric-loader", "quilt_loader",
            "javafml", "lowcodefml", "mixinextras",
        )

        /** Loader version from a launcher version id: "1.20.1-forge-47.1.3", "neoforge-20.4.237", "fabric-loader-0.15.11-1.20.1". */
        fun loaderVersion(versionId: String?): String? {
            val id = versionId ?: return null
            Regex("""(?i)forge-([\d.]+)""").find(id)?.let { if (!id.contains("neoforge", true)) return it.groupValues[1] }
            Regex("""(?i)neoforge-([\d.]+)""").find(id)?.let { return it.groupValues[1] }
            Regex("""(?i)(?:fabric|quilt)-loader-([\d.]+)""").find(id)?.let { return it.groupValues[1] }
            return null
        }

        fun accepts(instance: Loader, jar: Loader, connector: Boolean): Boolean = when (instance) {
            Loader.FABRIC -> jar == Loader.FABRIC
            Loader.QUILT -> jar == Loader.QUILT || jar == Loader.FABRIC
            Loader.FORGE -> jar == Loader.FORGE || (connector && jar == Loader.FABRIC)
            // NeoForge also loads 1.20.1-style mods.toml mods.
            Loader.NEOFORGE -> jar == Loader.NEOFORGE || jar == Loader.FORGE || (connector && jar == Loader.FABRIC)
        }

        /** Dependencies from the metadata the instance's loader actually reads. */
        fun relevantDeps(m: InstalledMod, loader: Loader?): List<Dep> {
            val deps = m.jar?.deps.orEmpty()
            if (loader == null) return deps.distinctBy { it.modId }
            val own = deps.filter { accepts(loader, it.loader, false) }
            val pick = when {
                loader == Loader.QUILT && own.any { it.loader == Loader.QUILT } -> own.filter { it.loader == Loader.QUILT }
                loader == Loader.NEOFORGE && own.any { it.loader == Loader.NEOFORGE } -> own.filter { it.loader == Loader.NEOFORGE }
                else -> own
            }
            return pick.distinctBy { it.modId }
        }

        private fun inRange(v: String, d: Dep): Boolean? =
            if (d.loader == Loader.FORGE || d.loader == Loader.NEOFORGE) Versions.inMavenRange(v, d.range)
            else Versions.inFabricRange(v, d.range)

        /** Enabled mods that would stop loading without [mod] (nothing else provides what they need from it). */
        fun dependentsOf(mod: InstalledMod, mods: List<InstalledMod>, loader: Loader?): List<InstalledMod> {
            val ids = mod.jar?.provided?.keys.orEmpty()
            val others = mods.filter { it.enabled && it.fileName != mod.fileName }
            val otherProvided = others.flatMap { it.jar?.provided?.keys.orEmpty() }.toSet()
            val key = mod.key
            val othersHaveSame = others.any { it.key == key }
            return others.filter { m ->
                relevantDeps(m, loader).any { it.modId in ids && it.modId !in otherProvided && it.modId !in BUILTIN } ||
                    (key != null && !othersHaveSame && m.source == mod.source && mod.projectId in m.requires)
            }
        }

        /** Renames a mod to enable/disable it, keeping its source in the manifest. Returns the new name. */
        fun setEnabled(folder: GameFolder, prefs: Prefs, path: List<String>, fileName: String, enabled: Boolean): String {
            val newName = if (enabled) fileName.removeSuffix(".disabled") else
                if (fileName.endsWith(".disabled")) fileName else "$fileName.disabled"
            if (newName == fileName) return fileName
            val doc = folder.findMod(path, fileName) ?: error("$fileName ya no está")
            if (!doc.renameTo(newName)) error("No se pudo renombrar $fileName")
            prefs.manifest(path)[fileName]?.let { key ->
                prefs.forget(path, fileName)
                prefs.recordInstall(path, newName, key)
            }
            return newName
        }
    }
}
