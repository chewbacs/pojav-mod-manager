package com.pojavmods.manager.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/** An image as non-premultiplied ARGB pixels, row by row. */
class Rgba(val width: Int, val height: Int, val pixels: IntArray) {
    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]
}

/**
 * A small PNG reader/writer in plain Kotlin, so the same code runs on the phone and in the unit tests
 * (Android's Bitmap premultiplies alpha and is not available on the JVM).
 * Reads every standard format (gray, RGB, palette, with alpha, 1 to 16 bits, Adam7); writes 8-bit RGBA.
 */
object Png {
    private val SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    /** Width and height from the header, without decoding; null if it is not a PNG. */
    fun size(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(SIGNATURE)) return null
        if (String(bytes, 12, 4, Charsets.ISO_8859_1) != "IHDR") return null
        return int(bytes, 16) to int(bytes, 20)
    }

    fun decode(bytes: ByteArray): Rgba {
        require(bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(SIGNATURE)) { "No es un PNG" }
        var pos = 8
        var width = 0
        var height = 0
        var depth = 0
        var colorType = 0
        var interlace = 0
        var palette = IntArray(0)
        var trns: ByteArray? = null
        val idat = ByteArrayOutputStream()
        while (pos + 8 <= bytes.size) {
            val len = int(bytes, pos)
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            val data = pos + 8
            require(len >= 0 && data + len <= bytes.size) { "PNG cortado" }
            when (type) {
                "IHDR" -> {
                    width = int(bytes, data); height = int(bytes, data + 4)
                    depth = bytes[data + 8].toInt() and 0xFF; colorType = bytes[data + 9].toInt() and 0xFF
                    interlace = bytes[data + 12].toInt() and 0xFF
                }
                "PLTE" -> palette = IntArray(len / 3) { i ->
                    val r = bytes[data + i * 3].toInt() and 0xFF
                    val g = bytes[data + i * 3 + 1].toInt() and 0xFF
                    val b = bytes[data + i * 3 + 2].toInt() and 0xFF
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                "tRNS" -> trns = bytes.copyOfRange(data, data + len)
                "IDAT" -> idat.write(bytes, data, len)
                "IEND" -> break
            }
            pos = data + len + 4
        }
        require(width > 0 && height > 0) { "PNG sin cabecera" }
        require(depth in intArrayOf(1, 2, 4, 8, 16)) { "Profundidad $depth no soportada" }
        val channels = when (colorType) { 0 -> 1; 2 -> 3; 3 -> 1; 4 -> 2; 6 -> 4; else -> error("Tipo de color $colorType no soportado") }
        if (colorType == 3) {
            trns?.forEachIndexed { i, a -> if (i < palette.size) palette[i] = (palette[i] and 0xFFFFFF) or ((a.toInt() and 0xFF) shl 24) }
        }
        val raw = inflate(idat.toByteArray())
        val bitsPerPixel = channels * depth
        val bpp = maxOf(1, bitsPerPixel / 8)
        val out = IntArray(width * height)
        val rows = arrayOfNulls<ByteArray>(height)

        fun unfilter(off: Int, w: Int, h: Int): Int {
            val stride = (w * bitsPerPixel + 7) / 8
            var o = off
            var prev = ByteArray(stride)
            for (y in 0 until h) {
                val filter = raw[o].toInt() and 0xFF
                val line = raw.copyOfRange(o + 1, o + 1 + stride)
                for (i in 0 until stride) {
                    val a = if (i >= bpp) line[i - bpp].toInt() and 0xFF else 0
                    val b = prev[i].toInt() and 0xFF
                    val c = if (i >= bpp) prev[i - bpp].toInt() and 0xFF else 0
                    val x = line[i].toInt() and 0xFF
                    line[i] = (when (filter) {
                        0 -> x
                        1 -> x + a
                        2 -> x + b
                        3 -> x + ((a + b) ushr 1)
                        4 -> x + paeth(a, b, c)
                        else -> error("Filtro PNG $filter")
                    }).toByte()
                }
                o += 1 + stride
                rows[y] = line
                prev = line
            }
            return o
        }
        fun sample(line: ByteArray, x: Int, ch: Int): Int = when (depth) {
            8 -> line[x * channels + ch].toInt() and 0xFF
            16 -> line[(x * channels + ch) * 2].toInt() and 0xFF // high byte
            else -> {
                val bit = (x * channels + ch) * depth
                val v = (line[bit / 8].toInt() and 0xFF) shr (8 - depth - bit % 8) and ((1 shl depth) - 1)
                v
            }
        }
        fun scale(v: Int): Int = when (depth) { 1 -> v * 255; 2 -> v * 85; 4 -> v * 17; else -> v }
        fun rawGray(line: ByteArray, x: Int): Int = when (depth) {
            16 -> ((line[x * channels * 2].toInt() and 0xFF) shl 8) or (line[x * channels * 2 + 1].toInt() and 0xFF)
            else -> sample(line, x, 0)
        }
        fun rawChannel(line: ByteArray, x: Int, ch: Int): Int = if (depth == 16)
            ((line[(x * channels + ch) * 2].toInt() and 0xFF) shl 8) or (line[(x * channels + ch) * 2 + 1].toInt() and 0xFF)
        else sample(line, x, ch)

        val trnsGray = trns?.takeIf { colorType == 0 && it.size >= 2 }?.let { ((it[0].toInt() and 0xFF) shl 8) or (it[1].toInt() and 0xFF) }
        val trnsRgb = trns?.takeIf { colorType == 2 && it.size >= 6 }?.let { t ->
            IntArray(3) { ((t[it * 2].toInt() and 0xFF) shl 8) or (t[it * 2 + 1].toInt() and 0xFF) }
        }

        fun pixel(line: ByteArray, x: Int): Int = when (colorType) {
            0 -> {
                val g = scale(sample(line, x, 0))
                val a = if (trnsGray != null && rawGray(line, x) == trnsGray) 0 else 255
                argb(a, g, g, g)
            }
            2 -> {
                val r = sample(line, x, 0); val g = sample(line, x, 1); val b = sample(line, x, 2)
                val a = if (trnsRgb != null && (0..2).all { rawChannel(line, x, it) == trnsRgb[it] }) 0 else 255
                argb(a, r, g, b)
            }
            3 -> sample(line, x, 0).let { i -> if (i < palette.size) palette[i] else 0 }
            4 -> { val g = sample(line, x, 0); argb(sample(line, x, 1), g, g, g) }
            else -> argb(sample(line, x, 3), sample(line, x, 0), sample(line, x, 1), sample(line, x, 2))
        }

        if (interlace == 0) {
            unfilter(0, width, height)
            for (y in 0 until height) {
                val line = rows[y]!!
                for (x in 0 until width) out[y * width + x] = pixel(line, x)
            }
        } else {
            var off = 0
            for (p in 0 until 7) {
                val (sx, sy, dx, dy) = ADAM7[p]
                val w = (width - sx + dx - 1) / dx
                val h = (height - sy + dy - 1) / dy
                if (w <= 0 || h <= 0) continue
                off = unfilter(off, w, h)
                for (y in 0 until h) {
                    val line = rows[y]!!
                    for (x in 0 until w) out[(sy + y * dy) * width + sx + x * dx] = pixel(line, x)
                }
            }
        }
        return Rgba(width, height, out)
    }

    private val ADAM7 = arrayOf(
        intArrayOf(0, 0, 8, 8), intArrayOf(4, 0, 8, 8), intArrayOf(0, 4, 4, 8), intArrayOf(2, 0, 4, 4),
        intArrayOf(0, 2, 2, 4), intArrayOf(1, 0, 2, 2), intArrayOf(0, 1, 1, 2),
    )

    fun encode(img: Rgba): ByteArray {
        val stride = img.width * 4
        val raw = ByteArray((stride + 1) * img.height)
        var o = 0
        for (y in 0 until img.height) {
            raw[o++] = 1 // Sub filter: compresses pixel art well
            var pr = 0; var pg = 0; var pb = 0; var pa = 0
            for (x in 0 until img.width) {
                val p = img.pixels[y * img.width + x]
                val a = p ushr 24; val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                raw[o++] = (r - pr).toByte(); raw[o++] = (g - pg).toByte(); raw[o++] = (b - pb).toByte(); raw[o++] = (a - pa).toByte()
                pr = r; pg = g; pb = b; pa = a
            }
        }
        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)
        val ihdr = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).apply { writeInt(img.width); writeInt(img.height); write(8); write(6); write(0); write(0); write(0) }
        }.toByteArray()
        chunk(out, "IHDR", ihdr)
        chunk(out, "IDAT", deflate(raw))
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val d = DataOutputStream(out)
        d.writeInt(data.size)
        val t = type.toByteArray(Charsets.ISO_8859_1)
        d.write(t); d.write(data)
        val crc = CRC32().apply { update(t); update(data) }
        d.writeInt(crc.value.toInt())
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inf = Inflater()
        try {
            inf.setInput(data)
            val out = ByteArrayOutputStream(data.size * 4)
            val buf = ByteArray(16384)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            inf.end()
        }
    }

    private fun deflate(data: ByteArray): ByteArray {
        val def = Deflater(9)
        try {
            def.setInput(data); def.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!def.finished()) out.write(buf, 0, def.deflate(buf))
            return out.toByteArray()
        } finally {
            def.end()
        }
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = Math.abs(p - a); val pb = Math.abs(p - b); val pc = Math.abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun int(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
}
