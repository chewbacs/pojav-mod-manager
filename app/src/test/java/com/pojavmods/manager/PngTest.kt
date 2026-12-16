package com.pojavmods.manager

import com.pojavmods.manager.data.Png
import com.pojavmods.manager.data.Rgba
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.random.Random

class PngTest {
    /** Fixtures written by Pillow (an independent encoder) with the pixels it wrote, as ARGB. */
    private fun fixture(name: String): Pair<ByteArray, Rgba> {
        val png = javaClass.getResourceAsStream("/png/$name.png")!!.readBytes()
        val lines = javaClass.getResourceAsStream("/png/$name.txt")!!.bufferedReader().readLines()
        val (w, h) = lines[0].split(" ").map { it.toInt() }
        return png to Rgba(w, h, lines[1].split(" ").map { it.toLong(16).toInt() }.toIntArray())
    }

    @Test fun readsEveryKindOfPng() {
        for (name in listOf("rgba", "rgb", "gray8", "graya", "gray1", "gray16", "pal4")) {
            val (png, expected) = fixture(name)
            val d = Png.decode(png)
            assertEquals(name, expected.width, d.width)
            assertEquals(name, expected.height, d.height)
            assertArrayEquals(name, expected.pixels, d.pixels)
            assertEquals(name, expected.width to expected.height, Png.size(png))
        }
    }

    @Test fun writesWhatItReadsBack() {
        val px = IntArray(16 * 32) { Random(it).nextInt() }
        val png = Png.encode(Rgba(16, 32, px))
        assertEquals(16 to 32, Png.size(png))
        assertArrayEquals(px, Png.decode(png).pixels)
    }

    @Test fun readsInterlaced() {
        val w = 13; val h = 11
        val px = IntArray(w * h) { Random(it).nextInt() }
        assertArrayEquals(px, Png.decode(adam7(w, h, px)).pixels)
        assertEquals(w to h, Png.size(adam7(w, h, px)))
    }

    /** An RGBA, Adam7-interlaced PNG (ImageIO can't write those). */
    private fun adam7(w: Int, h: Int, px: IntArray): ByteArray {
        val passes = arrayOf(intArrayOf(0, 0, 8, 8), intArrayOf(4, 0, 8, 8), intArrayOf(0, 4, 4, 8), intArrayOf(2, 0, 4, 4),
            intArrayOf(0, 2, 2, 4), intArrayOf(1, 0, 2, 2), intArrayOf(0, 1, 1, 2))
        val raw = ByteArrayOutputStream()
        for ((sx, sy, dx, dy) in passes) {
            var y = sy
            while (y < h) {
                if (sx >= w) break
                raw.write(0)
                var x = sx
                while (x < w) {
                    val p = px[y * w + x]
                    raw.write((p shr 16) and 0xFF); raw.write((p shr 8) and 0xFF); raw.write(p and 0xFF); raw.write(p ushr 24)
                    x += dx
                }
                y += dy
            }
        }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            val d = DataOutputStream(out)
            d.writeInt(data.size); d.write(type.toByteArray()); d.write(data)
            d.writeInt(CRC32().apply { update(type.toByteArray()); update(data) }.value.toInt())
        }
        chunk("IHDR", ByteArrayOutputStream().also { DataOutputStream(it).apply { writeInt(w); writeInt(h); write(8); write(6); write(0); write(0); write(1) } }.toByteArray())
        val def = Deflater().apply { setInput(raw.toByteArray()); finish() }
        val z = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!def.finished()) z.write(buf, 0, def.deflate(buf))
        chunk("IDAT", z.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}
