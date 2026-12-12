package com.pojavmods.manager

import com.pojavmods.manager.data.InstalledMod
import com.pojavmods.manager.data.JarInfo
import com.pojavmods.manager.data.ModFile
import com.pojavmods.manager.data.Source
import com.pojavmods.manager.data.Versions
import com.pojavmods.manager.data.WorldGuard
import com.pojavmods.manager.data.WorldInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldGuardTest {
    private fun mod(id: String, version: String) = InstalledMod(
        fileName = "$id-$version.jar", size = 1, enabled = true, name = id.replaceFirstChar { it.uppercase() }, version = version,
        jar = JarInfo("sha", 0, id, version, modIds = listOf(id), provided = mapOf(id to version)),
    )
    private fun file(v: String) = ModFile(Source.MODRINTH, "p", "f", "x.jar", "u", v, "2026-01-01", emptyList())
    private fun world(name: String, vararg mods: Pair<String, String>, backup: Boolean = false) =
        WorldInfo(name, name, 0, mapOf(*mods), true, false, false, backup)

    @Test fun majorJumpAgainstAWorldIsFlagged() {
        val create = mod("create", "0.5.1.j")
        val risks = WorldGuard.check(listOf(create to file("Create 6.0.8 for mc1.20.1")),
            listOf(world("Gabo", "create" to "0.5.1.j"), world("Otro", "jei" to "15.0")), "1.20.1")
        assertEquals(1, risks.size)
        assertEquals("Gabo", risks[0].world)
        assertTrue(!risks[0].downgrade)
        assertTrue(risks[0].text.contains("Gabo") && risks[0].text.contains("0.5.1.j"))
    }

    @Test fun minorUpdateWithSameMajorIsSafe() {
        val risks = WorldGuard.check(listOf(mod("create", "0.5.1.f") to file("0.5.1.j")),
            listOf(world("Gabo", "create" to "0.5.1.f")), "1.20.1")
        assertTrue(risks.isEmpty())
    }

    @Test fun downgradeBelowTheWorldsVersionIsFlagged() {
        val risks = WorldGuard.check(listOf(mod("geckolib", "4.8.4") to file("geckolib-forge-1.20.1-4.4.9")),
            listOf(world("Dragones", "geckolib" to "4.8.4")), "1.20.1")
        assertEquals(1, risks.size)
        assertTrue(risks[0].downgrade)
    }

    @Test fun backupsAndWorldsWithoutTheModAreIgnored() {
        val risks = WorldGuard.check(listOf(mod("create", "0.5.1.j") to file("6.0.8")),
            listOf(world("Respaldo", "create" to "0.5.1.j", backup = true), world("Vanilla")), "1.20.1")
        assertTrue(risks.isEmpty())
    }

    @Test fun modVersionStripsMinecraftAndWords() {
        assertEquals("6.0.8", Versions.modVersion("Create 6.0.8 for mc1.20.1", "1.20.1"))
        assertEquals("0.5.1", Versions.modVersion("0.5.1.j", "1.20.1"))
        assertEquals("4.4.9", Versions.modVersion("geckolib-forge-1.20.1-4.4.9", "1.20.1"))
        assertEquals(-1, Versions.compareMod("4.4.9", "4.8.4", null))
    }
}
