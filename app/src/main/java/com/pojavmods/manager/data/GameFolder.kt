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
            Installation(name, path, profiles.sortedBy { it.loader == null }, countMods(path))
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
                    ProfileInfo(name, versionId, mc, loader)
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
