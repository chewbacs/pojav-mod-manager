package com.pojavmods.manager

import com.pojavmods.manager.data.JarInfo
import com.pojavmods.manager.data.Loader
import com.pojavmods.manager.data.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RepairRulesTest {
    @Test fun mavenRanges() {
        assertEquals(true, Versions.inMavenRange("1.20.1", "[1.20.1,1.21)"))
        assertEquals(false, Versions.inMavenRange("1.21.1", "[1.20.1,1.21)"))
        assertEquals(false, Versions.inMavenRange("1.19.2", "[1.20,)"))
        assertEquals(true, Versions.inMavenRange("1.20.1", "1.20"))   // bare = recommendation
        assertEquals(true, Versions.inMavenRange("1.20.1", "[1.20.1]"))
        assertEquals(true, Versions.inMavenRange("1.20.1", "*"))
    }

    @Test fun fabricRanges() {
        assertEquals(true, Versions.inFabricRange("1.20.1", ">=1.20 <1.21"))
        assertEquals(false, Versions.inFabricRange("1.21", ">=1.20 <1.21"))
        assertEquals(true, Versions.inFabricRange("1.20.1", "~1.20"))
        assertEquals(false, Versions.inFabricRange("1.21.1", "~1.20"))
        assertEquals(true, Versions.inFabricRange("1.20.4", "1.20.x"))
        assertEquals(false, Versions.inFabricRange("1.20.4", "1.20.1"))
        assertEquals(true, Versions.inFabricRange("1.20.4", "1.20.1||1.20.4"))
        assertEquals(null, Versions.inFabricRange("23w45a", ">=1.20"))
    }

    private fun jar(vararg files: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    @Test fun readsForgeDependencies() {
        val toml = """
            modLoader="javafml"
            loaderVersion="[47,)"
            [[mods]]
            modId="benstitans"
            version="${'$'}{file.jarVersion}"
            displayName="Ben's Titans"
            description='''
            Big [[mods]] = "not real"
            '''
            [[dependencies.benstitans]]
                modId="alexscaves"
                mandatory=true
                versionRange="[2.0,)"
                side="BOTH"
            [[dependencies.benstitans]]
                modId="jei"
                mandatory=false
            [[dependencies.benstitans]]
                modId="minecraft"
                mandatory=true
                versionRange="[1.20.1,1.21)"
        """.trimIndent()
        val info = JarInfo.of(jar("META-INF/mods.toml" to toml.toByteArray(), "META-INF/MANIFEST.MF" to "Implementation-Version: 1.3\n".toByteArray()))
        assertEquals("benstitans", info.mainId)
        assertEquals("1.3", info.version)
        assertEquals(setOf(Loader.FORGE), info.loaders)
        assertEquals(listOf("alexscaves", "minecraft"), info.deps.map { it.modId })
        assertTrue(info.valid)
    }

    @Test fun readsFabricWithNestedJars() {
        val inner = jar("fabric.mod.json" to """{"id":"fabric-api-base","version":"0.4"}""".toByteArray())
        val outer = jar(
            "fabric.mod.json" to """{"id":"fabric-api","version":"0.92","provides":["fabric"],"depends":{"fabricloader":">=0.14","minecraft":["1.20","1.20.1"]}}""".toByteArray(),
            "META-INF/jars/base.jar" to inner,
        )
        val info = JarInfo.of(outer)
        assertTrue(info.provided.keys.containsAll(listOf("fabric-api", "fabric", "fabric-api-base")))
        assertEquals("1.20||1.20.1", info.deps.first { it.modId == "minecraft" }.range)
    }

    @Test fun brokenFileIsInvalid() {
        assertEquals(false, JarInfo.of(ByteArray(0)).valid)
        assertEquals(false, JarInfo.of("<html>error</html>".toByteArray()).valid)
    }
}

class GameLogsTest {
    @Test fun forgeMissingDependency() {
        val log = """
            [main/ERROR] [net.minecraftforge.fml.loading.ModSorter/LOADING]: Missing or unsupported mandatory dependencies:
            	Mod ID: 'alexscaves', Requested by: 'benstitans', Expected range: '[2.0,)', Actual version: '[MISSING]'
            	Mod ID: 'citadel', Requested by: 'alexscaves', Expected range: '[2.6.0,)', Actual version: '2.5.0'
        """.trimIndent()
        val f = com.pojavmods.manager.data.GameLogs.analyze(log)
        assertEquals("alexscaves", f[0].missingModId)
        assertEquals("benstitans", f[0].requester)
        assertTrue(f[1].title.contains("otra versión"))
    }

    @Test fun outOfMemoryAndCrashDescription() {
        val f = com.pojavmods.manager.data.GameLogs.analyze("java.lang.OutOfMemoryError: Java heap space\nDescription: Initializing game")
        assertEquals("Se quedó sin memoria", f.single().title)
        val g = com.pojavmods.manager.data.GameLogs.analyze("---- Minecraft Crash Report ----\nDescription: Rendering overlay\n")
        assertTrue(g.single().title.contains("Rendering overlay"))
    }
}

class MajorJumpTest {
    @Test fun createJump() {
        assertTrue(Versions.isMajorJump("1.20.1-0.5.1.j", "mc1.20.1-6.0.8", "1.20.1"))
        assertTrue(Versions.isMajorJump("0.5.1.j", "1.20.1-6.0.6", "1.20.1"))
        assertEquals(false, Versions.isMajorJump("1.20.1-0.5.1.f", "1.20.1-0.5.1.j", "1.20.1"))
        assertEquals(false, Versions.isMajorJump("2.5.1+mc1.20.1", "2.5.2+mc1.20.1", "1.20.1"))
        assertEquals(false, Versions.isMajorJump("mc1.20.1-0.5.13-fabric", "mc1.20.1-0.5.14-fabric", "1.20.1"))
        assertEquals(false, Versions.isMajorJump("15.75.0.244", "15.20.0.106", "1.20.1"))
    }
}

class LoaderVersionTest {
    @Test fun parses() {
        assertEquals("47.1.3", com.pojavmods.manager.data.Repair.loaderVersion("1.20.1-forge-47.1.3"))
        assertEquals("20.4.237", com.pojavmods.manager.data.Repair.loaderVersion("neoforge-20.4.237"))
        assertEquals("0.15.11", com.pojavmods.manager.data.Repair.loaderVersion("fabric-loader-0.15.11-1.20.1"))
        assertEquals(false, Versions.inMavenRange("47.0.35", "[47.1.3,)"))
    }
}
