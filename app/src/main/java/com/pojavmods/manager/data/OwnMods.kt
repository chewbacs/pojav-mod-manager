package com.pojavmods.manager.data

import org.json.JSONObject

/**
 * The person's own mods, kept as plain jars in a public GitHub repo, one folder per loader and Minecraft
 * version: "forge-1.20.1/mi-mod-1.2.jar". The version goes in the file name; a higher one is an update.
 */
object OwnMods {
    const val REPO = "chewbacs/pojav-mods"
    private const val CACHE_MS = 60_000L
    private val FOLDER = Regex("""^(fabric|forge|neoforge|quilt)-(\d+\.\d+(?:\.(?:\d+|x))?)$""", RegexOption.IGNORE_CASE)
    /** Where the mod's name ends in a file name: a separator, then a loader or a version number. */
    private val NAME_END = Regex("""[-_+ ](?=(?:(?:mc|forge|fabric|neoforge|quilt)(?:[-_+ \d.]|$)|v?\d))""", RegexOption.IGNORE_CASE)

    data class Entry(val path: String, val size: Long) {
        val fileName: String = path.substringAfterLast('/')
        private val folder = FOLDER.find(path.substringBefore('/'))!!
        val loader: Loader = Loader.valueOf(folder.groupValues[1].uppercase())
        val mc: String = folder.groupValues[2]
        val id: String get() = idOf(fileName)
    }

    private var cached: Pair<Long, List<Entry>>? = null

    /** Every jar in the repo. Remembered for a minute: GitHub allows few anonymous queries per hour. */
    @Synchronized
    fun entries(): List<Entry> {
        cached?.let { (at, list) -> if (System.currentTimeMillis() - at < CACHE_MS) return list }
        val json = try {
            Http.get("https://api.github.com/repos/$REPO/git/trees/main?recursive=1")
        } catch (e: HttpException) {
            if (e.code == 403 || e.code == 429) error("GitHub limitó las consultas a Mis mods. Prueba de nuevo en una hora.")
            throw e
        }
        return parse(json).also { cached = System.currentTimeMillis() to it }
    }

    fun parse(json: String): List<Entry> {
        val tree = JSONObject(json).getJSONArray("tree")
        return (0 until tree.length()).map { tree.getJSONObject(it) }
            .filter { it.optString("type") == "blob" }
            .mapNotNull { o ->
                val path = o.getString("path")
                val ok = path.count { it == '/' } == 1 && path.endsWith(".jar") && FOLDER.matches(path.substringBefore('/'))
                if (ok) Entry(path, o.optLong("size")) else null
            }
    }

    private fun base(fileName: String) = fileName.removeSuffix(".disabled").removeSuffix(".jar")

    /** "Mi_Mod-forge-1.20.1-1.2.jar" → "Mi Mod". */
    fun title(fileName: String): String = base(fileName).split(NAME_END, limit = 2)[0].replace(Regex("[-_+]"), " ").trim()

    /** Same for every version of a mod. */
    fun idOf(fileName: String): String = title(fileName).let { t -> DepLookup.norm(t).ifEmpty { t.lowercase() } }

    /** "Mi_Mod-forge-1.20.1-1.2.jar" → "1.2". */
    fun version(fileName: String, mc: String?): String? =
        Versions.modVersion(base(fileName).split(NAME_END, limit = 2).getOrNull(1), mc)

    /** Jars that run on this Minecraft version and loader, newest version first. */
    fun compatible(all: List<Entry>, mc: String?, loader: Loader?): List<Entry> = all
        .filter { e -> (loader == null || Repair.accepts(loader, e.loader, false)) && (mc.isNullOrBlank() || Versions.inFabricRange(mc, e.mc) == true) }
        .sortedWith { a, b -> Versions.compare(version(b.fileName, mc) ?: "0", version(a.fileName, mc) ?: "0") ?: 0 }

    fun search(query: String, mc: String?, loader: Loader?, offset: Int, limit: Int = 20): List<ModHit> =
        compatible(entries(), mc, loader).distinctBy { it.id }
            .filter { title(it.fileName).contains(query.trim(), ignoreCase = true) }
            .sortedBy { it.id }.drop(offset).take(limit)
            .map { e ->
                ModHit(Source.OWN, e.id, title(e.fileName), "${e.loader.label} ${e.mc}", e.fileName, null, 0, pageUrl(e))
            }

    fun versions(id: String, mc: String?, loader: Loader?): List<ModFile> =
        compatible(entries(), mc, loader).filter { it.id == id }.map { toModFile(it, mc) }

    /** The newest jar for an installed [fileName], if its version number is higher. */
    fun update(all: List<Entry>, fileName: String, mc: String?, loader: Loader?): ModFile? {
        val newest = compatible(all, mc, loader).firstOrNull { it.id == idOf(fileName) } ?: return null
        val c = Versions.compare(version(newest.fileName, mc) ?: return null, version(fileName, mc) ?: return null)
        return if (c != null && c > 0) toModFile(newest, mc) else null
    }

    fun pageUrl(e: Entry) = "https://github.com/$REPO/blob/main/${encoded(e)}"

    private fun toModFile(e: Entry, mc: String?) = ModFile(Source.OWN, e.id, e.path, e.fileName,
        "https://raw.githubusercontent.com/$REPO/main/${encoded(e)}", version(e.fileName, mc) ?: base(e.fileName), "", emptyList())

    private fun encoded(e: Entry) = e.path.split('/').joinToString("/") { Http.enc(it).replace("+", "%20") }
}
