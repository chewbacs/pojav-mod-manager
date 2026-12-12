package com.pojavmods.manager.data

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A server modpack that AutoModpack downloaded: automodpack/modpacks/<name>/mods/. */
data class ServerPack(val name: String, val files: List<String>)

/**
 * Installations that play on a server through AutoModpack: its jar and the mods the server sends are
 * the server's business, so the app does not update them, and it helps keep a separate single-player profile.
 */
object ServerPacks {
    private val LOADER_WORDS = setOf("forge", "fabric", "neoforge", "quilt", "mc", "universal", "all")

    fun isAutoModpack(fileName: String, jar: JarInfo?): Boolean =
        jar?.modIds?.any { it == "automodpack" || it == "automodpack_mod" } == true ||
            fileName.lowercase().startsWith("automodpack")

    /** "Terralith_1.20.x_v2.5.4.jar" → "terralith", "alexscaves-2.0.2.jar" → "alexscaves", "create-1.20.1-0.5.1.j.jar" → "create". */
    fun stem(fileName: String): String {
        val base = fileName.lowercase().removeSuffix(".disabled").removeSuffix(".jar")
        val parts = base.split(Regex("[-_+ ]")).filter { it.isNotEmpty() }
        val name = parts.takeWhile { p -> !p[0].isDigit() && !(p.length > 1 && p[0] == 'v' && p[1].isDigit()) && p !in LOADER_WORDS && !p.startsWith("mc1") }
        return DepLookup.norm(name.joinToString("").ifEmpty { parts.firstOrNull().orEmpty() })
    }

    /** True when a jar in the server's pack looks like the mod called [names] (title, slug or mod id). */
    fun serverHas(packFiles: Collection<String>, vararg names: String?): Boolean {
        val keys = names.filterNotNull().map { DepLookup.norm(it) }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return false
        return packFiles.any { f ->
            val s = stem(f)
            s.isNotEmpty() && keys.any { k -> k == s || (minOf(k.length, s.length) >= 5 && (k.startsWith(s) || s.startsWith(k))) }
        }
    }

    /** Marks AutoModpack and the mods that came from the server's pack as the server's (read-only). */
    fun mark(mods: List<InstalledMod>, packFiles: Collection<String>): List<InstalledMod> {
        val names = packFiles.map { it.removeSuffix(".disabled") }.toSet()
        return mods.map { m ->
            val server = isAutoModpack(m.fileName, m.jar) || m.fileName.removeSuffix(".disabled") in names
            if (server) m.copy(fromServer = true) else m
        }
    }

    fun list(folder: GameFolder, path: List<String>): List<ServerPack> =
        folder.resolve(path + "automodpack" + "modpacks", false)?.listFiles()?.filter { it.isDirectory }?.map { dir ->
            ServerPack(dir.name ?: "?", dir.findFile("mods")?.listFiles()
                ?.filter { it.isFile && it.name?.endsWith(".jar") == true }?.mapNotNull { it.name }.orEmpty())
        }.orEmpty()

    /** "thegame.evotic.cl-25565" → "thegame.evotic.cl". */
    fun serverName(pack: String): String = pack.replace(Regex("""-\d{2,5}$"""), "")

    /** Folder name for a new profile: letters, digits, spaces, dashes. */
    fun folderName(name: String): String =
        name.replace(Regex("""[^\p{L}\p{N} _-]"""), " ").trim().replace(Regex("\\s+"), " ").ifBlank { "Un jugador" }

    /**
     * Adds to launcher_profiles.json a copy of the profile [sourceKey] (same version, Java, arguments)
     * named [name] and using [gameDir]. Returns the new JSON and the new profile's key.
     */
    fun addProfile(json: String, sourceKey: String?, name: String, gameDir: String, now: Date = Date()): Pair<String, String> {
        val root = JSONObject(json)
        val profiles = root.optJSONObject("profiles") ?: JSONObject().also { root.put("profiles", it) }
        val source = sourceKey?.let { profiles.optJSONObject(it) }
        val copy = if (source != null) JSONObject(source.toString()) else JSONObject()
        copy.put("name", name)
        copy.put("gameDir", gameDir)
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(now)
        copy.put("created", stamp)
        copy.remove("lastUsed")
        var key = "pojavmods-" + folderName(name).lowercase().replace(' ', '-')
        var n = 2
        while (profiles.has(key)) key = "pojavmods-" + folderName(name).lowercase().replace(' ', '-') + "-" + n++
        profiles.put(key, copy)
        return root.toString(2).replace("\\/", "/") to key
    }
}
