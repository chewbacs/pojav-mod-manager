package com.pojavmods.manager

import com.pojavmods.manager.data.GameLogs
import com.pojavmods.manager.data.Installer
import com.pojavmods.manager.data.JarInfo
import com.pojavmods.manager.data.LearnedDeps
import com.pojavmods.manager.data.LogFinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedDepsTest {
    private val log = """
        [12Dec2026 18:01:02.123] [main/ERROR] [net.minecraftforge.fml.javafmlmod.FMLModContainer/LOADING]: Failed to create mod instance. ModID: better_tech_weapons, class net.better.Weapons
        java.lang.NoClassDefFoundError: mezz/jei/api/recipe/category/IRecipeCategory
        	Failure message: Better 3RD Tech Weapons (better_tech_weapons) has failed to load correctly
    """.trimIndent()

    @Test fun learnsFromMissingClassInTheLog() {
        assertEquals(listOf("better_tech_weapons" to "jei"), LearnedDeps.fromFindings(GameLogs.analyze(log)))
    }

    @Test fun ignoresDeclaredOrAnonymousFindings() {
        val declared = LogFinding("x necesita «jei»", "", "jei", "x")                       // Forge already knew: not undeclared
        val anon = LogFinding("Un mod necesita JEI", "", "jei", null, undeclared = true)
        val byName = LogFinding("…", "", "jei", "Better 3RD Tech Weapons", undeclared = true) // a display name, not an id
        assertTrue(LearnedDeps.fromFindings(listOf(declared, anon, byName)).isEmpty())
    }

    @Test fun serializeAndMerge() {
        val m = LearnedDeps.merge(mapOf("a" to setOf("jei")), listOf("a" to "geckolib", "b" to "jei"))
        assertEquals(mapOf("a" to setOf("jei", "geckolib"), "b" to setOf("jei")), LearnedDeps.parse(LearnedDeps.serialize(m)))
        assertEquals(emptyMap<String, Set<String>>(), LearnedDeps.parse("no es json"))
    }

    @Test fun learnedDepsAreAppliedWhenInstallingThatMod() {
        val weapons = JarInfo("s", 0, "Better 3RD Tech Weapons", "1.0", modIds = listOf("better_tech_weapons"),
            provided = mapOf("better_tech_weapons" to "1.0"))
        val learned = mapOf("better_tech_weapons" to setOf("jei"))
        val jars = listOf("Better 3RD Tech Weapons" to weapons)
        assertEquals(mapOf("jei" to listOf("Better 3RD Tech Weapons")), Installer.learnedMissing(jars, emptySet(), learned))
        assertTrue(Installer.learnedMissing(jars, setOf("jei"), learned).isEmpty())
        assertEquals(mapOf("jei" to listOf("A", "B")), LearnedDeps.mergeWho(mapOf("jei" to listOf("A")), mapOf("jei" to listOf("A", "B"))))
    }
}
