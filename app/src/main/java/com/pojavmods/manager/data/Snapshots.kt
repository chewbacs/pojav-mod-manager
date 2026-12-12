package com.pojavmods.manager.data

import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A restore point: which files were in mods/ before a change, plus a copy of the ones the change
 * replaced or deleted (only those: unchanged jars are not copied, to save space).
 */
data class RestorePoint(
    val id: String,
    val label: String,
    val created: Long,
    /** "toggle" for enable/disable (consecutive ones are merged), "change" for the rest. */
    val kind: String,
    val files: List<String>,
    val saved: List<String>,
    /** The app's own record of where each file came from (fileName → "SOURCE:projectId"). */
    val manifest: Map<String, String>,
) {
    fun toJson(): String = JSONObject()
        .put("label", label).put("created", created).put("kind", kind)
        .put("files", JSONArray(files)).put("saved", JSONArray(saved))
        .put("manifest", JSONObject(manifest as Map<*, *>)).toString(1)

    companion object {
        fun fromJson(id: String, s: String): RestorePoint {
            val o = JSONObject(s)
            fun arr(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
            val m = o.optJSONObject("manifest") ?: JSONObject()
            return RestorePoint(id, o.optString("label"), o.optLong("created"), o.optString("kind", "change"),
                arr("files"), arr("saved"), m.keys().asSequence().associateWith { m.getString(it) })
        }
    }
}

/** What going back to a restore point does to the mods folder. */
data class RestorePlan(
    /** Files toggled since: current name → name it had. */
    val rename: List<Pair<String, String>>,
    /** Files added since. */
    val delete: List<String>,
    /** Files replaced or deleted since, copied back from the point. */
    val copyBack: List<String>,
    /** Files that were there and can't be brought back (no copy). */
    val lost: List<String>,
) {
    val isEmpty: Boolean get() = rename.isEmpty() && delete.isEmpty() && copyBack.isEmpty()

    companion object {
        /** Compares the folder now ([current]) with the point's [before] list; [saved] are the copies the point holds. */
        fun compute(before: List<String>, saved: Set<String>, current: List<String>): RestorePlan {
            val beforeSet = before.toSet()
            val currentSet = current.toSet()
            val gone = before.filter { it !in currentSet }.toMutableList()
            val rename = mutableListOf<Pair<String, String>>()
            val delete = mutableListOf<String>()
            for (name in current) {
                if (name in beforeSet) continue
                val twin = if (name.endsWith(".disabled")) name.removeSuffix(".disabled") else "$name.disabled"
                if (twin in gone && twin !in saved) {
                    rename += name to twin
                    gone -= twin
                } else {
                    delete += name
                }
            }
            val copyBack = gone.filter { it in saved }
            return RestorePlan(rename, delete, copyBack, gone.filter { it !in saved })
        }

        /** Points to delete so only the newest [keep] stay (ids sort by date). */
        fun prune(ids: List<String>, keep: Int): List<String> = ids.sortedDescending().drop(keep)
    }
}

/** Restore points of an installation, in <gameDir>/.pojavmods-backups/<date>/. */
object Snapshots {
    const val DIR = ".pojavmods-backups"
    const val KEEP = 5
    private const val META = "punto.json"
    /** Toggles this close together go into one point. */
    private const val MERGE_MS = 2 * 60_000L

    /**
     * Saves the state of mods/ before a change. [willRemove]: files the change will replace or delete;
     * only those are copied. Returns the point, or null when merged into the previous toggle point.
     */
    fun create(
        folder: GameFolder, prefs: Prefs, path: List<String>, label: String,
        willRemove: Collection<String> = emptyList(), kind: String = "change", progress: (String) -> Unit = {},
    ): RestorePoint? {
        val now = System.currentTimeMillis()
        if (kind == "toggle" && willRemove.isEmpty()) {
            list(folder, path).firstOrNull()?.let { last ->
                if (last.kind == "toggle" && now - last.created < MERGE_MS) return null
            }
        }
        val files = folder.listJars(path).mapNotNull { it.name }
        val root = folder.resolve(path + DIR, true) ?: error("No se pudo crear la carpeta de respaldos")
        var id = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date(now))
        var n = 2
        while (root.findFile(id) != null) id = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date(now)) + "_" + n++
        val dir = root.createDirectory(id) ?: error("No se pudo crear el punto de restauración")
        id = dir.name ?: id // the provider may rename it if the name is taken
        val saved = mutableListOf<String>()
        try {
            for (name in willRemove.distinct()) {
                val src = folder.findMod(path, name) ?: continue
                progress("Guardando copia de $name…")
                val out = dir.createFile("application/octet-stream", name) ?: error("No se pudo copiar $name")
                folder.copy(src, out)
                saved += name
            }
            val point = RestorePoint(id, label, now, kind, files, saved, prefs.manifest(path))
            writeText(folder, dir, META, point.toJson())
            prune(folder, path)
            return point
        } catch (e: Exception) {
            dir.delete()
            throw e
        }
    }

    /** Newest first. */
    fun list(folder: GameFolder, path: List<String>): List<RestorePoint> {
        val root = folder.resolve(path + DIR, false) ?: return emptyList()
        return root.listFiles().filter { it.isDirectory }.mapNotNull { dir ->
            val meta = dir.findFile(META) ?: return@mapNotNull null
            runCatching { RestorePoint.fromJson(dir.name!!, folder.readBytes(meta).decodeToString()) }.getOrNull()
        }.sortedByDescending { it.id }
    }

    fun plan(folder: GameFolder, path: List<String>, point: RestorePoint): RestorePlan =
        RestorePlan.compute(point.files, point.saved.toSet(), folder.listJars(path).mapNotNull { it.name })

    /** Puts mods/ back as it was at [point], then deletes the point (going back again uses the one before). */
    fun restore(folder: GameFolder, prefs: Prefs, path: List<String>, point: RestorePoint, progress: (String) -> Unit): RestorePlan {
        val plan = plan(folder, path, point)
        val dir = folder.resolve(path + DIR + point.id, false) ?: error("No encuentro el punto de restauración")
        for ((from, to) in plan.rename) {
            progress("Volviendo $to…")
            val doc = folder.findMod(path, from) ?: continue
            if (!doc.renameTo(to)) error("No se pudo renombrar $from")
        }
        for (name in plan.copyBack) {
            progress("Recuperando $name…")
            val src = dir.findFile(name) ?: error("Falta la copia de $name")
            folder.writeMod(path, name) { out -> folder.openInput(src).use { it.copyTo(out) } }
        }
        for (name in plan.delete) {
            progress("Quitando $name…")
            folder.findMod(path, name)?.delete()
        }
        prefs.setManifest(path, point.manifest)
        dir.delete()
        return plan
    }

    private fun prune(folder: GameFolder, path: List<String>) {
        val root = folder.resolve(path + DIR, false) ?: return
        val dirs = root.listFiles().filter { it.isDirectory }
        val drop = RestorePlan.prune(dirs.mapNotNull { it.name }, KEEP).toSet()
        dirs.filter { it.name in drop }.forEach { it.delete() }
    }

    private fun writeText(folder: GameFolder, dir: DocumentFile, name: String, text: String) {
        val f = dir.createFile("application/json", name) ?: error("No se pudo escribir $name")
        folder.write(f) { it.write(text.toByteArray()) }
    }
}
