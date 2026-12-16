package com.pojavmods.manager

import com.pojavmods.manager.data.LiteState
import com.pojavmods.manager.data.OptionsTxt
import com.pojavmods.manager.data.TextureShrinker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OptionsTxtTest {
    private val original = """
        version:3465
        ao:true
        biomeBlendRadius:2
        renderDistance:12
        simulationDistance:12
        graphicsMode:1
        renderClouds:"true"
        resourcePacks:["vanilla","mod_resources"]
        incompatibleResourcePacks:[]
        key_key.jump:key.keyboard.space
        maxFps:120
    """.trimIndent() + "\n"

    @Test fun liteSettingsChangeOnlyTheirKeysAndComeBackExactly() {
        val (lite, before) = OptionsTxt.applyLite(original)
        assertEquals("6", OptionsTxt.get(lite, "renderDistance"))
        assertEquals("5", OptionsTxt.get(lite, "simulationDistance"))
        assertEquals("0", OptionsTxt.get(lite, "graphicsMode"))
        assertEquals("\"false\"", OptionsTxt.get(lite, "renderClouds"))
        assertEquals("false", OptionsTxt.get(lite, "ao"))
        assertEquals("0", OptionsTxt.get(lite, "mipmapLevels"))
        assertEquals("30", OptionsTxt.get(lite, "maxFps"))
        assertEquals("key.keyboard.space", OptionsTxt.get(lite, "key_key.jump"))
        assertEquals("3465", OptionsTxt.get(lite, "version"))
        assertEquals("12", before["renderDistance"])
        assertNull(before["mipmapLevels"]) // was not there
        assertEquals(original, OptionsTxt.restore(lite, before))
    }

    @Test fun restoringKeepsWhatThePersonChangedElsewhere() {
        val (lite, before) = OptionsTxt.applyLite(original)
        val played = OptionsTxt.set(lite, mapOf("key_key.jump" to "key.keyboard.j", "fov" to "0.5"))
        val back = OptionsTxt.restore(played, before)
        assertEquals("key.keyboard.j", OptionsTxt.get(back, "key_key.jump"))
        assertEquals("0.5", OptionsTxt.get(back, "fov"))
        assertEquals("12", OptionsTxt.get(back, "renderDistance"))
        assertNull(OptionsTxt.get(back, "mipmapLevels"))
    }

    @Test fun packGoesOnTopAndComesOff() {
        val on = OptionsTxt.withPack(original, TextureShrinker.PACK_ID, true, forge = true)
        assertEquals(listOf("vanilla", "mod_resources", "file/pojavmods-liviano.zip"), OptionsTxt.resourcePacks(on))
        assertEquals("[\"vanilla\",\"mod_resources\",\"file/pojavmods-liviano.zip\"]", OptionsTxt.get(on, "resourcePacks"))
        val twice = OptionsTxt.withPack(on, TextureShrinker.PACK_ID, true, forge = true)
        assertEquals(on, twice)
        val off = OptionsTxt.withPack(on, TextureShrinker.PACK_ID, false, forge = true)
        assertEquals(original, off)
    }

    @Test fun packOnTopOfOtherPacksAndWithoutOptionsYet() {
        val other = OptionsTxt.set(original, mapOf("resourcePacks" to "[\"vanilla\",\"file/Faithful.zip\",\"mod_resources\"]"))
        assertEquals(listOf("vanilla", "file/Faithful.zip", "mod_resources", TextureShrinker.PACK_ID),
            OptionsTxt.resourcePacks(OptionsTxt.withPack(other, TextureShrinker.PACK_ID, true, true)))
        val fresh = OptionsTxt.withPack("", TextureShrinker.PACK_ID, true, forge = true)
        assertEquals(listOf("vanilla", "mod_resources", TextureShrinker.PACK_ID), OptionsTxt.resourcePacks(fresh))
        val incompatible = OptionsTxt.set(original, mapOf("incompatibleResourcePacks" to "[\"file/pojavmods-liviano.zip\"]"))
        assertEquals("[]", OptionsTxt.get(OptionsTxt.withPack(incompatible, TextureShrinker.PACK_ID, true, true), "incompatibleResourcePacks"))
    }

    @Test fun stateSurvivesJsonWithMissingKeys() {
        val s = LiteState(textures = true, packFrom = "abc", settingsBefore = mapOf("renderDistance" to "12", "mipmapLevels" to null),
            mods = listOf("ferritecore-6.0.1-forge.jar.disabled"), modsOn = false)
        assertEquals(s, LiteState.fromJson(s.toJson()))
        assertEquals(LiteState(), LiteState.fromJson("{}"))
        assertEquals(2, LiteState(textures = true, settingsBefore = emptyMap()).count)
    }
}
