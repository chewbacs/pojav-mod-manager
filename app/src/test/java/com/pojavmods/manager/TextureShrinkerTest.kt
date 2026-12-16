package com.pojavmods.manager

import com.pojavmods.manager.data.Png
import com.pojavmods.manager.data.Rgba
import com.pojavmods.manager.data.TextureShrinker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class TextureShrinkerTest {
    private fun solid(w: Int, h: Int, color: Int) = Png.encode(Rgba(w, h, IntArray(w * h) { color }))

    private fun jar(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { b ->
        ZipOutputStream(b).use { z -> files.forEach { (n, d) -> z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
    }.toByteArray()

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; out[e.name] = z.readBytes() } }
        return out
    }

    @Test fun picksBlockItemEntityTexturesButNotGuiFontsOrColorMaps() {
        assertTrue(TextureShrinker.wanted("assets/minecraft/textures/block/stone.png"))
        assertTrue(TextureShrinker.wanted("assets/minecraft/textures/item/diamond.png"))
        assertTrue(TextureShrinker.wanted("assets/alexscaves/textures/entity/tremorzilla/tremorzilla.png"))
        assertTrue(TextureShrinker.wanted("assets/create/textures/block/andesite_casing.png"))
        assertTrue(TextureShrinker.wanted("assets/minecraft/textures/models/armor/iron_layer_1.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/gui/widgets.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/font/ascii.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/colormap/grass.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/trims/color_palettes/gold.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/environment/clouds.png"))
        assertFalse(TextureShrinker.wanted("assets/somemod/textures/item/gui/button.png"))
        assertFalse(TextureShrinker.wanted("data/minecraft/textures/block/stone.png"))
        assertFalse(TextureShrinker.wanted("assets/minecraft/textures/block/stone.png.mcmeta"))
    }

    @Test fun halvesAveragingColorsAndKeepsCutoutsCrisp() {
        val red = 0xFFFF0000.toInt(); val blue = 0xFF0000FF.toInt(); val clear = 0
        // Top-left 2×2: 3 solid red + 1 clear → solid red. Top-right: 1 solid → clear.
        val img = Rgba(4, 2, intArrayOf(red, red, blue, clear, red, clear, clear, clear))
        val h = TextureShrinker.halve(img)
        assertEquals(2, h.width); assertEquals(1, h.height)
        assertEquals(red, h[0, 0])
        assertEquals(0, h[1, 0] ushr 24)
        // Translucent textures keep averaged alpha.
        val glass = Rgba(2, 2, intArrayOf(0x80FFFFFF.toInt(), 0x80FFFFFF.toInt(), 0x40000000, 0x40000000))
        val g = TextureShrinker.halve(glass)[0, 0]
        assertEquals((0x80 * 2 + 0x40 * 2 + 2) / 4, g ushr 24)
        // Mixed colors average (solid).
        val mix = TextureShrinker.halve(Rgba(2, 2, intArrayOf(red, red, blue, blue)))[0, 0]
        assertEquals(0xFF7F007F.toInt(), mix)
    }

    @Test fun shrinksOnlyEvenImagesOfSixteenOrMore() {
        val small = TextureShrinker.shrink(solid(16, 16, -1))!!
        assertEquals(8 to 8, Png.size(small))
        assertNull(TextureShrinker.shrink(solid(8, 8, -1)))
        assertNull(TextureShrinker.shrink(solid(18, 15, -1)))
        assertNull(TextureShrinker.shrink("no soy png".toByteArray()))
        assertEquals(32 to 16, Png.size(TextureShrinker.shrink(solid(64, 32, -1))!!))
    }

    @Test fun animationFrameSizesAreHalvedOrTheTextureSkipped() {
        assertEquals("""{"animation":{"frametime":2,"width": 8,"height": 8}}""",
            TextureShrinker.scaleMcmeta("""{"animation":{"frametime":2,"width":16,"height":16}}"""))
        assertEquals("""{"animation":{"frametime":3}}""", TextureShrinker.scaleMcmeta("""{"animation":{"frametime":3}}"""))
        assertNull(TextureShrinker.scaleMcmeta("""{"animation":{"width":5}}"""))
    }

    @Test fun packTakesModsOverVanillaAndKeepsAnimations() {
        val modJar = jar(
            "assets/minecraft/textures/block/stone.png" to solid(16, 16, 0xFF00FF00.toInt()),
            "assets/mymod/textures/block/lava_thing.png" to solid(16, 64, -1),
            "assets/mymod/textures/block/lava_thing.png.mcmeta" to """{"animation":{"frametime":2}}""".toByteArray(),
            "assets/mymod/textures/block/odd.png" to solid(16, 48, -1),
            "assets/mymod/textures/block/odd.png.mcmeta" to """{"animation":{"width":16,"height":3}}""".toByteArray(),
            "assets/mymod/textures/gui/screen.png" to solid(256, 256, -1),
            "assets/mymod/textures/item/tiny.png" to solid(8, 8, -1),
            "META-INF/mods.toml" to "x".toByteArray(),
        )
        val vanilla = jar(
            "assets/minecraft/textures/block/stone.png" to solid(16, 16, 0xFF808080.toInt()),
            "assets/minecraft/textures/block/dirt.png" to solid(16, 16, 0xFF8B5A2B.toInt()),
        )
        val out = ByteArrayOutputStream()
        val stats = TextureShrinker.PackWriter(out).use { w ->
            w.addJar(modJar.inputStream()); w.addJar(vanilla.inputStream()); w.stats
        }
        val files = unzip(out.toByteArray())
        assertTrue(files["pack.mcmeta"]!!.decodeToString().contains("\"pack_format\":15"))
        assertEquals(setOf("pack.mcmeta", "assets/minecraft/textures/block/stone.png", "assets/mymod/textures/block/lava_thing.png",
            "assets/mymod/textures/block/lava_thing.png.mcmeta", "assets/minecraft/textures/block/dirt.png"), files.keys)
        // The mod's stone wins over vanilla's.
        assertEquals(0xFF00FF00.toInt(), Png.decode(files["assets/minecraft/textures/block/stone.png"]!!)[0, 0])
        assertEquals(8 to 32, Png.size(files["assets/mymod/textures/block/lava_thing.png"]!!))
        assertEquals(3, stats.textures)
        assertEquals(2, stats.jars)
    }

    @Test(expected = InterruptedException::class) fun stopsWhenCancelled() {
        val j = jar("assets/a/textures/block/x.png" to solid(16, 16, -1))
        TextureShrinker.PackWriter(ByteArrayOutputStream()).use { it.addJar(j.inputStream(), cancelled = { true }) }
    }

    /** With -Pliviano.jars / -Pliviano.out: the pack from real jars (mods first, the game's jar «client*» last). */
    @Test fun packFromRealJars() {
        val dir = System.getProperty("liviano.jars").orEmpty().ifBlank { return }
        val jars = java.io.File(dir).listFiles { f -> f.name.endsWith(".jar") }!!.sortedBy { it.name.startsWith("client") }
        val start = System.currentTimeMillis()
        val out = java.io.File(System.getProperty("liviano.out"))
        val stats = out.outputStream().use { o ->
            TextureShrinker.PackWriter(o).use { w -> jars.forEach { j -> j.inputStream().use { w.addJar(it) } }; w.stats }
        }
        println("liviano: ${stats.jars} jars, ${stats.textures} texturas, ${stats.bytesBefore} -> ${stats.bytesAfter} bytes, " +
            "${System.currentTimeMillis() - start} ms, zip ${out.length()}")
    }
}
