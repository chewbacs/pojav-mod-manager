package com.pojavmods.manager.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** A required dependency declared in a jar's metadata; [loader] says which metadata file declared it. */
data class Dep(val modId: String, val range: String?, val loader: Loader)

/** What can be learned from a mod jar's bytes, offline. */
data class JarInfo(
    val sha1: String,
    val fingerprint: Long,
    val name: String?,
    val version: String?,
    /** False when the file is not a readable jar (empty, cut download…). */
    val valid: Boolean = true,
    /** Mod ids this jar declares; the first one is its main id. */
    val modIds: List<String> = emptyList(),
    /** Ids available once this jar is loaded (own, "provides", and jars bundled inside) → version. */
    val provided: Map<String, String?> = emptyMap(),
    /** Loaders whose metadata the jar carries. Empty = unknown (library, very old mod). */
    val loaders: Set<Loader> = emptySet(),
    val deps: List<Dep> = emptyList(),
) {
    val mainId: String? get() = modIds.firstOrNull()

    companion object {
        fun of(bytes: ByteArray): JarInfo {
            val sha1 = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
            val m = runCatching { parse(bytes, nested = false) }.getOrNull()
            return JarInfo(
                sha1 = sha1,
                fingerprint = curseForgeFingerprint(bytes),
                name = m?.name,
                version = m?.version ?: m?.manifestVersion,
                valid = m != null && m.entries > 0,
                modIds = m?.ids.orEmpty(),
                provided = m?.provided.orEmpty(),
                loaders = m?.loaders.orEmpty(),
                deps = m?.deps.orEmpty(),
            )
        }

        private class Meta {
            var name: String? = null
            var version: String? = null
            var manifestVersion: String? = null
            var entries = 0
            val ids = mutableListOf<String>()
            val provided = linkedMapOf<String, String?>()
            val loaders = mutableSetOf<Loader>()
            val deps = mutableListOf<Dep>()
        }

        private val MANIFEST_VERSION = Regex("""(?m)^Implementation-Version:\s*(\S+)""")

        private fun parse(bytes: ByteArray, nested: Boolean): Meta {
            val m = Meta()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    m.entries++
                    val n = e.name
                    runCatching {
                        when {
                            n == "fabric.mod.json" -> fabric(JSONObject(zip.readBytes().decodeToString()), m)
                            n == "quilt.mod.json" -> quilt(JSONObject(zip.readBytes().decodeToString()), m)
                            n == "META-INF/mods.toml" -> toml(zip.readBytes().decodeToString(), m, Loader.FORGE)
                            n == "META-INF/neoforge.mods.toml" -> toml(zip.readBytes().decodeToString(), m, Loader.NEOFORGE)
                            n == "META-INF/MANIFEST.MF" ->
                                m.manifestVersion = MANIFEST_VERSION.find(zip.readBytes().decodeToString())?.groupValues?.get(1)
                            !nested && n.endsWith(".jar") && (n.startsWith("META-INF/jars/") || n.startsWith("META-INF/jarjar/")) ->
                                parse(zip.readBytes(), nested = true).provided.forEach { (k, v) -> m.provided.putIfAbsent(k, v) }
                        }
                    }
                }
            }
            val mv = m.manifestVersion
            fun fix(v: String?) = if (v != null && v.contains("\${")) mv else v
            m.version = fix(m.version)
            m.provided.replaceAll { _, v -> fix(v) }
            return m
        }

        private fun addId(m: Meta, id: String, version: String?) {
            if (id.isBlank()) return
            if (id !in m.ids) m.ids += id
            m.provided[id] = version
        }

        private fun fabric(o: JSONObject, m: Meta) {
            m.loaders += Loader.FABRIC
            val version = o.optString("version").ifBlank { null }
            addId(m, o.optString("id"), version)
            o.optJSONArray("provides")?.let { a -> for (i in 0 until a.length()) a.optString(i).ifBlank { null }?.let { m.provided.putIfAbsent(it, version) } }
            if (m.name == null) m.name = o.optString("name").ifBlank { o.optString("id").ifBlank { null } }
            if (m.version == null) m.version = version
            o.optJSONObject("depends")?.let { d ->
                for (k in d.keys()) {
                    val range = when (val v = d.get(k)) {
                        is String -> v
                        is JSONArray -> (0 until v.length()).joinToString("||") { v.optString(it) }
                        else -> null
                    }
                    m.deps += Dep(k, range, Loader.FABRIC)
                }
            }
        }

        private fun quilt(o: JSONObject, m: Meta) {
            val q = o.optJSONObject("quilt_loader") ?: return
            m.loaders += Loader.QUILT
            val version = q.optString("version").ifBlank { null }
            addId(m, q.optString("id"), version)
            if (m.name == null) m.name = q.optJSONObject("metadata")?.optString("name")?.ifBlank { null } ?: q.optString("id")
            if (m.version == null) m.version = version
            q.optJSONArray("depends")?.let { a ->
                for (i in 0 until a.length()) when (val d = a.get(i)) {
                    is String -> m.deps += Dep(d, null, Loader.QUILT)
                    is JSONObject -> if (!d.optBoolean("optional")) {
                        m.deps += Dep(d.optString("id"), d.opt("versions") as? String, Loader.QUILT)
                    }
                }
            }
        }

        private val HEADER = Regex("""^\[\[?\s*([^\]]+?)\s*]]?""")

        /** Minimal reader for mods.toml: tables, key = "value", skipping multi-line strings. */
        private fun toml(text: String, m: Meta, loader: Loader) {
            m.loaders += loader
            val blocks = mutableListOf<Pair<String, Map<String, String>>>()
            var section = ""
            var cur = mutableMapOf<String, String>()
            val lines = text.lines()
            var i = 0
            while (i < lines.size) {
                val line = lines[i++].trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                if (line.startsWith("[")) {
                    blocks += section to cur
                    cur = mutableMapOf()
                    section = HEADER.find(line)?.groupValues?.get(1)?.replace("\"", "")?.trim() ?: ""
                    continue
                }
                val eq = line.indexOf('=')
                if (eq < 0) continue
                val key = line.substring(0, eq).trim().trim('"')
                var value = line.substring(eq + 1).trim()
                val triple = listOf("'''", "\"\"\"").firstOrNull { value.startsWith(it) }
                if (triple != null) {
                    if (value.length < 6 || !value.substring(3).contains(triple)) {
                        while (i < lines.size && !lines[i++].contains(triple)) { /* skip multi-line string */ }
                    }
                    continue
                }
                value = when {
                    value.startsWith("\"") -> value.substring(1).substringBefore('"')
                    value.startsWith("'") -> value.substring(1).substringBefore('\'')
                    else -> value.substringBefore('#').trim()
                }
                cur[key] = value
            }
            blocks += section to cur
            for ((sec, kv) in blocks) when {
                sec == "mods" -> {
                    val id = kv["modId"] ?: continue
                    addId(m, id, kv["version"])
                    if (m.name == null) m.name = kv["displayName"]
                    if (m.version == null) m.version = kv["version"]
                }
                sec.startsWith("dependencies.") -> {
                    val id = kv["modId"] ?: continue
                    val type = kv["type"]?.lowercase()
                    val required = if (type != null) type == "required" else kv["mandatory"] == "true"
                    if (required && !kv["side"].equals("SERVER", true)) m.deps += Dep(id, kv["versionRange"], loader)
                }
            }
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
