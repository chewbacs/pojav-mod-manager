package com.pojavmods.manager

import com.pojavmods.manager.data.DepLookup
import com.pojavmods.manager.data.GameLogs
import com.pojavmods.manager.data.Installer
import com.pojavmods.manager.data.JarInfo
import com.pojavmods.manager.data.Loader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class JarDepsTest {
    private fun jar(vararg files: Pair<String, String>): JarInfo {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b.toByteArray()); z.closeEntry() } }
        return JarInfo.of(bos.toByteArray())
    }

    @Test fun ownJarNames() {
        assertEquals("MiMod.jar", Installer.jarName("MiMod.JAR"))
        assertEquals("x.jar", Installer.jarName("../../x.jar"))
        for (bad in listOf(null, "mod.zip", ".jar", "mod.jar.txt")) assertNull(Installer.jarName(bad))
    }

    @Test fun ownJarReplacesOldCopies() {
        fun mod(id: String) = jar("fabric.mod.json" to """{"id":"$id","version":"1"}""")
        val current = mapOf("mio-1.0.jar" to mod("mio"), "mio-0.9.jar.disabled" to mod("mio"),
            "MIO-2.0.jar.disabled" to null, "otro.jar" to mod("otro"), "lib.jar" to jar("a.txt" to "a"))
        assertEquals(listOf("mio-1.0.jar", "MIO-2.0.jar.disabled"), Installer.replacedBy("mio-2.0.jar", mod("mio"), current))
        // Without a mod id only the file name counts.
        assertEquals(emptyList<String>(), Installer.replacedBy("b.jar", jar("b.txt" to "b"), current))
    }

    private val weapons = jar("META-INF/mods.toml" to """
        modLoader = "javafml"
        loaderVersion = "[47,)"
        license = "MIT"
        [[mods]]
        modId = "better_tech_weapons"
        version = "1.0"
        displayName = "Better 3RD Tech Weapons"
        [[dependencies.better_tech_weapons]]
            modId = "forge"
            mandatory = true
            versionRange = "[47,)"
            ordering = "NONE"
            side = "BOTH"
        [[dependencies.better_tech_weapons]]
            modId = "minecraft"
            mandatory = true
            versionRange = "[1.20.1,1.21)"
        [[dependencies.better_tech_weapons]]
            modId = "jei"
            mandatory = true # needed for recipes
            versionRange = "[15,)"
        [[dependencies.better_tech_weapons]]
            modId = "geckolib"
            mandatory = false
        [[dependencies.better_tech_weapons]]
            modId = "serverstuff"
            mandatory = true
            side = "SERVER"
    """.trimIndent())

    @Test fun forgeMandatoryDepsSkipLoaderAndOptional() {
        assertEquals("better_tech_weapons", weapons.mainId)
        val missing = Installer.missingDeps(listOf("Better 3RD Tech Weapons" to weapons), emptySet(), Loader.FORGE)
        assertEquals(mapOf("jei" to listOf("Better 3RD Tech Weapons")), missing)
    }

    @Test fun alreadyInstalledIsNotMissing() {
        assertTrue(Installer.missingDeps(listOf("W" to weapons), setOf("jei"), Loader.FORGE).isEmpty())
        // A dependency installed in the same batch counts too.
        val jei = jar("META-INF/mods.toml" to "[[mods]]\nmodId=\"jei\"\nversion=\"15.2\"\n")
        val all = listOf("W" to weapons, "JEI" to jei)
        assertTrue(Installer.missingDeps(all, all.flatMap { it.second.provided.keys }.toSet(), Loader.FORGE).isEmpty())
    }

    @Test fun neoForgeRequiredType() {
        val j = jar("META-INF/neoforge.mods.toml" to """
            [[mods]]
            modId="addon"
            [[dependencies.addon]]
            modId="neoforge"
            type="required"
            [[dependencies.addon]]
            modId="curios"
            type="required"
            [[dependencies.addon]]
            modId="jei"
            type="optional"
        """.trimIndent())
        assertEquals(listOf("curios"), Installer.missingDeps(listOf("A" to j), emptySet(), Loader.NEOFORGE).keys.toList())
    }

    @Test fun fabricDepends() {
        val j = jar("fabric.mod.json" to """{"id":"x","version":"1","depends":{"fabricloader":">=0.14","minecraft":"1.20.1","java":">=17","cloth-config":"*"},"recommends":{"modmenu":"*"}}""")
        assertEquals(listOf("cloth-config"), Installer.missingDeps(listOf("X" to j), emptySet(), Loader.FABRIC).keys.toList())
        // Fabric metadata does not count on Forge (no Connector).
        assertTrue(Installer.missingDeps(listOf("X" to j), emptySet(), Loader.FORGE).isEmpty())
    }
}

class MissingClassTest {
    @Test fun owners() {
        assertEquals("jei", DepLookup.ownerOf("mezz/jei/api/recipe/category/IRecipeCategory")?.modId)
        assertEquals("jei", DepLookup.ownerOf("mezz.jei.api.IModPlugin")?.modId)
        assertEquals("geckolib", DepLookup.ownerOf("software/bernie/geckolib/core/animatable/GeoAnimatable")?.modId)
        assertEquals("architectury", DepLookup.ownerOf("dev/architectury/event/Event")?.modId)
        assertEquals("curios", DepLookup.ownerOf("top.theillusivec4.curios.api.CuriosApi")?.modId)
        assertEquals("patchouli", DepLookup.ownerOf("vazkii/patchouli/api/PatchouliAPI")?.modId)
        assertEquals("citadel", DepLookup.ownerOf("com/github/alexthe666/citadel/Citadel")?.modId)
        assertEquals("roughlyenoughitems", DepLookup.ownerOf("me/shedaniel/rei/api/common/plugins/REIPlugin")?.modId)
        assertEquals("cloth_config", DepLookup.ownerOf("me/shedaniel/clothconfig2/api/ConfigBuilder")?.modId)
        assertNull(DepLookup.ownerOf("com/example/unknown/Thing"))
        assertEquals("architectury-api", DepLookup.slugsFor("architectury").first())
    }

    @Test fun betterTechWeaponsNeedsJei() {
        val log = """
            [12Dec2026 18:01:02.123] [main/ERROR] [net.minecraftforge.fml.javafmlmod.FMLModContainer/LOADING]: Failed to create mod instance. ModID: better_tech_weapons, class net.better.Weapons
            java.lang.NoClassDefFoundError: mezz/jei/api/recipe/category/IRecipeCategory
            	at java.lang.ClassLoader.defineClass1(Native Method) ~[?:?]
            Caused by: java.lang.ClassNotFoundException: mezz.jei.api.recipe.category.IRecipeCategory
            -- MOD better_tech_weapons --
            Details:
            	Mod File: /storage/.minecraft/mods/better_tech_weapons-1.0.jar
            	Failure message: Better 3RD Tech Weapons (better_tech_weapons) has failed to load correctly
            		java.lang.NoClassDefFoundError: mezz/jei/api/recipe/category/IRecipeCategory
        """.trimIndent()
        val f = GameLogs.analyze(log)
        val jei = f.first { it.missingModId == "jei" }
        assertEquals("better_tech_weapons", jei.requester)
        assertEquals("Better 3RD Tech Weapons necesita «Just Enough Items (JEI)»", jei.title)
        assertEquals(1, f.count { it.missingModId == "jei" })
        assertTrue(f.none { it.title.contains("no pudo cargar") })
    }

    @Test fun bareModIdLine() {
        val log = "better_tech_weapons has failed to load correctly\njava.lang.NoClassDefFoundError: mezz/jei/api/recipe/category/IRecipeCategory"
        val jei = GameLogs.analyze(log).single { it.missingModId == "jei" }
        assertEquals("better_tech_weapons", jei.requester)
    }

    @Test fun platformAndUnknownClasses() {
        assertTrue(GameLogs.missingClasses("java.lang.NoClassDefFoundError: net/minecraft/world/item/Item").isEmpty())
        val u = GameLogs.missingClasses("java.lang.ClassNotFoundException: com.example.lib.Thing")
        assertEquals(null, u.single().missingModId)
        assertTrue(u.single().title.contains("com.example.lib"))
    }
}
