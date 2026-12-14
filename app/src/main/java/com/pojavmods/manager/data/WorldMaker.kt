package com.pojavmods.manager.data

import kotlin.random.Random

/** One layer of a flat world, from the bottom up. */
data class Layer(val block: String, val height: Int)

/** Ready-made flat worlds (most follow Minecraft 1.20.1's own presets). */
enum class WorldTemplate(
    val label: String,
    /** Short name for the template buttons, so that all fit in two rows on a narrow phone. */
    val chip: String,
    val hint: String,
    val layers: List<Layer>,
    val biome: String,
    /** Structure sets generated when «con estructuras» is on. */
    val structureSets: List<String>,
    val features: Boolean,
) {
    CLASSIC("Plano clásico", "Clásico", "Pasto sobre 2 de tierra", listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:dirt", 2), Layer("minecraft:grass_block", 1)),
        "minecraft:plains", listOf("minecraft:villages"), false),
    REDSTONE("Sueño redstone", "Redstone", "Arenisca lisa, sin estructuras", listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:stone", 3), Layer("minecraft:sandstone", 116)),
        "minecraft:desert", emptyList(), false),
    STONE("Solo piedra", "Piedra", "Piedra hasta la altura 0", listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:stone", 63)),
        "minecraft:plains", listOf("minecraft:villages"), false),
    DESERT("Desierto", "Desierto", "Arena y arenisca", listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:stone", 3), Layer("minecraft:sandstone", 52), Layer("minecraft:sand", 8)),
        "minecraft:desert", listOf("minecraft:villages", "minecraft:desert_pyramids"), true),
    WATER("Agua / océano", "Océano", "90 bloques de agua", listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:deepslate", 64), Layer("minecraft:stone", 5),
        Layer("minecraft:dirt", 5), Layer("minecraft:gravel", 5), Layer("minecraft:water", 90)),
        "minecraft:deep_ocean", listOf("minecraft:ocean_monuments", "minecraft:shipwrecks", "minecraft:ocean_ruins"), false),
    VOID("Vacío", "Vacío", "Nada; una plataforma de piedra al centro", listOf(Layer("minecraft:air", 1)),
        "minecraft:the_void", emptyList(), true),
    CUSTOM("Personalizado", "A mano", "Tú eliges las capas", CLASSIC_LAYERS, "minecraft:plains", listOf("minecraft:villages"), false),
}

private val CLASSIC_LAYERS = listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:dirt", 2), Layer("minecraft:grass_block", 1))

/** Everything the person chose for a new flat world. */
data class NewWorld(
    val name: String,
    val template: WorldTemplate,
    val layers: List<Layer> = template.layers,
    val biome: String = template.biome,
    val structures: Boolean = false,
    val features: Boolean = template.features,
    /** 0 supervivencia, 1 creativo, 2 aventura, 3 espectador. */
    val gameMode: Int = 1,
    val cheats: Boolean = true,
    val seed: String = "",
)

object WorldMaker {
    const val MIN_Y = -64
    const val MAX_HEIGHT = 384
    const val TEMPLATE_VERSION = "1.20.1"

    val BIOMES = listOf(
        "minecraft:plains" to "Llanura", "minecraft:desert" to "Desierto", "minecraft:snowy_plains" to "Nieve",
        "minecraft:forest" to "Bosque", "minecraft:savanna" to "Sabana", "minecraft:jungle" to "Jungla",
        "minecraft:swamp" to "Pantano", "minecraft:cherry_grove" to "Cerezos", "minecraft:mushroom_fields" to "Champiñones",
        "minecraft:deep_ocean" to "Océano", "minecraft:the_void" to "Vacío",
    )

    val BLOCKS = listOf(
        "minecraft:bedrock", "minecraft:stone", "minecraft:deepslate", "minecraft:dirt", "minecraft:grass_block", "minecraft:sand",
        "minecraft:sandstone", "minecraft:gravel", "minecraft:snow_block", "minecraft:cobblestone", "minecraft:water",
        "minecraft:lava", "minecraft:glass", "minecraft:oak_planks", "minecraft:air",
    )

    val GAME_MODES = listOf(1 to "Creativo", 0 to "Supervivencia", 2 to "Aventura", 3 to "Espectador")

    /** Where the player appears: on top of the layers at 0,0 (on the stone platform in the void). */
    fun spawnY(layers: List<Layer>, biome: String = ""): Int =
        if (biome == "minecraft:the_void" && layers.all { it.block == "minecraft:air" }) VOID_PLATFORM_Y + 1
        else MIN_Y + layers.sumOf { it.height }

    /** In the void, Minecraft puts a stone platform with cobblestone in the middle at x 8, z 8, 3 blocks above the bottom (y -61). */
    const val VOID_PLATFORM_Y = MIN_Y + 3
    const val VOID_SPAWN_XZ = 8

    /** Turns a block typed by the person into an id: «stone» → «minecraft:stone». */
    fun blockId(text: String): String {
        val t = text.trim().lowercase().replace(' ', '_')
        return if (':' in t) t else "minecraft:$t"
    }

    /** Problems that keep the layers from making a world, or null when they are fine. */
    fun layersProblem(layers: List<Layer>): String? {
        if (layers.isEmpty()) return "Agrega al menos una capa"
        layers.forEach { l ->
            if (l.height < 1) return "Cada capa tiene que tener al menos 1 bloque de alto"
            if (!Regex("[a-z0-9_.-]+:[a-z0-9_./-]+").matches(l.block)) return "«${l.block}» no es un bloque válido"
        }
        val total = layers.sumOf { it.height }
        if (total > MAX_HEIGHT) return "Las capas suman $total bloques; el máximo es $MAX_HEIGHT"
        return null
    }

    /** The seed Minecraft would use: blank → random, a number → that number, any other text → its hash (as the game does). */
    fun seed(text: String, random: Random = Random.Default): Long {
        val t = text.trim()
        if (t.isEmpty()) return random.nextLong()
        return t.toLongOrNull() ?: t.hashCode().toLong()
    }

    /** A folder name that Minecraft and the file system accept. */
    fun safeDirName(name: String): String {
        var n = name.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trimEnd('.', ' ')
        if (n.isEmpty()) n = "Mundo"
        if (n.uppercase().substringBefore('.') in RESERVED) n = "_$n"
        return n.take(80)
    }

    /** [name] made safe, with « (2)», « (3)»… when a world with that folder already exists. */
    fun uniqueDirName(name: String, existing: Collection<String>): String {
        val base = safeDirName(name)
        val taken = existing.map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var i = 2
        while ("$base ($i)".lowercase() in taken) i++
        return "$base ($i)"
    }

    private val RESERVED = setOf("CON", "PRN", "AUX", "NUL") + (1..9).flatMap { listOf("COM$it", "LPT$it") }

    /** The level.dat that ships with the app (a 1.20.1 world made by the vanilla server). */
    fun embeddedTemplate(): ByteArray =
        WorldMaker::class.java.getResourceAsStream("/worldgen/level-$TEMPLATE_VERSION.dat")!!.use { it.readBytes() }

    /**
     * A new level.dat for a flat world. [base] is the level.dat of another world of the same installation (so that the
     * version and the mods' data packs are kept), or null to use the embedded 1.20.1 one.
     */
    fun build(base: ByteArray?, w: NewWorld, now: Long = System.currentTimeMillis(), random: Random = Random.Default): ByteArray {
        layersProblem(w.layers)?.let { error(it) }
        val (rootName, root) = NbtIO.read(base ?: embeddedTemplate())
        root.remove("fml")
        @Suppress("UNCHECKED_CAST")
        val data = root["Data"] as? NbtCompound ?: error("El level.dat de base no tiene Data")
        @Suppress("UNCHECKED_CAST")
        val gen = data["WorldGenSettings"] as? NbtCompound ?: error("El level.dat de base no tiene WorldGenSettings")
        @Suppress("UNCHECKED_CAST")
        val dims = gen["dimensions"] as? NbtCompound ?: error("El level.dat de base no tiene dimensiones")
        val overworld = (dims["minecraft:overworld"] as? NbtCompound) ?: NbtCompound().also { dims["minecraft:overworld"] = it }
        overworld["type"] = overworld["type"] as? String ?: "minecraft:overworld"
        val sets = if (w.structures) w.template.structureSets.ifEmpty { listOf("minecraft:villages") } else emptyList()
        overworld["generator"] = NbtCompound().apply {
            put("type", "minecraft:flat")
            put("settings", NbtCompound().apply {
                put("biome", w.biome)
                put("features", w.features.byte)
                put("lakes", 0.toByte())
                put("layers", NbtList.compounds(w.layers.map { mapOf("block" to it.block, "height" to it.height) }))
                put("structure_overrides", NbtList.strings(*sets.toTypedArray()))
            })
        }
        gen["seed"] = seed(w.seed, random)
        gen["generate_features"] = w.structures.byte
        gen["bonus_chest"] = 0.toByte()

        data["LevelName"] = w.name.trim().ifEmpty { "Mundo" }
        data["Time"] = 0L
        data["DayTime"] = 6000L
        val void = w.biome == "minecraft:the_void" && w.layers.all { it.block == "minecraft:air" }
        data["SpawnX"] = if (void) VOID_SPAWN_XZ else 0
        data["SpawnY"] = spawnY(w.layers, w.biome)
        data["SpawnZ"] = if (void) VOID_SPAWN_XZ else 0
        data["SpawnAngle"] = 0f
        data["GameType"] = w.gameMode
        data["hardcore"] = 0.toByte()
        data["allowCommands"] = w.cheats.byte
        data["initialized"] = 1.toByte()
        data["LastPlayed"] = now
        data["raining"] = 0.toByte()
        data["thundering"] = 0.toByte()
        data["rainTime"] = 0
        data["thunderTime"] = 0
        data["clearWeatherTime"] = 0
        data["ScheduledEvents"] = NbtList(NbtIO.COMPOUND)
        listOf("Player", "WanderingTraderId", "GameRules").forEach { data.remove(it) }
        // A fresh End fight and no boss bars, as in a new world (left out, Minecraft logs «key missing: DragonFight»).
        data["CustomBossEvents"] = NbtCompound()
        data["DragonFight"] = freshDragonFight()
        return NbtIO.write(root, rootName)
    }

    @Suppress("UNCHECKED_CAST")
    private fun freshDragonFight(): Any =
        (NbtIO.read(embeddedTemplate()).second["Data"] as NbtCompound)["DragonFight"] ?: NbtCompound().apply {
            put("NeedsStateScanning", 1.toByte()); put("DragonKilled", 0.toByte()); put("PreviouslyKilled", 0.toByte())
        }

    private val Boolean.byte: Byte get() = if (this) 1 else 0
}
