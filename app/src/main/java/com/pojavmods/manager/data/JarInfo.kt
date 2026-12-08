package com.pojavmods.manager.data

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** What can be learned from a mod jar's bytes, offline. */
data class JarInfo(val sha1: String, val fingerprint: Long, val name: String?, val version: String?) {
    companion object {
        fun of(bytes: ByteArray): JarInfo {
            val sha1 = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
            val (name, version) = runCatching { readMetadata(bytes) }.getOrDefault(null to null)
            return JarInfo(sha1, curseForgeFingerprint(bytes), name, version)
        }

        private val TOML_NAME = Regex("""(?m)^\s*displayName\s*=\s*"([^"]+)"""")
        private val TOML_VERSION = Regex("""(?m)^\s*version\s*=\s*"([^"$]+)"""")
        private val MANIFEST_VERSION = Regex("""(?m)^Implementation-Version:\s*(\S+)""")

        private fun readMetadata(bytes: ByteArray): Pair<String?, String?> {
            var name: String? = null
            var version: String? = null
            var manifestVersion: String? = null
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    when (e.name) {
                        "fabric.mod.json" -> JSONObject(zip.readBytes().decodeToString()).let {
                            name = it.optString("name").ifBlank { it.optString("id") }
                            version = it.optString("version").ifBlank { null }
                        }
                        "quilt.mod.json" -> JSONObject(zip.readBytes().decodeToString()).optJSONObject("quilt_loader")?.let {
                            name = it.optJSONObject("metadata")?.optString("name")?.ifBlank { null } ?: it.optString("id")
                            version = it.optString("version").ifBlank { null }
                        }
                        "META-INF/mods.toml", "META-INF/neoforge.mods.toml" -> zip.readBytes().decodeToString().let {
                            if (name == null) name = TOML_NAME.find(it)?.groupValues?.get(1)
                            if (version == null) version = TOML_VERSION.find(it)?.groupValues?.get(1)
                        }
                        "META-INF/MANIFEST.MF" -> manifestVersion =
                            MANIFEST_VERSION.find(zip.readBytes().decodeToString())?.groupValues?.get(1)
                    }
                }
            }
            return name to (version ?: manifestVersion)
        }

        /** CurseForge's fingerprint: MurmurHash2 (seed 1) over the bytes minus whitespace (9, 10, 13, 32). */
        fun curseForgeFingerprint(bytes: ByteArray): Long {
            val data = ByteArray(bytes.size)
            var len = 0
            for (b in bytes) if (b != 9.toByte() && b != 10.toByte() && b != 13.toByte() && b != 32.toByte()) data[len++] = b
            val m = 0x5bd1e995
            var h = 1 xor len
            var i = 0
            while (len - i >= 4) {
                var k = (data[i].toInt() and 0xff) or ((data[i + 1].toInt() and 0xff) shl 8) or
                    ((data[i + 2].toInt() and 0xff) shl 16) or ((data[i + 3].toInt() and 0xff) shl 24)
                k *= m
                k = k xor (k ushr 24)
                k *= m
                h *= m
                h = h xor k
                i += 4
            }
            when (len - i) {
                3 -> { h = h xor ((data[i + 2].toInt() and 0xff) shl 16); h = h xor ((data[i + 1].toInt() and 0xff) shl 8); h = h xor (data[i].toInt() and 0xff); h *= m }
                2 -> { h = h xor ((data[i + 1].toInt() and 0xff) shl 8); h = h xor (data[i].toInt() and 0xff); h *= m }
                1 -> { h = h xor (data[i].toInt() and 0xff); h *= m }
            }
            h = h xor (h ushr 13)
            h *= m
            h = h xor (h ushr 15)
            return h.toLong() and 0xffffffffL
        }
    }
}
