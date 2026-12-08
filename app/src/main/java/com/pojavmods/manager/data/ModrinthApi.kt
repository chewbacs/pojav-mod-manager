package com.pojavmods.manager.data

import org.json.JSONArray
import org.json.JSONObject

object ModrinthApi {
    private const val BASE = "https://api.modrinth.com/v2"

    data class Project(val id: String, val title: String, val iconUrl: String?, val pageUrl: String)

    fun search(query: String, mc: String?, loader: Loader?, offset: Int, limit: Int = 20): List<ModHit> {
        val facets = JSONArray().apply {
            put(JSONArray().put("project_type:mod"))
            if (!mc.isNullOrBlank()) put(JSONArray().put("versions:$mc"))
            if (loader != null) put(JSONArray().apply { loader.compatible.forEach { put("categories:${it.modrinth}") } })
        }
        val index = if (query.isBlank()) "downloads" else "relevance"
        val url = "$BASE/search?query=${Http.enc(query)}&facets=${Http.enc(facets.toString())}" +
            "&index=$index&offset=$offset&limit=$limit"
        val hits = JSONObject(Http.get(url)).getJSONArray("hits")
        return (0 until hits.length()).map { i ->
            val h = hits.getJSONObject(i)
            ModHit(
                source = Source.MODRINTH,
                id = h.getString("project_id"),
                title = h.optString("title"),
                author = h.optString("author"),
                description = h.optString("description"),
                iconUrl = h.optString("icon_url").ifBlank { null },
                downloads = h.optLong("downloads"),
                pageUrl = "https://modrinth.com/mod/${h.optString("slug")}",
            )
        }
    }

    fun projectTitle(projectId: String): Pair<String, String> {
        val p = JSONObject(Http.get("$BASE/project/$projectId"))
        return p.optString("title", projectId) to "https://modrinth.com/mod/${p.optString("slug", projectId)}"
    }

    /** Project id and title for an id or slug, or null if there is no such project. */
    fun lookup(idOrSlug: String): Pair<String, String>? = try {
        val p = JSONObject(Http.get("$BASE/project/${Http.enc(idOrSlug)}"))
        if (p.optString("project_type") == "mod") p.getString("id") to p.optString("title", idOrSlug) else null
    } catch (e: HttpException) {
        if (e.code == 404) null else throw e
    }

    fun projects(ids: Collection<String>): Map<String, Project> {
        if (ids.isEmpty()) return emptyMap()
        val arr = JSONArray(Http.get("$BASE/projects?ids=${Http.enc(JSONArray(ids.toList()).toString())}"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.associate { p ->
            val id = p.getString("id")
            id to Project(id, p.optString("title", id), p.optString("icon_url").ifBlank { null },
                "https://modrinth.com/mod/${p.optString("slug", id)}")
        }
    }

    private fun toModFile(projectId: String, v: JSONObject): ModFile {
        val files = v.getJSONArray("files")
        val file = (0 until files.length()).map { files.getJSONObject(it) }
            .let { list -> list.firstOrNull { it.optBoolean("primary") } ?: list.first() }
        val deps = v.optJSONArray("dependencies") ?: JSONArray()
        val required = (0 until deps.length()).map { deps.getJSONObject(it) }
            .filter { it.optString("dependency_type") == "required" }
            .mapNotNull { d ->
                d.optString("project_id").takeIf { it.isNotBlank() && it != "null" }
                    ?: d.optString("version_id").takeIf { it.isNotBlank() && it != "null" }?.let { vid ->
                        runCatching { JSONObject(Http.get("$BASE/version/$vid")).getString("project_id") }.getOrNull()
                    }
            }
        return ModFile(
            source = Source.MODRINTH,
            projectId = projectId,
            fileId = v.getString("id"),
            fileName = file.getString("filename"),
            url = file.getString("url"),
            versionName = v.optString("version_number"),
            date = v.optString("date_published"),
            requiredProjectIds = required,
        )
    }

    /** Every version of a project for this Minecraft version and loader, newest first. */
    fun versions(projectId: String, mc: String?, loader: Loader?): List<ModFile> {
        val params = buildList {
            if (loader != null) add("loaders=" + Http.enc(JSONArray(loader.compatible.map { it.modrinth }).toString()))
            if (!mc.isNullOrBlank()) add("game_versions=" + Http.enc(JSONArray().put(mc).toString()))
        }.joinToString("&")
        val versions = JSONArray(Http.get("$BASE/project/$projectId/version?$params"))
        return (0 until versions.length()).map { toModFile(projectId, versions.getJSONObject(it)) }
    }

    fun bestFile(projectId: String, mc: String?, loader: Loader?): ModFile? {
        val params = buildList {
            if (loader != null) add("loaders=" + Http.enc(JSONArray(loader.compatible.map { it.modrinth }).toString()))
            if (!mc.isNullOrBlank()) add("game_versions=" + Http.enc(JSONArray().put(mc).toString()))
        }.joinToString("&")
        val versions = JSONArray(Http.get("$BASE/project/$projectId/version?$params"))
        if (versions.length() == 0) return null
        val all = (0 until versions.length()).map { versions.getJSONObject(it) }
        val chosen = all.firstOrNull { it.optString("version_type") == "release" } ?: all.first()
        return toModFile(projectId, chosen)
    }

    data class Ident(val projectId: String, val version: String, val requires: List<String>)

    /** sha1 → the version each file belongs to, with the projects that version requires. */
    fun identify(sha1s: List<String>): Map<String, Ident> {
        if (sha1s.isEmpty()) return emptyMap()
        val body = JSONObject().put("hashes", JSONArray(sha1s)).put("algorithm", "sha1").toString()
        val res = JSONObject(Http.post("$BASE/version_files", body))
        return res.keys().asSequence().associateWith {
            val v = res.getJSONObject(it)
            val deps = v.optJSONArray("dependencies") ?: JSONArray()
            val requires = (0 until deps.length()).map { i -> deps.getJSONObject(i) }
                .filter { d -> d.optString("dependency_type") == "required" }
                .mapNotNull { d -> d.optString("project_id").takeIf { p -> p.isNotBlank() && p != "null" } }
            Ident(v.getString("project_id"), v.optString("version_number"), requires)
        }
    }

    /** sha1 → newest compatible file, only for files that have a newer one. */
    fun updates(sha1s: List<String>, mc: String, loader: Loader): Map<String, ModFile> {
        if (sha1s.isEmpty()) return emptyMap()
        val body = JSONObject()
            .put("hashes", JSONArray(sha1s))
            .put("algorithm", "sha1")
            .put("loaders", JSONArray(loader.compatible.map { it.modrinth }))
            .put("game_versions", JSONArray().put(mc))
            .toString()
        val res = JSONObject(Http.post("$BASE/version_files/update", body))
        val out = mutableMapOf<String, ModFile>()
        for (hash in res.keys()) {
            val v = res.getJSONObject(hash)
            val files = v.getJSONArray("files")
            val sameFile = (0 until files.length()).any {
                files.getJSONObject(it).optJSONObject("hashes")?.optString("sha1") == hash
            }
            if (!sameFile) out[hash] = toModFile(v.getString("project_id"), v)
        }
        return out
    }
}
