package com.pojavmods.manager.data

import androidx.documentfile.provider.DocumentFile
import java.io.DataInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream

/** A world in saves/ (or a backup of one): its name, when it was played, and the mods it was last saved with. */
data class WorldInfo(
    val dirName: String,
    val levelName: String,
    val lastPlayed: Long,
    /** Mod id → version recorded by Forge/NeoForge in level.dat; empty on Fabric or when unreadable. */
    val mods: Map<String, String>,
    val levelOk: Boolean,
    val hasOld: Boolean,
    val oldOk: Boolean,
    val isBackup: Boolean,
    /** Minecraft version that last saved it («1.20.1»), from Data.Version.Name. */
    val version: String? = null,
)

/** One difference between the mods a world was saved with and the installed ones. */
data class WorldModDiff(val modId: String, val savedWith: String, val installed: String?, val major: Boolean, val mod: InstalledMod?)

/** An update or version change that can break a world saved with another version of the mod. */
data class WorldRisk(val mod: InstalledMod, val file: ModFile, val world: String, val savedWith: String, val downgrade: Boolean) {
    val text: String
        get() = "${mod.name} → ${file.versionName}: el mundo «$world» se guardó con $savedWith" +
            if (downgrade) " (más nueva: bajar de versión puede romperlo)" else " (otra versión mayor)"
}

object WorldGuard {
    /**
     * Worlds (not backups) that were last saved with a version of the mod that [pairs] would change in a
     * risky way: to another major version, or below the one the world used.
     */
    fun check(pairs: List<Pair<InstalledMod, ModFile>>, worlds: List<WorldInfo>, mc: String?): List<WorldRisk> {
        val out = mutableListOf<WorldRisk>()
        for ((mod, file) in pairs) {
            val ids = (mod.jar?.modIds.orEmpty() + mod.jar?.provided?.keys.orEmpty()).distinct()
            if (ids.isEmpty()) continue
            for (w in worlds) {
                if (w.isBackup) continue
                val id = ids.firstOrNull { it in w.mods } ?: continue
                val saved = w.mods.getValue(id)
                val major = Versions.isMajorJump(saved, file.versionName, mc)
                val down = !major && (Versions.compareMod(file.versionName, saved, mc) ?: 0) < 0
                if (major || down) out += WorldRisk(mod, file, w.levelName, saved, down)
            }
        }
        return out
    }
}

object Worlds {
    const val BACKUPS = "respaldos_mundos"

    fun list(folder: GameFolder, inst: Installation): List<WorldInfo> {
        fun scan(dir: String, backup: Boolean) = folder.resolve(inst.path + dir, false)?.listFiles()
            ?.filter { it.isDirectory && it.findFile("level.dat") != null || it.isDirectory && it.findFile("level.dat_old") != null }
            ?.map { read(folder, it, backup) }.orEmpty()
        return scan("saves", false).sortedByDescending { it.lastPlayed } +
            scan(BACKUPS, true).sortedByDescending { it.dirName }
    }

    private fun read(folder: GameFolder, dir: DocumentFile, backup: Boolean): WorldInfo {
        val level = dir.findFile("level.dat")?.let { runCatching { Nbt.read(folder.readBytes(it)) }.getOrNull() }
        val oldDoc = dir.findFile("level.dat_old")
        val old = oldDoc?.let { runCatching { Nbt.read(folder.readBytes(it)) }.getOrNull() }
        val src = level ?: old
        val data = (src?.get("Data") as? Map<*, *>)
        return WorldInfo(
            dirName = dir.name ?: "?",
            levelName = (data?.get("LevelName") as? String)?.ifBlank { null } ?: dir.name ?: "?",
            lastPlayed = (data?.get("LastPlayed") as? Long) ?: dir.lastModified(),
            mods = src?.let { modList(it) }.orEmpty(),
            levelOk = level != null,
            hasOld = oldDoc != null,
            oldOk = old != null,
            isBackup = backup,
            version = (data?.get("Version") as? Map<*, *>)?.get("Name") as? String,
        )
    }

    /** Finds Forge's LoadingModList (a list of {ModId, ModVersion}) wherever it is in level.dat. */
    private fun modList(root: Any?): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun walk(x: Any?) {
            when (x) {
                is Map<*, *> -> {
                    val id = x["ModId"] as? String
                    val v = x["ModVersion"] as? String
                    if (id != null && v != null) out[id] = v else x.values.forEach { walk(it) }
                }
                is List<*> -> x.forEach { walk(it) }
            }
        }
        walk(root)
        return out
    }

    fun diff(world: WorldInfo, mods: List<InstalledMod>, mc: String?): List<WorldModDiff> {
        val skip = setOf("minecraft", "forge", "neoforge", "fml", "mcp")
        val active = mods.filter { it.enabled }
        return world.mods.filterKeys { it !in skip }.mapNotNull { (id, saved) ->
            val m = active.firstOrNull { it.jar?.provided?.containsKey(id) == true }
            val installed = m?.jar?.provided?.get(id) ?: m?.jar?.version
            when {
                m == null -> WorldModDiff(id, saved, null, false, mods.firstOrNull { it.jar?.provided?.containsKey(id) == true })
                installed != null && installed != saved -> WorldModDiff(id, saved, installed, Versions.isMajorJump(saved, installed, mc), m)
                else -> null
            }
        }.sortedWith(compareBy({ it.installed != null }, { !it.major }))
    }

    /** Copies a world folder into respaldos_mundos/ and returns the backup's folder name. */
    fun backup(folder: GameFolder, inst: Installation, world: WorldInfo, progress: (String) -> Unit): String {
        val src = folder.resolve(inst.path + "saves" + world.dirName, false) ?: error("No encuentro el mundo ${world.dirName}")
        val dest = folder.resolve(inst.path + BACKUPS, true) ?: error("No se pudo crear la carpeta de respaldos")
        val name = "${world.dirName} - ${SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).format(Date())}"
        val target = dest.createDirectory(name) ?: error("No se pudo crear el respaldo")
        copyTree(folder, src, target, progress)
        return name
    }

    /** Copies a backup back into saves/ as a new world, never over an existing one. */
    fun restoreBackup(folder: GameFolder, inst: Installation, backup: WorldInfo, progress: (String) -> Unit): String {
        val src = folder.resolve(inst.path + BACKUPS + backup.dirName, false) ?: error("No encuentro el respaldo")
        val saves = folder.resolve(inst.path + "saves", true) ?: error("No encuentro saves/")
        var name = "${backup.dirName} (restaurado)"
        var i = 2
        while (saves.findFile(name) != null) name = "${backup.dirName} (restaurado $i)".also { i++ }
        val target = saves.createDirectory(name) ?: error("No se pudo crear el mundo")
        copyTree(folder, src, target, progress)
        return name
    }

    /**
     * The world whose level.dat a new world is based on: the most recently played one saved with the installation's
     * Minecraft version (any readable one when the version is unknown); null → the level.dat that ships with the app.
     */
    fun baseFor(worlds: List<WorldInfo>, mc: String?): WorldInfo? =
        worlds.filter { !it.isBackup && it.levelOk && it.version != null && (mc.isNullOrBlank() || it.version == mc) }
            .maxByOrNull { it.lastPlayed }

    /**
     * Creates saves/<name>/level.dat for a new flat world, never over an existing world. Returns the folder name and
     * whether [base] could be used (when its level.dat does not work as a base, the embedded one is used).
     */
    fun create(folder: GameFolder, inst: Installation, w: NewWorld, base: WorldInfo?): Pair<String, Boolean> {
        val saves = folder.resolve(inst.path + "saves", true) ?: error("No se pudo abrir saves/")
        val baseBytes = base?.let { b ->
            saves.findFile(b.dirName)?.findFile("level.dat")?.let { folder.readBytes(it) }
        }
        val fromBase = baseBytes?.let { runCatching { WorldMaker.build(it, w) }.getOrNull() }
        val bytes = fromBase ?: WorldMaker.build(null, w)
        val name = WorldMaker.uniqueDirName(w.name, saves.listFiles().mapNotNull { it.name })
        val dir = saves.createDirectory(name) ?: error("No se pudo crear la carpeta del mundo")
        try {
            val file = dir.createFile("application/octet-stream", "level.dat") ?: error("No se pudo crear level.dat")
            folder.write(file) { it.write(bytes) }
            // Read it back: a world that does not open is worse than none.
            NbtIO.read(folder.readBytes(file))
        } catch (e: Exception) {
            dir.delete()
            throw e
        }
        return (dir.name ?: name) to (fromBase != null)
    }

    /** Puts level.dat_old in place of a damaged level.dat; the damaged one is kept as level.dat_dañado. */
    fun restoreOldLevel(folder: GameFolder, inst: Installation, world: WorldInfo) {
        val dir = folder.resolve(inst.path + "saves" + world.dirName, false) ?: error("No encuentro el mundo")
        val old = dir.findFile("level.dat_old") ?: error("Este mundo no tiene level.dat_old")
        dir.findFile("level.dat")?.let { cur ->
            dir.findFile("level.dat_dañado")?.delete()
            if (!cur.renameTo("level.dat_dañado")) error("No se pudo apartar el level.dat dañado")
        }
        val fresh = dir.createFile("application/octet-stream", "level.dat") ?: error("No se pudo crear level.dat")
        folder.copy(old, fresh)
    }

    fun copyTree(folder: GameFolder, src: DocumentFile, dest: DocumentFile, progress: (String) -> Unit) {
        var n = 0
        fun rec(s: DocumentFile, d: DocumentFile) {
            for (f in s.listFiles()) {
                val name = f.name ?: continue
                if (f.isDirectory) {
                    rec(f, d.createDirectory(name) ?: error("No se pudo crear $name"))
                } else {
                    if (name == "session.lock") continue
                    val out = d.createFile("application/octet-stream", name) ?: error("No se pudo crear $name")
                    folder.copy(f, out)
                    if (++n % 10 == 0) progress("Copiando… $n archivos")
                }
            }
        }
        rec(src, dest)
        progress("Copiados $n archivos")
    }
}

/** Minimal reader for Minecraft's gzipped NBT: compounds → Map, lists → List, numbers and strings as Kotlin values. */
object Nbt {
    fun read(bytes: ByteArray): Map<String, Any?> {
        val input = DataInputStream(GZIPInputStream(bytes.inputStream()).buffered())
        val type = input.readByte().toInt()
        require(type == 10) { "level.dat no empieza con un compuesto" }
        input.readUTF()
        @Suppress("UNCHECKED_CAST")
        return payload(input, 10) as Map<String, Any?>
    }

    private fun payload(i: DataInputStream, type: Int): Any? = when (type) {
        1 -> i.readByte()
        2 -> i.readShort()
        3 -> i.readInt()
        4 -> i.readLong()
        5 -> i.readFloat()
        6 -> i.readDouble()
        7 -> ByteArray(i.readInt()).also { i.readFully(it) }.size
        8 -> i.readUTF()
        9 -> {
            val t = i.readByte().toInt()
            val n = i.readInt()
            List(maxOf(n, 0)) { payload(i, t) }
        }
        10 -> buildMap {
            while (true) {
                val t = i.readByte().toInt()
                if (t == 0) break
                val name = i.readUTF()
                put(name, payload(i, t))
            }
        }
        11 -> { val n = i.readInt(); repeat(n) { i.readInt() }; n }
        12 -> { val n = i.readInt(); repeat(n) { i.readLong() }; n }
        else -> error("Etiqueta NBT desconocida $type")
    }
}
