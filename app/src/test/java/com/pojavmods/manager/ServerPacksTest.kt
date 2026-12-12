package com.pojavmods.manager

import com.pojavmods.manager.data.InstalledMod
import com.pojavmods.manager.data.ServerPacks
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerPacksTest {
    private val pack = listOf("alexscaves-2.0.2.jar", "Terralith_1.20.x_v2.5.4.jar", "create-1.20.1-0.5.1.j.jar",
        "citadel-2.6.3-1.20.1.jar", "geckolib-forge-1.20.1-4.4.9.jar")

    @Test fun stems() {
        assertEquals("terralith", ServerPacks.stem("Terralith_1.20.x_v2.5.4.jar"))
        assertEquals("alexscaves", ServerPacks.stem("alexscaves-2.0.2.jar"))
        assertEquals("create", ServerPacks.stem("create-1.20.1-0.5.1.j.jar"))
        assertEquals("geckolib", ServerPacks.stem("geckolib-forge-1.20.1-4.4.9.jar"))
        assertEquals("automodpack", ServerPacks.stem("automodpack-forge-4.0.0-beta1.jar"))
    }

    @Test fun serverHasMatchesTitleSlugOrModId() {
        assertTrue(ServerPacks.serverHas(pack, "Alex's Caves", "alexs-caves"))
        assertTrue(ServerPacks.serverHas(pack, "Terralith"))
        assertTrue(ServerPacks.serverHas(pack, "terralith"))
        assertTrue(ServerPacks.serverHas(pack, "Create", "create"))
        assertFalse(ServerPacks.serverHas(pack, "Saint's Dragons", "saints-dragons"))
        assertFalse(ServerPacks.serverHas(pack, "Just Enough Items", "jei"))
        assertFalse(ServerPacks.serverHas(emptyList(), "Create"))
    }

    @Test fun automodpackAndPackModsAreMarkedAsServer() {
        fun m(f: String) = InstalledMod(f, 1, true, f, null)
        val marked = ServerPacks.mark(listOf(m("automodpack-forge-4.0.0.jar"), m("create-1.20.1-0.5.1.j.jar"), m("jei-15.jar")), pack)
        assertEquals(listOf(true, true, false), marked.map { it.fromServer })
    }

    @Test fun addProfileClonesTheServerProfile() {
        val json = """{"profiles":{"abc":{"name":"Forge","lastVersionId":"1.20.1-forge-47.4.10","javaArgs":"-Xmx2G","lastUsed":"x"}},"selectedProfile":"abc"}"""
        val (out, key) = ServerPacks.addProfile(json, "abc", "Un jugador", "./custom_instances/Un jugador")
        val profiles = JSONObject(out).getJSONObject("profiles")
        assertEquals(2, profiles.length())
        val p = profiles.getJSONObject(key)
        assertEquals("Un jugador", p.getString("name"))
        assertEquals("./custom_instances/Un jugador", p.getString("gameDir"))
        assertEquals("1.20.1-forge-47.4.10", p.getString("lastVersionId"))
        assertEquals("-Xmx2G", p.getString("javaArgs"))
        assertFalse(p.has("lastUsed"))
        assertEquals("Forge", profiles.getJSONObject("abc").getString("name"))
        assertEquals("abc", JSONObject(out).getString("selectedProfile"))
        val (out2, key2) = ServerPacks.addProfile(out, "abc", "Un jugador", "./custom_instances/Un jugador 2")
        assertTrue(key2 != key && JSONObject(out2).getJSONObject("profiles").length() == 3)
        assertFalse(out.contains("\\/"))
    }

    @Test fun serverNameAndFolder() {
        assertEquals("thegame.evotic.cl", ServerPacks.serverName("thegame.evotic.cl-25565"))
        assertEquals("Mi mundo 2", ServerPacks.folderName("  Mi/mundo:  2 "))
    }
}
