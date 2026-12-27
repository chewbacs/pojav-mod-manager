package com.pojavmods.manager.data

/** Lists an installation's mods, identifies them on Modrinth/CurseForge and finds updates. */
class ModScanner(
    private val folder: GameFolder,
    private val prefs: Prefs,
    private val curseForge: CurseForgeApi?,
) {
    fun scan(inst: Installation, mc: String?, loader: Loader?, progress: (String) -> Unit): Pair<List<InstalledMod>, String?> {
        val docs = folder.listJars(inst.path)
        val infos = docs.mapIndexed { i, doc ->
            // Hashing a 70 MB jar is slow: reuse the result while the file is unchanged.
            val info = jarInfo(folder, doc) { progress("Analizando mods ${i + 1}/${docs.size}…") }
            doc to info
        }
        val manifest = prefs.manifest(inst.path)
        var mods = infos.map { (doc, info) ->
            val fileName = doc.name!!
            val base = fileName.removeSuffix(".disabled").removeSuffix(".jar")
            val known = manifest[fileName]?.split(":", limit = 2)
            InstalledMod(
                fileName = fileName,
                size = doc.length(),
                enabled = fileName.endsWith(".jar"),
                name = info?.name ?: base,
                version = info?.version,
                source = known?.let { runCatching { Source.valueOf(it[0]) }.getOrNull() },
                projectId = known?.getOrNull(1),
                jar = info,
            )
        }
        val byFile = infos.associate { (doc, info) -> doc.name!! to info }
        var warning: String? = null
        val canUpdate = mc != null && loader != null

        // Modrinth: identify by sha1, then ask for newer compatible versions.
        try {
            progress("Consultando Modrinth…")
            val hashes = byFile.values.mapNotNull { it?.sha1 }
            val ids = ModrinthApi.identify(hashes)
            val updates = if (canUpdate) ModrinthApi.updates(ids.keys.toList(), mc!!, loader!!) else emptyMap()
            val projects = ModrinthApi.projects(ids.values.map { it.projectId }.toSet())
            mods = mods.map { m ->
                val sha1 = byFile[m.fileName]?.sha1 ?: return@map m
                val id = ids[sha1] ?: return@map m
                val p = projects[id.projectId]
                m.copy(source = Source.MODRINTH, projectId = id.projectId, name = p?.title ?: m.name,
                    version = id.version.ifBlank { m.version }, iconUrl = p?.iconUrl, pageUrl = p?.pageUrl,
                    update = updates[sha1], requires = id.requires)
            }
        } catch (e: Exception) {
            warning = "No se pudo consultar Modrinth: ${e.message}"
        }

        // CurseForge: the rest, by fingerprint.
        val pending = mods.filter { it.pageUrl == null }
        val cf = curseForge
        if (cf != null && pending.isNotEmpty()) try {
            progress("Consultando CurseForge…")
            val fps = pending.mapNotNull { byFile[it.fileName]?.fingerprint }
            val matches = cf.identify(fps)
            val cfMods = cf.mods(matches.values.map { it.modId }.toSet())
            mods = mods.map { m ->
                if (m !in pending) return@map m
                val match = byFile[m.fileName]?.fingerprint?.let { matches[it] } ?: return@map m
                val info = cfMods[match.modId]
                val update = if (canUpdate) runCatching {
                    cf.bestFile(match.modId, mc, loader)
                        ?.takeIf { it.fileId != match.fileId && it.date > match.date }
                }.getOrNull() else null
                m.copy(source = Source.CURSEFORGE, projectId = match.modId, name = info?.name ?: m.name,
                    iconUrl = info?.logoUrl, pageUrl = info?.pageUrl, update = update, requires = match.requires)
            }
        } catch (e: Exception) {
            warning = (warning?.let { "$it. " } ?: "") + "No se pudo consultar CurseForge: ${e.message}"
        }

        // The person's own repo: what no catalog recognized, by name.
        val unknown = mods.filter { it.pageUrl == null }
        if (unknown.isNotEmpty()) try {
            progress("Consultando Mis mods…")
            val own = OwnMods.entries()
            mods = mods.map { m ->
                if (m !in unknown) return@map m
                val id = OwnMods.idOf(m.fileName)
                val entry = own.firstOrNull { it.id == id } ?: return@map m
                m.copy(source = Source.OWN, projectId = id, pageUrl = OwnMods.pageUrl(entry),
                    update = if (canUpdate) OwnMods.update(own, m.fileName, mc, loader) else null)
            }
        } catch (e: Exception) {
            if (unknown.any { it.source == Source.OWN }) {
                warning = (warning?.let { "$it. " } ?: "") + "No se pudo consultar Mis mods: ${e.message}"
            }
        }

        val packFiles = runCatching { ServerPacks.list(folder, inst.path).flatMap { it.files } }.getOrDefault(emptyList())
        mods = ServerPacks.mark(mods, packFiles)
        mods = mods.map { m -> m.update?.let { u -> m.copy(majorUpdate = Versions.isMajorJump(m.version, u.versionName, mc)) } ?: m }
        if (!canUpdate && warning == null) {
            warning = "Indica versión de Minecraft y loader para buscar actualizaciones."
        }
        return mods.sortedWith(compareBy({ it.update == null }, { it.name.lowercase() })) to warning
    }

    companion object {
        private val cache = java.util.concurrent.ConcurrentHashMap<String, JarInfo>()

        /** Reads a jar's metadata, reusing the result while the file is unchanged. */
        fun jarInfo(folder: GameFolder, doc: androidx.documentfile.provider.DocumentFile, reading: () -> Unit = {}): JarInfo? {
            val cacheKey = "${doc.uri}|${doc.length()}|${doc.lastModified()}"
            return cache[cacheKey] ?: run {
                reading()
                runCatching { JarInfo.of(folder.readBytes(doc)) }.getOrNull()?.also { cache[cacheKey] = it }
            }
        }
    }
}
