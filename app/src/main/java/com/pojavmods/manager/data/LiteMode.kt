package com.pojavmods.manager.data

import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject

/** A performance mod the light mode can add (Modrinth, client side, optional on servers). */
data class PerfMod(val id: String, val slug: String, val title: String, val what: String, val experimental: Boolean = false)

/** What the light mode changed in one installation, kept in <gameDir>/.pojavmods-liviano.json. */
data class LiteState(
    val textures: Boolean = false,
    /** Fingerprint of the jars the pack was made from; a different one means the pack is out of date. */
    val packFrom: String? = null,
    /** options.txt values before the quick settings (null value = the key was not there); null = settings off. */
    val settingsBefore: Map<String, String?>? = null,
    /** Mod files the light mode installed or turned back on (as they are named now). */
    val mods: List<String> = emptyList(),
    val modsOn: Boolean = false,
) {
    val settings: Boolean get() = settingsBefore != null
    val anyOn: Boolean get() = textures || settings || modsOn
    val count: Int get() = listOf(textures, settings, modsOn).count { it }

    fun toJson(): String = JSONObject().apply {
        put("textures", textures)
        packFrom?.let { put("packFrom", it) }
        settingsBefore?.let { m -> put("settingsBefore", JSONObject().apply { m.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } }) }
        put("mods", JSONArray(mods))
        put("modsOn", modsOn)
    }.toString(1)

    companion object {
        fun fromJson(s: String): LiteState {
            val o = JSONObject(s)
            val before = o.optJSONObject("settingsBefore")?.let { b ->
                b.keys().asSequence().associateWith { k -> if (b.isNull(k)) null else b.getString(k) }
            }
            val mods = o.optJSONArray("mods")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
            return LiteState(o.optBoolean("textures"), o.optString("packFrom").ifBlank { null }, before, mods, o.optBoolean("modsOn"))
        }
    }
}

data class PackResult(val stats: TextureShrinker.Stats, val fingerprint: String, val failed: List<String>, val withGame: Boolean)

object LiteMode {
    private const val STATE = ".pojavmods-liviano.json"
    private const val OPTIONS = "options.txt"
    /** Copy of options.txt taken the first time the quick settings are applied. */
    const val OPTIONS_BACKUP = "options.txt.antes-del-modo-liviano"

    val PERF_MODS = listOf(
        PerfMod("uXXizFIs", "ferrite-core", "FerriteCore", "Usa menos memoria RAM"),
        PerfMod("nmDcB62a", "modernfix", "ModernFix", "Carga más rápido y usa menos RAM"),
        PerfMod("NNAgCjsB", "entityculling", "EntityCulling", "No dibuja los bichos que no se ven"),
        PerfMod("5ZwdcRci", "immediatelyfast", "ImmediatelyFast", "Dibuja texto y objetos más rápido", experimental = true),
        PerfMod("sk9rgfiA", "embeddium", "Embeddium", "Motor de dibujo más rápido; puede fallar con LTW", experimental = true),
    )

    fun state(folder: GameFolder, path: List<String>): LiteState {
        val f = folder.resolve(path, false)?.findFile(STATE) ?: return LiteState()
        return runCatching { LiteState.fromJson(folder.readBytes(f).decodeToString()) }.getOrDefault(LiteState())
    }

    fun save(folder: GameFolder, path: List<String>, s: LiteState) = writeText(folder, path, STATE, s.toJson())

    fun readOptions(folder: GameFolder, path: List<String>): String =
        folder.resolve(path, false)?.findFile(OPTIONS)?.let { folder.readBytes(it).decodeToString() } ?: ""

    private fun writeOptions(folder: GameFolder, path: List<String>, text: String) = writeText(folder, path, OPTIONS, text)

    /** Quick settings on: keeps a full copy of options.txt (once) and what each key had. */
    fun settingsOn(folder: GameFolder, path: List<String>) {
        val s = state(folder, path)
        if (s.settings) return
        val text = readOptions(folder, path)
        val dir = folder.resolve(path, true) ?: error("No encuentro la carpeta del juego")
        if (text.isNotEmpty() && dir.findFile(OPTIONS_BACKUP) == null) writeText(folder, path, OPTIONS_BACKUP, text)
        val (changed, before) = OptionsTxt.applyLite(text)
        // State first: if writing options.txt fails halfway, turning off still knows what to put back.
        save(folder, path, s.copy(settingsBefore = before))
        writeOptions(folder, path, changed)
    }

    fun settingsOff(folder: GameFolder, path: List<String>) {
        val s = state(folder, path)
        val before = s.settingsBefore ?: return
        writeOptions(folder, path, OptionsTxt.restore(readOptions(folder, path), before))
        save(folder, path, s.copy(settingsBefore = null))
    }

    fun texturesSwitch(folder: GameFolder, path: List<String>, on: Boolean, forge: Boolean, packFrom: String? = null) {
        val s = state(folder, path)
        writeOptions(folder, path, OptionsTxt.withPack(readOptions(folder, path), TextureShrinker.PACK_ID, on, forge))
        save(folder, path, s.copy(textures = on, packFrom = packFrom ?: s.packFrom))
    }

    /** The jars the pack is made from: mods first (they override the game's textures), then the game's jar. */
    fun sourceJars(folder: GameFolder, path: List<String>, mcVersion: String?): Pair<List<DocumentFile>, DocumentFile?> {
        val mods = folder.listJars(path).filter { it.name?.endsWith(".jar") == true }
        val pack = ServerPacks.list(folder, path).flatMap { p ->
            folder.resolve(path + "automodpack" + "modpacks" + p.name + "mods", false)?.listFiles()
                ?.filter { it.isFile && it.name?.endsWith(".jar") == true }.orEmpty()
        }
        val seen = mods.mapNotNull { it.name }.toMutableSet()
        return (mods + pack.filter { seen.add(it.name ?: "") }) to vanillaJar(folder, mcVersion)
    }

    /** versions/<mc>/<mc>.jar in .minecraft (or a copy of it next to a loader version, as Forge installs leave). */
    fun vanillaJar(folder: GameFolder, mcVersion: String?): DocumentFile? {
        val mc = mcVersion ?: return null
        val versions = folder.resolve(folder.minecraftPath + "versions", false) ?: return null
        versions.findFile(mc)?.findFile("$mc.jar")?.takeIf { it.isFile && it.length() > 1_000_000 }?.let { return it }
        return versions.listFiles().filter { it.isDirectory && it.name?.startsWith("$mc-") == true }
            .firstNotNullOfOrNull { d -> d.findFile("$mc.jar")?.takeIf { it.isFile && it.length() > 1_000_000 } }
    }

    fun fingerprint(jars: List<DocumentFile>, vanilla: DocumentFile?): String =
        (jars + listOfNotNull(vanilla)).map { "${it.name}:${it.length()}" }.sorted().joinToString("|").hashCode().toString(16)

    /**
     * Makes resourcepacks/pojavmods-liviano.zip. Written under another name first and swapped at the end,
     * so a cancelled or failed run leaves the previous pack as it was.
     */
    fun buildPack(
        folder: GameFolder, path: List<String>, mcVersion: String?,
        cancelled: () -> Boolean, progress: (String, Float) -> Unit,
    ): PackResult {
        val (jars, vanilla) = sourceJars(folder, path, mcVersion)
        if (vanilla == null && jars.isEmpty()) error("No encontré el juego (versions/$mcVersion) ni mods de donde sacar texturas")
        val all = jars + listOfNotNull(vanilla)
        val packs = folder.resolve(path + "resourcepacks", true) ?: error("No se pudo crear la carpeta resourcepacks")
        val tmpName = TextureShrinker.PACK_FILE + ".part"
        packs.findFile(tmpName)?.delete()
        val tmp = packs.createFile("application/octet-stream", tmpName) ?: error("No se pudo crear el paquete")
        val failed = mutableListOf<String>()
        val stats = try {
            folder.openOutput(tmp).use { out ->
                TextureShrinker.PackWriter(out).use { w ->
                    all.forEachIndexed { i, jar ->
                        val label = if (jar == vanilla) "Minecraft" else jar.name!!.removeSuffix(".jar")
                        progress("$label (${i + 1} de ${all.size})", i.toFloat() / all.size)
                        try {
                            folder.openInput(jar).use { input ->
                                w.addJar(input, cancelled) { n -> if (n % 50 == 0) progress("$label: $n texturas (${i + 1} de ${all.size})", i.toFloat() / all.size) }
                            }
                        } catch (e: InterruptedException) {
                            throw e
                        } catch (e: Exception) {
                            failed += label
                        }
                    }
                    w.stats
                }
            }
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
        progress("Guardando el paquete…", 1f)
        packs.findFile(TextureShrinker.PACK_FILE)?.delete()
        if (!tmp.renameTo(TextureShrinker.PACK_FILE)) error("No se pudo guardar el paquete")
        return PackResult(stats, fingerprint(jars, vanilla), failed, vanilla != null)
    }

    private fun writeText(folder: GameFolder, path: List<String>, name: String, text: String) {
        val dir = folder.resolve(path, true) ?: error("No encuentro la carpeta del juego")
        val f = dir.findFile(name) ?: dir.createFile("application/octet-stream", name) ?: error("No se pudo escribir $name")
        folder.openOutput(f).use { it.write(text.toByteArray()) }
    }
}
