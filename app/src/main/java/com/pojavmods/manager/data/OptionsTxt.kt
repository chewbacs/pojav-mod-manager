package com.pojavmods.manager.data

import org.json.JSONArray

/**
 * Edits Minecraft's options.txt («key:value» per line) touching only the keys asked for: every other
 * line, its order and unknown keys stay as they were.
 */
object OptionsTxt {
    /** The quick settings of the light mode (Minecraft 1.20.1 keys and values). */
    val LITE: Map<String, String> = linkedMapOf(
        "renderDistance" to "6",
        "simulationDistance" to "5",
        "graphicsMode" to "0", // fast
        "renderClouds" to "\"false\"",
        "particles" to "2", // minimal
        "ao" to "false", // smooth lighting
        "mipmapLevels" to "0",
        "entityDistanceScaling" to "0.5",
        "entityShadows" to "false",
        "biomeBlendRadius" to "0",
        "enableVsync" to "false",
        // A weak phone rarely reaches more; capping it leaves CPU to the game's own server («Can't keep up!»).
        "maxFps" to "30",
    )

    fun get(text: String, key: String): String? =
        text.lineSequence().firstNotNullOfOrNull { line -> line.split(':', limit = 2).takeIf { it.size == 2 && it[0] == key }?.get(1) }

    /** Sets each key to its value (null removes the line); keys not there yet go at the end. */
    fun set(text: String, changes: Map<String, String?>): String {
        val left = changes.toMutableMap()
        val lines = text.lines().let { if (it.lastOrNull() == "") it.dropLast(1) else it }
        val out = mutableListOf<String>()
        for (line in lines) {
            val key = line.split(':', limit = 2).takeIf { it.size == 2 }?.get(0)
            if (key != null && key in changes) {
                if (key !in left) continue // a repeated key: keep only the first
                val v = left.remove(key)
                if (v != null) out += "$key:$v"
            } else {
                out += line
            }
        }
        left.forEach { (k, v) -> if (v != null) out += "$k:$v" }
        return out.joinToString("\n", postfix = "\n")
    }

    /** Applies [LITE]; returns the new text and what each key had before (null = it was not there). */
    fun applyLite(text: String): Pair<String, Map<String, String?>> {
        val before = LITE.keys.associateWith { get(text, it) }
        return set(text, LITE) to before
    }

    /** Puts back what [applyLite] changed. */
    fun restore(text: String, before: Map<String, String?>): String = set(text, before)

    /** The enabled resource packs, bottom to top. */
    fun resourcePacks(text: String): List<String>? = get(text, "resourcePacks")?.let { v ->
        runCatching { JSONArray(v).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
    }

    /**
     * Turns [pack] on (on top of every other pack) or off. If options.txt has no list yet, the game's
     * defaults go first ([forge]: also the mods' own resources, which must stay below this pack).
     */
    fun withPack(text: String, pack: String, enabled: Boolean, forge: Boolean): String {
        val current = resourcePacks(text) ?: if (forge) listOf("vanilla", "mod_resources") else listOf("vanilla")
        val list = current.filter { it != pack } + if (enabled) listOf(pack) else emptyList()
        val incompatible = get(text, "incompatibleResourcePacks")?.let { v ->
            runCatching { JSONArray(v).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
        }
        val changes = mutableMapOf<String, String?>("resourcePacks" to json(list))
        if (incompatible != null && pack in incompatible) changes["incompatibleResourcePacks"] = json(incompatible - pack)
        return set(text, changes)
    }

    private fun json(list: List<String>) = list.joinToString(",", "[", "]") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
}
