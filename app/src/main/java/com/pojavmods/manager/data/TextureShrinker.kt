package com.pojavmods.manager.data

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Builds the «texturas livianas» resource pack on the phone: block, item, entity and particle textures
 * from the person's own game jar and mods, at half their size (16×16 → 8×8). Nothing from Mojang or the
 * mods ships with the app; the pack is made from the files already in the installation.
 *
 * GUI, fonts, color maps, palettes, sky and the like are left alone: the game reads some of them pixel by
 * pixel, and making menus blurry saves nothing.
 */
object TextureShrinker {
    const val PACK_FILE = "pojavmods-liviano.zip"
    const val PACK_ID = "file/$PACK_FILE"
    /** Minecraft 1.20.1 resource packs. */
    const val PACK_FORMAT = 15
    /** Bigger images are kept as they are (decoding them could run the phone out of memory). */
    const val MAX_PIXELS = 2048 * 2048
    /** Smallest side after halving. */
    const val MIN_SIDE = 8

    private val TEXTURE = Regex("""^assets/([a-z0-9_.-]+)/textures/(.+)\.png$""")
    private val FOLDERS = listOf("block/", "blocks/", "item/", "items/", "entity/", "entities/", "particle/", "painting/", "models/armor/")
    private val NEVER = setOf("gui", "font", "colormap", "color_palettes", "trims", "environment", "misc", "map")

    /** Whether the texture at [path] (inside a jar) goes into the pack. */
    fun wanted(path: String): Boolean {
        val m = TEXTURE.matchEntire(path) ?: return false
        val rest = m.groupValues[2]
        if (FOLDERS.none { rest.startsWith(it) }) return false
        return rest.split('/').none { it in NEVER }
    }

    /** Half the size, or null when the image is too small, odd-sized, too big or not a readable PNG. */
    fun shrink(png: ByteArray): ByteArray? {
        val (w, h) = Png.size(png) ?: return null
        if (w % 2 != 0 || h % 2 != 0 || minOf(w, h) < MIN_SIDE * 2 || w.toLong() * h > MAX_PIXELS) return null
        val img = runCatching { Png.decode(png) }.getOrNull() ?: return null
        return Png.encode(halve(img))
    }

    /**
     * 2×2 box filter. Colors are averaged by alpha, so transparent pixels don't darken edges. Cutout
     * textures (only fully clear or fully solid pixels, like leaves) stay cutout: a pixel is solid when at
     * least two of its four were.
     */
    fun halve(img: Rgba): Rgba {
        val w = img.width / 2
        val h = img.height / 2
        val cutout = img.pixels.all { val a = it ushr 24; a == 0 || a == 255 }
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var sa = 0; var sr = 0L; var sg = 0L; var sb = 0L; var solid = 0
            var pr = 0; var pg = 0; var pb = 0
            for (dy in 0..1) for (dx in 0..1) {
                val p = img[x * 2 + dx, y * 2 + dy]
                val a = p ushr 24
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                sa += a; sr += r.toLong() * a; sg += g.toLong() * a; sb += b.toLong() * a
                pr += r; pg += g; pb += b
                if (a >= 128) solid++
            }
            val (r, g, b) = if (sa == 0) Triple(pr / 4, pg / 4, pb / 4)
            else Triple((sr / sa).toInt(), (sg / sa).toInt(), (sb / sa).toInt())
            val a = if (cutout) (if (solid >= 2) 255 else 0) else (sa + 2) / 4
            out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Rgba(w, h, out)
    }

    private val FRAME_SIZE = Regex(""""(width|height)"\s*:\s*(\d+)""")

    /**
     * The .mcmeta for the halved texture: explicit frame sizes of an animation are halved too.
     * Null when a frame size is odd (the texture is then left out).
     */
    fun scaleMcmeta(text: String): String? {
        if (FRAME_SIZE.findAll(text).any { it.groupValues[2].toInt() % 2 != 0 }) return null
        return FRAME_SIZE.replace(text) { m -> "\"${m.groupValues[1]}\": ${m.groupValues[2].toInt() / 2}" }
    }

    fun packMeta(): String =
        """{"pack":{"pack_format":$PACK_FORMAT,"description":"Texturas livianas (hechas en tu teléfono por Mods para Pojav)"}}"""

    class Stats {
        var jars = 0
        var textures = 0
        var bytesBefore = 0L
        var bytesAfter = 0L
    }

    /**
     * Writes the pack as a zip. Add jars from the most important to the least (mods before the game's own
     * jar): a texture already written is not replaced, like a mod's texture wins over vanilla's.
     */
    class PackWriter(out: OutputStream) : AutoCloseable {
        private val zip = ZipOutputStream(out.buffered())
        private val written = HashSet<String>()
        val stats = Stats()

        init {
            put("pack.mcmeta", packMeta().toByteArray())
        }

        /** Reads one jar from start to end. [cancelled] is checked between files. */
        fun addJar(input: InputStream, cancelled: () -> Boolean = { false }, onTexture: (Int) -> Unit = {}) {
            val pngs = LinkedHashMap<String, ByteArray>()
            val metas = HashMap<String, String>()
            ZipInputStream(input.buffered()).use { z ->
                while (true) {
                    if (cancelled()) throw InterruptedException()
                    val e = z.nextEntry ?: break
                    val name = e.name
                    if (e.isDirectory || name in written) continue
                    when {
                        name.endsWith(".png") && wanted(name) -> {
                            val bytes = z.readBytes()
                            shrink(bytes)?.let { small ->
                                pngs[name] = small
                                stats.bytesBefore += bytes.size
                                onTexture(pngs.size)
                            }
                        }
                        name.endsWith(".png.mcmeta") && wanted(name.removeSuffix(".mcmeta")) ->
                            metas[name] = z.readBytes().decodeToString()
                    }
                }
            }
            for ((name, bytes) in pngs) {
                val meta = metas["$name.mcmeta"]
                if (meta != null) {
                    val scaled = scaleMcmeta(meta) ?: continue
                    put("$name.mcmeta", scaled.toByteArray())
                }
                put(name, bytes)
                stats.textures++
                stats.bytesAfter += bytes.size
            }
            stats.jars++
        }

        private fun put(name: String, bytes: ByteArray) {
            if (!written.add(name)) return
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }

        override fun close() = zip.close()
    }
}
