package com.pojavmods.manager.data

import org.json.JSONArray
import org.json.JSONObject

class CurseForgeApi(private val apiKey: String) {
    private val base = "https://api.curseforge.com/v1"
    private val headers get() = mapOf("x-api-key" to apiKey)

    data class Mod(val id: String, val name: String, val logoUrl: String?, val pageUrl: String)
    data class Match(val modId: String, val fileId: String, val fileName: String, val date: String, val requires: List<String> = emptyList())

    private companion object {
        const val MINECRAFT = 432
        const val MODS_CLASS = 6
        const val REQUIRED_DEPENDENCY = 3
    }

    private fun pageUrl(o: JSONObject): String =
        o.optJSONObject("links")?.optString("websiteUrl")?.ifBlank { null }
            ?: "https://www.curseforge.com/minecraft/mc-mods/${o.optString("slug")}"

    fun search(query: String, mc: String?, loader: Loader?, offset: Int, limit: Int = 20): List<ModHit> {
        val sb = StringBuilder("$base/mods/search?gameId=$MINECRAFT&classId=$MODS_CLASS")
        sb.append("&searchFilter=${Http.enc(query)}&index=$offset&pageSize=$limit&sortOrder=desc")
        sb.append(if (query.isBlank()) "&sortField=6" else "&sortField=2")
        if (!mc.isNullOrBlank()) sb.append("&gameVersion=${Http.enc(mc)}")
        if (loader != null) sb.append("&modLoaderType=${loader.curseForge}")
        val data = JSONObject(Http.get(sb.toString(), headers)).getJSONArray("data")
        return (0 until data.length()).map { i ->
            val m = data.getJSONObject(i)
            ModHit(
                source = Source.CURSEFORGE,
                id = m.getLong("id").toString(),
                title = m.optString("name"),
                author = m.optJSONArray("authors")?.optJSONObject(0)?.optString("name") ?: "",
                description = m.optString("summary"),
                iconUrl = m.optJSONObject("logo")?.optString("thumbnailUrl")?.ifBlank { null },
                downloads = m.optLong("downloadCount"),
                pageUrl = pageUrl(m),
            )
        }
    }

    fun projectTitle(modId: String): Pair<String, String> {
        val m = JSONObject(Http.get("$base/mods/$modId", headers)).getJSONObject("data")
        return m.optString("name", modId) to pageUrl(m)
    }

    fun mods(ids: Collection<String>): Map<String, Mod> {
        if (ids.isEmpty()) return emptyMap()
        val body = JSONObject().put("modIds", JSONArray(ids.map { it.toLong() })).toString()
        val data = JSONObject(Http.post("$base/mods", body, headers)).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it) }.associate { m ->
            val id = m.getLong("id").toString()
            id to Mod(id, m.optString("name", id), m.optJSONObject("logo")?.optString("thumbnailUrl")?.ifBlank { null }, pageUrl(m))
        }
    }

    /** CurseForge fingerprint → the file it belongs to. */
    fun identify(fingerprints: List<Long>): Map<Long, Match> {
        if (fingerprints.isEmpty()) return emptyMap()
        val body = JSONObject().put("fingerprints", JSONArray(fingerprints)).toString()
        val data = JSONObject(Http.post("$base/fingerprints/$MINECRAFT", body, headers)).getJSONObject("data")
        val matches = data.optJSONArray("exactMatches") ?: return emptyMap()
        return (0 until matches.length()).map { matches.getJSONObject(it).getJSONObject("file") }.associate { f ->
            val deps = f.optJSONArray("dependencies") ?: JSONArray()
            val requires = (0 until deps.length()).map { deps.getJSONObject(it) }
                .filter { it.optInt("relationType") == REQUIRED_DEPENDENCY }
                .map { it.getLong("modId").toString() }
            f.getLong("fileFingerprint") to Match(f.getLong("modId").toString(), f.getLong("id").toString(),
                f.optString("fileName"), f.optString("fileDate"), requires)
        }
    }

    /** Mod id and name for a CurseForge slug, or null. */
    fun bySlug(slug: String): Pair<String, String>? {
        val data = JSONObject(Http.get("$base/mods/search?gameId=$MINECRAFT&classId=$MODS_CLASS&slug=${Http.enc(slug)}", headers))
            .getJSONArray("data")
        val m = data.optJSONObject(0) ?: return null
        return m.getLong("id").toString() to m.optString("name", slug)
    }

    /** Every available file of a mod for this Minecraft version and loader, newest first. */
    fun versions(modId: String, mc: String?, loader: Loader?): List<ModFile> {
        val out = mutableListOf<ModFile>()
        for (l in loader?.compatible ?: listOf(null)) {
            val sb = StringBuilder("$base/mods/$modId/files?pageSize=50")
            if (!mc.isNullOrBlank()) sb.append("&gameVersion=${Http.enc(mc)}")
            if (l != null) sb.append("&modLoaderType=${l.curseForge}")
            val data = JSONObject(Http.get(sb.toString(), headers)).getJSONArray("data")
            (0 until data.length()).map { data.getJSONObject(it) }.filter { it.optBoolean("isAvailable", true) }.forEach { f ->
                val deps = f.optJSONArray("dependencies")
                val required = if (deps == null) emptyList() else (0 until deps.length()).map { deps.getJSONObject(it) }
                    .filter { it.optInt("relationType") == REQUIRED_DEPENDENCY }.map { it.getLong("modId").toString() }
                out += ModFile(Source.CURSEFORGE, modId, f.getLong("id").toString(), f.getString("fileName"),
                    f.optString("downloadUrl").takeIf { it.isNotBlank() && it != "null" },
                    f.optString("displayName").ifBlank { f.getString("fileName") }, f.optString("fileDate"), required)
            }
        }
        return out.distinctBy { it.fileId }.sortedByDescending { it.date }
    }

    fun bestFile(modId: String, mc: String?, loader: Loader?): ModFile? {
        val loaders = loader?.compatible ?: listOf(null)
        for (l in loaders) {
            val sb = StringBuilder("$base/mods/$modId/files?pageSize=50")
            if (!mc.isNullOrBlank()) sb.append("&gameVersion=${Http.enc(mc)}")
            if (l != null) sb.append("&modLoaderType=${l.curseForge}")
            val data = JSONObject(Http.get(sb.toString(), headers)).getJSONArray("data")
            val files = (0 until data.length()).map { data.getJSONObject(it) }
                .filter { it.optBoolean("isAvailable", true) }
                .sortedByDescending { it.optString("fileDate") }
            val chosen = files.firstOrNull { it.optInt("releaseType") == 1 } ?: files.firstOrNull() ?: continue
            val deps = chosen.optJSONArray("dependencies")
            val required = if (deps == null) emptyList() else (0 until deps.length()).map { deps.getJSONObject(it) }
                .filter { it.optInt("relationType") == REQUIRED_DEPENDENCY }
                .map { it.getLong("modId").toString() }
            val url = chosen.optString("downloadUrl").takeIf { it.isNotBlank() && it != "null" }
            return ModFile(
                source = Source.CURSEFORGE,
                projectId = modId,
                fileId = chosen.getLong("id").toString(),
                fileName = chosen.getString("fileName"),
                url = url,
                versionName = chosen.optString("displayName").ifBlank { chosen.getString("fileName") },
                date = chosen.optString("fileDate"),
                requiredProjectIds = required,
            )
        }
        return null
    }
}
