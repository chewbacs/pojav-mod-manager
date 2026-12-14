package com.pojavmods.manager.data

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** An NBT list keeps its element type so that empty lists are written back as they were read. */
class NbtList(var type: Int, val items: MutableList<Any> = mutableListOf()) {
    override fun equals(other: Any?) = other is NbtList && (type == other.type || items.isEmpty() && other.items.isEmpty()) &&
        items.size == other.items.size && items.indices.all { NbtIO.same(items[it], other.items[it]) }
    override fun hashCode() = items.size
    override fun toString() = items.toString()

    companion object {
        fun strings(vararg s: String) = NbtList(NbtIO.STRING, s.toMutableList<Any>())
        fun compounds(list: List<Map<String, Any>>) = NbtList(NbtIO.COMPOUND, list.map { LinkedHashMap(it) }.toMutableList<Any>())
    }
}

/** A compound: tag name → value, in the order of the file. */
typealias NbtCompound = LinkedHashMap<String, Any>

/**
 * Full-fidelity reader and writer for Minecraft's gzipped NBT, so that a level.dat can be read, changed and saved
 * without losing anything. Values: Byte, Short, Int, Long, Float, Double, String, ByteArray, IntArray, LongArray,
 * [NbtList] and [NbtCompound].
 */
object NbtIO {
    const val END = 0; const val BYTE = 1; const val SHORT = 2; const val INT = 3; const val LONG = 4
    const val FLOAT = 5; const val DOUBLE = 6; const val BYTES = 7; const val STRING = 8; const val LIST = 9
    const val COMPOUND = 10; const val INTS = 11; const val LONGS = 12

    /** The root compound and its (usually empty) name. */
    fun read(bytes: ByteArray): Pair<String, NbtCompound> {
        val input = DataInputStream(GZIPInputStream(bytes.inputStream()).buffered())
        require(input.readByte().toInt() == COMPOUND) { "El archivo NBT no empieza con un compuesto" }
        val name = input.readUTF()
        return name to payload(input, COMPOUND) as NbtCompound
    }

    fun write(root: NbtCompound, name: String = ""): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes).buffered()).use { out ->
            out.writeByte(COMPOUND)
            out.writeUTF(name)
            payload(out, root)
        }
        return bytes.toByteArray()
    }

    fun typeOf(v: Any): Int = when (v) {
        is Byte -> BYTE; is Short -> SHORT; is Int -> INT; is Long -> LONG; is Float -> FLOAT; is Double -> DOUBLE
        is ByteArray -> BYTES; is String -> STRING; is NbtList -> LIST; is Map<*, *> -> COMPOUND
        is IntArray -> INTS; is LongArray -> LONGS
        else -> error("Valor que no es NBT: ${v::class.simpleName}")
    }

    /** Deep equality that compares arrays by content. */
    fun same(a: Any?, b: Any?): Boolean = when {
        a is ByteArray && b is ByteArray -> a.contentEquals(b)
        a is IntArray && b is IntArray -> a.contentEquals(b)
        a is LongArray && b is LongArray -> a.contentEquals(b)
        a is Map<*, *> && b is Map<*, *> -> a.keys == b.keys && a.keys.all { same(a[it], b[it]) }
        else -> a == b
    }

    private fun payload(i: DataInputStream, type: Int): Any = when (type) {
        BYTE -> i.readByte()
        SHORT -> i.readShort()
        INT -> i.readInt()
        LONG -> i.readLong()
        FLOAT -> i.readFloat()
        DOUBLE -> i.readDouble()
        BYTES -> ByteArray(i.readInt()).also { i.readFully(it) }
        STRING -> i.readUTF()
        LIST -> {
            val t = i.readByte().toInt()
            val n = i.readInt()
            NbtList(t, MutableList(maxOf(n, 0)) { payload(i, t) })
        }
        COMPOUND -> NbtCompound().apply {
            while (true) {
                val t = i.readByte().toInt()
                if (t == END) break
                put(i.readUTF(), payload(i, t))
            }
        }
        INTS -> IntArray(i.readInt()) { i.readInt() }
        LONGS -> LongArray(i.readInt()) { i.readLong() }
        else -> error("Etiqueta NBT desconocida $type")
    }

    private fun payload(o: DataOutputStream, v: Any) {
        when (v) {
            is Byte -> o.writeByte(v.toInt())
            is Short -> o.writeShort(v.toInt())
            is Int -> o.writeInt(v)
            is Long -> o.writeLong(v)
            is Float -> o.writeFloat(v)
            is Double -> o.writeDouble(v)
            is ByteArray -> { o.writeInt(v.size); o.write(v) }
            is String -> o.writeUTF(v)
            is NbtList -> {
                val t = if (v.items.isEmpty()) v.type else typeOf(v.items[0])
                require(v.items.all { typeOf(it) == t }) { "Lista NBT con tipos mezclados" }
                o.writeByte(if (v.items.isEmpty() && t == END) END else t)
                o.writeInt(v.items.size)
                v.items.forEach { payload(o, it) }
            }
            is Map<*, *> -> {
                for ((k, x) in v) {
                    if (x == null) continue
                    o.writeByte(typeOf(x))
                    o.writeUTF(k as String)
                    payload(o, x)
                }
                o.writeByte(END)
            }
            is IntArray -> { o.writeInt(v.size); v.forEach(o::writeInt) }
            is LongArray -> { o.writeInt(v.size); v.forEach(o::writeLong) }
            else -> error("Valor que no es NBT: ${v::class.simpleName}")
        }
    }
}
