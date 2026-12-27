package com.pojavmods.manager

import com.pojavmods.manager.data.Loader
import com.pojavmods.manager.data.OwnMods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnModsTest {
    private fun tree(vararg paths: String) = OwnMods.parse(
        """{"tree":[${paths.joinToString { """{"path":"$it","type":"blob","size":5}""" }}]}""")

    @Test fun namesAndVersions() {
        assertEquals("Mi Mod", OwnMods.title("Mi_Mod-forge-1.20.1-1.2.jar"))
        assertEquals("1.2", OwnMods.version("Mi_Mod-forge-1.20.1-1.2.jar", "1.20.1"))
        assertEquals("mod2", OwnMods.title("mod2-v1.0.jar.disabled"))
        assertEquals("1.0", OwnMods.version("mod2-v1.0.jar.disabled", "1.20.1"))
        assertEquals("fabric api", OwnMods.title("fabric-api-1.0.jar"))
        assertEquals("solo", OwnMods.title("solo.jar"))
        assertNull(OwnMods.version("solo.jar", "1.20.1"))
        assertEquals(OwnMods.idOf("mi-mod-1.0.jar"), OwnMods.idOf("Mi_Mod-forge-1.20.1-1.2.jar"))
    }

    @Test fun onlyJarsInLoaderFolders() {
        val e = tree("README.md", "suelto-1.0.jar", "forge-1.20.1/.gitkeep", "forge-1.20.1/a-1.0.jar", "forge-1.20.1/x/b-1.0.jar", "otros/c.jar")
        assertEquals(listOf("forge-1.20.1/a-1.0.jar"), e.map { it.path })
    }

    @Test fun picksNewestForThisGame() {
        val e = tree("forge-1.20.1/a-1.9.jar", "forge-1.20.1/a-1.10.jar", "forge-1.19.2/a-3.0.jar", "fabric-1.20.x/a-2.0.jar")
        assertEquals(listOf("a-1.10.jar", "a-1.9.jar"), OwnMods.compatible(e, "1.20.1", Loader.FORGE).map { it.fileName })
        assertEquals(listOf("a-2.0.jar"), OwnMods.compatible(e, "1.20.4", Loader.QUILT).map { it.fileName })
        val up = OwnMods.update(e, "a-1.9.jar", "1.20.1", Loader.FORGE)!!
        assertEquals("a-1.10.jar", up.fileName)
        assertEquals("https://raw.githubusercontent.com/${OwnMods.REPO}/main/forge-1.20.1/a-1.10.jar", up.url)
        assertNull(OwnMods.update(e, "a-1.10.jar", "1.20.1", Loader.FORGE))
        assertNull(OwnMods.update(e, "a-2.0.jar", "1.20.1", Loader.FORGE))
    }
}
