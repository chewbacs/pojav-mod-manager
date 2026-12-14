package com.pojavmods.manager

import com.pojavmods.manager.data.Layer
import com.pojavmods.manager.data.NbtCompound
import com.pojavmods.manager.data.NbtIO
import com.pojavmods.manager.data.NbtList
import com.pojavmods.manager.data.NewWorld
import com.pojavmods.manager.data.WorldMaker
import com.pojavmods.manager.data.WorldTemplate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

@Suppress("UNCHECKED_CAST")
class WorldMakerTest {
    private fun data(bytes: ByteArray) = NbtIO.read(bytes).second["Data"] as NbtCompound
    private fun overworld(d: NbtCompound) =
        ((d["WorldGenSettings"] as NbtCompound)["dimensions"] as NbtCompound)["minecraft:overworld"] as NbtCompound
    private fun settings(d: NbtCompound) = (overworld(d)["generator"] as NbtCompound)["settings"] as NbtCompound
    private fun layers(d: NbtCompound) = (settings(d)["layers"] as NbtList).items.map {
        val c = it as NbtCompound; Layer(c["block"] as String, c["height"] as Int)
    }

    @Test fun nbtRoundTripKeepsEveryTag() {
        val root = NbtCompound().apply {
            put("b", 1.toByte()); put("s", 2.toShort()); put("i", 3); put("l", 4L); put("f", 1.5f); put("d", 2.5)
            put("str", "ñandú ✓"); put("ba", byteArrayOf(1, 2, 3)); put("ia", intArrayOf(7, 8)); put("la", longArrayOf(9L))
            put("emptyList", NbtList(NbtIO.COMPOUND)); put("strings", NbtList.strings("a", "b"))
            put("nested", NbtCompound().apply { put("x", NbtList(NbtIO.INT, mutableListOf(1, 2))) })
        }
        val (name, back) = NbtIO.read(NbtIO.write(root, "raíz"))
        assertEquals("raíz", name)
        assertTrue(NbtIO.same(root, back))
        assertEquals(NbtIO.COMPOUND, (back["emptyList"] as NbtList).type)
        assertArrayEquals(byteArrayOf(1, 2, 3), back["ba"] as ByteArray)
    }

    @Test fun embeddedTemplateRoundTripsByteForByte() {
        val (n, root) = NbtIO.read(WorldMaker.embeddedTemplate())
        val again = NbtIO.read(NbtIO.write(root, n)).second
        assertTrue(NbtIO.same(root, again))
        val d = root["Data"] as NbtCompound
        assertEquals(3465, d["DataVersion"])
        assertEquals("1.20.1", (d["Version"] as NbtCompound)["Name"])
    }

    @Test fun classicTemplateMakesTheVanillaSuperflat() {
        val d = data(WorldMaker.build(null, NewWorld("Mi plano", WorldTemplate.CLASSIC), now = 1234L, random = Random(1)))
        assertEquals(listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:dirt", 2), Layer("minecraft:grass_block", 1)), layers(d))
        assertEquals("minecraft:flat", (overworld(d)["generator"] as NbtCompound)["type"])
        assertEquals("minecraft:overworld", overworld(d)["type"])
        assertEquals("minecraft:plains", settings(d)["biome"])
        assertEquals(0.toByte(), settings(d)["features"])
        assertEquals(0.toByte(), settings(d)["lakes"])
        assertTrue((settings(d)["structure_overrides"] as NbtList).items.isEmpty())
        assertEquals(NbtIO.STRING, (settings(d)["structure_overrides"] as NbtList).type)
        assertEquals("Mi plano", d["LevelName"])
        assertEquals(-60, d["SpawnY"]); assertEquals(0, d["SpawnX"]); assertEquals(0, d["SpawnZ"])
        assertEquals(1, d["GameType"]); assertEquals(1.toByte(), d["allowCommands"]); assertEquals(1.toByte(), d["initialized"])
        assertEquals(0L, d["Time"]); assertEquals(6000L, d["DayTime"]); assertEquals(1234L, d["LastPlayed"])
        assertEquals(0.toByte(), d["raining"]); assertEquals(0.toByte(), d["thundering"])
        assertTrue((d["ScheduledEvents"] as NbtList).items.isEmpty())
        assertEquals(3465, d["DataVersion"])
        assertFalse(d.containsKey("Player"))
        assertTrue((d["CustomBossEvents"] as NbtCompound).isEmpty())
        assertEquals(0.toByte(), (d["DragonFight"] as NbtCompound)["DragonKilled"])
        // Nether and End stay as in the template
        val dims = (d["WorldGenSettings"] as NbtCompound)["dimensions"] as NbtCompound
        assertEquals("minecraft:noise", (dims["minecraft:the_nether"] as NbtCompound).let { (it["generator"] as NbtCompound)["type"] })
        assertNotNull(dims["minecraft:the_end"])
    }

    @Test fun eachTemplateHasItsLayersBiomeAndSpawn() {
        for (t in WorldTemplate.entries) {
            val d = data(WorldMaker.build(null, NewWorld(t.label, t, structures = true)))
            assertEquals(t.name, t.layers, layers(d))
            assertEquals(t.name, t.biome, settings(d)["biome"])
            val sets = (settings(d)["structure_overrides"] as NbtList).items
            assertEquals(t.name, t.structureSets.ifEmpty { listOf("minecraft:villages") }, sets)
            assertEquals(1.toByte(), (d["WorldGenSettings"] as NbtCompound)["generate_features"])
        }
        assertEquals(56, WorldMaker.spawnY(WorldTemplate.REDSTONE.layers))
        assertEquals(0, WorldMaker.spawnY(WorldTemplate.STONE.layers))
        assertEquals(106, WorldMaker.spawnY(WorldTemplate.WATER.layers))
        assertEquals(WorldMaker.VOID_PLATFORM_Y + 1, WorldMaker.spawnY(WorldTemplate.VOID.layers, "minecraft:the_void"))
        val v = data(WorldMaker.build(null, NewWorld("v", WorldTemplate.VOID)))
        assertEquals(WorldMaker.VOID_SPAWN_XZ, v["SpawnX"]); assertEquals(1.toByte(), settings(v)["features"])
    }

    @Test fun customLayersOptionsAndSeed() {
        val custom = listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:snow_block", 10))
        val d = data(WorldMaker.build(null, NewWorld("Nieve", WorldTemplate.CUSTOM, layers = custom, biome = "minecraft:snowy_plains",
            features = true, gameMode = 0, cheats = false, seed = "12345")))
        assertEquals(custom, layers(d))
        assertEquals(-53, d["SpawnY"])
        assertEquals("minecraft:snowy_plains", settings(d)["biome"])
        assertEquals(1.toByte(), settings(d)["features"])
        assertEquals(0, d["GameType"]); assertEquals(0.toByte(), d["allowCommands"])
        assertEquals(12345L, (d["WorldGenSettings"] as NbtCompound)["seed"])
        assertEquals("hola".hashCode().toLong(), WorldMaker.seed("hola"))
        assertEquals(-7L, WorldMaker.seed(" -7 "))
        assertEquals(Random(5).nextLong(), WorldMaker.seed("", Random(5)))
    }

    @Test fun layersAreValidated() {
        assertNull(WorldMaker.layersProblem(WorldTemplate.CLASSIC.layers))
        assertNotNull(WorldMaker.layersProblem(emptyList()))
        assertNotNull(WorldMaker.layersProblem(listOf(Layer("minecraft:stone", 0))))
        assertNotNull(WorldMaker.layersProblem(listOf(Layer("piedra rara", 1))))
        assertNotNull(WorldMaker.layersProblem(listOf(Layer("minecraft:stone", 385))))
        assertNull(WorldMaker.layersProblem(listOf(Layer("minecraft:stone", 384))))
        assertEquals("minecraft:grass_block", WorldMaker.blockId(" Grass Block "))
        assertEquals("create:andesite_casing", WorldMaker.blockId("create:andesite_casing"))
    }

    @Test fun duplicateNamesGetASuffix() {
        assertEquals("Plano", WorldMaker.uniqueDirName("Plano", listOf("Otro")))
        assertEquals("Plano (2)", WorldMaker.uniqueDirName("Plano", listOf("plano")))
        assertEquals("Plano (3)", WorldMaker.uniqueDirName("Plano", listOf("Plano", "Plano (2)")))
        assertEquals("a_b_c", WorldMaker.uniqueDirName("a/b:c", emptyList()))
        assertEquals("Mundo", WorldMaker.uniqueDirName("  ..", emptyList()))
        assertEquals("_con", WorldMaker.uniqueDirName("con", emptyList()))
    }

    @Test fun baseFromAForgeWorldKeepsItsPacksAndDropsFml() {
        val (n, root) = NbtIO.read(WorldMaker.embeddedTemplate())
        val d = root["Data"] as NbtCompound
        d["Player"] = NbtCompound().apply { put("Health", 20f) }
        d["DragonFight"] = NbtCompound().apply { put("DragonKilled", 1.toByte()) }
        d["DataPacks"] = NbtCompound().apply { put("Enabled", NbtList.strings("vanilla", "mod:terralith")); put("Disabled", NbtList(NbtIO.STRING)) }
        ((d["WorldGenSettings"] as NbtCompound)["dimensions"] as NbtCompound)["boh:level_0"] = NbtCompound().apply { put("type", "boh:x") }
        root["fml"] = NbtCompound().apply { put("LoadingModList", NbtList(NbtIO.COMPOUND)) }
        val out = NbtIO.read(WorldMaker.build(NbtIO.write(root, n), NewWorld("Forge", WorldTemplate.CLASSIC))).second
        assertFalse(out.containsKey("fml"))
        val od = out["Data"] as NbtCompound
        assertFalse(od.containsKey("Player"))
        assertEquals(0.toByte(), (od["DragonFight"] as NbtCompound)["DragonKilled"])
        assertEquals(listOf("vanilla", "mod:terralith"), ((od["DataPacks"] as NbtCompound)["Enabled"] as NbtList).items)
        assertNotNull(((od["WorldGenSettings"] as NbtCompound)["dimensions"] as NbtCompound)["boh:level_0"])
    }

    /** With -Dworldmaker.out=<dir>, writes one world per template there (to open them with a real server). */
    @Test fun writeSamplesForTheServer() {
        val out = System.getProperty("worldmaker.out")?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        for (t in WorldTemplate.entries) for (structures in listOf(false, true)) {
            val dir = File(out, "${t.name.lowercase()}${if (structures) "-est" else ""}").apply { mkdirs() }
            val layers = if (t == WorldTemplate.CUSTOM) listOf(Layer("minecraft:bedrock", 1), Layer("minecraft:glass", 2), Layer("minecraft:snow_block", 5)) else t.layers
            File(dir, "level.dat").writeBytes(WorldMaker.build(null, NewWorld(t.label, t, layers = layers, structures = structures,
                biome = if (t == WorldTemplate.CUSTOM) "minecraft:snowy_plains" else t.biome, seed = "42")))
        }
        // -Dworldmaker.base=<level.dat of a Forge world>: a classic world built on it, as the app does with an existing world
        System.getProperty("worldmaker.base")?.takeIf { it.isNotBlank() }?.let { base ->
            val dir = File(out, "forge-base").apply { mkdirs() }
            File(dir, "level.dat").writeBytes(WorldMaker.build(File(base).readBytes(), NewWorld("Sobre Forge", WorldTemplate.CLASSIC, structures = true)))
        }
    }
}
