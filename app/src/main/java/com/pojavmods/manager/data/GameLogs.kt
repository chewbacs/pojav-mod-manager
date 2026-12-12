package com.pojavmods.manager.data

import androidx.documentfile.provider.DocumentFile

/** What a game log says went wrong, in plain words. */
data class LogFinding(
    val title: String, val detail: String, val missingModId: String? = null, val requester: String? = null,
    /** The requester needs [missingModId] without declaring it (seen as a missing class): worth remembering. */
    val undeclared: Boolean = false,
)

/** "Can't keep up!" warnings: the game (its internal server) could not run at full speed. */
data class LagReport(val count: Int, val maxMs: Long, val totalMs: Long) {
    val heavy: Boolean get() = maxMs >= 10_000 || count >= 10
}

data class LogReport(
    val fileName: String,
    val modified: Long,
    val findings: List<LogFinding>,
    /** The most relevant error lines, for a screenshot or to read. */
    val excerpt: String,
    val text: String,
    val lag: LagReport? = null,
)

/** Reads the last game logs (PojavLauncher's latestlog.txt, the instance's latest.log and crash reports) and explains them. */
object GameLogs {
    private const val MAX = 8 * 1024 * 1024

    fun latest(folder: GameFolder, inst: Installation): LogReport? {
        val candidates = buildList {
            folder.resolve(emptyList(), false)?.findFile("latestlog.txt")?.let { add(it) }
            folder.resolve(inst.path + "logs", false)?.findFile("latest.log")?.let { add(it) }
            folder.resolve(inst.path + "crash-reports", false)?.listFiles()
                ?.filter { it.isFile && it.name?.endsWith(".txt") == true }
                ?.maxByOrNull { it.lastModified() }?.let { add(it) }
        }.filter { it.length() > 0 }
        val newest = candidates.maxByOrNull { it.lastModified() } ?: return null
        // Files written during the same launch (within 10 minutes of the newest) say different parts of the story.
        val same = candidates.filter { newest.lastModified() - it.lastModified() < 10 * 60_000 }
            .sortedByDescending { it.name?.startsWith("crash-") == true }
        val texts = same.map { it to read(folder, it) }
        val all = texts.joinToString("\n") { it.second }
        val findings = analyze(all)
        return LogReport(
            fileName = same.joinToString { it.name ?: "" },
            modified = newest.lastModified(),
            findings = findings,
            excerpt = excerpt(texts.first { it.first == newest }.second),
            text = texts.joinToString("\n\n") { (f, t) -> "===== ${f.name} =====\n$t" },
            lag = texts.mapNotNull { lag(it.second) }.maxByOrNull { it.count },
        )
    }

    private fun read(folder: GameFolder, f: DocumentFile): String {
        val bytes = folder.readBytes(f)
        val b = if (bytes.size > MAX) bytes.copyOfRange(bytes.size - MAX, bytes.size) else bytes
        return b.decodeToString()
    }

    private val CANT_KEEP_UP = Regex("""Can't keep up! Is the server overloaded\? Running (\d+)ms or (\d+) ticks behind""")

    /** Repeated "Can't keep up!" (twice or more) in one log; null when it's not there or happened once (normal while loading). */
    fun lag(text: String): LagReport? {
        val ms = CANT_KEEP_UP.findAll(text).mapNotNull { it.groupValues[1].toLongOrNull() }.toList()
        if (ms.size < 2) return null
        return LagReport(ms.size, ms.max(), ms.sum())
    }

    /** The biggest enabled mods, the usual suspects when the game can't keep up. */
    fun heaviest(mods: List<InstalledMod>, n: Int = 5): List<InstalledMod> =
        mods.filter { it.enabled && it.size > 0 && !it.fromServer }.sortedByDescending { it.size }.take(n)

    private val FORGE_MISSING = Regex("""Mod ID: '([^']+)', Requested by: '([^']+)', Expected range: '([^']*)', Actual version: '([^']*)'""")
    private val FABRIC_REQUIRES = Regex("""Mod '([^']+)' \(([^)]+)\) \S+ requires (?:version \S+|any version|version (?:[^ ]+ or later)) of(?: mod)? '?([^',]+?)'? \(?([a-z0-9_\-]*)\)?,? which is missing""")
    private val FABRIC_REQUIRES2 = Regex("""- Mod '([^']+)' \(([^)]+)\) [^\n]*? requires [^\n]*? of '?([^'(\n]+?)'? ?\(([a-z0-9_\-]+)\)[^\n]*?(missing|but only the wrong version is present)""")
    private val SUSPECTED = Regex("""Suspected Mods?:\s*(.+)""")
    private val FAILED_TO_LOAD = Regex("""([A-Za-z0-9 '’:&_\-]+?) \(([a-z0-9_\-]+)\) (?:has )?(?:failed to load correctly|encountered an error during the \w+ event phase)""")
    private val MIXIN_MOD = Regex("""mixin\S*?\.json:\S+ from mod (\S+)""")
    private val DESCRIPTION = Regex("""(?m)^Description: (.+)$""")
    private val DUPLICATE = Regex("""Found duplicate mods?|Duplicate mods found|duplicate mod ids""", RegexOption.IGNORE_CASE)
    private val MISSING_CLASS = Regex("""(?:NoClassDefFoundError|ClassNotFoundException)(?::|\s+)\s*(?:Could not initialize class )?([A-Za-z_$][\w$]*(?:[./][\w$]+)+)""")
    private val FAILED_ID = Regex("""(?:([A-Za-z0-9 '’:&_\-]+?) \(([a-z0-9_\-]+)\)|\b([a-z0-9_\-]+)) (?:has )?(?:failed to load correctly|encountered an error during)""")
    private val MOD_CONTEXT = Regex("""ModID: ([a-z0-9_\-]+)|-- MOD ([a-z0-9_\-]+) --""")
    private val WRONG_JAVA = Regex("""UnsupportedClassVersionError|has been compiled by a more recent version of the Java Runtime""")

    fun analyze(text: String): List<LogFinding> {
        val out = mutableListOf<LogFinding>()
        val seen = mutableSetOf<String>()
        fun add(f: LogFinding) { if (seen.add(f.title)) out += f }

        FORGE_MISSING.findAll(text).forEach { m ->
            val (id, by, range, actual) = m.destructured
            if (id == "minecraft" || id == "forge" || id == "neoforge") {
                add(LogFinding("$by no es para esta versión", "Pide $id $range y hay $actual."))
            } else if (actual.contains("MISSING", true)) {
                add(LogFinding("$by necesita «$id»", "No está instalado (o está desactivado).", id, by))
            } else {
                add(LogFinding("$by necesita otra versión de «$id»", "Pide $range y está la $actual. Actualiza $id o cambia $by.", id, by))
            }
        }
        (FABRIC_REQUIRES.findAll(text) + FABRIC_REQUIRES2.findAll(text)).forEach { m ->
            val by = m.groupValues[1]
            val name = m.groupValues[3].trim()
            val id = m.groupValues[4].ifBlank { name }
            add(LogFinding("$by necesita «$name»", "Falta o no es la versión correcta.", id, by))
        }
        missingClasses(text).forEach(::add)
        if (DUPLICATE.containsMatchIn(text)) add(LogFinding("Hay mods repetidos", "Dos archivos del mismo mod. Usa «Reparar» para dejar uno."))
        if (text.contains("java.lang.OutOfMemoryError") || text.contains("GC overhead limit exceeded")) {
            add(LogFinding("Se quedó sin memoria", "Sube la RAM asignada en PojavLauncher (Ajustes → Memoria) o quita mods pesados."))
        }
        if (WRONG_JAVA.containsMatchIn(text)) {
            add(LogFinding("Java equivocado", "Un mod necesita un Java más nuevo. En PojavLauncher, en el perfil, elige Java 17 o 21."))
        }
        MIXIN_MOD.findAll(text).map { it.groupValues[1] }.distinct().take(3).forEach { mod ->
            add(LogFinding("Choque de mods en «$mod»", "Un mixin de $mod falló: suele ser un mod incompatible con otro o de otra versión. Prueba desactivando $mod."))
        }
        FAILED_TO_LOAD.findAll(text).map { it.groupValues[1].trim() to it.groupValues[2] }.distinct().take(3).forEach { (name, id) ->
            if (out.none { it.requester == id || it.title.startsWith(name) }) {
                add(LogFinding("$name ($id) no pudo cargar", "Mira la causa abajo; si dice NoClassDefFoundError le falta otro mod, o es de otra versión."))
            }
        }
        SUSPECTED.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("NONE", true) && !it.startsWith("Unknown", true) }?.let {
            add(LogFinding("El reporte sospecha de: $it", "Desactiva ese mod y vuelve a probar."))
        }
        if (out.isEmpty()) DESCRIPTION.find(text)?.groupValues?.get(1)?.let {
            add(LogFinding("El juego se cerró: $it", "No reconozco la causa exacta: revisa el detalle o comparte el log."))
        }
        return out
    }

    /**
     * NoClassDefFoundError / ClassNotFoundException for a class of another mod (e.g. mezz/jei/… → JEI):
     * the mod that failed (named just before the error) needs that one, even if it never declared it.
     */
    fun missingClasses(text: String): List<LogFinding> {
        val out = linkedMapOf<String, LogFinding>()
        val unknown = linkedSetOf<String>()
        // Places where the log names the mod that failed: (position, mod id, display name).
        val failures = (FAILED_ID.findAll(text).map { f ->
            val id = f.groupValues[2].ifBlank { f.groupValues[3] }
            Triple(f.range.first, id, f.groupValues[1].substringAfterLast(": ").trim().ifBlank { null })
        } + MOD_CONTEXT.findAll(text).map { f ->
            Triple(f.range.first, f.groupValues[1].ifBlank { f.groupValues[2] }, null)
        }).sortedBy { it.first }.toList()
        val names = failures.mapNotNull { (_, id, name) -> name?.let { id to it } }.toMap()
        for (m in MISSING_CLASS.findAll(text)) {
            val cls = m.groupValues[1].replace('.', '/')
            if (DepLookup.isPlatform(cls)) continue
            val owner = DepLookup.ownerOf(cls)
            if (owner == null) {
                unknown += cls.substringBeforeLast('/').replace('/', '.')
                continue
            }
            // Who failed: the nearest mention before the error (or just after it), if close enough.
            val at = m.range.first
            val f = failures.lastOrNull { it.first < at && at - it.first < 4000 }
                ?: failures.firstOrNull { it.first > at && it.first - at < 1500 }
            val byId = f?.second?.takeIf { it != owner.modId }
            val byName = byId?.let { names[it] ?: it }
            val existing = out.keys.filter { it.startsWith("${owner.modId}|") }
            if ("${owner.modId}|$byId" in out) continue
            if (byId == null && existing.isNotEmpty()) continue
            if (byId != null) out.remove("${owner.modId}|null")
            out["${owner.modId}|$byId"] = LogFinding(
                "${byName ?: "Un mod"} necesita «${owner.name}»",
                "Falta la clase ${cls.substringAfterLast('/')} de ${owner.name}: no está instalado " +
                    "(el mod no lo declara como dependencia, por eso no se instaló solo).",
                owner.modId, byId, undeclared = byId != null,
            )
        }
        val list = out.values.toMutableList()
        unknown.take(2).forEach { pkg ->
            list += LogFinding("Falta una librería ($pkg)",
                "Un mod usa clases de otro mod que no está instalado. Busca qué mod trae «$pkg» o desactiva el que falla.")
        }
        return list
    }

    /** The first error block of the log (exception and its causes), or the tail. */
    fun excerpt(text: String): String {
        val lines = text.lines()
        val start = lines.indexOfFirst {
            it.contains("Missing or unsupported mandatory dependencies") || it.contains("Incompatible mods found") ||
                it.contains("---- Minecraft Crash Report ----") || it.contains("has failed to load correctly") || it.contains("NoClassDefFoundError") ||
                (it.contains("Exception") && (it.contains("ERROR") || it.contains("FATAL") || it.startsWith("Caused by")))
        }
        val from = if (start >= 0) maxOf(0, start - 2) else maxOf(0, lines.size - 40)
        return lines.drop(from).take(40).joinToString("\n") { it.take(300) }.trim()
    }
}
