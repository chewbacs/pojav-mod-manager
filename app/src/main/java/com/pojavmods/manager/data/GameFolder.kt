package com.pojavmods.manager.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject

/**
 * The folder picked through the system picker. Ideally PojavLauncher's root
 * (Android/data/net.kdt.pojavlaunch/files, exposed by its DocumentsProvider),
 * which holds .minecraft and the custom instances.
 */
class GameFolder(private val context: Context, val treeUri: Uri) {
    private val tree: DocumentFile = DocumentFile.fromTreeUri(context, treeUri)
        ?: error("No se pudo abrir la carpeta")

    val displayName: String get() = tree.name ?: treeUri.toString()

    fun resolve(path: List<String>, create: Boolean): DocumentFile? {
        var cur = tree
        for (seg in path) {
            val next = cur.findFile(seg)
            cur = when {
                next != null && next.isDirectory -> next
                create -> cur.createDirectory(seg) ?: return null
                else -> return null
            }
        }
        return cur
    }

    /** Every game folder: the main .minecraft, each profile's own gameDir, and custom_instances/. */
    fun detectInstallations(): List<Installation> {
        val rootPicked = tree.findFile(".minecraft")?.isDirectory == true
        val isMinecraftDir = !rootPicked &&
            (tree.name == ".minecraft" || tree.findFile("launcher_profiles.json") != null)
        if (!rootPicked && !isMinecraftDir) {
            return listOf(Installation(displayName, emptyList(), emptyList(), countMods(emptyList())))
        }
        val mcPath = if (rootPicked) listOf(".minecraft") else emptyList()

        val byPath = linkedMapOf<List<String>, MutableList<ProfileInfo>>()
        byPath[mcPath] = mutableListOf()
        readProfiles(mcPath).forEach { (gameDir, profile) ->
            val path = gameDirPath(gameDir, rootPicked, mcPath) ?: return@forEach
            byPath.getOrPut(path) { mutableListOf() } += profile
        }
        // Instance folders that no profile points to (yet) still have their own mods/.
        for (base in listOfNotNull(if (rootPicked) emptyList<String>() else null, mcPath).distinct()) {
            resolve(base + "custom_instances", false)?.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                byPath.getOrPut(base + "custom_instances" + dir.name!!) { mutableListOf() }
            }
        }

        return byPath.map { (path, profiles) ->
            val name = if (path == mcPath) "Principal (.minecraft)" else path.last()
            Installation(name, path, profiles.sortedBy { it.loader == null }, countMods(path), isServer(path))
        }.filter { it.path == mcPath || it.profiles.isNotEmpty() || it.modCount > 0 || it.path.contains("custom_instances") }
    }

    private fun readProfiles(mcPath: List<String>): List<Pair<String?, ProfileInfo>> {
        val file = resolve(mcPath, false)?.findFile("launcher_profiles.json") ?: return emptyList()
        return runCatching {
            val json = context.contentResolver.openInputStream(file.uri)!!.bufferedReader().use { it.readText() }
            val profiles = JSONObject(json).optJSONObject("profiles") ?: JSONObject()
            profiles.keys().asSequence().map { key ->
                val p = profiles.getJSONObject(key)
                val versionId = p.optString("lastVersionId")
                val (mc, loader) = parseVersionId(versionId)
                val name = p.optString("name").ifBlank { versionId.ifBlank { key } }
                p.optString("gameDir").takeIf { it.isNotBlank() && it != "null" } to
                    ProfileInfo(name, versionId, mc, loader, key)
            }.toList()
        }.getOrDefault(emptyList())
    }

    /** Pojav resolves gameDir against its root folder ("pojav://x" or "x" → root/x). */
    private fun gameDirPath(gameDir: String?, rootPicked: Boolean, mcPath: List<String>): List<String>? {
        if (gameDir == null) return mcPath
        val rel = gameDir.removePrefix("pojav://").trimStart('/').removePrefix("./")
        val segs = rel.split('/').filter { it.isNotBlank() && it != "." }
        if (rootPicked) return segs
        // Only .minecraft was picked: we can reach paths inside it, nothing else.
        return if (segs.firstOrNull() == ".minecraft") segs.drop(1) else null
    }

    private fun isServer(path: List<String>): Boolean =
        resolve(path + "automodpack", false) != null ||
            listJars(path).any { it.name?.lowercase()?.startsWith("automodpack") == true }

    /** Where launcher_profiles.json is, as path segments from the picked tree. */
    val minecraftPath: List<String> get() = mcPath

    private val mcPath: List<String>
        get() = if (tree.findFile(".minecraft")?.isDirectory == true) listOf(".minecraft") else emptyList()

    /**
     * Creates a single-player profile next to the server one [inst]: a new game folder in custom_instances/,
     * a copy of [profile] in launcher_profiles.json pointing to it (the file is backed up first), and,
     * if asked, a copy of the mods (without AutoModpack), of the server pack's mods and of the worlds.
     * Returns the new folder's path.
     */
    fun createSinglePlayer(
        inst: Installation, profile: ProfileInfo?, name: String, copyMods: Boolean, copyPack: Boolean, copyWorlds: Boolean,
        progress: (String) -> Unit,
    ): List<String> {
        val mc = mcPath
        val mcDir = resolve(mc, false) ?: error("No encuentro .minecraft")
        val profilesFile = mcDir.findFile("launcher_profiles.json") ?: error("No encuentro launcher_profiles.json")
        val json = openInput(profilesFile).use { it.readBytes().decodeToString() }

        progress("Respaldando launcher_profiles.json…")
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val bak = mcDir.createFile("application/octet-stream", "launcher_profiles.json.bak-$stamp")
            ?: error("No se pudo respaldar launcher_profiles.json")
        write(bak) { it.write(json.toByteArray()) }

        val base = ServerPacks.folderName(name)
        // Pojav resolves gameDir against its root: custom_instances/ sits next to .minecraft (or inside the picked .minecraft).
        val instances = resolve(listOf("custom_instances"), true) ?: error("No se pudo crear custom_instances")
        var dirName = base
        var n = 2
        while (instances.findFile(dirName) != null) dirName = "$base ${n++}"
        val path = listOf("custom_instances", dirName)
        resolve(path, true) ?: error("No se pudo crear la carpeta $dirName")
        val gameDir = "./" + (if (mc.isEmpty()) ".minecraft/" else "") + "custom_instances/$dirName"

        val modsDir = resolve(path + "mods", true) ?: error("No se pudo crear mods/")
        val copied = mutableSetOf<String>()
        fun copyJar(src: DocumentFile) {
            val fn = src.name ?: return
            if (!copied.add(fn.removeSuffix(".disabled"))) return
            progress("Copiando $fn…")
            val out = modsDir.createFile("application/java-archive", fn) ?: error("No se pudo copiar $fn")
            copy(src, out)
        }
        if (copyMods) listJars(inst.path).filter { !(it.name?.lowercase()?.startsWith("automodpack") ?: true) }.forEach(::copyJar)
        if (copyPack) for (pack in ServerPacks.list(this, inst.path)) {
            resolve(inst.path + "automodpack" + "modpacks" + pack.name + "mods", false)?.listFiles()
                ?.filter { it.isFile && it.name?.endsWith(".jar") == true }?.forEach(::copyJar)
        }
        if (copyWorlds) resolve(inst.path + "saves", false)?.let { saves ->
            val dest = resolve(path + "saves", true) ?: error("No se pudo crear saves/")
            for (w in saves.listFiles().filter { it.isDirectory }) {
                val target = dest.createDirectory(w.name ?: continue) ?: continue
                Worlds.copyTree(this, w, target) { p -> progress("Mundo ${w.name}: $p") }
            }
        }

        progress("Agregando el perfil…")
        val (newJson, _) = ServerPacks.addProfile(json, profile?.key?.ifBlank { null }, name.trim().ifBlank { "Un jugador" }, gameDir)
        context.contentResolver.openOutputStream(profilesFile.uri, "wt")!!.use { it.write(newJson.toByteArray()) }
        return path
    }

    private fun countMods(path: List<String>): Int =
        resolve(path + "mods", false)?.listFiles()?.count { isModFile(it) } ?: 0

    private fun isModFile(f: DocumentFile): Boolean =
        f.isFile && (f.name?.endsWith(".jar") == true || f.name?.endsWith(".jar.disabled") == true)

    fun listJars(path: List<String>): List<DocumentFile> =
        resolve(path + "mods", false)?.listFiles()?.filter(::isModFile)?.sortedBy { it.name!!.lowercase() } ?: emptyList()

    fun readBytes(file: DocumentFile): ByteArray =
        context.contentResolver.openInputStream(file.uri)!!.use { it.readBytes() }

    fun openInput(file: DocumentFile): java.io.InputStream =
        context.contentResolver.openInputStream(file.uri) ?: error("No se pudo abrir ${file.name}")

    fun write(file: DocumentFile, write: (java.io.OutputStream) -> Unit) {
        context.contentResolver.openOutputStream(file.uri, "w")!!.use(write)
    }

    /** Opens [file] for writing from scratch ("wt": some providers keep the old tail with plain "w"). */
    fun openOutput(file: DocumentFile): java.io.OutputStream =
        context.contentResolver.openOutputStream(file.uri, "wt") ?: error("No se pudo escribir ${file.name}")

    fun copy(from: DocumentFile, to: DocumentFile) {
        context.contentResolver.openInputStream(from.uri)!!.use { input ->
            context.contentResolver.openOutputStream(to.uri, "w")!!.use { input.copyTo(it) }
        }
    }

    /** A scratch file in the app's cache, for downloads before they go into the mods folder. */
    fun tempFile(name: String): java.io.File = java.io.File(context.cacheDir, "downloads/$name.part")

    fun findMod(path: List<String>, fileName: String): DocumentFile? =
        resolve(path + "mods", false)?.findFile(fileName)

    fun writeMod(path: List<String>, fileName: String, write: (java.io.OutputStream) -> Unit): Boolean {
        val mods = resolve(path + "mods", true) ?: error("No se pudo crear la carpeta mods")
        if (mods.findFile(fileName) != null) return false
        val doc = mods.createFile("application/java-archive", fileName) ?: error("No se pudo crear $fileName")
        try {
            context.contentResolver.openOutputStream(doc.uri, "w")!!.use(write)
        } catch (e: Exception) {
            doc.delete()
            throw e
        }
        return true
    }

    companion object {
        private val FABRIC = Regex("""^fabric-loader-[^-]+-(.+)$""")
        private val QUILT = Regex("""^quilt-loader-[^-]+-(.+)$""")
        private val FORGE = Regex("""^(\d+\.\d+(?:\.\d+)?)-forge.*$""", RegexOption.IGNORE_CASE)
        private val NEOFORGE = Regex("""^neoforge-(\d+)\.(\d+)\.(\d+).*$""", RegexOption.IGNORE_CASE)
        private val VANILLA = Regex("""^\d+\.\d+(?:\.\d+)?$""")
        private val ANY_MC = Regex("""(?<![\d.])(1\.\d+(?:\.\d+)?)(?![\d.])""")

        fun parseVersionId(id: String): Pair<String?, Loader?> {
            FABRIC.find(id)?.let { return it.groupValues[1] to Loader.FABRIC }
            QUILT.find(id)?.let { return it.groupValues[1] to Loader.QUILT }
            FORGE.find(id)?.let { return it.groupValues[1] to Loader.FORGE }
            NEOFORGE.find(id)?.let {
                val (maj, min, patch) = it.destructured
                // NeoForge 20.4.x → MC 1.20.4, 21.0.x → 1.21; from 26.x on it follows MC's own numbering.
                val mc = if (maj.toInt() >= 26) {
                    if (patch == "0") "$maj.$min" else "$maj.$min.$patch"
                } else {
                    if (min == "0") "1.$maj" else "1.$maj.$min"
                }
                return mc to Loader.NEOFORGE
            }
            if (VANILLA.matches(id)) return id to null
            return ANY_MC.find(id)?.groupValues?.get(1) to null
        }
    }
}
